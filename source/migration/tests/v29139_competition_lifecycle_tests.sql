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


-- Daily delta is a separate dataset per contest and server-valid day.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
do $$ begin
 if to_regprocedure('public.contest_v2_delta(uuid,date,text,integer)') is null then raise exception 'Competition daily delta RPC not implemented'; end if;
 if has_function_privilege('anon','public.contest_v2_delta(uuid,date,text,integer)','EXECUTE') then raise exception 'Anonymous delta access'; end if;
end $$;
set role authenticated;
do $$ declare c uuid; d date:=(now() at time zone 'Asia/Gaza')::date; x jsonb; y jsonb; z jsonb; first_id text;
begin
 c:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],
 array['40000000-0000-0000-0000-000000000002'::uuid,'40000000-0000-0000-0000-000000000006'::uuid],
 public.fixture_rules()||jsonb_build_object('starts_on',d,'ends_on',d+5,'prayers',array['fajr','isha']))->>'id')::uuid;
 perform public.contest_v2_decide(gen_random_uuid(),c,'approve');
 -- Advance upcoming state if necessary before obtaining the snapshot.
 perform public.contest_v2_record(gen_random_uuid(),c,'40000000-0000-0000-0000-000000000006',d,'fajr','fact','not_prayed',null,0);
 perform set_config('test.delta_contest',c::text,false);
 perform set_config('test.delta_p_day',d::text,false);
end $$;
-- Each simulated HTTP request receives a new transaction/snapshot.
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; d date:=current_setting('test.delta_p_day')::date; x jsonb; y jsonb; z jsonb; first_id text;
begin
 x:=public.contest_v2_delta(c,d,null,1);
 if x->>'snapshot' is distinct from 'true' or x->>'has_more' is distinct from 'true'
 or jsonb_array_length(x->'upserts')<>1 or x->>'cursor' is null then raise exception 'Initial delta page incorrect: %',x; end if;
 if x#>>'{upserts,0,row,id}' is distinct from x#>>'{upserts,0,id}' then raise exception 'Delta row missing MobileDeltaJson identity'; end if;
 first_id:=x#>>'{upserts,0,id}';
 y:=public.contest_v2_delta(c,d,x->>'cursor',1);
 if y->>'snapshot' is distinct from 'true' or y->>'has_more' is distinct from 'false'
 or y->>'count' is distinct from '2' or jsonb_array_length(y->'upserts')<>1 or y#>>'{upserts,0,id}' is not distinct from first_id then raise exception 'Delta snapshot pagination incorrect: %',y; end if;
 z:=public.contest_v2_delta(c,d,y->>'cursor',1);
 if z->>'snapshot' is distinct from 'false' or z->>'count' is distinct from '2' or jsonb_array_length(z->'upserts')<>0 then raise exception 'Unchanged delta not empty: %',z; end if;
 perform set_config('test.delta_contest',c::text,false);
 perform set_config('test.delta_cursor',z->>'cursor',false);
 perform set_config('test.delta_p_day',d::text,false);
