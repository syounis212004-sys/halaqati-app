-- Rollback for 20261227_mosques_and_recorder_scope.sql
-- WARNING: Dropping public.mosques and mosque_id / mosque_ids columns removes any saved mosque
-- catalog entries and links. Back up public.mosques before running in production if populated.

begin;

-- 1. Restore original public.contest_v2_review_correction
create or replace function public.contest_v2_review_correction(p_op uuid, p_correction uuid, p_approve boolean, p_expected integer)
returns jsonb
language plpgsql
security definer
set search_path to ''
as $function$
declare q competition_v2_private.corrections%rowtype; c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; rev int; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if p_approve is null or p_expected is null or p_expected<0 then raise exception using errcode='22023',message='Invalid review'; end if;
 if auth.uid() is null or p_op is null or competition_v2_private.actor_role() is null then raise exception using errcode='42501',message='Operation account required'; end if;
 perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||p_op::text,29139));
 select * into q from competition_v2_private.corrections where id=p_correction;
 if not found then raise exception using errcode='42501',message='Correction unavailable'; end if;
 select * into strict c from competition_v2_private.contests where id=q.contest_id for update;
 select * into strict q from competition_v2_private.corrections where id=p_correction for update;
 select * into strict r from competition_v2_private.rules where contest_id=q.contest_id and version=1;
 today:=(now() at time zone r.timezone)::date;
 if not competition_v2_private.can_record(q.contest_id,q.student_key,q.day,q.prayer,today,true)
 or not(c.run_status='active' or (c.run_status='in_review' and competition_v2_private.owner()))
 then raise exception using errcode='42501',message='Correction review denied'; end if;
 payload:=jsonb_build_object('action','review_correction','id',p_correction,'approve',p_approve,'expected',p_expected);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 if q.state<>'pending' then raise exception using errcode='22023',message='Correction already reviewed'; end if;
 perform competition_v2_private.lock_record(q.student_key,q.day,q.prayer);
 rev:=competition_v2_private.current_revision(q.contest_id,q.student_key,q.day,q.prayer,q.kind);
 if rev<>p_expected then raise exception using errcode='40001',message='Reload correction before review'; end if;
 if p_approve then
  if not exists(select 1 from competition_v2_private.participants p where p.contest_id=q.contest_id and p.student_key=q.student_key and p.student_id is not null and q.day>=p.joined_on and (p.left_on is null or q.day<=p.left_on))
  or exists(select 1 from competition_v2_private.suspended_prayers s where s.contest_id=q.contest_id and s.day=q.day and s.prayer=q.prayer) then raise exception using errcode='22023',message='Opportunity no longer eligible'; end if;
  rev:=competition_v2_private.apply_record(q.contest_id,q.student_key,q.day,q.prayer,q.kind,q.proposed_status,q.mosque,rev);
 end if;
 update competition_v2_private.corrections set state=case when p_approve then 'approved' else 'rejected' end,reviewer_key=auth.uid(),reviewed_at=now() where id=p_correction;
 if c.run_status='in_review' then update competition_v2_private.contests set review_dirty=true where id=q.contest_id; end if;
 response:=jsonb_build_object('status',case when p_approve then 'approved' else 'rejected' end,'revision',rev);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(q.contest_id,auth.uid(),'review_correction',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $function$;

revoke all on function public.contest_v2_review_correction(uuid, uuid, boolean, integer) from public, anon;
grant execute on function public.contest_v2_review_correction(uuid, uuid, boolean, integer) to authenticated;

-- 2. Restore original 9-arg public.contest_v2_record
drop function if exists public.contest_v2_record(uuid, uuid, uuid, date, text, text, text, text, integer, uuid);

create or replace function public.contest_v2_record(p_op uuid, p_contest uuid, p_student uuid, p_day date, p_prayer text, p_kind text, p_status text, p_mosque text, p_expected integer)
returns jsonb
language plpgsql
security definer
set search_path to ''
as $function$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; rev int; why text; correction uuid; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if p_kind is null or p_kind not in ('fact','override') or p_status is null or p_expected is null or p_expected<0
 or p_student is null or p_day is null or p_prayer is null
 or (p_kind='fact' and (p_status not in ('in_mosque','outside_mosque','not_prayed') or
  (p_status='in_mosque' and (p_mosque is null or char_length(btrim(p_mosque)) not between 1 and 120)) or
  (p_status<>'in_mosque' and p_mosque is not null)))
 or (p_kind='override' and (p_status not in ('excused','condition_unmet','none') or p_mosque is not null))
 then raise exception using errcode='22023',message='Invalid recording payload'; end if;
 if auth.uid() is null or p_op is null or competition_v2_private.actor_role() is null then raise exception using errcode='42501',message='Operation account required'; end if;
 perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||p_op::text,29139));
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or c.run_status='cancelled' then raise exception using errcode='42501',message='Recording unavailable'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 today:=(now() at time zone r.timezone)::date;
 if not competition_v2_private.can_record(p_contest,p_student,p_day,p_prayer,today,p_kind='override') then raise exception using errcode='42501',message='Recording scope denied'; end if;
 if c.run_status='upcoming' and today>=r.starts_on then
  update competition_v2_private.contests set run_status='active' where id=p_contest returning * into c;
 end if;
 if p_day>today or p_day not between r.starts_on and r.ends_on or not(p_prayer=any(r.prayers))
 or not exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=p_student and p_day>=p.joined_on and (p.left_on is null or p_day<=p.left_on))
 or exists(select 1 from competition_v2_private.suspended_prayers s where s.contest_id=p_contest and s.day=p_day and s.prayer=p_prayer)
 then raise exception using errcode='22023',message='Not a current recording opportunity'; end if;
 payload:=jsonb_build_object('action','record','contest',p_contest,'student',p_student,'day',p_day,'prayer',p_prayer,'kind',p_kind,'status',p_status,'mosque',p_mosque,'expected',p_expected);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 perform competition_v2_private.lock_record(p_student,p_day,p_prayer);
 rev:=competition_v2_private.current_revision(p_contest,p_student,p_day,p_prayer,p_kind);
 why:=case when c.run_status not in ('active','upcoming') then 'contest_closed'
 when rev<>p_expected then 'revision_conflict'
 when today-p_day>case when rev=0 then r.initial_grace_days else r.edit_grace_days end then 'past_window' end;
 if why is not null then
  insert into competition_v2_private.corrections(contest_id,student_key,day,prayer,kind,proposed_status,mosque,expected_revision,observed_revision,requester_key,reason)
  values(p_contest,p_student,p_day,p_prayer,p_kind,p_status,p_mosque,p_expected,rev,auth.uid(),why) returning id into correction;
  response:=jsonb_build_object('status','correction_requested','correction_id',correction,'reason',why,'revision',rev);
 else
  rev:=competition_v2_private.apply_record(p_contest,p_student,p_day,p_prayer,p_kind,p_status,p_mosque,rev);
  response:=jsonb_build_object('status','saved','revision',rev);
 end if;
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'record',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $function$;

