-- REVIEW/STAGING ONLY. v2 runs are isolated from the rc46 historical ledger.
-- Requires monthly_awards_v2_policy.sql. Do not switch production clients until the
-- canonical live plan-progress adapter, historical roster tests and privacy migration pass.
begin;
create table halaqati_awards_private.runs(
 id bigint generated always as identity primary key,
 month date not null check(month=date_trunc('month',month)::date),
 halaqa_id uuid not null references public.halaqas(id) on delete restrict,
 track text not null check(track in ('general_hifz','tathbit','program','improvement','attendance','behavior')),
 policy_version bigint references halaqati_awards_private.policies(version),
 policy jsonb not null,
 status text not null default 'draft' check(status in ('draft','approved')),
 computed_by uuid not null,
 computed_at timestamptz not null default clock_timestamp(),
 approved_by uuid,
 approved_at timestamptz,
 reopen_reason text,
 check ((status='approved')=(approved_at is not null and approved_by is not null))
);
create index awards_run_scope on halaqati_awards_private.runs(month,halaqa_id,track,id desc);
create table halaqati_awards_private.results(
 run_id bigint not null references halaqati_awards_private.runs(id) on delete restrict,
 student_id uuid not null,
 name text not null,
 category_id uuid,
 category_name text,
 metrics jsonb not null,
 absences int,
 grade jsonb not null,
 rank int,
 winner boolean not null default false,
 certificate boolean not null default false,
 primary key(run_id,student_id)
);
create table halaqati_awards_private.review_log(
 id bigint generated always as identity primary key,
 month date not null,
 halaqa_id uuid not null,
 track text not null,
 student_id uuid,
 action text not null check(action in ('exclude','restore','reopen','approve','suggest')),
 reason text not null check(length(btrim(reason)) between 3 and 1000),
 actor uuid not null,
 run_id bigint references halaqati_awards_private.runs(id),
 created_at timestamptz not null default clock_timestamp()
);
create index awards_review_scope on halaqati_awards_private.review_log(month,halaqa_id,track,student_id,id desc);
alter table halaqati_awards_private.runs enable row level security;
alter table halaqati_awards_private.results enable row level security;
alter table halaqati_awards_private.review_log enable row level security;
revoke all on table halaqati_awards_private.runs,halaqati_awards_private.results,halaqati_awards_private.review_log from public,anon,authenticated;

create function halaqati_awards_private.scope_role(p_halaqa uuid) returns text
language plpgsql stable security definer set search_path='' as $$
declare p public.profiles%rowtype;
begin
 select * into p from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved';
 if not found then return null; end if;
 if p.role::text='admin' and halaqati_awards_private.admin_scope(p_halaqa) then return 'admin'; end if;
 if p.role::text='teacher' and exists(select 1 from public.halaqa_teachers where teacher_id=p.id and halaqa_id=p_halaqa) then return 'staff'; end if;
 if p.role::text='supervisor' and exists(select 1 from public.halaqa_supervisors where supervisor_id=p.id and halaqa_id=p_halaqa) then return 'staff'; end if;
 if p.role::text='guardian' and exists(
  select 1 from public.student_guardians g join public.students s on s.id=g.student_id
   where g.guardian_id=p.id and (s.halaqa_id=p_halaqa or exists(
   select 1 from public.student_halaqa_memberships m where m.student_id=s.id and m.halaqa_id=p_halaqa and m.status='active')
   or exists(select 1 from halaqati_awards_private.results r join halaqati_awards_private.runs rr on rr.id=r.run_id
      where r.student_id=s.id and rr.halaqa_id=p_halaqa and rr.status='approved'))
 ) then return 'guardian'; end if;
 if p.role::text='observer' and exists(select 1 from public.donor_halaqas where donor_id=p.id and halaqa_id=p_halaqa and active) then return 'donor'; end if;
 return null;
end $$;

create function halaqati_awards_private.month_key(p_month date) returns date
language plpgsql stable set search_path='' as $$
begin
 if p_month is null or p_month<date '2000-01-01' or p_month>current_date or p_month<>date_trunc('month',p_month)::date then raise exception 'invalid month' using errcode='22023'; end if;
 return p_month;
end $$;
create function halaqati_awards_private.lock_scope(m date,h uuid,t text) returns void
language sql volatile set search_path='' as $$select pg_advisory_xact_lock(hashtextextended('awards-run-v2:'||m::text||':'||h::text||':'||t,0))$$;

