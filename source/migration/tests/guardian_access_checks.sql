set role authenticated;
select public.require_live_account();
reset role;
update profiles set active=false where id=current_setting('test.uid')::uuid;
do $$begin
 perform public.require_live_account(); raise exception 'inactive accepted';
exception when sqlstate 'HA401' then null; end$$;
update profiles set active=true where id=current_setting('test.uid')::uuid;
delete from auth.users where id=current_setting('test.uid')::uuid;
do $$begin
 perform public.require_live_account(); raise exception 'deleted accepted';
exception when sqlstate 'HA401' then null; end$$;
insert into auth.users values(auth.uid());
select public.require_live_account();
delete from auth.sessions where id=current_setting('test.uid')::uuid;
do $$begin
 perform public.require_live_account(); raise exception 'revoked session accepted';
exception when sqlstate 'HA401' then null; end$$;
