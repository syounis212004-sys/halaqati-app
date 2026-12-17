\set ON_ERROR_STOP on
-- Disposable PG17 only. Reuse existing security rehearsal, including moved primary
-- and completed secondary membership. The baseline must describe present state only.
\ir report_v2_scope_rehearsal.sql
alter table public.students add column track_code text;
alter table public.students add column fixture_unrelated text;

do $red$ begin
 if to_regnamespace('halaqati_report_v2_private') is not null then
  raise exception 'unexpected preexisting observation ledger';
 end if;
end $red$;
\ir ../proposals/report_v2_forward_membership_observation.sql

do $baseline$
declare t timestamptz; b bigint;
begin
 select installed_at,revision into strict t,b from halaqati_report_v2_private.scope_revision where singleton;
 if b<>1 or not exists(select 1 from halaqati_report_v2_private.primary_membership_observation
 where student_id=fixture_id(21) and event_kind='baseline' and observed_at=t and
 current_halaqa_id=fixture_id(13) and previous_halaqa_id is null) then raise exception 'wrong current baseline'; end if;
 if exists(select 1 from halaqati_report_v2_private.primary_membership_observation where observed_at<t or event_kind<>'baseline')
 then raise exception 'fabricated pre-install history'; end if;
 if (select count(*) from halaqati_report_v2_private.primary_membership_observation)<>(select count(*) from public.students)
 then raise exception 'baseline mismatch'; end if;
 if has_schema_privilege('authenticated','halaqati_report_v2_private','USAGE') or
 has_schema_privilege('anon','halaqati_report_v2_private','USAGE') or
 has_table_privilege('authenticated','halaqati_report_v2_private.primary_membership_observation','SELECT') or
 has_function_privilege('authenticated','halaqati_report_v2_private.observe_primary_membership()','EXECUTE')
 then raise exception 'private history leaked'; end if;
end $baseline$;
-- Both tenant isolation and write paths continue using existing policies.
do $changes$
declare n bigint; rev bigint;
begin
 select count(*) into n from halaqati_report_v2_private.primary_membership_observation;
 select revision into rev from halaqati_report_v2_private.scope_revision;
 update public.students set fixture_unrelated='not history' where id=fixture_id(21);
 if (select count(*) from halaqati_report_v2_private.primary_membership_observation)<>n then raise exception 'unrelated field captured'; end if;
 update public.students set halaqa_id=fixture_id(11),track_code='fixture-track' where id=fixture_id(21);
 if not exists(select 1 from halaqati_report_v2_private.primary_membership_observation
 where student_id=fixture_id(21) and event_kind='change' and previous_halaqa_id=fixture_id(13)
 and current_halaqa_id=fixture_id(11) and current_track='fixture-track') then raise exception 'transfer not captured'; end if;
 if (select revision from halaqati_report_v2_private.scope_revision)<>rev+2 then raise exception 'revision not invalidated'; end if;
 -- Subtransaction rollback must roll back both revision and observation.
 select count(*) into n from halaqati_report_v2_private.primary_membership_observation;
 select revision into rev from halaqati_report_v2_private.scope_revision;
 begin
   update public.students set track_code='rolled-back' where id=fixture_id(21);
   raise exception using errcode='P0002',message='fixture rollback';
 exception when no_data_found then null;
 end;
 if (select revision from halaqati_report_v2_private.scope_revision)<>rev or
 (select count(*) from halaqati_report_v2_private.primary_membership_observation)<>n
 then raise exception 'rollback not atomic'; end if;
 insert into public.students(id,halaqa_id,track_code) values(fixture_id(61),fixture_id(11),'fixture');
 delete from public.students where id=fixture_id(61);
 if (select count(*) from halaqati_report_v2_private.primary_membership_observation where student_id=fixture_id(61) and event_kind in ('insert','delete'))<>2
 then raise exception 'enrollment/deletion not captured'; end if;
 select revision into rev from halaqati_report_v2_private.scope_revision;
 delete from public.halaqa_teachers where teacher_id=fixture_id(8);
 update public.profiles set frozen=true where id=fixture_id(7);
 delete from public.student_guardians where guardian_id=fixture_id(5);
 if (select revision from halaqati_report_v2_private.scope_revision)<>rev+3 then raise exception 'scope revision missed changes'; end if;