end $$;
reset role;
select set_config('test.delta_expected',competition_v2_private.current_revision(current_setting('test.delta_contest')::uuid,'40000000-0000-0000-0000-000000000002',current_setting('test.delta_p_day')::date,'fajr','fact')::text,false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; d date:=current_setting('test.delta_p_day')::date; x jsonb; y jsonb;
begin
 x:=public.contest_v2_record(gen_random_uuid(),c,'40000000-0000-0000-0000-000000000002',d,'fajr','fact','outside_mosque',null,current_setting('test.delta_expected')::int);
 if x->>'status' is distinct from 'saved' then raise exception 'Test mutation not saved: %',x; end if;
end $$;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; d date:=current_setting('test.delta_p_day')::date; x jsonb; y jsonb;
begin
 y:=public.contest_v2_delta(c,d,current_setting('test.delta_cursor'),100);
 if y->>'snapshot' is distinct from 'false' or y->>'count' is distinct from '2' or jsonb_array_length(y->'upserts')<>1
 or y#>>'{upserts,0,id}' is distinct from '40000000-0000-0000-0000-000000000002' or y#>>'{upserts,0,row,rows,0,status}' is distinct from 'outside_mosque' then raise exception 'Changed-row delta incorrect: %',y; end if;
 perform set_config('test.delta_cursor',y->>'cursor',false);
 x:=public.contest_v2_delta(c,d,null,1);
 perform set_config('test.delta_partial_cursor',x->>'cursor',false);
end $$;
select public.contest_v2_record(gen_random_uuid(),current_setting('test.delta_contest')::uuid,'40000000-0000-0000-0000-000000000006',current_setting('test.delta_p_day')::date,'fajr','override','excused',null,0);
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; d date:=current_setting('test.delta_p_day')::date; y jsonb;
begin
 y:=public.contest_v2_delta(c,d,current_setting('test.delta_partial_cursor'),1);
 if y->>'fallback_required' is distinct from 'true' then raise exception 'Mixed-version snapshot page accepted: %',y; end if;
end $$;
select public.contest_v2_suspend(gen_random_uuid(),current_setting('test.delta_contest')::uuid,current_setting('test.delta_p_day')::date,array['isha'],true,'Suspend for delta reset');
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; d date:=current_setting('test.delta_p_day')::date; x jsonb; y jsonb;
begin
 y:=public.contest_v2_delta(c,d,current_setting('test.delta_cursor'),100);
 if y->>'fallback_required' is distinct from 'true' then raise exception 'Suspension did not invalidate day window'; end if;
 x:=public.contest_v2_delta(c,d,null,100);
 if x->>'count' is distinct from '2' or x#>>'{upserts,0,row,rows,1,status}' is distinct from 'suspended' then raise exception 'Reset snapshot missing suspension: %',x; end if;
 perform set_config('test.delta_owner_cursor',x->>'cursor',false);
end $$;
reset role;
-- A cursor is tied to its account; a guardian receives no staff fields and loses access when unlinked.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; d date:=current_setting('test.delta_p_day')::date; x jsonb;
begin
 x:=public.contest_v2_delta(c,d,current_setting('test.delta_owner_cursor'),100);
 if x->>'fallback_required' is distinct from 'true' then raise exception 'Cross-account delta cursor accepted'; end if;
 x:=public.contest_v2_delta(c,d,null,100);
 if x->>'count' is distinct from '1' or x#>>'{upserts,0,id}' is distinct from '40000000-0000-0000-0000-000000000002'
 or (x#>'{upserts,0,row,rows,0}') ? 'fact_revision' then raise exception 'Guardian delta projection leaked or missing: %',x; end if;
 perform set_config('test.delta_guardian_cursor',x->>'cursor',false);
end $$;
reset role;
delete from public.student_guardians where guardian_id='00000000-0000-0000-0000-000000000005' and student_id='40000000-0000-0000-0000-000000000002';
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; d date:=current_setting('test.delta_p_day')::date; x jsonb;
begin
 x:=public.contest_v2_delta(c,d,current_setting('test.delta_guardian_cursor'),100);
 if x->>'fallback_required' is distinct from 'true' then raise exception 'Guardian link removal did not invalidate scope'; end if;
 x:=public.contest_v2_delta(c,d,null,100);
 if x->>'count' is distinct from '0' or jsonb_array_length(x->'upserts')<>0 then raise exception 'Unlinked guardian still received rows'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000007',false);
set role authenticated;
do $$ declare x jsonb; begin
 x:=public.contest_v2_delta(current_setting('test.delta_contest')::uuid,current_setting('test.delta_p_day')::date,null,100);
 if x->>'fallback_required' is distinct from 'true' then raise exception 'Donor detailed delta access'; end if;
end $$;
reset role;
select 'competition daily delta: pagination, unchanged/changed rows, snapshot reset, account binding, guardian isolation and revocation passed' as result;


-- A delegated recorder can discover only the assigned contest and cannot adjudicate excuses.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
select public.contest_v2_assign_recorder(gen_random_uuid(),current_setting('test.delta_contest')::uuid,
 '00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',array['fajr'],
 current_setting('test.delta_p_day')::date,current_setting('test.delta_p_day')::date,true);
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; d date:=current_setting('test.delta_p_day')::date; x jsonb; begin
 if not exists(select 1 from jsonb_array_elements(public.contest_v2_list()) a where a->>'id'=c::text) then
  raise exception 'Delegated recorder cannot discover assigned contest'; end if;
 x:=public.contest_v2_daily(c,d,null,100);
 if jsonb_array_length(x->'rows')<>2 or x#>>'{rows,0,prayer}' is distinct from 'fajr'
 or x#>>'{rows,0,can_override}' is distinct from 'false' then raise exception 'Delegated role projection wrong: %',x; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
select public.contest_v2_assign_recorder(gen_random_uuid(),current_setting('test.delta_contest')::uuid,
 '00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',array['fajr'],
 current_setting('test.delta_p_day')::date,current_setting('test.delta_p_day')::date,false);
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
do $$ begin
 if exists(select 1 from jsonb_array_elements(public.contest_v2_list()) a where a->>'id'=current_setting('test.delta_contest')) then
  raise exception 'Revoked recorder still sees contest'; end if;
end $$;
reset role;
select 'competition delegated discovery and separate override authority passed' as result;


-- Management read contracts: no global student picker for a donor or foreign supervisor.
insert into public.students values ('40000000-0000-0000-0000-000000000008','Secondary fixture',null,'30000000-0000-0000-0000-000000000001','active',null);
insert into public.student_halaqa_memberships values ('40000000-0000-0000-0000-000000000008','30000000-0000-0000-0000-000000000002','active',null);
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000003',false);
set role authenticated;
do $$ declare x jsonb; begin
 x:=public.contest_v2_setup();
 if jsonb_array_length(x->'halaqas')<>2 then raise exception 'Supervisor setup scope wrong: %',x; end if;
 x:=public.contest_v2_setup('halaqa',array['30000000-0000-0000-0000-000000000002'::uuid]);
 if not exists(select 1 from jsonb_array_elements(x->'students') r where r->>'id'='40000000-0000-0000-0000-000000000008')
 or exists(select 1 from jsonb_array_elements(x->'students') r where r->>'id'='40000000-0000-0000-0000-000000000003') then
  raise exception 'Scope picker omits secondary student or leaks foreign student: %',x; end if;
 begin
  perform public.contest_v2_setup('halaqa',array['30000000-0000-0000-0000-000000000003'::uuid]);
  raise exception 'Foreign scope picker accepted';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000007',false);
set role authenticated;
do $$ declare x jsonb; begin
 x:=public.contest_v2_setup('halaqa',array['30000000-0000-0000-0000-000000000001'::uuid]);
 if jsonb_array_length(x->'students')<>0 or (x->>'participant_count')::int<1 then
  raise exception 'Donor must receive count only: %',x; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ begin
 if jsonb_array_length(public.contest_v2_setup()->'halaqas')<>0 then raise exception 'Guardian saw creator picker'; end if;
 if jsonb_array_length(public.contest_v2_corrections(current_setting('test.lifecycle')::uuid)->'rows')<>0 then raise exception 'Guardian saw correction queue'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare x jsonb; begin
 x:=public.contest_v2_corrections(current_setting('test.lifecycle')::uuid);
 if jsonb_array_length(x->'rows')<1 or (x#>>'{rows,0,current_revision}') is null then
  raise exception 'Owner cannot discover pending corrections/current revisions: %',x; end if;
end $$;
reset role;
select 'management scope picker and correction privacy passed' as result;

-- Management remains owner-only, including recorder identities and student selections.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare x jsonb; begin
 x:=public.contest_v2_manage(current_setting('test.lifecycle')::uuid);
 if x->>'available' is distinct from 'true' or jsonb_array_length(x->'scopes')<>1
 or not exists(select 1 from jsonb_array_elements(x->'participants') p where p->>'id'='40000000-0000-0000-0000-000000000006' and p->>'left_on' is not null)
 then raise exception 'Management projection incomplete: %',x; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000002',false);
set role authenticated;
do $$ begin
 if public.contest_v2_manage(current_setting('test.lifecycle')::uuid)->>'available' is distinct from 'false' then raise exception 'Local admin has global management'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
do $$ begin
 if not exists(select 1 from jsonb_array_elements(public.contest_v2_correction_receipts(array[current_setting('test.correction')::uuid])) r where r->>'state'='approved') then raise exception 'Requester cannot settle approved correction'; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ begin
 if jsonb_array_length(public.contest_v2_correction_receipts(array[current_setting('test.correction')::uuid]))<>0 then raise exception 'Foreign correction receipt leaked'; end if;
end $$;
reset role;
select 'management and correction receipt isolation passed' as result;


-- Certificate bridge uses the existing RC24 numbering/revision contract, never a fabricated number.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.result_c')::uuid; s uuid:='40000000-0000-0000-0000-000000000002'; a jsonb; b jsonb; begin
 a:=public.contest_v2_issue_certificate(c,s,2);
 b:=public.contest_v2_issue_certificate(c,s,2);
 if a is distinct from b or a#>>'{record,certificate_number}' not like 'HAL-CERT-%'
 or a#>>'{revision,render_snapshot,source,result_version}' is distinct from '2' then raise exception 'Certificate bridge identity or snapshot invalid: %',a; end if;
 begin
  perform public.contest_v2_issue_certificate(c,s,1);
  raise exception 'Superseded result issued';
 exception when invalid_parameter_value then null; end;
 begin
  perform public.contest_v2_issue_certificate(current_setting('test.lifecycle')::uuid,s,1);
  raise exception 'Unpublished result issued';
 exception when invalid_parameter_value then null; end;
end $$;
reset role;
insert into public.student_guardians values ('40000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000005');
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.result_c')::uuid; s uuid:='40000000-0000-0000-0000-000000000002'; begin
 if public.contest_v2_certificate(c,s)->>'reason' is distinct from 'rank_hidden' then raise exception 'Rank opt-out leaked via certificate'; end if;
 begin
  perform public.contest_v2_issue_certificate(c,s,2);
  raise exception 'Guardian issued certificate';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000006',false);
set role authenticated;
do $$ begin
 if public.contest_v2_certificate(current_setting('test.result_c')::uuid,'40000000-0000-0000-0000-000000000002')->>'available' is distinct from 'false' then raise exception 'Foreign guardian saw certificate'; end if;
end $$;
reset role;

-- Fixture-only policy variation to verify a guardian explicitly permitted to see the child's rank.
update competition_v2_private.rules set show_rank_to_guardian=true where contest_id=current_setting('test.result_c')::uuid;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ begin
 if public.contest_v2_certificate(current_setting('test.result_c')::uuid,'40000000-0000-0000-0000-000000000002')->>'available' is distinct from 'true' then raise exception 'Authorized guardian cannot read issued certificate'; end if;
end $$;
reset role;

select 'competition certificate reuse, repeat issue, version guard and privacy passed' as result;

-- Notification delivery candidates use the existing recipient/source-key constraint and generic copy.
do $$ declare c uuid:=current_setting('test.result_c')::uuid; n int; begin
 perform competition_v2_private.publish_notice(c,'results','2');
 select count(*) into n from public.notifications where source_key='contest_v2:'||c||':results:2';
 if n<1 then raise exception 'No result notification'; end if;
 perform competition_v2_private.publish_notice(c,'results','2');
 if (select count(*) from public.notifications where source_key='contest_v2:'||c||':results:2')<>n then raise exception 'Duplicate result notice'; end if;
 if exists(select 1 from public.notifications where source_key='contest_v2:'||c||':results:2' and recipient_id='00000000-0000-0000-0000-000000000006') then raise exception 'Foreign guardian notified'; end if;
 if exists(select 1 from public.notifications where source_key='contest_v2:'||c||':results:2' and (data ? 'student_id' or data ? 'score' or data ? 'prayer_status')) then raise exception 'Sensitive lock-screen payload'; end if;
end $$;
select 'competition notification idempotence and privacy passed' as result;


-- A reminder must follow current scope, date and missing observations, not a stale subscription.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare c uuid; d date:=(now() at time zone 'Asia/Gaza')::date; begin
 c:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],
 array['40000000-0000-0000-0000-000000000008'::uuid],public.fixture_rules()||jsonb_build_object('starts_on',d,'ends_on',d+8,'prayers',array['fajr']))->>'id')::uuid;
 perform public.contest_v2_decide(gen_random_uuid(),c,'approve');
 perform public.contest_v2_assign_recorder(gen_random_uuid(),c,'00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',array['fajr'],d,d+1,true);
 perform set_config('test.notice_contest',c::text,false);
 perform set_config('test.notice_day',d::text,false);
