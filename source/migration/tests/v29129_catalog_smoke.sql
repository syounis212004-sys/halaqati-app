\set ON_ERROR_STOP on
-- Synthetic rows only, on the disposable catalog fixture.
select set_config('fixture.actor','00000000-0000-4000-8000-000000000001',false);
insert into public.profiles(id,role,approval_status,is_platform_owner) values
('00000000-0000-4000-8000-000000000001','admin','approved',true),
('00000000-0000-4000-8000-000000000002','guardian','approved',false);
insert into public.halaqas(id,name,halaqa_type) values ('00000000-0000-4000-8000-000000000011','Synthetic circle','regular'),('00000000-0000-4000-8000-000000000012','Synthetic program','tajweed');
insert into public.students(id,full_name,halaqa_id,track_code,enrollment_date) values ('00000000-0000-4000-8000-000000000021','Synthetic student','00000000-0000-4000-8000-000000000011','tathbit',current_date-120);
insert into public.student_halaqa_memberships(student_id,halaqa_id,membership_type,status,joined_at) values ('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000012','participant','active',current_date-100);
insert into public.smart_plans(id,student_id,halaqa_id,plan_type,title,target_units,target_pages,start_date,end_date,period_month,settings)
values ('00000000-0000-4000-8000-000000000031','00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011','tathbit','Old month fixture',20,20,(date_trunc('month',current_date)-interval '1 month')::date,(date_trunc('month',current_date)-interval '1 day')::date,(date_trunc('month',current_date)-interval '1 month')::date,'{"route_direction":"forward_surahs_forward_ayahs","tathbit_cycle_mode":"continuous"}');
insert into public.sessions(id,halaqa_id,session_date,status) values ('00000000-0000-4000-8000-000000000041','00000000-0000-4000-8000-000000000011',(date_trunc('month',current_date)-interval '1 day')::date,'closed');
insert into public.recitation_entries(session_id,student_id,activity_type,plan_id,start_surah,start_ayah,end_surah,end_ayah,evaluation,pages_count,created_at)
select '00000000-0000-4000-8000-000000000041','00000000-0000-4000-8000-000000000021','tathbit','00000000-0000-4000-8000-000000000031',2,a,2,b,'excellent',10,now()+i*interval '1 second' from (values(1,5,1),(20,25,2),(1,3,3)) x(a,b,i);
do $range$
declare expected numeric; got numeric; result jsonb; second jsonb; 
begin
 expected:=cardinality(halaqati_awards_private.range_keys(2001,2025,'forward_surahs_forward_ayahs'))::numeric/15;
 got:=halaqati_awards_private.covered_lines('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011','00000000-0000-4000-8000-000000000031',null,'tathbit',(date_trunc('month',current_date)-interval '1 month')::date,(date_trunc('month',current_date)-interval '1 day')::date);
 if got is distinct from expected or expected<=0 then raise exception 'range mismatch: % expected %',got,expected; end if;
 result:=public.rc152_roll_tathbit_months_core(); second:=public.rc152_roll_tathbit_months_core();
 if (result->>'frozen')::int<>1 or (result->>'created')::int<>1 or (second->>'frozen')::int<>0 or (second->>'created')::int<>0 then raise exception 'rollover failed/idempotency: % %',result,second; end if;
 if (select (frozen_summary->>'completed_pages')::numeric from public.smart_plans where id='00000000-0000-4000-8000-000000000031') is distinct from expected then raise exception 'frozen range mismatch'; end if;
 if (select count(*) from public.smart_plans where period_month=date_trunc('month',current_date)::date and range_start_surah=2 and range_start_ayah=4)<>1 then raise exception 'last chronological anchor expected'; end if;
 raise notice 'RANGE_AND_ROLLOVER_PASS';
end $range$;
do $award$
declare rid bigint;
begin
 insert into halaqati_awards_private.runs(month,halaqa_id,track,policy,status,computed_by,approved_by,approved_at)
 values((date_trunc('month',current_date)-interval '1 month')::date,'00000000-0000-4000-8000-000000000012','program','{"weights":{"attendance":100},"minimums":{},"max_absences":2,"winner_count":3,"certificate_count":3}','approved','00000000-0000-4000-8000-000000000001','00000000-0000-4000-8000-000000000001',now()) returning id into rid;
 insert into halaqati_awards_private.results(run_id,student_id,name,metrics,absences,grade,rank,winner,certificate)
 values(rid,'00000000-0000-4000-8000-000000000021','Synthetic student','{}',0,'{"state":"eligible","score":100}',1,true,true);
 perform set_config('fixture.run',rid::text,false);
 begin insert into public.certificates(student_id,halaqa_id,certificate_type,status,series_key) values('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000012','achievement','draft','monthly'); raise exception 'direct insert bypass'; exception when check_violation then null; end;
end $award$;
set role authenticated;
do $cert$
declare first jsonb; second jsonb; rid bigint:=current_setting('fixture.run')::bigint;
begin
 first:=public.rc_awards_v2_issue_certificate(rid,'00000000-0000-4000-8000-000000000021');
 second:=public.rc_awards_v2_issue_certificate(rid,'00000000-0000-4000-8000-000000000021');
 if first->'record'->>'id' is distinct from second->'record'->>'id' or first->'record'->>'status'<>'issued' or coalesce(first->'record'->>'certificate_number','')='' then raise exception 'real RC24 issuance/idempotency failed'; end if;
 raise notice 'RC24_CERTIFICATE_PASS';
end $cert$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000002',false);
do $denied$
begin
 begin perform public.rc_awards_v2_issue_certificate(current_setting('fixture.run')::bigint,'00000000-0000-4000-8000-000000000021'); raise exception 'guardian issuance bypass'; exception when insufficient_privilege then null; end;
 begin perform public.rc_awards_v2_scheduler(true,current_date); raise exception 'guardian scheduler bypass'; exception when insufficient_privilege then null; end;
 raise notice 'GUARDIAN_DENIAL_PASS';
end $denied$;
reset role;
do $verify$
begin
 if (select count(*) from public.certificates)<>1 or (select count(*) from public.certificate_revisions)<>1 then raise exception 'duplicate official record'; end if;
 if has_function_privilege('authenticated','public.rc152_roll_tathbit_months_core()','EXECUTE') then raise exception 'rollover ACL differs from production'; end if;
end $verify$;