end $changes$;

set role authenticated;
do $denied$ begin
 perform set_config('fixture.actor',fixture_id(7)::text,true);
 begin
  execute 'select * from halaqati_report_v2_private.primary_membership_observation';
  raise exception 'direct ledger read accepted';
 exception when insufficient_privilege then null; end;
 if public.report_v2_session_evidence_candidate(fixture_id(11),'2026-11-01','2026-11-30')->>'status' is distinct from 'denied'
 then raise exception 'frozen supervisor access regressed'; end if;
end $denied$;
reset role;
select 'PASS forward observation baseline, transfer/track, insert/delete, rollback, revision invalidation and private ACL';

-- Rehearse private artifact staging, integrity and revocation. Never official.
\ir ../proposals/report_v2_server_archive_stage.sql
do $archive$
declare rev bigint; aid uuid; payload bytea:=convert_to('synthetic draft bytes','UTF8');
 h text:=repeat('a',64); digest text; acct uuid:=fixture_id(1); circle uuid:=fixture_id(11);
begin
 select revision into strict rev from halaqati_report_v2_private.scope_revision where singleton;
 digest:=encode(sha256(payload),'hex');
 aid:=halaqati_report_v2_private.stage_artifact(acct,circle,rev,h,h,h,h,'pdf',digest,payload);
 if halaqati_report_v2_private.read_stage(aid,acct,circle,h,rev) is distinct from payload
 or halaqati_report_v2_private.read_stage(aid,fixture_id(2),circle,h,rev) is not null
 or halaqati_report_v2_private.read_stage(aid,acct,fixture_id(13),h,rev) is not null
 or halaqati_report_v2_private.read_stage(aid,acct,circle,repeat('b',64),rev) is not null
 then raise exception 'archive binding failed'; end if;
 begin
  perform halaqati_report_v2_private.stage_artifact(acct,circle,rev,h,h,h,h,'pdf',repeat('0',64),payload);
  raise exception 'tampered artifact accepted';
 exception when check_violation then null; end;
 begin
  update halaqati_report_v2_private.staged_artifact set artifact_bytes=payload where id=aid;
  raise exception 'archive mutation accepted';
 exception when object_not_in_prerequisite_state then null; end;
 if has_table_privilege('authenticated','halaqati_report_v2_private.staged_artifact','SELECT')
 or has_function_privilege('anon','halaqati_report_v2_private.read_stage(uuid,uuid,uuid,text,bigint)','EXECUTE')
 or has_function_privilege('authenticated','halaqati_report_v2_private.stage_artifact(uuid,uuid,bigint,text,text,text,text,text,text,bytea)','EXECUTE')
 then raise exception 'archive private ACL failed'; end if;
 update public.students set track_code='archive-revision-change' where id=fixture_id(21);
 if halaqati_report_v2_private.read_stage(aid,acct,circle,h,rev) is not null then raise exception 'stale archive read'; end if;
 begin
  perform halaqati_report_v2_private.stage_artifact(acct,circle,rev,h,h,h,h,'pdf',digest,payload);
  raise exception 'stale stage accepted';
 exception when object_not_in_prerequisite_state then null; end;
end $archive$;
select 'PASS internal archive stage integrity, immutable bytes, binding, ACL and scope invalidation';

-- Effective-time evidence is separate from system observation and obligation.
\ir ../proposals/report_v2_effective_membership_evidence.sql
do $valid_time$
declare student uuid:=fixture_id(21); h uuid:=fixture_id(11); h2 uuid:=fixture_id(13); reviewer uuid:=fixture_id(1);
 x jsonb; item uuid;
