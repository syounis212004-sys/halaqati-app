-- =============================================================================
-- Subscription V2 Live Activation + Account-Based Fee Exemptions
-- =============================================================================
-- Applied after explicit owner authorization (2026-12-31).
-- Business rules enforced server-side:
--   1. Prices (ILS minor units = agorot):
--        admin / teacher / supervisor = 2000 (20 ILS / month)
--        guardian / student           =  500 ( 5 ILS / month)
--        observer / platform owner    =    0 (FREE)
--   2. Existing approved accounts at rollout are grandfathered with an active
--      fee exemption until the platform owner explicitly revokes it.
--   3. New accounts approved after rollout_at automatically receive a 7-day
--      (168h) trial and enter the Subscription V2 flow.
--   4. Independent account policy:
--        - Guardian exemption covers the guardian account only; independent
--          student accounts are evaluated on their own account id.
--        - Halaqa exemption covers teachers assigned to that halaqa and
--          students linked to that halaqa via students.user_id.
--   5. Financial actions are online-only RPCs with UUID idempotency keys,
--      serialized lock order (profile -> entitlement -> request), and strict
--      private storage receipts.
-- =============================================================================

BEGIN;

CREATE SCHEMA IF NOT EXISTS billing;
REVOKE ALL ON SCHEMA billing FROM PUBLIC, anon, authenticated;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS billing.settings (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    rollout_at timestamptz NULL,
    provider_key text NOT NULL DEFAULT 'manual_transfer',
    currency text NOT NULL DEFAULT 'ILS',
    updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO billing.settings (singleton) VALUES (true) ON CONFLICT (singleton) DO NOTHING;

CREATE TABLE IF NOT EXISTS billing.entitlements (
    account_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE RESTRICT,
    trial_start timestamptz NULL,
    trial_end timestamptz NULL,
    transition_start timestamptz NULL,
    transition_end timestamptz NULL,
    paid_start timestamptz NULL,
    paid_end timestamptz NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS billing.requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    idem uuid NOT NULL,
    role_at_request text NOT NULL,
    months integer NOT NULL CHECK (months IN (1, 3, 6, 12)),
    price_minor integer NOT NULL CHECK (price_minor > 0),
    amount_minor integer GENERATED ALWAYS AS (price_minor * months) STORED,
    currency text NOT NULL DEFAULT 'ILS',
    provider_key text NOT NULL DEFAULT 'manual_transfer',
    submitted_ref text NULL,
    verified_ref text NULL,
    receipt_path text NULL,
    note text NULL,
    state text NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'APPROVED', 'REJECTED')),
    rejection_reason text NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    decided_at timestamptz NULL,
    decided_by uuid NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    decision_idem uuid NULL UNIQUE,
    UNIQUE (account_id, idem)
);

CREATE INDEX IF NOT EXISTS idx_billing_requests_account_history
    ON billing.requests (account_id, created_at DESC, id DESC);

CREATE INDEX IF NOT EXISTS idx_billing_requests_pending_queue
    ON billing.requests (created_at DESC, id DESC)
    WHERE state = 'PENDING';

CREATE UNIQUE INDEX IF NOT EXISTS uq_billing_requests_one_pending
    ON billing.requests (account_id)
    WHERE state = 'PENDING';

CREATE TABLE IF NOT EXISTS billing.ledger (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    request_id uuid NOT NULL UNIQUE REFERENCES billing.requests(id) ON DELETE RESTRICT,
    account_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    provider_key text NOT NULL,
    verified_ref text NOT NULL,
    amount_minor integer NOT NULL CHECK (amount_minor > 0),
    currency text NOT NULL DEFAULT 'ILS',
    service_start timestamptz NOT NULL,
    service_end timestamptz NOT NULL,
    note text NULL,
    approved_by uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    approved_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (provider_key, verified_ref),
    CHECK (service_end > service_start)
);

CREATE INDEX IF NOT EXISTS idx_billing_ledger_account
    ON billing.ledger (account_id, approved_at DESC);

