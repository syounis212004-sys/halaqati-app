\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Fixture only'; end if;
 if (select enabled from competition_v2_private.config where singleton) then raise exception 'Installer activated feature'; end if;
 if exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname like 'contest_v2_%' and p.proname<>'contest_v2_capabilities' and (has_function_privilege('authenticated',p.oid,'EXECUTE') or has_function_privilege('anon',p.oid,'EXECUTE'))) then raise exception 'Dormant RPC grant exposed'; end if;
 if not exists(select 1 from public.donor_contests where title='legacy announcement') then raise exception 'Legacy contest removed'; end if;
 if not exists(select 1 from pg_policies where policyname='contest_v2_certificate_privacy' and permissive='RESTRICTIVE') then raise exception 'Missing certificate privacy guard'; end if;
end $$;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ begin
 if public.contest_v2_capabilities()->>'enabled' is distinct from 'false' then raise exception 'Capability enabled before rollout'; end if;
 begin
 perform public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],null,public.fixture_rules());
 raise exception 'Dormant create accepted';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
select 'dormant production installer and legacy preservation passed' as result;
-- The existing foundation tests check disabled first, then enable only the disposable fixture.

-- Fixture only: the full suite exercises a simulated activation AFTER verifying the actual dormant grants.
do $$ declare fn record; begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Fixture only'; end if;
 for fn in select p.oid::regprocedure as signature from pg_proc p join pg_namespace n on n.oid=p.pronamespace
 where n.nspname='public' and p.proname like 'contest_v2_%' and p.proname<>'contest_v2_capabilities'
 loop execute format('grant execute on function %s to authenticated',fn.signature); end loop;
end $$;
