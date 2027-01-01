-- =============================================================================
-- Subscription V2 Payment Methods (Jawwal Pay / PalPay / Bank of Palestine),
-- Editable Support WhatsApp, Sender Info & Clear Exempt Reason Copy
-- =============================================================================
-- Does NOT delete/revoke any of the 36 grandfathered exemptions.
-- Only improves their display reason text to "معفى من الرسوم بأمر من مسؤول النظام".
-- =============================================================================

BEGIN;

-- 1. Payment methods table (owner-managed without releasing a new APK)
CREATE TABLE IF NOT EXISTS billing.payment_methods (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code text NOT NULL UNIQUE CHECK (code ~ '^[a-z0-9_]{2,40}$'),
    kind text NOT NULL CHECK (kind IN ('wallet', 'bank')),
    title_ar text NOT NULL CHECK (length(btrim(title_ar)) BETWEEN 2 AND 80),
    account_name text NOT NULL DEFAULT '' CHECK (length(account_name) <= 120),
    account_value text NOT NULL DEFAULT '' CHECK (length(account_value) <= 120),
    branch_or_note text NOT NULL DEFAULT '' CHECK (length(branch_or_note) <= 240),
    sort_order integer NOT NULL DEFAULT 0,
    enabled boolean NOT NULL DEFAULT true,
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_by uuid NULL
);

ALTER TABLE billing.payment_methods ENABLE ROW LEVEL SECURITY;

-- Seed the 3 launch payment methods (empty account values until owner configures them in-app)
INSERT INTO billing.payment_methods (code, kind, title_ar, account_name, account_value, branch_or_note, sort_order, enabled)
VALUES
    ('jawwal_pay', 'wallet', 'محفظة جوال باي (Jawwal Pay)', '', '', 'حوّل إلى رقم الجوال المسجّل وتأكد من مطابقة اسم المستلم قبل التأكيد.', 1, true),
    ('palpay', 'wallet', 'محفظة بال باي (PalPay)', '', '', 'حوّل إلى رقم المحفظة المسجّل وتأكد من مطابقة اسم المستلم قبل التأكيد.', 2, true),
    ('bank_of_palestine', 'bank', 'بنك فلسطين', '', '', 'حوّل إلى رقم الحساب أو IBAN الموضح وأرفق صورة الإيصال أو رقم المرجع.', 3, true)
ON CONFLICT (code) DO NOTHING;

-- 2. Editable support WhatsApp number on billing.settings
ALTER TABLE billing.settings
    ADD COLUMN IF NOT EXISTS support_whatsapp text NULL;

-- 3. Payment method link & sender info on billing.requests
ALTER TABLE billing.requests
    ADD COLUMN IF NOT EXISTS payment_method_id uuid NULL REFERENCES billing.payment_methods(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS sender_info text NULL;

-- 4. Update grandfathered exemption wording only (all 36 rows & dates stay intact)
UPDATE billing.fee_exemptions
SET reason = 'معفى من الرسوم بأمر من مسؤول النظام'
WHERE revoked_at IS NULL
  AND reason LIKE '%نظام الاشتراك V2%';

-- 5. Helper formatter for payment methods
CREATE OR REPLACE FUNCTION billing.format_payment_method(m billing.payment_methods)
RETURNS jsonb
LANGUAGE sql
IMMUTABLE
AS $$
    SELECT jsonb_build_object(
        'id', m.id,
        'code', m.code,
        'kind', m.kind,
        'title_ar', m.title_ar,
        'account_name', m.account_name,
        'account_value', m.account_value,
        'branch_or_note', m.branch_or_note,
        'sort_order', m.sort_order,
        'enabled', m.enabled,
        'updated_at', m.updated_at
    );
$$;

-- 6. Extend format_request to expose payment_method_id, payment_method_title, sender_info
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
        'payment_method_id', q.payment_method_id,
        'payment_method_title', (SELECT pm.title_ar FROM billing.payment_methods pm WHERE pm.id = q.payment_method_id),
        'sender_info', q.sender_info,
        'status', lower(q.state),
        'note', q.note,
        'rejection_reason', q.rejection_reason,
        'created_at', q.created_at,
        'reviewed_at', q.decided_at
    );
$$;

