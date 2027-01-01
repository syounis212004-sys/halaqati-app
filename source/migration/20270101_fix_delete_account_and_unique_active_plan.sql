-- Migration: fix_delete_account_and_unique_active_plan
-- Purpose:
--   1. Fix admin_delete_account() and self_delete_account() to use real billing.requests columns
--      (`state`, `rejection_reason`, `decided_at`) with valid state 'REJECTED'.
--   2. Archive the admin's duplicate active hifz plan (34ca4cc9-...) for student 9b26489e-...
--      keeping the teacher's original 8-page plan (d9d86cdb-...).
--   3. Prevent future duplicate active student-scoped plans of the same (student_id, halaqa_id, plan_type)
--      even when period_month IS NULL.

BEGIN;

CREATE OR REPLACE FUNCTION public.admin_delete_account(target_user uuid)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public, auth, billing, pg_temp
AS $$
DECLARE
    actor uuid := auth.uid();
    target_role public.app_role;
BEGIN
    IF actor IS NULL OR NOT public.is_admin() THEN
        RAISE EXCEPTION 'فقط مسؤول النظام يمكنه حذف الحسابات نهائياً';
    END IF;
    IF target_user IS NULL THEN
        RAISE EXCEPTION 'معرّف الحساب مطلوب';
    END IF;
    IF target_user = actor THEN
        RAISE EXCEPTION 'لا يمكن لمسؤول النظام حذف حسابه من لوحة الحسابات';
    END IF;

    SELECT role INTO target_role FROM public.profiles WHERE id = target_user;
    IF NOT FOUND THEN
        RETURN false;
    END IF;
    IF target_role = 'admin'::public.app_role THEN
        RAISE EXCEPTION 'لا يمكن حذف حساب مسؤول نظام من التطبيق';
    END IF;

    UPDATE public.smart_plans SET created_by = actor WHERE created_by = target_user;
    UPDATE public.smart_plan_events SET created_by = actor WHERE created_by = target_user;
    UPDATE public.smart_plan_phases SET created_by = actor WHERE created_by = target_user;
    UPDATE public.smart_plan_phase_templates SET created_by = actor WHERE created_by = target_user;
    UPDATE public.student_categories SET created_by = NULL WHERE created_by = target_user;
    UPDATE public.students SET withdrawn_by = NULL WHERE withdrawn_by = target_user;
    UPDATE public.students SET user_id = NULL WHERE user_id = target_user;
    DELETE FROM public.student_guardians WHERE guardian_id = target_user;
    DELETE FROM billing.entitlements WHERE account_id = target_user;
    UPDATE billing.requests
       SET state = 'REJECTED',
           rejection_reason = COALESCE(rejection_reason, 'أُلغي بسبب حذف الحساب'),
           decided_at = COALESCE(decided_at, now())
     WHERE account_id = target_user AND state = 'PENDING';

    DELETE FROM auth.users WHERE id = target_user;
    RETURN FOUND;
END;
$$;

CREATE OR REPLACE FUNCTION public.self_delete_account()
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public, auth, billing, pg_temp
AS $$
DECLARE
    actor uuid := auth.uid();
    my_role public.app_role;
BEGIN
    IF actor IS NULL THEN
        RAISE EXCEPTION 'يجب تسجيل الدخول أولاً' USING ERRCODE = '42501';
    END IF;
    SELECT role INTO my_role FROM public.profiles WHERE id = actor;
    IF NOT FOUND THEN
        RETURN false;
    END IF;
    IF my_role = 'admin'::public.app_role THEN
        RAISE EXCEPTION 'لا يمكن لمسؤول النظام حذف حسابه من التطبيق' USING ERRCODE = '42501';
    END IF;

    UPDATE public.smart_plans SET created_by = NULL WHERE created_by = actor;
    UPDATE public.smart_plan_events SET created_by = NULL WHERE created_by = actor;
    UPDATE public.smart_plan_phases SET created_by = NULL WHERE created_by = actor;
    UPDATE public.smart_plan_phase_templates SET created_by = NULL WHERE created_by = actor;
    UPDATE public.student_categories SET created_by = NULL WHERE created_by = actor;
    UPDATE public.students SET withdrawn_by = NULL WHERE withdrawn_by = actor;
    UPDATE public.students SET user_id = NULL WHERE user_id = actor;
    DELETE FROM public.student_guardians WHERE guardian_id = actor;
    DELETE FROM billing.entitlements WHERE account_id = actor;
    UPDATE billing.requests
       SET state = 'REJECTED',
           rejection_reason = COALESCE(rejection_reason, 'أُلغي بسبب حذف المستخدم لحسابه'),
           decided_at = COALESCE(decided_at, now())
     WHERE account_id = actor AND state = 'PENDING';

    DELETE FROM auth.users WHERE id = actor;
    RETURN FOUND;
END;
$$;

-- Archive the duplicate admin-created plan, preserving the teacher's original 8-page plan.
UPDATE public.smart_plans
   SET status = 'archived',
       note = COALESCE(NULLIF(btrim(note), '') || ' · ', '') || 'أُرشفت كخطة مكررة مع الإبقاء على خطة المحفظ',
       updated_at = now()
 WHERE id = '34ca4cc9-9d22-4759-9e12-f357a36e085e'
   AND student_id = '9b26489e-e68d-43d0-adf3-50e00f919f78'
   AND status = 'active'
   AND EXISTS (
       SELECT 1 FROM public.smart_plans p2
        WHERE p2.id = 'd9d86cdb-c039-48a8-a712-addc5bbb8a1d'
          AND p2.status = 'active'
   );

CREATE UNIQUE INDEX IF NOT EXISTS smart_plans_one_active_per_student_halaqa_type_idx
    ON public.smart_plans (student_id, halaqa_id, plan_type)
    WHERE scope_type = 'student'
      AND status = 'active'
      AND student_id IS NOT NULL;

COMMIT;
