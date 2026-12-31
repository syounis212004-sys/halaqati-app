-- Rollback for 20261231_subscription_v2_live_activation.sql
BEGIN;

DROP POLICY IF EXISTS sub_v2_receipt_select ON storage.objects;
DROP POLICY IF EXISTS sub_v2_receipt_insert ON storage.objects;

DROP TRIGGER IF EXISTS trg_sub_v2_profile_eligibility ON public.profiles;

DROP FUNCTION IF EXISTS public.sub_v2_can_upload_receipt(text);
DROP FUNCTION IF EXISTS public.revoke_exemption(uuid, text, uuid);
DROP FUNCTION IF EXISTS public.grant_exemption(text, uuid, text, timestamptz, uuid);
DROP FUNCTION IF EXISTS public.sub_v2_search_exemption_targets(text, text);
DROP FUNCTION IF EXISTS public.sub_v2_list_exemptions(text, boolean, integer, timestamptz, uuid);
DROP FUNCTION IF EXISTS public.sub_v2_reject_request(uuid, text, uuid);
DROP FUNCTION IF EXISTS public.sub_v2_approve_request(uuid, text, integer, text, uuid);
DROP FUNCTION IF EXISTS public.sub_v2_pending_requests(integer, timestamptz, uuid);
DROP FUNCTION IF EXISTS public.sub_v2_history(integer, timestamptz, uuid);
DROP FUNCTION IF EXISTS public.sub_v2_submit_request(integer, text, text, text, uuid);
DROP FUNCTION IF EXISTS public.sub_v2_status();
DROP FUNCTION IF EXISTS public.sub_v2_is_owner();

DROP SCHEMA IF EXISTS billing CASCADE;

COMMIT;