end $$;
reset role;
do $$ declare c uuid:=current_setting('test.notice_contest')::uuid; d date:=current_setting('test.notice_day')::date; at_time timestamptz; n int; begin
 at_time:=(d+time '22:00') at time zone 'Asia/Gaza';
 perform competition_v2_private.refresh_notices(at_time);
 select count(*) into n from public.notifications where source_key='contest_v2:'||c||':reminder:'||d;
 if n<1 or not exists(select 1 from public.notifications where source_key='contest_v2:'||c||':reminder:'||d and recipient_id='00000000-0000-0000-0000-000000000004') then raise exception 'Assigned recorder not reminded'; end if;
 perform competition_v2_private.refresh_notices(at_time);
 if (select count(*) from public.notifications where source_key='contest_v2:'||c||':reminder:'||d)<>n then raise exception 'Reminder duplicated'; end if;
 if exists(select 1 from public.notifications where source_key='contest_v2:'||c||':reminder:'||d and recipient_id in ('00000000-0000-0000-0000-000000000005','00000000-0000-0000-0000-000000000006')) then raise exception 'Guardian received staff reminder'; end if;
end $$;
set role authenticated;
select public.contest_v2_assign_recorder(gen_random_uuid(),current_setting('test.notice_contest')::uuid,'00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',array['fajr'],current_setting('test.notice_day')::date,current_setting('test.notice_day')::date+1,false);
reset role;
select competition_v2_private.refresh_notices((current_setting('test.notice_day')::date+time '22:05') at time zone 'Asia/Gaza');
do $$ begin
 if exists(select 1 from public.notifications where source_key='contest_v2:'||current_setting('test.notice_contest')||':reminder:'||current_setting('test.notice_day') and recipient_id='00000000-0000-0000-0000-000000000004' and push_status='pending') then raise exception 'Revoked reminder not cancelled'; end if;
