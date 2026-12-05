\set ON_ERROR_STOP on
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$
declare c uuid; blocked uuid; today date:=(now() at time zone 'Asia/Gaza')::date; r jsonb;
begin
 r:=public.fixture_rules()||jsonb_build_object('starts_on',today,'ends_on',today+5,'prayers',array['fajr','isha'],'late_join_until',today+1);
 c:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],array['40000000-0000-0000-0000-000000000002'::uuid],r)->>'id')::uuid;
 blocked:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],array['40000000-0000-0000-0000-000000000002'::uuid],r-'late_join_until')->>'id')::uuid;
 perform public.contest_v2_decide(gen_random_uuid(),c,'approve');
 perform public.contest_v2_decide(gen_random_uuid(),blocked,'approve');
 perform set_config('test.lifecycle',c::text,false);
 perform set_config('test.late_blocked',blocked::text,false);
 perform set_config('test.lifecycle_day',today::text,false);
end $$;
reset role;
update competition_v2_private.rules set starts_on=current_setting('test.lifecycle_day')::date-2 where contest_id in (current_setting('test.lifecycle')::uuid,current_setting('test.late_blocked')::uuid);
update competition_v2_private.participants set joined_on=current_setting('test.lifecycle_day')::date-2 where contest_id in (current_setting('test.lifecycle')::uuid,current_setting('test.late_blocked')::uuid);
insert into public.students values ('40000000-0000-0000-0000-000000000006','Late student',null,'30000000-0000-0000-0000-000000000002','active',null);
set role authenticated;
do $$
declare c uuid:=current_setting('test.lifecycle')::uuid; d date:=current_setting('test.lifecycle_day')::date; s uuid:='40000000-0000-0000-0000-000000000006'; x jsonb; op uuid:=gen_random_uuid();
begin
 begin
  perform public.contest_v2_participation(gen_random_uuid(),current_setting('test.late_blocked')::uuid,array[s],'enroll','Late student request');
  raise exception 'Late join disabled but accepted';
 exception when invalid_parameter_value then null; end;
 begin
  perform public.contest_v2_participation(gen_random_uuid(),c,array['40000000-0000-0000-0000-000000000003'::uuid],'enroll','Foreign student');
  raise exception 'Out of scope late student accepted';
 exception when insufficient_privilege then null; end;
 x:=public.contest_v2_participation(op,c,array[s,s],'enroll','Late student request');
 if x->>'changed' is distinct from '1' or x->>'joined_on' is distinct from d::text then raise exception 'Late enrollment did not dedupe or used wrong day: %',x; end if;
 if public.contest_v2_participation(op,c,array[s,s],'enroll','Late student request') is distinct from x then raise exception 'Enrollment replay'; end if;
 begin
  perform public.contest_v2_record(gen_random_uuid(),c,s,d-1,'fajr','fact','in_mosque','mosque-a',0);
  raise exception 'Pre-enrollment points allowed';
 exception when invalid_parameter_value then null; end;
 perform public.contest_v2_suspend(gen_random_uuid(),c,d,array['fajr','isha'],true,'Emergency day');
 perform public.contest_v2_suspend(gen_random_uuid(),c,d,array['fajr'],true,'Overlapping suspension');
 begin
  perform public.contest_v2_record(gen_random_uuid(),c,s,d,'fajr','fact','in_mosque','mosque-a',0);
  raise exception 'Suspended opportunity accepted';
 exception when invalid_parameter_value then null; end;
 perform public.contest_v2_suspend(gen_random_uuid(),c,d,array['isha'],false,'Resume evening prayer');
 x:=public.contest_v2_transition(gen_random_uuid(),c,'pause','Temporary pause');
 if x->>'run_status' is distinct from 'paused' then raise exception 'Pause transition failed'; end if;
 x:=public.contest_v2_record(gen_random_uuid(),c,s,d,'isha','fact','in_mosque','mosque-a',0);
 if x->>'status' is distinct from 'correction_requested' then raise exception 'Paused contest wrote shared fact'; end if;
 x:=public.contest_v2_transition(gen_random_uuid(),c,'resume','Resume contest');
 if x->>'run_status' is distinct from 'active' then raise exception 'Resume transition failed'; end if;
 x:=public.contest_v2_record(gen_random_uuid(),c,s,d,'isha','fact','in_mosque','mosque-a',0);
 if x->>'status' is distinct from 'saved' then raise exception 'Resume did not accept record'; end if;
 x:=public.contest_v2_participation(gen_random_uuid(),c,array[s],'withdraw','Withdrawal requested');
 if x->>'changed' is distinct from '1' or x->>'left_on' is distinct from d::text then raise exception 'Withdrawal not recorded'; end if;
 begin
  perform public.contest_v2_participation(gen_random_uuid(),c,array[s],'enroll','Duplicate after withdrawal');
  raise exception 'Withdrawal history silently overwritten';
 exception when invalid_parameter_value then null; end;
 x:=public.contest_v2_transition(gen_random_uuid(),current_setting('test.late_blocked')::uuid,'cancel','Cancel unused contest');
 if x->>'run_status' is distinct from 'cancelled' then raise exception 'Cancellation failed'; end if;
end $$;
reset role;
do $$ begin
 if (select count(*) from competition_v2_private.suspended_prayers where contest_id=current_setting('test.lifecycle')::uuid)<>1 then raise exception 'Suspension double counted'; end if;
 if not exists(select 1 from competition_v2_private.participants where contest_id=current_setting('test.lifecycle')::uuid and student_key='40000000-0000-0000-0000-000000000006' and joined_on=current_setting('test.lifecycle_day')::date and left_on=joined_on) then raise exception 'Participant history lost'; end if;
 if (select count(*) from competition_v2_private.opportunities(current_setting('test.lifecycle')::uuid) where student_key='40000000-0000-0000-0000-000000000006' and status='qualified')<>1 then raise exception 'Late join/withdrawal altered point history'; end if;
 if not exists(select 1 from competition_v2_private.prayer_facts where student_key='40000000-0000-0000-0000-000000000006' and prayer='isha' and revision=1) then raise exception 'Suspension or withdrawal removed shared fact'; end if;
end $$;
select 'competition lifecycle: late join, scope, withdrawal, suspension, pause/resume and cancel passed' as result;
