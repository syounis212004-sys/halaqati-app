-- HALAQATI | Package B1 (N01 / N13): scoped synchronization shadow preparation
-- Date: 2026-12-05 | PostgreSQL 17 | Candidate, NOT approved for production activation.
-- Intended order: verified A12-R2 first; B1 then B2 when both verified.
-- No change to legacy Delta v1/v2 functions, RLS, cursor, secret, log or prune.
-- No trigger is attached by this migration. No client grants. No new feature active.
-- The shadow design has two transactionally updated counter families:
--   all     : conservative dependencies, from existing change_log INSERTs.
--   session : recitation event counters from directly recorded OLD/NEW.session_id.
-- Why session_id rather than inferred association_id? A late transaction can see
-- an old association after a concurrent ownership move commits. A derived scope
-- can then omit its late event. Session IDs are intrinsic to the recitation row.
-- Existing restrictive may_access_record requires can_manage_halaqa for mobile
-- staff; derive a conservative superset of manageable sessions on the SERVER at
-- read time. Orphan session counters are always included; owner sees all.
-- All permission/dependency changes remain GLOBAL; only recitation-specific
-- versions are shadow scoped. No client-provided metadata or scope identifiers.
-- Transactional increments are snapshot-consistent even when seq allocation
-- order differs from commit order. No MAX(seq)-only version and no wall-clock
-- watermark. Counters are monotone and are never pruned on active shadow;
-- existing prune_generation and epoch stay part of the signed dependency token.
-- 32 deterministic shards reduce contention; contention/deadlock/load/storage
-- testing is mandatory before enabling any writer-side instrumentation.
-- An explicit staging-only attachment recipe is at the bottom of this file.
-- Scope signatures are private diagnostics, NOT a protocol or cursor version.
-- This is not delivery of Android/Room/Outbox or v3 RPC activation.
BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '60s';
DO $b1_preflight$
DECLARE entry record;
BEGIN
  IF current_setting('server_version_num')::int / 10000 <> 17 THEN
    RAISE EXCEPTION 'B1 expects PostgreSQL 17';
  END IF;
  IF current_user NOT IN ('postgres','supabase_admin') THEN
    RAISE EXCEPTION 'B1 requires a trusted migration operator';
  END IF;
  IF to_regclass('rc_internal.b1_shadow_config') IS NOT NULL
    OR to_regclass('rc_internal.b1_scope_counters') IS NOT NULL
    OR to_regprocedure('rc_internal.b1_bump_scope_counter(text,uuid,text,text,boolean)') IS NOT NULL
    OR to_regprocedure('rc_internal.b1_capture_global_event()') IS NOT NULL
    OR to_regprocedure('rc_internal.b1_capture_recitation_scope()') IS NOT NULL
    OR to_regprocedure('rc_internal.b1_invalidate_shadow()') IS NOT NULL
    OR to_regprocedure('rc_internal.b1_shadow_meta()') IS NOT NULL
    THEN RAISE EXCEPTION 'B1 name collision / already installed';
  END IF;
  IF to_regprocedure('rc_internal.a12_mobile_dispatch_v2(jsonb)') IS NULL
    OR NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.profiles'::regclass
          AND conname='a12_platform_owner_not_frozen' AND contype='c' AND convalidated)
    THEN RAISE EXCEPTION 'B1 requires verified A12-R2 first'; END IF;
  IF (SELECT count(*) FROM rc_internal.mobile_sync_config WHERE singleton) <> 1
     OR (SELECT count(*) FROM rc_internal.change_meta WHERE key='mobile_prune_generation') <> 1
     THEN RAISE EXCEPTION 'Missing sync configuration or prune generation';
  END IF;
  FOR entry IN SELECT * FROM (VALUES
    ('rc_internal.mobile_meta()', 'bbe7ed5c8543598657020f715a8e5e1d'),
    ('rc_internal.log_change()', 'af334e9ebc01dfde55dca58ca5ea7c96'),
    ('rc_internal.prune_change_log(interval)', '54e377984ca8a846b393d2a463469123'),
    ('rc_internal.mobile_allowed()', 'df060a42bea1ab434c2e8239ccfd6b3e'),
    ('public.can_manage_halaqa(uuid)', 'f0b635db57c0dbdc9c0a115ba5783740'),
    ('public.rc86_admin_scope_halaqa(uuid)', '3e8b4e37458591e42dc4b86fa721b1ee'),
    ('public.is_halaqa_teacher(uuid)', '8d513d9423970a8f9ac09e8311ced322'),
    ('public.is_halaqa_supervisor(uuid)', 'e258aec7cbef44b227be31b60aacf55c'),
    ('halaqati_scope_private.may_access_record(uuid,uuid,boolean)', '2c3a7209d7106ce84e894781579782cc')
  ) AS expected(signature, definition_hash)
  LOOP
    IF md5(pg_get_functiondef(to_regprocedure(entry.signature))) IS DISTINCT FROM entry.definition_hash THEN
      RAISE EXCEPTION 'B1 source definition drift: %', entry.signature;
    END IF;
  END LOOP;
  IF NOT EXISTS (
    SELECT 1 FROM pg_policy
    WHERE polrelid='public.recitation_entries'::regclass
      AND polname='phase4_record_read_scope' AND NOT polpermissive AND polcmd='r'
      AND polroles=ARRAY['authenticated'::regrole::oid]
      AND pg_get_expr(polqual,polrelid)='halaqati_scope_private.may_access_record(session_id, student_id, false)'
  ) THEN RAISE EXCEPTION 'B1 source RLS contract changed'; END IF;
  -- Each source table referenced by current mobile_meta has a row+truncate logger.
  IF EXISTS (
    SELECT 1 FROM unnest(ARRAY[
      'profiles','associations','halaqa_teachers','halaqa_supervisors','student_guardians',
      'students','halaqas','student_halaqa_memberships','sessions','student_categories',
      'smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events',
      'recitation_entries'
    ]) AS dependencies(tbl)
    WHERE NOT EXISTS (SELECT 1 FROM pg_trigger t
      WHERE t.tgrelid=to_regclass('public.'||dependencies.tbl)
       AND t.tgname='rc_log_change_trg' AND t.tgfoid='rc_internal.log_change()'::regprocedure
       AND t.tgenabled IN ('O','A') AND NOT t.tgisinternal
       AND (t.tgtype & 29)=29 AND (t.tgtype & 2)=0)
      OR NOT EXISTS (SELECT 1 FROM pg_trigger t
      WHERE t.tgrelid=to_regclass('public.'||dependencies.tbl)
       AND t.tgname='rc_mobile_truncate_trg' AND t.tgfoid='rc_internal.log_change()'::regprocedure
       AND t.tgenabled IN ('O','A') AND NOT t.tgisinternal
       AND (t.tgtype & 32)=32 AND (t.tgtype & 3)=0)
  ) THEN RAISE EXCEPTION 'B1 incomplete source trigger coverage'; END IF;
