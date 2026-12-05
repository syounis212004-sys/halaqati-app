-- Halaqati | Package B2: explicit completeness and overflow contract
-- 2026-12-05 | PostgreSQL 17 | DORMANT, not production-approved.
-- Apply only after staged A12-R2 succeeds. B1 is independent preparation;
-- install in order A12-R2 -> B1 -> B2 when both pass their own verification.
-- This adds a private, invoker-only prototype with NO client EXECUTE grant.
-- It does NOT change v1/v2, fallback behavior, scoring, outbox or client data.
-- Activation requires Android/Web integration tests and a separately approved
-- release migration. New client must start with no old v2 cursor, stage all
-- pages, discard incomplete attempts, and retain previous cache on disk only.
-- On revocation or ambiguous fallback, cached rows must be hidden until scope
-- revalidation; pending Outbox must remain intact and user-isolated.
-- Explicitly bounded datasets remain bounded (not total-table completeness).
BEGIN;
SET LOCAL search_path=pg_catalog,public;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='60s';
DO $preflight$
BEGIN
 IF current_setting('server_version_num')::int/10000<>17 THEN RAISE EXCEPTION 'B2 needs PostgreSQL 17'; END IF;
 IF current_user NOT IN ('postgres','supabase_admin') THEN RAISE EXCEPTION 'B2 requires trusted migration owner'; END IF;
 IF to_regprocedure('rc_internal.a12_mobile_dispatch_v2(jsonb)') IS NULL OR
    NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.profiles'::regclass
       AND conname='a12_platform_owner_not_frozen' AND convalidated) THEN
   RAISE EXCEPTION 'B2 requires A12-R2 first';
 END IF;
 IF EXISTS (SELECT 1 FROM pg_proc WHERE oid=to_regprocedure('rc_internal.b2_mobile_delta_v3(text,text,date,date)')) THEN
   RAISE EXCEPTION 'B2 already installed';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_proc WHERE oid=to_regprocedure('public.rc_mobile_delta_v2(text,text,date,date)')
     AND provolatile='s' AND NOT prosecdef AND position('rc_internal.a12_mobile_dispatch_v2' in prosrc)>0) THEN
   RAISE EXCEPTION 'B2 unexpected delta v2 implementation';
 END IF;
 IF (SELECT count(*) FROM pg_class WHERE oid IN ('public.halaqas'::regclass,
     'public.student_categories'::regclass,'public.student_halaqa_memberships'::regclass) AND relrowsecurity)<>3 THEN
   RAISE EXCEPTION 'B2 RLS missing on a reference dataset';
 END IF;
END $preflight$;

CREATE FUNCTION rc_internal.b2_mobile_delta_v3(
  p_dataset text, p_cursor text DEFAULT NULL, p_from date DEFAULT NULL, p_to date DEFAULT NULL
) RETURNS jsonb LANGUAGE plpgsql STABLE SECURITY INVOKER SET search_path TO ''
AS $function$
DECLARE
  v_expected bigint;
  v_cap integer;
  v_window text;
  v_page jsonb;
  v_more boolean;
  v_snapshot boolean;
  v_count integer;
  v_failure jsonb:='{"protocol":3,"commit_allowed":false,"fallback_required":true,
     "preserve_cache":true,"cached_read_allowed":false,"preserve_outbox":true,
     "has_more":false,"cursor":null,"upserts":[],"deletes":[]}'::jsonb;
