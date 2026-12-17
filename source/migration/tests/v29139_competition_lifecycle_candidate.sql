-- Test-only participant and lifecycle management. All changes preserve history and share the V2 mutation gate.
\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Isolated competition fixture required'; end if;
end $$;
create function public.contest_v2_participation(p_op uuid,p_contest uuid,p_students uuid[],p_action text,p_reason text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; scope_ids uuid[]; ids uuid[]; changed int; effective_day date; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_action is null or p_action not in ('enroll','withdraw') or p_reason is null or char_length(btrim(p_reason)) not between 3 and 500
 or cardinality(p_students) is null or cardinality(p_students) not between 1 and 1000 or array_position(p_students,null) is not null then
  raise exception using errcode='22023',message='Invalid participant change';
 end if;
 payload:=jsonb_build_object('action','participation','contest',p_contest,'students',p_students,'change',p_action,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or c.run_status not in ('upcoming','active','paused') then raise exception using errcode='22023',message='Participant roster is locked'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 today:=(now() at time zone r.timezone)::date;
 if today>r.ends_on then raise exception using errcode='22023',message='Contest window has ended'; end if;
 ids:=array(select distinct x from unnest(p_students) x order by x);
 if p_action='enroll' then
  if today>r.starts_on and (r.late_join_until is null or today>r.late_join_until) then raise exception using errcode='22023',message='Late enrollment window closed'; end if;
  select array_agg(s.halaqa_id) into scope_ids from competition_v2_private.scopes s
   where s.contest_id=p_contest and s.halaqa_id in (select competition_v2_private.live_halaqas());
  if scope_ids is null or exists(select 1 from unnest(ids) x where not exists(select 1 from competition_v2_private.eligible_students(scope_ids) e where e=x)) then
   raise exception using errcode='42501',message='Participant outside current scope';
  end if;
  if exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=any(ids) and p.left_on is not null) then
   raise exception using errcode='22023',message='Withdrawn participant cannot be silently reenrolled';
  end if;
  -- The contest row lock serializes enrollment; include historical/withdrawn identities in the cap.
  if (select count(*) from competition_v2_private.participants p where p.contest_id=p_contest)
   + (select count(*) from unnest(ids) u(id) where not exists(
      select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=u.id))>10000 then
   raise exception using errcode='22023',message='Participant limit exceeded';
  end if;
  effective_day:=greatest(today,r.starts_on);
  insert into competition_v2_private.participants(contest_id,student_key,student_id,name_snapshot,joined_on)
  select p_contest,s.id,s.id,s.full_name,effective_day from public.students s where s.id=any(ids)
  on conflict(contest_id,student_key) do nothing;
  get diagnostics changed=row_count;
  response:=jsonb_build_object('status','enrolled','changed',changed,'joined_on',effective_day);
 else
  if today<r.starts_on then raise exception using errcode='22023',message='Withdrawal is only available from the start date'; end if;
  if exists(select 1 from unnest(ids) x where not exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=x and p.joined_on<=today)) then
   raise exception using errcode='22023',message='Student is not an enrolled participant';
  end if;
  update competition_v2_private.participants set left_on=today where contest_id=p_contest and student_key=any(ids) and left_on is null;
  get diagnostics changed=row_count;
  response:=jsonb_build_object('status','withdrawn','changed',changed,'left_on',today);
 end if;
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'participation',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_suspend(p_op uuid,p_contest uuid,p_day date,p_prayers text[],p_active boolean,p_reason text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; changed int; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_day is null or p_active is null or p_reason is null or char_length(btrim(p_reason)) not between 3 and 500
 or cardinality(p_prayers) is null or cardinality(p_prayers) not between 1 and 5 or array_position(p_prayers,null) is not null then raise exception using errcode='22023',message='Invalid suspension'; end if;
 payload:=jsonb_build_object('action','suspend','contest',p_contest,'day',p_day,'prayers',p_prayers,'active',p_active,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or c.run_status not in ('upcoming','active','paused','in_review') then raise exception using errcode='22023',message='Contest is locked'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 if p_day not between r.starts_on and r.ends_on or not(p_prayers<@r.prayers) then raise exception using errcode='22023',message='Suspension outside rule opportunities'; end if;
 if p_active then
  insert into competition_v2_private.suspended_prayers(contest_id,day,prayer)
  select p_contest,p_day,x from unnest(p_prayers) x on conflict do nothing;
 else
  delete from competition_v2_private.suspended_prayers where contest_id=p_contest and day=p_day and prayer=any(p_prayers);
 end if;
 get diagnostics changed=row_count;
 if c.run_status='in_review' and changed>0 then update competition_v2_private.contests set review_dirty=true where id=p_contest; end if;
 response:=jsonb_build_object('status',case when p_active then 'suspended' else 'resumed' end,'changed',changed);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'suspend',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_transition(p_op uuid,p_contest uuid,p_action text,p_reason text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; next_status text; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_action is null or p_action not in ('pause','resume','archive','cancel') or p_reason is null or char_length(btrim(p_reason)) not between 3 and 500 then raise exception using errcode='22023',message='Invalid state change'; end if;
 payload:=jsonb_build_object('action','transition','contest',p_contest,'transition',p_action,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' then raise exception using errcode='22023',message='Contest not approved'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 today:=(now() at time zone r.timezone)::date;
 next_status:=case
 when p_action='pause' and c.run_status in ('active','upcoming') and today between r.starts_on and r.ends_on then 'paused'
 when p_action='resume' and c.run_status='paused' and today<=r.ends_on then case when today<r.starts_on then 'upcoming' else 'active' end
 when p_action='archive' and c.run_status='finalized' and c.result_version>0 then 'archived'
 when p_action='cancel' and c.run_status in ('upcoming','active','paused','in_review') and c.result_version=0 then 'cancelled' end;
 if next_status is null then raise exception using errcode='22023',message='Invalid transition'; end if;
 update competition_v2_private.contests set run_status=next_status where id=p_contest;
 response:=jsonb_build_object('run_status',next_status);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'transition',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
revoke all on function public.contest_v2_participation(uuid,uuid,uuid[],text,text),public.contest_v2_suspend(uuid,uuid,date,text[],boolean,text),public.contest_v2_transition(uuid,uuid,text,text) from public,anon,authenticated;
grant execute on function public.contest_v2_participation(uuid,uuid,uuid[],text,text),public.contest_v2_suspend(uuid,uuid,date,text[],boolean,text),public.contest_v2_transition(uuid,uuid,text,text) to authenticated;


-- Private delta journal candidate; initial sync must still read a permission-scoped snapshot.
-- Only keys and transaction visibility are recorded. No public RPC is provided at this layer.
create table competition_v2_private.change_journal(
 id bigint generated always as identity primary key,
 txid xid8 not null default pg_current_xact_id(),
 change_kind text not null check(change_kind in ('fact','override','suspension','scope_reset')),
 contest_id uuid,
 student_key uuid,
 day date,
 prayer text check(prayer in ('fajr','dhuhr','asr','maghrib','isha')),
 operation text not null check(operation in ('INSERT','UPDATE','DELETE')),
 check((change_kind='scope_reset' and contest_id is not null and student_key is null and day is null and prayer is null)
 or (day is not null and prayer is not null and (
 (change_kind='fact' and contest_id is null and student_key is not null)
 or (change_kind='override' and contest_id is not null and student_key is not null)
 or (change_kind='suspension' and contest_id is not null and student_key is null))))
);
create index on competition_v2_private.change_journal(txid,id);
alter table competition_v2_private.change_journal enable row level security;
revoke all on competition_v2_private.change_journal from public,anon,authenticated;
revoke all on sequence competition_v2_private.change_journal_id_seq from public,anon,authenticated;

create function competition_v2_private.log_prayer_change() returns trigger
language plpgsql set search_path='' as $$
declare k text; before_key jsonb; after_key jsonb;
begin
 k:=case tg_table_name when 'prayer_facts' then 'fact' when 'prayer_overrides' then 'override' when 'suspended_prayers' then 'suspension' end;
 if k is null then raise exception 'Unexpected competition journal source'; end if;
 if tg_op<>'INSERT' then
  before_key:=jsonb_build_array(to_jsonb(old)->>'contest_id',to_jsonb(old)->>'student_key',old.day,old.prayer);
 end if;
 if tg_op<>'DELETE' then
  after_key:=jsonb_build_array(to_jsonb(new)->>'contest_id',to_jsonb(new)->>'student_key',new.day,new.prayer);
 end if;
 if tg_op='UPDATE' and new is not distinct from old then return null; end if;
 if tg_op='DELETE' or (tg_op='UPDATE' and before_key is distinct from after_key) then
  insert into competition_v2_private.change_journal(change_kind,contest_id,student_key,day,prayer,operation)
  values(k,(before_key->>0)::uuid,(before_key->>1)::uuid,(before_key->>2)::date,before_key->>3,'DELETE');
 end if;
 if tg_op<>'DELETE' then
  insert into competition_v2_private.change_journal(change_kind,contest_id,student_key,day,prayer,operation)
  values(k,(after_key->>0)::uuid,(after_key->>1)::uuid,(after_key->>2)::date,after_key->>3,
   case when tg_op='UPDATE' and before_key is distinct from after_key then 'INSERT' else tg_op end);
 end if;
 return null;
end $$;
create trigger competition_v2_fact_journal after insert or update or delete on competition_v2_private.prayer_facts
for each row execute function competition_v2_private.log_prayer_change();
create trigger competition_v2_override_journal after insert or update or delete on competition_v2_private.prayer_overrides
for each row execute function competition_v2_private.log_prayer_change();
create trigger competition_v2_suspension_journal after insert or update or delete on competition_v2_private.suspended_prayers
for each row execute function competition_v2_private.log_prayer_change();

-- A scope change invalidates that contest's cached window, not other product datasets.
-- Current permissions in external tables must still be revalidated by the eventual RPC.
create function competition_v2_private.log_scope_change() returns trigger
language plpgsql set search_path='' as $$
declare old_c uuid; new_c uuid; old_row jsonb; new_row jsonb; id_field text;
begin
 id_field:=case when tg_table_name='contests' then 'id' else 'contest_id' end;
 if tg_op<>'INSERT' then old_row:=to_jsonb(old);old_c:=(old_row->>id_field)::uuid; end if;
 if tg_op<>'DELETE' then new_row:=to_jsonb(new);new_c:=(new_row->>id_field)::uuid; end if;
 if tg_op='UPDATE' then
  if old_row is not distinct from new_row then return null; end if;
  if tg_table_name='contests' and old_c is not distinct from new_c
  and (old_row->'approval_status',old_row->'run_status',old_row->'result_version') is not distinct from
      (new_row->'approval_status',new_row->'run_status',new_row->'result_version') then return null; end if;
 end if;
 if old_c is not null and old_c is distinct from new_c then
  insert into competition_v2_private.change_journal(change_kind,contest_id,operation) values('scope_reset',old_c,'DELETE');
 end if;
 if new_c is not null then
  insert into competition_v2_private.change_journal(change_kind,contest_id,operation) values('scope_reset',new_c,tg_op);
 end if;
 return null;
end $$;
do $$ declare t text; begin
 foreach t in array array['contests','rules','scopes','participants','recorders'] loop
  execute format('create trigger competition_v2_scope_journal after insert or update or delete on competition_v2_private.%I for each row execute function competition_v2_private.log_scope_change()',t);
 end loop;
end $$;

-- XID visibility, not allocation order, determines the next window.
create function competition_v2_private.changes_between(p_old pg_snapshot,p_new pg_snapshot)
returns table(change_kind text,contest_id uuid,student_key uuid,day date,prayer text,operation text)
language sql stable set search_path='' as $$
 select j.change_kind,j.contest_id,j.student_key,j.day,j.prayer,j.operation
 from competition_v2_private.change_journal j
 where j.txid>=pg_snapshot_xmin(p_old) and j.txid<pg_snapshot_xmax(p_new)
 and not pg_visible_in_snapshot(j.txid,p_old) and pg_visible_in_snapshot(j.txid,p_new)
 order by j.id
$$;
revoke all on function competition_v2_private.log_prayer_change(),competition_v2_private.log_scope_change(),
competition_v2_private.changes_between(pg_snapshot,pg_snapshot) from public,anon,authenticated;


-- Fixture-only cursor key, isolated from the existing recitation sync protocol.
-- Staff-only rc_internal.mobile_seal is not usable for guardian competition cursors.
create schema if not exists extensions;
create extension if not exists pgcrypto with schema extensions;
create table competition_v2_private.delta_config(singleton boolean primary key check(singleton),secret text not null);
insert into competition_v2_private.delta_config values(true,encode(extensions.gen_random_bytes(32),'hex'));
alter table competition_v2_private.delta_config enable row level security;
revoke all on competition_v2_private.delta_config from public,anon,authenticated;

create function competition_v2_private.delta_seal(p_state jsonb) returns text
language plpgsql stable set search_path='' as $$
declare k text; token text;
begin
 if p_state->>'owner' is distinct from auth.uid()::text or octet_length(p_state::text)>2700 then return null; end if;
 select secret into strict k from competition_v2_private.delta_config where singleton;
 token:=replace(encode(extensions.pgp_sym_encrypt(p_state::text,k,'cipher-algo=aes256,compress-algo=0'),'base64'),E'\n','');
 if length(token)>4096 then return null; end if;
 return token;
end $$;
create function competition_v2_private.delta_open(p_token text) returns jsonb
language plpgsql stable set search_path='' as $$
declare k text; state jsonb;
begin
 if p_token is null or length(p_token)>4096 then return null; end if;
 select secret into strict k from competition_v2_private.delta_config where singleton;
 begin
  state:=extensions.pgp_sym_decrypt(decode(p_token,'base64'),k)::jsonb;
 exception when others then return null;
 end;
 if state->>'owner' is distinct from auth.uid()::text or state->>'protocol' is distinct from 'contest_daily_1' then return null; end if;
 return state;
end $$;
revoke all on function competition_v2_private.delta_seal(jsonb),competition_v2_private.delta_open(text) from public,anon,authenticated;

-- Bounded per-contest, per-day projection. A visibility change resets only this dataset.
-- This implementation is not a production migration: retention/EXPLAIN and client transaction gates remain.
create function public.contest_v2_delta(p_contest uuid,p_day date,p_cursor text default null,p_limit integer default 100)
returns jsonb language plpgsql stable security definer set search_path='' as $$
declare
 role_name text:=competition_v2_private.actor_role();
 visible_ids uuid[]; scope_hash text; total int; issued bigint;
 current_snap pg_snapshot:=pg_current_snapshot(); target_snap pg_snapshot; old_snap pg_snapshot;
 state jsonb; phase text; last_id uuid; ids uuid[]; page_ids uuid[];
 more boolean; rows_json jsonb; token text;
 fallback constant jsonb:='{"fallback_required":true,"purge_cached":true}'::jsonb;
begin
 if p_limit is null or p_limit not between 1 and 200 or p_contest is null or p_day is null then
  raise exception using errcode='22023',message='Invalid competition delta request'; end if;
 if role_name is null or role_name='donor' or not coalesce((select enabled from competition_v2_private.config where singleton),false)
 or length(current_snap::text)>850 then return fallback; end if;
 issued:=extract(epoch from now())::bigint;
 -- Only access keys/masks, not the fact/override payloads, enter the scope fingerprint.
 select coalesce(array_agg(v.student_key order by v.student_key),'{}'::uuid[]),
 encode(extensions.digest(role_name||':'||coalesce(string_agg(v.student_key::text||':'||v.mask,';' order by v.student_key),''),'sha256'),'hex')
 into visible_ids,scope_hash
 from (select a.student_key,string_agg(a.prayer||':'||a.staff::text||':'||a.can_override::text,',' order by a.ord) mask
 from competition_v2_private.daily_access(p_contest,p_day,null) a group by a.student_key) v;
 total:=cardinality(visible_ids);
 if total>10000 then return fallback; end if;
 target_snap:=current_snap;
 if p_cursor is null then
  phase:='snapshot';
 else
  state:=competition_v2_private.delta_open(p_cursor);
  if state is null or state->>'contest' is distinct from p_contest::text or state->>'day' is distinct from p_day::text
   or state->>'scope' is distinct from scope_hash or (state->>'count')::int is distinct from total
   or not(state ? 'issued') or (state->>'issued')::bigint<issued-2592000 then return fallback; end if;
  phase:=state->>'phase';
  if phase='ready' then
   old_snap:=(state->>'snapshot')::pg_snapshot;
   phase:='delta';
  elsif phase in ('snapshot','delta') then
   target_snap:=(state->>'snapshot')::pg_snapshot;
   last_id:=(state->>'last')::uuid;
   if target_snap is null or last_id is null then return fallback; end if;
   if phase='delta' then old_snap:=(state->>'old_snapshot')::pg_snapshot; end if;
   -- Across HTTP requests the old MVCC snapshot cannot be reopened. Reject a
   -- partially read window if its authorized projection changed since page 1.
   if exists(select 1 from competition_v2_private.change_journal j
    where j.txid>=pg_snapshot_xmin(target_snap) and j.txid<pg_snapshot_xmax(current_snap)
    and not pg_visible_in_snapshot(j.txid,target_snap) and pg_visible_in_snapshot(j.txid,current_snap)
    and ((j.change_kind='scope_reset' and j.contest_id=p_contest)
     or (j.day=p_day and ((j.change_kind='suspension' and j.contest_id=p_contest)
      or (j.student_key=any(visible_ids) and (j.change_kind='fact' or (j.change_kind='override' and j.contest_id=p_contest)))))))
   then return fallback; end if;
  else return fallback;
  end if;
 end if;
 if phase='delta' then
  if old_snap is null or length(old_snap::text)>850 or length(target_snap::text)>850 then return fallback; end if;
  -- Scope-level and whole-prayer changes require a scoped snapshot; ordinary
  -- fact edits/deletions and private overrides send only affected students.
  if exists(select 1 from competition_v2_private.change_journal j
   where j.txid>=pg_snapshot_xmin(old_snap) and j.txid<pg_snapshot_xmax(target_snap)
   and not pg_visible_in_snapshot(j.txid,old_snap) and pg_visible_in_snapshot(j.txid,target_snap)
   and j.contest_id=p_contest and (j.change_kind='scope_reset' or (j.change_kind='suspension' and j.day=p_day)))
  then return fallback; end if;
  select coalesce(array_agg(q.student_key order by q.student_key),'{}'::uuid[]) into ids
  from (select distinct j.student_key from competition_v2_private.change_journal j
   where j.txid>=pg_snapshot_xmin(old_snap) and j.txid<pg_snapshot_xmax(target_snap)
   and not pg_visible_in_snapshot(j.txid,old_snap) and pg_visible_in_snapshot(j.txid,target_snap)
   and j.day=p_day and j.student_key=any(visible_ids)
   and (j.change_kind='fact' or (j.change_kind='override' and j.contest_id=p_contest))
   and (last_id is null or j.student_key>last_id)
   order by j.student_key limit p_limit+1) q;
 else
  select coalesce(array_agg(q.student_key order by q.student_key),'{}'::uuid[]) into ids
  from (select v as student_key from unnest(visible_ids) v
   where last_id is null or v>last_id order by v limit p_limit+1) q;
 end if;
 more:=cardinality(ids)>p_limit;
 page_ids:=ids[1:p_limit];
 select coalesce(jsonb_agg(jsonb_build_object('id',q.student_key,'version',md5(q.payload::text),'row',q.payload) order by q.student_key),'[]'::jsonb)
 into rows_json
 from (select p.student_key,jsonb_build_object('id',p.student_key,'student_id',p.student_key,'rows',jsonb_agg(p.row_data order by p.ord)) payload
 from competition_v2_private.daily_projection(p_contest,p_day,page_ids) p group by p.student_key) q;
 if jsonb_array_length(rows_json)<>cardinality(page_ids) then return fallback; end if;
 token:=competition_v2_private.delta_seal(jsonb_build_object('protocol','contest_daily_1','owner',auth.uid(),'contest',p_contest,'day',p_day,
 'scope',scope_hash,'count',total,'issued',issued,'phase',case when more then phase else 'ready' end,
 'snapshot',target_snap::text,'old_snapshot',case when more and phase='delta' then old_snap::text else null end,
 'last',case when more then page_ids[cardinality(page_ids)] else null end));
 if token is null then return fallback; end if;
 return jsonb_build_object('fallback_required',false,'snapshot',phase='snapshot','cursor',token,'has_more',more,
 'count',case when more then null else total end,'upserts',rows_json,'deletes','[]'::jsonb);
end $$;
revoke all on function public.contest_v2_delta(uuid,date,text,integer) from public,anon,authenticated;
grant execute on function public.contest_v2_delta(uuid,date,text,integer) to authenticated;


-- Creation picker: whole expanded scope must be authorized; donors receive counts only.
create function public.contest_v2_setup(p_scope_kind text default null,p_scope_ids uuid[] default null) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare actor text:=competition_v2_private.actor_role(); allowed uuid[]; selected uuid[]; hs jsonb; cs jsonb; ass jsonb; students jsonb:='[]'; n int:=0;
begin
 if actor is null or actor not in ('admin','teacher','supervisor','donor') or not (select enabled from competition_v2_private.config where singleton) then
 return jsonb_build_object('halaqas','[]'::jsonb,'centers','[]'::jsonb,'associations','[]'::jsonb,'students','[]'::jsonb,'participant_count',0,'can_create',false); end if;
 select coalesce(array_agg(h),'{}') into allowed from competition_v2_private.live_halaqas() h where competition_v2_private.scope_allowed(h);
 select coalesce(jsonb_agg(jsonb_build_object('id',h.id,'name',h.name) order by h.name,h.id),'[]') into hs from public.halaqas h where h.id=any(allowed);
 select coalesce(jsonb_agg(jsonb_build_object('id',c.id,'name',c.name) order by c.name,c.id),'[]') into cs from public.centers c
 where exists(select 1 from public.halaqas h where h.center_id=c.id and h.id=any(allowed)) and not exists(
 select 1 from public.halaqas h where h.center_id=c.id and h.id in (select competition_v2_private.live_halaqas()) and not(h.id=any(allowed)));
 select coalesce(jsonb_agg(jsonb_build_object('id',a.id,'name',a.name) order by a.name,a.id),'[]') into ass from public.associations a
 where exists(select 1 from public.halaqas h where h.association_id=a.id and h.id=any(allowed)) and not exists(
 select 1 from public.halaqas h where h.association_id=a.id and h.id in (select competition_v2_private.live_halaqas()) and not(h.id=any(allowed)));
 if p_scope_kind is not null or p_scope_ids is not null then
  if p_scope_kind is null or p_scope_kind not in ('halaqa','multiple_halaqas','center','association') or coalesce(cardinality(p_scope_ids),0) not between 1 and 500
  or array_position(p_scope_ids,null) is not null or (select count(distinct x) from unnest(p_scope_ids) x)<>cardinality(p_scope_ids)
  or (p_scope_kind<>'multiple_halaqas' and cardinality(p_scope_ids)<>1) then raise exception using errcode='22023',message='Invalid picker scope'; end if;
  select array_agg(h.id) into selected from public.halaqas h where h.id in (select competition_v2_private.live_halaqas())
    and case p_scope_kind when 'center' then h.center_id=any(p_scope_ids) when 'association' then h.association_id=any(p_scope_ids) else h.id=any(p_scope_ids) end;
  if selected is null or not(selected<@allowed) or (p_scope_kind in ('halaqa','multiple_halaqas') and cardinality(selected)<>cardinality(p_scope_ids)) then raise exception using errcode='42501',message='Picker scope denied'; end if;
  select count(*) into n from competition_v2_private.eligible_students(selected);
  if n>10000 then raise exception using errcode='22023',message='Participant limit exceeded'; end if;
  if actor<>'donor' then
    select coalesce(jsonb_agg(jsonb_build_object('id',s.id,'name',s.full_name) order by s.full_name,s.id),'[]') into students from public.students s where s.id in (select competition_v2_private.eligible_students(selected));
  end if;
 end if;
 return jsonb_build_object('halaqas',hs,'centers',cs,'associations',ass,'students',students,'participant_count',n,'can_create',true,'all_only',actor='donor');
end $$;

create function public.contest_v2_corrections(p_contest uuid,p_after uuid default null,p_limit int default 100) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; d date; rows jsonb; next_key uuid;
begin
 if p_limit is null or p_limit not between 1 and 200 then raise exception using errcode='22023',message='Invalid page size'; end if;
 select * into c from competition_v2_private.contests where id=p_contest;
 if not found or c.run_status not in ('active','paused','in_review') then return jsonb_build_object('rows','[]'::jsonb,'next_after',null); end if;
 select (now() at time zone timezone)::date into d from competition_v2_private.rules where contest_id=p_contest and version=1;
 with visible as (
  select q.id,p.name_snapshot,q.student_key,q.day,q.prayer,q.kind,q.proposed_status,q.mosque,q.reason,q.observed_revision,
   competition_v2_private.current_revision(q.contest_id,q.student_key,q.day,q.prayer,q.kind) as current_revision,
   (c.run_status='active' or (c.run_status='in_review' and competition_v2_private.owner())) as can_decide
  from competition_v2_private.corrections q join competition_v2_private.participants p using(contest_id,student_key)
  where q.contest_id=p_contest and q.state='pending' and (p_after is null or q.id>p_after)
   and competition_v2_private.can_record(q.contest_id,q.student_key,q.day,q.prayer,d,true)
  order by q.id limit p_limit+1
 ), page as (select * from visible order by id limit p_limit)
 select coalesce(jsonb_agg(to_jsonb(page) order by id),'[]'),case when (select count(*) from visible)>p_limit then (select id from page order by id desc limit 1) end
 into rows,next_key from page;
 return jsonb_build_object('rows',rows,'next_after',next_key);
end $$;
revoke all on function public.contest_v2_setup(text,uuid[]),public.contest_v2_corrections(uuid,uuid,int) from public,anon,authenticated;
grant execute on function public.contest_v2_setup(text,uuid[]),public.contest_v2_corrections(uuid,uuid,int) to authenticated;


create function public.contest_v2_manage(p_contest uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; ids uuid[]; available jsonb; participants jsonb; scopes jsonb; recorders jsonb; staff jsonb;
begin
 if not competition_v2_private.owner() or not(select enabled from competition_v2_private.config where singleton) then return jsonb_build_object('available',false); end if;
 select * into c from competition_v2_private.contests where id=p_contest;
 if not found then return jsonb_build_object('available',false); end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 select coalesce(array_agg(s.halaqa_id) filter(where s.halaqa_id in(select competition_v2_private.live_halaqas())),'{}'),
  coalesce(jsonb_agg(jsonb_build_object('id',s.halaqa_id,'name',s.name_snapshot) order by s.name_snapshot),'[]')
 into ids,scopes from competition_v2_private.scopes s where s.contest_id=p_contest;
 select coalesce(jsonb_agg(jsonb_build_object('id',p.student_key,'name',p.name_snapshot,'joined_on',p.joined_on,'left_on',p.left_on,'live',p.student_id is not null) order by p.name_snapshot,p.student_key),'[]')
 into participants from competition_v2_private.participants p where p.contest_id=p_contest;
 select coalesce(jsonb_agg(jsonb_build_object('id',s.id,'name',s.full_name) order by s.full_name,s.id),'[]') into available
 from public.students s where s.id in(select competition_v2_private.eligible_students(ids))
 and not exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=s.id);
 select coalesce(jsonb_agg(jsonb_build_object('actor_id',a.actor_key,'name',coalesce(p.full_name,'حساب محذوف'),'halaqa_id',a.halaqa_key,'prayers',a.prayers,'from',a.valid_from,'until',a.valid_until,'active',a.active) order by p.full_name,a.actor_key,a.halaqa_key),'[]')
 into recorders from competition_v2_private.recorders a left join public.profiles p on p.id=a.actor_id where a.contest_id=p_contest;
 select coalesce(jsonb_agg(jsonb_build_object('id',p.id,'name',p.full_name) order by p.full_name,p.id),'[]') into staff
 from public.profiles p where p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('teacher','supervisor','admin');
 return jsonb_build_object('available',true,'scopes',scopes,'participants',participants,'eligible',available,'recorders',recorders,'staff',staff,
  'starts_on',r.starts_on,'ends_on',r.ends_on,'prayers',r.prayers,'late_join_until',r.late_join_until,'run_status',c.run_status,'server_day',(now() at time zone r.timezone)::date);
end $$;

-- A requester may resolve their own durable receipt without redisclosing student data.
create function public.contest_v2_correction_receipts(p_ids uuid[]) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if coalesce(cardinality(p_ids),0) not between 1 and 100 then raise exception using errcode='22023',message='Invalid receipt page size'; end if;
 if competition_v2_private.actor_role() is null or not(select enabled from competition_v2_private.config where singleton) then return '[]'::jsonb; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('id',q.id,'state',q.state) order by q.id)
 from competition_v2_private.corrections q where q.id=any(p_ids) and q.requester_key=auth.uid()),'[]'::jsonb);
end $$;
revoke all on function public.contest_v2_manage(uuid),public.contest_v2_correction_receipts(uuid[]) from public,anon,authenticated;
grant execute on function public.contest_v2_manage(uuid),public.contest_v2_correction_receipts(uuid[]) to authenticated;


-- RC24 is still the only certificate engine. This link binds an official document to a frozen result.
create table competition_v2_private.certificate_links(
 contest_id uuid not null, result_version int not null, student_key uuid not null,
 kind text not null check(kind in ('rank','achievement')), certificate_id uuid not null unique references public.certificates(id) deferrable initially deferred,
 halaqa_key uuid not null,
 foreign key(contest_id,student_key,halaqa_key) references competition_v2_private.participant_scope_snapshots(contest_id,student_key,halaqa_key),
 primary key(contest_id,result_version,student_key,kind),
 foreign key(contest_id,result_version,student_key) references competition_v2_private.results(contest_id,version,student_key)
);
alter table competition_v2_private.certificate_links enable row level security;
revoke all on competition_v2_private.certificate_links from public,anon,authenticated;


-- Candidate for the existing RC12.1 guard's additional narrow award exception.
-- The real production guard is NOT replaced by this fixture.
create function competition_v2_private.certificate_scope_authorized(p_id uuid,p_student uuid,p_halaqa uuid,p_type text,p_series text) returns boolean
language sql stable set search_path='' as $$
 select p_type='achievement' and exists(
 select 1 from competition_v2_private.certificate_links l
 join competition_v2_private.results z on z.contest_id=l.contest_id and z.version=l.result_version and z.student_key=l.student_key
 join competition_v2_private.participants p on p.contest_id=l.contest_id and p.student_key=l.student_key
 join competition_v2_private.scopes s on s.contest_id=l.contest_id and s.halaqa_key=l.halaqa_key
 join competition_v2_private.rules r on r.contest_id=l.contest_id and r.version=1
 where l.certificate_id=p_id and p.student_id=p_student and s.halaqa_id=p_halaqa
 and ((l.kind='rank' and p_series='rank' and z.winner) or (l.kind='achievement' and p_series='general' and r.achievement_certificates and z.eligible and z.points>0)))
$$;
create or replace function public.fixture_certificate_scope() returns trigger language plpgsql set search_path='' as $$
begin
 if not exists(select 1 from public.students s where s.id=new.student_id and s.halaqa_id=new.halaqa_id)
 and not coalesce(competition_v2_private.certificate_scope_authorized(new.id,new.student_id,new.halaqa_id,new.certificate_type,new.series_key),false) then
 raise exception 'Certificate scope mismatch' using errcode='23514'; end if;
 return new;
end $$;
revoke all on function competition_v2_private.certificate_scope_authorized(uuid,uuid,uuid,text,text) from public,anon,authenticated;

create function competition_v2_private.certificate_payload(p_id uuid) returns jsonb
language sql stable set search_path='' as $$
 select jsonb_build_object('available',true,'record',to_jsonb(c),'revision',to_jsonb(r))
 from public.certificates c join public.certificate_revisions r on r.id=c.current_revision_id and r.certificate_id=c.id
 where c.id=p_id and c.status='issued'
$$;

create function public.contest_v2_issue_certificate(p_contest uuid,p_student uuid,p_version int,p_kind text default 'rank') returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; res competition_v2_private.results%rowtype; p competition_v2_private.participants%rowtype;
 cid uuid; h_id uuid; h_name text; center_name text; cert_title text; series text; details text; snap jsonb; issue_day date;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not(select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Certificate issuance denied'; end if;
 if p_kind is null or p_kind not in ('rank','achievement') then raise exception using errcode='22023',message='Invalid certificate kind'; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.run_status not in ('finalized','archived') or p_version is distinct from c.result_version or p_version<=0 then raise exception using errcode='22023',message='Latest published result required'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 select * into res from competition_v2_private.results where contest_id=p_contest and version=p_version and student_key=p_student;
 if not found or (p_kind='rank' and not res.winner) or (p_kind='achievement' and not(r.achievement_certificates and res.eligible and res.points>0)) then raise exception using errcode='42501',message='Student does not qualify for this certificate'; end if;
 select certificate_id into cid from competition_v2_private.certificate_links where contest_id=p_contest and result_version=p_version and student_key=p_student and kind=p_kind;
 if cid is not null then
  snap:=competition_v2_private.certificate_payload(cid);
  if snap is null then raise exception using errcode='55000',message='Existing certificate requires archive review'; end if;
  return snap;
 end if;
 select * into strict p from competition_v2_private.participants where contest_id=p_contest and student_key=p_student;
 -- Keep the original approved/enrolled circle, even when the student's current primary circle changes.
 select sc.halaqa_id,ps.halaqa_name,ps.center_name into h_id,h_name,center_name
 from competition_v2_private.participant_scope_snapshots ps
 join competition_v2_private.scopes sc using(contest_id,halaqa_key)
 join public.students st on st.id=p.student_id
 where ps.contest_id=p_contest and ps.student_key=p_student and sc.halaqa_id is not null
 order by ps.primary_at_join desc,ps.halaqa_key limit 1;
 if not found then raise exception using errcode='55000',message='Historical student or circle was deleted; certificate archive review required'; end if;
 issue_day:=(now() at time zone r.timezone)::date;
 cert_title:=case when p_kind='rank' then 'شهادة تميز في مسابقة' else 'شهادة إنجاز في مسابقة' end;
 series:=case when p_kind='rank' then 'rank' else 'general' end;
 details:=c.name||' — '||r.starts_on||' إلى '||r.ends_on||' — '||res.points||' من '||res.counted
  ||case when p_kind='rank' then ' — المركز '||res.rank else '' end;
 snap:=jsonb_build_object('schema','halaqati_certificate_render_v2','student_id',p.student_id,'student_name',res.name_snapshot,
  'center_name',center_name,'halaqa_name',h_name,'certificate_type','achievement','series_key',series,'title',cert_title,
  'intro','تتشرف إدارة حلقاتي بمنح هذه الشهادة للطالب','achievement',details,'dua','بارك الله في علمه وعمله.',
  'issue_date',issue_day,'official_number','','teacher_name','','supervisor_name','','style','{}'::jsonb,
  'asset_refs',jsonb_build_object('policy','local_only'),'renderer_version','rc24',
  'source',jsonb_build_object('contest_id',p_contest,'result_version',p_version,'kind',p_kind,'halaqa_key',h_id,'starts_on',r.starts_on,'ends_on',r.ends_on,'points',res.points,'counted',res.counted,'rank',case when p_kind='rank' then res.rank end));
 cid:=gen_random_uuid();
 insert into competition_v2_private.certificate_links(contest_id,result_version,student_key,kind,certificate_id,halaqa_key)
 values(p_contest,p_version,p_student,p_kind,cid,h_id);
 insert into public.certificates(id,student_id,halaqa_id,certificate_type,title,issue_date,status,series_key,snapshot,created_by)
 values(cid,p.student_id,h_id,'achievement',cert_title,issue_day,'draft',series,'{}',auth.uid());
 perform public.rc24_issue_certificate(cid,series,issue_day,snap);
 snap:=competition_v2_private.certificate_payload(cid);
 if snap is null then raise exception using errcode='55000',message='RC24 did not issue a certificate'; end if;
 return snap;
end $$;

create function public.contest_v2_certificate(p_contest uuid,p_student uuid,p_kind text default 'rank') returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; p competition_v2_private.participants%rowtype; role_name text:=competition_v2_private.actor_role(); cid uuid;
begin
 if role_name is null or role_name='donor' or not(select enabled from competition_v2_private.config where singleton) then return '{"available":false}'; end if;
 select * into c from competition_v2_private.contests where id=p_contest and result_version>0 and run_status in ('finalized','archived');
 if not found then return '{"available":false}'; end if;
 select * into p from competition_v2_private.participants where contest_id=p_contest and student_key=p_student;
 if not found or not(
  competition_v2_private.owner()
  or (role_name in ('admin','teacher','supervisor') and p.student_id is not null and exists(select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and competition_v2_private.scope_allowed(s.halaqa_id) and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
  or (role_name in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid()))))
 ) then return '{"available":false}'; end if;
 -- A rank document reveals rank even if the list hides it.
 if p_kind='rank' and role_name in ('guardian','student') and not exists(select 1 from competition_v2_private.rules r where r.contest_id=p_contest and r.version=1 and r.show_rank_to_guardian) then return '{"available":false,"reason":"rank_hidden"}'; end if;
 select certificate_id into cid from competition_v2_private.certificate_links where contest_id=p_contest and result_version=c.result_version and student_key=p_student and kind=p_kind;
 return coalesce(competition_v2_private.certificate_payload(cid),'{"available":false}'::jsonb);
end $$;

-- Only generic event notices; no names, prayer facts, scores or rank on a lock screen.
create function competition_v2_private.publish_notice(p_contest uuid,p_event text,p_key text) returns int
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
 )
 insert into public.notifications(recipient_id,sender_id,kind,title,body,source_key,deep_link,data)
 select p.id,null,'system','تحديث في المسابقات',
 case p_event when 'request' then 'يوجد طلب مسابقة بانتظار الاعتماد.' when 'approved' then 'تم اعتماد مسابقة. افتح التطبيق للاطلاع.'
 when 'results' then 'تتوفر نتائج معتمدة. افتح التطبيق للاطلاع.' else 'يتوفر ملخص للمسابقة. افتح التطبيق للاطلاع.' end,
 'contest_v2:'||p_contest||':'||p_event||':'||p_key,'contest:'||p_contest,jsonb_build_object('contest_id',p_contest,'event',p_event)
 from recipients u join public.profiles p on p.id=u.uid where p.active and not p.frozen and p.approval_status='approved'
 on conflict(recipient_id,source_key) do nothing;
 get diagnostics n=row_count;
 return n;
