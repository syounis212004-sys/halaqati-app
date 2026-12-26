\set ON_ERROR_STOP on
-- DISPOSABLE synthetic PostgreSQL fixture ONLY. No real records.
DO $$ BEGIN
 IF NOT EXISTS(SELECT FROM pg_roles WHERE rolname='anon') THEN CREATE ROLE anon NOLOGIN; END IF;
 IF NOT EXISTS(SELECT FROM pg_roles WHERE rolname='authenticated') THEN CREATE ROLE authenticated NOLOGIN; END IF;
END $$;
CREATE SCHEMA auth;
GRANT USAGE ON SCHEMA auth TO authenticated;
GRANT USAGE ON SCHEMA public TO authenticated;
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$ SELECT '00000000-0000-4000-8000-000000000099'::uuid $$;
CREATE FUNCTION public."current_role"() RETURNS text LANGUAGE sql STABLE AS $$ SELECT coalesce(current_setting('fixture.role',true),'teacher') $$;
CREATE FUNCTION public.is_admin() RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT public."current_role"()='admin' $$;
CREATE FUNCTION public.can_manage_halaqa(uuid) RETURNS boolean LANGUAGE sql AS $$ SELECT $1='00000000-0000-4000-8000-000000000100'::uuid AND public."current_role"() IN ('teacher','admin','supervisor') $$;
CREATE FUNCTION public.rc182_can_manage_halaqa(uuid) RETURNS boolean LANGUAGE sql AS $$ SELECT public.can_manage_halaqa($1) $$;
CREATE FUNCTION public.assoc_ok(uuid) RETURNS boolean LANGUAGE sql AS $$ SELECT true $$;
CREATE FUNCTION public.assoc_writable(uuid) RETURNS boolean LANGUAGE sql AS $$ SELECT coalesce(current_setting('fixture.writable',true),'yes')='yes' $$;
CREATE FUNCTION public.rc18_can_manage_student(uuid) RETURNS boolean LANGUAGE sql AS $$ SELECT true $$;
CREATE SCHEMA halaqati_plan_private;
CREATE TABLE public.halaqas(id uuid PRIMARY KEY,halaqa_type text,association_id uuid);
CREATE TABLE public.students(id uuid PRIMARY KEY,track_code text,status text,association_id uuid,halaqa_id uuid,category_id uuid,enrollment_date date);
CREATE TABLE public.halaqa_teachers(halaqa_id uuid,teacher_id uuid);
CREATE TABLE public.halaqa_supervisors(halaqa_id uuid,supervisor_id uuid);
CREATE TABLE public.smart_plans(
 id uuid PRIMARY KEY, student_id uuid,scope_type text NOT NULL DEFAULT 'student',halaqa_id uuid,
 category_id uuid,plan_type text NOT NULL DEFAULT 'hifz',review_tier text DEFAULT 'none',status text NOT NULL DEFAULT 'active',
 start_date date NOT NULL,end_date date NOT NULL,frozen_at timestamptz,frozen_summary jsonb,legacy boolean DEFAULT false,
 title text DEFAULT 'synthetic plan',goal_unit text DEFAULT 'pages',target_units numeric DEFAULT 10,target_pages numeric DEFAULT 10,
 schedule_weekdays smallint[] DEFAULT ARRAY[0,1,2,3,4,5,6]::smallint[],catch_up_weekday smallint,auto_extend boolean,
 range_start_surah int,range_start_ayah int,settings jsonb,created_by uuid,period_month date,
 revision int NOT NULL DEFAULT 1,updated_at timestamptz DEFAULT now()
);
CREATE TABLE public.smart_plan_phases(id uuid PRIMARY KEY,plan_id uuid,status text,phase_type text,start_date date,end_date date,schedule_weekdays smallint[],goal_mode text,target_units numeric,target_pages numeric,completed_at timestamptz,updated_at timestamptz,revision int DEFAULT 1);
CREATE TABLE public.smart_plan_phase_states(phase_id uuid,student_id uuid,status text,target_pages_override numeric,frozen_target_pages numeric,frozen_completed_pages numeric);
CREATE TYPE public.activity_type AS ENUM ('new_hifz','hifz','sard','review','review_near','review_far','tathbit','test','tilawah');
CREATE TABLE public.sessions(id uuid PRIMARY KEY,halaqa_id uuid,session_date date,status text);
CREATE TABLE public.recitation_entries(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),student_id uuid,session_id uuid,plan_id uuid,phase_id uuid,activity_type public.activity_type,pages_count numeric,evaluation text,safety_percentage numeric,start_surah int,start_ayah int,end_surah int,end_ayah int,created_at timestamptz DEFAULT now());
CREATE TABLE public.attendance_records(student_id uuid,session_id uuid,status text);
CREATE TABLE public.smart_plan_month_archives(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),student_id uuid,halaqa_id uuid,source_plan_id uuid,period_month date,plan_type text,plan_title text,
target_pages numeric,done_pages numeric,sard_target_pages numeric,sard_done_pages numeric,attendance_present integer,attendance_absent integer,
quality_percent numeric,start_anchor jsonb,end_anchor jsonb,snapshot jsonb,created_by uuid,archived_at timestamptz DEFAULT now(),UNIQUE(student_id,source_plan_id,period_month));
-- The historical track setup takes an explicit table lock; psql requires a transaction.
BEGIN;
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/track_history.sql
COMMIT;
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/khatm_approval.sql
\ir ../20261217113200_fixed_plan_month_archives.sql
CREATE OR REPLACE FUNCTION public.rc15_normalize_smart_plan()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
begin
  if new.scope_type = 'student' then
    new.category_id := null;
    if coalesce(new.legacy, false) = false
       and exists (select 1 from public.students s where s.id = new.student_id and s.track_code = 'tathbit') then
      new.plan_type := 'tathbit';
      new.review_tier := 'none';
    end if;
  elsif new.scope_type = 'category' then
    new.student_id := null;
  elsif new.scope_type = 'halaqa' then
    new.student_id := null;
    new.category_id := null;
  end if;
  if new.plan_type = 'tathbit' and new.period_month is null then
    new.period_month := date_trunc('month', new.start_date)::date;
  end if;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION public.rc201_archive_plan_with_snapshot(p_plan_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_plan public.smart_plans%rowtype;
  v_archive jsonb := '{}'::jsonb;
  v_snapshot_rows integer := 0;
begin
  if auth.uid() is null then raise exception 'authentication required'; end if;
  select sp.* into v_plan
    from public.smart_plans sp
   where sp.id=p_plan_id
     and (
       public.is_admin()
       or exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=sp.halaqa_id and ht.teacher_id=auth.uid())
       or exists(select 1 from public.halaqa_supervisors hs where hs.halaqa_id=sp.halaqa_id and hs.supervisor_id=auth.uid())
     );
  if not found then raise exception 'plan access denied'; end if;

  -- rc18_archive_finished_plans is idempotent (ON CONFLICT updates the immutable month row),
  -- and now also understands plans that were already marked archived by older clients.
  v_archive := public.rc18_archive_finished_plans(current_date);

  update public.smart_plans
     set status='archived', updated_at=now(), revision=revision+1
   where id=p_plan_id;

  select count(*) into v_snapshot_rows
    from public.smart_plan_month_archives a
   where a.source_plan_id=p_plan_id;

  return jsonb_build_object(
    'plan_id',p_plan_id,
    'status','archived',
    'snapshot_rows',v_snapshot_rows,
    'archive_pass',coalesce(v_archive,'{}'::jsonb)
  );
