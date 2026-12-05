-- Halaqati 2.91.39: follow-up on the already-installed consolidated dormant migration.
-- Candidate for isolated review. Does not enable competitions or register jobs.
begin;
set local lock_timeout='5s';
set local statement_timeout='120s';
do $preflight$ begin
 if current_user<>'postgres' or to_regnamespace('competition_v2_private') is null
 or (select enabled from competition_v2_private.config where singleton) is distinct from false
 then raise exception 'Expected the dormant consolidated installation'; end if;
 if md5(pg_get_functiondef('public.contest_v2_overview(uuid,integer,integer)'::regprocedure)) is distinct from '35614774a2903ac07bf6f8dc9273de5c'
 then raise exception 'Overview definition drift; do not overwrite'; end if;
 if to_regprocedure('auth.jwt()') is null or to_regclass('competition_v2_private.overview_snapshots') is not null then raise exception 'Unexpected snapshot contract'; end if;
end $preflight$;

-- Shared authorization projection: used by both the score calculation and cache validation.
create function competition_v2_private.overview_visible(p_contest uuid)
returns table(student_key uuid,name_snapshot text)
language sql stable set search_path='' as $$
  select p.student_key,p.name_snapshot
  from competition_v2_private.participants p where p.contest_id=p_contest and (
   competition_v2_private.owner()
   or (competition_v2_private.actor_role() in ('admin','teacher','supervisor') and p.student_id is not null and exists(
    select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and competition_v2_private.scope_allowed(s.halaqa_id)
      and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
   or (competition_v2_private.actor_role() in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and
    (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid())))))
$$;

create function competition_v2_private.overview_compute(p_contest uuid,p_offset int default 0,p_limit int default 100) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype;
 actor text:=competition_v2_private.actor_role(); is_owner boolean:=competition_v2_private.owner();
 through_day date; response jsonb; donor_count int;
begin
 if p_offset is null or p_offset not between 0 and 10000 or p_limit is null or p_limit not between 1 and 10000 then raise exception using errcode='22023',message='Invalid overview page'; end if;
 if actor is null or not coalesce((select enabled from competition_v2_private.config where singleton),false) then return '{"available":false}'; end if;
 select * into c from competition_v2_private.contests where id=p_contest and approval_status='approved' and run_status in ('upcoming','active','paused','in_review');
 if not found then return '{"available":false}'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 through_day:=least((now() at time zone r.timezone)::date,r.ends_on);
 if actor='donor' then
  if c.creator_id is distinct from auth.uid() or exists(select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and not competition_v2_private.scope_allowed(s.halaqa_id)) then return '{"available":false}'; end if;
  select count(*) into donor_count from competition_v2_private.participants p where p.contest_id=p_contest;
  return jsonb_build_object('available',donor_count>=10,'mode','aggregate','participant_count',case when donor_count>=10 then donor_count end,'rows','[]'::jsonb);
 end if;
 with visible as materialized (
  select v.student_key,v.name_snapshot from competition_v2_private.overview_visible(p_contest) v
 ), ranking_members as materialized (
  select p.student_key from competition_v2_private.participants p where p.contest_id=p_contest and
   (p.student_key in(select v.student_key from visible v) or (actor in ('guardian','student') and r.show_rank_to_guardian and exists(select 1 from visible)))
 ), source_rows as materialized (
  select q.student_key,q.day,q.status from competition_v2_private.overview_opportunities(
   p_contest,array(select m.student_key from ranking_members m),through_day) q
 ), daily as (
  select student_key,day,count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom')) required,
   count(*) filter(where status='qualified') points from source_rows group by student_key,day
 ), runs as (
  select student_key,points=required complete,sum(case when points=required then 0 else 1 end) over(partition by student_key order by day) grp from daily where required>0
 ), streak_groups as (
  select student_key,grp,count(*)::int n from runs where complete group by student_key,grp
 ), streaks as (
  select student_key,max(n) streak from streak_groups group by student_key
 ), totals as (
  select m.student_key,count(*) filter(where q.status='qualified')::int points,
   count(*) filter(where q.status not in ('suspended','not_enrolled') and not(q.status='excused' and r.excuse_policy='exclude_from_denom'))::int counted,
   count(*) filter(where q.status<>'suspended')::int effective,
   count(*) filter(where q.status not in ('suspended','not_enrolled'))::int enrolled,
   count(*) filter(where q.status not in ('suspended','not_enrolled','unrecorded'))::int recorded,
   count(*) filter(where q.status='unrecorded')::int unrecorded
  from ranking_members m left join source_rows q using(student_key) group by m.student_key
 ), scored as (
  select t.*,coalesce(s.streak,0) streak,
   (counted>0 and (r.min_rate is null or points::bigint*100>=r.min_rate::bigint*counted)
     and (r.min_coverage is null or (effective>0 and counted::bigint*100>=r.min_coverage::bigint*effective))) eligible
  from totals t left join streaks s using(student_key)
 ), ranked as (
  select student_key,rank() over(order by points desc,case when r.tie_policy='streak_then_shared' then streak else 0 end desc,
    case when r.tie_policy='rate_then_shared' and points>0 then counted else 0 end asc)::int rank
  from scored where eligible
 ), own_rows as materialized (
  select s.*,v.name_snapshot,k.rank,(s.eligible and s.unrecorded=0) ready
  from scored s join visible v using(student_key) left join ranked k using(student_key)
 ), page as (
  select * from own_rows order by
   case when actor in ('guardian','student') and not r.show_rank_to_guardian then null else rank end nulls last,
   case when actor in ('guardian','student') and not r.show_rank_to_guardian then null else points end desc nulls last,
   name_snapshot,student_key offset p_offset limit p_limit
 )
 select jsonb_build_object('available',exists(select 1 from visible),'mode','live','through',through_day,
 'scope',case when is_owner then 'contest' when actor in ('guardian','student') then 'family' else 'visible' end,
 'participant_count',(select count(*) from own_rows),'next_offset',case when (select count(*) from own_rows)>p_offset+p_limit then p_offset+p_limit end,'offset',p_offset,'points',(select coalesce(sum(points),0) from own_rows),
 'counted',(select coalesce(sum(counted),0) from own_rows),'unrecorded',(select coalesce(sum(unrecorded),0) from own_rows),
 'recorded',(select coalesce(sum(recorded),0) from own_rows),'enrolled',(select coalesce(sum(enrolled),0) from own_rows),
 'rows',coalesce((select jsonb_agg(case when actor in ('guardian','student') and not r.show_rank_to_guardian
    then to_jsonb(page)-'rank' else to_jsonb(page) end order by
    case when actor in ('guardian','student') and not r.show_rank_to_guardian then null else rank end nulls last,
    case when actor in ('guardian','student') and not r.show_rank_to_guardian then null else points end desc nulls last,name_snapshot,student_key) from page),'[]'::jsonb))
 into response;
 return response;
