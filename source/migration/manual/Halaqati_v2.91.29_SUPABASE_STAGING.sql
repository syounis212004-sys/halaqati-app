-- Halaqati 2.91.29 | consolidated STAGING / rollback-only validation script
-- Source: 147295c93de7ba1c5d800838cefe187565349664
-- NOT approved for production. Run as postgres on a disposable staging clone.
-- No cron installation; no existing award recomputation or rollover execution.
-- ROLLBACK is intentional. Do not replace with COMMIT before full staging acceptance.
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='120s';
SET LOCAL check_function_bodies=on;
DO $preflight$
DECLARE f text;
BEGIN
 IF to_regnamespace('halaqati_awards_private') IS NOT NULL THEN RAISE EXCEPTION 'Awards v2 schema already exists; stop and inspect'; END IF;
 FOREACH f IN ARRAY ARRAY['public.rc46_compute_awards(date)','public.rc46_approve_awards(date)','public.rc46_exclude_award(date,uuid,text)','public.rc46_awards_payload(date,text,boolean)','public.rc46_set_donor_contact(uuid,boolean)','public.rc46_cron_compute()','public.rc121_certificate_scope_guard()','public.rc24_issue_certificate(uuid,text,date,jsonb)','public.rc152_roll_tathbit_months_core()','public.rc171_next_quran_location(integer,integer,text)'] LOOP
 IF to_regprocedure(f) IS NULL THEN RAISE EXCEPTION 'Missing prerequisite: %',f; END IF; END LOOP;
 IF to_regprocedure('public.rc46_compute_awards_legacy_internal(date)') IS NOT NULL THEN RAISE EXCEPTION 'Legacy migration already partially installed'; END IF;
 IF NOT EXISTS(SELECT 1 FROM public.certificate_series WHERE series_key='monthly' AND active) THEN RAISE EXCEPTION 'Monthly certificate series missing or inactive'; END IF;
END $preflight$;

-- ==== policy | blob 626041c2c43f66d3390bae552106f67607b4a7e0 ====
-- REVIEW/STAGING ONLY. Additive v2 policy contract; no changes to rc46 or approved data.

create schema if not exists halaqati_awards_private;
revoke all on schema halaqati_awards_private from public,anon,authenticated;
create table halaqati_awards_private.policies(
 version bigint generated always as identity primary key,
 halaqa_id uuid references public.halaqas(id) on delete restrict,
 track text not null check(track in ('general_hifz','tathbit','program','improvement','attendance','behavior')),
 policy jsonb not null,
 created_by uuid not null,
 created_at timestamptz not null default clock_timestamp()
);
create index award_policy_scope_version on halaqati_awards_private.policies(halaqa_id,track,version desc);
alter table halaqati_awards_private.policies enable row level security;
revoke all on table halaqati_awards_private.policies from public,anon,authenticated;

create function halaqati_awards_private.admin_scope(p_halaqa uuid) returns boolean
language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved' and p.role::text='admin'
 and (p.is_platform_owner or (p_halaqa is not null and p.association_id is not null and exists(
 select 1 from public.halaqas h where h.id=p_halaqa and h.association_id=p.association_id))))
$$;

