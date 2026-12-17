\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Fixture only'; end if;
 if (select enabled from competition_v2_private.config where singleton) then raise exception 'Preparation enabled competition'; end if;
 if has_function_privilege('authenticated','public.competition_push_probe_complete(uuid,boolean,text)','EXECUTE') then raise exception 'Probe ack exposed'; end if;
 begin
  perform competition_v2_private.activate_verified();
  raise exception 'Activation passed without readiness';
 exception when raise_exception then
  if sqlerrm<>'Firebase dry-run not verified; request a new probe' then raise; end if;
 end;
end $$;
-- Test actual activation and explicit grants, then roll it all back so the
-- inherited dormant verification + simulated lifecycle suite remains unchanged.
begin;
select set_config('test.activation_ticket',(select body->>'ticket' from net.fixture_requests order by id desc limit 1),false);
set role service_role;
do $$ declare t uuid:=current_setting('test.activation_ticket')::uuid; begin
 if public.competition_push_probe_complete(t,true,'29139-push-v1') then raise exception 'Unclaimed probe accepted'; end if;
 if public.competition_push_claim(t)->>'probe' is distinct from 'true' then raise exception 'Dormant probe not accepted'; end if;
 if public.competition_push_probe_complete(t,true,'wrong-version') then raise exception 'Wrong worker version accepted'; end if;
 if not public.competition_push_probe_complete(t,true,'29139-push-v1') then raise exception 'Probe completion rejected'; end if;
 if public.competition_push_probe_complete(t,true,'29139-push-v1') then raise exception 'Probe ack replay accepted'; end if;
end $$;
reset role;
do $$ declare x jsonb; begin
 x:=competition_v2_private.activate_verified();
 if x->>'enabled' is distinct from 'true' or (select count(*) from cron.job where active)<>4 then raise exception 'Guarded activation failed: %',x; end if;
 if (select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname like 'contest_v2_%'
 and has_function_privilege('authenticated',p.oid,'EXECUTE'))<>29 then raise exception 'Explicit RPC grants incomplete'; end if;
end $$;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ begin
 if public.contest_v2_capabilities()->>'enabled' is distinct from 'true' then raise exception 'Android capability mismatch'; end if;
 if has_function_privilege('authenticated','public.competition_push_claim(uuid)','EXECUTE') then raise exception 'Activation leaked service RPC'; end if;
end $$;
reset role;
rollback;
select 'Guarded activation: probe, worker version, explicit grants, four cron jobs and rollback passed' as result;