CREATE TABLE IF NOT EXISTS billing.fee_exemptions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    scope text NOT NULL CHECK (scope IN ('halaqa', 'student', 'guardian', 'staff')),
    target_id uuid NOT NULL,
    reason text NOT NULL CHECK (length(btrim(reason)) > 0),
    expires_at timestamptz NULL,
    granted_at timestamptz NOT NULL DEFAULT now(),
    granted_by uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    revoked_at timestamptz NULL,
    revoked_by uuid NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    revoke_reason text NULL,
    idempotency_key uuid NOT NULL UNIQUE,
    revoke_idempotency_key uuid NULL UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_billing_fee_exemptions_active_target
    ON billing.fee_exemptions (scope, target_id)
    WHERE revoked_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_billing_fee_exemptions_lookup
    ON billing.fee_exemptions (target_id, scope, revoked_at, expires_at);

CREATE INDEX IF NOT EXISTS idx_billing_fee_exemptions_cursor
    ON billing.fee_exemptions (created_at DESC, id DESC);

ALTER TABLE billing.settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE billing.entitlements ENABLE ROW LEVEL SECURITY;
ALTER TABLE billing.requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE billing.ledger ENABLE ROW LEVEL SECURITY;
ALTER TABLE billing.fee_exemptions ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON ALL TABLES IN SCHEMA billing FROM PUBLIC, anon, authenticated;

-- ---------------------------------------------------------------------------
-- Pure & Helper Functions
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION billing.price(p_role text)
RETURNS integer
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
    SELECT CASE
        WHEN p_role IN ('admin', 'teacher', 'supervisor') THEN 2000
        WHEN p_role IN ('guardian', 'student') THEN 500
        ELSE NULL
    END;
$$;

CREATE OR REPLACE FUNCTION billing.role_label_ar(p_role text)
RETURNS text
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
    SELECT CASE p_role
        WHEN 'admin' THEN 'مسؤول نظام'
        WHEN 'supervisor' THEN 'مشرف'
        WHEN 'teacher' THEN 'محفظ'
        WHEN 'guardian' THEN 'ولي أمر'
        WHEN 'student' THEN 'طالب'
        WHEN 'observer' THEN 'مانح / متابع'
        ELSE p_role
    END;
$$;

CREATE OR REPLACE FUNCTION billing.norm_ref(p_ref text)
RETURNS text
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
    SELECT NULLIF(
        upper(
            regexp_replace(
                translate(btrim(COALESCE(p_ref, '')), '٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹', '01234567890123456789'),
                '[[:space:]]+',
                '',
                'g'
            )
        ),
        ''
    );
$$;

CREATE OR REPLACE FUNCTION billing.valid_ref(p_ref text)
RETURNS boolean
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
    SELECT COALESCE(
        p_ref ~ '^[A-Z0-9][A-Z0-9._/-]{3,79}$'
        AND length(regexp_replace(p_ref, '[^A-Z0-9]', '', 'g')) >= 4,
        false
    );
$$;

CREATE OR REPLACE FUNCTION billing.add_months(p_base timestamptz, p_months integer)
RETURNS timestamptz
LANGUAGE sql
STABLE
SET search_path = ''
AS $$
    SELECT ((p_base AT TIME ZONE 'Asia/Gaza') + make_interval(months => p_months)) AT TIME ZONE 'Asia/Gaza';
$$;

CREATE OR REPLACE FUNCTION billing.is_platform_owner()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.profiles p
        WHERE p.id = (SELECT auth.uid())
          AND COALESCE(p.is_platform_owner, false) = true
          AND p.role::text = 'admin'
          AND p.approval_status = 'approved'
          AND p.active IS TRUE
          AND p.frozen IS FALSE
    );
$$;

CREATE OR REPLACE FUNCTION billing.require_owner()
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_uid uuid := (SELECT auth.uid());
    v_p public.profiles%ROWTYPE;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'OWNER_REQUIRED' USING ERRCODE = '42501';
    END IF;
    SELECT * INTO v_p FROM public.profiles WHERE id = v_uid FOR SHARE;
    IF NOT FOUND
       OR v_p.is_platform_owner IS DISTINCT FROM true
       OR v_p.role::text IS DISTINCT FROM 'admin'
       OR v_p.approval_status IS DISTINCT FROM 'approved'
       OR v_p.active IS DISTINCT FROM true
       OR v_p.frozen IS DISTINCT FROM false
       OR public.is_platform_owner() IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'OWNER_REQUIRED' USING ERRCODE = '42501';
    END IF;
    RETURN v_uid;
END;
$$;