begin
 x:=halaqati_report_v2_private.effective_primary_at(student,'2026-11-01');
 if x is distinct from '{"state":"unknown","attendanceObligation":"unknown","official":false}'::jsonb
 then raise exception 'system observation was incorrectly treated as historical evidence'; end if;
 insert into halaqati_report_v2_private.effective_primary_membership(student_id,circle_id,effective_period,evidence_kind,evidence_hash,reviewed_by)
 values(student,h,daterange('2026-11-01','2026-12-01','[)'),'verified_historical_roster',repeat('a',64),reviewer)
 returning id into item;
 insert into halaqati_report_v2_private.effective_primary_membership(student_id,circle_id,effective_period,evidence_kind,evidence_hash,reviewed_by)
 values(student,h2,daterange('2026-12-01','2027-01-01','[)'),'documented_transfer',repeat('b',64),reviewer);
 if halaqati_report_v2_private.effective_primary_at(student,'2026-11-30')->>'circleId' is distinct from h::text
 or halaqati_report_v2_private.effective_primary_at(student,'2026-12-01')->>'circleId' is distinct from h2::text
 or halaqati_report_v2_private.effective_primary_at(student,'2026-10-31')->>'state' is distinct from 'unknown'
 or halaqati_report_v2_private.effective_primary_at(student,'2027-01-01')->>'state' is distinct from 'unknown'
 or halaqati_report_v2_private.effective_primary_at(student,'2026-12-01')->>'attendanceObligation' is distinct from 'unknown'
 or halaqati_report_v2_private.effective_primary_at(student,'2026-12-01')->>'official' is distinct from 'false'
 then raise exception 'as-of boundaries or historical semantics wrong'; end if;
 begin
  insert into halaqati_report_v2_private.effective_primary_membership(student_id,circle_id,effective_period,evidence_kind,evidence_hash,reviewed_by)
  values(student,h2,daterange('2026-11-15','2026-12-05','[)'),'documented_transfer',repeat('c',64),reviewer);
  raise exception 'overlapping primary evidence accepted';
 exception when exclusion_violation then null; end;
 begin
  insert into halaqati_report_v2_private.effective_primary_membership(student_id,circle_id,effective_period,evidence_kind,evidence_hash,reviewed_by)
  values(student,h,daterange('2027-01-01',null,'[)'),'documented_enrollment',repeat('d',64),reviewer);
  raise exception 'unbounded coverage accepted';
 exception when check_violation then null; end;
 begin
  update halaqati_report_v2_private.effective_primary_membership set circle_id=h2 where id=item;
  raise exception 'history silently rewritten';
 exception when object_not_in_prerequisite_state then null; end;
 if has_table_privilege('authenticated','halaqati_report_v2_private.effective_primary_membership','SELECT')
 or has_function_privilege('anon','halaqati_report_v2_private.effective_primary_at(uuid,date)','EXECUTE')
 or has_function_privilege('authenticated','halaqati_report_v2_private.effective_primary_at(uuid,date)','EXECUTE')
 then raise exception 'private historical evidence leaked'; end if;
end $valid_time$;
select 'PASS effective membership evidence, non-overlap, exact boundaries, unknown gaps, no obligation inference and private ACL';

-- Private review state is deliberately not a publication receipt.
\ir ../proposals/report_v2_archive_review_gate.sql
-- Reactivate the assigned supervisor after the prior frozen-account regression.
update public.profiles set frozen=false where id=fixture_id(7);
do $review$
declare rev bigint; aid uuid; payload bytea:=convert_to('synthetic review artifact','UTF8');
 h text:=repeat('a',64); digest text; owner_actor uuid:=fixture_id(1); author uuid:=fixture_id(3); circle uuid:=fixture_id(11);
 b jsonb;
