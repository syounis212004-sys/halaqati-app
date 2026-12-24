-- DISPOSABLE DATABASE ONLY, no production data. Exact catalog columns/defaults and eligible local constraints for all touched public tables.
-- Auth, audit and private contest dependency tables are minimal schema substitutes with no rows; no auth triggers/realtime/etc.
CREATE SCHEMA IF NOT EXISTS auth;
CREATE SCHEMA IF NOT EXISTS halaqati_scope_private;
CREATE SCHEMA IF NOT EXISTS competition_v2_private;
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='authenticated') THEN CREATE ROLE authenticated NOLOGIN; END IF; IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='anon') THEN CREATE ROLE anon NOLOGIN; END IF; IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='service_role') THEN CREATE ROLE service_role NOLOGIN; END IF; END $$;
GRANT USAGE ON SCHEMA public,auth,halaqati_scope_private TO authenticated;
CREATE TABLE auth.users(id uuid PRIMARY KEY);
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$ SELECT NULLIF(current_setting('request.jwt.claim.sub',true),'')::uuid $$;
CREATE FUNCTION auth.role() RETURNS text LANGUAGE sql STABLE AS $$ SELECT COALESCE(NULLIF(current_setting('request.jwt.claim.role',true),''),current_user) $$;
GRANT EXECUTE ON FUNCTION auth.uid(),auth.role() TO authenticated,anon,service_role;
CREATE TYPE public."activity_type" AS ENUM ('new_hifz','review_near','review_far','sard','tilawah','test','tathbit');
CREATE TYPE public."announcement_audience" AS ENUM ('all','teachers','guardians','students');
CREATE TYPE public."app_role" AS ENUM ('admin','supervisor','teacher','guardian','student','observer');
CREATE TYPE public."attendance_status" AS ENUM ('present','absent','excused','late');
CREATE TYPE public."behavior_level" AS ENUM ('excellent','good','normal','needs_attention','warning');
CREATE TYPE public."session_type" AS ENUM ('tasmee','sard','review','test','tajweed','lesson','other','tilawah');
CREATE TABLE public."announcements"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
halaqa_id uuid,
title text NOT NULL,
body text NOT NULL,
audience announcement_audience NOT NULL DEFAULT 'all'::announcement_audience,
priority text NOT NULL DEFAULT 'normal'::text,
publish_at timestamp with time zone NOT NULL DEFAULT now(),
expires_at timestamp with time zone,
pinned boolean NOT NULL DEFAULT false,
created_by uuid,
created_at timestamp with time zone NOT NULL DEFAULT now(),
category text NOT NULL DEFAULT 'general'::text
);
CREATE TABLE public."associations"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
name text NOT NULL,
status text NOT NULL DEFAULT 'active'::text,
subscription_status text NOT NULL DEFAULT 'active'::text,
subscription_expires_at date,
grace_days integer NOT NULL DEFAULT 30,
notes text,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now(),
logo_path text,
retired_at timestamp with time zone
);
CREATE TABLE public."attendance_records"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
session_id uuid NOT NULL,
student_id uuid NOT NULL,
status attendance_status NOT NULL DEFAULT 'present'::attendance_status,
excuse_reason text,
arrival_minutes_late integer NOT NULL DEFAULT 0,
recorded_by uuid,
recorded_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."centers"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
association_id uuid,
name text NOT NULL,
kind text NOT NULL DEFAULT 'center'::text,
manager_id uuid,
active boolean NOT NULL DEFAULT true,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now(),
logo_path text
);
CREATE TABLE public."certificate_revisions"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
certificate_id uuid NOT NULL,
revision_no integer NOT NULL,
render_snapshot jsonb NOT NULL,
content_hash text NOT NULL,
note text,
created_by uuid DEFAULT auth.uid(),
created_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."certificates"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
certificate_number text,
student_id uuid NOT NULL,
halaqa_id uuid,
certificate_type text NOT NULL,
title text NOT NULL DEFAULT ''::text,
issue_date date,
status text NOT NULL DEFAULT 'draft'::text,
source_plan_id uuid,
source_phase_id uuid,
template_id uuid,
parent_certificate_id uuid,
start_surah smallint,
start_ayah integer,
end_surah smallint,
end_ayah integer,
start_page numeric(8,2),
end_page numeric(8,2),
pages_count numeric(10,2),
juz_count numeric(8,2),
snapshot jsonb NOT NULL DEFAULT '{}'::jsonb,
created_by uuid DEFAULT auth.uid(),
issued_by uuid,
created_at timestamp with time zone NOT NULL DEFAULT now(),
issued_at timestamp with time zone,
updated_at timestamp with time zone NOT NULL DEFAULT now(),
series_key text,
series_code_at_issue text,
current_revision_id uuid,
revision_count integer NOT NULL DEFAULT 0,
legacy_number boolean NOT NULL DEFAULT false,
legacy_partial boolean NOT NULL DEFAULT false,
void_reason text
);
CREATE TABLE public."exam_examiners"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
user_id uuid NOT NULL,
halaqa_id uuid,
active boolean NOT NULL DEFAULT true,
created_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."guardian_link_requests"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
guardian_id uuid NOT NULL,
student_id uuid NOT NULL,
status text NOT NULL DEFAULT 'pending'::text,
teacher_id uuid,
teacher_at timestamp with time zone,
admin_id uuid,
admin_at timestamp with time zone,
reason text,
created_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."halaqa_supervisors"(
halaqa_id uuid NOT NULL,
supervisor_id uuid NOT NULL,
created_at timestamp with time zone NOT NULL DEFAULT now(),
created_by uuid
);
CREATE TABLE public."halaqa_teachers"(
halaqa_id uuid NOT NULL,
teacher_id uuid NOT NULL,
is_primary boolean NOT NULL DEFAULT false,
joined_at date NOT NULL DEFAULT CURRENT_DATE
);
CREATE TABLE public."halaqas"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
name text NOT NULL,
description text,
supervisor_id uuid,
location text,
schedule_text text,
active boolean NOT NULL DEFAULT true,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now(),
archived_at timestamp with time zone,
halaqa_type text NOT NULL DEFAULT 'regular'::text,
starts_on date,
ends_on date,
allow_secondary_members boolean NOT NULL DEFAULT true,
program_kind text NOT NULL DEFAULT 'continuous'::text,
program_specialization text NOT NULL DEFAULT 'general'::text,
program_level text NOT NULL DEFAULT 'open'::text,
assessment_type text NOT NULL DEFAULT 'attendance'::text,
affects_primary_plan boolean NOT NULL DEFAULT false,
program_specialty text NOT NULL DEFAULT 'general_hifz'::text,
program_specialty_other text,
evaluation_mode text NOT NULL DEFAULT 'units'::text,
association_id uuid,
center_id uuid,
logo_path text,
program_stage text,
session_weekdays smallint[],
auto_session_enabled boolean
);
CREATE TABLE public."monthly_awards"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
month date NOT NULL,
scope text NOT NULL,
halaqa_id uuid,
category_id uuid,
student_id uuid NOT NULL,
track text NOT NULL,
rank integer,
eligible boolean NOT NULL DEFAULT false,
total_score numeric,
hifz_pct numeric,
sard_pct numeric,
tathbit_pct numeric,
attendance_pct numeric,
behavior_score numeric,
quality_score numeric,
pages numeric,
unexcused_absences integer,
reason text,
created_at timestamp with time zone NOT NULL DEFAULT now(),
run_at timestamp with time zone
);
CREATE TABLE public."monthly_comments"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
student_id uuid NOT NULL,
month_start date NOT NULL,
teacher_comment text,
supervisor_comment text,
overall_rating text,
created_by uuid,
updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."notifications"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
recipient_id uuid NOT NULL,
sender_id uuid,
halaqa_id uuid,
student_id uuid,
session_id uuid,
kind text NOT NULL DEFAULT 'system'::text,
title text NOT NULL,
body text NOT NULL,
source_key text NOT NULL,
deep_link text,
data jsonb NOT NULL DEFAULT '{}'::jsonb,
read_at timestamp with time zone,
push_status text NOT NULL DEFAULT 'pending'::text,
push_error text,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."profiles"(
id uuid NOT NULL,
full_name text NOT NULL DEFAULT 'مستخدم جديد'::text,
email text,
phone text,
role app_role NOT NULL DEFAULT 'guardian'::app_role,
active boolean NOT NULL DEFAULT true,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now(),
preferences jsonb NOT NULL DEFAULT '{}'::jsonb,
requested_role app_role,
approval_status text NOT NULL DEFAULT 'pending'::text,
approved_at timestamp with time zone,
approved_by uuid,
rejection_reason text,
onboarded boolean NOT NULL DEFAULT false,
frozen boolean NOT NULL DEFAULT false,
frozen_reason text,
avatar_path text,
is_platform_owner boolean NOT NULL DEFAULT false,
association_id uuid
);
CREATE TABLE public."recitation_entries"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
session_id uuid NOT NULL,
student_id uuid NOT NULL,
activity_type activity_type NOT NULL,
start_surah smallint,
start_ayah integer,
end_surah smallint,
end_ayah integer,
start_page numeric(6,2),
end_page numeric(6,2),
pages_count numeric(7,2) NOT NULL DEFAULT 0,
ayahs_count integer NOT NULL DEFAULT 0,
surahs_count integer NOT NULL DEFAULT 0,
mistakes integer NOT NULL DEFAULT 0,
prompts integer NOT NULL DEFAULT 0,
score numeric(5,2),
rating text,
teacher_note text,
created_by uuid,
created_at timestamp with time zone NOT NULL DEFAULT now(),
input_method text NOT NULL DEFAULT 'pages'::text,
penalty_units numeric(8,2) NOT NULL DEFAULT 0,
evaluation text,
points numeric(10,2) NOT NULL DEFAULT 0,
selected_surahs smallint[],
selection_data jsonb NOT NULL DEFAULT '{}'::jsonb,
penalty_per_page numeric(8,3),
scoring_version text NOT NULL DEFAULT 'v4'::text,
safety_percentage numeric(5,1),
phase_id uuid,
plan_id uuid
);
CREATE TABLE public."sessions"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
halaqa_id uuid NOT NULL,
session_date date NOT NULL DEFAULT CURRENT_DATE,
session_type session_type NOT NULL DEFAULT 'tasmee'::session_type,
title text,
start_time time without time zone,
end_time time without time zone,
status text NOT NULL DEFAULT 'open'::text,
notes text,
created_by uuid,
created_at timestamp with time zone NOT NULL DEFAULT now(),
activity_data jsonb NOT NULL DEFAULT '{}'::jsonb
);
CREATE TABLE public."smart_plan_events"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
client_event_id uuid NOT NULL,
plan_id uuid NOT NULL,
student_id uuid NOT NULL,
event_type text NOT NULL,
event_date date NOT NULL DEFAULT CURRENT_DATE,
payload jsonb NOT NULL DEFAULT '{}'::jsonb,
created_by uuid NOT NULL DEFAULT auth.uid(),
created_at timestamp with time zone NOT NULL DEFAULT now(),
phase_id uuid
);
CREATE TABLE public."smart_plan_health_daily"(
plan_id uuid NOT NULL,
student_id uuid NOT NULL,
day date NOT NULL,
scheduled boolean NOT NULL DEFAULT false,
health text NOT NULL,
ratio numeric NOT NULL DEFAULT 1,
expected_pages numeric NOT NULL DEFAULT 0,
completed_pages numeric NOT NULL DEFAULT 0,
behind_pages numeric NOT NULL DEFAULT 0,
notification_sent_at timestamp with time zone,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."smart_plan_month_archives"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
student_id uuid NOT NULL,
halaqa_id uuid NOT NULL,
source_plan_id uuid,
period_month date NOT NULL,
plan_type text NOT NULL,
plan_title text NOT NULL,
target_pages numeric(10,2) NOT NULL DEFAULT 0,
done_pages numeric(10,2) NOT NULL DEFAULT 0,
sard_target_pages numeric(10,2) NOT NULL DEFAULT 0,
sard_done_pages numeric(10,2) NOT NULL DEFAULT 0,
attendance_present integer NOT NULL DEFAULT 0,
attendance_absent integer NOT NULL DEFAULT 0,
quality_percent numeric(7,2),
start_anchor jsonb,
end_anchor jsonb,
snapshot jsonb NOT NULL DEFAULT '{}'::jsonb,
archived_at timestamp with time zone NOT NULL DEFAULT now(),
created_by uuid DEFAULT auth.uid()
);
CREATE TABLE public."smart_plan_phase_states"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
phase_id uuid NOT NULL,
student_id uuid NOT NULL,
status text NOT NULL DEFAULT 'not_started'::text,
target_pages_override numeric(10,2),
start_date_override date,
end_date_override date,
frozen_completed_pages numeric(10,2),
frozen_target_pages numeric(10,2),
completion_percent numeric(7,2),
carry_shortfall_pages numeric(10,2) NOT NULL DEFAULT 0,
completed_at timestamp with time zone,
settings jsonb NOT NULL DEFAULT '{}'::jsonb,
updated_by uuid DEFAULT auth.uid(),
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."smart_plan_phases"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
plan_id uuid NOT NULL,
phase_order smallint NOT NULL,
phase_type text NOT NULL,
title text NOT NULL,
start_date date NOT NULL,
end_date date NOT NULL,
schedule_weekdays smallint[] NOT NULL DEFAULT ARRAY[(0)::smallint, (1)::smallint, (2)::smallint, (3)::smallint, (4)::smallint],
goal_mode text NOT NULL DEFAULT 'pages'::text,
goal_unit text NOT NULL DEFAULT 'pages'::text,
target_units numeric(10,2),
target_pages numeric(10,2),
distribution_mode text NOT NULL DEFAULT 'flexible'::text,
start_mode text NOT NULL DEFAULT 'plan_start'::text,
range_start_page smallint,
range_end_page smallint,
range_start_surah smallint,
range_start_ayah smallint,
range_end_surah smallint,
range_end_ayah smallint,
allow_surplus boolean NOT NULL DEFAULT true,
status text NOT NULL DEFAULT 'active'::text,
completed_at timestamp with time zone,
settings jsonb NOT NULL DEFAULT '{}'::jsonb,
revision integer NOT NULL DEFAULT 1,
created_by uuid NOT NULL DEFAULT auth.uid(),
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."smart_plans"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
scope_type text NOT NULL DEFAULT 'student'::text,
halaqa_id uuid NOT NULL,
student_id uuid,
parent_plan_id uuid,
plan_type text NOT NULL DEFAULT 'hifz'::text,
review_tier text NOT NULL DEFAULT 'none'::text,
title text NOT NULL,
goal_unit text NOT NULL DEFAULT 'pages'::text,
target_units numeric(10,2) NOT NULL,
target_pages numeric(10,2) NOT NULL,
start_date date NOT NULL,
end_date date NOT NULL,
schedule_weekdays smallint[] NOT NULL DEFAULT ARRAY[(0)::smallint, (1)::smallint, (2)::smallint, (3)::smallint, (4)::smallint],
catch_up_weekday smallint,
max_daily_multiplier numeric(4,2) NOT NULL DEFAULT 1.50,
auto_extend boolean NOT NULL DEFAULT true,
quality_gate_enabled boolean NOT NULL DEFAULT true,
minimum_evaluation text NOT NULL DEFAULT 'very_good'::text,
range_start_page smallint,
range_end_page smallint,
range_start_surah smallint,
range_start_ayah smallint,
range_end_surah smallint,
range_end_ayah smallint,
selected_surahs smallint[] NOT NULL DEFAULT '{}'::smallint[],
selected_juz smallint[] NOT NULL DEFAULT '{}'::smallint[],
selected_rubs smallint[] NOT NULL DEFAULT '{}'::smallint[],
near_revision_pages numeric(6,2) NOT NULL DEFAULT 7,
far_revision_pages numeric(6,2) NOT NULL DEFAULT 20,
milestone_mode text NOT NULL DEFAULT 'juz'::text,
milestone_requires_approval boolean NOT NULL DEFAULT true,
delay_alert_days smallint NOT NULL DEFAULT 3,
home_prep_push boolean NOT NULL DEFAULT true,
status text NOT NULL DEFAULT 'active'::text,
note text,
settings jsonb NOT NULL DEFAULT '{}'::jsonb,
revision integer NOT NULL DEFAULT 1,
created_by uuid NOT NULL DEFAULT auth.uid(),
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now(),
category_id uuid,
period_month date,
frozen_at timestamp with time zone,
frozen_summary jsonb,
legacy boolean NOT NULL DEFAULT false
);
CREATE TABLE public."student_badge_awards"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
student_id uuid NOT NULL,
badge_code text NOT NULL,
period_month date NOT NULL,
evidence jsonb NOT NULL DEFAULT '{}'::jsonb,
awarded_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."student_categories"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
halaqa_id uuid NOT NULL,
name text NOT NULL,
min_age integer,
max_age integer,
description text,
active boolean NOT NULL DEFAULT true,
created_by uuid,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."student_daily_notes"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
session_id uuid NOT NULL,
student_id uuid NOT NULL,
behavior behavior_level NOT NULL DEFAULT 'normal'::behavior_level,
behavior_score smallint,
teacher_comment text,
private_comment text,
homework text,
parent_visible boolean NOT NULL DEFAULT true,
created_by uuid,
created_at timestamp with time zone NOT NULL DEFAULT now(),
activity_score numeric(8,2),
activity_max_score numeric(8,2),
participation text
);
CREATE TABLE public."student_exams"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
student_id uuid NOT NULL,
halaqa_id uuid,
examiner_id uuid,
exam_date date NOT NULL DEFAULT CURRENT_DATE,
kind text NOT NULL,
from_juz integer,
to_juz integer,
label text NOT NULL,
mode text NOT NULL DEFAULT 'hifz'::text,
scoring text NOT NULL DEFAULT 'deduction'::text,
mistakes integer NOT NULL DEFAULT 0,
hesitations integer NOT NULL DEFAULT 0,
prompts integer NOT NULL DEFAULT 0,
questions jsonb,
score numeric NOT NULL,
pass_mark numeric NOT NULL DEFAULT 80,
passed boolean NOT NULL,
attempt integer NOT NULL DEFAULT 1,
notes text,
certificate_id uuid,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."student_goals"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
student_id uuid NOT NULL,
period_start date NOT NULL,
period_end date NOT NULL,
target_hifz_pages numeric(7,2) NOT NULL DEFAULT 0,
target_review_pages numeric(7,2) NOT NULL DEFAULT 0,
target_sard_pages numeric(7,2) NOT NULL DEFAULT 0,
note text,
created_by uuid,
created_at timestamp with time zone NOT NULL DEFAULT now(),
target_daily_hifz_pages numeric(7,2) NOT NULL DEFAULT 0,
target_daily_review_pages numeric(7,2) NOT NULL DEFAULT 0,
target_daily_sard_pages numeric(7,2) NOT NULL DEFAULT 0,
expected_session_days integer NOT NULL DEFAULT 20
);
CREATE TABLE public."student_guardians"(
student_id uuid NOT NULL,
guardian_id uuid NOT NULL,
relation text DEFAULT 'ولي أمر'::text,
is_primary boolean NOT NULL DEFAULT false,
created_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."student_halaqa_memberships"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
student_id uuid NOT NULL,
halaqa_id uuid NOT NULL,
membership_type text NOT NULL DEFAULT 'participant'::text,
status text NOT NULL DEFAULT 'active'::text,
joined_at date NOT NULL DEFAULT CURRENT_DATE,
ended_at date,
notes text,
added_by uuid DEFAULT auth.uid(),
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."student_points"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
student_id uuid NOT NULL,
points integer NOT NULL,
reason text NOT NULL,
awarded_at date NOT NULL DEFAULT CURRENT_DATE,
created_by uuid,
created_at timestamp with time zone NOT NULL DEFAULT now()
);
CREATE TABLE public."students"(
id uuid NOT NULL DEFAULT gen_random_uuid(),
full_name text NOT NULL,
user_id uuid,
halaqa_id uuid NOT NULL,
primary_teacher_id uuid,
date_of_birth date,
phone text,
guardian_phone text,
enrollment_date date NOT NULL DEFAULT CURRENT_DATE,
status text NOT NULL DEFAULT 'active'::text,
photo_path text,
notes text,
target_pages_weekly numeric(6,2) NOT NULL DEFAULT 7,
target_review_pages_weekly numeric(6,2) NOT NULL DEFAULT 20,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now(),
guardian_email text,
gender text,
national_id text,
program_name text,
school_grade text,
address text,
category_id uuid,
track_code text,
withdrawn_at timestamp with time zone,
withdrawn_by uuid,
donor_contact_allowed boolean NOT NULL DEFAULT false,
association_id uuid
);
CREATE TABLE competition_v2_private.certificate_links("contest_id" uuid,"result_version" integer,"student_key" uuid,"kind" text,"certificate_id" uuid,"halaqa_key" uuid);
CREATE TABLE competition_v2_private.config("singleton" boolean,"enabled" boolean);
CREATE TABLE competition_v2_private.contests("id" uuid,"creator_key" uuid,"creator_id" uuid,"creator_role" text,"name" text,"title" text,"conditions" text,"reward" text,"approval_status" text,"run_status" text,"decided_by" uuid,"decided_at" timestamp with time zone,"reject_reason" text,"created_at" timestamp with time zone,"review_version" integer,"result_version" integer,"review_dirty" boolean);
CREATE TABLE competition_v2_private.participants("contest_id" uuid,"student_key" uuid,"student_id" uuid,"name_snapshot" text,"joined_on" date,"left_on" date);
CREATE TABLE competition_v2_private.result_versions("contest_id" uuid,"version" integer,"review_version" integer,"finalized_at" timestamp with time zone,"finalized_by" uuid,"superseded_at" timestamp with time zone);
CREATE TABLE competition_v2_private.rules("contest_id" uuid,"version" integer,"starts_on" date,"ends_on" date,"timezone" text,"prayers" text[],"approved_mosques" text[],"excuse_policy" text,"min_rate" integer,"min_coverage" integer,"winners_count" integer,"tie_policy" text,"initial_grace_days" integer,"edit_grace_days" integer,"review_hours" integer,"frozen_at" timestamp with time zone,"late_join_until" date,"show_rank_to_guardian" boolean,"achievement_certificates" boolean);
CREATE TABLE competition_v2_private.scopes("contest_id" uuid,"halaqa_key" uuid,"halaqa_id" uuid,"name_snapshot" text);
CREATE TABLE public.achievement_badge_definitions("code" text PRIMARY KEY,"title" text,"description" text,"category" text,"icon_key" text,"active" boolean,"created_at" timestamp with time zone);
CREATE TABLE public.certificate_templates("id" uuid PRIMARY KEY,"halaqa_id" uuid,"name" text,"certificate_type" text,"config" jsonb,"active" boolean,"created_by" uuid,"created_at" timestamp with time zone,"updated_at" timestamp with time zone);
CREATE TABLE public.donor_halaqas("donor_id" uuid,"halaqa_id" uuid,"active" boolean,"updated_at" timestamp with time zone);
CREATE TABLE public.management_audit_log("id" bigint,"actor_id" uuid,"entity_table" text,"entity_id" text,"action" text,"before_data" jsonb,"after_data" jsonb,"created_at" timestamp with time zone);
SET check_function_bodies=off;
CREATE OR REPLACE FUNCTION public."current_role"()
 RETURNS app_role
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  select role from public.profiles
  where id=auth.uid() and active=true and approval_status='approved'
    and coalesce(frozen,false)=false