create function halaqati_awards_private.validate_policy(p_track text,p jsonb) returns void
language plpgsql immutable set search_path='' as $$
declare k text; v jsonb; total numeric:=0; n numeric; allowed text[];
begin
 allowed:=case p_track
 when 'general_hifz' then array['hifz','sard','attendance','behavior','quality','exam','education']
 when 'tathbit' then array['tathbit','attendance','behavior','quality','exam','education']
 when 'program' then array['attendance','behavior','quality','exam','education']
 when 'improvement' then array['improvement']
 when 'attendance' then array['attendance']
 when 'behavior' then array['behavior'] else null end;
 if allowed is null or jsonb_typeof(p) is distinct from 'object'
 or jsonb_typeof(p->'weights') is distinct from 'object'
 or jsonb_typeof(p->'minimums') is distinct from 'object'
 or exists(select 1 from jsonb_object_keys(p) q(key) where key not in ('weights','minimums','max_absences','winner_count','certificate_count'))
 then raise exception 'invalid policy shape' using errcode='22023'; end if;
 for k,v in select key,value from jsonb_each(p->'weights') loop
  if not(k=any(allowed)) or jsonb_typeof(v)<>'number' then raise exception 'invalid weight %',k using errcode='22023'; end if;
  n:=(v#>>'{}')::numeric;
  if n<0 or n>100 or n<>trunc(n) then raise exception 'invalid weight value %',k using errcode='22023'; end if;
  total:=total+n;
 end loop;
 if total<>100 then raise exception 'weights must sum to 100' using errcode='22023'; end if;
 for k,v in select key,value from jsonb_each(p->'minimums') loop
  if not(k=any(allowed)) or jsonb_typeof(v)<>'number' then raise exception 'invalid threshold %',k using errcode='22023'; end if;
  n:=(v#>>'{}')::numeric;
  if n<0 or n>100 then raise exception 'threshold outside 0..100' using errcode='22023'; end if;
 end loop;
 if p_track='general_hifz' and not ((p->'minimums') ?& array['hifz','sard']) or p_track='tathbit' and not ((p->'minimums') ? 'tathbit') then
  raise exception 'required plan thresholds absent' using errcode='22023'; end if;
 foreach k in array array['max_absences','winner_count','certificate_count'] loop
  if jsonb_typeof(p->k) is distinct from 'number' then raise exception 'invalid %',k using errcode='22023'; end if;
  n:=(p->>k)::numeric;
  if n<0 or n>1000 or n<>trunc(n) then raise exception 'invalid %',k using errcode='22023'; end if;
 end loop;
 if (p->>'winner_count')::numeric<1 or (p->>'certificate_count')::numeric>(p->>'winner_count')::numeric then raise exception 'invalid award count' using errcode='22023'; end if;
end $$;

-- Pure server grading. A missing value is not a zero; no implicit renormalization.
create function halaqati_awards_private.grade(p jsonb,m jsonb,absences integer) returns jsonb
language plpgsql immutable set search_path='' as $$
declare k text; v jsonb; w numeric; x numeric; minimum numeric; total numeric:=0;
 missing text[]:='{}'; unmet text[]:='{}'; breakdown jsonb:='{}';
begin
 for k in select key from jsonb_object_keys(p->'weights') q(key)
 union select key from jsonb_object_keys(p->'minimums') q(key) loop
  w:=coalesce((p->'weights'->>k)::numeric,0);
  minimum:=(p->'minimums'->>k)::numeric;
  if w=0 and minimum is null then continue; end if;
  v:=m->k;
  if jsonb_typeof(v) is distinct from 'number' then
   missing:=array_append(missing,k); breakdown:=breakdown||jsonb_build_object(k,jsonb_build_object('value',null,'weight',w,'points',null)); continue;
  end if;
  x:=(v#>>'{}')::numeric;
  if x<0 then missing:=array_append(missing,k); continue; end if;
  if minimum is not null and x<minimum then unmet:=array_append(unmet,k); end if;
  total:=total+w*least(x,100)/100;
  breakdown:=breakdown||jsonb_build_object(k,jsonb_build_object('value',x,'weight',w,'points',round(w*least(x,100)/100,2)));
 end loop;
 if absences is null then missing:=array_append(missing,'absences');
 elsif absences>(p->>'max_absences')::integer then unmet:=array_append(unmet,'absences'); end if;
 return jsonb_build_object('state',case when cardinality(unmet)>0 then 'ineligible' when cardinality(missing)>0 then 'incomplete' else 'eligible' end,
 'score',case when cardinality(missing)=0 then round(total,2) end,'missing',to_jsonb(missing),'unmet',to_jsonb(unmet),'breakdown',breakdown);
end $$;

create function halaqati_awards_private.policy_lookup(p_halaqa uuid,p_track text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare local_row halaqati_awards_private.policies%rowtype; global_row halaqati_awards_private.policies%rowtype;
begin
 if p_track not in ('general_hifz','tathbit','program','improvement','attendance','behavior') or p_track is null then raise exception 'invalid track' using errcode='22023'; end if;
 select * into local_row from halaqati_awards_private.policies where halaqa_id is not distinct from p_halaqa and track=p_track order by version desc limit 1;
 if found then return jsonb_build_object('source',case when p_halaqa is null then 'global' else 'halaqa' end,'policy',local_row.policy,'version',local_row.version,'local_version',local_row.version); end if;
 select * into global_row from halaqati_awards_private.policies where halaqa_id is null and track=p_track order by version desc limit 1;
 if found then return jsonb_build_object('source','global','policy',global_row.policy,'version',global_row.version,'local_version',null); end if;
 return jsonb_build_object('source','default','version',null,'local_version',null,'policy',case when p_track='general_hifz' then
 '{"weights":{"hifz":40,"sard":30,"attendance":10,"behavior":10,"quality":10},"minimums":{"hifz":90,"sard":100},"max_absences":2,"winner_count":3,"certificate_count":1}'::jsonb end);
end $$;

create function halaqati_awards_private.policy_for(p_halaqa uuid,p_track text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(p_halaqa) then raise exception 'not allowed' using errcode='42501'; end if;
 return halaqati_awards_private.policy_lookup(p_halaqa,p_track);
end $$;

create function halaqati_awards_private.save_policy(p_halaqa uuid,p_track text,p_policy jsonb,p_expected bigint) returns jsonb
language plpgsql security definer set search_path='' as $$
declare v bigint; previous bigint;
begin
 if not halaqati_awards_private.admin_scope(p_halaqa) then raise exception 'not allowed' using errcode='42501'; end if;
 if p_halaqa is not null and not exists(select 1 from public.halaqas where id=p_halaqa and active) then raise exception 'inactive or unknown halaqa' using errcode='22023'; end if;
 perform halaqati_awards_private.validate_policy(p_track,p_policy);
 perform pg_advisory_xact_lock(hashtextextended('awards-policy-v2:'||coalesce(p_halaqa::text,'global')||':'||p_track,0));
 select version into previous from halaqati_awards_private.policies where halaqa_id is not distinct from p_halaqa and track=p_track order by version desc limit 1;
 if previous is distinct from p_expected then raise exception 'policy changed; reload' using errcode='40001'; end if;
 insert into halaqati_awards_private.policies(halaqa_id,track,policy,created_by) values(p_halaqa,p_track,p_policy,auth.uid()) returning version into v;
 return jsonb_build_object('version',v,'local_version',v,'policy',p_policy,'source',case when p_halaqa is null then 'global' else 'halaqa' end);
end $$;
revoke all on all functions in schema halaqati_awards_private from public,anon,authenticated;
grant usage on schema halaqati_awards_private to authenticated;
grant execute on function halaqati_awards_private.policy_for(uuid,text),halaqati_awards_private.save_policy(uuid,text,jsonb,bigint) to authenticated;

create function public.rc_award_policy_v2(p_halaqa uuid,p_track text) returns jsonb
language sql stable security invoker set search_path='' as $$select halaqati_awards_private.policy_for(p_halaqa,p_track)$$;
create function public.rc_save_award_policy_v2(p_halaqa uuid,p_track text,p_policy jsonb,p_expected bigint) returns jsonb
language sql security invoker set search_path='' as $$select halaqati_awards_private.save_policy(p_halaqa,p_track,p_policy,p_expected)$$;
revoke all on function public.rc_award_policy_v2(uuid,text),public.rc_save_award_policy_v2(uuid,text,jsonb,bigint) from public,anon,authenticated;
grant execute on function public.rc_award_policy_v2(uuid,text),public.rc_save_award_policy_v2(uuid,text,jsonb,bigint) to authenticated;

-- ==== preview | blob db81b02a078c3e117b7408c034387eb3ccd8bd7c ====
-- REVIEW/STAGING ONLY. v2 runs are isolated from the rc46 historical ledger.
-- Requires monthly_awards_v2_policy.sql. Do not switch production clients until the
-- canonical live plan-progress adapter, historical roster tests and privacy migration pass.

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

-- ==== operations | blob ec7a27fc78cfd0553649ce2420354d45977f458d ====
-- REVIEW/STAGING ONLY. Install after policy and preview proposals.

create table halaqati_awards_private.notification_options(
 halaqa_id uuid primary key references public.halaqas(id) on delete restrict,
 guardians boolean not null default true,
 teachers boolean not null default true
);
create table halaqati_awards_private.contact_consents(
 guardian_id uuid not null references public.profiles(id) on delete cascade,
 student_id uuid not null references public.students(id) on delete cascade,
 donor_id uuid not null references public.profiles(id) on delete cascade,
 halaqa_id uuid not null references public.halaqas(id) on delete cascade,
 phone_snapshot text not null,
 granted_at timestamptz not null default clock_timestamp(),
 revoked_at timestamptz,
 primary key(guardian_id,student_id,donor_id,halaqa_id)
);
create table halaqati_awards_private.category_mapping(
 category_id uuid primary key references public.student_categories(id) on delete restrict,
 common_key text not null check(length(btrim(common_key)) between 1 and 100)
);
create table halaqati_awards_private.global_runs(
 id bigint generated always as identity primary key,
 month date not null,
 track text not null,
 policy jsonb not null,
 source_ids bigint[] not null,
 rows jsonb not null,
 status text not null default 'draft' check(status in ('draft','approved')),
 computed_by uuid not null,
 reopen_reason text,
 computed_at timestamptz not null default clock_timestamp(),
 approved_by uuid,
 approved_at timestamptz,
 check ((status='approved')=(approved_by is not null and approved_at is not null))
);
create index awards_global_scope on halaqati_awards_private.global_runs(month,track,id desc);
alter table halaqati_awards_private.notification_options enable row level security;
alter table halaqati_awards_private.contact_consents enable row level security;
alter table halaqati_awards_private.category_mapping enable row level security;
alter table halaqati_awards_private.global_runs enable row level security;
revoke all on table halaqati_awards_private.notification_options,halaqati_awards_private.contact_consents,halaqati_awards_private.category_mapping,halaqati_awards_private.global_runs from public,anon,authenticated;

-- Per-scope preferences; authorization checked in the server, including on reads.
create function halaqati_awards_private.notifications_config(h uuid,g boolean,t boolean) returns jsonb
language plpgsql security definer set search_path='' as $$
declare opt halaqati_awards_private.notification_options%rowtype;
begin
 if h is null or not halaqati_awards_private.admin_scope(h) then raise exception 'not allowed' using errcode='42501'; end if;
 if (g is null)<>(t is null) then raise exception 'both notification flags required' using errcode='22023'; end if;
 if g is not null then insert into halaqati_awards_private.notification_options values(h,g,t)
 on conflict(halaqa_id) do update set guardians=excluded.guardians,teachers=excluded.teachers; end if;
 select * into opt from halaqati_awards_private.notification_options where halaqa_id=h;
 return jsonb_build_object('guardians',coalesce(opt.guardians,true),'teachers',coalesce(opt.teachers,true));
end $$;

-- Approval and its notifications commit together; the existing recipient/source unique key
-- prevents duplicate notifications when a request is retried.
create function halaqati_awards_private.notify_approval() returns trigger
language plpgsql security definer set search_path='' as $$
declare opt halaqati_awards_private.notification_options%rowtype;
begin
 if old.status<>'draft' or new.status<>'approved' then return new; end if;
 select * into opt from halaqati_awards_private.notification_options where halaqa_id=new.halaqa_id;
 if coalesce(opt.guardians,true) then
 insert into public.notifications(recipient_id,sender_id,halaqa_id,student_id,kind,title,body,source_key,deep_link)
 select distinct g.guardian_id,new.approved_by,new.halaqa_id,r.student_id,'awards_approved',
 'اعتُمد التكريم الشهري','يمكنك الاطلاع على نتيجة ابنك في التكريم الشهري.',
 'award-v2:'||new.id||':'||r.student_id,'awards'
 from halaqati_awards_private.results r join public.student_guardians g on g.student_id=r.student_id
 join public.profiles p on p.id=g.guardian_id and p.active and not p.frozen and p.approval_status='approved' and p.role::text='guardian'
 where r.run_id=new.id on conflict(recipient_id,source_key) do nothing;
 end if;
 if coalesce(opt.teachers,true) then
 insert into public.notifications(recipient_id,sender_id,halaqa_id,kind,title,body,source_key,deep_link)
 select distinct h.teacher_id,new.approved_by,new.halaqa_id,'awards_approved','اعتُمد التكريم الشهري',
 'تم اعتماد نتائج التكريم في حلقتك.','award-v2:'||new.id||':staff','awards'
 from public.halaqa_teachers h join public.profiles p on p.id=h.teacher_id and p.active and not p.frozen and p.approval_status='approved' and p.role::text='teacher'
 where h.halaqa_id=new.halaqa_id on conflict(recipient_id,source_key) do nothing;
 end if;
 return new;
end $$;
create trigger award_v2_notify_approval after update of status on halaqati_awards_private.runs
 for each row execute function halaqati_awards_private.notify_approval();

-- Serialize creation of new scope runs against month-wide approval.
create or replace function halaqati_awards_private.lock_scope(m date,h uuid,t text) returns void
language plpgsql volatile set search_path='' as $$
begin
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 perform pg_advisory_xact_lock(hashtextextended('awards-run-v2:'||m::text||':'||h::text||':'||t,0));
end $$;

-- All currently computed, latest draft scopes under the caller's administration.
-- A stale review is rejected; failure of any scope rolls back the entire approval.
create function halaqati_awards_private.month_review(m date,p_expected bigint[],p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare ids bigint[]; payload jsonb; row_record record;
begin
 m:=halaqati_awards_private.month_key(m);
 if not exists(select 1 from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved' and role::text='admin') then raise exception 'not allowed' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 select coalesce(array_agg(id order by id),'{}'),coalesce(jsonb_agg(jsonb_build_object('id',id,'halaqa_id',halaqa_id,'halaqa_name',halaqa_name,'track',track,'missing',missing) order by id),'[]')
 into ids,payload from (
 select l.*,h.name halaqa_name,(select count(*) from halaqati_awards_private.results r where r.run_id=l.id and jsonb_array_length(r.grade->'missing')>0 and r.grade->>'state'<>'excluded') missing
 from (select distinct on(halaqa_id,track) * from halaqati_awards_private.runs where month=m and halaqati_awards_private.admin_scope(halaqa_id) order by halaqa_id,track,id desc) l
 join public.halaqas h on h.id=l.halaqa_id where l.status='draft'
 ) q;
 if p_expected is null then return jsonb_build_object('month',m,'scopes',payload); end if;
 if cardinality(ids)=0 or ids is distinct from (select coalesce(array_agg(x order by x),'{}') from unnest(p_expected) x) then raise exception 'reviewed scopes changed; reload' using errcode='40001'; end if;
 for row_record in select * from halaqati_awards_private.runs where id=any(ids) order by halaqa_id,track loop
 perform halaqati_awards_private.review_snapshot(m,row_record.halaqa_id,row_record.track,row_record.id,'approve',null,p_reason);
 end loop;
 return jsonb_build_object('month',m,'approved',cardinality(ids));
end $$;
create function halaqati_awards_private.review_inbox(m date,h uuid,t text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if h is null or not halaqati_awards_private.admin_scope(h) then raise exception 'not allowed' using errcode='42501'; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('id',l.id,'student_id',l.student_id,'name',s.full_name,'reason',l.reason,'created_at',l.created_at,'run_id',l.run_id) order by l.id desc)
 from halaqati_awards_private.review_log l left join public.students s on s.id=l.student_id
 where l.month=m and l.halaqa_id=h and l.track=t and l.action='suggest'),'[]');
end $$;

-- Consent is per phone owner, student, recipient and circle. A changed phone,
-- revoked link, removed donor assignment or inactive account immediately invalidates it.
create function halaqati_awards_private.contact_options(s uuid,h uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if halaqati_awards_private.scope_role(h) is distinct from 'guardian' or not exists(select 1 from public.student_guardians where guardian_id=auth.uid() and student_id=s)
 or not exists(select 1 from halaqati_awards_private.results r join halaqati_awards_private.runs rr on rr.id=r.run_id where r.student_id=s and rr.halaqa_id=h and rr.status='approved' and r.winner)
 then raise exception 'not allowed' using errcode='42501'; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('donor_id',d.donor_id,'name',p.full_name,'allowed',coalesce(c.revoked_at is null and c.phone_snapshot=g.phone,false)) order by p.full_name,d.donor_id)
 from public.donor_halaqas d join public.profiles p on p.id=d.donor_id and p.role::text='observer' and p.active and not p.frozen and p.approval_status='approved'
 join public.profiles g on g.id=auth.uid()
 left join halaqati_awards_private.contact_consents c on c.guardian_id=g.id and c.student_id=s and c.donor_id=d.donor_id and c.halaqa_id=h
 where d.halaqa_id=h and d.active),'[]');
end $$;
create function halaqati_awards_private.set_contact(s uuid,h uuid,d uuid,allowed boolean) returns jsonb
language plpgsql security definer set search_path='' as $$
declare phone_value text;
begin
 select phone into phone_value from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved' and role::text='guardian';
 if not found or allowed is null then raise exception 'not allowed' using errcode='42501'; end if;
 if not allowed then
 update halaqati_awards_private.contact_consents set revoked_at=clock_timestamp() where guardian_id=auth.uid() and student_id=s and halaqa_id=h and donor_id=d and revoked_at is null;
 return jsonb_build_object('allowed',false);
 end if;
 if nullif(btrim(phone_value),'') is null then raise exception 'guardian phone missing' using errcode='22023'; end if;
 if not exists(select 1 from jsonb_array_elements(halaqati_awards_private.contact_options(s,h)) x where x->>'donor_id'=d::text) then raise exception 'not allowed' using errcode='42501'; end if;
 insert into halaqati_awards_private.contact_consents(guardian_id,student_id,donor_id,halaqa_id,phone_snapshot)
 values(auth.uid(),s,d,h,phone_value) on conflict(guardian_id,student_id,donor_id,halaqa_id)
 do update set phone_snapshot=excluded.phone_snapshot,granted_at=clock_timestamp(),revoked_at=null;
 return jsonb_build_object('allowed',true);
end $$;
create function halaqati_awards_private.contact_read(s uuid,h uuid,m date,t text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if halaqati_awards_private.scope_role(h) is distinct from 'donor' then raise exception 'not allowed' using errcode='42501'; end if;
 if not exists(select 1 from halaqati_awards_private.results r where r.student_id=s and r.winner and r.run_id=(
 select id from halaqati_awards_private.runs where month=m and halaqa_id=h and track=t and status='approved' order by id desc limit 1)) then return '[]'; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('name',p.full_name,'phone',p.phone) order by p.id)
 from halaqati_awards_private.contact_consents c join public.profiles p on p.id=c.guardian_id
 join public.student_guardians g on g.guardian_id=p.id and g.student_id=s
 where c.student_id=s and c.halaqa_id=h and c.donor_id=auth.uid() and c.revoked_at is null and p.active and not p.frozen and p.approval_status='approved' and p.role::text='guardian' and p.phone=c.phone_snapshot),'[]');
end $$;

-- Explicit category mapping, never inferred from identical category names.
create function halaqati_awards_private.map_category(c uuid,k text) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 if c is null or not exists(select 1 from public.student_categories where id=c) then raise exception 'unknown category' using errcode='22023'; end if;
 if k is null or btrim(k)='' then delete from halaqati_awards_private.category_mapping where category_id=c;
 else
 if length(btrim(k))>100 then raise exception 'invalid category key' using errcode='22023'; end if;
 insert into halaqati_awards_private.category_mapping values(c,btrim(k)) on conflict(category_id) do update set common_key=excluded.common_key;
 end if;
 return jsonb_build_object('category_id',c,'key',nullif(btrim(k),''));
end $$;
create function halaqati_awards_private.category_maps(h uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('id',c.id,'name',c.name,'key',cm.common_key) order by c.name,c.id)
 from public.student_categories c left join halaqati_awards_private.category_mapping cm on cm.category_id=c.id where c.halaqa_id=h),'[]'::jsonb);