-- Conservative canonical adapter: only frozen authoritative results are accepted.
-- Active, ambiguous, partial-month and missing plan coverage stay NULL rather than
-- guessing via a min/max page envelope or stale completion_percent.
create function halaqati_awards_private.frozen_phase_percent(s uuid,h uuid,m date,k text) returns numeric
language sql stable security definer set search_path='' as $$
 with candidate as (
  select coalesce(ps.frozen_target_pages,ps.target_pages_override,ph.target_pages) target,
    ps.frozen_completed_pages done,ps.frozen_target_pages frozen_target,ps.status,
    coalesce(ps.start_date_override,ph.start_date) starts,
    coalesce(ps.end_date_override,ph.end_date) ends,
    sp.id plan_id
  from public.smart_plans sp join public.smart_plan_phases ph on ph.plan_id=sp.id
  left join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=s
  where sp.student_id=s and (sp.halaqa_id=h or sp.halaqa_id is null)
   and sp.scope_type='student' and sp.plan_type='hifz' and coalesce(sp.legacy,false)=false and ph.phase_type=k
   and coalesce(ps.start_date_override,ph.start_date)<(m+interval '1 month')::date
   and coalesce(ps.end_date_override,ph.end_date)>=m
 )
 select case when count(*)=1 and bool_and(status='completed' and done is not null and frozen_target>0 and starts>=m and ends<(m+interval '1 month')::date) and sum(target)>0
 then sum(done)*100/sum(target) end from candidate
$$;
create function halaqati_awards_private.frozen_tathbit_percent(s uuid,h uuid,m date) returns numeric
language sql stable security definer set search_path='' as $$
 select case when count(*)=1 and bool_and(frozen_at is not null and jsonb_typeof(frozen_summary->'completed_pages')='number' and jsonb_typeof(frozen_summary->'target_pages')='number')
 then case when sum(case when jsonb_typeof(frozen_summary->'target_pages')='number' then (frozen_summary->>'target_pages')::numeric end)>0
 then sum(case when jsonb_typeof(frozen_summary->'completed_pages')='number' then (frozen_summary->>'completed_pages')::numeric end)*100/
 sum(case when jsonb_typeof(frozen_summary->'target_pages')='number' then (frozen_summary->>'target_pages')::numeric end) end end
 from public.smart_plans where student_id=s and (halaqa_id=h or halaqa_id is null) and plan_type='tathbit' and period_month=m and coalesce(legacy,false)=false
$$;

-- Metrics are collected from the same scoped sessions, not submitted by a client.
-- Attendance and absence remain NULL when no applicable record exists.
create function halaqati_awards_private.observed_metrics(s uuid,h uuid,m date,t text) returns jsonb
language sql stable security definer set search_path='' as $$
 with days as (select id from public.sessions where halaqa_id=h and session_date>=m
 and session_date<(m+interval '1 month')::date and session_date<=current_date and status='closed'),
 attendance as (
 select count(*) filter(where ar.status::text in ('present','late')) present,
 count(*) filter(where ar.status::text='absent') absent,
 count(*) filter(where ar.status::text in ('present','late','absent','excused')) observed
 from public.attendance_records ar join days d on d.id=ar.session_id where ar.student_id=s
 ),
 behavior as (select avg(case when n.behavior_score between 1 and 5 then n.behavior_score*20.0
  else case n.behavior::text when 'excellent' then 100 when 'good' then 85 when 'normal' then 70 when 'needs_attention' then 40 when 'warning' then 20 end end) v
  from public.student_daily_notes n join days d on d.id=n.session_id where n.student_id=s),
 quality as (select avg(r.safety_percentage) v from public.recitation_entries r join days d on d.id=r.session_id
 where r.student_id=s and r.safety_percentage between 0 and 100 and coalesce(r.evaluation::text,'not_rated')<>'not_rated'
 and (case when t='program' then r.activity_type::text='tilawah' when t='tathbit' then r.activity_type::text in ('tathbit','review_far') else r.activity_type::text in ('new_hifz','hifz','sard','review_near') end)),
 exams as (select avg(score) v from public.student_exams where student_id=s and halaqa_id=h and exam_date>=m and exam_date<(m+interval '1 month')::date and exam_date<=current_date and score between 0 and 100),
 education as (select avg(e.score*20.0) v from public.educational_assessments e join days d on d.id=e.session_id where e.student_id=s and e.metric='general' and e.score between 1 and 5)
 select jsonb_build_object('hifz',case when t='general_hifz' then halaqati_awards_private.frozen_phase_percent(s,h,m,'hifz') end,
 'sard',case when t='general_hifz' then halaqati_awards_private.frozen_phase_percent(s,h,m,'sard') end,
 'tathbit',case when t='tathbit' then halaqati_awards_private.frozen_tathbit_percent(s,h,m) end,
 'attendance',case when attendance.present+attendance.absent>0 then attendance.present*100.0/(attendance.present+attendance.absent) end,
 'absences',case when attendance.observed>0 then attendance.absent end,
 'behavior',behavior.v,'quality',quality.v,'exam',exams.v,'education',education.v)
 from attendance,behavior,quality,exams,education