$function$;
CREATE OR REPLACE FUNCTION public.assoc_of_halaqa(h uuid)
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select association_id from public.halaqas where id = h $function$;
CREATE OR REPLACE FUNCTION public.assoc_of_plan(p uuid)
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select coalesce(public.assoc_of_halaqa(halaqa_id), public.assoc_of_student(student_id)) from public.smart_plans where id = p $function$;
CREATE OR REPLACE FUNCTION public.assoc_of_profile(p uuid)
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select association_id from public.profiles where id = p $function$;
CREATE OR REPLACE FUNCTION public.assoc_of_session(s uuid)
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select public.assoc_of_halaqa(halaqa_id) from public.sessions where id = s $function$;
CREATE OR REPLACE FUNCTION public.assoc_of_student(s uuid)
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select association_id from public.students where id = s $function$;
CREATE OR REPLACE FUNCTION public.assoc_ok(a uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select a is null or a = public.my_association() or public.is_platform_owner() $function$;
CREATE OR REPLACE FUNCTION public.assoc_writable(a uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select a is null or public.is_platform_owner() or coalesce((select s.status = 'active' and (s.subscription_expires_at is null or current_date <= s.subscription_expires_at + s.grace_days) from public.associations s where s.id = a), true) $function$;
CREATE OR REPLACE FUNCTION public.can_access_halaqa(hid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select public.can_manage_halaqa(hid) or exists(
  select 1 from public.profiles p
  join public.students st on (st.halaqa_id=hid or exists(
    select 1 from public.student_halaqa_memberships m
    where m.student_id=st.id and m.halaqa_id=hid and m.status='active'))
  where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
    and ((p.role::text='student' and st.user_id=p.id) or
      (p.role::text='guardian' and exists(select 1 from public.student_guardians g
        where g.student_id=st.id and g.guardian_id=p.id)))
)
$function$;
CREATE OR REPLACE FUNCTION public.can_access_student(sid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select exists(
  select 1 from public.students s where s.id=sid and (
    public.rc86_admin_scope_halaqa(s.halaqa_id)
    or public.is_halaqa_supervisor(s.halaqa_id)
    or public.is_halaqa_teacher(s.halaqa_id)
    or public.rc21_secondary_student_access(s.id)
    or s.user_id=auth.uid()
    or exists(select 1 from public.student_guardians sg where sg.student_id=s.id and sg.guardian_id=auth.uid())
  )
)
$function$;
CREATE OR REPLACE FUNCTION public.can_administer_student(sid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select exists(
  select 1 from public.students s
  where s.id=sid and public.can_manage_halaqa(s.halaqa_id)
)
$function$;
CREATE OR REPLACE FUNCTION public.can_manage_halaqa(hid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select public.rc86_admin_scope_halaqa(hid) or exists(
  select 1 from public.profiles p join public.halaqas h on h.id=hid
  where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
    and (h.association_id is null or h.association_id=p.association_id)
    and ((p.role::text='teacher' and public.is_halaqa_teacher(h.id))
      or (p.role::text='supervisor' and public.is_halaqa_supervisor(h.id)))
)
$function$;
CREATE OR REPLACE FUNCTION public.can_view_profile(pid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
WITH candidates AS MATERIALIZED (
  SELECT s.id FROM public.students s WHERE s.user_id=pid
  UNION
  SELECT s.id FROM public.students s WHERE s.primary_teacher_id=pid
  UNION
  SELECT s.id FROM public.student_guardians sg JOIN public.students s ON s.id=sg.student_id WHERE sg.guardian_id=pid
  UNION
  SELECT s.id FROM public.halaqa_teachers ht JOIN public.students s ON s.halaqa_id=ht.halaqa_id WHERE ht.teacher_id=pid
  UNION
  SELECT s.id FROM public.halaqa_supervisors hs JOIN public.students s ON s.halaqa_id=hs.halaqa_id
   WHERE hs.supervisor_id=pid AND coalesce((SELECT public."current_role"())::text,'')<>'supervisor'
  UNION
  SELECT s.id FROM public.halaqas h JOIN public.students s ON s.halaqa_id=h.id
   WHERE h.supervisor_id=pid AND coalesce((SELECT public."current_role"())::text,'')<>'supervisor'
)
SELECT coalesce(pid=auth.uid(),false) OR ((SELECT public."current_role"()) IS NOT NULL AND
       (public.is_admin() OR EXISTS (SELECT 1 FROM candidates c WHERE public.can_access_student(c.id))))
$function$;
CREATE OR REPLACE FUNCTION competition_v2_private.assoc_of_certificate_policy(c uuid)
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 select coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id)) from public.certificates where id=c
$function$;
CREATE OR REPLACE FUNCTION competition_v2_private.certificate_read_allowed(p_certificate uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 select not exists(select 1 from competition_v2_private.certificate_links l where l.certificate_id=p_certificate)
 or exists(select 1 from competition_v2_private.certificate_links l
 join competition_v2_private.participants p on p.contest_id=l.contest_id and p.student_key=l.student_key
 join competition_v2_private.rules r on r.contest_id=l.contest_id and r.version=1
 join competition_v2_private.contests c on c.id=l.contest_id and c.result_version=l.result_version
 join competition_v2_private.result_versions v on v.contest_id=l.contest_id and v.version=l.result_version
 where l.certificate_id=p_certificate and c.run_status in ('finalized','archived') and v.superseded_at is null
 and coalesce((select enabled from competition_v2_private.config where singleton),false) and competition_v2_private.actor_role() is not null
 and (competition_v2_private.owner()
 or (competition_v2_private.actor_role() in ('admin','teacher','supervisor') and p.student_id is not null and exists(
 select 1 from competition_v2_private.scopes s where s.contest_id=l.contest_id and competition_v2_private.scope_allowed(s.halaqa_id)
 and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
 or (competition_v2_private.actor_role() in ('guardian','student') and (l.kind<>'rank' or r.show_rank_to_guardian)
 and exists(select 1 from public.students s where s.id=p.student_id and
 (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid()))))))
$function$;
CREATE OR REPLACE FUNCTION public.guardian_child_overview(p_student_id uuid, p_today date DEFAULT CURRENT_DATE)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_student record;
  v_track text;
  v_is_program boolean;
  v_month_start date := date_trunc('month', p_today)::date;
  v_plan record;
  v_result jsonb;
begin
  if public.current_role() is distinct from 'guardian'::public.app_role then
    raise exception 'guardian access only';
  end if;
  if not exists (
    select 1 from public.student_guardians sg
    where sg.student_id = p_student_id and sg.guardian_id = auth.uid()
  ) then
    raise exception 'student is not linked to this guardian';
  end if;

  select s.id, s.full_name, s.track_code, s.status, s.halaqa_id, s.category_id,
         c.name as category_name, h.name as halaqa_name, h.halaqa_type
    into v_student
    from public.students s
    left join public.student_categories c on c.id = s.category_id
    left join public.halaqas h on h.id = s.halaqa_id
   where s.id = p_student_id and s.status = 'active';

  if v_student.id is null then raise exception 'student not found'; end if;
  v_is_program := coalesce(nullif(v_student.halaqa_type, ''), 'regular') <> 'regular';
  v_track := case
    when v_is_program then null
    when v_student.track_code = 'tathbit' then 'tathbit'
    else 'general_hifz'
  end;

  select p.id, p.plan_type, p.title, p.start_date, p.end_date, p.target_pages, p.settings
    into v_plan
    from public.smart_plans p
   where not v_is_program and p.status = 'active' and p.legacy is not true
     and p.halaqa_id = v_student.halaqa_id
     and (
       p.student_id = p_student_id
       or (p.scope_type = 'category' and p.category_id = v_student.category_id and p.halaqa_id = v_student.halaqa_id)
       or (p.scope_type = 'halaqa' and p.halaqa_id = v_student.halaqa_id)
     )
     and p_today between p.start_date and p.end_date
     and ((v_track = 'tathbit') = (p.plan_type = 'tathbit'))
   order by case
              when p.student_id = p_student_id then 3
              when p.scope_type = 'category' and p.category_id = v_student.category_id then 2
              when p.scope_type = 'halaqa' then 1
              else 0
            end desc,
            p.start_date desc
   limit 1;

  with rec as (
    select r.*, se.session_date,
           (lower(coalesce(r.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')) as accepted
      from public.recitation_entries r
      join public.sessions se on se.id = r.session_id and se.status <> 'cancelled'
     where r.student_id = p_student_id and se.halaqa_id = v_student.halaqa_id
       and (not v_is_program or r.activity_type::text in ('tilawah', 'test'))
       and se.session_date between least(v_month_start, coalesce(v_plan.start_date, v_month_start)) and p_today
  ), att as (
    select ar.status::text as status, se.session_date
      from public.attendance_records ar
      join public.sessions se on se.id = ar.session_id and se.status <> 'cancelled'
     where ar.student_id = p_student_id and se.halaqa_id = v_student.halaqa_id
       and se.session_date between v_month_start and p_today
  ), phase_summary as (
    select ph.phase_type,
           sum(coalesce(
             ps.target_pages_override,
             ps.frozen_target_pages,
             case when ph.goal_mode = 'juz' then ph.target_units * 20 else ph.target_pages end,
             0
           ))::numeric as target_pages
      from public.smart_plan_phases ph
      left join public.smart_plan_phase_states ps
        on ps.phase_id = ph.id and ps.student_id = p_student_id
     where v_plan.id is not null
       and ph.plan_id = v_plan.id
       and ph.status <> 'archived'
       and coalesce(ps.status, 'not_started') <> 'skipped'
     group by ph.phase_type
  ), plan_rec as (
    select r.*
    from rec r
    where v_plan.id is not null
      and r.accepted
      and r.session_date between v_plan.start_date and v_plan.end_date
      and (
        r.plan_id = v_plan.id
        or exists (select 1 from public.smart_plan_phases ph where ph.id = r.phase_id and ph.plan_id = v_plan.id)
        or (r.plan_id is null and r.phase_id is null) -- legacy/import fallback
      )
  ), facts as (
    select
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text = 'new_hifz'), 0)::numeric as month_hifz,
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text in ('review_near','review_far')), 0)::numeric as month_review,
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text = 'sard'), 0)::numeric as month_sard,
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text in ('tathbit','review_far') and v_track = 'tathbit'), 0)::numeric as month_tathbit,
      coalesce((select sum(pages_count) from plan_rec where activity_type::text = 'new_hifz'), 0)::numeric as plan_hifz,
      coalesce((select sum(pages_count) from plan_rec where activity_type::text = 'sard'), 0)::numeric as plan_sard,
      coalesce((select sum(pages_count) from plan_rec where activity_type::text in ('tathbit','review_far')), 0)::numeric as plan_tathbit,
      coalesce((select target_pages from phase_summary where phase_type = 'hifz'), v_plan.target_pages, 0)::numeric as hifz_target,
      coalesce((select target_pages from phase_summary where phase_type = 'sard'), 0)::numeric as sard_target,
      coalesce((select target_pages from phase_summary where phase_type = 'tathbit'), v_plan.target_pages, 0)::numeric as tathbit_target
  )
  select jsonb_build_object(
    'student', jsonb_build_object(
      'id', v_student.id, 'full_name', v_student.full_name, 'track', v_track,
      'category_name', v_student.category_name, 'halaqa_name', v_student.halaqa_name,
      'halaqa_id', v_student.halaqa_id, 'halaqa_type', coalesce(v_student.halaqa_type, 'regular')
    ),
    'today', jsonb_build_object(
      'session_exists', exists (select 1 from public.sessions se where se.halaqa_id = v_student.halaqa_id and se.session_date = p_today and se.status <> 'cancelled'),
      'session_started', exists (select 1 from public.sessions se where se.halaqa_id = v_student.halaqa_id and se.session_date = p_today and se.status in ('open','closed')),
      'attendance', (select a.status from att a where a.session_date = p_today limit 1),
      'recited', exists (select 1 from rec where session_date = p_today and activity_type::text <> 'test'),
      'pages', coalesce((select sum(pages_count) from rec where session_date = p_today), 0),
      'ranges', coalesce((
        select jsonb_agg(jsonb_build_object(
          'activity', activity_type, 'start_surah', start_surah, 'start_ayah', start_ayah,
          'end_surah', end_surah, 'end_ayah', end_ayah, 'pages', pages_count
        ) order by created_at) from rec where session_date = p_today
      ), '[]'::jsonb)
    ),
    'month', jsonb_build_object(
      'hifz', f.month_hifz, 'review', f.month_review, 'sard', f.month_sard, 'tathbit', f.month_tathbit,
      'points', coalesce((select sum(points) from rec where session_date >= v_month_start), 0),
      'quality', (select round(avg(safety_percentage), 1) from rec where session_date >= v_month_start and safety_percentage is not null),
      'mistakes', coalesce((select sum(mistakes) from rec where session_date >= v_month_start), 0),
      'present', (select count(*) from att where status in ('present','late')),
      'absent', (select count(*) from att where status = 'absent'),
      'excused', (select count(*) from att where status = 'excused'),
      'late', (select count(*) from att where status = 'late'),
      'sessions', (select count(*) from att)
    ),
    'plan', case when v_plan.id is null then null else jsonb_build_object(
      'id', v_plan.id, 'type', v_plan.plan_type, 'title', v_plan.title,
      'start_date', v_plan.start_date, 'end_date', v_plan.end_date,
      'target_pages', case when v_track = 'tathbit' then f.tathbit_target else f.hifz_target end,
      'done_pages', case when v_track = 'tathbit' then f.plan_tathbit else f.plan_hifz end,
      'sard_target_pages', f.sard_target,
      'activities', case
        when v_track = 'tathbit' then jsonb_build_array(
          jsonb_build_object('key','tathbit','label','التثبيت','target_pages',f.tathbit_target,'done_pages',f.plan_tathbit)
        )
        else jsonb_build_array(
          jsonb_build_object('key','hifz','label','الحفظ','target_pages',f.hifz_target,'done_pages',f.plan_hifz)
        ) || case when f.sard_target > 0 or f.plan_sard > 0 or exists (select 1 from phase_summary where phase_type='sard')
             then jsonb_build_array(jsonb_build_object('key','sard','label','السرد','target_pages',f.sard_target,'done_pages',f.plan_sard))
             else '[]'::jsonb end
      end
    ) end,
    'latest', coalesce((
      select jsonb_agg(x order by x->>'date' desc) from (
        select jsonb_build_object(
          'date', session_date, 'activity', activity_type, 'start_surah', start_surah, 'start_ayah', start_ayah,
          'end_surah', end_surah, 'end_ayah', end_ayah, 'pages', pages_count, 'evaluation', evaluation,
          'mistakes', mistakes, 'prompts', prompts, 'quality', safety_percentage
        ) as x from rec order by session_date desc, created_at desc limit 5
      ) t
    ), '[]'::jsonb),
    'updated_at', now()
  ) into v_result
  from facts f;

  return v_result;
end;
$function$;
CREATE OR REPLACE FUNCTION public.guardian_child_photo(p_student_id uuid)
 RETURNS text
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if public.current_role() is distinct from 'guardian'::public.app_role then raise exception 'guardian access only'; end if;
  if not exists (select 1 from public.student_guardians sg where sg.student_id = p_student_id and sg.guardian_id = auth.uid()) then raise exception 'student is not linked to this guardian'; end if;
  return (select s.photo_path from public.students s where s.id = p_student_id);
end $function$;
CREATE OR REPLACE FUNCTION public.guardian_children()
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_result jsonb;
begin
  if public.current_role() is distinct from 'guardian'::public.app_role then
    raise exception 'guardian access only';
  end if;

  select coalesce(jsonb_agg(jsonb_build_object(
      'id', s.id,
      'full_name', s.full_name,
      'status', s.status,
      'track_code', s.track_code,
      'halaqa_id', s.halaqa_id,
      'category_id', s.category_id,
      'primary_teacher_id', s.primary_teacher_id,
      'target_pages_weekly', s.target_pages_weekly,
      'target_review_pages_weekly', s.target_review_pages_weekly,
      'updated_at', s.updated_at
    ) order by s.full_name), '[]'::jsonb)
    into v_result
    from public.student_guardians sg
    join public.students s on s.id = sg.student_id
   where sg.guardian_id = auth.uid()
     and s.status = 'active';

  return v_result;
end;
$function$;
CREATE OR REPLACE FUNCTION public.guardian_student_dashboard_range(p_student_id uuid, p_from date DEFAULT CURRENT_DATE, p_to date DEFAULT CURRENT_DATE)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
      declare
        v_halaqa uuid;
          v_category uuid;
            v_track text;
              v_result jsonb;
              begin
                if p_from is null or p_to is null or p_from > p_to then
                    raise exception 'invalid date range';
                      end if;

                        if not public.can_access_student(p_student_id) then
                            raise exception 'not allowed' using errcode='42501';
                              end if;

                                select s.halaqa_id, s.category_id, s.track_code
                                    into v_halaqa, v_category, v_track
                                      from public.students s
                                        where s.id=p_student_id and s.status='active';

                                          if v_halaqa is null then
                                              return jsonb_build_object('daily','[]'::jsonb,'ranks','{}'::jsonb,'attendance','{}'::jsonb);
                                                end if;

                                                  with tracks(track) as (
                                                      values ('hifz'::text),('review'::text),('sard'::text)
                                                        ), cohort as (
                                                            select s.id, s.category_id
                                                                from public.students s
                                                                    where s.status='active'
                                                                          and s.halaqa_id=v_halaqa
                                                                                and s.track_code is not distinct from v_track
                                                                                  ), metrics as (
                                                                                      select c.id as student_id, c.category_id, t.track,
                                                                                            coalesce(sum(case

                                                                                                    when se.id is not null and t.track='hifz' and r.activity_type='new_hifz'::public.activity_type then r.points
                                                                                                            when se.id is not null and t.track='review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type) then r.points
                                                                                                                    when se.id is not null and t.track='sard' and r.activity_type='sard'::public.activity_type then r.points
                                                                                                                            else 0 end),0)::numeric as points,
                                                                                                                                  coalesce(sum(case
                                                                                                                                          when se.id is not null and t.track='hifz' and r.activity_type='new_hifz'::public.activity_type then r.pages_count
                                                                                                                                                  when se.id is not null and t.track='review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type) then r.pages_count
                                                                                                                                                          when se.id is not null and t.track='sard' and r.activity_type='sard'::public.activity_type then r.pages_count
                                                                                                                                                                  else 0 end),0)::numeric as pages,
                                                                                                                                                                        coalesce(sum(case
                                                                                                                                                                                when se.id is not null and t.track='hifz' and r.activity_type='new_hifz'::public.activity_type then r.penalty_units
                                                                                                                                                                                        when se.id is not null and t.track='review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type) then r.penalty_units
                                                                                                                                                                                                when se.id is not null and t.track='sard' and r.activity_type='sard'::public.activity_type then r.penalty_units
                                                                                                                                                                                                        else 0 end),0)::numeric as penalty_units
                                                                                                                                                                                                            from cohort c
                                                                                                                                                                                                                cross join tracks t
                                                                                                                                                                                                                    left join public.recitation_entries r on r.student_id=c.id
                                                                                                                                                                                                                        left join public.sessions se on se.id=r.session_id
                                                                                                                                                                                                                              and se.status <> 'cancelled'
                                                                                                                                                                                                                                    and se.session_date between p_from and p_to
                                                                                                                                                                                                                                        group by c.id,c.category_id,t.track
                                                                                                                                                                                                                                          ), ranked as (
                                                                                                                                                                                                                                              select m.*,
                                                                                                                                                                                                                                                    case when m.pages>0 then rank() over(partition by m.track order by m.points desc,m.pages desc,(m.penalty_units/nullif(m.pages,0)) asc nulls last,m.student_id) end as halaqa_rank,
                                                                                                                                                                                                                                                          count(*) over(partition by m.track) as halaqa_total,
                                                                                                                                                                                                                                                                case when m.pages>0 then rank() over(partition by m.track,m.category_id order by m.points desc,m.pages desc,(m.penalty_units/nullif(m.pages,0)) asc nulls last,m.student_id) end as category_rank,
                                                                                                                                                                                                                                                                      count(*) over(partition by m.track,m.category_id) as category_total
                                                                                                                                                                                                                                                                          from metrics m
                                                                                                                                                                                                                                                                            ), mine as (
                                                                                                                                                                                                                                                                                select * from ranked where student_id=p_student_id
                                                                                                                                                                                                                                                                                  ), rank_json as (
                                                                                                                                                                                                                                                                                      select coalesce(jsonb_object_agg(track,jsonb_build_object(
                                                                                                                                                                                                                                                                                            'points',round(points,2),'pages',round(pages,2),
                                                                                                                                                                                                                                                                                                  'halaqa_rank',halaqa_rank,'halaqa_total',halaqa_total,
                                                                                                                                                                                                                                                                                                        'category_rank',case when v_category is null then null else category_rank end,
                                                                                                                                                                                                                                                                                                              'category_total',case when v_category is null then null else category_total end
                                                                                                                                                                                                                                                                                                                  )),'{}'::jsonb) value from mine
                                                                                                                                                                                                                                                                                                                    ), daily as (
                                                                                                                                                                                                                                                                                                                        select se.session_date,
                                                                                                                                                                                                                                                                                                                              coalesce(sum(r.pages_count) filter(where r.activity_type='new_hifz'::public.activity_type),0)::numeric as hifz,
                                                                                                                                                                                                                                                                                                                                    coalesce(sum(r.pages_count) filter(where r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type)),0)::numeric as review,
                                                                                                                                                                                                                                                                                                                                          coalesce(sum(r.pages_count) filter(where r.activity_type='sard'::public.activity_type),0)::numeric as sard,
                                                                                                                                                                                                                                                                                                                                                round(avg(r.safety_percentage) filter(where r.safety_percentage is not null),1) as safety
                                                                                                                                                                                                                                                                                                                                                    from public.recitation_entries r
                                                                                                                                                                                                                                                                                                                                                        join public.sessions se on se.id=r.session_id
                                                                                                                                                                                                                                                                                                                                                            where r.student_id=p_student_id
                                                                                                                                                                                                                                                                                                                                                                  and se.status <> 'cancelled'
                                                                                                                                                                                                                                                                                                                                                                        and se.session_date between p_from and p_to
                                                                                                                                                                                                                                                                                                                                                                            group by se.session_date
                                                                                                                                                                                                                                                                                                                                                                                order by se.session_date
                                                                                                                                                                                                                                                                                                                                                                                  ), daily_json as (
                                                                                                                                                                                                                                                                                                                                                                                      select coalesce(jsonb_agg(jsonb_build_object(
                                                                                                                                                                                                                                                                                                                                                                                            'date',session_date,'hifz',round(hifz,2),'review',round(review,2),'sard',round(sard,2),'safety',safety
                                                                                                                                                                                                                                                                                                                                                                                                ) order by session_date),'[]'::jsonb) value from daily
                                                                                                                                                                                                                                                                                                                                                                                                  ), attendance as (
                                                                                                                                                                                                                                                                                                                                                                                                      select
                                                                                                                                                                                                                                                                                                                                                                                                            count(*) filter(where ar.status in ('present'::public.attendance_status,'late'::public.attendance_status))::int as present,
                                                                                                                                                                                                                                                                                                                                                                                                                  count(*) filter(where ar.status='absent'::public.attendance_status)::int as absent,
                                                                                                                                                                                                                                                                                                                                                                                                                        count(*) filter(where ar.status='excused'::public.attendance_status)::int as excused,
                                                                                                                                                                                                                                                                                                                                                                                                                              count(*) filter(where ar.status='late'::public.attendance_status)::int as late
                                                                                                                                                                                                                                                                                                                                                                                                                                  from public.attendance_records ar
                                                                                                                                                                                                                                                                                                                                                                                                                                      join public.sessions se on se.id=ar.session_id
                                                                                                                                                                                                                                                                                                                                                                                                                                          where ar.student_id=p_student_id and se.status<>'cancelled' and se.session_date between p_from and p_to
                                                                                                                                                                                                                                                                                                                                                                                                                                            )
                                                                                                                                                                                                                                                                                                                                                                                                                                              select jsonb_build_object(
                                                                                                                                                                                                                                                                                                                                                                                                                                                  'from',p_from,'to',p_to,'track_code',v_track,
                                                                                                                                                                                                                                                                                                                                                                                                                                                      'ranks',(select value from rank_json),
                                                                                                                                                                                                                                                                                                                                                                                                                                                          'daily',(select value from daily_json),
                                                                                                                                                                                                                                                                                                                                                                                                                                                              'attendance',jsonb_build_object('present',present,'absent',absent,'excused',excused,'late',late)
                                                                                                                                                                                                                                                                                                                                                                                                                                                                ) into v_result from attendance;

                                                                                                                                                                                                                                                                                                                                                                                                                                                                  return coalesce(v_result,'{}'::jsonb);
                                                                                                                                                                                                                                                                                                                                                                                                                                                                  end;
                                                                                                                                                                                                                                                                                                                                                                                                                                                                  $function$;
CREATE OR REPLACE FUNCTION public.guardian_student_directory()
 RETURNS TABLE(full_name text, halaqa_name text)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select s.full_name, h.name
  from public.students s
  join public.halaqas h on h.id=s.halaqa_id
  where s.status='active'
    and public."current_role"()='guardian'::public.app_role
    and exists (
      select 1
      from public.students own_s
      join public.student_guardians sg on sg.student_id=own_s.id
      where sg.guardian_id=auth.uid()
        and own_s.status='active'
        and own_s.halaqa_id=s.halaqa_id
    )
  order by h.name,s.full_name
$function$;
CREATE OR REPLACE FUNCTION halaqati_scope_private.may_access_record(p_session uuid, p_student uuid, p_write boolean)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select exists(select 1 from public.sessions s join public.students st on st.id=p_student
  join public.profiles p on p.id=auth.uid()
  where s.id=p_session and p.active and not p.frozen and p.approval_status='approved'
    -- Existing records establish their historical scope; do not hide them just because
    -- the student's current primary group changed. New writes still require membership.
    and (not p_write or st.halaqa_id=s.halaqa_id or exists(
      select 1 from public.student_halaqa_memberships m where m.student_id=st.id and m.halaqa_id=s.halaqa_id
      and m.joined_at<=s.session_date and (m.ended_at is null or m.ended_at>=s.session_date)
      and m.status in ('active','completed','withdrawn','suspended')))
    and ((public.can_manage_halaqa(s.halaqa_id) and
      (not p_write or public.assoc_writable(public.assoc_of_halaqa(s.halaqa_id))))
      or (not p_write and ((p.role::text='student' and st.user_id=p.id)
        or (p.role::text='guardian' and exists(select 1 from public.student_guardians g
          where g.student_id=st.id and g.guardian_id=p.id)))))
)
$function$;
CREATE OR REPLACE FUNCTION halaqati_scope_private.may_read_student(p_student uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select exists(select 1 from public.profiles p join public.students st on st.id=p_student
  where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
    and (public.can_manage_halaqa(st.halaqa_id)
      or exists(select 1 from public.student_halaqa_memberships m where m.student_id=st.id
        and m.status='active' and public.can_manage_halaqa(m.halaqa_id))
      or (p.role::text='student' and st.user_id=p.id)
      or (p.role::text='guardian' and exists(select 1 from public.student_guardians g
        where g.student_id=st.id and g.guardian_id=p.id))))
$function$;
CREATE OR REPLACE FUNCTION public.halaqati_smallint_array_between(items smallint[], minimum smallint, maximum smallint)
 RETURNS boolean
 LANGUAGE sql
 IMMUTABLE STRICT
 SET search_path TO 'pg_catalog'
AS $function$
    select coalesce(bool_and(item between minimum and maximum), true)
      from unnest(items) as item;
      $function$;
CREATE OR REPLACE FUNCTION public.is_admin()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select coalesce(public.current_role()='admin',false) $function$;
CREATE OR REPLACE FUNCTION public.is_halaqa_supervisor(hid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select exists(
    select 1
    from public.halaqa_supervisors hs
    where hs.halaqa_id = hid
      and hs.supervisor_id = auth.uid()
  ) or exists(
    select 1
    from public.halaqas h
    where h.id = hid
      and h.supervisor_id = auth.uid()
  )
$function$;
CREATE OR REPLACE FUNCTION public.is_halaqa_teacher(hid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=hid and ht.teacher_id=auth.uid()) $function$;
CREATE OR REPLACE FUNCTION public.is_platform_owner()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$ select coalesce((select is_platform_owner and role = 'admin' from public.profiles where id = auth.uid() and active is true and approval_status='approved' and frozen is not true), false) $function$;
CREATE OR REPLACE FUNCTION public.list_guardian_accounts()
 RETURNS TABLE(id uuid, full_name text, email text, phone text)
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if public."current_role"() not in ('admin'::public.app_role,'supervisor'::public.app_role,'teacher'::public.app_role) then
    raise exception 'not allowed' using errcode = '42501';
  end if;
  return query
  select p.id,p.full_name,p.email,p.phone
  from public.profiles p
  where p.role='guardian'::public.app_role
    and p.approval_status='approved'
    and p.active=true
  order by p.full_name;
end;
$function$;
CREATE OR REPLACE FUNCTION public.my_association()
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select association_id from public.profiles where id = auth.uid() $function$;
CREATE OR REPLACE FUNCTION public.rc_audit(p_table text, p_id text, p_action text, p_data jsonb)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  insert into public.management_audit_log (actor_id, entity_table, entity_id, action, after_data)
  values (auth.uid(), p_table, p_id, p_action, p_data);
exception when others then
  null;
end $function$;
CREATE OR REPLACE FUNCTION public.rc_is_student_teacher(p_user uuid, p_student uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select exists (
    select 1 from public.students s
    where s.id = p_student
      and (
        s.primary_teacher_id = p_user
        or exists (select 1 from public.halaqa_teachers ht where ht.halaqa_id = s.halaqa_id and ht.teacher_id = p_user)
      )
  )
$function$;
CREATE OR REPLACE FUNCTION public.rc_unlink_guardian(p_student_id uuid, p_guardian_id uuid, p_reason text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare s public.students%rowtype; v_count integer; v_reason text:=nullif(trim(p_reason),'');
begin
  if auth.uid() is null or not public.is_admin() or not exists(select 1 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved') then
    raise exception 'إزالة ارتباط ولي الأمر من صلاحية مسؤول النظام' using errcode='42501';
  end if;
  if v_reason is null then raise exception 'سبب إزالة الارتباط مطلوب' using errcode='22023'; end if;
  -- same lock order as review (request first, then student)
  perform 1 from public.guardian_link_requests where student_id=p_student_id and guardian_id=p_guardian_id for update;
  select * into s from public.students where id=p_student_id for update;
  if s.id is null or not (public.is_platform_owner() or (s.association_id is not null and s.association_id=public.my_association())) or not public.assoc_writable(s.association_id) then
    raise exception 'لا تملك صلاحية إدارة ارتباطات هذا الطالب' using errcode='42501';
  end if;
  delete from public.student_guardians where student_id=p_student_id and guardian_id=p_guardian_id;
  get diagnostics v_count=row_count;
  if v_count=0 then return jsonb_build_object('ok',true,'removed',false); end if;
  update public.guardian_link_requests set status='rejected',reason='إزالة الارتباط: '||v_reason,admin_id=auth.uid(),admin_at=now()
    where student_id=p_student_id and guardian_id=p_guardian_id and status in ('pending','teacher_approved','approved');
  -- maintain a single pointer for old clients; all remaining links retain equal access.
  if not exists(select 1 from public.student_guardians where student_id=p_student_id and is_primary) then
    update public.student_guardians set is_primary=true where student_id=p_student_id and guardian_id=(
      select guardian_id from public.student_guardians where student_id=p_student_id order by created_at,guardian_id limit 1);
  end if;
  perform public.rc_audit('student_guardians',p_student_id::text,'rc_unlink_guardian',jsonb_build_object('guardian_id',p_guardian_id,'reason',v_reason));
  return jsonb_build_object('ok',true,'removed',true);
end $function$;
CREATE OR REPLACE FUNCTION public.rc18_can_manage_student(p_student_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select exists(select 1 from public.students st where st.id=p_student_id and public.can_manage_halaqa(st.halaqa_id))
$function$;
CREATE OR REPLACE FUNCTION public.rc18_can_view_student(p_student_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select public.rc18_guardian_owns_student(p_student_id)
      or public.rc18_can_manage_student(p_student_id);
$function$;
CREATE OR REPLACE FUNCTION public.rc18_guardian_owns_student(p_student_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select auth.uid() is not null and exists (
    select 1
      from public.student_guardians sg
     where sg.guardian_id = auth.uid()
       and sg.student_id = p_student_id
  );
$function$;
CREATE OR REPLACE FUNCTION public.rc21_can_manage_membership(p_student_id uuid, p_halaqa_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select public.is_admin()
  or public.can_manage_halaqa(p_halaqa_id)
  or exists(
    select 1 from public.students s
    where s.id=p_student_id and public.can_manage_halaqa(s.halaqa_id)
  )
$function$;
CREATE OR REPLACE FUNCTION public.rc21_can_view_membership(p_student_id uuid, p_halaqa_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select public.is_admin()
  or public.can_manage_halaqa(p_halaqa_id)
  or exists(
    select 1 from public.students s
    where s.id=p_student_id
      and (
        public.can_manage_halaqa(s.halaqa_id)
        or s.user_id=auth.uid()
        or exists(select 1 from public.student_guardians sg where sg.student_id=s.id and sg.guardian_id=auth.uid())
      )
  )
$function$;
CREATE OR REPLACE FUNCTION public.rc21_secondary_student_access(p_student_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select exists(
  select 1
  from public.student_halaqa_memberships m
  where m.student_id=p_student_id
    and m.status='active'
    and public.can_manage_halaqa(m.halaqa_id)
)
$function$;
CREATE OR REPLACE FUNCTION public.rc2750_can_manage_plan_phase(p_phase_id uuid)
 RETURNS boolean
 LANGUAGE plpgsql
 STABLE
 SET search_path TO 'public'
AS $function$
BEGIN
  RETURN (is_admin() OR (EXISTS ( SELECT 1
   FROM (smart_plan_phases p
     JOIN smart_plans sp ON ((sp.id = p.plan_id)))
  WHERE ((p.id = p_phase_id) AND ((sp.created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
           FROM halaqa_teachers ht
          WHERE ((ht.halaqa_id = sp.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM halaqa_supervisors hs
          WHERE ((hs.halaqa_id = sp.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))))))));
END;
$function$;
CREATE OR REPLACE FUNCTION public.rc86_admin_scope_halaqa(hid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select exists(select 1 from public.profiles p join public.halaqas h on h.id=hid
  where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
  and p.role::text='admin'
  and (p.is_platform_owner or (h.association_id is not null and p.association_id=h.association_id)))
$function$;
CREATE OR REPLACE FUNCTION public.rc90_halaqa_assoc_students()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  update public.students set association_id=new.association_id where halaqa_id=new.id and association_id is distinct from new.association_id;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION public.rc90_halaqa_assoc()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if new.center_id is not null then
    select c.association_id into new.association_id from public.centers c where c.id=new.center_id;
  end if;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION public.rc90_student_assoc()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if new.halaqa_id is not null then
    new.association_id := (select h.association_id from public.halaqas h where h.id=new.halaqa_id);
  end if;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION public.report_v2_atomic_session_candidate(p_halaqa uuid, p_from date, p_to date, p_track text, p_kind text, p_student uuid, p_family text DEFAULT 'session'::text)
 RETURNS jsonb
 LANGUAGE sql
 STABLE
 SET search_path TO ''
AS $function$
with valid as materialized (
 select p_halaqa is not null and p_from is not null and p_to is not null
 and isfinite(p_from) and isfinite(p_to) and p_from<=p_to
 and case when isfinite(p_from) and isfinite(p_to) then p_to-p_from<=366 else false end
 and p_track in ('all','general_hifz','tathbit')
 and p_kind in ('all','tasmee','sard','review','test','tajweed','tilawah','lesson','other')
 and p_family in ('session','individual','behavior','points','program','guardian','guardian_staff')
 and (p_family<>'guardian' or (p_student is not null and p_track='all' and p_kind='all')) as ok
), allowed as materialized (
 select h.id from public.halaqas h
 where (select ok from valid) is true and h.id=p_halaqa and auth.uid() is not null
 and h.active and public.assoc_ok(h.association_id)
 and ((p_family<>'guardian' and public."current_role"()::text in ('admin','supervisor','teacher') and public.can_manage_halaqa(h.id))
   or (p_family='guardian' and public."current_role"()::text='guardian' and exists (
     select 1 from public.students st join public.student_guardians g on g.student_id=st.id
     where st.id=p_student and st.status='active' and st.halaqa_id=h.id and g.guardian_id=auth.uid()
   )))
 and (p_family<>'program' or (h.active and nullif(h.halaqa_type,'') is not null and h.halaqa_type<>'regular'))
), sessions as materialized (
 select s.id,s.session_date,s.session_type::text as kind,s.status
 from public.sessions s join allowed h on h.id=s.halaqa_id
 where s.session_date between p_from and p_to and s.status<>'cancelled'
 and (p_kind='all' or s.session_type::text=p_kind)
 order by s.session_date,s.id limit 10001
), attendance as materialized (
 select a.id,a.session_id,a.student_id,a.status::text as status
 from public.attendance_records a join sessions s on s.id=a.session_id
 where p_family in ('session','individual','program','guardian','guardian_staff') and (p_student is null or a.student_id=p_student) order by a.id limit 10001
), recitations as materialized (
 select r.id,r.session_id,r.student_id,r.activity_type::text as activity,
 r.start_surah::text,r.start_ayah::text,r.end_surah::text,r.end_ayah::text,
 r.start_page::text,r.end_page::text,r.pages_count::text,r.mistakes::text,r.prompts::text,r.safety_percentage::text,r.evaluation::text,r.scoring_version::text,
 case when p_family in ('session','individual','points','program') then r.points::text end as points,
 case when p_family='program' and jsonb_typeof(r.selection_data#>'{tilawah_assessment,overall_score}')='number' then r.selection_data#>>'{tilawah_assessment,overall_score}' end as program_score
 from public.recitation_entries r join sessions s on s.id=r.session_id
 where p_family<>'behavior' and (p_student is null or r.student_id=p_student) order by r.id limit 10001
), behavior as materialized (
 select n.id,n.session_id,n.student_id,n.behavior::text,n.behavior_score::text
 from public.student_daily_notes n join sessions s on s.id=n.session_id
 where p_family in ('individual','behavior','guardian_staff') and (p_student is null or n.student_id=p_student)
 order by n.id limit 10001
), referenced as materialized (
 select student_id from attendance union select student_id from recitations union select student_id from behavior
), identities as materialized (
 select x.student_id,st.full_name,st.track_code::text as track
 from referenced x left join public.students st on st.id=x.student_id
), selected as materialized (
 select * from identities where p_track='all' or track=p_track or (p_track='general_hifz' and track='sard')
)
select case
 when (select ok from valid) is not true then jsonb_build_object('status','invalid_request','official',false)
 when not exists(select 1 from allowed) then jsonb_build_object('status','denied','official',false)
 when (select count(*) from sessions)>10000 or (select count(*) from attendance)+(select count(*) from recitations)+(select count(*) from behavior)>10000
 then jsonb_build_object('status','limit_exceeded','official',false)
 -- A moved student can have visible session evidence but an inaccessible identity.
 -- Do not silently inner-join it away, infer the name, or override student RLS.
 when exists(select 1 from identities where full_name is null or btrim(full_name)='')
 then jsonb_build_object('status','identity_unavailable','official',false)
 else jsonb_build_object(

 'status','diagnostic','official',false,'readMethod','single_statement','scopeId',p_halaqa,
 'from',p_from,'to',p_to,'track',p_track,'sessionType',p_kind,'studentId',p_student,
 'trackBasis','current_visible_track','historicalRoster','unknown','family',p_family,
 'sessions',coalesce((select jsonb_agg(jsonb_build_object('sessionId',id,'date',session_date,'kind',kind,'status',status) order by session_date,id) from sessions),'[]'::jsonb),
 'attendance',coalesce((select jsonb_agg(jsonb_build_object('recordId',a.id,'sessionId',a.session_id,'studentId',a.student_id,'name',i.full_name,'track',i.track,'status',a.status) order by a.id) from attendance a join selected i using(student_id)),'[]'::jsonb),
 'recitations',coalesce((select jsonb_agg(jsonb_build_object('recordId',r.id,'sessionId',r.session_id,'studentId',r.student_id,'name',i.full_name,'track',i.track,'activity',r.activity,
 'startSurah',r.start_surah,'startAyah',r.start_ayah,'endSurah',r.end_surah,'endAyah',r.end_ayah,'startPage',r.start_page,'endPage',r.end_page,'pages',r.pages_count,'mistakes',r.mistakes,'prompts',r.prompts,'quality',r.safety_percentage,'evaluation',r.evaluation,'scoringVersion',r.scoring_version,'points',r.points,'programScore',r.program_score) order by r.id) from recitations r join selected i using(student_id)),'[]'::jsonb),
 'behavior',coalesce((select jsonb_agg(jsonb_build_object('recordId',n.id,'sessionId',n.session_id,'studentId',n.student_id,'name',i.full_name,'track',i.track,'behavior',n.behavior,'score',n.behavior_score) order by n.id) from behavior n join selected i using(student_id)),'[]'::jsonb))
 end
$function$;
CREATE OR REPLACE FUNCTION public.set_student_primary_guardian(p_student_id uuid, p_guardian_id uuid DEFAULT NULL::uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare s public.students%rowtype;
begin
  select * into s from public.students where id=p_student_id for update;
  if auth.uid() is null or s.id is null or not public.can_administer_student(p_student_id)
    or not (public.is_platform_owner() or (s.association_id is not null and s.association_id=public.my_association())) then
    raise exception 'لا تملك صلاحية إدارة ارتباطات هذا الطالب' using errcode='42501';
  end if;
  if p_guardian_id is null then
    if exists(select 1 from public.student_guardians where student_id=p_student_id) then
      raise exception 'إزالة الارتباطات تتطلب اختيار ولي الأمر المحدد من إدارة الارتباطات الجديدة' using errcode='22023';
    end if;
    return;
  end if;
  if exists(select 1 from public.student_guardians where student_id=p_student_id and guardian_id=p_guardian_id) then return; end if;
  raise exception 'يجب إرسال طلب ربط ولي الأمر واعتماده من طلبات الاعتماد' using errcode='42501';
end $function$;
CREATE OR REPLACE FUNCTION public.stamp_association()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if new.association_id is null then new.association_id := public.my_association(); end if;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION competition_v2_private.actor_role()
 RETURNS text
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 select case when p.role::text='observer' then 'donor' else p.role::text end
 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
$function$;
CREATE OR REPLACE FUNCTION competition_v2_private.owner()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 select exists(select 1 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
 and p.role::text='admin' and p.is_platform_owner)
$function$;
CREATE OR REPLACE FUNCTION competition_v2_private.scope_allowed(p_halaqa uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 select exists(select 1 from public.halaqas h where h.id=p_halaqa and h.id in (select competition_v2_private.live_halaqas()) and
  (competition_v2_private.owner()
  or (competition_v2_private.actor_role()='admin' and exists(select 1 from public.profiles p where p.id=auth.uid() and p.association_id is not null and p.association_id=h.association_id))
  or (competition_v2_private.actor_role()='teacher' and exists(select 1 from public.halaqa_teachers t where t.teacher_id=auth.uid() and t.halaqa_id=h.id))
  or (competition_v2_private.actor_role()='supervisor' and (h.supervisor_id=auth.uid() or exists(select 1 from public.halaqa_supervisors s where s.supervisor_id=auth.uid() and s.halaqa_id=h.id)))
  or (competition_v2_private.actor_role()='donor' and exists(select 1 from public.donor_halaqas d where d.donor_id=auth.uid() and d.halaqa_id=h.id and d.active))))
$function$;
CREATE OR REPLACE FUNCTION competition_v2_private.student_in_scope(p_student uuid, p_halaqa uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 select exists(select 1 from public.students s where s.id=p_student and s.status='active' and s.withdrawn_at is null
 and (s.halaqa_id=p_halaqa or exists(select 1 from public.student_halaqa_memberships m where m.student_id=s.id and m.halaqa_id=p_halaqa and m.status='active' and m.ended_at is null)))
$function$;
CREATE OR REPLACE FUNCTION competition_v2_private.live_halaqas()
 RETURNS SETOF uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 select h.id from public.halaqas h
 left join public.associations a on a.id=h.association_id
 left join public.centers c on c.id=h.center_id
 where h.active and h.archived_at is null
 and (h.association_id is null or (a.status='active' and a.retired_at is null))
 and (h.center_id is null or c.active)
$function$;
SET check_function_bodies=on;
ALTER TABLE public."announcements" ADD CONSTRAINT "announcements_category_check" CHECK ((category = ANY (ARRAY['daily'::text, 'monthly'::text, 'general'::text, 'schedule'::text, 'urgent'::text, 'achievement'::text])));
ALTER TABLE public."announcements" ADD CONSTRAINT "announcements_pkey" PRIMARY KEY (id);
ALTER TABLE public."announcements" ADD CONSTRAINT "announcements_priority_check" CHECK ((priority = ANY (ARRAY['normal'::text, 'important'::text, 'urgent'::text])));
ALTER TABLE public."associations" ADD CONSTRAINT "associations_logo_chk" CHECK (((logo_path IS NULL) OR (logo_path = ''::text) OR ((logo_path ~ '^data:image/(jpeg|png|webp);base64,'::text) AND (octet_length(logo_path) <= 140000))));
ALTER TABLE public."associations" ADD CONSTRAINT "associations_logo_size_chk" CHECK (((logo_path IS NULL) OR (length(logo_path) <= 110000))) NOT VALID;
ALTER TABLE public."associations" ADD CONSTRAINT "associations_pkey" PRIMARY KEY (id);
ALTER TABLE public."associations" ADD CONSTRAINT "associations_status_check" CHECK ((status = ANY (ARRAY['active'::text, 'suspended'::text])));
ALTER TABLE public."associations" ADD CONSTRAINT "associations_subscription_status_check" CHECK ((subscription_status = ANY (ARRAY['trial'::text, 'active'::text, 'expired'::text])));
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_arrival_minutes_late_check" CHECK ((arrival_minutes_late >= 0));
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_pkey" PRIMARY KEY (id);
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_session_id_student_id_key" UNIQUE (session_id, student_id);
ALTER TABLE public."centers" ADD CONSTRAINT "centers_kind_check" CHECK ((kind = ANY (ARRAY['center'::text, 'mosque'::text])));
ALTER TABLE public."centers" ADD CONSTRAINT "centers_logo_size_chk" CHECK (((logo_path IS NULL) OR (length(logo_path) <= 110000))) NOT VALID;
ALTER TABLE public."centers" ADD CONSTRAINT "centers_logo_type_chk" CHECK (((logo_path IS NULL) OR (logo_path = ''::text) OR (logo_path ~ '^data:image/(jpeg|png|webp);base64,'::text)));
ALTER TABLE public."centers" ADD CONSTRAINT "centers_pkey" PRIMARY KEY (id);
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_certificate_id_content_hash_key" UNIQUE (certificate_id, content_hash);
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_certificate_id_revision_no_key" UNIQUE (certificate_id, revision_no);
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_pkey" PRIMARY KEY (id);
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_revision_no_check" CHECK ((revision_no > 0));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_certificate_number_key" UNIQUE (certificate_number);
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_certificate_type_check" CHECK ((certificate_type = ANY (ARRAY['hifz'::text, 'sard'::text, 'achievement'::text])));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_end_ayah_check" CHECK (((end_ayah IS NULL) OR (end_ayah > 0)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_end_page_check" CHECK (((end_page IS NULL) OR (end_page >= (0)::numeric)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_end_surah_check" CHECK (((end_surah IS NULL) OR ((end_surah >= 1) AND (end_surah <= 114))));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_juz_count_check" CHECK (((juz_count IS NULL) OR (juz_count >= (0)::numeric)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_pages_count_check" CHECK (((pages_count IS NULL) OR (pages_count >= (0)::numeric)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_pkey" PRIMARY KEY (id);
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_start_ayah_check" CHECK (((start_ayah IS NULL) OR (start_ayah > 0)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_start_page_check" CHECK (((start_page IS NULL) OR (start_page >= (0)::numeric)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_start_surah_check" CHECK (((start_surah IS NULL) OR ((start_surah >= 1) AND (start_surah <= 114))));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_status_check" CHECK ((status = ANY (ARRAY['draft'::text, 'issued'::text, 'voided'::text])));
ALTER TABLE public."exam_examiners" ADD CONSTRAINT "exam_examiners_pkey" PRIMARY KEY (id);
ALTER TABLE public."guardian_link_requests" ADD CONSTRAINT "guardian_link_requests_guardian_id_student_id_key" UNIQUE (guardian_id, student_id);
ALTER TABLE public."guardian_link_requests" ADD CONSTRAINT "guardian_link_requests_pkey" PRIMARY KEY (id);
ALTER TABLE public."guardian_link_requests" ADD CONSTRAINT "guardian_link_requests_status_check" CHECK ((status = ANY (ARRAY['pending'::text, 'teacher_approved'::text, 'approved'::text, 'rejected'::text])));
ALTER TABLE public."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_pkey" PRIMARY KEY (halaqa_id, supervisor_id);
ALTER TABLE public."halaqa_teachers" ADD CONSTRAINT "halaqa_teachers_pkey" PRIMARY KEY (halaqa_id, teacher_id);
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_assessment_type_check" CHECK ((assessment_type = ANY (ARRAY['attendance'::text, 'score'::text, 'practical'::text, 'units'::text, 'pass_fail'::text, 'none'::text, 'mixed'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_evaluation_mode_check" CHECK ((evaluation_mode = ANY (ARRAY['attendance'::text, 'score'::text, 'practical'::text, 'units'::text, 'pass_fail'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_halaqa_type_check" CHECK ((halaqa_type = ANY (ARRAY['regular'::text, 'tajweed'::text, 'tilawah'::text, 'training'::text, 'course'::text, 'other'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_logo_size_chk" CHECK (((logo_path IS NULL) OR (length(logo_path) <= 110000))) NOT VALID;
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_logo_type_chk" CHECK (((logo_path IS NULL) OR (logo_path = ''::text) OR (logo_path ~ '^data:image/(jpeg|png|webp);base64,'::text)));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_pkey" PRIMARY KEY (id);
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_dates_check" CHECK (((ends_on IS NULL) OR (starts_on IS NULL) OR (ends_on >= starts_on)));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_kind_check" CHECK ((program_kind = ANY (ARRAY['continuous'::text, 'course'::text, 'intensive'::text, 'workshop'::text, 'competition'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_level_check" CHECK ((program_level = ANY (ARRAY['open'::text, 'beginner'::text, 'intermediate'::text, 'advanced'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_specialization_check" CHECK ((program_specialization = ANY (ARRAY['general'::text, 'hifz'::text, 'hifz_intensive'::text, 'tathbit'::text, 'tilawah'::text, 'tajweed_theory'::text, 'tajweed_practical'::text, 'noorania'::text, 'ijazah'::text, 'qiraat'::text, 'teacher_training'::text, 'reading_remedial'::text, 'selected_surahs'::text, 'custom'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_specialty_check" CHECK ((program_specialty = ANY (ARRAY['general_hifz'::text, 'review'::text, 'tilawah'::text, 'tajweed_theory'::text, 'tajweed_practical'::text, 'qaida_noorania'::text, 'ijazah'::text, 'qiraat'::text, 'teacher_training'::text, 'reading_remediation'::text, 'juz_amma'::text, 'custom'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_stage_check" CHECK (((program_stage IS NULL) OR (program_stage = ANY (ARRAY['reading_foundations'::text, 'noorani'::text, 'golden_rule'::text, 'introductory'::text, 'qualifying'::text, 'advanced'::text, 'sanad_preparation'::text, 'sanad_ijazah'::text, 'qiraat'::text]))));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_session_weekdays_check" CHECK (((session_weekdays IS NULL) OR ((cardinality(session_weekdays) <= 7) AND (array_position(session_weekdays, NULL::smallint) IS NULL) AND (session_weekdays <@ ARRAY[(1)::smallint, (2)::smallint, (3)::smallint, (4)::smallint, (5)::smallint, (6)::smallint, (7)::smallint]))));
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_pkey" PRIMARY KEY (id);
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_scope_check" CHECK ((scope = ANY (ARRAY['halaqa'::text, 'category'::text])));
ALTER TABLE public."monthly_comments" ADD CONSTRAINT "monthly_comments_month_start_check" CHECK ((month_start = (date_trunc('month'::text, (month_start)::timestamp with time zone))::date));
ALTER TABLE public."monthly_comments" ADD CONSTRAINT "monthly_comments_pkey" PRIMARY KEY (id);
ALTER TABLE public."monthly_comments" ADD CONSTRAINT "monthly_comments_student_id_month_start_key" UNIQUE (student_id, month_start);
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_pkey" PRIMARY KEY (id);
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_recipient_id_source_key_key" UNIQUE (recipient_id, source_key);
ALTER TABLE public."profiles" ADD CONSTRAINT "a12_platform_owner_not_frozen" CHECK ((NOT ((is_platform_owner IS TRUE) AND (role = 'admin'::app_role) AND (frozen IS TRUE))));
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_approval_status_check" CHECK ((approval_status = ANY (ARRAY['pending'::text, 'approved'::text, 'rejected'::text])));
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_avatar_chk" CHECK (((avatar_path IS NULL) OR (avatar_path = ''::text) OR ((avatar_path ~ '^data:image/(jpeg|png|webp);base64,'::text) AND (octet_length(avatar_path) <= 140000)) OR ((avatar_path !~ '^data:'::text) AND (octet_length(avatar_path) <= 300))));
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_pkey" PRIMARY KEY (id);
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_ayahs_count_check" CHECK ((ayahs_count >= 0));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_end_ayah_check" CHECK (((end_ayah IS NULL) OR (end_ayah >= 1)));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_end_page_check" CHECK (((end_page IS NULL) OR ((end_page >= (1)::numeric) AND (end_page <= (604)::numeric))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_end_surah_check" CHECK (((end_surah >= 1) AND (end_surah <= 114)));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_evaluation_check" CHECK (((evaluation IS NULL) OR (evaluation = ANY (ARRAY['not_rated'::text, 'excellent'::text, 'very_good'::text, 'good'::text, 'repeat'::text]))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_input_method_check" CHECK ((input_method = ANY (ARRAY['pages'::text, 'ayahs'::text, 'surahs'::text, 'juz'::text, 'import'::text])));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_mistakes_check" CHECK ((mistakes >= 0));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_pages_count_check" CHECK ((pages_count >= (0)::numeric));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_pkey" PRIMARY KEY (id);
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_prompts_check" CHECK ((prompts >= 0));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_rating_check" CHECK (((rating IS NULL) OR (rating = ANY (ARRAY['excellent'::text, 'very_good'::text, 'good'::text, 'acceptable'::text, 'needs_attention'::text]))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_safety_percentage_check" CHECK (((safety_percentage IS NULL) OR ((safety_percentage >= (0)::numeric) AND (safety_percentage <= (100)::numeric))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_score_check" CHECK (((score IS NULL) OR ((score >= (0)::numeric) AND (score <= (100)::numeric))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_start_ayah_check" CHECK (((start_ayah IS NULL) OR (start_ayah >= 1)));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_start_page_check" CHECK (((start_page IS NULL) OR ((start_page >= (1)::numeric) AND (start_page <= (604)::numeric))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_start_surah_check" CHECK (((start_surah >= 1) AND (start_surah <= 114)));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_surahs_count_check" CHECK ((surahs_count >= 0));
ALTER TABLE public."sessions" ADD CONSTRAINT "sessions_pkey" PRIMARY KEY (id);
ALTER TABLE public."sessions" ADD CONSTRAINT "sessions_status_check" CHECK ((status = ANY (ARRAY['planned'::text, 'open'::text, 'closed'::text, 'cancelled'::text])));
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_client_event_id_key" UNIQUE (client_event_id);
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_event_type_check" CHECK ((event_type = ANY (ARRAY['milestone_approved'::text, 'auto_extension'::text, 'manual_credit'::text, 'manual_debit'::text, 'pause'::text, 'resume'::text, 'notification_sent'::text, 'retry_required'::text, 'catch_up'::text, 'phase_started'::text, 'phase_completed'::text, 'phase_reopened'::text, 'phase_shortfall_carried'::text])));
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plan_health_daily" ADD CONSTRAINT "smart_plan_health_daily_health_check" CHECK ((health = ANY (ARRAY['blue'::text, 'green'::text, 'yellow'::text, 'red'::text, 'gray'::text])));
ALTER TABLE public."smart_plan_health_daily" ADD CONSTRAINT "smart_plan_health_daily_pkey" PRIMARY KEY (plan_id, student_id, day);
ALTER TABLE public."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_student_id_source_plan_id_period__key" UNIQUE (student_id, source_plan_id, period_month);
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_carry_shortfall_pages_check" CHECK ((carry_shortfall_pages >= (0)::numeric));
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_check" CHECK (((start_date_override IS NULL) OR (end_date_override IS NULL) OR (end_date_override >= start_date_override)));
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_phase_id_student_id_key" UNIQUE (phase_id, student_id);
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_status_check" CHECK ((status = ANY (ARRAY['not_started'::text, 'active'::text, 'completed'::text, 'skipped'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_check" CHECK ((end_date >= start_date));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_check1" CHECK (((goal_mode = 'open'::text) OR (COALESCE(target_pages, target_units, (0)::numeric) > (0)::numeric)));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_distribution_mode_check" CHECK ((distribution_mode = ANY (ARRAY['equal'::text, 'flexible'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_goal_mode_check" CHECK ((goal_mode = ANY (ARRAY['pages'::text, 'juz'::text, 'quran_range'::text, 'open'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_goal_unit_check" CHECK ((goal_unit = ANY (ARRAY['pages'::text, 'juz'::text, 'range'::text, 'open'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_phase_order_check" CHECK ((phase_order > 0));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_phase_type_check" CHECK ((phase_type = ANY (ARRAY['hifz'::text, 'sard'::text, 'tathbit'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_plan_id_phase_order_key" UNIQUE (plan_id, phase_order);
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_end_ayah_check" CHECK ((range_end_ayah > 0));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_end_page_check" CHECK (((range_end_page >= 1) AND (range_end_page <= 604)));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_end_surah_check" CHECK (((range_end_surah >= 1) AND (range_end_surah <= 114)));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_start_ayah_check" CHECK ((range_start_ayah > 0));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_start_page_check" CHECK (((range_start_page >= 1) AND (range_start_page <= 604)));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_start_surah_check" CHECK (((range_start_surah >= 1) AND (range_start_surah <= 114)));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_revision_check" CHECK ((revision > 0));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_schedule_weekdays_check" CHECK ((cardinality(schedule_weekdays) > 0));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_schedule_weekdays_check1" CHECK ((schedule_weekdays <@ ARRAY[(0)::smallint, (1)::smallint, (2)::smallint, (3)::smallint, (4)::smallint, (5)::smallint, (6)::smallint]));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_start_mode_check" CHECK ((start_mode = ANY (ARRAY['plan_start'::text, 'last_sard'::text, 'last_activity'::text, 'manual'::text, 'range_start'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_status_check" CHECK ((status = ANY (ARRAY['draft'::text, 'active'::text, 'completed'::text, 'archived'::text])));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_catch_up_weekday_check" CHECK (((catch_up_weekday IS NULL) OR ((catch_up_weekday >= 0) AND (catch_up_weekday <= 6))));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_check" CHECK ((end_date >= start_date));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_check2" CHECK ((((range_start_page IS NULL) AND (range_end_page IS NULL)) OR ((range_start_page IS NOT NULL) AND (range_end_page IS NOT NULL) AND (range_end_page >= range_start_page))));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_delay_alert_days_check" CHECK (((delay_alert_days >= 1) AND (delay_alert_days <= 30)));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_far_revision_pages_check" CHECK (((far_revision_pages >= (0)::numeric) AND (far_revision_pages <= (604)::numeric)));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_goal_unit_check" CHECK ((goal_unit = ANY (ARRAY['pages'::text, 'juz'::text, 'surah'::text, 'rub'::text, 'ayahs'::text])));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_max_daily_multiplier_check" CHECK (((max_daily_multiplier >= (1)::numeric) AND (max_daily_multiplier <= (3)::numeric)));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_milestone_mode_check" CHECK ((milestone_mode = ANY (ARRAY['none'::text, 'hizb'::text, 'juz'::text])));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_minimum_evaluation_check" CHECK ((minimum_evaluation = ANY (ARRAY['excellent'::text, 'very_good'::text, 'good'::text, 'repeat'::text])));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_near_revision_pages_check" CHECK (((near_revision_pages >= (0)::numeric) AND (near_revision_pages <= (30)::numeric)));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_plan_type_check" CHECK ((plan_type = ANY (ARRAY['hifz'::text, 'review'::text, 'sard'::text, 'tathbit'::text])));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_range_end_ayah_check" CHECK ((range_end_ayah > 0));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_range_end_page_check" CHECK (((range_end_page >= 1) AND (range_end_page <= 604)));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_range_end_surah_check" CHECK (((range_end_surah >= 1) AND (range_end_surah <= 114)));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_range_start_ayah_check" CHECK ((range_start_ayah > 0));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_range_start_page_check" CHECK (((range_start_page >= 1) AND (range_start_page <= 604)));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_range_start_surah_check" CHECK (((range_start_surah >= 1) AND (range_start_surah <= 114)));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_review_tier_check" CHECK ((review_tier = ANY (ARRAY['none'::text, 'near'::text, 'far'::text, 'both'::text])));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_revision_check" CHECK ((revision > 0));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_schedule_weekdays_check" CHECK ((cardinality(schedule_weekdays) > 0));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_schedule_weekdays_check1" CHECK ((schedule_weekdays <@ ARRAY[(0)::smallint, (1)::smallint, (2)::smallint, (3)::smallint, (4)::smallint, (5)::smallint, (6)::smallint]));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_scope_target_check" CHECK ((((scope_type = 'student'::text) AND (student_id IS NOT NULL) AND (category_id IS NULL)) OR ((scope_type = 'category'::text) AND (student_id IS NULL) AND (category_id IS NOT NULL)) OR ((scope_type = 'halaqa'::text) AND (student_id IS NULL) AND (category_id IS NULL))));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_scope_type_check" CHECK ((scope_type = ANY (ARRAY['student'::text, 'category'::text, 'halaqa'::text])));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_selected_juz_check" CHECK (halaqati_smallint_array_between(selected_juz, (1)::smallint, (30)::smallint));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_selected_rubs_check" CHECK (halaqati_smallint_array_between(selected_rubs, (1)::smallint, (240)::smallint));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_selected_surahs_check" CHECK (halaqati_smallint_array_between(selected_surahs, (1)::smallint, (114)::smallint));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_status_check" CHECK ((status = ANY (ARRAY['draft'::text, 'active'::text, 'paused'::text, 'completed'::text, 'archived'::text])));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_target_pages_check" CHECK ((target_pages > (0)::numeric));
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_target_units_check" CHECK ((target_units > (0)::numeric));
ALTER TABLE public."student_badge_awards" ADD CONSTRAINT "student_badge_awards_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_badge_awards" ADD CONSTRAINT "student_badge_awards_student_id_badge_code_period_month_key" UNIQUE (student_id, badge_code, period_month);
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_age_range" CHECK (((min_age IS NULL) OR (max_age IS NULL) OR (max_age >= min_age)));
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_halaqa_name_key" UNIQUE (halaqa_id, name);
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_max_age_check" CHECK (((max_age IS NULL) OR ((max_age >= 0) AND (max_age <= 100))));
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_min_age_check" CHECK (((min_age IS NULL) OR ((min_age >= 0) AND (min_age <= 100))));
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_behavior_score_check" CHECK (((behavior_score IS NULL) OR ((behavior_score >= 1) AND (behavior_score <= 5))));
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_session_id_student_id_key" UNIQUE (session_id, student_id);
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_from_juz_check" CHECK (((from_juz >= 1) AND (from_juz <= 30)));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_kind_check" CHECK ((kind = ANY (ARRAY['juz'::text, 'juz_range'::text, 'range'::text])));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_mode_check" CHECK ((mode = ANY (ARRAY['hifz'::text, 'tajweed'::text, 'hifz_tajweed'::text, 'sard'::text])));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_score_check" CHECK (((score >= (0)::numeric) AND (score <= (100)::numeric)));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_scoring_check" CHECK ((scoring = ANY (ARRAY['deduction'::text, 'questions'::text])));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_to_juz_check" CHECK (((to_juz >= 1) AND (to_juz <= 30)));
ALTER TABLE public."student_goals" ADD CONSTRAINT "student_goals_check" CHECK ((period_end >= period_start));
ALTER TABLE public."student_goals" ADD CONSTRAINT "student_goals_expected_session_days_check" CHECK (((expected_session_days >= 1) AND (expected_session_days <= 31)));
ALTER TABLE public."student_goals" ADD CONSTRAINT "student_goals_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_guardians" ADD CONSTRAINT "student_guardians_pkey" PRIMARY KEY (student_id, guardian_id);
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_dates_check" CHECK (((ended_at IS NULL) OR (ended_at >= joined_at)));
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_status_check" CHECK ((status = ANY (ARRAY['candidate'::text, 'active'::text, 'completed'::text, 'withdrawn'::text, 'suspended'::text])));
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_student_id_halaqa_id_key" UNIQUE (student_id, halaqa_id);
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_type_check" CHECK ((membership_type = ANY (ARRAY['participant'::text, 'candidate'::text, 'assistant'::text])));
ALTER TABLE public."student_points" ADD CONSTRAINT "student_points_pkey" PRIMARY KEY (id);
ALTER TABLE public."students" ADD CONSTRAINT "students_gender_check" CHECK (((gender IS NULL) OR (gender = ANY (ARRAY['male'::text, 'female'::text]))));
ALTER TABLE public."students" ADD CONSTRAINT "students_photo_chk" CHECK (((photo_path IS NULL) OR (photo_path = ''::text) OR ((photo_path ~ '^data:image/(jpeg|png|webp);base64,'::text) AND (octet_length(photo_path) <= 140000)) OR ((photo_path !~ '^data:'::text) AND (octet_length(photo_path) <= 300))));
ALTER TABLE public."students" ADD CONSTRAINT "students_pkey" PRIMARY KEY (id);
ALTER TABLE public."students" ADD CONSTRAINT "students_status_check" CHECK ((status = ANY (ARRAY['active'::text, 'inactive'::text, 'suspended'::text, 'withdrawn'::text])));
ALTER TABLE public."students" ADD CONSTRAINT "students_track_code_check" CHECK (((track_code IS NULL) OR (track_code = ANY (ARRAY['general_hifz'::text, 'tathbit'::text]))));
ALTER TABLE public."students" ADD CONSTRAINT "students_user_id_key" UNIQUE (user_id);
ALTER TABLE public."announcements" ADD CONSTRAINT "announcements_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."announcements" ADD CONSTRAINT "announcements_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_recorded_by_fkey" FOREIGN KEY (recorded_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE;
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."centers" ADD CONSTRAINT "centers_association_id_fkey" FOREIGN KEY (association_id) REFERENCES associations(id);
ALTER TABLE public."centers" ADD CONSTRAINT "centers_manager_id_fkey" FOREIGN KEY (manager_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_certificate_id_fkey" FOREIGN KEY (certificate_id) REFERENCES certificates(id) ON DELETE CASCADE;
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_current_revision_id_fkey" FOREIGN KEY (current_revision_id) REFERENCES certificate_revisions(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_issued_by_fkey" FOREIGN KEY (issued_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_parent_certificate_id_fkey" FOREIGN KEY (parent_certificate_id) REFERENCES certificates(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_source_phase_id_fkey" FOREIGN KEY (source_phase_id) REFERENCES smart_plan_phases(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_source_plan_id_fkey" FOREIGN KEY (source_plan_id) REFERENCES smart_plans(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE RESTRICT;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_template_id_fkey" FOREIGN KEY (template_id) REFERENCES certificate_templates(id) ON DELETE SET NULL;
ALTER TABLE public."exam_examiners" ADD CONSTRAINT "exam_examiners_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."exam_examiners" ADD CONSTRAINT "exam_examiners_user_id_fkey" FOREIGN KEY (user_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."guardian_link_requests" ADD CONSTRAINT "guardian_link_requests_admin_id_fkey" FOREIGN KEY (admin_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."guardian_link_requests" ADD CONSTRAINT "guardian_link_requests_guardian_id_fkey" FOREIGN KEY (guardian_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."guardian_link_requests" ADD CONSTRAINT "guardian_link_requests_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."guardian_link_requests" ADD CONSTRAINT "guardian_link_requests_teacher_id_fkey" FOREIGN KEY (teacher_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_supervisor_id_fkey" FOREIGN KEY (supervisor_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."halaqa_teachers" ADD CONSTRAINT "halaqa_teachers_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."halaqa_teachers" ADD CONSTRAINT "halaqa_teachers_teacher_id_fkey" FOREIGN KEY (teacher_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_association_id_fkey" FOREIGN KEY (association_id) REFERENCES associations(id);
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_center_id_fkey" FOREIGN KEY (center_id) REFERENCES centers(id) ON DELETE SET NULL;
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_supervisor_id_fkey" FOREIGN KEY (supervisor_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_category_id_fkey" FOREIGN KEY (category_id) REFERENCES student_categories(id) ON DELETE SET NULL;
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."monthly_comments" ADD CONSTRAINT "monthly_comments_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."monthly_comments" ADD CONSTRAINT "monthly_comments_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_recipient_id_fkey" FOREIGN KEY (recipient_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_sender_id_fkey" FOREIGN KEY (sender_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_approved_by_fkey" FOREIGN KEY (approved_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_association_id_fkey" FOREIGN KEY (association_id) REFERENCES associations(id);
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_id_fkey" FOREIGN KEY (id) REFERENCES auth.users(id) ON DELETE CASCADE;
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_phase_id_fkey" FOREIGN KEY (phase_id) REFERENCES smart_plan_phases(id) ON DELETE SET NULL;
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_plan_id_fkey" FOREIGN KEY (plan_id) REFERENCES smart_plans(id) ON DELETE SET NULL;
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE;
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."sessions" ADD CONSTRAINT "sessions_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."sessions" ADD CONSTRAINT "sessions_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE RESTRICT;
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_phase_id_fkey" FOREIGN KEY (phase_id) REFERENCES smart_plan_phases(id) ON DELETE SET NULL;
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_plan_id_fkey" FOREIGN KEY (plan_id) REFERENCES smart_plans(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plan_health_daily" ADD CONSTRAINT "smart_plan_health_daily_plan_id_fkey" FOREIGN KEY (plan_id) REFERENCES smart_plans(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plan_health_daily" ADD CONSTRAINT "smart_plan_health_daily_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_source_plan_id_fkey" FOREIGN KEY (source_plan_id) REFERENCES smart_plans(id) ON DELETE SET NULL;
ALTER TABLE public."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_phase_id_fkey" FOREIGN KEY (phase_id) REFERENCES smart_plan_phases(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_updated_by_fkey" FOREIGN KEY (updated_by) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE RESTRICT;
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_plan_id_fkey" FOREIGN KEY (plan_id) REFERENCES smart_plans(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_category_id_fkey" FOREIGN KEY (category_id) REFERENCES student_categories(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE RESTRICT;
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_parent_plan_id_fkey" FOREIGN KEY (parent_plan_id) REFERENCES smart_plans(id) ON DELETE SET NULL;
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_badge_awards" ADD CONSTRAINT "student_badge_awards_badge_code_fkey" FOREIGN KEY (badge_code) REFERENCES achievement_badge_definitions(code) ON DELETE RESTRICT;
ALTER TABLE public."student_badge_awards" ADD CONSTRAINT "student_badge_awards_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id);
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE;
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_examiner_id_fkey" FOREIGN KEY (examiner_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE SET NULL;
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_goals" ADD CONSTRAINT "student_goals_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."student_goals" ADD CONSTRAINT "student_goals_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_guardians" ADD CONSTRAINT "student_guardians_guardian_id_fkey" FOREIGN KEY (guardian_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."student_guardians" ADD CONSTRAINT "student_guardians_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_points" ADD CONSTRAINT "student_points_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."student_points" ADD CONSTRAINT "student_points_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."students" ADD CONSTRAINT "students_association_id_fkey" FOREIGN KEY (association_id) REFERENCES associations(id);
ALTER TABLE public."students" ADD CONSTRAINT "students_category_id_fkey" FOREIGN KEY (category_id) REFERENCES student_categories(id) ON DELETE SET NULL;
ALTER TABLE public."students" ADD CONSTRAINT "students_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE RESTRICT;
ALTER TABLE public."students" ADD CONSTRAINT "students_primary_teacher_id_fkey" FOREIGN KEY (primary_teacher_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."students" ADD CONSTRAINT "students_user_id_fkey" FOREIGN KEY (user_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."students" ADD CONSTRAINT "students_withdrawn_by_fkey" FOREIGN KEY (withdrawn_by) REFERENCES profiles(id);
CREATE TRIGGER rc66_stamp_association BEFORE INSERT ON public.halaqas FOR EACH ROW EXECUTE FUNCTION stamp_association();
CREATE TRIGGER rc90_halaqa_assoc BEFORE INSERT OR UPDATE OF center_id, association_id ON public.halaqas FOR EACH ROW EXECUTE FUNCTION rc90_halaqa_assoc();
CREATE TRIGGER rc90_halaqa_assoc_students AFTER UPDATE OF association_id ON public.halaqas FOR EACH ROW EXECUTE FUNCTION rc90_halaqa_assoc_students();
CREATE TRIGGER rc66_stamp_association BEFORE INSERT ON public.profiles FOR EACH ROW EXECUTE FUNCTION stamp_association();
CREATE TRIGGER rc66_stamp_association BEFORE INSERT ON public.students FOR EACH ROW EXECUTE FUNCTION stamp_association();
CREATE TRIGGER rc90_student_assoc BEFORE INSERT OR UPDATE OF halaqa_id ON public.students FOR EACH ROW EXECUTE FUNCTION rc90_student_assoc();
ALTER TABLE public."announcements" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."associations" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."attendance_records" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."centers" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."certificate_revisions" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."certificates" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."exam_examiners" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."guardian_link_requests" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."halaqa_supervisors" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."halaqa_teachers" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."halaqas" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."monthly_awards" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."monthly_comments" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."notifications" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."profiles" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."recitation_entries" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."sessions" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."smart_plan_events" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."smart_plan_health_daily" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."smart_plan_month_archives" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."smart_plan_phase_states" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."smart_plan_phases" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."smart_plans" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."student_badge_awards" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."student_categories" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."student_daily_notes" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."student_exams" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."student_goals" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."student_guardians" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."student_halaqa_memberships" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."student_points" ENABLE ROW LEVEL SECURITY;
ALTER TABLE public."students" ENABLE ROW LEVEL SECURITY;
CREATE POLICY "announcements_manage" ON public."announcements" AS PERMISSIVE FOR ALL TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR ((halaqa_id IS NOT NULL) AND can_manage_halaqa(halaqa_id)))) WITH CHECK ((( SELECT is_admin() AS is_admin) OR ((halaqa_id IS NOT NULL) AND can_manage_halaqa(halaqa_id))));
CREATE POLICY "announcements_select" ON public."announcements" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((((halaqa_id IS NULL) OR can_access_halaqa(halaqa_id)) AND (publish_at <= now()) AND ((expires_at IS NULL) OR (expires_at >= now())) AND ((audience = 'all'::announcement_audience) OR ((audience = 'teachers'::announcement_audience) AND ("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role, 'teacher'::app_role]))) OR ((audience = 'guardians'::announcement_audience) AND ("current_role"() = 'guardian'::app_role)) OR ((audience = 'students'::announcement_audience) AND ("current_role"() = 'student'::app_role)))));
CREATE POLICY "rc66_assoc_isolation" ON public."announcements" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."announcements" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."announcements" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."announcements" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "assoc_owner_write" ON public."associations" AS PERMISSIVE FOR ALL TO "authenticated" USING (( SELECT is_platform_owner() AS is_platform_owner)) WITH CHECK (( SELECT is_platform_owner() AS is_platform_owner));
CREATE POLICY "assoc_read" ON public."associations" AS PERMISSIVE FOR SELECT TO "authenticated" USING (((id = ( SELECT my_association() AS my_association)) OR ( SELECT is_platform_owner() AS is_platform_owner)));
CREATE POLICY "a12_operational_actor" ON public."attendance_records" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "attendance_delete" ON public."attendance_records" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = attendance_records.session_id) AND can_manage_halaqa(s.halaqa_id)))));
CREATE POLICY "attendance_insert" ON public."attendance_records" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK ((can_access_student(student_id) AND (EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = attendance_records.session_id) AND can_manage_halaqa(s.halaqa_id))))));
CREATE POLICY "attendance_select" ON public."attendance_records" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_access_student(student_id));
CREATE POLICY "attendance_update" ON public."attendance_records" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = attendance_records.session_id) AND can_manage_halaqa(s.halaqa_id)))));
CREATE POLICY "phase4_record_delete_scope" ON public."attendance_records" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true));
CREATE POLICY "phase4_record_insert_scope" ON public."attendance_records" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));
CREATE POLICY "phase4_record_read_scope" ON public."attendance_records" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, false));
CREATE POLICY "phase4_record_update_scope" ON public."attendance_records" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true)) WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));
CREATE POLICY "rc18_guardian_attendance_privacy" ON public."attendance_records" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation" ON public."attendance_records" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."attendance_records" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."attendance_records" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."attendance_records" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "centers_admin_write" ON public."centers" AS PERMISSIVE FOR ALL TO "authenticated" USING ((( SELECT is_admin() AS is_admin) AND ((association_id = ( SELECT my_association() AS my_association)) OR ( SELECT is_platform_owner() AS is_platform_owner)))) WITH CHECK ((( SELECT is_admin() AS is_admin) AND ((association_id = ( SELECT my_association() AS my_association)) OR ( SELECT is_platform_owner() AS is_platform_owner))));
CREATE POLICY "centers_read" ON public."centers" AS PERMISSIVE FOR SELECT TO "public" USING ((( SELECT is_platform_owner() AS is_platform_owner) OR ((association_id IS NOT NULL) AND (association_id = ( SELECT my_association() AS my_association))) OR (manager_id = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
   FROM halaqas h
  WHERE ((h.center_id = centers.id) AND can_access_halaqa(h.id))))));
CREATE POLICY "rc66_assoc_isolation" ON public."centers" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(association_id)) WITH CHECK (assoc_ok(association_id));
CREATE POLICY "rc66_assoc_write_del" ON public."centers" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(association_id));
CREATE POLICY "rc66_assoc_write_ins" ON public."centers" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(association_id));
CREATE POLICY "rc66_assoc_write_upd" ON public."centers" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(association_id)) WITH CHECK (assoc_writable(association_id));
CREATE POLICY "certificate_revisions_read" ON public."certificate_revisions" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM certificates c
  WHERE ((c.id = certificate_revisions.certificate_id) AND (( SELECT is_admin() AS is_admin) OR (c.created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
           FROM halaqa_teachers ht
          WHERE ((ht.halaqa_id = c.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM halaqa_supervisors hs
          WHERE ((hs.halaqa_id = c.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))) OR ((c.status = 'issued'::text) AND (EXISTS ( SELECT 1
           FROM student_guardians sg
          WHERE ((sg.student_id = c.student_id) AND (sg.guardian_id = ( SELECT auth.uid() AS uid)))))))))));
CREATE POLICY "contest_v2_revision_privacy" ON public."certificate_revisions" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (competition_v2_private.certificate_read_allowed(certificate_id));
CREATE POLICY "rc66_assoc_isolation" ON public."certificate_revisions" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."certificate_revisions" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."certificate_revisions" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."certificate_revisions" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by))));
CREATE POLICY "certificates_manage_access" ON public."certificates" AS PERMISSIVE FOR ALL TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = certificates.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = certificates.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))))) WITH CHECK ((( SELECT is_admin() AS is_admin) OR (created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = certificates.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = certificates.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid)))))));
CREATE POLICY "certificates_select_access" ON public."certificates" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = certificates.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = certificates.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))) OR ((status = 'issued'::text) AND (EXISTS ( SELECT 1
   FROM student_guardians sg
  WHERE ((sg.student_id = certificates.student_id) AND (sg.guardian_id = ( SELECT auth.uid() AS uid))))))));
CREATE POLICY "contest_v2_certificate_privacy" ON public."certificates" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (competition_v2_private.certificate_read_allowed(id));
CREATE POLICY "rc66_assoc_isolation" ON public."certificates" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."certificates" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."certificates" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."certificates" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "exam_examiners_admin_write" ON public."exam_examiners" AS PERMISSIVE FOR ALL TO "authenticated" USING (( SELECT is_admin() AS is_admin)) WITH CHECK (( SELECT is_admin() AS is_admin));
CREATE POLICY "exam_examiners_read" ON public."exam_examiners" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (user_id = ( SELECT auth.uid() AS uid))));
CREATE POLICY "rc66_assoc_isolation" ON public."exam_examiners" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(user_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(user_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."exam_examiners" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(user_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."exam_examiners" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(user_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."exam_examiners" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(user_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(user_id))));
CREATE POLICY "rc42_link_requests_read" ON public."guardian_link_requests" AS PERMISSIVE FOR SELECT TO "authenticated" USING (((guardian_id = ( SELECT auth.uid() AS uid)) OR ( SELECT is_admin() AS is_admin)));
CREATE POLICY "rc66_assoc_isolation" ON public."guardian_link_requests" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."guardian_link_requests" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."guardian_link_requests" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."guardian_link_requests" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "halaqa_supervisors_delete" ON public."halaqa_supervisors" AS PERMISSIVE FOR DELETE TO "authenticated" USING (( SELECT is_admin() AS is_admin));
CREATE POLICY "halaqa_supervisors_insert" ON public."halaqa_supervisors" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (( SELECT is_admin() AS is_admin));
CREATE POLICY "halaqa_supervisors_select" ON public."halaqa_supervisors" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (supervisor_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR is_halaqa_teacher(halaqa_id)));
CREATE POLICY "rc66_assoc_isolation" ON public."halaqa_supervisors" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."halaqa_supervisors" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."halaqa_supervisors" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."halaqa_supervisors" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "halaqa_teachers_delete" ON public."halaqa_teachers" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id)));
CREATE POLICY "halaqa_teachers_insert" ON public."halaqa_teachers" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id)));
CREATE POLICY "halaqa_teachers_select" ON public."halaqa_teachers" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_access_halaqa(halaqa_id));
CREATE POLICY "halaqa_teachers_update" ON public."halaqa_teachers" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id)));
CREATE POLICY "rc66_assoc_isolation" ON public."halaqa_teachers" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."halaqa_teachers" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."halaqa_teachers" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."halaqa_teachers" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id))));
CREATE POLICY "halaqas_delete" ON public."halaqas" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(id)));
CREATE POLICY "halaqas_insert" ON public."halaqas" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK ((("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role])) AND (( SELECT is_admin() AS is_admin) OR (supervisor_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)))));
CREATE POLICY "halaqas_select" ON public."halaqas" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((is_platform_owner() OR (is_admin() AND (association_id IS NOT NULL) AND (association_id = my_association())) OR ((("current_role"())::text = 'supervisor'::text) AND (supervisor_id = ( SELECT auth.uid() AS uid))) OR can_access_halaqa(id)));
CREATE POLICY "halaqas_update" ON public."halaqas" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(id))) WITH CHECK ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(id)));
CREATE POLICY "rc66_assoc_isolation" ON public."halaqas" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_write_del" ON public."halaqas" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_write_ins" ON public."halaqas" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_write_upd" ON public."halaqas" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(association_id))) WITH CHECK (assoc_writable(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_isolation" ON public."monthly_awards" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."monthly_awards" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."monthly_awards" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."monthly_awards" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "monthly_manage" ON public."monthly_comments" AS PERMISSIVE FOR ALL TO "authenticated" USING ((can_access_student(student_id) AND ("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role, 'teacher'::app_role])))) WITH CHECK ((can_access_student(student_id) AND ("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role, 'teacher'::app_role]))));
CREATE POLICY "monthly_select" ON public."monthly_comments" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_access_student(student_id));
CREATE POLICY "rc66_assoc_isolation" ON public."monthly_comments" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."monthly_comments" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."monthly_comments" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."monthly_comments" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "contest_v2_notice_privacy" ON public."notifications" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (((COALESCE(source_key, ''::text) !~~ 'contest_v2:%'::text) OR (recipient_id = auth.uid())));
CREATE POLICY "notifications_select_access" ON public."notifications" AS PERMISSIVE FOR SELECT TO "authenticated" USING (((recipient_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR ( SELECT is_admin() AS is_admin) OR ((sender_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) AND ("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role])))));
CREATE POLICY "notifications_update_read_own" ON public."notifications" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((recipient_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid))) WITH CHECK ((recipient_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)));
CREATE POLICY "rc66_assoc_isolation" ON public."notifications" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."notifications" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."notifications" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."notifications" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "profiles_select" ON public."profiles" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_view_profile(id));
CREATE POLICY "profiles_update" ON public."profiles" AS PERMISSIVE FOR UPDATE TO "authenticated" USING (((id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR ( SELECT is_admin() AS is_admin))) WITH CHECK (((id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR ( SELECT is_admin() AS is_admin)));
CREATE POLICY "rc66_assoc_isolation" ON public."profiles" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_write_del" ON public."profiles" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_write_ins" ON public."profiles" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_write_upd" ON public."profiles" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(association_id))) WITH CHECK (assoc_writable(COALESCE(association_id)));
CREATE POLICY "a12_operational_actor" ON public."recitation_entries" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "phase4_record_delete_scope" ON public."recitation_entries" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true));
CREATE POLICY "phase4_record_insert_scope" ON public."recitation_entries" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));
CREATE POLICY "phase4_record_read_scope" ON public."recitation_entries" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, false));
CREATE POLICY "phase4_record_update_scope" ON public."recitation_entries" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true)) WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));
CREATE POLICY "rc18_guardian_recitations_privacy" ON public."recitation_entries" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation" ON public."recitation_entries" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."recitation_entries" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."recitation_entries" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."recitation_entries" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "recitation_delete" ON public."recitation_entries" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = recitation_entries.session_id) AND can_manage_halaqa(s.halaqa_id)))));
CREATE POLICY "recitation_insert" ON public."recitation_entries" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK ((can_access_student(student_id) AND (EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = recitation_entries.session_id) AND can_manage_halaqa(s.halaqa_id))))));
CREATE POLICY "recitation_select" ON public."recitation_entries" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR can_access_student(student_id)));
CREATE POLICY "recitation_update" ON public."recitation_entries" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = recitation_entries.session_id) AND can_manage_halaqa(s.halaqa_id)))));
CREATE POLICY "a12_operational_actor" ON public."sessions" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "phase4_sessions_delete_scope" ON public."sessions" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (can_manage_halaqa(halaqa_id));
CREATE POLICY "phase4_sessions_insert_scope" ON public."sessions" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY "phase4_sessions_read_scope" ON public."sessions" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (can_access_halaqa(halaqa_id));
CREATE POLICY "phase4_sessions_write_scope" ON public."sessions" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (can_manage_halaqa(halaqa_id)) WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY "rc66_assoc_isolation" ON public."sessions" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(assoc_of_halaqa(halaqa_id))) WITH CHECK (assoc_ok(assoc_of_halaqa(halaqa_id)));
CREATE POLICY "rc66_assoc_write_del" ON public."sessions" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(assoc_of_halaqa(halaqa_id)));
CREATE POLICY "rc66_assoc_write_ins" ON public."sessions" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(assoc_of_halaqa(halaqa_id)));
CREATE POLICY "rc66_assoc_write_upd" ON public."sessions" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(assoc_of_halaqa(halaqa_id))) WITH CHECK (assoc_writable(assoc_of_halaqa(halaqa_id)));
CREATE POLICY "sessions_delete" ON public."sessions" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id) OR (is_halaqa_teacher(halaqa_id) AND (created_by = ( SELECT ( SELECT auth.uid() AS uid) AS uid)))));
CREATE POLICY "sessions_insert" ON public."sessions" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY "sessions_select" ON public."sessions" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR can_access_halaqa(halaqa_id)));
CREATE POLICY "sessions_update" ON public."sessions" AS PERMISSIVE FOR UPDATE TO "authenticated" USING (can_manage_halaqa(halaqa_id));
CREATE POLICY "a12_operational_actor" ON public."smart_plan_events" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "rc18_guardian_plan_events_privacy" ON public."smart_plan_events" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation" ON public."smart_plan_events" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."smart_plan_events" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."smart_plan_events" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."smart_plan_events" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "smart_plan_events_insert_manage" ON public."smart_plan_events" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (((created_by = ( SELECT auth.uid() AS uid)) AND (EXISTS ( SELECT 1
   FROM (smart_plans sp
     JOIN students s ON (((s.id = smart_plan_events.student_id) AND (s.halaqa_id = sp.halaqa_id))))
  WHERE ((sp.id = smart_plan_events.plan_id) AND ((sp.student_id IS NULL) OR (sp.student_id = smart_plan_events.student_id)) AND (( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
           FROM halaqa_teachers ht
          WHERE ((ht.halaqa_id = sp.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM halaqa_supervisors hs
          WHERE ((hs.halaqa_id = sp.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid)))))))))));
