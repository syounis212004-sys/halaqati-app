-- Halaqati 2.91.39 (29140) | Package A unified A1+A2+A3
-- REVIEW CANDIDATE: isolated test required before production approval.
-- Existing contest_v2 installation/activation, certificate guards and Room untouched.
-- Apply once only; all changes are transactional, with strict drift checks.
BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '30s';
-- A2 preflight: exact live signatures; abort on server drift.
DO $a2_guard$
BEGIN
 IF md5(pg_get_functiondef('public.rc_mobile_delta_batch_v2(jsonb)'::regprocedure)) IS DISTINCT FROM '6aaf845e1c5e957b17dfc0d50f18cef7' THEN RAISE EXCEPTION 'A2 definition drift: public.rc_mobile_delta_batch_v2(jsonb)'; END IF;
 IF md5(pg_get_functiondef('public.rc_mobile_delta_v2(text,text,date,date)'::regprocedure)) IS DISTINCT FROM '60aa96dd0841171ebb0c10f8702f06c3' THEN RAISE EXCEPTION 'A2 definition drift: public.rc_mobile_delta_v2(text,text,date,date)'; END IF;
 IF md5(pg_get_functiondef('rc_internal.mobile_allowed()'::regprocedure)) IS DISTINCT FROM 'df060a42bea1ab434c2e8239ccfd6b3e' THEN RAISE EXCEPTION 'A2 definition drift: rc_internal.mobile_allowed()'; END IF;
 IF md5(pg_get_functiondef('rc_internal.mobile_meta()'::regprocedure)) IS DISTINCT FROM 'bbe7ed5c8543598657020f715a8e5e1d' THEN RAISE EXCEPTION 'A2 definition drift: rc_internal.mobile_meta()'; END IF;
 IF md5(pg_get_functiondef('rc_internal.mobile_open(text)'::regprocedure)) IS DISTINCT FROM '1e7b26f22f16c284835e889e4af55e2f' THEN RAISE EXCEPTION 'A2 definition drift: rc_internal.mobile_open(text)'; END IF;
 IF md5(pg_get_functiondef('rc_internal.mobile_seal(jsonb)'::regprocedure)) IS DISTINCT FROM 'bdfafed90034ecc72eaf967e65e8828a' THEN RAISE EXCEPTION 'A2 definition drift: rc_internal.mobile_seal(jsonb)'; END IF;
 IF md5(pg_get_functiondef('rc_internal.sync_allowed()'::regprocedure)) IS DISTINCT FROM 'abb683edd1c2295a3b6642989b1b9f9f' THEN RAISE EXCEPTION 'A2 definition drift: rc_internal.sync_allowed()'; END IF;
 IF NOT has_function_privilege('authenticated','public.rc_mobile_delta_batch_v2(jsonb)','EXECUTE')
 OR has_function_privilege('anon','public.rc_mobile_delta_batch_v2(jsonb)','EXECUTE') THEN
  RAISE EXCEPTION 'A2 ACL drift';
 END IF;
END $a2_guard$;
DO $guard$
DECLARE t text;
BEGIN
  IF md5(pg_get_functiondef('public."current_role"()'::regprocedure))
       IS DISTINCT FROM 'd7c0a3f0f33c20c3d13910484e08357d'
  THEN RAISE EXCEPTION 'A1-S: current_role definition changed; re-review'; END IF;
  IF NOT has_function_privilege('authenticated','public."current_role"()','EXECUTE') THEN
    RAISE EXCEPTION 'A1-S: missing current_role EXECUTE'; END IF;
  IF (SELECT count(*) FROM rc_internal.mobile_sync_config WHERE singleton) <> 1 THEN
    RAISE EXCEPTION 'A1-S: invalid mobile sync config'; END IF;
  IF (SELECT count(*) FROM pg_policy WHERE polrelid='public.students'::regclass AND polpermissive
      AND polroles=ARRAY[0::oid] AND (
      (polname='students_insert' AND polcmd='a' AND polqual IS NULL
       AND md5(pg_get_expr(polwithcheck,polrelid))='0bd40e0a7a5574f4234f01664ce94a12') OR
      (polname='students_update' AND polcmd='w'
       AND md5(pg_get_expr(polqual,polrelid))='0bd40e0a7a5574f4234f01664ce94a12'
       AND md5(pg_get_expr(polwithcheck,polrelid))='0bd40e0a7a5574f4234f01664ce94a12'))) <> 2 THEN
    RAISE EXCEPTION 'A1-S: student policy drift; re-review'; END IF;
  FOREACH t IN ARRAY ARRAY['smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events'] LOOP
    IF NOT EXISTS(SELECT 1 FROM pg_class WHERE oid=to_regclass('public.'||t) AND relrowsecurity) THEN
      RAISE EXCEPTION 'A1-S: missing RLS on %',t; END IF;
    IF EXISTS(SELECT 1 FROM pg_policy WHERE polrelid=to_regclass('public.'||t) AND polname='a1_operational_plan_read') THEN
      RAISE EXCEPTION 'A1-S: already installed or policy collision on %',t; END IF;
  END LOOP;
