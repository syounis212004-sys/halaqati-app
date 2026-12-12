\set ON_ERROR_STOP on
\ir report_v2_atomic_session_candidate.sql
-- Minimal synthetic contracts for existing STABLE domain endpoints; not a full production migration.
create table public.smart_plans(id uuid primary key,halaqa_id uuid,student_id uuid,title text,scope_type text,
 start_date date,end_date date,plan_type text,target_pages numeric,status text);
alter table public.smart_plans enable row level security;
grant select on public.smart_plans to authenticated;
create policy fixture_plan_scope on public.smart_plans for select to authenticated using(public.can_manage_halaqa(halaqa_id));
insert into public.smart_plans values(public.fixture_id(81),public.fixture_id(11),public.fixture_id(21),'Synthetic plan','student','2026-10-01','2026-11-20','hifz',10,'active'),
 (public.fixture_id(82),public.fixture_id(13),null,'Foreign plan','halaqa','2026-11-01','2026-11-30','hifz',20,'active');
create table public.smart_plan_phases(id uuid primary key,plan_id uuid,phase_type text,start_date date,end_date date);
create table public.smart_plan_phase_states(phase_id uuid,student_id uuid,status text,start_date_override date,end_date_override date,completed_at timestamptz,frozen_completed_pages numeric,frozen_target_pages numeric);
create table public.student_goals(id uuid primary key,student_id uuid,period_start date,period_end date,target_hifz_pages numeric,target_sard_pages numeric,target_review_pages numeric);
alter table public.smart_plan_phases enable row level security;
alter table public.smart_plan_phase_states enable row level security;
alter table public.student_goals enable row level security;
grant select on public.smart_plan_phases,public.smart_plan_phase_states,public.student_goals to authenticated;
-- Deliberately permissive fixture: explicit source scope must still exclude other students.
create policy fixture_phase on public.smart_plan_phases for select to authenticated using(true);
create policy fixture_state on public.smart_plan_phase_states for select to authenticated using(true);
create policy fixture_goals on public.student_goals for select to authenticated using(true);
insert into public.smart_plan_phases values
 (public.fixture_id(101),public.fixture_id(81),'hifz','2026-11-01','2026-11-05'),
 (public.fixture_id(102),public.fixture_id(81),'sard','2026-10-25','2026-11-03'),
 (public.fixture_id(103),public.fixture_id(81),'tathbit','2026-11-06','2026-11-12');
insert into public.smart_plan_phase_states values
 (public.fixture_id(101),public.fixture_id(21),'completed',null,null,'2026-11-06',8,10),
 (public.fixture_id(102),public.fixture_id(21),'completed',null,null,'2026-11-04',4,5),
 (public.fixture_id(103),public.fixture_id(21),'completed',null,null,'2026-11-13',0,5),
 (public.fixture_id(101),public.fixture_id(22),'completed',null,null,'2026-11-06',99,100);
insert into public.student_goals values
 (public.fixture_id(104),public.fixture_id(21),'2026-11-01','2026-11-30',10,4,2),
 (public.fixture_id(105),public.fixture_id(22),'2026-11-01','2026-11-30',999,999,999);
create table public.smart_plan_month_archives(id uuid primary key,student_id uuid,halaqa_id uuid,period_month date,plan_type text,target_pages numeric,done_pages numeric,sard_target_pages numeric,sard_done_pages numeric);
alter table public.smart_plan_month_archives enable row level security;
grant select on public.smart_plan_month_archives to authenticated;
create policy fixture_month_archive on public.smart_plan_month_archives for select to authenticated using(true);
insert into public.smart_plan_month_archives values
 (public.fixture_id(106),public.fixture_id(21),public.fixture_id(11),'2026-11-01','hifz',12,7,4,3),
 (public.fixture_id(107),public.fixture_id(22),public.fixture_id(13),'2026-11-01','hifz',999,999,999,999),
 (public.fixture_id(108),public.fixture_id(22),public.fixture_id(11),'2026-11-01','hifz',999,999,999,999);
create table public.smart_plan_events(id uuid primary key,plan_id uuid,phase_id uuid,student_id uuid,event_type text,event_date date,payload jsonb);
alter table public.smart_plan_events enable row level security;
grant select on public.smart_plan_events to authenticated;
create policy fixture_event on public.smart_plan_events for select to authenticated using(true);
create function public.rc_awards_v2_snapshot(p_month date,p_halaqa uuid,p_track text) returns jsonb language sql stable as $$
 select jsonb_build_object('month',p_month,'halaqa_id',p_halaqa,'track',p_track,'run_id',case when p_track='general_hifz' then 1 else 2 end,
 'status','approved','rows',jsonb_build_array(jsonb_build_object('student_id',public.fixture_id(21),'name','Synthetic winner','winner',true,'rank',1,'private','no-contact-leak')))
