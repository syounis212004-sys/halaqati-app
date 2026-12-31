-- =============================================================================
-- Subscription V2 P0/P1 Hardening (SUB-01,02,04,06,07,08,09,12,13)
-- =============================================================================
-- Preserves all 36 existing grandfathered exemptions and existing RC66 policies.
-- Does NOT drop or rewrite any billing records.
-- =============================================================================

BEGIN;

-- ---------------------------------------------------------------------------
-- 1. Settings Kill Switch (SUB-07) & Receipt Integrity Columns (SUB-04)
-- ---------------------------------------------------------------------------
ALTER TABLE billing.settings
    ADD COLUMN IF NOT EXISTS enforce_write_gate boolean NOT NULL DEFAULT true;

ALTER TABLE billing.requests
    ADD COLUMN IF NOT EXISTS receipt_sha256 text NULL,
    ADD COLUMN IF NOT EXISTS receipt_verified_at timestamptz NULL,
    ADD COLUMN IF NOT EXISTS receipt_mime_detected text NULL,
    ADD COLUMN IF NOT EXISTS receipt_size_bytes integer NULL;

CREATE INDEX IF NOT EXISTS idx_billing_requests_receipt_sha256
    ON billing.requests (receipt_sha256)
    WHERE receipt_sha256 IS NOT NULL;

-- ---------------------------------------------------------------------------
-- 2. SUB-01 & SUB-02: Fix broken receipt regex + canonical lowercase UUID
--    and use public.sub_v2_is_owner() in storage policy.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_can_upload_receipt(p_name text)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_uid uuid := (SELECT auth.uid());
    v_pattern text;
BEGIN
    IF v_uid IS NULL OR p_name IS NULL THEN
        RETURN false;
    END IF;
    v_pattern := '^' || lower(v_uid::text) || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/receipt[.](jpg|png|webp)$';
    IF p_name !~ v_pattern THEN
        RETURN false;
    END IF;
    PERFORM billing.require_paid_profile(v_uid);
    RETURN billing.resolve_account_exemption(v_uid) IS NULL
       AND NOT EXISTS (SELECT 1 FROM billing.requests WHERE account_id = v_uid AND receipt_path = p_name);
EXCEPTION WHEN insufficient_privilege THEN
    RETURN false;
END;
$$;

DROP POLICY IF EXISTS sub_v2_receipt_select ON storage.objects;
CREATE POLICY sub_v2_receipt_select ON storage.objects
    FOR SELECT TO authenticated
    USING (
        bucket_id = 'subscription-receipts'
        AND (split_part(name, '/', 1) = (SELECT auth.uid())::text OR public.sub_v2_is_owner())
    );