END $guard$;
-- Keep current admin freeze exception until the owner decides; self-profile/approval routes untouched.
-- An additional restrictive gate denies plan reads when existing current_role() returns NULL.
CREATE POLICY a1_operational_plan_read ON public.smart_plans AS RESTRICTIVE FOR SELECT TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a1_operational_plan_read ON public.smart_plan_phases AS RESTRICTIVE FOR SELECT TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a1_operational_plan_read ON public.smart_plan_phase_states AS RESTRICTIVE FOR SELECT TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a1_operational_plan_read ON public.smart_plan_events AS RESTRICTIVE FOR SELECT TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL);
ALTER POLICY students_insert ON public.students TO authenticated;
ALTER POLICY students_update ON public.students TO authenticated;
-- Invalidate older mobile cursors after policy changes. Do not read or alter signing secret.
DO $guard$
DECLARE auth_oid oid := 'authenticated'::regrole::oid;
BEGIN
  IF md5(pg_get_functiondef('public.can_view_profile(uuid)'::regprocedure))
       IS DISTINCT FROM 'b43d75b94399be6bc3edc364e3d131cb'
  THEN RAISE EXCEPTION 'A1-P: can_view_profile changed; re-review'; END IF;
  IF (SELECT count(*) FROM rc_internal.mobile_sync_config WHERE singleton) <> 1 THEN
    RAISE EXCEPTION 'A1-P: invalid mobile sync config'; END IF;
  IF (SELECT count(*) FROM pg_policy WHERE polrelid='public.smart_plan_phase_states'::regclass
      AND polpermissive AND polroles=ARRAY[auth_oid] AND (
      (polname='smart_plan_phase_states_manage_access' AND polcmd='*'
       AND md5(pg_get_expr(polqual,polrelid))='831e798c6e3034bf1f983d2772cb0cc7'
       AND md5(pg_get_expr(polwithcheck,polrelid))='831e798c6e3034bf1f983d2772cb0cc7') OR
      (polname='smart_plan_phase_states_select_access' AND polcmd='r'
       AND md5(pg_get_expr(polqual,polrelid))='2da387439243629cb04e9f6777efc2fc'
       AND polwithcheck IS NULL))) <> 2 THEN
    RAISE EXCEPTION 'A1-P: phase state policy drift; re-review'; END IF;
