do $$
declare
  m date := date_trunc('month',(now() at time zone 'Asia/Gaza'))::date;
  g date := (now() at time zone 'Asia/Gaza')::date;
  h uuid := 'aaaaaaaa-0000-0000-0000-000000000001';
  t uuid := 'aaaaaaaa-0000-0000-0000-000000000002';
  c uuid := 'aaaaaaaa-0000-0000-0000-000000000003';
  a uuid := 'aaaaaaaa-0000-0000-0000-000000000004';
  s uuid := 'aaaaaaaa-0000-0000-0000-000000000005';
  p uuid := 'aaaaaaaa-0000-0000-0000-000000000006';
  q uuid := 'aaaaaaaa-0000-0000-0000-000000000007';
  b uuid := 'aaaaaaaa-0000-0000-0000-000000000008';
  paused uuid := 'aaaaaaaa-0000-0000-0000-000000000009';
  f uuid := 'aaaaaaaa-0000-0000-0000-000000000010';
  hist uuid := 'aaaaaaaa-0000-0000-0000-000000000011';
  x uuid := 'aaaaaaaa-0000-0000-0000-000000000012';
  y uuid := 'aaaaaaaa-0000-0000-0000-000000000013';
  z uuid := 'aaaaaaaa-0000-0000-0000-000000000014';
  hp uuid := 'aaaaaaaa-0000-0000-0000-000000000015';
  d date;
  d0 date;
  snapshot_count int;
  r jsonb;
