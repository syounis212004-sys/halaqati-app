-- REVIEW-ONLY SQL PROPOSAL (P1 — Offline/Online Latency Audit 2026-12-25)
-- Do NOT apply directly to production until verified on a disposable/staging database
-- with EXPLAIN (ANALYZE, BUFFERS) before/after and role-scoped RLS parity checks
-- (see source/migration/tests/20261225_p1_explain_and_rls_verification.sql).
--
-- Scope: Composite indexes aligned with the four highest-cost production PostgREST
-- queries measured in pg_stat_statements (without weakening or altering RLS policies).

-- 1. smart_plan_phase_states: paginated reads ordered by updated_at (avg 829.5 ms, 2,186 runs)
create index if not exists smart_plan_phase_states_updated_id_idx
    on public.smart_plan_phase_states (updated_at desc, id desc);

-- 2. attendance_records: session-scoped joins & roster lookups (avg 2,159.3 ms, 1,542 runs)
create index if not exists attendance_records_session_student_idx
    on public.attendance_records (session_id, student_id);

-- 3. student_daily_notes: session-scoped joins & student-filtered reads (avg 1,471.3 ms, 358 runs)
create index if not exists student_daily_notes_session_student_idx
    on public.student_daily_notes (session_id, student_id);

-- 4. recitation_entries: session detail & range queries ordered by created_at (avg 3,665.7 ms, 277 runs)
create index if not exists recitation_entries_session_created_idx
    on public.recitation_entries (session_id, created_at asc);

-- 5. sessions: active halaqa date-range queries and today-session lookup
create index if not exists sessions_halaqa_date_active_idx
    on public.sessions (halaqa_id, session_date desc)
    where status <> 'cancelled';

-- NOTE ON RLS (multiple_permissive_policies):
-- Performance Advisor flagged multiple permissive policies on smart_plan_phase_states
-- and smart_plan_phases, and per-row helper calls (can_access_student / may_access_record).
-- Any policy consolidation or (select auth.uid()) / initPlan wrapping MUST be drafted
-- from live staging pg_policies definitions and proven row-for-row identical across
-- admin, supervisor, teacher, and guardian roles (including link/revoke edge cases)
-- before applying to production.