BEGIN
  IF auth.uid() IS NULL THEN RAISE EXCEPTION 'sync authorization required' USING ERRCODE='42501'; END IF;
  IF p_dataset IS NULL OR p_dataset NOT IN ('students','halaqas_summary','categories_summary','memberships',
    'sessions','plans','phases','states','events','plan_recitations','dashboard_recitations') THEN
    RAISE EXCEPTION 'unsupported sync dataset' USING ERRCODE='22023';
  END IF;
  IF p_dataset='plan_recitations' THEN
    IF p_from IS NULL OR p_to IS NULL OR p_from>p_to THEN
      RAISE EXCEPTION 'invalid evidence range' USING ERRCODE='22023';
    END IF;
    v_window:='explicit_session_date_range';
  ELSIF p_from IS NOT NULL OR p_to IS NOT NULL THEN
    RAISE EXCEPTION 'unexpected evidence window' USING ERRCODE='22023';
  END IF;
  IF NOT coalesce(rc_internal.mobile_allowed(),false) THEN
    RETURN v_failure||jsonb_build_object('dataset',p_dataset,'status','not_authorized');
  END IF;

  -- These three V2 projections have a LIMIT despite representing reference
  -- datasets. Check visible cap+1 under RLS, using the SAME STABLE snapshot as
  -- V2. An overflow is not a complete snapshot and never yields a cursor.
  CASE p_dataset
    WHEN 'halaqas_summary' THEN
      v_cap:=200;
      SELECT count(*) INTO v_expected FROM (SELECT 1 FROM public.halaqas LIMIT 201) x;
    WHEN 'categories_summary' THEN
      v_cap:=500;
      SELECT count(*) INTO v_expected FROM (SELECT 1 FROM public.student_categories LIMIT 501) x;
    WHEN 'memberships' THEN
      v_cap:=2000;
      SELECT count(*) INTO v_expected FROM (SELECT 1 FROM public.student_halaqa_memberships LIMIT 2001) x;
    WHEN 'sessions' THEN v_window:='recent_300_non_cancelled_sessions';
    WHEN 'dashboard_recitations' THEN v_window:='recent_1200_recitations';
    ELSE NULL;
  END CASE;
  IF v_cap IS NOT NULL AND v_expected>v_cap THEN
    RETURN v_failure||jsonb_build_object('dataset',p_dataset,'status','overflow',
      'coverage','incomplete','ceiling',v_cap,'recovery','preserve_cache_requires_complete_protocol');
  END IF;

  BEGIN
    v_page:=public.rc_mobile_delta_v2(p_dataset,p_cursor,p_from,p_to);
  EXCEPTION WHEN SQLSTATE '54000' THEN
    RETURN v_failure||jsonb_build_object('dataset',p_dataset,'status','overflow',
      'coverage','incomplete','recovery','preserve_cache_requires_complete_protocol');
  END;
  IF v_page IS NULL OR jsonb_typeof(v_page) IS DISTINCT FROM 'object'
     OR v_page->'fallback_required' IS DISTINCT FROM 'false'::jsonb THEN
    -- A stale cursor is not a signal to promote a legacy REST result. A
    -- protocol-3 client starts a verified snapshot with p_cursor=NULL.
    RETURN v_failure||jsonb_build_object('dataset',p_dataset,'status','restart_snapshot',
      'coverage','incomplete','recovery','discard_staging_keep_verified_cache');
  END IF;
  IF jsonb_typeof(v_page->'has_more') IS DISTINCT FROM 'boolean'
     OR jsonb_typeof(v_page->'snapshot') IS DISTINCT FROM 'boolean'
     OR jsonb_typeof(v_page->'upserts') IS DISTINCT FROM 'array'
     OR jsonb_typeof(v_page->'deletes') IS DISTINCT FROM 'array'
     OR jsonb_typeof(v_page->'cursor') IS DISTINCT FROM 'string'
     OR coalesce(v_page->>'cursor','')='' THEN
    RETURN v_failure||jsonb_build_object('dataset',p_dataset,'status','invalid_page','coverage','incomplete');
  END IF;
  v_more:=(v_page->>'has_more')::boolean;
  v_snapshot:=(v_page->>'snapshot')::boolean;
  IF NOT v_more THEN
    IF jsonb_typeof(v_page->'count') IS DISTINCT FROM 'number' THEN
      RETURN v_failure||jsonb_build_object('dataset',p_dataset,'status','count_missing','coverage','incomplete');
    END IF;
    v_count:=(v_page->>'count')::integer;
    IF v_count<0 OR (v_expected IS NOT NULL AND v_count<>v_expected) THEN
      RETURN v_failure||jsonb_build_object('dataset',p_dataset,'status','count_mismatch',
        'coverage','incomplete','recovery','discard_staging_keep_verified_cache');
    END IF;
  END IF;
  -- commit_allowed is a necessary, not sufficient, gate. Client must verify
  -- its staged chain (scope, dataset, range, count, cursor, duplicates) before
  -- replacing the cache. Delta/no-op requires a prior verified V3 baseline.
  RETURN v_page||jsonb_build_object('protocol',3,'dataset',p_dataset,
    'status',CASE WHEN v_more THEN 'more' ELSE 'ready' END,
    'coverage',CASE WHEN v_more THEN 'incomplete' WHEN v_window IS NOT NULL THEN 'bounded_window' ELSE 'dataset' END,
    'window',v_window,'commit_allowed',NOT v_more,
    'requires_verified_baseline',NOT v_snapshot,
    'preserve_cache',v_more,'preserve_outbox',true,
    'cached_read_allowed',false,'requires_scope_revalidation',true);
END $function$;

-- Dormant by contract; even service_role cannot call the new function through
-- inherited PUBLIC grants. No public RPC is introduced in this migration.
REVOKE ALL ON FUNCTION rc_internal.b2_mobile_delta_v3(text,text,date,date)
 FROM PUBLIC,anon,authenticated,service_role;
DO $postflight$
DECLARE r text;
BEGIN
 FOREACH r IN ARRAY ARRAY['anon','authenticated','service_role'] LOOP
   IF has_function_privilege(r,'rc_internal.b2_mobile_delta_v3(text,text,date,date)','EXECUTE') THEN
     RAISE EXCEPTION 'B2 dormant grant violation for %',r;
   END IF;
 END LOOP;
 IF NOT EXISTS (SELECT 1 FROM pg_proc WHERE oid='rc_internal.b2_mobile_delta_v3(text,text,date,date)'::regprocedure
      AND provolatile='s' AND NOT prosecdef) THEN
   RAISE EXCEPTION 'B2 expected STABLE SECURITY INVOKER';
 END IF;
END $postflight$;
COMMIT;
SELECT 'B2_COMPLETENESS_INSTALLED_DORMANT' AS migration_status;

-- TEST GATES BEFORE ACTIVATION (do not grant on production):
-- PostgreSQL 17: ceiling-1/ceiling/ceiling+1 under authenticated RLS,
-- including RLS-hidden rows; V2 vs V3 baseline shape, stale/malformed cursor,
-- 501+ rows across pages, denied and frozen identities, scope revocation,
-- concurrent insert/update/delete and snapshot fallback.
-- Android/Web: fresh V3 baseline (no V2 cursor), atomic Room staging, stale
-- callback protection, fallback/no cache replacement, old clients unchanged,
-- no loss of Outbox, marks, archive and honors. cached_read_allowed=false is
-- deliberate: successful transport alone does not prove cached authorization.
-- Do not activate on this file.
-- Rollback (only before activation): DROP FUNCTION
-- rc_internal.b2_mobile_delta_v3(text,text,date,date);
