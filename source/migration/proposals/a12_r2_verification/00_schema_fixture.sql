-- Isolated PostgreSQL 17 fixture (NO production rows/secrets).
-- Exact relevant catalog columns/defaults/enums, constraints, RLS policies,
-- function bodies and change-log triggers; external auth API and centers stubbed.
-- This is NOT the full production database: unrelated business triggers,
-- extensions, cron/functions, storage schemas, and Android/Web are not included.
\set ON_ERROR_STOP on
DO $$ BEGIN
 IF current_database() <> 'a12_fixture' THEN RAISE EXCEPTION 'Disposable a12_fixture database required'; END IF;
 IF current_setting('server_version_num')::int / 10000 <> 17 THEN RAISE EXCEPTION 'PG17 required'; END IF;
END $$;
SET search_path=pg_catalog,public;
CREATE ROLE authenticated NOLOGIN;
CREATE ROLE anon NOLOGIN;
CREATE ROLE service_role NOLOGIN BYPASSRLS;
CREATE SCHEMA auth;
CREATE SCHEMA rc_internal;
CREATE SCHEMA extensions;
CREATE SCHEMA halaqati_scope_private;
CREATE EXTENSION pgcrypto WITH SCHEMA extensions;
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$ SELECT nullif(current_setting('request.jwt.claim.sub',true),'')::uuid $$;
GRANT USAGE ON SCHEMA auth TO authenticated,anon,service_role;
GRANT USAGE ON SCHEMA rc_internal,halaqati_scope_private TO authenticated,service_role;
CREATE TABLE auth.users(id uuid PRIMARY KEY);
CREATE TABLE public.centers(id uuid PRIMARY KEY);
CREATE SEQUENCE rc_internal.change_seq;


CREATE TYPE "public"."activity_type" AS ENUM ('new_hifz','review_near','review_far','sard','tilawah','test','tathbit');

CREATE TYPE "public"."app_role" AS ENUM ('admin','supervisor','teacher','guardian','student','observer');

CREATE TYPE "public"."attendance_status" AS ENUM ('present','absent','excused','late');

CREATE TYPE "public"."session_type" AS ENUM ('tasmee','sard','review','test','tajweed','lesson','other','tilawah');

CREATE TABLE "public"."associations" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "name" text NOT NULL,
 "status" text DEFAULT 'active'::text NOT NULL,
 "subscription_status" text DEFAULT 'active'::text NOT NULL,
 "subscription_expires_at" date,
 "grace_days" integer DEFAULT 30 NOT NULL,
 "notes" text,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "updated_at" timestamp with time zone DEFAULT now() NOT NULL,
 "logo_path" text,
 "retired_at" timestamp with time zone
);

CREATE TABLE "public"."attendance_records" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "session_id" uuid NOT NULL,
 "student_id" uuid NOT NULL,
 "status" attendance_status DEFAULT 'present'::attendance_status NOT NULL,
 "excuse_reason" text,
 "arrival_minutes_late" integer DEFAULT 0 NOT NULL,
 "recorded_by" uuid,
 "recorded_at" timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE "public"."halaqa_supervisors" (
 "halaqa_id" uuid NOT NULL,
 "supervisor_id" uuid NOT NULL,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "created_by" uuid
);

CREATE TABLE "public"."halaqa_teachers" (
 "halaqa_id" uuid NOT NULL,
 "teacher_id" uuid NOT NULL,
 "is_primary" boolean DEFAULT false NOT NULL,
 "joined_at" date DEFAULT CURRENT_DATE NOT NULL
);

CREATE TABLE "public"."halaqas" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "name" text NOT NULL,
 "description" text,
 "supervisor_id" uuid,
 "location" text,
 "schedule_text" text,
 "active" boolean DEFAULT true NOT NULL,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "updated_at" timestamp with time zone DEFAULT now() NOT NULL,
 "archived_at" timestamp with time zone,
 "halaqa_type" text DEFAULT 'regular'::text NOT NULL,
 "starts_on" date,
 "ends_on" date,
 "allow_secondary_members" boolean DEFAULT true NOT NULL,
 "program_kind" text DEFAULT 'continuous'::text NOT NULL,
 "program_specialization" text DEFAULT 'general'::text NOT NULL,
 "program_level" text DEFAULT 'open'::text NOT NULL,
 "assessment_type" text DEFAULT 'attendance'::text NOT NULL,
 "affects_primary_plan" boolean DEFAULT false NOT NULL,
 "program_specialty" text DEFAULT 'general_hifz'::text NOT NULL,
 "program_specialty_other" text,
 "evaluation_mode" text DEFAULT 'units'::text NOT NULL,
 "association_id" uuid,
 "center_id" uuid,
 "logo_path" text,
 "program_stage" text,
 "session_weekdays" smallint[],
 "auto_session_enabled" boolean
);

CREATE TABLE "public"."profiles" (
 "id" uuid NOT NULL,
 "full_name" text DEFAULT 'مستخدم جديد'::text NOT NULL,
 "email" text,
 "phone" text,
 "role" app_role DEFAULT 'guardian'::app_role NOT NULL,
 "active" boolean DEFAULT true NOT NULL,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "updated_at" timestamp with time zone DEFAULT now() NOT NULL,
 "preferences" jsonb DEFAULT '{}'::jsonb NOT NULL,
 "requested_role" app_role,
 "approval_status" text DEFAULT 'pending'::text NOT NULL,
 "approved_at" timestamp with time zone,
 "approved_by" uuid,
 "rejection_reason" text,
 "onboarded" boolean DEFAULT false NOT NULL,
 "frozen" boolean DEFAULT false NOT NULL,
 "frozen_reason" text,
 "avatar_path" text,
 "is_platform_owner" boolean DEFAULT false NOT NULL,
 "association_id" uuid
);

CREATE TABLE "public"."recitation_entries" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "session_id" uuid NOT NULL,
 "student_id" uuid NOT NULL,
 "activity_type" activity_type NOT NULL,
 "start_surah" smallint,
 "start_ayah" integer,
 "end_surah" smallint,
 "end_ayah" integer,
 "start_page" numeric(6,2),
 "end_page" numeric(6,2),
 "pages_count" numeric(7,2) DEFAULT 0 NOT NULL,
 "ayahs_count" integer DEFAULT 0 NOT NULL,
 "surahs_count" integer DEFAULT 0 NOT NULL,
 "mistakes" integer DEFAULT 0 NOT NULL,
 "prompts" integer DEFAULT 0 NOT NULL,
 "score" numeric(5,2),
 "rating" text,
 "teacher_note" text,
 "created_by" uuid,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "input_method" text DEFAULT 'pages'::text NOT NULL,
 "penalty_units" numeric(8,2) DEFAULT 0 NOT NULL,
 "evaluation" text,
 "points" numeric(10,2) DEFAULT 0 NOT NULL,
 "selected_surahs" smallint[],
 "selection_data" jsonb DEFAULT '{}'::jsonb NOT NULL,
 "penalty_per_page" numeric(8,3),
 "scoring_version" text DEFAULT 'v4'::text NOT NULL,
 "safety_percentage" numeric(5,1),
 "phase_id" uuid,
 "plan_id" uuid
);

CREATE TABLE "public"."sessions" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "halaqa_id" uuid NOT NULL,
 "session_date" date DEFAULT CURRENT_DATE NOT NULL,
 "session_type" session_type DEFAULT 'tasmee'::session_type NOT NULL,
 "title" text,
 "start_time" time without time zone,
 "end_time" time without time zone,
 "status" text DEFAULT 'open'::text NOT NULL,
 "notes" text,
 "created_by" uuid,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "activity_data" jsonb DEFAULT '{}'::jsonb NOT NULL
);

CREATE TABLE "public"."smart_plan_events" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "client_event_id" uuid NOT NULL,
 "plan_id" uuid NOT NULL,
 "student_id" uuid NOT NULL,
 "event_type" text NOT NULL,
 "event_date" date DEFAULT CURRENT_DATE NOT NULL,
 "payload" jsonb DEFAULT '{}'::jsonb NOT NULL,
 "created_by" uuid DEFAULT auth.uid() NOT NULL,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "phase_id" uuid
);

CREATE TABLE "public"."smart_plan_month_archives" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "student_id" uuid NOT NULL,
 "halaqa_id" uuid NOT NULL,
 "source_plan_id" uuid,
 "period_month" date NOT NULL,
 "plan_type" text NOT NULL,
 "plan_title" text NOT NULL,
 "target_pages" numeric(10,2) DEFAULT 0 NOT NULL,
 "done_pages" numeric(10,2) DEFAULT 0 NOT NULL,
 "sard_target_pages" numeric(10,2) DEFAULT 0 NOT NULL,
 "sard_done_pages" numeric(10,2) DEFAULT 0 NOT NULL,
 "attendance_present" integer DEFAULT 0 NOT NULL,
 "attendance_absent" integer DEFAULT 0 NOT NULL,
 "quality_percent" numeric(7,2),
 "start_anchor" jsonb,
 "end_anchor" jsonb,
 "snapshot" jsonb DEFAULT '{}'::jsonb NOT NULL,
 "archived_at" timestamp with time zone DEFAULT now() NOT NULL,
 "created_by" uuid DEFAULT auth.uid()
);

CREATE TABLE "public"."smart_plan_phase_states" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "phase_id" uuid NOT NULL,
 "student_id" uuid NOT NULL,
 "status" text DEFAULT 'not_started'::text NOT NULL,
 "target_pages_override" numeric(10,2),
 "start_date_override" date,
 "end_date_override" date,
 "frozen_completed_pages" numeric(10,2),
 "frozen_target_pages" numeric(10,2),
 "completion_percent" numeric(7,2),
 "carry_shortfall_pages" numeric(10,2) DEFAULT 0 NOT NULL,
 "completed_at" timestamp with time zone,
 "settings" jsonb DEFAULT '{}'::jsonb NOT NULL,
 "updated_by" uuid DEFAULT auth.uid(),
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "updated_at" timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE "public"."smart_plan_phases" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "plan_id" uuid NOT NULL,
 "phase_order" smallint NOT NULL,
 "phase_type" text NOT NULL,
 "title" text NOT NULL,
 "start_date" date NOT NULL,
 "end_date" date NOT NULL,
 "schedule_weekdays" smallint[] DEFAULT ARRAY[(0)::smallint, (1)::smallint, (2)::smallint, (3)::smallint, (4)::smallint] NOT NULL,
 "goal_mode" text DEFAULT 'pages'::text NOT NULL,
 "goal_unit" text DEFAULT 'pages'::text NOT NULL,
 "target_units" numeric(10,2),
 "target_pages" numeric(10,2),
 "distribution_mode" text DEFAULT 'flexible'::text NOT NULL,
 "start_mode" text DEFAULT 'plan_start'::text NOT NULL,
 "range_start_page" smallint,
 "range_end_page" smallint,
 "range_start_surah" smallint,
 "range_start_ayah" smallint,
 "range_end_surah" smallint,
 "range_end_ayah" smallint,
 "allow_surplus" boolean DEFAULT true NOT NULL,
 "status" text DEFAULT 'active'::text NOT NULL,
 "completed_at" timestamp with time zone,
 "settings" jsonb DEFAULT '{}'::jsonb NOT NULL,
 "revision" integer DEFAULT 1 NOT NULL,
 "created_by" uuid DEFAULT auth.uid() NOT NULL,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "updated_at" timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE "public"."smart_plans" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "scope_type" text DEFAULT 'student'::text NOT NULL,
 "halaqa_id" uuid NOT NULL,
 "student_id" uuid,
 "parent_plan_id" uuid,
 "plan_type" text DEFAULT 'hifz'::text NOT NULL,
 "review_tier" text DEFAULT 'none'::text NOT NULL,
 "title" text NOT NULL,
 "goal_unit" text DEFAULT 'pages'::text NOT NULL,
 "target_units" numeric(10,2) NOT NULL,
 "target_pages" numeric(10,2) NOT NULL,
 "start_date" date NOT NULL,
 "end_date" date NOT NULL,
 "schedule_weekdays" smallint[] DEFAULT ARRAY[(0)::smallint, (1)::smallint, (2)::smallint, (3)::smallint, (4)::smallint] NOT NULL,
 "catch_up_weekday" smallint,
 "max_daily_multiplier" numeric(4,2) DEFAULT 1.50 NOT NULL,
 "auto_extend" boolean DEFAULT true NOT NULL,
 "quality_gate_enabled" boolean DEFAULT true NOT NULL,
 "minimum_evaluation" text DEFAULT 'very_good'::text NOT NULL,
 "range_start_page" smallint,
 "range_end_page" smallint,
 "range_start_surah" smallint,
 "range_start_ayah" smallint,
 "range_end_surah" smallint,
 "range_end_ayah" smallint,
 "selected_surahs" smallint[] DEFAULT '{}'::smallint[] NOT NULL,
 "selected_juz" smallint[] DEFAULT '{}'::smallint[] NOT NULL,
 "selected_rubs" smallint[] DEFAULT '{}'::smallint[] NOT NULL,
 "near_revision_pages" numeric(6,2) DEFAULT 7 NOT NULL,
 "far_revision_pages" numeric(6,2) DEFAULT 20 NOT NULL,
 "milestone_mode" text DEFAULT 'juz'::text NOT NULL,
 "milestone_requires_approval" boolean DEFAULT true NOT NULL,
 "delay_alert_days" smallint DEFAULT 3 NOT NULL,
 "home_prep_push" boolean DEFAULT true NOT NULL,
 "status" text DEFAULT 'active'::text NOT NULL,
 "note" text,
 "settings" jsonb DEFAULT '{}'::jsonb NOT NULL,
 "revision" integer DEFAULT 1 NOT NULL,
 "created_by" uuid DEFAULT auth.uid() NOT NULL,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "updated_at" timestamp with time zone DEFAULT now() NOT NULL,
 "category_id" uuid,
 "period_month" date,
 "frozen_at" timestamp with time zone,
 "frozen_summary" jsonb,
 "legacy" boolean DEFAULT false NOT NULL
);