-- 7. Public (authenticated) read RPC for payer screen
CREATE OR REPLACE FUNCTION public.sub_v2_payment_config()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_uid uuid := (SELECT auth.uid());
    v_methods jsonb := '[]'::jsonb;
    v_whatsapp text := NULL;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'AUTH_REQUIRED' USING ERRCODE = '42501';
    END IF;
    SELECT COALESCE(jsonb_agg(billing.format_payment_method(m) ORDER BY m.sort_order ASC, m.title_ar ASC), '[]'::jsonb)
    INTO v_methods
    FROM billing.payment_methods m
    WHERE m.enabled IS TRUE;

    SELECT NULLIF(btrim(COALESCE(s.support_whatsapp, '')), '')
    INTO v_whatsapp
    FROM billing.settings s
    WHERE s.singleton IS TRUE;

    RETURN jsonb_build_object(
        'payment_methods', v_methods,
        'support_whatsapp', v_whatsapp
    );
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_payment_config() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sub_v2_payment_config() TO authenticated;

-- 8. Owner-only admin RPCs to view/edit payment methods & WhatsApp number
CREATE OR REPLACE FUNCTION public.sub_v2_list_payment_methods_admin()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_methods jsonb := '[]'::jsonb;
    v_whatsapp text := NULL;
BEGIN
    PERFORM billing.require_owner();
    SELECT COALESCE(jsonb_agg(billing.format_payment_method(m) ORDER BY m.sort_order ASC, m.title_ar ASC), '[]'::jsonb)
    INTO v_methods
    FROM billing.payment_methods m;

    SELECT NULLIF(btrim(COALESCE(s.support_whatsapp, '')), '')
    INTO v_whatsapp
    FROM billing.settings s
    WHERE s.singleton IS TRUE;

    RETURN jsonb_build_object(
        'payment_methods', v_methods,
        'support_whatsapp', v_whatsapp
    );
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_list_payment_methods_admin() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sub_v2_list_payment_methods_admin() TO authenticated;

