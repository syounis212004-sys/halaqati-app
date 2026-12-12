-- REVIEW ONLY: explicit valid-time membership evidence on PostgreSQL 17.
-- Separate from system observation time and from expected attendance.
-- No backfill from today's student row, and no app grants or production installation.
begin;
create extension if not exists btree_gist;
set local search_path=pg_catalog,public,extensions;
create table halaqati_report_v2_private.effective_primary_membership (
 id uuid primary key default gen_random_uuid(),
 student_id uuid not null,
 circle_id uuid not null,
 effective_period daterange not null,
 evidence_kind text not null check(evidence_kind in ('documented_enrollment','documented_transfer','verified_historical_roster')),
 evidence_hash text not null check(evidence_hash ~ '^[a-f0-9]{64}$'),
 reviewed_by uuid not null,
 recorded_at timestamptz not null default clock_timestamp(),
 check(not isempty(effective_period) and not lower_inf(effective_period) and not upper_inf(effective_period)
   and isfinite(lower(effective_period)) and isfinite(upper(effective_period))),
 -- PostgreSQL 17 GiST range exclusion: one primary circle for a student at any valid date.
 exclude using gist (student_id with =, effective_period with &&)
);
alter table halaqati_report_v2_private.effective_primary_membership enable row level security;
revoke all on halaqati_report_v2_private.effective_primary_membership from public,anon,authenticated;
create function halaqati_report_v2_private.reject_membership_evidence_mutation()
returns trigger language plpgsql security invoker set search_path='' as $$
begin raise exception 'effective evidence immutable; correction workflow required' using errcode='55000'; end;
$$;
revoke all on function halaqati_report_v2_private.reject_membership_evidence_mutation() from public,anon,authenticated;
create trigger report_v2_effective_membership_immutable
 before update or delete or truncate on halaqati_report_v2_private.effective_primary_membership
 for each statement execute function halaqati_report_v2_private.reject_membership_evidence_mutation();

-- Only a trusted, internal reviewed ingestion path may insert facts. A hash is
-- an integrity binding, NOT proof that the referenced evidence is authentic.
-- Missing evidence is unknown, never absence, never current primary membership.
create function halaqati_report_v2_private.effective_primary_at(p_student uuid,p_day date)
returns jsonb language sql stable security invoker set search_path='' as $$
 select coalesce((select jsonb_build_object('state','recorded_evidence','circleId',m.circle_id,
 'effectiveFrom',lower(m.effective_period),'effectiveToExclusive',upper(m.effective_period),
 'evidenceHash',m.evidence_hash,'attendanceObligation','unknown','official',false)
 from halaqati_report_v2_private.effective_primary_membership m
 where m.student_id=p_student and m.effective_period @> p_day),
 jsonb_build_object('state','unknown','attendanceObligation','unknown','official',false))
$$;
revoke all on function halaqati_report_v2_private.effective_primary_at(uuid,date) from public,anon,authenticated;
commit;