CREATE TABLE "public"."student_categories" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "halaqa_id" uuid NOT NULL,
 "name" text NOT NULL,
 "min_age" integer,
 "max_age" integer,
 "description" text,
 "active" boolean DEFAULT true NOT NULL,
 "created_by" uuid,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "updated_at" timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE "public"."student_guardians" (
 "student_id" uuid NOT NULL,
 "guardian_id" uuid NOT NULL,
 "relation" text DEFAULT 'ولي أمر'::text,
 "is_primary" boolean DEFAULT false NOT NULL,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE "public"."student_halaqa_memberships" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "student_id" uuid NOT NULL,
 "halaqa_id" uuid NOT NULL,
 "membership_type" text DEFAULT 'participant'::text NOT NULL,
 "status" text DEFAULT 'active'::text NOT NULL,
 "joined_at" date DEFAULT CURRENT_DATE NOT NULL,
 "ended_at" date,
 "notes" text,
 "added_by" uuid DEFAULT auth.uid(),
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "updated_at" timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE "public"."students" (
 "id" uuid DEFAULT gen_random_uuid() NOT NULL,
 "full_name" text NOT NULL,
 "user_id" uuid,
 "halaqa_id" uuid NOT NULL,
 "primary_teacher_id" uuid,
 "date_of_birth" date,
 "phone" text,
 "guardian_phone" text,
 "enrollment_date" date DEFAULT CURRENT_DATE NOT NULL,
 "status" text DEFAULT 'active'::text NOT NULL,
 "photo_path" text,
 "notes" text,
 "target_pages_weekly" numeric(6,2) DEFAULT 7 NOT NULL,
 "target_review_pages_weekly" numeric(6,2) DEFAULT 20 NOT NULL,
 "created_at" timestamp with time zone DEFAULT now() NOT NULL,
 "updated_at" timestamp with time zone DEFAULT now() NOT NULL,
 "guardian_email" text,
 "gender" text,
 "national_id" text,
 "program_name" text,
 "school_grade" text,
 "address" text,
 "category_id" uuid,
 "track_code" text,
 "withdrawn_at" timestamp with time zone,
 "withdrawn_by" uuid,
 "donor_contact_allowed" boolean DEFAULT false NOT NULL,
 "association_id" uuid
);

CREATE TABLE "rc_internal"."change_log" (
 "seq" bigint DEFAULT nextval('rc_internal.change_seq'::regclass) NOT NULL,
 "tbl" text NOT NULL,
 "row_id" text NOT NULL,
 "op" character(1) NOT NULL,
 "at" timestamp with time zone DEFAULT now() NOT NULL,
 "mobile_xid" xid8,
 "mobile_op" text
);

CREATE TABLE "rc_internal"."change_meta" (
 "key" text NOT NULL,
 "val" bigint NOT NULL
);

CREATE TABLE "rc_internal"."mobile_sync_config" (
 "singleton" boolean DEFAULT true NOT NULL,
 "secret" text NOT NULL,
 "epoch" uuid DEFAULT gen_random_uuid() NOT NULL
);

SET check_function_bodies=off;

CREATE OR REPLACE FUNCTION public.assoc_ok(a uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select a is null or a = public.my_association() or public.is_platform_owner() $function$;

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

CREATE OR REPLACE FUNCTION public.can_view_profile(pid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select pid=auth.uid() or public.is_admin()
  or exists(
    select 1 from public.students s
    where public.can_access_student(s.id)
      and (
        s.user_id=pid
        or s.primary_teacher_id=pid
        or exists(select 1 from public.student_guardians sg where sg.student_id=s.id and sg.guardian_id=pid)
        or exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=s.halaqa_id and ht.teacher_id=pid)
        or (coalesce(public.current_role()::text,'')<>'supervisor' and (
             exists(select 1 from public.halaqa_supervisors hs where hs.halaqa_id=s.halaqa_id and hs.supervisor_id=pid)
             or exists(select 1 from public.halaqas h where h.id=s.halaqa_id and h.supervisor_id=pid)))
      )
  )
$function$;

CREATE OR REPLACE FUNCTION public."current_role"()
 RETURNS app_role
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select role from public.profiles
  where id=auth.uid() and active=true and approval_status='approved'
    and (coalesce(frozen,false)=false or role='admin')
$function$;

CREATE OR REPLACE FUNCTION public.is_admin()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select coalesce(public.current_role()='admin',false) $function$;

CREATE OR REPLACE FUNCTION public.is_platform_owner()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select coalesce((select is_platform_owner and role = 'admin' from public.profiles where id = auth.uid()), false) $function$;

CREATE OR REPLACE FUNCTION public.rc_mobile_delta_batch_v2(p_requests jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SET search_path TO ''
AS $function$
declare item record; result jsonb:='{}';
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 if p_requests is null or jsonb_typeof(p_requests)<>'object' or octet_length(p_requests::text)>16000 then raise exception 'invalid batch' using errcode='22023'; end if;
 for item in select key,value from jsonb_each(p_requests) loop
  if item.key not in ('halaqas_summary','categories_summary','memberships') or jsonb_typeof(item.value)<>'object' then raise exception 'invalid batch dataset' using errcode='22023'; end if;
  result:=result||jsonb_build_object(item.key,public.rc_mobile_delta_v2(item.key,item.value->>'cursor',null,null));
 end loop;
 return jsonb_build_object('datasets',result);
end $function$;

CREATE OR REPLACE FUNCTION public.rc_mobile_delta_v2(p_dataset text, p_cursor text DEFAULT NULL::text, p_from date DEFAULT NULL::date, p_to date DEFAULT NULL::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SET search_path TO ''
AS $function$
declare projection text; ceiling int; meta jsonb; state jsonb; ver text; dep text; scope text;
 phase text; old_snapshot pg_snapshot; target_snapshot pg_snapshot; last_id uuid; total int:=0;
 page jsonb; more boolean; n int; inserted int; next_id uuid; new_cursor text; issued bigint;
 fallback constant jsonb:='{"fallback_required":true}'::jsonb;
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 meta:=rc_internal.mobile_meta();
 if coalesce((meta->>'fallback_required')::boolean,true) then return fallback; end if;
 if p_dataset<>'plan_recitations' and (p_from is not null or p_to is not null) then raise exception 'unexpected evidence window' using errcode='22023'; end if;
 case p_dataset
 when 'students' then
  ceiling:=20000;
  projection:='select id,full_name,user_id,halaqa_id,primary_teacher_id,date_of_birth,phone,guardian_phone,enrollment_date,status,notes,target_pages_weekly,target_review_pages_weekly,created_at,updated_at,guardian_email,gender,national_id,program_name,school_grade,address,category_id,track_code,withdrawn_at,withdrawn_by,donor_contact_allowed,association_id from public.students';
 when 'halaqas_summary' then
  ceiling:=200;
  projection:='select id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on from public.halaqas order by name,id limit 200';
 when 'categories_summary' then
  ceiling:=500;
  projection:='select id,halaqa_id,name,active from public.student_categories order by name,id limit 500';
 when 'memberships' then
  ceiling:=2000;
  projection:='select * from public.student_halaqa_memberships order by created_at,id limit 2000';
 when 'sessions' then
  ceiling:=300;
  projection:='select * from public.sessions where status<>''cancelled'' order by session_date desc,id limit 300';
 when 'plans' then
  ceiling:=50000;
  projection:='select * from public.smart_plans';
 when 'phases' then
  ceiling:=50000;
  projection:='select * from public.smart_plan_phases';
 when 'states' then
  ceiling:=5000;
  projection:='select * from public.smart_plan_phase_states';
 when 'events' then
  ceiling:=60000;
  projection:='select id,client_event_id,plan_id,phase_id,student_id,event_type,payload,event_date,created_at from public.smart_plan_events';
 when 'plan_recitations' then
  ceiling:=60000;
  if p_from is null or p_to is null or p_from>p_to then raise exception 'invalid evidence range' using errcode='22023'; end if;
  projection:='select r.id,r.session_id,r.student_id,r.phase_id,r.plan_id,r.activity_type,r.input_method,r.start_surah,r.start_ayah,r.end_surah,r.end_ayah,r.start_page,r.end_page,r.pages_count,r.evaluation,r.mistakes,r.prompts,r.selection_data,r.created_at,jsonb_build_object(''session_date'',s.session_date,''status'',s.status) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id where s.session_date between $1 and $2';
 when 'dashboard_recitations' then
  ceiling:=1200;
  projection:='select r.id,r.session_id,r.student_id,r.activity_type,r.pages_count,r.mistakes,r.prompts,r.evaluation,r.safety_percentage,r.created_at,jsonb_build_object(''session_date'',s.session_date) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id order by r.created_at desc,r.id limit 1200';
 else raise exception 'unsupported sync dataset' using errcode='22023';
 end case;

 scope:=meta->>'scope_hash'; ver:=meta->'versions'->>p_dataset; dep:=meta->>'recitation_deps';
 issued:=extract(epoch from now())::bigint;
 target_snapshot:=pg_current_snapshot();
 if length(target_snapshot::text)>850 then return fallback; end if;
 if p_cursor is null then
  phase:='snapshot';
 else
  state:=rc_internal.mobile_open(p_cursor);
  if state is null or state->>'dataset' is distinct from p_dataset or state->>'scope' is distinct from scope
   or state->>'from' is distinct from p_from::text or state->>'to' is distinct from p_to::text
   or not (state ? 'issued') or (state->>'issued')::bigint < issued-2592000 then return fallback; end if;
  phase:=state->>'phase'; total:=(state->>'count')::int;
  if total is null or total<0 or total>ceiling then return fallback; end if;
  if phase='ready' then
   if state->>'version'=ver then
    return jsonb_build_object('fallback_required',false,'snapshot',false,'cursor',p_cursor,'has_more',false,'count',total,'upserts','[]'::jsonb,'deletes','[]'::jsonb);
   end if;
   if p_dataset<>'plan_recitations' or state->>'deps' is distinct from dep then return fallback; end if;
   phase:='delta'; old_snapshot:=(state->>'snapshot')::pg_snapshot;
  elsif phase in ('snapshot','delta') then
   -- A page never mixes two data versions; the client discards partial windows on fallback.
   if state->>'version' is distinct from ver or state->>'deps' is distinct from dep then return fallback; end if;
   target_snapshot:=(state->>'snapshot')::pg_snapshot;
   last_id:=(state->>'last')::uuid;
   if phase='delta' then old_snapshot:=(state->>'old_snapshot')::pg_snapshot; end if;
  else return fallback;
  end if;
 end if;
 if phase='delta' then
  if old_snapshot is null or length(old_snapshot::text)>850 then return fallback; end if;
  execute format($delta$
   with changed as materialized (
    select row_id::uuid id,bool_or(mobile_op='I') inserted
    from rc_internal.change_log
    where tbl='recitation_entries' and mobile_op in ('I','U')
      and mobile_xid>=pg_snapshot_xmin($4) and not pg_visible_in_snapshot(mobile_xid,$4)
      and pg_visible_in_snapshot(mobile_xid,$5)
    group by row_id
   ), candidates as materialized (
    select q.id,to_jsonb(q) payload,c.inserted
    from changed c join (%s) q on q.id=c.id
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*) filter(where inserted),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $delta$,projection) into page using p_from,p_to,last_id,old_snapshot,target_snapshot;
 else
  execute format($snapshot$
   with candidates as materialized (
    select q.id,to_jsonb(q) payload from (%s) q
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $snapshot$,projection) into page using p_from,p_to,last_id;
 end if;
 more:=(page->>'more')::boolean; n:=(page->>'n')::int; inserted:=(page->>'inserted')::int;
 next_id:=(page->>'last')::uuid; total:=total+inserted;
 if total>ceiling then raise exception 'sync dataset exceeds verified window' using errcode='54000'; end if;
 if more and (n<>500 or next_id is null) then raise exception 'invalid sync page' using errcode='22000'; end if;
 new_cursor:=rc_internal.mobile_seal(jsonb_build_object('owner',auth.uid(),'dataset',p_dataset,
  'scope',scope,'from',p_from,'to',p_to,'version',ver,'deps',dep,
  'phase',case when more then phase else 'ready' end,'snapshot',target_snapshot::text,
  'old_snapshot',case when more and phase='delta' then old_snapshot::text else null end,
  'last',case when more then next_id else null end,'count',total,'issued',issued));
 if new_cursor is null then return fallback; end if;
 return jsonb_build_object('fallback_required',false,'snapshot',phase='snapshot','cursor',new_cursor,
  'has_more',more,'count',case when more then null else total end,'upserts',page->'rows','deletes','[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION rc_internal.log_change()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare j jsonb; prior jsonb; k text; kind text;
begin
 if tg_op='TRUNCATE' then
  insert into rc_internal.change_log(tbl,row_id,op,mobile_xid,mobile_op)
   values('__mobile_reset__',tg_table_name,'U',pg_current_xact_id(),'R');
  return null;
 end if;
 j:=to_jsonb(case when tg_op='DELETE' then old else new end);
 if tg_op='UPDATE' then
  prior:=to_jsonb(old);
  if tg_table_name='profiles' and
    jsonb_build_array(prior->'id',prior->'role',prior->'active',prior->'frozen',prior->'approval_status',prior->'association_id',prior->'is_platform_owner')
    is not distinct from
    jsonb_build_array(j->'id',j->'role',j->'active',j->'frozen',j->'approval_status',j->'association_id',j->'is_platform_owner') then
   return null;
  end if;
 end if;
 select string_agg(j ->> c, ':' order by ord) into k from unnest(tg_argv) with ordinality as a(c,ord);
 kind:=case tg_op when 'INSERT' then 'I' when 'DELETE' then 'D' else 'U' end;
 if tg_table_name='recitation_entries' and tg_op='UPDATE' and
   jsonb_build_array(prior->'id',prior->'session_id',prior->'student_id',prior->'plan_id',prior->'phase_id',prior->'created_by',prior->'owner')
   is distinct from
   jsonb_build_array(j->'id',j->'session_id',j->'student_id',j->'plan_id',j->'phase_id',j->'created_by',j->'owner') then
  kind:='R';
 end if;
 insert into rc_internal.change_log(tbl,row_id,op,mobile_xid,mobile_op)
  values(tg_table_name,k,case when tg_op='DELETE' then 'D' else 'U' end,pg_current_xact_id(),kind);
 return null;
end $function$;

CREATE OR REPLACE FUNCTION rc_internal.mobile_allowed()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 select auth.uid() is not null and rc_internal.sync_allowed() and exists(
  select 1 from public.profiles p where p.id=auth.uid() and p.role::text in ('admin','supervisor','teacher'))
$function$;

CREATE OR REPLACE FUNCTION rc_internal.mobile_meta()
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare k text; ep uuid; gen bigint; sig jsonb; disruptive jsonb; reset_sig jsonb; scope text; dep text; versions jsonb:='{}'; item record; raw jsonb;
begin
 if not rc_internal.mobile_allowed() then return jsonb_build_object('fallback_required',true); end if;
 select secret,epoch into strict k,ep from rc_internal.mobile_sync_config where singleton;
 select val into strict gen from rc_internal.change_meta where key='mobile_prune_generation';
 -- Collect normal and disruptive versions in one pass over the tracked log.
 select coalesce(jsonb_object_agg(tbl,jsonb_build_array(n,hi)),'{}'::jsonb),
        coalesce(jsonb_object_agg(tbl,jsonb_build_array(reset_n,coalesce(reset_hi,0)))
          filter(where tbl in ('sessions','recitation_entries')),'{}'::jsonb)
 into sig,disruptive
 from (
  select tbl,count(*) n,max(seq) hi,
   count(*) filter(where (tbl='sessions' and mobile_op in ('U','D','R')) or (tbl='recitation_entries' and mobile_op in ('D','R'))) reset_n,
   max(seq) filter(where (tbl='sessions' and mobile_op in ('U','D','R')) or (tbl='recitation_entries' and mobile_op in ('D','R'))) reset_hi
  from rc_internal.change_log where mobile_xid is not null group by tbl
 ) q;
 reset_sig:=coalesce(disruptive->'recitation_entries','[0,0]'::jsonb);
 -- Validated, immediate session FK: a new session cannot alter an existing recitation.
 sig:=sig||jsonb_build_object('sessions_recitation_deps',coalesce(disruptive->'sessions','[0,0]'::jsonb));
 raw:=jsonb_build_array(auth.uid(),ep,gen,sig->'profiles',sig->'associations',sig->'halaqa_teachers',
  sig->'halaqa_supervisors',sig->'student_guardians',sig->'__mobile_reset__');
 scope:=encode(extensions.hmac(raw::text,k,'sha256'),'hex');
 -- All RLS and joined-session dependencies for the recitation projection.
 raw:=jsonb_build_array(scope,sig->'students',sig->'halaqas',sig->'student_halaqa_memberships',
  sig->'sessions_recitation_deps',sig->'smart_plans',sig->'smart_plan_phases',reset_sig);
 dep:=encode(extensions.hmac(raw::text,k,'sha256'),'hex');
 for item in select * from (values
  ('students',array['students','halaqas','student_halaqa_memberships']),
  ('halaqas_summary',array['halaqas','students','student_halaqa_memberships']),
  ('categories_summary',array['student_categories','halaqas','students','student_halaqa_memberships']),
  ('memberships',array['student_halaqa_memberships','students','halaqas']),
  ('sessions',array['sessions','halaqas','students','student_halaqa_memberships']),
  ('plans',array['smart_plans','students','halaqas','student_halaqa_memberships']),
  ('phases',array['smart_plan_phases','smart_plans','students','halaqas','student_halaqa_memberships']),
  ('states',array['smart_plan_phase_states','smart_plan_phases','smart_plans','students','halaqas','student_halaqa_memberships']),
  ('events',array['smart_plan_events','smart_plans','students','halaqas','student_halaqa_memberships']),
  ('plan_recitations',array['recitation_entries','sessions_recitation_deps','students','halaqas','student_halaqa_memberships','smart_plans','smart_plan_phases']),
  ('dashboard_recitations',array['recitation_entries','sessions_recitation_deps','students','halaqas','student_halaqa_memberships','smart_plans','smart_plan_phases'])
 ) as d(dataset,deps) loop
  select jsonb_build_array(scope,coalesce(jsonb_object_agg(d.dep_name,sig->d.dep_name),'{}'::jsonb)) into raw from unnest(item.deps) as d(dep_name);
  versions:=versions||jsonb_build_object(item.dataset,encode(extensions.hmac(raw::text,k,'sha256'),'hex'));
 end loop;
 return jsonb_build_object('protocol',2,'scope_hash',scope,'versions',versions,'recitation_deps',dep,'fallback_required',false);
end $function$;

CREATE OR REPLACE FUNCTION rc_internal.prune_change_log(p_keep interval DEFAULT '30 days'::interval)
 RETURNS bigint
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare cut bigint; n bigint; floor_xid xid8:=pg_snapshot_xmin(pg_current_snapshot());
begin
 if p_keep is null or p_keep < interval '30 days' then raise exception 'minimum retention is 30 days'; end if;
 with removed as (
  delete from rc_internal.change_log where at < now()-p_keep and (mobile_xid is null or mobile_xid < floor_xid)
  returning seq
 ) select coalesce(max(seq),0),count(*) into cut,n from removed;
 if n>0 then
  update rc_internal.change_meta set val=greatest(val,cut) where key='pruned_upto';
  update rc_internal.change_meta set val=val+1 where key='mobile_prune_generation';
 end if;
 return cut;
end $function$;

CREATE OR REPLACE FUNCTION rc_internal.sync_allowed()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'rc_internal', 'pg_temp'
AS $function$
  select exists (select 1 from public.profiles p
    where p.id = auth.uid() and p.active is true and p.approval_status = 'approved' and (coalesce(p.frozen, false) = false or p.role = 'admin')) $function$;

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

CREATE OR REPLACE FUNCTION public.my_association()
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select association_id from public.profiles where id = auth.uid() $function$;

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

CREATE OR REPLACE FUNCTION rc_internal.mobile_open(p text)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare k text; j jsonb;
begin
 if not rc_internal.mobile_allowed() or p is null or length(p)>4096 then return null; end if;
 select secret into strict k from rc_internal.mobile_sync_config where singleton;
 begin
  j:=extensions.pgp_sym_decrypt(decode(p,'base64'),k)::jsonb;
 exception when others then return null;
 end;
 if j->>'owner' is distinct from auth.uid()::text then return null; end if;
 return j;
end $function$;

CREATE OR REPLACE FUNCTION rc_internal.mobile_seal(p jsonb)
 RETURNS text
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare k text; result text;
begin
 if not rc_internal.mobile_allowed() or p->>'owner' is distinct from auth.uid()::text or octet_length(p::text)>3000 then raise exception 'sync authorization required' using errcode='42501'; end if;
 select secret into strict k from rc_internal.mobile_sync_config where singleton;
 result:=replace(encode(extensions.pgp_sym_encrypt(p::text,k,'cipher-algo=aes256,compress-algo=0'),'base64'),E'\n','');
 if length(result)>4096 then return null; end if;
 return result;
end $function$;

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

CREATE OR REPLACE FUNCTION public.assoc_writable(a uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select a is null or public.is_platform_owner() or coalesce((select s.status = 'active' and (s.subscription_expires_at is null or current_date <= s.subscription_expires_at + s.grace_days) from public.associations s where s.id = a), true) $function$;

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

CREATE OR REPLACE FUNCTION public.rc18_can_view_student(p_student_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select public.rc18_guardian_owns_student(p_student_id)
      or public.rc18_can_manage_student(p_student_id);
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

CREATE OR REPLACE FUNCTION public.rc18_can_manage_student(p_student_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select exists(select 1 from public.students st where st.id=p_student_id and public.can_manage_halaqa(st.halaqa_id))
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

SET check_function_bodies=on;

ALTER TABLE "public"."associations" ADD CONSTRAINT "associations_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."attendance_records" ADD CONSTRAINT "attendance_records_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_pkey" PRIMARY KEY (halaqa_id, supervisor_id);

ALTER TABLE "public"."halaqa_teachers" ADD CONSTRAINT "halaqa_teachers_pkey" PRIMARY KEY (halaqa_id, teacher_id);

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."profiles" ADD CONSTRAINT "profiles_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."sessions" ADD CONSTRAINT "sessions_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."smart_plan_events" ADD CONSTRAINT "smart_plan_events_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."student_categories" ADD CONSTRAINT "student_categories_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."student_guardians" ADD CONSTRAINT "student_guardians_pkey" PRIMARY KEY (student_id, guardian_id);

ALTER TABLE "public"."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_pkey" PRIMARY KEY (id);

ALTER TABLE "public"."students" ADD CONSTRAINT "students_pkey" PRIMARY KEY (id);

ALTER TABLE "rc_internal"."change_log" ADD CONSTRAINT "change_log_pkey" PRIMARY KEY (seq);

ALTER TABLE "rc_internal"."change_meta" ADD CONSTRAINT "change_meta_pkey" PRIMARY KEY (key);

ALTER TABLE "rc_internal"."mobile_sync_config" ADD CONSTRAINT "mobile_sync_config_pkey" PRIMARY KEY (singleton);

ALTER TABLE "public"."attendance_records" ADD CONSTRAINT "attendance_records_session_id_student_id_key" UNIQUE (session_id, student_id);

ALTER TABLE "public"."smart_plan_events" ADD CONSTRAINT "smart_plan_events_client_event_id_key" UNIQUE (client_event_id);

ALTER TABLE "public"."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_student_id_source_plan_id_period__key" UNIQUE (student_id, source_plan_id, period_month);

ALTER TABLE "public"."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_phase_id_student_id_key" UNIQUE (phase_id, student_id);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_plan_id_phase_order_key" UNIQUE (plan_id, phase_order);

ALTER TABLE "public"."student_categories" ADD CONSTRAINT "student_categories_halaqa_name_key" UNIQUE (halaqa_id, name);

ALTER TABLE "public"."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_student_id_halaqa_id_key" UNIQUE (student_id, halaqa_id);

ALTER TABLE "public"."students" ADD CONSTRAINT "students_user_id_key" UNIQUE (user_id);

ALTER TABLE "public"."associations" ADD CONSTRAINT "associations_logo_chk" CHECK (logo_path IS NULL OR logo_path = ''::text OR logo_path ~ '^data:image/(jpeg|png|webp);base64,'::text AND octet_length(logo_path) <= 140000);

ALTER TABLE "public"."associations" ADD CONSTRAINT "associations_logo_size_chk" CHECK (logo_path IS NULL OR length(logo_path) <= 110000) NOT VALID;

ALTER TABLE "public"."associations" ADD CONSTRAINT "associations_status_check" CHECK (status = ANY (ARRAY['active'::text, 'suspended'::text]));

ALTER TABLE "public"."associations" ADD CONSTRAINT "associations_subscription_status_check" CHECK (subscription_status = ANY (ARRAY['trial'::text, 'active'::text, 'expired'::text]));

ALTER TABLE "public"."attendance_records" ADD CONSTRAINT "attendance_records_arrival_minutes_late_check" CHECK (arrival_minutes_late >= 0);

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_assessment_type_check" CHECK (assessment_type = ANY (ARRAY['attendance'::text, 'score'::text, 'practical'::text, 'units'::text, 'pass_fail'::text, 'none'::text, 'mixed'::text]));

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_evaluation_mode_check" CHECK (evaluation_mode = ANY (ARRAY['attendance'::text, 'score'::text, 'practical'::text, 'units'::text, 'pass_fail'::text]));

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_halaqa_type_check" CHECK (halaqa_type = ANY (ARRAY['regular'::text, 'tajweed'::text, 'tilawah'::text, 'training'::text, 'course'::text, 'other'::text]));

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_logo_size_chk" CHECK (logo_path IS NULL OR length(logo_path) <= 110000) NOT VALID;

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_logo_type_chk" CHECK (logo_path IS NULL OR logo_path = ''::text OR logo_path ~ '^data:image/(jpeg|png|webp);base64,'::text);

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_program_dates_check" CHECK (ends_on IS NULL OR starts_on IS NULL OR ends_on >= starts_on);

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_program_kind_check" CHECK (program_kind = ANY (ARRAY['continuous'::text, 'course'::text, 'intensive'::text, 'workshop'::text, 'competition'::text]));

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_program_level_check" CHECK (program_level = ANY (ARRAY['open'::text, 'beginner'::text, 'intermediate'::text, 'advanced'::text]));

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_program_specialization_check" CHECK (program_specialization = ANY (ARRAY['general'::text, 'hifz'::text, 'hifz_intensive'::text, 'tathbit'::text, 'tilawah'::text, 'tajweed_theory'::text, 'tajweed_practical'::text, 'noorania'::text, 'ijazah'::text, 'qiraat'::text, 'teacher_training'::text, 'reading_remedial'::text, 'selected_surahs'::text, 'custom'::text]));

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_program_specialty_check" CHECK (program_specialty = ANY (ARRAY['general_hifz'::text, 'review'::text, 'tilawah'::text, 'tajweed_theory'::text, 'tajweed_practical'::text, 'qaida_noorania'::text, 'ijazah'::text, 'qiraat'::text, 'teacher_training'::text, 'reading_remediation'::text, 'juz_amma'::text, 'custom'::text]));

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_program_stage_check" CHECK (program_stage IS NULL OR (program_stage = ANY (ARRAY['reading_foundations'::text, 'noorani'::text, 'golden_rule'::text, 'introductory'::text, 'qualifying'::text, 'advanced'::text, 'sanad_preparation'::text, 'sanad_ijazah'::text, 'qiraat'::text])));

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_session_weekdays_check" CHECK (session_weekdays IS NULL OR cardinality(session_weekdays) <= 7 AND array_position(session_weekdays, NULL::smallint) IS NULL AND session_weekdays <@ ARRAY[1::smallint, 2::smallint, 3::smallint, 4::smallint, 5::smallint, 6::smallint, 7::smallint]);

ALTER TABLE "public"."profiles" ADD CONSTRAINT "profiles_approval_status_check" CHECK (approval_status = ANY (ARRAY['pending'::text, 'approved'::text, 'rejected'::text]));

ALTER TABLE "public"."profiles" ADD CONSTRAINT "profiles_avatar_chk" CHECK (avatar_path IS NULL OR avatar_path = ''::text OR avatar_path ~ '^data:image/(jpeg|png|webp);base64,'::text AND octet_length(avatar_path) <= 140000 OR avatar_path !~ '^data:'::text AND octet_length(avatar_path) <= 300);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_ayahs_count_check" CHECK (ayahs_count >= 0);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_end_ayah_check" CHECK (end_ayah IS NULL OR end_ayah >= 1);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_end_page_check" CHECK (end_page IS NULL OR end_page >= 1::numeric AND end_page <= 604::numeric);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_end_surah_check" CHECK (end_surah >= 1 AND end_surah <= 114);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_evaluation_check" CHECK (evaluation IS NULL OR (evaluation = ANY (ARRAY['not_rated'::text, 'excellent'::text, 'very_good'::text, 'good'::text, 'repeat'::text])));

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_input_method_check" CHECK (input_method = ANY (ARRAY['pages'::text, 'ayahs'::text, 'surahs'::text, 'juz'::text, 'import'::text]));

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_mistakes_check" CHECK (mistakes >= 0);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_pages_count_check" CHECK (pages_count >= 0::numeric);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_prompts_check" CHECK (prompts >= 0);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_rating_check" CHECK (rating IS NULL OR (rating = ANY (ARRAY['excellent'::text, 'very_good'::text, 'good'::text, 'acceptable'::text, 'needs_attention'::text])));

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_safety_percentage_check" CHECK (safety_percentage IS NULL OR safety_percentage >= 0::numeric AND safety_percentage <= 100::numeric);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_score_check" CHECK (score IS NULL OR score >= 0::numeric AND score <= 100::numeric);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_start_ayah_check" CHECK (start_ayah IS NULL OR start_ayah >= 1);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_start_page_check" CHECK (start_page IS NULL OR start_page >= 1::numeric AND start_page <= 604::numeric);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_start_surah_check" CHECK (start_surah >= 1 AND start_surah <= 114);

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_surahs_count_check" CHECK (surahs_count >= 0);

ALTER TABLE "public"."sessions" ADD CONSTRAINT "sessions_status_check" CHECK (status = ANY (ARRAY['planned'::text, 'open'::text, 'closed'::text, 'cancelled'::text]));

ALTER TABLE "public"."smart_plan_events" ADD CONSTRAINT "smart_plan_events_event_type_check" CHECK (event_type = ANY (ARRAY['milestone_approved'::text, 'auto_extension'::text, 'manual_credit'::text, 'manual_debit'::text, 'pause'::text, 'resume'::text, 'notification_sent'::text, 'retry_required'::text, 'catch_up'::text, 'phase_started'::text, 'phase_completed'::text, 'phase_reopened'::text, 'phase_shortfall_carried'::text]));

ALTER TABLE "public"."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_carry_shortfall_pages_check" CHECK (carry_shortfall_pages >= 0::numeric);

ALTER TABLE "public"."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_check" CHECK (start_date_override IS NULL OR end_date_override IS NULL OR end_date_override >= start_date_override);

ALTER TABLE "public"."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_status_check" CHECK (status = ANY (ARRAY['not_started'::text, 'active'::text, 'completed'::text, 'skipped'::text]));

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_check" CHECK (end_date >= start_date);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_check1" CHECK (goal_mode = 'open'::text OR COALESCE(target_pages, target_units, 0::numeric) > 0::numeric);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_distribution_mode_check" CHECK (distribution_mode = ANY (ARRAY['equal'::text, 'flexible'::text]));

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_goal_mode_check" CHECK (goal_mode = ANY (ARRAY['pages'::text, 'juz'::text, 'quran_range'::text, 'open'::text]));

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_goal_unit_check" CHECK (goal_unit = ANY (ARRAY['pages'::text, 'juz'::text, 'range'::text, 'open'::text]));

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_phase_order_check" CHECK (phase_order > 0);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_phase_type_check" CHECK (phase_type = ANY (ARRAY['hifz'::text, 'sard'::text, 'tathbit'::text]));

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_end_ayah_check" CHECK (range_end_ayah > 0);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_end_page_check" CHECK (range_end_page >= 1 AND range_end_page <= 604);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_end_surah_check" CHECK (range_end_surah >= 1 AND range_end_surah <= 114);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_start_ayah_check" CHECK (range_start_ayah > 0);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_start_page_check" CHECK (range_start_page >= 1 AND range_start_page <= 604);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_range_start_surah_check" CHECK (range_start_surah >= 1 AND range_start_surah <= 114);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_revision_check" CHECK (revision > 0);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_schedule_weekdays_check" CHECK (cardinality(schedule_weekdays) > 0);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_schedule_weekdays_check1" CHECK (schedule_weekdays <@ ARRAY[0::smallint, 1::smallint, 2::smallint, 3::smallint, 4::smallint, 5::smallint, 6::smallint]);

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_start_mode_check" CHECK (start_mode = ANY (ARRAY['plan_start'::text, 'last_sard'::text, 'last_activity'::text, 'manual'::text, 'range_start'::text]));

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_status_check" CHECK (status = ANY (ARRAY['draft'::text, 'active'::text, 'completed'::text, 'archived'::text]));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_catch_up_weekday_check" CHECK (catch_up_weekday IS NULL OR catch_up_weekday >= 0 AND catch_up_weekday <= 6);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_check" CHECK (end_date >= start_date);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_check2" CHECK (range_start_page IS NULL AND range_end_page IS NULL OR range_start_page IS NOT NULL AND range_end_page IS NOT NULL AND range_end_page >= range_start_page);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_delay_alert_days_check" CHECK (delay_alert_days >= 1 AND delay_alert_days <= 30);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_far_revision_pages_check" CHECK (far_revision_pages >= 0::numeric AND far_revision_pages <= 604::numeric);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_goal_unit_check" CHECK (goal_unit = ANY (ARRAY['pages'::text, 'juz'::text, 'surah'::text, 'rub'::text, 'ayahs'::text]));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_max_daily_multiplier_check" CHECK (max_daily_multiplier >= 1::numeric AND max_daily_multiplier <= 3::numeric);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_milestone_mode_check" CHECK (milestone_mode = ANY (ARRAY['none'::text, 'hizb'::text, 'juz'::text]));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_minimum_evaluation_check" CHECK (minimum_evaluation = ANY (ARRAY['excellent'::text, 'very_good'::text, 'good'::text, 'repeat'::text]));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_near_revision_pages_check" CHECK (near_revision_pages >= 0::numeric AND near_revision_pages <= 30::numeric);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_plan_type_check" CHECK (plan_type = ANY (ARRAY['hifz'::text, 'review'::text, 'sard'::text, 'tathbit'::text]));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_range_end_ayah_check" CHECK (range_end_ayah > 0);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_range_end_page_check" CHECK (range_end_page >= 1 AND range_end_page <= 604);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_range_end_surah_check" CHECK (range_end_surah >= 1 AND range_end_surah <= 114);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_range_start_ayah_check" CHECK (range_start_ayah > 0);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_range_start_page_check" CHECK (range_start_page >= 1 AND range_start_page <= 604);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_range_start_surah_check" CHECK (range_start_surah >= 1 AND range_start_surah <= 114);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_review_tier_check" CHECK (review_tier = ANY (ARRAY['none'::text, 'near'::text, 'far'::text, 'both'::text]));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_revision_check" CHECK (revision > 0);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_schedule_weekdays_check" CHECK (cardinality(schedule_weekdays) > 0);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_schedule_weekdays_check1" CHECK (schedule_weekdays <@ ARRAY[0::smallint, 1::smallint, 2::smallint, 3::smallint, 4::smallint, 5::smallint, 6::smallint]);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_scope_target_check" CHECK (scope_type = 'student'::text AND student_id IS NOT NULL AND category_id IS NULL OR scope_type = 'category'::text AND student_id IS NULL AND category_id IS NOT NULL OR scope_type = 'halaqa'::text AND student_id IS NULL AND category_id IS NULL);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_scope_type_check" CHECK (scope_type = ANY (ARRAY['student'::text, 'category'::text, 'halaqa'::text]));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_selected_juz_check" CHECK (halaqati_smallint_array_between(selected_juz, 1::smallint, 30::smallint));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_selected_rubs_check" CHECK (halaqati_smallint_array_between(selected_rubs, 1::smallint, 240::smallint));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_selected_surahs_check" CHECK (halaqati_smallint_array_between(selected_surahs, 1::smallint, 114::smallint));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_status_check" CHECK (status = ANY (ARRAY['draft'::text, 'active'::text, 'paused'::text, 'completed'::text, 'archived'::text]));

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_target_pages_check" CHECK (target_pages > 0::numeric);

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_target_units_check" CHECK (target_units > 0::numeric);

ALTER TABLE "public"."student_categories" ADD CONSTRAINT "student_categories_age_range" CHECK (min_age IS NULL OR max_age IS NULL OR max_age >= min_age);

ALTER TABLE "public"."student_categories" ADD CONSTRAINT "student_categories_max_age_check" CHECK (max_age IS NULL OR max_age >= 0 AND max_age <= 100);

ALTER TABLE "public"."student_categories" ADD CONSTRAINT "student_categories_min_age_check" CHECK (min_age IS NULL OR min_age >= 0 AND min_age <= 100);

ALTER TABLE "public"."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_dates_check" CHECK (ended_at IS NULL OR ended_at >= joined_at);

ALTER TABLE "public"."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_status_check" CHECK (status = ANY (ARRAY['candidate'::text, 'active'::text, 'completed'::text, 'withdrawn'::text, 'suspended'::text]));

ALTER TABLE "public"."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_type_check" CHECK (membership_type = ANY (ARRAY['participant'::text, 'candidate'::text, 'assistant'::text]));

ALTER TABLE "public"."students" ADD CONSTRAINT "students_gender_check" CHECK (gender IS NULL OR (gender = ANY (ARRAY['male'::text, 'female'::text])));

ALTER TABLE "public"."students" ADD CONSTRAINT "students_photo_chk" CHECK (photo_path IS NULL OR photo_path = ''::text OR photo_path ~ '^data:image/(jpeg|png|webp);base64,'::text AND octet_length(photo_path) <= 140000 OR photo_path !~ '^data:'::text AND octet_length(photo_path) <= 300);

ALTER TABLE "public"."students" ADD CONSTRAINT "students_status_check" CHECK (status = ANY (ARRAY['active'::text, 'inactive'::text, 'suspended'::text, 'withdrawn'::text]));

ALTER TABLE "public"."students" ADD CONSTRAINT "students_track_code_check" CHECK (track_code IS NULL OR (track_code = ANY (ARRAY['general_hifz'::text, 'tathbit'::text])));

ALTER TABLE "rc_internal"."change_log" ADD CONSTRAINT "change_log_op_check" CHECK (op = ANY (ARRAY['U'::bpchar, 'D'::bpchar]));

ALTER TABLE "rc_internal"."mobile_sync_config" ADD CONSTRAINT "mobile_sync_config_singleton_check" CHECK (singleton);

ALTER TABLE "public"."attendance_records" ADD CONSTRAINT "attendance_records_recorded_by_fkey" FOREIGN KEY (recorded_by) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."attendance_records" ADD CONSTRAINT "attendance_records_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE;

ALTER TABLE "public"."attendance_records" ADD CONSTRAINT "attendance_records_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;

ALTER TABLE "public"."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;

ALTER TABLE "public"."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_supervisor_id_fkey" FOREIGN KEY (supervisor_id) REFERENCES profiles(id) ON DELETE CASCADE;

ALTER TABLE "public"."halaqa_teachers" ADD CONSTRAINT "halaqa_teachers_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;

ALTER TABLE "public"."halaqa_teachers" ADD CONSTRAINT "halaqa_teachers_teacher_id_fkey" FOREIGN KEY (teacher_id) REFERENCES profiles(id) ON DELETE CASCADE;

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_association_id_fkey" FOREIGN KEY (association_id) REFERENCES associations(id);

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_center_id_fkey" FOREIGN KEY (center_id) REFERENCES centers(id) ON DELETE SET NULL;

ALTER TABLE "public"."halaqas" ADD CONSTRAINT "halaqas_supervisor_id_fkey" FOREIGN KEY (supervisor_id) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."profiles" ADD CONSTRAINT "profiles_approved_by_fkey" FOREIGN KEY (approved_by) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."profiles" ADD CONSTRAINT "profiles_association_id_fkey" FOREIGN KEY (association_id) REFERENCES associations(id);

ALTER TABLE "public"."profiles" ADD CONSTRAINT "profiles_id_fkey" FOREIGN KEY (id) REFERENCES auth.users(id) ON DELETE CASCADE;

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_phase_id_fkey" FOREIGN KEY (phase_id) REFERENCES smart_plan_phases(id) ON DELETE SET NULL;

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_plan_id_fkey" FOREIGN KEY (plan_id) REFERENCES smart_plans(id) ON DELETE SET NULL;

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE;

ALTER TABLE "public"."recitation_entries" ADD CONSTRAINT "recitation_entries_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;

ALTER TABLE "public"."sessions" ADD CONSTRAINT "sessions_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."sessions" ADD CONSTRAINT "sessions_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plan_events" ADD CONSTRAINT "smart_plan_events_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE RESTRICT;

ALTER TABLE "public"."smart_plan_events" ADD CONSTRAINT "smart_plan_events_phase_id_fkey" FOREIGN KEY (phase_id) REFERENCES smart_plan_phases(id) ON DELETE SET NULL;

ALTER TABLE "public"."smart_plan_events" ADD CONSTRAINT "smart_plan_events_plan_id_fkey" FOREIGN KEY (plan_id) REFERENCES smart_plans(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plan_events" ADD CONSTRAINT "smart_plan_events_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_source_plan_id_fkey" FOREIGN KEY (source_plan_id) REFERENCES smart_plans(id) ON DELETE SET NULL;

ALTER TABLE "public"."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_phase_id_fkey" FOREIGN KEY (phase_id) REFERENCES smart_plan_phases(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_updated_by_fkey" FOREIGN KEY (updated_by) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE RESTRICT;

ALTER TABLE "public"."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_plan_id_fkey" FOREIGN KEY (plan_id) REFERENCES smart_plans(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_category_id_fkey" FOREIGN KEY (category_id) REFERENCES student_categories(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE RESTRICT;

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_parent_plan_id_fkey" FOREIGN KEY (parent_plan_id) REFERENCES smart_plans(id) ON DELETE SET NULL;

ALTER TABLE "public"."smart_plans" ADD CONSTRAINT "smart_plans_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;

ALTER TABLE "public"."student_categories" ADD CONSTRAINT "student_categories_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id);

ALTER TABLE "public"."student_categories" ADD CONSTRAINT "student_categories_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;

ALTER TABLE "public"."student_guardians" ADD CONSTRAINT "student_guardians_guardian_id_fkey" FOREIGN KEY (guardian_id) REFERENCES profiles(id) ON DELETE CASCADE;

ALTER TABLE "public"."student_guardians" ADD CONSTRAINT "student_guardians_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;

ALTER TABLE "public"."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;

ALTER TABLE "public"."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;

ALTER TABLE "public"."students" ADD CONSTRAINT "students_association_id_fkey" FOREIGN KEY (association_id) REFERENCES associations(id);

ALTER TABLE "public"."students" ADD CONSTRAINT "students_category_id_fkey" FOREIGN KEY (category_id) REFERENCES student_categories(id) ON DELETE SET NULL;

ALTER TABLE "public"."students" ADD CONSTRAINT "students_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE RESTRICT;

ALTER TABLE "public"."students" ADD CONSTRAINT "students_primary_teacher_id_fkey" FOREIGN KEY (primary_teacher_id) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."students" ADD CONSTRAINT "students_user_id_fkey" FOREIGN KEY (user_id) REFERENCES profiles(id) ON DELETE SET NULL;

ALTER TABLE "public"."students" ADD CONSTRAINT "students_withdrawn_by_fkey" FOREIGN KEY (withdrawn_by) REFERENCES profiles(id);

CREATE INDEX halaqa_supervisors_supervisor_idx ON public.halaqa_supervisors USING btree (supervisor_id);

CREATE UNIQUE INDEX halaqa_teachers_one_primary ON public.halaqa_teachers USING btree (halaqa_id) WHERE is_primary;

CREATE INDEX halaqa_teachers_teacher_id_lookup_idx ON public.halaqa_teachers USING btree (teacher_id);

CREATE INDEX halaqas_archived_at_idx ON public.halaqas USING btree (archived_at);

CREATE INDEX halaqas_association_idx ON public.halaqas USING btree (association_id);

CREATE INDEX halaqas_center_idx ON public.halaqas USING btree (center_id);

CREATE INDEX halaqas_program_specialization_active_idx ON public.halaqas USING btree (program_specialization, program_level, active) WHERE (archived_at IS NULL);

CREATE INDEX halaqas_program_specialization_idx ON public.halaqas USING btree (program_specialization) WHERE (program_specialization IS NOT NULL);

CREATE INDEX halaqas_program_taxonomy_idx ON public.halaqas USING btree (program_kind, program_specialization, program_level) WHERE (archived_at IS NULL);

CREATE INDEX halaqas_type_active_idx ON public.halaqas USING btree (halaqa_type, active) WHERE (archived_at IS NULL);

CREATE INDEX halaqas_updated_at_idx ON public.halaqas USING btree (updated_at);

CREATE INDEX student_guardians_guardian_student_idx ON public.student_guardians USING btree (guardian_id, student_id);

CREATE UNIQUE INDEX student_guardians_one_primary ON public.student_guardians USING btree (student_id) WHERE (is_primary = true);

CREATE INDEX students_association_idx ON public.students USING btree (association_id);

CREATE INDEX students_category_id_idx ON public.students USING btree (category_id);

CREATE INDEX students_guardian_email_idx ON public.students USING btree (lower(guardian_email));

CREATE INDEX students_halaqa_status_idx ON public.students USING btree (halaqa_id, status);

CREATE INDEX students_primary_teacher_id_idx ON public.students USING btree (primary_teacher_id);

CREATE INDEX students_track_code_idx ON public.students USING btree (track_code);

CREATE INDEX students_updated_at_idx ON public.students USING btree (updated_at);

CREATE INDEX change_log_at ON rc_internal.change_log USING btree (at);

CREATE INDEX change_log_tbl_row ON rc_internal.change_log USING btree (tbl, row_id, seq DESC);

CREATE INDEX rc_mobile_log_meta_idx ON rc_internal.change_log USING btree (tbl, mobile_op, seq DESC) WHERE (mobile_xid IS NOT NULL);

CREATE INDEX rc_mobile_log_xid_idx ON rc_internal.change_log USING btree (tbl, mobile_xid) WHERE (mobile_xid IS NOT NULL);

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.associations FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.associations FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.attendance_records FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.halaqa_supervisors FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('halaqa_id', 'supervisor_id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.halaqa_supervisors FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.halaqa_teachers FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('halaqa_id', 'teacher_id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.halaqa_teachers FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.halaqas FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.halaqas FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.profiles FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.profiles FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.recitation_entries FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.recitation_entries FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.sessions FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.sessions FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.smart_plan_events FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.smart_plan_events FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.smart_plan_phase_states FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.smart_plan_phase_states FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.smart_plan_phases FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.smart_plan_phases FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.smart_plans FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.student_categories FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.student_categories FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.student_guardians FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('student_id', 'guardian_id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.student_guardians FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.student_halaqa_memberships FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.student_halaqa_memberships FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

CREATE TRIGGER rc_log_change_trg AFTER INSERT OR DELETE OR UPDATE ON public.students FOR EACH ROW EXECUTE FUNCTION rc_internal.log_change('id');

CREATE TRIGGER rc_mobile_truncate_trg AFTER TRUNCATE ON public.students FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.log_change();

GRANT MAINTAIN ON "public"."associations" TO "anon";

GRANT SELECT ON "public"."associations" TO "anon";

GRANT DELETE ON "public"."associations" TO "authenticated";

GRANT INSERT ON "public"."associations" TO "authenticated";

GRANT MAINTAIN ON "public"."associations" TO "authenticated";

GRANT REFERENCES ON "public"."associations" TO "authenticated";

GRANT SELECT ON "public"."associations" TO "authenticated";

GRANT TRIGGER ON "public"."associations" TO "authenticated";

GRANT TRUNCATE ON "public"."associations" TO "authenticated";

GRANT UPDATE ON "public"."associations" TO "authenticated";

GRANT DELETE ON "public"."associations" TO "service_role";

GRANT INSERT ON "public"."associations" TO "service_role";

GRANT MAINTAIN ON "public"."associations" TO "service_role";

GRANT REFERENCES ON "public"."associations" TO "service_role";

GRANT SELECT ON "public"."associations" TO "service_role";

GRANT TRIGGER ON "public"."associations" TO "service_role";

GRANT TRUNCATE ON "public"."associations" TO "service_role";

GRANT UPDATE ON "public"."associations" TO "service_role";

GRANT DELETE ON "public"."attendance_records" TO "authenticated";

GRANT INSERT ON "public"."attendance_records" TO "authenticated";

GRANT MAINTAIN ON "public"."attendance_records" TO "authenticated";

GRANT REFERENCES ON "public"."attendance_records" TO "authenticated";

GRANT SELECT ON "public"."attendance_records" TO "authenticated";

GRANT TRIGGER ON "public"."attendance_records" TO "authenticated";

GRANT TRUNCATE ON "public"."attendance_records" TO "authenticated";

GRANT UPDATE ON "public"."attendance_records" TO "authenticated";

GRANT DELETE ON "public"."attendance_records" TO "service_role";

GRANT INSERT ON "public"."attendance_records" TO "service_role";

GRANT MAINTAIN ON "public"."attendance_records" TO "service_role";

GRANT REFERENCES ON "public"."attendance_records" TO "service_role";

GRANT SELECT ON "public"."attendance_records" TO "service_role";

GRANT TRIGGER ON "public"."attendance_records" TO "service_role";

GRANT TRUNCATE ON "public"."attendance_records" TO "service_role";

GRANT UPDATE ON "public"."attendance_records" TO "service_role";

GRANT DELETE ON "public"."halaqa_supervisors" TO "authenticated";

GRANT INSERT ON "public"."halaqa_supervisors" TO "authenticated";

GRANT MAINTAIN ON "public"."halaqa_supervisors" TO "authenticated";

GRANT REFERENCES ON "public"."halaqa_supervisors" TO "authenticated";

GRANT SELECT ON "public"."halaqa_supervisors" TO "authenticated";

GRANT TRIGGER ON "public"."halaqa_supervisors" TO "authenticated";

GRANT TRUNCATE ON "public"."halaqa_supervisors" TO "authenticated";

GRANT UPDATE ON "public"."halaqa_supervisors" TO "authenticated";

GRANT DELETE ON "public"."halaqa_supervisors" TO "service_role";

GRANT INSERT ON "public"."halaqa_supervisors" TO "service_role";

GRANT MAINTAIN ON "public"."halaqa_supervisors" TO "service_role";

GRANT REFERENCES ON "public"."halaqa_supervisors" TO "service_role";

GRANT SELECT ON "public"."halaqa_supervisors" TO "service_role";

GRANT TRIGGER ON "public"."halaqa_supervisors" TO "service_role";

GRANT TRUNCATE ON "public"."halaqa_supervisors" TO "service_role";

GRANT UPDATE ON "public"."halaqa_supervisors" TO "service_role";

GRANT DELETE ON "public"."halaqa_teachers" TO "authenticated";

GRANT INSERT ON "public"."halaqa_teachers" TO "authenticated";

GRANT MAINTAIN ON "public"."halaqa_teachers" TO "authenticated";

GRANT REFERENCES ON "public"."halaqa_teachers" TO "authenticated";

GRANT SELECT ON "public"."halaqa_teachers" TO "authenticated";

GRANT TRIGGER ON "public"."halaqa_teachers" TO "authenticated";

GRANT TRUNCATE ON "public"."halaqa_teachers" TO "authenticated";

GRANT UPDATE ON "public"."halaqa_teachers" TO "authenticated";

GRANT DELETE ON "public"."halaqa_teachers" TO "service_role";

GRANT INSERT ON "public"."halaqa_teachers" TO "service_role";

GRANT MAINTAIN ON "public"."halaqa_teachers" TO "service_role";

GRANT REFERENCES ON "public"."halaqa_teachers" TO "service_role";

GRANT SELECT ON "public"."halaqa_teachers" TO "service_role";

GRANT TRIGGER ON "public"."halaqa_teachers" TO "service_role";

GRANT TRUNCATE ON "public"."halaqa_teachers" TO "service_role";

GRANT UPDATE ON "public"."halaqa_teachers" TO "service_role";

GRANT DELETE ON "public"."halaqas" TO "authenticated";

GRANT INSERT ON "public"."halaqas" TO "authenticated";

GRANT MAINTAIN ON "public"."halaqas" TO "authenticated";

GRANT REFERENCES ON "public"."halaqas" TO "authenticated";

GRANT SELECT ON "public"."halaqas" TO "authenticated";

GRANT TRIGGER ON "public"."halaqas" TO "authenticated";

GRANT TRUNCATE ON "public"."halaqas" TO "authenticated";

GRANT UPDATE ON "public"."halaqas" TO "authenticated";

GRANT DELETE ON "public"."halaqas" TO "service_role";

GRANT INSERT ON "public"."halaqas" TO "service_role";

GRANT MAINTAIN ON "public"."halaqas" TO "service_role";

GRANT REFERENCES ON "public"."halaqas" TO "service_role";

GRANT SELECT ON "public"."halaqas" TO "service_role";

GRANT TRIGGER ON "public"."halaqas" TO "service_role";

GRANT TRUNCATE ON "public"."halaqas" TO "service_role";

GRANT UPDATE ON "public"."halaqas" TO "service_role";

GRANT DELETE ON "public"."profiles" TO "authenticated";

GRANT INSERT ON "public"."profiles" TO "authenticated";

GRANT MAINTAIN ON "public"."profiles" TO "authenticated";

GRANT REFERENCES ON "public"."profiles" TO "authenticated";

GRANT SELECT ON "public"."profiles" TO "authenticated";

GRANT TRIGGER ON "public"."profiles" TO "authenticated";

GRANT TRUNCATE ON "public"."profiles" TO "authenticated";

GRANT UPDATE ON "public"."profiles" TO "authenticated";

GRANT DELETE ON "public"."profiles" TO "service_role";

GRANT INSERT ON "public"."profiles" TO "service_role";

GRANT MAINTAIN ON "public"."profiles" TO "service_role";

GRANT REFERENCES ON "public"."profiles" TO "service_role";

GRANT SELECT ON "public"."profiles" TO "service_role";

GRANT TRIGGER ON "public"."profiles" TO "service_role";

GRANT TRUNCATE ON "public"."profiles" TO "service_role";

GRANT UPDATE ON "public"."profiles" TO "service_role";

GRANT DELETE ON "public"."recitation_entries" TO "authenticated";

GRANT INSERT ON "public"."recitation_entries" TO "authenticated";

GRANT MAINTAIN ON "public"."recitation_entries" TO "authenticated";

GRANT REFERENCES ON "public"."recitation_entries" TO "authenticated";

GRANT SELECT ON "public"."recitation_entries" TO "authenticated";

GRANT TRIGGER ON "public"."recitation_entries" TO "authenticated";

GRANT TRUNCATE ON "public"."recitation_entries" TO "authenticated";

GRANT UPDATE ON "public"."recitation_entries" TO "authenticated";

GRANT DELETE ON "public"."recitation_entries" TO "service_role";

GRANT INSERT ON "public"."recitation_entries" TO "service_role";

GRANT MAINTAIN ON "public"."recitation_entries" TO "service_role";

GRANT REFERENCES ON "public"."recitation_entries" TO "service_role";

GRANT SELECT ON "public"."recitation_entries" TO "service_role";

GRANT TRIGGER ON "public"."recitation_entries" TO "service_role";

GRANT TRUNCATE ON "public"."recitation_entries" TO "service_role";

GRANT UPDATE ON "public"."recitation_entries" TO "service_role";

GRANT DELETE ON "public"."sessions" TO "authenticated";

GRANT INSERT ON "public"."sessions" TO "authenticated";

GRANT MAINTAIN ON "public"."sessions" TO "authenticated";

GRANT REFERENCES ON "public"."sessions" TO "authenticated";

GRANT SELECT ON "public"."sessions" TO "authenticated";

GRANT TRIGGER ON "public"."sessions" TO "authenticated";

GRANT TRUNCATE ON "public"."sessions" TO "authenticated";

GRANT UPDATE ON "public"."sessions" TO "authenticated";

GRANT DELETE ON "public"."sessions" TO "service_role";

GRANT INSERT ON "public"."sessions" TO "service_role";

GRANT MAINTAIN ON "public"."sessions" TO "service_role";

GRANT REFERENCES ON "public"."sessions" TO "service_role";

GRANT SELECT ON "public"."sessions" TO "service_role";

GRANT TRIGGER ON "public"."sessions" TO "service_role";

GRANT TRUNCATE ON "public"."sessions" TO "service_role";

GRANT UPDATE ON "public"."sessions" TO "service_role";

GRANT INSERT ON "public"."smart_plan_events" TO "authenticated";

GRANT SELECT ON "public"."smart_plan_events" TO "authenticated";

GRANT DELETE ON "public"."smart_plan_events" TO "service_role";

GRANT INSERT ON "public"."smart_plan_events" TO "service_role";

GRANT MAINTAIN ON "public"."smart_plan_events" TO "service_role";

GRANT REFERENCES ON "public"."smart_plan_events" TO "service_role";

GRANT SELECT ON "public"."smart_plan_events" TO "service_role";

GRANT TRIGGER ON "public"."smart_plan_events" TO "service_role";

GRANT TRUNCATE ON "public"."smart_plan_events" TO "service_role";

GRANT UPDATE ON "public"."smart_plan_events" TO "service_role";

GRANT SELECT ON "public"."smart_plan_month_archives" TO "authenticated";

GRANT DELETE ON "public"."smart_plan_month_archives" TO "service_role";

GRANT INSERT ON "public"."smart_plan_month_archives" TO "service_role";

GRANT MAINTAIN ON "public"."smart_plan_month_archives" TO "service_role";

GRANT REFERENCES ON "public"."smart_plan_month_archives" TO "service_role";

GRANT SELECT ON "public"."smart_plan_month_archives" TO "service_role";

GRANT TRIGGER ON "public"."smart_plan_month_archives" TO "service_role";

GRANT TRUNCATE ON "public"."smart_plan_month_archives" TO "service_role";

GRANT UPDATE ON "public"."smart_plan_month_archives" TO "service_role";

GRANT DELETE ON "public"."smart_plan_phase_states" TO "authenticated";

GRANT INSERT ON "public"."smart_plan_phase_states" TO "authenticated";

GRANT SELECT ON "public"."smart_plan_phase_states" TO "authenticated";

GRANT UPDATE ON "public"."smart_plan_phase_states" TO "authenticated";

GRANT DELETE ON "public"."smart_plan_phase_states" TO "service_role";

GRANT INSERT ON "public"."smart_plan_phase_states" TO "service_role";

GRANT MAINTAIN ON "public"."smart_plan_phase_states" TO "service_role";

GRANT REFERENCES ON "public"."smart_plan_phase_states" TO "service_role";

GRANT SELECT ON "public"."smart_plan_phase_states" TO "service_role";

GRANT TRIGGER ON "public"."smart_plan_phase_states" TO "service_role";

GRANT TRUNCATE ON "public"."smart_plan_phase_states" TO "service_role";

GRANT UPDATE ON "public"."smart_plan_phase_states" TO "service_role";

GRANT DELETE ON "public"."smart_plan_phases" TO "authenticated";

GRANT INSERT ON "public"."smart_plan_phases" TO "authenticated";

GRANT SELECT ON "public"."smart_plan_phases" TO "authenticated";

GRANT UPDATE ON "public"."smart_plan_phases" TO "authenticated";

GRANT DELETE ON "public"."smart_plan_phases" TO "service_role";

GRANT INSERT ON "public"."smart_plan_phases" TO "service_role";

GRANT MAINTAIN ON "public"."smart_plan_phases" TO "service_role";

GRANT REFERENCES ON "public"."smart_plan_phases" TO "service_role";

GRANT SELECT ON "public"."smart_plan_phases" TO "service_role";

GRANT TRIGGER ON "public"."smart_plan_phases" TO "service_role";

GRANT TRUNCATE ON "public"."smart_plan_phases" TO "service_role";

GRANT UPDATE ON "public"."smart_plan_phases" TO "service_role";

GRANT DELETE ON "public"."smart_plans" TO "authenticated";

GRANT INSERT ON "public"."smart_plans" TO "authenticated";

GRANT SELECT ON "public"."smart_plans" TO "authenticated";

GRANT UPDATE ON "public"."smart_plans" TO "authenticated";

GRANT DELETE ON "public"."smart_plans" TO "service_role";

GRANT INSERT ON "public"."smart_plans" TO "service_role";

GRANT MAINTAIN ON "public"."smart_plans" TO "service_role";

GRANT REFERENCES ON "public"."smart_plans" TO "service_role";

GRANT SELECT ON "public"."smart_plans" TO "service_role";

GRANT TRIGGER ON "public"."smart_plans" TO "service_role";

GRANT TRUNCATE ON "public"."smart_plans" TO "service_role";

GRANT UPDATE ON "public"."smart_plans" TO "service_role";

GRANT DELETE ON "public"."student_categories" TO "authenticated";

GRANT INSERT ON "public"."student_categories" TO "authenticated";

GRANT MAINTAIN ON "public"."student_categories" TO "authenticated";

GRANT REFERENCES ON "public"."student_categories" TO "authenticated";

GRANT SELECT ON "public"."student_categories" TO "authenticated";

GRANT TRIGGER ON "public"."student_categories" TO "authenticated";

GRANT TRUNCATE ON "public"."student_categories" TO "authenticated";

GRANT UPDATE ON "public"."student_categories" TO "authenticated";

GRANT DELETE ON "public"."student_categories" TO "service_role";

GRANT INSERT ON "public"."student_categories" TO "service_role";

GRANT MAINTAIN ON "public"."student_categories" TO "service_role";

GRANT REFERENCES ON "public"."student_categories" TO "service_role";

GRANT SELECT ON "public"."student_categories" TO "service_role";

GRANT TRIGGER ON "public"."student_categories" TO "service_role";

GRANT TRUNCATE ON "public"."student_categories" TO "service_role";

GRANT UPDATE ON "public"."student_categories" TO "service_role";

GRANT MAINTAIN ON "public"."student_guardians" TO "authenticated";

GRANT SELECT ON "public"."student_guardians" TO "authenticated";

GRANT DELETE ON "public"."student_guardians" TO "service_role";

GRANT INSERT ON "public"."student_guardians" TO "service_role";

GRANT MAINTAIN ON "public"."student_guardians" TO "service_role";

GRANT REFERENCES ON "public"."student_guardians" TO "service_role";

GRANT SELECT ON "public"."student_guardians" TO "service_role";

GRANT TRIGGER ON "public"."student_guardians" TO "service_role";

GRANT TRUNCATE ON "public"."student_guardians" TO "service_role";

GRANT UPDATE ON "public"."student_guardians" TO "service_role";

GRANT DELETE ON "public"."student_halaqa_memberships" TO "authenticated";

GRANT INSERT ON "public"."student_halaqa_memberships" TO "authenticated";

GRANT MAINTAIN ON "public"."student_halaqa_memberships" TO "authenticated";

GRANT REFERENCES ON "public"."student_halaqa_memberships" TO "authenticated";

GRANT SELECT ON "public"."student_halaqa_memberships" TO "authenticated";

GRANT TRIGGER ON "public"."student_halaqa_memberships" TO "authenticated";

GRANT TRUNCATE ON "public"."student_halaqa_memberships" TO "authenticated";

GRANT UPDATE ON "public"."student_halaqa_memberships" TO "authenticated";

GRANT DELETE ON "public"."student_halaqa_memberships" TO "service_role";

GRANT INSERT ON "public"."student_halaqa_memberships" TO "service_role";

GRANT MAINTAIN ON "public"."student_halaqa_memberships" TO "service_role";

GRANT REFERENCES ON "public"."student_halaqa_memberships" TO "service_role";

GRANT SELECT ON "public"."student_halaqa_memberships" TO "service_role";

GRANT TRIGGER ON "public"."student_halaqa_memberships" TO "service_role";

GRANT TRUNCATE ON "public"."student_halaqa_memberships" TO "service_role";

GRANT UPDATE ON "public"."student_halaqa_memberships" TO "service_role";

GRANT DELETE ON "public"."students" TO "authenticated";

GRANT INSERT ON "public"."students" TO "authenticated";

GRANT MAINTAIN ON "public"."students" TO "authenticated";

GRANT REFERENCES ON "public"."students" TO "authenticated";

GRANT SELECT ON "public"."students" TO "authenticated";

GRANT TRIGGER ON "public"."students" TO "authenticated";

GRANT TRUNCATE ON "public"."students" TO "authenticated";

GRANT UPDATE ON "public"."students" TO "authenticated";

GRANT DELETE ON "public"."students" TO "service_role";

GRANT INSERT ON "public"."students" TO "service_role";

GRANT MAINTAIN ON "public"."students" TO "service_role";

GRANT REFERENCES ON "public"."students" TO "service_role";

GRANT SELECT ON "public"."students" TO "service_role";

GRANT TRIGGER ON "public"."students" TO "service_role";

GRANT TRUNCATE ON "public"."students" TO "service_role";

GRANT UPDATE ON "public"."students" TO "service_role";

GRANT SELECT ("mobile_op") ON "rc_internal"."change_log" TO "authenticated";

GRANT SELECT ("mobile_xid") ON "rc_internal"."change_log" TO "authenticated";

GRANT SELECT ("row_id") ON "rc_internal"."change_log" TO "authenticated";

GRANT SELECT ("tbl") ON "rc_internal"."change_log" TO "authenticated";

ALTER TABLE "public"."associations" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."attendance_records" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."halaqa_supervisors" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."halaqa_teachers" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."halaqas" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."profiles" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."recitation_entries" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."sessions" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."smart_plan_events" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."smart_plan_month_archives" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."smart_plan_phase_states" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."smart_plan_phases" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."smart_plans" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."student_categories" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."student_guardians" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."student_halaqa_memberships" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "public"."students" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "rc_internal"."change_log" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "rc_internal"."change_meta" ENABLE ROW LEVEL SECURITY;

ALTER TABLE "rc_internal"."mobile_sync_config" ENABLE ROW LEVEL SECURITY;

CREATE POLICY "assoc_owner_write" ON "public"."associations" AS PERMISSIVE FOR ALL TO "authenticated" USING (( SELECT is_platform_owner() AS is_platform_owner)) WITH CHECK (( SELECT is_platform_owner() AS is_platform_owner));

CREATE POLICY "assoc_read" ON "public"."associations" AS PERMISSIVE FOR SELECT TO "authenticated" USING (((id = ( SELECT my_association() AS my_association)) OR ( SELECT is_platform_owner() AS is_platform_owner)));

CREATE POLICY "attendance_delete" ON "public"."attendance_records" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = attendance_records.session_id) AND can_manage_halaqa(s.halaqa_id)))));

CREATE POLICY "attendance_insert" ON "public"."attendance_records" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK ((can_access_student(student_id) AND (EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = attendance_records.session_id) AND can_manage_halaqa(s.halaqa_id))))));

CREATE POLICY "attendance_select" ON "public"."attendance_records" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_access_student(student_id));

CREATE POLICY "attendance_update" ON "public"."attendance_records" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = attendance_records.session_id) AND can_manage_halaqa(s.halaqa_id)))));

