\set ON_ERROR_STOP on
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$
declare c uuid; d uuid; today date:=(now() at time zone 'Asia/Gaza')::date; r jsonb;
begin
 r:=public.fixture_rules()||jsonb_build_object('starts_on',today,'ends_on',today,'prayers',array['fajr','isha'],'review_hours',1,'min_rate',null,'min_coverage',null);
 c:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],null,r)->>'id')::uuid;
 d:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],null,r)->>'id')::uuid;
 perform public.contest_v2_decide(gen_random_uuid(),c,'approve');
 perform public.contest_v2_decide(gen_random_uuid(),d,'approve');
 perform set_config('test.result_c',c::text,false);
 perform set_config('test.result_d',d::text,false);
 perform set_config('test.result_day',(today-1)::text,false);
end $$;
reset role;
-- Move synthetic dates into the past to test the end-of-contest workflow without a fake client clock.
update competition_v2_private.rules set starts_on=current_setting('test.result_day')::date,ends_on=current_setting('test.result_day')::date
where contest_id in (current_setting('test.result_c')::uuid,current_setting('test.result_d')::uuid);
update competition_v2_private.participants set joined_on=current_setting('test.result_day')::date
where contest_id in (current_setting('test.result_c')::uuid,current_setting('test.result_d')::uuid);
set role authenticated;
do $$
declare c uuid:=current_setting('test.result_c')::uuid; d uuid:=current_setting('test.result_d')::uuid; day date:=current_setting('test.result_day')::date; s uuid:='40000000-0000-0000-0000-000000000002'; x jsonb;
begin
 perform public.contest_v2_assign_recorder(gen_random_uuid(),c,'00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',array['fajr'],day,day,true);
 perform public.contest_v2_record(gen_random_uuid(),d,s,day,'fajr','fact','in_mosque','mosque-a',0);
 x:=public.contest_v2_begin_review(gen_random_uuid(),c,'End of contest review');
 if x->>'review_version' is distinct from '1' then raise exception 'Initial review version wrong: %',x; end if;
 perform public.contest_v2_signoff(gen_random_uuid(),c,1);
 begin
  perform public.contest_v2_finalize(gen_random_uuid(),c,1);
  raise exception 'Premature finalization allowed';
 exception when invalid_parameter_value then null; end;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
select public.contest_v2_signoff(gen_random_uuid(),current_setting('test.result_c')::uuid,1);
reset role;
update competition_v2_private.reviews set started_at=now()-interval '2 hours' where contest_id=current_setting('test.result_c')::uuid and version=1;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$
declare c uuid:=current_setting('test.result_c')::uuid; d uuid:=current_setting('test.result_d')::uuid; day date:=current_setting('test.result_day')::date; s uuid:='40000000-0000-0000-0000-000000000002'; x jsonb;
begin
 begin
  perform public.contest_v2_finalize(gen_random_uuid(),c,1);
  raise exception 'Unrecorded prayer finalized';
 exception when invalid_parameter_value then null; end;
 perform public.contest_v2_record(gen_random_uuid(),d,s,day,'isha','fact','in_mosque','mosque-a',0);
 begin
  perform public.contest_v2_finalize(gen_random_uuid(),c,1);
  raise exception 'Stale shared fact review finalized';
 exception when invalid_parameter_value then null; end;
 x:=public.contest_v2_begin_review(gen_random_uuid(),c,'Refresh changed shared fact');
 if x->>'review_version' is distinct from '2' then raise exception 'Review did not increment'; end if;
 perform public.contest_v2_signoff(gen_random_uuid(),c,2);
end $$;
reset role;
update competition_v2_private.reviews set started_at=now()-interval '2 hours' where contest_id=current_setting('test.result_c')::uuid and version=2;
set role authenticated;
do $$ begin
 begin
  perform public.contest_v2_finalize(gen_random_uuid(),current_setting('test.result_c')::uuid,2);
  raise exception 'Prior-version recorder signoff accepted';
 exception when invalid_parameter_value then null; end;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
select public.contest_v2_signoff(gen_random_uuid(),current_setting('test.result_c')::uuid,2);
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$
declare c uuid:=current_setting('test.result_c')::uuid; d uuid:=current_setting('test.result_d')::uuid; day date:=current_setting('test.result_day')::date; s uuid:='40000000-0000-0000-0000-000000000002'; op uuid:=gen_random_uuid(); x jsonb;
begin
 x:=public.contest_v2_finalize(op,c,2);
 if x->>'result_version' is distinct from '1' then raise exception 'Finalization failed: %',x; end if;
 if public.contest_v2_finalize(op,c,2) is distinct from x then raise exception 'Finalize replay duplicated result'; end if;
 perform public.contest_v2_record(gen_random_uuid(),d,s,day,'fajr','fact','outside_mosque',null,1);
 x:=public.contest_v2_results(c,null,100);
 if x#>>'{rows,0,points}' is distinct from '2' or x#>>'{rows,0,rank}' is distinct from '1' or x#>>'{rows,0,winner}' is distinct from 'true' then raise exception 'Finalized result changed with shared fact: %',x; end if;
 x:=public.contest_v2_reopen(gen_random_uuid(),c,'Review shared fact correction');
 if x->>'review_version' is distinct from '3' then raise exception 'Reopen did not create new review'; end if;
 x:=public.contest_v2_results(c,null,100);
 if x->>'result_version' is distinct from '1' or x#>>'{rows,0,points}' is distinct from '2' then raise exception 'Reopening erased published result'; end if;
 perform public.contest_v2_signoff(gen_random_uuid(),c,3);
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
select public.contest_v2_signoff(gen_random_uuid(),current_setting('test.result_c')::uuid,3);
reset role;
update competition_v2_private.reviews set started_at=now()-interval '2 hours' where contest_id=current_setting('test.result_c')::uuid and version=3;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.result_c')::uuid; x jsonb; begin
 x:=public.contest_v2_finalize(gen_random_uuid(),c,3);
 if x->>'result_version' is distinct from '2' then raise exception 'Second final result version missing'; end if;
 x:=public.contest_v2_results(c,null,100);
 if x#>>'{rows,0,points}' is distinct from '1' or x->>'result_version' is distinct from '2' then raise exception 'Second version wrong: %',x; end if;
end $$;
reset role;
do $$ begin
 if (select count(*) from competition_v2_private.results where contest_id=current_setting('test.result_c')::uuid)<>2 then raise exception 'Result history lost or duplicated'; end if;
 if not exists(select 1 from competition_v2_private.result_versions where contest_id=current_setting('test.result_c')::uuid and version=1 and superseded_at is not null) then raise exception 'Supersession missing'; end if;
 if not exists(select 1 from competition_v2_private.results where contest_id=current_setting('test.result_c')::uuid and version=1 and points=2) then raise exception 'Old result overwritten'; end if;
end $$;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ begin
 if jsonb_array_length(public.contest_v2_results(current_setting('test.result_c')::uuid,null,100)->'rows')<>1 then raise exception 'Own guardian result missing'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000006',false);
set role authenticated;
do $$ begin
 if jsonb_array_length(public.contest_v2_results(current_setting('test.result_c')::uuid,null,100)->'rows')<>0 then raise exception 'Foreign guardian saw results'; end if;
end $$;
reset role;
select 'competition results: review window, versioned signoffs, stale shared facts, immutable results, reopen and privacy passed' as result;
