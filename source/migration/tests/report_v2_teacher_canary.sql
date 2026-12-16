-- Disposable PostgreSQL 17 fixture only.
\ir report_v2_core_revision_fixture.sql
reset role;
create or replace function public.report_v2_atomic_revision_enabled()
returns boolean language sql stable security invoker set search_path='' as $$ select false $$;
\ir ../proposals/report_v2_teacher_canary.sql
insert into profiles select fixture_id(i),'teacher',true,false,'approved' from generate_series(6000,6200)i;
insert into fixture_grants select id,fixture_id(11) from profiles where id>=fixture_id(6000);
set role authenticated;
select set_config('fixture.atomic','on',false);
do $$
declare i int; b jsonb; r text; chosen uuid;
begin
 for i in 6000..6200 loop
  perform set_config('fixture.actor',fixture_id(i)::text,false);
  if public.report_v2_atomic_revision_enabled() is distinct from (left(md5(fixture_id(i)::text),1)='c')
   then raise exception 'incorrect bucket'; end if;
  if public.report_v2_atomic_revision_enabled() then chosen:=fixture_id(i); end if;
 end loop;
 if chosen is null then raise exception 'no canary'; end if;
 perform set_config('fixture.actor',chosen::text,false);
 b:=public.report_v2_atomic_revision(fixture_id(11),'2026-11-01','2026-11-30','all','all',null);
 r:=b->>'revision';
 if b->>'status' is distinct from 'snapshot' or r is null
 or public.report_v2_atomic_revision(fixture_id(11),'2026-11-01','2026-11-30','all','all',r)->>'status' is distinct from 'match'
 or public.report_v2_atomic_revision(fixture_id(21),'2026-11-01','2026-11-30','all','all',r)->>'status' is distinct from 'denied'
 then raise exception 'canary scope'; end if;
 perform set_config('fixture.proof',r,false);
end $$;
reset role;
do $$
declare mutation text;
begin
 foreach mutation in array array['active=false','active=true,frozen=true','frozen=false,approval_status=''pending''','approval_status=''approved'',role=''guardian''','role=''admin''','role=''supervisor'''] loop
  execute 'update profiles set '||mutation||' where id=auth.uid()';
  set local role authenticated;
  if public.report_v2_atomic_revision_enabled() is distinct from false or
    public.report_v2_atomic_revision(fixture_id(11),'2026-11-01','2026-11-30','all','all',current_setting('fixture.proof'))->>'status' is distinct from 'unsupported'
   then raise exception 'invalid profile reused proof'; end if;
  reset role;
 end loop;
end $$;
select 'teacher_canary_pass' as marker;
