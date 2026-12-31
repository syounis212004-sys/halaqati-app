-- =============================================================================
-- DRAFT — NOT FOR PRODUCTION WITHOUT STAGING VERIFICATION
-- =============================================================================
-- Subscription V2: Account-based Fee Exemptions (private billing schema)
-- Do NOT apply directly to production. Review and run on staging first.
--
-- Confirmed product policy:
--   1. Student accounts are INDEPENDENT (own account, own exemption/subscription).
--   2. Guardian exemption covers the guardian account (and linked-child views
--      under it) WITHOUT altering any independent student account's status.
--   3. Halaqa exemption exempts that halaqa's scope.
--   4. Resolution precedence in resolve_account_exemption(account_id):
--        a) Direct active account exemption (guardian / student)
--        b) Active halaqa exemption linked to that account
--        c) Otherwise NULL
-- =============================================================================

BEGIN;

CREATE SCHEMA IF NOT EXISTS billing;
REVOKE ALL ON SCHEMA billing FROM PUBLIC, anon;
GRANT USAGE ON SCHEMA billing TO authenticated;

CREATE TABLE IF NOT EXISTS billing.fee_exemptions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    scope text NOT NULL CHECK (scope IN ('halaqa', 'student', 'guardian')),
    target_id uuid NOT NULL,
    reason text NOT NULL CHECK (length(btrim(reason)) > 0),
    expires_at timestamptz NULL,
    granted_at timestamptz NOT NULL DEFAULT now(),
    granted_by uuid NOT NULL REFERENCES auth.users(id),
    revoked_at timestamptz NULL,
    revoked_by uuid NULL REFERENCES auth.users(id),
    revoke_reason text NULL,
    idempotency_key uuid NOT NULL UNIQUE,
    revoke_idempotency_key uuid NULL UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now()
);

-- At most one active (unrevoked) exemption per (scope, target_id).
CREATE UNIQUE INDEX IF NOT EXISTS uq_billing_fee_exemptions_active_target
    ON billing.fee_exemptions (scope, target_id)
    WHERE revoked_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_billing_fee_exemptions_lookup
    ON billing.fee_exemptions (target_id, scope, revoked_at, expires_at);

CREATE INDEX IF NOT EXISTS idx_billing_fee_exemptions_cursor
    ON billing.fee_exemptions (created_at DESC, id DESC);

ALTER TABLE billing.fee_exemptions ENABLE ROW LEVEL SECURITY;

-- Table is private; all access goes through vetted owner-only RPCs or helper functions.
REVOKE ALL ON TABLE billing.fee_exemptions FROM PUBLIC, anon, authenticated;

-- Internal helper: checks platform owner flag on public.profiles.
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
    );
$$;

REVOKE ALL ON FUNCTION billing.is_platform_owner() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION billing.is_platform_owner() TO authenticated;

-- Authoritative exemption resolver.
-- Precedence:
--   1. Direct active account exemption (guardian/student/teacher account id).
--      NOTE: A guardian's exemption only matches the guardian's own account_id
--      and never propagates to an independent student account.
--   2. Active halaqa exemption for a halaqa linked to that account.
--   3. Otherwise NULL.
-- STAGING CHECK: Verify column names on public.halaqa_teachers / public.students
-- against the target staging schema before promoting.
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
          AND fe.scope IN ('guardian', 'student')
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

REVOKE ALL ON FUNCTION billing.resolve_account_exemption(uuid) FROM PUBLIC, anon;

-- Owner-only RPC: grant a fee exemption with UUID idempotency.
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
    v_actor uuid := (SELECT auth.uid());
    v_row billing.fee_exemptions%ROWTYPE;
