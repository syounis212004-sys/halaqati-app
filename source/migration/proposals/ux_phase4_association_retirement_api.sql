-- REVIEW/STAGING ONLY: production already has the private retirement function.
-- Do not apply until full-schema RLS, legacy clients, selector filters, concurrency
-- and rollback are reviewed. Never grant EXECUTE on the original private mutator.
begin;
do $preflight$
begin
  if to_regprocedure('halaqati_lifecycle_private.retire_association(uuid)') is null
    or not exists(select 1 from information_schema.columns where table_schema='public'
        and table_name='associations' and column_name='retired_at')
  then raise exception 'install and verify lifecycle prerequisites first'; end if;
end $preflight$;

-- The private function owns authorization and all atomic preservation checks.
-- Keep a narrow shim in the non-exposed schema; the public facade is INVOKER.
create function halaqati_lifecycle_private.retire_association_for_owner(p_association uuid)
returns jsonb language plpgsql security definer set search_path=''
as $fn$
begin
  if auth.uid() is null or not exists(
    select 1 from public.profiles p where p.id=auth.uid()
      and p.role::text='admin' and p.is_platform_owner and p.active
      and not p.frozen and p.approval_status='approved'
  ) then raise exception 'platform owner required' using errcode='42501'; end if;
  if p_association is null then raise exception 'association required' using errcode='22023'; end if;
  return halaqati_lifecycle_private.retire_association(p_association);
end $fn$;
revoke all on function halaqati_lifecycle_private.retire_association_for_owner(uuid) from public,anon,authenticated;
grant usage on schema halaqati_lifecycle_private to authenticated;
grant execute on function halaqati_lifecycle_private.retire_association_for_owner(uuid) to authenticated;

create function public.rc_retire_association_v1(p_association uuid)
returns jsonb language sql security invoker set search_path=''
as $fn$ select halaqati_lifecycle_private.retire_association_for_owner(p_association) $fn$;
revoke all on function public.rc_retire_association_v1(uuid) from public,anon,authenticated;
grant execute on function public.rc_retire_association_v1(uuid) to authenticated;
commit;
