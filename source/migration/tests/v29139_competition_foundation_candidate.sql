-- TEST-ONLY implementation candidate. Never run against production or promote without the remaining gates.
\set ON_ERROR_STOP on
do $$ begin
 if current_database() <> 'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then
   raise exception 'Isolated competition fixture required';
 end if;
end $$;
create schema competition_v2_private;
revoke all on schema competition_v2_private from public,anon,authenticated;
create table competition_v2_private.config(singleton boolean primary key check(singleton), enabled boolean not null default false);
insert into competition_v2_private.config(singleton) values(true);
create table competition_v2_private.contests(
 id uuid primary key default gen_random_uuid(), creator_key uuid not null,
 creator_id uuid references public.profiles(id) on delete set null,
 creator_role text not null check(creator_role in ('admin','supervisor','teacher','donor')),
 name text not null check(char_length(name) between 3 and 80), title text not null check(char_length(title) between 3 and 120),
 conditions text not null check(char_length(conditions) between 10 and 2000), reward text not null check(char_length(reward) between 3 and 500),
 approval_status text not null default 'pending' check(approval_status in ('pending','approved','rejected')),
 run_status text check(run_status in ('upcoming','active','paused','in_review','finalized','archived','cancelled')),
 decided_by uuid references public.profiles(id) on delete set null, decided_at timestamptz, reject_reason text,
 created_at timestamptz not null default now(),
 review_version int not null default 0 check(review_version>=0), result_version int not null default 0 check(result_version>=0),
 review_dirty boolean not null default false,
 check((approval_status='approved')=(run_status is not null))
);
create index on competition_v2_private.contests(creator_id);
create index on competition_v2_private.contests(decided_by);
create table competition_v2_private.rules(
 contest_id uuid not null references competition_v2_private.contests(id) on delete cascade, version int not null check(version>0),
 starts_on date not null, ends_on date not null check(ends_on-starts_on between 0 and 364),
 timezone text not null, prayers text[] not null check(cardinality(prayers) between 1 and 5 and prayers <@ array['fajr','dhuhr','asr','maghrib','isha'] and array_position(prayers,null) is null),
 approved_mosques text[], excuse_policy text not null check(excuse_policy in ('exclude_from_denom','keep_in_denom')),
 min_rate int check(min_rate between 0 and 100), min_coverage int check(min_coverage between 0 and 100),
 winners_count int not null check(winners_count between 1 and 5000),
 tie_policy text not null check(tie_policy in ('shared_rank','streak_then_shared','rate_then_shared')),
 initial_grace_days int not null check(initial_grace_days between 0 and 365), edit_grace_days int not null check(edit_grace_days between 0 and 365),
 review_hours int not null check(review_hours between 1 and 8760), frozen_at timestamptz,
 late_join_until date check(late_join_until between starts_on and ends_on),
 show_rank_to_guardian boolean not null default false,
 achievement_certificates boolean not null default false,
 primary key(contest_id,version)
);
create table competition_v2_private.scopes(
 contest_id uuid not null references competition_v2_private.contests(id) on delete cascade,
 halaqa_key uuid not null, halaqa_id uuid references public.halaqas(id) on delete set null, name_snapshot text not null,
 primary key(contest_id,halaqa_key)
);
create index on competition_v2_private.scopes(halaqa_id);
create table competition_v2_private.participants(
 contest_id uuid not null references competition_v2_private.contests(id) on delete cascade,
 student_key uuid not null, student_id uuid references public.students(id) on delete set null,
 name_snapshot text not null, joined_on date not null,
 primary key(contest_id,student_key)
);
create index on competition_v2_private.participants(student_id);

create table competition_v2_private.participant_scope_snapshots(
 contest_id uuid not null,student_key uuid not null,halaqa_key uuid not null,halaqa_name text not null,center_name text not null,primary_at_join boolean not null,
 primary key(contest_id,student_key,halaqa_key),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key) on delete cascade,
 foreign key(contest_id,halaqa_key) references competition_v2_private.scopes(contest_id,halaqa_key) on delete cascade
);
alter table competition_v2_private.participant_scope_snapshots enable row level security;

