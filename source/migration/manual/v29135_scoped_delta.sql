-- Halaqati 2.91.35 / Android protocol 2. Candidate; run disposable tests before production.
-- Atomic, additive migration. Existing RPCs and business rows are retained.
-- Head fingerprints scan the compact log, not domain rows. They are conservative across scopes.
-- Recitation inserts/ordinary edits are true delta; deletes, visibility dependencies and top-N windows reconcile.
begin;
set local lock_timeout = '5s';
set local statement_timeout = '120s';

-- Android local-first candidate. Apply only after the role and runtime fixtures pass.
-- A visible-set manifest is deliberately used instead of exposing private change-log IDs.
-- It checks current RLS on every call, including permission loss, edits, and deletion.
-- The server hashes visible projected rows; this reduces transfer, not necessarily server CPU.
create or replace function public.rc_mobile_delta_v1(
 p_dataset text, p_known jsonb default '{}'::jsonb, p_from date default null, p_to date default null
) returns jsonb language plpgsql stable security invoker set search_path='' as $fn$
declare projection text; response jsonb; ceiling int;
begin
 if auth.uid() is null or public.rc_change_head()<0 then
  raise exception 'sync authorization required' using errcode='42501';
 end if;
 if p_known is null or jsonb_typeof(p_known)<>'object' or octet_length(p_known::text)>8000000 then
  raise exception 'invalid sync manifest' using errcode='22023';
 end if;
 case p_dataset
 when 'students' then
  ceiling:=20000;
  projection:='select id,full_name,user_id,halaqa_id,primary_teacher_id,date_of_birth,phone,guardian_phone,enrollment_date,status,notes,target_pages_weekly,target_review_pages_weekly,created_at,updated_at,guardian_email,gender,national_id,program_name,school_grade,address,category_id,track_code,withdrawn_at,withdrawn_by,donor_contact_allowed,association_id from public.students order by full_name,id limit 20001';
 when 'halaqas_summary' then
  ceiling:=200;
  projection:='select id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on from public.halaqas order by name,id limit 200';
 when 'categories_summary' then
  ceiling:=500;
  projection:='select id,halaqa_id,name,active from public.student_categories order by name,id limit 500';
 when 'memberships' then
  ceiling:=2000;
  projection:='select * from public.student_halaqa_memberships order by created_at,id limit 2000';
 when 'sessions' then
  ceiling:=300;
  projection:='select * from public.sessions where status<>''cancelled'' order by session_date desc,id limit 300';
 when 'plans' then
  ceiling:=50000;
  projection:='select * from public.smart_plans order by updated_at desc,id limit 50001';
 when 'phases' then
  ceiling:=50000;
  projection:='select * from public.smart_plan_phases order by plan_id,phase_order,id limit 50001';
 when 'states' then
  ceiling:=5000;
  projection:='select * from public.smart_plan_phase_states order by updated_at desc,id limit 5001';
 when 'events' then
  ceiling:=60000;
  projection:='select id,client_event_id,plan_id,phase_id,student_id,event_type,payload,event_date,created_at from public.smart_plan_events order by created_at desc,id limit 60001';
 when 'plan_recitations' then
  ceiling:=60000;
  if p_from is null or p_to is null or p_from>p_to then raise exception 'invalid evidence range' using errcode='22023'; end if;
  projection:='select r.id,r.session_id,r.student_id,r.phase_id,r.plan_id,r.activity_type,r.input_method,r.start_surah,r.start_ayah,r.end_surah,r.end_ayah,r.start_page,r.end_page,r.pages_count,r.evaluation,r.mistakes,r.prompts,r.selection_data,r.created_at,jsonb_build_object(''session_date'',s.session_date,''status'',s.status) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id where s.session_date between $1 and $2 order by r.created_at desc,r.id limit 60001';
 when 'dashboard_recitations' then
  ceiling:=1200;
  projection:='select r.id,r.session_id,r.student_id,r.activity_type,r.pages_count,r.mistakes,r.prompts,r.evaluation,r.safety_percentage,r.created_at,jsonb_build_object(''session_date'',s.session_date) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id order by r.created_at desc,r.id limit 1200';
 else raise exception 'unsupported sync dataset' using errcode='22023';
 end case;
 execute format($query$
  with visible as materialized (select q.id::text id,to_jsonb(q) payload from (%s) q),
  versioned as materialized (select id,payload,md5(payload::text) version from visible)
  select jsonb_build_object(
    'count',(select count(*) from versioned),
    'upserts',coalesce((select jsonb_agg(jsonb_build_object('id',id,'version',version,'row',payload)) from versioned where ($3->>id) is distinct from version),'[]'::jsonb),
    'deletes',coalesce((select jsonb_agg(k) from jsonb_object_keys($3) k where not exists(select 1 from versioned v where v.id=k)),'[]'::jsonb))
 $query$,projection) into response using p_from,p_to,p_known;
 if (response->>'count')::int>ceiling then raise exception 'sync dataset exceeds verified window' using errcode='54000'; end if;
 return response;