end $$;

-- Session-bound snapshot, at most one contest per authenticated session.
-- Only already-authorized, projected rows are cached, not raw prayer records.
create table competition_v2_private.overview_snapshots(
 actor_id uuid not null references public.profiles(id) on delete cascade,
 session_id uuid not null, contest_id uuid not null references competition_v2_private.contests(id) on delete cascade,
 scope_digest bytea not null, payload jsonb not null,
 captured_at timestamptz not null, expires_at timestamptz not null,
 primary key(actor_id,session_id),
 check(expires_at>captured_at)
);
create index overview_snapshots_expiry_idx on competition_v2_private.overview_snapshots(expires_at);
alter table competition_v2_private.overview_snapshots enable row level security;

-- Includes current role, ownership, rule privacy flags, date and the precise visible rows.
-- Membership removals, role changes, day rollover and visibility toggles invalidate old pages.
create function competition_v2_private.overview_scope_digest(p_contest uuid) returns bytea
language sql stable set search_path='' as $$
 select extensions.digest(convert_to(jsonb_build_array(
  auth.uid(),competition_v2_private.actor_role(),competition_v2_private.owner(),
  c.run_status,to_jsonb(r),least((now() at time zone r.timezone)::date,r.ends_on),
  (select coalesce(jsonb_agg(jsonb_build_array(v.student_key,v.name_snapshot) order by v.student_key),'[]'::jsonb)
   from competition_v2_private.overview_visible(p_contest) v)
 )::text,'UTF8'),'sha256')
 from competition_v2_private.contests c join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
 where c.id=p_contest and c.approval_status='approved' and c.run_status in ('upcoming','active','paused','in_review')
 and competition_v2_private.actor_role() in ('admin','teacher','supervisor','guardian','student')
 and (select enabled from competition_v2_private.config where singleton)
 and exists(select 1 from competition_v2_private.overview_visible(p_contest))
$$;

create or replace function public.contest_v2_overview(p_contest uuid,p_offset int default 0,p_limit int default 100) returns jsonb
language plpgsql volatile security definer set search_path='' as $$
declare a uuid:=auth.uid(); sid uuid; claim text:=auth.jwt()->>'session_id';
 actor text; digest bytea; snap competition_v2_private.overview_snapshots%rowtype;
 payload jsonb; page jsonb; n int; captured timestamptz;