end;
$function$;

CREATE TRIGGER rc15_normalize_smart_plan BEFORE INSERT OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION public.rc15_normalize_smart_plan();
CREATE FUNCTION public.fixture_uuid(i int) RETURNS uuid LANGUAGE sql IMMUTABLE AS $$ SELECT ('00000000-0000-4000-8000-'||lpad(i::text,12,'0'))::uuid $$;
GRANT EXECUTE ON FUNCTION public.fixture_uuid(integer) TO authenticated;
INSERT INTO halaqas VALUES(public.fixture_uuid(100),'regular',NULL),(public.fixture_uuid(101),'regular',NULL);
INSERT INTO halaqa_teachers VALUES(public.fixture_uuid(100),public.fixture_uuid(99));
INSERT INTO students(id,track_code,status,halaqa_id) VALUES
(public.fixture_uuid(1),'general_hifz','active',public.fixture_uuid(100)),
(public.fixture_uuid(2),'general_hifz','active',public.fixture_uuid(101)),
(public.fixture_uuid(3),'general_hifz','active',public.fixture_uuid(100)),
(public.fixture_uuid(4),'general_hifz','active',public.fixture_uuid(100)),
(public.fixture_uuid(5),'general_hifz','inactive',public.fixture_uuid(100));
INSERT INTO smart_plans(id,student_id,halaqa_id,status,start_date,end_date,plan_type,frozen_at)
SELECT public.fixture_uuid(v.id),public.fixture_uuid(v.sid),public.fixture_uuid(100),v.status,
  CASE WHEN v.status='completed' THEN date_trunc('month',now() AT TIME ZONE 'Asia/Gaza')::date-30 ELSE date_trunc('month',now() AT TIME ZONE 'Asia/Gaza')::date END,
  CASE WHEN v.status='completed' THEN date_trunc('month',now() AT TIME ZONE 'Asia/Gaza')::date-1 ELSE (date_trunc('month',now() AT TIME ZONE 'Asia/Gaza')+interval '1 month - 1 day')::date END,
  v.kind,CASE WHEN v.status='completed' THEN now() ELSE NULL END