CREATE POLICY "phase4_record_delete_scope" ON "public"."attendance_records" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true));

CREATE POLICY "phase4_record_insert_scope" ON "public"."attendance_records" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));

CREATE POLICY "phase4_record_read_scope" ON "public"."attendance_records" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, false));

CREATE POLICY "phase4_record_update_scope" ON "public"."attendance_records" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true)) WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));

CREATE POLICY "rc18_guardian_attendance_privacy" ON "public"."attendance_records" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(student_id)));

CREATE POLICY "rc66_assoc_isolation" ON "public"."attendance_records" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."attendance_records" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."attendance_records" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."attendance_records" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));

CREATE POLICY "halaqa_supervisors_delete" ON "public"."halaqa_supervisors" AS PERMISSIVE FOR DELETE TO "authenticated" USING (( SELECT is_admin() AS is_admin));

CREATE POLICY "halaqa_supervisors_insert" ON "public"."halaqa_supervisors" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (( SELECT is_admin() AS is_admin));

CREATE POLICY "halaqa_supervisors_select" ON "public"."halaqa_supervisors" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (supervisor_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR is_halaqa_teacher(halaqa_id)));

CREATE POLICY "rc66_assoc_isolation" ON "public"."halaqa_supervisors" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."halaqa_supervisors" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."halaqa_supervisors" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."halaqa_supervisors" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

