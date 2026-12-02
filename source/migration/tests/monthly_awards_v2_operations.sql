\set ON_ERROR_STOP on
\ir monthly_awards_v2_preview.sql
alter table public.profiles add column full_name text;
update public.profiles set full_name=role,phone=case when role='guardian' then 'fixture-number' end;
create table public.notifications(recipient_id uuid,sender_id uuid,halaqa_id uuid,student_id uuid,kind text,title text,body text,source_key text,deep_link text,unique(recipient_id,source_key));
create table public.monthly_awards(id uuid,month date,scope text,halaqa_id uuid,category_id uuid,student_id uuid,track text,rank int,total_score numeric,hifz_pct numeric,sard_pct numeric,attendance_pct numeric,behavior_score numeric,quality_score numeric,pages numeric,reason text);
create function public.rc46_set_donor_contact(p_student uuid,p_allowed boolean) returns boolean language sql as $$select true$$;
create function public.rc46_awards_payload(p_month date,p_scope text,p_private boolean) returns jsonb language sql as $$select '{}'::jsonb$$;
create function public.rc46_compute_awards(p_month date) returns jsonb language sql as $$select '{}'::jsonb$$;
create function public.rc46_approve_awards(p_month date) returns boolean language sql as $$select true$$;
create function public.rc46_exclude_award(p_month date,p_student uuid,p_reason text) returns jsonb language sql as $$select '{}'::jsonb$$;
create function public.rc46_cron_compute() returns jsonb language sql as $$select '{}'::jsonb$$;
\ir ../proposals/monthly_awards_v2_operations.sql
\ir ../proposals/monthly_awards_v2_legacy_privacy.sql
insert into public.student_categories values ('00000000-0000-4000-8000-000000000061','الفئة','00000000-0000-4000-8000-000000000011');
-- Fixture only: set the category on preexisting v2 approved and draft results.
update halaqati_awards_private.results set category_id='00000000-0000-4000-8000-000000000061',category_name='الفئة' where student_id='00000000-0000-4000-8000-000000000021';
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000001',false);
do $owner$
declare m date:=(date_trunc('month',current_date)-interval '1 month')::date;
 h uuid:='00000000-0000-4000-8000-000000000011'; p jsonb; run bigint;
begin
 if jsonb_array_length(public.rc_awards_v2_inbox(m,h,'general_hifz'))<>1 then raise exception 'missing review suggestion'; end if;
 p:=public.rc_awards_v2_month_review(m,null,null);
 if jsonb_array_length(p->'scopes')<>1 then raise exception 'missing scope to review'; end if;
 begin perform public.rc_awards_v2_month_review(m,array[999999::bigint],'reviewed'); raise exception 'stale batch accepted'; exception when serialization_failure then null; end;
 run:=(p->'scopes'->0->>'id')::bigint;
 perform public.rc_awards_v2_notifications(h,true,false);
 p:=public.rc_awards_v2_month_review(m,array[run],'reviewed all calculated scopes');
 if (p->>'approved')::int<>1 then raise exception 'batch failed'; end if;
 perform public.rc_awards_v2_map_category('00000000-0000-4000-8000-000000000061','common-A');
 p:=public.rc_awards_v2_global(m,'general_hifz',null,'compute');
 if jsonb_array_length(p->'rows')<>1 or p->'rows'->0->>'category'<>'common-A' then raise exception 'global ranking failed: %',p; end if;
 p:=public.rc_awards_v2_global(m,'general_hifz',(p->>'id')::bigint,'approve');
 if p->>'status'<>'approved' then raise exception 'global approval failed'; end if;
 begin perform public.rc46_compute_awards(m); raise exception 'legacy overwrote v2 month'; exception when object_not_in_prerequisite_state then null; end;
 begin perform public.rc_awards_v2_contact_consent('00000000-0000-4000-8000-000000000021',h,'00000000-0000-4000-8000-000000000006',true); raise exception 'admin consent accepted'; exception when insufficient_privilege then null; end;
