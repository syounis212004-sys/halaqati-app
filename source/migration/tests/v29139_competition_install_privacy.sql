\set ON_ERROR_STOP on
do $$ begin if current_database()<>'competition_fixture' then raise exception 'Fixture only'; end if; end $$;
-- Existing lifecycle tests issue the rank certificate and link this guardian.
select set_config('test.linked_cert',(select certificate_id::text from competition_v2_private.certificate_links where contest_id=current_setting('test.result_c')::uuid and result_version=2 and kind='rank'),false);
update competition_v2_private.rules set show_rank_to_guardian=false where contest_id=current_setting('test.result_c')::uuid;
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000005',false);
set role authenticated;
do $$ begin
 if exists(select 1 from public.certificates where id=current_setting('test.linked_cert')::uuid) or exists(select 1 from public.certificate_revisions where certificate_id=current_setting('test.linked_cert')::uuid) then raise exception 'Generic certificate API bypassed hidden rank'; end if;
end $$;
reset role;
update competition_v2_private.rules set show_rank_to_guardian=true where contest_id=current_setting('test.result_c')::uuid;
set role authenticated;
do $$ begin
 if not exists(select 1 from public.certificates where id=current_setting('test.linked_cert')::uuid) then raise exception 'Allowed guardian lost certificate'; end if;
 if exists(select 1 from public.notifications where source_key like 'contest_v2:%' and recipient_id<>auth.uid()) then raise exception 'Foreign competition notice visible via generic table'; end if;
end $$;
reset role;
do $$ begin
 begin
 update public.certificates set revision_count=revision_count+1 where id=current_setting('test.linked_cert')::uuid;
 raise exception 'Linked certificate revision mutable';
 exception when object_not_in_prerequisite_state then null; end;
end $$;
select 'exact installer legacy API rank/privacy and immutable certificate guard passed' as result;

-- Reopening suspends certificate visibility; supersession must not allow old certificates back.
begin;
update competition_v2_private.contests set run_status='in_review' where id=current_setting('test.result_c')::uuid;
set role authenticated;
do $$ begin
 if exists(select 1 from public.certificates where id=current_setting('test.linked_cert')::uuid)
 or exists(select 1 from public.certificate_revisions where certificate_id=current_setting('test.linked_cert')::uuid)
 or public.contest_v2_certificate(current_setting('test.result_c')::uuid,'40000000-0000-0000-0000-000000000002')->>'available' is distinct from 'false'
 then raise exception 'Reopened competition certificate remained visible'; end if;
end $$;
reset role;
rollback;
begin;
update competition_v2_private.contests set result_version=1 where id=current_setting('test.result_c')::uuid;
update competition_v2_private.result_versions set superseded_at=now() where contest_id=current_setting('test.result_c')::uuid and version=2;
set role authenticated;
do $$ begin
 if exists(select 1 from public.certificates where id=current_setting('test.linked_cert')::uuid)
 or exists(select 1 from public.certificate_revisions where certificate_id=current_setting('test.linked_cert')::uuid)
 then raise exception 'Superseded certificate visible'; end if;
end $$;
reset role;
rollback;
do $$ begin
 begin
  update public.certificates set title='Unauthorized change' where id=current_setting('test.linked_cert')::uuid;
  raise exception 'Linked certificate title mutable';
 exception when object_not_in_prerequisite_state then null; end;
 begin
  update public.certificates set snapshot='{}' where id=current_setting('test.linked_cert')::uuid;
  raise exception 'Linked certificate snapshot mutable';
 exception when object_not_in_prerequisite_state then null; end;
end $$;
select 'reopen, superseded visibility and frozen certificate content passed' as result;


-- Legacy SECURITY DEFINER issue RPCs must never act as a second read API for a linked issued award.
select set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000001',false);
set role authenticated;
do $$ declare cid uuid:=current_setting('test.linked_cert')::uuid; begin
 begin
  perform public.rc121_issue_certificate(cid,current_date);
  raise exception 'Legacy RC121 issue returned linked certificate';
 exception when object_not_in_prerequisite_state then null; end;
 begin
  perform public.rc24_issue_certificate(cid,'rank',current_date,'{}');
  raise exception 'Legacy RC24 issue returned linked certificate';
 exception when object_not_in_prerequisite_state then null; end;
 begin
  perform public.rc24_void_certificate(cid,'Cannot void a current award');
  raise exception 'Current competition certificate was voided';
 exception when object_not_in_prerequisite_state then null; end;
end $$;
reset role;
begin;
update competition_v2_private.result_versions set superseded_at=now() where contest_id=current_setting('test.result_c')::uuid and version=2;
update competition_v2_private.contests set result_version=1 where id=current_setting('test.result_c')::uuid;
set role authenticated;
do $$ declare x jsonb; cid uuid:=current_setting('test.linked_cert')::uuid; begin
 x:=public.rc24_void_certificate(cid,'Result version was superseded');
 if x->>'status' is distinct from 'voided' or x->>'void_reason' is distinct from 'Result version was superseded' then raise exception 'Owner could not void superseded award'; end if;
end $$;
reset role;
rollback;
select 'legacy issue bypass denied and superseded owner void passed' as result;
