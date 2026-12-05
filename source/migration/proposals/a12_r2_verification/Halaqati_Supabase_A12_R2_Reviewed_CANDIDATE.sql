-- HALAQATI | Unified Supabase A security + performance candidate
-- 2026-12-05, PostgreSQL 17.6; production definitions inspected read-only.
-- STATUS: staging candidate, NOT approved for unattended production use.
-- One file: security and reversible performance changes in an atomic transaction.
-- No competition/push changes; no application data deletion; no new sync protocol.
-- CONFIRMED POLICY (2026-12-05): only the platform owner (admin + owner flag)
-- is exempt from freeze. Enforce this at storage: prevent freezing that account,
-- instead of weakening existing per-RPC frozen checks across modules.
-- Ordinary admins and all other roles remain subject to freeze.
-- Existing inactive/unapproved owner restrictions remain; recovery via trusted
-- operator after identity verification, never expose service_role to a client.
-- A12 revision 2: direct dispatcher validates distinct lightweight batch before meta.
-- Before production: run entire file in isolated schema-matched staging, test
-- identities including frozen/revoked, Android/Web, concurrent pages, and rollback.
-- Package B scoped versioning and completeness/Outbox remain blocked by client
-- and concurrency gates. Do NOT substitute MAX(seq) for count+max or modify MVCC.
-- Existing 30-day pruning, reset signatures, cursor format and fallback preserved.
-- No speculative indexes or vacuum/timeout configuration changes.
-- Rollback for performance ONLY is included as commented SQL at the end.
-- Re-run policy: intentionally fail closed on schema drift or after first install.
-- READ-ONLY VERIFICATION RECORD (2026-12-05; no production DDL executed):
-- Prior review: 200 active profile comparisons / 5 roles, 0 mismatches.
-- Current revision: owner eligibility CHECK predicate 8/8 synthetic combinations.
-- Dispatcher shape predicate: 12/12 synthetic JSON cases, 0 mismatches.
-- A nonexistent synthetic profile returned the expected mobile_meta fallback.
-- Production catalog: 6/7 leading-column lookup indexes valid, ready, nonpartial:
-- students(user_id), students(primary_teacher_id), students(halaqa_id),
-- student_guardians(guardian_id), halaqa_teachers(teacher_id),
-- halaqa_supervisors(supervisor_id). Missing: halaqas(supervisor_id).
-- Halaqas had 2 rows at inspection; no speculative index added.
-- Single teacher-context READ ONLY EXPLAIN (ANALYZE, BUFFERS) sample:
-- original function predicate: 1601.721 ms, shared hit blocks 24249, read blocks 0.
-- equivalent candidate predicate INLINED in query: 47.845 ms, hit 1285, read 0.
-- This is preliminary: not a deployed-function benchmark or load test.
-- Staging branch request was rejected by provider (requires Pro plan).
-- Installed-function tests below execute only when migration runs, not yet run.
BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';
DO $preflight$
DECLARE t text; n integer;
BEGIN
 IF current_setting('server_version_num')::int / 10000 <> 17 THEN RAISE EXCEPTION 'Expected PostgreSQL 17'; END IF;
 IF current_user NOT IN ('postgres','supabase_admin') THEN RAISE EXCEPTION 'Run as trusted database migration owner'; END IF;
 IF (SELECT count(*) FROM rc_internal.mobile_sync_config WHERE singleton) <> 1 THEN RAISE EXCEPTION 'Sync config missing'; END IF;
 IF NOT EXISTS (SELECT 1 FROM public.profiles WHERE role='admin' AND is_platform_owner AND active IS TRUE AND approval_status='approved' AND frozen IS NOT TRUE) THEN RAISE EXCEPTION 'No active unfrozen platform owner; stop'; END IF;
 IF EXISTS (SELECT 1 FROM public.profiles WHERE is_platform_owner IS TRUE AND role='admin' AND frozen IS TRUE) THEN RAISE EXCEPTION 'Frozen platform owner exists; reconcile explicitly before migration'; END IF;
 IF EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.profiles'::regclass AND conname='a12_platform_owner_not_frozen') THEN RAISE EXCEPTION 'Owner constraint already installed'; END IF;
 IF has_table_privilege('anon','public.students','INSERT,UPDATE') THEN RAISE EXCEPTION 'Unexpected anon student write grant'; END IF;
 IF to_regprocedure('rc_internal.a12_mobile_dispatch_v2(jsonb)') IS NOT NULL THEN RAISE EXCEPTION 'Dispatcher already installed'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('public."current_role"()'))) IS DISTINCT FROM 'd7c0a3f0f33c20c3d13910484e08357d' THEN RAISE EXCEPTION 'Definition drift: current_role'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('public.is_platform_owner()'))) IS DISTINCT FROM '76361b266ace1473f8d32ed82e9bb401' THEN RAISE EXCEPTION 'Definition drift: is_platform_owner'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('public.can_view_profile(uuid)'))) IS DISTINCT FROM 'b43d75b94399be6bc3edc364e3d131cb' THEN RAISE EXCEPTION 'Definition drift: can_view_profile'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('rc_internal.sync_allowed()'))) IS DISTINCT FROM 'abb683edd1c2295a3b6642989b1b9f9f' THEN RAISE EXCEPTION 'Definition drift: sync_allowed'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('rc_internal.mobile_meta()'))) IS DISTINCT FROM 'bbe7ed5c8543598657020f715a8e5e1d' THEN RAISE EXCEPTION 'Definition drift: mobile_meta'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('rc_internal.mobile_allowed()'))) IS DISTINCT FROM 'df060a42bea1ab434c2e8239ccfd6b3e' THEN RAISE EXCEPTION 'Definition drift: mobile_allowed'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('rc_internal.log_change()'))) IS DISTINCT FROM 'af334e9ebc01dfde55dca58ca5ea7c96' THEN RAISE EXCEPTION 'Definition drift: log_change'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('rc_internal.prune_change_log(interval)'))) IS DISTINCT FROM '54e377984ca8a846b393d2a463469123' THEN RAISE EXCEPTION 'Definition drift: prune_change_log'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('public.rc_mobile_delta_v2(text,text,date,date)'))) IS DISTINCT FROM '60aa96dd0841171ebb0c10f8702f06c3' THEN RAISE EXCEPTION 'Definition drift: rc_mobile_delta_v2'; END IF;
 IF md5(pg_get_functiondef(to_regprocedure('public.rc_mobile_delta_batch_v2(jsonb)'))) IS DISTINCT FROM '6aaf845e1c5e957b17dfc0d50f18cef7' THEN RAISE EXCEPTION 'Definition drift: rc_mobile_delta_batch_v2'; END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_policy WHERE polrelid='public.smart_plan_phase_states'::regclass AND polname='smart_plan_phase_states_manage_access' AND polcmd='*' AND polpermissive AND polroles=ARRAY['authenticated'::regrole::oid] AND md5(coalesce(pg_get_expr(polqual,polrelid),''))='831e798c6e3034bf1f983d2772cb0cc7' AND md5(coalesce(pg_get_expr(polwithcheck,polrelid),''))='831e798c6e3034bf1f983d2772cb0cc7') THEN RAISE EXCEPTION 'Policy drift: smart_plan_phase_states_manage_access'; END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_policy WHERE polrelid='public.smart_plan_phase_states'::regclass AND polname='smart_plan_phase_states_select_access' AND polcmd='r' AND polpermissive AND polroles=ARRAY['authenticated'::regrole::oid] AND md5(coalesce(pg_get_expr(polqual,polrelid),''))='2da387439243629cb04e9f6777efc2fc' AND md5(coalesce(pg_get_expr(polwithcheck,polrelid),''))='d41d8cd98f00b204e9800998ecf8427e') THEN RAISE EXCEPTION 'Policy drift: smart_plan_phase_states_select_access'; END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_policy WHERE polrelid='public.students'::regclass AND polname='students_insert' AND polcmd='a' AND polpermissive AND polroles=ARRAY[0::oid] AND md5(coalesce(pg_get_expr(polqual,polrelid),''))='d41d8cd98f00b204e9800998ecf8427e' AND md5(coalesce(pg_get_expr(polwithcheck,polrelid),''))='0bd40e0a7a5574f4234f01664ce94a12') THEN RAISE EXCEPTION 'Policy drift: students_insert'; END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_policy WHERE polrelid='public.students'::regclass AND polname='students_update' AND polcmd='w' AND polpermissive AND polroles=ARRAY[0::oid] AND md5(coalesce(pg_get_expr(polqual,polrelid),''))='0bd40e0a7a5574f4234f01664ce94a12' AND md5(coalesce(pg_get_expr(polwithcheck,polrelid),''))='0bd40e0a7a5574f4234f01664ce94a12') THEN RAISE EXCEPTION 'Policy drift: students_update'; END IF;
 FOREACH t IN ARRAY ARRAY['students','student_guardians','smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events','smart_plan_month_archives','sessions','attendance_records','recitation_entries','student_halaqa_memberships'] LOOP
  IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid=to_regclass('public.'||t) AND relrowsecurity) THEN RAISE EXCEPTION 'Missing RLS on %',t; END IF;
  IF EXISTS (SELECT 1 FROM pg_policy WHERE polrelid=to_regclass('public.'||t) AND polname='a12_operational_actor') THEN RAISE EXCEPTION 'Policy collision on %',t; END IF;
 END LOOP;
