\set ON_ERROR_STOP on
-- Disposable PostgreSQL only. Existing fixture then captured live guard (not a production migration).
\ir v29137_mushaf_marks_guard.sql
\ir ../../../docs/audits/stability-p0-r2-20261206/live-definitions/aa_mushaf_marks_guard_v1.sql.txt
DO $p0$
DECLARE x jsonb; y jsonb; rejected boolean:=false;
BEGIN
 x:='{"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"10000000-0000-4000-8000-000000000001","base_revision":null,"marks":[{"id":"2:1:1","type":"Mistake","kind":"Word","page":2,"span":1}]}}';
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(100,'new_hifz',2,2,1,1,0,x);
 y:=jsonb_set(jsonb_set(x,'{mushaf_marks_v1,revision}','"10000000-0000-4000-8000-000000000002"'),'{mushaf_marks_v1,base_revision}','"10000000-0000-4000-8000-000000000001"');
 BEGIN
  INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(100,'new_hifz',2,2,1,1,0,y)
  ON CONFLICT(id) DO UPDATE SET selection_data=excluded.selection_data;
 EXCEPTION WHEN sqlstate 'PT409' THEN
  IF SQLERRM NOT LIKE '%unknown base revision%' THEN RAISE; END IF;
  rejected:=true;
 END;
 IF NOT rejected THEN RAISE EXCEPTION 'BUG-07 baseline not reproduced'; END IF;
 RAISE NOTICE 'OBSERVED_RUNTIME_RED BUG-07 valid upsert rejected';
 IF (SELECT selection_data FROM recitation_entries WHERE id=100) IS DISTINCT FROM x THEN RAISE EXCEPTION 'failed upsert changed row'; END IF;
 -- Control: same update through direct UPDATE should work.
 UPDATE recitation_entries SET selection_data=y WHERE id=100;
 IF (SELECT selection_data FROM recitation_entries WHERE id=100) IS DISTINCT FROM y THEN RAISE EXCEPTION 'PATCH control failed'; END IF;
 -- Sparse range: pages 2 and 604 only. page 300 must not be accepted by a corrected guard.
 x:='{"quran_traversal_direction":"EXPLICIT_SEGMENTS","qcf_line_keys":["2:1","604:1"],"over_limit_pages":[],"mushaf_marks_v1":{"version":1,"scheme":"qcf_v2_saw","revision":"10000000-0000-4000-8000-000000000003","base_revision":null,"marks":[{"id":"18:1:1","type":"Mistake","kind":"Word","page":300,"span":1}]}}';
 INSERT INTO recitation_entries(id,activity_type,start_page,end_page,pages_count,mistakes,prompts,selection_data) VALUES(101,'new_hifz',2,604,0.13,1,0,x);
 RAISE NOTICE 'OBSERVED_RUNTIME_RED BUG-17 sparse gap page accepted';
 UPDATE recitation_entries SET selection_data=jsonb_set(selection_data,'{quran_traversal_direction}','"REVERSE_SURAH_ORDER"') WHERE id=101;
 RAISE NOTICE 'OBSERVED_RUNTIME_RED BUG-17 direction changed without revision';
END $p0$;