end $$;
revoke all on function halaqati_awards_private.category_maps(uuid) from public,anon,authenticated;
grant execute on function halaqati_awards_private.category_maps(uuid) to authenticated;
create function public.rc_awards_v2_category_maps(p_halaqa uuid) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.category_maps(p_halaqa)$$;
revoke all on function public.rc_awards_v2_category_maps(uuid) from public,anon,authenticated;
grant execute on function public.rc_awards_v2_category_maps(uuid) to authenticated;

create function halaqati_awards_private.global_board(m date,t text,p_expected bigint,p_action text,p_reason text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare prev halaqati_awards_private.global_runs%rowtype; cfg jsonb; sources bigint[]; payload jsonb; out_id bigint; role_value text;
begin
 m:=halaqati_awards_private.month_key(m);
 if t is null or t not in ('general_hifz','tathbit','program','improvement','attendance','behavior') then raise exception 'invalid track' using errcode='22023'; end if;
 select p.role::text into role_value from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved';
 if role_value is null then raise exception 'not allowed' using errcode='42501'; end if;
 if p_action='read' then
 select * into prev from halaqati_awards_private.global_runs where month=m and track=t and (halaqati_awards_private.admin_scope(null) or status='approved') order by id desc limit 1;
 if not found then return jsonb_build_object('status','unavailable','rows','[]'::jsonb); end if;
 select coalesce(jsonb_agg(x order by x->>'category', (x->>'rank')::int),'[]') into payload from jsonb_array_elements(prev.rows) x
 where halaqati_awards_private.admin_scope(null)
 or halaqati_awards_private.scope_role((x->>'halaqa_id')::uuid) in ('admin','staff')
 or role_value='guardian' and exists(select 1 from public.student_guardians g where g.guardian_id=auth.uid() and g.student_id=(x->>'student_id')::uuid)
 or role_value='observer' and (x->>'winner')::boolean and halaqati_awards_private.scope_role((x->>'halaqa_id')::uuid)='donor';
 return jsonb_build_object('id',prev.id,'status',prev.status,'rows',payload);
 end if;
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 if p_action not in ('compute','approve','reopen') or p_action is null then raise exception 'invalid global action' using errcode='22023'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-global:'||m::text||':'||t,0));
 select * into prev from halaqati_awards_private.global_runs where month=m and track=t order by id desc limit 1;
 if prev.id is distinct from p_expected then raise exception 'board changed; reload' using errcode='40001'; end if;
 if p_action='approve' then
 if prev.status is distinct from 'draft' or m>=date_trunc('month',current_date)::date then raise exception 'not approvable' using errcode='55000'; end if;
 update halaqati_awards_private.global_runs set status='approved',approved_by=auth.uid(),approved_at=clock_timestamp() where id=prev.id;
 return halaqati_awards_private.global_board(m,t,null,'read');
 end if;
 if prev.status='approved' and p_action<>'reopen' or p_action='reopen' and prev.status is distinct from 'approved' then raise exception 'explicit reopen required' using errcode='55000'; end if;
 if p_action='reopen' and (p_reason is null or length(btrim(p_reason)) not between 3 and 1000) then raise exception 'reopen reason required' using errcode='22023'; end if;
 cfg:=halaqati_awards_private.policy_for(null,t)->'policy';
 if jsonb_typeof(cfg) is distinct from 'object' then raise exception 'global policy missing' using errcode='22023'; end if;
 select coalesce(array_agg(id order by id),'{}') into sources from (
 select distinct on(halaqa_id) * from halaqati_awards_private.runs where month=m and track=t and status='approved' order by halaqa_id,id desc
 ) a where exists(select 1 from halaqati_awards_private.results r join halaqati_awards_private.category_mapping cm on cm.category_id=r.category_id where r.run_id=a.id);
 if cardinality(sources)=0 then raise exception 'no approved explicitly mapped categories' using errcode='55000'; end if;
 if exists(select 1 from halaqati_awards_private.runs where id=any(sources) and policy is distinct from cfg) then raise exception 'local policies differ from global policy; cannot compare' using errcode='55000'; end if;
 if t='improvement' and exists(
  select 1 from halaqati_awards_private.results r join halaqati_awards_private.category_mapping cm on cm.category_id=r.category_id
  where r.run_id=any(sources) and r.grade->>'state'='eligible'
  group by cm.common_key having count(*) filter(where jsonb_typeof(r.metrics->'baseline_policy') is distinct from 'object' or r.metrics->>'baseline_track' is null)>0
   or count(distinct jsonb_build_array(r.metrics->'baseline_track',r.metrics->'baseline_policy'))<>1
 ) then raise exception 'improvement baselines differ across circles; cannot compare' using errcode='55000'; end if;
 if exists(select 1 from halaqati_awards_private.results r join halaqati_awards_private.category_mapping cm on cm.category_id=r.category_id where r.run_id=any(sources) and r.grade->>'state'='eligible' group by r.student_id,cm.common_key having count(*)>1) then raise exception 'duplicate participant in common category' using errcode='55000'; end if;
 with ranked as (
 select r.student_id,r.name,rr.halaqa_id,cm.common_key category,r.grade->'score' score,
 row_number() over(partition by cm.common_key order by (r.grade->>'score')::numeric desc,
 coalesce((r.metrics->>'quality')::numeric,-1) desc,coalesce((r.metrics->>'behavior')::numeric,-1) desc,
 coalesce((r.metrics->>'attendance')::numeric,-1) desc,r.student_id)::int rank
 from halaqati_awards_private.results r join halaqati_awards_private.runs rr on rr.id=r.run_id
 join halaqati_awards_private.category_mapping cm on cm.category_id=r.category_id where r.run_id=any(sources) and r.grade->>'state'='eligible')
 select coalesce(jsonb_agg(jsonb_build_object('student_id',student_id,'name',name,'halaqa_id',halaqa_id,'category',category,'score',score,'rank',rank,'winner',rank<=(cfg->>'winner_count')::int) order by category,rank),'[]') into payload from ranked;
 if jsonb_array_length(payload)=0 then raise exception 'no eligible participants' using errcode='55000'; end if;
 insert into halaqati_awards_private.global_runs(month,track,policy,source_ids,rows,computed_by,reopen_reason) values(m,t,cfg,sources,payload,auth.uid(),case when p_action='reopen' then btrim(p_reason) end) returning id into out_id;
 return halaqati_awards_private.global_board(m,t,null,'read');
end $$;

revoke all on function halaqati_awards_private.notifications_config(uuid,boolean,boolean),halaqati_awards_private.notify_approval(),
 halaqati_awards_private.month_review(date,bigint[],text),halaqati_awards_private.review_inbox(date,uuid,text),halaqati_awards_private.contact_options(uuid,uuid),
 halaqati_awards_private.set_contact(uuid,uuid,uuid,boolean),halaqati_awards_private.contact_read(uuid,uuid,date,text),
 halaqati_awards_private.map_category(uuid,text),halaqati_awards_private.global_board(date,text,bigint,text,text) from public,anon,authenticated;
grant execute on function halaqati_awards_private.notifications_config(uuid,boolean,boolean),halaqati_awards_private.month_review(date,bigint[],text),
 halaqati_awards_private.review_inbox(date,uuid,text),halaqati_awards_private.contact_options(uuid,uuid),
 halaqati_awards_private.set_contact(uuid,uuid,uuid,boolean),halaqati_awards_private.contact_read(uuid,uuid,date,text),
 halaqati_awards_private.map_category(uuid,text),halaqati_awards_private.global_board(date,text,bigint,text,text) to authenticated;

create function public.rc_awards_v2_notifications(p_halaqa uuid,p_guardians boolean,p_teachers boolean) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.notifications_config(p_halaqa,p_guardians,p_teachers)$$;
create function public.rc_awards_v2_month_review(p_month date,p_expected bigint[],p_reason text) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.month_review(p_month,p_expected,p_reason)$$;
create function public.rc_awards_v2_inbox(p_month date,p_halaqa uuid,p_track text) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.review_inbox(p_month,p_halaqa,p_track)$$;
create function public.rc_awards_v2_contact_options(p_student uuid,p_halaqa uuid) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.contact_options(p_student,p_halaqa)$$;
create function public.rc_awards_v2_contact_consent(p_student uuid,p_halaqa uuid,p_donor uuid,p_allowed boolean) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.set_contact(p_student,p_halaqa,p_donor,p_allowed)$$;
create function public.rc_awards_v2_contact_read(p_student uuid,p_halaqa uuid,p_month date,p_track text) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.contact_read(p_student,p_halaqa,p_month,p_track)$$;
create function public.rc_awards_v2_map_category(p_category uuid,p_key text) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.map_category(p_category,p_key)$$;
create function public.rc_awards_v2_global(p_month date,p_track text,p_expected bigint,p_action text,p_reason text default null) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.global_board(p_month,p_track,p_expected,p_action,p_reason)$$;
revoke all on function public.rc_awards_v2_notifications(uuid,boolean,boolean),public.rc_awards_v2_month_review(date,bigint[],text),public.rc_awards_v2_inbox(date,uuid,text),
 public.rc_awards_v2_contact_options(uuid,uuid),public.rc_awards_v2_contact_consent(uuid,uuid,uuid,boolean),public.rc_awards_v2_contact_read(uuid,uuid,date,text),
 public.rc_awards_v2_map_category(uuid,text),public.rc_awards_v2_global(date,text,bigint,text,text) from public,anon,authenticated;
grant execute on function public.rc_awards_v2_notifications(uuid,boolean,boolean),public.rc_awards_v2_month_review(date,bigint[],text),public.rc_awards_v2_inbox(date,uuid,text),
 public.rc_awards_v2_contact_options(uuid,uuid),public.rc_awards_v2_contact_consent(uuid,uuid,uuid,boolean),public.rc_awards_v2_contact_read(uuid,uuid,date,text),
 public.rc_awards_v2_map_category(uuid,text),public.rc_awards_v2_global(date,text,bigint,text,text) to authenticated;

-- ==== legacy_privacy | blob 8dc441bc54c660caddab33e39c78c9546c49865d ====
-- REVIEW/STAGING ONLY; apply with v2 privacy after client compatibility validation.
-- Old administrator consent flags are not proof that the phone owner consented.

create or replace function public.rc46_set_donor_contact(p_student uuid,p_allowed boolean) returns boolean
language plpgsql security invoker set search_path='' as $$
begin raise exception 'Only the guardian can grant or withdraw phone sharing in v2' using errcode='42501'; end $$;
revoke all on function public.rc46_set_donor_contact(uuid,boolean) from public,anon,authenticated;
-- Preserve legacy JSON contract, not legacy contact exposure or implicit donor scope.
create or replace function public.rc46_awards_payload(p_month date,p_scope text,p_private boolean) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare m date:=date_trunc('month',p_month)::date; sc text:=case when p_scope='category' then 'category' else 'halaqa' end;
 actor_role text; result jsonb;
begin
 select role::text into actor_role from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved';
 if p_private is null or (p_private and actor_role is distinct from 'admin') or (not p_private and actor_role not in ('admin','observer')) or actor_role is null then raise exception 'not allowed' using errcode='42501'; end if;
 if not p_private and not exists(select 1 from public.monthly_award_months where month=m and status='approved') then raise exception 'month not approved' using errcode='42501'; end if;
 with base as (
 select a.*,s.full_name,h.name halaqa_name,c.name category_name,case when sc='halaqa' then a.halaqa_id end gh
 from public.monthly_awards a join public.students s on s.id=a.student_id
 join public.halaqas h on h.id=a.halaqa_id and h.halaqa_type='regular'
 left join public.student_categories c on c.id=a.category_id
 where a.month=m and a.scope=sc and a.track='general_hifz'
 and (actor_role='admin' and halaqati_awards_private.admin_scope(a.halaqa_id)
 or actor_role='observer' and halaqati_awards_private.scope_role(a.halaqa_id)='donor')
 ), groups as (select distinct gh,category_id from base)
 select jsonb_build_object('month',m,'scope',sc,'status',(select status from public.monthly_award_months where month=m),
 'groups',coalesce((select jsonb_agg(jsonb_build_object(
 'halaqa_id',g.gh,'halaqa_name',(select max(b.halaqa_name) from base b where b.gh is not distinct from g.gh and b.category_id is not distinct from g.category_id and sc='halaqa'),
 'category_id',g.category_id,'category_name',coalesce((select max(b.category_name) from base b where b.category_id is not distinct from g.category_id),'غير مصنف'),
 'students',(select count(*) from base b where b.gh is not distinct from g.gh and b.category_id is not distinct from g.category_id),
 'winners',coalesce((select jsonb_agg(jsonb_build_object(
 'award_id',w.id,'student_id',w.student_id,'name',w.full_name,'rank',w.rank,'score',w.total_score,
 'hifz_pct',case when p_private then w.hifz_pct end,'sard_pct',case when p_private then w.sard_pct end,
 'attendance_pct',case when p_private then w.attendance_pct end,'behavior',case when p_private then w.behavior_score end,
 'quality',case when p_private then w.quality_score end,'pages',case when p_private then w.pages end,'halaqa_name',w.halaqa_name,
 'contact_allowed',false,'phone',null) order by w.rank)
 from base w where w.gh is not distinct from g.gh and w.category_id is not distinct from g.category_id and w.rank is not null),'[]'::jsonb),
 'best_miss',case when p_private then (select jsonb_build_object('name',x.full_name,'score',x.total_score,'reason',x.reason)
 from base x where x.gh is not distinct from g.gh and x.category_id is not distinct from g.category_id and x.rank is null order by x.total_score desc nulls last limit 1) end)
 order by g.gh,g.category_id) from groups g),'[]'::jsonb),'tathbit','[]'::jsonb) into result;
 return result;
end $$;
revoke all on function public.rc46_awards_payload(date,text,boolean) from public,anon,authenticated;
-- Retain owner-only legacy mutation compatibility and protect global historic months.
-- The existing automatic job can still invoke its old implementation through the
-- cron endpoint, which is no longer executable by signed-in clients.
alter function public.rc46_compute_awards(date) rename to rc46_compute_awards_legacy_internal;
alter function public.rc46_approve_awards(date) rename to rc46_approve_awards_legacy_internal;
alter function public.rc46_exclude_award(date,uuid,text) rename to rc46_exclude_award_legacy_internal;
revoke all on function public.rc46_compute_awards_legacy_internal(date),public.rc46_approve_awards_legacy_internal(date),public.rc46_exclude_award_legacy_internal(date,uuid,text) from public,anon,authenticated;
create function public.rc46_compute_awards(p_month date default date_trunc('month',current_date-interval '1 day')::date) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||date_trunc('month',p_month)::date::text,0));
 if exists(select 1 from halaqati_awards_private.runs where month=date_trunc('month',p_month)::date) then raise exception 'v2 month cannot be recomputed with legacy rules' using errcode='55000'; end if;
 return public.rc46_compute_awards_legacy_internal(p_month);