CREATE OR REPLACE FUNCTION billing.require_paid_profile(p_uid uuid)
RETURNS text
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_p public.profiles%ROWTYPE;
BEGIN
    SELECT * INTO v_p FROM public.profiles WHERE id = p_uid FOR SHARE;
    IF NOT FOUND
       OR v_p.approval_status IS DISTINCT FROM 'approved'
       OR v_p.active IS DISTINCT FROM true
       OR v_p.frozen IS DISTINCT FROM false
       OR v_p.is_platform_owner IS DISTINCT FROM false
       OR billing.price(v_p.role::text) IS NULL THEN
        RAISE EXCEPTION 'ACCOUNT_NOT_ELIGIBLE' USING ERRCODE = '42501';
    END IF;
    RETURN v_p.role::text;
END;
$$;

CREATE OR REPLACE FUNCTION billing.resolve_account_exemption(p_account_id uuid)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
    WITH direct_match AS (
        SELECT
            fe.id,
            fe.scope,
            fe.target_id,
            fe.reason,
            fe.expires_at,
            fe.granted_at,
            1 AS priority
        FROM billing.fee_exemptions fe
        WHERE fe.target_id = p_account_id
          AND fe.scope IN ('guardian', 'student', 'staff')
          AND fe.revoked_at IS NULL
          AND (fe.expires_at IS NULL OR fe.expires_at > now())
        ORDER BY fe.granted_at DESC
        LIMIT 1
    ),
    halaqa_match AS (
        SELECT
            fe.id,
            fe.scope,
            fe.target_id,
            fe.reason,
            fe.expires_at,
            fe.granted_at,
            2 AS priority
        FROM billing.fee_exemptions fe
        WHERE fe.scope = 'halaqa'
          AND fe.revoked_at IS NULL
          AND (fe.expires_at IS NULL OR fe.expires_at > now())
          AND (
              EXISTS (
                  SELECT 1
                  FROM public.halaqa_teachers ht
                  WHERE ht.halaqa_id = fe.target_id
                    AND ht.teacher_id = p_account_id
              )
              OR EXISTS (
                  SELECT 1
                  FROM public.students s
                  WHERE s.user_id = p_account_id
                    AND s.halaqa_id = fe.target_id
              )
          )
        ORDER BY fe.granted_at DESC
        LIMIT 1
    ),
    best AS (
        SELECT * FROM direct_match
        UNION ALL
        SELECT * FROM halaqa_match
        ORDER BY priority ASC
        LIMIT 1
    )
    SELECT CASE
        WHEN EXISTS (SELECT 1 FROM best) THEN (
            SELECT jsonb_build_object(
                'id', b.id,
                'scope', b.scope,
                'target_id', b.target_id,
                'reason', b.reason,
                'expires_at', b.expires_at,
                'granted_at', b.granted_at
            )
            FROM best b
        )
        ELSE NULL
    END;
$$;

CREATE OR REPLACE FUNCTION billing.target_label(p_scope text, p_target_id uuid)
RETURNS text
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
    SELECT CASE
        WHEN p_scope = 'halaqa' THEN COALESCE((SELECT h.name FROM public.halaqas h WHERE h.id = p_target_id), p_target_id::text)
        ELSE COALESCE((SELECT p.full_name FROM public.profiles p WHERE p.id = p_target_id), p_target_id::text)
    END;
$$;

CREATE OR REPLACE FUNCTION billing.state_at(
    p_now timestamptz,
    t_start timestamptz,
    t_end timestamptz,
    x_start timestamptz,
    x_end timestamptz,
    p_start timestamptz,
    p_end timestamptz
)
RETURNS text
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
    SELECT CASE
        WHEN p_start IS NOT NULL AND p_end IS NOT NULL AND p_now >= p_start AND p_now < p_end THEN 'active'
        WHEN t_start IS NOT NULL AND t_end IS NOT NULL AND p_now >= t_start AND p_now < t_end THEN 'trial'
        WHEN x_start IS NOT NULL AND x_end IS NOT NULL AND p_now >= x_start AND p_now < x_end THEN 'transition'
        ELSE 'expired'
    END;
$$;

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
        'status', lower(q.state),
        'note', q.note,
        'rejection_reason', q.rejection_reason,
        'created_at', q.created_at,
        'reviewed_at', q.decided_at
    );
$$;

