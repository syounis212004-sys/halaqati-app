\set ON_ERROR_STOP on
\ir report_v2_forward_membership_observation.sql
alter table public.students add column full_name text;
update public.students set full_name='Synthetic '||id::text,track_code='general_hifz';
alter table public.recitation_entries
 add column start_surah smallint,add column start_ayah integer,add column end_surah smallint,add column end_ayah integer,
 add column start_page numeric,add column end_page numeric,add column mistakes integer,add column prompts integer,add column safety_percentage numeric,add column evaluation text,add column scoring_version text default 'v4';
alter table public.recitation_entries add column points numeric,add column selection_data jsonb;
alter table public.student_daily_notes add column id uuid default gen_random_uuid(),add column behavior text,add column behavior_score smallint,add column private_comment text;
-- Synthetic fixture adds guardian-link read permission with explicit ownership RLS.
alter table public.student_guardians enable row level security;
grant select on public.student_guardians to authenticated;
create policy report_fixture_guardian_link on public.student_guardians for select to authenticated using(guardian_id=auth.uid());
\ir ../proposals/report_v2_atomic_session_candidate.sql
-- Explicit fixtures for two same-day sessions, cancelled session, transfer, filters and missing identity.
update public.sessions set status='closed' where id=fixture_id(31);
insert into public.sessions(id,halaqa_id,session_date,session_type,status) values
 (fixture_id(71),fixture_id(11),'2026-11-28','review','closed'),
 (fixture_id(72),fixture_id(11),'2026-11-28','review','cancelled');
insert into public.attendance_records(session_id,student_id,status) values
 (fixture_id(71),fixture_id(21),'absent'),(fixture_id(72),fixture_id(21),'present');
insert into public.recitation_entries(id,session_id,student_id,activity_type,pages_count)
 values(fixture_id(73),fixture_id(71),fixture_id(21),'hifz',2.5);
update public.recitation_entries set evaluation='good',safety_percentage=90 where id=fixture_id(73);
set role authenticated;
do $test$
declare b jsonb; h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30'; actor integer;
begin
 foreach actor in array array[null,2,4,5,6,7,51,52,53,54] loop
  perform set_config('fixture.actor',coalesce(fixture_id(actor)::text,''),true);
  b:=public.report_v2_atomic_session_candidate(h,f,t,'all','all',null);
  if b is distinct from '{"status":"denied","official":false}'::jsonb then raise exception 'actor % leaked atomic rows: %',actor,b->>'status'; end if;
 end loop;
 perform set_config('fixture.actor',fixture_id(1)::text,true);
 b:=public.report_v2_atomic_session_candidate(h,f,t,'all','all',null);
 if b->>'status' is distinct from 'diagnostic' or b->>'readMethod' is distinct from 'single_statement'
 or b->'official' is distinct from 'false'::jsonb or b->>'historicalRoster' is distinct from 'unknown'
 or jsonb_array_length(b->'sessions')<>2 or jsonb_array_length(b->'attendance')<>2 or jsonb_array_length(b->'recitations')<>2
 or b::text like '%'||fixture_id(72)::text||'%' then raise exception 'bad atomic result: %',b; end if;
 b:=public.report_v2_atomic_session_candidate(h,f,t,'general_hifz','review',fixture_id(21));
 if jsonb_array_length(b->'sessions')<>1 or jsonb_array_length(b->'attendance')<>1
 or b#>>'{recitations,0,evaluation}' is distinct from 'good' or b#>>'{recitations,0,scoringVersion}' is distinct from 'v4'
 or b#>>'{recitations,0,pages}' is distinct from '2.5' or b#>>'{attendance,0,status}' is distinct from 'absent'
 then raise exception 'filters not bound'; end if;
 b:=public.report_v2_atomic_session_candidate(h,f,t,'tathbit','all',null);
 if jsonb_array_length(b->'attendance')<>0 or jsonb_array_length(b->'recitations')<>0 then raise exception 'track filter ignored'; end if;
 if public.report_v2_atomic_session_candidate(h,f,t,'invalid','all',null)->>'status' is distinct from 'invalid_request'
 then raise exception 'invalid filter accepted'; end if;
end $test$;
reset role;
-- The source retains historical session rows while identity RLS may deny the moved student.
update public.students set halaqa_id=fixture_id(13) where id=fixture_id(21);
set role authenticated;
do $moved$
declare b jsonb;
begin
 perform set_config('fixture.actor',fixture_id(1)::text,true);
 b:=public.report_v2_atomic_session_candidate(fixture_id(11),'2026-11-01','2026-11-30','all','all',null);
 if jsonb_array_length(b->'attendance')<>2 then raise exception 'transfer erased old session evidence'; end if;
 perform set_config('fixture.actor',fixture_id(4)::text,true);
 if public.report_v2_atomic_session_candidate(fixture_id(11),'2026-11-01','2026-11-30','all','all',null)->>'status' is distinct from 'denied'
 then raise exception 'foreign circle exposed'; end if;