FROM (VALUES(10,1,'active','hifz'),(11,1,'completed','sard'),(12,1,'paused','sard'),(13,3,'active','hifz'),(14,4,'active','hifz')) v(id,sid,status,kind);
INSERT INTO smart_plan_phases(id,plan_id,status,phase_type,start_date,end_date,schedule_weekdays,goal_mode,target_pages)
SELECT public.fixture_uuid(v.id),public.fixture_uuid(10),v.status,v.kind,start_date,end_date,schedule_weekdays,'pages',v.pages
FROM smart_plans p CROSS JOIN (VALUES(20,'active','hifz',10),(21,'completed','sard',5)) v(id,status,kind,pages) WHERE p.id=public.fixture_uuid(10);
INSERT INTO smart_plan_phase_states VALUES(public.fixture_uuid(21),public.fixture_uuid(1),'completed',NULL,5,2);
INSERT INTO sessions VALUES(public.fixture_uuid(30),public.fixture_uuid(100),(now() AT TIME ZONE 'Asia/Gaza')::date,'closed'),
(public.fixture_uuid(31),public.fixture_uuid(100),(now() AT TIME ZONE 'Asia/Gaza')::date,'cancelled');
INSERT INTO attendance_records VALUES(public.fixture_uuid(1),public.fixture_uuid(30),'present'),(public.fixture_uuid(1),public.fixture_uuid(31),'absent');
INSERT INTO recitation_entries(student_id,session_id,plan_id,phase_id,activity_type,pages_count,evaluation,safety_percentage,start_surah,start_ayah,end_surah,end_ayah)
VALUES(public.fixture_uuid(1),public.fixture_uuid(30),public.fixture_uuid(10),public.fixture_uuid(20),'new_hifz',4,'excellent',100,1,1,1,4),
(public.fixture_uuid(1),public.fixture_uuid(30),NULL,public.fixture_uuid(21),'sard',2,'excellent',90,2,1,2,2),
(public.fixture_uuid(1),public.fixture_uuid(30),public.fixture_uuid(10),public.fixture_uuid(20),'new_hifz',100,'weak',0,1,1,1,4),
(public.fixture_uuid(1),public.fixture_uuid(30),NULL,NULL,'new_hifz',40,'excellent',100,1,1,1,4),
(public.fixture_uuid(1),public.fixture_uuid(31),public.fixture_uuid(10),public.fixture_uuid(20),'new_hifz',80,'excellent',100,1,1,1,4);
-- RED: old archive RPC excludes current month; old normalizer mutates completed
-- historical plan type on a status/metadata edit after track transition.
BEGIN;
DO $$ DECLARE a jsonb; BEGIN
 a:=public.rc201_archive_plan_with_snapshot(public.fixture_uuid(10));
 IF (a->>'snapshot_rows')::int<>0 THEN RAISE EXCEPTION 'RED fixture did not reproduce absent current-month archive'; END IF;
 UPDATE students SET track_code='tathbit' WHERE id=public.fixture_uuid(1);
 UPDATE smart_plans SET updated_at=clock_timestamp() WHERE id=public.fixture_uuid(11);
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=public.fixture_uuid(11) AND plan_type='tathbit') THEN RAISE EXCEPTION 'RED fixture did not reproduce historical reclassification'; END IF;
 RAISE NOTICE 'RED: reproduced missing current snapshot and historical plan reclassification';
