-- Report Studio core revision, phase 1. Read-only, RLS-invoker, disabled until parity/staging review.
-- No table writes, trigger, service-role access, or production data migration.
begin;
set local lock_timeout = '3s';
set local statement_timeout = '30s';

create function public.report_v2_core_revision_enabled()
returns boolean language sql stable security invoker set search_path = ''
as $$ select false $$;
revoke all on function public.report_v2_core_revision_enabled() from public, anon, authenticated, service_role;
grant execute on function public.report_v2_core_revision_enabled() to authenticated;

create function public.report_v2_core_revision(
    p_halaqa uuid, p_from date, p_to date, p_revision text default null
) returns jsonb
language sql stable security invoker
set search_path = ''
set timezone = 'UTC'
begin atomic
with configuration as materialized (
    select public.report_v2_core_revision_enabled() as enabled,
           coalesce((public.report_v2_source_capabilities()->>'atomicSourcesEnabled')::boolean, true) as atomic_enabled
), actor as materialized (
    select p.id, p.role::text as role
    from public.profiles p cross join configuration cfg
    where cfg.enabled and not cfg.atomic_enabled
      and current_user = 'authenticated' and p.id = (select auth.uid())
      and p.active is true and p.frozen is false and p.approval_status = 'approved'
      and p.role::text in ('admin','supervisor','teacher')
      and p_halaqa is not null and p_from is not null and p_to is not null
      and p_to >= p_from and p_to - p_from <= 366
      and (p_revision is null or p_revision ~ '^[0-9a-f]{64}$')
), circle as materialized (
    select h.id,h.name,h.center_id,
           case when length(h.logo_path)<=300000 then h.logo_path end as logo_path
    from public.halaqas h join actor a on true
    where h.id = p_halaqa and h.active is true
), roster as materialized (
    select s.id,s.full_name,s.track_code,s.category_id,s.halaqa_id,s.status
    from public.students s join circle h on h.id=s.halaqa_id
    where s.status='active' order by s.id limit 5001
), categories as materialized (
    select c.id,c.name from public.student_categories c
    where c.id in (select r.category_id from roster r)
    order by c.id limit 5001
), centers as materialized (
    select c.id,c.name,case when length(c.logo_path)<=300000 then c.logo_path end as logo_path
    from public.centers c join circle h on h.center_id=c.id
), sessions as materialized (
    select s.id,s.session_date,s.halaqa_id,s.status,s.session_type
    from public.sessions s join circle h on h.id=s.halaqa_id
    where s.session_date between p_from and p_to and s.status<>'cancelled'
    order by s.id limit 5001
), attendance as materialized (
    select a.id,a.student_id,a.session_id,a.status,
           jsonb_build_object('full_name',u.full_name,'track_code',u.track_code) as students,
           jsonb_build_object('session_date',s.session_date,'halaqa_id',s.halaqa_id,'status',s.status,'session_type',s.session_type) as sessions
    from public.attendance_records a join sessions s on s.id=a.session_id
    join public.students u on u.id=a.student_id
    order by a.id limit 5001
), recitations as materialized (
    select r.id,r.student_id,r.session_id,r.activity_type,r.start_surah,r.start_ayah,
           r.end_surah,r.end_ayah,r.start_page,r.end_page,r.pages_count,r.mistakes,r.prompts,
           r.safety_percentage,r.points,r.evaluation,r.scoring_version,r.created_at,r.teacher_note,
           jsonb_build_object('full_name',u.full_name,'track_code',u.track_code) as students,
           jsonb_build_object('session_date',s.session_date,'halaqa_id',s.halaqa_id,'status',s.status,'session_type',s.session_type) as sessions
    from public.recitation_entries r join sessions s on s.id=r.session_id
    join public.students u on u.id=r.student_id
    order by r.id limit 5001
), bounds as (
    select (select count(*) from roster)<=5000
       and (select count(*) from categories)<=5000
       and (select count(*) from sessions)<=5000
       and (select count(*) from attendance)+(select count(*) from recitations)<=5000 as ok
), payload as materialized (
    select jsonb_build_object(
        'circle',coalesce((select jsonb_agg(to_jsonb(h) order by h.id) from circle h),'[]'::jsonb),
        'centers',coalesce((select jsonb_agg(to_jsonb(c) order by c.id) from centers c),'[]'::jsonb),
        'roster',coalesce((select jsonb_agg(to_jsonb(r) order by r.id) from roster r),'[]'::jsonb),
        'categories',coalesce((select jsonb_agg(to_jsonb(c) order by c.id) from categories c),'[]'::jsonb),
        'sessions',coalesce((select jsonb_agg(to_jsonb(s) order by s.id) from sessions s where s.status='closed'),'[]'::jsonb),
        'attendance',coalesce((select jsonb_agg(to_jsonb(a) order by a.id) from attendance a),'[]'::jsonb),
        'recitations',coalesce((select jsonb_agg(to_jsonb(r) order by r.id) from recitations r),'[]'::jsonb)
    ) as snapshot
    from bounds where ok and exists(select 1 from circle)
), proof as materialized (
    select a.role,p.snapshot,
        encode(sha256(convert_to(jsonb_build_array('core-report-v1',a.id,a.role,p_halaqa,p_from,p_to,p.snapshot)::text,'UTF8')),'hex') as revision
    from payload p cross join actor a
    where octet_length(p.snapshot::text)<=8000000
)
select case
    when not cfg.enabled or cfg.atomic_enabled then jsonb_build_object('schemaVersion',1,'status','unsupported')
    when not exists(select 1 from circle) then jsonb_build_object('schemaVersion',1,'status','denied')
    when not exists(select 1 from proof) then jsonb_build_object('schemaVersion',1,'status','unsupported')
    else (select jsonb_build_object('schemaVersion',1,
        'status',case when p_revision is null then 'snapshot' when p_revision=pr.revision then 'match' else 'changed' end,
        'role',pr.role,
        'revision',pr.revision,
        'snapshot',case when p_revision is null then pr.snapshot else null end) from proof pr)
end from configuration cfg;
end;
revoke all on function public.report_v2_core_revision(uuid,date,date,text) from public, anon, authenticated, service_role;
grant execute on function public.report_v2_core_revision(uuid,date,date,text) to authenticated;
commit;
