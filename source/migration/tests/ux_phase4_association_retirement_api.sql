\set ON_ERROR_STOP on
-- Run after phase_four_association_retirement.sql in the disposable fixture.
\ir ../proposals/ux_phase4_association_retirement_api.sql
insert into public.profiles(id,role,is_platform_owner,active) values
 ('00000000-0000-4000-8000-000000000031','admin',true,true),
 ('00000000-0000-4000-8000-000000000032','admin',false,true),
 ('00000000-0000-4000-8000-000000000033','admin',true,false);
insert into public.associations(id) values('00000000-0000-4000-8000-000000000034');
do $acl$ begin
 if has_function_privilege('anon','public.rc_retire_association_v1(uuid)','EXECUTE')
 or has_function_privilege('authenticated','halaqati_lifecycle_private.retire_association(uuid)','EXECUTE')
 or has_table_privilege('authenticated','halaqati_lifecycle_private.association_retirement_ledger','SELECT')
 then raise exception 'retirement ACL regression'; end if;
end $acl$;
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000032',false);
do $denied$ begin
  begin
    perform public.rc_retire_association_v1('00000000-0000-4000-8000-000000000034');
    raise exception 'non-owner permitted';
  exception when insufficient_privilege then null; end;
end $denied$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000033',false);
do $inactive$ begin
  begin
    perform public.rc_retire_association_v1('00000000-0000-4000-8000-000000000034');
    raise exception 'inactive owner permitted';
  exception when insufficient_privilege then null; end;
end $inactive$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000031',false);
do $owner$ begin
  if (public.rc_retire_association_v1('00000000-0000-4000-8000-000000000034')->>'ok')::boolean is distinct from true
     or (public.rc_retire_association_v1('00000000-0000-4000-8000-000000000034')->>'already_retired')::boolean is distinct from true
  then raise exception 'owner retirement or idempotency failed'; end if;
end $owner$;
reset role;
do $post$ begin
 if not exists(select 1 from public.associations where id='00000000-0000-4000-8000-000000000034' and retired_at is not null)
 then raise exception 'retirement not persisted'; end if;
end $post$;