-- ---------------------------------------------------------------------------
-- 3. SUB-06: Authoritative status with account_restricted, full windows,
--    scheduled flag, latest_request, pending_request.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_status()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_uid uuid := (SELECT auth.uid());
    v_p public.profiles%ROWTYPE;
    v_e billing.entitlements%ROWTYPE;
    v_has_e boolean := false;
    v_now timestamptz := clock_timestamp();
    v_exemption jsonb;
    v_pending_id uuid;
    v_pending_json jsonb := NULL;
    v_latest_json jsonb := NULL;
    v_state text;
    v_active_until timestamptz;
    v_days integer;
    v_price integer;
    v_quotes jsonb;
    v_scheduled boolean := false;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'AUTH_REQUIRED' USING ERRCODE = '42501';
    END IF;
    SELECT * INTO v_p FROM public.profiles WHERE id = v_uid;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'AUTH_REQUIRED' USING ERRCODE = '42501';
    END IF;

    v_price := CASE
        WHEN COALESCE(v_p.is_platform_owner, false) OR v_p.role::text = 'observer' THEN 0
        ELSE COALESCE(billing.price(v_p.role::text), 0)
    END;

    v_exemption := billing.resolve_account_exemption(v_uid);

    SELECT q.id, billing.format_request(q)
    INTO v_pending_id, v_pending_json
    FROM billing.requests q
    WHERE q.account_id = v_uid AND q.state = 'PENDING'
    LIMIT 1;

    SELECT billing.format_request(q)
    INTO v_latest_json
    FROM billing.requests q
    WHERE q.account_id = v_uid
    ORDER BY q.created_at DESC, q.id DESC
    LIMIT 1;

    SELECT * INTO v_e FROM billing.entitlements WHERE account_id = v_uid;
    v_has_e := FOUND;

    IF v_has_e AND v_e.paid_start IS NOT NULL AND v_e.paid_start > v_now THEN
        v_scheduled := true;
    END IF;

    IF v_p.approval_status IS DISTINCT FROM 'approved'
       OR v_p.active IS DISTINCT FROM true
       OR v_p.frozen IS DISTINCT FROM false THEN
        v_state := 'account_restricted';
        v_active_until := COALESCE(v_e.paid_end, v_e.transition_end, v_e.trial_end);
    ELSIF COALESCE(v_p.is_platform_owner, false) OR v_p.role::text = 'observer' THEN
        v_state := 'exempt';
        v_exemption := COALESCE(v_exemption, jsonb_build_object(
            'scope', CASE WHEN v_p.role::text = 'observer' THEN 'guardian' ELSE 'staff' END,
            'reason', CASE WHEN v_p.role::text = 'observer' THEN 'حساب مانح / متابع — مجاني بالكامل' ELSE 'مالك المنصة' END,
            'expires_at', NULL
        ));
    ELSIF v_exemption IS NOT NULL THEN
        v_state := 'exempt';
        v_active_until := NULLIF(v_exemption->>'expires_at', '')::timestamptz;
    ELSIF v_has_e THEN
        v_state := billing.state_at(v_now, v_e.trial_start, v_e.trial_end, v_e.transition_start, v_e.transition_end, v_e.paid_start, v_e.paid_end);
        v_active_until := CASE v_state
            WHEN 'active' THEN v_e.paid_end
            WHEN 'trial' THEN v_e.trial_end
            WHEN 'transition' THEN v_e.transition_end
            ELSE COALESCE(v_e.paid_end, v_e.transition_end, v_e.trial_end)
        END;
        IF v_pending_id IS NOT NULL AND v_state = 'expired' THEN
            v_state := 'pending';
        END IF;
    ELSE
        v_state := CASE WHEN v_pending_id IS NOT NULL THEN 'pending' ELSE 'expired' END;
    END IF;

    IF v_active_until IS NOT NULL THEN
        v_days := GREATEST(0, floor(extract(epoch FROM (v_active_until - v_now)) / 86400.0)::integer);
    END IF;

    v_quotes := CASE
        WHEN v_price > 0 THEN jsonb_build_array(
            jsonb_build_object('months', 1, 'currency', 'ILS', 'amount_minor', v_price * 1, 'label_ar', 'شهر'),
            jsonb_build_object('months', 3, 'currency', 'ILS', 'amount_minor', v_price * 3, 'label_ar', '3 أشهر'),
            jsonb_build_object('months', 6, 'currency', 'ILS', 'amount_minor', v_price * 6, 'label_ar', '6 أشهر'),
            jsonb_build_object('months', 12, 'currency', 'ILS', 'amount_minor', v_price * 12, 'label_ar', '12 شهراً')
        )
        ELSE '[]'::jsonb
    END;

    RETURN jsonb_build_object(
        'account_id', v_uid,
        'state', v_state,
        'role', v_p.role::text,
        'price_minor', v_price,
        'currency', 'ILS',
        'active_until', v_active_until,
        'grace_until', NULL,
        'days_remaining', v_days,
        'trial_start', v_e.trial_start,
        'trial_end', v_e.trial_end,
        'transition_start', v_e.transition_start,
        'transition_end', v_e.transition_end,
        'paid_start', v_e.paid_start,
        'paid_end', v_e.paid_end,
        'scheduled', v_scheduled,
        'exemption_scope', v_exemption->>'scope',
        'exemption_reason', v_exemption->>'reason',
        'exemption_expires_at', v_exemption->>'expires_at',
        'pending_request_id', v_pending_id,
        'pending_request', v_pending_json,
        'latest_request', v_latest_json,
        'quotes', v_quotes,
        'server_updated_at', v_now
    );
