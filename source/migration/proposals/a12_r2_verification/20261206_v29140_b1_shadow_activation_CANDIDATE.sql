-- Halaqati v2.91.40 | Manual Supabase B1 Shadow Activation Candidate
-- LOW-TRAFFIC MAINTENANCE WINDOW ONLY.
-- Requires ACCESS EXCLUSIVE lock on public.recitation_entries and rc_internal.change_log
-- with a strict 3s lock_timeout so it aborts cleanly instead of queueing traffic.
-- Execute manually in Supabase SQL Editor ONLY after B2 activation is verified.

BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '30s';

LOCK TABLE public.recitation_entries, rc_internal.change_log IN ACCESS EXCLUSIVE MODE;

DO $b1_preflight$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.profiles'::regclass
      AND conname = 'a12_platform_owner_not_frozen'
      AND convalidated
  ) THEN
    RAISE EXCEPTION 'Preflight failed: A12-R2 owner guard is not installed';
  END IF;

  IF to_regprocedure('rc_internal.b1_capture_global_event()') IS NULL
     OR to_regprocedure('rc_internal.b1_capture_recitation_scope()') IS NULL
     OR to_regprocedure('rc_internal.b1_invalidate_shadow()') IS NULL THEN
    RAISE EXCEPTION 'Preflight failed: B1 dormant trigger functions are not installed';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM rc_internal.b1_shadow_config
    WHERE singleton AND state = 'dormant' AND started_at IS NULL
  ) OR EXISTS (
    SELECT 1 FROM rc_internal.b1_scope_counters
  ) THEN
    RAISE EXCEPTION 'Preflight failed: B1 shadow already started or contaminated';
  END IF;
END $b1_preflight$;

CREATE TRIGGER b1_shadow_global_insert
  AFTER INSERT ON rc_internal.change_log
  FOR EACH ROW EXECUTE FUNCTION rc_internal.b1_capture_global_event();

CREATE TRIGGER b1_shadow_recitation_iud
  AFTER INSERT OR UPDATE OR DELETE ON public.recitation_entries
  FOR EACH ROW EXECUTE FUNCTION rc_internal.b1_capture_recitation_scope();

CREATE TRIGGER b1_shadow_illegal_log_change
  AFTER UPDATE OR TRUNCATE ON rc_internal.change_log
  FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.b1_invalidate_shadow();

UPDATE rc_internal.b1_shadow_config
   SET state = 'shadow',
       generation = gen_random_uuid(),
       started_at = clock_timestamp()
 WHERE singleton AND state = 'dormant';

DO $b1_postflight$
DECLARE
  v_trig_count integer;
BEGIN
  SELECT count(*) INTO v_trig_count
  FROM pg_trigger
  WHERE NOT tgisinternal
    AND tgname IN ('b1_shadow_global_insert', 'b1_shadow_recitation_iud', 'b1_shadow_illegal_log_change');

  IF v_trig_count <> 3 THEN
    RAISE EXCEPTION 'Postflight failed: expected 3 B1 shadow triggers, found %', v_trig_count;
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM rc_internal.b1_shadow_config
    WHERE singleton AND state = 'shadow' AND started_at IS NOT NULL
  ) THEN
    RAISE EXCEPTION 'Postflight failed: b1_shadow_config did not transition to shadow';
  END IF;
END $b1_postflight$;

COMMIT;

SELECT 'HALAQATI_B1_SHADOW_ACTIVATED' AS migration_status,
       'B1 shadow triggers active; legacy change_log, V2, B2, A12-R2, and Competition V2 untouched' AS scope;
