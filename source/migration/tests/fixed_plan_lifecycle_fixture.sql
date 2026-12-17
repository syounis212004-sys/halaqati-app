create role anon;
create role authenticated;
create role service_role;
create schema auth;
create function auth.uid() returns uuid language sql stable as $$select 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'::uuid$$;
create function public.is_admin() returns boolean language sql as $$select true$$;
create function public.rc182_can_manage_halaqa(h uuid) returns boolean language sql as $$select h='aaaaaaaa-0000-0000-0000-000000000001'::uuid$$;
create table halaqas(id uuid primary key, halaqa_type text);
create table students(id uuid primary key,halaqa_id uuid,category_id uuid,track_code text,status text default 'active',withdrawn_at timestamptz,full_name text default 'Student');
create table halaqa_teachers(teacher_id uuid);
create table halaqa_supervisors(supervisor_id uuid);
create table smart_plans(
 id uuid primary key default gen_random_uuid(), scope_type text not null default 'student', halaqa_id uuid, student_id uuid, category_id uuid,parent_plan_id uuid,
 plan_type text default 'tathbit',review_tier text,title text default 'Test',goal_unit text,target_units numeric,target_pages numeric,
 start_date date,end_date date,schedule_weekdays smallint[] default array[0,1,2,3,4]::smallint[],catch_up_weekday int,max_daily_multiplier numeric,
 auto_extend boolean,quality_gate_enabled boolean,minimum_evaluation text,range_start_page numeric,range_end_page numeric,range_start_surah smallint,
 range_start_ayah smallint,range_end_surah smallint,range_end_ayah smallint,selected_surahs smallint[],selected_juz smallint[],selected_rubs smallint[],
 near_revision_pages numeric,far_revision_pages numeric,milestone_mode text,milestone_requires_approval boolean,delay_alert_days int,
 home_prep_push boolean,status text default 'active',note text,settings jsonb default '{}',created_by uuid,period_month date,legacy boolean default false,
 frozen_at timestamptz,frozen_summary jsonb,updated_at timestamptz default clock_timestamp(),created_at timestamptz default clock_timestamp(),revision bigint default 0);
create table smart_plan_phases(id uuid primary key default gen_random_uuid(),plan_id uuid,phase_order int,phase_type text,title text,start_date date,end_date date,schedule_weekdays smallint[],
 goal_mode text,goal_unit text,target_units numeric,target_pages numeric,distribution_mode text,start_mode text,allow_surplus boolean,status text default 'active',settings jsonb,
 created_by uuid,created_at timestamptz default clock_timestamp(),completed_at timestamptz,updated_at timestamptz,revision bigint default 0);
create table smart_plan_phase_states(phase_id uuid,student_id uuid,status text,target_pages_override numeric,carry_shortfall_pages numeric,settings jsonb,updated_by uuid,
 updated_at timestamptz,frozen_target_pages numeric,frozen_completed_pages numeric,completion_percent numeric,completed_at timestamptz,primary key(phase_id,student_id));
create table sessions(id uuid primary key default gen_random_uuid(),halaqa_id uuid,session_date date,status text,session_type text default 'tasmee',activity_data jsonb default '{}');
create table recitation_entries(id uuid primary key default gen_random_uuid(),plan_id uuid,student_id uuid,session_id uuid,phase_id uuid,activity_type text,evaluation text,created_at timestamptz,end_surah smallint,end_ayah smallint,pages_count numeric);
create table attendance_records(session_id uuid,student_id uuid,status text);
create table smart_plan_health_daily(plan_id uuid,student_id uuid,day date,scheduled boolean,health text,ratio numeric,expected_pages numeric,completed_pages numeric,behind_pages numeric,notification_sent_at timestamptz,updated_at timestamptz,primary key(plan_id,student_id,day));
create function rc18_archive_finished_plans(date) returns jsonb language sql as $$select '{}'::jsonb$$;
create function rc182_rebind_recitation(uuid) returns jsonb language sql as $$select '{}'::jsonb$$;
create function public.rc171_next_quran_location(smallint,smallint,text) returns jsonb language sql as $$select null::jsonb$$;
create schema halaqati_awards_private;
create function halaqati_awards_private.covered_lines(uuid,uuid,uuid,uuid,text,date,date) returns numeric language sql as $$select 0::numeric$$;
create function public.rc152_roll_tathbit_months() returns jsonb language plpgsql as $$begin return public.rc152_roll_tathbit_months_core(); end$$;
alter table students add column enrollment_date date;
alter table recitation_entries add column safety_percentage numeric,add column start_surah smallint,add column start_ayah smallint;
create table smart_plan_month_archives(
 id uuid primary key default gen_random_uuid(),student_id uuid,halaqa_id uuid,source_plan_id uuid,period_month date,plan_type text,plan_title text,
 target_pages numeric,done_pages numeric,sard_target_pages numeric,sard_done_pages numeric,attendance_present int,attendance_absent int,
 quality_percent numeric,start_anchor jsonb,end_anchor jsonb,snapshot jsonb,created_by uuid,archived_at timestamptz,unique(student_id,source_plan_id,period_month)
);
