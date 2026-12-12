\set ON_ERROR_STOP on
-- Reuse the existing cross-association/independent-circle fixture and real scope proposal.
\ir phase_four_independent_scope.sql

-- The fixture predates the new read interface; extend only its synthetic schema.
alter table public.student_halaqa_memberships add column id uuid default gen_random_uuid() not null;
alter table public.student_halaqa_memberships add primary key(id);
alter table public.student_halaqa_memberships add column membership_type text not null default 'participant';
-- This older fixture does not install RC21. Give its synthetic table read-only
-- staff-circle RLS, not unrestricted access. The expanded rehearsal runs real RC21.
alter table public.student_halaqa_memberships enable row level security;
grant select on public.student_halaqa_memberships to authenticated;
create policy fixture_membership_staff_scope on public.student_halaqa_memberships for select to authenticated using(public.can_manage_halaqa(halaqa_id));
alter table public.attendance_records add column id uuid default gen_random_uuid() not null;
alter table public.attendance_records add primary key(id);
insert into public.recitation_entries(id,session_id,student_id,activity_type,pages_count)
values ('00000000-0000-0000-0000-000000000041','00000000-0000-0000-0000-000000000031','00000000-0000-0000-0000-000000000021','hifz',1),
       ('00000000-0000-0000-0000-000000000042','00000000-0000-0000-0000-000000000032','00000000-0000-0000-0000-000000000021','hifz',2);
-- Explicit red baseline: the scoped evidence API does not yet exist.
do $red$ begin
 if to_regprocedure('public.report_v2_session_evidence_candidate(uuid,date,date)') is not null then
   raise exception 'unexpected pre-existing candidate';
 end if;
end $red$;
\ir ../proposals/report_v2_session_evidence_candidate.sql

do $acl$ begin
 if has_function_privilege('anon','public.report_v2_session_evidence_candidate(uuid,date,date)','EXECUTE') then
   raise exception 'anonymous execute granted';
 end if;
 if not has_function_privilege('authenticated','public.report_v2_session_evidence_candidate(uuid,date,date)','EXECUTE') then
   raise exception 'authenticated execute absent';
 end if;
 if exists(select 1 from pg_proc where oid='public.report_v2_session_evidence_candidate(uuid,date,date)'::regprocedure and (prosecdef or provolatile<>'s')) then
   raise exception 'candidate must be invoker and stable';
 end if;
end $acl$;

set role authenticated;
do $test$
declare
 h uuid:='00000000-0000-0000-0000-000000000011';
 p uuid:='00000000-0000-0000-0000-000000000012';
 s uuid:='00000000-0000-0000-0000-000000000031';
 f date:='2026-11-01'; t date:='2026-11-30';
 b jsonb;
begin
 perform set_config('fixture.actor','00000000-0000-0000-0000-000000000003',true);
 b:=public.report_v2_session_evidence_candidate(h,f,t);
 if b->>'status' is distinct from 'diagnostic' or b->>'official' is distinct from 'false'
   or b->>'readMethod' is distinct from 'single_statement'
   or jsonb_array_length(b->'sessions')<>1 or jsonb_array_length(b->'attendance')<>1
   or jsonb_array_length(b->'recitationLinks')<>1
   or b#>>'{sessions,0,sessionId}' is distinct from s::text
   or b#>>'{attendance,0,sessionId}' is distinct from s::text
   or b#>>'{recitationLinks,0,sessionId}' is distinct from s::text
   or b::text like '%00000000-0000-0000-0000-000000000032%'
   then raise exception 'teacher read scope or evidence envelope incorrect: %',b; end if;
 b:=public.report_v2_session_evidence_candidate(h,'2026-10-01','2026-10-31');
 if b->>'status' is distinct from 'diagnostic' or b->'sessions' <> '[]'::jsonb or b->'attendance' <> '[]'::jsonb or b->'recitationLinks' <> '[]'::jsonb then
   raise exception 'known empty evidence not preserved'; end if;
 b:=public.report_v2_session_evidence_candidate(p,f,t);
 if b <> '{"status":"denied","official":false}'::jsonb then raise exception 'unassigned circle leaked'; end if;
 b:=public.report_v2_session_evidence_candidate(h,t,f);
 if b->>'status' is distinct from 'invalid_request' or b ? 'sessions' then raise exception 'invalid period not rejected'; end if;
 b:=public.report_v2_session_evidence_candidate(h,'2020-01-01','2026-12-01');
 if b->>'status' is distinct from 'invalid_request' then raise exception 'unbounded range'; end if;
 perform set_config('fixture.actor','00000000-0000-0000-0000-000000000004',true);
 b:=public.report_v2_session_evidence_candidate(p,f,t);
 if jsonb_array_length(b->'attendance')<>2 or jsonb_array_length(b->'recitationLinks')<>1 or jsonb_array_length(b->'secondaryMemberships') is distinct from 1 then raise exception 'assigned secondary evidence lost'; end if;
 perform set_config('fixture.actor','00000000-0000-0000-0000-000000000005',true);
 if public.report_v2_session_evidence_candidate(h,f,t) <> '{"status":"denied","official":false}'::jsonb then raise exception 'guardian received staff evidence'; end if;
 perform set_config('fixture.actor','00000000-0000-0000-0000-000000000006',true);
 if public.report_v2_session_evidence_candidate(h,f,t) <> '{"status":"denied","official":false}'::jsonb then raise exception 'frozen teacher received evidence'; end if;
 perform set_config('fixture.actor','00000000-0000-0000-0000-000000000002',true);
 if public.report_v2_session_evidence_candidate(h,f,t) <> '{"status":"denied","official":false}'::jsonb then raise exception 'association admin accessed independent group'; end if;
 perform set_config('fixture.actor','00000000-0000-0000-0000-000000000001',true);
 if public.report_v2_session_evidence_candidate(h,f,t)->>'status' is distinct from 'diagnostic' then raise exception 'platform owner denied'; end if;
end $test$;
reset role;

-- Resource bound: never expose a silently truncated prefix.
insert into public.attendance_records(session_id,student_id,status)
select '00000000-0000-0000-0000-000000000031','00000000-0000-0000-0000-000000000021','present'
from generate_series(1,10000);
set role authenticated;
do $cap$ declare b jsonb; begin
 perform set_config('fixture.actor','00000000-0000-0000-0000-000000000003',true);
 b:=public.report_v2_session_evidence_candidate('00000000-0000-0000-0000-000000000011','2026-11-01','2026-11-30');
 if b->>'status' is distinct from 'limit_exceeded' or b ? 'attendance' or b ? 'sessions' then raise exception 'partial rows exposed'; end if;
end $cap$;
reset role;
select 'PASS candidate evidence: invoker ACL, staff scope, guardian/frozen denial, empty vs invalid, and bounded results' as result;