$$;
-- Private domain scope fixture mimics only the real interface, deliberately returns both contests from the list.
create schema competition_v2_private;
revoke all on schema competition_v2_private from public,anon,authenticated;
create table competition_v2_private.config(singleton boolean primary key,enabled boolean);
insert into competition_v2_private.config values(true,true);
create table competition_v2_private.contests(id uuid primary key,approval_status text,run_status text,result_version integer);
insert into competition_v2_private.contests values
 (public.fixture_id(91),'approved','finalized',1),(public.fixture_id(92),'approved','finalized',1);
create table competition_v2_private.scopes(contest_id uuid,halaqa_id uuid);
insert into competition_v2_private.scopes values
 (public.fixture_id(91),public.fixture_id(11)),(public.fixture_id(92),public.fixture_id(13));
create function competition_v2_private.scope_allowed(uuid) returns boolean language sql stable as $$
 select public.can_manage_halaqa($1)
$$;
create function public.contest_v2_list() returns jsonb language sql stable as $$
 select jsonb_build_array(jsonb_build_object('id',public.fixture_id(91),'name','Synthetic contest','starts_on','2026-11-01','ends_on','2026-11-20','run_status','finalized','approval_status','approved','result_version',1),
 jsonb_build_object('id',public.fixture_id(92),'name','Foreign contest','starts_on','2026-11-01','ends_on','2026-11-20','run_status','finalized','approval_status','approved','result_version',1))
$$;
create function public.contest_v2_results(p_contest uuid,p_after_student uuid,p_limit integer) returns jsonb language sql stable as $$
 select case when p_after_student is null then jsonb_build_object('rows',jsonb_build_array(
 jsonb_build_object('student_key',public.fixture_id(21),'name_snapshot','Synthetic winner','rank',1,'points',12)), 'result_version',1,'next_after',public.fixture_id(21))
 else jsonb_build_object('rows',jsonb_build_array(jsonb_build_object('student_key',public.fixture_id(22),'name_snapshot','Other circle student','rank',2,'points',3)), 'result_version',case when current_setting('fixture.bad_result_version',true)='yes' then 2 else 1 end,'next_after',null) end
$$;
\ir ../proposals/report_v2_atomic_special_candidate.sql
set role authenticated;
do $special$
declare b jsonb; h uuid:=public.fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30'; family text;
begin
 perform set_config('fixture.actor',public.fixture_id(1)::text,true);
 b:=public.report_v2_atomic_special_candidate(h,f,t,'all','all','plans');
 if b->>'status' is distinct from 'diagnostic' or jsonb_array_length(b->'rows')<>6 or b::text like '%Foreign plan%' or b::text like '%999%' or b::text like '%99.00%' or b::text not like '%80.00%' or b::text not like '%فترة جزئية%' or b::text not like '%صفر مشكوك فيه%' or b::text not like '%هدف طالب مسجل%' or b::text not like '%7 / 12%' then raise exception 'plan scope wrong'; end if;
 b:=public.report_v2_atomic_special_candidate(h,f,'2026-11-05','all','all','plans');
 if b->>'status' is distinct from 'diagnostic' or b::text like '%80.00%' or b::text like '%7 / 12%' or b::text not like '%شهر جزئي%' then raise exception 'lookahead or partial month archive leak'; end if;
 b:=public.report_v2_atomic_special_candidate(h,f,t,'all','all','awards');
 if b->>'status' is distinct from 'diagnostic' or jsonb_array_length(b->'rows')<>1 or b::text like '%no-contact-leak%' then raise exception 'award projection wrong'; end if;
 b:=public.report_v2_atomic_special_candidate(h,f,t,'all','all','competition');
 if b->>'status' is distinct from 'diagnostic' or jsonb_array_length(b->'rows')<>1 or b::text like '%Other circle student%' or b::text like '%Foreign contest%' then raise exception 'competition scope/pagination wrong'; end if;
 if halaqati_report_v2_competition_api.has_final_scope(public.fixture_id(92),h,1) is not false
 or halaqati_report_v2_competition_api.has_final_scope(public.fixture_id(91),h,2) is not false
 or has_schema_privilege('authenticated','competition_v2_private','USAGE')
 or has_function_privilege('anon','halaqati_report_v2_competition_api.has_final_scope(uuid,uuid,integer)','EXECUTE')
 then raise exception 'competition scope/ACL proof wrong'; end if;
 perform set_config('fixture.bad_result_version','yes',true);
 b:=public.report_v2_atomic_special_candidate(h,f,t,'all','all','competition');
 if b is distinct from '{"status":"source_unavailable","official":false}'::jsonb then raise exception 'mixed version pages accepted'; end if;
 perform set_config('fixture.bad_result_version','no',true);
 foreach family in array array['plans','awards','competition'] loop
  perform set_config('fixture.actor',public.fixture_id(5)::text,true);
  if public.report_v2_atomic_special_candidate(h,f,t,'all','all',family)->>'status' is distinct from 'denied' then raise exception 'guardian staff endpoint accepted'; end if;
  perform set_config('fixture.actor',public.fixture_id(4)::text,true);
  if public.report_v2_atomic_special_candidate(h,f,t,'all','all',family)->>'status' is distinct from 'denied' then raise exception 'foreign staff accepted'; end if;
 end loop;