CREATE POLICY "halaqa_teachers_delete" ON "public"."halaqa_teachers" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id)));

CREATE POLICY "halaqa_teachers_insert" ON "public"."halaqa_teachers" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id)));

CREATE POLICY "halaqa_teachers_select" ON "public"."halaqa_teachers" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_access_halaqa(halaqa_id));

CREATE POLICY "halaqa_teachers_update" ON "public"."halaqa_teachers" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id)));

CREATE POLICY "rc66_assoc_isolation" ON "public"."halaqa_teachers" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."halaqa_teachers" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."halaqa_teachers" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."halaqa_teachers" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id))));

CREATE POLICY "halaqas_delete" ON "public"."halaqas" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(id)));

CREATE POLICY "halaqas_insert" ON "public"."halaqas" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK ((("current_role"() = ANY (ARRAY['admin'::app_role, 'supervisor'::app_role])) AND (( SELECT is_admin() AS is_admin) OR (supervisor_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)))));

CREATE POLICY "halaqas_select" ON "public"."halaqas" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_access_halaqa(id));

CREATE POLICY "halaqas_update" ON "public"."halaqas" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(id))) WITH CHECK ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(id)));

CREATE POLICY "rc66_assoc_isolation" ON "public"."halaqas" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));

CREATE POLICY "rc66_assoc_write_del" ON "public"."halaqas" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(association_id)));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."halaqas" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(association_id)));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."halaqas" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(association_id))) WITH CHECK (assoc_writable(COALESCE(association_id)));