end $$;

create function competition_v2_private.contest_notice_trigger() returns trigger
language plpgsql set search_path='' as $$
begin
 if tg_op='INSERT' then perform competition_v2_private.publish_notice(new.id,'request','1');
 else
  if old.approval_status is distinct from new.approval_status and new.approval_status='approved' then perform competition_v2_private.publish_notice(new.id,'approved','1'); end if;
  if new.result_version>old.result_version and new.run_status='finalized' then perform competition_v2_private.publish_notice(new.id,'results',new.result_version::text); end if;
 end if;
 return new;
end $$;
create trigger contest_v2_notice after insert or update of approval_status,result_version on competition_v2_private.contests for each row execute function competition_v2_private.contest_notice_trigger();
revoke all on all functions in schema competition_v2_private from public,anon,authenticated;
revoke all on function public.contest_v2_issue_certificate(uuid,uuid,int,text),public.contest_v2_certificate(uuid,uuid,text) from public,anon,authenticated;
grant execute on function public.contest_v2_issue_certificate(uuid,uuid,int,text),public.contest_v2_certificate(uuid,uuid,text) to authenticated;


-- Internal scheduling candidate. Uses the contest timezone; no client execution or cron installation.
create function competition_v2_private.due_reminder_recipients(p_now timestamptz)
returns table(contest_id uuid,day date,recipient_id uuid)
language sql stable set search_path='' as $$
 with due as (
 select c.id,(p_now at time zone r.timezone)::date d,r.prayers from competition_v2_private.contests c
 join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
 where (select enabled from competition_v2_private.config where singleton) and c.approval_status='approved'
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
 where p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('admin','teacher','supervisor')
$$;

create function competition_v2_private.refresh_notices(p_now timestamptz default now()) returns jsonb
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
 from expected e on conflict(recipient_id,source_key) do nothing returning id
 )
 select (select count(*) from added),(select count(*) from removed) into inserted,cancelled;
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
revoke all on function competition_v2_private.due_reminder_recipients(timestamptz),competition_v2_private.refresh_notices(timestamptz) from public,anon,authenticated;