revoke all on function public.contest_v2_record(uuid, uuid, uuid, date, text, text, text, text, integer) from public, anon;
grant execute on function public.contest_v2_record(uuid, uuid, uuid, date, text, text, text, text, integer) to authenticated;

-- 3. Restore original public.contest_v2_record_batch
create or replace function public.contest_v2_record_batch(p_contest uuid, p_items jsonb)
returns jsonb
language plpgsql
security definer
set search_path to ''
as $function$
declare item record; op uuid; result jsonb; results jsonb:='{}'::jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if auth.uid() is null or competition_v2_private.actor_role() is null or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Recording unavailable'; end if;
 if p_contest is null or jsonb_typeof(p_items) is distinct from 'array' or jsonb_array_length(p_items) not between 1 and 100 then raise exception using errcode='22023',message='Batch must contain 1 to 100 records'; end if;
 for op in select distinct case when pg_input_is_valid(e->>'op_id','uuid') then (e->>'op_id')::uuid end as id
  from jsonb_array_elements(p_items) e order by id
 loop
  if op is not null then perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||op::text,29139)); end if;
 end loop;
 for item in select e,i from jsonb_array_elements(p_items) with ordinality as t(e,i)
  order by case when pg_input_is_valid(e->>'student_id','uuid') then (e->>'student_id')::uuid end, e->>'day', e->>'prayer',i
 loop
  begin
   if jsonb_typeof(item.e) is distinct from 'object' or coalesce(item.e->>'day','') !~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}$' then raise exception using errcode='22023',message='Invalid batch item'; end if;
   result:=public.contest_v2_record((item.e->>'op_id')::uuid,p_contest,(item.e->>'student_id')::uuid,(item.e->>'day')::date,
    item.e->>'prayer',item.e->>'kind',item.e->>'status',item.e->>'mosque',(item.e->>'expected_revision')::int);
  exception when insufficient_privilege or invalid_parameter_value or invalid_text_representation or invalid_datetime_format or datetime_field_overflow or numeric_value_out_of_range then
   result:=jsonb_build_object('status','error','code',SQLSTATE);
  end;
  results:=results||jsonb_build_object(item.i::text,result);
 end loop;
 return (select jsonb_agg(value order by key::int) from jsonb_each(results));
