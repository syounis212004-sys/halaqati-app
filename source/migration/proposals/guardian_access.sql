-- Review only. PostgREST Data API, including security-definer RPCs.
-- Preserve pending/setup and frozen status reads under existing RLS.
begin;
create or replace function public.require_live_account() returns void
language plpgsql security definer set search_path = pg_catalog as $$
begin
 if auth.uid() is null then return; end if;
 if not exists (
    select 1 from auth.users u join public.profiles p on p.id=u.id
    where u.id=auth.uid() and u.deleted_at is null
      and (u.banned_until is null or u.banned_until <= now()) and p.active is true
      and exists (select from auth.sessions s where s.user_id=u.id and s.id=(auth.jwt()->>'session_id')::uuid)
 ) then raise exception 'account unavailable' using errcode='HA401'; end if;
end $$;
revoke all on function public.require_live_account() from public;
grant execute on function public.require_live_account() to authenticated, anon, service_role;
do $$begin
 if exists(select from pg_db_role_setting,unnest(setconfig) c
           where setrole='authenticator'::regrole and c like 'pgrst.db_pre_request=%'
             and c <> 'pgrst.db_pre_request=public.require_live_account')
 then raise exception 'Compose existing pre-request hook before installing'; end if;
end$$;
alter role authenticator set pgrst.db_pre_request='public.require_live_account';
notify pgrst,'reload config';
commit;
-- Rollback only if this is still the installed hook:
-- alter role authenticator reset pgrst.db_pre_request;
-- notify pgrst,'reload config';
-- Drop public.require_live_account() after API reload.
