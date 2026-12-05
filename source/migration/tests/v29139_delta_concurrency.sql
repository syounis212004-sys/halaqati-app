-- Discovery gate: reverse commit order and scope loss on existing protocol 2.
-- Execute only after v29135_scoped_delta.sql in disposable scoped_delta_fixture.
\set ON_ERROR_STOP on
DO $guard$
BEGIN
  IF current_database() <> 'scoped_delta_fixture' OR to_regclass('rc_internal.change_log') IS NULL THEN
    RAISE EXCEPTION 'Expected disposable scoped_delta_fixture';
  END IF;
END
$guard$;
CREATE EXTENSION IF NOT EXISTS dblink;

INSERT INTO public.sessions(id,session_date,status,owner)
VALUES ('29139000-0000-0000-0000-000000000001','2026-10-01','closed','00000000-0000-0000-0000-000000000001');
INSERT INTO public.recitation_entries(id,session_id,student_id,pages_count,created_at,owner)
VALUES
 ('29139000-0000-0000-0000-000000000011','29139000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000031',1,now(),'00000000-0000-0000-0000-000000000001'),
 ('29139000-0000-0000-0000-000000000012','29139000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000031',1,now(),'00000000-0000-0000-0000-000000000001');

SELECT set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
SET ROLE authenticated;
DO $initial$
DECLARE p jsonb;
BEGIN
 p:=public.rc_mobile_delta_v2('plan_recitations',null,'2026-10-01','2026-10-01');
 IF p->>'snapshot' IS DISTINCT FROM 'true' OR p->>'fallback_required' IS DISTINCT FROM 'false'
    OR p->>'count' IS DISTINCT FROM '2' OR p->>'has_more' IS DISTINCT FROM 'false' THEN
   RAISE EXCEPTION 'Expected complete 2-row snapshot';
 END IF;
 PERFORM set_config('race.cursor',p->>'cursor',false);
END
$initial$;
RESET ROLE;

-- A allocates its log sequence first, but remains uncommitted.
SELECT dblink_connect('slow_writer','dbname='||current_database());
SELECT dblink_exec('slow_writer','BEGIN');
SELECT dblink_exec('slow_writer',$sql$UPDATE public.recitation_entries SET pages_count=11 WHERE id='29139000-0000-0000-0000-000000000011'$sql$);
-- B allocates a later sequence and commits first (psql autocommit).
UPDATE public.recitation_entries SET pages_count=22 WHERE id='29139000-0000-0000-0000-000000000012';

SET ROLE authenticated;
DO $first$
DECLARE p jsonb;
BEGIN
 p:=public.rc_mobile_delta_v2('plan_recitations',current_setting('race.cursor'),'2026-10-01','2026-10-01');
 IF p->>'fallback_required' IS DISTINCT FROM 'false' OR p->>'snapshot' IS DISTINCT FROM 'false'
    OR p->>'count' IS DISTINCT FROM '2' OR p->>'has_more' IS DISTINCT FROM 'false'
    OR jsonb_array_length(p->'upserts') IS DISTINCT FROM 1
    OR p#>>'{upserts,0,id}' IS DISTINCT FROM '29139000-0000-0000-0000-000000000012'
    OR p#>>'{upserts,0,row,pages_count}' IS DISTINCT FROM '22' THEN
   RAISE EXCEPTION 'B must be visible while A is uncommitted';
 END IF;
 PERFORM set_config('race.cursor',p->>'cursor',false);
END
$first$;
RESET ROLE;
SELECT dblink_exec('slow_writer','COMMIT');
SELECT dblink_disconnect('slow_writer');

DO $sequence$
DECLARE a bigint; b bigint;
BEGIN
 SELECT max(seq) INTO a FROM rc_internal.change_log WHERE tbl='recitation_entries' AND row_id='29139000-0000-0000-0000-000000000011';
 SELECT max(seq) INTO b FROM rc_internal.change_log WHERE tbl='recitation_entries' AND row_id='29139000-0000-0000-0000-000000000012';
 IF a IS NULL OR b IS NULL OR a>=b THEN RAISE EXCEPTION 'Fixture did not create reverse commit order'; END IF;