end $$;
set role authenticated;
select public.contest_v2_transition(gen_random_uuid(),current_setting('test.notice_contest')::uuid,'pause','Pause for notice test');
reset role;
select competition_v2_private.refresh_notices((current_setting('test.notice_day')::date+time '22:10') at time zone 'Asia/Gaza');
do $$ begin
 if exists(select 1 from public.notifications where source_key='contest_v2:'||current_setting('test.notice_contest')||':reminder:'||current_setting('test.notice_day') and push_status='pending') then raise exception 'Paused contest still has pending reminder'; end if;
 if has_function_privilege('authenticated','competition_v2_private.refresh_notices(timestamptz)','EXECUTE') then raise exception 'Client can run notification scheduler'; end if;
end $$;
select 'notification reminder replay, current delegation and pause cancellation passed' as result;


-- Set-based visibility must remain identical to the authoritative write permission predicate.
do $$ declare actor uuid; c uuid; d date; n int; begin
 for actor in select id from public.profiles loop
  perform set_config('request.jwt.claim.sub',actor::text,false);
  for c in select unnest(array[current_setting('test.lifecycle')::uuid,current_setting('test.delta_contest')::uuid,current_setting('test.notice_contest')::uuid]) loop
   select (now() at time zone timezone)::date into d from competition_v2_private.rules where contest_id=c and version=1;
   with expected_raw as (
    select p.student_key,q.prayer,competition_v2_private.can_record(c,p.student_key,d,q.prayer,d,false) staff,
    competition_v2_private.can_record(c,p.student_key,d,q.prayer,d,true) can_override,
    competition_v2_private.actor_role() in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and
    (s.user_id=actor or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=actor))) family
    from competition_v2_private.participants p join competition_v2_private.contests co on co.id=p.contest_id
    join competition_v2_private.rules r on r.contest_id=co.id and r.version=1 cross join unnest(r.prayers) q(prayer)
    where p.contest_id=c and p.student_id is not null and d between r.starts_on and r.ends_on
    and d>=p.joined_on and (p.left_on is null or d<=p.left_on) and co.approval_status='approved'
    and co.run_status in ('active','upcoming','paused','in_review') and competition_v2_private.actor_role() is not null and competition_v2_private.actor_role()<>'donor'
   ), expected as (select student_key,prayer,staff,staff and can_override as can_override from expected_raw where staff or family),
   observed as (select student_key,prayer,staff,can_override from competition_v2_private.daily_access(c,d,null)),
   differences as ((select * from expected except all select * from observed) union all (select * from observed except all select * from expected))
   select count(*) into n from differences;
   if n<>0 then raise exception 'Visibility parity mismatch actor=% contest=% rows=%',actor,c,n; end if;
  end loop;
 end loop;
