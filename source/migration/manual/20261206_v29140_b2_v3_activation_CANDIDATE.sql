-- Halaqati v2.91.40 | Manual Supabase B2 (Protocol 3) Activation Candidate
-- DO NOT re-apply A12-R2, B1, or B2; this script verifies they are already
-- installed, then exposes public.rc_mobile_delta_v3 backed by
-- rc_internal.b2_mobile_delta_v3 while keeping V2, Competition V2, and B1 intact.
-- Execute manually in Supabase SQL Editor ONLY after Android 2.91.40 is verified.

BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

DO $preflight$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.profiles'::regclass
      AND conname = 'a12_platform_owner_not_frozen'
      AND convalidated
  ) THEN
    RAISE EXCEPTION 'Preflight failed: A12-R2 owner guard is not installed';
  END IF;

  IF to_regclass('rc_internal.b1_shadow_config') IS NULL
     OR to_regclass('rc_internal.b1_scope_counters') IS NULL THEN
    RAISE EXCEPTION 'Preflight failed: B1 dormant tables are not installed';
  END IF;

  IF to_regprocedure('rc_internal.b2_mobile_delta_v3(text,text,date,date)') IS NULL THEN
    RAISE EXCEPTION 'Preflight failed: B2 dormant function rc_internal.b2_mobile_delta_v3 is not installed';
  END IF;
END $preflight$;

-- Expose the STABLE SECURITY INVOKER B2 engine through the public RPC wrapper
-- while keeping anon/PUBLIC/service_role execute privileges revoked.
GRANT USAGE ON SCHEMA rc_internal TO authenticated;
REVOKE ALL ON FUNCTION rc_internal.b2_mobile_delta_v3(text, text, date, date)
  FROM PUBLIC, anon, service_role;
GRANT EXECUTE ON FUNCTION rc_internal.b2_mobile_delta_v3(text, text, date, date)
  TO authenticated;

CREATE OR REPLACE FUNCTION public.rc_mobile_delta_v3(
  p_dataset text,
  p_cursor text DEFAULT NULL,
  p_from date DEFAULT NULL,
  p_to date DEFAULT NULL
)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = pg_catalog, public
AS $$
  SELECT rc_internal.b2_mobile_delta_v3(p_dataset, p_cursor, p_from, p_to);
$$;

REVOKE ALL ON FUNCTION public.rc_mobile_delta_v3(text, text, date, date)
  FROM PUBLIC, anon, service_role;
GRANT EXECUTE ON FUNCTION public.rc_mobile_delta_v3(text, text, date, date)
  TO authenticated;

DO $postflight$
BEGIN
  IF has_function_privilege('anon', 'public.rc_mobile_delta_v3(text,text,date,date)', 'EXECUTE') THEN
    RAISE EXCEPTION 'Postflight failed: anon must not execute public.rc_mobile_delta_v3';
  END IF;
  IF has_function_privilege('anon', 'rc_internal.b2_mobile_delta_v3(text,text,date,date)', 'EXECUTE') THEN
    RAISE EXCEPTION 'Postflight failed: anon must not execute rc_internal.b2_mobile_delta_v3';
  END IF;
  IF NOT has_function_privilege('authenticated', 'public.rc_mobile_delta_v3(text,text,date,date)', 'EXECUTE') THEN
    RAISE EXCEPTION 'Postflight failed: authenticated must execute public.rc_mobile_delta_v3';
  END IF;
  IF NOT has_function_privilege('authenticated', 'rc_internal.b2_mobile_delta_v3(text,text,date,date)', 'EXECUTE') THEN
    RAISE EXCEPTION 'Postflight failed: authenticated must execute rc_internal.b2_mobile_delta_v3';
  END IF;
END $postflight$;

COMMIT;

SELECT 'HALAQATI_B2_V3_ACTIVATED' AS migration_status,
       'public.rc_mobile_delta_v3 active for authenticated; V2 and Competition V2 untouched; B1 remains dormant' AS scope;
