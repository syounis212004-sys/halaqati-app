-- Exact SQL function under test; synthetic line geometry mirrors Kotlin fixture.
\set ON_ERROR_STOP on
create schema halaqati_awards_private;
create table public.smart_plans(id uuid primary key, settings jsonb, quality_gate_enabled boolean);
create table public.smart_plan_phases(id uuid primary key, settings jsonb);
create table public.sessions(id uuid primary key, halaqa_id uuid, session_date date, status text);
create table public.recitation_entries(id uuid primary key, session_id uuid, student_id uuid,
 activity_type text,start_surah integer,start_ayah integer,end_surah integer,end_ayah integer,
 pages_count numeric,evaluation text,mistakes integer,prompts integer,plan_id uuid,phase_id uuid,
 selection_data jsonb,created_at timestamptz);
create table public.smart_plan_events(student_id uuid,plan_id uuid,phase_id uuid,event_date date,event_type text);
create table halaqati_awards_private.qcf_ayah_layout(surah int,ayah int,page int,first_line int,last_line int);
create function halaqati_awards_private.route_position(s integer,a integer,route text)
returns integer language sql immutable set search_path='' as $$
 select (case when route='reverse_surahs_forward_ayahs' then 200-s else s end)*1000+a
$$;
create function halaqati_awards_private.range_keys(a integer,b integer,route text)
returns integer[] language sql stable set search_path='' as $$
 select coalesce(array_agg(distinct ((q.page-1)*15+l)),'{}'::integer[])
 from halaqati_awards_private.qcf_ayah_layout q cross join lateral generate_series(q.first_line,q.last_line) l
 where halaqati_awards_private.route_position(q.surah,q.ayah,route) between a and b
$$;
insert into halaqati_awards_private.qcf_ayah_layout select 2,g,1,g,g from generate_series(1,15) g;
\ir ../proposals/v29130_range_anchor_parity.sql
insert into public.smart_plans values('00000000-0000-0000-0000-000000000001','{"route_direction":"forward_surahs_forward_ayahs","sard_route_direction":"forward_surahs_forward_ayahs"}',true);
insert into public.sessions
select ('00000000-0000-0000-0000-'||lpad(g::text,12,'0'))::uuid,'00000000-0000-0000-0000-000000000002',date '2026-11-01'+g-1,'closed' from generate_series(1,5) g;
insert into public.recitation_entries
select ('00000000-0000-0000-0000-'||lpad((n+off)::text,12,'0'))::uuid,
 ('00000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid,
 '00000000-0000-0000-0000-000000000003',activity,2,first_ayah,2,last_ayah,1,evaluation,0,0,
 '00000000-0000-0000-0000-000000000001',null,'{}',date '2026-11-01'+n-1
 from (values (1,1,3,'repeat'),(2,5,6,'excellent'),(3,1,2,'excellent'),(4,10,15,'excellent'),(5,10,15,'excellent')) v(n,first_ayah,last_ayah,evaluation)
 cross join (values ('new_hifz',10),('sard',20)) kinds(activity,off);
do $$ declare k text; v numeric; begin
 foreach k in array array['hifz','sard'] loop
  v:=halaqati_awards_private.covered_lines('00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000001',null,k,date '2026-11-01',date '2026-11-30');
  if v is null or abs(v-11::numeric/15)>0.00001 then raise exception 'first accepted anchor regression: % %',k,v; end if;
 end loop;
end $$;
insert into public.smart_plan_events values('00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000001',null,date '2026-11-05','manual_credit');
do $$ begin
 if halaqati_awards_private.covered_lines('00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000001',null,'hifz',date '2026-11-01',date '2026-11-30') is not null then raise exception 'manual adjustment silently ignored'; end if;
end $$;
select 'v29130 range anchor parity fixture passed' as result;