CREATE POLICY "smart_plan_events_select_access" ON public."smart_plan_events" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM smart_plans sp
  WHERE (sp.id = smart_plan_events.plan_id))));
CREATE POLICY "rc19_health_select" ON public."smart_plan_health_daily" AS PERMISSIVE FOR SELECT TO "authenticated" USING (rc18_can_view_student(student_id));
CREATE POLICY "rc66_assoc_isolation" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));
CREATE POLICY "a12_operational_actor" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "rc18_month_archive_select" ON public."smart_plan_month_archives" AS PERMISSIVE FOR SELECT TO "authenticated" USING (rc18_can_view_student(student_id));
CREATE POLICY "rc66_assoc_isolation" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_ins" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "a12_operational_actor" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "rc18_guardian_phase_states_privacy" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "smart_plan_phase_states_manage_access" ON public."smart_plan_phase_states" AS PERMISSIVE FOR ALL TO "authenticated" USING (rc2750_can_manage_plan_phase(phase_id)) WITH CHECK (rc2750_can_manage_plan_phase(phase_id));
CREATE POLICY "smart_plan_phase_states_select_access" ON public."smart_plan_phase_states" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM student_guardians sg
  WHERE ((sg.student_id = smart_plan_phase_states.student_id) AND (sg.guardian_id = ( SELECT auth.uid() AS uid))))));