end $owner$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000005',false);
do $guardian$
declare s uuid:='00000000-0000-4000-8000-000000000021'; h uuid:='00000000-0000-4000-8000-000000000011'; d uuid:='00000000-0000-4000-8000-000000000006'; p jsonb;
begin
 p:=public.rc_awards_v2_contact_options(s,h);
 if jsonb_array_length(p)<>1 or (p->0->>'allowed')::boolean then raise exception 'unconsented phone option'; end if;
 perform public.rc_awards_v2_contact_consent(s,h,d,true);
 if not (public.rc_awards_v2_contact_options(s,h)->0->>'allowed')::boolean then raise exception 'consent missing'; end if;
end $guardian$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000006',false);
do $donor$
declare p jsonb;
begin
 p:=public.rc_awards_v2_contact_read('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011',(date_trunc('month',current_date)-interval '1 month')::date,'general_hifz');
 if jsonb_array_length(p)<>1 or p->0->>'phone'<>'fixture-number' then raise exception 'consented contact missing'; end if;
end $donor$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000005',false);
select public.rc_awards_v2_contact_consent('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011','00000000-0000-4000-8000-000000000006',false);
select set_config('fixture.actor','00000000-0000-4000-8000-000000000006',false);
do $revoked$ begin
 if jsonb_array_length(public.rc_awards_v2_contact_read('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011',(date_trunc('month',current_date)-interval '1 month')::date,'general_hifz'))<>0 then raise exception 'revoked phone leaked'; end if;
end $revoked$;
reset role;
do $acl$ begin
 if (select count(*) from public.notifications)<>1 or exists(select 1 from public.notifications where recipient_id<>'00000000-0000-4000-8000-000000000005') then raise exception 'notification preferences failed'; end if;
 if has_function_privilege('authenticated','public.rc46_set_donor_contact(uuid,boolean)','EXECUTE') or has_function_privilege('authenticated','public.rc46_cron_compute()','EXECUTE') or has_table_privilege('authenticated','halaqati_awards_private.contact_consents','SELECT') or has_function_privilege('anon','public.rc_awards_v2_contact_read(uuid,uuid,date,text)','EXECUTE') then raise exception 'contact ACL regression'; end if;
end $acl$;

-- Live line evidence fixture: two disjoint ranges on the same page; duplicate and
-- failed repeat cannot fill the gap. Historical fixture assertions above remain.
alter table public.recitation_entries add column created_at timestamptz;
alter table public.recitation_entries add column selection_data jsonb;
alter table public.recitation_entries add column phase_id uuid;
alter table public.recitation_entries add column plan_id uuid;
alter table public.smart_plans add column status text;
alter table public.smart_plans add column start_date date;
alter table public.smart_plans add column end_date date;
alter table public.smart_plans add column target_pages numeric;
create table public.smart_plan_events(student_id uuid,plan_id uuid,phase_id uuid,event_date date,event_type text);
\ir ../proposals/monthly_awards_v2_line_evidence.sql
insert into public.smart_plans(id,student_id,halaqa_id,scope_type,plan_type,legacy,updated_at,status,start_date,end_date,target_pages,period_month)
values('00000000-0000-4000-8000-000000000071','00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011','student','hifz',false,now(),'active',date_trunc('month',current_date)::date,(date_trunc('month',current_date)+interval '1 month - 1 day')::date,1,date_trunc('month',current_date)::date);
insert into public.smart_plan_phases values ('00000000-0000-4000-8000-000000000072','00000000-0000-4000-8000-000000000071','sard',date_trunc('month',current_date)::date,(date_trunc('month',current_date)+interval '1 month - 1 day')::date,1,'active');
insert into public.smart_plan_phase_states(phase_id,student_id,status) values('00000000-0000-4000-8000-000000000072','00000000-0000-4000-8000-000000000021','active');
insert into public.sessions values ('00000000-0000-4000-8000-000000000073','00000000-0000-4000-8000-000000000011',current_date,'closed');
insert into public.recitation_entries(id,session_id,student_id,activity_type,safety_percentage,evaluation,pages_count,created_at,selection_data,phase_id,plan_id)
select ('00000000-0000-4000-8000-0000000000'||n)::uuid,'00000000-0000-4000-8000-000000000073','00000000-0000-4000-8000-000000000021','sard',100,ev,1,now()+n::integer*interval '1 second',jsonb_build_object('qcf_line_keys',keys),'00000000-0000-4000-8000-000000000072','00000000-0000-4000-8000-000000000071'
from (values ('74','excellent','["1:1","1:2","1:3"]'::jsonb),('75','excellent','["1:9","1:10","1:11"]'::jsonb),('76','excellent','["1:1","1:2"]'::jsonb),('77','repeat','["1:3"]'::jsonb)) v(n,ev,keys);
do $lines$
declare pct numeric;
begin
 pct:=halaqati_awards_private.frozen_phase_percent('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011',date_trunc('month',current_date)::date,'sard');
 if round(pct,4) is distinct from 33.3333::numeric then raise exception 'exact line coverage failed: %',pct; end if;
 update public.recitation_entries set selection_data='{"qcf_line_keys":["bad"]}' where id='00000000-0000-4000-8000-000000000074';
 if halaqati_awards_private.frozen_phase_percent('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011',date_trunc('month',current_date)::date,'sard') is not null then raise exception 'invalid evidence converted to a score'; end if;