END $b1_preflight$;

CREATE TABLE rc_internal.b1_shadow_config (
  singleton boolean PRIMARY KEY DEFAULT true CHECK(singleton),
  state text NOT NULL CHECK(state IN ('dormant','shadow','invalid')),
  generation uuid NOT NULL,
  started_at timestamptz,
  CHECK ((state='dormant' AND started_at IS NULL) OR
         (state IN ('shadow','invalid') AND started_at IS NOT NULL))
);
CREATE TABLE rc_internal.b1_scope_counters (
  scope_kind text NOT NULL CHECK(scope_kind IN ('all','session')),
  scope_key uuid NOT NULL,
  tbl text NOT NULL CHECK(tbl IN (
    'profiles','associations','halaqa_teachers','halaqa_supervisors','student_guardians',
    'students','halaqas','student_halaqa_memberships','sessions','student_categories',
    'smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events',
    'recitation_entries','__mobile_reset__'
  )),
  bucket smallint NOT NULL CHECK(bucket BETWEEN 0 AND 31),
  event_n bigint NOT NULL CHECK(event_n > 0),
  reset_n bigint NOT NULL CHECK(reset_n BETWEEN 0 AND event_n),
  PRIMARY KEY(scope_kind,scope_key,tbl,bucket),
  CHECK((scope_kind='all' AND scope_key='00000000-0000-0000-0000-000000000000'::uuid)
     OR (scope_kind='session' AND tbl='recitation_entries'))
);
ALTER TABLE rc_internal.b1_shadow_config ENABLE ROW LEVEL SECURITY;
ALTER TABLE rc_internal.b1_scope_counters ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE rc_internal.b1_shadow_config, rc_internal.b1_scope_counters
 FROM PUBLIC, anon, authenticated, service_role;