end $$;
create function public.rc46_approve_awards(p_month date) returns boolean
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||date_trunc('month',p_month)::date::text,0));
 if exists(select 1 from halaqati_awards_private.runs where month=date_trunc('month',p_month)::date) then raise exception 'v2 month cannot be approved with legacy rules' using errcode='55000'; end if;
 return public.rc46_approve_awards_legacy_internal(p_month);
end $$;
create function public.rc46_exclude_award(p_month date,p_student uuid,p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||date_trunc('month',p_month)::date::text,0));
 if exists(select 1 from halaqati_awards_private.runs where month=date_trunc('month',p_month)::date) or exists(select 1 from public.monthly_award_months where month=date_trunc('month',p_month)::date and status='approved') then raise exception 'historical or v2 month protected' using errcode='55000'; end if;
 return public.rc46_exclude_award_legacy_internal(p_month,p_student,p_reason);
end $$;
revoke all on function public.rc46_compute_awards(date),public.rc46_approve_awards(date),public.rc46_exclude_award(date,uuid,text) from public,anon,authenticated;
grant execute on function public.rc46_compute_awards(date),public.rc46_approve_awards(date),public.rc46_exclude_award(date,uuid,text) to authenticated;
create or replace function public.rc46_cron_compute() returns jsonb
language plpgsql security definer set search_path='' as $$
declare m date:=date_trunc('month',current_date-interval '1 day')::date;
begin
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 if exists(select 1 from halaqati_awards_private.runs where month=m) or exists(select 1 from public.monthly_award_months where month=m and status='approved') then return jsonb_build_object('skipped',true,'month',m); end if;
 return public.rc46_compute_awards_legacy_internal(m);
end $$;
revoke all on function public.rc46_cron_compute() from public,anon,authenticated;

-- ==== line_evidence | blob 9a1bdfe9588316ab93c50a445a2ff85ab684a5e9 ====
-- REVIEW/STAGING ONLY. Evidence-based live progress using explicit recorded line keys.
-- A missing link, unknown rating, or invalid line key never becomes an invented percentage.

create function halaqati_awards_private.covered_lines(s uuid,h uuid,p uuid,f uuid,k text,lo date,hi date) returns numeric
language sql stable security definer set search_path='' as $$
 with candidates as (
  select r.id,r.created_at,se.session_date,r.evaluation::text evaluation,r.selection_data->'qcf_line_keys' keys,
  case when f is not null then
    (r.phase_id=f or (r.phase_id is null and r.selection_data->>'smart_plan_phase_id'=f::text))
    and (r.phase_id is null or r.selection_data->>'smart_plan_phase_id' is null or r.selection_data->>'smart_plan_phase_id'=f::text)
    and (r.plan_id is null or r.plan_id=p) and (r.selection_data->>'smart_plan_id' is null or r.selection_data->>'smart_plan_id'=p::text)
  else (r.plan_id=p or (r.plan_id is null and r.selection_data->>'smart_plan_id'=p::text))
    and (r.plan_id is null or r.selection_data->>'smart_plan_id' is null or r.selection_data->>'smart_plan_id'=p::text)
  end linked,
  case when f is not null then r.phase_id is null and r.selection_data->>'smart_plan_phase_id' is null
  else r.plan_id is null and r.selection_data->>'smart_plan_id' is null end unassigned
  from public.recitation_entries r join public.sessions se on se.id=r.session_id
  where r.student_id=s and se.halaqa_id=h and se.session_date between lo and least(hi,current_date)
  and se.status='closed' and (case k when 'hifz' then r.activity_type::text in ('new_hifz','hifz')
  when 'sard' then r.activity_type::text='sard' when 'tathbit' then r.activity_type::text in ('tathbit','review_far') else false end)
 ), records as (select * from candidates where linked is true),
 invalid as (select 1 from candidates where unassigned union all
  select 1 from records where evaluation is null or evaluation not in ('excellent','very_good','good','repeat','weak','إعادة','ضعيف')
  or jsonb_typeof(keys) is distinct from 'array' or jsonb_array_length(case when jsonb_typeof(keys)='array' then keys else '[]'::jsonb end)=0
  union all select 1 from records r cross join lateral jsonb_array_elements_text(case when jsonb_typeof(r.keys)='array' then r.keys else '[]'::jsonb end) x(key)
  where key !~ '^([1-9][0-9]{0,2}):([1-9]|1[0-5])$' or case when key ~ '^[0-9]{1,3}:[0-9]{1,2}$' then split_part(key,':',1)::int>604 else true end
  union all select 1 from public.smart_plan_events e where e.student_id=s and e.plan_id=p and e.event_date between lo and hi
   and (f is null or e.phase_id=f or e.phase_id is null) and e.event_type in ('manual_credit','manual_debit')),
 line_states as (
  select distinct on (x.key) x.key,r.evaluation from records r
  cross join lateral jsonb_array_elements_text(case when jsonb_typeof(r.keys)='array' then r.keys else '[]'::jsonb end) x(key)
  order by x.key,r.session_date desc,r.created_at desc nulls last,r.id desc)
 select case when exists(select 1 from invalid) then null else
 (select count(*)::numeric/15 from line_states where evaluation in ('excellent','very_good','good')) end
$$;
revoke all on function halaqati_awards_private.covered_lines(uuid,uuid,uuid,uuid,text,date,date) from public,anon,authenticated;

-- Retain known frozen phase results. For active exact-month phases use distinct
-- recited lines, not an envelope between the first and last page.
create or replace function halaqati_awards_private.frozen_phase_percent(s uuid,h uuid,m date,k text) returns numeric
language sql stable security definer set search_path='' as $$
 with candidate as (
  select coalesce(ps.frozen_target_pages,ps.target_pages_override,ph.target_pages) target,
   ps.frozen_completed_pages done,ps.frozen_target_pages frozen_target,ps.status,
   coalesce(ps.start_date_override,ph.start_date) starts,coalesce(ps.end_date_override,ph.end_date) ends,
   sp.id plan_id,ph.id phase_id
  from public.smart_plans sp join public.smart_plan_phases ph on ph.plan_id=sp.id
  left join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=s
  where sp.student_id=s and (sp.halaqa_id=h or sp.halaqa_id is null)
   and sp.scope_type='student' and sp.plan_type='hifz' and coalesce(sp.legacy,false)=false and ph.phase_type=k
   and coalesce(ps.start_date_override,ph.start_date)<(m+interval '1 month')::date
   and coalesce(ps.end_date_override,ph.end_date)>=m
 )
 select case when (select count(*) from candidate)=1 then (
 select case when target>0 and starts>=m and ends<(m+interval '1 month')::date then
  case when status='completed' and done is not null and frozen_target>0 then done*100/target
   when status='active' then halaqati_awards_private.covered_lines(s,h,plan_id,phase_id,k,starts,ends)*100/target end end
 from candidate) end
$$;
create or replace function halaqati_awards_private.frozen_tathbit_percent(s uuid,h uuid,m date) returns numeric
language sql stable security definer set search_path='' as $$
 with candidate as (select * from public.smart_plans where student_id=s and (halaqa_id=h or halaqa_id is null)
 and plan_type='tathbit' and period_month=m and coalesce(legacy,false)=false)
 select case when (select count(*) from candidate)=1 then (
 select case when frozen_at is not null and jsonb_typeof(frozen_summary->'completed_pages')='number' and jsonb_typeof(frozen_summary->'target_pages')='number'
 then (frozen_summary->>'completed_pages')::numeric*100/nullif((frozen_summary->>'target_pages')::numeric,0)
 when status='active' and target_pages>0 and start_date>=m and end_date<(m+interval '1 month')::date
 then halaqati_awards_private.covered_lines(s,h,id,null,'tathbit',start_date,end_date)*100/target_pages end from candidate) end
$$;

-- ==== scheduler | blob 346ea2fab4dbf48c17921e0c63df27f9ce8cb1dd ====
-- REVIEW/STAGING ONLY; install after line evidence and legacy privacy proposals.

