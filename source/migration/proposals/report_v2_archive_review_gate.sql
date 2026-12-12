-- REVIEW ONLY. Private archive review gate, NOT an official publication service.
-- A trusted independent source-verifier must write the evidence record. No client API,
-- no proof minted from diagnostic data, no grants to anon/authenticated/service_role.
begin;
create table halaqati_report_v2_private.archive_source_attestation (
 artifact_id uuid primary key references halaqati_report_v2_private.staged_artifact(id),
 verifier_id text not null check(length(verifier_id) between 1 and 100),
 proof_hash text not null check(proof_hash ~ '^[a-f0-9]{64}$'),
 verified_at timestamptz not null default clock_timestamp(),
 source_complete boolean not null check(source_complete),
 obligations_proven boolean not null check(obligations_proven),
 metrics_proven boolean not null check(metrics_proven),
 trusted_render_proven boolean not null check(trusted_render_proven),
 -- Diagnostic and client-generated proof never qualifies.
 proof_origin text not null check(proof_origin='independent_server_verifier')
);
create table halaqati_report_v2_private.archive_review_decision (
 artifact_id uuid primary key references halaqati_report_v2_private.archive_source_attestation(artifact_id),
 reviewer_id uuid not null,
 decision text not null check(decision in ('review_accepted','review_rejected')),
 reason_code text not null check(reason_code in ('verified','source_mismatch','format_mismatch','scope_mismatch','other_review_failure')),
 scope_revision bigint not null,
 artifact_hash text not null check(artifact_hash ~ '^[a-f0-9]{64}$'),
 proof_hash text not null check(proof_hash ~ '^[a-f0-9]{64}$'),
 reviewed_at timestamptz not null default clock_timestamp(),
 check((decision='review_accepted')=(reason_code='verified'))
);
alter table halaqati_report_v2_private.archive_source_attestation enable row level security;
alter table halaqati_report_v2_private.archive_review_decision enable row level security;
revoke all on halaqati_report_v2_private.archive_source_attestation,halaqati_report_v2_private.archive_review_decision from public,anon,authenticated;
-- Reuse existing immutable stage trigger; a rejection can only be superseded by a new artifact.
create trigger report_v2_attestation_immutable before update or delete or truncate
 on halaqati_report_v2_private.archive_source_attestation for each statement
 execute function halaqati_report_v2_private.reject_stage_mutation();
create trigger report_v2_review_immutable before update or delete or truncate
 on halaqati_report_v2_private.archive_review_decision for each statement
 execute function halaqati_report_v2_private.reject_stage_mutation();
-- Internal reviewer session must be supplied only by trusted server after JWT verification.
-- Conservative review separation: admin/supervisor only, not the artifact creator.
create function halaqati_report_v2_private.review_staged_artifact(
 p_id uuid,p_decision text,p_reason text,p_expected_hash text)
returns jsonb language plpgsql security invoker set search_path='' as $$
declare rev bigint; a halaqati_report_v2_private.staged_artifact%rowtype;
 proof halaqati_report_v2_private.archive_source_attestation%rowtype; actor uuid:=auth.uid();
begin
 if actor is null or coalesce(public."current_role"()::text in ('admin','supervisor'),false) is not true
 then raise exception 'review not permitted' using errcode='42501'; end if;
 select revision into strict rev from halaqati_report_v2_private.scope_revision where singleton for share;
 select * into a from halaqati_report_v2_private.staged_artifact where id=p_id;
 if not found or actor=a.account_id or a.scope_revision<>rev or a.artifact_hash is distinct from p_expected_hash
 or not coalesce(public.can_manage_halaqa(a.circle_id),false)
 or not exists(select 1 from public.halaqas h where h.id=a.circle_id and h.active
   and public.assoc_ok(h.association_id) and public.assoc_writable(h.association_id))
 then raise exception 'review not permitted or stage stale' using errcode='42501'; end if;
 select * into proof from halaqati_report_v2_private.archive_source_attestation where artifact_id=p_id;
 if not found or proof.verified_at<a.created_at then raise exception 'independent proof required' using errcode='55000'; end if;
 insert into halaqati_report_v2_private.archive_review_decision(artifact_id,reviewer_id,decision,reason_code,scope_revision,artifact_hash,proof_hash)
 values(p_id,actor,p_decision,p_reason,rev,a.artifact_hash,proof.proof_hash);
 -- A reviewed artifact is still not published, signed or official.
 return jsonb_build_object('status',p_decision,'official',false,'published',false);
end;
$$;
revoke all on function halaqati_report_v2_private.review_staged_artifact(uuid,text,text,text) from public,anon,authenticated;
-- Explicitly revoke optional Supabase service_role grants, without assuming that
-- this role exists in plain PostgreSQL rehearsal.
do $acl$ begin
 if exists(select 1 from pg_roles where rolname='service_role') then
  execute 'revoke all on halaqati_report_v2_private.archive_source_attestation,halaqati_report_v2_private.archive_review_decision from service_role';
  execute 'revoke all on function halaqati_report_v2_private.review_staged_artifact(uuid,text,text,text) from service_role';
 end if;
end $acl$;
commit;
