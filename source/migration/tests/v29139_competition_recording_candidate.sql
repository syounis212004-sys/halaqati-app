-- Test-only recording implementation; not a migration or production installation.
\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Isolated competition fixture required'; end if;
end $$;
alter table competition_v2_private.participants add column left_on date check(left_on>=joined_on);
create table competition_v2_private.recorders(
 contest_id uuid not null, halaqa_key uuid not null, actor_key uuid not null,
 actor_id uuid references public.profiles(id) on delete set null,
 prayers text[] not null, valid_from date not null, valid_until date not null check(valid_until>=valid_from),
 active boolean not null, primary key(contest_id,halaqa_key,actor_key),
 foreign key(contest_id,halaqa_key) references competition_v2_private.scopes(contest_id,halaqa_key)
);
create index on competition_v2_private.recorders(actor_id);
create table competition_v2_private.prayer_facts(
 student_key uuid not null, student_id uuid references public.students(id) on delete set null,
 day date not null, prayer text not null check(prayer in ('fajr','dhuhr','asr','maghrib','isha')),
 status text not null check(status in ('in_mosque','outside_mosque','not_prayed')),
 mosque text, revision int not null check(revision>0), changed_at timestamptz not null default now(),
 primary key(student_key,day,prayer),
 check((status='in_mosque' and mosque is not null and char_length(btrim(mosque)) between 1 and 120) or (status<>'in_mosque' and mosque is null))
);
create index on competition_v2_private.prayer_facts(student_id);
create table competition_v2_private.prayer_overrides(
 contest_id uuid not null, student_key uuid not null, day date not null,
 prayer text not null check(prayer in ('fajr','dhuhr','asr','maghrib','isha')),
 status text not null check(status in ('excused','condition_unmet','none')),
 revision int not null check(revision>0), changed_at timestamptz not null default now(),
 primary key(contest_id,student_key,day,prayer),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key)
);
create table competition_v2_private.suspended_prayers(
 contest_id uuid not null references competition_v2_private.contests(id),
 day date not null, prayer text not null check(prayer in ('fajr','dhuhr','asr','maghrib','isha')),
 primary key(contest_id,day,prayer)
);
create table competition_v2_private.corrections(
 id uuid primary key default gen_random_uuid(), contest_id uuid not null, student_key uuid not null,
 day date not null, prayer text not null, kind text not null check(kind in ('fact','override')),
 proposed_status text not null, mosque text, expected_revision int not null check(expected_revision>=0),
 observed_revision int not null check(observed_revision>=0), requester_key uuid not null,
 reason text not null check(reason in ('revision_conflict','past_window','contest_closed')),
 state text not null default 'pending' check(state in ('pending','approved','rejected')),
 reviewer_key uuid, reviewed_at timestamptz, requested_at timestamptz not null default now(),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key)
);
create index on competition_v2_private.corrections(contest_id,state,student_key);
create table competition_v2_private.recording_audit(
 id bigint generated always as identity primary key, contest_id uuid not null references competition_v2_private.contests(id),
 actor_key uuid not null, action text not null, details jsonb not null, created_at timestamptz not null default now()
);
create index on competition_v2_private.recording_audit(contest_id,id);
do $$ declare t text; begin
 foreach t in array array['recorders','prayer_facts','prayer_overrides','suspended_prayers','corrections','recording_audit'] loop
   execute format('alter table competition_v2_private.%I enable row level security',t);
 end loop;
end $$;
revoke all on all tables in schema competition_v2_private from public,anon,authenticated;

create function competition_v2_private.student_in_scope(p_student uuid,p_halaqa uuid) returns boolean
language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.students s where s.id=p_student and s.status='active' and s.withdrawn_at is null
 and (s.halaqa_id=p_halaqa or exists(select 1 from public.student_halaqa_memberships m where m.student_id=s.id and m.halaqa_id=p_halaqa and m.status='active' and m.ended_at is null)))