end $lines$;

-- Final isolated fixture: comparable improvement, scheduler ACL/idempotency,
-- and official certificate identity. RC24 fixture is a stub, not the real server.
\ir ../proposals/monthly_awards_v2_scheduler.sql
alter table public.halaqas add column center_id uuid;
create table public.centers(id uuid primary key,name text);
create table public.certificates(id uuid primary key default gen_random_uuid(), student_id uuid,halaqa_id uuid,certificate_type text,title text,issue_date date,status text,series_key text,snapshot jsonb,created_by uuid,certificate_number text,current_revision_id uuid);
alter table public.certificates add column source_plan_id uuid;
alter table public.certificates add column source_phase_id uuid;
create table public.certificate_revisions(id uuid primary key default gen_random_uuid(),certificate_id uuid,revision_no int,render_snapshot jsonb,content_hash text);
create function public.rc24_issue_certificate(p_certificate_id uuid,p_series_key text,p_issue_date date,p_render_snapshot jsonb) returns jsonb
language plpgsql as $$
declare v uuid;
begin
 insert into public.certificate_revisions(certificate_id,revision_no,render_snapshot,content_hash)
 values(p_certificate_id,1,p_render_snapshot||jsonb_build_object('official_number','fixture-number'),'fixture-hash') returning id into v;
 update public.certificates set status='issued',certificate_number='fixture-number',current_revision_id=v where id=p_certificate_id;
 return jsonb_build_object('id',p_certificate_id);
end $$;
\ir ../proposals/monthly_awards_v2_certificates.sql
create trigger fixture_certificate_scope before insert or update on public.certificates for each row execute function public.rc121_certificate_scope_guard();
-- Use an isolated current base result under exactly the previous policy.
do $baseline$
declare old_run halaqati_awards_private.runs%rowtype; n bigint;
begin
 select * into old_run from halaqati_awards_private.runs where month=(date_trunc('month',current_date)-interval '1 month')::date and track='general_hifz' and status='approved' order by id desc limit 1;
 insert into halaqati_awards_private.runs(month,halaqa_id,track,policy_version,policy,computed_by)
 values(date_trunc('month',current_date)::date,old_run.halaqa_id,old_run.track,old_run.policy_version,old_run.policy,old_run.computed_by) returning id into n;
 insert into halaqati_awards_private.results(run_id,student_id,name,category_id,category_name,metrics,absences,grade)
 select n,student_id,name,category_id,category_name,metrics,absences,grade||'{"score":100}' from halaqati_awards_private.results where run_id=old_run.id and student_id='00000000-0000-4000-8000-000000000021';
 if (halaqati_awards_private.improvement_metrics('00000000-0000-4000-8000-000000000021',old_run.halaqa_id,date_trunc('month',current_date)::date)->>'improvement')::numeric is distinct from 4 then raise exception 'comparable improvement failed'; end if;
 if halaqati_awards_private.improvement_metrics('00000000-0000-4000-8000-000000000022',old_run.halaqa_id,date_trunc('month',current_date)::date)->'improvement'<>'null'::jsonb then raise exception 'missing baseline invented'; end if;
end $baseline$;
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000001',false);
do $owner_final$
declare h uuid:='00000000-0000-4000-8000-000000000011'; m date:=(date_trunc('month',current_date)-interval '1 month')::date;
 r bigint; first jsonb; second jsonb; cfg jsonb;
