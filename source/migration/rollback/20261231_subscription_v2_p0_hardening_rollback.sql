-- Non-destructive rollback for 20261231_subscription_v2_p0_hardening.sql
-- Preserves all billing tables, 36 exemptions, requests, and ledger entries.
BEGIN;

UPDATE billing.settings SET enforce_write_gate = false WHERE singleton;

DROP POLICY IF EXISTS sub_v2_write_ins ON public.sessions;
DROP POLICY IF EXISTS sub_v2_write_upd ON public.sessions;
DROP POLICY IF EXISTS sub_v2_write_del ON public.sessions;
DROP POLICY IF EXISTS sub_v2_write_ins ON public.attendance_records;
DROP POLICY IF EXISTS sub_v2_write_upd ON public.attendance_records;
DROP POLICY IF EXISTS sub_v2_write_del ON public.attendance_records;
DROP POLICY IF EXISTS sub_v2_write_ins ON public.recitation_entries;
DROP POLICY IF EXISTS sub_v2_write_upd ON public.recitation_entries;
DROP POLICY IF EXISTS sub_v2_write_del ON public.recitation_entries;
DROP POLICY IF EXISTS sub_v2_write_ins ON public.students;
DROP POLICY IF EXISTS sub_v2_write_upd ON public.students;
DROP POLICY IF EXISTS sub_v2_write_del ON public.students;

DROP FUNCTION IF EXISTS public.sub_v2_anonymize_account_pii(uuid, text);
DROP FUNCTION IF EXISTS public.sub_v2_record_receipt_verification(uuid, text, text, integer);

COMMIT;
