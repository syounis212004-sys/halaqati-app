-- =============================================================================
-- Subscription V2 Follow-up Hardening (F-01..F-04) + Tiny Receipt Limit & Purge
-- =============================================================================
-- Preserves all 36 grandfathered exemptions and all RC66/billing data.
-- Non-destructive forward migration.
-- =============================================================================

BEGIN;

-- ---------------------------------------------------------------------------
-- 1. Receipt purge metadata columns, CHECK guard & partial index
-- ---------------------------------------------------------------------------
ALTER TABLE billing.requests
    ADD COLUMN IF NOT EXISTS receipt_purged_at timestamptz NULL,
    ADD COLUMN IF NOT EXISTS receipt_purged_by uuid NULL;

ALTER TABLE billing.requests
    DROP CONSTRAINT IF EXISTS chk_billing_requests_purge_only_decided;

ALTER TABLE billing.requests
    ADD CONSTRAINT chk_billing_requests_purge_only_decided
    CHECK (receipt_purged_at IS NULL OR state IN ('APPROVED', 'REJECTED'));

CREATE INDEX IF NOT EXISTS idx_billing_requests_purgeable_receipts
    ON billing.requests (decided_at)
    WHERE receipt_path IS NOT NULL
      AND receipt_purged_at IS NULL
      AND state IN ('APPROVED', 'REJECTED');

-- Tighten storage bucket cap to 256 KB (Android compresses receipts to ~10-20 KB JPEG).
UPDATE storage.buckets
SET file_size_limit = 262144
WHERE id = 'subscription-receipts';

-- ---------------------------------------------------------------------------
-- 2. F-02: Expose verification, duplicate count, size & purge state in format_request
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION billing.format_request(q billing.requests)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
    SELECT jsonb_build_object(
        'id', q.id,
        'account_id', q.account_id,
        'requester_name', COALESCE((SELECT p.full_name FROM public.profiles p WHERE p.id = q.account_id), ''),
        'requester_role_label', billing.role_label_ar(q.role_at_request),
        'months', q.months,
        'currency', q.currency,
        'amount_minor', q.amount_minor,
        'reference_code', COALESCE(q.verified_ref, q.submitted_ref),
        'receipt_object_path', q.receipt_path,
        'receipt_verified', (q.receipt_sha256 IS NOT NULL AND q.receipt_verified_at IS NOT NULL),
        'receipt_size_bytes', q.receipt_size_bytes,
        'receipt_purged_at', q.receipt_purged_at,
        'receipt_duplicate_count', CASE
            WHEN q.receipt_sha256 IS NULL THEN 0
            ELSE (
                SELECT count(*)::integer
                FROM billing.requests q2
                WHERE q2.receipt_sha256 = q.receipt_sha256
                  AND q2.id <> q.id
                  AND q2.state IN ('PENDING', 'APPROVED')
            )
        END,
        'status', lower(q.state),
        'note', q.note,
        'rejection_reason', q.rejection_reason,
        'created_at', q.created_at,
        'reviewed_at', q.decided_at
    );
$$;

