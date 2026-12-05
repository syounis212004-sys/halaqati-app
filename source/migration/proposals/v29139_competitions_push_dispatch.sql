-- Halaqati: durable competition-only FCM outbox (review candidate).
-- Requires consolidated dormant installation and overview snapshot follow-up.
-- Never activates the feature, installs cron jobs, exposes credentials or sends a push.
begin;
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
commit;
select public.contest_v2_capabilities();
