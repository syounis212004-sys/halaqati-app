-- Forward migration:
-- 1. Revoke PUBLIC/anon EXECUTE from rc_can_read_student_self_or_guardian helper (P0 security fix).
-- 2. Allow teacher role to create a halaqa within their own association (keeping assoc_ok/assoc_writable intact)
--    and auto-assign the creating teacher in public.halaqa_teachers.

REVOKE ALL ON FUNCTION public.rc_can_read_student_self_or_guardian(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.rc_can_read_student_self_or_guardian(uuid) TO authenticated;

DROP POLICY IF EXISTS halaqas_insert ON public.halaqas;
CREATE POLICY halaqas_insert ON public.halaqas
  FOR INSERT
  TO authenticated
  WITH CHECK (
    (
      (SELECT public."current_role"() AS "current_role") = ANY (ARRAY['admin'::public.app_role, 'supervisor'::public.app_role])
      AND ((SELECT public.is_admin() AS is_admin) OR supervisor_id = (SELECT auth.uid() AS uid))
    )
    OR (
      (SELECT public."current_role"() AS "current_role") = 'teacher'::public.app_role
      AND association_id IS NOT NULL
      AND association_id = (SELECT public.my_association() AS my_association)
    )
  );

CREATE OR REPLACE FUNCTION public.rc_auto_assign_teacher_to_new_halaqa()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
BEGIN
  IF public."current_role"() = 'teacher'::public.app_role AND auth.uid() IS NOT NULL THEN
    INSERT INTO public.halaqa_teachers (halaqa_id, teacher_id, is_primary, joined_at)
    VALUES (NEW.id, auth.uid(), true, CURRENT_DATE)
    ON CONFLICT (halaqa_id, teacher_id) DO NOTHING;
  END IF;
  RETURN NEW;
END;
$function$;

REVOKE ALL ON FUNCTION public.rc_auto_assign_teacher_to_new_halaqa() FROM PUBLIC, anon;

DROP TRIGGER IF EXISTS trg_auto_assign_teacher_on_halaqa_insert ON public.halaqas;
CREATE TRIGGER trg_auto_assign_teacher_on_halaqa_insert
  AFTER INSERT ON public.halaqas
  FOR EACH ROW
  EXECUTE FUNCTION public.rc_auto_assign_teacher_to_new_halaqa();