$$;
create function competition_v2_private.can_record(p_contest uuid,p_student uuid,p_day date,p_prayer text,p_today date,p_review boolean) returns boolean
language sql stable security definer set search_path='' as $$
 select coalesce((select enabled from competition_v2_private.config where singleton),false)
 and competition_v2_private.actor_role() is not null
 and exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=p_student and p.student_id is not null)
 and (competition_v2_private.owner() or exists(
  select 1 from competition_v2_private.scopes s
  where s.contest_id=p_contest and s.halaqa_id in (select competition_v2_private.live_halaqas())
  and competition_v2_private.student_in_scope(p_student,s.halaqa_id)
  and (
   (competition_v2_private.scope_allowed(s.halaqa_id) and
    (case when p_review then competition_v2_private.actor_role()='supervisor' else competition_v2_private.actor_role() in ('admin','supervisor','teacher') end))
   or (not p_review and competition_v2_private.actor_role() in ('admin','teacher','supervisor') and exists(select 1 from competition_v2_private.recorders a where a.contest_id=s.contest_id and a.halaqa_key=s.halaqa_key
      and a.actor_id=auth.uid() and a.active and p_prayer=any(a.prayers)
      and p_day between a.valid_from and a.valid_until and p_today between a.valid_from and a.valid_until))
  )))
$$;
create function public.contest_v2_assign_recorder(p_op uuid,p_contest uuid,p_actor uuid,p_halaqa uuid,p_prayers text[],p_from date,p_until date,p_active boolean)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 payload:=jsonb_build_object('action','assign_recorder','contest',p_contest,'actor',p_actor,'halaqa',p_halaqa,'prayers',p_prayers,'from',p_from,'until',p_until,'active',p_active);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or not (c.run_status in ('upcoming','active','paused') or (c.run_status='in_review' and p_active=false)) then raise exception using errcode='22023',message='Invalid contest state'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 if p_active is null or p_actor is null or p_halaqa is null or p_from is null or p_until is null or p_from<r.starts_on or p_until>r.ends_on or p_until<p_from
 or cardinality(p_prayers) is null or cardinality(p_prayers)=0 or array_position(p_prayers,null) is not null or not(p_prayers<@r.prayers)
 or (select count(distinct x) from unnest(p_prayers) x)<>cardinality(p_prayers) then raise exception using errcode='22023',message='Invalid assignment'; end if;
 if not exists(select 1 from competition_v2_private.scopes where contest_id=p_contest and halaqa_id=p_halaqa) then raise exception using errcode='42501',message='Invalid assignment scope'; end if;
 if p_active and not exists(select 1 from public.profiles p where p.id=p_actor and p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('teacher','supervisor','admin')) then raise exception using errcode='42501',message='Inactive or unauthorized recorder'; end if;
 if p_active then
  insert into competition_v2_private.recorders values(p_contest,p_halaqa,p_actor,p_actor,p_prayers,p_from,p_until,true)
  on conflict(contest_id,halaqa_key,actor_key) do update set actor_id=excluded.actor_id,prayers=excluded.prayers,valid_from=excluded.valid_from,valid_until=excluded.valid_until,active=true;
 else
  update competition_v2_private.recorders set active=false where contest_id=p_contest and halaqa_key=p_halaqa and actor_key=p_actor;
 end if;
 if c.run_status='in_review' then update competition_v2_private.contests set review_dirty=true where id=p_contest; end if;
 response:=jsonb_build_object('status',case when p_active then 'assigned' else 'revoked' end);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'recorder_assignment',payload);
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function competition_v2_private.lock_record(p_student uuid,p_day date,p_prayer text) returns void
language sql volatile set search_path='' as $$ select pg_advisory_xact_lock(hashtextextended('prayer:'||p_student::text||':'||p_day::text||':'||p_prayer,29139)) $$;
create function competition_v2_private.current_revision(p_contest uuid,p_student uuid,p_day date,p_prayer text,p_kind text) returns int
language sql volatile set search_path='' as $$
 select coalesce(case when p_kind='fact' then
  (select revision from competition_v2_private.prayer_facts where student_key=p_student and day=p_day and prayer=p_prayer)
 else (select revision from competition_v2_private.prayer_overrides where contest_id=p_contest and student_key=p_student and day=p_day and prayer=p_prayer) end,0)