end $function$;

revoke all on function public.contest_v2_record_batch(uuid, jsonb) from public, anon;
grant execute on function public.contest_v2_record_batch(uuid, jsonb) to authenticated;

-- 4. Restore original 8-arg public.contest_v2_assign_recorder
drop function if exists public.contest_v2_assign_recorder(uuid, uuid, uuid, uuid, text[], date, date, boolean, uuid[]);

create or replace function public.contest_v2_assign_recorder(p_op uuid, p_contest uuid, p_actor uuid, p_halaqa uuid, p_prayers text[], p_from date, p_until date, p_active boolean)
returns jsonb
language plpgsql
security definer
set search_path to ''
as $function$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 payload:=jsonb_build_object('action','assign_recorder','contest',p_contest,'actor',p_actor,'halaqa',p_halaqa,'prayers',p_prayers,'from',p_from,'until',p_until,'active',p_active);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or not (c.run_status in ('upcoming','active','paused') or (c.run_status='in_review' and p_active=false)) then raise exception using errcode='22023',message='Invalid contest state'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 if p_active is null or p_actor is null or p_halaqa is null or p_from is null or p_until is null or p_from<r.starts_on or p_until>r.ends_on or p_until<p_from
 or cardinality(p_prayers) is null or cardinality(p_prayers)=0 or array_position(p_prayers,null) is not null or not(p_prayers<@r.prayers)
 or (select count(distinct x) from unnest(p_prayers) x)<>cardinality(p_prayers) then raise exception using errcode='22023',message='Invalid assignment'; end if;
 if not exists(select 1 from competition_v2_private.scopes where contest_id=p_contest and halaqa_id=p_halaqa) then raise exception using errcode='42501',message='Invalid assignment scope'; end if;
 if p_active and not exists(select 1 from public.profiles p where p.id=p_actor and p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('teacher','supervisor','admin')) then raise exception using errcode='42501',message='Inactive or unauthorized recorder'; end if;
 if p_active then
  insert into competition_v2_private.recorders values(p_contest,p_halaqa,p_actor,p_actor,p_prayers,p_from,p_until,true)
  on conflict(contest_id,halaqa_key,actor_key) do update set actor_id=excluded.actor_id,prayers=excluded.prayers,valid_from=excluded.valid_from,valid_until=excluded.valid_until,active=true;
 else
  update competition_v2_private.recorders set active=false where contest_id=p_contest and halaqa_key=p_halaqa and actor_key=p_actor;
 end if;
 if c.run_status='in_review' then update competition_v2_private.contests set review_dirty=true where id=p_contest; end if;
 response:=jsonb_build_object('status',case when p_active then 'assigned' else 'revoked' end);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'recorder_assignment',payload);
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $function$;

revoke all on function public.contest_v2_assign_recorder(uuid, uuid, uuid, uuid, text[], date, date, boolean) from public, anon;
grant execute on function public.contest_v2_assign_recorder(uuid, uuid, uuid, uuid, text[], date, date, boolean) to authenticated;

