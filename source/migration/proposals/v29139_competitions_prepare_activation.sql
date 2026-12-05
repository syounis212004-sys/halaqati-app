-- Halaqati 2.91.39 — final rollout preparation for the ALREADY INSTALLED consolidated dormant version.
-- Apply once. It installs the remaining snapshot/FCM contracts atomically and requests a Firebase validation-only probe.
-- Activation is intentionally separate and guarded: SELECT competition_v2_private.activate_verified();
-- Do not replay the previous consolidated installer. Do not set enabled manually.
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

set local lock_timeout='5s';
set local statement_timeout='120s';
do $preflight$ begin
 if current_user<>'postgres' or (select enabled from competition_v2_private.config where singleton) is distinct from false
 or to_regclass('competition_v2_private.overview_snapshots') is null
 or to_regclass('competition_v2_private.push_events') is not null
 then raise exception 'Expected dormant overview migration'; end if;
 if md5(pg_get_functiondef('competition_v2_private.publish_notice(uuid,text,text)'::regprocedure))<>'54853b21e767e969917d98ed30bc8c73'
 or md5(pg_get_functiondef('competition_v2_private.refresh_notices(timestamptz)'::regprocedure))<>'8c6face8dcbb0e7bd3bc55f0ce0ec006'
 or md5(pg_get_functiondef('competition_v2_private.due_reminder_recipients(timestamptz)'::regprocedure))<>'0fa01ad93d1a61d5d8a0754142fe7b3d'
 or md5(pg_get_functiondef('competition_v2_private.register_verified_jobs()'::regprocedure))<>'ea259c9c8cf64219b13cf749a2d88c40'
 then raise exception 'Notice or scheduler definition drift'; end if;
 if exists(select 1 from public.notifications where source_key like 'contest_v2:%') then raise exception 'Unexpected existing V2 notices; review backfill'; end if;
 if to_regclass('public.user_devices') is null or to_regclass('public.notification_preferences') is null
 or to_regprocedure('net.http_post(text,jsonb,jsonb,jsonb,integer)') is null then raise exception 'Push platform unavailable'; end if;
end $preflight$;

-- Only the two trusted competition publishers can enqueue. No client notification
-- insert/update can manufacture a push event or control lock-screen content.
create table competition_v2_private.push_events(
 notification_id uuid primary key references public.notifications(id) on delete cascade,
 recipient_id uuid not null references public.profiles(id) on delete cascade,
 contest_id uuid not null references competition_v2_private.contests(id) on delete cascade,
 event text not null check(event in ('request','approved','results','summary','reminder')),
 event_key text not null check(char_length(event_key) between 1 and 40),
 source_key text not null, queued_at timestamptz not null default clock_timestamp(),
 expanded_at timestamptz, finished_at timestamptz
);
create index competition_push_unfinished_idx on competition_v2_private.push_events(queued_at,notification_id) where finished_at is null;
create table competition_v2_private.push_targets(
 id uuid primary key default gen_random_uuid(),
 notification_id uuid not null references competition_v2_private.push_events(notification_id) on delete cascade,
 device_id uuid not null,
 state text not null default 'pending' check(state in ('pending','leased','sent','skipped','error')),
 attempts int not null default 0 check(attempts between 0 and 3),
 available_at timestamptz not null default clock_timestamp(),
 lease_id uuid, lease_until timestamptz,
 unique(notification_id,device_id),
 check((state='leased')=(lease_id is not null and lease_until is not null))
);
create index competition_push_target_due_idx on competition_v2_private.push_targets(state,available_at,lease_until,id)
 where state in ('pending','leased');
create table competition_v2_private.dispatch_tickets(ticket uuid primary key default gen_random_uuid(),expires_at timestamptz not null);
alter table competition_v2_private.push_events enable row level security;
alter table competition_v2_private.push_targets enable row level security;
alter table competition_v2_private.dispatch_tickets enable row level security;