end $fn$;
revoke all on function public.rc_mobile_delta_v1(text,jsonb,date,date) from public,anon;
grant execute on function public.rc_mobile_delta_v1(text,jsonb,date,date) to authenticated;

-- The session-INSERT optimization requires a validated, immediate FK on session_id.
do $session_fk$
begin
 if not exists (
  select 1 from pg_constraint c
  join pg_attribute child on child.attrelid=c.conrelid and child.attname='session_id'
  join pg_attribute parent on parent.attrelid=c.confrelid and parent.attname='id'
  where c.contype='f' and c.conrelid='public.recitation_entries'::regclass
    and c.confrelid='public.sessions'::regclass and c.convalidated and not c.condeferrable
    and c.conkey=array[child.attnum] and c.confkey=array[parent.attnum]
 ) then raise exception 'validated immediate recitation/session FK required'; end if;
end $session_fk$;

-- Reuse the existing private log; legacy seq/op/API are unchanged.
alter table rc_internal.change_log add column if not exists mobile_xid xid8;
alter table rc_internal.change_log add column if not exists mobile_op text;
create index if not exists rc_mobile_log_xid_idx on rc_internal.change_log(tbl,mobile_xid) where mobile_xid is not null;
create index if not exists rc_mobile_log_meta_idx
 on rc_internal.change_log(tbl,mobile_op,seq desc) where mobile_xid is not null;
insert into rc_internal.change_meta(key,val) values ('mobile_prune_generation',0) on conflict(key) do nothing;

create table if not exists rc_internal.mobile_sync_config(
 singleton boolean primary key default true check(singleton),
 secret text not null,
 epoch uuid not null default gen_random_uuid()
);
alter table rc_internal.mobile_sync_config enable row level security;
revoke all on rc_internal.mobile_sync_config from public,anon,authenticated;
insert into rc_internal.mobile_sync_config(singleton,secret)
 values(true,encode(extensions.gen_random_bytes(32),'hex')) on conflict(singleton) do nothing;

create or replace function rc_internal.log_change() returns trigger
language plpgsql security definer set search_path='' as $log$
declare j jsonb; prior jsonb; k text; kind text;
begin
 if tg_op='TRUNCATE' then
  insert into rc_internal.change_log(tbl,row_id,op,mobile_xid,mobile_op)
   values('__mobile_reset__',tg_table_name,'U',pg_current_xact_id(),'R');
  return null;
 end if;
 j:=to_jsonb(case when tg_op='DELETE' then old else new end);
 if tg_op='UPDATE' then
  prior:=to_jsonb(old);
  if tg_table_name='profiles' and
    jsonb_build_array(prior->'id',prior->'role',prior->'active',prior->'frozen',prior->'approval_status',prior->'association_id',prior->'is_platform_owner')
    is not distinct from
    jsonb_build_array(j->'id',j->'role',j->'active',j->'frozen',j->'approval_status',j->'association_id',j->'is_platform_owner') then
   return null;
  end if;
 end if;
 select string_agg(j ->> c, ':' order by ord) into k from unnest(tg_argv) with ordinality as a(c,ord);
 kind:=case tg_op when 'INSERT' then 'I' when 'DELETE' then 'D' else 'U' end;
 if tg_table_name='recitation_entries' and tg_op='UPDATE' and
   jsonb_build_array(prior->'id',prior->'session_id',prior->'student_id',prior->'plan_id',prior->'phase_id',prior->'created_by',prior->'owner')
   is distinct from
   jsonb_build_array(j->'id',j->'session_id',j->'student_id',j->'plan_id',j->'phase_id',j->'created_by',j->'owner') then
  kind:='R';
 end if;
 insert into rc_internal.change_log(tbl,row_id,op,mobile_xid,mobile_op)
  values(tg_table_name,k,case when tg_op='DELETE' then 'D' else 'U' end,pg_current_xact_id(),kind);
 return null;
