-- Disable only the new API; do not undo a completed retirement or delete its audit history.
-- REVIEW/STAGING ONLY; restore associations only through a separately reviewed data repair.
begin;
drop function if exists public.rc_retire_association_v1(uuid);
drop function if exists halaqati_lifecycle_private.retire_association_for_owner(uuid);
revoke usage on schema halaqati_lifecycle_private from authenticated;
commit;
