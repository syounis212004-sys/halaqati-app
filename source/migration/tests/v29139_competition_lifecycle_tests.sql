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

-- Live progress excludes future dates; guardians receive the published snapshot while a result is reopened.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare x jsonb; begin
 x:=public.contest_v2_progress(current_setting('test.lifecycle')::uuid,'40000000-0000-0000-0000-000000000006');
 if x->>'available' is distinct from 'true' or x->>'mode' is distinct from 'live'
 or x#>>'{score,points}' is distinct from '1' or x#>>'{score,counted}' is distinct from '1'
 or x#>>'{score,effective}' is distinct from '5' or jsonb_array_length(x->'calendar')<>2 or x#>>'{calendar,0,status}' is distinct from 'suspended' then raise exception 'Live progress or future exclusion wrong: %',x; end if;
 x:=public.contest_v2_progress(current_setting('test.result_c')::uuid,'40000000-0000-0000-0000-000000000002');
 if x->>'mode' is distinct from 'live' or x#>>'{score,points}' is distinct from '0' then raise exception 'Owner live reopened progress wrong: %',x; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ declare x jsonb; y jsonb; begin
 x:=public.contest_v2_progress(current_setting('test.result_c')::uuid,'40000000-0000-0000-0000-000000000002');
 if x->>'mode' is distinct from 'published' or x->>'result_version' is distinct from '2' or x#>>'{score,points}' is distinct from '1' then raise exception 'Guardian saw live facts in place of published result: %',x; end if;
 if (x->'score') ? 'rank' or (x->'calendar'->0) ? 'fact_revision' then raise exception 'Guardian received restricted fields'; end if;
 y:=public.contest_v2_results(current_setting('test.result_c')::uuid,null,100);
 if (y->'rows'->0) ? 'rank' then raise exception 'Guardian rank hidden by default'; end if;
 if public.contest_v2_progress(current_setting('test.result_c')::uuid,'40000000-0000-0000-0000-000000000003')->>'available' is distinct from 'false' then raise exception 'Cross-guardian progress exposed'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000007',false);
set role authenticated;
do $$ begin
 if public.contest_v2_progress(current_setting('test.result_c')::uuid,'40000000-0000-0000-0000-000000000002')->>'available' is distinct from 'false' then raise exception 'Donor saw detailed progress'; end if;
end $$;
reset role;
select 'competition progress: live denominator, future exclusion, published guardian snapshot and privacy passed' as result;


-- Archiving preserves the published version, and never archives an active contest.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
reset role;
-- Reuse the already-verified result-version fixture; its last review was deliberately left open.
update competition_v2_private.contests set run_status='finalized'
where id=current_setting('test.result_c')::uuid and result_version=2 and run_status='in_review';
set role authenticated;
do $$ declare c uuid:=current_setting('test.result_c')::uuid; op uuid:=gen_random_uuid(); x jsonb; before_result jsonb; begin
 before_result:=public.contest_v2_results(c,null,100);
 begin
  perform public.contest_v2_transition(gen_random_uuid(),current_setting('test.lifecycle')::uuid,'archive','Invalid active archive');
  raise exception 'Active competition archived';
 exception when invalid_parameter_value then null; end;
 x:=public.contest_v2_transition(op,c,'archive','Archive published competition');
 if x->>'run_status' is distinct from 'archived' then raise exception 'Archive failed: %',x; end if;
 if public.contest_v2_transition(op,c,'archive','Archive published competition') is distinct from x then raise exception 'Archive replay failed'; end if;
 if public.contest_v2_results(c,null,100) is distinct from before_result then raise exception 'Archive changed published result'; end if;
 x:=public.contest_v2_progress(c,'40000000-0000-0000-0000-000000000002');
 if x->>'mode' is distinct from 'published' or x->>'result_version' is distinct from '2' then raise exception 'Archive lost published progress: %',x; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ begin
 if public.contest_v2_progress(current_setting('test.result_c')::uuid,'40000000-0000-0000-0000-000000000002')->>'mode' is distinct from 'published' then raise exception 'Guardian lost archived history'; end if;
end $$;
reset role;
select 'competition archive: transition, replay, immutable results and guardian history passed' as result;

-- Journal contract is intentionally private: exercise actual out-of-order commits.
do $$ begin
 if to_regprocedure('competition_v2_private.changes_between(pg_snapshot,pg_snapshot)') is null then
  raise exception 'Competition delta journal not implemented';
 end if;
 if has_table_privilege('authenticated','competition_v2_private.change_journal','SELECT')
 or has_function_privilege('authenticated','competition_v2_private.changes_between(pg_snapshot,pg_snapshot)','EXECUTE')
 or has_function_privilege('anon','competition_v2_private.changes_between(pg_snapshot,pg_snapshot)','EXECUTE') then
  raise exception 'Private change journal exposed';
 end if;
end $$;
select set_config('test.delta_day',((now() at time zone 'Asia/Gaza')::date+100)::text,false);
select dblink_connect('competition_slow','dbname='||current_database());
select dblink_connect('competition_fast','dbname='||current_database());
select set_config('test.delta_base',pg_current_snapshot()::text,false);
select dblink_exec('competition_slow','BEGIN');
select dblink_exec('competition_slow',format(
 'insert into competition_v2_private.prayer_facts(student_key,student_id,day,prayer,status,revision) values(%L::uuid,%L::uuid,%L::date,''fajr'',''not_prayed'',1)',
 '40000000-0000-0000-0000-000000000002','40000000-0000-0000-0000-000000000002',current_setting('test.delta_day')));
