-- Stage 1. A stable 1/16 bucket of teachers only. No authorization is granted here.
-- Rollback by restoring the original SELECT false body. Existing proofs fail closed.
begin;
set local lock_timeout='3s';
do $guard$
begin
 if not exists (
  select from pg_catalog.pg_proc where oid='public.report_v2_atomic_revision_enabled()'::regprocedure
   and lower(trim(prosrc))='select false' and not prosecdef and provolatile='s'
   and has_function_privilege('authenticated',oid,'execute')
   and not has_function_privilege('anon',oid,'execute')
   and not has_function_privilege('service_role',oid,'execute')
 ) then raise exception 'gate definition or ACL changed'; end if;
end $guard$;
create or replace function public.report_v2_atomic_revision_enabled()
returns boolean language sql stable security invoker set search_path=''
as $gate$
 select case when current_user='authenticated' and left(md5(auth.uid()::text),1)='c'
 then coalesce(public."current_role"()::text='teacher',false) else false end
$gate$;
commit;