END;
$$;

-- ---------------------------------------------------------------------------
-- 4. SUB-01, SUB-08, SUB-09: Harden submit, approve, and reject RPCs
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_submit_request(
    p_months integer,
    p_reference_code text DEFAULT NULL,
    p_receipt_object_path text DEFAULT NULL,
    p_note text DEFAULT NULL,
    p_idempotency_key uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_uid uuid := (SELECT auth.uid());
    v_role text;
    v_ref text := billing.norm_ref(p_reference_code);
    v_note text := NULLIF(btrim(COALESCE(p_note, '')), '');
    v_q billing.requests%ROWTYPE;
    v_now timestamptz := clock_timestamp();
    v_path_pattern text;
BEGIN
    v_role := billing.require_paid_profile(v_uid);
    IF p_idempotency_key IS NULL OR p_months IS NULL OR p_months NOT IN (1, 3, 6, 12) THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = '22023';
    END IF;
    IF p_reference_code IS NOT NULL AND length(p_reference_code) > 256 THEN
        RAISE EXCEPTION 'INVALID_REFERENCE' USING ERRCODE = '22023';
    END IF;
    IF v_ref IS NOT NULL AND NOT billing.valid_ref(v_ref) THEN
        RAISE EXCEPTION 'INVALID_REFERENCE' USING ERRCODE = '22023';
    END IF;
    IF v_ref IS NULL AND p_receipt_object_path IS NULL THEN
        RAISE EXCEPTION 'PROOF_REQUIRED' USING ERRCODE = '22023';
    END IF;
    IF p_receipt_object_path IS NOT NULL THEN
        -- Strict canonical binding to auth.uid() AND p_idempotency_key
        v_path_pattern := '^' || lower(v_uid::text) || '/' || lower(p_idempotency_key::text) || '/receipt[.](jpg|png|webp)$';
        IF p_receipt_object_path !~ v_path_pattern THEN
            RAISE EXCEPTION 'INVALID_RECEIPT_PATH' USING ERRCODE = '22023';
        END IF;
    END IF;
    IF billing.resolve_account_exemption(v_uid) IS NOT NULL THEN
        RAISE EXCEPTION 'ACCOUNT_EXEMPT' USING ERRCODE = 'P0001';
    END IF;

    INSERT INTO billing.entitlements (account_id, updated_at)
    VALUES (v_uid, v_now)
    ON CONFLICT (account_id) DO NOTHING;
    PERFORM 1 FROM billing.entitlements WHERE account_id = v_uid FOR UPDATE;

    SELECT * INTO v_q FROM billing.requests WHERE account_id = v_uid AND idem = p_idempotency_key;
    IF FOUND THEN
        IF v_q.months IS DISTINCT FROM p_months
           OR v_q.submitted_ref IS DISTINCT FROM v_ref
           OR v_q.receipt_path IS DISTINCT FROM p_receipt_object_path
           OR v_q.note IS DISTINCT FROM v_note THEN
            RAISE EXCEPTION 'IDEMPOTENCY_CONFLICT' USING ERRCODE = '23505';
        END IF;
        RETURN billing.format_request(v_q);
    END IF;

    IF p_receipt_object_path IS NOT NULL
       AND NOT EXISTS (
           SELECT 1 FROM storage.objects
           WHERE bucket_id = 'subscription-receipts' AND name = p_receipt_object_path
       ) THEN
        RAISE EXCEPTION 'RECEIPT_NOT_FOUND' USING ERRCODE = '22023';
    END IF;

    IF EXISTS (SELECT 1 FROM billing.requests WHERE account_id = v_uid AND state = 'PENDING') THEN
        RAISE EXCEPTION 'PENDING_ALREADY_EXISTS' USING ERRCODE = '23505';
    END IF;

    INSERT INTO billing.requests (
        account_id, idem, role_at_request, months, price_minor, submitted_ref, receipt_path, note
    )
    VALUES (
        v_uid, p_idempotency_key, v_role, p_months, billing.price(v_role), v_ref, p_receipt_object_path, v_note
    )
    RETURNING * INTO v_q;

    RETURN billing.format_request(v_q);
END;
$$;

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

    v_role_now := billing.require_paid_profile(v_uid);
    INSERT INTO billing.entitlements (account_id, updated_at)
    VALUES (v_uid, v_now)
    ON CONFLICT (account_id) DO NOTHING;
    SELECT * INTO STRICT v_e FROM billing.entitlements WHERE account_id = v_uid FOR UPDATE;
    SELECT * INTO STRICT v_q FROM billing.requests WHERE id = p_request_id FOR UPDATE;

    -- SUB-08: Verify replay payload matches committed ledger before returning success.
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
    -- SUB-09: Re-verify receipt object still exists at decision time.
    IF v_q.receipt_path IS NOT NULL
       AND NOT EXISTS (
           SELECT 1 FROM storage.objects
           WHERE bucket_id = 'subscription-receipts' AND name = v_q.receipt_path
       ) THEN
        RAISE EXCEPTION 'RECEIPT_NOT_FOUND' USING ERRCODE = '22023';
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

CREATE OR REPLACE FUNCTION public.sub_v2_reject_request(
    p_request_id uuid,
    p_reason text,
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
    v_q billing.requests%ROWTYPE;
    v_reason text := btrim(COALESCE(p_reason, ''));
BEGIN
    IF p_request_id IS NULL OR p_idempotency_key IS NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = '22023';
    END IF;
    IF length(v_reason) NOT BETWEEN 3 AND 500 THEN
        RAISE EXCEPTION 'INVALID_REASON' USING ERRCODE = '22023';
    END IF;

    SELECT account_id INTO v_uid FROM billing.requests WHERE id = p_request_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'REQUEST_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;

    PERFORM 1 FROM billing.entitlements WHERE account_id = v_uid FOR UPDATE;
    SELECT * INTO STRICT v_q FROM billing.requests WHERE id = p_request_id FOR UPDATE;

    -- SUB-08: Strict conflict check on repeated reject call.
    IF v_q.state = 'REJECTED' THEN
        IF v_q.decision_idem IS DISTINCT FROM p_idempotency_key
           OR v_q.rejection_reason IS DISTINCT FROM v_reason THEN
            RAISE EXCEPTION 'DECISION_CONFLICT' USING ERRCODE = '23505';
        END IF;
        RETURN billing.format_request(v_q);
    END IF;
    IF v_q.state <> 'PENDING' THEN
        RAISE EXCEPTION 'REQUEST_NOT_PENDING' USING ERRCODE = 'P0001';
    END IF;

    UPDATE billing.requests
    SET state = 'REJECTED',
        rejection_reason = v_reason,
        decided_at = clock_timestamp(),
        decided_by = v_owner,
        decision_idem = p_idempotency_key
    WHERE id = v_q.id
    RETURNING * INTO v_q;

    RETURN billing.format_request(v_q);
END;
$$;

-- ---------------------------------------------------------------------------
-- 5. SUB-04: Service-role only helper for recording verified receipt hash
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_record_receipt_verification(
    p_request_id uuid,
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
    IF p_request_id IS NULL OR p_sha256 IS NULL OR p_sha256 !~ '^[0-9a-f]{64}$' THEN
        RAISE EXCEPTION 'INVALID_VERIFICATION_PAYLOAD' USING ERRCODE = '22023';
    END IF;
    UPDATE billing.requests
    SET receipt_sha256 = p_sha256,
        receipt_verified_at = clock_timestamp(),
        receipt_mime_detected = p_mime,
        receipt_size_bytes = p_size_bytes
    WHERE id = p_request_id
    RETURNING * INTO v_q;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'REQUEST_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;
    SELECT count(*)::integer INTO v_dups
    FROM billing.requests
    WHERE receipt_sha256 = p_sha256 AND id <> p_request_id;
    RETURN jsonb_build_object(
        'request_id', v_q.id,
        'sha256', v_q.receipt_sha256,
        'duplicate_count', v_dups,
        'verified_at', v_q.receipt_verified_at
    );
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_record_receipt_verification(uuid, text, text, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.sub_v2_record_receipt_verification(uuid, text, text, integer) TO service_role;

-- ---------------------------------------------------------------------------
-- 6. SUB-12: Harden grant_exemption & revoke_exemption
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

    -- Validate replay payload strictly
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

    -- Validate target exists and matches scope role
    IF v_scope = 'halaqa' THEN
        SELECT EXISTS (SELECT 1 FROM public.halaqas h WHERE h.id = p_target_id) INTO v_target_ok;
    ELSIF v_scope = 'guardian' THEN
        SELECT EXISTS (SELECT 1 FROM public.profiles p WHERE p.id = p_target_id AND p.role::text = 'guardian') INTO v_target_ok;
    ELSIF v_scope = 'student' THEN
        SELECT EXISTS (SELECT 1 FROM public.profiles p WHERE p.id = p_target_id AND p.role::text = 'student') INTO v_target_ok;
    ELSIF v_scope = 'staff' THEN
        SELECT EXISTS (SELECT 1 FROM public.profiles p WHERE p.id = p_target_id AND p.role::text IN ('teacher', 'supervisor', 'admin') AND COALESCE(p.is_platform_owner, false) IS FALSE) INTO v_target_ok;
    END IF;
    IF NOT v_target_ok THEN
        RAISE EXCEPTION 'TARGET_NOT_FOUND_OR_ROLE_MISMATCH' USING ERRCODE = '22023';
    END IF;

    -- Auto-retire already-expired unrevoked exemption for the same (scope, target_id) so renewal succeeds cleanly.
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
    v_now timestamptz := clock_timestamp();
    v_reason text := NULLIF(btrim(COALESCE(p_reason, '')), '');
BEGIN
    IF p_exemption_id IS NULL OR p_idempotency_key IS NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = '22023';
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

    -- Give a clean 7-day trial when a grandfathered account's exemption is revoked for the first time.
    IF v_row.scope IN ('guardian', 'student', 'staff') THEN
        INSERT INTO billing.entitlements (account_id, trial_start, trial_end, updated_at)
        VALUES (v_row.target_id, v_now, v_now + interval '168 hours', v_now)
        ON CONFLICT (account_id) DO NOTHING;
    END IF;

    RETURN billing.format_exemption(v_row);
END;
$$;

-- ---------------------------------------------------------------------------
-- 7. SUB-07: Server-side read-only write gate (RESTRICTIVE + Kill Switch)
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
        WHEN EXISTS (
            SELECT 1 FROM public.profiles p
            WHERE p.id = (SELECT auth.uid())
              AND (COALESCE(p.is_platform_owner, false) = true OR p.role::text = 'observer')
        ) THEN true
        WHEN NOT EXISTS (
            SELECT 1 FROM public.profiles p
            WHERE p.id = (SELECT auth.uid())
              AND p.approval_status = 'approved'
              AND p.active IS TRUE
              AND p.frozen IS FALSE
        ) THEN false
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

-- Attach RESTRICTIVE write-gate policies alongside RC66 assoc_writable (never replacing RC66).
DROP POLICY IF EXISTS sub_v2_write_ins ON public.sessions;
CREATE POLICY sub_v2_write_ins ON public.sessions AS RESTRICTIVE FOR INSERT TO authenticated WITH CHECK (public.sub_v2_can_write());
DROP POLICY IF EXISTS sub_v2_write_upd ON public.sessions;
CREATE POLICY sub_v2_write_upd ON public.sessions AS RESTRICTIVE FOR UPDATE TO authenticated USING (public.sub_v2_can_write()) WITH CHECK (public.sub_v2_can_write());
DROP POLICY IF EXISTS sub_v2_write_del ON public.sessions;
CREATE POLICY sub_v2_write_del ON public.sessions AS RESTRICTIVE FOR DELETE TO authenticated USING (public.sub_v2_can_write());

DROP POLICY IF EXISTS sub_v2_write_ins ON public.attendance_records;
CREATE POLICY sub_v2_write_ins ON public.attendance_records AS RESTRICTIVE FOR INSERT TO authenticated WITH CHECK (public.sub_v2_can_write());
DROP POLICY IF EXISTS sub_v2_write_upd ON public.attendance_records;
CREATE POLICY sub_v2_write_upd ON public.attendance_records AS RESTRICTIVE FOR UPDATE TO authenticated USING (public.sub_v2_can_write()) WITH CHECK (public.sub_v2_can_write());
DROP POLICY IF EXISTS sub_v2_write_del ON public.attendance_records;
CREATE POLICY sub_v2_write_del ON public.attendance_records AS RESTRICTIVE FOR DELETE TO authenticated USING (public.sub_v2_can_write());

DROP POLICY IF EXISTS sub_v2_write_ins ON public.recitation_entries;
CREATE POLICY sub_v2_write_ins ON public.recitation_entries AS RESTRICTIVE FOR INSERT TO authenticated WITH CHECK (public.sub_v2_can_write());
DROP POLICY IF EXISTS sub_v2_write_upd ON public.recitation_entries;
CREATE POLICY sub_v2_write_upd ON public.recitation_entries AS RESTRICTIVE FOR UPDATE TO authenticated USING (public.sub_v2_can_write()) WITH CHECK (public.sub_v2_can_write());
DROP POLICY IF EXISTS sub_v2_write_del ON public.recitation_entries;
CREATE POLICY sub_v2_write_del ON public.recitation_entries AS RESTRICTIVE FOR DELETE TO authenticated USING (public.sub_v2_can_write());

DROP POLICY IF EXISTS sub_v2_write_ins ON public.students;
CREATE POLICY sub_v2_write_ins ON public.students AS RESTRICTIVE FOR INSERT TO authenticated WITH CHECK (public.sub_v2_can_write());
DROP POLICY IF EXISTS sub_v2_write_upd ON public.students;
CREATE POLICY sub_v2_write_upd ON public.students AS RESTRICTIVE FOR UPDATE TO authenticated USING (public.sub_v2_can_write()) WITH CHECK (public.sub_v2_can_write());
DROP POLICY IF EXISTS sub_v2_write_del ON public.students;
CREATE POLICY sub_v2_write_del ON public.students AS RESTRICTIVE FOR DELETE TO authenticated USING (public.sub_v2_can_write());

-- ---------------------------------------------------------------------------
-- 8. SUB-13: Safe PII anonymization RPC preserving immutable financial ledger
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_anonymize_account_pii(
    p_account_id uuid,
    p_reason text DEFAULT 'طلب حذف حساب مع حفظ السجل المالي'
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_owner uuid := billing.require_owner();
    v_p public.profiles%ROWTYPE;
    v_reason text := COALESCE(NULLIF(btrim(COALESCE(p_reason, '')), ''), 'حذف وإخفاء بيانات حساب');
    v_has_financial boolean := false;
BEGIN
    IF p_account_id IS NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = '22023';
    END IF;
    SELECT * INTO v_p FROM public.profiles WHERE id = p_account_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'ACCOUNT_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;
    IF COALESCE(v_p.is_platform_owner, false) THEN
        RAISE EXCEPTION 'CANNOT_ANONYMIZE_OWNER' USING ERRCODE = '42501';
    END IF;

    SELECT EXISTS (SELECT 1 FROM billing.requests WHERE account_id = p_account_id)
        OR EXISTS (SELECT 1 FROM billing.ledger WHERE account_id = p_account_id)
        INTO v_has_financial;

    UPDATE public.profiles
    SET full_name = 'حساب محذوف',
        email = NULL,
        phone = NULL,
        avatar_path = NULL,
        active = false,
        frozen = true,
        frozen_reason = v_reason,
        updated_at = clock_timestamp()
    WHERE id = p_account_id;

    UPDATE billing.fee_exemptions
    SET revoked_at = COALESCE(revoked_at, clock_timestamp()),
        revoked_by = COALESCE(revoked_by, v_owner),
        revoke_reason = COALESCE(revoke_reason, 'account_anonymized')
    WHERE target_id = p_account_id AND revoked_at IS NULL;

    RETURN jsonb_build_object(
        'account_id', p_account_id,
        'anonymized', true,
        'financial_records_preserved', v_has_financial
    );
END;
$$;

REVOKE ALL ON FUNCTION public.sub_v2_anonymize_account_pii(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sub_v2_anonymize_account_pii(uuid, text) TO authenticated;

COMMIT;
