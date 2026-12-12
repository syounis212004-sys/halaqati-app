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
