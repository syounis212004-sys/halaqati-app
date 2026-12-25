-- ROLLBACK SCRIPT for source/migration/proposals/20261225_p1_query_indexes_review_only.sql
-- Safe to run if any proposed index does not improve EXPLAIN (ANALYZE, BUFFERS) plans on staging.

drop index if exists public.smart_plan_phase_states_updated_id_idx;
drop index if exists public.attendance_records_session_student_idx;
drop index if exists public.student_daily_notes_session_student_idx;
drop index if exists public.recitation_entries_session_created_idx;
drop index if exists public.sessions_halaqa_date_active_idx;
