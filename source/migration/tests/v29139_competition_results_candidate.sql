-- Test-only lifecycle implementation. All writes use a shared domain lock; review/finalize use an exclusive lock.
-- shortcut: finalization briefly gates all V2 writes; benchmark 100k opportunities before promoting to production.
\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Isolated competition fixture required'; end if;
end $$;
create table competition_v2_private.reviews(
 contest_id uuid not null references competition_v2_private.contests(id), version int not null check(version>0),
 started_at timestamptz not null default now(), started_by uuid not null, reason text not null,
 primary key(contest_id,version)
);
create table competition_v2_private.review_rows(
 contest_id uuid not null, version int not null, student_key uuid not null, day date not null, prayer text not null,
 status text not null, fact_revision int not null, override_revision int not null,
 primary key(contest_id,version,student_key,day,prayer),
 foreign key(contest_id,version) references competition_v2_private.reviews(contest_id,version),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key)
);
create table competition_v2_private.signoffs(
 contest_id uuid not null, review_version int not null, actor_key uuid not null, signed_at timestamptz not null default now(),
 primary key(contest_id,review_version,actor_key),
 foreign key(contest_id,review_version) references competition_v2_private.reviews(contest_id,version)
);
create table competition_v2_private.result_versions(
 contest_id uuid not null, version int not null check(version>0), review_version int not null,
 finalized_at timestamptz not null default now(), finalized_by uuid not null, superseded_at timestamptz,
 primary key(contest_id,version),
 foreign key(contest_id,review_version) references competition_v2_private.reviews(contest_id,version)
);
create table competition_v2_private.results(
 contest_id uuid not null, version int not null, student_key uuid not null, name_snapshot text not null,
 points int not null, counted int not null, effective int not null, recorded int not null, eligible boolean not null,
 streak int not null, rank int, winner boolean not null,
 primary key(contest_id,version,student_key),
 foreign key(contest_id,version) references competition_v2_private.result_versions(contest_id,version),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key),
 check(points>=0 and points<=counted and counted<=effective and recorded>=counted),
 check((rank is not null)=eligible), check(not winner or eligible)
);
create index on competition_v2_private.results(contest_id,version,rank,student_key);
do $$ declare t text; begin
 foreach t in array array['reviews','review_rows','signoffs','result_versions','results'] loop
  execute format('alter table competition_v2_private.%I enable row level security',t);
 end loop;
end $$;
revoke all on all tables in schema competition_v2_private from public,anon,authenticated;

create function competition_v2_private.opportunities(p_contest uuid,p_student uuid default null)
returns table(student_key uuid,day date,prayer text,status text,fact_revision int,override_revision int)
language sql stable set search_path='' as $$
 select p.student_key, r.starts_on+days.offset_day, q.prayer,
  case when sp.contest_id is not null then 'suspended'
   when r.starts_on+days.offset_day<p.joined_on or (p.left_on is not null and r.starts_on+days.offset_day>p.left_on) then 'not_enrolled'
   when o.status='excused' then 'excused'
   when f.status is null then 'unrecorded'
   when f.status='not_prayed' then 'not_prayed'
   when f.status='outside_mosque' then 'outside_mosque'
   when o.status='condition_unmet' or (r.approved_mosques is not null and not(f.mosque=any(r.approved_mosques))) then 'condition_unmet'
   else 'qualified' end,
  case when sp.contest_id is not null or r.starts_on+days.offset_day<p.joined_on or (p.left_on is not null and r.starts_on+days.offset_day>p.left_on) then 0 else coalesce(f.revision,0) end,
  case when sp.contest_id is not null or r.starts_on+days.offset_day<p.joined_on or (p.left_on is not null and r.starts_on+days.offset_day>p.left_on) then 0 else coalesce(o.revision,0) end
 from competition_v2_private.rules r join competition_v2_private.participants p on p.contest_id=r.contest_id
 cross join lateral generate_series(0,r.ends_on-r.starts_on) days(offset_day)
 cross join unnest(r.prayers) q(prayer)
 left join competition_v2_private.prayer_facts f on f.student_key=p.student_key and f.day=r.starts_on+days.offset_day and f.prayer=q.prayer
 left join competition_v2_private.prayer_overrides o on o.contest_id=p_contest and o.student_key=p.student_key and o.day=r.starts_on+days.offset_day and o.prayer=q.prayer
 left join competition_v2_private.suspended_prayers sp on sp.contest_id=p_contest and sp.day=r.starts_on+days.offset_day and sp.prayer=q.prayer
 where r.contest_id=p_contest and r.version=1 and (p_student is null or p.student_key=p_student)
