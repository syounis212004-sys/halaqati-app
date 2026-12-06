\set ON_ERROR_STOP on
-- Disposable PostgreSQL fixture. Exact captured guard functions; no real user data.
CREATE TYPE public.activity_type AS ENUM ('new_hifz','hifz','sard','review','review_near','review_far','tathbit','test','tilawah');
CREATE TABLE public.students(id int PRIMARY KEY,track_code text);
CREATE TABLE public.halaqas(id int PRIMARY KEY,halaqa_type text);
CREATE TABLE public.sessions(id int PRIMARY KEY,halaqa_id int,session_date date);
CREATE TABLE public.smart_plans(id int PRIMARY KEY,student_id int,plan_type text,status text,start_date date,end_date date);
CREATE TABLE public.recitation_entries(id int PRIMARY KEY,student_id int,session_id int,plan_id int,phase_id int,activity_type public.activity_type,input_method text,start_surah int,start_ayah int,end_surah int,end_ayah int,start_page numeric,end_page numeric,pages_count numeric,mistakes int,prompts int,selected_surahs int[],teacher_note text,selection_data jsonb NOT NULL DEFAULT '{}');
\ir ../../../docs/audits/stability-p0-r2-20261206/live-definitions/aa_mushaf_marks_guard_v1.sql.txt
\ir ../../../docs/audits/stability-p0-r2-20261206/live-definitions/rc15_guard_recitation_track.sql.txt
CREATE TRIGGER aa_mushaf_marks_guard_v1 BEFORE INSERT OR UPDATE ON recitation_entries FOR EACH ROW EXECUTE FUNCTION aa_mushaf_marks_guard_v1();
CREATE TRIGGER rc15_guard_recitation_track BEFORE INSERT OR UPDATE OF student_id,session_id,activity_type,plan_id,phase_id ON recitation_entries FOR EACH ROW EXECUTE FUNCTION rc15_guard_recitation_track();
INSERT INTO students VALUES(1,'general_hifz');
INSERT INTO halaqas VALUES(1,'regular'),(2,'program');
INSERT INTO sessions VALUES(1,1,'2026-11-25'),(2,1,'2026-12-06'),(3,2,'2026-12-06');
INSERT INTO smart_plans VALUES(1,1,'hifz','completed','2026-11-01','2026-11-30'),(2,1,'tathbit','active','2026-12-01','2026-12-31');
INSERT INTO recitation_entries(id,student_id,session_id,plan_id,phase_id,activity_type) VALUES(1,1,1,1,10,'new_hifz'),(2,1,1,1,10,'review_near');
UPDATE students SET track_code='tathbit' WHERE id=1;
DO $p0$
DECLARE rejected boolean:=false; m jsonb;
BEGIN
 BEGIN
  INSERT INTO recitation_entries(id,student_id,session_id,plan_id,phase_id,activity_type) VALUES(3,1,1,1,10,'new_hifz');
 EXCEPTION WHEN SQLSTATE '23514' THEN rejected:=true; END;
 IF NOT rejected THEN RAISE EXCEPTION 'BUG-06 delayed hifz baseline not reproduced'; END IF;
 RAISE NOTICE 'OBSERVED_RUNTIME_RED BUG-06 late historical hifz rejected';
 UPDATE recitation_entries SET activity_type='review_near' WHERE id=2;
 IF NOT EXISTS(SELECT 1 FROM recitation_entries WHERE id=2 AND activity_type='tathbit' AND phase_id IS NULL AND plan_id IS NULL) THEN RAISE EXCEPTION 'BUG-06 historical review mutation not reproduced'; END IF;
 RAISE NOTICE 'OBSERVED_RUNTIME_RED BUG-06 historical review recategorized and unlinked';
 UPDATE recitation_entries SET teacher_note='historical note control' WHERE id=1;
 IF NOT EXISTS(SELECT 1 FROM recitation_entries WHERE id=1 AND activity_type='new_hifz' AND phase_id=10 AND plan_id=1) THEN RAISE EXCEPTION 'note-only historical control changed scope'; END IF;
 -- For identical POST replay the EXCLUDED row includes the BEFORE INSERT canonicalization.
 m:='{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"20000000-0000-4000-8000-000000000001","base_revision":null,"marks":[{"id":"2:1:1","type":"Mistake","kind":"Word","page":2,"span":1}]}}';
 INSERT INTO recitation_entries(id,student_id,session_id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(4,1,2,'review_near',2,2,1,1,0,m);
 INSERT INTO recitation_entries(id,student_id,session_id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(4,1,2,'review_near',2,2,1,1,0,m)
 ON CONFLICT(id) DO UPDATE SET student_id=excluded.student_id,session_id=excluded.session_id,activity_type=excluded.activity_type,plan_id=excluded.plan_id,phase_id=excluded.phase_id,start_page=excluded.start_page,end_page=excluded.end_page,pages_count=excluded.pages_count,mistakes=excluded.mistakes,prompts=excluded.prompts,selection_data=excluded.selection_data;
 IF (SELECT count(*) FROM recitation_entries WHERE id=4 AND activity_type='tathbit' AND plan_id=2 AND selection_data=m)<>1 THEN RAISE EXCEPTION 'lost-response replay control failed'; END IF;
 RAISE NOTICE 'OBSERVED_RUNTIME_CONTROL BUG-16 canonical EXCLUDED replay accepted; full HTTP/outbox still untested';
 INSERT INTO recitation_entries(id,student_id,session_id,plan_id,phase_id,activity_type) VALUES(5,1,3,2,10,'tilawah');
 IF NOT EXISTS(SELECT 1 FROM recitation_entries WHERE id=5 AND activity_type='tilawah' AND plan_id IS NULL AND phase_id IS NULL) THEN RAISE EXCEPTION 'program control failed'; END IF;
 RAISE NOTICE 'OBSERVED_RUNTIME_CONTROL program tilawah remains independent';
END $p0$;
