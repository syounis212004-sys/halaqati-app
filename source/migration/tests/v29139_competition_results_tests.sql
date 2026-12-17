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

-- Two-session races. The writer holds its actual transaction open, not a simulated flag.
create extension if not exists dblink;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
select public.contest_v2_reopen(gen_random_uuid(),current_setting('test.result_c')::uuid,'Concurrency review');
select public.contest_v2_signoff(gen_random_uuid(),current_setting('test.result_c')::uuid,4);
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
select public.contest_v2_signoff(gen_random_uuid(),current_setting('test.result_c')::uuid,4);
reset role;
update competition_v2_private.reviews set started_at=now()-interval '2 hours' where contest_id=current_setting('test.result_c')::uuid and version=4;
select dblink_connect('writer','dbname='||current_database());
select dblink_connect('finalizer','dbname='||current_database());
select dblink_exec('writer','SET request.jwt.claim.sub = ''00000000-0000-0000-0000-000000000001''');
select dblink_exec('finalizer','SET request.jwt.claim.sub = ''00000000-0000-0000-0000-000000000001''');
select dblink_exec('writer','SET ROLE authenticated');
select dblink_exec('finalizer','SET ROLE authenticated');
select dblink_exec('writer','SET statement_timeout = ''10s''');
select dblink_exec('finalizer','SET statement_timeout = ''10s''');
select dblink_exec('writer','BEGIN');
select * from dblink('writer',format(
 'select public.contest_v2_record(gen_random_uuid(),%L::uuid,%L::uuid,%L::date,''isha'',''fact'',''outside_mosque'',null,1)',
 current_setting('test.result_d'),'40000000-0000-0000-0000-000000000002',current_setting('test.result_day'))) as t(result jsonb);
select dblink_send_query('finalizer',format('select public.contest_v2_finalize(gen_random_uuid(),%L::uuid,4)',current_setting('test.result_c')));
select pg_sleep(0.2);
do $$ begin if dblink_is_busy('finalizer')<>1 then raise exception 'Finalizer did not wait for real outstanding recording transaction'; end if; end $$;
select dblink_exec('writer','COMMIT');
select * from dblink_get_result('finalizer',false) as t(result jsonb);
do $$ begin
 if dblink_error_message('finalizer') not like '%Review snapshot stale%' then raise exception 'Finalize did not reject changed shared fact: %',dblink_error_message('finalizer'); end if;
 if (select result_version from competition_v2_private.contests where id=current_setting('test.result_c')::uuid)<>2 then raise exception 'Race published a stale result'; end if;
 if (select revision from competition_v2_private.prayer_facts where student_key='40000000-0000-0000-0000-000000000002' and day=current_setting('test.result_day')::date and prayer='isha')<>2 then raise exception 'Race lost committed recording'; end if;
end $$;
select dblink_disconnect('writer');
select dblink_disconnect('finalizer');

-- Revocation commits first while an already-started recorder RPC waits on its contest lock.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
select public.contest_v2_assign_recorder(gen_random_uuid(),current_setting('test.record_b')::uuid,'00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',array['isha'],current_setting('test.record_day')::date,current_setting('test.record_day')::date,true);
reset role;
select dblink_connect('revoker','dbname='||current_database());
select dblink_connect('recorder','dbname='||current_database());
select dblink_exec('revoker','SET request.jwt.claim.sub = ''00000000-0000-0000-0000-000000000001''');
select dblink_exec('recorder','SET request.jwt.claim.sub = ''00000000-0000-0000-0000-000000000004''');
select dblink_exec('revoker','SET ROLE authenticated');
select dblink_exec('recorder','SET ROLE authenticated');
select dblink_exec('revoker','SET statement_timeout = ''10s''');
select dblink_exec('recorder','SET statement_timeout = ''10s''');
select dblink_exec('revoker','BEGIN');
select * from dblink('revoker',format('select public.contest_v2_assign_recorder(gen_random_uuid(),%L::uuid,%L::uuid,%L::uuid,array[''isha''],%L::date,%L::date,false)',
 current_setting('test.record_b'),'00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',current_setting('test.record_day'),current_setting('test.record_day'))) as t(result jsonb);
select dblink_send_query('recorder',format('select public.contest_v2_record(gen_random_uuid(),%L::uuid,%L::uuid,%L::date,''isha'',''fact'',''not_prayed'',null,1)',
 current_setting('test.record_b'),'40000000-0000-0000-0000-000000000002',current_setting('test.record_day')));
select pg_sleep(0.2);
do $$ begin if dblink_is_busy('recorder')<>1 then raise exception 'Recorder did not wait for revocation'; end if; end $$;
select dblink_exec('revoker','COMMIT');
select * from dblink_get_result('recorder',false) as t(result jsonb);
do $$ begin
 if dblink_error_message('recorder') not like '%Recording scope denied%' then raise exception 'Revoked request not denied: %',dblink_error_message('recorder'); end if;
 if (select revision from competition_v2_private.prayer_facts where student_key='40000000-0000-0000-0000-000000000002' and day=current_setting('test.record_day')::date and prayer='isha')<>1 then raise exception 'Revoked recorder changed fact'; end if;
end $$;
select dblink_disconnect('revoker');
select dblink_disconnect('recorder');
select 'competition concurrent finalize and recorder revocation races passed' as result;
