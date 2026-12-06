-- Halaqati v2.91.40 | Manual Supabase B2/B1 Activation Rollback
-- Safely returns B2 (and B1 shadow triggers if enabled) back to dormant mode.
-- Preserves all A12-R2 security controls, V2 delta sync, and Competition V2.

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

-- If B1 shadow triggers were attached during a maintenance window, detach them safely.
DROP TRIGGER IF EXISTS b1_shadow_global_insert ON rc_internal.change_log;
DROP TRIGGER IF EXISTS b1_shadow_recitation_iud ON public.recitation_entries;
DROP TRIGGER IF EXISTS b1_shadow_illegal_log_change ON rc_internal.change_log;

DO $reset_b1$
BEGIN
  IF to_regclass('rc_internal.b1_shadow_config') IS NOT NULL THEN
    UPDATE rc_internal.b1_shadow_config
       SET state = 'dormant'
     WHERE singleton AND state <> 'dormant';
  END IF;
END $reset_b1$;

COMMIT;

SELECT 'HALAQATI_B1_B2_ROLLED_BACK_TO_DORMANT' AS migration_status,
       'A12-R2 security, V2 sync, and Competition V2 remain active and untouched' AS scope;
