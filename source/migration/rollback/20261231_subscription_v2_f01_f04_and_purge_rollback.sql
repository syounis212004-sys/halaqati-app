-- =============================================================================
-- Non-destructive rollback for 20261231_subscription_v2_f01_f04_and_purge.sql
-- =============================================================================
-- Drops only the newly added helper RPCs and restores bucket limit.
-- Keeps receipt_purged_at/receipt_purged_by columns and all billing records intact.
-- =============================================================================

BEGIN;

DROP FUNCTION IF EXISTS public.sub_v2_decided_requests_with_receipts(integer);
DROP FUNCTION IF EXISTS public.sub_v2_receipt_storage_stats();
DROP FUNCTION IF EXISTS public.sub_v2_mark_receipt_purged(uuid, uuid);
DROP FUNCTION IF EXISTS public.sub_v2_list_purgeable_receipts(integer, integer);
DROP FUNCTION IF EXISTS public.sub_v2_get_request_for_receipt(uuid);

DROP INDEX IF EXISTS billing.idx_billing_requests_purgeable_receipts;

ALTER TABLE billing.requests
    DROP CONSTRAINT IF EXISTS chk_billing_requests_purge_only_decided;

UPDATE storage.buckets
SET file_size_limit = 5242880
WHERE id = 'subscription-receipts';

-- Restore 4-arg verification signature only if Edge Function is rolled back in lockstep.
-- Re-apply 20261231_subscription_v2_p0_hardening.sql if reverting approve/can_write/format_request.

COMMIT;
