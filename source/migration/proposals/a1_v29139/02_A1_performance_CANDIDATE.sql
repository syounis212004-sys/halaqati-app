-- Halaqati 2.91.39 (29140), Package A1-P: candidate, not production-approved.
-- Apply only after isolated staging tests. Keep all existing roles/scope semantics.
BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '30s';
DO $guard$
DECLARE auth_oid oid := 'authenticated'::regrole::oid;
BEGIN
  IF md5(pg_get_functiondef('public.can_view_profile(uuid)'::regprocedure))
       IS DISTINCT FROM 'b43d75b94399be6bc3edc364e3d131cb'
  THEN RAISE EXCEPTION 'A1-P: can_view_profile changed; re-review'; END IF;
  IF (SELECT count(*) FROM rc_internal.mobile_sync_config WHERE singleton) <> 1 THEN
    RAISE EXCEPTION 'A1-P: invalid mobile sync config'; END IF;
  IF (SELECT count(*) FROM pg_policy WHERE polrelid='public.smart_plan_phase_states'::regclass
      AND polpermissive AND polroles=ARRAY[auth_oid] AND (
      (polname='smart_plan_phase_states_manage_access' AND polcmd='*'
       AND md5(pg_get_expr(polqual,polrelid))='831e798c6e3034bf1f983d2772cb0cc7'
       AND md5(pg_get_expr(polwithcheck,polrelid))='831e798c6e3034bf1f983d2772cb0cc7') OR
      (polname='smart_plan_phase_states_select_access' AND polcmd='r'
       AND md5(pg_get_expr(polqual,polrelid))='2da387439243629cb04e9f6777efc2fc'
       AND polwithcheck IS NULL))) <> 2 THEN
    RAISE EXCEPTION 'A1-P: phase state policy drift; re-review'; END IF;
END $guard$;
CREATE OR REPLACE FUNCTION public.can_view_profile(pid uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path TO ''
AS $function$
WITH candidates AS MATERIALIZED (
  SELECT s.id FROM public.students s WHERE s.user_id=pid
  UNION
  SELECT s.id FROM public.students s WHERE s.primary_teacher_id=pid
  UNION
  SELECT s.id FROM public.student_guardians sg JOIN public.students s ON s.id=sg.student_id WHERE sg.guardian_id=pid
  UNION
  SELECT s.id FROM public.halaqa_teachers ht JOIN public.students s ON s.halaqa_id=ht.halaqa_id WHERE ht.teacher_id=pid
  UNION
  SELECT s.id FROM public.halaqa_supervisors hs JOIN public.students s ON s.halaqa_id=hs.halaqa_id
   WHERE hs.supervisor_id=pid AND coalesce((SELECT public."current_role"())::text,'')<>'supervisor'
  UNION
  SELECT s.id FROM public.halaqas h JOIN public.students s ON s.halaqa_id=h.id
   WHERE h.supervisor_id=pid AND coalesce((SELECT public."current_role"())::text,'')<>'supervisor'
)
SELECT pid=auth.uid() OR public.is_admin()
       OR EXISTS (SELECT 1 FROM candidates c WHERE public.can_access_student(c.id))
$function$;
-- SELECT policies are permissive and OR-combined. The unchanged ALL policy already grants A.
-- A OR (A OR B) -> A OR B; keep B in SELECT, A in ALL, and every restrictive/write policy.
ALTER POLICY smart_plan_phase_states_select_access ON public.smart_plan_phase_states
USING (EXISTS (SELECT 1 FROM public.student_guardians sg
               WHERE sg.student_id=smart_plan_phase_states.student_id
                 AND sg.guardian_id=(SELECT auth.uid())));
UPDATE rc_internal.mobile_sync_config SET epoch=gen_random_uuid() WHERE singleton;
COMMIT;
