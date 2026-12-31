-- =============================================================================
-- DRAFT — NOT FOR PRODUCTION WITHOUT STAGING VERIFICATION
-- =============================================================================
-- Rollback for 20261231_subscription_v2_exemptions_DRAFT.sql
-- Removes only objects created by the Subscription V2 exemptions draft.
-- =============================================================================

BEGIN;

DROP FUNCTION IF EXISTS public.revoke_exemption(uuid, text, uuid);
DROP FUNCTION IF EXISTS public.grant_exemption(text, uuid, text, timestamptz, uuid);
DROP FUNCTION IF EXISTS billing.resolve_account_exemption(uuid);
DROP FUNCTION IF EXISTS billing.is_platform_owner();

DROP TABLE IF EXISTS billing.fee_exemptions;

-- Drop billing schema only if empty so no future billing objects are lost.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_namespace WHERE nspname = 'billing')
       AND NOT EXISTS (
           SELECT 1
           FROM pg_class c
           JOIN pg_namespace n ON n.oid = c.relnamespace
           WHERE n.nspname = 'billing'
       )
       AND NOT EXISTS (
           SELECT 1
           FROM pg_proc p
           JOIN pg_namespace n ON n.oid = p.pronamespace
           WHERE n.nspname = 'billing'
       ) THEN
        DROP SCHEMA billing;
    END IF;
END;
$$;

COMMIT;
