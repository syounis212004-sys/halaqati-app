-- Disposable database only. Minimal schema mirrors relevant live column types, triggers and role constraints.
create role anon nologin;
create role authenticated nologin;
create schema auth;
create function auth.uid() returns uuid language sql stable as $$
  select coalesce(nullif(current_setting('request.jwt.claim.sub',true),''), nullif(current_setting('request.jwt.claims',true),'')::jsonb->>'sub')::uuid
$$;
grant usage on schema auth to authenticated;
create table public.halaqas(id uuid primary key, association_id uuid);
insert into public.halaqas values ('10000000-0000-4000-8000-000000000001',null),('10000000-0000-4000-8000-000000000002',null);
grant select on public.halaqas to authenticated;
create table public.students (
  id uuid primary key, halaqa_id uuid not null, status text not null,
  track_code text, updated_at timestamptz not null default now(), name text not null, withdrawn_at timestamptz, withdrawn_by uuid, association_id uuid
);
create table public.smart_plans (
  id uuid primary key, student_id uuid references public.students(id), halaqa_id uuid not null,
  scope_type text not null default 'student', plan_type text not null, status text not null,
  legacy boolean not null default false, frozen_at timestamptz,
  milestone_mode text default 'none', milestone_requires_approval boolean default false,
  start_date date not null, end_date date not null, updated_at timestamptz not null default now(),
  settings jsonb not null default '{}', target_pages integer not null default 12, created_by uuid
);
create function public.can_manage_halaqa(hid uuid) returns boolean language sql stable as $$
  select (auth.uid()='20000000-0000-4000-8000-000000000001'::uuid AND hid='10000000-0000-4000-8000-000000000001'::uuid)
      OR (auth.uid()='20000000-0000-4000-8000-000000000002'::uuid AND hid='10000000-0000-4000-8000-000000000002'::uuid)
$$;
create function public.assoc_of_halaqa(h uuid) returns uuid language sql stable as $$ select association_id from public.halaqas where id=h $$;
create function public.assoc_of_student(s uuid) returns uuid language sql stable as $$ select association_id from public.students where id=s $$;
create function public.assoc_of_profile(u uuid) returns uuid language sql stable as $$ select case when u='20000000-0000-4000-8000-000000000002'::uuid then '11111111-0000-4000-8000-000000000001'::uuid end $$;
create function public.assoc_ok(a uuid) returns boolean language sql stable as $$ select a is null or a=public.assoc_of_profile(auth.uid()) $$;
create function public.assoc_writable(a uuid) returns boolean language sql stable as $$ select a is null or public.assoc_ok(a) $$;
create function public.rc18_guardian_owns_student(s uuid) returns boolean language sql stable as $$select auth.uid()='20000000-0000-4000-8000-000000000003'::uuid and s='30000000-0000-4000-8000-000000000001'::uuid$$;
create table public.attendance_records(id uuid primary key,student_id uuid references public.students(id),status text);
create table public.recitation_entries(id uuid primary key,student_id uuid references public.students(id),pages_count numeric);
create table public.smart_plan_phases(id uuid primary key,plan_id uuid references public.smart_plans(id),status text,start_date date,end_date date);
create table public.smart_plan_phase_states(id uuid primary key,phase_id uuid references public.smart_plan_phases(id),student_id uuid references public.students(id),pages numeric,settings jsonb);
create table public.smart_plan_monthly_archive(id uuid primary key,student_id uuid references public.students(id),snapshot jsonb);
create table public.student_guardians(id uuid primary key,student_id uuid references public.students(id),guardian_id uuid);
alter table public.students enable row level security;
alter table public.smart_plans enable row level security;
create policy students_scope on public.students for all to authenticated using (public.can_manage_halaqa(halaqa_id)) with check (public.can_manage_halaqa(halaqa_id));
create policy plans_scope on public.smart_plans for all to authenticated using (public.can_manage_halaqa(halaqa_id)) with check (public.can_manage_halaqa(halaqa_id));
grant select,update,insert on public.students,public.smart_plans to authenticated;
create policy students_guardian_read on public.students for select to authenticated using(public.rc18_guardian_owns_student(id));
-- Mirror the production restrictive plan policies, including creator association fallback.
create policy rc66_assoc_isolation_read on public.smart_plans as restrictive for select to authenticated
using(public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))) or public.rc18_guardian_owns_student(student_id));
create policy rc66_assoc_isolation_write_upd on public.smart_plans as restrictive for update to authenticated
using(public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))))
with check(public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))));
create policy rc66_assoc_write_upd on public.smart_plans as restrictive for update to authenticated
using(public.assoc_writable(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))))
with check(public.assoc_writable(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))));

