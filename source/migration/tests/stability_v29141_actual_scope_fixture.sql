\set ON_ERROR_STOP on
-- Disposable PostgreSQL; real scope helper source, minimal synthetic schema, no production data.
DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='anon') THEN CREATE ROLE anon; END IF; IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='authenticated') THEN CREATE ROLE authenticated; END IF; END $$;
CREATE SCHEMA auth;
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$ SELECT nullif(current_setting('fixture.uid',true),'')::uuid $$;
GRANT USAGE ON SCHEMA auth TO authenticated;
CREATE TYPE public.app_role AS ENUM ('admin','supervisor','teacher','guardian','student','observer');
CREATE TABLE public.profiles(id uuid PRIMARY KEY, role public.app_role NOT NULL, active boolean NOT NULL DEFAULT true, frozen boolean NOT NULL DEFAULT false,approval_status text NOT NULL DEFAULT 'approved',association_id uuid,is_platform_owner boolean NOT NULL DEFAULT false);
CREATE TABLE public.associations(id uuid PRIMARY KEY,status text,subscription_expires_at date,grace_days int);
CREATE TABLE public.halaqa_teachers(halaqa_id uuid,teacher_id uuid);
CREATE TABLE public.halaqa_supervisors(halaqa_id uuid,supervisor_id uuid);
CREATE TABLE public.students(id uuid PRIMARY KEY,track_code text,status text,association_id uuid,halaqa_id uuid);
CREATE TABLE public.halaqas(id uuid PRIMARY KEY,halaqa_type text,association_id uuid,supervisor_id uuid);
CREATE TABLE public.smart_plans(id uuid PRIMARY KEY,student_id uuid,scope_type text,halaqa_id uuid,plan_type text,review_tier text,status text,start_date date,end_date date,frozen_at timestamptz,title text,goal_unit text,target_units numeric,target_pages numeric,schedule_weekdays smallint[],auto_extend boolean,range_start_surah int,range_start_ayah int,settings jsonb,created_by uuid,period_month date);
CREATE TABLE public.sessions(id int PRIMARY KEY,halaqa_id uuid,session_date date);
CREATE TABLE public.smart_plan_phases(id int PRIMARY KEY,plan_id uuid,status text);
CREATE TYPE public.activity_type AS ENUM ('new_hifz','hifz','sard','review','review_near','review_far','tathbit','test','tilawah');
CREATE TABLE public.recitation_entries(id uuid PRIMARY KEY,student_id uuid,session_id int,plan_id uuid,phase_id int,activity_type public.activity_type);