begin
 r:=(public.rc_awards_v2_snapshot(m,h,'general_hifz')->>'run_id')::bigint;
 first:=public.rc_awards_v2_issue_certificate(r,'00000000-0000-4000-8000-000000000021');
 second:=public.rc_awards_v2_issue_certificate(r,'00000000-0000-4000-8000-000000000021');
 if first->'record'->>'id' is distinct from second->'record'->>'id' or first->'record'->>'certificate_number'<>'fixture-number' then raise exception 'certificate duplicate'; end if;
 begin perform public.rc_awards_v2_issue_certificate(r,'00000000-0000-4000-8000-000000000022'); raise exception 'ineligible certificate'; exception when insufficient_privilege then null; end;
 cfg:='{"weights":{"attendance":100},"minimums":{},"max_absences":2,"winner_count":3,"certificate_count":0}';
 perform public.rc_save_award_policy_v2(h,'attendance',cfg,null);
 perform public.rc_awards_v2_scheduler(true,m);
end $owner_final$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000005',false);
do $denied$
begin
 begin perform public.rc_awards_v2_scheduler(true,date_trunc('month',current_date)::date); raise exception 'guardian enabled scheduler'; exception when insufficient_privilege then null; end;
 begin perform public.rc_awards_v2_issue_certificate(1,'00000000-0000-4000-8000-000000000021'); raise exception 'guardian issued certificate'; exception when insufficient_privilege then null; end;
end $denied$;
reset role;
do $scheduled$
declare p jsonb; q jsonb;
begin
 p:=halaqati_awards_private.compute_previous_month(current_date);
 q:=halaqati_awards_private.compute_previous_month(current_date);
 if (p->>'computed')::int<>1 or (q->>'computed')::int<>0 or jsonb_array_length(p->'errors')<>0 then raise exception 'scheduler not idempotent: % %',p,q; end if;
 if (select count(*) from public.certificates)<>1 or (select count(*) from public.certificate_revisions)<>1 then raise exception 'duplicate official records'; end if;
 if has_function_privilege('authenticated','halaqati_awards_private.compute_previous_month(date)','EXECUTE') or has_function_privilege('authenticated','halaqati_awards_private.compute_core(date,uuid,text,bigint,text,uuid)','EXECUTE') or has_function_privilege('authenticated','halaqati_awards_private.policy_lookup(uuid,text)','EXECUTE') or has_function_privilege('anon','public.rc_awards_v2_issue_certificate(bigint,uuid)','EXECUTE') then raise exception 'worker or certificate ACL'; end if;
end $scheduled$;

-- Secondary program certificate: legitimate historical membership and approved
-- result allow issuance; a direct unrelated certificate remains forbidden.
insert into public.student_halaqa_memberships(student_id,halaqa_id,status,joined_at,ended_at)
values('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000012','active',current_date-100,null);
do $secondary_setup$
declare rid bigint;
begin
 insert into halaqati_awards_private.runs(month,halaqa_id,track,policy,status,computed_by,approved_by,approved_at)
 values((date_trunc('month',current_date)-interval '1 month')::date,'00000000-0000-4000-8000-000000000012','program','{"weights":{"attendance":100},"minimums":{},"max_absences":2,"winner_count":3,"certificate_count":3}','approved','00000000-0000-4000-8000-000000000001','00000000-0000-4000-8000-000000000001',now()) returning id into rid;
 insert into halaqati_awards_private.results(run_id,student_id,name,metrics,absences,grade,rank,winner,certificate)
 values(rid,'00000000-0000-4000-8000-000000000021','A','{}',0,'{"state":"eligible","score":100}',1,true,true),
 (rid,'00000000-0000-4000-8000-000000000022','B','{}',0,'{"state":"eligible","score":99}',2,true,true);
 begin
 insert into public.certificates(student_id,halaqa_id,certificate_type,status,series_key) values('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000012','achievement','draft','monthly');
 raise exception 'direct secondary certificate bypass';
 exception when check_violation then null; end;
 perform set_config('fixture.secondary_run',rid::text,false);