END $$;
ROLLBACK;
\ir ../proposals/20261225_khatm_transition_history.sql
-- Verify rollout disabled, then enable solely inside synthetic fixture.
SET ROLE authenticated;
DO $$ BEGIN IF (public.rc_stability_khatm_capabilities()->>'transition_only')::boolean THEN RAISE EXCEPTION 'rollout disabled unexpectedly enabled'; END IF; END $$;
RESET ROLE;
UPDATE halaqati_stability_private.khatm_rollout SET enabled=true WHERE singleton;
SET ROLE authenticated;
DO $$ DECLARE a jsonb;b jsonb;denied boolean; BEGIN
 IF NOT (public.rc_stability_khatm_capabilities()->>'transition_only')::boolean OR (public.rc_stability_khatm_capabilities()->>'version')::int<>1 THEN RAISE EXCEPTION 'v1 compatibility capability'; END IF;
 denied:=false; BEGIN PERFORM public.rc_stability_approve_khatm_transition(public.fixture_uuid(2),public.fixture_uuid(40),'verified'); EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'cross-scope transition'; END IF;
 denied:=false; BEGIN PERFORM public.rc_stability_approve_khatm_transition(public.fixture_uuid(5),public.fixture_uuid(40),'verified'); EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'inactive student transition'; END IF;
 PERFORM set_config('fixture.role','guardian',false);
 denied:=false; BEGIN PERFORM public.rc_stability_approve_khatm_transition(public.fixture_uuid(1),public.fixture_uuid(40),'verified'); EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'guardian approval'; END IF;
 PERFORM set_config('fixture.role','teacher',false);
 denied:=false; BEGIN PERFORM public.rc_stability_approve_khatm_transition(public.fixture_uuid(1),public.fixture_uuid(40),''); EXCEPTION WHEN SQLSTATE '22023' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'blank reason accepted'; END IF;
 denied:=false; BEGIN PERFORM halaqati_stability_private.archive_individual_plan(public.fixture_uuid(10),current_date); EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'private snapshot function callable by authenticated'; END IF;
 a:=public.rc_stability_approve_khatm_transition(public.fixture_uuid(1),public.fixture_uuid(40),'verified');
 b:=public.rc_stability_approve_khatm_transition(public.fixture_uuid(1),public.fixture_uuid(40),'verified');
 IF a IS DISTINCT FROM b OR NOT (a->>'ok')::boolean OR a->'plan_id' IS DISTINCT FROM 'null'::jsonb OR NOT (a->>'awaiting_configuration')::boolean THEN RAISE EXCEPTION 'transition/replay returned invented plan'; END IF;
 denied:=false; BEGIN PERFORM public.rc_stability_approve_khatm_transition(public.fixture_uuid(1),public.fixture_uuid(40),'modified'); EXCEPTION WHEN SQLSTATE 'PT409' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'modified request replay'; END IF;
 -- Existing configured path remains available, still requires explicit start.
 a:=public.rc_stability_approve_khatm(public.fixture_uuid(3),public.fixture_uuid(41),'general_hifz',57,1,'reverse_surahs_forward_ayahs',60,true,'verified',ARRAY[0,1,2]::smallint[]);
 IF a->>'plan_id'<>public.fixture_uuid(41)::text THEN RAISE EXCEPTION 'legacy configured path changed'; END IF;
 -- Existing archive RPC independently targets one individual plan in current month.
 a:=public.rc201_archive_plan_with_snapshot(public.fixture_uuid(14));
 b:=public.rc201_archive_plan_with_snapshot(public.fixture_uuid(14));
 IF a->>'snapshot_rows'<>'1' OR b->>'snapshot_rows'<>'1' THEN RAISE EXCEPTION 'direct archive snapshot missing or duplicate'; END IF;
