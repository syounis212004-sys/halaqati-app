\set ON_ERROR_STOP on
\timing on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Fixture only'; end if;
end $$;
insert into public.halaqas values('30000000-0000-0000-0000-000000000099','Synthetic benchmark',true,null,null,null,null);
insert into public.students(id,full_name,user_id,halaqa_id,status,withdrawn_at)
select md5('bench-competition-student-'||i)::uuid,'Synthetic '||i,null,'30000000-0000-0000-0000-000000000099','active',null from generate_series(1,500) i;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare c uuid; d date:=(now() at time zone 'Asia/Gaza')::date; begin
 c:=(public.contest_v2_create(gen_random_uuid(),public.fixture_meta(),'halaqa',array['30000000-0000-0000-0000-000000000099'::uuid],null,
 public.fixture_rules()||jsonb_build_object('starts_on',d,'ends_on',d+39,'prayers',array['fajr','dhuhr','asr','maghrib','isha'],'review_hours',1,'min_rate',null,'min_coverage',null))->>'id')::uuid;
 perform public.contest_v2_decide(gen_random_uuid(),c,'approve');
 perform set_config('test.bench_contest',c::text,false);
 perform set_config('test.bench_day',(d-1)::text,false);
end $$;
reset role;
-- Synthetic clock shift only: production rules remain frozen.
update competition_v2_private.rules set starts_on=current_setting('test.bench_day')::date-39,ends_on=current_setting('test.bench_day')::date where contest_id=current_setting('test.bench_contest')::uuid;
update competition_v2_private.participants set joined_on=current_setting('test.bench_day')::date-39 where contest_id=current_setting('test.bench_contest')::uuid;
insert into competition_v2_private.prayer_facts(student_key,student_id,day,prayer,status,mosque,revision)
select md5('bench-competition-student-'||i)::uuid,md5('bench-competition-student-'||i)::uuid,
 current_setting('test.bench_day')::date-39+offset_day,q.prayer,
 case when (i+offset_day+q.ord)%5=0 then 'outside_mosque' else 'in_mosque' end,
 case when (i+offset_day+q.ord)%5<>0 then 'synthetic-mosque' end,1
from generate_series(1,500) i cross join generate_series(0,39) offset_day
cross join unnest(array['fajr','dhuhr','asr','maghrib','isha']) with ordinality q(prayer,ord);
analyze competition_v2_private.prayer_facts;
analyze competition_v2_private.participants;
analyze competition_v2_private.change_journal;
explain (analyze,buffers) select count(*) from competition_v2_private.opportunities(current_setting('test.bench_contest')::uuid);
do $$ begin
 if (select count(*) from competition_v2_private.opportunities(current_setting('test.bench_contest')::uuid))<>100000 then raise exception 'Benchmark opportunity count wrong'; end if;
end $$;
set role authenticated;
do $$ declare c uuid:=current_setting('test.bench_contest')::uuid; d date:=current_setting('test.bench_day')::date; cursor text; x jsonb; pages int:=0; total int:=0; bytes bigint:=0; start_at timestamptz:=clock_timestamp(); begin
 loop
  x:=public.contest_v2_delta(c,d,cursor,100);
  if x->>'fallback_required' is distinct from 'false' or x->>'snapshot' is distinct from 'true' then raise exception 'Benchmark initial snapshot invalid'; end if;
  cursor:=x->>'cursor'; pages:=pages+1; total:=total+jsonb_array_length(x->'upserts');bytes:=bytes+octet_length(x::text);
  exit when not(x->>'has_more')::boolean;
  if pages>6 then raise exception 'Unexpected pagination'; end if;
 end loop;
 if total<>500 or pages<>5 then raise exception 'Benchmark snapshot count wrong'; end if;
 perform set_config('test.bench_cursor',cursor,false);
 raise notice 'COMPETITION_PERF initial_snapshot students=% pages=% bytes=% ms=%',total,pages,bytes,extract(epoch from clock_timestamp()-start_at)*1000;