CREATE POLICY "profiles_select" ON "public"."profiles" AS PERMISSIVE FOR SELECT TO "authenticated" USING (can_view_profile(id));

CREATE POLICY "profiles_update" ON "public"."profiles" AS PERMISSIVE FOR UPDATE TO "authenticated" USING (((id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR ( SELECT is_admin() AS is_admin))) WITH CHECK (((id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR ( SELECT is_admin() AS is_admin)));

CREATE POLICY "rc66_assoc_isolation" ON "public"."profiles" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));

CREATE POLICY "rc66_assoc_write_del" ON "public"."profiles" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(association_id)));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."profiles" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(association_id)));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."profiles" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(association_id))) WITH CHECK (assoc_writable(COALESCE(association_id)));

CREATE POLICY "phase4_record_delete_scope" ON "public"."recitation_entries" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true));

CREATE POLICY "phase4_record_insert_scope" ON "public"."recitation_entries" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));

CREATE POLICY "phase4_record_read_scope" ON "public"."recitation_entries" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, false));

CREATE POLICY "phase4_record_update_scope" ON "public"."recitation_entries" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (halaqati_scope_private.may_access_record(session_id, student_id, true)) WITH CHECK (halaqati_scope_private.may_access_record(session_id, student_id, true));

CREATE POLICY "rc18_guardian_recitations_privacy" ON "public"."recitation_entries" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(student_id)));