end $secondary_setup$;
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000001',false);
do $secondary$
declare p jsonb; q jsonb; rid bigint:=current_setting('fixture.secondary_run')::bigint;
begin
 p:=public.rc_awards_v2_issue_certificate(rid,'00000000-0000-4000-8000-000000000021');
 q:=public.rc_awards_v2_issue_certificate(rid,'00000000-0000-4000-8000-000000000021');
 if p->'record'->>'halaqa_id'<>'00000000-0000-4000-8000-000000000012' or p->'record'->>'id' is distinct from q->'record'->>'id' then raise exception 'secondary certificate invalid'; end if;
 begin perform public.rc_awards_v2_issue_certificate(rid,'00000000-0000-4000-8000-000000000022'); raise exception 'unlinked secondary award accepted'; exception when insufficient_privilege then null; end;
end $secondary$;
reset role;

-- Reopen audit must be explicit; original approved global board is preserved.
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000001',false);
do $global_reopen$
declare m date:=(date_trunc('month',current_date)-interval '1 month')::date; p jsonb; old_id bigint;
begin
 p:=public.rc_awards_v2_global(m,'general_hifz',null,'read'); old_id:=(p->>'id')::bigint;
 begin perform public.rc_awards_v2_global(m,'general_hifz',old_id,'reopen'); raise exception 'missing reopening reason accepted'; exception when invalid_parameter_value then null; end;
 p:=public.rc_awards_v2_global(m,'general_hifz',old_id,'reopen','fixture correction');
 if p->>'status'<>'draft' or (p->>'id')::bigint=old_id then raise exception 'global reopen failed'; end if;
end $global_reopen$;
reset role;
do $reopen_audit$
begin
 if not exists(select 1 from halaqati_awards_private.global_runs where status='draft' and reopen_reason='fixture correction') or not exists(select 1 from halaqati_awards_private.global_runs where status='approved') then raise exception 'global review history lost'; end if;
end $reopen_audit$;

-- A common category and equal improvement weights are not sufficient if
-- underlying base score policies/tracks differ across circles.
insert into public.student_categories values ('00000000-0000-4000-8000-000000000062','الفئة','00000000-0000-4000-8000-000000000012');
do $global_baseline$
declare rid bigint; h uuid; c uuid; s uuid; pol jsonb:='{"weights":{"improvement":100},"minimums":{},"max_absences":2,"winner_count":3,"certificate_count":0}';
begin
 for h,c,s in select * from (values
 ('00000000-0000-4000-8000-000000000011'::uuid,'00000000-0000-4000-8000-000000000061'::uuid,'00000000-0000-4000-8000-000000000021'::uuid),
 ('00000000-0000-4000-8000-000000000012'::uuid,'00000000-0000-4000-8000-000000000062'::uuid,'00000000-0000-4000-8000-000000000022'::uuid)) t(h,c,s)
 loop
 insert into halaqati_awards_private.runs(month,halaqa_id,track,policy,status,computed_by,approved_by,approved_at)
 values((date_trunc('month',current_date)-interval '1 month')::date,h,'improvement',pol,'approved','00000000-0000-4000-8000-000000000001','00000000-0000-4000-8000-000000000001',now()) returning id into rid;
 insert into halaqati_awards_private.results(run_id,student_id,name,category_id,metrics,absences,grade,rank,winner)
 values(rid,s,'fixture',c,jsonb_build_object('baseline_track',case when h='00000000-0000-4000-8000-000000000011' then 'general_hifz' else 'program' end,'baseline_policy',pol),0,'{"state":"eligible","score":20}',1,true);
 end loop;
end $global_baseline$;
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000001',false);
do $mixed$
begin
 perform public.rc_save_award_policy_v2(null,'improvement','{"weights":{"improvement":100},"minimums":{},"max_absences":2,"winner_count":3,"certificate_count":0}',null);
 perform public.rc_awards_v2_map_category('00000000-0000-4000-8000-000000000062','common-A');
 begin perform public.rc_awards_v2_global((date_trunc('month',current_date)-interval '1 month')::date,'improvement',null,'compute'); raise exception 'incomparable improvement accepted'; exception when object_not_in_prerequisite_state then
 if sqlerrm not like 'improvement baselines differ%' then raise; end if;
 end;
end $mixed$;
reset role;
