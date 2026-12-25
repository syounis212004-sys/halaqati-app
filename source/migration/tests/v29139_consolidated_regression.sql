\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Fixture only'; end if;
 if (select count(*) from pg_policies where schemaname='public' and (qual ilike '%assoc_of_certificate_policy(%' or with_check ilike '%assoc_of_certificate_policy(%'))<>8 then raise exception 'Expected eight rebound policies'; end if;
 if has_schema_privilege('authenticated','competition_v2_private','USAGE') or has_function_privilege('authenticated','competition_v2_private.prune_change_journal()','EXECUTE') or has_function_privilege('authenticated','competition_v2_private.register_verified_jobs()','EXECUTE') then raise exception 'Private maintenance exposed'; end if;
end $$;
-- Existing lifecycle/privacy tests issue an award and establish test.linked_cert.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000006',false);
set role authenticated;
do $$ begin
 if public.assoc_of_certificate(current_setting('test.linked_cert')::uuid) is not null then raise exception 'Foreign guardian obtained linked certificate association'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ begin
 if public.assoc_of_certificate(current_setting('test.linked_cert')::uuid) is distinct from '10000000-0000-0000-0000-000000000001'::uuid then raise exception 'Owner lost permitted linked association'; end if;
end $$;
reset role;
-- Ready cursor, a committed backdated event, then pruning in a separate transaction.
select set_config('test.prune_cursor',public.contest_v2_delta(current_setting('test.delta_contest')::uuid,current_setting('test.delta_p_day')::date,null,200)->>'cursor',false);
do $$ begin
 if current_setting('test.prune_cursor',true) is null or current_setting('test.prune_cursor',true)='' then raise exception 'Expected baseline ready cursor'; end if;
end $$;
insert into competition_v2_private.change_journal(change_kind,contest_id,operation,recorded_at)
values ('scope_reset',current_setting('test.delta_contest')::uuid,'UPDATE',clock_timestamp()-interval '46 days');
do $$ begin
 if competition_v2_private.prune_change_journal()<>1 then raise exception 'Expected exactly one expired event'; end if;
 if (select pruned_max_xid from competition_v2_private.journal_retention where singleton) is null then raise exception 'Missing retention fence'; end if;
end $$;
do $$ declare x jsonb; begin
 x:=public.contest_v2_delta(current_setting('test.delta_contest')::uuid,current_setting('test.delta_p_day')::date,current_setting('test.prune_cursor'),200);
 if x->>'fallback_required' is distinct from 'true' or x->>'purge_cached' is distinct from 'true' then raise exception 'Old cursor advanced over pruned event: %',x; end if;
 x:=public.contest_v2_delta(current_setting('test.delta_contest')::uuid,current_setting('test.delta_p_day')::date,null,200);
 if x->>'fallback_required' is distinct from 'false' or x->>'snapshot' is distinct from 'true' then raise exception 'Fresh snapshot failed after pruning: %',x; end if;
end $$;
select 'Consolidated: policy bindings, linked association visibility and retention fence passed' as result;