$$;
create function competition_v2_private.apply_record(p_contest uuid,p_student uuid,p_day date,p_prayer text,p_kind text,p_status text,p_mosque text,p_revision int) returns int
language plpgsql volatile set search_path='' as $$
begin
 if competition_v2_private.current_revision(p_contest,p_student,p_day,p_prayer,p_kind)<>p_revision then raise exception using errcode='40001',message='Revision changed'; end if;
 if p_kind='fact' then
  insert into competition_v2_private.prayer_facts(student_key,student_id,day,prayer,status,mosque,revision)
  values(p_student,p_student,p_day,p_prayer,p_status,p_mosque,p_revision+1)
  on conflict(student_key,day,prayer) do update set status=excluded.status,mosque=excluded.mosque,revision=excluded.revision,changed_at=now();
 else
  insert into competition_v2_private.prayer_overrides(contest_id,student_key,day,prayer,status,revision)
  values(p_contest,p_student,p_day,p_prayer,p_status,p_revision+1)
  on conflict(contest_id,student_key,day,prayer) do update set status=excluded.status,revision=excluded.revision,changed_at=now();
 end if;
 return p_revision+1;
end $$;
create function public.contest_v2_record(p_op uuid,p_contest uuid,p_student uuid,p_day date,p_prayer text,p_kind text,p_status text,p_mosque text,p_expected int)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; rev int; why text; correction uuid; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if p_kind is null or p_kind not in ('fact','override') or p_status is null or p_expected is null or p_expected<0
 or p_student is null or p_day is null or p_prayer is null
 or (p_kind='fact' and (p_status not in ('in_mosque','outside_mosque','not_prayed') or
  (p_status='in_mosque' and (p_mosque is null or char_length(btrim(p_mosque)) not between 1 and 120)) or
  (p_status<>'in_mosque' and p_mosque is not null)))
 or (p_kind='override' and (p_status not in ('excused','condition_unmet','none') or p_mosque is not null))
 then raise exception using errcode='22023',message='Invalid recording payload'; end if;
 if auth.uid() is null or p_op is null or competition_v2_private.actor_role() is null then raise exception using errcode='42501',message='Operation account required'; end if;
 perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||p_op::text,29139));
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or c.run_status='cancelled' then raise exception using errcode='42501',message='Recording unavailable'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 today:=(now() at time zone r.timezone)::date;
 if not competition_v2_private.can_record(p_contest,p_student,p_day,p_prayer,today,p_kind='override') then raise exception using errcode='42501',message='Recording scope denied'; end if;
 if c.run_status='upcoming' and today>=r.starts_on then
  update competition_v2_private.contests set run_status='active' where id=p_contest returning * into c;
 end if;
 if p_day>today or p_day not between r.starts_on and r.ends_on or not(p_prayer=any(r.prayers))
 or not exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=p_student and p_day>=p.joined_on and (p.left_on is null or p_day<=p.left_on))
 or exists(select 1 from competition_v2_private.suspended_prayers s where s.contest_id=p_contest and s.day=p_day and s.prayer=p_prayer)
 then raise exception using errcode='22023',message='Not a current recording opportunity'; end if;
 payload:=jsonb_build_object('action','record','contest',p_contest,'student',p_student,'day',p_day,'prayer',p_prayer,'kind',p_kind,'status',p_status,'mosque',p_mosque,'expected',p_expected);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 perform competition_v2_private.lock_record(p_student,p_day,p_prayer);
 rev:=competition_v2_private.current_revision(p_contest,p_student,p_day,p_prayer,p_kind);
 why:=case when c.run_status not in ('active','upcoming') then 'contest_closed'
 when rev<>p_expected then 'revision_conflict'
 when today-p_day>case when rev=0 then r.initial_grace_days else r.edit_grace_days end then 'past_window' end;
 if why is not null then
  insert into competition_v2_private.corrections(contest_id,student_key,day,prayer,kind,proposed_status,mosque,expected_revision,observed_revision,requester_key,reason)
  values(p_contest,p_student,p_day,p_prayer,p_kind,p_status,p_mosque,p_expected,rev,auth.uid(),why) returning id into correction;
  response:=jsonb_build_object('status','correction_requested','correction_id',correction,'reason',why,'revision',rev);
 else
  rev:=competition_v2_private.apply_record(p_contest,p_student,p_day,p_prayer,p_kind,p_status,p_mosque,rev);
  response:=jsonb_build_object('status','saved','revision',rev);
 end if;
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'record',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_review_correction(p_op uuid,p_correction uuid,p_approve boolean,p_expected int)
returns jsonb language plpgsql security definer set search_path='' as $$
declare q competition_v2_private.corrections%rowtype; c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; rev int; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if p_approve is null or p_expected is null or p_expected<0 then raise exception using errcode='22023',message='Invalid review'; end if;
 if auth.uid() is null or p_op is null or competition_v2_private.actor_role() is null then raise exception using errcode='42501',message='Operation account required'; end if;
 perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||p_op::text,29139));
 select * into q from competition_v2_private.corrections where id=p_correction;
 if not found then raise exception using errcode='42501',message='Correction unavailable'; end if;
 select * into strict c from competition_v2_private.contests where id=q.contest_id for update;
 select * into strict q from competition_v2_private.corrections where id=p_correction for update;
 select * into strict r from competition_v2_private.rules where contest_id=q.contest_id and version=1;
 today:=(now() at time zone r.timezone)::date;
 if not competition_v2_private.can_record(q.contest_id,q.student_key,q.day,q.prayer,today,true)
 or not(c.run_status='active' or (c.run_status='in_review' and competition_v2_private.owner()))
 then raise exception using errcode='42501',message='Correction review denied'; end if;
 payload:=jsonb_build_object('action','review_correction','id',p_correction,'approve',p_approve,'expected',p_expected);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 if q.state<>'pending' then raise exception using errcode='22023',message='Correction already reviewed'; end if;
 perform competition_v2_private.lock_record(q.student_key,q.day,q.prayer);
 rev:=competition_v2_private.current_revision(q.contest_id,q.student_key,q.day,q.prayer,q.kind);
 if rev<>p_expected then raise exception using errcode='40001',message='Reload correction before review'; end if;
 if p_approve then
  if not exists(select 1 from competition_v2_private.participants p where p.contest_id=q.contest_id and p.student_key=q.student_key and p.student_id is not null and q.day>=p.joined_on and (p.left_on is null or q.day<=p.left_on))
  or exists(select 1 from competition_v2_private.suspended_prayers s where s.contest_id=q.contest_id and s.day=q.day and s.prayer=q.prayer) then raise exception using errcode='22023',message='Opportunity no longer eligible'; end if;
  rev:=competition_v2_private.apply_record(q.contest_id,q.student_key,q.day,q.prayer,q.kind,q.proposed_status,q.mosque,rev);
 end if;
 update competition_v2_private.corrections set state=case when p_approve then 'approved' else 'rejected' end,reviewer_key=auth.uid(),reviewed_at=now() where id=p_correction;
 if c.run_status='in_review' then update competition_v2_private.contests set review_dirty=true where id=q.contest_id; end if;
 response:=jsonb_build_object('status',case when p_approve then 'approved' else 'rejected' end,'revision',rev);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(q.contest_id,auth.uid(),'review_correction',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
revoke all on all functions in schema competition_v2_private from public,anon,authenticated;
revoke all on function public.contest_v2_assign_recorder(uuid,uuid,uuid,uuid,text[],date,date,boolean),
 public.contest_v2_record(uuid,uuid,uuid,date,text,text,text,text,int),public.contest_v2_review_correction(uuid,uuid,boolean,int) from public,anon,authenticated;
grant execute on function public.contest_v2_assign_recorder(uuid,uuid,uuid,uuid,text[],date,date,boolean),
 public.contest_v2_record(uuid,uuid,uuid,date,text,text,text,text,int),public.contest_v2_review_correction(uuid,uuid,boolean,int) to authenticated;

-- One contest per batch; acquire receipt locks first, then process fact keys in a stable order.
create function public.contest_v2_record_batch(p_contest uuid,p_items jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare item record; op uuid; result jsonb; results jsonb:='{}'::jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if auth.uid() is null or competition_v2_private.actor_role() is null or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Recording unavailable'; end if;
 if p_contest is null or jsonb_typeof(p_items) is distinct from 'array' or jsonb_array_length(p_items) not between 1 and 100 then raise exception using errcode='22023',message='Batch must contain 1 to 100 records'; end if;
 for op in select distinct case when pg_input_is_valid(e->>'op_id','uuid') then (e->>'op_id')::uuid end as id
  from jsonb_array_elements(p_items) e order by id
 loop
  if op is not null then perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||op::text,29139)); end if;
 end loop;
 for item in select e,i from jsonb_array_elements(p_items) with ordinality as t(e,i)
  order by case when pg_input_is_valid(e->>'student_id','uuid') then (e->>'student_id')::uuid end, e->>'day', e->>'prayer',i
 loop
  begin
   if jsonb_typeof(item.e) is distinct from 'object' or coalesce(item.e->>'day','') !~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}$' then raise exception using errcode='22023',message='Invalid batch item'; end if;
   result:=public.contest_v2_record((item.e->>'op_id')::uuid,p_contest,(item.e->>'student_id')::uuid,(item.e->>'day')::date,
    item.e->>'prayer',item.e->>'kind',item.e->>'status',item.e->>'mosque',(item.e->>'expected_revision')::int);
  exception when insufficient_privilege or invalid_parameter_value or invalid_text_representation or invalid_datetime_format or datetime_field_overflow or numeric_value_out_of_range then
   result:=jsonb_build_object('status','error','code',SQLSTATE);
  end;
  results:=results||jsonb_build_object(item.i::text,result);
 end loop;
 return (select jsonb_agg(value order by key::int) from jsonb_each(results));
