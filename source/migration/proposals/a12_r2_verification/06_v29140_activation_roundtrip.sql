-- CI ONLY: exact Android-branch activation and rollback files, PostgreSQL 17.6 fixture.
\set ON_ERROR_STOP on
DO $guard$ BEGIN
 IF current_database() <> 'a12_fixture' OR current_setting('server_version_num')::integer <> 170006 THEN
   RAISE EXCEPTION 'Requires isolated PostgreSQL 17.6 a12_fixture';
 END IF;
END $guard$;

\ir 20261206_v29140_b2_v3_activation_CANDIDATE.sql
\ir 20261206_v29140_b2_v3_activation_CANDIDATE.sql

DO $acl$ BEGIN
 IF has_function_privilege('anon','public.rc_mobile_delta_v3(text,text,date,date)','EXECUTE')
    OR has_function_privilege('service_role','public.rc_mobile_delta_v3(text,text,date,date)','EXECUTE')
    OR has_function_privilege('anon','rc_internal.b2_mobile_delta_v3(text,text,date,date)','EXECUTE')
    OR has_function_privilege('service_role','rc_internal.b2_mobile_delta_v3(text,text,date,date)','EXECUTE')
    OR NOT has_function_privilege('authenticated','public.rc_mobile_delta_v3(text,text,date,date)','EXECUTE')
    OR NOT has_schema_privilege('authenticated','rc_internal','USAGE')
 THEN RAISE EXCEPTION 'V3 activation ACL failed'; END IF;
 IF EXISTS (SELECT 1 FROM pg_trigger WHERE tgname IN ('b1_shadow_global_insert','b1_shadow_recitation_iud','b1_shadow_illegal_log_change'))
 THEN RAISE EXCEPTION 'B2 activation must leave B1 dormant'; END IF;
END $acl$;

BEGIN;
INSERT INTO public.students(id,full_name,primary_teacher_id,halaqa_id,association_id)
 SELECT md5('v3-pagination-'||g)::uuid, 'Synthetic V3 student '||g,
 md5('teacher-A')::uuid,md5('halaqa-A')::uuid,md5('A')::uuid
 FROM generate_series(1,501) g;
SELECT set_config('request.jwt.claim.sub',md5('teacher-A')::uuid::text,true);
SET LOCAL ROLE authenticated;
DO $pages$
DECLARE r jsonb; c text; terminal_cursor text; n integer; total integer:=0; seen uuid[]:=ARRAY[]::uuid[]; i integer; row_id uuid;
BEGIN
 SELECT count(*) INTO n FROM public.students;
 IF n<=500 THEN RAISE EXCEPTION 'Expected multipage teacher fixture'; END IF;
 FOR i IN 1..10 LOOP
   r:=public.rc_mobile_delta_v3('students',c,NULL,NULL);
   IF r->>'protocol' <> '3' OR r->>'dataset' <> 'students' OR r->>'fallback_required' <> 'false'
      OR r->>'snapshot' <> 'true' OR r->>'preserve_outbox' <> 'true'
      OR r->>'cached_read_allowed' <> 'false' OR r->>'requires_verified_baseline' <> 'false'
   THEN RAISE EXCEPTION 'Wrong V3 snapshot contract: %',r-'upserts'; END IF;
   FOR row_id IN SELECT (j->>'id')::uuid FROM jsonb_array_elements(r->'upserts') j LOOP
     IF row_id=ANY(seen) THEN RAISE EXCEPTION 'Duplicate across pages'; END IF;
     seen:=array_append(seen,row_id);
   END LOOP;
   total:=total+jsonb_array_length(r->'upserts');
   c:=r->>'cursor';
   IF r->>'has_more'='true' THEN
     IF r->>'status'<>'more' OR r->>'coverage'<>'incomplete' OR r->>'commit_allowed'<>'false' OR r->>'preserve_cache'<>'true'
     THEN RAISE EXCEPTION 'Intermediate page incorrectly authorizes commit'; END IF;
   ELSE
     IF i=1 OR r->>'status'<>'ready' OR r->>'coverage'<>'dataset' OR r->>'commit_allowed'<>'true'
        OR (r->>'count')::integer<>n OR total<>n
     THEN RAISE EXCEPTION 'Terminal page not complete: total %, expected %',total,n; END IF;
     terminal_cursor:=c;
     EXIT;
   END IF;
 END LOOP;
 IF terminal_cursor IS NULL THEN RAISE EXCEPTION 'Missing terminal cursor'; END IF;
 r:=public.rc_mobile_delta_v3('students',terminal_cursor,NULL,NULL);
 IF r->>'status' IS DISTINCT FROM 'ready' OR r->>'requires_verified_baseline' IS DISTINCT FROM 'true'
    OR r->>'snapshot' IS DISTINCT FROM 'false' OR (r->>'count')::integer IS DISTINCT FROM n
 THEN RAISE EXCEPTION 'Verified V3 delta baseline failed'; END IF;
 r:=public.rc_mobile_delta_v2('students',NULL,NULL,NULL);
 IF r->>'fallback_required' IS DISTINCT FROM 'false' OR r->>'has_more' IS DISTINCT FROM 'true'
 THEN RAISE EXCEPTION 'Legacy V2 compatibility failed'; END IF;
 PERFORM set_config('request.jwt.claim.sub',md5('teacher-B')::uuid::text,true);
 r:=public.rc_mobile_delta_v3('students',terminal_cursor,NULL,NULL);
 IF r->>'status' IS DISTINCT FROM 'restart_snapshot' OR r->>'commit_allowed' IS DISTINCT FROM 'false'
 THEN RAISE EXCEPTION 'Cross-scope cursor accepted'; END IF;
 PERFORM set_config('request.jwt.claim.sub',md5('admin-frozen')::uuid::text,true);
 r:=public.rc_mobile_delta_v3('students',NULL,NULL,NULL);
 IF r->>'status' IS DISTINCT FROM 'not_authorized' OR r->>'cached_read_allowed' IS DISTINCT FROM 'false'
    OR r->>'preserve_outbox' IS DISTINCT FROM 'true'
 THEN RAISE EXCEPTION 'Frozen account not denied'; END IF;