end $$;
select 'daily access parity against can_record for all fixture actors passed' as result;


-- Overview and live rank never expose other children or future opportunities.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare x jsonb; c uuid:=current_setting('test.delta_contest')::uuid; begin
 x:=public.contest_v2_overview(c);
 if x->>'available' is distinct from 'true' or x->>'mode' is distinct from 'live'
 or (x->>'participant_count')::int<>2 or jsonb_array_length(x->'rows')<>2
 or (x#>>'{rows,0,effective}')::int>2 or x#>>'{rows,0,ready}' is null
 then raise exception 'Live overview or future exclusion incorrect: %',x; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ declare x jsonb; begin
 x:=public.contest_v2_overview(current_setting('test.delta_contest')::uuid);
 if jsonb_array_length(x->'rows')>1 or exists(select 1 from jsonb_array_elements(x->'rows') z where z->>'student_key'<>'40000000-0000-0000-0000-000000000002' or z ? 'rank')
 then raise exception 'Guardian overview leaks unrelated student or rank: %',x; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000007',false);
set role authenticated;
do $$ begin
 if public.contest_v2_overview(current_setting('test.delta_contest')::uuid)->>'available' is distinct from 'false' then raise exception 'Foreign donor overview leaked'; end if;
end $$;
reset role;
select 'overview scope, provisional scores and privacy passed' as result;


-- An uncertain create can be abandoned only if no request was committed; late replay cannot create it.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare op uuid:=gen_random_uuid(); c uuid; x jsonb; d date:=(now() at time zone 'Asia/Gaza')::date; rules jsonb; begin
 rules:=public.fixture_rules()||jsonb_build_object('starts_on',d+1,'ends_on',d+5);
 x:=public.contest_v2_abandon_create(op);
 if x->>'status'<>'abandoned' then raise exception 'Unsent create not abandoned'; end if;
 begin
  perform public.contest_v2_create(op,public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],null,rules);
  raise exception 'Late abandoned create accepted';
 exception when invalid_parameter_value then null; end;
 op:=gen_random_uuid();
 c:=(public.contest_v2_create(op,public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],null,rules)->>'id')::uuid;
 x:=public.contest_v2_abandon_create(op);
 if x->>'status'<>'submitted' or x->>'id'<>c::text then raise exception 'Committed create abandoned'; end if;
 perform public.contest_v2_decide(gen_random_uuid(),c,'reject','Revise dates please');
 x:=public.contest_v2_rejected_draft(c);
 if x->>'available'<>'true' or x#>>'{draft,p_meta,name}'<>public.fixture_meta()->>'name'
 or x->>'reason'<>'Revise dates please' or x#>>'{draft,p_op_id}' is not null then raise exception 'Rejected draft copy wrong: %',x; end if;
 perform set_config('test.rejected_draft',c::text,false);
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000003',false);
set role authenticated;
do $$ begin
 if public.contest_v2_rejected_draft(current_setting('test.rejected_draft')::uuid)->>'available'<>'false' then raise exception 'Foreign rejected request leaked'; end if;