create table competition_v2_private.receipts(
 actor_key uuid not null, op_id uuid not null, payload jsonb not null, response jsonb not null,
 primary key(actor_key,op_id)
);
do $$ declare t text; begin
 foreach t in array array['config','contests','rules','scopes','participants','receipts'] loop
   execute format('alter table competition_v2_private.%I enable row level security',t);
 end loop;
end $$;
revoke all on all tables in schema competition_v2_private from public,anon,authenticated;

create function competition_v2_private.actor_role() returns text
language sql stable security definer set search_path='' as $$
 select case when p.role::text='observer' then 'donor' else p.role::text end
 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
$$;
create function competition_v2_private.owner() returns boolean
language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
 and p.role::text='admin' and p.is_platform_owner)
$$;
create function competition_v2_private.live_halaqas() returns setof uuid
language sql stable security definer set search_path='' as $$
 select h.id from public.halaqas h
 left join public.associations a on a.id=h.association_id
 left join public.centers c on c.id=h.center_id
 where h.active and h.archived_at is null
 and (h.association_id is null or (a.status='active' and a.retired_at is null))
 and (h.center_id is null or c.active)
$$;
create function competition_v2_private.scope_allowed(p_halaqa uuid) returns boolean
language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.halaqas h where h.id=p_halaqa and h.id in (select competition_v2_private.live_halaqas()) and
  (competition_v2_private.owner()
  or (competition_v2_private.actor_role()='admin' and exists(select 1 from public.profiles p where p.id=auth.uid() and p.association_id is not null and p.association_id=h.association_id))
  or (competition_v2_private.actor_role()='teacher' and exists(select 1 from public.halaqa_teachers t where t.teacher_id=auth.uid() and t.halaqa_id=h.id))
  or (competition_v2_private.actor_role()='supervisor' and (h.supervisor_id=auth.uid() or exists(select 1 from public.halaqa_supervisors s where s.supervisor_id=auth.uid() and s.halaqa_id=h.id)))
  or (competition_v2_private.actor_role()='donor' and exists(select 1 from public.donor_halaqas d where d.donor_id=auth.uid() and d.halaqa_id=h.id and d.active))))
$$;
create function competition_v2_private.eligible_students(p_scopes uuid[]) returns setof uuid
language sql stable security definer set search_path='' as $$
 select s.id from public.students s where s.status='active' and s.withdrawn_at is null
 and (s.halaqa_id=any(p_scopes) or exists(select 1 from public.student_halaqa_memberships m where m.student_id=s.id and m.halaqa_id=any(p_scopes) and m.status='active' and m.ended_at is null))
$$;

create function competition_v2_private.capture_participant_scopes(p_contest uuid,p_student uuid default null) returns void
language sql set search_path='' as $$
 insert into competition_v2_private.participant_scope_snapshots
 select p.contest_id,p.student_key,sc.halaqa_key,sc.name_snapshot,coalesce(ce.name,sc.name_snapshot),coalesce(st.halaqa_id=h.id,false)
 from competition_v2_private.participants p join public.students st on st.id=p.student_id
 join competition_v2_private.scopes sc on sc.contest_id=p.contest_id
 join public.halaqas h on h.id=sc.halaqa_id left join public.centers ce on ce.id=h.center_id
 where p.contest_id=p_contest and (p_student is null or p.student_key=p_student)
 and st.status='active' and st.withdrawn_at is null
 and (st.halaqa_id=h.id or exists(select 1 from public.student_halaqa_memberships m where m.student_id=st.id and m.halaqa_id=h.id and m.status='active' and m.ended_at is null))
 on conflict do nothing
$$;
create function competition_v2_private.capture_participant_scope_insert() returns trigger
language plpgsql set search_path='' as $$
begin
 perform competition_v2_private.capture_participant_scopes(new.contest_id,new.student_key);
 return new;
end $$;
create trigger capture_participant_scope_insert after insert on competition_v2_private.participants
 for each row execute function competition_v2_private.capture_participant_scope_insert();
revoke all on function competition_v2_private.capture_participant_scopes(uuid,uuid),competition_v2_private.capture_participant_scope_insert() from public,anon,authenticated;

