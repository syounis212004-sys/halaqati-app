-- Run in a disposable database after loading the same migration and the fixture schema.
-- See v29134 plan for actual-role verification; no user data belongs in CI.
\set ON_ERROR_STOP on
do $fixture$ begin
 if not exists(select 1 from pg_roles where rolname='anon') then create role anon; end if;
 if not exists(select 1 from pg_roles where rolname='authenticated') then create role authenticated; end if;
end $fixture$;
create schema auth;
create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid $$;
create function public.rc_change_head() returns bigint language sql stable as $$ select case when auth.uid() is null then -1 else 1 end::bigint $$;
grant usage on schema auth to authenticated;
create table public.sessions(id uuid primary key,session_date date,status text,owner uuid);
create table public.recitation_entries(id uuid primary key,session_id uuid,student_id uuid,phase_id uuid,plan_id uuid,activity_type text,input_method text,start_surah int,start_ayah int,end_surah int,end_ayah int,start_page int,end_page int,pages_count numeric,evaluation text,mistakes int,prompts int,selection_data jsonb,created_at timestamptz,safety_percentage numeric,owner uuid);
alter table public.sessions enable row level security;
alter table public.recitation_entries enable row level security;
create policy visible_sessions on public.sessions for select to authenticated using(owner=auth.uid());
create policy visible_recitations on public.recitation_entries for select to authenticated using(owner=auth.uid());
grant select on public.sessions,public.recitation_entries to authenticated;
\ir ../manual/v29134_mobile_delta.sql
insert into sessions values ('00000000-0000-0000-0000-000000000011','2026-12-01','closed','00000000-0000-0000-0000-000000000001'),('00000000-0000-0000-0000-000000000012','2026-12-01','closed','00000000-0000-0000-0000-000000000002');
insert into recitation_entries(id,session_id,student_id,pages_count,created_at,owner) values ('00000000-0000-0000-0000-000000000021','00000000-0000-0000-0000-000000000011','00000000-0000-0000-0000-000000000031',1,now(),'00000000-0000-0000-0000-000000000001'),('00000000-0000-0000-0000-000000000022','00000000-0000-0000-0000-000000000012','00000000-0000-0000-0000-000000000032',2,now(),'00000000-0000-0000-0000-000000000002');
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare r jsonb; m jsonb; begin
 r:=public.rc_mobile_delta_v1('plan_recitations','{}','2026-12-01','2026-12-31');
 if (r->>'count')::int<>1 or jsonb_array_length(r->'upserts')<>1 then raise exception 'RLS/bootstrap failure'; end if;
 if r::text like '%00000000-0000-0000-0000-000000000022%' then raise exception 'hidden row exposed'; end if;
 m:=jsonb_build_object(r->'upserts'->0->>'id',r->'upserts'->0->>'version');
 perform set_config('test.manifest',m::text,false);
 r:=public.rc_mobile_delta_v1('plan_recitations',m,'2026-12-01','2026-12-31');
 if jsonb_array_length(r->'upserts')<>0 or jsonb_array_length(r->'deletes')<>0 then raise exception 'unchanged payload transferred'; end if;
end $$;
reset role;
update recitation_entries set pages_count=3 where id='00000000-0000-0000-0000-000000000021';
set role authenticated;
do $$ declare r jsonb; begin
 r:=public.rc_mobile_delta_v1('plan_recitations',current_setting('test.manifest')::jsonb,'2026-12-01','2026-12-31');
 if jsonb_array_length(r->'upserts')<>1 or (r->'upserts'->0->'row'->>'pages_count')::numeric<>3 then raise exception 'edit missed'; end if;
 perform set_config('test.manifest',jsonb_build_object(r->'upserts'->0->>'id',r->'upserts'->0->>'version')::text,false);
end $$;
reset role;
update sessions set status='cancelled' where id='00000000-0000-0000-0000-000000000011';
set role authenticated;
do $$ declare r jsonb; begin
 r:=public.rc_mobile_delta_v1('plan_recitations',current_setting('test.manifest')::jsonb,'2026-12-01','2026-12-31');
 if jsonb_array_length(r->'upserts')<>1 or r->'upserts'->0->'row'->'sessions'->>'status'<>'cancelled' then raise exception 'session edit missed'; end if;
end $$;
reset role;
update recitation_entries set owner='00000000-0000-0000-0000-000000000002' where id='00000000-0000-0000-0000-000000000021';
set role authenticated;
do $$ declare r jsonb; begin
 r:=public.rc_mobile_delta_v1('plan_recitations',current_setting('test.manifest')::jsonb,'2026-12-01','2026-12-31');
 if (r->>'count')::int<>0 or jsonb_array_length(r->'upserts')<>0 or r->'deletes'<>jsonb_build_array('00000000-0000-0000-0000-000000000021') then raise exception 'permission loss missed'; end if;
end $$;
reset role;
update recitation_entries set owner='00000000-0000-0000-0000-000000000001' where id='00000000-0000-0000-0000-000000000021';
delete from recitation_entries where id='00000000-0000-0000-0000-000000000021';
set role authenticated;
do $fixture$ declare r jsonb; begin
 r:=public.rc_mobile_delta_v1('plan_recitations',current_setting('test.manifest')::jsonb,'2026-12-01','2026-12-31');
 if (r->>'count')::int<>0 or jsonb_array_length(r->'deletes')<>1 then raise exception 'delete missed'; end if;
end $fixture$;
reset role;
select 'mobile delta fixture passed' result;
