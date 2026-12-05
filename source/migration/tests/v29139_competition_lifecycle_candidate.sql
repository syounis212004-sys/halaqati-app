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