-- 5. Restore original public.contest_v2_manage
create or replace function public.contest_v2_manage(p_contest uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path to ''
as $function$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; ids uuid[]; available jsonb; participants jsonb; scopes jsonb; recorders jsonb; staff jsonb;
begin
 if not competition_v2_private.owner() or not(select enabled from competition_v2_private.config where singleton) then return jsonb_build_object('available',false); end if;
 select * into c from competition_v2_private.contests where id=p_contest;
 if not found then return jsonb_build_object('available',false); end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 select coalesce(array_agg(s.halaqa_id) filter(where s.halaqa_id in(select competition_v2_private.live_halaqas())),'{}'),
  coalesce(jsonb_agg(jsonb_build_object('id',s.halaqa_id,'name',s.name_snapshot) order by s.name_snapshot),'[]')
 into ids,scopes from competition_v2_private.scopes s where s.contest_id=p_contest;
 select coalesce(jsonb_agg(jsonb_build_object('id',p.student_key,'name',p.name_snapshot,'joined_on',p.joined_on,'left_on',p.left_on,'live',p.student_id is not null) order by p.name_snapshot,p.student_key),'[]')
 into participants from competition_v2_private.participants p where p.contest_id=p_contest;
 select coalesce(jsonb_agg(jsonb_build_object('id',s.id,'name',s.full_name) order by s.full_name,s.id),'[]') into available
 from public.students s where s.id in(select competition_v2_private.eligible_students(ids))
 and not exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=s.id);
 select coalesce(jsonb_agg(jsonb_build_object('actor_id',a.actor_key,'name',coalesce(p.full_name,'حساب محذوف'),'halaqa_id',a.halaqa_key,'prayers',a.prayers,'from',a.valid_from,'until',a.valid_until,'active',a.active) order by p.full_name,a.actor_key,a.halaqa_key),'[]')
 into recorders from competition_v2_private.recorders a left join public.profiles p on p.id=a.actor_id where a.contest_id=p_contest;
 select coalesce(jsonb_agg(jsonb_build_object('id',p.id,'name',p.full_name) order by p.full_name,p.id),'[]') into staff
 from public.profiles p where p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('teacher','supervisor','admin');
 return jsonb_build_object('available',true,'scopes',scopes,'participants',participants,'eligible',available,'recorders',recorders,'staff',staff,
  'starts_on',r.starts_on,'ends_on',r.ends_on,'prayers',r.prayers,'late_join_until',r.late_join_until,'run_status',c.run_status,'server_day',(now() at time zone r.timezone)::date);
end $function$;

revoke all on function public.contest_v2_manage(uuid) from public, anon;
grant execute on function public.contest_v2_manage(uuid) to authenticated;

-- 6. Restore original competition_v2_private.activate_verified()
create or replace function competition_v2_private.activate_verified()
returns jsonb
language plpgsql
set search_path to ''
as $function$
declare sig regprocedure; allowed regprocedure[]:=array[
  'public.contest_v2_abandon_create(uuid)'::regprocedure,
  'public.contest_v2_assign_recorder(uuid,uuid,uuid,uuid,text[],date,date,boolean)'::regprocedure,
  'public.contest_v2_begin_review(uuid,uuid,text)'::regprocedure,
  'public.contest_v2_capabilities()'::regprocedure,
  'public.contest_v2_certificate(uuid,uuid,text)'::regprocedure,
  'public.contest_v2_correction_receipts(uuid[])'::regprocedure,
  'public.contest_v2_corrections(uuid,uuid,integer)'::regprocedure,
  'public.contest_v2_create(uuid,jsonb,text,uuid[],uuid[],jsonb)'::regprocedure,
  'public.contest_v2_daily(uuid,date,uuid,integer)'::regprocedure,
  'public.contest_v2_decide(uuid,uuid,text,text)'::regprocedure,
  'public.contest_v2_delta(uuid,date,text,integer)'::regprocedure,
  'public.contest_v2_finalize(uuid,uuid,integer)'::regprocedure,
  'public.contest_v2_get(uuid)'::regprocedure,
  'public.contest_v2_issue_certificate(uuid,uuid,integer,text)'::regprocedure,
  'public.contest_v2_list()'::regprocedure,
  'public.contest_v2_manage(uuid)'::regprocedure,
  'public.contest_v2_overview(uuid,integer,integer)'::regprocedure,
  'public.contest_v2_participation(uuid,uuid,uuid[],text,text)'::regprocedure,
  'public.contest_v2_progress(uuid,uuid)'::regprocedure,
  'public.contest_v2_record(uuid,uuid,uuid,date,text,text,text,text,integer)'::regprocedure,
  'public.contest_v2_record_batch(uuid,jsonb)'::regprocedure,
  'public.contest_v2_rejected_draft(uuid)'::regprocedure,
  'public.contest_v2_reopen(uuid,uuid,text)'::regprocedure,
  'public.contest_v2_results(uuid,uuid,integer)'::regprocedure,
  'public.contest_v2_review_correction(uuid,uuid,boolean,integer)'::regprocedure,
  'public.contest_v2_setup(text,uuid[])'::regprocedure,
  'public.contest_v2_signoff(uuid,uuid,integer)'::regprocedure,
  'public.contest_v2_suspend(uuid,uuid,date,text[],boolean,text)'::regprocedure,
  'public.contest_v2_transition(uuid,uuid,text,text)'::regprocedure
 ]; jobs text[]:=array['halaqati-competition-v2-notices','halaqati-competition-v2-journal-retention','halaqati-competition-v2-push','halaqati-competition-v2-cache-cleanup'];