end $$;
reset role;
select 'create abandonment fence and rejected draft copy passed' as result;


-- Notification target cannot authorize a contest outside the current account.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; x jsonb; begin
 x:=public.contest_v2_get(c);
 if x->>'id' is distinct from c::text then raise exception 'Owner direct target missing: %',x; end if;
end $$;
reset role;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000007',false);
set role authenticated;
do $$ begin
 if public.contest_v2_get(current_setting('test.delta_contest')::uuid) is distinct from '{}'::jsonb then raise exception 'Foreign notification target leaked'; end if;
end $$;
reset role;
do $$ begin
 if exists(select 1 from public.notifications where source_key like 'contest_v2:%' and deep_link is distinct from 'contest:'||(data->>'contest_id')) then
  raise exception 'Notification not linked to its contest'; end if;
end $$;
select 'scoped direct contest and precise notification link passed' as result;


-- Secondary-circle qualification is historical; moving the student must not rewrite the certificate.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare c uuid; d date:=(now() at time zone 'Asia/Gaza')::date; begin
 c:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],
 array['40000000-0000-0000-0000-000000000008'::uuid],public.fixture_rules()||jsonb_build_object('starts_on',d,'ends_on',d,'prayers',array['fajr'],'review_hours',1,'min_rate',null,'min_coverage',null))->>'id')::uuid;
 perform public.contest_v2_decide(gen_random_uuid(),c,'approve');
 perform set_config('test.secondary_cert',c::text,false);
 perform set_config('test.secondary_day',(d-1)::text,false);
