-- Disposable PostgreSQL 17 fixture. No production data.
\set ON_ERROR_STOP on
create schema halaqati_awards_private;
create table public.smart_plans(id uuid primary key,student_id uuid,halaqa_id uuid,scope_type text,plan_type text,legacy boolean,period_month date,start_date date,end_date date,status text);
create table public.smart_plan_month_archives(student_id uuid,source_plan_id uuid,halaqa_id uuid,period_month date,plan_type text,target_pages numeric,done_pages numeric,sard_target_pages numeric,sard_done_pages numeric,snapshot jsonb,unique(student_id,source_plan_id,period_month));
\ir ../proposals/v29130_month_invariants.sql
insert into public.smart_plans values('00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000003','student','hifz',false,'2026-11-01','2026-11-01','2026-11-30','active');
do $$
begin
 begin
  update public.smart_plans set start_date='2026-12-01',end_date='2026-12-31';
  raise exception 'expected month invariant rejection';
 exception when check_violation then null;
 end;
 begin
  update public.smart_plans set period_month='2026-12-01',start_date='2026-12-01',end_date='2026-12-31';
  raise exception 'expected cross-month identity rejection';
 exception when check_violation then null;
 end;
 if (select period_month from public.smart_plans) <> date '2026-11-01' then raise exception 'rollback failed'; end if;
end $$;
insert into public.smart_plan_month_archives values('00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000003','2026-11-01','hifz',50,60,25,20,'{"verification":"v29130_verified"}');
update public.smart_plan_month_archives set done_pages=100;
do $$ begin
 if (select done_pages from public.smart_plan_month_archives)<>60 then raise exception 'verified archive overwritten'; end if;
 if halaqati_awards_private.v29130_archive_percent('00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000003','2026-11-01','hifz')<>120 then raise exception 'true achievement capped'; end if;
 if halaqati_awards_private.v29130_archive_percent('00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000003','2026-11-01','sard')<>80 then raise exception 'sard mismatch'; end if;
 if halaqati_awards_private.v29130_archive_percent('00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000003','2026-12-01','hifz') is not null then raise exception 'missing archive is not unknown'; end if;
end $$;
update public.smart_plans set status='completed';
insert into public.smart_plans values('00000000-0000-0000-0000-000000000004','00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000003','student','hifz',false,'2026-12-01','2026-12-01','2026-12-31','active');
do $$ begin
 if (select count(*) from public.smart_plans)<>2 then raise exception 'independent month identity missing'; end if;
end $$;
do $$ begin
 begin
  insert into public.smart_plans values('00000000-0000-0000-0000-000000000005','00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000003','student','hifz',false,'2026-12-01','2026-12-01','2026-12-31','active');
  raise exception 'duplicate monthly identity accepted';
 exception when unique_violation then null;
 end;
end $$;
select 'v29130 month invariants fixture passed' as result;
