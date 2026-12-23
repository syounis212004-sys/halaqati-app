-- Disposable, empty PostgreSQL only. Synthetic JWT subject and lifecycle.
create role authenticated;
create role anon;
create role authenticator;
create schema auth;
create function auth.uid() returns uuid language sql as $$select current_setting('test.uid')::uuid$$;
create table auth.users(id uuid primary key,deleted_at timestamptz,banned_until timestamptz);
create table public.profiles(id uuid primary key,active boolean,frozen boolean,approval_status text);
set test.uid='00000000-0000-0000-0000-000000000001';
insert into auth.users values(auth.uid());
insert into profiles values(auth.uid(),true,false,'approved');