create table halaqati_awards_private.scheduler_config(
 singleton boolean primary key default true check(singleton),
 actor uuid not null references public.profiles(id),
 enabled boolean not null default false,
 first_month date not null
);
alter table halaqati_awards_private.scheduler_config enable row level security;
revoke all on table halaqati_awards_private.scheduler_config from public,anon,authenticated;
create function halaqati_awards_private.configure_scheduler(p_enabled boolean,p_first_month date) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 if p_enabled is null or p_first_month is null or p_first_month<>date_trunc('month',p_first_month)::date then raise exception 'invalid scheduler configuration' using errcode='22023'; end if;
 insert into halaqati_awards_private.scheduler_config values(true,auth.uid(),p_enabled,p_first_month)
 on conflict(singleton) do update set actor=excluded.actor,enabled=excluded.enabled,first_month=excluded.first_month;
 return jsonb_build_object('enabled',p_enabled,'first_month',p_first_month);
end $$;
create function halaqati_awards_private.scheduler_status() returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 return coalesce((select jsonb_build_object('enabled',enabled,'first_month',first_month) from halaqati_awards_private.scheduler_config where singleton),jsonb_build_object('enabled',false,'first_month',date_trunc('month',current_date)::date));
end $$;
-- No JWT impersonation: unexposed worker invokes a private core as the explicitly
-- configured, currently active owner. Never auto-approve or overwrite a draft.
create function halaqati_awards_private.compute_previous_month(p_day date) returns jsonb
language plpgsql security definer set search_path='' as $$
declare cfg halaqati_awards_private.scheduler_config%rowtype; m date; h record; t text; n int:=0; errors jsonb:='[]';
begin
 m:=(date_trunc('month',p_day)-interval '1 month')::date;
 select * into cfg from halaqati_awards_private.scheduler_config where singleton and enabled;
 if not found or m<cfg.first_month or p_day>current_date or not exists(select 1 from public.profiles where id=cfg.actor and active and not frozen and approval_status='approved' and role::text='admin' and is_platform_owner) then return jsonb_build_object('computed',0,'skipped',true); end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 if exists(select 1 from public.monthly_award_months where month=m and status='approved') then return jsonb_build_object('computed',0,'skipped',true); end if;
 for h in select id,coalesce(halaqa_type,'regular') kind from public.halaqas where active order by id loop
 foreach t in array (case when h.kind='regular' then array['general_hifz','tathbit','attendance','behavior','improvement'] else array['program','attendance','behavior','improvement'] end) loop
 if jsonb_typeof(halaqati_awards_private.policy_lookup(h.id,t)->'policy') is distinct from 'object' or exists(select 1 from halaqati_awards_private.runs where month=m and halaqa_id=h.id and track=t) then continue; end if;
 begin
 perform halaqati_awards_private.compute_core(m,h.id,t,null,null,cfg.actor);
 n:=n+1;
 exception when others then errors:=errors||jsonb_build_array(jsonb_build_object('halaqa_id',h.id,'track',t,'sqlstate',sqlstate));
 end;
 end loop;
 end loop;
 return jsonb_build_object('month',m,'computed',n,'errors',errors);
end $$;
revoke all on function halaqati_awards_private.configure_scheduler(boolean,date),halaqati_awards_private.scheduler_status(),halaqati_awards_private.compute_previous_month(date) from public,anon,authenticated;
grant execute on function halaqati_awards_private.configure_scheduler(boolean,date),halaqati_awards_private.scheduler_status() to authenticated;
create function public.rc_awards_v2_scheduler(p_enabled boolean default null,p_first_month date default null) returns jsonb
language plpgsql security invoker set search_path='' as $$
begin
 if p_enabled is null then return halaqati_awards_private.scheduler_status(); end if;
 return halaqati_awards_private.configure_scheduler(p_enabled,p_first_month);
end $$;
revoke all on function public.rc_awards_v2_scheduler(boolean,date) from public,anon,authenticated;
grant execute on function public.rc_awards_v2_scheduler(boolean,date) to authenticated;
-- Prevent the old automatic compute from competing with the opt-in v2 worker.
create or replace function public.rc46_cron_compute() returns jsonb
language plpgsql security definer set search_path='' as $$
declare m date:=date_trunc('month',current_date-interval '1 day')::date;
begin
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 if exists(select 1 from halaqati_awards_private.scheduler_config sc join public.profiles p on p.id=sc.actor
 where sc.singleton and sc.enabled and sc.first_month<=m and p.active and not p.frozen and p.approval_status='approved' and p.is_platform_owner and p.role::text='admin')
 or exists(select 1 from halaqati_awards_private.runs where month=m) or exists(select 1 from public.monthly_award_months where month=m and status='approved') then return jsonb_build_object('skipped',true,'month',m); end if;
 return public.rc46_compute_awards_legacy_internal(m);
end $$;
revoke all on function public.rc46_cron_compute() from public,anon,authenticated;

-- ==== certificates | blob 839ee5c0edc40105137b9d28670313143ec67352 ====
-- REVIEW/STAGING ONLY. Reuse the official RC24 numbering and revision system.

create table halaqati_awards_private.certificate_links(
 month date not null,
 halaqa_id uuid not null,
 track text not null,
 student_id uuid not null,
 run_id bigint not null references halaqati_awards_private.runs(id) on delete restrict,
 certificate_id uuid not null unique references public.certificates(id) on delete restrict deferrable initially deferred,
 primary key(month,halaqa_id,track,student_id)
);
alter table halaqati_awards_private.certificate_links enable row level security;
revoke all on table halaqati_awards_private.certificate_links from public,anon,authenticated;
-- Preserve the RC121 invariants. A secondary-scope exception can only be
-- backed by a private reservation tied to an approved result, not client JSON.
create or replace function public.rc121_certificate_scope_guard() returns trigger
language plpgsql security definer set search_path='' as $$
declare student_halaqa uuid; source_plan uuid; source_type text;
begin
 select s.halaqa_id into student_halaqa from public.students s where s.id=new.student_id;
 if not found then raise exception 'RC12.1: certificate student not found'; end if;
 if new.halaqa_id is null then new.halaqa_id:=student_halaqa;
 elsif student_halaqa is distinct from new.halaqa_id and not (
  new.certificate_type='achievement' and new.series_key='monthly' and new.source_plan_id is null and new.source_phase_id is null
  and exists(select 1 from halaqati_awards_private.certificate_links l join halaqati_awards_private.runs a on a.id=l.run_id
   join halaqati_awards_private.results r on r.run_id=a.id and r.student_id=l.student_id
   where l.certificate_id=new.id and l.student_id=new.student_id and l.halaqa_id=new.halaqa_id
   and a.halaqa_id=l.halaqa_id and a.month=l.month and a.track=l.track and a.status='approved' and r.winner and r.certificate)
 ) then raise exception 'RC12.1: certificate halaqa does not match student halaqa' using errcode='23514'; end if;
 if new.source_phase_id is not null then
  select p.plan_id,p.phase_type into source_plan,source_type from public.smart_plan_phases p where p.id=new.source_phase_id;
  if not found then raise exception 'RC12.1: source phase not found'; end if;
  if new.source_plan_id is null then new.source_plan_id:=source_plan;
  elsif new.source_plan_id is distinct from source_plan then raise exception 'RC12.1: source phase does not belong to source plan'; end if;
  if new.certificate_type in ('hifz','sard') and source_type is distinct from new.certificate_type then raise exception 'RC12.1: certificate type does not match source phase'; end if;
 end if;
 if new.source_plan_id is not null and not exists(select 1 from public.smart_plans sp where sp.id=new.source_plan_id and sp.halaqa_id=student_halaqa and (sp.student_id is null or sp.student_id=new.student_id)) then raise exception 'RC12.1: source plan does not belong to certificate student/halaqa'; end if;
 if tg_op='INSERT' and new.status='draft' and new.certificate_number is not null then raise exception 'RC12.1: draft certificate numbers are allocated only at issue time'; end if;
 if tg_op='UPDATE' and old.status='draft' and new.status='draft' and new.certificate_number is distinct from old.certificate_number then raise exception 'RC12.1: draft certificate number cannot be edited directly'; end if;
 return new;