INSERT INTO rc_internal.b1_shadow_config(singleton,state,generation)
VALUES(true,'dormant',gen_random_uuid());

-- Only invoked inside trusted trigger functions, never by a client.
CREATE FUNCTION rc_internal.b1_bump_scope_counter(
 p_kind text,p_key uuid,p_tbl text,p_row_key text,p_reset boolean)
RETURNS void LANGUAGE plpgsql SECURITY INVOKER SET search_path TO ''
AS $b1_bump$
DECLARE shard smallint;
BEGIN
  IF p_row_key IS NULL OR p_reset IS NULL THEN
    RAISE EXCEPTION 'B1 invalid event' USING ERRCODE='22023';
  END IF;
  shard:=(pg_catalog.hashtextextended(p_row_key,0) & 31)::smallint;
  INSERT INTO rc_internal.b1_scope_counters AS c(scope_kind,scope_key,tbl,bucket,event_n,reset_n)
  VALUES(p_kind,p_key,p_tbl,shard,1,CASE WHEN p_reset THEN 1 ELSE 0 END)
  ON CONFLICT(scope_kind,scope_key,tbl,bucket)
  DO UPDATE SET event_n=c.event_n+1, reset_n=c.reset_n+EXCLUDED.reset_n;
END $b1_bump$;

CREATE FUNCTION rc_internal.b1_capture_global_event()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path TO ''
AS $b1_global$
BEGIN
  IF TG_TABLE_SCHEMA<>'rc_internal' OR TG_TABLE_NAME<>'change_log' OR TG_OP<>'INSERT' THEN
    RAISE EXCEPTION 'B1 unexpected global trigger attachment';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM rc_internal.b1_shadow_config
                WHERE singleton AND state='shadow')
    OR NEW.mobile_xid IS NULL THEN RETURN NULL; END IF;
  IF NEW.tbl NOT IN ('profiles','associations','halaqa_teachers','halaqa_supervisors','student_guardians',
     'students','halaqas','student_halaqa_memberships','sessions','student_categories',
     'smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events',
     'recitation_entries','__mobile_reset__') THEN RETURN NULL; END IF;
  PERFORM rc_internal.b1_bump_scope_counter('all','00000000-0000-0000-0000-000000000000'::uuid,
     NEW.tbl,coalesce(NEW.row_id,NEW.seq::text),
     coalesce((NEW.tbl='sessions' AND NEW.mobile_op IN ('U','D','R'))
       OR (NEW.tbl='recitation_entries' AND NEW.mobile_op IN ('D','R'))
       OR NEW.tbl='__mobile_reset__',false));
  RETURN NULL;
END $b1_global$;

-- Scope key is taken directly from row OLD/NEW: no relation lookups at write time.
CREATE FUNCTION rc_internal.b1_capture_recitation_scope()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path TO ''
AS $b1_recitation$
DECLARE old_key uuid; new_key uuid; row_key text; is_reset boolean;
BEGIN
  IF TG_TABLE_SCHEMA<>'public' OR TG_TABLE_NAME<>'recitation_entries'
     OR TG_OP NOT IN ('INSERT','UPDATE','DELETE') THEN
    RAISE EXCEPTION 'B1 unexpected recitation trigger attachment';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM rc_internal.b1_shadow_config WHERE singleton AND state='shadow') THEN
    RETURN NULL;
  END IF;
  IF TG_OP<>'INSERT' THEN old_key:=OLD.session_id; END IF;
  IF TG_OP<>'DELETE' THEN new_key:=NEW.session_id; END IF;
  row_key:=CASE WHEN TG_OP='DELETE' THEN OLD.id::text ELSE NEW.id::text END;
  is_reset:=TG_OP='DELETE';
  IF TG_OP='UPDATE' THEN
    -- The legacy logger considers exactly these changes a disruptive R event.
    -- Direct JSON access makes optional future columns resolve to NULL identically
    -- to the existing logger; production-definition MD5 protects the contract.
    is_reset:=pg_catalog.jsonb_build_array(pg_catalog.to_jsonb(OLD)->'id',
      pg_catalog.to_jsonb(OLD)->'session_id',pg_catalog.to_jsonb(OLD)->'student_id',
      pg_catalog.to_jsonb(OLD)->'plan_id',pg_catalog.to_jsonb(OLD)->'phase_id',
      pg_catalog.to_jsonb(OLD)->'created_by',pg_catalog.to_jsonb(OLD)->'owner')
     IS DISTINCT FROM pg_catalog.jsonb_build_array(pg_catalog.to_jsonb(NEW)->'id',
      pg_catalog.to_jsonb(NEW)->'session_id',pg_catalog.to_jsonb(NEW)->'student_id',
      pg_catalog.to_jsonb(NEW)->'plan_id',pg_catalog.to_jsonb(NEW)->'phase_id',
      pg_catalog.to_jsonb(NEW)->'created_by',pg_catalog.to_jsonb(NEW)->'owner');
  END IF;
  -- Use a deterministic order for two-scope moves. Multi-row writes can still
  -- deadlock on different keys: retry/load tests are required before activation.
  IF old_key IS NOT NULL AND new_key IS NOT NULL AND old_key<>new_key THEN
    PERFORM rc_internal.b1_bump_scope_counter('session',least(old_key,new_key),'recitation_entries',row_key,true);
    PERFORM rc_internal.b1_bump_scope_counter('session',greatest(old_key,new_key),'recitation_entries',row_key,true);
  ELSE
    PERFORM rc_internal.b1_bump_scope_counter('session',coalesce(old_key,new_key),'recitation_entries',row_key,is_reset);
  END IF;
  RETURN NULL;
