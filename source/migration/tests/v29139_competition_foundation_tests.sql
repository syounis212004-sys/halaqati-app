\set ON_ERROR_STOP on
-- Tests deliberately refer to the real candidate RPCs. No production account or dataset.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000003',false);
set role authenticated;
do $$ begin
 if public.contest_v2_capabilities()->>'enabled' is distinct from 'false' then raise exception 'Feature must default disabled'; end if;
 begin
  perform public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'center',array['20000000-0000-0000-0000-000000000001'::uuid],null,public.fixture_rules());
  raise exception 'Disabled feature accepted creation';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
update competition_v2_private.config set enabled=true where singleton;
set role authenticated;
do $$ declare a jsonb; b jsonb; op uuid:=gen_random_uuid(); begin
 a:=public.contest_v2_create(op,public.fixture_meta(),'center',array['20000000-0000-0000-0000-000000000001'::uuid],null,public.fixture_rules());
 if a->>'approval_status' is distinct from 'pending' then raise exception 'Expected pending creation'; end if;
 b:=public.contest_v2_create(op,public.fixture_meta(),'center',array['20000000-0000-0000-0000-000000000001'::uuid],null,public.fixture_rules());
 if a is distinct from b then raise exception 'Replay did not return original identity'; end if;
 begin
  perform public.contest_v2_create(op,public.fixture_meta()||'{"title":"Changed"}','center',array['20000000-0000-0000-0000-000000000001'::uuid],null,public.fixture_rules());
  raise exception 'Reused op accepted changed payload';
 exception when invalid_parameter_value then null; end;
 begin
  perform public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'multiple_halaqas',array['30000000-0000-0000-0000-000000000001'::uuid,'30000000-0000-0000-0000-000000000003'::uuid],null,public.fixture_rules());
  raise exception 'Foreign circle accepted';
 exception when insufficient_privilege then null; end;
 begin
  perform public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'center',array['20000000-0000-0000-0000-000000000001'::uuid],array['40000000-0000-0000-0000-000000000003'::uuid],public.fixture_rules());
  raise exception 'Foreign participant accepted';
 exception when insufficient_privilege then null; end;
 begin
  perform public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'center',array['20000000-0000-0000-0000-000000000001'::uuid],null,public.fixture_rules()||'{"prayers":["fajr","fajr"]}');
  raise exception 'Duplicate prayer accepted';
 exception when invalid_parameter_value then null; end;
 begin
  perform public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'center',array['20000000-0000-0000-0000-000000000001'::uuid],null,public.fixture_rules()||'{"timezone":"not-a-timezone"}');
  raise exception 'Invalid timezone accepted';
 exception when invalid_parameter_value then null; end;
 perform set_config('test.contest',a->>'id',false);
end $$;
reset role;
do $$ begin
 if (select count(*) from competition_v2_private.contests)<>1 then raise exception 'Duplicate or unauthorized creation'; end if;
 if (select count(*) from competition_v2_private.scopes)<>2 then raise exception 'Center scope expansion'; end if;
 if (select count(*) from competition_v2_private.participants)<>2 then raise exception 'Secondary membership duplicate or withdrawn student'; end if;
 if has_schema_privilege('authenticated','competition_v2_private','usage') or has_table_privilege('authenticated','competition_v2_private.participants','select')
 or has_table_privilege('authenticated','competition_v2_private.contests','insert') then raise exception 'Direct private access granted'; end if;
 if has_function_privilege('anon','public.contest_v2_create(uuid,jsonb,text,uuid[],uuid[],jsonb)','execute') then raise exception 'Anon creation granted'; end if;
end $$;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000002',false);
set role authenticated;
do $$ begin
 begin
  perform public.contest_v2_decide(gen_random_uuid(),current_setting('test.contest')::uuid,'approve');
  raise exception 'Local admin approved';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
update public.profiles set frozen=true where id='00000000-0000-0000-0000-000000000001';
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ begin
 begin
  perform public.contest_v2_decide(gen_random_uuid(),current_setting('test.contest')::uuid,'approve');
  raise exception 'Frozen platform owner approved';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
update public.profiles set frozen=false where id='00000000-0000-0000-0000-000000000001';
set role authenticated;
do $$ declare a jsonb; op uuid:=gen_random_uuid(); begin
 a:=public.contest_v2_decide(op,current_setting('test.contest')::uuid,'approve');
 if a->>'approval_status' is distinct from 'approved' or a->>'run_status' is distinct from 'upcoming' then raise exception 'Approval state invalid'; end if;
 if public.contest_v2_decide(op,current_setting('test.contest')::uuid,'approve') is distinct from a then raise exception 'Decision replay'; end if;
end $$;
reset role;
do $$ begin if (select frozen_at from competition_v2_private.rules) is null then raise exception 'Rules not frozen'; end if; end $$;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ begin
 if jsonb_array_length(public.contest_v2_list())<>1 then raise exception 'Guardian cannot see own child contest'; end if;
 if public.contest_v2_list()::text like '%Student A2%' then raise exception 'Guardian received another participant'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000006',false);
set role authenticated;
do $$ begin if jsonb_array_length(public.contest_v2_list())<>0 then raise exception 'Foreign guardian saw contest'; end if; end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000007',false);
set role authenticated;
do $$ begin
 if jsonb_array_length(public.contest_v2_list())<>0 then raise exception 'Donor saw someone else contest'; end if;
 begin
  perform public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000001'::uuid],array['40000000-0000-0000-0000-000000000001'::uuid],public.fixture_rules());
  raise exception 'Donor selected individual student';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
delete from public.profiles where id='00000000-0000-0000-0000-000000000003';
delete from public.students where id='40000000-0000-0000-0000-000000000001';
do $$ begin
 if not exists(select 1 from competition_v2_private.contests where creator_key='00000000-0000-0000-0000-000000000003' and creator_id is null and approval_status='approved') then raise exception 'Creator deletion destroyed history'; end if;
 if not exists(select 1 from competition_v2_private.participants where student_key='40000000-0000-0000-0000-000000000001' and student_id is null) then raise exception 'Student deletion destroyed snapshot'; end if;
 if (select title from public.donor_contests) is distinct from 'legacy announcement' then raise exception 'Legacy contest mutated'; end if;
end $$;
select 'competition foundation isolated scope, approval, privacy, replay and deletion tests passed' as result;