CREATE POLICY "a12_operational_actor" ON public."smart_plan_phases" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "rc66_assoc_isolation" ON public."smart_plan_phases" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."smart_plan_phases" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."smart_plan_phases" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."smart_plan_phases" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "smart_plan_phases_manage_access" ON public."smart_plan_phases" AS PERMISSIVE FOR ALL TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM smart_plans sp
  WHERE ((sp.id = smart_plan_phases.plan_id) AND (( SELECT is_admin() AS is_admin) OR (sp.created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
           FROM halaqa_teachers ht
          WHERE ((ht.halaqa_id = sp.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM halaqa_supervisors hs
          WHERE ((hs.halaqa_id = sp.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid)))))))))) WITH CHECK ((EXISTS ( SELECT 1
   FROM smart_plans sp
  WHERE ((sp.id = smart_plan_phases.plan_id) AND (( SELECT is_admin() AS is_admin) OR (sp.created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
           FROM halaqa_teachers ht
          WHERE ((ht.halaqa_id = sp.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM halaqa_supervisors hs
          WHERE ((hs.halaqa_id = sp.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))))))));
CREATE POLICY "smart_plan_phases_select_access" ON public."smart_plan_phases" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM smart_plans sp
  WHERE ((sp.id = smart_plan_phases.plan_id) AND (( SELECT is_admin() AS is_admin) OR (sp.created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
           FROM halaqa_teachers ht
          WHERE ((ht.halaqa_id = sp.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM halaqa_supervisors hs
          WHERE ((hs.halaqa_id = sp.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM (students s
             JOIN student_guardians sg ON ((sg.student_id = s.id)))
          WHERE ((sg.guardian_id = ( SELECT auth.uid() AS uid)) AND (s.halaqa_id = sp.halaqa_id) AND ((sp.student_id IS NULL) OR (sp.student_id = s.id))))))))));
CREATE POLICY "a12_operational_actor" ON public."smart_plans" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "rc66_assoc_isolation" ON public."smart_plans" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."smart_plans" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."smart_plans" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."smart_plans" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "smart_plans_delete_manage" ON public."smart_plans" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid)))))));
CREATE POLICY "smart_plans_insert_manage" ON public."smart_plans" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (((created_by = ( SELECT auth.uid() AS uid)) AND (( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))))));
CREATE POLICY "smart_plans_select_access" ON public."smart_plans" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM (students s
     JOIN student_guardians sg ON ((sg.student_id = s.id)))
  WHERE ((sg.guardian_id = ( SELECT auth.uid() AS uid)) AND (s.halaqa_id = smart_plans.halaqa_id) AND ((smart_plans.scope_type = 'halaqa'::text) OR ((smart_plans.scope_type = 'category'::text) AND (smart_plans.category_id = s.category_id)) OR ((smart_plans.scope_type = 'student'::text) AND (smart_plans.student_id = s.id))))))));
