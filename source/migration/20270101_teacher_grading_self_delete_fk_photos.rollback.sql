-- Rollback for 20270101_teacher_grading_self_delete_fk_photos.sql
BEGIN;

DROP FUNCTION IF EXISTS public.save_my_grading_rules(jsonb);
DROP FUNCTION IF EXISTS public.get_my_grading_rules();
DROP TABLE IF EXISTS public.teacher_grading_rules;

DROP POLICY IF EXISTS student_photos_insert ON storage.objects;
DROP POLICY IF EXISTS student_photos_update ON storage.objects;
DROP POLICY IF EXISTS student_photos_delete ON storage.objects;
CREATE POLICY student_photos_insert ON storage.objects
    FOR INSERT WITH CHECK (bucket_id = 'student-photos' AND public.can_administer_student(((storage.foldername(name))[1])::uuid));
CREATE POLICY student_photos_update ON storage.objects
    FOR UPDATE USING (bucket_id = 'student-photos' AND public.can_administer_student(((storage.foldername(name))[1])::uuid));
CREATE POLICY student_photos_delete ON storage.objects
    FOR DELETE USING (bucket_id = 'student-photos' AND public.can_administer_student(((storage.foldername(name))[1])::uuid));

DROP FUNCTION IF EXISTS public.update_student_photo_self(uuid, text);
DROP FUNCTION IF EXISTS public.can_update_student_photo(uuid);
DROP FUNCTION IF EXISTS public.self_delete_account();

CREATE OR REPLACE FUNCTION billing.target_label(p_scope text, p_target_id uuid)
RETURNS text
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
    SELECT CASE WHEN p_scope = 'halaqa' THEN COALESCE((SELECT h.name FROM public.halaqas h WHERE h.id = p_target_id), p_target_id::text)
                ELSE COALESCE((SELECT p.full_name FROM public.profiles p WHERE p.id = p_target_id), p_target_id::text) END;
$$;

COMMIT;
