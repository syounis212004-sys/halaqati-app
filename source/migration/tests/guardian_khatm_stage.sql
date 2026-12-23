-- Empty disposable PostgreSQL only. No app data or real roles.
create schema halaqati_stability_private;
create table students(id uuid primary key,track_code text,status text);
create table sessions(id int primary key,halaqa_id uuid,session_date date,start_time time,created_at timestamp,status text,session_type text);
create table recitation_entries(id int primary key,student_id uuid,session_id int,activity_type text,
 pages_count numeric,evaluation text,start_surah int,start_ayah int,end_surah int,end_ayah int,
 start_page int,end_page int,selection_data jsonb,created_at timestamp default now(),mistakes numeric,prompts int,
 safety_percentage numeric, input_method text,plan_id uuid,phase_id uuid);
create table smart_plans(id uuid primary key,student_id uuid,scope_type text,plan_type text,status text,
 end_date date,frozen_at timestamp,settings jsonb default '{}',halaqa_id uuid);
create table smart_plan_phases(id uuid primary key,plan_id uuid);
create table attendance_records(session_id int,student_id uuid,status text);
create function public.rc_guardian_activity_overview_v13(uuid,uuid,date) returns jsonb language sql as $$
 select jsonb_build_object('student',jsonb_build_object('id',auth.uid(),'halaqa_id',auth.uid(),'halaqa_type','regular'))$$;
insert into students values(auth.uid(),'general_hifz','active');
insert into sessions values(1,auth.uid(),current_date-3,null,now(),'closed','tasmee'),
 (2,auth.uid(),current_date-2,null,now(),'closed','tasmee'),(3,auth.uid(),current_date-1,null,now(),'open','tasmee');
insert into attendance_records values(2,auth.uid(),'excused');
insert into smart_plans values(auth.uid(),auth.uid(),'student','hifz','active',current_date+30,null,'{}',auth.uid()),
 (gen_random_uuid(),auth.uid(),'student','hifz','completed',current_date-1,null,'{}',auth.uid());