end $$;
reset role;
update competition_v2_private.rules set starts_on=current_setting('test.secondary_day')::date,ends_on=current_setting('test.secondary_day')::date where contest_id=current_setting('test.secondary_cert')::uuid;
update competition_v2_private.participants set joined_on=current_setting('test.secondary_day')::date where contest_id=current_setting('test.secondary_cert')::uuid;
set role authenticated;
select public.contest_v2_record(gen_random_uuid(),current_setting('test.secondary_cert')::uuid,'40000000-0000-0000-0000-000000000008',current_setting('test.secondary_day')::date,'fajr','fact','in_mosque','synthetic',0);
select public.contest_v2_begin_review(gen_random_uuid(),current_setting('test.secondary_cert')::uuid,'Secondary certificate fixture');
select public.contest_v2_signoff(gen_random_uuid(),current_setting('test.secondary_cert')::uuid,1);
reset role;
update competition_v2_private.reviews set started_at=now()-interval '2 hours' where contest_id=current_setting('test.secondary_cert')::uuid and version=1;
set role authenticated;
select public.contest_v2_finalize(gen_random_uuid(),current_setting('test.secondary_cert')::uuid,1);
reset role;
delete from public.student_halaqa_memberships where student_id='40000000-0000-0000-0000-000000000008';
set role authenticated;
do $$ declare x jsonb; c uuid:=current_setting('test.secondary_cert')::uuid; begin
 x:=public.contest_v2_issue_certificate(c,'40000000-0000-0000-0000-000000000008',1);
 if x#>>'{record,halaqa_id}' is distinct from '30000000-0000-0000-0000-000000000002'
 or x#>>'{revision,render_snapshot,source,halaqa_key}' is distinct from '30000000-0000-0000-0000-000000000002' then raise exception 'Secondary historical scope not preserved: %',x; end if;
end $$;
reset role;
do $$ begin
 begin
  insert into public.certificates(student_id,halaqa_id,certificate_type,title,status,series_key) values
  ('40000000-0000-0000-0000-000000000008','30000000-0000-0000-0000-000000000002','achievement','Forged scope','draft','rank');
  raise exception 'Unlinked secondary certificate accepted';
 exception when check_violation then null; end;
end $$;
select 'secondary historical certificate scope and unlinked forgery guard passed' as result;


-- Live overview is paginated; the totals are not reduced to the current page.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; a jsonb; b jsonb; begin
 a:=public.contest_v2_overview(c,0,1); b:=public.contest_v2_overview(c,1,1);
 if jsonb_array_length(a->'rows')<>1 or jsonb_array_length(b->'rows')<>1
 or a#>>'{rows,0,student_key}'=b#>>'{rows,0,student_key}'
 or a->>'next_offset' is distinct from '1' or b->>'next_offset' is not null
 or a->>'participant_count' is distinct from '2' or a->>'participant_count' is distinct from b->>'participant_count'
 then raise exception 'Overview pages/totals invalid: % %',a,b; end if;
 begin
  perform public.contest_v2_overview(c,-1,1);
  raise exception 'Negative page accepted';
 exception when invalid_parameter_value then null; end;
end $$;
reset role;
select 'overview pagination and stable totals passed' as result;


-- An explicitly delegated staff account loses recording rights when its role changes.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
select public.contest_v2_assign_recorder(gen_random_uuid(),current_setting('test.delta_contest')::uuid,
'00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000002',array['fajr'],
current_setting('test.delta_p_day')::date,current_setting('test.delta_p_day')::date+1,true);
reset role;
update public.profiles set role='guardian' where id='00000000-0000-0000-0000-000000000004';
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000004',false);
set role authenticated;
do $$ declare c uuid:=current_setting('test.delta_contest')::uuid; d date:=current_setting('test.delta_p_day')::date; begin
 if public.contest_v2_get(c) is distinct from '{}'::jsonb or jsonb_array_length(public.contest_v2_daily(c,d,null,100)->'rows')<>0 then raise exception 'Role-changed recorder retains read access'; end if;
 begin
  perform public.contest_v2_record(gen_random_uuid(),c,'40000000-0000-0000-0000-000000000006',d,'fajr','fact','not_prayed',null,1);
  raise exception 'Role-changed recorder retains write access';
 exception when insufficient_privilege then null; end;
