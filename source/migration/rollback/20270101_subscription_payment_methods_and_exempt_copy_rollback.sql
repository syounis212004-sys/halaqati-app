-- Non-destructive rollback for 20270101_subscription_payment_methods_and_exempt_copy.sql
BEGIN;
DROP FUNCTION IF EXISTS public.sub_v2_set_support_whatsapp(text);
DROP FUNCTION IF EXISTS public.sub_v2_upsert_payment_method(text, text, text, text, text, text, integer, boolean);
DROP FUNCTION IF EXISTS public.sub_v2_list_payment_methods_admin();
DROP FUNCTION IF EXISTS public.sub_v2_payment_config();
-- Keep billing.payment_methods table and request columns to avoid dropping user data.
COMMIT;