begin
 if current_user<>'postgres' then raise exception 'Administrative activation required'; end if;
 perform pg_advisory_xact_lock(29139,104);
 if (select enabled from competition_v2_private.config where singleton) then raise exception 'Competition already active'; end if;
 if not exists(select 1 from competition_v2_private.rollout_readiness r where r.singleton and r.passed and r.worker_version='29139-push-v1'
  and r.checked_at>clock_timestamp()-interval '15 minutes') then raise exception 'Firebase dry-run not verified; request a new probe'; end if;
 if exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname like 'contest_v2_%'
  and (not(p.oid=any(allowed::oid[])) or not p.prosecdef or has_function_privilege('anon',p.oid,'EXECUTE') or
       (p.proname<>'contest_v2_capabilities' and has_function_privilege('authenticated',p.oid,'EXECUTE'))))
 then raise exception 'Unexpected competition RPC catalog/grants'; end if;
 if has_schema_privilege('authenticated','competition_v2_private','USAGE') or has_schema_privilege('anon','competition_v2_private','USAGE')
 or exists(select 1 from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='competition_v2_private' and c.relkind='r' and not c.relrowsecurity)
 or exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname like 'competition_push_%'
  and (has_function_privilege('authenticated',p.oid,'EXECUTE') or has_function_privilege('anon',p.oid,'EXECUTE') or not has_function_privilege('service_role',p.oid,'EXECUTE')))
 then raise exception 'Private schema/worker isolation failed'; end if;
 if exists(select 1 from cron.job j where j.jobname=any(jobs)) then raise exception 'Unexpected existing V2 scheduler jobs'; end if;
 foreach sig in array allowed loop execute format('grant execute on function %s to authenticated',sig); end loop;
 update competition_v2_private.config set enabled=true where singleton;
 perform competition_v2_private.register_verified_jobs();
 if (select count(*) from cron.job j where j.jobname=any(jobs) and j.active)<>4 then raise exception 'Expected four active competition jobs'; end if;
 if exists(select 1 from unnest(allowed) fn where not has_function_privilege('authenticated',fn,'EXECUTE')) then raise exception 'Client grant incomplete'; end if;
 perform pg_notify('pgrst','reload schema');
 return competition_v2_private.rollout_status();
end $function$;

-- 7. Drop new helper and catalog RPCs
drop function if exists competition_v2_private.apply_record_with_mosque(uuid, uuid, date, text, text, text, text, integer, uuid);
drop function if exists competition_v2_private.can_record_at_mosque(uuid, uuid, date, text, date, uuid);
drop function if exists public.rc_mosque_upsert(uuid, text, uuid, boolean, uuid);
drop function if exists public.rc_mosques_list();

-- 8. Drop added columns, constraints, indexes
drop index if exists competition_v2_private.recorders_mosque_ids_gin_idx;
alter table competition_v2_private.recorders drop constraint if exists recorders_mosque_ids_nonempty_check;
alter table competition_v2_private.recorders drop column if exists mosque_ids;

drop index if exists competition_v2_private.corrections_mosque_id_idx;
alter table competition_v2_private.corrections drop constraint if exists corrections_mosque_id_status_check;
alter table competition_v2_private.corrections drop column if exists mosque_id;

drop index if exists competition_v2_private.prayer_facts_mosque_id_idx;
alter table competition_v2_private.prayer_facts drop constraint if exists prayer_facts_mosque_id_status_check;
alter table competition_v2_private.prayer_facts drop column if exists mosque_id;

-- 9. Drop public.mosques table
drop table if exists public.mosques;

notify pgrst, 'reload schema';

commit;
