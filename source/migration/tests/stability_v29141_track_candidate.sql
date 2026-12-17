\set ON_ERROR_STOP on
-- Isolated fixture, not production. Real UUIDs and role restrictions.
CREATE SCHEMA auth;
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$ SELECT '00000000-0000-4000-8000-000000000010'::uuid $$;
CREATE FUNCTION public."current_role"() RETURNS text LANGUAGE sql STABLE AS $$ SELECT 'teacher'::text $$;
CREATE FUNCTION public.rc18_can_manage_student(uuid) RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT $1='00000000-0000-4000-8000-000000000001'::uuid $$;
CREATE TYPE public.activity_type AS ENUM ('new_hifz','hifz','sard','review','review_near','review_far','tathbit','test','tilawah');
CREATE TABLE public.students(id uuid PRIMARY KEY,track_code text);
CREATE TABLE public.halaqas(id int PRIMARY KEY,halaqa_type text);
CREATE TABLE public.sessions(id int PRIMARY KEY,halaqa_id int,session_date date);
CREATE TABLE public.smart_plans(id uuid PRIMARY KEY,student_id uuid,scope_type text,plan_type text,review_tier text,status text,start_date date,end_date date);
CREATE TABLE public.smart_plan_phases(id int PRIMARY KEY,plan_id uuid,status text);
CREATE TABLE public.recitation_entries(id uuid PRIMARY KEY,student_id uuid,session_id int,plan_id uuid,phase_id int,activity_type public.activity_type,teacher_note text);
\ir ../../../docs/audits/stability-p0-r2-20261206/live-definitions/rc151_student_track_changed.sql.txt
\ir ../../../docs/audits/stability-p0-r2-20261206/live-definitions/rc151_archive_foreign_phases.sql.txt
\ir ../../../docs/audits/stability-p0-r2-20261206/live-definitions/rc15_guard_recitation_track.sql.txt
CREATE TRIGGER track_change AFTER UPDATE OF track_code ON students FOR EACH ROW EXECUTE FUNCTION rc151_student_track_changed();
CREATE TRIGGER archive_phases AFTER INSERT OR UPDATE OF plan_type ON smart_plans FOR EACH ROW EXECUTE FUNCTION rc151_archive_foreign_phases();
CREATE TRIGGER rc15_guard_recitation_track BEFORE INSERT OR UPDATE OF student_id,session_id,activity_type,plan_id,phase_id ON recitation_entries FOR EACH ROW EXECUTE FUNCTION rc15_guard_recitation_track();
INSERT INTO students VALUES ('00000000-0000-4000-8000-000000000001','general_hifz'),('00000000-0000-4000-8000-000000000002','general_hifz');
INSERT INTO halaqas VALUES (1,'regular'),(2,'program');
INSERT INTO sessions VALUES(1,1,current_date-2),(2,1,current_date+1),(3,2,current_date);
INSERT INTO smart_plans VALUES ('00000000-0000-4000-8000-000000000020','00000000-0000-4000-8000-000000000001','student','hifz','none','completed',current_date-30,current_date-1);
INSERT INTO smart_plan_phases VALUES (10,'00000000-0000-4000-8000-000000000020','completed');
INSERT INTO recitation_entries VALUES ('00000000-0000-4000-8000-000000000030','00000000-0000-4000-8000-000000000001',1,'00000000-0000-4000-8000-000000000020',10,'review_near',null);
BEGIN;
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/track_history.sql
-- Simulate installation having happened earlier than the historical test session;
-- only fixture owner can adjust baseline for this synthetic case.
UPDATE student_track_history SET effective_date=current_date-5 WHERE event_kind='baseline';
UPDATE students SET track_code='tathbit' WHERE id='00000000-0000-4000-8000-000000000001';
DO $test$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE plan_type='hifz' AND status='completed') OR NOT EXISTS(SELECT 1 FROM smart_plan_phases WHERE status='completed') THEN
 RAISE EXCEPTION 'history mutated'; END IF;
 IF (SELECT count(*) FROM student_track_history WHERE student_id='00000000-0000-4000-8000-000000000001' AND event_kind='change' AND previous_track_code='general_hifz' AND track_code='tathbit')<>1 THEN
 RAISE EXCEPTION 'transition audit missing'; END IF;
END $test$;
INSERT INTO recitation_entries VALUES ('00000000-0000-4000-8000-000000000031','00000000-0000-4000-8000-000000000001',1,'00000000-0000-4000-8000-000000000020',10,'new_hifz',null);
UPDATE recitation_entries SET activity_type='review_near',teacher_note='old edit' WHERE id='00000000-0000-4000-8000-000000000030';
INSERT INTO recitation_entries VALUES ('00000000-0000-4000-8000-000000000030','00000000-0000-4000-8000-000000000001',1,null,null,'review_near','upsert edit')
ON CONFLICT(id) DO UPDATE SET activity_type=excluded.activity_type,plan_id=excluded.plan_id,phase_id=excluded.phase_id,teacher_note=excluded.teacher_note;
DO $test$
DECLARE denied boolean:=false;
BEGIN
 IF NOT EXISTS(SELECT 1 FROM recitation_entries WHERE id='00000000-0000-4000-8000-000000000030' AND activity_type='review_near' AND phase_id=10 AND plan_id='00000000-0000-4000-8000-000000000020') THEN RAISE EXCEPTION 'old recitation mutated'; END IF;
 BEGIN
  INSERT INTO recitation_entries VALUES('00000000-0000-4000-8000-000000000032','00000000-0000-4000-8000-000000000001',2,null,null,'new_hifz',null);
 EXCEPTION WHEN SQLSTATE '23514' THEN denied:=true; END;
 IF NOT denied THEN RAISE EXCEPTION 'new hifz permitted after track change'; END IF;
 RAISE NOTICE 'REGRESSION_PASS BUG-05/06 historic plan and recitations preserved; late historical hifz accepted, new hifz rejected';
END $test$;
SET LOCAL ROLE authenticated;
DO $test$
BEGIN
 IF (SELECT count(*) FROM public.student_track_history)<>2 THEN RAISE EXCEPTION 'history scope leak'; END IF;
 IF has_table_privilege(current_user,'public.student_track_history','INSERT') OR has_table_privilege(current_user,'public.student_track_history','UPDATE') OR has_table_privilege(current_user,'public.student_track_history','DELETE') THEN RAISE EXCEPTION 'history writable by API role'; END IF;
 RAISE NOTICE 'REGRESSION_PASS scoped read and immutable history table fixture';
END $test$;
RESET ROLE;
ROLLBACK;
