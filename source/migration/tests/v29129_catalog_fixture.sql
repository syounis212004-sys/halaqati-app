-- Isolated schema reconstruction from production catalogs; no production rows or credentials.
CREATE ROLE anon NOLOGIN;
CREATE ROLE authenticated NOLOGIN;
CREATE SCHEMA auth;
CREATE SCHEMA extensions;
CREATE EXTENSION pgcrypto WITH SCHEMA extensions;
CREATE EXTENSION "uuid-ossp" WITH SCHEMA extensions;
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$select nullif(current_setting('fixture.actor',true),'')::uuid$$;
SET search_path=public,extensions;
SET check_function_bodies=off;
CREATE TYPE public."activity_type" AS ENUM ('new_hifz','review_near','review_far','sard','tilawah','test','tathbit');
CREATE TYPE public."announcement_audience" AS ENUM ('all','teachers','guardians','students');
CREATE TYPE public."app_role" AS ENUM ('admin','supervisor','teacher','guardian','student','observer');
CREATE TYPE public."attendance_status" AS ENUM ('present','absent','excused','late');
CREATE TYPE public."behavior_level" AS ENUM ('excellent','good','normal','needs_attention','warning');
CREATE TYPE public."session_type" AS ENUM ('tasmee','sard','review','test','tajweed','lesson','other','tilawah');
CREATE TABLE public."profiles" (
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
CREATE TABLE public."halaqas" (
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
CREATE TABLE public."students" (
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
CREATE TABLE public."student_categories" (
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
CREATE TABLE public."halaqa_teachers" (
"halaqa_id" uuid NOT NULL,
"teacher_id" uuid NOT NULL,
"is_primary" boolean DEFAULT false NOT NULL,
"joined_at" date DEFAULT CURRENT_DATE NOT NULL
);
CREATE TABLE public."halaqa_supervisors" (
"halaqa_id" uuid NOT NULL,
"supervisor_id" uuid NOT NULL,
"created_at" timestamp with time zone DEFAULT now() NOT NULL,
"created_by" uuid
);
CREATE TABLE public."student_guardians" (
"student_id" uuid NOT NULL,
"guardian_id" uuid NOT NULL,
"relation" text DEFAULT 'ولي أمر'::text,
"is_primary" boolean DEFAULT false NOT NULL,
"created_at" timestamp with time zone DEFAULT now() NOT NULL
);
CREATE TABLE public."student_halaqa_memberships" (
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
CREATE TABLE public."donor_halaqas" (
"donor_id" uuid NOT NULL,
"halaqa_id" uuid NOT NULL,
"active" boolean DEFAULT true NOT NULL,
"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
CREATE TABLE public."monthly_award_months" (
"month" date NOT NULL,
"status" text DEFAULT 'draft'::text NOT NULL,
"computed_at" timestamp with time zone,
"approved_by" uuid,
"approved_at" timestamp with time zone
);
CREATE TABLE public."monthly_awards" (
"id" uuid DEFAULT gen_random_uuid() NOT NULL,
"month" date NOT NULL,
"scope" text NOT NULL,
"halaqa_id" uuid,
"category_id" uuid,
"student_id" uuid NOT NULL,
"track" text NOT NULL,
"rank" integer,
"eligible" boolean DEFAULT false NOT NULL,
"total_score" numeric,
"hifz_pct" numeric,
"sard_pct" numeric,
"tathbit_pct" numeric,
"attendance_pct" numeric,
"behavior_score" numeric,
"quality_score" numeric,
"pages" numeric,
"unexcused_absences" integer,
"reason" text,
"created_at" timestamp with time zone DEFAULT now() NOT NULL,
"run_at" timestamp with time zone
);
CREATE TABLE public."smart_plans" (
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
CREATE TABLE public."smart_plan_phases" (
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
CREATE TABLE public."smart_plan_phase_states" (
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
CREATE TABLE public."sessions" (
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
CREATE TABLE public."attendance_records" (
"id" uuid DEFAULT gen_random_uuid() NOT NULL,
"session_id" uuid NOT NULL,
"student_id" uuid NOT NULL,
"status" attendance_status DEFAULT 'present'::attendance_status NOT NULL,
"excuse_reason" text,
"arrival_minutes_late" integer DEFAULT 0 NOT NULL,
"recorded_by" uuid,
"recorded_at" timestamp with time zone DEFAULT now() NOT NULL
);
CREATE TABLE public."recitation_entries" (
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
CREATE TABLE public."student_daily_notes" (
"id" uuid DEFAULT gen_random_uuid() NOT NULL,
"session_id" uuid NOT NULL,
"student_id" uuid NOT NULL,
"behavior" behavior_level DEFAULT 'normal'::behavior_level NOT NULL,
"behavior_score" smallint,
"teacher_comment" text,
"private_comment" text,
"homework" text,
"parent_visible" boolean DEFAULT true NOT NULL,
"created_by" uuid,
"created_at" timestamp with time zone DEFAULT now() NOT NULL,
"activity_score" numeric(8,2),
"activity_max_score" numeric(8,2),
"participation" text
);
CREATE TABLE public."student_exams" (
"id" uuid DEFAULT gen_random_uuid() NOT NULL,
"student_id" uuid NOT NULL,
"halaqa_id" uuid,
"examiner_id" uuid,
"exam_date" date DEFAULT CURRENT_DATE NOT NULL,
"kind" text NOT NULL,
"from_juz" integer,
"to_juz" integer,
"label" text NOT NULL,
"mode" text DEFAULT 'hifz'::text NOT NULL,
"scoring" text DEFAULT 'deduction'::text NOT NULL,
"mistakes" integer DEFAULT 0 NOT NULL,
"hesitations" integer DEFAULT 0 NOT NULL,
"prompts" integer DEFAULT 0 NOT NULL,
"questions" jsonb,
"score" numeric NOT NULL,
"pass_mark" numeric DEFAULT 80 NOT NULL,
"passed" boolean NOT NULL,
"attempt" integer DEFAULT 1 NOT NULL,
"notes" text,
"certificate_id" uuid,
"created_at" timestamp with time zone DEFAULT now() NOT NULL,
"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
CREATE TABLE public."educational_assessments" (
"session_id" uuid NOT NULL,
"student_id" uuid NOT NULL,
"metric" text NOT NULL,
"score" smallint NOT NULL,
"recorded_by" uuid,
"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
CREATE TABLE public."notifications" (
"id" uuid DEFAULT gen_random_uuid() NOT NULL,
"recipient_id" uuid NOT NULL,
"sender_id" uuid,
"halaqa_id" uuid,
"student_id" uuid,
"session_id" uuid,
"kind" text DEFAULT 'system'::text NOT NULL,
"title" text NOT NULL,
"body" text NOT NULL,
"source_key" text NOT NULL,
"deep_link" text,
"data" jsonb DEFAULT '{}'::jsonb NOT NULL,
"read_at" timestamp with time zone,
"push_status" text DEFAULT 'pending'::text NOT NULL,
"push_error" text,
"created_at" timestamp with time zone DEFAULT now() NOT NULL,
"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
CREATE TABLE public."smart_plan_events" (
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
CREATE TABLE public."centers" (
"id" uuid DEFAULT gen_random_uuid() NOT NULL,
"association_id" uuid,
"name" text NOT NULL,
"kind" text DEFAULT 'center'::text NOT NULL,
"manager_id" uuid,
"active" boolean DEFAULT true NOT NULL,
"created_at" timestamp with time zone DEFAULT now() NOT NULL,
"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
"logo_path" text
);
CREATE TABLE public."certificates" (
"id" uuid DEFAULT gen_random_uuid() NOT NULL,
"certificate_number" text,
"student_id" uuid NOT NULL,
"halaqa_id" uuid,
"certificate_type" text NOT NULL,
"title" text DEFAULT ''::text NOT NULL,
"issue_date" date,
"status" text DEFAULT 'draft'::text NOT NULL,
"source_plan_id" uuid,
"source_phase_id" uuid,
"template_id" uuid,
"parent_certificate_id" uuid,
"start_surah" smallint,
"start_ayah" integer,
"end_surah" smallint,
"end_ayah" integer,
"start_page" numeric(8,2),
"end_page" numeric(8,2),
"pages_count" numeric(10,2),
"juz_count" numeric(8,2),
"snapshot" jsonb DEFAULT '{}'::jsonb NOT NULL,
"created_by" uuid DEFAULT auth.uid(),
"issued_by" uuid,
"created_at" timestamp with time zone DEFAULT now() NOT NULL,
"issued_at" timestamp with time zone,
"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
"series_key" text,
"series_code_at_issue" text,
"current_revision_id" uuid,
"revision_count" integer DEFAULT 0 NOT NULL,
"legacy_number" boolean DEFAULT false NOT NULL,
"legacy_partial" boolean DEFAULT false NOT NULL,
"void_reason" text
);
CREATE TABLE public."certificate_revisions" (
"id" uuid DEFAULT gen_random_uuid() NOT NULL,
"certificate_id" uuid NOT NULL,
"revision_no" integer NOT NULL,
"render_snapshot" jsonb NOT NULL,
"content_hash" text NOT NULL,
"note" text,
"created_by" uuid DEFAULT auth.uid(),
"created_at" timestamp with time zone DEFAULT now() NOT NULL
);
CREATE TABLE public."certificate_series" (
"series_key" text NOT NULL,
"code" text NOT NULL,
"arabic_label" text NOT NULL,
"active" boolean DEFAULT true NOT NULL,
"created_by" uuid DEFAULT auth.uid(),
"created_at" timestamp with time zone DEFAULT now() NOT NULL,
"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
CREATE TABLE public."certificate_number_counters" (
"issue_year" integer NOT NULL,
"last_value" bigint DEFAULT 0 NOT NULL,
"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
"series_key" text NOT NULL
);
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
CREATE OR REPLACE FUNCTION public.rc121_certificate_scope_guard()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
declare
  student_halaqa uuid;
  source_plan uuid;
  source_type text;
begin
  select s.halaqa_id
  into student_halaqa
  from public.students s
  where s.id=new.student_id;

  if not found then
    raise exception 'RC12.1: certificate student not found';
  end if;

  if new.halaqa_id is null then
    new.halaqa_id := student_halaqa;

  elsif student_halaqa is distinct from new.halaqa_id then
    raise exception 'RC12.1: certificate halaqa does not match student halaqa';
  end if;

  if new.source_phase_id is not null then
    select p.plan_id,p.phase_type
    into source_plan,source_type
    from public.smart_plan_phases p
    where p.id=new.source_phase_id;

    if not found then
      raise exception 'RC12.1: source phase not found';
    end if;

    if new.source_plan_id is null then
      new.source_plan_id := source_plan;

    elsif new.source_plan_id is distinct from source_plan then
      raise exception 'RC12.1: source phase does not belong to source plan';
    end if;

    if new.certificate_type in ('hifz','sard')
       and source_type is distinct from new.certificate_type then
      raise exception 'RC12.1: certificate type does not match source phase';
    end if;
  end if;

  if new.source_plan_id is not null and not exists (
    select 1
    from public.smart_plans sp
    where sp.id=new.source_plan_id
      and sp.halaqa_id=student_halaqa
      and (
        sp.student_id is null
        or sp.student_id=new.student_id
      )
  ) then
    raise exception 'RC12.1: source plan does not belong to certificate student/halaqa';
  end if;

  if tg_op='INSERT'
     and new.status='draft'
     and new.certificate_number is not null then
    raise exception 'RC12.1: draft certificate numbers are allocated only at issue time';
  end if;

  if tg_op='UPDATE'
     and old.status='draft'
     and new.status='draft'
     and new.certificate_number is distinct from old.certificate_number then
    raise exception 'RC12.1: draft certificate number cannot be edited directly';
  end if;

  return new;
end;
$function$;
CREATE OR REPLACE FUNCTION public.rc152_roll_tathbit_months_core()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_frozen int := 0; v_created int := 0;
  v_month_start date := date_trunc('month', current_date)::date;
  v_month_end date := (date_trunc('month', current_date) + interval '1 month - 1 day')::date;
  r record;
  v_anchor record;
  v_next jsonb;
  v_route text;
  v_continuous boolean;
begin
  perform pg_advisory_xact_lock(hashtext('halaqati:rc152_roll_tathbit_months_core'));
  -- RC43: an auto-extended plan of an earlier month never blocks the new month: it ends on the last day of its own month,
  -- so the freeze below closes it with the pages the student actually did and the new month's plan is created.
  update public.smart_plans p
     set end_date = (p.period_month + interval '1 month - 1 day')::date, updated_at = now()
   where p.plan_type = 'tathbit' and p.frozen_at is null and p.status <> 'archived' and coalesce(p.legacy, false) = false
     and p.period_month is not null and p.period_month < v_month_start and p.end_date >= v_month_start;

  with done as (
    select p.id, p.target_pages,
           coalesce(sum(e.pages_count) filter (
             where e.activity_type::text in ('tathbit','review_far')
               and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
           ), 0) as pages,
           count(e.id) filter (
             where e.activity_type::text in ('tathbit','review_far')
               and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
           ) as sessions
      from public.smart_plans p
      left join public.recitation_entries e on e.plan_id = p.id
     where p.plan_type = 'tathbit' and p.frozen_at is null and p.end_date < current_date and p.status <> 'archived'
     group by p.id, p.target_pages
  )
  update public.smart_plans p
     set status = 'completed', frozen_at = now(),
         frozen_summary = jsonb_build_object(
           'completed_pages', d.pages, 'target_pages', d.target_pages, 'recitations', d.sessions,
           'percent', case when d.target_pages > 0 then round(least(100, d.pages * 100.0 / d.target_pages), 1) else 0 end,
           'frozen_on', current_date)
    from done d where d.id = p.id;
  get diagnostics v_frozen = row_count;

  for r in
    select distinct on (s.id) s.id as sid, s.halaqa_id as shalaqa, p.*
      from public.students s
      join public.smart_plans p on p.student_id = s.id and p.plan_type = 'tathbit' and p.legacy = false
     where s.track_code = 'tathbit' and coalesce(s.status::text, 'active') = 'active' and s.withdrawn_at is null
       and exists (select 1 from public.halaqas h where h.id=s.halaqa_id and coalesce(h.halaqa_type,'regular')='regular')
       and not exists (select 1 from public.smart_plans q
                        where q.student_id = s.id and q.plan_type = 'tathbit' and q.status <> 'archived'
                          and current_date between q.start_date and q.end_date)
     order by s.id, p.end_date desc
  loop
    select e.end_surah, e.end_ayah
      into v_anchor
      from public.recitation_entries e
      join public.sessions se on se.id = e.session_id and se.status <> 'cancelled'
     where e.student_id = r.sid
       and se.halaqa_id = r.shalaqa
       and se.session_date < v_month_start
       and e.activity_type::text in ('tathbit','review_far')
       and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
       and e.end_surah is not null and e.end_ayah is not null
     order by se.session_date desc, e.created_at desc
     limit 1;

    v_route := coalesce(nullif(r.settings->>'route_direction',''), 'forward_surahs_forward_ayahs');
    v_continuous := coalesce(r.settings->>'tathbit_cycle_mode' = 'continuous', false)
      or (coalesce(r.settings->>'tathbit_cycle_mode', '') = ''
          and r.settings->>'continuation_mode' = 'last_activity'
          and r.range_end_surah is null
          and coalesce(to_jsonb(r.selected_surahs), '[]'::jsonb) = '[]'::jsonb
          and coalesce(to_jsonb(r.selected_juz), '[]'::jsonb) = '[]'::jsonb
          and coalesce(to_jsonb(r.selected_rubs), '[]'::jsonb) = '[]'::jsonb);
    v_next := case when v_anchor.end_surah is not null then public.rc171_next_quran_location(v_anchor.end_surah, v_anchor.end_ayah, v_route) else null end;
    if v_anchor.end_surah is not null and v_next is null then
      if v_continuous and v_route = 'forward_surahs_forward_ayahs' and v_anchor.end_surah = 114 and v_anchor.end_ayah = 6 then
        v_next := jsonb_build_object('surah', 1, 'ayah', 1);
      elsif v_continuous and v_route = 'reverse_surahs_forward_ayahs' and v_anchor.end_surah = 1 and v_anchor.end_ayah = 7 then
        v_next := jsonb_build_object('surah', 114, 'ayah', 1);
      else
        -- A finite/invalid terminal is not permission to restore an old range.
        continue;
      end if;
    end if;

    insert into public.smart_plans (scope_type, halaqa_id, student_id, plan_type, review_tier, title, goal_unit,
      target_units, target_pages, start_date, end_date, schedule_weekdays, catch_up_weekday, max_daily_multiplier,
      auto_extend, quality_gate_enabled, minimum_evaluation, range_start_page, range_end_page, range_start_surah,
      range_start_ayah, range_end_surah, range_end_ayah, selected_surahs, selected_juz, selected_rubs,
      near_revision_pages, far_revision_pages, milestone_mode, milestone_requires_approval, delay_alert_days,
      home_prep_push, status, note, settings, created_by, period_month)
    values ('student', r.shalaqa, r.sid, 'tathbit', 'none',
      'خطة تثبيت ' || to_char(v_month_start, 'YYYY-MM'), r.goal_unit, r.target_units, r.target_pages,
      v_month_start, v_month_end, r.schedule_weekdays, r.catch_up_weekday, r.max_daily_multiplier,
      false, r.quality_gate_enabled, r.minimum_evaluation,
      case when v_next is null then r.range_start_page else null end,
      case when v_next is null then r.range_end_page else null end,
      coalesce((v_next->>'surah')::smallint, r.range_start_surah),
      coalesce((v_next->>'ayah')::smallint, r.range_start_ayah),
      case when v_next is null then r.range_end_surah else null end,
      case when v_next is null then r.range_end_ayah else null end,
      r.selected_surahs, r.selected_juz, r.selected_rubs,
      r.near_revision_pages, r.far_revision_pages, r.milestone_mode, r.milestone_requires_approval, r.delay_alert_days,
      r.home_prep_push, 'active', r.note,
      (r.settings - 'memorization_line_keys') || case when v_continuous then jsonb_build_object('tathbit_cycle_mode','continuous') else '{}'::jsonb end || jsonb_build_object(
        'rolled_from', r.id,
        'continuation_mode', 'last_activity',
        'continuation_anchor_surah', v_anchor.end_surah,
        'continuation_anchor_ayah', v_anchor.end_ayah
      ),
      r.created_by, v_month_start);
    v_created := v_created + 1;
  end loop;
  return jsonb_build_object('frozen', v_frozen, 'created', v_created);
end $function$;
CREATE OR REPLACE FUNCTION public.rc171_next_quran_location(p_surah integer, p_ayah integer, p_route text DEFAULT 'forward_surahs_forward_ayahs'::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 IMMUTABLE
 SET search_path TO 'public'
AS $function$
declare
  v_counts integer[] := array[
    7,286,200,176,120,165,206,75,129,109,123,111,43,52,99,128,111,110,98,135,
    112,78,118,64,77,227,93,88,69,60,34,30,73,54,45,83,182,88,75,85,54,53,89,
    59,37,35,38,29,18,45,60,49,62,55,78,96,29,22,24,13,14,11,11,18,12,12,30,
    52,52,44,28,28,20,56,40,31,50,40,46,42,29,19,36,25,22,17,19,26,30,20,15,
    21,11,8,8,19,5,8,8,11,11,8,3,9,5,4,7,3,6,3,5,4,5,6
  ];
  v_next_surah integer;
begin
  if p_surah not between 1 and 114 or p_ayah < 1 or p_ayah > v_counts[p_surah] then
    return null;
  end if;
  if p_ayah < v_counts[p_surah] then
    return jsonb_build_object('surah',p_surah,'ayah',p_ayah + 1);
  end if;
  if p_route = 'reverse_surahs_forward_ayahs' then
    v_next_surah := p_surah - 1;
    if v_next_surah < 1 then return null; end if;
  else
    v_next_surah := p_surah + 1;
    if v_next_surah > 114 then return null; end if;
  end if;
  return jsonb_build_object('surah',v_next_surah,'ayah',1);
end;
$function$;
CREATE OR REPLACE FUNCTION public.rc24_can_manage_certificate(p_certificate_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'pg_catalog', 'public'
AS $function$

  select exists(

    select 1

    from public.certificates c

    where c.id=p_certificate_id

      and (

        public.is_admin()

        or c.created_by=(
          select auth.uid()
        )

        or exists(
          select 1

          from public.halaqa_teachers ht

          where ht.halaqa_id=c.halaqa_id

            and ht.teacher_id=(
              select auth.uid()
            )
        )

        or exists(
          select 1

          from public.halaqa_supervisors hs

          where hs.halaqa_id=c.halaqa_id

            and hs.supervisor_id=(
              select auth.uid()
            )
        )

      )

  );

$function$;
CREATE OR REPLACE FUNCTION public.rc24_issue_certificate(p_certificate_id uuid, p_series_key text, p_issue_date date, p_render_snapshot jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'pg_catalog', 'public', 'extensions'
AS $function$

declare

  c public.certificates%rowtype;

  v_number text;

  v_code text;

  v_snapshot jsonb;

  v_hash text;

  v_revision_id uuid;

begin

  select *
  into c

  from public.certificates

  where id=p_certificate_id

  for update;

  if not found then

    raise exception
      'RC24: certificate not found';

  end if;

  if not public.rc24_can_manage_certificate(
    p_certificate_id
  ) then

    raise exception
      'RC24: certificate access denied';

  end if;

  if c.status='voided' then

    raise exception
      'RC24: voided certificate cannot be issued';

  end if;

  if c.status='issued' then

    return to_jsonb(c);

  end if;

  if coalesce(
       p_render_snapshot->>'schema',
       ''
     )
     <>
     'halaqati_certificate_render_v2'
  then

    raise exception
      'RC24: invalid render snapshot schema';

  end if;

  if coalesce(
       p_render_snapshot->>'student_name',
       ''
     )=''
     or coalesce(
       p_render_snapshot->>'title',
       ''
     )=''
     or coalesce(
       p_render_snapshot->>'achievement',
       ''
     )=''
  then

    raise exception
      'RC24: incomplete required render content';

  end if;

  if coalesce(
       p_render_snapshot->>'student_id',
       ''
     )
     <>
     c.student_id::text
  then

    raise exception
      'RC24: snapshot student mismatch';

  end if;

  if coalesce(
       p_render_snapshot->>'series_key',
       ''
     )
     <>
     p_series_key
  then

    raise exception
      'RC24: snapshot series mismatch';

  end if;

  if extract(
       year
       from p_issue_date
     )::integer
     <>
     extract(
       year
       from coalesce(
         (
           p_render_snapshot->>'issue_date'
         )::date,
         p_issue_date
       )
     )::integer
  then

    raise exception
      'RC24: snapshot issue year mismatch';

  end if;

  select code
  into v_code

  from public.certificate_series

  where series_key=p_series_key
    and active=true;

  if v_code is null then

    raise exception
      'RC24: certificate series disabled or unknown';

  end if;

  v_number :=
    public.rc24_next_certificate_number(
      p_series_key,
      p_issue_date
    );

  v_snapshot :=
    jsonb_set(
      p_render_snapshot,
      '{official_number}',
      to_jsonb(v_number),
      true
    );

  v_hash :=
    encode(
      digest(
        v_snapshot::text,
        'sha256'
      ),
      'hex'
    );

  insert into public.certificate_revisions(
    certificate_id,
    revision_no,
    render_snapshot,
    content_hash,
    note,
    created_by
  )

  values(
    c.id,
    1,
    v_snapshot,
    v_hash,
    'الإصدار الأول',
    auth.uid()
  )

  returning id
  into v_revision_id;

  update public.certificates

  set
    certificate_number=v_number,

    issue_date=p_issue_date,

    status='issued',

    issued_by=auth.uid(),

    issued_at=now(),

    series_key=p_series_key,

    series_code_at_issue=v_code,

    current_revision_id=v_revision_id,

    revision_count=1,

    legacy_number=false,

    legacy_partial=false,

    snapshot=
      jsonb_build_object(
        'schema',
        'halaqati_certificate_archive_lite_v2',

        'student_name',
        v_snapshot->>'student_name',

        'series_key',
        p_series_key,

        'revision_no',
        1,

        'render_schema',
        'halaqati_certificate_render_v2',

        'storage_policy',
        'metadata_only_no_pdf_no_assets'
      ),

    updated_at=now()

  where id=c.id

  returning *
  into c;

  return
    to_jsonb(c)

    ||

    jsonb_build_object(
      'revision_id',
      v_revision_id,

      'revision_no',
      1,

      'render_snapshot',
      v_snapshot
    );

end;

$function$;
CREATE OR REPLACE FUNCTION public.rc24_next_certificate_number(p_series_key text, p_issue_date date DEFAULT CURRENT_DATE)
 RETURNS text
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'pg_catalog', 'public'
AS $function$

declare

  v_year integer :=
    extract(
      year
      from coalesce(
        p_issue_date,
        current_date
      )
    )::integer;

  v_code text;
  v_seq bigint;

begin

  if not (
    public.is_admin()
    or public.current_role()::text in (
      'teacher',
      'supervisor'
    )
  ) then

    raise exception
      'RC24: certificate numbering is restricted to staff';

  end if;

  select code
  into v_code

  from public.certificate_series

  where series_key=p_series_key
    and active=true;

  if v_code is null then

    raise exception
      'RC24: certificate series disabled or unknown';

  end if;

  insert into public.certificate_number_counters(
    issue_year,
    series_key,
    last_value,
    updated_at
  )

  values(
    v_year,
    p_series_key,
    1,
    now()
  )

  on conflict(
    issue_year,
    series_key
  )

  do update set

    last_value=
      public.certificate_number_counters.last_value+1,

    updated_at=
      now()

  returning last_value
  into v_seq;

  return
    'HAL-CERT-'
    ||
    v_year::text
    ||
    '-'
    ||
    v_code
    ||
    '-'
    ||
    lpad(
      v_seq::text,
      5,
      '0'
    );

end;

$function$;
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_pkey" PRIMARY KEY (id);
ALTER TABLE public."centers" ADD CONSTRAINT "centers_pkey" PRIMARY KEY (id);
ALTER TABLE public."certificate_number_counters" ADD CONSTRAINT "certificate_number_counters_pkey" PRIMARY KEY (issue_year, series_key);
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_pkey" PRIMARY KEY (id);
ALTER TABLE public."certificate_series" ADD CONSTRAINT "certificate_series_pkey" PRIMARY KEY (series_key);
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_pkey" PRIMARY KEY (id);
ALTER TABLE public."donor_halaqas" ADD CONSTRAINT "donor_halaqas_pkey" PRIMARY KEY (donor_id, halaqa_id);
ALTER TABLE public."educational_assessments" ADD CONSTRAINT "educational_assessments_pkey" PRIMARY KEY (session_id, student_id, metric);
ALTER TABLE public."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_pkey" PRIMARY KEY (halaqa_id, supervisor_id);
ALTER TABLE public."halaqa_teachers" ADD CONSTRAINT "halaqa_teachers_pkey" PRIMARY KEY (halaqa_id, teacher_id);
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_pkey" PRIMARY KEY (id);
ALTER TABLE public."monthly_award_months" ADD CONSTRAINT "monthly_award_months_pkey" PRIMARY KEY (month);
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_pkey" PRIMARY KEY (id);
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_pkey" PRIMARY KEY (id);
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_pkey" PRIMARY KEY (id);
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_pkey" PRIMARY KEY (id);
ALTER TABLE public."sessions" ADD CONSTRAINT "sessions_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plans" ADD CONSTRAINT "smart_plans_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_pkey" PRIMARY KEY (id);
ALTER TABLE public."student_guardians" ADD CONSTRAINT "student_guardians_pkey" PRIMARY KEY (student_id, guardian_id);
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_pkey" PRIMARY KEY (id);
ALTER TABLE public."students" ADD CONSTRAINT "students_pkey" PRIMARY KEY (id);
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_session_id_student_id_key" UNIQUE (session_id, student_id);
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_certificate_id_content_hash_key" UNIQUE (certificate_id, content_hash);
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_certificate_id_revision_no_key" UNIQUE (certificate_id, revision_no);
ALTER TABLE public."certificate_series" ADD CONSTRAINT "certificate_series_code_key" UNIQUE (code);
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_certificate_number_key" UNIQUE (certificate_number);
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_recipient_id_source_key_key" UNIQUE (recipient_id, source_key);
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_client_event_id_key" UNIQUE (client_event_id);
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_phase_id_student_id_key" UNIQUE (phase_id, student_id);
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_plan_id_phase_order_key" UNIQUE (plan_id, phase_order);
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_halaqa_name_key" UNIQUE (halaqa_id, name);
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_session_id_student_id_key" UNIQUE (session_id, student_id);
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_student_id_halaqa_id_key" UNIQUE (student_id, halaqa_id);
ALTER TABLE public."students" ADD CONSTRAINT "students_user_id_key" UNIQUE (user_id);
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_arrival_minutes_late_check" CHECK ((arrival_minutes_late >= 0));
ALTER TABLE public."centers" ADD CONSTRAINT "centers_kind_check" CHECK ((kind = ANY (ARRAY['center'::text, 'mosque'::text])));
ALTER TABLE public."centers" ADD CONSTRAINT "centers_logo_size_chk" CHECK (((logo_path IS NULL) OR (length(logo_path) <= 110000))) NOT VALID;
ALTER TABLE public."centers" ADD CONSTRAINT "centers_logo_type_chk" CHECK (((logo_path IS NULL) OR (logo_path = ''::text) OR (logo_path ~ '^data:image/(jpeg|png|webp);base64,'::text)));
ALTER TABLE public."certificate_number_counters" ADD CONSTRAINT "certificate_number_counters_issue_year_check" CHECK (((issue_year >= 2000) AND (issue_year <= 2200)));
ALTER TABLE public."certificate_number_counters" ADD CONSTRAINT "certificate_number_counters_last_value_check" CHECK ((last_value >= 0));
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_revision_no_check" CHECK ((revision_no > 0));
ALTER TABLE public."certificate_series" ADD CONSTRAINT "certificate_series_code_check" CHECK ((code ~ '^[A-Z0-9]{1,6}$'::text));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_certificate_type_check" CHECK ((certificate_type = ANY (ARRAY['hifz'::text, 'sard'::text, 'achievement'::text])));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_end_ayah_check" CHECK (((end_ayah IS NULL) OR (end_ayah > 0)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_end_page_check" CHECK (((end_page IS NULL) OR (end_page >= (0)::numeric)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_end_surah_check" CHECK (((end_surah IS NULL) OR ((end_surah >= 1) AND (end_surah <= 114))));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_juz_count_check" CHECK (((juz_count IS NULL) OR (juz_count >= (0)::numeric)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_pages_count_check" CHECK (((pages_count IS NULL) OR (pages_count >= (0)::numeric)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_start_ayah_check" CHECK (((start_ayah IS NULL) OR (start_ayah > 0)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_start_page_check" CHECK (((start_page IS NULL) OR (start_page >= (0)::numeric)));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_start_surah_check" CHECK (((start_surah IS NULL) OR ((start_surah >= 1) AND (start_surah <= 114))));
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_status_check" CHECK ((status = ANY (ARRAY['draft'::text, 'issued'::text, 'voided'::text])));
ALTER TABLE public."educational_assessments" ADD CONSTRAINT "educational_assessments_metric_check" CHECK ((metric = ANY (ARRAY['general'::text, 'commitment'::text, 'listening'::text, 'participation'::text, 'behavior'::text, 'comprehension'::text])));
ALTER TABLE public."educational_assessments" ADD CONSTRAINT "educational_assessments_score_check" CHECK (((score >= 1) AND (score <= 5)));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_assessment_type_check" CHECK ((assessment_type = ANY (ARRAY['attendance'::text, 'score'::text, 'practical'::text, 'units'::text, 'pass_fail'::text, 'none'::text, 'mixed'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_evaluation_mode_check" CHECK ((evaluation_mode = ANY (ARRAY['attendance'::text, 'score'::text, 'practical'::text, 'units'::text, 'pass_fail'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_halaqa_type_check" CHECK ((halaqa_type = ANY (ARRAY['regular'::text, 'tajweed'::text, 'tilawah'::text, 'training'::text, 'course'::text, 'other'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_logo_size_chk" CHECK (((logo_path IS NULL) OR (length(logo_path) <= 110000))) NOT VALID;
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_logo_type_chk" CHECK (((logo_path IS NULL) OR (logo_path = ''::text) OR (logo_path ~ '^data:image/(jpeg|png|webp);base64,'::text)));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_dates_check" CHECK (((ends_on IS NULL) OR (starts_on IS NULL) OR (ends_on >= starts_on)));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_kind_check" CHECK ((program_kind = ANY (ARRAY['continuous'::text, 'course'::text, 'intensive'::text, 'workshop'::text, 'competition'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_level_check" CHECK ((program_level = ANY (ARRAY['open'::text, 'beginner'::text, 'intermediate'::text, 'advanced'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_specialization_check" CHECK ((program_specialization = ANY (ARRAY['general'::text, 'hifz'::text, 'hifz_intensive'::text, 'tathbit'::text, 'tilawah'::text, 'tajweed_theory'::text, 'tajweed_practical'::text, 'noorania'::text, 'ijazah'::text, 'qiraat'::text, 'teacher_training'::text, 'reading_remedial'::text, 'selected_surahs'::text, 'custom'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_specialty_check" CHECK ((program_specialty = ANY (ARRAY['general_hifz'::text, 'review'::text, 'tilawah'::text, 'tajweed_theory'::text, 'tajweed_practical'::text, 'qaida_noorania'::text, 'ijazah'::text, 'qiraat'::text, 'teacher_training'::text, 'reading_remediation'::text, 'juz_amma'::text, 'custom'::text])));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_program_stage_check" CHECK (((program_stage IS NULL) OR (program_stage = ANY (ARRAY['reading_foundations'::text, 'noorani'::text, 'golden_rule'::text, 'introductory'::text, 'qualifying'::text, 'advanced'::text, 'sanad_preparation'::text, 'sanad_ijazah'::text, 'qiraat'::text]))));
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_session_weekdays_check" CHECK (((session_weekdays IS NULL) OR ((cardinality(session_weekdays) <= 7) AND (array_position(session_weekdays, NULL::smallint) IS NULL) AND (session_weekdays <@ ARRAY[(1)::smallint, (2)::smallint, (3)::smallint, (4)::smallint, (5)::smallint, (6)::smallint, (7)::smallint]))));
ALTER TABLE public."monthly_award_months" ADD CONSTRAINT "monthly_award_months_status_check" CHECK ((status = ANY (ARRAY['draft'::text, 'approved'::text])));
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_scope_check" CHECK ((scope = ANY (ARRAY['halaqa'::text, 'category'::text])));
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_approval_status_check" CHECK ((approval_status = ANY (ARRAY['pending'::text, 'approved'::text, 'rejected'::text])));
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_avatar_chk" CHECK (((avatar_path IS NULL) OR (avatar_path = ''::text) OR ((avatar_path ~ '^data:image/(jpeg|png|webp);base64,'::text) AND (octet_length(avatar_path) <= 140000)) OR ((avatar_path !~ '^data:'::text) AND (octet_length(avatar_path) <= 300))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_ayahs_count_check" CHECK ((ayahs_count >= 0));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_end_ayah_check" CHECK (((end_ayah IS NULL) OR (end_ayah >= 1)));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_end_page_check" CHECK (((end_page IS NULL) OR ((end_page >= (1)::numeric) AND (end_page <= (604)::numeric))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_end_surah_check" CHECK (((end_surah >= 1) AND (end_surah <= 114)));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_evaluation_check" CHECK (((evaluation IS NULL) OR (evaluation = ANY (ARRAY['not_rated'::text, 'excellent'::text, 'very_good'::text, 'good'::text, 'repeat'::text]))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_input_method_check" CHECK ((input_method = ANY (ARRAY['pages'::text, 'ayahs'::text, 'surahs'::text, 'juz'::text, 'import'::text])));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_mistakes_check" CHECK ((mistakes >= 0));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_pages_count_check" CHECK ((pages_count >= (0)::numeric));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_prompts_check" CHECK ((prompts >= 0));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_rating_check" CHECK (((rating IS NULL) OR (rating = ANY (ARRAY['excellent'::text, 'very_good'::text, 'good'::text, 'acceptable'::text, 'needs_attention'::text]))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_safety_percentage_check" CHECK (((safety_percentage IS NULL) OR ((safety_percentage >= (0)::numeric) AND (safety_percentage <= (100)::numeric))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_score_check" CHECK (((score IS NULL) OR ((score >= (0)::numeric) AND (score <= (100)::numeric))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_start_ayah_check" CHECK (((start_ayah IS NULL) OR (start_ayah >= 1)));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_start_page_check" CHECK (((start_page IS NULL) OR ((start_page >= (1)::numeric) AND (start_page <= (604)::numeric))));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_start_surah_check" CHECK (((start_surah >= 1) AND (start_surah <= 114)));
ALTER TABLE public."recitation_entries" ADD CONSTRAINT "recitation_entries_surahs_count_check" CHECK ((surahs_count >= 0));
ALTER TABLE public."sessions" ADD CONSTRAINT "sessions_status_check" CHECK ((status = ANY (ARRAY['planned'::text, 'open'::text, 'closed'::text, 'cancelled'::text])));
ALTER TABLE public."smart_plan_events" ADD CONSTRAINT "smart_plan_events_event_type_check" CHECK ((event_type = ANY (ARRAY['milestone_approved'::text, 'auto_extension'::text, 'manual_credit'::text, 'manual_debit'::text, 'pause'::text, 'resume'::text, 'notification_sent'::text, 'retry_required'::text, 'catch_up'::text, 'phase_started'::text, 'phase_completed'::text, 'phase_reopened'::text, 'phase_shortfall_carried'::text])));
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_carry_shortfall_pages_check" CHECK ((carry_shortfall_pages >= (0)::numeric));
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_check" CHECK (((start_date_override IS NULL) OR (end_date_override IS NULL) OR (end_date_override >= start_date_override)));
ALTER TABLE public."smart_plan_phase_states" ADD CONSTRAINT "smart_plan_phase_states_status_check" CHECK ((status = ANY (ARRAY['not_started'::text, 'active'::text, 'completed'::text, 'skipped'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_check" CHECK ((end_date >= start_date));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_check1" CHECK (((goal_mode = 'open'::text) OR (COALESCE(target_pages, target_units, (0)::numeric) > (0)::numeric)));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_distribution_mode_check" CHECK ((distribution_mode = ANY (ARRAY['equal'::text, 'flexible'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_goal_mode_check" CHECK ((goal_mode = ANY (ARRAY['pages'::text, 'juz'::text, 'quran_range'::text, 'open'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_goal_unit_check" CHECK ((goal_unit = ANY (ARRAY['pages'::text, 'juz'::text, 'range'::text, 'open'::text])));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_phase_order_check" CHECK ((phase_order > 0));
ALTER TABLE public."smart_plan_phases" ADD CONSTRAINT "smart_plan_phases_phase_type_check" CHECK ((phase_type = ANY (ARRAY['hifz'::text, 'sard'::text, 'tathbit'::text])));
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
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_age_range" CHECK (((min_age IS NULL) OR (max_age IS NULL) OR (max_age >= min_age)));
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_max_age_check" CHECK (((max_age IS NULL) OR ((max_age >= 0) AND (max_age <= 100))));
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_min_age_check" CHECK (((min_age IS NULL) OR ((min_age >= 0) AND (min_age <= 100))));
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_behavior_score_check" CHECK (((behavior_score IS NULL) OR ((behavior_score >= 1) AND (behavior_score <= 5))));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_from_juz_check" CHECK (((from_juz >= 1) AND (from_juz <= 30)));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_kind_check" CHECK ((kind = ANY (ARRAY['juz'::text, 'juz_range'::text, 'range'::text])));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_mode_check" CHECK ((mode = ANY (ARRAY['hifz'::text, 'tajweed'::text, 'hifz_tajweed'::text, 'sard'::text])));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_score_check" CHECK (((score >= (0)::numeric) AND (score <= (100)::numeric)));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_scoring_check" CHECK ((scoring = ANY (ARRAY['deduction'::text, 'questions'::text])));
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_to_juz_check" CHECK (((to_juz >= 1) AND (to_juz <= 30)));
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_dates_check" CHECK (((ended_at IS NULL) OR (ended_at >= joined_at)));
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_status_check" CHECK ((status = ANY (ARRAY['candidate'::text, 'active'::text, 'completed'::text, 'withdrawn'::text, 'suspended'::text])));
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_type_check" CHECK ((membership_type = ANY (ARRAY['participant'::text, 'candidate'::text, 'assistant'::text])));
ALTER TABLE public."students" ADD CONSTRAINT "students_gender_check" CHECK (((gender IS NULL) OR (gender = ANY (ARRAY['male'::text, 'female'::text]))));
ALTER TABLE public."students" ADD CONSTRAINT "students_photo_chk" CHECK (((photo_path IS NULL) OR (photo_path = ''::text) OR ((photo_path ~ '^data:image/(jpeg|png|webp);base64,'::text) AND (octet_length(photo_path) <= 140000)) OR ((photo_path !~ '^data:'::text) AND (octet_length(photo_path) <= 300))));
ALTER TABLE public."students" ADD CONSTRAINT "students_status_check" CHECK ((status = ANY (ARRAY['active'::text, 'inactive'::text, 'suspended'::text, 'withdrawn'::text])));
ALTER TABLE public."students" ADD CONSTRAINT "students_track_code_check" CHECK (((track_code IS NULL) OR (track_code = ANY (ARRAY['general_hifz'::text, 'tathbit'::text]))));
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_recorded_by_fkey" FOREIGN KEY (recorded_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE;
ALTER TABLE public."attendance_records" ADD CONSTRAINT "attendance_records_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."centers" ADD CONSTRAINT "centers_manager_id_fkey" FOREIGN KEY (manager_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_certificate_id_fkey" FOREIGN KEY (certificate_id) REFERENCES certificates(id) ON DELETE CASCADE;
ALTER TABLE public."certificate_revisions" ADD CONSTRAINT "certificate_revisions_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."certificate_series" ADD CONSTRAINT "certificate_series_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_current_revision_id_fkey" FOREIGN KEY (current_revision_id) REFERENCES certificate_revisions(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_issued_by_fkey" FOREIGN KEY (issued_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_parent_certificate_id_fkey" FOREIGN KEY (parent_certificate_id) REFERENCES certificates(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_source_phase_id_fkey" FOREIGN KEY (source_phase_id) REFERENCES smart_plan_phases(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_source_plan_id_fkey" FOREIGN KEY (source_plan_id) REFERENCES smart_plans(id) ON DELETE SET NULL;
ALTER TABLE public."certificates" ADD CONSTRAINT "certificates_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE RESTRICT;
ALTER TABLE public."donor_halaqas" ADD CONSTRAINT "donor_halaqas_donor_id_fkey" FOREIGN KEY (donor_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."donor_halaqas" ADD CONSTRAINT "donor_halaqas_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."educational_assessments" ADD CONSTRAINT "educational_assessments_recorded_by_fkey" FOREIGN KEY (recorded_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."educational_assessments" ADD CONSTRAINT "educational_assessments_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE RESTRICT;
ALTER TABLE public."educational_assessments" ADD CONSTRAINT "educational_assessments_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE RESTRICT;
ALTER TABLE public."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."halaqa_supervisors" ADD CONSTRAINT "halaqa_supervisors_supervisor_id_fkey" FOREIGN KEY (supervisor_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."halaqa_teachers" ADD CONSTRAINT "halaqa_teachers_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."halaqa_teachers" ADD CONSTRAINT "halaqa_teachers_teacher_id_fkey" FOREIGN KEY (teacher_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_center_id_fkey" FOREIGN KEY (center_id) REFERENCES centers(id) ON DELETE SET NULL;
ALTER TABLE public."halaqas" ADD CONSTRAINT "halaqas_supervisor_id_fkey" FOREIGN KEY (supervisor_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."monthly_award_months" ADD CONSTRAINT "monthly_award_months_approved_by_fkey" FOREIGN KEY (approved_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_category_id_fkey" FOREIGN KEY (category_id) REFERENCES student_categories(id) ON DELETE SET NULL;
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."monthly_awards" ADD CONSTRAINT "monthly_awards_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_recipient_id_fkey" FOREIGN KEY (recipient_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_sender_id_fkey" FOREIGN KEY (sender_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE;
ALTER TABLE public."notifications" ADD CONSTRAINT "notifications_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."profiles" ADD CONSTRAINT "profiles_approved_by_fkey" FOREIGN KEY (approved_by) REFERENCES profiles(id) ON DELETE SET NULL;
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
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id);
ALTER TABLE public."student_categories" ADD CONSTRAINT "student_categories_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_created_by_fkey" FOREIGN KEY (created_by) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_session_id_fkey" FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE;
ALTER TABLE public."student_daily_notes" ADD CONSTRAINT "student_daily_notes_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_examiner_id_fkey" FOREIGN KEY (examiner_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE SET NULL;
ALTER TABLE public."student_exams" ADD CONSTRAINT "student_exams_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_guardians" ADD CONSTRAINT "student_guardians_guardian_id_fkey" FOREIGN KEY (guardian_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public."student_guardians" ADD CONSTRAINT "student_guardians_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE CASCADE;
ALTER TABLE public."student_halaqa_memberships" ADD CONSTRAINT "student_halaqa_memberships_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public."students" ADD CONSTRAINT "students_category_id_fkey" FOREIGN KEY (category_id) REFERENCES student_categories(id) ON DELETE SET NULL;
ALTER TABLE public."students" ADD CONSTRAINT "students_halaqa_id_fkey" FOREIGN KEY (halaqa_id) REFERENCES halaqas(id) ON DELETE RESTRICT;
ALTER TABLE public."students" ADD CONSTRAINT "students_primary_teacher_id_fkey" FOREIGN KEY (primary_teacher_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."students" ADD CONSTRAINT "students_user_id_fkey" FOREIGN KEY (user_id) REFERENCES profiles(id) ON DELETE SET NULL;
ALTER TABLE public."students" ADD CONSTRAINT "students_withdrawn_by_fkey" FOREIGN KEY (withdrawn_by) REFERENCES profiles(id);
-- Legacy bodies are stubs, not production compatibility tests.
CREATE FUNCTION public.rc46_set_donor_contact(p_student uuid,p_allowed boolean) RETURNS boolean LANGUAGE sql AS $$select true$$;
CREATE FUNCTION public.rc46_awards_payload(p_month date,p_scope text,p_private boolean) RETURNS jsonb LANGUAGE sql AS $$select '{}'::jsonb$$;
CREATE FUNCTION public.rc46_compute_awards(p_month date) RETURNS jsonb LANGUAGE sql AS $$select '{}'::jsonb$$;
CREATE FUNCTION public.rc46_approve_awards(p_month date) RETURNS boolean LANGUAGE sql AS $$select true$$;
CREATE FUNCTION public.rc46_exclude_award(p_month date,p_student uuid,p_reason text) RETURNS jsonb LANGUAGE sql AS $$select '{}'::jsonb$$;
CREATE FUNCTION public.rc46_cron_compute() RETURNS jsonb LANGUAGE sql AS $$select '{}'::jsonb$$;
CREATE TRIGGER fixture_rc121_guard BEFORE INSERT OR UPDATE ON public.certificates FOR EACH ROW EXECUTE FUNCTION public.rc121_certificate_scope_guard();
INSERT INTO public.certificate_series(series_key,code,arabic_label,active) VALUES('monthly','MON','fixture',true);
SET check_function_bodies=on;