END $b1_recitation$;

-- The log is append-only except pruning. Any direct UPDATE/TRUNCATE invalidates
-- this shadow generation. Prune DELETE is safe for monotonic counters and their
-- existing mobile_prune_generation dependency. Readers never reuse invalid state.
CREATE FUNCTION rc_internal.b1_invalidate_shadow()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path TO ''
AS $b1_invalid$
BEGIN
  IF TG_TABLE_SCHEMA<>'rc_internal' OR TG_TABLE_NAME<>'change_log'
     OR TG_OP NOT IN ('UPDATE','TRUNCATE') THEN
    RAISE EXCEPTION 'B1 unexpected invalidation trigger attachment';
  END IF;
  UPDATE rc_internal.b1_shadow_config
     SET state='invalid'
   WHERE singleton AND state='shadow';
  RETURN NULL;
END $b1_invalid$;

-- Private diagnostic only. Scope is derived from auth.uid() and actual database
-- permissions; no input parameters. The existing public delta and meta stay
-- unchanged. Never use this token until full parity and concurrency gates pass.
CREATE FUNCTION rc_internal.b1_shadow_meta()
RETURNS jsonb LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path TO ''
AS $b1_meta$
DECLARE cfg rc_internal.b1_shadow_config%ROWTYPE;
  k text; ep uuid; gen bigint; role_name text; owner_flag boolean;
  global_sig jsonb; dep_raw jsonb; version_raw jsonb;
  scoped_events numeric; scoped_resets numeric; all_events numeric; all_resets numeric;