-- ---------------------------------------------------------------------------
-- 3. F-01: Canonical request lookup + locked verification writer (service_role only)
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_get_request_for_receipt(p_request_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_q billing.requests%ROWTYPE;
BEGIN
    IF p_request_id IS NULL THEN
        RETURN NULL;
    END IF;
    SELECT * INTO v_q FROM billing.requests WHERE id = p_request_id;
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;
    RETURN jsonb_build_object(
        'id', v_q.id,
        'account_id', v_q.account_id,
        'receipt_path', v_q.receipt_path,
        'state', v_q.state,
        'receipt_purged_at', v_q.receipt_purged_at,
        'receipt_sha256', v_q.receipt_sha256,
        'decided_at', v_q.decided_at
    );
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_get_request_for_receipt(uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.sub_v2_get_request_for_receipt(uuid) TO service_role;

DROP FUNCTION IF EXISTS public.sub_v2_record_receipt_verification(uuid, text, text, integer);

CREATE OR REPLACE FUNCTION public.sub_v2_record_receipt_verification(
    p_request_id uuid,
    p_receipt_path text,
    p_sha256 text,
    p_mime text,
    p_size_bytes integer
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_q billing.requests%ROWTYPE;
    v_dups integer := 0;
BEGIN
    IF p_request_id IS NULL
       OR p_receipt_path IS NULL
       OR p_sha256 IS NULL
       OR p_sha256 !~ '^[0-9a-f]{64}$'
       OR p_mime IS NULL
       OR p_mime NOT IN ('image/jpeg', 'image/png', 'image/webp')
       OR p_size_bytes IS NULL
       OR p_size_bytes NOT BETWEEN 1 AND 262144 THEN
        RAISE EXCEPTION 'INVALID_VERIFICATION_PAYLOAD' USING ERRCODE = '22023';
    END IF;

    SELECT * INTO v_q FROM billing.requests WHERE id = p_request_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'REQUEST_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;
    IF v_q.state <> 'PENDING' THEN
        RAISE EXCEPTION 'REQUEST_NOT_PENDING' USING ERRCODE = 'P0001';
    END IF;
    IF v_q.receipt_purged_at IS NOT NULL THEN
        RAISE EXCEPTION 'RECEIPT_PURGED' USING ERRCODE = 'P0001';
    END IF;
    IF v_q.receipt_path IS NULL OR v_q.receipt_path IS DISTINCT FROM p_receipt_path THEN
        RAISE EXCEPTION 'INVALID_RECEIPT_PATH' USING ERRCODE = '22023';
    END IF;

    UPDATE billing.requests
    SET receipt_sha256 = p_sha256,
        receipt_verified_at = clock_timestamp(),
        receipt_mime_detected = p_mime,
        receipt_size_bytes = p_size_bytes
    WHERE id = v_q.id
    RETURNING * INTO v_q;

    SELECT count(*)::integer INTO v_dups
    FROM billing.requests
    WHERE receipt_sha256 = p_sha256
      AND id <> v_q.id
      AND state IN ('PENDING', 'APPROVED');

    RETURN jsonb_build_object(
        'request_id', v_q.id,
        'sha256', v_q.receipt_sha256,
        'mime', v_q.receipt_mime_detected,
        'size_bytes', v_q.receipt_size_bytes,
        'duplicate_count', v_dups,
        'verified_at', v_q.receipt_verified_at
    );
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_record_receipt_verification(uuid, text, text, text, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.sub_v2_record_receipt_verification(uuid, text, text, text, integer) TO service_role;

-- ---------------------------------------------------------------------------
-- 4. F-02 & F-04: sub_v2_approve_request requires verified receipt when attached
--    and takes account advisory lock before row locks.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_approve_request(
    p_request_id uuid,
    p_verified_ref text,
    p_received_minor integer,
    p_note text DEFAULT NULL,
    p_idempotency_key uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_owner uuid := billing.require_owner();
    v_uid uuid;
    v_role_now text;
    v_q billing.requests%ROWTYPE;
    v_e billing.entitlements%ROWTYPE;
    v_l billing.ledger%ROWTYPE;
    v_now timestamptz := clock_timestamp();
    v_start timestamptz;
    v_end timestamptz;
    v_ref text := billing.norm_ref(p_verified_ref);
BEGIN
    IF p_request_id IS NULL OR p_idempotency_key IS NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = '22023';
    END IF;
    IF length(COALESCE(p_verified_ref, '')) > 256 OR NOT billing.valid_ref(v_ref) THEN
        RAISE EXCEPTION 'VERIFIED_REFERENCE_REQUIRED' USING ERRCODE = '22023';
    END IF;

    SELECT account_id INTO v_uid FROM billing.requests WHERE id = p_request_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'REQUEST_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;

    -- Shared per-account advisory lock serializes approve vs grant/revoke exemption.
    PERFORM pg_advisory_xact_lock(hashtextextended('sub_v2_account:' || v_uid::text, 0));

    v_role_now := billing.require_paid_profile(v_uid);
    INSERT INTO billing.entitlements (account_id, updated_at)
    VALUES (v_uid, v_now)
    ON CONFLICT (account_id) DO NOTHING;
    SELECT * INTO STRICT v_e FROM billing.entitlements WHERE account_id = v_uid FOR UPDATE;
    SELECT * INTO STRICT v_q FROM billing.requests WHERE id = p_request_id FOR UPDATE;

    IF v_q.state = 'APPROVED' THEN
        SELECT * INTO STRICT v_l FROM billing.ledger WHERE request_id = v_q.id;
        IF v_l.verified_ref IS DISTINCT FROM v_ref
           OR v_l.amount_minor IS DISTINCT FROM p_received_minor THEN
            RAISE EXCEPTION 'DECISION_CONFLICT' USING ERRCODE = '23505';
        END IF;
        RETURN billing.format_request(v_q);
    END IF;
    IF v_q.state <> 'PENDING' THEN
        RAISE EXCEPTION 'REQUEST_NOT_PENDING' USING ERRCODE = 'P0001';
    END IF;
    IF billing.resolve_account_exemption(v_uid) IS NOT NULL THEN
        RAISE EXCEPTION 'ACCOUNT_EXEMPT' USING ERRCODE = 'P0001';
    END IF;
    IF v_role_now <> v_q.role_at_request THEN
        RAISE EXCEPTION 'ROLE_CHANGED' USING ERRCODE = 'P0001';
    END IF;
    IF p_received_minor IS DISTINCT FROM v_q.amount_minor THEN
        RAISE EXCEPTION 'AMOUNT_MISMATCH' USING ERRCODE = '22023';
    END IF;

    -- Reference-only requests (receipt_path IS NULL) remain allowed.
    -- When a receipt image is attached, require both Storage presence and completed verification.
    IF v_q.receipt_path IS NOT NULL THEN
        IF v_q.receipt_purged_at IS NOT NULL THEN
            RAISE EXCEPTION 'RECEIPT_PURGED' USING ERRCODE = '22023';
        END IF;
        IF NOT EXISTS (
            SELECT 1 FROM storage.objects
            WHERE bucket_id = 'subscription-receipts' AND name = v_q.receipt_path
        ) THEN
            RAISE EXCEPTION 'RECEIPT_NOT_FOUND' USING ERRCODE = '22023';
        END IF;
        IF v_q.receipt_sha256 IS NULL OR v_q.receipt_verified_at IS NULL THEN
            RAISE EXCEPTION 'RECEIPT_NOT_VERIFIED' USING ERRCODE = '22023';
        END IF;
    END IF;

    v_start := GREATEST(
        v_now,
        COALESCE(v_e.trial_end, v_now),
        COALESCE(v_e.transition_end, v_now),
        COALESCE(v_e.paid_end, v_now)
    );
    v_end := billing.add_months(v_start, v_q.months);

    INSERT INTO billing.ledger (
        request_id, account_id, provider_key, verified_ref, amount_minor, currency,
        service_start, service_end, note, approved_by, approved_at
    )
    VALUES (
        v_q.id, v_uid, v_q.provider_key, v_ref, v_q.amount_minor, v_q.currency,
        v_start, v_end, NULLIF(btrim(COALESCE(p_note, '')), ''), v_owner, v_now
    );

    UPDATE billing.entitlements
    SET paid_start = CASE WHEN v_e.paid_end IS NOT NULL AND v_e.paid_end > v_now THEN v_e.paid_start ELSE v_start END,
        paid_end = v_end,
        updated_at = v_now
    WHERE account_id = v_uid;

    UPDATE billing.requests
    SET state = 'APPROVED',
        verified_ref = v_ref,
        decided_at = v_now,
        decided_by = v_owner,
        decision_idem = p_idempotency_key
    WHERE id = v_q.id
    RETURNING * INTO v_q;

    RETURN billing.format_request(v_q);
END;
$$;

-- ---------------------------------------------------------------------------
-- 5. F-03: Align sub_v2_can_write() ordering with sub_v2_status()
--    Check approved & active & not frozen BEFORE owner/observer bypass.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_can_write()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
    SELECT CASE
        WHEN (SELECT auth.uid()) IS NULL THEN true
        WHEN NOT COALESCE((SELECT s.enforce_write_gate FROM billing.settings s WHERE s.singleton), true) THEN true
        WHEN NOT EXISTS (
            SELECT 1 FROM public.profiles p
            WHERE p.id = (SELECT auth.uid())
              AND p.approval_status = 'approved'
              AND p.active IS TRUE
              AND p.frozen IS FALSE
        ) THEN false
        WHEN EXISTS (
            SELECT 1 FROM public.profiles p
            WHERE p.id = (SELECT auth.uid())
              AND (COALESCE(p.is_platform_owner, false) = true OR p.role::text = 'observer')
        ) THEN true
        WHEN billing.resolve_account_exemption((SELECT auth.uid())) IS NOT NULL THEN true
        WHEN EXISTS (
            SELECT 1 FROM billing.entitlements e
            WHERE e.account_id = (SELECT auth.uid())
              AND billing.state_at(clock_timestamp(), e.trial_start, e.trial_end, e.transition_start, e.transition_end, e.paid_start, e.paid_end) IN ('active', 'trial', 'transition')
        ) THEN true
        ELSE false
    END;
$$;

REVOKE ALL ON FUNCTION public.sub_v2_can_write() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sub_v2_can_write() TO authenticated;

-- ---------------------------------------------------------------------------
-- 6. F-04: Serialize grant_exemption & revoke_exemption with shared advisory lock
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.grant_exemption(
    p_scope text,
    p_target_id uuid,
    p_reason text,
    p_expires_at timestamptz DEFAULT NULL,
    p_idempotency_key uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_scope text := lower(btrim(COALESCE(p_scope, '')));
    v_reason text := btrim(COALESCE(p_reason, ''));
    v_actor uuid := billing.require_owner();
    v_row billing.fee_exemptions%ROWTYPE;
    v_target_ok boolean := false;
    v_lock_prefix text;
BEGIN
    IF v_scope NOT IN ('halaqa', 'student', 'guardian', 'staff') THEN
        RAISE EXCEPTION 'INVALID_SCOPE' USING ERRCODE = '22023';
    END IF;
    IF p_target_id IS NULL OR v_reason = '' OR p_idempotency_key IS NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = '22023';
    END IF;
    IF p_expires_at IS NOT NULL AND p_expires_at <= now() THEN
        RAISE EXCEPTION 'EXPIRY_MUST_BE_FUTURE' USING ERRCODE = '22023';
    END IF;

    v_lock_prefix := CASE WHEN v_scope = 'halaqa' THEN 'sub_v2_halaqa:' ELSE 'sub_v2_account:' END;
    PERFORM pg_advisory_xact_lock(hashtextextended(v_lock_prefix || p_target_id::text, 0));

    SELECT * INTO v_row FROM billing.fee_exemptions WHERE idempotency_key = p_idempotency_key;
    IF FOUND THEN
        IF v_row.scope IS DISTINCT FROM v_scope
           OR v_row.target_id IS DISTINCT FROM p_target_id
           OR v_row.reason IS DISTINCT FROM v_reason
           OR v_row.expires_at IS DISTINCT FROM p_expires_at THEN
            RAISE EXCEPTION 'IDEMPOTENCY_CONFLICT' USING ERRCODE = '23505';
        END IF;
        RETURN billing.format_exemption(v_row);
    END IF;

    IF v_scope = 'halaqa' THEN
        SELECT EXISTS (SELECT 1 FROM public.halaqas h WHERE h.id = p_target_id) INTO v_target_ok;
    ELSIF v_scope = 'guardian' THEN
        SELECT EXISTS (SELECT 1 FROM public.profiles p WHERE p.id = p_target_id AND p.role::text = 'guardian') INTO v_target_ok;
    ELSIF v_scope = 'student' THEN
        SELECT EXISTS (SELECT 1 FROM public.profiles p WHERE p.id = p_target_id AND p.role::text = 'student') INTO v_target_ok;
    ELSIF v_scope = 'staff' THEN
        SELECT EXISTS (
            SELECT 1 FROM public.profiles p
            WHERE p.id = p_target_id
              AND p.role::text IN ('teacher', 'supervisor', 'admin')
              AND COALESCE(p.is_platform_owner, false) IS FALSE
        ) INTO v_target_ok;
    END IF;
    IF NOT v_target_ok THEN
        RAISE EXCEPTION 'TARGET_NOT_FOUND_OR_ROLE_MISMATCH' USING ERRCODE = '22023';
    END IF;

    UPDATE billing.fee_exemptions
    SET revoked_at = expires_at,
        revoked_by = v_actor,
        revoke_reason = 'expired_auto_replaced'
    WHERE scope = v_scope
      AND target_id = p_target_id
      AND revoked_at IS NULL
      AND expires_at IS NOT NULL
      AND expires_at <= now();

    INSERT INTO billing.fee_exemptions (scope, target_id, reason, expires_at, granted_by, idempotency_key)
    VALUES (v_scope, p_target_id, v_reason, p_expires_at, v_actor, p_idempotency_key)
    RETURNING * INTO v_row;

    RETURN billing.format_exemption(v_row);
END;
$$;

CREATE OR REPLACE FUNCTION public.revoke_exemption(
    p_exemption_id uuid,
    p_reason text DEFAULT NULL,
    p_idempotency_key uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_actor uuid := billing.require_owner();
    v_row billing.fee_exemptions%ROWTYPE;
    v_scope text;
    v_target_id uuid;
    v_now timestamptz := clock_timestamp();
    v_reason text := NULLIF(btrim(COALESCE(p_reason, '')), '');
    v_lock_prefix text;
BEGIN
    IF p_exemption_id IS NULL OR p_idempotency_key IS NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = '22023';
    END IF;

    SELECT scope, target_id INTO v_scope, v_target_id
    FROM billing.fee_exemptions
    WHERE id = p_exemption_id;
    IF FOUND THEN
        v_lock_prefix := CASE WHEN v_scope = 'halaqa' THEN 'sub_v2_halaqa:' ELSE 'sub_v2_account:' END;
        PERFORM pg_advisory_xact_lock(hashtextextended(v_lock_prefix || v_target_id::text, 0));
    END IF;

    SELECT * INTO v_row FROM billing.fee_exemptions WHERE revoke_idempotency_key = p_idempotency_key;
    IF FOUND THEN
        IF v_row.id IS DISTINCT FROM p_exemption_id
           OR v_row.revoke_reason IS DISTINCT FROM v_reason THEN
            RAISE EXCEPTION 'IDEMPOTENCY_CONFLICT' USING ERRCODE = '23505';
        END IF;
        RETURN billing.format_exemption(v_row);
    END IF;

    SELECT * INTO v_row FROM billing.fee_exemptions WHERE id = p_exemption_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'EXEMPTION_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;
    IF v_row.revoked_at IS NOT NULL THEN
        RAISE EXCEPTION 'EXEMPTION_ALREADY_REVOKED' USING ERRCODE = 'P0001';
    END IF;

    UPDATE billing.fee_exemptions
    SET revoked_at = v_now,
        revoked_by = v_actor,
        revoke_reason = v_reason,
        revoke_idempotency_key = p_idempotency_key
    WHERE id = p_exemption_id
    RETURNING * INTO v_row;

    IF v_row.scope IN ('guardian', 'student', 'staff') THEN
        INSERT INTO billing.entitlements (account_id, trial_start, trial_end, updated_at)
        VALUES (v_row.target_id, v_now, v_now + interval '168 hours', v_now)
        ON CONFLICT (account_id) DO NOTHING;
    END IF;

    RETURN billing.format_exemption(v_row);
END;
$$;

-- ---------------------------------------------------------------------------
-- 7. Receipt image purge lifecycle RPCs (manual + auto/batch)
--    Always preserves receipt_sha256, receipt_verified_at & billing.ledger.
--    Never allows purging PENDING requests.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_list_purgeable_receipts(
    p_older_than_days integer DEFAULT 30,
    p_limit integer DEFAULT 50
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_days integer := GREATEST(1, LEAST(COALESCE(p_older_than_days, 30), 3650));
    v_lim integer := GREATEST(1, LEAST(COALESCE(p_limit, 50), 200));
BEGIN
    RETURN COALESCE((
        SELECT jsonb_agg(
            jsonb_build_object(
                'id', q.id,
                'receipt_path', q.receipt_path,
                'decided_at', q.decided_at,
                'state', q.state
            )
            ORDER BY q.decided_at ASC, q.id ASC
        )
        FROM (
            SELECT id, receipt_path, decided_at, state
            FROM billing.requests
            WHERE receipt_path IS NOT NULL
              AND receipt_purged_at IS NULL
              AND state IN ('APPROVED', 'REJECTED')
              AND decided_at IS NOT NULL
              AND decided_at <= (clock_timestamp() - make_interval(days => v_days))
            ORDER BY decided_at ASC, id ASC
            LIMIT v_lim
        ) q
    ), '[]'::jsonb);
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_list_purgeable_receipts(integer, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.sub_v2_list_purgeable_receipts(integer, integer) TO service_role;

CREATE OR REPLACE FUNCTION public.sub_v2_mark_receipt_purged(
    p_request_id uuid,
    p_purged_by uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_q billing.requests%ROWTYPE;
BEGIN
    IF p_request_id IS NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = '22023';
    END IF;
    SELECT * INTO v_q FROM billing.requests WHERE id = p_request_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'REQUEST_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;
    IF v_q.state NOT IN ('APPROVED', 'REJECTED') THEN
        RAISE EXCEPTION 'CANNOT_PURGE_PENDING' USING ERRCODE = 'P0001';
    END IF;
    IF v_q.receipt_purged_at IS NOT NULL THEN
        RETURN jsonb_build_object('request_id', v_q.id, 'already_purged', true, 'purged_at', v_q.receipt_purged_at);
    END IF;

    UPDATE billing.requests
    SET receipt_purged_at = clock_timestamp(),
        receipt_purged_by = p_purged_by
    WHERE id = v_q.id
    RETURNING * INTO v_q;

    RETURN jsonb_build_object('request_id', v_q.id, 'already_purged', false, 'purged_at', v_q.receipt_purged_at);
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_mark_receipt_purged(uuid, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.sub_v2_mark_receipt_purged(uuid, uuid) TO service_role;

CREATE OR REPLACE FUNCTION public.sub_v2_receipt_storage_stats()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
BEGIN
    PERFORM billing.require_owner();
    RETURN (
        SELECT jsonb_build_object(
            'active_count', count(*) FILTER (WHERE receipt_path IS NOT NULL AND receipt_purged_at IS NULL),
            'decided_active_count', count(*) FILTER (WHERE receipt_path IS NOT NULL AND receipt_purged_at IS NULL AND state IN ('APPROVED', 'REJECTED')),
            'purgeable_30d_count', count(*) FILTER (
                WHERE receipt_path IS NOT NULL
                  AND receipt_purged_at IS NULL
                  AND state IN ('APPROVED', 'REJECTED')
                  AND decided_at IS NOT NULL
                  AND decided_at <= clock_timestamp() - interval '30 days'
            ),
            'purged_count', count(*) FILTER (WHERE receipt_purged_at IS NOT NULL),
            'total_bytes', COALESCE(sum(COALESCE(receipt_size_bytes, 0)) FILTER (WHERE receipt_path IS NOT NULL AND receipt_purged_at IS NULL), 0),
            'purgeable_bytes', COALESCE(sum(COALESCE(receipt_size_bytes, 0)) FILTER (
                WHERE receipt_path IS NOT NULL
                  AND receipt_purged_at IS NULL
                  AND state IN ('APPROVED', 'REJECTED')
                  AND decided_at IS NOT NULL
                  AND decided_at <= clock_timestamp() - interval '30 days'
            ), 0)
        )
        FROM billing.requests
    );
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_receipt_storage_stats() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sub_v2_receipt_storage_stats() TO authenticated;

CREATE OR REPLACE FUNCTION public.sub_v2_decided_requests_with_receipts(p_limit integer DEFAULT 30)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_lim integer := GREATEST(1, LEAST(COALESCE(p_limit, 30), 100));
BEGIN
    PERFORM billing.require_owner();
    RETURN jsonb_build_object(
        'items', COALESCE((
            SELECT jsonb_agg(billing.format_request(t) ORDER BY t.decided_at ASC, t.id ASC)
            FROM (
                SELECT *
                FROM billing.requests
                WHERE receipt_path IS NOT NULL
                  AND receipt_purged_at IS NULL
                  AND state IN ('APPROVED', 'REJECTED')
                ORDER BY decided_at ASC, id ASC
                LIMIT v_lim
            ) t
        ), '[]'::jsonb)
    );
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_decided_requests_with_receipts(integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sub_v2_decided_requests_with_receipts(integer) TO authenticated;

COMMIT;
