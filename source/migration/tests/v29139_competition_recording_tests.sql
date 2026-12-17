\set ON_ERROR_STOP on
-- Extends the already-verified synthetic foundation fixture, after its deletion tests.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$
declare a uuid; b uuid; r jsonb; today date:=(now() at time zone 'Asia/Gaza')::date;
begin
 r:=public.fixture_rules()||jsonb_build_object('starts_on',today,'ends_on',today+10,'prayers',array['fajr','isha']);
 a:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],null,r)->>'id')::uuid;
 b:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],null,r)->>'id')::uuid;
 perform public.contest_v2_decide(gen_random_uuid(),a,'approve');
 perform public.contest_v2_decide(gen_random_uuid(),b,'approve');
 perform set_config('test.record_a',a::text,false);
 perform set_config('test.record_b',b::text,false);
 perform set_config('test.record_day',today::text,false);
end $$;
reset role;
insert into public.profiles values ('00000000-0000-0000-0000-000000000003','Supervisor','supervisor',true,false,'approved',false,'10000000-0000-0000-0000-000000000001');
-- Owner grants a recording assignment only for A, one circle, one prayer.
set role authenticated;
do $$
declare a uuid:=current_setting('test.record_a')::uuid; d date:=current_setting('test.record_day')::date;
begin
 perform public.contest_v2_assign_recorder(gen_random_uuid(),a,'00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',array['fajr'],d,d+1,true);
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
do $$
declare a uuid:=current_setting('test.record_a')::uuid; b uuid:=current_setting('test.record_b')::uuid; d date:=current_setting('test.record_day')::date;
 s uuid:='40000000-0000-0000-0000-000000000002'; op uuid:=gen_random_uuid(); x jsonb;
begin
 begin
  perform public.contest_v2_record(gen_random_uuid(),b,s,d,'fajr','fact','in_mosque','mosque-a',0);
  raise exception 'Foreign contest allowed';
 exception when insufficient_privilege then null; end;
 begin
  perform public.contest_v2_record(gen_random_uuid(),a,s,d,'isha','fact','in_mosque','mosque-a',0);
  raise exception 'Foreign prayer allowed';
 exception when insufficient_privilege then null; end;
 begin
  perform public.contest_v2_record(gen_random_uuid(),a,s,d+1,'fajr','fact','in_mosque','mosque-a',0);
  raise exception 'Future prayer allowed';
 exception when invalid_parameter_value then null; end;
 x:=public.contest_v2_record(op,a,s,d,'fajr','fact','in_mosque','mosque-a',0);
 if x->>'status' is distinct from 'saved' or x->>'revision' is distinct from '1' then raise exception 'First record failed: %',x; end if;
 if public.contest_v2_record(op,a,s,d,'fajr','fact','in_mosque','mosque-a',0) is distinct from x then raise exception 'Replay changed response'; end if;
 begin
  perform public.contest_v2_record(op,a,s,d,'fajr','fact','not_prayed',null,0);
  raise exception 'Payload mismatch allowed';
 exception when invalid_parameter_value then null; end;
 x:=public.contest_v2_record(gen_random_uuid(),a,s,d,'fajr','fact','outside_mosque',null,0);
 if x->>'status' is distinct from 'correction_requested' or x->>'reason' is distinct from 'revision_conflict' then raise exception 'Stale edit overwrote fact: %',x; end if;
 perform set_config('test.correction',x->>'correction_id',false);
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000003',false);
set role authenticated;
do $$
declare a uuid:=current_setting('test.record_a')::uuid; b uuid:=current_setting('test.record_b')::uuid; d date:=current_setting('test.record_day')::date; s uuid:='40000000-0000-0000-0000-000000000002'; x jsonb;
begin
 x:=public.contest_v2_record(gen_random_uuid(),b,s,d,'fajr','override','excused',null,0);
 if x->>'status' is distinct from 'saved' then raise exception 'Override failed'; end if;
 x:=public.contest_v2_review_correction(gen_random_uuid(),current_setting('test.correction')::uuid,true,1);
 if x->>'status' is distinct from 'approved' or x->>'revision' is distinct from '2' then raise exception 'Review failed: %',x; end if;
end $$;
reset role;
do $$ begin
 if (select count(*) from competition_v2_private.prayer_facts)<>1 or (select status from competition_v2_private.prayer_facts)<>'outside_mosque' then raise exception 'Fact not shared or correction not applied'; end if;
 if (select count(*) from competition_v2_private.prayer_overrides)<>1 or (select status from competition_v2_private.prayer_overrides)<>'excused' then raise exception 'Contest override lost'; end if;
 if has_table_privilege('authenticated','competition_v2_private.prayer_facts','select') or has_function_privilege('anon','public.contest_v2_record(uuid,uuid,uuid,date,text,text,text,text,integer)','execute') then raise exception 'Direct access exposed'; end if;
