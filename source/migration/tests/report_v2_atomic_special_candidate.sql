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
create function public.rc_awards_v2_snapshot(p_month date,p_halaqa uuid,p_track text) returns jsonb language sql stable as $$
 select jsonb_build_object('month',p_month,'halaqa_id',p_halaqa,'track',p_track,'run_id',case when p_track='general_hifz' then 1 else 2 end,
 'status','approved','rows',jsonb_build_array(jsonb_build_object('student_id',public.fixture_id(21),'name','Synthetic winner','winner',true,'rank',1,'private','no-contact-leak')))
$$;
create function public.contest_v2_list() returns jsonb language sql stable as $$
 select jsonb_build_array(jsonb_build_object('id',public.fixture_id(91),'name','Synthetic contest','starts_on','2026-11-01','ends_on','2026-11-20','run_status','finalized'))
$$;
create function public.contest_v2_results(p_contest uuid,p_after_student uuid,p_limit integer) returns jsonb language sql stable as $$
 select case when p_after_student is null then jsonb_build_object('rows',jsonb_build_array(
 jsonb_build_object('student_key',public.fixture_id(21),'name_snapshot','Synthetic winner','rank',1,'points',12)), 'result_version',1,'next_after',public.fixture_id(21))
 else jsonb_build_object('rows',jsonb_build_array(jsonb_build_object('student_key',public.fixture_id(22),'name_snapshot','Other circle student','rank',2,'points',3)), 'result_version',1,'next_after',null) end
$$;
\ir ../proposals/report_v2_atomic_special_candidate.sql
set role authenticated;
do $special$
declare b jsonb; h uuid:=public.fixture_id(11); f date:='2026-11-01'; t date:='2026-11-30'; family text;
begin
 perform set_config('fixture.actor',public.fixture_id(1)::text,true);
 b:=public.report_v2_atomic_special_candidate(h,f,t,'all','all','plans');
 if b->>'status' is distinct from 'diagnostic' or jsonb_array_length(b->'rows')<>1 or b::text like '%Foreign plan%' then raise exception 'plan scope wrong'; end if;
 b:=public.report_v2_atomic_special_candidate(h,f,t,'all','all','awards');
 if b->>'status' is distinct from 'diagnostic' or jsonb_array_length(b->'rows')<>1 or b::text like '%no-contact-leak%' then raise exception 'award projection wrong'; end if;
 b:=public.report_v2_atomic_special_candidate(h,f,t,'all','all','competition');
 if b->>'status' is distinct from 'diagnostic' or jsonb_array_length(b->'rows')<>1 or b::text like '%Other circle student%' then raise exception 'competition scope/pagination wrong'; end if;
 foreach family in array array['plans','awards','competition'] loop
  perform set_config('fixture.actor',public.fixture_id(5)::text,true);
  if public.report_v2_atomic_special_candidate(h,f,t,'all','all',family)->>'status' is distinct from 'denied' then raise exception 'guardian staff endpoint accepted'; end if;
  perform set_config('fixture.actor',public.fixture_id(4)::text,true);
  if public.report_v2_atomic_special_candidate(h,f,t,'all','all',family)->>'status' is distinct from 'denied' then raise exception 'foreign staff accepted'; end if;
 end loop;
end $special$;
reset role;
select 'PASS special family scope, plan, award redaction, competition pagination and isolation (synthetic domain RPCs)';
