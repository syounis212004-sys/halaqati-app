-- REVIEW ONLY: publication registry, not a deployment migration.
-- Requires staged_artifact, archive_review_gate and source_revision proposals, existing Auth and Storage.
-- Disabled until an independent source attestor and renderer are actually wired.
begin;
create table halaqati_report_v2_private.publication_rollout(
 singleton boolean primary key default true check(singleton),
 enabled boolean not null default false
);
insert into halaqati_report_v2_private.publication_rollout values(true,false);
create table halaqati_report_v2_private.published_artifact(
 artifact_id uuid primary key references halaqati_report_v2_private.archive_review_decision(artifact_id),
 scope_revision bigint not null,
 source_revision bigint not null check(source_revision>=1),
 artifact_hash text not null check(artifact_hash ~ '^[0-9a-f]{64}$'),
 proof_hash text not null check(proof_hash ~ '^[0-9a-f]{64}$'),
 object_name text not null unique,
 byte_count integer not null check(byte_count between 1 and 8388608),
 published_at timestamptz not null default clock_timestamp(),
 check(object_name=artifact_id::text||'/'||artifact_hash)
);
alter table halaqati_report_v2_private.publication_rollout enable row level security;
alter table halaqati_report_v2_private.published_artifact enable row level security;
revoke all on halaqati_report_v2_private.publication_rollout,halaqati_report_v2_private.published_artifact from public,anon,authenticated,service_role;
create trigger report_v2_publication_immutable before update or delete or truncate
 on halaqati_report_v2_private.published_artifact for each statement
 execute function halaqati_report_v2_private.reject_stage_mutation();
-- Private, non-Data-API schema. Narrow grants on functions only.
create schema halaqati_report_v2_publish_api;
revoke all on schema halaqati_report_v2_publish_api from public,anon,authenticated,service_role;
grant usage on schema halaqati_report_v2_publish_api to authenticated,service_role;

-- Internal server retrieves reviewed bytes. No client may supply bytes, object name or proof.
create function halaqati_report_v2_publish_api.claim(p_id uuid)
returns jsonb language sql stable security definer set search_path='' as $$
 select jsonb_build_object('artifactId',a.id,'objectName',a.id::text||'/'||a.artifact_hash,
 'sha256',a.artifact_hash,'byteCount',octet_length(a.artifact_bytes),'format',a.format,
 'scopeRevision',a.scope_revision::text,'sourceRevision',p.source_revision::text,'bytesHex',encode(a.artifact_bytes,'hex'))
 from halaqati_report_v2_private.staged_artifact a
 join halaqati_report_v2_private.archive_source_attestation p on p.artifact_id=a.id
 join halaqati_report_v2_private.archive_review_decision d on d.artifact_id=a.id
 join halaqati_report_v2_private.scope_revision r on r.singleton and r.revision=a.scope_revision
 join halaqati_report_v2_private.source_revision sr on sr.singleton and sr.revision=p.source_revision
 join halaqati_report_v2_private.publication_rollout e on e.singleton and e.enabled
 where a.id=p_id and p.verified_snapshot_hash=a.snapshot_hash and d.decision='review_accepted' and d.scope_revision=a.scope_revision
 and d.artifact_hash=a.artifact_hash and d.proof_hash=p.proof_hash
 and p.verified_at>=a.created_at and d.reviewed_at>=p.verified_at
 and a.artifact_hash=encode(sha256(a.artifact_bytes),'hex')
