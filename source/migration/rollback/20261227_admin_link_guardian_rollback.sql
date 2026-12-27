-- Rollback for 20261227_admin_link_guardian.sql
-- Removes only the RPC function; preserves all existing student_guardians rows.

drop function if exists public.rc_admin_link_guardian(uuid, uuid, text);