end $log$;

-- Existing triggers are retained. Add missing dependencies and administrative TRUNCATE invalidation.
do $triggers$
declare t text;
begin
 foreach t in array array['students','halaqas','student_categories','student_halaqa_memberships','sessions',
 'smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events','recitation_entries',
 'profiles','associations','halaqa_teachers','halaqa_supervisors','student_guardians'] loop
  if not exists(select 1 from pg_trigger where tgrelid=format('public.%I',t)::regclass
     and tgname='rc_log_change_trg' and not tgisinternal) then
   if t in ('halaqa_teachers','halaqa_supervisors','student_guardians') then
    raise exception 'legacy relationship trigger missing for %',t;
   end if;
   execute format('create trigger rc_log_change_trg after insert or update or delete on public.%I for each row execute function rc_internal.log_change(''id'')',t);
  end if;
  if not exists(select 1 from pg_trigger where tgrelid=format('public.%I',t)::regclass and tgname='rc_mobile_truncate_trg') then
   execute format('create trigger rc_mobile_truncate_trg after truncate on public.%I for each statement execute function rc_internal.log_change()',t);
  end if;
 end loop;
end $triggers$;

-- Restrict new protocol to the three Android core-worker roles; other approved roles use V1.
create or replace function rc_internal.mobile_allowed() returns boolean
language sql stable security definer set search_path='' as $allowed$
 select auth.uid() is not null and rc_internal.sync_allowed() and exists(
  select 1 from public.profiles p where p.id=auth.uid() and p.role::text in ('admin','supervisor','teacher'))
$allowed$;