-- Live leaderboard is explicitly provisional. Staff rank is scoped, family sees only its own rows.
create function public.contest_v2_overview(p_contest uuid,p_offset int default 0,p_limit int default 100) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype;
 actor text:=competition_v2_private.actor_role(); is_owner boolean:=competition_v2_private.owner();
 through_day date; response jsonb; donor_count int;
begin
 if p_offset is null or p_offset not between 0 and 10000 or p_limit is null or p_limit not between 1 and 200 then raise exception using errcode='22023',message='Invalid overview page'; end if;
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
  select p.student_key,p.name_snapshot
  from competition_v2_private.participants p where p.contest_id=p_contest and (
   is_owner
   or (actor in ('admin','teacher','supervisor') and p.student_id is not null and exists(
    select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and competition_v2_private.scope_allowed(s.halaqa_id)
      and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
   or (actor in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and
    (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid())))))
 ), ranking_members as materialized (
  select p.student_key from competition_v2_private.participants p where p.contest_id=p_contest and
   (p.student_key in(select v.student_key from visible v) or (actor in ('guardian','student') and r.show_rank_to_guardian and exists(select 1 from visible)))
 ), source_rows as materialized (
  select q.student_key,q.day,q.status from competition_v2_private.opportunities(p_contest) q
  join ranking_members m using(student_key) where q.day<=through_day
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
  select * from own_rows order by rank nulls last,points desc,name_snapshot,student_key offset p_offset limit p_limit
 )
 select jsonb_build_object('available',exists(select 1 from visible),'mode','live','through',through_day,
 'scope',case when is_owner then 'contest' when actor in ('guardian','student') then 'family' else 'visible' end,
 'participant_count',(select count(*) from own_rows),'next_offset',case when (select count(*) from own_rows)>p_offset+p_limit then p_offset+p_limit end,'offset',p_offset,'points',(select coalesce(sum(points),0) from own_rows),
 'counted',(select coalesce(sum(counted),0) from own_rows),'unrecorded',(select coalesce(sum(unrecorded),0) from own_rows),
 'recorded',(select coalesce(sum(recorded),0) from own_rows),'enrolled',(select coalesce(sum(enrolled),0) from own_rows),
 'rows',coalesce((select jsonb_agg(case when actor in ('guardian','student') and not r.show_rank_to_guardian
    then to_jsonb(page)-'rank' else to_jsonb(page) end order by rank nulls last,points desc,name_snapshot,student_key) from page),'[]'::jsonb))
 into response;
 return response;