end $$;
reset role;
update public.profiles set role='teacher' where id='00000000-0000-0000-0000-000000000004';
select 'delegation role-change revocation passed' as result;


-- Review regression: a better rank must precede a smaller UUID across page boundaries.
begin;
insert into competition_v2_private.participants(contest_id,student_key,student_id,name_snapshot,joined_on)
select current_setting('test.result_c')::uuid,s.id,null,'Synthetic historical participant',current_setting('test.result_day')::date
from (values ('40000000-0000-0000-0000-000000000001'::uuid),('40000000-0000-0000-0000-000000000003'::uuid)) s(id)
on conflict do nothing;
insert into competition_v2_private.results(contest_id,version,student_key,name_snapshot,points,counted,effective,recorded,eligible,streak,rank,winner)
values
(current_setting('test.result_c')::uuid,2,'40000000-0000-0000-0000-000000000001','Second place',0,2,2,2,true,0,2,false),
(current_setting('test.result_c')::uuid,2,'40000000-0000-0000-0000-000000000003','Unqualified',0,2,2,2,false,0,null,false);
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set local role authenticated;
do $$ declare c uuid:=current_setting('test.result_c')::uuid; a jsonb; b jsonb; z jsonb; begin
 a:=public.contest_v2_results(c,null,1);
 if a#>>'{rows,0,rank}' is distinct from '1' then raise exception 'Rank pagination returned wrong first place: %',a; end if;
 b:=public.contest_v2_results(c,(a->>'next_after')::uuid,1);
 if b#>>'{rows,0,rank}' is distinct from '2' then raise exception 'Rank pagination skipped second place: %',b; end if;
 z:=public.contest_v2_results(c,(b->>'next_after')::uuid,1);
 if jsonb_array_length(z->'rows')<>1 or z#>>'{rows,0,rank}' is not null or z->>'next_after' is not null then raise exception 'Null-rank pagination invalid: %',z; end if;
end $$;
rollback;
select 'global final rank keyset pages passed' as result;

-- Count historical participants too; the delta protocol caps the entire participant identity set.
begin;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set local role authenticated;
do $$ declare c uuid; d date:=(now() at time zone 'Asia/Gaza')::date; begin
 c:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000002'::uuid],
 array['40000000-0000-0000-0000-000000000002'::uuid],public.fixture_rules()||jsonb_build_object('starts_on',d,'ends_on',d+5))->>'id')::uuid;
 perform public.contest_v2_decide(gen_random_uuid(),c,'approve');
 perform set_config('test.cap_contest',c::text,false);
end $$;
reset role;
insert into competition_v2_private.participants(contest_id,student_key,student_id,name_snapshot,joined_on)
select current_setting('test.cap_contest')::uuid,md5('cap-test-'||i)::uuid,null,'Historical synthetic participant',current_date from generate_series(1,9999) i;
insert into public.students(id,full_name,user_id,halaqa_id,status,withdrawn_at)
values ('40000000-0000-0000-0000-000000000099','New synthetic cap student',null,'30000000-0000-0000-0000-000000000002','active',null);
set local role authenticated;
do $$ declare c uuid:=current_setting('test.cap_contest')::uuid; x jsonb; begin
 x:=public.contest_v2_participation(gen_random_uuid(),c,array['40000000-0000-0000-0000-000000000002'::uuid],'enroll','Already enrolled replay');
 if x->>'changed' is distinct from '0' then raise exception 'Existing participant at cap failed'; end if;
 begin
  perform public.contest_v2_participation(gen_random_uuid(),c,array['40000000-0000-0000-0000-000000000099'::uuid],'enroll','Over participant limit');
  raise exception 'Enrollment exceeded 10000 participant cap';
 exception when invalid_parameter_value then null; end;
end $$;
rollback;
select 'late enrollment historical participant cap passed' as result;
