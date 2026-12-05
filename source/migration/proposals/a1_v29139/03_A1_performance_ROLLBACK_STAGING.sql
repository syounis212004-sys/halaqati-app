-- Staging rollback for A1-P only. Never removes A1-S restrictive policies.
-- Capture the exact new function/policy fingerprints in staging before production approval.
BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '30s';
CREATE OR REPLACE FUNCTION public.can_view_profile(pid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select pid=auth.uid() or public.is_admin()
  or exists(
    select 1 from public.students s
    where public.can_access_student(s.id)
      and (
        s.user_id=pid
        or s.primary_teacher_id=pid
        or exists(select 1 from public.student_guardians sg where sg.student_id=s.id and sg.guardian_id=pid)
        or exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=s.halaqa_id and ht.teacher_id=pid)
        or (coalesce(public.current_role()::text,'')<>'supervisor' and (
             exists(select 1 from public.halaqa_supervisors hs where hs.halaqa_id=s.halaqa_id and hs.supervisor_id=pid)
             or exists(select 1 from public.halaqas h where h.id=s.halaqa_id and h.supervisor_id=pid)))
      )
  )
$function$;
ALTER POLICY smart_plan_phase_states_select_access ON public.smart_plan_phase_states
USING (public.rc2750_can_manage_plan_phase(phase_id) OR EXISTS (
 SELECT 1 FROM public.student_guardians sg WHERE sg.student_id=smart_plan_phase_states.student_id AND sg.guardian_id=(SELECT auth.uid())));
UPDATE rc_internal.mobile_sync_config SET epoch=gen_random_uuid() WHERE singleton;
COMMIT;
