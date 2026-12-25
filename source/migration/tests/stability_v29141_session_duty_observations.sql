\set ON_ERROR_STOP on
SET TIME ZONE 'Asia/Gaza';
-- Extend the already isolated actual-scope fixture to match the historical duty fields.
ALTER TABLE students ADD COLUMN category_id uuid;
ALTER TABLE smart_plans ADD COLUMN category_id uuid, ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();
-- No recitation data in this fixture yet; align the synthetic session identity to real UUID columns.
ALTER TABLE sessions ALTER COLUMN id TYPE uuid USING fixture_uuid(id);
ALTER TABLE sessions ADD COLUMN status text DEFAULT 'open',ADD COLUMN session_type text DEFAULT 'tasmee',ADD COLUMN activity_data jsonb DEFAULT '{}'::jsonb;
ALTER TABLE recitation_entries ALTER COLUMN session_id TYPE uuid USING fixture_uuid(session_id);
INSERT INTO sessions(id,halaqa_id,session_date,status) VALUES(fixture_uuid(700),fixture_uuid(100),current_date,'open'),(fixture_uuid(701),fixture_uuid(100),current_date-1,'closed'),(fixture_uuid(702),fixture_uuid(100),current_date-1,'open');
INSERT INTO smart_plans(id,student_id,scope_type,halaqa_id,plan_type,review_tier,status,start_date,end_date,updated_at)
VALUES(fixture_uuid(800),fixture_uuid(5),'student',fixture_uuid(100),'hifz','none','active',current_date-2,current_date+10,'2026-12-01T00:00:00Z'),
(fixture_uuid(801),fixture_uuid(6),'student',fixture_uuid(100),'hifz','none','active',current_date-2,current_date+10,'2026-12-01T00:00:00Z');
BEGIN;
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/session_duty_observations.sql
SET LOCAL ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(10)::text,true);
DO $$ BEGIN IF (public.rc_stability_session_duty_capabilities()->>'enabled')::boolean THEN RAISE EXCEPTION 'capture enabled by default'; END IF; END $$;
RESET ROLE;
UPDATE halaqati_stability_private.session_duty_rollout SET enabled=true WHERE singleton;
CREATE FUNCTION public.fixture_duty(s int,p int,keys jsonb DEFAULT '["523:1","523:2"]') RETURNS jsonb LANGUAGE sql IMMUTABLE AS $$
 SELECT jsonb_build_array(jsonb_build_object('student_id',fixture_uuid(s),'plan_id',fixture_uuid(p),'activity_key','hifz','plan_updated_at','2026-12-01T00:00:00Z','duty',jsonb_build_object('kind','hifz','pages',0.13,'line_keys',keys)))
$$;
SET LOCAL ROLE authenticated;
DO $test$
DECLARE a jsonb;b jsonb;denied boolean;
BEGIN
 PERFORM set_config('fixture.uid',fixture_uuid(10)::text,true);
 a:=public.rc_stability_capture_session_duties(fixture_uuid(700),fixture_duty(5,800));
 b:=public.rc_stability_capture_session_duties(fixture_uuid(700),fixture_duty(5,800,'["524:1","524:2"]'));
 IF (a->>'inserted')::int<>1 OR (b->>'inserted')::int<>0 OR a->'rows' IS DISTINCT FROM b->'rows' THEN RAISE EXCEPTION 'first snapshot not immutable'; END IF;
 IF jsonb_array_length(public.rc_stability_session_duties(fixture_uuid(701))->'rows')<>0 THEN RAISE EXCEPTION 'legacy snapshot fabricated'; END IF;
 denied:=false; BEGIN PERFORM public.rc_stability_capture_session_duties(fixture_uuid(701),fixture_duty(5,800)); EXCEPTION WHEN SQLSTATE 'PT409' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'closed session accepted capture'; END IF;
 denied:=false; BEGIN PERFORM public.rc_stability_capture_session_duties(fixture_uuid(702),fixture_duty(5,800)); EXCEPTION WHEN SQLSTATE 'PT409' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'backdated session accepted new observation'; END IF;
 denied:=false; BEGIN PERFORM public.rc_stability_capture_session_duties(fixture_uuid(700),fixture_duty(6,801,'["523:1","523:1"]')); EXCEPTION WHEN SQLSTATE '22023' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'duplicate keys accepted'; END IF;
 denied:=false; BEGIN PERFORM public.rc_stability_capture_session_duties(fixture_uuid(700),jsonb_set(fixture_duty(6,801),'{0,duty,kind}','"review"')); EXCEPTION WHEN SQLSTATE '22023' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'mismatched activity kind accepted'; END IF;
 denied:=false; BEGIN PERFORM public.rc_stability_capture_session_duties(fixture_uuid(700),fixture_duty(6,801)#-'{0,duty,kind}'); EXCEPTION WHEN SQLSTATE '22023' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'missing activity kind accepted'; END IF;
 PERFORM set_config('fixture.uid',fixture_uuid(14)::text,true);
 denied:=false; BEGIN PERFORM public.rc_stability_session_duties(fixture_uuid(700)); EXCEPTION WHEN insufficient_privilege THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'guardian can read staff-only scope'; END IF;
END $test$;
RESET ROLE;
INSERT INTO recitation_entries(id,student_id,session_id,activity_type) VALUES(fixture_uuid(900),fixture_uuid(6),fixture_uuid(700),'new_hifz');
UPDATE smart_plans SET updated_at=now() WHERE id=fixture_uuid(800);
SET LOCAL ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(10)::text,true);
DO $test$
DECLARE a jsonb;b jsonb;
BEGIN
 a:=public.rc_stability_capture_session_duties(fixture_uuid(700),fixture_duty(6,801));
 b:=public.rc_stability_session_duties(fixture_uuid(700));
 IF (a->>'skipped')::int<>1 OR jsonb_array_length(b->'rows')<>1 OR b->'rows'->0->'duty'->'line_keys'<>'["523:1","523:2"]'::jsonb THEN RAISE EXCEPTION 'late or edited plan replaced original duty'; END IF;
 RAISE NOTICE 'REGRESSION_PASS immutable first confirmed observed duty, closed legacy unknown, exact QCF, post-recitation capture skipped and scoped read';
END $test$;
RESET ROLE;
UPDATE sessions SET session_date=current_date-1 WHERE id=fixture_uuid(700);
SET LOCAL ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(10)::text,true);
DO $$ BEGIN
 IF jsonb_array_length(public.rc_stability_session_duties(fixture_uuid(700))->'rows')<>0 THEN RAISE EXCEPTION 'date-edited session relabelled historical observation'; END IF;
END $$;
RESET ROLE;
UPDATE sessions SET session_date=current_date,halaqa_id=fixture_uuid(102) WHERE id=fixture_uuid(700);
SET LOCAL ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(13)::text,true);
DO $$ BEGIN
 IF jsonb_array_length(public.rc_stability_session_duties(fixture_uuid(700))->'rows')<>0 THEN RAISE EXCEPTION 'scope-edited session leaked old observation'; END IF;
END $$;
RESET ROLE;
ROLLBACK;