$$;
create function competition_v2_private.capture_review(p_contest uuid,p_reason text) returns jsonb
language plpgsql set search_path='' as $$
declare v int;
begin
 update competition_v2_private.contests set review_version=review_version+1,review_dirty=false,run_status='in_review'
 where id=p_contest returning review_version into v;
 insert into competition_v2_private.reviews(contest_id,version,started_by,reason) values(p_contest,v,auth.uid(),p_reason);
 insert into competition_v2_private.review_rows select p_contest,v,q.* from competition_v2_private.opportunities(p_contest) q;
 return jsonb_build_object('status','in_review','review_version',v);
end $$;
create function public.contest_v2_begin_review(p_op uuid,p_contest uuid,p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_reason is null or char_length(btrim(p_reason)) not between 3 and 500 then raise exception using errcode='22023',message='Review reason required'; end if;
 payload:=jsonb_build_object('action','begin_review','contest',p_contest,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or c.run_status not in ('active','upcoming','paused','in_review') then raise exception using errcode='22023',message='Contest cannot enter review'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 if (now() at time zone r.timezone)::date<=r.ends_on then raise exception using errcode='22023',message='Contest window has not ended'; end if;
 response:=competition_v2_private.capture_review(p_contest,btrim(p_reason));
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'begin_review',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_signoff(p_op uuid,p_contest uuid,p_review int) returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if (competition_v2_private.actor_role() is null or competition_v2_private.actor_role() not in ('admin','teacher','supervisor')) or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Signoff denied'; end if;
 if not (competition_v2_private.owner() or exists(select 1 from competition_v2_private.recorders a join competition_v2_private.scopes s using(contest_id,halaqa_key)
  where a.contest_id=p_contest and a.actor_id=auth.uid() and a.active and s.halaqa_id in (select competition_v2_private.live_halaqas()))) then
  raise exception using errcode='42501',message='Not an assigned recorder'; end if;
 payload:=jsonb_build_object('action','signoff','contest',p_contest,'review',p_review);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.run_status<>'in_review' or p_review is distinct from c.review_version or c.review_dirty then raise exception using errcode='22023',message='Review version not current'; end if;
 -- Recheck after taking the contest lock: an assignment may have been revoked while waiting.
 if competition_v2_private.actor_role() is null or competition_v2_private.actor_role() not in ('admin','teacher','supervisor') or not (competition_v2_private.owner() or exists(select 1 from competition_v2_private.recorders a join competition_v2_private.scopes s using(contest_id,halaqa_key)
  where a.contest_id=p_contest and a.actor_id=auth.uid() and a.active and s.halaqa_id in (select competition_v2_private.live_halaqas()))) then raise exception using errcode='42501',message='Recorder revoked'; end if;
 insert into competition_v2_private.signoffs(contest_id,review_version,actor_key) values(p_contest,p_review,auth.uid()) on conflict do nothing;
 response:=jsonb_build_object('status','signed','review_version',p_review);
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_finalize(p_op uuid,p_contest uuid,p_review int) returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; v int; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 payload:=jsonb_build_object('action','finalize','contest',p_contest,'review',p_review);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.run_status<>'in_review' or p_review is distinct from c.review_version or c.review_dirty then raise exception using errcode='22023',message='Review version not current'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 if not exists(select 1 from competition_v2_private.reviews z where z.contest_id=p_contest and z.version=p_review and now()>=z.started_at+make_interval(hours=>r.review_hours)) then raise exception using errcode='22023',message='Review window not elapsed'; end if;
 if exists(select 1 from competition_v2_private.corrections q where q.contest_id=p_contest and q.state='pending') then raise exception using errcode='22023',message='Pending corrections'; end if;
 if exists(
  select 1 from (select student_key,day,prayer,status,fact_revision,override_revision from competition_v2_private.review_rows where contest_id=p_contest and version=p_review) s
  full join competition_v2_private.opportunities(p_contest) l using(student_key,day,prayer)
  where (s.status,s.fact_revision,s.override_revision) is distinct from (l.status,l.fact_revision,l.override_revision)
 ) then raise exception using errcode='22023',message='Review snapshot stale; start a fresh review'; end if;
 if exists(select 1 from competition_v2_private.review_rows where contest_id=p_contest and version=p_review and status='unrecorded') then raise exception using errcode='22023',message='Unrecorded opportunities must be resolved'; end if;
 if not exists(select 1 from competition_v2_private.signoffs where contest_id=p_contest and review_version=p_review and actor_key=auth.uid()) then raise exception using errcode='22023',message='Owner signoff missing'; end if;
 if exists(select 1 from competition_v2_private.recorders a where a.contest_id=p_contest and a.active and
  (a.actor_id is null or not exists(select 1 from public.profiles p where p.id=a.actor_id and p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('admin','teacher','supervisor'))
  or not exists(select 1 from competition_v2_private.signoffs s where s.contest_id=p_contest and s.review_version=p_review and s.actor_key=a.actor_key))) then raise exception using errcode='22023',message='Recorder signoffs missing; resolve revoked accounts explicitly'; end if;
 v:=c.result_version+1;
 insert into competition_v2_private.result_versions(contest_id,version,review_version,finalized_by) values(p_contest,v,p_review,auth.uid());
 with rows as (
  select student_key,day,status from competition_v2_private.review_rows where contest_id=p_contest and version=p_review
 ), daily as (
  select student_key,day,count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom')) required,
   count(*) filter(where status='qualified') points
  from rows group by student_key,day
 ), runs as (
  select student_key,points=required as complete,sum(case when points=required then 0 else 1 end) over(partition by student_key order by day) grp from daily where required>0
 ), streak_groups as (
  select student_key,grp,count(*)::int n from runs where complete group by student_key,grp
 ), streaks as (
  select student_key,max(n) streak from streak_groups group by student_key
 ), totals as (
  select student_key,count(*) filter(where status='qualified')::int points,
   count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom'))::int counted,
   count(*) filter(where status<>'suspended')::int effective,
   count(*) filter(where status not in ('suspended','not_enrolled','unrecorded'))::int recorded
  from rows group by student_key
 ), scored as (
  select t.*,coalesce(s.streak,0) streak,
   (t.counted>0 and (r.min_rate is null or t.points::bigint*100>=r.min_rate::bigint*t.counted)
   and (r.min_coverage is null or (t.effective>0 and t.counted::bigint*100>=r.min_coverage::bigint*t.effective))) eligible
  from totals t left join streaks s using(student_key)
 ), ranked as (
  select student_key,rank() over(order by points desc,
   case when r.tie_policy='streak_then_shared' then streak else 0 end desc,
   case when r.tie_policy='rate_then_shared' and points>0 then counted else 0 end asc)::int rank
  from scored where eligible
 )
 insert into competition_v2_private.results(contest_id,version,student_key,name_snapshot,points,counted,effective,recorded,eligible,streak,rank,winner)
 select p_contest,v,s.student_key,p.name_snapshot,s.points,s.counted,s.effective,s.recorded,s.eligible,s.streak,k.rank,coalesce(k.rank<=r.winners_count,false)
 from scored s join competition_v2_private.participants p on p.contest_id=p_contest and p.student_key=s.student_key
 left join ranked k on k.student_key=s.student_key;
 update competition_v2_private.result_versions set superseded_at=now() where contest_id=p_contest and version<v and superseded_at is null;
 update competition_v2_private.contests set run_status='finalized',result_version=v where id=p_contest;
 response:=jsonb_build_object('status','finalized','result_version',v);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'finalize',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_reopen(p_op uuid,p_contest uuid,p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_reason is null or char_length(btrim(p_reason)) not between 3 and 500 then raise exception using errcode='22023',message='Reopen reason required'; end if;
 payload:=jsonb_build_object('action','reopen','contest',p_contest,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.run_status not in ('finalized','archived') or c.result_version=0 then raise exception using errcode='22023',message='No finalized result to reopen'; end if;
 response:=competition_v2_private.capture_review(p_contest,btrim(p_reason));
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'reopen',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_results(p_contest uuid,p_after_student uuid default null,p_limit int default 100) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare v int; role_name text:=competition_v2_private.actor_role(); reveal_rank boolean; response jsonb;
begin
 if p_limit is null or p_limit not between 1 and 200 then raise exception using errcode='22023',message='Invalid result page size'; end if;
 if role_name is null or role_name='donor' or not(select enabled from competition_v2_private.config where singleton) then return jsonb_build_object('rows','[]'::jsonb,'result_version',null,'next_after',null); end if;
 select c.result_version,r.show_rank_to_guardian into v,reveal_rank from competition_v2_private.contests c join competition_v2_private.rules r on r.contest_id=c.id and r.version=1 where c.id=p_contest;
 with visible as not materialized (
  select a.student_key,a.name_snapshot,a.points,a.counted,a.effective,a.recorded,a.eligible,a.streak,a.rank,a.winner,
   case when role_name in ('guardian','student') and not reveal_rank then 0 else a.rank end sort_rank
  from competition_v2_private.results a join competition_v2_private.participants p on p.contest_id=a.contest_id and p.student_key=a.student_key
  where a.contest_id=p_contest and a.version=v
  and (competition_v2_private.owner()
   or (role_name in ('admin','teacher','supervisor') and p.student_id is not null and exists(select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and competition_v2_private.scope_allowed(s.halaqa_id) and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
   or (role_name in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid())))))
 ), anchor as (select sort_rank,student_key from visible where student_key=p_after_student),
 candidates as (
  select a.* from visible a where p_after_student is null or exists(select 1 from anchor k where
   (k.sort_rank is not null and (a.sort_rank is null or a.sort_rank>k.sort_rank))
   or (a.sort_rank is not distinct from k.sort_rank and a.student_key>k.student_key))
  order by a.sort_rank nulls last,a.student_key limit p_limit+1
 ), page as (select * from candidates order by sort_rank nulls last,student_key limit p_limit)
 select jsonb_build_object('rows',coalesce((select jsonb_agg(case when role_name in ('guardian','student') and not reveal_rank then to_jsonb(page)-'rank'-'sort_rank' else to_jsonb(page)-'sort_rank' end order by sort_rank nulls last,student_key) from page),'[]'::jsonb),
 'result_version',case when exists(select 1 from page) then v else null end,
 'next_after',case when (select count(*) from candidates)>p_limit then (select student_key from page order by sort_rank desc nulls first,student_key desc limit 1) else null end) into response;
 return response;
end $$;
revoke all on all functions in schema competition_v2_private from public,anon,authenticated;
revoke all on function public.contest_v2_begin_review(uuid,uuid,text),public.contest_v2_signoff(uuid,uuid,int),public.contest_v2_finalize(uuid,uuid,int),public.contest_v2_reopen(uuid,uuid,text),public.contest_v2_results(uuid,uuid,int) from public,anon,authenticated;
grant execute on function public.contest_v2_begin_review(uuid,uuid,text),public.contest_v2_signoff(uuid,uuid,int),public.contest_v2_finalize(uuid,uuid,int),public.contest_v2_reopen(uuid,uuid,text),public.contest_v2_results(uuid,uuid,int) to authenticated;

-- Single-participant projection: live dates for staff, immutable published snapshot for guardians.
create function public.contest_v2_progress(p_contest uuid,p_student uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; p competition_v2_private.participants%rowtype;
 role_name text:=competition_v2_private.actor_role(); published boolean; review_no int; through_day date; response jsonb; final_row competition_v2_private.results%rowtype;
begin
 if role_name is null or role_name='donor' or not(select enabled from competition_v2_private.config where singleton) then return '{"available":false}'::jsonb; end if;
 select * into c from competition_v2_private.contests where id=p_contest;
 if not found or c.approval_status<>'approved' or c.run_status='cancelled' then return '{"available":false}'::jsonb; end if;
 select * into p from competition_v2_private.participants where contest_id=p_contest and student_key=p_student;
 if not found or not (
  competition_v2_private.owner()
  or (role_name in ('admin','teacher','supervisor') and p.student_id is not null and exists(
    select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and competition_v2_private.scope_allowed(s.halaqa_id) and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
  or (role_name in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and
    (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid()))))
 ) then return '{"available":false}'::jsonb; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 published:=c.result_version>0 and (c.run_status in ('finalized','archived') or role_name in ('guardian','student'));
 if published then
  select review_version into strict review_no from competition_v2_private.result_versions where contest_id=p_contest and version=c.result_version;
  select * into strict final_row from competition_v2_private.results where contest_id=p_contest and version=c.result_version and student_key=p_student;
  through_day:=r.ends_on;
 else
  through_day:=least((now() at time zone r.timezone)::date,r.ends_on);
 end if;
 with source_rows as (
  select z.day,z.prayer,z.status from competition_v2_private.review_rows z where published and z.contest_id=p_contest and z.version=review_no and z.student_key=p_student
  union all
  select q.day,q.prayer,q.status from competition_v2_private.opportunities(p_contest,p_student) q where not published and q.day<=through_day
 ), totals as (
  select count(*) filter(where status='qualified')::int points,
   count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom'))::int counted,
   count(*) filter(where status<>'suspended')::int effective,
   count(*) filter(where status not in ('suspended','not_enrolled'))::int enrolled,
   count(*) filter(where status not in ('suspended','not_enrolled','unrecorded'))::int recorded,
   count(*) filter(where status='unrecorded')::int unrecorded
  from source_rows
 ), daily as (
  select day,count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom')) required,
   count(*) filter(where status='qualified') points from source_rows group by day
 ), runs as (
  select points=required as complete,sum(case when points=required then 0 else 1 end) over(order by day) grp from daily where required>0
 ), streaks as (
  select count(*)::int n from runs where complete group by grp
 ), scored as (
  select t.*, (counted>0 and (r.min_rate is null or points::bigint*100>=r.min_rate::bigint*counted)
   and (r.min_coverage is null or (effective>0 and counted::bigint*100>=r.min_coverage::bigint*effective))) eligible
  from totals t
 )
 select jsonb_build_object('available',true,'mode',case when published then 'published' else 'live' end,
  'result_version',case when published then c.result_version else null end,'through',through_day,
  'score',jsonb_build_object('points',points,'counted',counted,'effective',effective,'enrolled',enrolled,'recorded',recorded,'unrecorded',unrecorded,
   'rate',case when counted>0 then jsonb_build_object('numerator',points,'denominator',counted) else null end,
   'coverage',case when effective>0 then jsonb_build_object('numerator',counted,'denominator',effective) else null end,
   'completeness',case when enrolled>0 then jsonb_build_object('numerator',recorded,'denominator',enrolled) else null end,
   'eligible',eligible,'complete',unrecorded=0,'ready',eligible and unrecorded=0,'streak',coalesce((select max(n) from streaks),0))
   || case when published then jsonb_build_object('winner',final_row.winner) else '{}'::jsonb end
   || case when published and (role_name not in ('guardian','student') or r.show_rank_to_guardian) then jsonb_build_object('rank',final_row.rank) else '{}'::jsonb end,
  'calendar',coalesce((select jsonb_agg(jsonb_build_object('day',z.day,'prayer',z.prayer,'status',z.status) order by z.day,array_position(r.prayers,z.prayer))
    from source_rows z where z.day>=p.joined_on and (p.left_on is null or z.day<=p.left_on)),'[]'::jsonb))
 into response from scored;
 return response;
end $$;
revoke all on function public.contest_v2_progress(uuid,uuid) from public,anon,authenticated;
grant execute on function public.contest_v2_progress(uuid,uuid) to authenticated;
