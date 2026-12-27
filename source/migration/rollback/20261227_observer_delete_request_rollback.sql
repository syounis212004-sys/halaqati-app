-- Rollback for 20261227_observer_delete_request.sql
-- Removes only the RPC function; does not restore previously deleted observer_requests rows.

begin;

drop function if exists public.rc_observer_delete_request(uuid);

notify pgrst, 'reload schema';

commit;
