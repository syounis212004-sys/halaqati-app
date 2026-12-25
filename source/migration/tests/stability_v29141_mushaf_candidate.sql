\set ON_ERROR_STOP on
-- Isolated fixture; first verify the existing legacy contracts.
\ir v29137_mushaf_marks_guard.sql
-- Historical mark accepted by original guard but lacking a canonical word ID.
INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data)
VALUES(99,'new_hifz',2,2,1,1,0,'{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"10000000-0000-4000-8000-000000000099","base_revision":null,"marks":[{"id":"2:1:999","type":"Mistake","kind":"Word","page":2,"span":1}]}}');
\ir ../../../docs/audits/stability-p0-r2-20261206/candidate-sql/mushaf_revision_scope.sql
DO $test$
DECLARE a jsonb; b jsonb; c jsonb; got boolean;
BEGIN
 a:='{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"10000000-0000-4000-8000-000000000001","base_revision":null,"marks":[{"id":"2:1:1","type":"Mistake","kind":"Word","page":2,"span":1}]}}';
 b:=jsonb_set(jsonb_set(a,'{mushaf_marks_v1,revision}','"10000000-0000-4000-8000-000000000002"'),'{mushaf_marks_v1,base_revision}','"10000000-0000-4000-8000-000000000001"');
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(100,'new_hifz',2,2,1,1,0,a);
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(100,'new_hifz',2,2,1,1,0,b)
 ON CONFLICT(id) DO UPDATE SET selection_data=excluded.selection_data;
 IF (SELECT selection_data FROM recitation_entries WHERE id=100) IS DISTINCT FROM b THEN RAISE EXCEPTION 'valid upsert did not save'; END IF;
 -- Response loss, identical retry.
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(100,'new_hifz',2,2,1,1,0,b)
 ON CONFLICT(id) DO UPDATE SET selection_data=excluded.selection_data;
 -- Stale edit must be rejected.
 c:=jsonb_set(b,'{mushaf_marks_v1,revision}','"10000000-0000-4000-8000-000000000003"');
 got:=false;
 BEGIN
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(100,'new_hifz',2,2,1,1,0,c)
 ON CONFLICT(id) DO UPDATE SET selection_data=excluded.selection_data;
 EXCEPTION WHEN SQLSTATE 'PT409' THEN got:=true; END;
 IF NOT got OR (SELECT selection_data FROM recitation_entries WHERE id=100) IS DISTINCT FROM b THEN RAISE EXCEPTION 'stale revision accepted'; END IF;
 DELETE FROM recitation_entries WHERE id=100;
 got:=false;
 BEGIN
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(100,'new_hifz',2,2,1,1,0,b)
 ON CONFLICT(id) DO UPDATE SET selection_data=excluded.selection_data;
 EXCEPTION WHEN SQLSTATE 'PT409' THEN got:=true; END;
 IF NOT got OR EXISTS(SELECT 1 FROM recitation_entries WHERE id=100) THEN RAISE EXCEPTION 'update resurrected deleted record'; END IF;
 RAISE NOTICE 'REGRESSION_PASS BUG-07/16 valid upsert, same revision replay, stale revision and deleted target';
 a:='{"quran_traversal_direction":"EXPLICIT_SEGMENTS","qcf_line_keys":["2:1","604:12"],"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"10000000-0000-4000-8000-000000000004","base_revision":null,"marks":[{"id":"114:1:1","type":"Mistake","kind":"Word","page":300,"span":1}]}}';
 got:=false;
 BEGIN
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(101,'new_hifz',2,604,0.13,1,0,a);
 EXCEPTION WHEN SQLSTATE '22023' THEN got:=true; END;
 IF NOT got THEN RAISE EXCEPTION 'sparse gap mark accepted'; END IF;
 a:=jsonb_set(a,'{mushaf_marks_v1,marks,0,page}','604');
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(101,'new_hifz',2,604,0.13,1,0,a);
 got:=false;
 BEGIN
 UPDATE recitation_entries SET selection_data=jsonb_set(selection_data,'{quran_traversal_direction}','"REVERSE_SURAH_ORDER"') WHERE id=101;
 EXCEPTION WHEN SQLSTATE 'PT409' THEN got:=true; END;
 IF NOT got THEN RAISE EXCEPTION 'direction reused revision'; END IF;
 b:=jsonb_set(jsonb_set(a,'{mushaf_marks_v1,revision}','"10000000-0000-4000-8000-000000000005"'),'{mushaf_marks_v1,base_revision}','"10000000-0000-4000-8000-000000000004"');
 b:=jsonb_set(b,'{over_limit_pages}','[300]');
 got:=false;
 BEGIN
 UPDATE recitation_entries SET selection_data=b WHERE id=101;
 EXCEPTION WHEN SQLSTATE '22023' THEN got:=true; END;
 IF NOT got THEN RAISE EXCEPTION 'sparse over-limit page accepted'; END IF;
 -- A scoped note-only PATCH preserves the complete mark revision and scope.
 UPDATE recitation_entries SET teacher_note='note-only patch' WHERE id=101;
 IF (SELECT selection_data FROM recitation_entries WHERE id=101) IS DISTINCT FROM a THEN RAISE EXCEPTION 'note-only patch changed marks'; END IF;
 -- Legacy clients can update a note without stripping marks or changing scope.
 UPDATE recitation_entries SET teacher_note='legacy',selection_data=a-'mushaf_marks_v1'-'over_limit_pages' WHERE id=101;
 IF (SELECT selection_data FROM recitation_entries WHERE id=101) IS DISTINCT FROM a THEN RAISE EXCEPTION 'legacy note lost marks'; END IF;
 RAISE NOTICE 'REGRESSION_PASS BUG-17 exact coherent page membership, direction revision, over-limit and legacy note';
