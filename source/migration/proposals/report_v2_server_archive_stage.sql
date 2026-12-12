-- REVIEW ONLY: internal server artifact staging, not official archive or a client API.
-- Requires the private forward scope revision proposal. No grants to app roles.
-- Database bytes are capped for rehearsal; production retention, object storage,
-- trusted snapshot/renderer and approval workflow must be accepted separately.
begin;
create table halaqati_report_v2_private.staged_artifact (
 id uuid primary key default gen_random_uuid(),
 account_id uuid not null, circle_id uuid not null,
 scope_revision bigint not null check(scope_revision>0),
 request_hash text not null check(request_hash ~ '^[0-9a-f]{64}$'),
 snapshot_hash text not null check(snapshot_hash ~ '^[0-9a-f]{64}$'),
 style_hash text not null check(style_hash ~ '^[0-9a-f]{64}$'),
 document_hash text not null check(document_hash ~ '^[0-9a-f]{64}$'),
 format text not null check(format in ('pdf','xlsx','docx','png','csv','text')),
 artifact_hash text not null check(artifact_hash ~ '^[0-9a-f]{64}$'),
 artifact_bytes bytea not null check(octet_length(artifact_bytes) between 1 and 8388608),
 created_at timestamptz not null default clock_timestamp(),
 check(artifact_hash=encode(sha256(artifact_bytes),'hex'))
);
alter table halaqati_report_v2_private.staged_artifact enable row level security;
revoke all on halaqati_report_v2_private.staged_artifact from public,anon,authenticated;
create function halaqati_report_v2_private.reject_stage_mutation()
returns trigger language plpgsql security invoker set search_path='' as $$
begin raise exception 'staged artifact immutable' using errcode='55000'; end;
$$;
revoke all on function halaqati_report_v2_private.reject_stage_mutation() from public,anon,authenticated;
create trigger report_v2_stage_immutable before update or delete or truncate on halaqati_report_v2_private.staged_artifact
 for each statement execute function halaqati_report_v2_private.reject_stage_mutation();
-- Only the database owner/trusted internal role can call; there is deliberately
-- no authorization claim based on a client-provided account or revision.
create function halaqati_report_v2_private.stage_artifact(
 p_account uuid,p_circle uuid,p_revision bigint,p_request text,p_snapshot text,
 p_style text,p_document text,p_format text,p_hash text,p_bytes bytea)
returns uuid language plpgsql security invoker set search_path='' as $$
declare current_revision bigint; result_id uuid;
begin
 select revision into strict current_revision from halaqati_report_v2_private.scope_revision where singleton for share;
 if p_revision is distinct from current_revision then raise exception 'stale stage revision' using errcode='55000'; end if;
 insert into halaqati_report_v2_private.staged_artifact(account_id,circle_id,scope_revision,request_hash,snapshot_hash,style_hash,document_hash,format,artifact_hash,artifact_bytes)
 values(p_account,p_circle,p_revision,p_request,p_snapshot,p_style,p_document,p_format,p_hash,p_bytes) returning id into result_id;
 return result_id;
end;
$$;
revoke all on function halaqati_report_v2_private.stage_artifact(uuid,uuid,bigint,text,text,text,text,text,text,bytea) from public,anon,authenticated;
-- Internal read only: scope revision and caller-supplied context are necessary
-- but NOT sufficient for client authorization. No public caller can use it.
create function halaqati_report_v2_private.read_stage(
 p_id uuid,p_account uuid,p_circle uuid,p_request text,p_revision bigint)
returns bytea language sql stable security invoker set search_path='' as $$
 select a.artifact_bytes from halaqati_report_v2_private.staged_artifact a
 join halaqati_report_v2_private.scope_revision r on r.singleton and r.revision=a.scope_revision
 where a.id=p_id and a.account_id=p_account and a.circle_id=p_circle
 and a.request_hash=p_request and a.scope_revision=p_revision
 and a.artifact_hash=pg_catalog.encode(pg_catalog.sha256(a.artifact_bytes),'hex')
$$;
revoke all on function halaqati_report_v2_private.read_stage(uuid,uuid,uuid,text,bigint) from public,anon,authenticated;
commit;
