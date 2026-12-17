-- Disposable PostgreSQL database, synthetic actors and rows only.
create role anon;
create role authenticated;
create schema auth;
create function auth.uid() returns uuid language sql stable
as $$ select nullif(current_setting('fixture.actor', true), '')::uuid $$;
grant usage on schema auth to authenticated, anon;
create table public.profiles(id uuid primary key, role text not null, active bool not null, frozen bool not null, approval_status text not null);
create table public.halaqas(id uuid primary key, active bool not null);
create table public.staff_scope(actor uuid, circle uuid, primary key(actor,circle));
create table public.students(id uuid primary key, full_name text);
create table public.sessions(id uuid primary key, halaqa_id uuid not null, session_date date not null, status text not null);
create table public.attendance_records(id uuid primary key, session_id uuid not null, student_id uuid not null, status text not null);
-- Models the existing scoped RLS functions; it is not a copy of production authorization.
create function public.can_manage_halaqa(hid uuid) returns boolean language sql stable security definer set search_path=''
as $$ select exists(select 1 from public.staff_scope where actor=auth.uid() and circle=hid) $$;
create function public."current_role"() returns text language sql stable security definer set search_path=''
as $$ select role from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved' $$;
alter table public.profiles enable row level security;
alter table public.halaqas enable row level security;
alter table public.students enable row level security;
alter table public.sessions enable row level security;
alter table public.attendance_records enable row level security;
create policy own_profile on public.profiles for select to authenticated using(id=auth.uid());
create policy scope_circle on public.halaqas for select to authenticated using(public.can_manage_halaqa(id));
create policy scope_session on public.sessions for select to authenticated using(public.can_manage_halaqa(halaqa_id));
create policy scope_student on public.students for select to authenticated using(exists(select 1 from public.attendance_records a where a.student_id=students.id));
create policy scope_attendance on public.attendance_records for select to authenticated using(exists(select 1 from public.sessions s where s.id=session_id));
grant select on public.profiles,public.halaqas,public.students,public.sessions,public.attendance_records to authenticated;
insert into public.profiles values
 ('10000000-0000-0000-0000-000000000001','teacher',true,false,'approved'),
 ('10000000-0000-0000-0000-000000000002','teacher',true,false,'approved'),
 ('10000000-0000-0000-0000-000000000003','guardian',true,false,'approved'),
 ('10000000-0000-0000-0000-000000000004','teacher',true,true,'approved');
insert into public.halaqas values ('20000000-0000-0000-0000-000000000001',true),('20000000-0000-0000-0000-000000000002',true);
insert into public.staff_scope values
 ('10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000001'),
 ('10000000-0000-0000-0000-000000000002','20000000-0000-0000-0000-000000000001'),
 ('10000000-0000-0000-0000-000000000003','20000000-0000-0000-0000-000000000001'),
 ('10000000-0000-0000-0000-000000000004','20000000-0000-0000-0000-000000000001');
insert into public.students values ('30000000-0000-0000-0000-000000000001','Synthetic one'),('30000000-0000-0000-0000-000000000002','Synthetic two');
insert into public.sessions values
 ('40000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000001','2026-12-10','closed'),
 ('40000000-0000-0000-0000-000000000002','20000000-0000-0000-0000-000000000002','2026-12-10','closed'),
 ('40000000-0000-0000-0000-000000000003','20000000-0000-0000-0000-000000000001','2026-12-10','cancelled');
insert into public.attendance_records values
 ('50000000-0000-0000-0000-000000000001','40000000-0000-0000-0000-000000000001','30000000-0000-0000-0000-000000000001','present'),
 ('50000000-0000-0000-0000-000000000002','40000000-0000-0000-0000-000000000002','30000000-0000-0000-0000-000000000002','absent'),
 ('50000000-0000-0000-0000-000000000003','40000000-0000-0000-0000-000000000003','30000000-0000-0000-0000-000000000001','absent');