create or replace function competition_v2_private.publish_notice(p_contest uuid,p_event text,p_key text) returns int
language plpgsql set search_path='' as $$
declare c competition_v2_private.contests%rowtype; n int;
begin
 if p_event not in ('approved','results','summary','request') or p_key is null or char_length(p_key)>40 then raise exception using errcode='22023',message='Invalid competition event'; end if;
 if not(select enabled from competition_v2_private.config where singleton) then return 0; end if;
 select * into c from competition_v2_private.contests where id=p_contest;
 if not found or (p_event='request' and c.approval_status<>'pending') or (p_event<>'request' and c.approval_status<>'approved')
 or (p_event='results' and (c.result_version<=0 or p_key<>c.result_version::text)) then return 0; end if;
 with staff as (
  select ht.teacher_id uid from competition_v2_private.scopes sc join public.halaqa_teachers ht on ht.halaqa_id=sc.halaqa_id where sc.contest_id=p_contest and sc.halaqa_id in(select competition_v2_private.live_halaqas())
  union select hs.supervisor_id from competition_v2_private.scopes sc join public.halaqa_supervisors hs on hs.halaqa_id=sc.halaqa_id where sc.contest_id=p_contest and sc.halaqa_id in(select competition_v2_private.live_halaqas())
  union select h.supervisor_id from competition_v2_private.scopes sc join public.halaqas h on h.id=sc.halaqa_id where sc.contest_id=p_contest and h.id in(select competition_v2_private.live_halaqas())
 ), family as (
  select s.user_id uid from competition_v2_private.participants p join public.students s on s.id=p.student_id where p.contest_id=p_contest
  union select g.guardian_id from competition_v2_private.participants p join public.student_guardians g on g.student_id=p.student_id where p.contest_id=p_contest
 ), recipients as (
  select p.id uid from public.profiles p where p_event='request' and p.role::text='admin' and p.is_platform_owner
  union select uid from staff where p_event<>'request'
  union select uid from family where p_event<>'request'
  union select c.creator_id where p_event in ('approved','results')
 ), inserted as (
 insert into public.notifications(recipient_id,sender_id,kind,title,body,source_key,deep_link,data)
 select p.id,null,'system','تحديث في المسابقات',
 case p_event when 'request' then 'يوجد طلب مسابقة بانتظار الاعتماد.' when 'approved' then 'تم اعتماد مسابقة. افتح التطبيق للاطلاع.'
 when 'results' then 'تتوفر نتائج معتمدة. افتح التطبيق للاطلاع.' else 'يتوفر ملخص للمسابقة. افتح التطبيق للاطلاع.' end,
 'contest_v2:'||p_contest||':'||p_event||':'||p_key,'contest:'||p_contest,jsonb_build_object('contest_id',p_contest,'event',p_event)
 from recipients u join public.profiles p on p.id=u.uid where p.active and not p.frozen and p.approval_status='approved'
 on conflict(recipient_id,source_key) do nothing returning id,recipient_id,source_key
 )
 insert into competition_v2_private.push_events(notification_id,recipient_id,contest_id,event,event_key,source_key)
 select id,recipient_id,p_contest,p_event,p_key,source_key from inserted;
 get diagnostics n=row_count;
 return n;
end $$;

create or replace function competition_v2_private.refresh_notices(p_now timestamptz default now()) returns jsonb
language plpgsql set search_path='' as $$
declare inserted int; cancelled int; summaries int:=0; item record;
begin
 if p_now is null then raise exception using errcode='22023',message='Invalid scheduler time'; end if;
 -- Serialize the scheduler itself, not unrelated student/plan writes.
 perform pg_advisory_xact_lock(29139,101);
 with expected as materialized (select * from competition_v2_private.due_reminder_recipients(p_now)),
 removed as (
 delete from public.notifications n where n.kind='system' and n.push_status='pending'
 and n.source_key like 'contest_v2:%:reminder:%'
 and not exists(select 1 from expected e where n.recipient_id=e.recipient_id and n.source_key='contest_v2:'||e.contest_id||':reminder:'||e.day)
 returning n.id
 ), added as (
 insert into public.notifications(recipient_id,kind,title,body,source_key,deep_link,data)
 select e.recipient_id,'system','تذكير بالمتابعة','يوجد رصد يحتاج المراجعة. افتح التطبيق للاطلاع.',
 'contest_v2:'||e.contest_id||':reminder:'||e.day,'contest:'||e.contest_id,jsonb_build_object('contest_id',e.contest_id,'event','reminder','day',e.day)
 from expected e on conflict(recipient_id,source_key) do nothing returning id,recipient_id,source_key,data
 ), queued as (
 insert into competition_v2_private.push_events(notification_id,recipient_id,contest_id,event,event_key,source_key)
 select id,recipient_id,(data->>'contest_id')::uuid,'reminder',data->>'day',source_key from added returning notification_id
 )
 select (select count(*) from queued),(select count(*) from removed) into inserted,cancelled;
 for item in select c.id,(p_now at time zone r.timezone)::date d from competition_v2_private.contests c
 join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
 where c.approval_status='approved' and c.run_status in ('active','upcoming')
 and (p_now at time zone r.timezone)::date between r.starts_on and r.ends_on
 and (p_now at time zone r.timezone)::time>=time '21:30'
 and ((p_now at time zone r.timezone)::date-r.starts_on+1)%7=0
 loop
 summaries:=summaries+competition_v2_private.publish_notice(item.id,'summary',item.d::text);
 end loop;
 return jsonb_build_object('reminders',inserted,'cancelled_pending',cancelled,'summaries',summaries);