end $special$;
reset role;
-- A transfer is not proof of historical membership; do not disclose personal plan or goal data.
update public.students set halaqa_id=public.fixture_id(13) where id=public.fixture_id(21);
set role authenticated;
do $transfer$
declare b jsonb;
begin
 perform set_config('fixture.actor',public.fixture_id(1)::text,true);
 b:=public.report_v2_atomic_special_candidate(public.fixture_id(11),'2026-11-01','2026-11-30','all','all','plans');
 if b->>'status' is distinct from 'diagnostic' or jsonb_array_length(b->'rows')<>0 then raise exception 'transferred student plan leak'; end if;
end $transfer$;
reset role;
select 'PASS special family scope, plan, award redaction, competition pagination and isolation (synthetic domain RPCs)';

-- New group/category phase evidence cases; never invent assignments for other students.
update public.students set halaqa_id=public.fixture_id(11) where id=public.fixture_id(21);
insert into public.smart_plans values
 (public.fixture_id(181),public.fixture_id(11),null,'Group plan','halaqa','2026-11-01','2026-11-30','hifz',20,'active'),
 (public.fixture_id(182),public.fixture_id(11),null,'Category plan','category','2026-11-01','2026-11-30','hifz',20,'active');
insert into public.smart_plan_phases values
 (public.fixture_id(191),public.fixture_id(181),'hifz','2026-11-01','2026-11-05'),
 (public.fixture_id(192),public.fixture_id(182),'sard','2026-11-01','2026-11-05');
insert into public.smart_plan_phase_states values
 (public.fixture_id(191),public.fixture_id(21),'completed',null,null,'2026-11-06',9,10),
 (public.fixture_id(192),public.fixture_id(21),'completed',null,null,'2026-11-06',6,10),
 (public.fixture_id(191),public.fixture_id(22),'completed',null,null,'2026-11-06',999,1000);
insert into public.smart_plan_events values
 (public.fixture_id(201),public.fixture_id(181),public.fixture_id(191),public.fixture_id(21),'phase_completed','2026-11-06','{"completed_pages":9,"target_pages":10}'),
 (public.fixture_id(202),public.fixture_id(182),public.fixture_id(192),public.fixture_id(21),'phase_completed','2026-11-06','{"completed_pages":"malformed","target_pages":10}');
set role authenticated;
do $group$
declare b jsonb; g jsonb; c jsonb;
begin
 perform set_config('fixture.actor',public.fixture_id(1)::text,true);
 b:=public.report_v2_atomic_special_candidate(public.fixture_id(11),'2026-11-01','2026-11-30','all','all','plans');
 select x into g from jsonb_array_elements(b->'rows') x where x->>'id'='phase:'||public.fixture_id(191)::text||':'||public.fixture_id(21)::text;
 select x into c from jsonb_array_elements(b->'rows') x where x->>'id'='phase:'||public.fixture_id(192)::text||':'||public.fixture_id(21)::text;
 if b->>'status' is distinct from 'diagnostic' or g is null or c is null
 or g->>'detail' not like '%90.00%سجل إكمال مطابق%'
 or c->>'detail' not like '%60.00%لا يوجد سجل إكمال مطابق%'
 or b::text like '%999%' then raise exception 'group plan evidence mismatch'; end if;
end $group$;
reset role;
select 'PASS new group/category recorded phase states, exact completion event match, malformed payload and foreign state exclusion';