-- New role-limited access exposes only live, RLS-visible recitation events, never deletes or seq.
-- rc_internal is NOT an exposed PostgREST schema. Do not expose it.
alter table rc_internal.change_log enable row level security;
drop policy if exists rc_mobile_visible_recitation_events on rc_internal.change_log;
create policy rc_mobile_visible_recitation_events on rc_internal.change_log for select to authenticated
 using (rc_internal.mobile_allowed() and tbl='recitation_entries' and mobile_op in ('I','U') and mobile_xid is not null
   and exists(select 1 from public.recitation_entries r
     where r.id=case when row_id ~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$' then row_id::uuid else null end));
grant usage on schema rc_internal to authenticated;
grant select(tbl,row_id,mobile_xid,mobile_op) on rc_internal.change_log to authenticated;

-- Prune only completed, old transactions. The revision prevents count/max collisions after pruning.
create or replace function rc_internal.prune_change_log(p_keep interval default interval '30 days') returns bigint
language plpgsql security definer set search_path='' as $prune$
declare cut bigint; n bigint; floor_xid xid8:=pg_snapshot_xmin(pg_current_snapshot());
begin
 if p_keep is null or p_keep < interval '30 days' then raise exception 'minimum retention is 30 days'; end if;
 with removed as (
  delete from rc_internal.change_log where at < now()-p_keep and (mobile_xid is null or mobile_xid < floor_xid)
  returning seq
 ) select coalesce(max(seq),0),count(*) into cut,n from removed;
 if n>0 then
  update rc_internal.change_meta set val=greatest(val,cut) where key='pruned_upto';
  update rc_internal.change_meta set val=val+1 where key='mobile_prune_generation';
 end if;
 return cut;
end $prune$;

-- Account-bound opaque fingerprints. Coarse dependency invalidation is deliberate: never guess RLS visibility.
-- Count AND max distinguish a late commit with lower seq; prune revision distinguishes removed history.
create or replace function rc_internal.mobile_meta() returns jsonb
language plpgsql stable security definer set search_path='' as $meta$
declare k text; ep uuid; gen bigint; sig jsonb; disruptive jsonb; reset_sig jsonb; scope text; dep text; versions jsonb:='{}'; item record; raw jsonb;
begin
 if not rc_internal.mobile_allowed() then return jsonb_build_object('fallback_required',true); end if;
 select secret,epoch into strict k,ep from rc_internal.mobile_sync_config where singleton;
 select val into strict gen from rc_internal.change_meta where key='mobile_prune_generation';
 -- Collect normal and disruptive versions in one pass over the tracked log.
 select coalesce(jsonb_object_agg(tbl,jsonb_build_array(n,hi)),'{}'::jsonb),
        coalesce(jsonb_object_agg(tbl,jsonb_build_array(reset_n,coalesce(reset_hi,0)))
          filter(where tbl in ('sessions','recitation_entries')),'{}'::jsonb)
 into sig,disruptive
 from (
  select tbl,count(*) n,max(seq) hi,
   count(*) filter(where (tbl='sessions' and mobile_op in ('U','D','R')) or (tbl='recitation_entries' and mobile_op in ('D','R'))) reset_n,
   max(seq) filter(where (tbl='sessions' and mobile_op in ('U','D','R')) or (tbl='recitation_entries' and mobile_op in ('D','R'))) reset_hi
  from rc_internal.change_log where mobile_xid is not null group by tbl
 ) q;
 reset_sig:=coalesce(disruptive->'recitation_entries','[0,0]'::jsonb);
 -- Validated, immediate session FK: a new session cannot alter an existing recitation.
 sig:=sig||jsonb_build_object('sessions_recitation_deps',coalesce(disruptive->'sessions','[0,0]'::jsonb));
 raw:=jsonb_build_array(auth.uid(),ep,gen,sig->'profiles',sig->'associations',sig->'halaqa_teachers',
  sig->'halaqa_supervisors',sig->'student_guardians',sig->'__mobile_reset__');
 scope:=encode(extensions.hmac(raw::text,k,'sha256'),'hex');
 -- All RLS and joined-session dependencies for the recitation projection.
 raw:=jsonb_build_array(scope,sig->'students',sig->'halaqas',sig->'student_halaqa_memberships',
  sig->'sessions_recitation_deps',sig->'smart_plans',sig->'smart_plan_phases',reset_sig);
 dep:=encode(extensions.hmac(raw::text,k,'sha256'),'hex');
 for item in select * from (values
  ('students',array['students','halaqas','student_halaqa_memberships']),
  ('halaqas_summary',array['halaqas','students','student_halaqa_memberships']),
  ('categories_summary',array['student_categories','halaqas','students','student_halaqa_memberships']),
  ('memberships',array['student_halaqa_memberships','students','halaqas']),
  ('sessions',array['sessions','halaqas','students','student_halaqa_memberships']),
  ('plans',array['smart_plans','students','halaqas','student_halaqa_memberships']),
  ('phases',array['smart_plan_phases','smart_plans','students','halaqas','student_halaqa_memberships']),
  ('states',array['smart_plan_phase_states','smart_plan_phases','smart_plans','students','halaqas','student_halaqa_memberships']),
  ('events',array['smart_plan_events','smart_plans','students','halaqas','student_halaqa_memberships']),
  ('plan_recitations',array['recitation_entries','sessions_recitation_deps','students','halaqas','student_halaqa_memberships','smart_plans','smart_plan_phases']),
  ('dashboard_recitations',array['recitation_entries','sessions_recitation_deps','students','halaqas','student_halaqa_memberships','smart_plans','smart_plan_phases'])
 ) as d(dataset,deps) loop
  select jsonb_build_array(scope,coalesce(jsonb_object_agg(d.dep_name,sig->d.dep_name),'{}'::jsonb)) into raw from unnest(item.deps) as d(dep_name);
  versions:=versions||jsonb_build_object(item.dataset,encode(extensions.hmac(raw::text,k,'sha256'),'hex'));
 end loop;
 return jsonb_build_object('protocol',2,'scope_hash',scope,'versions',versions,'recitation_deps',dep,'fallback_required',false);
end $meta$;

-- Ciphertext has no row IDs, sequence numbers or transaction snapshot visible to clients.
-- These helpers live only in the private schema; public endpoints always enforce current RLS.
create or replace function rc_internal.mobile_seal(p jsonb) returns text
language plpgsql stable security definer set search_path='' as $seal$
declare k text; result text;
begin
 if not rc_internal.mobile_allowed() or p->>'owner' is distinct from auth.uid()::text or octet_length(p::text)>3000 then raise exception 'sync authorization required' using errcode='42501'; end if;
 select secret into strict k from rc_internal.mobile_sync_config where singleton;
 result:=replace(encode(extensions.pgp_sym_encrypt(p::text,k,'cipher-algo=aes256,compress-algo=0'),'base64'),E'\n','');
 if length(result)>4096 then return null; end if;
 return result;
end $seal$;

create or replace function rc_internal.mobile_open(p text) returns jsonb
language plpgsql stable security definer set search_path='' as $open$
declare k text; j jsonb;
begin
 if not rc_internal.mobile_allowed() or p is null or length(p)>4096 then return null; end if;
 select secret into strict k from rc_internal.mobile_sync_config where singleton;
 begin
  j:=extensions.pgp_sym_decrypt(decode(p,'base64'),k)::jsonb;
 exception when others then return null;
 end;
 if j->>'owner' is distinct from auth.uid()::text then return null; end if;
 return j;
end $open$;

create or replace function public.rc_sync_head_v1() returns jsonb
language sql stable security invoker set search_path='' as $head$
 select rc_internal.mobile_meta()-'recitation_deps'
$head$;

-- Protocol 2: signed/encrypted snapshot cursor, exact final count, bounded keyset pages.
-- Only ordinary recitation edits/inserts use true changed-row mode. All other changes restart a full
-- snapshot of that dataset, not the entire account. This avoids leaking unseen delete IDs or guessing top-N membership.
create or replace function public.rc_mobile_delta_v2(
 p_dataset text,p_cursor text default null,p_from date default null,p_to date default null
) returns jsonb language plpgsql stable security invoker set search_path='' as $v2$
declare projection text; ceiling int; meta jsonb; state jsonb; ver text; dep text; scope text;
 phase text; old_snapshot pg_snapshot; target_snapshot pg_snapshot; last_id uuid; total int:=0;
 page jsonb; more boolean; n int; inserted int; next_id uuid; new_cursor text; issued bigint;
 fallback constant jsonb:='{"fallback_required":true}'::jsonb;
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 meta:=rc_internal.mobile_meta();
 if coalesce((meta->>'fallback_required')::boolean,true) then return fallback; end if;
 if p_dataset<>'plan_recitations' and (p_from is not null or p_to is not null) then raise exception 'unexpected evidence window' using errcode='22023'; end if;
 case p_dataset
 when 'students' then
  ceiling:=20000;
  projection:='select id,full_name,user_id,halaqa_id,primary_teacher_id,date_of_birth,phone,guardian_phone,enrollment_date,status,notes,target_pages_weekly,target_review_pages_weekly,created_at,updated_at,guardian_email,gender,national_id,program_name,school_grade,address,category_id,track_code,withdrawn_at,withdrawn_by,donor_contact_allowed,association_id from public.students';
 when 'halaqas_summary' then
  ceiling:=200;
  projection:='select id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on from public.halaqas order by name,id limit 200';
 when 'categories_summary' then
  ceiling:=500;
  projection:='select id,halaqa_id,name,active from public.student_categories order by name,id limit 500';
 when 'memberships' then
  ceiling:=2000;
  projection:='select * from public.student_halaqa_memberships order by created_at,id limit 2000';
 when 'sessions' then
  ceiling:=300;
  projection:='select * from public.sessions where status<>''cancelled'' order by session_date desc,id limit 300';
 when 'plans' then
  ceiling:=50000;
  projection:='select * from public.smart_plans';
 when 'phases' then
  ceiling:=50000;
  projection:='select * from public.smart_plan_phases';
 when 'states' then
  ceiling:=5000;
  projection:='select * from public.smart_plan_phase_states';
 when 'events' then
  ceiling:=60000;
  projection:='select id,client_event_id,plan_id,phase_id,student_id,event_type,payload,event_date,created_at from public.smart_plan_events';
 when 'plan_recitations' then
  ceiling:=60000;
  if p_from is null or p_to is null or p_from>p_to then raise exception 'invalid evidence range' using errcode='22023'; end if;
  projection:='select r.id,r.session_id,r.student_id,r.phase_id,r.plan_id,r.activity_type,r.input_method,r.start_surah,r.start_ayah,r.end_surah,r.end_ayah,r.start_page,r.end_page,r.pages_count,r.evaluation,r.mistakes,r.prompts,r.selection_data,r.created_at,jsonb_build_object(''session_date'',s.session_date,''status'',s.status) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id where s.session_date between $1 and $2';
 when 'dashboard_recitations' then
  ceiling:=1200;
  projection:='select r.id,r.session_id,r.student_id,r.activity_type,r.pages_count,r.mistakes,r.prompts,r.evaluation,r.safety_percentage,r.created_at,jsonb_build_object(''session_date'',s.session_date) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id order by r.created_at desc,r.id limit 1200';
 else raise exception 'unsupported sync dataset' using errcode='22023';
 end case;

 scope:=meta->>'scope_hash'; ver:=meta->'versions'->>p_dataset; dep:=meta->>'recitation_deps';
 issued:=extract(epoch from now())::bigint;
 target_snapshot:=pg_current_snapshot();
 if length(target_snapshot::text)>850 then return fallback; end if;
 if p_cursor is null then
  phase:='snapshot';
 else
  state:=rc_internal.mobile_open(p_cursor);
  if state is null or state->>'dataset' is distinct from p_dataset or state->>'scope' is distinct from scope
   or state->>'from' is distinct from p_from::text or state->>'to' is distinct from p_to::text
   or not (state ? 'issued') or (state->>'issued')::bigint < issued-2592000 then return fallback; end if;
  phase:=state->>'phase'; total:=(state->>'count')::int;
  if total is null or total<0 or total>ceiling then return fallback; end if;
  if phase='ready' then
   if state->>'version'=ver then
    return jsonb_build_object('fallback_required',false,'snapshot',false,'cursor',p_cursor,'has_more',false,'count',total,'upserts','[]'::jsonb,'deletes','[]'::jsonb);
   end if;
   if p_dataset<>'plan_recitations' or state->>'deps' is distinct from dep then return fallback; end if;
   phase:='delta'; old_snapshot:=(state->>'snapshot')::pg_snapshot;
  elsif phase in ('snapshot','delta') then
   -- A page never mixes two data versions; the client discards partial windows on fallback.
   if state->>'version' is distinct from ver or state->>'deps' is distinct from dep then return fallback; end if;
   target_snapshot:=(state->>'snapshot')::pg_snapshot;
   last_id:=(state->>'last')::uuid;
   if phase='delta' then old_snapshot:=(state->>'old_snapshot')::pg_snapshot; end if;
  else return fallback;
  end if;
 end if;
 if phase='delta' then
  if old_snapshot is null or length(old_snapshot::text)>850 then return fallback; end if;
  execute format($delta$
   with changed as materialized (
    select row_id::uuid id,bool_or(mobile_op='I') inserted
    from rc_internal.change_log
    where tbl='recitation_entries' and mobile_op in ('I','U')
      and mobile_xid>=pg_snapshot_xmin($4) and not pg_visible_in_snapshot(mobile_xid,$4)
      and pg_visible_in_snapshot(mobile_xid,$5)
    group by row_id
   ), candidates as materialized (
    select q.id,to_jsonb(q) payload,c.inserted
    from changed c join (%s) q on q.id=c.id
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*) filter(where inserted),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $delta$,projection) into page using p_from,p_to,last_id,old_snapshot,target_snapshot;
 else
  execute format($snapshot$
   with candidates as materialized (
    select q.id,to_jsonb(q) payload from (%s) q
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $snapshot$,projection) into page using p_from,p_to,last_id;
 end if;
 more:=(page->>'more')::boolean; n:=(page->>'n')::int; inserted:=(page->>'inserted')::int;
 next_id:=(page->>'last')::uuid; total:=total+inserted;
 if total>ceiling then raise exception 'sync dataset exceeds verified window' using errcode='54000'; end if;
 if more and (n<>500 or next_id is null) then raise exception 'invalid sync page' using errcode='22000'; end if;
 new_cursor:=rc_internal.mobile_seal(jsonb_build_object('owner',auth.uid(),'dataset',p_dataset,
  'scope',scope,'from',p_from,'to',p_to,'version',ver,'deps',dep,
  'phase',case when more then phase else 'ready' end,'snapshot',target_snapshot::text,
  'old_snapshot',case when more and phase='delta' then old_snapshot::text else null end,
  'last',case when more then next_id else null end,'count',total,'issued',issued));
 if new_cursor is null then return fallback; end if;
 return jsonb_build_object('fallback_required',false,'snapshot',phase='snapshot','cursor',new_cursor,
  'has_more',more,'count',case when more then null else total end,'upserts',page->'rows','deletes','[]'::jsonb);
end $v2$;

create or replace function public.rc_mobile_delta_batch_v2(p_requests jsonb) returns jsonb
language plpgsql stable security invoker set search_path='' as $batch$
declare item record; result jsonb:='{}';
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 if p_requests is null or jsonb_typeof(p_requests)<>'object' or octet_length(p_requests::text)>16000 then raise exception 'invalid batch' using errcode='22023'; end if;
 for item in select key,value from jsonb_each(p_requests) loop
  if item.key not in ('halaqas_summary','categories_summary','memberships') or jsonb_typeof(item.value)<>'object' then raise exception 'invalid batch dataset' using errcode='22023'; end if;
  result:=result||jsonb_build_object(item.key,public.rc_mobile_delta_v2(item.key,item.value->>'cursor',null,null));
 end loop;
 return jsonb_build_object('datasets',result);
end $batch$;

revoke all on function rc_internal.mobile_allowed(),rc_internal.mobile_meta(),rc_internal.mobile_open(text),rc_internal.mobile_seal(jsonb) from public,anon,authenticated;
grant execute on function rc_internal.mobile_allowed(),rc_internal.mobile_meta(),rc_internal.mobile_open(text),rc_internal.mobile_seal(jsonb) to authenticated;
revoke all on function public.rc_sync_head_v1(),public.rc_mobile_delta_v2(text,text,date,date),public.rc_mobile_delta_batch_v2(jsonb) from public,anon,authenticated;
grant execute on function public.rc_sync_head_v1(),public.rc_mobile_delta_v2(text,text,date,date),public.rc_mobile_delta_batch_v2(jsonb) to authenticated;

-- Pruning remains service/admin only, including on fresh installations.
revoke all on function rc_internal.prune_change_log(interval) from public,anon,authenticated;

-- Existing database has pg_cron but no prune job. Schedule only if the extension is present and no matching job exists.
do $cron$
begin
 if to_regclass('cron.job') is not null then
  if not exists(select 1 from cron.job where command ilike '%prune_change_log%') then
   perform cron.schedule('halaqati-mobile-log-prune','17 2 * * *','select rc_internal.prune_change_log(interval ''30 days'')');
  end if;
 end if;
end $cron$;
notify pgrst, 'reload schema';
commit;