CREATE OR REPLACE FUNCTION billing.format_exemption(fe billing.fee_exemptions)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
    SELECT jsonb_build_object(
        'id', fe.id,
        'scope', fe.scope,
        'target_id', fe.target_id,
        'target_label', billing.target_label(fe.scope, fe.target_id),
        'reason', fe.reason,
        'expires_at', fe.expires_at,
        'granted_at', fe.granted_at,
        'granted_by', fe.granted_by,
        'revoked_at', fe.revoked_at
    );
$$;

-- Provision 7-day trial automatically for NEW approved accounts after rollout_at.
CREATE OR REPLACE FUNCTION billing.on_profile_eligible()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_rollout timestamptz;
    v_now timestamptz := clock_timestamp();
BEGIN
    SELECT rollout_at INTO v_rollout FROM billing.settings WHERE singleton;
    IF v_rollout IS NOT NULL
       AND NEW.approval_status = 'approved'
       AND NEW.active IS TRUE
       AND NEW.frozen IS FALSE
       AND COALESCE(NEW.is_platform_owner, false) IS FALSE
       AND billing.price(NEW.role::text) IS NOT NULL THEN
        INSERT INTO billing.entitlements (account_id, trial_start, trial_end, updated_at)
        VALUES (NEW.id, v_now, v_now + interval '168 hours', v_now)
        ON CONFLICT (account_id) DO NOTHING;
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_sub_v2_profile_eligibility ON public.profiles;
CREATE TRIGGER trg_sub_v2_profile_eligibility
    AFTER INSERT OR UPDATE OF approval_status, active, frozen, role, is_platform_owner
    ON public.profiles
    FOR EACH ROW
    EXECUTE FUNCTION billing.on_profile_eligible();

-- ---------------------------------------------------------------------------
-- Public RPCs
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.sub_v2_is_owner()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
    SELECT billing.is_platform_owner();
$$;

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
    v_now timestamptz := clock_timestamp();
    v_exemption jsonb;
    v_pending_id uuid;
    v_state text;
    v_active_until timestamptz;
    v_days integer;
    v_price integer;
    v_quotes jsonb;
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

    SELECT q.id INTO v_pending_id
    FROM billing.requests q
    WHERE q.account_id = v_uid AND q.state = 'PENDING'
    LIMIT 1;

    SELECT * INTO v_e FROM billing.entitlements WHERE account_id = v_uid;

    IF COALESCE(v_p.is_platform_owner, false) OR v_p.role::text = 'observer' THEN
        v_state := 'exempt';
        v_exemption := COALESCE(v_exemption, jsonb_build_object(
            'scope', CASE WHEN v_p.role::text = 'observer' THEN 'guardian' ELSE 'staff' END,
            'reason', CASE WHEN v_p.role::text = 'observer' THEN 'حساب مانح / متابع — مجاني بالكامل' ELSE 'مالك المنصة' END,
            'expires_at', NULL
        ));
    ELSIF v_exemption IS NOT NULL THEN
        v_state := 'exempt';
        v_active_until := NULLIF(v_exemption->>'expires_at', '')::timestamptz;
    ELSIF FOUND THEN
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
        IF v_pending_id IS NOT NULL THEN
            v_state := 'pending';
        ELSE
            v_state := 'expired';
        END IF;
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
        'exemption_scope', v_exemption->>'scope',
        'exemption_reason', v_exemption->>'reason',
        'exemption_expires_at', v_exemption->>'expires_at',
        'pending_request_id', v_pending_id,
        'quotes', v_quotes,
        'server_updated_at', v_now
    );
END;
$$;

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
    IF p_receipt_object_path IS NOT NULL
       AND p_receipt_object_path !~ ('^' || v_uid::text || '/[0-9a-f-]{36}/receipt\.(jpg|png|webp)$') THEN
        RAISE EXCEPTION 'INVALID_RECEIPT_PATH' USING ERRCODE = '22023';
    END IF;

    -- Prevent paying while actively exempt.
    IF billing.resolve_account_exemption(v_uid) IS NOT NULL THEN
        RAISE EXCEPTION 'ACCOUNT_EXEMPT' USING ERRCODE = 'P0001';
    END IF;

    -- Ensure entitlement exists and lock it to serialize concurrent submissions.
    INSERT INTO billing.entitlements (account_id, updated_at)
    VALUES (v_uid, v_now)
    ON CONFLICT (account_id) DO NOTHING;
    PERFORM 1 FROM billing.entitlements WHERE account_id = v_uid FOR UPDATE;

    SELECT * INTO v_q FROM billing.requests WHERE account_id = v_uid AND idem = p_idempotency_key;
    IF FOUND THEN
        IF v_q.months IS DISTINCT FROM p_months
           OR v_q.submitted_ref IS DISTINCT FROM v_ref
           OR v_q.receipt_path IS DISTINCT FROM p_receipt_object_path THEN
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

