-- Synthetic catalog: never connect this fixture to a production database.
\set ON_ERROR_STOP on
do $$ begin if current_database()<>'competition_fixture' then raise exception 'Fixture database required'; end if; end $$;
select set_config('halaqati.synthetic_fixture','yes',false);
do $$ begin
 if not exists(select 1 from pg_roles where rolname='anon') then create role anon; end if;
 if not exists(select 1 from pg_roles where rolname='authenticated') then create role authenticated; end if;
end $$;
create schema auth;
create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid $$;
create table public.associations(id uuid primary key,name text,status text,retired_at timestamptz);
create table public.centers(id uuid primary key,association_id uuid,name text,active boolean);
create table public.profiles(id uuid primary key,full_name text,role text,active boolean,frozen boolean,approval_status text,is_platform_owner boolean,association_id uuid);
create table public.halaqas(id uuid primary key,name text,active boolean,archived_at timestamptz,association_id uuid,center_id uuid,supervisor_id uuid);
create table public.students(id uuid primary key,full_name text,user_id uuid,halaqa_id uuid,status text,withdrawn_at timestamptz);
create table public.student_halaqa_memberships(student_id uuid,halaqa_id uuid,status text,ended_at timestamptz);
create table public.halaqa_teachers(teacher_id uuid,halaqa_id uuid);
create table public.halaqa_supervisors(supervisor_id uuid,halaqa_id uuid);
create table public.donor_halaqas(donor_id uuid,halaqa_id uuid,active boolean);
create table public.student_guardians(student_id uuid,guardian_id uuid);
create table public.donor_contests(id uuid primary key,title text,status text);
insert into public.donor_contests values('00000000-0000-0000-0000-000000000099','legacy announcement','approved');
-- Fixture identities: actor 1 platform owner, 2 local admin, 3 supervisor, 4 unrelated teacher, 5/6 guardians, 7 donor.
insert into public.associations values ('10000000-0000-0000-0000-000000000001','A','active',null),('10000000-0000-0000-0000-000000000002','B','active',null);
insert into public.centers values ('20000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000001','Center A',true);
insert into public.profiles values
 ('00000000-0000-0000-0000-000000000001','Owner','admin',true,false,'approved',true,null),
 ('00000000-0000-0000-0000-000000000002','Local admin','admin',true,false,'approved',false,'10000000-0000-0000-0000-000000000001'),
 ('00000000-0000-0000-0000-000000000003','Supervisor','supervisor',true,false,'approved',false,'10000000-0000-0000-0000-000000000001'),
 ('00000000-0000-0000-0000-000000000004','Other teacher','teacher',true,false,'approved',false,'10000000-0000-0000-0000-000000000002'),
 ('00000000-0000-0000-0000-000000000005','Guardian A','guardian',true,false,'approved',false,null),
 ('00000000-0000-0000-0000-000000000006','Guardian B','guardian',true,false,'approved',false,null),
 ('00000000-0000-0000-0000-000000000007','Donor','observer',true,false,'approved',false,null);
insert into public.halaqas values
 ('30000000-0000-0000-0000-000000000001','Circle A1',true,null,'10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000003'),
 ('30000000-0000-0000-0000-000000000002','Circle A2',true,null,'10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000001',null),
 ('30000000-0000-0000-0000-000000000003','Circle B',true,null,'10000000-0000-0000-0000-000000000002',null,null),
 ('30000000-0000-0000-0000-000000000004','Independent',true,null,null,null,null);
insert into public.halaqa_supervisors values('00000000-0000-0000-0000-000000000003','30000000-0000-0000-0000-000000000002');
insert into public.halaqa_teachers values('00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000003');
insert into public.donor_halaqas values('00000000-0000-0000-0000-000000000007','30000000-0000-0000-0000-000000000001',true);
insert into public.students values
 ('40000000-0000-0000-0000-000000000001','Student A1',null,'30000000-0000-0000-0000-000000000001','active',null),
 ('40000000-0000-0000-0000-000000000002','Student A2',null,'30000000-0000-0000-0000-000000000002','active',null),
 ('40000000-0000-0000-0000-000000000003','Student B',null,'30000000-0000-0000-0000-000000000003','active',null),
 ('40000000-0000-0000-0000-000000000004','Withdrawn',null,'30000000-0000-0000-0000-000000000001','withdrawn',now()),
 ('40000000-0000-0000-0000-000000000005','Independent student',null,'30000000-0000-0000-0000-000000000004','active',null);
insert into public.student_halaqa_memberships values ('40000000-0000-0000-0000-000000000001','30000000-0000-0000-0000-000000000002','active',null);
insert into public.student_guardians values ('40000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000005'),('40000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000006');
create function public.fixture_meta() returns jsonb language sql immutable as $$ select '{"name":"Prayer challenge","title":"Fajr challenge","conditions":"Record the prayer as observed.","reward":"Certificate"}'::jsonb $$;
create function public.fixture_rules() returns jsonb language sql stable as $$
 select jsonb_build_object('starts_on',(now() at time zone 'Asia/Gaza')::date+1,'ends_on',(now() at time zone 'Asia/Gaza')::date+40,'timezone','Asia/Gaza','prayers',array['fajr'],'min_rate',90,'min_coverage',75)
$$;