CREATE POLICY "smart_plans_update_manage" ON public."smart_plans" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))))) WITH CHECK ((( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid)))))));
CREATE POLICY "rc18_badge_awards_read" ON public."student_badge_awards" AS PERMISSIVE FOR SELECT TO "authenticated" USING (rc18_can_view_student(student_id));
CREATE POLICY "rc66_assoc_isolation" ON public."student_badge_awards" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."student_badge_awards" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."student_badge_awards" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."student_badge_awards" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation" ON public."student_categories" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."student_categories" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."student_categories" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."student_categories" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "student_categories_delete" ON public."student_categories" AS PERMISSIVE FOR DELETE TO "public" USING (can_manage_halaqa(halaqa_id));
CREATE POLICY "student_categories_insert" ON public."student_categories" AS PERMISSIVE FOR INSERT TO "public" WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY "student_categories_select" ON public."student_categories" AS PERMISSIVE FOR SELECT TO "public" USING (can_access_halaqa(halaqa_id));
CREATE POLICY "student_categories_update" ON public."student_categories" AS PERMISSIVE FOR UPDATE TO "public" USING (can_manage_halaqa(halaqa_id)) WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY "notes_delete" ON public."student_daily_notes" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = student_daily_notes.session_id) AND can_manage_halaqa(s.halaqa_id)))));
CREATE POLICY "notes_insert" ON public."student_daily_notes" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK ((can_access_student(student_id) AND (EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = student_daily_notes.session_id) AND can_manage_halaqa(s.halaqa_id))))));
CREATE POLICY "notes_select" ON public."student_daily_notes" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((can_access_student(student_id) AND (parent_visible OR ("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role, 'teacher'::app_role])))));
CREATE POLICY "notes_update" ON public."student_daily_notes" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = student_daily_notes.session_id) AND can_manage_halaqa(s.halaqa_id)))));
CREATE POLICY "phase4_record_delete_scope" ON public."student_daily_notes" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true));
CREATE POLICY "phase4_record_insert_scope" ON public."student_daily_notes" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));
CREATE POLICY "phase4_record_read_scope" ON public."student_daily_notes" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, false));
CREATE POLICY "phase4_record_update_scope" ON public."student_daily_notes" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true)) WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));
CREATE POLICY "rc66_assoc_isolation" ON public."student_daily_notes" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."student_daily_notes" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."student_daily_notes" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."student_daily_notes" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation" ON public."student_exams" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."student_exams" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."student_exams" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."student_exams" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));
CREATE POLICY "student_exams_delete" ON public."student_exams" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (examiner_id = ( SELECT auth.uid() AS uid))));
CREATE POLICY "student_exams_insert" ON public."student_exams" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (((examiner_id = ( SELECT auth.uid() AS uid)) AND (( SELECT is_admin() AS is_admin) OR ((halaqa_id IS NOT NULL) AND can_manage_halaqa(halaqa_id)) OR (EXISTS ( SELECT 1
   FROM exam_examiners e
  WHERE ((e.user_id = ( SELECT auth.uid() AS uid)) AND e.active AND ((e.halaqa_id IS NULL) OR (e.halaqa_id = student_exams.halaqa_id))))))));