select dblink_exec('competition_fast',format(
 'insert into competition_v2_private.prayer_facts(student_key,student_id,day,prayer,status,revision) values(%L::uuid,%L::uuid,%L::date,''isha'',''not_prayed'',1)',
 '40000000-0000-0000-0000-000000000002','40000000-0000-0000-0000-000000000002',current_setting('test.delta_day')));
select set_config('test.delta_mid',pg_current_snapshot()::text,false);
do $$ declare n int; p text; begin
 select count(*),min(prayer) into n,p from competition_v2_private.changes_between(
 current_setting('test.delta_base')::pg_snapshot,current_setting('test.delta_mid')::pg_snapshot)
 where day=current_setting('test.delta_day')::date and change_kind='fact';
 if n<>1 or p is distinct from 'isha' then raise exception 'Uncommitted or missing fast journal row: % %',n,p; end if;
end $$;
select dblink_exec('competition_slow','COMMIT');
select set_config('test.delta_end',pg_current_snapshot()::text,false);
do $$ declare n int; p text; begin
 select count(*),min(prayer) into n,p from competition_v2_private.changes_between(
 current_setting('test.delta_mid')::pg_snapshot,current_setting('test.delta_end')::pg_snapshot)
 where day=current_setting('test.delta_day')::date and change_kind='fact';
 if n<>1 or p is distinct from 'fajr' then raise exception 'Late commit missing or fast row duplicated: % %',n,p; end if;
end $$;
select dblink_exec('competition_slow','BEGIN');
select dblink_exec('competition_slow',format('update competition_v2_private.prayer_facts set revision=2 where day=%L::date and prayer=''fajr''',current_setting('test.delta_day')));
select dblink_exec('competition_slow','ROLLBACK');
select dblink_exec('competition_fast',format('delete from competition_v2_private.prayer_facts where day=%L::date and prayer=''isha''',current_setting('test.delta_day')));
select set_config('test.delta_after_delete',pg_current_snapshot()::text,false);
do $$ declare n int; o text; p text; begin
 select count(*),min(operation),min(prayer) into n,o,p from competition_v2_private.changes_between(
 current_setting('test.delta_end')::pg_snapshot,current_setting('test.delta_after_delete')::pg_snapshot)
 where day=current_setting('test.delta_day')::date and change_kind='fact';
 if n<>1 or o is distinct from 'DELETE' or p is distinct from 'isha' then raise exception 'Rollback or deletion journal incorrect: % % %',n,o,p; end if;
end $$;
select dblink_disconnect('competition_slow');
select dblink_disconnect('competition_fast');
select 'competition delta journal: reversed commits, rollback, deletion and private grants passed' as result;


-- Scope-local overrides/suspensions and roster changes must be journaled by the real RPCs.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
select set_config('test.local_delta_base',pg_current_snapshot()::text,false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.lifecycle')::uuid; d date:=current_setting('test.lifecycle_day')::date;
s uuid:='40000000-0000-0000-0000-000000000006'; x jsonb; begin
 x:=public.contest_v2_record(gen_random_uuid(),c,s,d,'isha','override','excused',null,0);
 if x->>'status' is distinct from 'saved' then raise exception 'Test override was not saved: %',x; end if;
 perform public.contest_v2_suspend(gen_random_uuid(),c,d,array['isha'],true,'Suspend prayer for journal test');
 perform public.contest_v2_suspend(gen_random_uuid(),c,d,array['isha'],false,'Resume prayer for journal test');
 perform public.contest_v2_transition(gen_random_uuid(),c,'pause','Pause for scope invalidation test');
end $$;
reset role;
select set_config('test.local_delta_end',pg_current_snapshot()::text,false);
do $$ declare c uuid:=current_setting('test.lifecycle')::uuid; d date:=current_setting('test.lifecycle_day')::date;
s uuid:='40000000-0000-0000-0000-000000000006'; n int; begin
 select count(*) into n from competition_v2_private.changes_between(current_setting('test.local_delta_base')::pg_snapshot,current_setting('test.local_delta_end')::pg_snapshot)
 where change_kind='override' and contest_id=c and student_key=s and day=d and prayer='isha' and operation='INSERT';
 if n<>1 then raise exception 'Contest-local override absent from journal'; end if;
 select count(*) into n from competition_v2_private.changes_between(current_setting('test.local_delta_base')::pg_snapshot,current_setting('test.local_delta_end')::pg_snapshot)
 where change_kind='suspension' and contest_id=c and student_key is null and day=d and prayer='isha' and operation in ('INSERT','DELETE');
 if n<>2 then raise exception 'Suspension and resumption journal missing'; end if;
 select count(*) into n from competition_v2_private.changes_between(current_setting('test.local_delta_base')::pg_snapshot,current_setting('test.local_delta_end')::pg_snapshot)
 where change_kind='scope_reset' and contest_id=c and day is null and prayer is null;
 if n<1 then raise exception 'Contest lifecycle scope invalidation missing'; end if;
 if exists(select 1 from competition_v2_private.changes_between(current_setting('test.local_delta_base')::pg_snapshot,current_setting('test.local_delta_end')::pg_snapshot) where change_kind='fact') then
  raise exception 'Contest-local override generated a shared fact change';
 end if;
end $$;
select 'competition delta journal: override isolation, suspension tombstone and scope reset passed' as result;
