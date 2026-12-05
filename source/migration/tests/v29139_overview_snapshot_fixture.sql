\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Fixture only'; end if;
 if not exists(select 1 from pg_roles where rolname='service_role') then create role service_role; end if;
end $$;
-- The production JWT contains a signed session_id; the isolated test uses explicit synthetic claims.
create function auth.jwt() returns jsonb language sql stable as $$
 select jsonb_build_object('session_id',coalesce(nullif(current_setting('test.session_id',true),''),'12345678-0000-0000-0000-000000000001'))
$$;
