-- REVIEW-ONLY: forward observation ledger and conservative authorization revision.
-- Never install on production without full-schema staging, privacy/retention and lock review.
-- No historical dates are synthesized. No client grants, RPC, official receipt or policy replacement.
begin;
lock table public.profiles, public.associations, public.halaqas,
 public.halaqa_teachers, public.halaqa_supervisors, public.student_guardians,
 public.students, public.student_halaqa_memberships in share row exclusive mode;

create schema halaqati_report_v2_private;
revoke all on schema halaqati_report_v2_private from public, anon, authenticated;

create table halaqati_report_v2_private.scope_revision(
 singleton boolean primary key default true check(singleton),
 revision bigint not null check(revision>=1),
 installed_at timestamptz not null,
 primary_coverage_intact boolean not null default true
);
insert into halaqati_report_v2_private.scope_revision(singleton,revision,installed_at)
values(true,1,clock_timestamp());

-- This is an observation of DB state, not an effective-dated membership or attendance obligation.
-- No names, phone numbers, addresses, guardian identity or free-text notes.
create table halaqati_report_v2_private.primary_membership_observation(
 observation_id bigint generated always as identity primary key,
 student_id uuid not null,
 observed_at timestamptz not null,
 event_kind text not null check(event_kind in ('baseline','insert','change','delete')),
 previous_halaqa_id uuid,
 current_halaqa_id uuid,
 previous_status text,
 current_status text,
 previous_track text,
 current_track text
);
create index primary_membership_observation_student_idx on
 halaqati_report_v2_private.primary_membership_observation(student_id,observation_id);
alter table halaqati_report_v2_private.scope_revision enable row level security;
alter table halaqati_report_v2_private.primary_membership_observation enable row level security;
revoke all on all tables in schema halaqati_report_v2_private from public, anon, authenticated;
revoke all on all sequences in schema halaqati_report_v2_private from public, anon, authenticated;

insert into halaqati_report_v2_private.primary_membership_observation
(student_id,observed_at,event_kind,current_halaqa_id,current_status,current_track)
select s.id,r.installed_at,'baseline',s.halaqa_id,s.status::text,s.track_code::text
from public.students s cross join halaqati_report_v2_private.scope_revision r
order by s.id;

create function halaqati_report_v2_private.observe_primary_membership()
returns trigger language plpgsql security definer set search_path='' as $body$
begin
 if tg_op='UPDATE' then
   if (old.halaqa_id,old.status,old.track_code) is not distinct from
      (new.halaqa_id,new.status,new.track_code) then return null; end if;
   insert into halaqati_report_v2_private.primary_membership_observation
    (student_id,observed_at,event_kind,previous_halaqa_id,current_halaqa_id,
     previous_status,current_status,previous_track,current_track)
   values(new.id,pg_catalog.clock_timestamp(),'change',old.halaqa_id,new.halaqa_id,
     old.status::text,new.status::text,old.track_code::text,new.track_code::text);
 elsif tg_op='INSERT' then
   insert into halaqati_report_v2_private.primary_membership_observation
    (student_id,observed_at,event_kind,current_halaqa_id,current_status,current_track)
   values(new.id,pg_catalog.clock_timestamp(),'insert',new.halaqa_id,new.status::text,new.track_code::text);
 elsif tg_op='DELETE' then
   insert into halaqati_report_v2_private.primary_membership_observation
    (student_id,observed_at,event_kind,previous_halaqa_id,previous_status,previous_track)
   values(old.id,pg_catalog.clock_timestamp(),'delete',old.halaqa_id,old.status::text,old.track_code::text);
 end if;
 return null;
end $body$;
revoke all on function halaqati_report_v2_private.observe_primary_membership() from public, anon, authenticated;
create trigger report_v2_observe_primary_membership after insert or update or delete on public.students
 for each row execute function halaqati_report_v2_private.observe_primary_membership();

-- Global and intentionally conservative; unrelated writes can invalidate leases.
-- A transactional singleton prevents missed concurrent commits. Benchmark contention
-- and deadlock risk before rollout. This is NOT authorization: current auth/RLS,
-- expiry and complete dependency proof must still be checked on each operation.
create function halaqati_report_v2_private.bump_scope_revision()
returns trigger language plpgsql security definer set search_path='' as $body$
begin
 update halaqati_report_v2_private.scope_revision
 set revision=revision+1,
     primary_coverage_intact=primary_coverage_intact and not(tg_table_name='students' and tg_op='TRUNCATE')
 where singleton;
 if not found then raise exception 'report scope revision missing'; end if;
 return null;
end $body$;
revoke all on function halaqati_report_v2_private.bump_scope_revision() from public, anon, authenticated;

do $install$
declare t text;
begin
 foreach t in array array['profiles','associations','halaqas','halaqa_teachers',
  'halaqa_supervisors','student_guardians','students','student_halaqa_memberships'] loop
   execute format('create trigger report_v2_scope_revision after insert or update or delete or truncate on public.%I for each statement execute function halaqati_report_v2_private.bump_scope_revision()',t);
 end loop;
end $install$;
commit;