CREATE OR REPLACE FUNCTION public.sub_v2_history(
    p_limit integer DEFAULT 20,
    p_cursor_created_at timestamptz DEFAULT NULL,
    p_cursor_id uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_uid uuid := (SELECT auth.uid());
    v_lim integer := GREATEST(1, LEAST(COALESCE(p_limit, 20), 100));
    v_items jsonb := '[]'::jsonb;
    v_next jsonb := NULL;
    v_last_at timestamptz;
    v_last_id uuid;
    v_cnt integer := 0;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'AUTH_REQUIRED' USING ERRCODE = '42501';
    END IF;
    IF (p_cursor_created_at IS NULL) <> (p_cursor_id IS NULL) THEN
        RAISE EXCEPTION 'INVALID_CURSOR' USING ERRCODE = '22023';
    END IF;

    WITH page AS (
        SELECT q.*
        FROM billing.requests q
        WHERE q.account_id = v_uid
          AND (p_cursor_created_at IS NULL OR (q.created_at, q.id) < (p_cursor_created_at, p_cursor_id))
        ORDER BY q.created_at DESC, q.id DESC
        LIMIT v_lim + 1
    ),
    trimmed AS (
        SELECT * FROM page ORDER BY created_at DESC, id DESC LIMIT v_lim
    )
    SELECT
        COALESCE(jsonb_agg(billing.format_request(t) ORDER BY t.created_at DESC, t.id DESC), '[]'::jsonb),
        (SELECT count(*)::integer FROM page),
        (SELECT created_at FROM trimmed ORDER BY created_at ASC, id ASC LIMIT 1),
        (SELECT id FROM trimmed ORDER BY created_at ASC, id ASC LIMIT 1)
    INTO v_items, v_cnt, v_last_at, v_last_id
    FROM trimmed t;

    IF v_cnt > v_lim AND v_last_at IS NOT NULL THEN
        v_next := jsonb_build_object('created_at', v_last_at, 'id', v_last_id);
    END IF;

    RETURN jsonb_build_object('items', v_items, 'next_cursor', v_next);
END;
$$;

CREATE OR REPLACE FUNCTION public.sub_v2_pending_requests(
    p_limit integer DEFAULT 30,
    p_cursor_created_at timestamptz DEFAULT NULL,
    p_cursor_id uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_lim integer := GREATEST(1, LEAST(COALESCE(p_limit, 30), 100));
    v_items jsonb := '[]'::jsonb;
    v_next jsonb := NULL;
    v_last_at timestamptz;
    v_last_id uuid;
    v_cnt integer := 0;
BEGIN
    PERFORM billing.require_owner();
    IF (p_cursor_created_at IS NULL) <> (p_cursor_id IS NULL) THEN
        RAISE EXCEPTION 'INVALID_CURSOR' USING ERRCODE = '22023';
    END IF;

    WITH page AS (
        SELECT q.*
        FROM billing.requests q
        WHERE q.state = 'PENDING'
          AND (p_cursor_created_at IS NULL OR (q.created_at, q.id) < (p_cursor_created_at, p_cursor_id))
        ORDER BY q.created_at DESC, q.id DESC
        LIMIT v_lim + 1
    ),
    trimmed AS (
        SELECT * FROM page ORDER BY created_at DESC, id DESC LIMIT v_lim
    )
    SELECT
        COALESCE(jsonb_agg(billing.format_request(t) ORDER BY t.created_at DESC, t.id DESC), '[]'::jsonb),
        (SELECT count(*)::integer FROM page),
        (SELECT created_at FROM trimmed ORDER BY created_at ASC, id ASC LIMIT 1),
        (SELECT id FROM trimmed ORDER BY created_at ASC, id ASC LIMIT 1)
    INTO v_items, v_cnt, v_last_at, v_last_id
    FROM trimmed t;

    IF v_cnt > v_lim AND v_last_at IS NOT NULL THEN
        v_next := jsonb_build_object('created_at', v_last_at, 'id', v_last_id);
    END IF;

    RETURN jsonb_build_object('items', v_items, 'next_cursor', v_next);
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

    -- Lock order: profile -> entitlement -> request.
    v_role_now := billing.require_paid_profile(v_uid);
    INSERT INTO billing.entitlements (account_id, updated_at)
    VALUES (v_uid, v_now)
    ON CONFLICT (account_id) DO NOTHING;
    SELECT * INTO STRICT v_e FROM billing.entitlements WHERE account_id = v_uid FOR UPDATE;
    SELECT * INTO STRICT v_q FROM billing.requests WHERE id = p_request_id FOR UPDATE;

    IF v_q.state = 'APPROVED' THEN
        RETURN billing.format_request(v_q);
    END IF;
    IF v_q.state <> 'PENDING' THEN
        RAISE EXCEPTION 'REQUEST_NOT_PENDING' USING ERRCODE = 'P0001';
    END IF;
    IF v_role_now <> v_q.role_at_request THEN
        RAISE EXCEPTION 'ROLE_CHANGED' USING ERRCODE = 'P0001';
    END IF;
    IF p_received_minor IS DISTINCT FROM v_q.amount_minor THEN
        RAISE EXCEPTION 'AMOUNT_MISMATCH' USING ERRCODE = '22023';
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

    IF v_q.state = 'REJECTED' AND (v_q.decision_idem = p_idempotency_key OR v_q.rejection_reason = v_reason) THEN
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

CREATE OR REPLACE FUNCTION public.sub_v2_list_exemptions(
    p_scope text DEFAULT NULL,
    p_include_revoked boolean DEFAULT false,
    p_limit integer DEFAULT 50,
    p_cursor_created_at timestamptz DEFAULT NULL,
    p_cursor_id uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_scope text := NULLIF(lower(btrim(COALESCE(p_scope, ''))), '');
    v_lim integer := GREATEST(1, LEAST(COALESCE(p_limit, 50), 100));
    v_items jsonb := '[]'::jsonb;
    v_next jsonb := NULL;
    v_last_at timestamptz;
    v_last_id uuid;
    v_cnt integer := 0;
BEGIN
    PERFORM billing.require_owner();
    IF v_scope IS NOT NULL AND v_scope NOT IN ('halaqa', 'student', 'guardian', 'staff') THEN
        RAISE EXCEPTION 'INVALID_SCOPE' USING ERRCODE = '22023';
    END IF;
    IF (p_cursor_created_at IS NULL) <> (p_cursor_id IS NULL) THEN
        RAISE EXCEPTION 'INVALID_CURSOR' USING ERRCODE = '22023';
    END IF;

    WITH page AS (
        SELECT fe.*
        FROM billing.fee_exemptions fe
        WHERE (v_scope IS NULL OR fe.scope = v_scope)
          AND (COALESCE(p_include_revoked, false) OR fe.revoked_at IS NULL)
          AND (p_cursor_created_at IS NULL OR (fe.created_at, fe.id) < (p_cursor_created_at, p_cursor_id))
        ORDER BY fe.created_at DESC, fe.id DESC
        LIMIT v_lim + 1
    ),
    trimmed AS (
        SELECT * FROM page ORDER BY created_at DESC, id DESC LIMIT v_lim
    )
    SELECT
        COALESCE(jsonb_agg(billing.format_exemption(t) ORDER BY t.created_at DESC, t.id DESC), '[]'::jsonb),
        (SELECT count(*)::integer FROM page),
        (SELECT created_at FROM trimmed ORDER BY created_at ASC, id ASC LIMIT 1),
        (SELECT id FROM trimmed ORDER BY created_at ASC, id ASC LIMIT 1)
    INTO v_items, v_cnt, v_last_at, v_last_id
    FROM trimmed t;

    IF v_cnt > v_lim AND v_last_at IS NOT NULL THEN
        v_next := jsonb_build_object('created_at', v_last_at, 'id', v_last_id);
    END IF;

    RETURN jsonb_build_object('items', v_items, 'next_cursor', v_next);
END;
$$;

CREATE OR REPLACE FUNCTION public.sub_v2_search_exemption_targets(
    p_scope text,
    p_query text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_scope text := lower(btrim(COALESCE(p_scope, '')));
    v_q text := '%' || btrim(COALESCE(p_query, '')) || '%';
    v_items jsonb := '[]'::jsonb;
BEGIN
    PERFORM billing.require_owner();
    IF v_scope = 'halaqa' THEN
        SELECT COALESCE(jsonb_agg(jsonb_build_object('id', h.id, 'label', h.name, 'subtitle', 'حلقة') ORDER BY h.name), '[]'::jsonb)
        INTO v_items
        FROM (
            SELECT id, name FROM public.halaqas
            WHERE active IS TRUE AND (btrim(COALESCE(p_query, '')) = '' OR name ILIKE v_q)
            ORDER BY name LIMIT 30
        ) h;
    ELSIF v_scope IN ('guardian', 'student', 'staff') THEN
        SELECT COALESCE(jsonb_agg(jsonb_build_object(
            'id', p.id,
            'label', p.full_name,
            'subtitle', billing.role_label_ar(p.role::text) || COALESCE(' · ' || NULLIF(p.email, ''), '')
        ) ORDER BY p.full_name), '[]'::jsonb)
        INTO v_items
        FROM (
            SELECT id, full_name, role, email FROM public.profiles
            WHERE (
                (v_scope = 'guardian' AND role::text = 'guardian')
                OR (v_scope = 'student' AND role::text = 'student')
                OR (v_scope = 'staff' AND role::text IN ('teacher', 'supervisor', 'admin'))
            )
              AND COALESCE(is_platform_owner, false) IS FALSE
              AND (btrim(COALESCE(p_query, '')) = '' OR full_name ILIKE v_q OR COALESCE(email, '') ILIKE v_q)
            ORDER BY full_name LIMIT 30
        ) p;
    ELSE
        RAISE EXCEPTION 'INVALID_SCOPE' USING ERRCODE = '22023';
    END IF;
    RETURN v_items;
END;
$$;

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

    SELECT * INTO v_row FROM billing.fee_exemptions WHERE idempotency_key = p_idempotency_key;
    IF FOUND THEN
        RETURN billing.format_exemption(v_row);
    END IF;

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
BEGIN
    IF p_exemption_id IS NULL OR p_idempotency_key IS NULL THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = '22023';
    END IF;

    SELECT * INTO v_row FROM billing.fee_exemptions WHERE revoke_idempotency_key = p_idempotency_key;
    IF FOUND THEN
        RETURN billing.format_exemption(v_row);
    END IF;

    UPDATE billing.fee_exemptions
    SET revoked_at = COALESCE(revoked_at, v_now),
        revoked_by = COALESCE(revoked_by, v_actor),
        revoke_reason = COALESCE(NULLIF(btrim(COALESCE(p_reason, '')), ''), revoke_reason),
        revoke_idempotency_key = COALESCE(revoke_idempotency_key, p_idempotency_key)
    WHERE id = p_exemption_id
    RETURNING * INTO v_row;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'EXEMPTION_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;

    -- Give a clean 7-day onboarding trial when a grandfathered account's exemption is revoked for the first time.
    IF v_row.scope IN ('guardian', 'student', 'staff') THEN
        INSERT INTO billing.entitlements (account_id, trial_start, trial_end, updated_at)
        VALUES (v_row.target_id, v_now, v_now + interval '168 hours', v_now)
        ON CONFLICT (account_id) DO NOTHING;
    END IF;

    RETURN billing.format_exemption(v_row);
END;
$$;

-- ---------------------------------------------------------------------------
-- Storage Bucket for Manual Transfer Receipts (Private, Owner/Self RLS)
-- ---------------------------------------------------------------------------
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES ('subscription-receipts', 'subscription-receipts', false, 5242880, ARRAY['image/jpeg', 'image/png', 'image/webp'])
ON CONFLICT (id) DO NOTHING;

CREATE OR REPLACE FUNCTION public.sub_v2_can_upload_receipt(p_name text)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, billing, public, pg_temp
AS $$
DECLARE
    v_uid uuid := (SELECT auth.uid());
BEGIN
    IF v_uid IS NULL OR p_name IS NULL
       OR p_name !~ ('^' || v_uid::text || '/[0-9a-f-]{36}/receipt\.(jpg|png|webp)$') THEN
        RETURN false;
    END IF;
    PERFORM billing.require_paid_profile(v_uid);
    RETURN billing.resolve_account_exemption(v_uid) IS NULL
       AND NOT EXISTS (SELECT 1 FROM billing.requests WHERE account_id = v_uid AND receipt_path = p_name);
EXCEPTION WHEN insufficient_privilege THEN
    RETURN false;
END;
$$;

DROP POLICY IF EXISTS sub_v2_receipt_insert ON storage.objects;
CREATE POLICY sub_v2_receipt_insert ON storage.objects
    FOR INSERT TO authenticated
    WITH CHECK (bucket_id = 'subscription-receipts' AND public.sub_v2_can_upload_receipt(name));

DROP POLICY IF EXISTS sub_v2_receipt_select ON storage.objects;
CREATE POLICY sub_v2_receipt_select ON storage.objects
    FOR SELECT TO authenticated
    USING (
        bucket_id = 'subscription-receipts'
        AND (split_part(name, '/', 1) = (SELECT auth.uid())::text OR billing.is_platform_owner())
    );

-- ---------------------------------------------------------------------------
-- Strict Function Privileges
-- ---------------------------------------------------------------------------
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA billing FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION
    public.sub_v2_is_owner(),
    public.sub_v2_status(),
    public.sub_v2_submit_request(integer, text, text, text, uuid),
    public.sub_v2_history(integer, timestamptz, uuid),
    public.sub_v2_pending_requests(integer, timestamptz, uuid),
    public.sub_v2_approve_request(uuid, text, integer, text, uuid),
    public.sub_v2_reject_request(uuid, text, uuid),
    public.sub_v2_list_exemptions(text, boolean, integer, timestamptz, uuid),
    public.sub_v2_search_exemption_targets(text, text),
    public.grant_exemption(text, uuid, text, timestamptz, uuid),
    public.revoke_exemption(uuid, text, uuid),
    public.sub_v2_can_upload_receipt(text)
FROM PUBLIC, anon, authenticated;

GRANT EXECUTE ON FUNCTION
    public.sub_v2_is_owner(),
    public.sub_v2_status(),
    public.sub_v2_submit_request(integer, text, text, text, uuid),
    public.sub_v2_history(integer, timestamptz, uuid),
    public.sub_v2_pending_requests(integer, timestamptz, uuid),
    public.sub_v2_approve_request(uuid, text, integer, text, uuid),
    public.sub_v2_reject_request(uuid, text, uuid),
    public.sub_v2_list_exemptions(text, boolean, integer, timestamptz, uuid),
    public.sub_v2_search_exemption_targets(text, text),
    public.grant_exemption(text, uuid, text, timestamptz, uuid),
    public.revoke_exemption(uuid, text, uuid),
    public.sub_v2_can_upload_receipt(text)
TO authenticated;

-- ---------------------------------------------------------------------------
-- Activate Rollout + Grandfather ALL Existing Approved Paid-Role Users
-- ---------------------------------------------------------------------------
DO $$
DECLARE
    v_owner uuid;
    v_now timestamptz := clock_timestamp();
BEGIN
    SELECT id INTO v_owner
    FROM public.profiles
    WHERE COALESCE(is_platform_owner, false) = true AND role::text = 'admin'
    ORDER BY created_at ASC
    LIMIT 1;

    IF v_owner IS NULL THEN
        RAISE EXCEPTION 'Platform owner profile not found; aborting grandfather exemption backfill';
    END IF;

    -- Grandfather all currently existing approved paid-role accounts.
    INSERT INTO billing.fee_exemptions (scope, target_id, reason, expires_at, granted_by, idempotency_key)
    SELECT
        CASE p.role::text
            WHEN 'guardian' THEN 'guardian'
            WHEN 'student' THEN 'student'
            ELSE 'staff'
        END,
        p.id,
        'مستخدم حالي — إعفاء تلقائي عند إطلاق نظام الاشتراك V2',
        NULL,
        v_owner,
        gen_random_uuid()
    FROM public.profiles p
    WHERE p.approval_status = 'approved'
      AND COALESCE(p.is_platform_owner, false) = false
      AND billing.price(p.role::text) IS NOT NULL
    ON CONFLICT (scope, target_id) WHERE revoked_at IS NULL DO NOTHING;

    UPDATE billing.settings
    SET rollout_at = COALESCE(rollout_at, v_now),
        updated_at = v_now
    WHERE singleton;
END;
$$;

COMMIT;