END
$sequence$;
SET ROLE authenticated;
DO $late$
DECLARE p jsonb;
BEGIN
 p:=public.rc_mobile_delta_v2('plan_recitations',current_setting('race.cursor'),'2026-10-01','2026-10-01');
 IF p->>'fallback_required' IS DISTINCT FROM 'false' OR p->>'snapshot' IS DISTINCT FROM 'false'
    OR p->>'count' IS DISTINCT FROM '2' OR p->>'has_more' IS DISTINCT FROM 'false'
    OR jsonb_array_length(p->'upserts') IS DISTINCT FROM 1
    OR p#>>'{upserts,0,id}' IS DISTINCT FROM '29139000-0000-0000-0000-000000000011'
    OR p#>>'{upserts,0,row,pages_count}' IS DISTINCT FROM '11' THEN
   RAISE EXCEPTION 'Late commit A lost after cursor advanced over B';
 END IF;
 PERFORM set_config('race.cursor',p->>'cursor',false);
 p:=public.rc_mobile_delta_v2('plan_recitations',current_setting('race.cursor'),'2026-10-01','2026-10-01');
 IF jsonb_array_length(p->'upserts') IS DISTINCT FROM 0 OR p->>'count' IS DISTINCT FROM '2' THEN
   RAISE EXCEPTION 'Duplicate late update';
 END IF;
END
$late$;
RESET ROLE;

-- Visibility loss in this owner-based fixture: old cursor must fall back,
-- and the rebuilt scope must exclude the now-invisible row.
UPDATE public.recitation_entries SET owner='00000000-0000-0000-0000-000000000002'
WHERE id='29139000-0000-0000-0000-000000000011';
SET ROLE authenticated;
DO $scope$
DECLARE p jsonb;
BEGIN
 p:=public.rc_mobile_delta_v2('plan_recitations',current_setting('race.cursor'),'2026-10-01','2026-10-01');
 IF p->>'fallback_required' IS DISTINCT FROM 'true' THEN RAISE EXCEPTION 'Visibility loss did not invalidate cursor'; END IF;
 p:=public.rc_mobile_delta_v2('plan_recitations',null,'2026-10-01','2026-10-01');
 IF p->>'count' IS DISTINCT FROM '1' OR jsonb_array_length(p->'upserts') IS DISTINCT FROM 1
    OR p#>>'{upserts,0,id}' IS DISTINCT FROM '29139000-0000-0000-0000-000000000012' THEN
   RAISE EXCEPTION 'Scope reconciliation exposed an invisible row';
 END IF;
 PERFORM set_config('race.cursor',p->>'cursor',false);
END
$scope$;
RESET ROLE;
-- Relationship change is tracked as a dependency even though the simplified
-- fixture policy itself is owner-based, not a production membership policy.
INSERT INTO public.halaqa_teachers VALUES ('29139000-0000-0000-0000-000000000021','00000000-0000-0000-0000-000000000001');
SET ROLE authenticated;
DO $grant_change$
DECLARE p jsonb;
BEGIN
 p:=public.rc_mobile_delta_v2('plan_recitations',current_setting('race.cursor'),'2026-10-01','2026-10-01');
 IF p->>'fallback_required' IS DISTINCT FROM 'true' THEN RAISE EXCEPTION 'Grant did not invalidate cursor'; END IF;
 p:=public.rc_mobile_delta_v2('plan_recitations',null,'2026-10-01','2026-10-01');
 PERFORM set_config('race.cursor',p->>'cursor',false);
END
$grant_change$;
RESET ROLE;
DELETE FROM public.halaqa_teachers WHERE halaqa_id='29139000-0000-0000-0000-000000000021';
SET ROLE authenticated;
DO $revoke_change$
BEGIN
 IF public.rc_mobile_delta_v2('plan_recitations',current_setting('race.cursor'),'2026-10-01','2026-10-01')->>'fallback_required' IS DISTINCT FROM 'true' THEN
   RAISE EXCEPTION 'Revocation did not invalidate cursor';
 END IF;
END
$revoke_change$;
RESET ROLE;
SELECT 'v29139 reverse-commit and scope-invalidation fixture passed' AS result;