end $$;

-- Shared current-scope projection for daily reads and competition delta. No fact data is used
-- to determine scope; guardians/students never receive staff revision or mosque fields.
create function competition_v2_private.daily_access(p_contest uuid,p_day date,p_students uuid[] default null)
returns table(student_key uuid,name_snapshot text,prayer text,ord bigint,staff boolean,can_override boolean)
language sql stable security definer set search_path='' as $$
 with context as materialized (
  select r.prayers,(now() at time zone r.timezone)::date today,competition_v2_private.actor_role() role_name,
   competition_v2_private.owner() is_owner
  from competition_v2_private.contests c join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
  where c.id=p_contest and c.approval_status='approved' and c.run_status in ('active','upcoming','paused','in_review')
  and p_day between r.starts_on and least(r.ends_on,(now() at time zone r.timezone)::date)
  and (select enabled from competition_v2_private.config where singleton)
 ), candidates as materialized (
  select p.student_key,p.name_snapshot,p.student_id,x.is_owner,x.role_name,
   (x.role_name in ('guardian','student') and (s.user_id=auth.uid() or exists(
    select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid()))) family
  from competition_v2_private.participants p cross join context x join public.students s on s.id=p.student_id
  where p.contest_id=p_contest and p.student_id is not null and p_day>=p.joined_on and (p.left_on is null or p_day<=p.left_on)
  and (p_students is null or p.student_key=any(p_students)) and x.role_name is not null and x.role_name<>'donor'
 ), scope_rights as materialized (
  select sc.halaqa_id,competition_v2_private.scope_allowed(sc.halaqa_id) allowed,x.role_name
  from competition_v2_private.scopes sc cross join context x
  where sc.contest_id=p_contest and sc.halaqa_id in(select competition_v2_private.live_halaqas()) and not x.is_owner
 ), membership as materialized (
  select p.student_key,s.halaqa_id from candidates p join public.students s on s.id=p.student_id
   join scope_rights sc on sc.halaqa_id=s.halaqa_id where s.status='active' and s.withdrawn_at is null
  union
  select p.student_key,m.halaqa_id from candidates p join public.students s on s.id=p.student_id
   join public.student_halaqa_memberships m on m.student_id=s.id and m.status='active' and m.ended_at is null
   join scope_rights sc on sc.halaqa_id=m.halaqa_id where s.status='active' and s.withdrawn_at is null
 ), implicit as materialized (
  select m.student_key,bool_or(sc.allowed and sc.role_name in ('admin','teacher','supervisor')) can_record,
   bool_or(sc.allowed and sc.role_name='supervisor') can_review
  from membership m join scope_rights sc using(halaqa_id) group by m.student_key
 ), delegated as materialized (
  select distinct m.student_key,q.prayer from membership m cross join context x
  join competition_v2_private.recorders a on a.contest_id=p_contest and a.halaqa_key=m.halaqa_id
   and a.actor_id=auth.uid() and a.active and p_day between a.valid_from and a.valid_until and x.today between a.valid_from and a.valid_until
   and x.role_name in ('admin','teacher','supervisor')
  cross join unnest(a.prayers) q(prayer)
 ), cells as (
  select p.student_key,p.name_snapshot,q.prayer,q.ord,p.family,
   (p.is_owner or coalesce(i.can_record,false) or d.student_key is not null) staff,
   (p.is_owner or coalesce(i.can_review,false)) can_override
  from candidates p cross join context x cross join unnest(x.prayers) with ordinality q(prayer,ord)
  left join implicit i on i.student_key=p.student_key
  left join delegated d on d.student_key=p.student_key and d.prayer=q.prayer
 )
 select c.student_key,c.name_snapshot,c.prayer,c.ord,c.staff,c.staff and c.can_override
 from cells c where c.staff or c.family