CREATE POLICY "student_exams_select" ON public."student_exams" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((can_access_student(student_id) OR (examiner_id = ( SELECT auth.uid() AS uid))));
CREATE POLICY "student_exams_update" ON public."student_exams" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (examiner_id = ( SELECT auth.uid() AS uid)))) WITH CHECK ((( SELECT is_admin() AS is_admin) OR (examiner_id = ( SELECT auth.uid() AS uid))));
CREATE POLICY "goals_manage" ON public."student_goals" AS PERMISSIVE FOR ALL TO "authenticated" USING ((can_access_student(student_id) AND ("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role, 'teacher'::app_role])))) WITH CHECK ((can_access_student(student_id) AND ("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role, 'teacher'::app_role]))));
CREATE POLICY "goals_select" ON public."student_goals" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_access_student(student_id));
CREATE POLICY "rc66_assoc_isolation" ON public."student_goals" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."student_goals" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."student_goals" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."student_goals" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "a12_operational_actor" ON public."student_guardians" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "guardians_delete" ON public."student_guardians" AS PERMISSIVE FOR DELETE TO "authenticated" USING (can_administer_student(student_id));
CREATE POLICY "guardians_insert" ON public."student_guardians" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (can_administer_student(student_id));
CREATE POLICY "guardians_select" ON public."student_guardians" AS PERMISSIVE FOR SELECT TO "authenticated" USING (((guardian_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR can_access_student(student_id)));
CREATE POLICY "guardians_update" ON public."student_guardians" AS PERMISSIVE FOR UPDATE TO "authenticated" USING (can_administer_student(student_id));
CREATE POLICY "rc66_assoc_isolation" ON public."student_guardians" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."student_guardians" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."student_guardians" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."student_guardians" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "a12_operational_actor" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "rc66_assoc_isolation" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_del" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_ins" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_write_upd" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "student_halaqa_memberships_delete" ON public."student_halaqa_memberships" AS PERMISSIVE FOR DELETE TO "authenticated" USING (can_manage_halaqa(halaqa_id));
CREATE POLICY "student_halaqa_memberships_insert" ON public."student_halaqa_memberships" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (rc21_can_manage_membership(student_id, halaqa_id));
CREATE POLICY "student_halaqa_memberships_select" ON public."student_halaqa_memberships" AS PERMISSIVE FOR SELECT TO "authenticated" USING (rc21_can_view_membership(student_id, halaqa_id));
CREATE POLICY "student_halaqa_memberships_update" ON public."student_halaqa_memberships" AS PERMISSIVE FOR UPDATE TO "authenticated" USING (rc21_can_manage_membership(student_id, halaqa_id)) WITH CHECK (rc21_can_manage_membership(student_id, halaqa_id));
CREATE POLICY "points_manage" ON public."student_points" AS PERMISSIVE FOR ALL TO "authenticated" USING ((can_access_student(student_id) AND ("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role, 'teacher'::app_role])))) WITH CHECK ((can_access_student(student_id) AND ("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role, 'teacher'::app_role]))));
CREATE POLICY "points_select" ON public."student_points" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_access_student(student_id));
CREATE POLICY "rc66_assoc_isolation" ON public."student_points" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_del" ON public."student_points" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_ins" ON public."student_points" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_write_upd" ON public."student_points" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "a12_operational_actor" ON public."students" AS RESTRICTIVE FOR ALL TO "authenticated" USING ((( SELECT "current_role"() AS "current_role") IS NOT NULL)) WITH CHECK ((( SELECT "current_role"() AS "current_role") IS NOT NULL));
CREATE POLICY "phase4_students_delete_scope" ON public."students" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (can_manage_halaqa(halaqa_id));
CREATE POLICY "phase4_students_insert_scope" ON public."students" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY "phase4_students_read_scope" ON public."students" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((can_manage_halaqa(halaqa_id) OR halaqati_scope_private.may_read_student(id)));
CREATE POLICY "phase4_students_update_scope" ON public."students" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (can_manage_halaqa(halaqa_id)) WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY "rc18_guardian_students_privacy" ON public."students" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(id)));
CREATE POLICY "rc66_assoc_isolation" ON public."students" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_write_del" ON public."students" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_write_ins" ON public."students" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_write_upd" ON public."students" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(association_id))) WITH CHECK (assoc_writable(COALESCE(association_id)));
CREATE POLICY "students_delete" ON public."students" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) AND (status = 'withdrawn'::text)));
CREATE POLICY "students_insert" ON public."students" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY "students_secondary_membership_select" ON public."students" AS PERMISSIVE FOR SELECT TO "authenticated" USING (rc21_secondary_student_access(id));
CREATE POLICY "students_select" ON public."students" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id) OR is_halaqa_teacher(halaqa_id) OR (user_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR (EXISTS ( SELECT 1
   FROM student_guardians sg
  WHERE ((sg.student_id = students.id) AND (sg.guardian_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)))))));
