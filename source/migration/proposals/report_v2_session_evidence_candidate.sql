-- REVIEW-ONLY candidate, NOT a production migration or official snapshot.
-- One statement reads only scoped session evidence. RLS remains active.
-- Historical roster/expected sessions, filter semantics, permission epochs and all-family
-- dependencies are unresolved; this envelope is diagnostic-only, never an export receipt.
begin;
create function public.report_v2_session_evidence_candidate(p_halaqa uuid,p_from date,p_to date)
returns jsonb
language sql stable security invoker
set search_path = ''
as $body$
with valid as materialized (
  select p_halaqa is not null and p_from is not null and p_to is not null
    and isfinite(p_from) and isfinite(p_to)
    and p_from<=p_to and
    case when isfinite(p_from) and isfinite(p_to) then p_to-p_from<=366 else false end as ok
),
allowed as materialized (
  select h.id
  from public.halaqas h
  where (select ok from valid) is true
    and h.id=p_halaqa
    and auth.uid() is not null
    and public."current_role"()::text in ('admin','supervisor','teacher')
    and public.can_manage_halaqa(h.id)
    and public.assoc_ok(h.association_id)
),
sessions as materialized (
  select s.id,s.session_date,s.session_type::text as kind,s.status
  from public.sessions s join allowed a on a.id=s.halaqa_id
  where s.session_date between p_from and p_to
  order by s.session_date,s.id limit 10001
),
attendance as materialized (
  select a.id,a.session_id,a.student_id,a.status::text as status
  from public.attendance_records a join sessions s on s.id=a.session_id
  order by a.id limit 10001
),
secondary_memberships as materialized (
  -- Current record of an explicitly dated secondary membership. The current
  -- status is not its historical status, and neither proves session obligation.
  select m.id,m.student_id,m.joined_at,m.ended_at,m.status,m.membership_type
  from public.student_halaqa_memberships m join allowed a on a.id=m.halaqa_id
  where m.joined_at<=p_to and (m.ended_at is null or m.ended_at>=p_from)
  order by m.id limit 10001
),
links as materialized (
  select r.id,r.session_id,r.student_id
  from public.recitation_entries r join sessions s on s.id=r.session_id
  order by r.id limit 10001
)
select case
  when (select ok from valid) is not true then jsonb_build_object('status','invalid_request','official',false)
  when not exists(select 1 from allowed) then jsonb_build_object('status','denied','official',false)
  when (select count(*) from sessions)>10000 or (select count(*) from attendance)>10000
      or (select count(*) from links)>10000 or (select count(*) from secondary_memberships)>10000 then jsonb_build_object('status','limit_exceeded','official',false)
  else jsonb_build_object(
    'status','diagnostic','official',false,'readMethod','single_statement',
    'scopeId',p_halaqa,'from',p_from,'to',p_to,
    'sessions',coalesce((select jsonb_agg(jsonb_build_object('sessionId',id,'date',session_date,'kind',kind,'status',status) order by session_date,id) from sessions),'[]'::jsonb),
    'attendance',coalesce((select jsonb_agg(jsonb_build_object('recordId',id,'sessionId',session_id,'studentId',student_id,'status',status) order by id) from attendance),'[]'::jsonb),
    'recitationLinks',coalesce((select jsonb_agg(jsonb_build_object('recordId',id,'sessionId',session_id,'studentId',student_id) order by id) from links),'[]'::jsonb),
    'secondaryMemberships',coalesce((select jsonb_agg(jsonb_build_object('membershipId',id,'studentId',student_id,'joinedAt',joined_at,'endedAt',ended_at,'currentStatus',status,'membershipType',membership_type) order by id) from secondary_memberships),'[]'::jsonb),
    'blockers',jsonb_build_array('HISTORICAL_ROSTER_UNPROVEN','PERMISSION_EPOCH_UNPROVEN','NOT_FULL_REPORT_SNAPSHOT')
  )
end
$body$;
revoke all on function public.report_v2_session_evidence_candidate(uuid,date,date) from public,anon,authenticated;
grant execute on function public.report_v2_session_evidence_candidate(uuid,date,date) to authenticated;
commit;
