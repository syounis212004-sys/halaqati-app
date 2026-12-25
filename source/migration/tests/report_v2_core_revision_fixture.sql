\set ON_ERROR_STOP on
-- Isolated synthetic Postgres 17 fixture. NEVER run against production.
create role anon nologin;
create role authenticated nologin;
create role service_role nologin;
create schema auth;
create function auth.uid() returns uuid language sql stable as
$$ select nullif(current_setting('fixture.actor',true),'')::uuid $$;
grant usage on schema auth to authenticated;
create function public.report_v2_source_capabilities() returns jsonb language sql stable as
$$ select jsonb_build_object('atomicSourcesEnabled',coalesce(current_setting('fixture.atomic',true),'')='on') $$;
create table public.profiles(id uuid primary key,role text,active boolean,frozen boolean,approval_status text);
create table public.centers(id uuid primary key,name text,logo_path text);
create table public.halaqas(id uuid primary key,name text,center_id uuid,logo_path text,active boolean);
create table public.students(id uuid primary key,full_name text,track_code text,category_id uuid,halaqa_id uuid,status text);
create table public.student_categories(id uuid primary key,name text,halaqa_id uuid);
create table public.sessions(id uuid primary key,session_date date,halaqa_id uuid,status text,session_type text);
create table public.attendance_records(id uuid primary key,student_id uuid,session_id uuid,status text);
create table public.recitation_entries(id uuid primary key,student_id uuid,session_id uuid,activity_type text,
 start_surah smallint,start_ayah int,end_surah smallint,end_ayah int,start_page numeric,end_page numeric,
 pages_count numeric,mistakes int,prompts int,safety_percentage numeric,points numeric,evaluation text,
 scoring_version text,created_at timestamptz,teacher_note text);