CREATE POLICY "rc66_assoc_isolation" ON "public"."recitation_entries" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."recitation_entries" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."recitation_entries" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."recitation_entries" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "recitation_delete" ON "public"."recitation_entries" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = recitation_entries.session_id) AND can_manage_halaqa(s.halaqa_id)))));

CREATE POLICY "recitation_insert" ON "public"."recitation_entries" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK ((can_access_student(student_id) AND (EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = recitation_entries.session_id) AND can_manage_halaqa(s.halaqa_id))))));

CREATE POLICY "recitation_select" ON "public"."recitation_entries" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR can_access_student(student_id)));

CREATE POLICY "recitation_update" ON "public"."recitation_entries" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM sessions s
  WHERE ((s.id = recitation_entries.session_id) AND can_manage_halaqa(s.halaqa_id)))));

CREATE POLICY "phase4_sessions_delete_scope" ON "public"."sessions" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (can_manage_halaqa(halaqa_id));

CREATE POLICY "phase4_sessions_insert_scope" ON "public"."sessions" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (can_manage_halaqa(halaqa_id));

CREATE POLICY "phase4_sessions_read_scope" ON "public"."sessions" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (can_access_halaqa(halaqa_id));

CREATE POLICY "phase4_sessions_write_scope" ON "public"."sessions" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (can_manage_halaqa(halaqa_id)) WITH CHECK (can_manage_halaqa(halaqa_id));