BEGIN
    IF NOT billing.is_platform_owner() THEN
        RAISE EXCEPTION 'Only the platform owner can grant fee exemptions'
            USING ERRCODE = '42501';
    END IF;

    IF v_scope NOT IN ('halaqa', 'student', 'guardian') THEN
        RAISE EXCEPTION 'Invalid exemption scope: %', p_scope
            USING ERRCODE = '22023';
    END IF;

    IF p_target_id IS NULL THEN
        RAISE EXCEPTION 'target_id is required'
            USING ERRCODE = '22023';
    END IF;

    IF v_reason = '' THEN
        RAISE EXCEPTION 'reason is required'
            USING ERRCODE = '22023';
    END IF;

    IF p_idempotency_key IS NULL THEN
        RAISE EXCEPTION 'idempotency_key is required'
            USING ERRCODE = '22023';
    END IF;

    IF p_expires_at IS NOT NULL AND p_expires_at <= now() THEN
        RAISE EXCEPTION 'expires_at must be in the future'
            USING ERRCODE = '22023';
    END IF;

    -- Replay existing result for idempotent retries.
    SELECT * INTO v_row
    FROM billing.fee_exemptions
    WHERE idempotency_key = p_idempotency_key;

    IF FOUND THEN
        RETURN jsonb_build_object(
            'id', v_row.id,
            'scope', v_row.scope,
            'target_id', v_row.target_id,
            'target_label', v_row.target_id::text,
            'reason', v_row.reason,
            'expires_at', v_row.expires_at,
            'granted_at', v_row.granted_at,
            'granted_by', v_row.granted_by,
            'revoked_at', v_row.revoked_at
        );
    END IF;

    INSERT INTO billing.fee_exemptions (
        scope,
        target_id,
        reason,
        expires_at,
        granted_by,
        idempotency_key
    )
    VALUES (
        v_scope,
        p_target_id,
        v_reason,
        p_expires_at,
        v_actor,
        p_idempotency_key
    )
    RETURNING * INTO v_row;

    RETURN jsonb_build_object(
        'id', v_row.id,
        'scope', v_row.scope,
        'target_id', v_row.target_id,
        'target_label', v_row.target_id::text,
        'reason', v_row.reason,
        'expires_at', v_row.expires_at,
        'granted_at', v_row.granted_at,
        'granted_by', v_row.granted_by,
        'revoked_at', v_row.revoked_at
    );
END;
$$;

REVOKE ALL ON FUNCTION public.grant_exemption(text, uuid, text, timestamptz, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.grant_exemption(text, uuid, text, timestamptz, uuid) TO authenticated;

-- Owner-only RPC: revoke an active fee exemption with UUID idempotency.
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
    v_actor uuid := (SELECT auth.uid());
    v_row billing.fee_exemptions%ROWTYPE;
BEGIN
    IF NOT billing.is_platform_owner() THEN
        RAISE EXCEPTION 'Only the platform owner can revoke fee exemptions'
            USING ERRCODE = '42501';
    END IF;

    IF p_exemption_id IS NULL THEN
        RAISE EXCEPTION 'exemption_id is required'
            USING ERRCODE = '22023';
    END IF;

    IF p_idempotency_key IS NULL THEN
        RAISE EXCEPTION 'idempotency_key is required'
            USING ERRCODE = '22023';
    END IF;

    SELECT * INTO v_row
    FROM billing.fee_exemptions
    WHERE revoke_idempotency_key = p_idempotency_key;

    IF FOUND THEN
        RETURN jsonb_build_object(
            'id', v_row.id,
            'scope', v_row.scope,
            'target_id', v_row.target_id,
            'target_label', v_row.target_id::text,
            'reason', v_row.reason,
            'expires_at', v_row.expires_at,
            'granted_at', v_row.granted_at,
            'granted_by', v_row.granted_by,
            'revoked_at', v_row.revoked_at
        );
    END IF;

    UPDATE billing.fee_exemptions
    SET revoked_at = COALESCE(revoked_at, now()),
        revoked_by = COALESCE(revoked_by, v_actor),
        revoke_reason = COALESCE(NULLIF(btrim(COALESCE(p_reason, '')), ''), revoke_reason),
        revoke_idempotency_key = COALESCE(revoke_idempotency_key, p_idempotency_key)
    WHERE id = p_exemption_id
    RETURNING * INTO v_row;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Exemption not found: %', p_exemption_id
            USING ERRCODE = 'P0002';
    END IF;

    RETURN jsonb_build_object(
        'id', v_row.id,
        'scope', v_row.scope,
        'target_id', v_row.target_id,
        'target_label', v_row.target_id::text,
        'reason', v_row.reason,
        'expires_at', v_row.expires_at,
        'granted_at', v_row.granted_at,
        'granted_by', v_row.granted_by,
        'revoked_at', v_row.revoked_at
    );
END;
$$;

REVOKE ALL ON FUNCTION public.revoke_exemption(uuid, text, uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.revoke_exemption(uuid, text, uuid) TO authenticated;

COMMIT;