create table public.fixture_grants(actor uuid,circle uuid,primary key(actor,circle));
create function public.fixture_id(i int) returns uuid language sql immutable as
$$ select ('00000000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid $$;
create function public.fixture_access(h uuid) returns boolean language sql stable as
$$ select exists(select 1 from public.fixture_grants where actor=auth.uid() and circle=h) $$;
grant select on all tables in schema public to authenticated;
alter table public.profiles enable row level security;
create policy p on public.profiles for select to authenticated using(id=auth.uid());
alter table public.fixture_grants enable row level security;
create policy p on public.fixture_grants for select to authenticated using(actor=auth.uid());
alter table public.halaqas enable row level security;
create policy p on public.halaqas for select to authenticated using(public.fixture_access(id));
alter table public.centers enable row level security;
create policy p on public.centers for select to authenticated using(exists(select 1 from public.halaqas h where h.center_id=centers.id));
alter table public.students enable row level security;
create policy p on public.students for select to authenticated using(public.fixture_access(halaqa_id));
alter table public.student_categories enable row level security;
create policy p on public.student_categories for select to authenticated using(public.fixture_access(halaqa_id));
alter table public.sessions enable row level security;
create policy p on public.sessions for select to authenticated using(public.fixture_access(halaqa_id));
alter table public.attendance_records enable row level security;
create policy p on public.attendance_records for select to authenticated using(exists(select 1 from public.sessions s where s.id=session_id));
alter table public.recitation_entries enable row level security;
create policy p on public.recitation_entries for select to authenticated using(exists(select 1 from public.sessions s where s.id=session_id));
insert into public.profiles values(fixture_id(1),'teacher',true,false,'approved'),(fixture_id(2),'teacher',true,false,'approved'),
 (fixture_id(3),'guardian',true,false,'approved'),(fixture_id(4),'teacher',true,true,'approved');
insert into public.centers values(fixture_id(10),'Synthetic center','logo1'),(fixture_id(20),'Other center',null);
insert into public.halaqas values(fixture_id(11),'Synthetic circle',fixture_id(10),'logo2',true),
 (fixture_id(21),'Other circle',fixture_id(20),null,true);
insert into public.fixture_grants values(fixture_id(1),fixture_id(11)),(fixture_id(2),fixture_id(21)),(fixture_id(3),fixture_id(11)),(fixture_id(4),fixture_id(11));
insert into public.student_categories values(fixture_id(13),'Group A',fixture_id(11)),(fixture_id(23),'Other group',fixture_id(21));
insert into public.students values(fixture_id(12),'Synthetic student','general_hifz',fixture_id(13),fixture_id(11),'active'),
 (fixture_id(22),'Other student','general_hifz',fixture_id(23),fixture_id(21),'active');
insert into public.sessions values(fixture_id(14),'2026-11-02',fixture_id(11),'closed','lesson'),
 (fixture_id(15),'2026-11-03',fixture_id(11),'cancelled','lesson'),(fixture_id(24),'2026-11-02',fixture_id(21),'closed','lesson');
insert into public.attendance_records values(fixture_id(16),fixture_id(12),fixture_id(14),'present'),
 (fixture_id(17),fixture_id(12),fixture_id(15),'absent'),(fixture_id(26),fixture_id(22),fixture_id(24),'present');
insert into public.recitation_entries(id,student_id,session_id,activity_type,pages_count,teacher_note)
 values(fixture_id(18),fixture_id(12),fixture_id(14),'hifz',2.5,'synthetic note'),
 (fixture_id(28),fixture_id(22),fixture_id(24),'hifz',3,'foreign note');
\ir ../proposals/report_v2_core_revision_v1.sql
do $$ begin
 if has_function_privilege('anon','public.report_v2_core_revision(uuid,date,date,text)','EXECUTE')
 or has_function_privilege('service_role','public.report_v2_core_revision(uuid,date,date,text)','EXECUTE')
 then raise exception 'unexpected grant'; end if;
end $$;
set role authenticated;
select set_config('fixture.actor',fixture_id(1)::text,false);
do $$ begin
 if public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',null)->>'status'<>'unsupported'
 then raise exception 'installed gate not disabled'; end if;
end $$;
reset role;
-- Enable ONLY this disposable fixture.
create or replace function public.report_v2_core_revision_enabled() returns boolean language sql stable security invoker set search_path='' as $$ select true $$;
set role authenticated;
do $test$
declare b jsonb; rev text; actor int;
begin
 b:=public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',null);
 if b->>'status' is distinct from 'snapshot' or b->>'role' is distinct from 'teacher'
 or jsonb_array_length(b#>'{snapshot,attendance}')<>1
 or jsonb_array_length(b#>'{snapshot,recitations}')<>1
 or jsonb_array_length(b#>'{snapshot,sessions}')<>1
 or jsonb_array_length(b#>'{snapshot,roster}')<>1
 or b::text like '%foreign note%' or b::text like '%Other student%' then
 raise exception 'snapshot isolation or completeness failed'; end if;
 rev:=b->>'revision';
 if rev !~ '^[0-9a-f]{64}$' then raise exception 'revision malformed'; end if;
 perform set_config('fixture.revision',rev,false);
 b:=public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',rev);
 if b->>'status' is distinct from 'match' or b->'snapshot' is distinct from 'null'::jsonb then
 raise exception 'matching revision returned source bytes or failed'; end if;
 foreach actor in array array[2,3,4] loop
  perform set_config('fixture.actor',fixture_id(actor)::text,false);
  b:=public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',rev);
  if b is distinct from '{"schemaVersion":1,"status":"denied"}'::jsonb then raise exception 'actor % bypassed access',actor; end if;
 end loop;
 perform set_config('fixture.actor',fixture_id(1)::text,false);
end $test$;
reset role;
update public.recitation_entries set teacher_note='foreign changed' where id=fixture_id(28);
set role authenticated;
do $$ begin
 if public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',current_setting('fixture.revision'))->>'status' is distinct from 'match'
 then raise exception 'cross-circle invalidation'; end if;
end $$;
reset role;
update public.recitation_entries set teacher_note='changed' where id=fixture_id(18);
set role authenticated;
do $$ begin
 if public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',current_setting('fixture.revision'))->>'status' is distinct from 'changed'
 then raise exception 'edit did not invalidate'; end if;
 perform set_config('fixture.revision',public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',null)->>'revision',false);
end $$;
reset role;
delete from public.attendance_records where id=fixture_id(16);
set role authenticated;
do $$ begin
 if public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',current_setting('fixture.revision'))->>'status' is distinct from 'changed'
 then raise exception 'deletion did not invalidate'; end if;
 perform set_config('fixture.revision',public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',null)->>'revision',false);
end $$;
reset role;
update public.centers set logo_path='changed' where id=fixture_id(10);
set role authenticated;
do $$ begin
 if public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',current_setting('fixture.revision'))->>'status' is distinct from 'changed'
 then raise exception 'branding did not invalidate'; end if;
 perform set_config('fixture.revision',public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',null)->>'revision',false);
end $$;
reset role;
update public.student_categories set name='Changed group' where id=fixture_id(13);
set role authenticated;
do $$ begin
 if public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',current_setting('fixture.revision'))->>'status' is distinct from 'changed'
 then raise exception 'category did not invalidate'; end if;
 perform set_config('fixture.atomic','on',false);
 if public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',null)->>'status' is distinct from 'unsupported'
 then raise exception 'atomic source override'; end if;
 perform set_config('fixture.atomic','off',false);
end $$;
reset role;
delete from public.fixture_grants where actor=fixture_id(1);
set role authenticated;
do $$ begin
 if public.report_v2_core_revision(fixture_id(11),'2026-11-01','2026-11-30',current_setting('fixture.revision'))->>'status' is distinct from 'denied'
 then raise exception 'revocation not enforced'; end if;
end $$;
reset role;
select 'PASS core revision scope, role, disabled gate, matching proof, edit, deletion, branding, category, revocation, foreign isolation';

-- V2 uses the real existing Atomic source, not a stub or alternate projection.
alter table public.halaqas add column association_id uuid, add column halaqa_type text default 'regular';
alter table public.recitation_entries add column selection_data jsonb;
create table public.student_daily_notes(id uuid primary key,session_id uuid,student_id uuid,behavior text,behavior_score numeric);
create table public.student_guardians(student_id uuid,guardian_id uuid);
grant select on public.student_daily_notes,public.student_guardians to authenticated;
alter table public.student_daily_notes enable row level security;
create policy p on public.student_daily_notes for select to authenticated using(exists(select 1 from public.sessions s where s.id=session_id));
alter table public.student_guardians enable row level security;
create policy p on public.student_guardians for select to authenticated using(guardian_id=auth.uid());
create function public.assoc_ok(uuid) returns boolean language sql stable as $$ select true $$;
create function public.can_manage_halaqa(uuid) returns boolean language sql stable as $$ select public.fixture_access($1) $$;
create function public."current_role"() returns text language sql stable as
$$ select role from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved' $$;
\ir ../proposals/report_v2_atomic_session_candidate.sql
\ir ../proposals/report_v2_atomic_revision_v2.sql
insert into public.fixture_grants values(fixture_id(1),fixture_id(11));
insert into public.attendance_records values(fixture_id(16),fixture_id(12),fixture_id(14),'present');
set role authenticated;
select set_config('fixture.actor',fixture_id(1)::text,false);
select set_config('fixture.atomic','on',false);
do $$ begin
 if public.report_v2_atomic_revision(fixture_id(11),'2026-11-01','2026-11-30','all','all',null)->>'status' is distinct from 'unsupported'
 then raise exception 'v2 enabled unexpectedly'; end if;
end $$;
reset role;
create or replace function public.report_v2_atomic_revision_enabled() returns boolean language sql stable security invoker set search_path='' as $$ select true $$;
set role authenticated;
do $v2$
declare h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30'; b jsonb; old jsonb; rev text; actor int;
begin
 b:=public.report_v2_atomic_revision(h,f,t,'all','all',null);
 old:=public.report_v2_atomic_session_candidate(h,f,t,'all','all',null,'session');
 if b->>'status' is distinct from 'snapshot' or b#>'{snapshot,atomic}' is distinct from old
 or jsonb_array_length(b#>'{snapshot,roster}')<>1 or jsonb_array_length(b#>'{snapshot,sessions}')<>1
 or b::text like '%Other student%' then raise exception 'V2 atomic parity failed: %',b->>'status'; end if;
 rev:=b->>'revision'; perform set_config('fixture.v2_revision',rev,false);
 b:=public.report_v2_atomic_revision(h,f,t,'all','all',rev);
 if b->>'status' is distinct from 'match' or b->'snapshot' is distinct from 'null'::jsonb
 then raise exception 'V2 proof failed'; end if;
 b:=public.report_v2_atomic_revision(h,f,t,'general_hifz','lesson',null);
 if b#>'{snapshot,atomic}' is distinct from public.report_v2_atomic_session_candidate(h,f,t,'general_hifz','lesson',null,'session')
 then raise exception 'filtered atomic parity failed'; end if;
 foreach actor in array array[2,3,4] loop
  perform set_config('fixture.actor',fixture_id(actor)::text,false);
  if public.report_v2_atomic_revision(h,f,t,'all','all',rev)->>'status' is distinct from 'denied'
  then raise exception 'V2 leaked to actor %',actor; end if;
 end loop;
 perform set_config('fixture.actor',fixture_id(1)::text,false);
end $v2$;
reset role;
update public.recitation_entries set points=12.5 where id=fixture_id(18);
set role authenticated;
do $$ begin
 if public.report_v2_atomic_revision(fixture_id(11),'2026-11-01','2026-11-30','all','all',current_setting('fixture.v2_revision'))->>'status' is distinct from 'changed'
 then raise exception 'V2 missed recitation update'; end if;
end $$;
reset role;
delete from public.fixture_grants where actor=fixture_id(1);
set role authenticated;
do $$ begin
 if public.report_v2_atomic_revision(fixture_id(11),'2026-11-01','2026-11-30','all','all',current_setting('fixture.v2_revision'))->>'status' is distinct from 'denied'
 then raise exception 'V2 missed revoked scope'; end if;
end $$;
reset role;
insert into public.fixture_grants values(fixture_id(1),fixture_id(11));
-- 900 additional recitations, no production data. Interleaved independent trials, server-only.
insert into public.recitation_entries(id,student_id,session_id,activity_type,pages_count,points)
 select fixture_id(1000+i),fixture_id(12),fixture_id(14),'new_hifz',1,10 from generate_series(1,900) i;
analyze public.recitation_entries;
create temp table benchmark(route text, elapsed_ms double precision, bytes int);
grant insert,select on benchmark to authenticated;
set role authenticated;
do $bench$
declare h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30'; b jsonb; rev text; started timestamptz; i int; pass int;
begin
 b:=public.report_v2_atomic_revision(h,f,t,'all','all',null);
 if b->>'status' is distinct from 'snapshot' then raise exception 'benchmark missing snapshot'; end if;
 rev:=b->>'revision';
 -- warmups
 for i in 1..3 loop
  perform public.report_v2_atomic_session_candidate(h,f,t,'all','all',null,'session');
  perform public.report_v2_atomic_revision(h,f,t,'all','all',rev);
 end loop;
 for i in 1..30 loop
  for pass in 0..1 loop
   if (i+pass)%2=0 then
    started:=clock_timestamp();
    b:=public.report_v2_atomic_session_candidate(h,f,t,'all','all',null,'session');
    if b->>'status' is distinct from 'diagnostic' then raise exception 'bad baseline'; end if;
    insert into benchmark values('old_full_atomic_only',extract(epoch from clock_timestamp()-started)*1000,octet_length(b::text));
   else
    started:=clock_timestamp();
    b:=public.report_v2_atomic_revision(h,f,t,'all','all',rev);
    if b->>'status' is distinct from 'match' then raise exception 'bad proof'; end if;
    insert into benchmark values('new_revision',extract(epoch from clock_timestamp()-started)*1000,octet_length(b::text));
   end if;
  end loop;
  started:=clock_timestamp();
  b:=public.report_v2_atomic_revision(h,f,t,'all','all',null);
  if b->>'status' is distinct from 'snapshot' then raise exception 'bad snapshot'; end if;
  insert into benchmark values('new_full_snapshot',extract(epoch from clock_timestamp()-started)*1000,octet_length(b::text));
 end loop;
end $bench$;
reset role;
select 'BENCHMARK_SQL_V2' as marker,route,count(*) as trials,
 round(percentile_disc(.5) within group(order by elapsed_ms)::numeric,3) as median_ms,
 round(percentile_disc(.95) within group(order by elapsed_ms)::numeric,3) as p95_ms,
 round(avg(bytes)) as response_bytes
 from benchmark group by route order by route;
select 'PASS unified atomic proof: exact atomic JSON, filtered projection, denied actor, changed points, revocation, 30 trials per route';

-- Repeat with the optimized actual function and the identical source fixture/runner.
\ir ../proposals/report_v2_atomic_revision_v2_hash.sql
set role authenticated;
do $opt$
declare h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30'; b jsonb; rev text;
begin
 b:=public.report_v2_atomic_revision(h,f,t,'all','all',null);
 if b->>'status' is distinct from 'snapshot'
 or b#>'{snapshot,atomic}' is distinct from public.report_v2_atomic_session_candidate(h,f,t,'all','all',null,'session')
 then raise exception 'optimized snapshot parity'; end if;
 rev:=b->>'revision';
 perform set_config('fixture.opt_revision',rev,false);
 if public.report_v2_atomic_revision(h,f,t,'all','all',rev)->>'status' is distinct from 'match'
 then raise exception 'optimized proof mismatch'; end if;
 perform set_config('fixture.actor',fixture_id(2)::text,false);
 if public.report_v2_atomic_revision(h,f,t,'all','all',rev)->>'status' is distinct from 'denied'
 then raise exception 'optimized proof foreign access'; end if;
 perform set_config('fixture.actor',fixture_id(1)::text,false);
end $opt$;
reset role;
update public.recitation_entries set points=13 where id=fixture_id(18);
set role authenticated;
do $$ begin
 if public.report_v2_atomic_revision(fixture_id(11),'2026-11-01','2026-11-30','all','all',current_setting('fixture.opt_revision'))->>'status' is distinct from 'changed'
 then raise exception 'optimized proof missed changed points'; end if;
end $$;
reset role;
update public.recitation_entries set points=12.5 where id=fixture_id(18);
truncate benchmark;
set role authenticated;
do $bench$
declare h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30'; b jsonb; rev text; started timestamptz; i int; pass int;
begin
 b:=public.report_v2_atomic_revision(h,f,t,'all','all',null);
 if b->>'status' is distinct from 'snapshot' then raise exception 'benchmark missing snapshot'; end if;
 rev:=b->>'revision';
 -- warmups
 for i in 1..3 loop
  perform public.report_v2_atomic_session_candidate(h,f,t,'all','all',null,'session');
  perform public.report_v2_atomic_revision(h,f,t,'all','all',rev);
 end loop;
 for i in 1..30 loop
  for pass in 0..1 loop
   if (i+pass)%2=0 then
    started:=clock_timestamp();
    b:=public.report_v2_atomic_session_candidate(h,f,t,'all','all',null,'session');
    if b->>'status' is distinct from 'diagnostic' then raise exception 'bad baseline'; end if;
    insert into benchmark values('old_full_atomic_only',extract(epoch from clock_timestamp()-started)*1000,octet_length(b::text));
   else
    started:=clock_timestamp();
    b:=public.report_v2_atomic_revision(h,f,t,'all','all',rev);
    if b->>'status' is distinct from 'match' then raise exception 'bad proof'; end if;
    insert into benchmark values('new_revision',extract(epoch from clock_timestamp()-started)*1000,octet_length(b::text));
   end if;
  end loop;
  started:=clock_timestamp();
  b:=public.report_v2_atomic_revision(h,f,t,'all','all',null);
  if b->>'status' is distinct from 'snapshot' then raise exception 'bad snapshot'; end if;
  insert into benchmark values('new_full_snapshot',extract(epoch from clock_timestamp()-started)*1000,octet_length(b::text));
 end loop;
end $bench$;
reset role;
select 'BENCHMARK_SQL_V2_OPT' as marker,route,count(*) as trials,
 round(percentile_disc(.5) within group(order by elapsed_ms)::numeric,3) as median_ms,
 round(percentile_disc(.95) within group(order by elapsed_ms)::numeric,3) as p95_ms,
 round(avg(bytes)) as response_bytes
 from benchmark group by route order by route;
select 'PASS optimized proof parity, change, isolation and repeat benchmark';
