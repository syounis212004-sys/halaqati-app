set role authenticated;
select public.require_live_account();
reset role;
update profiles set active=false;
do $$begin
 perform public.require_live_account(); raise exception 'inactive accepted';
exception when sqlstate 'HA401' then null; end$$;
update profiles set active=true;
delete from auth.users;
do $$begin
 perform public.require_live_account(); raise exception 'deleted accepted';
exception when sqlstate 'HA401' then null; end$$;
