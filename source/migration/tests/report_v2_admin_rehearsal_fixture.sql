-- Disposable database fixture only. The core fixture installs all claim and RLS scaffolding.
\set ON_ERROR_STOP on
\ir report_v2_core_revision_fixture.sql
-- Mirror the currently deployed teacher-only gate before adding the rehearsal case.
create or replace function public.report_v2_atomic_revision_enabled()
returns boolean language sql stable security invoker set search_path=''
as $gate$
 select case when current_user='authenticated' and left(md5(auth.uid()::text),1)='c'
 then coalesce(public."current_role"()::text='teacher',false) else false end
$gate$;
update public.profiles set role='admin' where id in (fixture_id(1),fixture_id(3));
select set_config('halaqati.rehearsal_admin',fixture_id(1)::text,false);
\ir ../proposals/report_v2_named_admin_rehearsal.sql
set role authenticated;
select set_config('fixture.atomic','on',false),set_config('fixture.actor',fixture_id(1)::text,false);
do $test$
declare h uuid:=fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30';
 snap jsonb; fresh jsonb;
begin
 if not public.report_v2_atomic_revision_enabled() then raise exception 'named QA admin has no fast path'; end if;
 snap:=public.report_v2_atomic_revision(h,f,t,'all','all',null);
 if snap->>'status' is distinct from 'snapshot' then raise exception 'no authorized snapshot: %',snap; end if;
 fresh:=public.report_v2_atomic_revision(h,f,t,'all','all',snap->>'revision');
 if fresh->>'status' is distinct from 'match' or fresh->'snapshot' is distinct from 'null'::jsonb
 or octet_length(fresh::text)>=octet_length(snap::text) then raise exception 'no compact freshness proof'; end if;
 fresh:=public.report_v2_atomic_revision(fixture_id(21),f,t,'all','all',null);
 if fresh->>'status' is distinct from 'denied' then raise exception 'cross-circle permission changed'; end if;
end $test$;
select set_config('fixture.actor',fixture_id(3)::text,false);
do $test$ begin
 if public.report_v2_atomic_revision_enabled() then raise exception 'unlisted admin eligible'; end if;
end $test$;
reset role;
update public.profiles set frozen=true where id=fixture_id(1);
set role authenticated;
select set_config('fixture.actor',fixture_id(1)::text,false);
do $test$ begin
 if coalesce(public.report_v2_atomic_revision(fixture_id(11),'2026-11-01','2026-11-30','all','all',null)->>'status','') not in ('denied','unsupported')
 then raise exception 'frozen QA admin retained report access'; end if;
end $test$;
reset role;
select 'ADMIN_REHEARSAL_PASS' as pass;
