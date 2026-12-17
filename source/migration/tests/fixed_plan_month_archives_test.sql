DO $$
DECLARE
 m date := date_trunc('month',(now() at time zone 'Asia/Gaza'))::date;
 py date := (m-interval '2 months')::date;
 pm date := (m-interval '1 month')::date;
 h uuid := 'aaaaaaaa-0000-0000-0000-000000000001';
 s uuid := 'bbbbbbbb-0000-0000-0000-000000000002';
 p uuid := 'bbbbbbbb-0000-0000-0000-000000000003';
 pp uuid := 'bbbbbbbb-0000-0000-0000-000000000004';
 a uuid := 'bbbbbbbb-0000-0000-0000-000000000005';
 b uuid := 'bbbbbbbb-0000-0000-0000-000000000006';
 c uuid := 'bbbbbbbb-0000-0000-0000-000000000007';
 prior_count int;
BEGIN
 INSERT INTO halaqas VALUES(h,'regular') ON CONFLICT DO NOTHING;
 INSERT INTO students(id,halaqa_id,track_code) VALUES(s,h,'tathbit');
 INSERT INTO smart_plans(id,student_id,halaqa_id,start_date,end_date,period_month,target_pages,status)
 VALUES(p,s,h,py+14,m+20,py,604,'active'),(pp,s,h,py,pm-1,py,12,'paused');
 INSERT INTO sessions(id,halaqa_id,session_date,status) VALUES(a,h,py+15,'closed'),(b,h,pm+8,'closed'),(c,h,pm+9,'open');
 INSERT INTO recitation_entries(plan_id,student_id,session_id,pages_count,activity_type)
 VALUES(p,s,a,9,'tathbit'),(p,s,b,11,'tathbit'),(p,s,c,22,'tathbit'),(NULL,s,a,40,'tathbit');
 PERFORM rc18_archive_finished_plans(m);
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=pp AND status='paused' AND frozen_at IS NULL)
 THEN RAISE EXCEPTION 'REGRESSION: archival rollover turned paused plan into a completable source'; END IF;
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=p AND status='active' AND end_date=m+20 AND frozen_at IS NULL)
 THEN RAISE EXCEPTION 'REGRESSION: monthly snapshots froze or changed active custom plan'; END IF;
 IF (SELECT count(*) FROM smart_plan_month_archives WHERE source_plan_id=p)<>2
   OR (SELECT done_pages FROM smart_plan_month_archives WHERE source_plan_id=p AND period_month=py) IS DISTINCT FROM 9::numeric
   OR (SELECT done_pages FROM smart_plan_month_archives WHERE source_plan_id=p AND period_month=pm) IS DISTINCT FROM 11::numeric
 THEN RAISE EXCEPTION 'REGRESSION: fixed-duration factual monthly slices missing or double counted'; END IF;
 PERFORM rc18_archive_finished_plans((m+interval '1 month')::date);
 IF (SELECT count(*) FROM smart_plan_month_archives WHERE source_plan_id=p)<>2
 THEN RAISE EXCEPTION 'REGRESSION: duplicate or future-month archive created'; END IF;
 IF (SELECT sum(halaqati_plan_private.month_nominal_target(604,py+14,m+20,array[0,1,2,3,4]::smallint[],NULL,
     greatest(k::date,py+14),least((k+interval '1 month - 1 day')::date,m+20)))
     FROM generate_series(py,m,interval '1 month') k) <> 604 THEN
   RAISE EXCEPTION 'REGRESSION: period nominal targets do not sum to original goal';
 END IF;
 RAISE NOTICE 'Archive monthly slices and paused-state fixtures passed';
END $$;
