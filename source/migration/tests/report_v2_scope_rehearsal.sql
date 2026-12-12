\set ON_ERROR_STOP on
-- Disposable PG17 only. Synthetic base tables, real RC21 migration, Phase 4 restrictive
-- policies, and audited helper definitions. This is not a full Supabase schema dump.
\set report_scope_rehearsal true
\ir phase_four_independent_scope.sql
create type public.app_role as enum ('admin','supervisor','teacher','guardian','student','observer');
alter table public.profiles alter column role type public.app_role using role::public.app_role;
alter table public.halaqas add column supervisor_id uuid;
create table public.associations(id uuid primary key,status text,subscription_expires_at date,grace_days int);
drop function public."current_role"();
\ir ../../../docs/audits/stability-p0-r2-20261206/live-scope-fixture-definitions.sql

alter table public.attendance_records add column id uuid primary key default gen_random_uuid();
insert into public.recitation_entries(id,session_id,student_id,activity_type,pages_count)
select gen_random_uuid(),session_id,student_id,'hifz',1 from public.attendance_records where status='present';
\ir ../proposals/report_v2_session_evidence_candidate.sql

create function public.fixture_id(n integer) returns uuid language sql immutable as $$
 select ('00000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid
$$;
insert into public.profiles(id,role,active,approval_status) values
 (fixture_id(51),'teacher',false,'approved'),(fixture_id(52),'teacher',true,'pending'),
 (fixture_id(53),'student',true,'approved'),(fixture_id(54),'observer',true,'approved');
insert into public.halaqa_teachers select fixture_id(11),fixture_id(n) from generate_series(51,54) n;
-- Moving the current primary and ending a secondary membership must not move the
-- recorded sessions between circles or imply an expected historical roster.
update public.students set halaqa_id=fixture_id(13) where id=fixture_id(21);
update public.student_halaqa_memberships set status='completed',ended_at='2026-11-28';

set role authenticated;
do $test$
declare n integer; b jsonb; h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30';
begin
 if (select count(*) from unnest(array['sessions','attendance_records','recitation_entries','student_halaqa_memberships']) r
     where row_security_active(r::regclass))<>4 then raise exception 'expected invoker RLS'; end if;
 foreach n in array array[null,2,4,5,6,51,52,53,54] loop
   perform set_config('fixture.actor',coalesce(fixture_id(n)::text,''),true);
   b:=public.report_v2_session_evidence_candidate(h,f,t);
   if b is distinct from '{"status":"denied","official":false}'::jsonb then raise exception 'actor % leaked evidence',n; end if;
 end loop;
 foreach n in array array[1,3,7,8] loop
   perform set_config('fixture.actor',fixture_id(n)::text,true);
   b:=public.report_v2_session_evidence_candidate(h,f,t);
   if b->>'status' is distinct from 'diagnostic' or b->'official' is distinct from 'false'::jsonb
      or b#>>'{attendance,0,studentId}' is distinct from fixture_id(21)::text
      or b#>>'{recitationLinks,0,sessionId}' is distinct from fixture_id(31)::text
      or b::text like '%'||fixture_id(32)::text||'%'
      or jsonb_array_length(b->'secondaryMemberships') is distinct from 0
      or (b->'blockers' ? 'HISTORICAL_ROSTER_UNPROVEN') is not true then raise exception 'historical scope incorrect for %',n; end if;
 end loop;
 -- Query base tables directly to detect regressions masked by the RPC's scope filter.
 perform set_config('fixture.actor',fixture_id(3)::text,true);
 if (select count(*) from public.sessions)<>1 or (select count(*) from public.attendance_records)<>1
 or (select count(*) from public.recitation_entries)<>1 or exists(select 1 from public.student_halaqa_memberships)
 then raise exception 'post-transfer RLS isolation failed'; end if;
 perform set_config('fixture.actor',fixture_id(4)::text,true);
 if (select count(*) from public.student_halaqa_memberships where ended_at='2026-11-28')<>1
 then raise exception 'dated secondary evidence lost'; end if;
 b:=public.report_v2_session_evidence_candidate(fixture_id(12),f,t);
 if jsonb_array_length(b->'attendance') is distinct from 2 or b::text like '%'||fixture_id(31)::text||'%'
 or jsonb_array_length(b->'secondaryMemberships') is distinct from 1
 or b#>>'{secondaryMemberships,0,studentId}' is distinct from fixture_id(21)::text
 or b#>>'{secondaryMemberships,0,endedAt}' is distinct from '2026-11-28'
 or b#>>'{secondaryMemberships,0,currentStatus}' is distinct from 'completed'
 or (b->'blockers' ? 'HISTORICAL_ROSTER_UNPROVEN') is not true
 then raise exception 'secondary scope incorrect'; end if;
 b:=public.report_v2_session_evidence_candidate(fixture_id(12),'2026-11-29','2026-11-30');
 if jsonb_array_length(b->'secondaryMemberships') is distinct from 0 then raise exception 'expired secondary membership overlaps period'; end if;
 perform set_config('fixture.actor',fixture_id(2)::text,true);
 if public.report_v2_session_evidence_candidate(fixture_id(13),f,t)->>'status' is distinct from 'diagnostic'
 or public.report_v2_session_evidence_candidate(fixture_id(14),f,t)->>'status' is distinct from 'denied'
 then raise exception 'tenant boundary incorrect'; end if;
end $test$;
reset role;
delete from public.halaqa_teachers where teacher_id=fixture_id(3);
set role authenticated;
do $revoked$
begin
 perform set_config('fixture.actor',fixture_id(3)::text,true);
 if public.report_v2_session_evidence_candidate(fixture_id(11),'2026-11-01','2026-11-30')
    is distinct from '{"status":"denied","official":false}'::jsonb then raise exception 'revoked assignment accepted'; end if;
 if public.report_v2_session_evidence_candidate(fixture_id(11),'4713-01-01 BC','5874897-12-31')->>'status'
    is distinct from 'invalid_request' then raise exception 'extreme period accepted'; end if;
end $revoked$;
reset role;
select 'PASS report evidence: audited helpers, RC21, Phase 4 RLS, transfer, revocation and period bounds';