END $preflight$;

-- A-S: security. Do not roll back these changes with performance rollback.
-- Reject attempted freezing of the platform owner, not other admins.
-- CHECK is intentionally VALIDATED; preflight guarantees no known violation.
ALTER TABLE public.profiles ADD CONSTRAINT a12_platform_owner_not_frozen
CHECK (NOT (is_platform_owner IS TRUE AND role='admin' AND frozen IS TRUE));
CREATE OR REPLACE FUNCTION public."current_role"()
 RETURNS public.app_role
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  select role from public.profiles
  where id=auth.uid() and active=true and approval_status='approved'
    and coalesce(frozen,false)=false
$function$;
CREATE OR REPLACE FUNCTION public.is_platform_owner()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$ select coalesce((select is_platform_owner and role = 'admin' from public.profiles where id = auth.uid() and active is true and approval_status='approved' and frozen is not true), false) $function$;
CREATE OR REPLACE FUNCTION rc_internal.sync_allowed()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  select exists (select 1 from public.profiles p
    where p.id = auth.uid() and p.active is true and p.approval_status = 'approved' and coalesce(p.frozen, false) = false) $function$;
CREATE POLICY a12_operational_actor ON public.students AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.student_guardians AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.smart_plans AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.smart_plan_phases AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.smart_plan_phase_states AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.smart_plan_events AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.smart_plan_month_archives AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.sessions AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.attendance_records AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.recitation_entries AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
CREATE POLICY a12_operational_actor ON public.student_halaqa_memberships AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public."current_role"()) IS NOT NULL) WITH CHECK ((SELECT public."current_role"()) IS NOT NULL);
ALTER POLICY students_insert ON public.students TO authenticated;
ALTER POLICY students_update ON public.students TO authenticated;
-- A-P: performance. Restore ONLY these algorithms if regression is measured.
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
SELECT coalesce(pid=auth.uid(),false) OR ((SELECT public."current_role"()) IS NOT NULL AND
       (public.is_admin() OR EXISTS (SELECT 1 FROM candidates c WHERE public.can_access_student(c.id))))
