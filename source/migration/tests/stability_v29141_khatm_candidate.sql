\set ON_ERROR_STOP on
-- Synthetic authorization fixture. Production RLS/roles still need independent staging replay.
CREATE SCHEMA auth;
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$ SELECT '00000000-0000-4000-8000-000000000010'::uuid $$;
CREATE FUNCTION public."current_role"() RETURNS text LANGUAGE sql STABLE AS $$ SELECT coalesce(current_setting('fixture.role',true),'teacher') $$;
CREATE FUNCTION public.can_manage_halaqa(uuid) RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT $1='00000000-0000-4000-8000-000000000100'::uuid $$;
CREATE FUNCTION public.assoc_ok(uuid) RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT true $$;
CREATE FUNCTION public.assoc_writable(uuid) RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT coalesce(current_setting('fixture.writable',true),'yes')='yes' $$;
CREATE FUNCTION public.rc18_can_manage_student(uuid) RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT $1='00000000-0000-4000-8000-000000000001'::uuid $$;
CREATE TABLE public.students(id uuid PRIMARY KEY,track_code text,status text,association_id uuid,halaqa_id uuid);
CREATE TABLE public.halaqas(id uuid PRIMARY KEY,halaqa_type text);
CREATE TABLE public.smart_plans(id uuid PRIMARY KEY,student_id uuid,scope_type text,halaqa_id uuid,plan_type text,review_tier text,status text,start_date date,end_date date,frozen_at timestamptz,title text,goal_unit text,target_units numeric,target_pages numeric,schedule_weekdays smallint[],auto_extend boolean,range_start_surah int,range_start_ayah int,settings jsonb,created_by uuid,period_month date);
CREATE TABLE public.sessions(id int PRIMARY KEY,halaqa_id uuid,session_date date);
CREATE TABLE public.smart_plan_phases(id int PRIMARY KEY,plan_id uuid,status text);
CREATE TYPE public.activity_type AS ENUM ('new_hifz','hifz','sard','review','review_near','review_far','tathbit','test','tilawah');
CREATE TABLE public.recitation_entries(id uuid PRIMARY KEY,student_id uuid,session_id int,plan_id uuid,phase_id int,activity_type public.activity_type);
INSERT INTO halaqas VALUES('00000000-0000-4000-8000-000000000100','regular'),('00000000-0000-4000-8000-000000000101','regular');
INSERT INTO students VALUES ('00000000-0000-4000-8000-000000000001','general_hifz','active',null,'00000000-0000-4000-8000-000000000100'),('00000000-0000-4000-8000-000000000002','general_hifz','active',null,'00000000-0000-4000-8000-000000000101');
INSERT INTO smart_plans(id,student_id,scope_type,halaqa_id,plan_type,review_tier,status,start_date,end_date,frozen_at)
VALUES('00000000-0000-4000-8000-000000000020','00000000-0000-4000-8000-000000000001','student','00000000-0000-4000-8000-000000000100','hifz','none','completed',current_date-40,current_date-10,now()),
('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000001','student','00000000-0000-4000-8000-000000000100','hifz','none','active',current_date-2,current_date+10,null);
BEGIN;
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/track_history.sql
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/khatm_approval.sql
SET LOCAL ROLE authenticated;
DO $gate$ BEGIN IF (public.rc_stability_khatm_capabilities()->>'enabled')::boolean THEN RAISE EXCEPTION 'dormant capability exposed'; END IF; END $gate$;
RESET ROLE;
UPDATE halaqati_stability_private.khatm_rollout SET enabled=true WHERE singleton;
SET LOCAL ROLE authenticated;
DO $test$
DECLARE a jsonb;b jsonb;denied boolean;
 sid constant uuid:='00000000-0000-4000-8000-000000000001'; rid constant uuid:='00000000-0000-4000-8000-000000000099';
BEGIN
 denied:=false;
 BEGIN
 PERFORM public.rc_stability_approve_khatm('00000000-0000-4000-8000-000000000002',rid,'general_hifz',57,1,'forward_surahs_forward_ayahs',60,true,'verified',ARRAY[0,1,2,3,4,5,6]::smallint[]);
 EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'cross-scope approval'; END IF;
 PERFORM set_config('fixture.role','guardian',true);
 denied:=false;
 BEGIN
 PERFORM public.rc_stability_approve_khatm(sid,rid,'general_hifz',57,1,'forward_surahs_forward_ayahs',60,true,'verified',ARRAY[0,1,2,3,4,5,6]::smallint[]);
 EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'guardian approval'; END IF;
 PERFORM set_config('fixture.role','teacher',true);
 denied:=false;
 BEGIN
 PERFORM public.rc_stability_approve_khatm(sid,rid,'general_hifz',57,30,'forward_surahs_forward_ayahs',60,true,'verified',ARRAY[0,1,2,3,4,5,6]::smallint[]);
 EXCEPTION WHEN SQLSTATE '22023' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'invalid ayah approval'; END IF;
 a:=public.rc_stability_approve_khatm(sid,rid,'general_hifz',57,1,'reverse_surahs_forward_ayahs',60,true,'verified',ARRAY[0,1,2,3,4,5,6]::smallint[]);
 b:=public.rc_stability_approve_khatm(sid,rid,'general_hifz',57,1,'reverse_surahs_forward_ayahs',60,true,'verified',ARRAY[0,1,2,3,4,5,6]::smallint[]);
 IF a IS DISTINCT FROM b OR NOT (a->>'ok')::boolean THEN RAISE EXCEPTION 'approval replay mismatch'; END IF;
 denied:=false;
 BEGIN
 PERFORM public.rc_stability_approve_khatm(sid,rid,'general_hifz',57,2,'reverse_surahs_forward_ayahs',60,true,'verified',ARRAY[0,1,2,3,4,5,6]::smallint[]);
 EXCEPTION WHEN SQLSTATE 'PT409' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'changed payload replay'; END IF;
END $test$;
RESET ROLE;
DO $test$
BEGIN
 IF (SELECT count(*) FROM halaqati_stability_private.khatm_approvals)<>1 THEN RAISE EXCEPTION 'audit duplicate'; END IF;
 IF NOT EXISTS(SELECT 1 FROM students WHERE id='00000000-0000-4000-8000-000000000001' AND track_code='tathbit') THEN RAISE EXCEPTION 'track not activated'; END IF;
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id='00000000-0000-4000-8000-000000000099' AND plan_type='tathbit' AND range_start_surah=57 AND range_start_ayah=1 AND target_pages=60) THEN RAISE EXCEPTION 'explicit plan missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id='00000000-0000-4000-8000-000000000020' AND plan_type='hifz' AND status='completed' AND frozen_at IS NOT NULL) THEN RAISE EXCEPTION 'past plan mutated'; END IF;
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id='00000000-0000-4000-8000-000000000021' AND plan_type='hifz' AND status='paused') THEN RAISE EXCEPTION 'active old plan not paused'; END IF;
 RAISE NOTICE 'REGRESSION_PASS explicit khatm approval, scoped role denial, valid start, atomic plan and replay';
END $test$;
ROLLBACK;
