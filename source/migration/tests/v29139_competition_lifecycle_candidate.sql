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
