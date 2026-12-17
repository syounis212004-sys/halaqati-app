\set ON_ERROR_STOP on
-- Start from the existing disposable V1 fixture, never from production.
\ir v29134_mobile_delta.sql
create schema extensions;
create extension pgcrypto with schema extensions;
create schema rc_internal;
grant usage on schema rc_internal to authenticated;
create table rc_internal.change_log(seq bigserial primary key,tbl text not null,row_id text not null,op char(1) not null,at timestamptz not null default now());
alter table rc_internal.change_log enable row level security;
create table rc_internal.change_meta(key text primary key,val bigint not null);
insert into rc_internal.change_meta values('pruned_upto',0);
create table public.profiles(id uuid primary key,role text,active boolean,frozen boolean,approval_status text,association_id uuid,is_platform_owner boolean);
insert into profiles values('00000000-0000-0000-0000-000000000001','teacher',true,false,'approved',null,false),('00000000-0000-0000-0000-000000000002','teacher',true,false,'approved',null,false);
create function rc_internal.sync_allowed() returns boolean language sql stable security definer set search_path='' as $f$
 select exists(select 1 from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved')
$f$;
create table public.associations(id uuid primary key);
create table public.halaqas(id uuid primary key,name text,active boolean,halaqa_type text,program_specialization text,affects_primary_plan boolean,starts_on date,ends_on date);
create table public.students(id uuid primary key,full_name text);
create table public.student_categories(id uuid primary key,halaqa_id uuid,name text,active boolean);
create table public.student_halaqa_memberships(id uuid primary key,created_at timestamptz);
create table public.smart_plans(id uuid primary key,updated_at timestamptz);
create table public.smart_plan_phases(id uuid primary key,plan_id uuid,phase_order int);
create table public.smart_plan_phase_states(id uuid primary key,updated_at timestamptz);
create table public.smart_plan_events(id uuid primary key,client_event_id uuid,plan_id uuid,phase_id uuid,student_id uuid,event_type text,payload jsonb,event_date date,created_at timestamptz);
create table public.halaqa_teachers(halaqa_id uuid,teacher_id uuid);
create table public.halaqa_supervisors(halaqa_id uuid,supervisor_id uuid);
create table public.student_guardians(student_id uuid,guardian_id uuid);
create function rc_internal.log_change() returns trigger language plpgsql security definer set search_path='' as $f$ begin return null; end $f$;
create trigger rc_log_change_trg after insert or update or delete on public.halaqa_teachers for each row execute function rc_internal.log_change('halaqa_id','teacher_id');
create trigger rc_log_change_trg after insert or update or delete on public.halaqa_supervisors for each row execute function rc_internal.log_change('halaqa_id','supervisor_id');
create trigger rc_log_change_trg after insert or update or delete on public.student_guardians for each row execute function rc_internal.log_change('student_id','guardian_id');
grant select on public.halaqas,public.student_categories,public.student_halaqa_memberships,public.smart_plans,public.smart_plan_phases,public.smart_plan_phase_states,public.smart_plan_events to authenticated;
alter table public.recitation_entries add constraint fixture_recitation_session_fk foreign key(session_id) references public.sessions(id) on delete cascade;
\ir ../manual/v29135_scoped_delta.sql
-- Apply twice to prove idempotence.
\ir ../manual/v29135_scoped_delta.sql

insert into recitation_entries(id,session_id,student_id,pages_count,created_at,owner) values
 ('00000000-0000-0000-0000-000000000021','00000000-0000-0000-0000-000000000011','00000000-0000-0000-0000-000000000031',1,now(),'00000000-0000-0000-0000-000000000001');
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $test$ declare r jsonb; h jsonb; begin
 h:=public.rc_sync_head_v1();
 if h->>'protocol'<>'2' or (select count(*) from jsonb_object_keys(h->'versions'))<>11 then raise exception 'head contract'; end if;
 perform set_config('test.head',h::text,false);
 r:=public.rc_mobile_delta_v2('plan_recitations',null,'2026-12-01','2026-12-31');
 if r->>'snapshot'<>'true' or r->>'count'<>'1' or r->>'has_more'<>'false' or jsonb_array_length(r->'upserts')<>1 then raise exception 'V2 bootstrap: %',r; end if;
 if r::text like '%00000000-0000-0000-0000-000000000022%' then raise exception 'hidden row exposed'; end if;
 perform set_config('test.cursor',r->>'cursor',false);
 r:=public.rc_mobile_delta_v2('plan_recitations',current_setting('test.cursor'),'2026-12-01','2026-12-31');
 if r->>'snapshot'<>'false' or r->>'count'<>'1' or jsonb_array_length(r->'upserts')<>0 then raise exception 'unchanged delta'; end if;
 if (public.rc_mobile_delta_v2('plan_recitations',current_setting('test.cursor'),'2026-11-01','2026-12-31')->>'fallback_required')<>'true' then raise exception 'window scope'; end if;
 if (public.rc_mobile_delta_v2('plan_recitations','tampered','2026-12-01','2026-12-31')->>'fallback_required')<>'true' then raise exception 'bad cursor'; end if;
 if exists(select 1 from rc_internal.change_log where row_id='00000000-0000-0000-0000-000000000022') then raise exception 'private log leaked'; end if;
 r:=public.rc_mobile_delta_batch_v2('{"halaqas_summary":{"cursor":null},"categories_summary":{"cursor":null},"memberships":{"cursor":null}}');
 if (select count(*) from jsonb_object_keys(r->'datasets'))<>3 then raise exception 'batch contract'; end if;
end $test$;
reset role;
-- An empty new session changes sessions, but neither recitation head nor historical cursor.
insert into public.sessions values ('00000000-0000-0000-0000-000000000013','2026-12-02','open','00000000-0000-0000-0000-000000000001');
set role authenticated;
do $session_insert$ declare h jsonb; prior jsonb:=current_setting('test.head')::jsonb; r jsonb; begin
 h:=public.rc_sync_head_v1();
 if h->'versions'->>'sessions' is not distinct from prior->'versions'->>'sessions' then raise exception 'session INSERT missed'; end if;
 if h->'versions'->>'plan_recitations' is distinct from prior->'versions'->>'plan_recitations'
 or h->'versions'->>'dashboard_recitations' is distinct from prior->'versions'->>'dashboard_recitations' then raise exception 'empty session invalidated recitation heads'; end if;
 r:=public.rc_mobile_delta_v2('plan_recitations',current_setting('test.cursor'),'2026-12-01','2026-12-31');
 if r->>'fallback_required'<>'false' or r->>'snapshot'<>'false' or r->>'count'<>'1'
 or jsonb_array_length(r->'upserts')<>0 or r->>'cursor'<>current_setting('test.cursor') then raise exception 'empty session forced history reload: %',r; end if;
 perform set_config('test.head',h::text,false);
end $session_insert$;
reset role;
update recitation_entries set pages_count=7 where id='00000000-0000-0000-0000-000000000021';
set role authenticated;
do $test$ declare r jsonb; begin
 if public.rc_sync_head_v1()=current_setting('test.head')::jsonb then raise exception 'head did not change'; end if;
 r:=public.rc_mobile_delta_v2('plan_recitations',current_setting('test.cursor'),'2026-12-01','2026-12-31');
 if r->>'snapshot'<>'false' or r->>'count'<>'1' or jsonb_array_length(r->'upserts')<>1 or r->'upserts'->0->'row'->>'pages_count'<>'7' then raise exception 'delta edit: %',r; end if;
 perform set_config('test.cursor',r->>'cursor',false);
end $test$;
reset role;
insert into recitation_entries(id,session_id,student_id,pages_count,created_at,owner) values
 ('00000000-0000-0000-0000-000000000023','00000000-0000-0000-0000-000000000013','00000000-0000-0000-0000-000000000031',2,now(),'00000000-0000-0000-0000-000000000001'),
 ('00000000-0000-0000-0000-000000000024','00000000-0000-0000-0000-000000000012','00000000-0000-0000-0000-000000000032',2,now(),'00000000-0000-0000-0000-000000000002');
set role authenticated;
do $test$ declare r jsonb; begin
 r:=public.rc_mobile_delta_v2('plan_recitations',current_setting('test.cursor'),'2026-12-01','2026-12-31');
 if r->>'count'<>'2' or jsonb_array_length(r->'upserts')<>1 or r::text like '%00000000-0000-0000-0000-000000000024%' then raise exception 'delta insert or hidden row: %',r; end if;
 perform set_config('test.cursor',r->>'cursor',false);
 perform set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000002',false);
 if (public.rc_mobile_delta_v2('plan_recitations',current_setting('test.cursor'),'2026-12-01','2026-12-31')->>'fallback_required')<>'true' then raise exception 'cross-account cursor accepted'; end if;
 perform set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
end $test$;
reset role;
delete from recitation_entries where id='00000000-0000-0000-0000-000000000023';
set role authenticated;
do $test$ declare r jsonb; begin
 r:=public.rc_mobile_delta_v2('plan_recitations',current_setting('test.cursor'),'2026-12-01','2026-12-31');
 if r->>'fallback_required'<>'true' then raise exception 'delete must reconcile'; end if;
 r:=public.rc_mobile_delta_v2('plan_recitations',null,'2026-12-01','2026-12-31');
 if r->>'count'<>'1' then raise exception 'delete reconciliation'; end if;
 perform set_config('test.cursor',r->>'cursor',false);
end $test$;
reset role;
update sessions set status='closed' where id='00000000-0000-0000-0000-000000000011';
set role authenticated;
do $test$ begin
 if public.rc_mobile_delta_v2('plan_recitations',current_setting('test.cursor'),'2026-12-01','2026-12-31')->>'fallback_required'<>'true' then raise exception 'joined session change'; end if;
end $test$;
reset role;
-- Deleting even an empty session remains a conservative invalidation.
set role authenticated;
do $session_before_delete$ begin
 perform set_config('test.head',public.rc_sync_head_v1()::text,false);
end $session_before_delete$;
reset role;
delete from public.sessions where id='00000000-0000-0000-0000-000000000013';
set role authenticated;
do $session_delete$ declare h jsonb:=public.rc_sync_head_v1(); prior jsonb:=current_setting('test.head')::jsonb; begin
 if h->'versions'->>'plan_recitations' is not distinct from prior->'versions'->>'plan_recitations'
 or h->'versions'->>'dashboard_recitations' is not distinct from prior->'versions'->>'dashboard_recitations' then raise exception 'session DELETE invalidation missed'; end if;
end $session_delete$;
reset role;
-- Cross-page bootstrap; an intervening mutation must discard the first page.
insert into recitation_entries(id,session_id,student_id,pages_count,created_at,owner)
 select ('10000000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid,'00000000-0000-0000-0000-000000000011','00000000-0000-0000-0000-000000000031',1,now(),'00000000-0000-0000-0000-000000000001' from generate_series(1,505) i;
set role authenticated;
do $test$ declare a jsonb;b jsonb; begin
 a:=public.rc_mobile_delta_v2('plan_recitations',null,'2026-12-01','2026-12-31');
 if a->>'has_more'<>'true' or jsonb_array_length(a->'upserts')<>500 then raise exception 'first page'; end if;
 b:=public.rc_mobile_delta_v2('plan_recitations',a->>'cursor','2026-12-01','2026-12-31');
 if b->>'has_more'<>'false' or b->>'snapshot'<>'true' or b->>'count'<>'506' or jsonb_array_length(b->'upserts')<>6 then raise exception 'last page'; end if;
 perform set_config('test.page',a->>'cursor',false);
end $test$;
reset role;
update recitation_entries set pages_count=9 where id='10000000-0000-0000-0000-000000000001';
set role authenticated;
do $test$ begin
 if public.rc_mobile_delta_v2('plan_recitations',current_setting('test.page'),'2026-12-01','2026-12-31')->>'fallback_required'<>'true' then raise exception 'changed page accepted'; end if;
end $test$;
reset role;
-- Scope loss must invalidate the previous cursor and block sync for a frozen profile.
update profiles set frozen=true where id='00000000-0000-0000-0000-000000000001';
set role authenticated;
do $test$ begin
 if public.rc_sync_head_v1()->>'fallback_required'<>'true' then raise exception 'frozen user head'; end if;
 if public.rc_mobile_delta_v2('plan_recitations',null,'2026-12-01','2026-12-31')->>'fallback_required'<>'true' then raise exception 'frozen user snapshot'; end if;
end $test$;
reset role;
update profiles set frozen=false where id='00000000-0000-0000-0000-000000000001';
-- Expired cursor must reconcile even if its version still matches.
set role authenticated;
do $test$ declare r jsonb; expired text; begin
 r:=public.rc_mobile_delta_v2('plan_recitations',null,'2026-12-01','2026-12-31');
 r:=public.rc_mobile_delta_v2('plan_recitations',r->>'cursor','2026-12-01','2026-12-31');
 expired:=rc_internal.mobile_seal(rc_internal.mobile_open(r->>'cursor')||jsonb_build_object('issued',extract(epoch from now())::bigint-2592001));
 if public.rc_mobile_delta_v2('plan_recitations',expired,'2026-12-01','2026-12-31')->>'fallback_required'<>'true' then raise exception 'expired cursor accepted'; end if;
 perform set_config('test.head',public.rc_sync_head_v1()::text,false);
end $test$;
reset role;
begin;
update recitation_entries set pages_count=99 where id='00000000-0000-0000-0000-000000000021';
rollback;
set role authenticated;
do $test$ begin
 if public.rc_sync_head_v1()<>current_setting('test.head')::jsonb then raise exception 'rollback changed head'; end if;
end $test$;
reset role;
-- Retention increments the reset revision, but never removes business rows.
update rc_internal.change_log set at=now()-interval '31 days' where mobile_xid is not null;
select rc_internal.prune_change_log(interval '30 days');
do $test$ begin
 if (select val from rc_internal.change_meta where key='mobile_prune_generation')<>1 then raise exception 'prune generation'; end if;
 if (select count(*) from public.recitation_entries where owner='00000000-0000-0000-0000-000000000001')<>506 then raise exception 'prune deleted business data'; end if;
end $test$;
-- Privileges and safe retention.
do $test$ begin
 if has_function_privilege('anon','public.rc_mobile_delta_v2(text,text,date,date)','execute') then raise exception 'anon V2 execution'; end if;
 if has_column_privilege('authenticated','rc_internal.change_log','seq','select') then raise exception 'legacy seq exposed'; end if;
 if has_table_privilege('authenticated','rc_internal.mobile_sync_config','select') then raise exception 'secret exposed'; end if;
end $test$;
select 'v29135 SQL protocol fixture passed' as result;