end $$;

create function competition_v2_private.due_reminder_recipients_scoped(p_now timestamptz,p_contest uuid,p_recipient uuid)
returns table(contest_id uuid,day date,recipient_id uuid)
language sql stable set search_path='' as $$
 with due as (
 select c.id,(p_now at time zone r.timezone)::date d,r.prayers from competition_v2_private.contests c
 join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
 where c.id=p_contest and (select enabled from competition_v2_private.config where singleton) and c.approval_status='approved'
 and c.run_status in ('active','upcoming')
 and (p_now at time zone r.timezone)::date between r.starts_on and r.ends_on
 and (p_now at time zone r.timezone)::time>=time '21:30'
 ), missing as (
 select distinct d.id,d.d,sc.halaqa_id,q.prayer from due d
 join competition_v2_private.scopes sc on sc.contest_id=d.id and sc.halaqa_id in(select competition_v2_private.live_halaqas())
 join competition_v2_private.participants p on p.contest_id=d.id and p.student_id is not null and p.joined_on<=d.d and (p.left_on is null or p.left_on>=d.d)
 cross join unnest(d.prayers) q(prayer)
 left join competition_v2_private.prayer_facts f on f.student_key=p.student_key and f.day=d.d and f.prayer=q.prayer
 left join competition_v2_private.prayer_overrides o on o.contest_id=d.id and o.student_key=p.student_key and o.day=d.d and o.prayer=q.prayer
 left join competition_v2_private.suspended_prayers sp on sp.contest_id=d.id and sp.day=d.d and sp.prayer=q.prayer
 where f.student_key is null and o.status is distinct from 'excused' and sp.contest_id is null
 and competition_v2_private.student_in_scope(p.student_id,sc.halaqa_id)
 ), recipients as (
 select m.id,m.d,ht.teacher_id uid from missing m join public.halaqa_teachers ht on ht.halaqa_id=m.halaqa_id
 union select m.id,m.d,hs.supervisor_id from missing m join public.halaqa_supervisors hs on hs.halaqa_id=m.halaqa_id
 union select m.id,m.d,h.supervisor_id from missing m join public.halaqas h on h.id=m.halaqa_id
 union select m.id,m.d,a.actor_id from missing m join competition_v2_private.recorders a on a.contest_id=m.id and a.halaqa_key=m.halaqa_id
  and a.active and m.d between a.valid_from and a.valid_until and m.prayer=any(a.prayers)
 )
 select distinct u.id,u.d,p.id from recipients u join public.profiles p on p.id=u.uid
 where p.id=p_recipient and p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('admin','teacher','supervisor')
$$;

-- Re-evaluate both notification identity and the recipient's current access.
-- Notification bodies are not trusted; the worker renders generic messages.
create function competition_v2_private.push_event_allowed(p_notification uuid,p_now timestamptz) returns boolean
language sql stable set search_path='' as $$
 select coalesce((select enabled from competition_v2_private.config where singleton),false) and exists(
 select 1 from competition_v2_private.push_events e
 join public.notifications n on n.id=e.notification_id and n.recipient_id=e.recipient_id and n.source_key=e.source_key
 join public.profiles p on p.id=e.recipient_id
 join competition_v2_private.contests c on c.id=e.contest_id
 left join public.notification_preferences pref on pref.user_id=p.id
 where e.notification_id=p_notification and e.finished_at is null and e.queued_at>=p_now-interval '24 hours'
 and n.kind='system' and n.read_at is null and n.push_status='pending'
 and p.active and not p.frozen and p.approval_status='approved'
 and coalesce(pref.push_enabled,true) and coalesce(pref.announcements,true)
 and (
  (e.event='request' and c.approval_status='pending' and p.role::text='admin' and p.is_platform_owner)
  or (e.event='reminder' and exists(select 1 from competition_v2_private.due_reminder_recipients_scoped(p_now,c.id,p.id) d
   where d.contest_id=c.id and d.recipient_id=p.id and d.day::text=e.event_key))
  or (e.event in ('approved','results','summary') and c.approval_status='approved' and c.run_status<>'cancelled'
   and (e.event<>'results' or (c.run_status in ('finalized','archived') and c.result_version::text=e.event_key))
   and (e.event<>'summary' or c.run_status in ('active','upcoming'))
   and (
    (e.event in ('approved','results') and c.creator_id=p.id and p.role::text in ('admin','teacher','supervisor','observer'))
    or (p.role::text in ('guardian','student') and exists(
     select 1 from competition_v2_private.participants a join public.students st on st.id=a.student_id
     where a.contest_id=c.id and (st.user_id=p.id or exists(select 1 from public.student_guardians g where g.student_id=st.id and g.guardian_id=p.id))))
    or (p.role::text in ('admin','teacher','supervisor') and exists(
     select 1 from competition_v2_private.scopes sc join public.halaqas h on h.id=sc.halaqa_id
     where sc.contest_id=c.id and h.id in(select competition_v2_private.live_halaqas()) and (
      (p.role::text='admin' and (p.is_platform_owner or (p.association_id is not null and p.association_id=h.association_id)))
      or (p.role::text='teacher' and exists(select 1 from public.halaqa_teachers t where t.teacher_id=p.id and t.halaqa_id=h.id))
      or (p.role::text='supervisor' and (h.supervisor_id=p.id or exists(select 1 from public.halaqa_supervisors t where t.supervisor_id=p.id and t.halaqa_id=h.id)))
     )))
   ))
 )
 )