$$;

create function competition_v2_private.daily_projection(p_contest uuid,p_day date,p_students uuid[])
returns table(student_key uuid,ord bigint,row_data jsonb)
language sql stable security definer set search_path='' as $$
 select a.student_key,a.ord,
 jsonb_build_object('student_id',a.student_key,'name',a.name_snapshot,'day',p_day,'prayer',a.prayer,'status',
  case when s.contest_id is not null then 'suspended'
   when o.status='excused' then 'excused'
   when f.status is null then 'unrecorded'
   when f.status='not_prayed' then 'not_prayed'
   when f.status='outside_mosque' then 'outside_mosque'
   when o.status='condition_unmet' or (r.approved_mosques is not null and not(f.mosque=any(r.approved_mosques))) then 'condition_unmet'
   else 'qualified' end)
 || case when a.staff then jsonb_build_object('fact_status',f.status,'mosque',f.mosque,'fact_revision',coalesce(f.revision,0),
  'override_status',o.status,'override_revision',coalesce(o.revision,0),'can_override',a.can_override) else '{}'::jsonb end
 from competition_v2_private.daily_access(p_contest,p_day,p_students) a
 join competition_v2_private.rules r on r.contest_id=p_contest and r.version=1
 left join competition_v2_private.prayer_facts f on f.student_key=a.student_key and f.day=p_day and f.prayer=a.prayer
 left join competition_v2_private.prayer_overrides o on o.contest_id=p_contest and o.student_key=a.student_key and o.day=p_day and o.prayer=a.prayer
 left join competition_v2_private.suspended_prayers s on s.contest_id=p_contest and s.day=p_day and s.prayer=a.prayer
