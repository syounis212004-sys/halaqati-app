-- Stage-only. Run using a disposable/staging database with synthetic data.
-- The operator must set halaqati.rehearsal_admin to the dedicated QA account UUID
-- on the same database session. This leaves the existing teacher cohort unchanged.
begin;
set local lock_timeout='3s';
do $guard$
declare qa uuid := nullif(current_setting('halaqati.rehearsal_admin',true),'')::uuid;
 previous text;
begin
 if qa is null then raise exception 'Explicit staging QA admin UUID required'; end if;
 select btrim(regexp_replace(prosrc,'[[:space:]]+',' ','g')) into previous
 from pg_catalog.pg_proc where oid='public.report_v2_atomic_revision_enabled()'::regprocedure
  and not prosecdef and provolatile='s'
  and has_function_privilege('authenticated',oid,'execute')
  and not has_function_privilege('anon',oid,'execute')
  and not has_function_privilege('service_role',oid,'execute');
 if previous is distinct from
  'select case when current_user=''authenticated'' and left(md5(auth.uid()::text),1)=''c'' then coalesce(public."current_role"()::text=''teacher'',false) else false end'
 then raise exception 'Unexpected existing gate or grants'; end if;
 if not exists(select 1 from public.profiles where id=qa and role::text='admin'
   and active and not frozen and approval_status='approved') then
  raise exception 'QA admin must be active and approved';
 end if;
 execute format($definition$
  create or replace function public.report_v2_atomic_revision_enabled()
  returns boolean language sql stable security invoker set search_path=''
  as $gate$
   select case when current_user='authenticated' then
     case when auth.uid()=%L::uuid and public."current_role"()::text='admin' then true
          when left(md5(auth.uid()::text),1)='c' then coalesce(public."current_role"()::text='teacher',false)
          else false end
   else false end
  $gate$
 $definition$,qa);
end $guard$;
commit;
