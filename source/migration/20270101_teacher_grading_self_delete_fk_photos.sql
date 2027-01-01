-- Migration: teacher_grading_self_delete_fk_photos
-- Purpose:
--   1. Fix billing.target_label to resolve students/profiles/halaqas without leaking raw UUIDs,
--      and revoke the single orphaned test student exemption (0f6cd475-bf78-4df5-8de1-39a74b1dbba5).
--   2. Fix ON DELETE RESTRICT/NO ACTION FKs referencing public.profiles in billing.* and public.*
--      so admin_delete_account and self_delete_account succeed without FK violations while keeping
--      financial ledger & audit history intact (SET NULL on historical rows, CASCADE on entitlements).
--   3. Add public.self_delete_account() for non-admin users (students, guardians, teachers, etc.).
--   4. Allow both the student (students.user_id = auth.uid()) and linked guardians
--      (student_guardians.guardian_id = auth.uid()) to upload/update/delete ONLY that student's photo.
--   5. Create RLS-isolated public.teacher_grading_rules + RPCs for per-teacher grading thresholds.

BEGIN;

-- 1) Fix billing.target_label and revoke orphaned test student exemption
CREATE OR REPLACE FUNCTION billing.target_label(p_scope text, p_target_id uuid)
RETURNS text
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
    SELECT CASE
        WHEN p_scope = 'halaqa' THEN COALESCE(
            (SELECT h.name FROM public.halaqas h WHERE h.id = p_target_id),
            'حلقة محذوفة'
        )
        WHEN p_scope = 'student' THEN COALESCE(
            (SELECT p.full_name FROM public.profiles p WHERE p.id = p_target_id),
            (SELECT s.full_name FROM public.students s WHERE s.id = p_target_id),
            'طالب محذوف'
        )
        ELSE COALESCE(
            (SELECT p.full_name FROM public.profiles p WHERE p.id = p_target_id),
            'حساب محذوف'
        )
    END;
$$;

UPDATE billing.fee_exemptions
SET revoked_at = COALESCE(revoked_at, now()),
    revoke_reason = COALESCE(revoke_reason, 'تنظيف سجل اختبار لطالب محذوف')
WHERE id = '0f6cd475-bf78-4df5-8de1-39a74b1dbba5'
  AND target_id = '1b61d1b2-2589-42a8-bfa6-b0e79345a1a2'
  AND revoked_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM public.students s WHERE s.id = '1b61d1b2-2589-42a8-bfa6-b0e79345a1a2')
  AND NOT EXISTS (SELECT 1 FROM public.profiles p WHERE p.id = '1b61d1b2-2589-42a8-bfa6-b0e79345a1a2');

-- 2) Relax RESTRICT/NO ACTION foreign keys on billing.* and public.* referencing public.profiles
ALTER TABLE billing.entitlements
    DROP CONSTRAINT IF EXISTS entitlements_account_id_fkey,
    ADD CONSTRAINT entitlements_account_id_fkey
        FOREIGN KEY (account_id) REFERENCES public.profiles(id) ON DELETE CASCADE;