$$;
revoke all on function competition_v2_private.daily_access(uuid,date,uuid[]),competition_v2_private.daily_projection(uuid,date,uuid[])
from public,anon,authenticated;

-- Only expose live daily data. Finalized history must use immutable results.
create function public.contest_v2_daily(p_contest uuid,p_day date,p_after_student uuid default null,p_limit int default 100)
returns jsonb language plpgsql stable security definer set search_path='' as $$
declare ids uuid[]; page_ids uuid[]; response jsonb; more boolean;
begin
 if p_limit is null or p_limit not between 1 and 200 then raise exception using errcode='22023',message='Invalid page size'; end if;
 select coalesce(array_agg(student_key order by student_key),'{}'::uuid[]) into ids
 from (select distinct a.student_key from competition_v2_private.daily_access(p_contest,p_day,null) a
 where p_after_student is null or a.student_key>p_after_student order by a.student_key limit p_limit+1) q;
 more:=cardinality(ids)>p_limit;
 page_ids:=ids[1:p_limit];
 select jsonb_build_object('rows',coalesce(jsonb_agg(p.row_data order by p.student_key,p.ord),'[]'::jsonb),
 'next_after',case when more then page_ids[cardinality(page_ids)] else null end) into response
 from competition_v2_private.daily_projection(p_contest,p_day,page_ids) p;
 return response;