end $$;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ begin
 perform public.contest_v2_assign_recorder(gen_random_uuid(),current_setting('test.record_a')::uuid,'00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',array['fajr'],current_setting('test.record_day')::date,current_setting('test.record_day')::date+1,false);
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
do $$ begin
 begin
  perform public.contest_v2_record(gen_random_uuid(),current_setting('test.record_a')::uuid,'40000000-0000-0000-0000-000000000002',current_setting('test.record_day')::date,'fajr','fact','not_prayed',null,2);
  raise exception 'Revoked recorder allowed';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
-- Fixture-only transition simulates an already frozen contest; a late write must become a request.
update competition_v2_private.contests set run_status='finalized' where id=current_setting('test.record_a')::uuid;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare x jsonb; begin
 x:=public.contest_v2_record(gen_random_uuid(),current_setting('test.record_a')::uuid,'40000000-0000-0000-0000-000000000002',current_setting('test.record_day')::date,'fajr','fact','not_prayed',null,2);
 if x->>'status' is distinct from 'correction_requested' or x->>'reason' is distinct from 'contest_closed' then raise exception 'Late closed edit not preserved: %',x; end if;
 begin
  perform public.contest_v2_review_correction(gen_random_uuid(),(x->>'correction_id')::uuid,true,2);
  raise exception 'Finalized correction approved without reopen';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
do $$ begin if (select revision from competition_v2_private.prayer_facts)<>2 then raise exception 'Closed contest edit mutated fact'; end if; end $$;
select 'competition recording: delegation, revocation, replay, shared fact, override, correction and closed-state guard passed' as result;

-- Batch and daily projection: independent per-item responses and no cross-account disclosure.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$
declare b uuid:=current_setting('test.record_b')::uuid; d date:=current_setting('test.record_day')::date; s uuid:='40000000-0000-0000-0000-000000000002'; op uuid:=gen_random_uuid(); x jsonb; input jsonb;
begin
 input:=jsonb_build_array(
  jsonb_build_object('op_id',op,'student_id',s,'day',d,'prayer','isha','kind','fact','status','in_mosque','mosque','mosque-b','expected_revision',0),
  jsonb_build_object('op_id',gen_random_uuid(),'student_id',s,'day',d+1,'prayer','fajr','kind','fact','status','not_prayed','expected_revision',0),
  jsonb_build_object('op_id',gen_random_uuid(),'student_id',s,'day',d,'prayer','fajr','kind','fact','status','not_prayed','expected_revision',0)
 );
 x:=public.contest_v2_record_batch(b,input);
 if jsonb_array_length(x)<>3 or x#>>'{0,status}' is distinct from 'saved' or x#>>'{1,status}' is distinct from 'error' or x#>>'{2,status}' is distinct from 'correction_requested' then raise exception 'Batch did not preserve independent outcomes: %',x; end if;
 if public.contest_v2_record_batch(b,input) is distinct from x then raise exception 'Batch replay changed outcomes'; end if;
 x:=public.contest_v2_daily(b,d,null,10);
 if jsonb_array_length(x->'rows')<>2 or x#>>'{rows,0,status}' is distinct from 'excused' or x#>>'{rows,1,status}' is distinct from 'qualified' then raise exception 'Daily projection mismatch: %',x; end if;
 if x#>>'{rows,0,fact_revision}' is distinct from '2' or x#>>'{rows,1,fact_revision}' is distinct from '1' then raise exception 'Revisions missing: %',x; end if;
end $$;
reset role;
insert into public.student_guardians values('40000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000005');
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ declare x jsonb; begin
 x:=public.contest_v2_daily(current_setting('test.record_b')::uuid,current_setting('test.record_day')::date,null,10);
 if jsonb_array_length(x->'rows')<>2 or x#>>'{rows,0,status}' is distinct from 'excused' or (x->'rows'->0) ? 'fact_revision' or (x->'rows'->1) ? 'mosque' then raise exception 'Guardian projection leaked staff fields: %',x; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000006',false);
set role authenticated;
do $$ begin
 if jsonb_array_length(public.contest_v2_daily(current_setting('test.record_b')::uuid,current_setting('test.record_day')::date,null,10)->'rows')<>0 then raise exception 'Foreign guardian saw daily ledger'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
do $$ begin
 if jsonb_array_length(public.contest_v2_daily(current_setting('test.record_a')::uuid,current_setting('test.record_day')::date,null,10)->'rows')<>0 then raise exception 'Revoked recorder saw ledger'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000007',false);
set role authenticated;
do $$ begin
 if jsonb_array_length(public.contest_v2_daily(current_setting('test.record_b')::uuid,current_setting('test.record_day')::date,null,10)->'rows')<>0 then raise exception 'Donor saw detailed ledger'; end if;
end $$;
reset role;
select 'competition batch and daily projection: per-item outcomes, replay and viewer isolation passed' as result;