ALTER TABLE billing.requests
    ALTER COLUMN account_id DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS requests_account_id_fkey,
    ADD CONSTRAINT requests_account_id_fkey
        FOREIGN KEY (account_id) REFERENCES public.profiles(id) ON DELETE SET NULL,
    DROP CONSTRAINT IF EXISTS requests_decided_by_fkey,
    ADD CONSTRAINT requests_decided_by_fkey
        FOREIGN KEY (decided_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

ALTER TABLE billing.ledger
    ALTER COLUMN account_id DROP NOT NULL,
    ALTER COLUMN approved_by DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS ledger_account_id_fkey,
    ADD CONSTRAINT ledger_account_id_fkey
        FOREIGN KEY (account_id) REFERENCES public.profiles(id) ON DELETE SET NULL,
    DROP CONSTRAINT IF EXISTS ledger_approved_by_fkey,
    ADD CONSTRAINT ledger_approved_by_fkey
        FOREIGN KEY (approved_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

ALTER TABLE billing.fee_exemptions
    ALTER COLUMN granted_by DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS fee_exemptions_granted_by_fkey,
    ADD CONSTRAINT fee_exemptions_granted_by_fkey
        FOREIGN KEY (granted_by) REFERENCES public.profiles(id) ON DELETE SET NULL,
    DROP CONSTRAINT IF EXISTS fee_exemptions_revoked_by_fkey,
    ADD CONSTRAINT fee_exemptions_revoked_by_fkey
        FOREIGN KEY (revoked_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

ALTER TABLE public.association_payments
    ALTER COLUMN created_by DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS association_payments_created_by_fkey,
    ADD CONSTRAINT association_payments_created_by_fkey
        FOREIGN KEY (created_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

ALTER TABLE public.student_categories
    ALTER COLUMN created_by DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS student_categories_created_by_fkey,
    ADD CONSTRAINT student_categories_created_by_fkey
        FOREIGN KEY (created_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

ALTER TABLE public.students
    DROP CONSTRAINT IF EXISTS students_withdrawn_by_fkey,
    ADD CONSTRAINT students_withdrawn_by_fkey
        FOREIGN KEY (withdrawn_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

ALTER TABLE public.smart_plan_phases
    ALTER COLUMN created_by DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS smart_plan_phases_created_by_fkey,
    ADD CONSTRAINT smart_plan_phases_created_by_fkey
        FOREIGN KEY (created_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

ALTER TABLE public.smart_plan_phase_templates
    ALTER COLUMN created_by DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS smart_plan_phase_templates_created_by_fkey,
    ADD CONSTRAINT smart_plan_phase_templates_created_by_fkey
        FOREIGN KEY (created_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

ALTER TABLE public.smart_plans
    ALTER COLUMN created_by DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS smart_plans_created_by_fkey,
    ADD CONSTRAINT smart_plans_created_by_fkey
        FOREIGN KEY (created_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

ALTER TABLE public.smart_plan_events
    ALTER COLUMN created_by DROP NOT NULL,
    DROP CONSTRAINT IF EXISTS smart_plan_events_created_by_fkey,
    ADD CONSTRAINT smart_plan_events_created_by_fkey
        FOREIGN KEY (created_by) REFERENCES public.profiles(id) ON DELETE SET NULL;

-- 3) Update admin_delete_account and add self_delete_account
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
       SET status = 'cancelled', decision_note = COALESCE(decision_note, 'أُلغي بسبب حذف الحساب')
     WHERE account_id = target_user AND status = 'pending';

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

    -- Preserve educational records while unlinking personal login ownership.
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
       SET status = 'cancelled', decision_note = COALESCE(decision_note, 'أُلغي بسبب حذف المستخدم لحسابه')
     WHERE account_id = actor AND status = 'pending';

    DELETE FROM auth.users WHERE id = actor;
    RETURN FOUND;
END;
$$;

REVOKE ALL ON FUNCTION public.self_delete_account() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.self_delete_account() TO authenticated;

-- 4) Student & Guardian student-photo permissions (ONLY photo_path, NEVER other student fields)
CREATE OR REPLACE FUNCTION public.can_update_student_photo(sid uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
    SELECT auth.uid() IS NOT NULL AND EXISTS (
        SELECT 1
        FROM public.students s
        WHERE s.id = sid
          AND (
              public.can_administer_student(s.id)
              OR s.user_id = auth.uid()
              OR EXISTS (
                  SELECT 1 FROM public.student_guardians sg
                  WHERE sg.student_id = s.id AND sg.guardian_id = auth.uid()
              )
          )
    );
$$;

REVOKE ALL ON FUNCTION public.can_update_student_photo(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.can_update_student_photo(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.update_student_photo_self(p_student_id uuid, p_photo_path text)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
DECLARE
    v_clean text := NULLIF(btrim(COALESCE(p_photo_path, '')), '');
BEGIN
    IF p_student_id IS NULL OR NOT public.can_update_student_photo(p_student_id) THEN
        RAISE EXCEPTION 'ليس لديك صلاحية تعديل صورة هذا الطالب' USING ERRCODE = '42501';
    END IF;
    IF v_clean IS NOT NULL THEN
        IF position('..' in v_clean) > 0 OR NOT (v_clean LIKE p_student_id::text || '/%') THEN
            RAISE EXCEPTION 'مسار الصورة غير صالح' USING ERRCODE = '22023';
        END IF;
    END IF;
    UPDATE public.students
       SET photo_path = v_clean,
           updated_at = now()
     WHERE id = p_student_id;
    RETURN FOUND;
END;
$$;

REVOKE ALL ON FUNCTION public.update_student_photo_self(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.update_student_photo_self(uuid, text) TO authenticated;

DROP POLICY IF EXISTS student_photos_insert ON storage.objects;
DROP POLICY IF EXISTS student_photos_update ON storage.objects;
DROP POLICY IF EXISTS student_photos_delete ON storage.objects;

CREATE POLICY student_photos_insert ON storage.objects
    FOR INSERT TO authenticated
    WITH CHECK (
        bucket_id = 'student-photos'
        AND ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$')
        AND public.can_update_student_photo(((storage.foldername(name))[1])::uuid)
    );

CREATE POLICY student_photos_update ON storage.objects
    FOR UPDATE TO authenticated
    USING (
        bucket_id = 'student-photos'
        AND ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$')
        AND public.can_update_student_photo(((storage.foldername(name))[1])::uuid)
    );

CREATE POLICY student_photos_delete ON storage.objects
    FOR DELETE TO authenticated
    USING (
        bucket_id = 'student-photos'
        AND ((storage.foldername(name))[1] ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$')
        AND public.can_update_student_photo(((storage.foldername(name))[1])::uuid)
    );

-- 5) Per-teacher isolated grading rules (RLS strictly scoped to teacher_id = auth.uid())
CREATE TABLE IF NOT EXISTS public.teacher_grading_rules (
    teacher_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
    settings jsonb NOT NULL DEFAULT '{}'::jsonb,
    updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.teacher_grading_rules ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS teacher_grading_rules_own_select ON public.teacher_grading_rules;
DROP POLICY IF EXISTS teacher_grading_rules_own_insert ON public.teacher_grading_rules;
DROP POLICY IF EXISTS teacher_grading_rules_own_update ON public.teacher_grading_rules;
DROP POLICY IF EXISTS teacher_grading_rules_own_delete ON public.teacher_grading_rules;

CREATE POLICY teacher_grading_rules_own_select ON public.teacher_grading_rules
    FOR SELECT TO authenticated
    USING (teacher_id = (SELECT auth.uid()));

CREATE POLICY teacher_grading_rules_own_insert ON public.teacher_grading_rules
    FOR INSERT TO authenticated
    WITH CHECK (teacher_id = (SELECT auth.uid()));

CREATE POLICY teacher_grading_rules_own_update ON public.teacher_grading_rules
    FOR UPDATE TO authenticated
    USING (teacher_id = (SELECT auth.uid()))
    WITH CHECK (teacher_id = (SELECT auth.uid()));

CREATE POLICY teacher_grading_rules_own_delete ON public.teacher_grading_rules
    FOR DELETE TO authenticated
    USING (teacher_id = (SELECT auth.uid()));

CREATE OR REPLACE FUNCTION public.get_my_grading_rules()
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
    SELECT COALESCE(
        (SELECT r.settings FROM public.teacher_grading_rules r WHERE r.teacher_id = auth.uid()),
        '{}'::jsonb
    );
$$;

CREATE OR REPLACE FUNCTION public.save_my_grading_rules(p_settings jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
DECLARE
    actor uuid := auth.uid();
    v_clean jsonb;
BEGIN
    IF actor IS NULL THEN
        RAISE EXCEPTION 'يجب تسجيل الدخول أولاً' USING ERRCODE = '42501';
    END IF;
    IF p_settings IS NULL OR jsonb_typeof(p_settings) <> 'object' THEN
        RAISE EXCEPTION 'صيغة معايير التقييم غير صالحة' USING ERRCODE = '22023';
    END IF;
    IF octet_length(p_settings::text) > 4096 THEN
        RAISE EXCEPTION 'حجم إعدادات التقييم يتجاوز الحد المسموح' USING ERRCODE = '22023';
    END IF;
    v_clean := p_settings;
    INSERT INTO public.teacher_grading_rules (teacher_id, settings, updated_at)
    VALUES (actor, v_clean, now())
    ON CONFLICT (teacher_id) DO UPDATE
        SET settings = EXCLUDED.settings,
            updated_at = now();
    RETURN v_clean;
END;
$$;

REVOKE ALL ON FUNCTION public.get_my_grading_rules() FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.save_my_grading_rules(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_grading_rules() TO authenticated;
GRANT EXECUTE ON FUNCTION public.save_my_grading_rules(jsonb) TO authenticated;

COMMIT;
