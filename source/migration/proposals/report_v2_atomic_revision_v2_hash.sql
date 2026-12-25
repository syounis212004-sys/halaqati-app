-- Replace only the disabled V2 RPC: hash the already-built atomic JSON and small metadata separately.
-- The old enabled gate and ACL remain unchanged; do not enable in production from this migration.
begin;
set local lock_timeout='3s';
set local statement_timeout='30s';
create or replace function public.report_v2_atomic_revision(
 p_halaqa uuid,p_from date,p_to date,p_track text,p_kind text,p_revision text default null
) returns jsonb language sql stable security invoker set search_path='' set timezone='UTC'
begin atomic
with cfg as materialized (
 select public.report_v2_atomic_revision_enabled() as enabled,
 coalesce((public.report_v2_source_capabilities()->>'atomicSourcesEnabled')::boolean,false) as atomic_enabled
), actor as materialized (
 select p.id,p.role::text as role
 from public.profiles p cross join cfg
 where cfg.enabled and cfg.atomic_enabled and current_user='authenticated'
 and p.id=(select auth.uid()) and p.active and not p.frozen and p.approval_status='approved'
 and p.role::text in ('admin','supervisor','teacher')
 and p_halaqa is not null and p_from is not null and p_to is not null
 and case when isfinite(p_from) and isfinite(p_to) then p_to-p_from between 0 and 366 else false end
 and p_track in ('all','general_hifz','tathbit')
 and p_kind in ('all','tasmee','sard','review','test','tajweed','tilawah','lesson','other')
 and (p_revision is null or p_revision ~ '^[0-9a-f]{64}$')
), circle as materialized (
 select h.id,h.name,h.center_id,
 case when length(h.logo_path)<=300000 then h.logo_path end as logo_path
 from public.halaqas h cross join actor a
 where h.id=p_halaqa and h.active and public.can_manage_halaqa(h.id)
), evidence as materialized (
 -- STABLE functions see the same statement snapshot, including underlying RLS.
 select public.report_v2_atomic_session_candidate(h.id,p_from,p_to,p_track,p_kind,null,'session') as data
 from circle h
), roster as materialized (
 select s.id,s.full_name,s.track_code,s.category_id,s.halaqa_id,s.status
 from public.students s join circle h on h.id=s.halaqa_id
 where s.status='active' and (p_track='all' or s.track_code::text=p_track
 or (p_track='general_hifz' and s.track_code::text='sard'))
 order by s.id limit 5001
), categories as (
 select c.id,c.name from public.student_categories c
 where c.id in (select category_id from roster) order by c.id limit 5001
), centers as (
 select c.id,c.name,case when length(c.logo_path)<=300000 then c.logo_path end as logo_path
 from public.centers c join circle h on h.center_id=c.id
), closed_sessions as (
 -- Exact Emerald scope ordering and semantics, reuse the already authorized session list.
 select (j->>'sessionId')::uuid as id,(j->>'date')::date as session_date,
 p_halaqa as halaqa_id,j->>'status' as status,j->>'kind' as session_type
 from evidence e cross join lateral jsonb_array_elements(
 case when e.data->>'status'='diagnostic' then e.data->'sessions' else '[]'::jsonb end) j
 where j->>'status'='closed'
), metadata as materialized (
 select jsonb_build_object(
 'circle',coalesce((select jsonb_agg(to_jsonb(h) order by h.id) from circle h),'[]'::jsonb),
 'centers',coalesce((select jsonb_agg(to_jsonb(c) order by c.id) from centers c),'[]'::jsonb),
 'roster',coalesce((select jsonb_agg(to_jsonb(r) order by r.id) from roster r),'[]'::jsonb),
 'categories',coalesce((select jsonb_agg(to_jsonb(c) order by c.id) from categories c),'[]'::jsonb),
 'sessions',coalesce((select jsonb_agg(to_jsonb(s) order by s.id) from closed_sessions s),'[]'::jsonb)) as data
 where (select count(*) from roster)<=5000 and (select count(*) from closed_sessions)<=5000
), parts as materialized (
 select e.data as atomic_data,m.data as metadata_data,
        convert_to(e.data::text,'UTF8') as atomic_bytes,
        convert_to(m.data::text,'UTF8') as metadata_bytes
 from evidence e cross join metadata m where e.data->>'status'='diagnostic'
), proof as materialized (
 select a.role,p.atomic_data,p.metadata_data,
 encode(sha256(convert_to(jsonb_build_array('atomic-report-v2-parts-1',
 a.id,a.role,p_halaqa,p_from,p_to,p_track,p_kind,
 encode(sha256(p.atomic_bytes),'hex'),encode(sha256(p.metadata_bytes),'hex'))::text,'UTF8')),'hex') as revision
 from parts p cross join actor a
 where octet_length(p.atomic_bytes)+octet_length(p.metadata_bytes)<=7899000
)
select case
 when not cfg.enabled or not cfg.atomic_enabled then jsonb_build_object('schemaVersion',2,'status','unsupported')
 when not exists(select 1 from circle) then jsonb_build_object('schemaVersion',2,'status','denied')
 when not exists(select 1 from proof) then jsonb_build_object('schemaVersion',2,'status','unavailable')
 else (select jsonb_build_object('schemaVersion',2,
 'status',case when p_revision is null then 'snapshot' when p_revision=pr.revision then 'match' else 'changed' end,
 'role',pr.role,'revision',pr.revision,'snapshot',case when p_revision is null then pr.metadata_data||jsonb_build_object('atomic',pr.atomic_data) else null end)
 from proof pr)
 end from cfg;
end;
revoke all on function public.report_v2_atomic_revision(uuid,date,date,text,text,text) from public,anon,authenticated,service_role;
grant execute on function public.report_v2_atomic_revision(uuid,date,date,text,text,text) to authenticated;
commit;