end $$;
revoke all on function public.contest_v2_overview(uuid,int,int) from public,anon,authenticated;
grant execute on function public.contest_v2_overview(uuid,int,int) to authenticated;


-- A committed creation and a user-requested abandonment are mutually exclusive receipts.
create function public.contest_v2_abandon_create(p_op uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare old competition_v2_private.receipts%rowtype; result jsonb;
begin
 perform pg_advisory_xact_lock(29139,100);
 if competition_v2_private.actor_role() not in ('admin','teacher','supervisor','donor') or competition_v2_private.actor_role() is null
 or not coalesce((select enabled from competition_v2_private.config where singleton),false) then raise exception using errcode='42501',message='Create cancellation denied'; end if;
 if p_op is null then raise exception using errcode='22023',message='Operation required'; end if;
 select * into old from competition_v2_private.receipts where actor_key=auth.uid() and op_id=p_op;
 if found then
  if old.payload->>'action'='create' then return jsonb_build_object('status','submitted','id',old.response->>'id'); end if;
  if old.payload->>'action'='abandoned_create' then return old.response; end if;
  raise exception using errcode='22023',message='Operation has a different purpose';
 end if;
 result:='{"status":"abandoned"}'::jsonb;
 insert into competition_v2_private.receipts values(auth.uid(),p_op,'{"action":"abandoned_create"}'::jsonb,result);
 return result;
end $$;

-- Rejected requests stay immutable; copy the author's editable inputs into a new local draft.
create function public.contest_v2_rejected_draft(p_contest uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; req jsonb; sids uuid[]; picker jsonb; allowed_ids uuid[]; chosen jsonb; k text;
begin
 if competition_v2_private.actor_role() is null or not coalesce((select enabled from competition_v2_private.config where singleton),false) then return '{"available":false}'; end if;
 select * into c from competition_v2_private.contests where id=p_contest and creator_id=auth.uid() and approval_status='rejected';
 if not found then return '{"available":false}'; end if;
 select payload into req from competition_v2_private.receipts where actor_key=auth.uid() and payload->>'action'='create' and response->>'id'=p_contest::text;
 if not found then return '{"available":false}'; end if;
 k:=req->>'scope_kind'; sids:=array(select jsonb_array_elements_text(req->'scope_ids')::uuid);
 begin
  picker:=public.contest_v2_setup(k,sids);
  if not coalesce((picker->>'can_create')::boolean,false) then raise exception using errcode='42501',message='Scope unavailable'; end if;
  if jsonb_typeof(req->'student_ids')='array' and not coalesce((picker->>'all_only')::boolean,false) then
   allowed_ids:=array(select (x->>'id')::uuid from jsonb_array_elements(picker->'students') x);
   select coalesce(jsonb_agg(x),'[]') into chosen from jsonb_array_elements(req->'student_ids') x where (x#>>'{}')::uuid=any(allowed_ids);
  elsif jsonb_typeof(req->'student_ids')='array' then chosen:='[]';
  else chosen:='null'; end if;
 exception when insufficient_privilege or invalid_parameter_value then
  sids:='{}'; chosen:='[]';
 end;
 return jsonb_build_object('available',true,'reason',c.reject_reason,'draft',jsonb_build_object('p_meta',req->'meta','p_scope_kind',k,
   'p_scope_ids',to_jsonb(sids),'p_student_ids',chosen,'p_rules',req->'rules'));
end $$;
revoke all on function public.contest_v2_abandon_create(uuid),public.contest_v2_rejected_draft(uuid) from public,anon,authenticated;
grant execute on function public.contest_v2_abandon_create(uuid),public.contest_v2_rejected_draft(uuid) to authenticated;