end $moved$;
reset role;
-- Separate family projections: no private notes, no unrelated source rows.
update public.students set halaqa_id=fixture_id(11) where id=fixture_id(21);
update public.recitation_entries set points=12.5,selection_data='{"tilawah_assessment":{"overall_score":88},"private":"never-return"}'::jsonb where id=fixture_id(73);
insert into public.student_daily_notes(id,session_id,student_id,behavior,behavior_score,private_comment)
 values(fixture_id(74),fixture_id(71),fixture_id(21),'good',4,'private-note-never-return');
set role authenticated;
do $families$
declare b jsonb; h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30';
begin
 perform set_config('fixture.actor',fixture_id(1)::text,true);
 b:=public.report_v2_atomic_session_candidate(h,f,t,'all','review',fixture_id(21),'individual');
 if b->>'family' is distinct from 'individual' or jsonb_array_length(b->'behavior')<>1
 or b#>>'{behavior,0,score}' is distinct from '4' or b#>>'{recitations,0,points}' is distinct from '12.5'
 or b::text like '%private-note%' or b::text like '%never-return%' then raise exception 'individual evidence or redaction wrong'; end if;
 b:=public.report_v2_atomic_session_candidate(h,f,t,'all','review',null,'behavior');
 if jsonb_array_length(b->'behavior')<>1 or jsonb_array_length(b->'attendance')<>0 or jsonb_array_length(b->'recitations')<>0
 then raise exception 'behavior source overfetch'; end if;
 b:=public.report_v2_atomic_session_candidate(h,f,t,'all','review',null,'points');
 if jsonb_array_length(b->'behavior')<>0 or jsonb_array_length(b->'attendance')<>0 or b#>>'{recitations,0,points}' is distinct from '12.5'
 then raise exception 'points source wrong'; end if;
 if public.report_v2_atomic_session_candidate(h,f,t,'all','review',null,'program')->>'status' is distinct from 'denied'
 then raise exception 'regular circle accepted as program'; end if;
 perform set_config('fixture.actor',fixture_id(5)::text,true);
 if public.report_v2_atomic_session_candidate(h,f,t,'all','review',fixture_id(21),'individual')->>'status' is distinct from 'denied'
 then raise exception 'guardian staff endpoint leak'; end if;
end $families$;
reset role;
update public.halaqas set halaqa_type='tilawah' where id=fixture_id(11);
set role authenticated;
do $program$
declare b jsonb;
begin
 perform set_config('fixture.actor',fixture_id(1)::text,true);
 b:=public.report_v2_atomic_session_candidate(fixture_id(11),'2026-11-01','2026-11-30','all','review',null,'program');
 if b->>'status' is distinct from 'diagnostic' or b#>>'{recitations,0,programScore}' is distinct from '88' or b::text like '%never-return%'
 then raise exception 'program projection wrong'; end if;
end $program$;
reset role;
select 'PASS atomic session evidence: scope, closed/cancelled, same day, filters, transfer and family-specific redaction';

-- Restore synthetic guardian assignment removed during the earlier revocation test.
insert into public.student_guardians(student_id,guardian_id) values(fixture_id(21),fixture_id(5));
set role authenticated;
do $guardian$
declare b jsonb; h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30';
begin
 perform set_config('fixture.actor',fixture_id(5)::text,true);
 b:=public.report_v2_atomic_session_candidate(h,f,t,'all','all',fixture_id(21),'guardian');
 if b->>'status' is distinct from 'diagnostic' or jsonb_array_length(b->'attendance')<>2
 or jsonb_array_length(b->'behavior')<>0 or b::text like '%never-return%'
 or exists(select 1 from jsonb_array_elements(b->'recitations') x where x->>'points' is not null)
 then raise exception 'guardian restricted projection failed: %',b->>'status'; end if;
 if public.report_v2_atomic_session_candidate(h,f,t,'all','all',fixture_id(22),'guardian')->>'status' is distinct from 'denied'
 or public.report_v2_atomic_session_candidate(h,f,t,'all','all',null,'guardian')->>'status' is distinct from 'invalid_request'
 then raise exception 'guardian sibling or all-child query accepted'; end if;
 perform set_config('fixture.actor',fixture_id(1)::text,true);
 if public.report_v2_atomic_session_candidate(h,f,t,'all','all',fixture_id(21),'guardian')->>'status' is distinct from 'denied'
 then raise exception 'guardian endpoint accepted staff role'; end if;
end $guardian$;
reset role;
delete from public.student_guardians where guardian_id=fixture_id(5);
set role authenticated;
do $revoked_guardian$ begin
 perform set_config('fixture.actor',fixture_id(5)::text,true);
 if public.report_v2_atomic_session_candidate(fixture_id(11),'2026-11-01','2026-11-30','all','all',fixture_id(21),'guardian')->>'status' is distinct from 'denied' then raise exception 'revoked guardian accepted'; end if;
end $revoked_guardian$;
reset role;