$$;

create function competition_v2_private.finish_push_event(p_notification uuid) returns void
language plpgsql set search_path='' as $$
declare e competition_v2_private.push_events%rowtype; outcome text;
begin
 select * into e from competition_v2_private.push_events where notification_id=p_notification for update;
 if not found or e.finished_at is not null or e.expanded_at is null then return; end if;
 if exists(select 1 from competition_v2_private.push_targets t where t.notification_id=p_notification and t.state in ('pending','leased')) then return; end if;
 outcome:=case when exists(select 1 from competition_v2_private.push_targets t where t.notification_id=p_notification and t.state='sent') then 'sent'
  when exists(select 1 from competition_v2_private.push_targets t where t.notification_id=p_notification and t.state='error') then 'error' else 'skipped' end;
 update competition_v2_private.push_events set finished_at=clock_timestamp() where notification_id=p_notification;
 update public.notifications set push_status=outcome,push_error=case when outcome='error' then 'Competition push delivery failed' end,updated_at=now()
 where id=p_notification and recipient_id=e.recipient_id and source_key=e.source_key and push_status='pending';
end $$;

-- A random ticket is created by the private cron routine and consumed once.
-- Only the service-role worker can call these RPCs. They are never app RPCs.
create function public.competition_push_claim(p_ticket uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare e competition_v2_private.push_events%rowtype; item record; rows_json jsonb;
begin
 if not coalesce((select enabled from competition_v2_private.config where singleton),false) then return '{"accepted":false}'; end if;
 delete from competition_v2_private.dispatch_tickets where ticket=p_ticket and expires_at>clock_timestamp();
 if not found then return '{"accepted":false}'; end if;
 -- Initialize a bounded number of notices once; only active FCM token registrations.
 for e in select * from competition_v2_private.push_events where expanded_at is null and finished_at is null
  order by queued_at,notification_id limit 20 for update skip locked loop
  update competition_v2_private.push_events set expanded_at=clock_timestamp() where notification_id=e.notification_id;
  if competition_v2_private.push_event_allowed(e.notification_id,clock_timestamp()) then
   insert into competition_v2_private.push_targets(notification_id,device_id)
   select e.notification_id,d.id from public.user_devices d where d.user_id=e.recipient_id and d.active and d.registration_type='token'
    order by d.last_seen_at desc,d.id limit 20 on conflict(notification_id,device_id) do nothing;
  end if;
  perform competition_v2_private.finish_push_event(e.notification_id);
 end loop;
 -- A worker may crash after leasing. Cap retries and settle expired final attempts.
 for item in with stale as (
  select id from competition_v2_private.push_targets where state='leased' and lease_until<=clock_timestamp() and attempts>=3
  order by lease_until limit 100 for update skip locked
 ) update competition_v2_private.push_targets t set state='error',lease_id=null,lease_until=null from stale s
 where t.id=s.id returning t.notification_id loop
  perform competition_v2_private.finish_push_event(item.notification_id);
 end loop;
 with candidates as (
  select id from competition_v2_private.push_targets
  where attempts<3 and ((state='pending' and available_at<=clock_timestamp()) or (state='leased' and lease_until<=clock_timestamp()))
  order by available_at,id limit 12 for update skip locked
 ), leased as (
  update competition_v2_private.push_targets t set state='leased',attempts=attempts+1,lease_id=gen_random_uuid(),
  lease_until=clock_timestamp()+interval '2 minutes' from candidates c where t.id=c.id returning t.id,t.lease_id
 )
 select coalesce(jsonb_agg(jsonb_build_object('id',id,'lease',lease_id)),'[]'::jsonb) into rows_json from leased;
 return jsonb_build_object('accepted',true,'rows',rows_json);
end $$;

create function public.competition_push_prepare(p_id uuid,p_lease uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare t competition_v2_private.push_targets%rowtype; e competition_v2_private.push_events%rowtype; device record; msg text;
begin
 select * into t from competition_v2_private.push_targets where id=p_id and state='leased' and lease_id=p_lease and lease_until>clock_timestamp() for update;
 if not found then return null; end if;
 select * into e from competition_v2_private.push_events where notification_id=t.notification_id;
 select d.push_token into device from public.user_devices d where d.id=t.device_id and d.user_id=e.recipient_id and d.active and d.registration_type='token';
 if not found or not competition_v2_private.push_event_allowed(t.notification_id,clock_timestamp()) then
  update competition_v2_private.push_targets set state='skipped',lease_id=null,lease_until=null where id=t.id;
  perform competition_v2_private.finish_push_event(t.notification_id); return null;
 end if;
 msg:=case e.event when 'request' then 'يوجد طلب مسابقة بانتظار الاعتماد.'
 when 'approved' then 'تم اعتماد مسابقة. افتح التطبيق للاطلاع.'
 when 'results' then 'تتوفر نتائج معتمدة. افتح التطبيق للاطلاع.'
 when 'reminder' then 'يوجد رصد يحتاج المراجعة. افتح التطبيق للاطلاع.'
 else 'يتوفر ملخص للمسابقة. افتح التطبيق للاطلاع.' end;
 return jsonb_build_object('token',device.push_token,'token_hash',encode(extensions.digest(device.push_token,'sha256'),'hex'),
 'notification_id',e.notification_id,'title','تحديث في المسابقات','body',msg,'deep_link','contest:'||e.contest_id);
end $$;

create function public.competition_push_ack(p_id uuid,p_lease uuid,p_outcome text,p_token_hash text) returns boolean
language plpgsql security definer set search_path='' as $$
declare t competition_v2_private.push_targets%rowtype; e competition_v2_private.push_events%rowtype; result_state text;
begin
 if p_outcome is null or p_outcome not in ('sent','retry','invalid','permanent') or p_token_hash is null or p_token_hash !~ '^[0-9a-f]{64}$'
 then raise exception using errcode='22023',message='Invalid push acknowledgement'; end if;
 select * into t from competition_v2_private.push_targets where id=p_id and state='leased' and lease_id=p_lease for update;
 if not found then return false; end if;
 select * into e from competition_v2_private.push_events where notification_id=t.notification_id;
 if p_outcome='invalid' then
  -- Token rotation or account switch must not disable a newly registered device.
  update public.user_devices set active=false,updated_at=now() where id=t.device_id and user_id=e.recipient_id
   and registration_type='token' and encode(extensions.digest(push_token,'sha256'),'hex')=p_token_hash;
  if found then result_state:='skipped'; else p_outcome:='retry'; end if;
 end if;
 result_state:=coalesce(result_state,case p_outcome when 'sent' then 'sent' when 'retry' then case when t.attempts<3 then 'pending' else 'error' end else 'error' end);
 update competition_v2_private.push_targets set state=result_state,lease_id=null,lease_until=null,
 available_at=case when result_state='pending' then clock_timestamp()+make_interval(mins=>case when t.attempts=1 then 2 else 5 end) else available_at end
 where id=t.id;
 perform competition_v2_private.finish_push_event(t.notification_id);
 return true;
end $$;

create function competition_v2_private.dispatch_push_job() returns void
language plpgsql set search_path='' as $$
declare k uuid;
begin
 if current_user<>'postgres' then raise exception 'Administrative dispatcher required'; end if;
 if not coalesce((select enabled from competition_v2_private.config where singleton),false) then return; end if;
 delete from competition_v2_private.dispatch_tickets where expires_at<=clock_timestamp();
 if not exists(select 1 from competition_v2_private.push_events where finished_at is null) then return; end if;
 insert into competition_v2_private.dispatch_tickets(expires_at) values(clock_timestamp()+interval '2 minutes') returning ticket into k;
 -- The queued HTTP request contains a one-use ticket, never a service role key.
 perform net.http_post(url:='https://xlxzwucqdtggkfwwqibk.supabase.co/functions/v1/halaqati-competition-push',
  body:=jsonb_build_object('ticket',k),headers:='{"Content-Type":"application/json"}'::jsonb,timeout_milliseconds:=55000);
end $$;

create function competition_v2_private.prune_push_events() returns integer
language plpgsql set search_path='' as $$
declare n int;
begin
 with old as (select notification_id from competition_v2_private.push_events
  where finished_at<clock_timestamp()-interval '7 days' order by finished_at limit 5000 for update skip locked)
 delete from competition_v2_private.push_events e using old o where e.notification_id=o.notification_id;
 get diagnostics n=row_count; return n;
end $$;

create or replace function competition_v2_private.register_verified_jobs() returns void
language plpgsql security invoker set search_path='' as $$
begin
 if current_user<>'postgres' then raise exception 'Administrative scheduler required'; end if;
 if not coalesce((select enabled from competition_v2_private.config where singleton),false) then
  raise exception 'Activation must be verified before scheduling'; end if;
 if to_regprocedure('net.http_post(text,jsonb,jsonb,jsonb,integer)') is null then raise exception 'pg_net missing'; end if;
 if to_regprocedure('cron.schedule(text,text,text)') is null then raise exception 'pg_cron missing'; end if;
 perform cron.schedule('halaqati-competition-v2-notices','*/10 * * * *','select competition_v2_private.run_notice_job()');
 perform cron.schedule('halaqati-competition-v2-journal-retention','17 * * * *','select competition_v2_private.prune_change_journal()');
 perform cron.schedule('halaqati-competition-v2-push','* * * * *','select competition_v2_private.dispatch_push_job()');
 perform cron.schedule('halaqati-competition-v2-cache-cleanup','27 * * * *','select competition_v2_private.prune_push_events(),competition_v2_private.prune_overview_snapshots()');
end $$;

revoke all on table competition_v2_private.push_events,competition_v2_private.push_targets,competition_v2_private.dispatch_tickets from public,anon,authenticated,service_role;
revoke all on function competition_v2_private.due_reminder_recipients_scoped(timestamptz,uuid,uuid),
 competition_v2_private.push_event_allowed(uuid,timestamptz),competition_v2_private.finish_push_event(uuid),
 competition_v2_private.dispatch_push_job(),competition_v2_private.prune_push_events() from public,anon,authenticated,service_role;
revoke all on function public.competition_push_claim(uuid),public.competition_push_prepare(uuid,uuid),
 public.competition_push_ack(uuid,uuid,text,text) from public,anon,authenticated,service_role;
grant execute on function public.competition_push_claim(uuid),public.competition_push_prepare(uuid,uuid),
 public.competition_push_ack(uuid,uuid,text,text) to service_role;
do $checks$ begin
 if (select enabled from competition_v2_private.config where singleton)
 or exists(select 1 from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='competition_v2_private' and c.relkind='r' and not c.relrowsecurity)
 or has_schema_privilege('authenticated','competition_v2_private','USAGE')
 or exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname like 'competition_push_%'
   and (has_function_privilege('anon',p.oid,'EXECUTE') or has_function_privilege('authenticated',p.oid,'EXECUTE') or not has_function_privilege('service_role',p.oid,'EXECUTE')))
 then raise exception 'Dormant push isolation failed'; end if;
end $checks$;
notify pgrst,'reload schema';


-- Final rollout readiness. A dry-run calls Firebase validate_only=true; no device
-- receives a notification. A separate explicit administrative call activates
-- only after that exact deployed worker reports success.
alter table competition_v2_private.dispatch_tickets add column purpose text not null default 'dispatch' check(purpose in ('dispatch','probe'));
create table competition_v2_private.rollout_readiness(
 singleton boolean primary key default true check(singleton),
 challenge uuid, issued_at timestamptz, expires_at timestamptz, claimed_at timestamptz,
 checked_at timestamptz, passed boolean, worker_version text
);
insert into competition_v2_private.rollout_readiness(singleton) values(true);
alter table competition_v2_private.rollout_readiness enable row level security;
revoke all on table competition_v2_private.rollout_readiness from public,anon,authenticated,service_role;

create or replace function public.competition_push_claim(p_ticket uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare e competition_v2_private.push_events%rowtype; item record; rows_json jsonb; ticket_purpose text;
begin
 delete from competition_v2_private.dispatch_tickets where ticket=p_ticket and expires_at>clock_timestamp() returning purpose into ticket_purpose;
 if not found then return '{"accepted":false}'; end if;
 if ticket_purpose='probe' then
  if (select enabled from competition_v2_private.config where singleton) then return '{"accepted":false}'; end if;
  update competition_v2_private.rollout_readiness set claimed_at=clock_timestamp()
  where singleton and challenge=p_ticket and claimed_at is null and expires_at>clock_timestamp();
  if not found then return '{"accepted":false}'; end if;
  return '{"accepted":true,"probe":true,"rows":[]}';
 end if;
 if not coalesce((select enabled from competition_v2_private.config where singleton),false) then return '{"accepted":false}'; end if;
 -- Initialize a bounded number of notices once; only active FCM token registrations.
 for e in select * from competition_v2_private.push_events where expanded_at is null and finished_at is null
  order by queued_at,notification_id limit 20 for update skip locked loop
  update competition_v2_private.push_events set expanded_at=clock_timestamp() where notification_id=e.notification_id;
  if competition_v2_private.push_event_allowed(e.notification_id,clock_timestamp()) then
   insert into competition_v2_private.push_targets(notification_id,device_id)
   select e.notification_id,d.id from public.user_devices d where d.user_id=e.recipient_id and d.active and d.registration_type='token'
    order by d.last_seen_at desc,d.id limit 20 on conflict(notification_id,device_id) do nothing;
  end if;
  perform competition_v2_private.finish_push_event(e.notification_id);
 end loop;
 -- A worker may crash after leasing. Cap retries and settle expired final attempts.
 for item in with stale as (
  select id from competition_v2_private.push_targets where state='leased' and lease_until<=clock_timestamp() and attempts>=3
  order by lease_until limit 100 for update skip locked
 ) update competition_v2_private.push_targets t set state='error',lease_id=null,lease_until=null from stale s
 where t.id=s.id returning t.notification_id loop
  perform competition_v2_private.finish_push_event(item.notification_id);
 end loop;
 with candidates as (
  select id from competition_v2_private.push_targets
  where attempts<3 and ((state='pending' and available_at<=clock_timestamp()) or (state='leased' and lease_until<=clock_timestamp()))
  order by available_at,id limit 12 for update skip locked
 ), leased as (
  update competition_v2_private.push_targets t set state='leased',attempts=attempts+1,lease_id=gen_random_uuid(),
  lease_until=clock_timestamp()+interval '2 minutes' from candidates c where t.id=c.id returning t.id,t.lease_id
 )
 select coalesce(jsonb_agg(jsonb_build_object('id',id,'lease',lease_id)),'[]'::jsonb) into rows_json from leased;
 return jsonb_build_object('accepted',true,'rows',rows_json);
end $$;

create function public.competition_push_probe_complete(p_ticket uuid,p_ok boolean,p_worker_version text) returns boolean
language plpgsql security definer set search_path='' as $$
begin
 if p_ok is null or p_worker_version is distinct from '29139-push-v1'
 or (select enabled from competition_v2_private.config where singleton) then return false; end if;
 update competition_v2_private.rollout_readiness set checked_at=clock_timestamp(),passed=p_ok,worker_version=p_worker_version
 where singleton and challenge=p_ticket and claimed_at is not null and checked_at is null and expires_at>clock_timestamp();
 return found;
end $$;
revoke all on function public.competition_push_probe_complete(uuid,boolean,text) from public,anon,authenticated,service_role;
grant execute on function public.competition_push_probe_complete(uuid,boolean,text) to service_role;

create function competition_v2_private.request_push_probe() returns jsonb
language plpgsql set search_path='' as $$
declare k uuid;
begin
 if current_user<>'postgres' or (select enabled from competition_v2_private.config where singleton) then raise exception 'Dormant administrative probe required'; end if;
 delete from competition_v2_private.dispatch_tickets where purpose='probe';
 insert into competition_v2_private.dispatch_tickets(expires_at,purpose) values(clock_timestamp()+interval '2 minutes','probe') returning ticket into k;
 update competition_v2_private.rollout_readiness set challenge=k,issued_at=clock_timestamp(),expires_at=clock_timestamp()+interval '2 minutes',
 claimed_at=null,checked_at=null,passed=null,worker_version=null where singleton;
 perform net.http_post(url:='https://xlxzwucqdtggkfwwqibk.supabase.co/functions/v1/halaqati-competition-push',
 body:=jsonb_build_object('ticket',k),headers:='{"Content-Type":"application/json"}'::jsonb,timeout_milliseconds:=55000);
 return '{"probe_requested":true,"enabled":false}';
end $$;

create function competition_v2_private.rollout_status() returns jsonb
language sql stable set search_path='' as $$
 select jsonb_build_object('enabled',(select enabled from competition_v2_private.config where singleton),
 'probe_requested',r.issued_at is not null,'probe_completed',r.checked_at is not null,
 'probe_passed',coalesce(r.passed,false),'worker_version',r.worker_version,'checked_at',r.checked_at,
 'ready_to_activate',coalesce(r.passed and r.worker_version='29139-push-v1' and r.checked_at>now()-interval '15 minutes',false))
 from competition_v2_private.rollout_readiness r where singleton
$$;

-- Explicit allowlist of the 29 installed Android RPCs, not a wildcard grant.
create function competition_v2_private.activate_verified() returns jsonb
language plpgsql set search_path='' as $$
declare sig regprocedure; allowed regprocedure[]:=array[
  'public.contest_v2_abandon_create(uuid)'::regprocedure,
  'public.contest_v2_assign_recorder(uuid,uuid,uuid,uuid,text[],date,date,boolean)'::regprocedure,
  'public.contest_v2_begin_review(uuid,uuid,text)'::regprocedure,
  'public.contest_v2_capabilities()'::regprocedure,
  'public.contest_v2_certificate(uuid,uuid,text)'::regprocedure,
  'public.contest_v2_correction_receipts(uuid[])'::regprocedure,
  'public.contest_v2_corrections(uuid,uuid,integer)'::regprocedure,
  'public.contest_v2_create(uuid,jsonb,text,uuid[],uuid[],jsonb)'::regprocedure,
  'public.contest_v2_daily(uuid,date,uuid,integer)'::regprocedure,
  'public.contest_v2_decide(uuid,uuid,text,text)'::regprocedure,
  'public.contest_v2_delta(uuid,date,text,integer)'::regprocedure,
  'public.contest_v2_finalize(uuid,uuid,integer)'::regprocedure,
  'public.contest_v2_get(uuid)'::regprocedure,
  'public.contest_v2_issue_certificate(uuid,uuid,integer,text)'::regprocedure,
  'public.contest_v2_list()'::regprocedure,
  'public.contest_v2_manage(uuid)'::regprocedure,
  'public.contest_v2_overview(uuid,integer,integer)'::regprocedure,
  'public.contest_v2_participation(uuid,uuid,uuid[],text,text)'::regprocedure,
  'public.contest_v2_progress(uuid,uuid)'::regprocedure,
  'public.contest_v2_record(uuid,uuid,uuid,date,text,text,text,text,integer)'::regprocedure,
  'public.contest_v2_record_batch(uuid,jsonb)'::regprocedure,
  'public.contest_v2_rejected_draft(uuid)'::regprocedure,
  'public.contest_v2_reopen(uuid,uuid,text)'::regprocedure,
  'public.contest_v2_results(uuid,uuid,integer)'::regprocedure,
  'public.contest_v2_review_correction(uuid,uuid,boolean,integer)'::regprocedure,
  'public.contest_v2_setup(text,uuid[])'::regprocedure,
  'public.contest_v2_signoff(uuid,uuid,integer)'::regprocedure,
  'public.contest_v2_suspend(uuid,uuid,date,text[],boolean,text)'::regprocedure,
  'public.contest_v2_transition(uuid,uuid,text,text)'::regprocedure
 ]; jobs text[]:=array['halaqati-competition-v2-notices','halaqati-competition-v2-journal-retention','halaqati-competition-v2-push','halaqati-competition-v2-cache-cleanup'];
begin
 if current_user<>'postgres' then raise exception 'Administrative activation required'; end if;
 perform pg_advisory_xact_lock(29139,104);
 if (select enabled from competition_v2_private.config where singleton) then raise exception 'Competition already active'; end if;
 if not exists(select 1 from competition_v2_private.rollout_readiness r where r.singleton and r.passed and r.worker_version='29139-push-v1'
  and r.checked_at>clock_timestamp()-interval '15 minutes') then raise exception 'Firebase dry-run not verified; request a new probe'; end if;
 if exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname like 'contest_v2_%'
  and (not(p.oid=any(allowed::oid[])) or not p.prosecdef or has_function_privilege('anon',p.oid,'EXECUTE') or
       (p.proname<>'contest_v2_capabilities' and has_function_privilege('authenticated',p.oid,'EXECUTE'))))
 then raise exception 'Unexpected competition RPC catalog/grants'; end if;
 if has_schema_privilege('authenticated','competition_v2_private','USAGE') or has_schema_privilege('anon','competition_v2_private','USAGE')
 or exists(select 1 from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='competition_v2_private' and c.relkind='r' and not c.relrowsecurity)
 or exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname like 'competition_push_%'
  and (has_function_privilege('authenticated',p.oid,'EXECUTE') or has_function_privilege('anon',p.oid,'EXECUTE') or not has_function_privilege('service_role',p.oid,'EXECUTE')))
 then raise exception 'Private schema/worker isolation failed'; end if;
 if exists(select 1 from cron.job j where j.jobname=any(jobs)) then raise exception 'Unexpected existing V2 scheduler jobs'; end if;
 foreach sig in array allowed loop execute format('grant execute on function %s to authenticated',sig); end loop;
 update competition_v2_private.config set enabled=true where singleton;
 perform competition_v2_private.register_verified_jobs();
 if (select count(*) from cron.job j where j.jobname=any(jobs) and j.active)<>4 then raise exception 'Expected four active competition jobs'; end if;
 if exists(select 1 from unnest(allowed) fn where not has_function_privilege('authenticated',fn,'EXECUTE')) then raise exception 'Client grant incomplete'; end if;
 perform pg_notify('pgrst','reload schema');
 return competition_v2_private.rollout_status();
end $$;
revoke all on function competition_v2_private.request_push_probe(),competition_v2_private.rollout_status(),competition_v2_private.activate_verified() from public,anon,authenticated,service_role;

commit;
-- A real Firebase validate_only probe, not a push to any recipient. The result arrives asynchronously after commit.
select competition_v2_private.request_push_probe();
select competition_v2_private.rollout_status();
