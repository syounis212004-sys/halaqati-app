-- REVIEW PROPOSAL ONLY. Do not deploy until reviewed against the actual scoped schema.
-- Source evidence is one statement snapshot of RLS-visible recorded rows, NOT a roster,
-- completeness proof, signed export receipt, reusable authorization, or permission lease.
-- Re-read under the current authenticated actor each time; never trust a client digest.
create or replace function public.report_v2_recorded_attendance_evidence(
    p_halaqa uuid, p_from date, p_to date
)
returns jsonb language sql stable security invoker set search_path=''
as $evidence$
with authorized as materialized (
    select p.id as actor_id, p.role::text as actor_role
    from public.profiles p
    join public.halaqas h on h.id=p_halaqa and h.active
    where p.id=auth.uid() and p.active and not p.frozen
      and p.approval_status='approved'
      and p.role::text in ('admin','supervisor','teacher')
      and public."current_role"()::text=p.role::text
      and public.can_manage_halaqa(p_halaqa)
      and p_from is not null and p_to is not null
      and pg_catalog.isfinite(p_from) and pg_catalog.isfinite(p_to)
      and p_to>=p_from and (p_to-p_from)<=365
), recorded as materialized (
    select a.id as record_id, a.student_id, st.full_name as student_name,
           s.id as session_id, s.session_date, s.status::text as session_status,
           a.status::text as status
    from authorized actor
    join public.sessions s on s.halaqa_id=p_halaqa
      and s.session_date between p_from and p_to and s.status::text<>'cancelled'
    join public.attendance_records a on a.session_id=s.id
    left join public.students st on st.id=a.student_id
    order by a.id asc
    limit 1001
), aggregated as (
    select count(*) as row_count,
           count(*) filter (where student_id is null or student_name is null
             or pg_catalog.btrim(student_name)='' or status is null
             or status not in ('present','late','absent','excused')) as invalid_count,
           coalesce(jsonb_agg(to_jsonb(recorded) order by record_id),'[]'::jsonb) as rows
    from recorded
), bound_evidence as (
    select jsonb_build_object(
        'schema_version',1,'official',false,'scope','recorded_visible_rows_only',
        'actor_id',actor.actor_id,'actor_role',actor.actor_role,
        'halaqa_id',p_halaqa,'from',p_from,'to',p_to,
        'row_count',a.row_count,'rows',a.rows
    ) as body
    from authorized actor cross join aggregated a
    where a.row_count<=1000 and a.invalid_count=0
)
select body || jsonb_build_object('evidence_digest',
    pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(body::text,'UTF8')),'hex'))
from bound_evidence
$evidence$;

revoke all on function public.report_v2_recorded_attendance_evidence(uuid,date,date) from public, anon;
grant execute on function public.report_v2_recorded_attendance_evidence(uuid,date,date) to authenticated;
