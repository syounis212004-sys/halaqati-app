-- Run only after tests/v29135_scoped_delta.sql in a disposable fixture.
\set ON_ERROR_STOP on
DO $guard$
BEGIN
  IF current_database() <> 'scoped_delta_fixture' OR to_regclass('rc_internal.change_log') IS NULL THEN
    RAISE EXCEPTION 'Expected disposable scoped_delta_fixture';
  END IF;
END
$guard$;
INSERT INTO public.sessions (id,session_date,status,owner)
SELECT md5('bench-day-' || day)::uuid, DATE '2026-01-01' + day, 'closed',
       '00000000-0000-0000-0000-000000000001'::uuid
FROM generate_series(0,39) day;
INSERT INTO public.recitation_entries (id,session_id,student_id,pages_count,created_at,owner)
SELECT md5('bench-row-' || n)::uuid, md5('bench-day-' || n / 2500)::uuid,
       md5('bench-student-' || (n % 2500) / 5)::uuid, 1,
       TIMESTAMPTZ '2026-01-01 00:00:00+00' + n * INTERVAL '1 second',
       '00000000-0000-0000-0000-000000000001'::uuid
FROM generate_series(0,99999) n;
ANALYZE public.sessions;
ANALYZE public.recitation_entries;
ANALYZE rc_internal.change_log;
SELECT set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
SET ROLE authenticated;
DO $snapshot$
DECLARE
  page jsonb;
  token text;
  rows_seen integer := 0;
BEGIN
  LOOP
    page := public.rc_mobile_delta_v2('plan_recitations',token,'2026-01-01','2026-01-01');
    IF (page->>'fallback_required')::boolean IS DISTINCT FROM false OR (page->>'snapshot')::boolean IS DISTINCT FROM true
       OR jsonb_typeof(page->'upserts') IS DISTINCT FROM 'array' OR nullif(page->>'cursor','') IS NULL
       OR jsonb_typeof(page->'has_more') IS DISTINCT FROM 'boolean' THEN
      RAISE EXCEPTION 'Expected scoped snapshot';
    END IF;
    rows_seen := rows_seen + jsonb_array_length(page->'upserts');
    token := page->>'cursor';
    EXIT WHEN NOT (page->>'has_more')::boolean;
  END LOOP;
  IF rows_seen <> 2500 THEN RAISE EXCEPTION 'Incomplete one-day scope: %', rows_seen; END IF;
  PERFORM set_config('bench.cursor',token,false);
END
$snapshot$;
RESET ROLE;
CREATE TEMP TABLE samples (n integer PRIMARY KEY, ms numeric NOT NULL, bytes integer NOT NULL);
GRANT INSERT,SELECT ON samples TO authenticated;
CREATE FUNCTION pg_temp.measure_delta(sample_number integer) RETURNS void LANGUAGE plpgsql AS $measure$
DECLARE
  started timestamptz := clock_timestamp();
  page jsonb;
  elapsed interval;
BEGIN
  page := public.rc_mobile_delta_v2('plan_recitations',current_setting('bench.cursor'),'2026-01-01','2026-01-01');
  elapsed := clock_timestamp() - started;
  IF (page->>'snapshot')::boolean IS DISTINCT FROM false OR (page->>'fallback_required')::boolean IS DISTINCT FROM false
     OR (page->>'has_more')::boolean IS DISTINCT FROM false OR nullif(page->>'cursor','') IS NULL
     OR (page->>'count')::integer IS DISTINCT FROM 2500 OR jsonb_array_length(page->'upserts') IS DISTINCT FROM 1
     OR page->'deletes' IS DISTINCT FROM '[]'::jsonb OR page#>>'{upserts,0,id}' IS DISTINCT FROM md5('bench-row-0')::uuid::text
     OR (page#>>'{upserts,0,row,pages_count}')::integer IS DISTINCT FROM sample_number THEN
    RAISE EXCEPTION 'Expected single committed update for sample %', sample_number;
  END IF;
  PERFORM set_config('bench.cursor',page->>'cursor',false);
  INSERT INTO pg_temp.samples VALUES (sample_number,extract(epoch FROM elapsed)*1000,octet_length(page::text));
END
$measure$;
-- Each write commits before its read. Use the fixture role to time the RPC with RLS.
SELECT format('UPDATE public.recitation_entries SET pages_count=%s WHERE id=md5(''bench-row-0'')::uuid',n),
       'SET ROLE authenticated',format('SELECT pg_temp.measure_delta(%s)',n),'RESET ROLE'
FROM generate_series(1,35) n
\gexec
SELECT count(*) AS measured_samples, percentile_disc(0.5) WITHIN GROUP (ORDER BY ms) AS p50_ms,
       percentile_disc(0.95) WITHIN GROUP (ORDER BY ms) AS p95_ms, max(bytes) AS max_response_bytes
FROM samples WHERE n > 5;
UPDATE public.recitation_entries SET pages_count=36 WHERE id=md5('bench-row-0')::uuid;
SET ROLE authenticated;
EXPLAIN (ANALYZE, BUFFERS, TIMING OFF)
SELECT public.rc_mobile_delta_v2('plan_recitations',current_setting('bench.cursor'),'2026-01-01','2026-01-01');
RESET ROLE;