begin
 select revision into strict rev from halaqati_report_v2_private.scope_revision where singleton;
 digest:=encode(sha256(payload),'hex');
 aid:=halaqati_report_v2_private.stage_artifact(author,circle,rev,h,h,h,h,'pdf',digest,payload);
 perform set_config('fixture.actor',owner_actor::text,true);
 begin
  perform halaqati_report_v2_private.review_staged_artifact(aid,'review_accepted','verified',digest);
  raise exception 'missing source proof accepted';
 exception when object_not_in_prerequisite_state then null; end;
 begin
  insert into halaqati_report_v2_private.archive_source_attestation(artifact_id,verifier_id,proof_hash,source_complete,obligations_proven,metrics_proven,trusted_render_proven,proof_origin)
  values(aid,'fixture-verifier',h,true,false,true,true,'independent_server_verifier');
  raise exception 'incomplete proof accepted';
 exception when check_violation then null; end;
 -- ONLY a synthetic test verifier creates this proof. No production verifier is wired.
 insert into halaqati_report_v2_private.archive_source_attestation(artifact_id,verifier_id,proof_hash,source_complete,obligations_proven,metrics_proven,trusted_render_proven,proof_origin)
 values(aid,'fixture-verifier',h,true,true,true,true,'independent_server_verifier');
 perform set_config('fixture.actor',fixture_id(4)::text,true);
 begin
  perform halaqati_report_v2_private.review_staged_artifact(aid,'review_accepted','verified',digest);
  raise exception 'unauthorized review accepted';
 exception when insufficient_privilege then null; end;
 perform set_config('fixture.actor',fixture_id(7)::text,true);
 if not public.can_manage_halaqa(circle) then raise exception 'expected assigned supervisor'; end if;
 begin
  perform halaqati_report_v2_private.review_staged_artifact(aid,'review_accepted','verified',digest);
  raise exception 'assigned supervisor accepted as reviewer';
 exception when insufficient_privilege then null; end;
 perform set_config('fixture.actor',owner_actor::text,true);
 declare own_id uuid;
 begin
  own_id:=halaqati_report_v2_private.stage_artifact(owner_actor,circle,rev,h,h,h,h,'pdf',digest,payload);
  insert into halaqati_report_v2_private.archive_source_attestation(artifact_id,verifier_id,proof_hash,source_complete,obligations_proven,metrics_proven,trusted_render_proven,proof_origin)
  values(own_id,'fixture-verifier',h,true,true,true,true,'independent_server_verifier');
  perform halaqati_report_v2_private.review_staged_artifact(own_id,'review_accepted','verified',digest);
  raise exception 'administrator reviewed own report';
 exception when insufficient_privilege then null; end;
 begin
  perform halaqati_report_v2_private.review_staged_artifact(aid,'review_accepted','verified',repeat('0',64));
  raise exception 'wrong artifact hash accepted';
 exception when insufficient_privilege then null; end;
 b:=halaqati_report_v2_private.review_staged_artifact(aid,'review_accepted','verified',digest);
 if b is distinct from '{"status":"review_accepted","official":false,"published":false}'::jsonb
 then raise exception 'review is not publication'; end if;
 begin
  perform halaqati_report_v2_private.review_staged_artifact(aid,'review_rejected','scope_mismatch',digest);
  raise exception 'review replay accepted';
 exception when unique_violation then null; end;
 begin
  update halaqati_report_v2_private.archive_review_decision set decision='review_rejected' where artifact_id=aid;
  raise exception 'decision rewritten';
 exception when object_not_in_prerequisite_state then null; end;
 if has_table_privilege('authenticated','halaqati_report_v2_private.archive_source_attestation','INSERT')
 or has_table_privilege('authenticated','halaqati_report_v2_private.archive_review_decision','SELECT')
 or has_function_privilege('authenticated','halaqati_report_v2_private.review_staged_artifact(uuid,text,text,text)','EXECUTE')
 then raise exception 'client review access leaked'; end if;
 perform set_config('fixture.actor','',true);
end $review$;
update public.profiles set frozen=true where id=fixture_id(7);
select 'PASS private review gate, missing/incomplete proof denial, role/hash binding, replay/immutability, not published';