\ir ../../../docs/audits/stability-p0-r2-20261206/live-scope-fixture-definitions.sql
CREATE FUNCTION public.fixture_uuid(n int) RETURNS uuid LANGUAGE sql IMMUTABLE AS $$ SELECT ('00000000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid $$;
INSERT INTO associations VALUES(fixture_uuid(1000),'active',current_date+10,0),(fixture_uuid(1001),'active',current_date-1,0);
INSERT INTO halaqas(id,halaqa_type,association_id) VALUES(fixture_uuid(100),'regular',fixture_uuid(1000)),(fixture_uuid(101),'regular',fixture_uuid(1001)),(fixture_uuid(102),'regular',fixture_uuid(1000));
INSERT INTO profiles(id,role,association_id,active,frozen,approval_status,is_platform_owner) VALUES
(fixture_uuid(10),'teacher',fixture_uuid(1000),true,false,'approved',false),
(fixture_uuid(11),'teacher',fixture_uuid(1000),true,false,'approved',false),
(fixture_uuid(12),'supervisor',fixture_uuid(1000),true,false,'approved',false),
(fixture_uuid(13),'admin',fixture_uuid(1000),true,false,'approved',false),
(fixture_uuid(14),'guardian',fixture_uuid(1000),true,false,'approved',false),
(fixture_uuid(15),'teacher',fixture_uuid(1000),true,true,'approved',false),
(fixture_uuid(16),'teacher',fixture_uuid(1000),false,false,'approved',false),
(fixture_uuid(17),'teacher',fixture_uuid(1000),true,false,'pending',false),
(fixture_uuid(18),'admin',fixture_uuid(1001),true,false,'approved',false),
(fixture_uuid(19),'admin',NULL,true,false,'approved',true),
(fixture_uuid(20),'admin',NULL,true,true,'approved',true),
(fixture_uuid(21),'observer',fixture_uuid(1000),true,false,'approved',false);
INSERT INTO halaqa_teachers SELECT fixture_uuid(100),fixture_uuid(n) FROM unnest(ARRAY[10,15,16,17]) n;
INSERT INTO halaqa_supervisors VALUES(fixture_uuid(100),fixture_uuid(12));
INSERT INTO students SELECT fixture_uuid(n),'general_hifz','active',fixture_uuid(1000),fixture_uuid(100) FROM generate_series(1,7) n;
INSERT INTO students VALUES(fixture_uuid(8),'general_hifz','active',fixture_uuid(1001),fixture_uuid(101)),(fixture_uuid(9),'general_hifz','active',fixture_uuid(1000),fixture_uuid(102));
BEGIN;
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/track_history.sql
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/khatm_approval.sql
UPDATE halaqati_stability_private.khatm_rollout SET enabled=true WHERE singleton;
COMMIT;
CREATE OR REPLACE FUNCTION public.fixture_approve(s int,r int) RETURNS jsonb LANGUAGE sql SECURITY INVOKER AS $$
 SELECT public.rc_stability_approve_khatm(public.fixture_uuid(s),public.fixture_uuid(r),'general_hifz',57,1,'reverse_surahs_forward_ayahs',60,true,'synthetic role verification',ARRAY[0,1,2,3,4,5,6]::smallint[])
$$;
SET ROLE authenticated;
DO $test$
DECLARE n int; denied boolean; a jsonb;
BEGIN
 FOR n IN SELECT unnest(ARRAY[11,14,15,16,17,18,20,21]) LOOP
   PERFORM set_config('fixture.uid',public.fixture_uuid(n)::text,false);
   denied:=false;
   BEGIN PERFORM public.fixture_approve(1,500+n); EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
   IF NOT denied THEN RAISE EXCEPTION 'unauthorized actor % accepted',n; END IF;
 END LOOP;
 PERFORM set_config('fixture.uid',public.fixture_uuid(10)::text,false);
 denied:=false; BEGIN PERFORM public.fixture_approve(9,599); EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'unassigned same-association student allowed'; END IF;
 a:=public.fixture_approve(1,501);
 IF NOT (a->>'ok')::boolean THEN RAISE EXCEPTION 'assigned teacher denied'; END IF;
 PERFORM set_config('fixture.uid',public.fixture_uuid(12)::text,false);
 a:=public.fixture_approve(2,502);
 IF NOT (a->>'ok')::boolean THEN RAISE EXCEPTION 'assigned supervisor denied'; END IF;
 PERFORM set_config('fixture.uid',public.fixture_uuid(13)::text,false);
 a:=public.fixture_approve(3,503);
 IF NOT (a->>'ok')::boolean THEN RAISE EXCEPTION 'association admin denied'; END IF;
 PERFORM set_config('fixture.uid',public.fixture_uuid(18)::text,false);
 denied:=false; BEGIN PERFORM public.fixture_approve(8,598); EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'expired subscription allowed'; END IF;
 PERFORM set_config('fixture.uid',public.fixture_uuid(19)::text,false);
 a:=public.fixture_approve(8,508);
 IF NOT (a->>'ok')::boolean THEN RAISE EXCEPTION 'operational platform owner denied'; END IF;
 IF has_table_privilege(current_user,'halaqati_stability_private.khatm_approvals','INSERT') OR has_table_privilege(current_user,'halaqati_stability_private.khatm_rollout','UPDATE') THEN RAISE EXCEPTION 'private approval writable'; END IF;
 RAISE NOTICE 'REGRESSION_PASS actual scope helper definitions: assigned teacher/supervisor, scoped admin, frozen/inactive/pending, cross association, guardian/observer, expired subscription and owner';
END $test$;
RESET ROLE;
DO $test$
DECLARE denied boolean:=false;
BEGIN
 BEGIN DELETE FROM students WHERE id=fixture_uuid(1); EXCEPTION WHEN foreign_key_violation THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'hard delete unexpectedly removed historical identity'; END IF;
 UPDATE students SET status='withdrawn' WHERE id=fixture_uuid(1);
 IF NOT EXISTS(SELECT 1 FROM student_track_history WHERE student_id=fixture_uuid(1) AND event_kind='change') THEN RAISE EXCEPTION 'archive erased audit'; END IF;
 RAISE NOTICE 'REGRESSION_PASS archival preserves audit; hard delete explicitly restricted';
END $test$;