CREATE POLICY "students_update" ON public."students" AS PERMISSIVE FOR UPDATE TO "authenticated" USING (can_manage_halaqa(halaqa_id)) WITH CHECK (can_manage_halaqa(halaqa_id));
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."announcements" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."announcements" TO "service_role";
GRANT SELECT ON public."associations" TO "anon";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."associations" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."associations" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."attendance_records" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."attendance_records" TO "service_role";
GRANT SELECT ON public."centers" TO "anon";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."centers" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."centers" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."certificate_revisions" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."certificate_revisions" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."certificates" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."certificates" TO "service_role";
GRANT SELECT ON public."exam_examiners" TO "anon";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."exam_examiners" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."exam_examiners" TO "service_role";
GRANT SELECT ON public."guardian_link_requests" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."guardian_link_requests" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."halaqa_supervisors" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."halaqa_supervisors" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."halaqa_teachers" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."halaqa_teachers" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."halaqas" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."halaqas" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."monthly_awards" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."monthly_comments" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."monthly_comments" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."notifications" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."notifications" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."profiles" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."profiles" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."recitation_entries" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."recitation_entries" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."sessions" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."sessions" TO "service_role";
GRANT INSERT,SELECT ON public."smart_plan_events" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."smart_plan_events" TO "service_role";
GRANT REFERENCES,SELECT,TRIGGER,TRUNCATE ON public."smart_plan_health_daily" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."smart_plan_health_daily" TO "service_role";
GRANT SELECT ON public."smart_plan_month_archives" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."smart_plan_month_archives" TO "service_role";
GRANT DELETE,INSERT,SELECT,UPDATE ON public."smart_plan_phase_states" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."smart_plan_phase_states" TO "service_role";
GRANT DELETE,INSERT,SELECT,UPDATE ON public."smart_plan_phases" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."smart_plan_phases" TO "service_role";
GRANT DELETE,INSERT,SELECT,UPDATE ON public."smart_plans" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."smart_plans" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_badge_awards" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_badge_awards" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_categories" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_categories" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_daily_notes" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_daily_notes" TO "service_role";
GRANT SELECT ON public."student_exams" TO "anon";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_exams" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_exams" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_goals" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_goals" TO "service_role";
GRANT SELECT ON public."student_guardians" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_guardians" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_halaqa_memberships" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_halaqa_memberships" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_points" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."student_points" TO "service_role";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."students" TO "authenticated";
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public."students" TO "service_role";
-- Match effective production ACL for captured policies/functions; no extra schema usage for contest private helpers.
REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA public,halaqati_scope_private,competition_v2_private FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public."current_role"() TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.assoc_of_halaqa(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.assoc_of_plan(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.assoc_of_profile(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.assoc_of_session(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.assoc_of_student(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.assoc_ok(uuid) TO PUBLIC;
GRANT EXECUTE ON FUNCTION public.assoc_writable(uuid) TO PUBLIC;
GRANT EXECUTE ON FUNCTION public.can_access_halaqa(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.can_access_student(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.can_administer_student(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.can_manage_halaqa(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.can_view_profile(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION competition_v2_private.assoc_of_certificate_policy(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION competition_v2_private.certificate_read_allowed(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.guardian_child_overview(uuid,date) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.guardian_child_photo(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.guardian_children() TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.guardian_student_dashboard_range(uuid,date,date) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.guardian_student_directory() TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION halaqati_scope_private.may_access_record(uuid,uuid,boolean) TO authenticated;
GRANT EXECUTE ON FUNCTION halaqati_scope_private.may_read_student(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.halaqati_smallint_array_between(smallint[],smallint,smallint) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.is_admin() TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.is_halaqa_supervisor(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.is_halaqa_teacher(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.is_platform_owner() TO PUBLIC;
GRANT EXECUTE ON FUNCTION public.list_guardian_accounts() TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.my_association() TO PUBLIC;
GRANT EXECUTE ON FUNCTION public.rc_audit(text,text,text,jsonb) TO service_role;
GRANT EXECUTE ON FUNCTION public.rc_is_student_teacher(uuid,uuid) TO service_role;
GRANT EXECUTE ON FUNCTION public.rc_unlink_guardian(uuid,uuid,text) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.rc18_can_manage_student(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.rc18_can_view_student(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.rc18_guardian_owns_student(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.rc21_can_manage_membership(uuid,uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.rc21_can_view_membership(uuid,uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.rc21_secondary_student_access(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.rc2750_can_manage_plan_phase(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.rc86_admin_scope_halaqa(uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.rc90_halaqa_assoc_students() TO service_role;
GRANT EXECUTE ON FUNCTION public.rc90_halaqa_assoc() TO service_role;
GRANT EXECUTE ON FUNCTION public.rc90_student_assoc() TO service_role;
GRANT EXECUTE ON FUNCTION public.report_v2_atomic_session_candidate(uuid,date,date,text,text,uuid,text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.set_student_primary_guardian(uuid,uuid) TO authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.stamp_association() TO service_role;