begin
 if p_offset is null or p_offset not between 0 and 10000 or p_limit is null or p_limit not between 1 and 200 then
  raise exception using errcode='22023',message='Invalid overview page';
 end if;
 if a is null or claim is null or claim !~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$' then return '{"available":false}'; end if;
 sid:=claim::uuid;
 actor:=competition_v2_private.actor_role();
 if actor is null or not coalesce((select enabled from competition_v2_private.config where singleton),false) then return '{"available":false}'; end if;
 -- Donor aggregates contain no individual rows and do not require a snapshot.
 if actor='donor' then return competition_v2_private.overview_compute(p_contest,p_offset,p_limit); end if;
 -- Serialize only the same actor/session. Never lock student/plan or fact writes.
 perform pg_advisory_xact_lock(hashtextextended('competition-overview:'||a::text||':'||sid::text,29139));
 -- Check scope and select cached payload in a single statement snapshot.
 select s.* into snap from competition_v2_private.overview_snapshots s
 where s.actor_id=a and s.session_id=sid and s.contest_id=p_contest
 and s.expires_at>clock_timestamp() and s.scope_digest=competition_v2_private.overview_scope_digest(p_contest);
 if found then
  payload:=snap.payload; captured:=snap.captured_at;
 else
  -- A missing or invalid non-first page must never silently adopt new ordering.
  if p_offset>0 then return jsonb_build_object('available',false,'restart_required',true,'offset',p_offset); end if;
  -- STABLE helpers share this statement's MVCC snapshot, so the authorization digest
  -- and all projected rows are computed from exactly the same permissions.
  select q.digest,case when q.digest is not null then competition_v2_private.overview_compute(p_contest,0,10000) end
  into digest,payload from (select competition_v2_private.overview_scope_digest(p_contest) digest) q;
  if digest is null or payload->>'available' is distinct from 'true' then
   delete from competition_v2_private.overview_snapshots where actor_id=a and session_id=sid;
   return '{"available":false}';
  end if;
  if jsonb_array_length(payload->'rows')<>(payload->>'participant_count')::int then raise exception 'Overview exceeds bounded snapshot'; end if;
  captured:=clock_timestamp();
  insert into competition_v2_private.overview_snapshots(actor_id,session_id,contest_id,scope_digest,payload,captured_at,expires_at)
  values(a,sid,p_contest,digest,payload,captured,captured+interval '3 minutes')
  on conflict(actor_id,session_id) do update set contest_id=excluded.contest_id,scope_digest=excluded.scope_digest,
   payload=excluded.payload,captured_at=excluded.captured_at,expires_at=excluded.expires_at;
 end if;
 n:=jsonb_array_length(payload->'rows');
 select coalesce(jsonb_agg(x.value order by x.ord),'[]'::jsonb) into page
 from jsonb_array_elements(payload->'rows') with ordinality x(value,ord)
 where x.ord>p_offset and x.ord<=p_offset+p_limit;
 return (payload-'rows'-'offset'-'next_offset')||jsonb_build_object(
  'rows',page,'offset',p_offset,'next_offset',case when n>p_offset+p_limit then p_offset+p_limit end,
  'snapshot_at',captured,'snapshot_expires_at',captured+interval '3 minutes');
end $$;

create function competition_v2_private.prune_overview_snapshots() returns integer
language plpgsql set search_path='' as $$
declare n int;
begin
 with expired as (
  select actor_id,session_id from competition_v2_private.overview_snapshots
  where expires_at<=clock_timestamp() order by expires_at limit 5000 for update skip locked
 )
 delete from competition_v2_private.overview_snapshots s using expired e
 where s.actor_id=e.actor_id and s.session_id=e.session_id;
 get diagnostics n=row_count; return n;
end $$;
revoke all on table competition_v2_private.overview_snapshots from public,anon,authenticated,service_role;
revoke all on function competition_v2_private.overview_visible(uuid),competition_v2_private.overview_compute(uuid,int,int),
 competition_v2_private.overview_scope_digest(uuid),competition_v2_private.prune_overview_snapshots() from public,anon,authenticated,service_role;
revoke all on function public.contest_v2_overview(uuid,int,int) from public,anon,authenticated,service_role;
do $checks$ begin
 if (select enabled from competition_v2_private.config where singleton) or
 has_function_privilege('authenticated','public.contest_v2_overview(uuid,int,int)','EXECUTE') or
 has_schema_privilege('authenticated','competition_v2_private','USAGE') or
 not (select relrowsecurity from pg_class where oid='competition_v2_private.overview_snapshots'::regclass)
 then raise exception 'Dormant snapshot privacy failed'; end if;
end $checks$;
notify pgrst,'reload schema';
commit;
select public.contest_v2_capabilities();