end $$;
reset role;
-- One real committed fact change after the cursor was captured.
update competition_v2_private.prayer_facts set status='not_prayed',mosque=null,revision=revision+1
where student_key=md5('bench-competition-student-1')::uuid and day=current_setting('test.bench_day')::date and prayer='fajr';
set role authenticated;
do $$ declare c uuid:=current_setting('test.bench_contest')::uuid; d date:=current_setting('test.bench_day')::date; cursor text:=current_setting('test.bench_cursor'); x jsonb;
 start_at timestamptz; delta_ms numeric[]:='{}'; progress_ms numeric[]:='{}'; elapsed numeric; p50 double precision; p95 double precision; begin
 start_at:=clock_timestamp();x:=public.contest_v2_delta(c,d,cursor,100);elapsed:=extract(epoch from clock_timestamp()-start_at)*1000;
 if x->>'fallback_required' is distinct from 'false' or x->>'snapshot' is distinct from 'false'
 or jsonb_array_length(x->'upserts')<>1 or x#>>'{upserts,0,id}'<>md5('bench-competition-student-1')::uuid::text then raise exception 'One-row benchmark delta wrong'; end if;
 cursor:=x->>'cursor';
 raise notice 'COMPETITION_PERF changed_student rows=1 bytes=% ms=%',octet_length(x::text),elapsed;
 for i in 1..30 loop
  start_at:=clock_timestamp();x:=public.contest_v2_delta(c,d,cursor,100);
  if x->>'fallback_required' is distinct from 'false' or jsonb_array_length(x->'upserts')<>0 then raise exception 'Unchanged cursor repeated rows'; end if;
  cursor:=x->>'cursor';
  delta_ms:=array_append(delta_ms,extract(epoch from clock_timestamp()-start_at)*1000);
  start_at:=clock_timestamp();x:=public.contest_v2_progress(c,md5('bench-competition-student-1')::uuid);
  if x->>'available' is distinct from 'true' then raise exception 'Benchmark student projection unavailable'; end if;
  progress_ms:=array_append(progress_ms,extract(epoch from clock_timestamp()-start_at)*1000);
 end loop;
 select percentile_cont(0.5) within group(order by t),percentile_cont(0.95) within group(order by t) into p50,p95 from unnest(delta_ms) t;
 raise notice 'COMPETITION_PERF empty_delta samples=30 p50_ms=% p95_ms=%',p50,p95;
 select percentile_cont(0.5) within group(order by t),percentile_cont(0.95) within group(order by t) into p50,p95 from unnest(progress_ms) t;
 raise notice 'COMPETITION_PERF student_progress samples=30 p50_ms=% p95_ms=%',p50,p95;
 start_at:=clock_timestamp();x:=public.contest_v2_begin_review(gen_random_uuid(),c,'Synthetic performance review');
 raise notice 'COMPETITION_PERF capture_review opportunities=100000 ms=%',extract(epoch from clock_timestamp()-start_at)*1000;
 perform public.contest_v2_signoff(gen_random_uuid(),c,1);
end $$;
reset role;
update competition_v2_private.reviews set started_at=now()-interval '2 hours' where contest_id=current_setting('test.bench_contest')::uuid and version=1;
set role authenticated;
do $$ declare c uuid:=current_setting('test.bench_contest')::uuid; x jsonb; start_at timestamptz:=clock_timestamp(); begin
 x:=public.contest_v2_finalize(gen_random_uuid(),c,1);
 if x->>'result_version' is distinct from '1' then raise exception 'Benchmark finalization failed'; end if;
 raise notice 'COMPETITION_PERF finalize opportunities=100000 ms=%',extract(epoch from clock_timestamp()-start_at)*1000;
end $$;
reset role;
do $$ begin
 if (select count(*) from competition_v2_private.results where contest_id=current_setting('test.bench_contest')::uuid and version=1)<>500 then raise exception 'Benchmark result count wrong'; end if;
end $$;
select 'competition 100k synthetic benchmark completed' as result;