create function competition_v2_private.replay(p_op uuid,p_payload jsonb) returns jsonb
language plpgsql volatile security definer set search_path='' as $$
declare saved competition_v2_private.receipts%rowtype;
begin
 if auth.uid() is null or p_op is null then raise exception using errcode='22023',message='Operation id required'; end if;
 perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||p_op::text,29139));
 select * into saved from competition_v2_private.receipts where actor_key=auth.uid() and op_id=p_op;
 if found then
  if saved.payload is distinct from p_payload then raise exception using errcode='22023',message='Operation id reused with different payload'; end if;
  return saved.response;
 end if;
 return null;
end $$;

create function public.contest_v2_capabilities() returns jsonb
language sql stable security definer set search_path='' as $$
 select jsonb_build_object('version',1,'enabled',competition_v2_private.actor_role() is not null and
 (select enabled from competition_v2_private.config where singleton),'server_time',now())
$$;

create function public.contest_v2_create(p_op_id uuid,p_meta jsonb,p_scope_kind text,p_scope_ids uuid[],p_student_ids uuid[],p_rules jsonb)
returns jsonb language plpgsql volatile security definer set search_path='' as $$
declare actor text:=competition_v2_private.actor_role(); scopes uuid[]; students uuid[]; chosen uuid[];
  d1 date; d2 date; late_until date; zone text; prayers text[]; mosques text[]; policy text; nr int; nc int; winners int; tie text;
  initial_days int; edit_days int; review int; reveal_rank boolean; achievement boolean; cid uuid; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if actor is null or actor not in ('admin','supervisor','teacher','donor') or not (select enabled from competition_v2_private.config where singleton) then
  raise exception using errcode='42501',message='Competition creation not allowed';
 end if;
 if actor='donor' and p_student_ids is not null then raise exception using errcode='42501',message='Donor may propose whole scope only'; end if;
 if p_scope_kind not in ('halaqa','multiple_halaqas','center','association') or p_scope_kind is null
 or cardinality(p_scope_ids) is null or cardinality(p_scope_ids) not between 1 and 500
 or array_position(p_scope_ids,null) is not null
 or (select count(distinct x) from unnest(p_scope_ids) x)<>cardinality(p_scope_ids)
 or (p_scope_kind<>'multiple_halaqas' and cardinality(p_scope_ids)<>1) then
  raise exception using errcode='22023',message='Invalid competition scope';
 end if;
 select array_agg(h.id order by h.id) into scopes from public.halaqas h
 where h.id in (select competition_v2_private.live_halaqas()) and
  case p_scope_kind when 'center' then h.center_id=any(p_scope_ids)
  when 'association' then h.association_id=any(p_scope_ids) else h.id=any(p_scope_ids) end;
 if scopes is null or (p_scope_kind in ('halaqa','multiple_halaqas') and cardinality(scopes)<>cardinality(p_scope_ids))
 or exists(select 1 from unnest(scopes) h where not competition_v2_private.scope_allowed(h)) then
  raise exception using errcode='42501',message='Competition scope not allowed';
 end if;
 payload:=jsonb_build_object('action','create','meta',p_meta,'scope_kind',p_scope_kind,'scope_ids',p_scope_ids,'student_ids',p_student_ids,'rules',p_rules);
 response:=competition_v2_private.replay(p_op_id,payload); if response is not null then return response; end if;
 if jsonb_typeof(p_meta) is distinct from 'object' or jsonb_typeof(p_rules) is distinct from 'object'
 or jsonb_typeof(p_rules->'prayers') is distinct from 'array' then raise exception using errcode='22023',message='Invalid contest rules'; end if;
 if exists(select 1 from jsonb_object_keys(p_rules) k(key) where k.key not in
 ('starts_on','ends_on','timezone','prayers','approved_mosques','excuse_policy','min_rate','min_coverage','winners_count','tie_policy','initial_grace_days','edit_grace_days','review_hours','late_join_until','show_rank_to_guardian','achievement_certificates')) then
  raise exception using errcode='22023',message='Unsupported contest rule';
 end if;
 d1:=(p_rules->>'starts_on')::date; d2:=(p_rules->>'ends_on')::date; zone:=p_rules->>'timezone';
 late_until:=(p_rules->>'late_join_until')::date;
 if late_until is not null and (d1 is null or d2 is null or late_until not between d1 and d2) then raise exception using errcode='22023',message='Invalid late join deadline'; end if;
 prayers:=array(select jsonb_array_elements_text(p_rules->'prayers'));
 if d1 is null or d2 is null or d2-d1 not between 0 and 364
 or zone is null or not exists(select 1 from pg_catalog.pg_timezone_names z where z.name=zone)
 or cardinality(prayers) not between 1 and 5 or array_position(prayers,null) is not null
 or not(prayers <@ array['fajr','dhuhr','asr','maghrib','isha'])
 or (select count(distinct x) from unnest(prayers) x)<>cardinality(prayers) then
   raise exception using errcode='22023',message='Invalid dates, timezone or prayers';
 end if;
 if p_rules ? 'approved_mosques' and jsonb_typeof(p_rules->'approved_mosques')<>'null' then
   if jsonb_typeof(p_rules->'approved_mosques')<>'array' then raise exception using errcode='22023',message='Invalid mosque list'; end if;
   mosques:=array(select btrim(x) from jsonb_array_elements_text(p_rules->'approved_mosques') x);
   if cardinality(mosques) not between 1 and 100 or array_position(mosques,null) is not null
   or exists(select 1 from unnest(mosques) x where char_length(x) not between 1 and 120)
   or (select count(distinct x) from unnest(mosques) x)<>cardinality(mosques) then
     raise exception using errcode='22023',message='Invalid mosque list';
   end if;
 end if;
 policy:=coalesce(p_rules->>'excuse_policy','keep_in_denom'); nr:=(p_rules->>'min_rate')::int; nc:=(p_rules->>'min_coverage')::int;
 winners:=coalesce((p_rules->>'winners_count')::int,3); tie:=coalesce(p_rules->>'tie_policy','shared_rank');
 initial_days:=coalesce((p_rules->>'initial_grace_days')::int,7); edit_days:=coalesce((p_rules->>'edit_grace_days')::int,3);
 review:=coalesce((p_rules->>'review_hours')::int,72);
 if p_rules ? 'show_rank_to_guardian' and jsonb_typeof(p_rules->'show_rank_to_guardian') is distinct from 'boolean' then raise exception using errcode='22023',message='Invalid rank visibility'; end if;
 reveal_rank:=coalesce((p_rules->>'show_rank_to_guardian')::boolean,false);
 if p_rules ? 'achievement_certificates' and jsonb_typeof(p_rules->'achievement_certificates') is distinct from 'boolean' then raise exception using errcode='22023',message='Invalid achievement certificate policy'; end if;
 achievement:=coalesce((p_rules->>'achievement_certificates')::boolean,false);
 select array_agg(x order by x) into students from competition_v2_private.eligible_students(scopes) x;
 if p_student_ids is not null then
   chosen:=array(select distinct x from unnest(p_student_ids) x order by x);
   if cardinality(chosen)=0 or array_position(chosen,null) is not null or students is null or not(chosen<@students) then
     raise exception using errcode='42501',message='Participant not in authorized scope';
   end if;
 else chosen:=students; end if;
 if chosen is null or cardinality(chosen) not between 1 and 10000 then raise exception using errcode='22023',message='Invalid participant count'; end if;
 insert into competition_v2_private.contests(creator_key,creator_id,creator_role,name,title,conditions,reward)
 values(auth.uid(),auth.uid(),actor,btrim(p_meta->>'name'),btrim(p_meta->>'title'),btrim(p_meta->>'conditions'),btrim(p_meta->>'reward'))
 returning id into cid;
 insert into competition_v2_private.rules values(cid,1,d1,d2,zone,prayers,mosques,policy,nr,nc,winners,tie,initial_days,edit_days,review,null,late_until,reveal_rank,achievement);
 insert into competition_v2_private.scopes select cid,h.id,h.id,h.name from public.halaqas h where h.id=any(scopes);
 insert into competition_v2_private.participants select cid,s.id,s.id,s.full_name,d1 from public.students s where s.id=any(chosen);
 response:=jsonb_build_object('id',cid,'approval_status','pending');
 insert into competition_v2_private.receipts values(auth.uid(),p_op_id,payload,response);
 return response;
