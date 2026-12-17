\set ON_ERROR_STOP on
-- Isolated PostgreSQL fixture. Never execute against production.
create role anon nologin;
create role authenticated nologin;
create schema auth;
create function auth.uid() returns uuid language sql stable as $$select nullif(current_setting('fixture.actor',true),'')::uuid$$;
create table public.profiles(id uuid primary key,role text,active boolean, frozen boolean,approval_status text,is_platform_owner boolean,association_id uuid,phone text);
create table public.halaqas(id uuid primary key,name text,association_id uuid,active boolean,halaqa_type text);
create table public.students(id uuid primary key,full_name text,halaqa_id uuid,category_id uuid,track_code text,status text,withdrawn_at timestamptz,enrollment_date date);
create table public.student_categories(id uuid primary key,name text,halaqa_id uuid);
create table public.halaqa_teachers(halaqa_id uuid,teacher_id uuid);
create table public.halaqa_supervisors(halaqa_id uuid,supervisor_id uuid);
create table public.student_guardians(student_id uuid,guardian_id uuid);
create table public.student_halaqa_memberships(student_id uuid,halaqa_id uuid,status text,joined_at date,ended_at date);
create table public.donor_halaqas(donor_id uuid,halaqa_id uuid,active boolean);
create table public.monthly_award_months(month date primary key,status text);
create table public.smart_plans(id uuid primary key,student_id uuid,halaqa_id uuid,scope_type text,plan_type text,legacy boolean,period_month date,frozen_at timestamptz,frozen_summary jsonb,updated_at timestamptz);
create table public.smart_plan_phases(id uuid primary key,plan_id uuid,phase_type text,start_date date,end_date date,target_pages numeric,status text);
create table public.smart_plan_phase_states(phase_id uuid,student_id uuid,status text,frozen_completed_pages numeric,frozen_target_pages numeric,start_date_override date,end_date_override date,target_pages_override numeric);
create table public.sessions(id uuid primary key,halaqa_id uuid,session_date date,status text);
create table public.attendance_records(session_id uuid,student_id uuid,status text);
create table public.recitation_entries(id uuid primary key,session_id uuid,student_id uuid,activity_type text,safety_percentage numeric,evaluation text,pages_count numeric);
create table public.student_daily_notes(session_id uuid,student_id uuid,behavior text,behavior_score smallint);
create table public.student_exams(student_id uuid,halaqa_id uuid,exam_date date,score numeric);
create table public.educational_assessments(session_id uuid,student_id uuid,metric text,score smallint);
\ir ../proposals/monthly_awards_v2_policy.sql
do $test$
declare p jsonb := '{"weights":{"hifz":40,"sard":30,"attendance":10,"behavior":10,"quality":10},"minimums":{"hifz":90,"sard":100},"max_absences":2,"winner_count":3,"certificate_count":3}';
 g jsonb;
begin
 g := halaqati_awards_private.grade(p,'{"hifz":90,"sard":100,"attendance":100,"behavior":100,"quality":100}',2);
 if g->>'state'<>'eligible' or (g->>'score')::numeric<>96 then raise exception '90 percent boundary/score failed: %',g; end if;
 g := halaqati_awards_private.grade(p,'{"hifz":90,"sard":100,"attendance":100,"quality":100}',2);
 if g->>'state'<>'incomplete' or g->'score'<>'null'::jsonb then raise exception 'missing score fabricated: %',g; end if;
 g := halaqati_awards_private.grade(p,'{"hifz":90,"sard":100,"attendance":100,"behavior":0,"quality":100}',3);
 if g->>'state'<>'ineligible' or (g->>'score')::numeric<>86 then raise exception 'actual zero / absence failed: %',g; end if;
 begin perform halaqati_awards_private.validate_policy('general_hifz',p||'{"weights":{"hifz":40}}'); raise exception 'invalid sum accepted'; exception when invalid_parameter_value then null; end;
 begin perform halaqati_awards_private.validate_policy('general_hifz',p||'{"minimums":{}}'); raise exception 'missing mandatory plan accepted'; exception when invalid_parameter_value then null; end;
 if has_table_privilege('authenticated','halaqati_awards_private.policies','SELECT') or has_function_privilege('anon','public.rc_award_policy_v2(uuid,text)','EXECUTE') or has_function_privilege('authenticated','halaqati_awards_private.grade(jsonb,jsonb,integer)','EXECUTE') then raise exception 'ACL regression'; end if;
end $test$;
insert into public.profiles values
 ('00000000-0000-4000-8000-000000000001','admin',true,false,'approved',true,null,null),
 ('00000000-0000-4000-8000-000000000002','admin',true,false,'approved',false,'00000000-0000-4000-8000-000000000010',null),
 ('00000000-0000-4000-8000-000000000003','teacher',true,false,'approved',false,null,null),
 ('00000000-0000-4000-8000-000000000004','admin',true,true,'approved',true,null,null);
insert into public.halaqas values
 ('00000000-0000-4000-8000-000000000011','A','00000000-0000-4000-8000-000000000010',true,'regular'),
 ('00000000-0000-4000-8000-000000000012','B',null,true,'course');
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000001',false);
do $owner$
declare p jsonb; v bigint;
begin
 p:=public.rc_award_policy_v2(null,'general_hifz');
 if p->>'source'<>'default' then raise exception 'default not returned'; end if;
 v:=(public.rc_save_award_policy_v2(null,'general_hifz',p->'policy',null)->>'version')::bigint;
 if v is null then raise exception 'save failed'; end if;
 begin perform public.rc_save_award_policy_v2(null,'general_hifz',p->'policy',null); raise exception 'stale save allowed'; exception when serialization_failure then null; end;
 if public.rc_award_policy_v2('00000000-0000-4000-8000-000000000011','general_hifz')->>'source'<>'global' then raise exception 'global fallback failed'; end if;
 if public.rc_award_policy_v2(null,'tathbit')->'policy'<>'null'::jsonb then raise exception 'unapproved default invented'; end if;
end $owner$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000002',false);
do $scoped$
declare p jsonb;
begin
 p:=public.rc_award_policy_v2('00000000-0000-4000-8000-000000000011','general_hifz');
 perform public.rc_save_award_policy_v2('00000000-0000-4000-8000-000000000011','general_hifz',p->'policy',null);
 begin perform public.rc_award_policy_v2('00000000-0000-4000-8000-000000000012','general_hifz'); raise exception 'cross association read'; exception when insufficient_privilege then null; end;
 begin perform public.rc_save_award_policy_v2(null,'general_hifz',p->'policy',null); raise exception 'nonowner global write'; exception when insufficient_privilege then null; end;
end $scoped$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000003',false);
do $staff$
begin
 begin perform public.rc_award_policy_v2(null,'general_hifz'); raise exception 'teacher read global allowed'; exception when insufficient_privilege then null; end;
end $staff$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000004',false);
do $frozen$
begin
 begin perform public.rc_award_policy_v2(null,'general_hifz'); raise exception 'frozen owner allowed'; exception when insufficient_privilege then null; end;
end $frozen$;
reset role;
do $history$ begin
 if (select count(*) from halaqati_awards_private.policies)<>2 then raise exception 'version history incorrect'; end if;
end $history$;
