-- Exact SQL function under test; synthetic line geometry mirrors Kotlin fixture.
\set ON_ERROR_STOP on
create schema halaqati_awards_private;
create role anon;
create role authenticated;
create table public.smart_plans(id uuid primary key, settings jsonb, quality_gate_enabled boolean);
create table public.smart_plan_phases(id uuid primary key, settings jsonb);
create table public.sessions(id uuid primary key, halaqa_id uuid, session_date date, status text);
create table public.recitation_entries(id uuid primary key, session_id uuid, student_id uuid,
 activity_type text,start_surah integer,start_ayah integer,end_surah integer,end_ayah integer,
 pages_count numeric,evaluation text,mistakes integer,prompts integer,plan_id uuid,phase_id uuid,
 selection_data jsonb,created_at timestamptz,input_method text default 'ayahs');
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

-- A verified archive must remain the source even when current phase rows are absent.
alter table public.smart_plans add column student_id uuid, add column halaqa_id uuid, add column scope_type text,
 add column plan_type text, add column legacy boolean, add column period_month date,
 add column start_date date, add column end_date date, add column status text,
 add column frozen_at timestamptz, add column frozen_summary jsonb, add column target_pages numeric;
alter table public.smart_plan_phases add column plan_id uuid, add column phase_type text, add column status text,
 add column start_date date, add column end_date date, add column target_pages numeric;
create table public.smart_plan_phase_states(phase_id uuid,student_id uuid,status text,
 frozen_target_pages numeric,target_pages_override numeric,frozen_completed_pages numeric,
 start_date_override date,end_date_override date);
create table public.smart_plan_month_archives(student_id uuid,source_plan_id uuid,halaqa_id uuid,period_month date,
 plan_type text,target_pages numeric,done_pages numeric,sard_target_pages numeric,sard_done_pages numeric,snapshot jsonb);
\ir ../proposals/v29130_month_invariants.sql
\ir ../proposals/v29130_frozen_awards_integration.sql
insert into public.smart_plan_month_archives values
 ('00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000002','2026-11-01','hifz',50,60,25,20,'{"verification":"v29130_verified"}'),
 ('00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000009','00000000-0000-0000-0000-000000000002','2026-10-01','tathbit',100,110,0,0,'{"verification":"v29130_verified"}');
do $$ begin
 if halaqati_awards_private.frozen_phase_percent('00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000002','2026-11-01','hifz') is distinct from 120::numeric then raise exception 'archive hifz not used'; end if;
 if halaqati_awards_private.frozen_phase_percent('00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000002','2026-11-01','sard') is distinct from 80::numeric then raise exception 'archive sard not used'; end if;
 if halaqati_awards_private.frozen_tathbit_percent('00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000002','2026-10-01') is distinct from 110::numeric then raise exception 'archive tathbit not used'; end if;
end $$;
insert into public.smart_plan_month_archives select student_id,'00000000-0000-0000-0000-000000000008',halaqa_id,period_month,plan_type,target_pages,done_pages,sard_target_pages,sard_done_pages,snapshot from public.smart_plan_month_archives where plan_type='hifz';
do $$ begin
 if halaqati_awards_private.frozen_phase_percent('00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000002','2026-11-01','hifz') is not null then raise exception 'ambiguous archive silently chosen'; end if;
end $$;
select 'v29130 frozen awards integration fixture passed' as result;

-- Single forward Juz/Pages record must have verified keys before changing traversal.
insert into halaqati_awards_private.qcf_ayah_layout values(3,1,2,1,1),(3,2,2,2,2),(3,3,2,3,3);
do $$ declare pos int[]; begin
 pos:=halaqati_awards_private.v29130_normalized_positions(2,14,3,2,'reverse_surahs_forward_ayahs','pages',
 '{"quran_traversal_direction":"PAGE_ORDER_FORWARD","qcf_line_keys":["1:14","1:15","2:1","2:2"]}');
 if pos is distinct from array[197001,198015] then raise exception 'structured range normalization failed: %',pos; end if;
 if halaqati_awards_private.v29130_normalized_positions(2,14,3,2,'reverse_surahs_forward_ayahs','pages',
 '{"quran_traversal_direction":"PAGE_ORDER_FORWARD","qcf_line_keys":["1:14","2:1"]}') is not null then raise exception 'incomplete evidence accepted'; end if;
end $$;
