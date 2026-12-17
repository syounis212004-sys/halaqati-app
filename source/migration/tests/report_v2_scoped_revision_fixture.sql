-- Disposable empty Postgres 17 database only.
\set ON_ERROR_STOP on
\ir report_v2_core_revision_fixture.sql
create table public.associations(id uuid primary key);
create table public.halaqa_teachers(teacher_id uuid,halaqa_id uuid);
create table public.halaqa_supervisors(supervisor_id uuid,halaqa_id uuid);
create table public.student_halaqa_memberships(student_id uuid,halaqa_id uuid);
grant select on public.associations to authenticated;
\ir ../proposals/report_v2_scoped_revision.sql
set role authenticated;
select set_config('fixture.actor',fixture_id(1)::text,false);
do $$
declare h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30';
 b jsonb; rev text; old text; started timestamptz;
begin
 b:=public.report_v2_atomic_revision(h,f,t,'all','all',null);
 old:=b->>'revision';
 if b->>'status' is distinct from 'snapshot' or
 (b-'revision') is distinct from (public.report_v2_scoped_revision(h,f,t,'all','all',null)-'revision')
 then raise exception 'snapshot mismatch %',b->>'status'; end if;
 rev:=public.report_v2_scoped_revision(h,f,t,'all','all',null)->>'revision';
 perform set_config('fixture.clock',rev,false);
 for i in 1..32 loop
  foreach rev in array array[old,current_setting('fixture.clock')] loop
   started:=clock_timestamp();
   b:=case when rev=old then public.report_v2_atomic_revision(h,f,t,'all','all',rev)
     else public.report_v2_scoped_revision(h,f,t,'all','all',rev) end;
   if b->>'status' is distinct from 'match' or b->'snapshot' is distinct from 'null'::jsonb
   then raise exception 'unexpected proof %',b->>'status'; end if;
   if i>2 then insert into benchmark values(case when rev=old then 'old_hash' else 'clock' end,
    extract(epoch from clock_timestamp()-started)*1000,octet_length(b::text)); end if;
  end loop;
 end loop;
end $$;
reset role;
select 'SCOPED' as marker,route,count(*) as trials,
 round(percentile_disc(.5) within group(order by elapsed_ms)::numeric,3) as median_ms,
 round(percentile_disc(.95) within group(order by elapsed_ms)::numeric,3) as p95_ms,
 round(avg(bytes)) as response_bytes
 from benchmark where route in ('old_hash','clock') group by route order by route;

-- Compare every mutation with a fresh cold proof. Only the synthetic owner's
-- block mutates data; all RPC calls execute under the actual authenticated role.
create function public.fixture_expect(wanted text) returns void language plpgsql as $$
declare h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30'; b jsonb;
begin
 if current_user<>'authenticated' then raise exception 'incorrect fixture role'; end if;
 b:=public.report_v2_scoped_revision(h,f,t,'all','all',current_setting('fixture.clock'));
 if b->>'status' is distinct from wanted then raise exception 'wanted %, got %',wanted,b->>'status'; end if;
 if wanted='changed' then
  b:=public.report_v2_scoped_revision(h,f,t,'all','all',null);
  if b->>'status' is distinct from 'snapshot' then raise exception 'cold read failed %',b->>'status'; end if;
  perform set_config('fixture.clock',b->>'revision',false);
 end if;
end $$;
do $$ begin
 if has_function_privilege('anon','public.report_v2_scoped_revision(uuid,date,date,text,text,text)','EXECUTE')
 or has_table_privilege('authenticated','report_clock.versions','UPDATE')
 then raise exception 'unexpected privileges'; end if;
end $$;
update public.students set full_name='Unrelated' where id=fixture_id(22);
set role authenticated;
select fixture_expect('match');
select set_config('fixture.actor',fixture_id(2)::text,false);
select fixture_expect('denied');
do $$ begin
 if exists(select from report_clock.versions where scope=fixture_id(11)) then raise exception 'foreign version exposed'; end if;
end $$;
select set_config('fixture.actor',fixture_id(1)::text,false);
reset role;
update public.recitation_entries set points=2 where session_id=fixture_id(14);
do $$ begin
 if (select count(*) from report_clock.versions where kind='session')<>1 then raise exception 'bulk amplified'; end if;
end $$;
set role authenticated;
select fixture_expect('changed');
reset role;
delete from public.recitation_entries where id=fixture_id(1001);
set role authenticated;
select fixture_expect('changed');
reset role;
insert into public.attendance_records values(fixture_id(50),fixture_id(12),fixture_id(14),'present');
set role authenticated;
select fixture_expect('changed');
reset role;
update public.student_categories set name='Renamed' where id=fixture_id(13);
set role authenticated;
select fixture_expect('changed');
reset role;
update public.centers set logo_path='updated' where id=fixture_id(10);
set role authenticated;
select fixture_expect('changed');
reset role;
update public.halaqas set logo_path='updated' where id=fixture_id(11);
set role authenticated;
select fixture_expect('changed');
reset role;
insert into public.student_halaqa_memberships values(fixture_id(12),fixture_id(11));
set role authenticated;
select fixture_expect('changed');
reset role;
update public.student_halaqa_memberships set halaqa_id=fixture_id(21);
set role authenticated;
select fixture_expect('changed');
reset role;
truncate public.attendance_records;
set role authenticated;
select fixture_expect('changed');
reset role;
update public.profiles set frozen=true where id=fixture_id(1);
set role authenticated;
select fixture_expect('denied');
reset role;
update public.profiles set frozen=false where id=fixture_id(1);
set role authenticated;
select fixture_expect('changed');
reset role;
delete from public.fixture_grants where actor=fixture_id(1);
set role authenticated;
select fixture_expect('denied');
reset role;
select 'PASS' as pass;