$$;

create function halaqati_awards_private.read_snapshot(p_month date,p_halaqa uuid,p_track text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare actor_role text; rr halaqati_awards_private.runs%rowtype; m date; rows jsonb;
begin
 m:=halaqati_awards_private.month_key(p_month);
 actor_role:=halaqati_awards_private.scope_role(p_halaqa);
 if actor_role is null then raise exception 'not allowed' using errcode='42501'; end if;
 if p_track not in ('general_hifz','tathbit','program','improvement','attendance','behavior') or p_track is null then raise exception 'invalid track' using errcode='22023'; end if;
 select * into rr from halaqati_awards_private.runs where month=m and halaqa_id=p_halaqa and track=p_track
 and (actor_role in ('admin','staff') or status='approved') order by id desc limit 1;
 if not found then return jsonb_build_object('month',m,'halaqa_id',p_halaqa,'track',p_track,'status','unavailable','rows','[]'::jsonb); end if;
 select coalesce(jsonb_agg(jsonb_build_object('student_id',r.student_id,'name',r.name,'category_id',r.category_id,'category_name',r.category_name,
  'grade',case when actor_role='donor' then jsonb_build_object('score',r.grade->'score','state',r.grade->'state') else r.grade end,
  'metrics',case when actor_role<>'donor' then r.metrics end,'rank',r.rank,'winner',r.winner,'certificate',r.certificate) order by r.category_id,r.rank nulls last,r.name,r.student_id),'[]'::jsonb)
 into rows from halaqati_awards_private.results r where r.run_id=rr.id and
 (actor_role in ('admin','staff') or actor_role='guardian' and exists(select 1 from public.student_guardians g where g.guardian_id=auth.uid() and g.student_id=r.student_id)
  or actor_role='donor' and r.winner);
 return jsonb_build_object('month',m,'halaqa_id',p_halaqa,'track',p_track,'status',rr.status,'run_id',rr.id,
  'policy',rr.policy,'policy_version',rr.policy_version,'computed_at',rr.computed_at,'rows',rows);
end $$;

-- Improvement is the positive score change in percentage points versus the
-- preceding approved month, only with identical underlying policy and category.
create function halaqati_awards_private.improvement_metrics(s uuid,h uuid,m date) returns jsonb
language sql stable security definer set search_path='' as $$
 with current_base as (
 select distinct on (track) * from halaqati_awards_private.runs where month=m and halaqa_id=h and track in ('general_hifz','tathbit','program') order by track,id desc
 ), previous_base as (
 select distinct on (track) * from halaqati_awards_private.runs where month=(m-interval '1 month')::date and halaqa_id=h and status='approved' and track in ('general_hifz','tathbit','program') order by track,id desc
 ), pairs as (
 select (cr.grade->>'score')::numeric-(pr.grade->>'score')::numeric delta,cr.absences,c.track,c.policy
 from current_base c join previous_base p on p.track=c.track and p.policy=c.policy
 join halaqati_awards_private.results cr on cr.run_id=c.id and cr.student_id=s
 join halaqati_awards_private.results pr on pr.run_id=p.id and pr.student_id=s and pr.category_id is not distinct from cr.category_id
 where cr.grade->>'state' in ('eligible','ineligible') and pr.grade->>'state' in ('eligible','ineligible')
 and jsonb_typeof(cr.grade->'score')='number' and jsonb_typeof(pr.grade->'score')='number'
 )
 select jsonb_build_object('improvement',case when count(*)=1 then greatest(0,max(delta)) end,
 'change_points',case when count(*)=1 then max(delta) end,'absences',case when count(*)=1 then max(absences) end,
 'baseline_track',case when count(*)=1 then max(track) end,'baseline_policy',case when count(*)=1 then jsonb_agg(policy)->0 end) from pairs
$$;
create function halaqati_awards_private.compute_core(p_month date,p_halaqa uuid,p_track text,p_expected bigint,p_reopen_reason text,p_actor uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare m date; latest halaqati_awards_private.runs%rowtype; cfg jsonb; v bigint; htype text; row_record record; obs jsonb; g jsonb; ex record;
begin
 m:=halaqati_awards_private.month_key(p_month);
 if p_halaqa is null or not exists(select 1 from public.profiles p join public.halaqas h on h.id=p_halaqa where p.id=p_actor and p.active and not p.frozen and p.approval_status='approved' and p.role::text='admin' and (p.is_platform_owner or p.association_id is not null and p.association_id=h.association_id)) then raise exception 'not allowed' using errcode='42501'; end if;
 if p_track not in ('general_hifz','tathbit','program','improvement','attendance','behavior') or p_track is null then raise exception 'unsupported track' using errcode='22023'; end if;
 select coalesce(halaqa_type,'regular') into htype from public.halaqas where id=p_halaqa;
 if not found or (htype='regular' and p_track='program') or (htype<>'regular' and p_track in ('general_hifz','tathbit')) then raise exception 'track does not match halaqa' using errcode='22023'; end if;
 perform halaqati_awards_private.lock_scope(m,p_halaqa,p_track);
 select * into latest from halaqati_awards_private.runs where month=m and halaqa_id=p_halaqa and track=p_track order by id desc limit 1;
 if latest.id is distinct from p_expected then raise exception 'results changed; reload' using errcode='40001'; end if;
 -- Legacy approved rows are not reinterpreted under new policy.
 if exists(select 1 from public.monthly_award_months where month=m and status='approved') then raise exception 'legacy approved month preserved' using errcode='55000'; end if;
 if latest.status='approved' then
  if p_reopen_reason is null or length(btrim(p_reopen_reason)) not between 3 and 1000 then raise exception 'approved scope requires explicit reopen reason' using errcode='55000'; end if;
 elsif p_reopen_reason is not null then raise exception 'scope is not approved' using errcode='55000'; end if;
 cfg:=halaqati_awards_private.policy_lookup(p_halaqa,p_track);
 if jsonb_typeof(cfg->'policy') is distinct from 'object' then raise exception 'configure policy first' using errcode='22023'; end if;
 insert into halaqati_awards_private.runs(month,halaqa_id,track,policy_version,policy,computed_by,reopen_reason)
 values(m,p_halaqa,p_track,(cfg->>'version')::bigint,cfg->'policy',p_actor,p_reopen_reason) returning id into v;
 if p_reopen_reason is not null then insert into halaqati_awards_private.review_log(month,halaqa_id,track,action,reason,actor,run_id)
 values(m,p_halaqa,p_track,'reopen',btrim(p_reopen_reason),p_actor,v); end if;
 for row_record in
 select s.id,s.full_name,c.id category_id,c.name category_name
 from public.students s left join public.student_categories c on c.id=s.category_id and c.halaqa_id=p_halaqa
 where (s.enrollment_date is null or s.enrollment_date<(m+interval '1 month')::date)
 and (s.withdrawn_at is null or s.withdrawn_at::date>=m)
 and (s.status='active' or s.withdrawn_at is not null and s.withdrawn_at::date>=m)
 and ((htype='regular' and s.halaqa_id=p_halaqa) or (htype<>'regular' and (s.halaqa_id=p_halaqa or exists(
 select 1 from public.student_halaqa_memberships a where a.student_id=s.id and a.halaqa_id=p_halaqa and a.joined_at<(m+interval '1 month')::date and (a.status='active' or a.ended_at is not null) and (a.ended_at is null or a.ended_at>=m)))))
 and (p_track not in ('general_hifz','tathbit') or p_track=case when s.track_code='tathbit' then 'tathbit' else 'general_hifz' end)
 loop
  obs:=case when p_track='improvement' then halaqati_awards_private.improvement_metrics(row_record.id,p_halaqa,m) else halaqati_awards_private.observed_metrics(row_record.id,p_halaqa,m,p_track) end;
  g:=halaqati_awards_private.grade(cfg->'policy',obs,(obs->>'absences')::integer);
  if p_track='improvement' and (obs->>'change_points')::numeric<=0 then g:=g||jsonb_build_object('state','ineligible','unmet',(g->'unmet')||jsonb_build_array('improvement')); end if;
  select action,reason into ex from halaqati_awards_private.review_log where month=m and halaqa_id=p_halaqa and track=p_track
   and student_id=row_record.id and action in ('exclude','restore') order by id desc limit 1;
  if found and ex.action='exclude' then g:=g||jsonb_build_object('state','excluded','exclusion_reason',ex.reason); end if;
  insert into halaqati_awards_private.results(run_id,student_id,name,category_id,category_name,metrics,absences,grade)
  values(v,row_record.id,row_record.full_name,row_record.category_id,row_record.category_name,obs,(obs->>'absences')::integer,g);
 end loop;
 with ranking as (
 select student_id,row_number() over(partition by category_id order by (grade->>'score')::numeric desc,
 coalesce((metrics->>'quality')::numeric,-1) desc,coalesce((metrics->>'behavior')::numeric,-1) desc,
 coalesce((metrics->>'attendance')::numeric,-1) desc,student_id)::integer position
 from halaqati_awards_private.results where run_id=v and grade->>'state'='eligible')
 update halaqati_awards_private.results r set rank=ranking.position,
 winner=ranking.position<=(cfg->'policy'->>'winner_count')::int,
 certificate=ranking.position<=(cfg->'policy'->>'certificate_count')::int
 from ranking where r.run_id=v and r.student_id=ranking.student_id;
 return jsonb_build_object('run_id',v,'month',m,'halaqa_id',p_halaqa,'track',p_track);
end $$;

create function halaqati_awards_private.compute_snapshot(p_month date,p_halaqa uuid,p_track text,p_expected bigint,p_reopen_reason text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if p_halaqa is null or not halaqati_awards_private.admin_scope(p_halaqa) then raise exception 'not allowed' using errcode='42501'; end if;
 perform halaqati_awards_private.compute_core(p_month,p_halaqa,p_track,p_expected,p_reopen_reason,auth.uid());
 return halaqati_awards_private.read_snapshot(p_month,p_halaqa,p_track);
end $$;
revoke all on function halaqati_awards_private.compute_core(date,uuid,text,bigint,text,uuid),halaqati_awards_private.improvement_metrics(uuid,uuid,date) from public,anon,authenticated;

create function halaqati_awards_private.review_snapshot(p_month date,p_halaqa uuid,p_track text,p_expected bigint,p_action text,p_student uuid,p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare m date; latest halaqati_awards_private.runs%rowtype; actor_role text;
begin
 m:=halaqati_awards_private.month_key(p_month);
 actor_role:=halaqati_awards_private.scope_role(p_halaqa);
 if actor_role is null or actor_role not in ('admin','staff') or (actor_role='staff' and p_action is distinct from 'suggest') then raise exception 'not allowed' using errcode='42501'; end if;
 if p_action not in ('exclude','restore','approve','suggest') or p_action is null or p_reason is null or length(btrim(p_reason)) not between 3 and 1000 then raise exception 'invalid review' using errcode='22023'; end if;
 perform halaqati_awards_private.lock_scope(m,p_halaqa,p_track);
 select * into latest from halaqati_awards_private.runs where month=m and halaqa_id=p_halaqa and track=p_track order by id desc limit 1;
 if latest.id is null or latest.id is distinct from p_expected then raise exception 'results changed; reload' using errcode='40001'; end if;
 if p_action<>'suggest' and exists(select 1 from public.monthly_award_months where month=m and status='approved') then raise exception 'legacy approved month preserved' using errcode='55000'; end if;
 if p_action<>'suggest' and latest.status<>'draft' then raise exception 'reopen approved scope first' using errcode='55000'; end if;
 if p_action<>'approve' and not exists(select 1 from halaqati_awards_private.results where run_id=latest.id and student_id=p_student) then raise exception 'student outside result scope' using errcode='42501'; end if;
 if p_action='approve' then
  if m>=date_trunc('month',current_date)::date then raise exception 'current month is preliminary' using errcode='55000'; end if;
  if not exists(select 1 from halaqati_awards_private.results where run_id=latest.id) or exists(select 1 from halaqati_awards_private.results where run_id=latest.id and jsonb_array_length(grade->'missing')>0 and grade->>'state'<>'excluded') then raise exception 'incomplete scope; review missing data first' using errcode='55000'; end if;
  -- Stage only until full-schema parity, historical roster and privacy verification.
  update halaqati_awards_private.runs set status='approved',approved_by=auth.uid(),approved_at=clock_timestamp() where id=latest.id;
  insert into halaqati_awards_private.review_log(month,halaqa_id,track,action,reason,actor,run_id)
  values(m,p_halaqa,p_track,'approve',btrim(p_reason),auth.uid(),latest.id);
  return halaqati_awards_private.read_snapshot(m,p_halaqa,p_track);
 end if;
 insert into halaqati_awards_private.review_log(month,halaqa_id,track,student_id,action,reason,actor,run_id)
 values(m,p_halaqa,p_track,p_student,p_action,btrim(p_reason),auth.uid(),latest.id);
 if p_action in ('exclude','restore') then return halaqati_awards_private.compute_snapshot(m,p_halaqa,p_track,latest.id); end if;
 return halaqati_awards_private.read_snapshot(m,p_halaqa,p_track);
end $$;

create function halaqati_awards_private.context() returns jsonb
language sql stable security definer set search_path='' as $$
 select coalesce(jsonb_agg(jsonb_build_object('id',h.id,'name',h.name,'type',coalesce(h.halaqa_type,'regular'),'role',halaqati_awards_private.scope_role(h.id)) order by h.name,h.id),'[]'::jsonb)
 from public.halaqas h where h.active and (halaqati_awards_private.scope_role(h.id) in ('admin','staff','donor')
 or halaqati_awards_private.scope_role(h.id)='guardian' and exists(select 1 from public.student_guardians g join public.students s on s.id=g.student_id where g.guardian_id=auth.uid() and (s.halaqa_id=h.id or exists(select 1 from public.student_halaqa_memberships m where m.student_id=s.id and m.halaqa_id=h.id and m.status='active'))))
$$;

-- Keep private internals uncallable; only guarded endpoints have EXECUTE.
revoke all on function halaqati_awards_private.scope_role(uuid),halaqati_awards_private.month_key(date),halaqati_awards_private.lock_scope(date,uuid,text),
 halaqati_awards_private.frozen_phase_percent(uuid,uuid,date,text),halaqati_awards_private.frozen_tathbit_percent(uuid,uuid,date),
 halaqati_awards_private.observed_metrics(uuid,uuid,date,text),halaqati_awards_private.read_snapshot(date,uuid,text),
 halaqati_awards_private.compute_snapshot(date,uuid,text,bigint,text),halaqati_awards_private.review_snapshot(date,uuid,text,bigint,text,uuid,text),halaqati_awards_private.context()
 from public,anon,authenticated;
grant execute on function halaqati_awards_private.read_snapshot(date,uuid,text),halaqati_awards_private.compute_snapshot(date,uuid,text,bigint,text),halaqati_awards_private.review_snapshot(date,uuid,text,bigint,text,uuid,text),halaqati_awards_private.context() to authenticated;
create function public.rc_awards_v2_context() returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.context()$$;
create function public.rc_awards_v2_snapshot(p_month date,p_halaqa uuid,p_track text) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.read_snapshot(p_month,p_halaqa,p_track)$$;
create function public.rc_awards_v2_compute(p_month date,p_halaqa uuid,p_track text,p_expected bigint,p_reopen_reason text default null) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.compute_snapshot(p_month,p_halaqa,p_track,p_expected,p_reopen_reason)$$;
create function public.rc_awards_v2_review(p_month date,p_halaqa uuid,p_track text,p_expected bigint,p_action text,p_student uuid,p_reason text) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.review_snapshot(p_month,p_halaqa,p_track,p_expected,p_action,p_student,p_reason)$$;
revoke all on function public.rc_awards_v2_context(),public.rc_awards_v2_snapshot(date,uuid,text),public.rc_awards_v2_compute(date,uuid,text,bigint,text),public.rc_awards_v2_review(date,uuid,text,bigint,text,uuid,text) from public,anon,authenticated;
grant execute on function public.rc_awards_v2_context(),public.rc_awards_v2_snapshot(date,uuid,text),public.rc_awards_v2_compute(date,uuid,text,bigint,text),public.rc_awards_v2_review(date,uuid,text,bigint,text,uuid,text) to authenticated;
commit;
