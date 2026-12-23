-- Disposable, empty PostgreSQL only. Synthetic JWT subject and lifecycle.
create role authenticated;
create role anon;
create role service_role;
create role authenticator;
create schema auth;
create function auth.uid() returns uuid language sql as $$select current_setting('test.uid')::uuid$$;
create function auth.jwt() returns jsonb language sql as $$select jsonb_build_object('session_id',current_setting('test.uid'))$$;
create table auth.sessions(id uuid primary key,user_id uuid);
create table auth.users(id uuid primary key,deleted_at timestamptz,banned_until timestamptz);
create table public.profiles(id uuid primary key,active boolean,frozen boolean,approval_status text);
set test.uid='00000000-0000-0000-0000-000000000001';
insert into auth.users values(auth.uid());
insert into profiles values(auth.uid(),true,false,'approved');
insert into auth.sessions values(auth.uid(),auth.uid());