END $pages$;
RESET ROLE;
ROLLBACK;

\ir 20261206_v29140_b1_shadow_activation_CANDIDATE.sql
DO $shadow$
BEGIN
 UPDATE public.recitation_entries SET pages_count=pages_count WHERE id=md5('rec-A')::uuid;
 IF NOT EXISTS (SELECT 1 FROM rc_internal.b1_scope_counters) THEN RAISE EXCEPTION 'B1 did not capture update'; END IF;
 IF NOT EXISTS (SELECT 1 FROM rc_internal.b1_shadow_config WHERE singleton AND state='shadow')
 THEN RAISE EXCEPTION 'B1 is not active in shadow mode'; END IF;
END $shadow$;

\ir 20261206_v29140_b2_v3_activation_ROLLBACK.sql
\ir 20261206_v29140_b2_v3_activation_ROLLBACK.sql
DO $rollback$
BEGIN
 IF to_regprocedure('public.rc_mobile_delta_v3(text,text,date,date)') IS NOT NULL
    OR has_function_privilege('authenticated','rc_internal.b2_mobile_delta_v3(text,text,date,date)','EXECUTE')
    OR NOT has_function_privilege('authenticated','public.rc_mobile_delta_v2(text,text,date,date)','EXECUTE')
    OR NOT has_schema_privilege('authenticated','rc_internal','USAGE')
    OR EXISTS (SELECT 1 FROM rc_internal.b1_scope_counters)
    OR NOT EXISTS (SELECT 1 FROM rc_internal.b1_shadow_config WHERE singleton AND state='dormant' AND started_at IS NULL)
 THEN RAISE EXCEPTION 'Rollback did not restore dormant baseline'; END IF;
END $rollback$;
\ir 20261206_v29140_b2_v3_activation_CANDIDATE.sql
\ir 20261206_v29140_b1_shadow_activation_CANDIDATE.sql
\ir 20261206_v29140_b2_v3_activation_ROLLBACK.sql
SELECT 'EXACT B2 ACTIVATION / MULTIPAGE / V2 / FROZEN / SCOPE / B1 SHADOW / ROLLBACK / REACTIVATION PASSED' AS result;