$function$;
-- SELECT policies are permissive and OR-combined. The unchanged ALL policy already grants A.
-- A OR (A OR B) -> A OR B; keep B in SELECT, A in ALL, and every restrictive/write policy.
ALTER POLICY smart_plan_phase_states_select_access ON public.smart_plan_phase_states
USING (EXISTS (SELECT 1 FROM public.student_guardians sg
               WHERE sg.student_id=smart_plan_phase_states.student_id
                 AND sg.guardian_id=(SELECT auth.uid())));
CREATE FUNCTION rc_internal.a12_mobile_dispatch_v2(p_requests jsonb)
RETURNS jsonb LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path TO ''
AS $function$
declare projection text; ceiling int; meta jsonb; state jsonb; ver text; dep text; scope text;
 phase text; old_snapshot pg_snapshot; target_snapshot pg_snapshot; last_id uuid; total int:=0;
 page jsonb; more boolean; n int; inserted int; next_id uuid; new_cursor text; issued bigint;
 fallback constant jsonb:='{"fallback_required":true}'::jsonb;
 item jsonb; result jsonb:='{}'::jsonb;
 p_dataset text; p_cursor text; p_from date; p_to date;
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 if p_requests is null or jsonb_typeof(p_requests)<>'array' or octet_length(p_requests::text)>20000 then
  raise exception 'invalid request' using errcode='22023';
 end if;
 if jsonb_array_length(p_requests)>3 then raise exception 'invalid batch size' using errcode='22023'; end if;
 if jsonb_array_length(p_requests)=0 then return result; end if;
 -- Validate direct calls as strictly as the public wrappers. Only a single
 -- request may address a heavy dataset. Never accept client-provided metadata.
 if exists (
   select 1 from jsonb_array_elements(p_requests) as req(value)
   where jsonb_typeof(value) is distinct from 'object'
      or jsonb_typeof(value->'dataset') is distinct from 'string'
      or value->>'dataset'=''
 ) then raise exception 'invalid request item' using errcode='22023'; end if;
 if exists (
   select 1 from jsonb_array_elements(p_requests) as req(value)
   where value - ARRAY['dataset','cursor','from','to']::text[] <> '{}'::jsonb
 ) then raise exception 'unexpected request fields' using errcode='22023'; end if;
 if jsonb_array_length(p_requests)>1 and (
   exists (
     select 1 from jsonb_array_elements(p_requests) as req(value)
     where value->>'dataset' not in ('halaqas_summary','categories_summary','memberships')
        or value->>'from' is not null or value->>'to' is not null
   ) or (select count(distinct value->>'dataset')
         from jsonb_array_elements(p_requests) as req(value)) <> jsonb_array_length(p_requests)
 ) then raise exception 'batch datasets must be distinct lightweight datasets' using errcode='22023'; end if;
 meta:=rc_internal.mobile_meta();
 <<dataset_loop>>
 for item in select value from jsonb_array_elements(p_requests) loop
  if jsonb_typeof(item)<>'object' then raise exception 'invalid request' using errcode='22023'; end if;
  p_dataset:=item->>'dataset'; p_cursor:=item->>'cursor';
  p_from:=(item->>'from')::date; p_to:=(item->>'to')::date;
  if p_dataset is null then raise exception 'unsupported sync dataset' using errcode='22023'; end if;
  total:=0; last_id:=null; old_snapshot:=null; target_snapshot:=null; state:=null;
 if coalesce((meta->>'fallback_required')::boolean,true) then result:=result||jsonb_build_object(p_dataset,fallback); continue dataset_loop; end if;
 if p_dataset<>'plan_recitations' and (p_from is not null or p_to is not null) then raise exception 'unexpected evidence window' using errcode='22023'; end if;
 case p_dataset
 when 'students' then
  ceiling:=20000;
  projection:='select id,full_name,user_id,halaqa_id,primary_teacher_id,date_of_birth,phone,guardian_phone,enrollment_date,status,notes,target_pages_weekly,target_review_pages_weekly,created_at,updated_at,guardian_email,gender,national_id,program_name,school_grade,address,category_id,track_code,withdrawn_at,withdrawn_by,donor_contact_allowed,association_id from public.students';
 when 'halaqas_summary' then
  ceiling:=200;
  projection:='select id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on from public.halaqas order by name,id limit 200';
 when 'categories_summary' then
  ceiling:=500;
  projection:='select id,halaqa_id,name,active from public.student_categories order by name,id limit 500';
 when 'memberships' then
  ceiling:=2000;
  projection:='select * from public.student_halaqa_memberships order by created_at,id limit 2000';
 when 'sessions' then
  ceiling:=300;
  projection:='select * from public.sessions where status<>''cancelled'' order by session_date desc,id limit 300';
 when 'plans' then
  ceiling:=50000;
  projection:='select * from public.smart_plans';
 when 'phases' then
  ceiling:=50000;
  projection:='select * from public.smart_plan_phases';
 when 'states' then
  ceiling:=5000;
  projection:='select * from public.smart_plan_phase_states';
 when 'events' then
  ceiling:=60000;
  projection:='select id,client_event_id,plan_id,phase_id,student_id,event_type,payload,event_date,created_at from public.smart_plan_events';
 when 'plan_recitations' then
  ceiling:=60000;
  if p_from is null or p_to is null or p_from>p_to then raise exception 'invalid evidence range' using errcode='22023'; end if;
  projection:='select r.id,r.session_id,r.student_id,r.phase_id,r.plan_id,r.activity_type,r.input_method,r.start_surah,r.start_ayah,r.end_surah,r.end_ayah,r.start_page,r.end_page,r.pages_count,r.evaluation,r.mistakes,r.prompts,r.selection_data,r.created_at,jsonb_build_object(''session_date'',s.session_date,''status'',s.status) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id where s.session_date between $1 and $2';
 when 'dashboard_recitations' then
  ceiling:=1200;
  projection:='select r.id,r.session_id,r.student_id,r.activity_type,r.pages_count,r.mistakes,r.prompts,r.evaluation,r.safety_percentage,r.created_at,jsonb_build_object(''session_date'',s.session_date) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id order by r.created_at desc,r.id limit 1200';
 else raise exception 'unsupported sync dataset' using errcode='22023';
 end case;

 scope:=meta->>'scope_hash'; ver:=meta->'versions'->>p_dataset; dep:=meta->>'recitation_deps';
 issued:=extract(epoch from now())::bigint;
 target_snapshot:=pg_current_snapshot();
 if length(target_snapshot::text)>850 then result:=result||jsonb_build_object(p_dataset,fallback); continue dataset_loop; end if;
 if p_cursor is null then
  phase:='snapshot';
 else
  state:=rc_internal.mobile_open(p_cursor);
  if state is null or state->>'dataset' is distinct from p_dataset or state->>'scope' is distinct from scope
   or state->>'from' is distinct from p_from::text or state->>'to' is distinct from p_to::text
   or not (state ? 'issued') or (state->>'issued')::bigint < issued-2592000 then result:=result||jsonb_build_object(p_dataset,fallback); continue dataset_loop; end if;
  phase:=state->>'phase'; total:=(state->>'count')::int;
  if total is null or total<0 or total>ceiling then result:=result||jsonb_build_object(p_dataset,fallback); continue dataset_loop; end if;
  if phase='ready' then
   if state->>'version'=ver then
    result:=result||jsonb_build_object(p_dataset,jsonb_build_object('fallback_required',false,'snapshot',false,'cursor',p_cursor,'has_more',false,'count',total,'upserts','[]'::jsonb,'deletes','[]'::jsonb)); continue dataset_loop;
   end if;
   if p_dataset<>'plan_recitations' or state->>'deps' is distinct from dep then result:=result||jsonb_build_object(p_dataset,fallback); continue dataset_loop; end if;
   phase:='delta'; old_snapshot:=(state->>'snapshot')::pg_snapshot;
  elsif phase in ('snapshot','delta') then
   -- A page never mixes two data versions; the client discards partial windows on fallback.
   if state->>'version' is distinct from ver or state->>'deps' is distinct from dep then result:=result||jsonb_build_object(p_dataset,fallback); continue dataset_loop; end if;
   target_snapshot:=(state->>'snapshot')::pg_snapshot;
   last_id:=(state->>'last')::uuid;
   if phase='delta' then old_snapshot:=(state->>'old_snapshot')::pg_snapshot; end if;
  else result:=result||jsonb_build_object(p_dataset,fallback); continue dataset_loop;
  end if;
 end if;
 if phase='delta' then
  if old_snapshot is null or length(old_snapshot::text)>850 then result:=result||jsonb_build_object(p_dataset,fallback); continue dataset_loop; end if;
  execute format($delta$
   with changed as materialized (
    select row_id::uuid id,bool_or(mobile_op='I') inserted
    from rc_internal.change_log
    where tbl='recitation_entries' and mobile_op in ('I','U')
      and mobile_xid>=pg_snapshot_xmin($4) and not pg_visible_in_snapshot(mobile_xid,$4)
      and pg_visible_in_snapshot(mobile_xid,$5)
    group by row_id
   ), candidates as materialized (
    select q.id,to_jsonb(q) payload,c.inserted
    from changed c join (%s) q on q.id=c.id
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*) filter(where inserted),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $delta$,projection) into page using p_from,p_to,last_id,old_snapshot,target_snapshot;
 else
  execute format($snapshot$
   with candidates as materialized (
    select q.id,to_jsonb(q) payload from (%s) q
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $snapshot$,projection) into page using p_from,p_to,last_id;
 end if;
 more:=(page->>'more')::boolean; n:=(page->>'n')::int; inserted:=(page->>'inserted')::int;
 next_id:=(page->>'last')::uuid; total:=total+inserted;
 if total>ceiling then raise exception 'sync dataset exceeds verified window' using errcode='54000'; end if;
 if more and (n<>500 or next_id is null) then raise exception 'invalid sync page' using errcode='22000'; end if;
 new_cursor:=rc_internal.mobile_seal(jsonb_build_object('owner',auth.uid(),'dataset',p_dataset,
  'scope',scope,'from',p_from,'to',p_to,'version',ver,'deps',dep,
  'phase',case when more then phase else 'ready' end,'snapshot',target_snapshot::text,
  'old_snapshot',case when more and phase='delta' then old_snapshot::text else null end,
  'last',case when more then next_id else null end,'count',total,'issued',issued));
 if new_cursor is null then result:=result||jsonb_build_object(p_dataset,fallback); continue dataset_loop; end if;
 result:=result||jsonb_build_object(p_dataset,jsonb_build_object('fallback_required',false,'snapshot',phase='snapshot','cursor',new_cursor,
  'has_more',more,'count',case when more then null else total end,'upserts',page->'rows','deletes','[]'::jsonb)); continue dataset_loop;
 end loop dataset_loop;
 return result;
end $function$;
REVOKE ALL ON FUNCTION rc_internal.a12_mobile_dispatch_v2(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION rc_internal.a12_mobile_dispatch_v2(jsonb) TO authenticated, service_role;
CREATE OR REPLACE FUNCTION public.rc_mobile_delta_v2(p_dataset text, p_cursor text DEFAULT NULL::text, p_from date DEFAULT NULL::date, p_to date DEFAULT NULL::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SET search_path TO ''
AS $function$
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 -- Preserve oversized legacy cursor fallback without sending a large internal request.
 if p_cursor is not null and length(p_cursor)>4096 then return '{"fallback_required":true}'::jsonb; end if;
 return rc_internal.a12_mobile_dispatch_v2(jsonb_build_array(jsonb_build_object(
 'dataset',p_dataset,'cursor',p_cursor,'from',p_from,'to',p_to)))->p_dataset;
end $function$;
CREATE OR REPLACE FUNCTION public.rc_mobile_delta_batch_v2(p_requests jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SET search_path TO ''
AS $function$
declare item record; requests jsonb:='[]'::jsonb;
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 if p_requests is null or jsonb_typeof(p_requests)<>'object' or octet_length(p_requests::text)>16000 then raise exception 'invalid batch' using errcode='22023'; end if;
 for item in select key,value from jsonb_each(p_requests) loop
  if item.key not in ('halaqas_summary','categories_summary','memberships') or jsonb_typeof(item.value)<>'object' then raise exception 'invalid batch dataset' using errcode='22023'; end if;
  requests:=requests||jsonb_build_array(jsonb_build_object('dataset',item.key,'cursor',item.value->>'cursor'));
 end loop;
 return jsonb_build_object('datasets',rc_internal.a12_mobile_dispatch_v2(requests));
end $function$;
-- Invalidate pre-migration cursors; secret and prune generation untouched.
UPDATE rc_internal.mobile_sync_config SET epoch=gen_random_uuid() WHERE singleton;
DO $postflight$
DECLARE t text;
BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.profiles'::regclass AND conname='a12_platform_owner_not_frozen' AND contype='c' AND convalidated) THEN RAISE EXCEPTION 'Missing validated platform owner freeze guard'; END IF;
 IF has_function_privilege('anon','rc_internal.a12_mobile_dispatch_v2(jsonb)','EXECUTE') THEN RAISE EXCEPTION 'Unexpected anon dispatcher access'; END IF;
 IF NOT has_function_privilege('authenticated','rc_internal.a12_mobile_dispatch_v2(jsonb)','EXECUTE') THEN RAISE EXCEPTION 'Missing authenticated dispatcher access'; END IF;
 IF (SELECT prosecdef FROM pg_proc WHERE oid='rc_internal.a12_mobile_dispatch_v2(jsonb)'::regprocedure) THEN RAISE EXCEPTION 'Dispatcher must be invoker'; END IF;
 IF md5(pg_get_functiondef('rc_internal.mobile_meta()'::regprocedure)) IS DISTINCT FROM 'bbe7ed5c8543598657020f715a8e5e1d' THEN RAISE EXCEPTION 'Unexpected mobile_meta change'; END IF;
 IF md5(pg_get_functiondef('rc_internal.log_change()'::regprocedure)) IS DISTINCT FROM 'af334e9ebc01dfde55dca58ca5ea7c96' THEN RAISE EXCEPTION 'Unexpected log_change change'; END IF;
 FOREACH t IN ARRAY ARRAY['students','student_guardians','smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events','smart_plan_month_archives','sessions','attendance_records','recitation_entries','student_halaqa_memberships'] LOOP
  IF NOT EXISTS (SELECT 1 FROM pg_policy WHERE polrelid=to_regclass('public.'||t) AND polname='a12_operational_actor' AND NOT polpermissive AND polcmd='*') THEN RAISE EXCEPTION 'Missing actor guard on %',t; END IF;
 END LOOP;
END $postflight$;

-- Runtime regression assertions: invalid batches must fail BEFORE reading meta.
-- Use a non-existent synthetic identity and restore the session claim.
-- No writes, no student data and no actual authentication tokens.
DO $dispatcher_tests$
DECLARE
 old_claim text:=current_setting('request.jwt.claim.sub', true);
 sample jsonb;
 expected jsonb;
 got jsonb;
BEGIN
 IF EXISTS (SELECT 1 FROM public.profiles WHERE id='00000000-0000-0000-0000-000000000000'::uuid) THEN
   RAISE EXCEPTION 'Synthetic test identity unexpectedly exists';
 END IF;
 PERFORM set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000000',true);
 FOREACH sample IN ARRAY ARRAY[
   '[{"dataset":"plans"},{"dataset":"phases"},{"dataset":"events"}]'::jsonb,
   '[{"dataset":"plans"},{"dataset":"memberships"}]'::jsonb,
   '[{"dataset":"memberships"},{"dataset":"memberships"}]'::jsonb,
   '[{"dataset":"halaqas_summary","from":"2026-12-01"},{"dataset":"memberships"}]'::jsonb
 ] LOOP
   BEGIN
     PERFORM rc_internal.a12_mobile_dispatch_v2(sample);
     RAISE EXCEPTION 'Dispatcher unexpectedly allowed invalid batch';
   EXCEPTION WHEN SQLSTATE '22023' THEN
     IF SQLERRM <> 'batch datasets must be distinct lightweight datasets' THEN RAISE; END IF;
   END;
 END LOOP;
 BEGIN
   PERFORM rc_internal.a12_mobile_dispatch_v2('[{"dataset":"plans","meta":{}}]'::jsonb);
   RAISE EXCEPTION 'Dispatcher accepted untrusted meta field';
 EXCEPTION WHEN SQLSTATE '22023' THEN
   IF SQLERRM <> 'unexpected request fields' THEN RAISE; END IF;
 END;
 -- Valid shapes continue to the original authorization path, which returns
 -- fallback for this nonexistent profile; no projections are executed.
 got:=rc_internal.a12_mobile_dispatch_v2('[{"dataset":"plans"}]'::jsonb);
 expected:='{"plans":{"fallback_required":true}}'::jsonb;
 IF got IS DISTINCT FROM expected THEN RAISE EXCEPTION 'Unexpected single dataset authorization response'; END IF;
 got:=rc_internal.a12_mobile_dispatch_v2('[{"dataset":"halaqas_summary"},{"dataset":"categories_summary"},{"dataset":"memberships"}]'::jsonb);
 expected:='{"halaqas_summary":{"fallback_required":true},"categories_summary":{"fallback_required":true},"memberships":{"fallback_required":true}}'::jsonb;
 IF got IS DISTINCT FROM expected THEN RAISE EXCEPTION 'Unexpected lightweight batch authorization response'; END IF;
 PERFORM set_config('request.jwt.claim.sub',coalesce(old_claim,''),true);
END $dispatcher_tests$;
COMMIT;

SELECT 'HALAQATI_A12_R2_INSTALLED' AS migration_status,
       'Package B not activated; device/staging checks still required' AS scope;

-- PERFORMANCE-ONLY ROLLBACK (manual, after review; not executed here):
/*
BEGIN;
SET LOCAL lock_timeout='3s';
CREATE OR REPLACE FUNCTION public.can_view_profile(pid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select coalesce(pid=auth.uid(),false) or ((select public."current_role"()) is not null and (public.is_admin()
  or exists(
    select 1 from public.students s
    where public.can_access_student(s.id)
      and (
        s.user_id=pid
        or s.primary_teacher_id=pid
        or exists(select 1 from public.student_guardians sg where sg.student_id=s.id and sg.guardian_id=pid)
        or exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=s.halaqa_id and ht.teacher_id=pid)
        or (coalesce(public.current_role()::text,'')<>'supervisor' and (
             exists(select 1 from public.halaqa_supervisors hs where hs.halaqa_id=s.halaqa_id and hs.supervisor_id=pid)
             or exists(select 1 from public.halaqas h where h.id=s.halaqa_id and h.supervisor_id=pid)))
      )
  )))
$function$;
ALTER POLICY smart_plan_phase_states_select_access ON public.smart_plan_phase_states
USING (public.rc2750_can_manage_plan_phase(phase_id) OR EXISTS
  (SELECT 1 FROM public.student_guardians sg WHERE sg.student_id=smart_plan_phase_states.student_id AND sg.guardian_id=(SELECT auth.uid())));
CREATE OR REPLACE FUNCTION public.rc_mobile_delta_v2(p_dataset text, p_cursor text DEFAULT NULL::text, p_from date DEFAULT NULL::date, p_to date DEFAULT NULL::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SET search_path TO ''
AS $function$
declare projection text; ceiling int; meta jsonb; state jsonb; ver text; dep text; scope text;
 phase text; old_snapshot pg_snapshot; target_snapshot pg_snapshot; last_id uuid; total int:=0;
 page jsonb; more boolean; n int; inserted int; next_id uuid; new_cursor text; issued bigint;
 fallback constant jsonb:='{"fallback_required":true}'::jsonb;
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 meta:=rc_internal.mobile_meta();
 if coalesce((meta->>'fallback_required')::boolean,true) then return fallback; end if;
 if p_dataset<>'plan_recitations' and (p_from is not null or p_to is not null) then raise exception 'unexpected evidence window' using errcode='22023'; end if;
 case p_dataset
 when 'students' then
  ceiling:=20000;
  projection:='select id,full_name,user_id,halaqa_id,primary_teacher_id,date_of_birth,phone,guardian_phone,enrollment_date,status,notes,target_pages_weekly,target_review_pages_weekly,created_at,updated_at,guardian_email,gender,national_id,program_name,school_grade,address,category_id,track_code,withdrawn_at,withdrawn_by,donor_contact_allowed,association_id from public.students';
 when 'halaqas_summary' then
  ceiling:=200;
  projection:='select id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on from public.halaqas order by name,id limit 200';
 when 'categories_summary' then
  ceiling:=500;
  projection:='select id,halaqa_id,name,active from public.student_categories order by name,id limit 500';
 when 'memberships' then
  ceiling:=2000;
  projection:='select * from public.student_halaqa_memberships order by created_at,id limit 2000';
 when 'sessions' then
  ceiling:=300;
  projection:='select * from public.sessions where status<>''cancelled'' order by session_date desc,id limit 300';
 when 'plans' then
  ceiling:=50000;
  projection:='select * from public.smart_plans';
 when 'phases' then
  ceiling:=50000;
  projection:='select * from public.smart_plan_phases';
 when 'states' then
  ceiling:=5000;
  projection:='select * from public.smart_plan_phase_states';
 when 'events' then
  ceiling:=60000;
  projection:='select id,client_event_id,plan_id,phase_id,student_id,event_type,payload,event_date,created_at from public.smart_plan_events';
 when 'plan_recitations' then
  ceiling:=60000;
  if p_from is null or p_to is null or p_from>p_to then raise exception 'invalid evidence range' using errcode='22023'; end if;
  projection:='select r.id,r.session_id,r.student_id,r.phase_id,r.plan_id,r.activity_type,r.input_method,r.start_surah,r.start_ayah,r.end_surah,r.end_ayah,r.start_page,r.end_page,r.pages_count,r.evaluation,r.mistakes,r.prompts,r.selection_data,r.created_at,jsonb_build_object(''session_date'',s.session_date,''status'',s.status) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id where s.session_date between $1 and $2';
 when 'dashboard_recitations' then
  ceiling:=1200;
  projection:='select r.id,r.session_id,r.student_id,r.activity_type,r.pages_count,r.mistakes,r.prompts,r.evaluation,r.safety_percentage,r.created_at,jsonb_build_object(''session_date'',s.session_date) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id order by r.created_at desc,r.id limit 1200';
 else raise exception 'unsupported sync dataset' using errcode='22023';
 end case;

 scope:=meta->>'scope_hash'; ver:=meta->'versions'->>p_dataset; dep:=meta->>'recitation_deps';
 issued:=extract(epoch from now())::bigint;
 target_snapshot:=pg_current_snapshot();
 if length(target_snapshot::text)>850 then return fallback; end if;
 if p_cursor is null then
  phase:='snapshot';
 else
  state:=rc_internal.mobile_open(p_cursor);
  if state is null or state->>'dataset' is distinct from p_dataset or state->>'scope' is distinct from scope
   or state->>'from' is distinct from p_from::text or state->>'to' is distinct from p_to::text
   or not (state ? 'issued') or (state->>'issued')::bigint < issued-2592000 then return fallback; end if;
  phase:=state->>'phase'; total:=(state->>'count')::int;
  if total is null or total<0 or total>ceiling then return fallback; end if;
  if phase='ready' then
   if state->>'version'=ver then
    return jsonb_build_object('fallback_required',false,'snapshot',false,'cursor',p_cursor,'has_more',false,'count',total,'upserts','[]'::jsonb,'deletes','[]'::jsonb);
   end if;
   if p_dataset<>'plan_recitations' or state->>'deps' is distinct from dep then return fallback; end if;
   phase:='delta'; old_snapshot:=(state->>'snapshot')::pg_snapshot;
  elsif phase in ('snapshot','delta') then
   -- A page never mixes two data versions; the client discards partial windows on fallback.
   if state->>'version' is distinct from ver or state->>'deps' is distinct from dep then return fallback; end if;
   target_snapshot:=(state->>'snapshot')::pg_snapshot;
   last_id:=(state->>'last')::uuid;
   if phase='delta' then old_snapshot:=(state->>'old_snapshot')::pg_snapshot; end if;
  else return fallback;
  end if;
 end if;
 if phase='delta' then
  if old_snapshot is null or length(old_snapshot::text)>850 then return fallback; end if;
  execute format($delta$
   with changed as materialized (
    select row_id::uuid id,bool_or(mobile_op='I') inserted
    from rc_internal.change_log
    where tbl='recitation_entries' and mobile_op in ('I','U')
      and mobile_xid>=pg_snapshot_xmin($4) and not pg_visible_in_snapshot(mobile_xid,$4)
      and pg_visible_in_snapshot(mobile_xid,$5)
    group by row_id
   ), candidates as materialized (
    select q.id,to_jsonb(q) payload,c.inserted
    from changed c join (%s) q on q.id=c.id
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*) filter(where inserted),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $delta$,projection) into page using p_from,p_to,last_id,old_snapshot,target_snapshot;
 else
  execute format($snapshot$
   with candidates as materialized (
    select q.id,to_jsonb(q) payload from (%s) q
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $snapshot$,projection) into page using p_from,p_to,last_id;
 end if;
 more:=(page->>'more')::boolean; n:=(page->>'n')::int; inserted:=(page->>'inserted')::int;
 next_id:=(page->>'last')::uuid; total:=total+inserted;
 if total>ceiling then raise exception 'sync dataset exceeds verified window' using errcode='54000'; end if;
 if more and (n<>500 or next_id is null) then raise exception 'invalid sync page' using errcode='22000'; end if;
 new_cursor:=rc_internal.mobile_seal(jsonb_build_object('owner',auth.uid(),'dataset',p_dataset,
  'scope',scope,'from',p_from,'to',p_to,'version',ver,'deps',dep,
  'phase',case when more then phase else 'ready' end,'snapshot',target_snapshot::text,
  'old_snapshot',case when more and phase='delta' then old_snapshot::text else null end,
  'last',case when more then next_id else null end,'count',total,'issued',issued));
 if new_cursor is null then return fallback; end if;
 return jsonb_build_object('fallback_required',false,'snapshot',phase='snapshot','cursor',new_cursor,
  'has_more',more,'count',case when more then null else total end,'upserts',page->'rows','deletes','[]'::jsonb);
end $function$;
CREATE OR REPLACE FUNCTION public.rc_mobile_delta_batch_v2(p_requests jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SET search_path TO ''
AS $function$
declare item record; result jsonb:='{}';
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 if p_requests is null or jsonb_typeof(p_requests)<>'object' or octet_length(p_requests::text)>16000 then raise exception 'invalid batch' using errcode='22023'; end if;
 for item in select key,value from jsonb_each(p_requests) loop
  if item.key not in ('halaqas_summary','categories_summary','memberships') or jsonb_typeof(item.value)<>'object' then raise exception 'invalid batch dataset' using errcode='22023'; end if;
  result:=result||jsonb_build_object(item.key,public.rc_mobile_delta_v2(item.key,item.value->>'cursor',null,null));
 end loop;
 return jsonb_build_object('datasets',result);
end $function$;
DROP FUNCTION rc_internal.a12_mobile_dispatch_v2(jsonb);
UPDATE rc_internal.mobile_sync_config SET epoch=gen_random_uuid() WHERE singleton;
COMMIT;
*/
-- Owner freeze guard is a security change and is retained on performance rollback.
-- Security rollback is deliberately not included: restoring frozen-account bypass
-- would reopen the risk. Handle recovery with the trusted operator instead.