end $$;
revoke all on function public.contest_v2_record_batch(uuid,jsonb),public.contest_v2_daily(uuid,date,uuid,int) from public,anon,authenticated;
grant execute on function public.contest_v2_record_batch(uuid,jsonb),public.contest_v2_daily(uuid,date,uuid,int) to authenticated;


-- Delegations grant contest discovery only while their current scope and period are valid.
create function competition_v2_private.scoped_contest_list(p_id uuid) returns jsonb
language sql stable security definer set search_path='' as $$
 select coalesce(jsonb_agg(to_jsonb(v) order by v.created_at desc,v.id),'[]'::jsonb) from (
  select c.id,c.name,c.title,c.approval_status,case when c.run_status='upcoming' and (now() at time zone r.timezone)::date>=r.starts_on then 'active' else c.run_status end as run_status,
   c.created_at,r.starts_on,r.ends_on,r.timezone,(now() at time zone r.timezone)::date as server_day,c.review_version,c.result_version,r.achievement_certificates,c.conditions,c.reward,
   (c.creator_id=auth.uid() and c.approval_status='rejected') as can_resubmit,
   case when c.creator_id=auth.uid() or competition_v2_private.owner() then c.reject_reason end reject_reason,
   competition_v2_private.owner() as can_manage,
   (competition_v2_private.owner() or exists(select 1 from competition_v2_private.recorders a join competition_v2_private.scopes sc using(contest_id,halaqa_key)
    where a.contest_id=c.id and a.actor_id=auth.uid() and a.active and sc.halaqa_id in (select competition_v2_private.live_halaqas()))) as can_signoff
  from competition_v2_private.contests c join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
  where (p_id is null or c.id=p_id) and competition_v2_private.actor_role() is not null and (select enabled from competition_v2_private.config where singleton) and
    (competition_v2_private.owner() or c.creator_id=auth.uid() or
      (c.approval_status='approved' and (
        (competition_v2_private.actor_role() in ('admin','teacher','supervisor') and exists(select 1 from competition_v2_private.scopes s where s.contest_id=c.id and competition_v2_private.scope_allowed(s.halaqa_id)))
        or (competition_v2_private.actor_role() in ('admin','teacher','supervisor') and c.run_status in ('upcoming','active','paused','in_review') and exists(
          select 1 from competition_v2_private.recorders a join competition_v2_private.scopes s on s.contest_id=a.contest_id and s.halaqa_key=a.halaqa_key
          where a.contest_id=c.id and a.actor_id=auth.uid() and a.active
          and s.halaqa_id in (select competition_v2_private.live_halaqas())
          and (c.run_status='in_review' or (now() at time zone r.timezone)::date between a.valid_from and a.valid_until)))
        or (competition_v2_private.actor_role() in ('guardian','student') and exists(
          select 1 from competition_v2_private.participants p join public.students s on s.id=p.student_id where p.contest_id=c.id and
            (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid())))))))
  order by c.created_at desc,c.id limit 100
 ) v
$$;
revoke all on function competition_v2_private.scoped_contest_list(uuid) from public,anon,authenticated;
create or replace function public.contest_v2_list() returns jsonb language sql stable security definer set search_path='' as $$
 select competition_v2_private.scoped_contest_list(null)
$$;
create function public.contest_v2_get(p_contest uuid) returns jsonb language sql stable security definer set search_path='' as $$
 select case when p_contest is null then '{}'::jsonb else coalesce(competition_v2_private.scoped_contest_list(p_contest)->0,'{}'::jsonb) end
$$;
revoke all on function public.contest_v2_list(),public.contest_v2_get(uuid) from public,anon,authenticated;
grant execute on function public.contest_v2_list(),public.contest_v2_get(uuid) to authenticated;
