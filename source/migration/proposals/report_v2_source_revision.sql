-- REVIEW ONLY. Content revision is independent of permission revision.
-- Tracks known dependencies of the current candidate report sources. This does
-- NOT prove source completeness or replace the independent verifier.
-- All required relations must exist; no silent partial installation. Review
-- trigger contention/lock order and dependency coverage before production.
begin;
create table halaqati_report_v2_private.source_revision(
 singleton boolean primary key default true check(singleton),
 revision bigint not null check(revision>=1)
);
insert into halaqati_report_v2_private.source_revision values(true,1);
alter table halaqati_report_v2_private.source_revision enable row level security;
revoke all on halaqati_report_v2_private.source_revision from public,anon,authenticated,service_role;
create table halaqati_report_v2_private.source_revision_relation(
 relation_name text primary key
);
alter table halaqati_report_v2_private.source_revision_relation enable row level security;
revoke all on halaqati_report_v2_private.source_revision_relation from public,anon,authenticated,service_role;
create function halaqati_report_v2_private.bump_source_revision()
returns trigger language plpgsql security definer set search_path='' as $$
begin
 update halaqati_report_v2_private.source_revision set revision=revision+1 where singleton;
 if not found then raise exception 'report source revision missing'; end if;
 return null;
end;
$$;
revoke all on function halaqati_report_v2_private.bump_source_revision() from public,anon,authenticated,service_role;
do $install$
declare name text; target regclass;
begin
 foreach name in array array[
  'public.sessions',
  'public.attendance_records',
  'public.recitation_entries',
  'public.student_daily_notes',
  'public.smart_plans',
  'public.smart_plan_phases',
  'public.smart_plan_phase_states',
  'public.smart_plan_month_archives',
  'public.smart_plan_events',
  'public.smart_plan_health_daily',
  'public.student_goals',
  'public.student_points',
  'public.educational_assessments',
  'public.student_track_history',
  'public.student_badge_awards',
  'public.monthly_awards',
  'public.monthly_award_months',
  'public.monthly_award_exclusions',
  'halaqati_awards_private.runs',
  'halaqati_awards_private.global_runs',
  'halaqati_awards_private.results',
  'halaqati_awards_private.policies',
  'halaqati_awards_private.category_mapping',
  'halaqati_awards_private.qcf_ayah_layout',
  'halaqati_awards_private.scheduler_config',
  'competition_v2_private.config',
  'competition_v2_private.contests',
  'competition_v2_private.rules',
  'competition_v2_private.scopes',
  'competition_v2_private.participants',
  'competition_v2_private.participant_scope_snapshots',
  'competition_v2_private.recorders',
  'competition_v2_private.results',
  'competition_v2_private.result_versions',
  'competition_v2_private.prayer_facts',
  'competition_v2_private.prayer_overrides',
  'competition_v2_private.suspended_prayers',
  'competition_v2_private.reviews',
  'competition_v2_private.review_rows',
  'competition_v2_private.signoffs',
  'competition_v2_private.corrections',
  'halaqati_stability_private.session_duty_observations'
 ] loop
  target:=to_regclass(name);
  if target is null then raise exception 'Missing report source dependency: %',name; end if;
  execute format('lock table %s in share row exclusive mode',target);
  execute format('create trigger report_v2_source_revision after insert or update or delete or truncate on %s for each statement execute function halaqati_report_v2_private.bump_source_revision()',target);
  insert into halaqati_report_v2_private.source_revision_relation values(name);
 end loop;
end $install$;
-- Prior attestations do not gain a content-revision proof retroactively.
alter table halaqati_report_v2_private.archive_source_attestation add column source_revision bigint check(source_revision>=1);
alter table halaqati_report_v2_private.archive_source_attestation add column verified_snapshot_hash text check(verified_snapshot_hash ~ '^[0-9a-f]{64}$');
-- Only independent trusted verifier may record these fields, using revision and
-- source rows from the same DB snapshot. No client grant and no automatic proof.
-- A valid proof can become stale between verification and human review.
create function halaqati_report_v2_private.check_review_evidence()
returns trigger language plpgsql security invoker set search_path='' as $$
declare current_source bigint;
begin
 select revision into strict current_source from halaqati_report_v2_private.source_revision
 where singleton for share;
 if not exists (
  select 1 from halaqati_report_v2_private.staged_artifact a
  join halaqati_report_v2_private.archive_source_attestation p on p.artifact_id=a.id
  where a.id=new.artifact_id and new.reviewer_id<>a.account_id
    and p.source_revision=current_source and p.verified_snapshot_hash=a.snapshot_hash
    and p.proof_hash=new.proof_hash and a.artifact_hash=new.artifact_hash
    and p.verifier_id ~ '^ed25519:[a-f0-9]{64}$'
 ) then raise exception 'stale review evidence' using errcode='55000'; end if;
 return new;
end $$;
revoke all on function halaqati_report_v2_private.check_review_evidence() from public,anon,authenticated,service_role;
create trigger require_current_review_evidence before insert on halaqati_report_v2_private.archive_review_decision
 for each row execute function halaqati_report_v2_private.check_review_evidence();
commit;