create function public.test_updated_at() returns trigger language plpgsql as $$begin new.updated_at=clock_timestamp();return new;end$$;
create trigger students_set_updated_at before update on public.students for each row execute function public.test_updated_at();
create trigger smart_plans_set_updated_at before update on public.smart_plans for each row execute function public.test_updated_at();
-- Definitions match the live RC23 status behavior; no other mutation of evidence is involved.
create function public.rc23_guard_smart_plan_consistency() returns trigger language plpgsql set search_path=pg_catalog,public as $$
begin
  new.milestone_mode := 'none'; new.milestone_requires_approval := false;
  if new.scope_type='student' and new.student_id is not null and new.status='active'
      and exists(select 1 from public.students s where s.id=new.student_id and s.status<>'active') then new.status:='paused'; end if;
  return new;
end$$;
create trigger rc23_guard_smart_plan_consistency before insert or update on public.smart_plans for each row execute function public.rc23_guard_smart_plan_consistency();
create function public.rc23_pause_plans_for_nonactive_student() returns trigger language plpgsql set search_path=pg_catalog,public as $$
begin
  if old.status='active' and new.status<>'active' then
    update public.smart_plans set status='paused',updated_at=now()
      where scope_type='student' and student_id=new.id and status='active';
  end if;
  return new;
end$$;
create trigger rc23_pause_plans_for_nonactive_student after update of status on public.students for each row execute function public.rc23_pause_plans_for_nonactive_student();
insert into public.students(id,halaqa_id,status,track_code,updated_at,name) values
 ('30000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','active','general_hifz',now(),'Synthetic memory student'),
 ('30000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000001','active','tathbit',now(),'Synthetic fixed student'),
 ('30000000-0000-4000-8000-000000000003','10000000-0000-4000-8000-000000000002','active','general_hifz',now(),'Other circle'),
 ('30000000-0000-4000-8000-000000000004','10000000-0000-4000-8000-000000000001','inactive','general_hifz',now(),'Legacy inactive');
insert into public.smart_plans(id,student_id,halaqa_id,plan_type,status,start_date,end_date,settings) values
 ('40000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','hifz','active',current_date-1,current_date+30,'{"anchor":12}'),
 ('40000000-0000-4000-8000-000000000002','30000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','hifz','paused',current_date-1,current_date+30,'{"manual":true}'),
 ('40000000-0000-4000-8000-000000000003','30000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','hifz','archived',current_date-30,current_date-1,'{}'),
 ('40000000-0000-4000-8000-000000000004','30000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','hifz','completed',current_date-30,current_date-1,'{}'),
 ('40000000-0000-4000-8000-000000000005','30000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000001','tathbit','active',current_date-30,current_date-1,'{"anchor":4}'),
 ('40000000-0000-4000-8000-000000000006','30000000-0000-4000-8000-000000000004','10000000-0000-4000-8000-000000000001','hifz','paused',current_date-1,current_date+30,'{}');
-- A previously affiliated creator is not the owner of an independent plan.
update public.smart_plans set created_by='20000000-0000-4000-8000-000000000002' where id='40000000-0000-4000-8000-000000000001';
insert into public.attendance_records values('50000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','present');
insert into public.recitation_entries values('60000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001',2.75);
insert into public.smart_plan_phases values('70000000-0000-4000-8000-000000000001','40000000-0000-4000-8000-000000000001','active',current_date-1,current_date+30);
insert into public.smart_plan_phase_states values('80000000-0000-4000-8000-000000000001','70000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001',2.75,'{"last_ayah":20}');
insert into public.smart_plan_monthly_archive values('90000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','{"pages":2.75}');
insert into public.student_guardians values('a0000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000003');
create function public.lifecycle_evidence_digest() returns text language sql as $$
  select md5((select jsonb_agg(to_jsonb(x) order by x.id)::text from public.attendance_records x) ||
             (select jsonb_agg(to_jsonb(x) order by x.id)::text from public.recitation_entries x) ||
             (select jsonb_agg(to_jsonb(x) order by x.id)::text from public.smart_plan_phases x) ||
             (select jsonb_agg(to_jsonb(x) order by x.id)::text from public.smart_plan_phase_states x) ||
             (select jsonb_agg(to_jsonb(x) order by x.id)::text from public.smart_plan_monthly_archive x) ||
             (select jsonb_agg(to_jsonb(x) order by x.id)::text from public.student_guardians x) ||
             (select jsonb_agg(to_jsonb(x)-'status'-'updated_at'-'student_status_paused_at' order by x.id)::text from public.smart_plans x))
$$;