CREATE POLICY "rc66_assoc_isolation" ON "public"."sessions" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(assoc_of_halaqa(halaqa_id))) WITH CHECK (assoc_ok(assoc_of_halaqa(halaqa_id)));

CREATE POLICY "rc66_assoc_write_del" ON "public"."sessions" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(assoc_of_halaqa(halaqa_id)));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."sessions" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(assoc_of_halaqa(halaqa_id)));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."sessions" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(assoc_of_halaqa(halaqa_id))) WITH CHECK (assoc_writable(assoc_of_halaqa(halaqa_id)));

CREATE POLICY "sessions_delete" ON "public"."sessions" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id) OR (is_halaqa_teacher(halaqa_id) AND (created_by = ( SELECT ( SELECT auth.uid() AS uid) AS uid)))));

CREATE POLICY "sessions_insert" ON "public"."sessions" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (can_manage_halaqa(halaqa_id));

CREATE POLICY "sessions_select" ON "public"."sessions" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR can_access_halaqa(halaqa_id)));

CREATE POLICY "sessions_update" ON "public"."sessions" AS PERMISSIVE FOR UPDATE TO "authenticated" USING (can_manage_halaqa(halaqa_id));

CREATE POLICY "rc18_guardian_plan_events_privacy" ON "public"."smart_plan_events" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(student_id)));

CREATE POLICY "rc66_assoc_isolation" ON "public"."smart_plan_events" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."smart_plan_events" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."smart_plan_events" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."smart_plan_events" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "smart_plan_events_insert_manage" ON "public"."smart_plan_events" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (((created_by = ( SELECT auth.uid() AS uid)) AND (EXISTS ( SELECT 1
   FROM (smart_plans sp
     JOIN students s ON (((s.id = smart_plan_events.student_id) AND (s.halaqa_id = sp.halaqa_id))))
  WHERE ((sp.id = smart_plan_events.plan_id) AND ((sp.student_id IS NULL) OR (sp.student_id = smart_plan_events.student_id)) AND (( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
           FROM halaqa_teachers ht
          WHERE ((ht.halaqa_id = sp.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM halaqa_supervisors hs
          WHERE ((hs.halaqa_id = sp.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid)))))))))));

CREATE POLICY "smart_plan_events_select_access" ON "public"."smart_plan_events" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM smart_plans sp
  WHERE (sp.id = smart_plan_events.plan_id))));

CREATE POLICY "rc18_month_archive_select" ON "public"."smart_plan_month_archives" AS PERMISSIVE FOR SELECT TO "authenticated" USING (rc18_can_view_student(student_id));

CREATE POLICY "rc66_assoc_isolation" ON "public"."smart_plan_month_archives" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."smart_plan_month_archives" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."smart_plan_month_archives" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."smart_plan_month_archives" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

CREATE POLICY "rc18_guardian_phase_states_privacy" ON "public"."smart_plan_phase_states" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(student_id)));

CREATE POLICY "rc66_assoc_isolation" ON "public"."smart_plan_phase_states" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."smart_plan_phase_states" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."smart_plan_phase_states" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."smart_plan_phase_states" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));

CREATE POLICY "smart_plan_phase_states_manage_access" ON "public"."smart_plan_phase_states" AS PERMISSIVE FOR ALL TO "authenticated" USING (rc2750_can_manage_plan_phase(phase_id)) WITH CHECK (rc2750_can_manage_plan_phase(phase_id));

CREATE POLICY "smart_plan_phase_states_select_access" ON "public"."smart_plan_phase_states" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((rc2750_can_manage_plan_phase(phase_id) OR (EXISTS ( SELECT 1
   FROM student_guardians sg
  WHERE ((sg.student_id = smart_plan_phase_states.student_id) AND (sg.guardian_id = ( SELECT auth.uid() AS uid)))))));

CREATE POLICY "rc66_assoc_isolation" ON "public"."smart_plan_phases" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."smart_plan_phases" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."smart_plan_phases" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."smart_plan_phases" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));

CREATE POLICY "smart_plan_phases_manage_access" ON "public"."smart_plan_phases" AS PERMISSIVE FOR ALL TO "authenticated" USING ((EXISTS ( SELECT 1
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

CREATE POLICY "smart_plan_phases_select_access" ON "public"."smart_plan_phases" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((EXISTS ( SELECT 1
   FROM smart_plans sp
  WHERE ((sp.id = smart_plan_phases.plan_id) AND (( SELECT is_admin() AS is_admin) OR (sp.created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
           FROM halaqa_teachers ht
          WHERE ((ht.halaqa_id = sp.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM halaqa_supervisors hs
          WHERE ((hs.halaqa_id = sp.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
           FROM (students s
             JOIN student_guardians sg ON ((sg.student_id = s.id)))
          WHERE ((sg.guardian_id = ( SELECT auth.uid() AS uid)) AND (s.halaqa_id = sp.halaqa_id) AND ((sp.student_id IS NULL) OR (sp.student_id = s.id))))))))));

CREATE POLICY "rc66_assoc_isolation" ON "public"."smart_plans" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."smart_plans" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."smart_plans" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."smart_plans" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

CREATE POLICY "smart_plans_delete_manage" ON "public"."smart_plans" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid)))))));

CREATE POLICY "smart_plans_insert_manage" ON "public"."smart_plans" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (((created_by = ( SELECT auth.uid() AS uid)) AND (( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))))));

CREATE POLICY "smart_plans_select_access" ON "public"."smart_plans" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (created_by = ( SELECT auth.uid() AS uid)) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM (students s
     JOIN student_guardians sg ON ((sg.student_id = s.id)))
  WHERE ((sg.guardian_id = ( SELECT auth.uid() AS uid)) AND (s.halaqa_id = smart_plans.halaqa_id) AND ((smart_plans.scope_type = 'halaqa'::text) OR ((smart_plans.scope_type = 'category'::text) AND (smart_plans.category_id = s.category_id)) OR ((smart_plans.scope_type = 'student'::text) AND (smart_plans.student_id = s.id))))))));

