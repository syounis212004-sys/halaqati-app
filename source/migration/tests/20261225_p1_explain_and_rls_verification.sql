-- STAGING / DISPOSABLE FIXTURE VERIFICATION HARNESS (P1 — 2026-12-25)
-- Run on a disposable Postgres/Supabase branch seeded with synthetic 1x (70 students / 96 sessions /
-- 3,582 attendance / 2,179 recitations / 1,202 notes / 341 phase states) and 5x datasets.
-- Compare EXPLAIN (ANALYZE, BUFFERS) plans and exact row sets BEFORE and AFTER applying
-- source/migration/proposals/20261225_p1_query_indexes_review_only.sql.

-- Ensure fresh planner statistics before benchmarking.
analyze public.sessions;
analyze public.attendance_records;
analyze public.recitation_entries;
analyze public.student_daily_notes;
analyze public.smart_plan_phase_states;

-- 1. smart_plan_phase_states ordered pagination
explain (analyze, buffers)
select id, phase_id, student_id, status, updated_at
from public.smart_plan_phase_states
order by updated_at desc, id desc
limit 500;

-- 2. attendance_records joined with sessions in date range
explain (analyze, buffers)
select ar.id, ar.session_id, ar.student_id, ar.status
from public.attendance_records ar
join public.sessions s on s.id = ar.session_id
where s.session_date >= (current_date - interval '30 days')
  and s.status <> 'cancelled'
limit 2000;

-- 3. recitation_entries for a session ordered by created_at
explain (analyze, buffers)
select id, session_id, student_id, activity_type, pages_count, created_at
from public.recitation_entries
where session_id = (select id from public.sessions order by session_date desc limit 1)
order by created_at asc
limit 2000;

-- 4. student_daily_notes joined with sessions in date range
explain (analyze, buffers)
select n.id, n.session_id, n.student_id, n.behavior, n.participation
from public.student_daily_notes n
join public.sessions s on s.id = n.session_id
where s.session_date >= (current_date - interval '30 days')
  and s.status <> 'cancelled'
limit 2000;

-- 5. RLS parity check template:
-- For each test user (admin, supervisor, teacher, guardian, revoked-guardian):
--   set local role authenticated;
--   select set_config('request.jwt.claim.sub', '<test-user-uuid>', true);
--   compare count(*) and md5(string_agg(id::text, ',' order by id)) on
--   sessions, attendance_records, recitation_entries, student_daily_notes, smart_plan_phase_states
--   before and after migration — must be 100% identical.