CREATE OR REPLACE FUNCTION public.sub_v2_upsert_payment_method(
    p_code text,
    p_kind text,
    p_title_ar text,
    p_account_name text DEFAULT '',
    p_account_value text DEFAULT '',
    p_branch_or_note text DEFAULT '',
    p_sort_order integer DEFAULT 0,
    p_enabled boolean DEFAULT true
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_owner uuid := billing.require_owner();
    v_code text := lower(btrim(COALESCE(p_code, '')));
    v_kind text := lower(btrim(COALESCE(p_kind, '')));
    v_title text := btrim(COALESCE(p_title_ar, ''));
    v_row billing.payment_methods%ROWTYPE;
BEGIN
    IF v_code !~ '^[a-z0-9_]{2,40}$' THEN
        RAISE EXCEPTION 'INVALID_PAYMENT_METHOD' USING ERRCODE = '22023';
    END IF;
    IF v_kind NOT IN ('wallet', 'bank') THEN
        RAISE EXCEPTION 'INVALID_PAYMENT_METHOD' USING ERRCODE = '22023';
    END IF;
    IF length(v_title) NOT BETWEEN 2 AND 80 THEN
        RAISE EXCEPTION 'INVALID_PAYMENT_METHOD' USING ERRCODE = '22023';
    END IF;

    INSERT INTO billing.payment_methods (
        code, kind, title_ar, account_name, account_value, branch_or_note, sort_order, enabled, updated_at, updated_by
    )
    VALUES (
        v_code,
        v_kind,
        v_title,
        left(btrim(COALESCE(p_account_name, '')), 120),
        left(btrim(COALESCE(p_account_value, '')), 120),
        left(btrim(COALESCE(p_branch_or_note, '')), 240),
        COALESCE(p_sort_order, 0),
        COALESCE(p_enabled, true),
        clock_timestamp(),
        v_owner
    )
    ON CONFLICT (code) DO UPDATE SET
        kind = EXCLUDED.kind,
        title_ar = EXCLUDED.title_ar,
        account_name = EXCLUDED.account_name,
        account_value = EXCLUDED.account_value,
        branch_or_note = EXCLUDED.branch_or_note,
        sort_order = EXCLUDED.sort_order,
        enabled = EXCLUDED.enabled,
        updated_at = clock_timestamp(),
        updated_by = v_owner
    RETURNING * INTO v_row;

    RETURN billing.format_payment_method(v_row);
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_upsert_payment_method(text, text, text, text, text, text, integer, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sub_v2_upsert_payment_method(text, text, text, text, text, text, integer, boolean) TO authenticated;

CREATE OR REPLACE FUNCTION public.sub_v2_set_support_whatsapp(p_whatsapp text DEFAULT NULL)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_clean text := NULLIF(regexp_replace(COALESCE(p_whatsapp, ''), '[^0-9+]', '', 'g'), '');
BEGIN
    PERFORM billing.require_owner();
    IF v_clean IS NOT NULL AND length(v_clean) NOT BETWEEN 7 AND 20 THEN
        RAISE EXCEPTION 'INVALID_WHATSAPP' USING ERRCODE = '22023';
    END IF;
    UPDATE billing.settings
    SET support_whatsapp = v_clean,
        updated_at = clock_timestamp()
    WHERE singleton IS TRUE;
    RETURN jsonb_build_object('support_whatsapp', v_clean);
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_set_support_whatsapp(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sub_v2_set_support_whatsapp(text) TO authenticated;

-- 9. Extend sub_v2_submit_request (drop old 5-arg overload cleanly, add 7-arg with defaults)
DROP FUNCTION IF EXISTS public.sub_v2_submit_request(integer, text, text, text, uuid);

CREATE OR REPLACE FUNCTION public.sub_v2_submit_request(
    p_months integer,
    p_reference_code text DEFAULT NULL,
    p_receipt_object_path text DEFAULT NULL,
    p_note text DEFAULT NULL,
    p_idempotency_key uuid DEFAULT NULL,
    p_payment_method_id uuid DEFAULT NULL,
    p_sender_info text DEFAULT NULL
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
    v_sender text := NULLIF(left(btrim(COALESCE(p_sender_info, '')), 120), '');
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
    IF p_payment_method_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM billing.payment_methods WHERE id = p_payment_method_id AND enabled IS TRUE
    ) THEN
        RAISE EXCEPTION 'INVALID_PAYMENT_METHOD' USING ERRCODE = '22023';
    END IF;
    IF p_receipt_object_path IS NOT NULL THEN
        v_path_pattern := '^' || lower(v_uid::text) || '/' || lower(p_idempotency_key::text) || '/receipt[.](jpg|png|webp)$';
        IF p_receipt_object_path !~ v_path_pattern THEN
            RAISE EXCEPTION 'INVALID_RECEIPT_PATH' USING ERRCODE = '22023';
        END IF;
    END IF;
    IF billing.resolve_account_exemption(v_uid) IS NOT NULL THEN
        RAISE EXCEPTION 'ACCOUNT_EXEMPT' USING ERRCODE = 'P0001';
    END IF;

    INSERT INTO billing.entitlements (account_id, updated_at) VALUES (v_uid, v_now) ON CONFLICT (account_id) DO NOTHING;
    PERFORM 1 FROM billing.entitlements WHERE account_id = v_uid FOR UPDATE;

    SELECT * INTO v_q FROM billing.requests WHERE account_id = v_uid AND idem = p_idempotency_key;
    IF FOUND THEN
        IF v_q.months IS DISTINCT FROM p_months
           OR v_q.submitted_ref IS DISTINCT FROM v_ref
           OR v_q.receipt_path IS DISTINCT FROM p_receipt_object_path
           OR v_q.note IS DISTINCT FROM v_note
           OR v_q.payment_method_id IS DISTINCT FROM p_payment_method_id
           OR v_q.sender_info IS DISTINCT FROM v_sender THEN
            RAISE EXCEPTION 'IDEMPOTENCY_CONFLICT' USING ERRCODE = '23505';
        END IF;
        RETURN billing.format_request(v_q);
    END IF;

    IF p_receipt_object_path IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM storage.objects WHERE bucket_id = 'subscription-receipts' AND name = p_receipt_object_path
    ) THEN
        RAISE EXCEPTION 'RECEIPT_NOT_FOUND' USING ERRCODE = '22023';
    END IF;

    IF EXISTS (SELECT 1 FROM billing.requests WHERE account_id = v_uid AND state = 'PENDING') THEN
        RAISE EXCEPTION 'PENDING_ALREADY_EXISTS' USING ERRCODE = '23505';
    END IF;

    INSERT INTO billing.requests (
        account_id, idem, role_at_request, months, price_minor, submitted_ref, receipt_path, note, payment_method_id, sender_info
    )
    VALUES (
        v_uid, p_idempotency_key, v_role, p_months, billing.price(v_role), v_ref, p_receipt_object_path, v_note, p_payment_method_id, v_sender
    )
    RETURNING * INTO v_q;

    RETURN billing.format_request(v_q);
END;
$$;
REVOKE ALL ON FUNCTION public.sub_v2_submit_request(integer, text, text, text, uuid, uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.sub_v2_submit_request(integer, text, text, text, uuid, uuid, text) TO authenticated;

COMMIT;
