-- Rollback migration: restore halaqas_insert to admin/supervisor only and remove teacher auto-assign trigger.

DROP TRIGGER IF EXISTS trg_auto_assign_teacher_on_halaqa_insert ON public.halaqas;
DROP FUNCTION IF EXISTS public.rc_auto_assign_teacher_to_new_halaqa();

DROP POLICY IF EXISTS halaqas_insert ON public.halaqas;
CREATE POLICY halaqas_insert ON public.halaqas
  FOR INSERT
  TO authenticated
  WITH CHECK (
    (SELECT public."current_role"() AS "current_role") = ANY (ARRAY['admin'::public.app_role, 'supervisor'::public.app_role])
    AND ((SELECT public.is_admin() AS is_admin) OR supervisor_id = (SELECT auth.uid() AS uid))
  );
