\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Fixture only'; end if;
end $$;
alter table public.notifications add column push_error text;
create table public.user_devices(
 id uuid primary key default gen_random_uuid(),user_id uuid not null references public.profiles(id) on delete cascade,
 push_token text not null unique,active boolean not null default true,registration_type text not null default 'token',
 last_seen_at timestamptz not null default now(),updated_at timestamptz not null default now()
);
create table public.notification_preferences(user_id uuid primary key references public.profiles(id) on delete cascade,push_enabled boolean not null default true,announcements boolean not null default true);
create schema net;
create table net.fixture_requests(id bigint generated always as identity primary key,url text,body jsonb,headers jsonb);
-- No network in the fixture: only capture the exact request.
create function net.http_post(url text,body jsonb default '{}',params jsonb default '{}',headers jsonb default '{}',timeout_milliseconds integer default 5000) returns bigint
language sql as $$ insert into net.fixture_requests(url,body,headers) values(url,body,headers) returning id $$;
create schema cron;
create table cron.job(jobid bigint generated always as identity primary key,jobname text unique,schedule text,command text,active boolean default true);
create function cron.schedule(job_name text,schedule text,command text) returns bigint language sql as $$
 insert into cron.job(jobname,schedule,command) values(job_name,schedule,command)
 on conflict(jobname) do update set schedule=excluded.schedule,command=excluded.command returning jobid
$$;
