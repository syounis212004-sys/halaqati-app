-- CI ONLY. Every grant and synthetic row rolls back. Never run on production.
\set ON_ERROR_STOP on
BEGIN;
DO $guard$
BEGIN
  IF current_database() IS DISTINCT FROM 'a12_fixture' THEN
    RAISE EXCEPTION 'Requires isolated a12_fixture database';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.profiles WHERE is_platform_owner AND role='admin' AND active AND NOT frozen AND approval_status='approved') THEN
    RAISE EXCEPTION 'Synthetic owner required';
  END IF;
  IF (SELECT count(*) FROM public.halaqas)>199 THEN
    RAISE EXCEPTION 'Synthetic fixture already above cap-1';
  END IF;
  IF has_function_privilege('authenticated','rc_internal.b2_mobile_delta_v3(text,text,date,date)','EXECUTE') THEN
    RAISE EXCEPTION 'B2 must be dormant before test';
  END IF;
END $guard$;
-- The only EXECUTE grant is temporary in the isolated transaction.
GRANT EXECUTE ON FUNCTION rc_internal.b2_mobile_delta_v3(text,text,date,date) TO authenticated;
SELECT set_config('request.jwt.claim.sub',(SELECT id::text FROM public.profiles
  WHERE is_platform_owner AND role='admin' AND active AND NOT frozen AND approval_status='approved' LIMIT 1),true);
INSERT INTO public.halaqas(name)
 SELECT 'B2 fixture cap minus one #'||g FROM generate_series(1,199-(SELECT count(*)::integer FROM public.halaqas)) g;
SET LOCAL ROLE authenticated;
DO $test$
DECLARE r jsonb;
BEGIN
 IF (SELECT count(*) FROM public.halaqas)<>199 THEN RAISE EXCEPTION 'Missing owner-visible cap-1 fixture rows'; END IF;
 r:=rc_internal.b2_mobile_delta_v3('halaqas_summary',NULL,NULL,NULL);
 IF r->>'status' IS DISTINCT FROM 'ready' OR r->>'coverage' IS DISTINCT FROM 'dataset'
 OR r->>'commit_allowed' IS DISTINCT FROM 'true' OR r->>'count' IS DISTINCT FROM '199'
 OR jsonb_array_length(r->'upserts')<>199 THEN RAISE EXCEPTION 'B2 cap-1 failed'; END IF;
 r:=rc_internal.b2_mobile_delta_v3('halaqas_summary','stale-invalid-token',NULL,NULL);
 IF r->>'status' IS DISTINCT FROM 'restart_snapshot' OR r->>'commit_allowed' IS DISTINCT FROM 'false'
 OR r->>'preserve_cache' IS DISTINCT FROM 'true' OR r->>'cached_read_allowed' IS DISTINCT FROM 'false'
 OR r->>'preserve_outbox' IS DISTINCT FROM 'true' THEN RAISE EXCEPTION 'B2 stale cursor failed'; END IF;
END $test$;
RESET ROLE;
INSERT INTO public.halaqas(name) VALUES ('B2 fixture ceiling');
SET LOCAL ROLE authenticated;
DO $test$
DECLARE r jsonb;
BEGIN
 r:=rc_internal.b2_mobile_delta_v3('halaqas_summary',NULL,NULL,NULL);
 IF r->>'status' IS DISTINCT FROM 'ready' OR r->>'count' IS DISTINCT FROM '200'
 OR jsonb_array_length(r->'upserts')<>200 THEN RAISE EXCEPTION 'B2 cap failed'; END IF;
END $test$;
RESET ROLE;
INSERT INTO public.halaqas(name) VALUES ('B2 fixture overflow');
SET LOCAL ROLE authenticated;
DO $test$
DECLARE r jsonb;
BEGIN
 r:=rc_internal.b2_mobile_delta_v3('halaqas_summary',NULL,NULL,NULL);
 IF r->>'status' IS DISTINCT FROM 'overflow' OR r->>'commit_allowed' IS DISTINCT FROM 'false'
    OR r->>'preserve_cache' IS DISTINCT FROM 'true' OR r->>'cached_read_allowed' IS DISTINCT FROM 'false'
    OR r->>'preserve_outbox' IS DISTINCT FROM 'true' OR r->'cursor' IS DISTINCT FROM 'null'::jsonb
    OR jsonb_array_length(r->'upserts')<>0 THEN RAISE EXCEPTION 'B2 cap+1 failed'; END IF;
END $test$;
RESET ROLE;
SELECT set_config('request.jwt.claim.sub',(SELECT id::text FROM public.profiles
  WHERE role='teacher' AND active AND NOT frozen AND approval_status='approved' LIMIT 1),true);
SET LOCAL ROLE authenticated;
DO $test$
DECLARE r jsonb; n integer;
BEGIN
 SELECT count(*) INTO n FROM public.halaqas;
 IF n IS NULL OR n>=200 THEN RAISE EXCEPTION 'Expected RLS-hidden cap fixture rows'; END IF;
 r:=rc_internal.b2_mobile_delta_v3('halaqas_summary',NULL,NULL,NULL);
 IF r->>'status' IS DISTINCT FROM 'ready' OR (r->>'count')::integer IS DISTINCT FROM n
    OR r->>'commit_allowed' IS DISTINCT FROM 'true' THEN RAISE EXCEPTION 'B2 RLS-hidden rows failed'; END IF;
END $test$;
RESET ROLE;
ROLLBACK;
DO $test$
BEGIN
 IF has_function_privilege('authenticated','rc_internal.b2_mobile_delta_v3(text,text,date,date)','EXECUTE')
 THEN RAISE EXCEPTION 'B2 temporary grant escaped rollback'; END IF;
END $test$;
SELECT 'B2 CAP-1/CAP/CAP+1/RLS/STALE/ACL PASSED' AS result;
\ir 06_v29140_activation_roundtrip.sql