end $$;

create function public.contest_v2_decide(p_op_id uuid,p_contest_id uuid,p_decision text,p_reason text default null)
returns jsonb language plpgsql volatile security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; rules competition_v2_private.rules%rowtype; scope_ids uuid[]; live_students uuid[]; payload jsonb; response jsonb; today date;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then
  raise exception using errcode='42501',message='Only active platform owner may approve';
 end if;
 if p_decision is null or p_decision not in ('approve','reject') or (p_decision='reject' and char_length(btrim(coalesce(p_reason,''))) not between 3 and 500) then
  raise exception using errcode='22023',message='Invalid decision';
 end if;
 payload:=jsonb_build_object('action','decide','contest_id',p_contest_id,'decision',p_decision,'reason',p_reason);
 response:=competition_v2_private.replay(p_op_id,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest_id for update;
 if not found or c.approval_status<>'pending' then raise exception using errcode='22023',message='Contest is not pending'; end if;
 if p_decision='approve' then
   select * into strict rules from competition_v2_private.rules where contest_id=c.id and version=1;
   today:=(now() at time zone rules.timezone)::date;
   if today>rules.starts_on then raise exception using errcode='22023',message='Approval must precede or coincide with start date'; end if;
   if exists(select 1 from competition_v2_private.scopes s where s.contest_id=c.id and (s.halaqa_id is null or not competition_v2_private.scope_allowed(s.halaqa_id))) then
     raise exception using errcode='42501',message='Scope is no longer active';
   end if;
   select array_agg(halaqa_id) into scope_ids from competition_v2_private.scopes where contest_id=c.id;
   live_students:=array(select competition_v2_private.eligible_students(scope_ids));
   if exists(select 1 from competition_v2_private.participants s where s.contest_id=c.id and (s.student_id is null or not(s.student_id=any(live_students)))) then
     raise exception using errcode='42501',message='Participant eligibility changed';
   end if;
   delete from competition_v2_private.participant_scope_snapshots where contest_id=c.id;
   perform competition_v2_private.capture_participant_scopes(c.id,null);
   update competition_v2_private.rules set frozen_at=now() where contest_id=c.id and version=1;
   update competition_v2_private.contests set approval_status='approved',run_status=case when today=rules.starts_on then 'active' else 'upcoming' end,
   decided_by=auth.uid(),decided_at=now() where id=c.id returning * into c;
 else
   update competition_v2_private.contests set approval_status='rejected',reject_reason=btrim(p_reason),decided_by=auth.uid(),decided_at=now()
   where id=c.id returning * into c;
 end if;
 response:=jsonb_build_object('id',c.id,'approval_status',c.approval_status,'run_status',c.run_status);
 insert into competition_v2_private.receipts values(auth.uid(),p_op_id,payload,response);
 return response;
end $$;

create function public.contest_v2_list() returns jsonb
language sql stable security definer set search_path='' as $$
 select coalesce(jsonb_agg(to_jsonb(v) order by v.created_at desc,v.id),'[]'::jsonb) from (
  select c.id,c.name,c.title,c.approval_status,case when c.run_status='upcoming' and (now() at time zone r.timezone)::date>=r.starts_on then 'active' else c.run_status end as run_status,c.created_at,r.starts_on,r.ends_on
  from competition_v2_private.contests c join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
  where competition_v2_private.actor_role() is not null and (select enabled from competition_v2_private.config where singleton) and
    (competition_v2_private.owner() or c.creator_id=auth.uid() or
      (c.approval_status='approved' and (
        (competition_v2_private.actor_role() in ('admin','teacher','supervisor') and exists(select 1 from competition_v2_private.scopes s where s.contest_id=c.id and competition_v2_private.scope_allowed(s.halaqa_id)))
        or (competition_v2_private.actor_role() in ('guardian','student') and exists(
          select 1 from competition_v2_private.participants p join public.students s on s.id=p.student_id where p.contest_id=c.id and
            (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid())))))))
  order by c.created_at desc,c.id limit 100
 ) v
$$;
revoke all on all functions in schema competition_v2_private from public,anon,authenticated;
revoke all on function public.contest_v2_capabilities(),public.contest_v2_create(uuid,jsonb,text,uuid[],uuid[],jsonb),
 public.contest_v2_decide(uuid,uuid,text,text),public.contest_v2_list() from public,anon,authenticated;
grant execute on function public.contest_v2_capabilities(),public.contest_v2_create(uuid,jsonb,text,uuid[],uuid[],jsonb),
 public.contest_v2_decide(uuid,uuid,text,text),public.contest_v2_list() to authenticated;