end $$;
revoke all on function public.rc121_certificate_scope_guard() from public,anon,authenticated;
create function halaqati_awards_private.issue_award_certificate(p_run bigint,p_student uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare rr halaqati_awards_private.runs%rowtype; res halaqati_awards_private.results%rowtype;
 link halaqati_awards_private.certificate_links%rowtype; cid uuid; c public.certificates%rowtype;
 rev public.certificate_revisions%rowtype; h_name text; center_name text; teachers text; supervisors text; title_value text;
 snapshot_value jsonb; issue_day date:=(now() at time zone 'Asia/Gaza')::date;
begin
 select * into rr from halaqati_awards_private.runs where id=p_run;
 if not found or not halaqati_awards_private.admin_scope(rr.halaqa_id) then raise exception 'not allowed' using errcode='42501'; end if;
 perform halaqati_awards_private.lock_scope(rr.month,rr.halaqa_id,rr.track);
 if rr.status<>'approved' or p_run is distinct from (select id from halaqati_awards_private.runs where month=rr.month and halaqa_id=rr.halaqa_id and track=rr.track order by id desc limit 1) then raise exception 'latest scope must be approved' using errcode='55000'; end if;
 select * into res from halaqati_awards_private.results where run_id=p_run and student_id=p_student and certificate and winner;
 if not found then raise exception 'student is not eligible for a certificate' using errcode='42501'; end if;
 select * into link from halaqati_awards_private.certificate_links where month=rr.month and halaqa_id=rr.halaqa_id and track=rr.track and student_id=p_student;
 if found then
  select * into c from public.certificates where id=link.certificate_id;
  if c.status<>'issued' then raise exception 'existing certificate requires manual archive review' using errcode='55000'; end if;
  if not exists(select 1 from halaqati_awards_private.results r where run_id=link.run_id and student_id=p_student and rank is not distinct from res.rank and name=res.name and grade->'score' is not distinct from res.grade->'score') then raise exception 'approved award changed; revise existing certificate in archive' using errcode='55000'; end if;
 else
  -- For a secondary award, verify membership during the award month, including
  -- a participant who has since withdrawn. The reserved link is not client-writable.
  if not exists(select 1 from public.students where id=p_student and halaqa_id=rr.halaqa_id)
   and not exists(select 1 from public.student_halaqa_memberships m join public.halaqas h on h.id=m.halaqa_id
    where m.student_id=p_student and m.halaqa_id=rr.halaqa_id and h.halaqa_type<>'regular'
     and m.joined_at<(rr.month+interval '1 month')::date and (m.ended_at is null or m.ended_at>=rr.month)
     and (m.status='active' or m.ended_at is not null)) then raise exception 'no matching program membership' using errcode='42501'; end if;
  select h.name,coalesce(nullif(btrim(ce.name),''),h.name) into h_name,center_name from public.halaqas h left join public.centers ce on ce.id=h.center_id where h.id=rr.halaqa_id;
  select coalesce(string_agg(distinct p.full_name,'، ' order by p.full_name),'') into teachers from public.halaqa_teachers ht join public.profiles p on p.id=ht.teacher_id where ht.halaqa_id=rr.halaqa_id and p.active and not p.frozen;
  select coalesce(string_agg(distinct p.full_name,'، ' order by p.full_name),'') into supervisors from public.halaqa_supervisors hs join public.profiles p on p.id=hs.supervisor_id where hs.halaqa_id=rr.halaqa_id and p.active and not p.frozen;
  title_value:='شهادة التميز الشهري';
  snapshot_value:=jsonb_build_object('schema','halaqati_certificate_render_v2','student_id',res.student_id,'student_name',res.name,
   'center_name',center_name,'halaqa_name',h_name,'certificate_type','achievement','series_key','monthly','title',title_value,
   'intro','تتشرف '||h_name||' بمنح هذه الشهادة للطالب','achievement','لحصوله على المركز '||res.rank||' في التكريم الشهري لشهر '||to_char(rr.month,'YYYY-MM')||'، بدرجة '||(res.grade->>'score')||' من 100.',
   'dua','بارك الله في علمه وعمله.','issue_date',issue_day,'official_number','','teacher_name',teachers,'supervisor_name',supervisors,
   'style','{}'::jsonb,'asset_refs',jsonb_build_object('policy','local_only'),
   'source',jsonb_build_object('month',to_char(rr.month,'YYYY-MM'),'rank',res.rank,'track',rr.track,'category_name',res.category_name,'award_run_id',p_run),'renderer_version','rc24');
  cid:=gen_random_uuid();
  insert into halaqati_awards_private.certificate_links values(rr.month,rr.halaqa_id,rr.track,p_student,p_run,cid);
  insert into public.certificates(id,student_id,halaqa_id,certificate_type,title,issue_date,status,series_key,snapshot,created_by)
  values(cid,p_student,rr.halaqa_id,'achievement',title_value,issue_day,'draft','monthly','{}',auth.uid());
  perform public.rc24_issue_certificate(cid,'monthly',issue_day,snapshot_value);
  select * into c from public.certificates where id=cid and status='issued';
  if not found then raise exception 'certificate not issued' using errcode='55000'; end if;
 end if;
 select * into rev from public.certificate_revisions where id=c.current_revision_id and certificate_id=c.id;
 if not found then raise exception 'certificate revision missing' using errcode='55000'; end if;
 return jsonb_build_object('record',to_jsonb(c),'revision',to_jsonb(rev));
end $$;
revoke all on function halaqati_awards_private.issue_award_certificate(bigint,uuid) from public,anon,authenticated;
grant execute on function halaqati_awards_private.issue_award_certificate(bigint,uuid) to authenticated;
create function public.rc_awards_v2_issue_certificate(p_run bigint,p_student uuid) returns jsonb
language sql security invoker set search_path='' as $$select halaqati_awards_private.issue_award_certificate(p_run,p_student)$$;
revoke all on function public.rc_awards_v2_issue_certificate(bigint,uuid) from public,anon,authenticated;
grant execute on function public.rc_awards_v2_issue_certificate(bigint,uuid) to authenticated;

-- ==== QCF reference data, same pinned Android binary; no network ====
CREATE TABLE halaqati_awards_private.qcf_ayah_layout(surah integer NOT NULL,ayah integer NOT NULL,page integer NOT NULL CHECK(page BETWEEN 1 AND 604),first_line integer NOT NULL CHECK(first_line BETWEEN 1 AND 15),last_line integer NOT NULL CHECK(last_line BETWEEN first_line AND 15),PRIMARY KEY(surah,ayah));
ALTER TABLE halaqati_awards_private.qcf_ayah_layout ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE halaqati_awards_private.qcf_ayah_layout FROM PUBLIC,anon,authenticated;
DO $qcf$
DECLARE b bytea:=decode('AAEiAAEzAAFEAAFEAAFVAAFWAAFoAAIzAAI0AAJFAAJWAAJ4AAMSAAMjAAM0AANWAANnAAN4AAOJAAObAAO9AAPeAAPvAAQSAAQjAAQ1AARYAASJAAScAATOAATvAAUUAAVJAAWbAAW9AAXfAAYTAAY1AAZWAAZpAAaaAAasAAbOAAbvAAcSAAcjAAdFAAdXAAd4AAeJAAeaAAe7AAfMAAfeAAfvAAgTAAg0AAhFAAhmAAh3AAiLAAi8AAjNAAjfAAkTAAk1AAlYAAmfAAoTAAo1AApXAAp4AAqJAAqbAArOAArvAAsSAAskAAtFAAtnAAt6AAu9AAvfAAwRAAwjAAw1AAxoAAyKAAyrAAy/AA0SAA05AA2aAA2+AA3vAA4TAA5GAA56AA6rAA6/AA8SAA8jAA9GAA9oAA+aAA+rAA/NAA/fABAZABCaABC8ABDPABESABEkABFGABFqABGsABHOABHvABIUABJHABJ4ABKaABKrABK+ABLvABMTABM1ABNWABNoABOKABOsABPfABQSABQkABRGABRoABSJABSbABS+ABTvABUSABUlABVnABWJABWaABW+ABXvABYTABY4ABaMABbPABcSABcjABc1ABdXABd7ABe9ABfeABfvABgSABgjABhEABhWABhoABiKABi8ABjNABjuABj/ABkVABlYABmaABmsABneABnvABoTABo0ABpWABppABqcABrOABrvABsXABt7ABu8ABvOABvvABwSABwkABxHAByNABzfAB0YAB2KAB2+AB3vAB4TAB40AB5FAB5YAB6JAB6fAB8UAB9IAB+JAB+sAB/eAB/vACATACBFACBnACB5ACCaACCsACDNACDvACESACEkACFaACGtACHfACITACI6ACKsACLPACMTACNIACObACPOACPvACQSACQjACQ0ACRIACSNACTfACUVACVZACWfACYTACZJACacACbPACcSACcjACdHACd4ACeJACecACfdACffACgWAChrACjPACkYACmKACmuACnvACoWACpoACqNACrfACsUACtIACuPACwUACxXACx6ACyrACy/AC0UAC1IAC2MAC3NAC3vAC4SAC4lAC5ZAC6dAC7fAC8VAC9WAC95AC+aAC+sAC/OAC/vADAfADEUADFHADF6ADGvADIzADIzADI0ADJGADJnADJ4ADKNADLeADLvADMSADMkADNFADNpADOcADPPADQSADQjADQ1ADRYADSLADTOADTvADUSADU0ADVGADVoADWKADW9ADXfADYTADY1ADZWADZnADZ4ADaJADasADbPADcSADckADdGADdoADeKADerADe9ADffADgRADgjADhEADhZADisADjNADjfADkSADkiADk2ADloADmJADmaADmsADnMADnfADoSADoiADo2ADpnADqKADqrADrNADreADrvADsSADskADtHADt4ADuLADvMADvfADwUADxHADx5ADydADzeADzvAD0UAD1FAD1YAD2JAD2aAD2rAD29AD3fAD4SAD4kAD5WAD5nAD54AD6KAD68AD7OAD7vAD8SAD80AD9IAD+JAD+rAD+9AD/eAD/vAEARAEAlAEBWAEBqAECsAEDOAEDvAEESAEE1AEFYAEGcAEHOAEHvAEISAEIjAEI1AEJWAEJ4AEKJAEKrAEK8AELOAELvAEL/AEMSAEMkAENHAEN5AEOaAEO7AEPMAEPfAEQRAEQTAEQ0AERHAER6AESsAETOAETvAEUSAEUzAEU2AEVrAEXPAEYYAEaKAEauAEbvAEcRAEcUAEdGAEdoAEeJAEeqAEetAEffAEgRAEglAEhXAEh4AEiKAEisAEjNAEjvAEkSAEkjAElGAElnAEl5AEmcAEnPAEoTAEo0AEpHAEqJAEqcAErPAEsTAEs1AEtWAEtoAEuKAEu8AEvOAEvvAEwWAExnAEx3AEyKAEyuAEzvAE01AE1WAE15AE2aAE2sAE3PAE4TAE40AE5WAE5oAE6PAE8bAE+9AE/vAFATAFBFAFBoAFCLAFC/AFETAFE0AFFXAFF/AFIWAFJtAFLvAFMSAFMjAFM2AFNoAFOJAFOtAFPfAFQWAFRpAFSdAFTfAFUTAFU0AFVGAFVnAFV5AFWeAFXvAFYRAFYmAFZpAFaaAFa8AFbNAFbfAFcRAFciAFckAFdVAFdoAFeKAFetAFffAFgUAFhGAFhoAFiKAFitAFjfAFkTAFk0AFlEAFlXAFl4AFmJAFmbAFm9AFnfAFoTAFpGAFpqAFquAFrvAFsSAFskAFtWAFtpAFusAFvOAFvvAFwSAFwkAFxHAFx7AFzPAF0YAF2KAF2vAF4UAF5FAF5YAF6JAF6qAF6tAF7fAF8YAF+bAF++AF/vAGARAGAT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ALYUALZJALabALa+ALbvALcSALckALdIALeKALesALfNALfvALgSALgkALhVALhnALh4ALiJALiqALi+ALjvALkSALkkALlFALlYALmLALm9ALneALnvALoTALo0ALpJALqbALq9ALrfALsiALs0ALtHALuKALutALvfALwTALxGALxnALx4ALyKALytALzfAL0SAL0jAL1GAL1oAL2LAL29AL3vAL4SAL4jAL41AL5aAL6tAL7fAL8SAL8lAL9ZAL+cAL/PAMASAMAkAMBIAMCLAMC/AMEUAMFYAMGKAMGvAMISAMI2AMJnAMKJAMKrAMK9AMLfAMMSAMMkAMNGAMNoAMOLAMO8AMPPAMQSAMQ0AMRFAMRXAMR5AMScAMTPAMUSAMUkAMVGAMVoAMWKAMWtAMXfAMYVAMZZAMacAMbfAMcSAMcnAMd4AMeaAMerAMfNAMffAMgTAMg2AMhnAMh6AMirAMjNAMjfAMkSAMkkAMlFAMloAMmKAMm9AMnfAMoUAMpHAMp4AMqaAMqsAMrPAMsUAMtHAMt4AMuaAMusAMvOAMvvAMwUAMxGAMxpAMyaAMy/AM0UAM1GAM1pAM2bAM28AM3fAM4UAM5FAM5aAM69AM7fAM8TAM81AM9nAM95AM+cAM/OAM/vANAzANA2ANBoANCbANDOANDvANESANEjANE1ANFXANF5ANGcANHOANHvANIUANJGANJ4ANKLANK9ANLvANMSANM3ANN5ANOuANPvANQSANQlANRXANR4ANSaANStANTeANTvANUSANUkANVWANVoANWJANWrANXNANXeANXvANYRANYjANY1ANZWANZoANaIANaaANa8ANbNANbeANbvANcTANc0ANdFANdWANd4ANeKANesANfPANgRANgiANgkANhFANhYANiKANitANjeANjvANkUANlFANlnANmKANmrANnMANneANnvANoRANoSANokANpFANpXANp4ANqZANqqANqsANrPANsSANslANtWANtnANuKANusANvdANvuANv/ANwTANw0ANxWANxnANyJANyaANy9ANzeANzvAN0TAN01AN1WAN2ZAN2qAN2tAN3dAN3fAN4SAN4mAN5oAN6aAN6rAN7NAN7fAN8SAN80AN9GAN9nAN+LAN++AN/vAOATAOA0AOBFAOBXAOB4AOCZAOCqAOC9AODvAOETAOE0AOFHAOF4AOGJAOGbAOG8AOHeAOHvAOISAOI0AOJGAOJnAOKJAOKsAOLOAOLvAOMSAOM0AONGAONoAOOaAOOrAOPOAOPvAOQSAOQjAOQ0AORWAOR4AOSJAOSbAOS9AOTvAOUTAOU1AOVWAOVoAOWJAOWrAOW8AOXOAOXvAOYSAOYjAOY0AOZVAOZWAOZoAOaKAOa7AObMAObPAOcSAOcjAOc2AOdoAOeKAOesAOfPAOgTAOg0AOhGAOhoAOiKAOisAOjdAOjuAOjvAOkSAOkjAOk0AOlGAOl4AOmJAOmqAOmrAOm8AOnNAOnvAOoSAOo0AOpWAOpnAOp5AOqbAOq7AOrOAOrvAOsRAOsjAOs1AOtWAOtmAOt4AOu7AOu8AOvOAOvvAOwSAOwlAOxWAOxnAOyJAOybAOy8AOzNAOzeAOzvAO0SAO0jAO01AO1XAO15AO2aAO2uAO3vAO4TAO41AO5YAO6KAO6rAO68AO7NAO7vAO8UAO9GAO9nAO+JAO+aAO+tAO/fAPATAPA0APBYAPCKAPCsAPDfAPERAPEjAPE1APFXAPF4APGJAPGbAPHOAPHvAPISAPIjAPJEAPJGAPJnAPJ4APKaAPKrAPK8APLNAPLvAPMSAPMlAPNYAPOLAPO+APPvAPQSAPQjAPQ0APRFAPRmAPRnAPSLAPS+APTvAPUSAPUlAPVnAPWJAPWbAPW8APXeAPXvAPYTAPY1APZnAPZ5APaaAParAPbNAPbfAPb/APcSAPcjAPc0APdGAPdqAPetAPffAPf/APgRAPgjAPg0APhFAPhXAPh6APi9APjfAPk0APlHAPl5APmcAPnPAPoTAPo1APpWAPpnAPp5APqcAPrNAPrfAPsTAPs0APtIAPuNAPvfAPwSAPwiAPw0APxGAPxoAPyIAPybAPy9APzeAPzvAP0RAP0kAP1JAP2bAP2+AP3vAP4TAP41AP5nAP55AP6qAP6sAP7OAP7vAP8SAP9WAP94AP+KAP+tAP/fAQAUAQBGAQBnAQB7AQDPAQETAQFFAQFoAQGJAQGaAQGrAQG9AQHfAQISAQIiAQI2AQJsAQLOAQLvAQMSAQMkAQNGAQNnAQN4AQOJAQObAQO+AQPvAQQSAQQkAQRFAQRYAQSaAQSsAQTNAQTeAQTvAQUSAQUlAQVXAQV4AQWKAQWrAQW8AQXNAQXeAQXvAQYzAQY0AQZFAQZWAQZnAQZ4AQaJAQaaAQaqAQa7AQa8AQbNAQbdAQbuAQb/AQcRAQciAQcjAQc0AQdFAQdWAQdoAQeIAQeZAQeqAQerAQe8AQfNAQfeAQfvAQf/AQgRAQgSAQgzAQg0AQhEAQhFAQhVAQhWAQh3AQh4AQiJAQiZAQiqAQirAQi7AQjMAQjdAQjuAQjvAQj/AQkRAQkSAQkjAQk0AQlFAQlVAQlmAQlnAQl4AQmIAQmJAQmaAQmqAQmsAQnNAQneAQnuAQn/AQn/AQoRAQoSAQoiAQojAQo0AQpEAQpFAQpVAQpmAQpnAQp3AQqIAQqJAQqZAQqrAQq8AQrNAQreAQrvAQr/AQsRAQsSAQsiAQsjAQszAQs0AQtFAQtWAQtmAQuZAQurAQu8AQvNAQveAQv/AQwSAQwjAQxFAQxWAQxoAQybAQy8AQzfAQ0SAQ0iAQ0zAQ00AQ1VAQ1WAQ1nAQ15AQ2aAQ2rAQ29AQ3fAQ4TAQ41AQ5WAQ5oAQ6aAQ68AQ7OAQ7/AQ8TAQ9HAQ94AQ+aAQ+8AQ/NAQ/fAQ//ARASARAjARBFARBWARBnARB4ARCaARCrARC8ARDNARDeARDvARERARETAREzARFEARFWARFnARGKARGsARHOARHvARISARIjARJFARJWARJpARKaARK9ARLfARMSARMjARM2ARNpARObARPOARPvARQTARRHARR4ARSJARSaARS8ARTOARTvARUSARUlARVXARWKARWtARXvARYTARY0ARZGARZoARaZARarARa8ARbOARbvARcSARc0ARdFARdoAReaARe8ARfNARffARgSARglARhWARh4ARiLARi9ARjeARjvARkSARkjARlEARlVARlnARl5ARmbARnNARneARn/ARo1ARpWARp3ARqJARqbARq8ARrfARsSARsjARtEARtVARtoARuKARuqARu9ARveARvvARwSARwkARxFARxXARx4ARyKARysARzNARzeARzvAR0SAR0jAR00AR1GAR1nAR15AR2bAR28AR3NAR3vAR3/AR4SAR4jAR5EAR5VAR5mAR5oAR6KAR6rAR7NAR7eAR7/AR8RAR8UAR9FAR9XAR94AR+KAR+rAR++AR/vASATASA1ASBnASB5ASCaASCtASDeASDvASESASEkASFGASFoASGKASGrASG9ASHeASHvASISASIjASI1ASJWASJ4ASKJASKaASK8ASLNASLeASLvASMRASMTASNFASNWASNnASN5ASObASO9ASPeASPvASQTASRFASRXASSJASSbASS9ASTeASTvASURASUiASU0ASVFASVWASVoASWJASXMASXeASX/ASX/ASYSASYjASY0ASZVASZWASZ4ASaJASaaASarASbNASbvAScSASc2ASdpASeeASfvASgUAShIASiJASiaASi7ASjOASjvASkUASlHASl4ASmLASm9ASneASnvASoSASojASo0ASpVASpXASp4ASqJASqbASq8ASrNASrfASsSASsjASs1AStYASuLASu8ASveASvvASwSASwkASxGASx6ASysASzNASzeASzvAS0SAS0kAS1FAS1WAS1nAS14AS2IAS2JAS2aAS28AS3NAS3eAS3vAS4RAS4TAS41AS5WAS5oAS6KAS6rAS6+AS7/AS8RAS8SAS8kAS9FAS9WAS9mAS9oAS+IAS+JAS+aAS+sAS/NAS/fAS//ATASATAjATAzATA0ATBWATBmATB4ATCJATCaATCrATC8ATDNATDfATEzATEzATE0ATFFATFnATF4ATGJATGrATG9ATHeATHvATIRATIiATIjATI0ATJFATJWATJnATJ4ATKJATKbATK8ATLNATLuATL/ATMSATMjATNFATNWATNnATN4ATOJATOaATOrATO8ATPNATPeATPvATQSATQiATQzATQ0ATRWATRnATR4ATSJATSaATS8ATTNATTuATT/ATURATUSATUjATU0ATVFATVVATVYATWJATWrATW8ATXNATXeATXvATYSATYjATY0ATZFATZWATZnATZ4ATaJATaaATa7ATbOATbvATcRATciATcjATc0ATdFATdWATdnATd3ATeIATeJATeaATeqATerATe8ATfMATfdATfeATfvATf/ATgSATgjATg0ATh3ATh3ATh4ATiIATiZATiaATirATi8ATjMATjOATjuATjvATkRATkSATkjATk0ATlFATlWATlnATl3ATl4ATmJATmaATmqATmrATm7ATm8ATnMATnMATnNATndATndATneATnuATnuATnvATn/AToRAToTATo2ATp3ATp4ATqIATqJATqaATqqATq9ATreATruATrvATr/ATsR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','base64'); counts integer[]:=ARRAY[7,286,200,176,120,165,206,75,129,109,123,111,43,52,99,128,111,110,98,135,112,78,118,64,77,227,93,88,69,60,34,30,73,54,45,83,182,88,75,85,54,53,89,59,37,35,38,29,18,45,60,49,62,55,78,96,29,22,24,13,14,11,11,18,12,12,30,52,52,44,28,28,20,56,40,31,50,40,46,42,29,19,36,25,22,17,19,26,30,20,15,21,11,8,8,19,5,8,8,11,11,8,3,9,5,4,7,3,6,3,5,4,5,6]; i integer:=0; s integer; a integer; pg integer; fl integer; ll integer;
BEGIN
 IF octet_length(b)<>18708 OR encode(sha256(b),'hex')<>'cce7cd58921b99196ed2a9f081572e3bde2211f2d9ea09fabf1bde6eff8986c4' THEN RAISE EXCEPTION 'QCF asset hash mismatch'; END IF;
 FOR s IN 1..114 LOOP FOR a IN 1..counts[s] LOOP
 pg:=get_byte(b,i)*256+get_byte(b,i+1); fl:=get_byte(b,i+2)>>4; ll:=get_byte(b,i+2)&15;
 INSERT INTO halaqati_awards_private.qcf_ayah_layout VALUES(s,a,pg,fl,ll); i:=i+3;
 END LOOP; END LOOP;
 IF i<>18708 THEN RAISE EXCEPTION 'QCF asset length mismatch'; END IF;
END $qcf$;

-- ==== range | blob af92524c0880e735e3772fa54ddcc195bb9019e7 ====
-- STAGING ONLY. Install generated QCF layout after the existing awards proposals.
-- The actual Android QCF asset supplies every ayah's page/line coordinates.

create function halaqati_awards_private.route_position(s integer,a integer,route text) returns integer
language sql immutable set search_path='' as $$
 select (case when route='reverse_surahs_forward_ayahs' then 200-s else s end)*1000+a
$$;
create function halaqati_awards_private.range_keys(a integer,b integer,route text) returns integer[]
language sql stable security definer set search_path='' as $$
 select coalesce(array_agg(distinct ((q.page-1)*15+l)),'{}'::integer[])
 from halaqati_awards_private.qcf_ayah_layout q cross join lateral generate_series(q.first_line,q.last_line) l
 where halaqati_awards_private.route_position(q.surah,q.ayah,route) between a and b
$$;
-- A passing recitation advances the frontier; a repeat inside it adds no pages.
-- Reverse surah order still traverses each surah's ayahs forwards.
create or replace function halaqati_awards_private.covered_lines(s uuid,h uuid,p uuid,f uuid,k text,lo date,hi date) returns numeric
language plpgsql stable security definer set search_path='' as $$
declare plan_json jsonb; phase_json jsonb; route text; cycle boolean; r record; rows jsonb:='[]'; v jsonb;
 first_pos integer; terminal_pos integer; base_pos integer; frontier integer; sp integer; ep integer;
 covered integer[]:='{}'; fresh integer[]; evaluation text; density numeric; accepted boolean;
begin
 select to_jsonb(x) into plan_json from public.smart_plans x where x.id=p;
 if plan_json is null then return null; end if;
 if f is not null then select to_jsonb(x) into phase_json from public.smart_plan_phases x where x.id=f; end if;
 route:=coalesce(nullif(phase_json->'settings'->>'route_direction',''),
  case when k='sard' then nullif(plan_json->'settings'->>'sard_route_direction','') end,
  nullif(plan_json->'settings'->>'route_direction',''),
  case when k='tathbit' then 'forward_surahs_forward_ayahs' else 'reverse_surahs_forward_ayahs' end);
 if route not in ('forward_surahs_forward_ayahs','reverse_surahs_forward_ayahs') then return null; end if;
 cycle:=k='tathbit' and (coalesce(plan_json->'settings'->>'tathbit_cycle_mode','')='continuous'
  or (coalesce(plan_json->'settings'->>'tathbit_cycle_mode','')='' and plan_json->'settings'->>'continuation_mode'='last_activity'
  and plan_json->>'range_end_surah' is null
  and coalesce(nullif(plan_json->'selected_surahs','null'::jsonb),'[]')='[]'::jsonb
  and coalesce(nullif(plan_json->'selected_juz','null'::jsonb),'[]')='[]'::jsonb
  and coalesce(nullif(plan_json->'selected_rubs','null'::jsonb),'[]')='[]'::jsonb));
 first_pos:=halaqati_awards_private.route_position(case when route='reverse_surahs_forward_ayahs' then 114 else 1 end,1,route);
 terminal_pos:=halaqati_awards_private.route_position(case when route='reverse_surahs_forward_ayahs' then 1 else 114 end,case when route='reverse_surahs_forward_ayahs' then 7 else 6 end,route);
 for r in select e.*,se.session_date from public.recitation_entries e join public.sessions se on se.id=e.session_id
 where e.student_id=s and se.halaqa_id=h and se.session_date between lo and least(hi,current_date)
 and se.status='closed' and (case k when 'hifz' then e.activity_type::text in ('new_hifz','hifz') when 'sard' then e.activity_type::text='sard' when 'tathbit' then e.activity_type::text in ('tathbit','review_far') else false end)
 order by se.session_date,e.created_at,e.id loop
  -- Reject conflicting tags; untagged legacy rows may be matched by the single
  -- effective phase/plan selected by the caller (same activity and period).
  if r.plan_id is not null and r.plan_id<>p or r.selection_data->>'smart_plan_id' is not null and r.selection_data->>'smart_plan_id'<>p::text then continue; end if;
  if f is not null and (r.phase_id is not null and r.phase_id<>f or r.selection_data->>'smart_plan_phase_id' is not null and r.selection_data->>'smart_plan_phase_id'<>f::text) then continue; end if;
  evaluation:=lower(coalesce(r.evaluation::text,''));
  if evaluation in ('','not_rated') and coalesce(r.pages_count,0)>0 then
   density:=(coalesce((to_jsonb(r)->>'mistakes')::numeric,0)+coalesce((to_jsonb(r)->>'prompts')::numeric,0)*0.25)/greatest(1,r.pages_count);
   evaluation:=case when 100-density*15>85 then 'excellent' when 100-density*15>=75 then 'very_good' when 100-density*15>=70 then 'good' else 'repeat' end;
  end if;
  if evaluation in ('repeat','weak','إعادة','ضعيف') then continue; end if;
  accepted:=evaluation in ('good','very_good','excellent') or coalesce((plan_json->>'quality_gate_enabled')::boolean,true)=false;
  if not accepted then return null; end if;
  if not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah=r.start_surah and ayah=r.start_ayah)
   or not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah=r.end_surah and ayah=r.end_ayah) then return null; end if;
  sp:=halaqati_awards_private.route_position(r.start_surah,r.start_ayah,route);
  ep:=halaqati_awards_private.route_position(r.end_surah,r.end_ayah,route);
  if ep<sp then return null; end if;
  if base_pos is null then base_pos:=sp; elsif not cycle then base_pos:=least(base_pos,sp); end if;
  rows:=rows||jsonb_build_array(jsonb_build_object('s',sp,'e',ep));
 end loop;
 if exists(select 1 from public.smart_plan_events e where e.student_id=s and e.plan_id=p and e.event_date between lo and hi and (f is null or e.phase_id=f or e.phase_id is null) and e.event_type in ('manual_credit','manual_debit')) then return null; end if;
 for v in select value from jsonb_array_elements(rows) loop
  sp:=(v->>'s')::int; ep:=(v->>'e')::int;
  if cycle and frontier=terminal_pos and sp=first_pos then
   fresh:=halaqati_awards_private.range_keys(first_pos,ep,route);
  elsif frontier is null or ep>frontier then
   fresh:=halaqati_awards_private.range_keys(coalesce(frontier,base_pos),ep,route);
  else continue; end if;
  select coalesce(array_agg(distinct x),'{}'::int[]) into covered from unnest(covered||fresh) x;
  frontier:=ep;
 end loop;
 return cardinality(covered)::numeric/15;
