\set ON_ERROR_STOP on
\ir monthly_awards_v2_preview.sql
alter table public.profiles add column full_name text;
update public.profiles set full_name=role,phone=case when role='guardian' then 'fixture-number' end;
create table public.notifications(recipient_id uuid,sender_id uuid,halaqa_id uuid,student_id uuid,kind text,title text,body text,source_key text,deep_link text,unique(recipient_id,source_key));
create table public.monthly_awards(id uuid,month date,scope text,halaqa_id uuid,category_id uuid,student_id uuid,track text,rank int,total_score numeric,hifz_pct numeric,sard_pct numeric,attendance_pct numeric,behavior_score numeric,quality_score numeric,pages numeric,reason text);
create function public.rc46_set_donor_contact(p_student uuid,p_allowed boolean) returns boolean language sql as $$select true$$;
create function public.rc46_awards_payload(p_month date,p_scope text,p_private boolean) returns jsonb language sql as $$select '{}'::jsonb$$;
create function public.rc46_compute_awards(p_month date) returns jsonb language sql as $$select '{}'::jsonb$$;
create function public.rc46_approve_awards(p_month date) returns boolean language sql as $$select true$$;
create function public.rc46_exclude_award(p_month date,p_student uuid,p_reason text) returns jsonb language sql as $$select '{}'::jsonb$$;
create function public.rc46_cron_compute() returns jsonb language sql as $$select '{}'::jsonb$$;
\ir ../proposals/monthly_awards_v2_operations.sql
\ir ../proposals/monthly_awards_v2_legacy_privacy.sql
insert into public.student_categories values ('00000000-0000-4000-8000-000000000061','الفئة','00000000-0000-4000-8000-000000000011');
-- Fixture only: set the category on preexisting v2 approved and draft results.
update halaqati_awards_private.results set category_id='00000000-0000-4000-8000-000000000061',category_name='الفئة' where student_id='00000000-0000-4000-8000-000000000021';
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000001',false);
do $owner$
declare m date:=(date_trunc('month',current_date)-interval '1 month')::date;
 h uuid:='00000000-0000-4000-8000-000000000011'; p jsonb; run bigint;
begin
 if jsonb_array_length(public.rc_awards_v2_inbox(m,h,'general_hifz'))<>1 then raise exception 'missing review suggestion'; end if;
 p:=public.rc_awards_v2_month_review(m,null,null);
 if jsonb_array_length(p->'scopes')<>1 then raise exception 'missing scope to review'; end if;
 begin perform public.rc_awards_v2_month_review(m,array[999999::bigint],'reviewed'); raise exception 'stale batch accepted'; exception when serialization_failure then null; end;
 run:=(p->'scopes'->0->>'id')::bigint;
 perform public.rc_awards_v2_notifications(h,true,false);
 p:=public.rc_awards_v2_month_review(m,array[run],'reviewed all calculated scopes');
 if (p->>'approved')::int<>1 then raise exception 'batch failed'; end if;
 perform public.rc_awards_v2_map_category('00000000-0000-4000-8000-000000000061','common-A');
 p:=public.rc_awards_v2_global(m,'general_hifz',null,'compute');
 if jsonb_array_length(p->'rows')<>1 or p->'rows'->0->>'category'<>'common-A' then raise exception 'global ranking failed: %',p; end if;
 p:=public.rc_awards_v2_global(m,'general_hifz',(p->>'id')::bigint,'approve');
 if p->>'status'<>'approved' then raise exception 'global approval failed'; end if;
 begin perform public.rc46_compute_awards(m); raise exception 'legacy overwrote v2 month'; exception when object_not_in_prerequisite_state then null; end;
 begin perform public.rc_awards_v2_contact_consent('00000000-0000-4000-8000-000000000021',h,'00000000-0000-4000-8000-000000000006',true); raise exception 'admin consent accepted'; exception when insufficient_privilege then null; end;
end $owner$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000005',false);
do $guardian$
declare s uuid:='00000000-0000-4000-8000-000000000021'; h uuid:='00000000-0000-4000-8000-000000000011'; d uuid:='00000000-0000-4000-8000-000000000006'; p jsonb;
begin
 p:=public.rc_awards_v2_contact_options(s,h);
 if jsonb_array_length(p)<>1 or (p->0->>'allowed')::boolean then raise exception 'unconsented phone option'; end if;
 perform public.rc_awards_v2_contact_consent(s,h,d,true);
 if not (public.rc_awards_v2_contact_options(s,h)->0->>'allowed')::boolean then raise exception 'consent missing'; end if;
end $guardian$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000006',false);
do $donor$
declare p jsonb;
begin
 p:=public.rc_awards_v2_contact_read('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011',(date_trunc('month',current_date)-interval '1 month')::date,'general_hifz');
 if jsonb_array_length(p)<>1 or p->0->>'phone'<>'fixture-number' then raise exception 'consented contact missing'; end if;
end $donor$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000005',false);
select public.rc_awards_v2_contact_consent('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011','00000000-0000-4000-8000-000000000006',false);
select set_config('fixture.actor','00000000-0000-4000-8000-000000000006',false);
do $revoked$ begin
 if jsonb_array_length(public.rc_awards_v2_contact_read('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011',(date_trunc('month',current_date)-interval '1 month')::date,'general_hifz'))<>0 then raise exception 'revoked phone leaked'; end if;
end $revoked$;
reset role;
do $acl$ begin
 if (select count(*) from public.notifications)<>1 or exists(select 1 from public.notifications where recipient_id<>'00000000-0000-4000-8000-000000000005') then raise exception 'notification preferences failed'; end if;
 if has_function_privilege('authenticated','public.rc46_set_donor_contact(uuid,boolean)','EXECUTE') or has_function_privilege('authenticated','public.rc46_cron_compute()','EXECUTE') or has_table_privilege('authenticated','halaqati_awards_private.contact_consents','SELECT') or has_function_privilege('anon','public.rc_awards_v2_contact_read(uuid,uuid,date,text)','EXECUTE') then raise exception 'contact ACL regression'; end if;
end $acl$;