END $$;
RESET ROLE;
DO $$ DECLARE m date:=date_trunc('month',now() AT TIME ZONE 'Asia/Gaza')::date; denied boolean;BEGIN
 IF (SELECT count(*) FROM halaqati_stability_private.khatm_transitions)<>1 OR
    (SELECT count(*) FROM student_track_history WHERE student_id=public.fixture_uuid(1) AND event_kind='change' AND track_code='tathbit')<>1 THEN RAISE EXCEPTION 'audit/history duplicate or absent'; END IF;
 IF (SELECT track_code FROM students WHERE id=public.fixture_uuid(1))<>'tathbit' OR
    EXISTS(SELECT 1 FROM smart_plans WHERE student_id=public.fixture_uuid(1) AND plan_type='tathbit') THEN RAISE EXCEPTION 'track not transitioned or invented plan'; END IF;
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=public.fixture_uuid(10) AND status='archived' AND plan_type='hifz' AND start_date=m AND end_date=(m+interval '1 month - 1 day')::date)
 OR NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=public.fixture_uuid(11) AND status='completed' AND plan_type='sard' AND frozen_at IS NOT NULL)
 OR NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=public.fixture_uuid(12) AND status='paused' AND plan_type='sard') THEN RAISE EXCEPTION 'historic plan metadata altered'; END IF;
 IF NOT EXISTS(SELECT 1 FROM smart_plan_month_archives WHERE source_plan_id=public.fixture_uuid(10) AND period_month=m AND plan_type='hifz'
    AND done_pages=4 AND sard_done_pages=2 AND target_pages=10 AND sard_target_pages=5 AND attendance_present=1 AND attendance_absent=0 AND quality_percent=95)
 OR (SELECT count(*) FROM smart_plan_month_archives WHERE source_plan_id=public.fixture_uuid(10))<>1 THEN RAISE EXCEPTION 'current month factual archive incorrect'; END IF;
 IF (SELECT count(*) FROM recitation_entries)<>5 OR (SELECT count(*) FROM attendance_records)<>2 OR
    NOT EXISTS(SELECT 1 FROM smart_plan_phases WHERE id=public.fixture_uuid(20) AND status='active') OR
    NOT EXISTS(SELECT 1 FROM smart_plan_phases WHERE id=public.fixture_uuid(21) AND status='completed') OR
    NOT EXISTS(SELECT 1 FROM smart_plan_phase_states WHERE phase_id=public.fixture_uuid(21) AND status='completed' AND frozen_completed_pages=2) THEN RAISE EXCEPTION 'historical rows/phase states lost'; END IF;
 UPDATE smart_plans SET updated_at=clock_timestamp() WHERE id IN (public.fixture_uuid(10),public.fixture_uuid(11),public.fixture_uuid(12));
 IF (SELECT plan_type FROM smart_plans WHERE id=public.fixture_uuid(10))<>'hifz' OR (SELECT plan_type FROM smart_plans WHERE id=public.fixture_uuid(11))<>'sard' OR (SELECT plan_type FROM smart_plans WHERE id=public.fixture_uuid(12))<>'sard' THEN RAISE EXCEPTION 'normalizer rewrote status-only edits'; END IF;
 denied:=false; BEGIN UPDATE smart_plans SET plan_type='tathbit' WHERE id=public.fixture_uuid(11); EXCEPTION WHEN check_violation THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'historical reclassification accepted'; END IF;
 denied:=false; BEGIN UPDATE smart_plans SET status='active' WHERE id=public.fixture_uuid(10); EXCEPTION WHEN SQLSTATE 'PT409' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'stale offline general plan reactivation accepted'; END IF;
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=public.fixture_uuid(41) AND plan_type='tathbit' AND range_start_surah=57 AND range_start_ayah=1 AND status='active')
 OR NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=public.fixture_uuid(13) AND status='paused') THEN RAISE EXCEPTION 'configured path regression'; END IF;
 RAISE NOTICE 'GREEN: scoped approval, deferred configuration, explicit snapshots, history immutability, replay and configured v1 path';
END $$;

-- Shared-plan direct archive must not invoke a bulk rollover or invent snapshots.
INSERT INTO public.smart_plans(id,halaqa_id,scope_type,plan_type,status,start_date,end_date)
VALUES(public.fixture_uuid(81),public.fixture_uuid(100),'halaqa','hifz','active',current_date-70,current_date-40);
SET ROLE authenticated;
DO $$BEGIN
 PERFORM set_config('fixture.role','teacher',false);
 BEGIN
  PERFORM public.rc201_archive_plan_with_snapshot(public.fixture_uuid(81));
  RAISE EXCEPTION 'shared archive without prior snapshot accepted';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
END$$;
RESET ROLE;
DO $$BEGIN
 IF NOT EXISTS(SELECT 1 FROM public.smart_plans WHERE id=public.fixture_uuid(81) AND status='active')
 OR EXISTS(SELECT 1 FROM public.smart_plan_month_archives WHERE source_plan_id=public.fixture_uuid(81)) THEN
  RAISE EXCEPTION 'shared archive modified history without a snapshot';
 END IF;
END$$;
SELECT 'PASS shared archive requires existing evidence' AS result;