END $test$;

DO $membership$
DECLARE a jsonb; got boolean;
BEGIN
 a:='{"qcf_line_keys":["2:3"],"quran_segments":["2:1-2:1:ascending"],"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"10000000-0000-4000-8000-000000000006","base_revision":null,"marks":[{"id":"2:1:1","type":"Mistake","kind":"Word","page":2,"span":1}]}}';
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(102,'new_hifz',2,2,0.07,1,0,a);
 got:=false;
 BEGIN
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(103,'new_hifz',2,2,0.07,1,0,jsonb_set(a,'{mushaf_marks_v1,marks,0,id}','"2:1:999"'));
 EXCEPTION WHEN SQLSTATE '22023' THEN got:=true; END;
 IF NOT got THEN RAISE EXCEPTION 'nonexistent word accepted'; END IF;
 got:=false;
 BEGIN
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(104,'new_hifz',2,2,0.07,1,0,jsonb_set(a,'{mushaf_marks_v1,marks,0,id}','"1:1:1"'));
 EXCEPTION WHEN SQLSTATE '22023' THEN got:=true; END;
 IF NOT got THEN RAISE EXCEPTION 'wrong ayah page accepted'; END IF;
 got:=false;
 BEGIN
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(105,'new_hifz',2,2,0.07,1,0,jsonb_set(a,'{mushaf_marks_v1,marks,0,id}','"2:2:1"'));
 EXCEPTION WHEN SQLSTATE '22023' THEN got:=true; END;
 IF NOT got THEN RAISE EXCEPTION 'ayah outside explicit selection accepted'; END IF;
 RAISE NOTICE 'REGRESSION_PASS exact canonical word, page, explicit ayah scope';
END $membership$;

DO $legacy$
DECLARE b jsonb; got boolean:=false;
BEGIN
 SELECT selection_data INTO b FROM recitation_entries WHERE id=99;
 UPDATE recitation_entries SET teacher_note='legacy note' WHERE id=99;
 IF (SELECT selection_data FROM recitation_entries WHERE id=99) IS DISTINCT FROM b THEN RAISE EXCEPTION 'legacy note lost marks'; END IF;
 b:=jsonb_set(jsonb_set(b,'{mushaf_marks_v1,revision}','"10000000-0000-4000-8000-000000000098"'),'{mushaf_marks_v1,base_revision}','"10000000-0000-4000-8000-000000000099"');
 b:=jsonb_set(b,'{mushaf_marks_v1,marks}',(b->'mushaf_marks_v1'->'marks') || '[{"id":"2:1:1","type":"Prompt","kind":"Word","page":2,"span":0}]'::jsonb);
 UPDATE recitation_entries SET selection_data=b,prompts=1 WHERE id=99;
 b:=jsonb_set(jsonb_set(b,'{mushaf_marks_v1,revision}','"10000000-0000-4000-8000-000000000097"'),'{mushaf_marks_v1,base_revision}','"10000000-0000-4000-8000-000000000098"');
 b:=jsonb_set(b,'{mushaf_marks_v1,marks,0,span}','2');
 BEGIN
 UPDATE recitation_entries SET selection_data=b WHERE id=99;
 EXCEPTION WHEN SQLSTATE '22023' THEN got:=true; END;
 IF NOT got THEN RAISE EXCEPTION 'changed legacy invalid word accepted'; END IF;
 RAISE NOTICE 'REGRESSION_PASS retain unchanged historical marks and reject mutated invalid marks';
END $legacy$;
SELECT 'v29141 mushaf exact-membership fixture passed';
