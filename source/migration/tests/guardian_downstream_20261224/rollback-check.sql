-- Verify current live partial association policy state after rebased rollback, no SQL row/business data changes.
DO $assert$
BEGIN
 IF (SELECT count(*) FROM pg_policies WHERE schemaname='public' AND policyname like 'rc66_assoc_isolation\_%' escape '\') <> 88 THEN
   RAISE EXCEPTION 'wrong restored split policy count';
 END IF;
 IF EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='public' AND policyname='rc66_assoc_read_v2') THEN
   RAISE EXCEPTION 'candidate association read policies remain after rollback';
 END IF;
 IF (SELECT count(*) FROM pg_policies WHERE schemaname='public' AND tablename='monthly_awards' AND policyname='rc66_assoc_isolation_read')<>1
 OR (SELECT count(*) FROM pg_policies WHERE schemaname='public' AND tablename='reward_requests' AND policyname='rc66_assoc_isolation_read')<>1 THEN
   RAISE EXCEPTION 'unrelated independently deployed policies not preserved';
 END IF;
END $assert$;
SELECT 'DRIFT BASELINE RESTORED' AS outcome;
-- Verify restored live split definitions, not just policy names.
DO $assert$
BEGIN
 IF EXISTS (
  SELECT 1 FROM (VALUES
('announcements','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))) OR rc_guardian_owns_halaqa(halaqa_id))',NULL),
('announcements','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))',NULL),
('announcements','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))'),
('announcements','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))'),
('attendance_records','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))) OR rc18_guardian_owns_student(student_id))',NULL),
('attendance_records','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))',NULL),
('attendance_records','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))'),
('attendance_records','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))'),
('certificates','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id))',NULL),
('certificates','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))',NULL),
('certificates','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('certificates','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('guardian_link_requests','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id))) OR (guardian_id = ( SELECT auth.uid() AS uid)))',NULL),
('guardian_link_requests','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id)))',NULL),
('guardian_link_requests','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('guardian_link_requests','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id)))','assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('halaqas','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(association_id)) OR rc_guardian_owns_halaqa(id))',NULL),
('halaqas','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(association_id))',NULL),
('halaqas','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(association_id))'),
('halaqas','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(association_id))','assoc_ok(COALESCE(association_id))'),
('monthly_awards','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id))',NULL),
('monthly_awards','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))',NULL),
('monthly_awards','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))'),
('monthly_awards','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))'),
('monthly_comments','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id))',NULL),
('monthly_comments','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))',NULL),
('monthly_comments','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('monthly_comments','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('recitation_entries','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id))',NULL),
('recitation_entries','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))',NULL),
('recitation_entries','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))'),
('recitation_entries','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))'),
('reward_requests','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id))',NULL),
('reward_requests','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id)))',NULL),
('reward_requests','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('reward_requests','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id)))','assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('sessions','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(assoc_of_halaqa(halaqa_id)) OR rc_guardian_owns_halaqa(halaqa_id))',NULL),
('sessions','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(assoc_of_halaqa(halaqa_id))',NULL),
('sessions','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(assoc_of_halaqa(halaqa_id))'),
('sessions','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(assoc_of_halaqa(halaqa_id))','assoc_ok(assoc_of_halaqa(halaqa_id))'),
('smart_plan_health_daily','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))) OR rc18_guardian_owns_student(student_id))',NULL),
('smart_plan_health_daily','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id)))',NULL),
('smart_plan_health_daily','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id)))'),
('smart_plan_health_daily','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id)))','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id)))'),
('smart_plan_month_archives','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id))',NULL),
('smart_plan_month_archives','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))',NULL),
('smart_plan_month_archives','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('smart_plan_month_archives','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('smart_plan_phase_states','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id))',NULL),
('smart_plan_phase_states','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id)))',NULL),
('smart_plan_phase_states','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('smart_plan_phase_states','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id)))','assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('smart_plans','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id))',NULL),
('smart_plans','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))',NULL),
('smart_plans','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('smart_plans','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('student_badge_awards','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id))',NULL),
('student_badge_awards','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id)))',NULL),
('student_badge_awards','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('student_badge_awards','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id)))','assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('student_daily_notes','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id))',NULL),
('student_daily_notes','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by)))',NULL),
('student_daily_notes','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by)))'),
('student_daily_notes','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by)))','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by)))'),
('student_exams','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))) OR rc18_guardian_owns_student(student_id))',NULL),
('student_exams','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id)))',NULL),
('student_exams','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id)))'),
('student_exams','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id)))','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id)))'),
('student_goals','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id))',NULL),
('student_goals','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))',NULL),
('student_goals','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('student_goals','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('student_guardians','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id))) OR ((guardian_id = ( SELECT auth.uid() AS uid)) OR rc18_guardian_owns_student(student_id)))',NULL),
('student_guardians','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id)))',NULL),
('student_guardians','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('student_guardians','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id)))','assoc_ok(COALESCE(assoc_of_student(student_id)))'),
('student_halaqa_memberships','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id))',NULL),
('student_halaqa_memberships','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))',NULL),
('student_halaqa_memberships','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))'),
('student_halaqa_memberships','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))','assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))'),
('student_points','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id))',NULL),
('student_points','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))',NULL),
('student_points','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('student_points','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))','assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))'),
('students','rc66_assoc_isolation_read','RESTRICTIVE','SELECT','(assoc_ok(COALESCE(association_id)) OR rc18_guardian_owns_student(id))',NULL),
('students','rc66_assoc_isolation_write_del','RESTRICTIVE','DELETE','assoc_ok(COALESCE(association_id))',NULL),
('students','rc66_assoc_isolation_write_ins','RESTRICTIVE','INSERT',NULL,'assoc_ok(COALESCE(association_id))'),
('students','rc66_assoc_isolation_write_upd','RESTRICTIVE','UPDATE','assoc_ok(COALESCE(association_id))','assoc_ok(COALESCE(association_id))')
  ) AS expected(t,p,perm,c,q,w)
  LEFT JOIN pg_policies actual ON actual.schemaname='public' AND actual.tablename=expected.t AND actual.policyname=expected.p
  WHERE actual.policyname IS NULL OR (actual.permissive,actual.cmd,actual.qual,actual.with_check) IS DISTINCT FROM (expected.perm,expected.c,expected.q,expected.w)
 ) THEN RAISE EXCEPTION 'restored policy definitions mismatch'; END IF;
END $assert$;
SELECT 'DRIFT EXACT SPLIT DEFINITIONS RESTORED' AS outcome;
