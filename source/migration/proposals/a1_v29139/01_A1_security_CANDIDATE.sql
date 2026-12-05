-- Halaqati 2.91.39 (29140), Package A1-S: candidate, not production-approved.
-- Apply to an isolated, schema-matched staging database only. No competition activation.
BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '30s';
DO $guard$
DECLARE t text;
BEGIN
  IF md5(pg_get_functiondef('public."current_role"()'::regprocedure))
       IS DISTINCT FROM 'd7c0a3f0f33c20c3d13910484e08357d'
  THEN RAISE EXCEPTION 'A1-S: current_role definition changed; re-review'; END IF;
  IF NOT has_function_privilege('authenticated','public."current_role"()','EXECUTE') THEN
    RAISE EXCEPTION 'A1-S: missing current_role EXECUTE'; END IF;
  IF (SELECT count(*) FROM rc_internal.mobile_sync_config WHERE singleton) <> 1 THEN
    RAISE EXCEPTION 'A1-S: invalid mobile sync config'; END IF;
  IF (SELECT count(*) FROM pg_policy WHERE polrelid='public.students'::regclass AND polpermissive
      AND polroles=ARRAY[0::oid] AND (
      (polname='students_insert' AND polcmd='a' AND polqual IS NULL
       AND md5(pg_get_expr(polwithcheck,polrelid))='0bd40e0a7a5574f4234f01664ce94a12') OR
      (polname='students_update' AND polcmd='w'
       AND md5(pg_get_expr(polqual,polrelid))='0bd40e0a7a5574f4234f01664ce94a12'
       AND md5(pg_get_expr(polwithcheck,polrelid))='0bd40e0a7a5574f4234f01664ce94a12'))) <> 2 THEN
    RAISE EXCEPTION 'A1-S: student policy drift; re-review'; END IF;
  FOREACH t IN ARRAY ARRAY['smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events'] LOOP
    IF NOT EXISTS(SELECT 1 FROM pg_class WHERE oid=to_regclass('public.'||t) AND relrowsecurity) THEN
      RAISE EXCEPTION 'A1-S: missing RLS on %',t; END IF;
    IF EXISTS(SELECT 1 FROM pg_policy WHERE polrelid=to_regclass('public.'||t) AND polname='a1_operational_plan_read') THEN
      RAISE EXCEPTION 'A1-S: already installed or policy collision on %',t; END IF;
  END LOOP;
END $guard$;
-- Keep current admin freeze exception until the owner decides; self-profile/approval routes untouched.
-- An additional restrictive gate denies plan reads when existing current_role() returns NULL.
CREATE POLICY a1_operational_plan_read ON public.smart_plans AS RESTRICTIVE FOR SELECT TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a1_operational_plan_read ON public.smart_plan_phases AS RESTRICTIVE FOR SELECT TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a1_operational_plan_read ON public.smart_plan_phase_states AS RESTRICTIVE FOR SELECT TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a1_operational_plan_read ON public.smart_plan_events AS RESTRICTIVE FOR SELECT TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL);
ALTER POLICY students_insert ON public.students TO authenticated;
ALTER POLICY students_update ON public.students TO authenticated;
-- Invalidate older mobile cursors after policy changes. Do not read or alter signing secret.
UPDATE rc_internal.mobile_sync_config SET epoch=gen_random_uuid() WHERE singleton;
COMMIT;
