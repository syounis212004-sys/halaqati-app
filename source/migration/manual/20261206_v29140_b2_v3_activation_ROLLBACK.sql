-- Halaqati v2.91.40 | Manual Supabase B2/B1 Activation Rollback
-- Safely returns B2 (and B1 shadow triggers if enabled) back to dormant mode.
-- Preserves A12-R2 security controls, rc_internal schema USAGE for existing RPCs,
-- V2 delta sync, and Competition V2. Safe to re-run (idempotent).

BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

DROP FUNCTION IF EXISTS public.rc_mobile_delta_v3(text, text, date, date);

DO $revoke_b2$
BEGIN
  IF to_regprocedure('rc_internal.b2_mobile_delta_v3(text,text,date,date)') IS NOT NULL THEN
    REVOKE ALL ON FUNCTION rc_internal.b2_mobile_delta_v3(text, text, date, date)
      FROM PUBLIC, anon, authenticated, service_role;
  END IF;
END $revoke_b2$;

-- Detach B1 shadow triggers if they were attached during a maintenance window.
DROP TRIGGER IF EXISTS b1_shadow_global_insert ON rc_internal.change_log;
DROP TRIGGER IF EXISTS b1_shadow_recitation_iud ON public.recitation_entries;
DROP TRIGGER IF EXISTS b1_shadow_illegal_log_change ON rc_internal.change_log;

-- Reset B1 shadow config back to clean dormant state (satisfies CHECK constraint
-- state='dormant' AND started_at IS NULL) and clear shadow counters so a future
-- maintenance-window re-activation does not trip the contamination guard.
DO $reset_b1$
BEGIN
  IF to_regclass('rc_internal.b1_shadow_config') IS NOT NULL THEN
    UPDATE rc_internal.b1_shadow_config
       SET state = 'dormant',
           generation = gen_random_uuid(),
           started_at = NULL
     WHERE singleton AND (state <> 'dormant' OR started_at IS NOT NULL);
  END IF;

  IF to_regclass('rc_internal.b1_scope_counters') IS NOT NULL THEN
    TRUNCATE TABLE rc_internal.b1_scope_counters;
  END IF;
END $reset_b1$;

DO $rollback_postflight$
DECLARE
  v_trig_count integer;
BEGIN
  IF to_regprocedure('public.rc_mobile_delta_v3(text,text,date,date)') IS NOT NULL THEN
    RAISE EXCEPTION 'Rollback failed: public.rc_mobile_delta_v3 still exists';
  END IF;

  IF to_regprocedure('rc_internal.b2_mobile_delta_v3(text,text,date,date)') IS NOT NULL
     AND has_function_privilege('authenticated', 'rc_internal.b2_mobile_delta_v3(text,text,date,date)', 'EXECUTE') THEN
    RAISE EXCEPTION 'Rollback failed: authenticated still has EXECUTE on rc_internal.b2_mobile_delta_v3';
  END IF;

  SELECT count(*) INTO v_trig_count
  FROM pg_trigger
  WHERE NOT tgisinternal
    AND tgname IN ('b1_shadow_global_insert', 'b1_shadow_recitation_iud', 'b1_shadow_illegal_log_change');

  IF v_trig_count <> 0 THEN
    RAISE EXCEPTION 'Rollback failed: % B1 shadow trigger(s) still attached', v_trig_count;
  END IF;

  IF to_regclass('rc_internal.b1_shadow_config') IS NOT NULL
     AND NOT EXISTS (
       SELECT 1 FROM rc_internal.b1_shadow_config
       WHERE singleton AND state = 'dormant' AND started_at IS NULL
     ) THEN
    RAISE EXCEPTION 'Rollback failed: b1_shadow_config is not cleanly dormant';
  END IF;

  IF to_regclass('rc_internal.b1_scope_counters') IS NOT NULL
     AND EXISTS (SELECT 1 FROM rc_internal.b1_scope_counters) THEN
    RAISE EXCEPTION 'Rollback failed: b1_scope_counters was not cleared';
  END IF;
END $rollback_postflight$;

COMMIT;

SELECT 'HALAQATI_B1_B2_ROLLED_BACK_TO_DORMANT' AS migration_status,
       'A12-R2 security, V2 sync, and Competition V2 remain active and untouched' AS scope;