BEGIN
  IF NOT rc_internal.mobile_allowed() THEN
    RETURN pg_catalog.jsonb_build_object('ready',false,'reason','unauthorized');
  END IF;
  SELECT * INTO STRICT cfg FROM rc_internal.b1_shadow_config WHERE singleton;
  IF cfg.state<>'shadow' THEN
    RETURN pg_catalog.jsonb_build_object('ready',false,'reason','shadow_not_active');
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_catalog.pg_trigger t
      WHERE t.tgrelid='rc_internal.change_log'::regclass AND t.tgname='b1_shadow_global_insert'
       AND t.tgfoid='rc_internal.b1_capture_global_event()'::regprocedure AND t.tgenabled IN ('O','A')
       AND t.tgtype=5)
    OR NOT EXISTS (SELECT 1 FROM pg_catalog.pg_trigger t
      WHERE t.tgrelid='public.recitation_entries'::regclass AND t.tgname='b1_shadow_recitation_iud'
       AND t.tgfoid='rc_internal.b1_capture_recitation_scope()'::regprocedure AND t.tgenabled IN ('O','A')
       AND t.tgtype=29)
    OR NOT EXISTS (SELECT 1 FROM pg_catalog.pg_trigger t
      WHERE t.tgrelid='rc_internal.change_log'::regclass AND t.tgname='b1_shadow_illegal_log_change'
       AND t.tgfoid='rc_internal.b1_invalidate_shadow()'::regprocedure AND t.tgenabled IN ('O','A')
       AND t.tgtype=48) THEN
    RETURN pg_catalog.jsonb_build_object('ready',false,'reason','shadow_trigger_contract');
  END IF;
  SELECT role::text,is_platform_owner INTO STRICT role_name,owner_flag
    FROM public.profiles WHERE id=auth.uid();
  SELECT secret,epoch INTO STRICT k,ep FROM rc_internal.mobile_sync_config WHERE singleton;
  SELECT val INTO STRICT gen FROM rc_internal.change_meta WHERE key='mobile_prune_generation';
  SELECT coalesce(pg_catalog.jsonb_object_agg(tbl,pg_catalog.jsonb_build_array(n,r)),'{}'::jsonb)
    INTO global_sig
    FROM (SELECT tbl,sum(event_n) n,sum(reset_n) r FROM rc_internal.b1_scope_counters
          WHERE scope_kind='all' GROUP BY tbl) AS g;
  SELECT coalesce(sum(event_n),0),coalesce(sum(reset_n),0)
    INTO all_events,all_resets
    FROM rc_internal.b1_scope_counters WHERE scope_kind='all' AND tbl='recitation_entries';
  IF role_name='admin' AND owner_flag THEN
    scoped_events:=all_events; scoped_resets:=all_resets;
  ELSE
    -- can_manage_halaqa is a conservative prerequisite for recitation read by
    -- mobile staff. Include counters orphaned by a deleted session regardless
    -- of viewer, so ambiguity always over-invalidates rather than dropping data.
    SELECT coalesce(sum(c.event_n),0),coalesce(sum(c.reset_n),0)
      INTO scoped_events,scoped_resets
      FROM rc_internal.b1_scope_counters c
      LEFT JOIN public.sessions s ON s.id=c.scope_key
      WHERE c.scope_kind='session' AND c.tbl='recitation_entries'
        AND (s.id IS NULL OR public.can_manage_halaqa(s.halaqa_id));
  END IF;
  -- Global authorization and joined-data dependencies intentionally unchanged.
  -- Including all non-recitation tables is conservative for this shadow pilot.
  dep_raw:=pg_catalog.jsonb_build_array(auth.uid(),ep,cfg.generation,gen,global_sig-'recitation_entries');
  version_raw:=pg_catalog.jsonb_build_array(dep_raw,scoped_events,scoped_resets);
  RETURN pg_catalog.jsonb_build_object('ready',true,'protocol','shadow-not-client',
      'recitation_signature',pg_catalog.encode(extensions.hmac(version_raw::text,k,'sha256'),'hex'),
      'global_probe_signature',pg_catalog.encode(extensions.hmac(
        pg_catalog.jsonb_build_array(dep_raw,all_events,all_resets)::text,k,'sha256'),'hex'));
END $b1_meta$;

REVOKE ALL ON FUNCTION
  rc_internal.b1_bump_scope_counter(text,uuid,text,text,boolean),
  rc_internal.b1_capture_global_event(),
  rc_internal.b1_capture_recitation_scope(),
  rc_internal.b1_invalidate_shadow(),
  rc_internal.b1_shadow_meta()
FROM PUBLIC, anon, authenticated, service_role;