end $$;
revoke all on function halaqati_awards_private.route_position(integer,integer,text),halaqati_awards_private.range_keys(integer,integer,text),halaqati_awards_private.covered_lines(uuid,uuid,uuid,uuid,text,date,date) from public,anon,authenticated;

-- ==== tathbit_freeze_range | blob 74d6dcbadb5471060030fe4992c4cb8b7b8b6bb4 ====
-- REVIEW/STAGING ONLY. Replace the known live RC152 function after range migration.
-- Preserve frozen records; no historical recalculation. Unknown evidence stays null.

CREATE OR REPLACE FUNCTION public.rc152_roll_tathbit_months_core()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_frozen int := 0; v_created int := 0;
  v_month_start date := date_trunc('month', current_date)::date;
  v_month_end date := (date_trunc('month', current_date) + interval '1 month - 1 day')::date;
  r record;
  v_anchor record;
  v_next jsonb;
  v_route text;
  v_continuous boolean;
begin
  perform pg_advisory_xact_lock(hashtext('halaqati:rc152_roll_tathbit_months_core'));
  -- RC43: an auto-extended plan of an earlier month never blocks the new month: it ends on the last day of its own month,
  -- so the freeze below closes it with the pages the student actually did and the new month's plan is created.
  update public.smart_plans p
     set end_date = (p.period_month + interval '1 month - 1 day')::date, updated_at = now()
   where p.plan_type = 'tathbit' and p.frozen_at is null and p.status <> 'archived' and coalesce(p.legacy, false) = false
     and p.period_month is not null and p.period_month < v_month_start and p.end_date >= v_month_start;

  with done as (
    select p.id,p.target_pages,
      halaqati_awards_private.covered_lines(p.student_id,coalesce(p.halaqa_id,st.halaqa_id),p.id,null,'tathbit',p.start_date,p.end_date) as pages,
      (select count(*) from public.recitation_entries e join public.sessions se on se.id=e.session_id
       where e.plan_id=p.id and se.status='closed' and se.session_date between p.start_date and p.end_date
       and e.activity_type::text in ('tathbit','review_far') and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')) as sessions
    from public.smart_plans p join public.students st on st.id=p.student_id
    where p.plan_type='tathbit' and p.frozen_at is null and p.end_date<current_date and p.status<>'archived'
      and coalesce(p.legacy,false)=false
  )
  update public.smart_plans p set status='completed',frozen_at=now(),
   frozen_summary=jsonb_build_object('completed_pages',d.pages,'target_pages',d.target_pages,
      'recitations',d.sessions,'percent',case when d.target_pages>0 and d.pages is not null then round(least(100,d.pages*100.0/d.target_pages),1) end,
      'frozen_on',current_date,'calculation','qcf_range_v1')
  from done d where d.id=p.id;
  get diagnostics v_frozen = row_count;

  for r in
    select distinct on (s.id) s.id as sid, s.halaqa_id as shalaqa, p.*
      from public.students s
      join public.smart_plans p on p.student_id = s.id and p.plan_type = 'tathbit' and p.legacy = false
     where s.track_code = 'tathbit' and coalesce(s.status::text, 'active') = 'active' and s.withdrawn_at is null
       and exists (select 1 from public.halaqas h where h.id=s.halaqa_id and coalesce(h.halaqa_type,'regular')='regular')
       and not exists (select 1 from public.smart_plans q
                        where q.student_id = s.id and q.plan_type = 'tathbit' and q.status <> 'archived'
                          and current_date between q.start_date and q.end_date)
     order by s.id, p.end_date desc
  loop
    select e.end_surah, e.end_ayah
      into v_anchor
      from public.recitation_entries e
      join public.sessions se on se.id = e.session_id and se.status <> 'cancelled'
     where e.student_id = r.sid
       and se.halaqa_id = r.shalaqa
       and se.session_date < v_month_start
       and e.activity_type::text in ('tathbit','review_far')
       and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
       and e.end_surah is not null and e.end_ayah is not null
     order by se.session_date desc, e.created_at desc
     limit 1;

    v_route := coalesce(nullif(r.settings->>'route_direction',''), 'forward_surahs_forward_ayahs');
    v_continuous := coalesce(r.settings->>'tathbit_cycle_mode' = 'continuous', false)
      or (coalesce(r.settings->>'tathbit_cycle_mode', '') = ''
          and r.settings->>'continuation_mode' = 'last_activity'
          and r.range_end_surah is null
          and coalesce(to_jsonb(r.selected_surahs), '[]'::jsonb) = '[]'::jsonb
          and coalesce(to_jsonb(r.selected_juz), '[]'::jsonb) = '[]'::jsonb
          and coalesce(to_jsonb(r.selected_rubs), '[]'::jsonb) = '[]'::jsonb);
    v_next := case when v_anchor.end_surah is not null then public.rc171_next_quran_location(v_anchor.end_surah, v_anchor.end_ayah, v_route) else null end;
    if v_anchor.end_surah is not null and v_next is null then
      if v_continuous and v_route = 'forward_surahs_forward_ayahs' and v_anchor.end_surah = 114 and v_anchor.end_ayah = 6 then
        v_next := jsonb_build_object('surah', 1, 'ayah', 1);
      elsif v_continuous and v_route = 'reverse_surahs_forward_ayahs' and v_anchor.end_surah = 1 and v_anchor.end_ayah = 7 then
        v_next := jsonb_build_object('surah', 114, 'ayah', 1);
      else
        -- A finite/invalid terminal is not permission to restore an old range.
        continue;
      end if;
    end if;

    insert into public.smart_plans (scope_type, halaqa_id, student_id, plan_type, review_tier, title, goal_unit,
      target_units, target_pages, start_date, end_date, schedule_weekdays, catch_up_weekday, max_daily_multiplier,
      auto_extend, quality_gate_enabled, minimum_evaluation, range_start_page, range_end_page, range_start_surah,
      range_start_ayah, range_end_surah, range_end_ayah, selected_surahs, selected_juz, selected_rubs,
      near_revision_pages, far_revision_pages, milestone_mode, milestone_requires_approval, delay_alert_days,
      home_prep_push, status, note, settings, created_by, period_month)
    values ('student', r.shalaqa, r.sid, 'tathbit', 'none',
      'خطة تثبيت ' || to_char(v_month_start, 'YYYY-MM'), r.goal_unit, r.target_units, r.target_pages,
      v_month_start, v_month_end, r.schedule_weekdays, r.catch_up_weekday, r.max_daily_multiplier,
      false, r.quality_gate_enabled, r.minimum_evaluation,
      case when v_next is null then r.range_start_page else null end,
      case when v_next is null then r.range_end_page else null end,
      coalesce((v_next->>'surah')::smallint, r.range_start_surah),
      coalesce((v_next->>'ayah')::smallint, r.range_start_ayah),
      case when v_next is null then r.range_end_surah else null end,
      case when v_next is null then r.range_end_ayah else null end,
      r.selected_surahs, r.selected_juz, r.selected_rubs,
      r.near_revision_pages, r.far_revision_pages, r.milestone_mode, r.milestone_requires_approval, r.delay_alert_days,
      r.home_prep_push, 'active', r.note,
      (r.settings - 'memorization_line_keys') || case when v_continuous then jsonb_build_object('tathbit_cycle_mode','continuous') else '{}'::jsonb end || jsonb_build_object(
        'rolled_from', r.id,
        'continuation_mode', 'last_activity',
        'continuation_anchor_surah', v_anchor.end_surah,
        'continuation_anchor_ayah', v_anchor.end_ayah
      ),
      r.created_by, v_month_start);
    v_created := v_created + 1;
  end loop;
  return jsonb_build_object('frozen', v_frozen, 'created', v_created);
end $function$;

-- Post-install invariants (inside transaction; no business-data writes)
DO $verify$
BEGIN
 IF (SELECT count(*) FROM halaqati_awards_private.qcf_ayah_layout)<>6236 THEN RAISE EXCEPTION 'QCF row count mismatch'; END IF;
 IF cardinality(halaqati_awards_private.range_keys(1001,1007,'forward_surahs_forward_ayahs'))=0 THEN RAISE EXCEPTION 'QCF range smoke test failed'; END IF;
 IF EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='halaqati_awards_private' AND c.relkind='r' AND (NOT c.relrowsecurity OR has_table_privilege('anon',c.oid,'SELECT,INSERT,UPDATE,DELETE') OR has_table_privilege('authenticated',c.oid,'SELECT,INSERT,UPDATE,DELETE'))) THEN RAISE EXCEPTION 'Private table RLS or grant check failed'; END IF;
 IF EXISTS(SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public' AND (p.proname LIKE 'rc_awards_v2_%' OR p.proname IN ('rc_award_policy_v2','rc_save_award_policy_v2')) AND has_function_privilege('anon',p.oid,'EXECUTE')) THEN RAISE EXCEPTION 'Anonymous RPC access detected'; END IF;
 IF EXISTS(SELECT 1 FROM halaqati_awards_private.scheduler_config WHERE enabled) THEN RAISE EXCEPTION 'Scheduler must remain disabled'; END IF;
END $verify$;
SELECT 'STAGING_DDL_CHECKS_PASSED_ROLLBACK_ONLY' AS result, (SELECT count(*) FROM halaqati_awards_private.qcf_ayah_layout) AS qcf_ayahs;
ROLLBACK;