$$;
-- The trusted worker must download the object and verify its actual bytes before calling.
-- DB validates immutable identity, current revision, accepted proof and Storage metadata.
create function halaqati_report_v2_publish_api.commit_publication(p_id uuid,p_hash text,p_revision text,p_source_revision text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare rev bigint; source_rev bigint; item jsonb; existing halaqati_report_v2_private.published_artifact%rowtype;
begin
 select revision into strict rev from halaqati_report_v2_private.scope_revision where singleton for share;
 select revision into strict source_rev from halaqati_report_v2_private.source_revision where singleton for share;
 item:=halaqati_report_v2_publish_api.claim(p_id);
 if item is null or item->>'sha256' is distinct from p_hash or rev::text is distinct from p_revision
 or item->>'scopeRevision' is distinct from p_revision
 or item->>'sourceRevision' is distinct from p_source_revision or source_rev::text is distinct from p_source_revision
 or not exists(select 1 from storage.objects o join storage.buckets b on b.id=o.bucket_id
  where b.id='halaqati-report-v2-private' and b.public is false and o.name=item->>'objectName'
  and o.metadata->>'size'=item->>'byteCount')
 then raise exception 'publication gate denied' using errcode='42501'; end if;
 insert into halaqati_report_v2_private.published_artifact(artifact_id,scope_revision,source_revision,artifact_hash,proof_hash,object_name,byte_count)
 select p_id,rev,source_rev,p_hash,d.proof_hash,item->>'objectName',(item->>'byteCount')::int
 from halaqati_report_v2_private.archive_review_decision d where d.artifact_id=p_id
 on conflict(artifact_id) do nothing;
 select * into strict existing from halaqati_report_v2_private.published_artifact where artifact_id=p_id;
 if existing.scope_revision<>rev or existing.source_revision<>source_rev or existing.artifact_hash<>p_hash or existing.object_name<>item->>'objectName'
 then raise exception 'publication conflict' using errcode='55000'; end if;
 return jsonb_build_object('artifactId',p_id,'published',true);
end;
$$;
-- Initial conservative download policy: only original requester, with live Auth
-- session and current staff/circle authority. Reviewer and other accounts are not readers.
create function halaqati_report_v2_publish_api.authorize_download(p_id uuid)
returns jsonb language sql stable security definer set search_path='' as $$
 select jsonb_build_object('artifactId',a.id,'objectName',p.object_name,'sha256',p.artifact_hash,
 'byteCount',p.byte_count,'format',a.format,'scopeRevision',p.scope_revision::text)
 from halaqati_report_v2_private.published_artifact p
 join halaqati_report_v2_private.staged_artifact a on a.id=p.artifact_id
 join halaqati_report_v2_private.archive_review_decision d on d.artifact_id=p.artifact_id
 join halaqati_report_v2_private.archive_source_attestation v on v.artifact_id=p.artifact_id
 join halaqati_report_v2_private.scope_revision r on r.singleton and r.revision=p.scope_revision
 join halaqati_report_v2_private.publication_rollout e on e.singleton and e.enabled
 join public.halaqas h on h.id=a.circle_id and h.active
 where p.artifact_id=p_id and auth.uid()=a.account_id and auth.uid() is not null
 and exists(select 1 from auth.sessions s where s.id::text=auth.jwt()->>'session_id' and s.user_id=auth.uid()
 and (s.not_after is null or s.not_after>statement_timestamp()))
 and public."current_role"()::text in ('admin','supervisor','teacher')
 and public.can_manage_halaqa(a.circle_id) and public.assoc_ok(h.association_id)
 and d.decision='review_accepted' and d.scope_revision=p.scope_revision
 and d.artifact_hash=p.artifact_hash and v.proof_hash=p.proof_hash and d.proof_hash=p.proof_hash
 and a.artifact_hash=p.artifact_hash and a.scope_revision=p.scope_revision
 and v.source_revision=p.source_revision and v.verified_snapshot_hash=a.snapshot_hash
$$;
revoke all on function halaqati_report_v2_publish_api.claim(uuid),halaqati_report_v2_publish_api.commit_publication(uuid,text,text,text),halaqati_report_v2_publish_api.authorize_download(uuid) from public,anon,authenticated,service_role;
grant execute on function halaqati_report_v2_publish_api.claim(uuid),halaqati_report_v2_publish_api.commit_publication(uuid,text,text,text) to service_role;
grant execute on function halaqati_report_v2_publish_api.authorize_download(uuid) to authenticated;
-- Public entry points are invoker-only; no direct access to private tables.
create function public.report_v2_publication_claim(p_id uuid) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_report_v2_publish_api.claim(p_id)$$;
create function public.report_v2_publication_commit(p_id uuid,p_hash text,p_revision text,p_source_revision text) returns jsonb language sql security invoker set search_path='' as $$select halaqati_report_v2_publish_api.commit_publication(p_id,p_hash,p_revision,p_source_revision)$$;
create function public.report_v2_download_authorize(p_id uuid) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_report_v2_publish_api.authorize_download(p_id)$$;
revoke all on function public.report_v2_publication_claim(uuid),public.report_v2_publication_commit(uuid,text,text,text),public.report_v2_download_authorize(uuid) from public,anon,authenticated,service_role;
grant execute on function public.report_v2_publication_claim(uuid),public.report_v2_publication_commit(uuid,text,text,text) to service_role;
grant execute on function public.report_v2_download_authorize(uuid) to authenticated;
-- List the newest 100 authorized historical files. No storage path or source data exposed.
create function halaqati_report_v2_publish_api.list_archive(p_circle uuid)
returns jsonb language sql stable security definer set search_path='' as $$
 select coalesce(jsonb_agg(jsonb_build_object('artifactId',x.artifact_id,'circleId',p_circle,
 'format',x.format,'sha256',x.artifact_hash,'byteCount',x.byte_count,'publishedAt',x.published_at)
 order by x.published_at desc,x.artifact_id desc),'[]'::jsonb)
 from (
  select p.artifact_id,a.format,p.artifact_hash,p.byte_count,p.published_at
  from halaqati_report_v2_private.published_artifact p
  join halaqati_report_v2_private.staged_artifact a on a.id=p.artifact_id
  where a.account_id=auth.uid() and a.circle_id=p_circle
  and halaqati_report_v2_publish_api.authorize_download(p.artifact_id) is not null
  order by p.published_at desc,p.artifact_id desc limit 100
 ) x
$$;
revoke all on function halaqati_report_v2_publish_api.list_archive(uuid) from public,anon,authenticated,service_role;
grant execute on function halaqati_report_v2_publish_api.list_archive(uuid) to authenticated;
create function public.report_v2_archive_list(p_circle uuid)
returns jsonb language sql stable security invoker set search_path='' as $$
 select halaqati_report_v2_publish_api.list_archive(p_circle)
$$;
revoke all on function public.report_v2_archive_list(uuid) from public,anon,authenticated,service_role;
grant execute on function public.report_v2_archive_list(uuid) to authenticated;
commit;