begin
  insert into halaqas values(h,'regular');
  insert into students(id,halaqa_id,track_code) values(t,h,'tathbit'),(c,h,'general_hifz'),(a,h,'tathbit'),(s,h,'tathbit');
  insert into smart_plans(id,halaqa_id,student_id,plan_type,target_pages,start_date,end_date,period_month,settings,status)
  values
    (p,h,t,'tathbit',604,m-15,(m+interval '2 months')::date,(m-interval '1 month')::date,'{}','active'),
    (q,h,c,'hifz',101,m-15,(m+interval '2 months')::date,(m-interval '1 month')::date,'{}','active'),
    (b,h,a,'tathbit',23,(m-interval '1 month')::date,m-1,(m-interval '1 month')::date,'{"rolled_from":"aaaaaaaa-0000-0000-0000-000000000013"}','active'),
    (paused,h,s,'tathbit',10,(m-interval '1 month')::date,m-1,(m-interval '1 month')::date,'{"rolled_from":"aaaaaaaa-0000-0000-0000-000000000014"}','paused');
  insert into smart_plan_phases(id,plan_id,phase_order,phase_type,start_date,end_date,target_pages,status)
  values (f,q,1,'hifz',m-15,m-5,17,'completed');
  insert into sessions(id,halaqa_id,session_date,status) values(hist,h,m-9,'closed');
  insert into recitation_entries(student_id,session_id,plan_id,phase_id,activity_type)
  values(c,hist,q,f,'new_hifz');
  perform rc152_roll_tathbit_months_core();
  if not exists(select 1 from smart_plans where id=p and status='active' and target_pages=604 and end_date=(m+interval '2 months')::date) or (select count(*) from smart_plans where student_id=t)<>1 then
    raise exception 'REGRESSION: fixed-duration tathbit was clipped, frozen or copied';
  end if;
  perform rc152_roll_tathbit_months_core();
  if (select count(*) from smart_plans where student_id=a)<>2
     or not exists(select 1 from smart_plans where student_id=a and id<>b and start_date=m and end_date=(m+interval '1 month - 1 day')::date)
     or (select count(*) from smart_plans where student_id=s)<>1
     or not exists(select 1 from smart_plans where id=paused and status='paused') then
    raise exception 'REGRESSION: genuine monthly rollout not idempotent, or paused plan modified/resurrected';
  end if;
  perform rc19_start_month(m);
  perform rc19_start_month((m+interval '1 month')::date);
  if not exists(select 1 from smart_plans where id=q and start_date=m-15 and end_date=(m+interval '2 months')::date and target_pages=101)
    or (select count(*) from smart_plans where student_id=c)<>1
    or not exists(select 1 from smart_plan_phases where id=f and status='completed' and target_pages=17)
    or not exists(select 1 from recitation_entries where session_id=hist and plan_id=q and phase_id=f)
  then raise exception 'REGRESSION: Hifz plan identity/dates/phase/facts changed'; end if;
  r := rc19_record_plan_health(q,c,m-16,true,'red',0,10,0,10);
  if (r->>'should_notify')::boolean or exists(select 1 from smart_plan_health_daily where plan_id=q and day=m-16) then
    raise exception 'REGRESSION: out-of-range plan-health projection accepted';
  end if;
  select x.d0 into d from generate_series(g-8,g,interval '1 day') k(t)
    cross join lateral (select k.t::date d0) x where extract(dow from x.d0) in (0,1,2,3,4) order by x.d0 desc limit 1;
  update smart_plan_phases set status='active',start_date=m-15,end_date=(m+interval '2 months')::date where id=f;
  insert into sessions(halaqa_id,session_date,status) values(h,d,'open');
  r := rc19_record_plan_health(q,c,d,true,'red',0,10,0,10);
  if (r->>'should_notify')::boolean or not coalesce((r->>'retry_when_session_closed')::boolean,false)
    or exists(select 1 from smart_plan_health_daily where plan_id=q and day=d and scheduled)
  then raise exception 'REGRESSION: open session was treated as a final day'; end if;
  update sessions set status='closed' where session_date=d and halaqa_id=h;
  r := rc19_record_plan_health(q,c,d,true,'red',0,10,0,10);
  if not exists(select 1 from smart_plan_health_daily where plan_id=q and day=d and scheduled) then raise exception 'REGRESSION: closed eligible day not recorded'; end if;
  -- A previous eligible closed day plus today triggers one episode; an excused
  -- record or a reopened same-day session cannot continue it.
  SELECT k::date INTO d0 FROM generate_series(d-7,d-1,interval '1 day') k
  WHERE extract(dow from k) IN (0,1,2,3,4) ORDER BY k DESC LIMIT 1;
  INSERT INTO sessions(id,halaqa_id,session_date,status) VALUES(x,h,d0,'closed');
  r:=rc19_record_plan_health(q,c,d0,true,'red',0,10,0,10);
  IF (r->>'should_notify')::boolean THEN RAISE EXCEPTION 'REGRESSION: first late day notified'; END IF;
  r:=rc19_record_plan_health(q,c,d,true,'red',0,10,0,10);
  IF NOT (r->>'should_notify')::boolean OR (r->>'red_streak')::int<>2 THEN
    RAISE EXCEPTION 'REGRESSION: two consecutive final eligible days did not notify: %',r;
  END IF;
  PERFORM rc19_mark_plan_health_notified(q,c,d);
  r:=rc19_record_plan_health(q,c,d,true,'red',0,10,0,10);
  IF (r->>'should_notify')::boolean THEN RAISE EXCEPTION 'REGRESSION: notification dedupe failed'; END IF;
  INSERT INTO attendance_records VALUES(x,c,'excused');
  r:=rc19_record_plan_health(q,c,d,true,'red',0,10,0,10);
  IF (r->>'red_streak')::int<>1 THEN RAISE EXCEPTION 'REGRESSION: excused day counted as late'; END IF;
  UPDATE sessions SET status='open' WHERE session_date=d AND halaqa_id=h;
  r:=rc19_record_plan_health(q,c,d,true,'red',0,10,0,10);
  IF (r->>'should_notify')::boolean OR NOT (r->>'retry_when_session_closed')::boolean THEN
    RAISE EXCEPTION 'REGRESSION: reopened day remained final';
  END IF;
  SELECT count(*) INTO snapshot_count FROM smart_plan_health_daily;
  UPDATE smart_plans SET start_date=d+1 WHERE id=q;
  r:=rc19_record_plan_health(q,c,d,true,'red',0,10,0,10);
  IF (r->>'snapshot_accepted')::boolean OR (SELECT count(*) FROM smart_plan_health_daily)<>snapshot_count
    OR NOT EXISTS (SELECT 1 FROM smart_plan_health_daily WHERE plan_id=q AND day=d AND notification_sent_at IS NOT NULL)
  THEN RAISE EXCEPTION 'REGRESSION: date edit changed historical evidence or accepted a pre-start day'; END IF;
  -- Legacy current generated markers do not authorize mutating custom phases.
  INSERT INTO students(id,halaqa_id,track_code) VALUES(y,h,'general_hifz'),(z,h,'general_hifz');
  INSERT INTO smart_plans(id,halaqa_id,student_id,plan_type,target_pages,start_date,end_date,period_month,settings)
  VALUES(hp,h,y,'hifz',50,m,(m+interval '1 month - 1 day')::date,m,'{"plan_calendar_mode":"generated_month"}');
  INSERT INTO smart_plan_phases(plan_id,phase_order,phase_type,start_date,end_date,target_pages)
  VALUES(hp,1,'hifz',m+1,m+19,50);
  PERFORM rc19_start_month(m);
  IF NOT EXISTS (SELECT 1 FROM smart_plan_phases WHERE plan_id=hp AND start_date=m+1 AND end_date=m+19 AND target_pages=50)
    OR (SELECT count(*) FROM smart_plans WHERE student_id=y)<>1
  THEN RAISE EXCEPTION 'REGRESSION: manual phase adjustment was silently normalized'; END IF;
  IF (SELECT count(*) FROM smart_plans WHERE student_id=z AND start_date=m AND settings->>'plan_calendar_mode'='generated_month')<>1
  THEN RAISE EXCEPTION 'REGRESSION: normal missing monthly hifz was not generated'; END IF;
  PERFORM rc19_start_month(m);
  IF (SELECT count(*) FROM smart_plans WHERE student_id=z)<>1
  THEN RAISE EXCEPTION 'REGRESSION: ordinary hifz generation is not idempotent'; END IF;
  raise notice 'fixed lifecycle regression fixtures passed';
end $$;