DO $b1_postflight$
DECLARE role_name text; signature text; tbl text;
BEGIN
  IF NOT EXISTS(SELECT 1 FROM rc_internal.b1_shadow_config
    WHERE singleton AND state='dormant' AND started_at IS NULL)
    OR EXISTS(SELECT 1 FROM rc_internal.b1_scope_counters)
    THEN RAISE EXCEPTION 'B1 must start dormant and empty'; END IF;
  IF EXISTS (SELECT 1 FROM pg_trigger t
     WHERE t.tgfoid IN ('rc_internal.b1_capture_global_event()'::regprocedure,
       'rc_internal.b1_capture_recitation_scope()'::regprocedure,
       'rc_internal.b1_invalidate_shadow()'::regprocedure))
    THEN RAISE EXCEPTION 'B1 unexpectedly installed an active trigger'; END IF;
  FOREACH role_name IN ARRAY ARRAY['anon','authenticated','service_role'] LOOP
    FOREACH signature IN ARRAY ARRAY[
      'rc_internal.b1_bump_scope_counter(text,uuid,text,text,boolean)',
      'rc_internal.b1_capture_global_event()','rc_internal.b1_capture_recitation_scope()',
      'rc_internal.b1_invalidate_shadow()','rc_internal.b1_shadow_meta()'
    ] LOOP
      IF has_function_privilege(role_name,signature,'EXECUTE') THEN
        RAISE EXCEPTION 'B1 private function exposed: % %',role_name,signature;
      END IF;
    END LOOP;
    FOREACH tbl IN ARRAY ARRAY['rc_internal.b1_shadow_config','rc_internal.b1_scope_counters'] LOOP
      IF has_table_privilege(role_name,tbl,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') THEN
        RAISE EXCEPTION 'B1 private table exposed: % %',role_name,tbl;
      END IF;
    END LOOP;
  END LOOP;
  IF md5(pg_get_functiondef('rc_internal.mobile_meta()'::regprocedure))
        IS DISTINCT FROM 'bbe7ed5c8543598657020f715a8e5e1d'
     OR md5(pg_get_functiondef('rc_internal.log_change()'::regprocedure))
        IS DISTINCT FROM 'af334e9ebc01dfde55dca58ca5ea7c96'
     OR md5(pg_get_functiondef('rc_internal.prune_change_log(interval)'::regprocedure))
        IS DISTINCT FROM '54e377984ca8a846b393d2a463469123'
    THEN RAISE EXCEPTION 'B1 altered legacy sync contract'; END IF;
END $b1_postflight$;
COMMIT;
SELECT 'HALAQATI_B1_DORMANT' AS migration_status,
       'NO active triggers, NO client exposure, NO delta changes' AS scope;

-- =====================================================================
-- STAGING-ONLY ATTACHMENT RECIPE (COMMENTED, never runs on migration)
-- Run this only in a disposable, isolated PostgreSQL database with synthetic
-- fixtures. It is deliberately not a production activation mechanism.
-- Counters begin at a new epoch; no historic backfill needed for diagnostics.
-- Before using them in any live protocol, require a separate activation review
-- and cursor epoch bump under a proven full baseline/compatibility handshake.
-- To avoid lost events, hold write-excluding locks on both writer tables for
-- the entire start transaction. Never install/conflict during live production.
-- =====================================================================
/*
BEGIN;
SET LOCAL lock_timeout='3s';
LOCK TABLE public.recitation_entries,rc_internal.change_log IN ACCESS EXCLUSIVE MODE;
DO $start_guard$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM rc_internal.b1_shadow_config WHERE singleton AND state='dormant')
   OR EXISTS(SELECT 1 FROM rc_internal.b1_scope_counters)
 THEN RAISE EXCEPTION 'B1 shadow already started or contaminated'; END IF;
END $start_guard$;
CREATE TRIGGER b1_shadow_global_insert AFTER INSERT ON rc_internal.change_log
  FOR EACH ROW EXECUTE FUNCTION rc_internal.b1_capture_global_event();
CREATE TRIGGER b1_shadow_recitation_iud AFTER INSERT OR UPDATE OR DELETE ON public.recitation_entries
  FOR EACH ROW EXECUTE FUNCTION rc_internal.b1_capture_recitation_scope();
CREATE TRIGGER b1_shadow_illegal_log_change AFTER UPDATE OR TRUNCATE ON rc_internal.change_log
  FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.b1_invalidate_shadow();
UPDATE rc_internal.b1_shadow_config
   SET state='shadow',generation=gen_random_uuid(),started_at=clock_timestamp()
 WHERE singleton AND state='dormant';
COMMIT;
*/
-- STAGING STOP: drop instrumentation triggers and mark invalid inside one
-- transaction (drop only these three new triggers). Do not restart inconsistent
-- counters; create a fresh isolated database or new generation after review.
-- Production performance rollback of A12-R2 is independent; B1 has no effect
-- on v2 metadata/cursors, so no rollback to insecure roles is needed.
-- Required separate gates: two concurrent late-commit writes to same shard;
-- late commits across session scopes; transaction rollback; OLD/NEW movement;
-- recitation deletion and session cascade; session move across memberships;
-- independent circles and two associations; platform owner and ordinary admins;
-- prune 29/30/31; RLS DDL epoch; snapshot/delta page races; shadow versus actual
-- legacy projection dirty state; p95 write latency/deadlocks; counter cardinality.