END $guard$;
CREATE OR REPLACE FUNCTION public.can_view_profile(pid uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path TO ''
AS $function$
WITH candidates AS MATERIALIZED (
  SELECT s.id FROM public.students s WHERE s.user_id=pid
  UNION
  SELECT s.id FROM public.students s WHERE s.primary_teacher_id=pid
  UNION
  SELECT s.id FROM public.student_guardians sg JOIN public.students s ON s.id=sg.student_id WHERE sg.guardian_id=pid
  UNION
  SELECT s.id FROM public.halaqa_teachers ht JOIN public.students s ON s.halaqa_id=ht.halaqa_id WHERE ht.teacher_id=pid
  UNION
  SELECT s.id FROM public.halaqa_supervisors hs JOIN public.students s ON s.halaqa_id=hs.halaqa_id
   WHERE hs.supervisor_id=pid AND coalesce((SELECT public."current_role"())::text,'')<>'supervisor'
  UNION
  SELECT s.id FROM public.halaqas h JOIN public.students s ON s.halaqa_id=h.id
   WHERE h.supervisor_id=pid AND coalesce((SELECT public."current_role"())::text,'')<>'supervisor'
)
SELECT pid=auth.uid() OR public.is_admin()
       OR EXISTS (SELECT 1 FROM candidates c WHERE public.can_access_student(c.id))
$function$;
-- SELECT policies are permissive and OR-combined. The unchanged ALL policy already grants A.
-- A OR (A OR B) -> A OR B; keep B in SELECT, A in ALL, and every restrictive/write policy.
ALTER POLICY smart_plan_phase_states_select_access ON public.smart_plan_phase_states
USING (EXISTS (SELECT 1 FROM public.student_guardians sg
               WHERE sg.student_id=smart_plan_phase_states.student_id
                 AND sg.guardian_id=(SELECT auth.uid())));
-- Batch only: exactly the three existing summary datasets, with server-derived meta once.
-- No change to single RPC, cursor format, ceilings, RLS, table grants or competition code.
CREATE OR REPLACE FUNCTION public.rc_mobile_delta_batch_v2(p_requests jsonb)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY INVOKER
SET search_path TO ''
AS $function$
DECLARE
 item record; result jsonb:='{}'; meta jsonb; scope text; dep text;
 fallback constant jsonb:='{"fallback_required":true}'::jsonb;
BEGIN
 IF auth.uid() IS NULL THEN RAISE EXCEPTION 'sync authorization required' USING ERRCODE='42501'; END IF;
 IF p_requests IS NULL OR jsonb_typeof(p_requests)<>'object' OR octet_length(p_requests::text)>16000 THEN
  RAISE EXCEPTION 'invalid batch' USING ERRCODE='22023';
 END IF;
 FOR item IN SELECT key,value FROM jsonb_each(p_requests) LOOP
  IF item.key NOT IN ('halaqas_summary','categories_summary','memberships') OR jsonb_typeof(item.value)<>'object' THEN
   RAISE EXCEPTION 'invalid batch dataset' USING ERRCODE='22023';
  END IF;
 END LOOP;
 IF p_requests='{}'::jsonb THEN RETURN jsonb_build_object('datasets',result); END IF;
 meta:=rc_internal.mobile_meta();
 scope:=meta->>'scope_hash'; dep:=meta->>'recitation_deps';
 <<dataset_loop>>
 FOR item IN SELECT key,value FROM jsonb_each(p_requests) LOOP
  DECLARE
   p_dataset text:=item.key; p_cursor text:=item.value->>'cursor';
   projection text; ceiling int; state jsonb; ver text; phase text;
   target_snapshot pg_snapshot; last_id uuid; total int:=0;
   page jsonb; more boolean; n int; next_id uuid; new_cursor text; issued bigint;
  BEGIN
   IF coalesce((meta->>'fallback_required')::boolean,true) THEN
    result:=result||jsonb_build_object(p_dataset,fallback); CONTINUE dataset_loop;
   END IF;
   CASE p_dataset
    WHEN 'halaqas_summary' THEN
     ceiling:=200;
     projection:='select id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on from public.halaqas order by name,id limit 200';
    WHEN 'categories_summary' THEN
     ceiling:=500;
     projection:='select id,halaqa_id,name,active from public.student_categories order by name,id limit 500';
    WHEN 'memberships' THEN
     ceiling:=2000;
     projection:='select * from public.student_halaqa_memberships order by created_at,id limit 2000';
   END CASE;
   ver:=meta->'versions'->>p_dataset;
   issued:=extract(epoch from now())::bigint;
   target_snapshot:=pg_current_snapshot();
   IF length(target_snapshot::text)>850 THEN
    result:=result||jsonb_build_object(p_dataset,fallback); CONTINUE dataset_loop;
   END IF;
   IF p_cursor IS NULL THEN phase:='snapshot';
   ELSE
    state:=rc_internal.mobile_open(p_cursor);
    IF state IS NULL OR state->>'dataset' IS DISTINCT FROM p_dataset OR state->>'scope' IS DISTINCT FROM scope
     OR state->>'from' IS NOT NULL OR state->>'to' IS NOT NULL
     OR NOT (state ? 'issued') OR (state->>'issued')::bigint < issued-2592000 THEN
     result:=result||jsonb_build_object(p_dataset,fallback); CONTINUE dataset_loop;
    END IF;
    phase:=state->>'phase'; total:=(state->>'count')::int;
    IF total IS NULL OR total<0 OR total>ceiling THEN
     result:=result||jsonb_build_object(p_dataset,fallback); CONTINUE dataset_loop;
    END IF;
    IF phase='ready' THEN
     IF state->>'version'=ver THEN
      result:=result||jsonb_build_object(p_dataset,jsonb_build_object('fallback_required',false,'snapshot',false,'cursor',p_cursor,'has_more',false,'count',total,'upserts','[]'::jsonb,'deletes','[]'::jsonb));
     ELSE result:=result||jsonb_build_object(p_dataset,fallback);
     END IF;
     CONTINUE dataset_loop;
    ELSIF phase='snapshot' THEN
     IF state->>'version' IS DISTINCT FROM ver OR state->>'deps' IS DISTINCT FROM dep THEN
      result:=result||jsonb_build_object(p_dataset,fallback); CONTINUE dataset_loop;
     END IF;
     target_snapshot:=(state->>'snapshot')::pg_snapshot;
     last_id:=(state->>'last')::uuid;
    ELSE
     -- Summary datasets never issue a delta-phase cursor. Reject unexpected phase.
     result:=result||jsonb_build_object(p_dataset,fallback); CONTINUE dataset_loop;
    END IF;
   END IF;
   EXECUTE format($snapshot$
    with candidates as materialized (
     select q.id,to_jsonb(q) payload from (%s) q
     where ($3 is null or q.id>$3) order by q.id limit 501
    ), part as (select * from candidates order by id limit 500)
    select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
     'inserted',count(*),'last',(array_agg(id order by id desc))[1],
     'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
   $snapshot$,projection) INTO page USING NULL::date,NULL::date,last_id;
   more:=(page->>'more')::boolean; n:=(page->>'n')::int;
   next_id:=(page->>'last')::uuid; total:=total+(page->>'inserted')::int;
   IF total>ceiling THEN RAISE EXCEPTION 'sync dataset exceeds verified window' USING ERRCODE='54000'; END IF;
   IF more AND (n<>500 OR next_id IS NULL) THEN RAISE EXCEPTION 'invalid sync page' USING ERRCODE='22000'; END IF;
   new_cursor:=rc_internal.mobile_seal(jsonb_build_object('owner',auth.uid(),'dataset',p_dataset,
    'scope',scope,'from',NULL::date,'to',NULL::date,'version',ver,'deps',dep,
    'phase',case when more then phase else 'ready' end,'snapshot',target_snapshot::text,
    'old_snapshot',NULL::text,'last',case when more then next_id else null end,'count',total,'issued',issued));
   IF new_cursor IS NULL THEN result:=result||jsonb_build_object(p_dataset,fallback); CONTINUE dataset_loop; END IF;
   result:=result||jsonb_build_object(p_dataset,jsonb_build_object('fallback_required',false,'snapshot',true,'cursor',new_cursor,
    'has_more',more,'count',case when more then null else total end,'upserts',page->'rows','deletes','[]'::jsonb));
  END;
 END LOOP dataset_loop;
 RETURN jsonb_build_object('datasets',result);
END $function$;

-- A3: small hot tables, no index changes. Baseline reloptions must still be default.
DO $a3_guard$
BEGIN
 IF EXISTS (SELECT 1 FROM pg_class WHERE oid IN ('public.profiles'::regclass,'public.halaqas'::regclass) AND reloptions IS NOT NULL)
 THEN RAISE EXCEPTION 'A3 custom maintenance settings already exist; re-review'; END IF;
END $a3_guard$;
ALTER TABLE public.profiles SET (autovacuum_vacuum_threshold=10, autovacuum_analyze_threshold=10);
ALTER TABLE public.halaqas SET (autovacuum_vacuum_threshold=10, autovacuum_analyze_threshold=10);
-- Invalidate old mobile cursors once, after every RLS change; preserve signing material.
UPDATE rc_internal.mobile_sync_config SET epoch=gen_random_uuid() WHERE singleton;
DO $post$
BEGIN
 IF (SELECT count(*) FROM pg_policy WHERE polname='a1_operational_plan_read' AND NOT polpermissive AND polcmd='r'
     AND polroles=ARRAY['authenticated'::regrole::oid]
     AND polrelid IN ('public.smart_plans'::regclass,'public.smart_plan_phases'::regclass,'public.smart_plan_phase_states'::regclass,'public.smart_plan_events'::regclass))<>4
 THEN RAISE EXCEPTION 'A postcheck: RLS guards missing'; END IF;
 IF (SELECT count(*) FROM pg_policy WHERE polrelid='public.students'::regclass AND polname IN ('students_insert','students_update') AND polroles=ARRAY['authenticated'::regrole::oid])<>2
 THEN RAISE EXCEPTION 'A postcheck: students roles'; END IF;
 IF (SELECT prosecdef FROM pg_proc WHERE oid='public.rc_mobile_delta_batch_v2(jsonb)'::regprocedure)
 OR has_function_privilege('anon','public.rc_mobile_delta_batch_v2(jsonb)','EXECUTE')
 OR NOT has_function_privilege('authenticated','public.rc_mobile_delta_batch_v2(jsonb)','EXECUTE')
 THEN RAISE EXCEPTION 'A postcheck: batch privilege changed'; END IF;
 IF md5(pg_get_functiondef('public.rc_mobile_delta_v2(text,text,date,date)'::regprocedure)) IS DISTINCT FROM '60aa96dd0841171ebb0c10f8702f06c3'
 THEN RAISE EXCEPTION 'A postcheck: single delta changed'; END IF;
END $post$;
COMMIT;