CREATE POLICY "smart_plans_update_manage" ON "public"."smart_plans" AS PERMISSIVE FOR UPDATE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid))))))) WITH CHECK ((( SELECT is_admin() AS is_admin) OR (EXISTS ( SELECT 1
   FROM halaqa_teachers ht
  WHERE ((ht.halaqa_id = smart_plans.halaqa_id) AND (ht.teacher_id = ( SELECT auth.uid() AS uid))))) OR (EXISTS ( SELECT 1
   FROM halaqa_supervisors hs
  WHERE ((hs.halaqa_id = smart_plans.halaqa_id) AND (hs.supervisor_id = ( SELECT auth.uid() AS uid)))))));

CREATE POLICY "rc66_assoc_isolation" ON "public"."student_categories" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."student_categories" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."student_categories" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."student_categories" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

CREATE POLICY "student_categories_delete" ON "public"."student_categories" AS PERMISSIVE FOR DELETE TO PUBLIC USING (can_manage_halaqa(halaqa_id));

CREATE POLICY "student_categories_insert" ON "public"."student_categories" AS PERMISSIVE FOR INSERT TO PUBLIC WITH CHECK (can_manage_halaqa(halaqa_id));

CREATE POLICY "student_categories_select" ON "public"."student_categories" AS PERMISSIVE FOR SELECT TO PUBLIC USING (can_access_halaqa(halaqa_id));

CREATE POLICY "student_categories_update" ON "public"."student_categories" AS PERMISSIVE FOR UPDATE TO PUBLIC USING (can_manage_halaqa(halaqa_id)) WITH CHECK (can_manage_halaqa(halaqa_id));

CREATE POLICY "guardians_delete" ON "public"."student_guardians" AS PERMISSIVE FOR DELETE TO "authenticated" USING (can_administer_student(student_id));

CREATE POLICY "guardians_insert" ON "public"."student_guardians" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (can_administer_student(student_id));

CREATE POLICY "guardians_select" ON "public"."student_guardians" AS PERMISSIVE FOR SELECT TO "authenticated" USING (((guardian_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR can_access_student(student_id)));

CREATE POLICY "guardians_update" ON "public"."student_guardians" AS PERMISSIVE FOR UPDATE TO "authenticated" USING (can_administer_student(student_id));

CREATE POLICY "rc66_assoc_isolation" ON "public"."student_guardians" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."student_guardians" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."student_guardians" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."student_guardians" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_isolation" ON "public"."student_halaqa_memberships" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_write_del" ON "public"."student_halaqa_memberships" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."student_halaqa_memberships" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."student_halaqa_memberships" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));

CREATE POLICY "student_halaqa_memberships_delete" ON "public"."student_halaqa_memberships" AS PERMISSIVE FOR DELETE TO "authenticated" USING (can_manage_halaqa(halaqa_id));

CREATE POLICY "student_halaqa_memberships_insert" ON "public"."student_halaqa_memberships" AS PERMISSIVE FOR INSERT TO "authenticated" WITH CHECK (rc21_can_manage_membership(student_id, halaqa_id));

CREATE POLICY "student_halaqa_memberships_select" ON "public"."student_halaqa_memberships" AS PERMISSIVE FOR SELECT TO "authenticated" USING (rc21_can_view_membership(student_id, halaqa_id));

CREATE POLICY "student_halaqa_memberships_update" ON "public"."student_halaqa_memberships" AS PERMISSIVE FOR UPDATE TO "authenticated" USING (rc21_can_manage_membership(student_id, halaqa_id)) WITH CHECK (rc21_can_manage_membership(student_id, halaqa_id));

CREATE POLICY "phase4_students_delete_scope" ON "public"."students" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (can_manage_halaqa(halaqa_id));

CREATE POLICY "phase4_students_insert_scope" ON "public"."students" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (can_manage_halaqa(halaqa_id));

CREATE POLICY "phase4_students_read_scope" ON "public"."students" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (halaqati_scope_private.may_read_student(id));

CREATE POLICY "phase4_students_update_scope" ON "public"."students" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (can_manage_halaqa(halaqa_id)) WITH CHECK (can_manage_halaqa(halaqa_id));

CREATE POLICY "rc18_guardian_students_privacy" ON "public"."students" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((("current_role"() IS DISTINCT FROM 'guardian'::app_role) OR rc18_guardian_owns_student(id)));

CREATE POLICY "rc66_assoc_isolation" ON "public"."students" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));

CREATE POLICY "rc66_assoc_write_del" ON "public"."students" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_writable(COALESCE(association_id)));

CREATE POLICY "rc66_assoc_write_ins" ON "public"."students" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_writable(COALESCE(association_id)));

CREATE POLICY "rc66_assoc_write_upd" ON "public"."students" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_writable(COALESCE(association_id))) WITH CHECK (assoc_writable(COALESCE(association_id)));

CREATE POLICY "students_delete" ON "public"."students" AS PERMISSIVE FOR DELETE TO "authenticated" USING ((( SELECT is_admin() AS is_admin) AND (status = 'withdrawn'::text)));

CREATE POLICY "students_insert" ON "public"."students" AS PERMISSIVE FOR INSERT TO PUBLIC WITH CHECK (can_manage_halaqa(halaqa_id));

CREATE POLICY "students_secondary_membership_select" ON "public"."students" AS PERMISSIVE FOR SELECT TO "authenticated" USING (rc21_secondary_student_access(id));

CREATE POLICY "students_select" ON "public"."students" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((( SELECT is_admin() AS is_admin) OR is_halaqa_supervisor(halaqa_id) OR is_halaqa_teacher(halaqa_id) OR (user_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)) OR (EXISTS ( SELECT 1
   FROM student_guardians sg
  WHERE ((sg.student_id = students.id) AND (sg.guardian_id = ( SELECT ( SELECT auth.uid() AS uid) AS uid)))))));

CREATE POLICY "students_update" ON "public"."students" AS PERMISSIVE FOR UPDATE TO PUBLIC USING (can_manage_halaqa(halaqa_id)) WITH CHECK (can_manage_halaqa(halaqa_id));

CREATE POLICY "rc_mobile_visible_recitation_events" ON "rc_internal"."change_log" AS PERMISSIVE FOR SELECT TO "authenticated" USING ((rc_internal.mobile_allowed() AND (tbl = 'recitation_entries'::text) AND (mobile_op = ANY (ARRAY['I'::text, 'U'::text])) AND (mobile_xid IS NOT NULL) AND (EXISTS ( SELECT 1
   FROM recitation_entries r
  WHERE (r.id =
        CASE
            WHEN (change_log.row_id ~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'::text) THEN (change_log.row_id)::uuid
            ELSE NULL::uuid
        END)))));

REVOKE ALL ON FUNCTION "rc_internal"."sync_allowed"() FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "rc_internal"."sync_allowed"() TO authenticated;

REVOKE ALL ON FUNCTION "public"."is_platform_owner"() FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."is_platform_owner"() TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."is_platform_owner"() TO anon;

GRANT EXECUTE ON FUNCTION "public"."is_platform_owner"() TO service_role;

REVOKE ALL ON FUNCTION "public"."current_role"() FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."current_role"() TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."current_role"() TO service_role;

REVOKE ALL ON FUNCTION "public"."is_admin"() FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."is_admin"() TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."is_admin"() TO service_role;

REVOKE ALL ON FUNCTION "public"."can_access_student"(sid uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."can_access_student"(sid uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."can_access_student"(sid uuid) TO service_role;

REVOKE ALL ON FUNCTION "rc_internal"."log_change"() FROM PUBLIC, authenticated,anon,service_role;

REVOKE ALL ON FUNCTION "rc_internal"."mobile_meta"() FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "rc_internal"."mobile_meta"() TO authenticated;

REVOKE ALL ON FUNCTION "rc_internal"."mobile_open"(p text) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "rc_internal"."mobile_open"(p text) TO authenticated;

REVOKE ALL ON FUNCTION "rc_internal"."mobile_allowed"() FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "rc_internal"."mobile_allowed"() TO authenticated;

REVOKE ALL ON FUNCTION "rc_internal"."mobile_seal"(p jsonb) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "rc_internal"."mobile_seal"(p jsonb) TO authenticated;

REVOKE ALL ON FUNCTION "public"."rc_mobile_delta_v2"(p_dataset text, p_cursor text, p_from date, p_to date) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc_mobile_delta_v2"(p_dataset text, p_cursor text, p_from date, p_to date) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc_mobile_delta_v2"(p_dataset text, p_cursor text, p_from date, p_to date) TO service_role;

REVOKE ALL ON FUNCTION "public"."rc_mobile_delta_batch_v2"(p_requests jsonb) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc_mobile_delta_batch_v2"(p_requests jsonb) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc_mobile_delta_batch_v2"(p_requests jsonb) TO service_role;

REVOKE ALL ON FUNCTION "public"."can_view_profile"(pid uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."can_view_profile"(pid uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."can_view_profile"(pid uuid) TO service_role;

REVOKE ALL ON FUNCTION "rc_internal"."prune_change_log"(p_keep interval) FROM PUBLIC, authenticated,anon,service_role;

REVOKE ALL ON FUNCTION "public"."assoc_of_halaqa"(h uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_halaqa"(h uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_halaqa"(h uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."assoc_of_plan"(p uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_plan"(p uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_plan"(p uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."assoc_of_profile"(p uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_profile"(p uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_profile"(p uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."assoc_of_session"(s uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_session"(s uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_session"(s uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."assoc_of_student"(s uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_student"(s uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."assoc_of_student"(s uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."assoc_ok"(a uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."assoc_ok"(a uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."assoc_ok"(a uuid) TO anon;

GRANT EXECUTE ON FUNCTION "public"."assoc_ok"(a uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."assoc_writable"(a uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."assoc_writable"(a uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."assoc_writable"(a uuid) TO anon;

GRANT EXECUTE ON FUNCTION "public"."assoc_writable"(a uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."can_access_halaqa"(hid uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."can_access_halaqa"(hid uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."can_access_halaqa"(hid uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."can_administer_student"(sid uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."can_administer_student"(sid uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."can_administer_student"(sid uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."can_manage_halaqa"(hid uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."can_manage_halaqa"(hid uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."can_manage_halaqa"(hid uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."halaqati_smallint_array_between"(items smallint[], minimum smallint, maximum smallint) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."halaqati_smallint_array_between"(items smallint[], minimum smallint, maximum smallint) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."halaqati_smallint_array_between"(items smallint[], minimum smallint, maximum smallint) TO service_role;

REVOKE ALL ON FUNCTION "public"."is_halaqa_supervisor"(hid uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."is_halaqa_supervisor"(hid uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."is_halaqa_supervisor"(hid uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."is_halaqa_teacher"(hid uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."is_halaqa_teacher"(hid uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."is_halaqa_teacher"(hid uuid) TO service_role;

REVOKE ALL ON FUNCTION "halaqati_scope_private"."may_access_record"(p_session uuid, p_student uuid, p_write boolean) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "halaqati_scope_private"."may_access_record"(p_session uuid, p_student uuid, p_write boolean) TO authenticated;

REVOKE ALL ON FUNCTION "halaqati_scope_private"."may_read_student"(p_student uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "halaqati_scope_private"."may_read_student"(p_student uuid) TO authenticated;

REVOKE ALL ON FUNCTION "public"."my_association"() FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."my_association"() TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."my_association"() TO anon;

GRANT EXECUTE ON FUNCTION "public"."my_association"() TO service_role;

REVOKE ALL ON FUNCTION "public"."rc18_can_manage_student"(p_student_id uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc18_can_manage_student"(p_student_id uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc18_can_manage_student"(p_student_id uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."rc18_can_view_student"(p_student_id uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc18_can_view_student"(p_student_id uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc18_can_view_student"(p_student_id uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."rc18_guardian_owns_student"(p_student_id uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc18_guardian_owns_student"(p_student_id uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc18_guardian_owns_student"(p_student_id uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."rc21_can_manage_membership"(p_student_id uuid, p_halaqa_id uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc21_can_manage_membership"(p_student_id uuid, p_halaqa_id uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc21_can_manage_membership"(p_student_id uuid, p_halaqa_id uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."rc21_can_view_membership"(p_student_id uuid, p_halaqa_id uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc21_can_view_membership"(p_student_id uuid, p_halaqa_id uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc21_can_view_membership"(p_student_id uuid, p_halaqa_id uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."rc21_secondary_student_access"(p_student_id uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc21_secondary_student_access"(p_student_id uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc21_secondary_student_access"(p_student_id uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."rc2750_can_manage_plan_phase"(p_phase_id uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc2750_can_manage_plan_phase"(p_phase_id uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc2750_can_manage_plan_phase"(p_phase_id uuid) TO service_role;

REVOKE ALL ON FUNCTION "public"."rc86_admin_scope_halaqa"(hid uuid) FROM PUBLIC, authenticated,anon,service_role;

GRANT EXECUTE ON FUNCTION "public"."rc86_admin_scope_halaqa"(hid uuid) TO authenticated;

GRANT EXECUTE ON FUNCTION "public"."rc86_admin_scope_halaqa"(hid uuid) TO service_role;

INSERT INTO rc_internal.mobile_sync_config(singleton,epoch,secret) VALUES(true,gen_random_uuid(),'synthetic-fixture-key-not-production');

INSERT INTO rc_internal.change_meta(key,val) VALUES('mobile_prune_generation',0);

SELECT 'A12 fixture catalog subset installed' AS result;
