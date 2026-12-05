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
