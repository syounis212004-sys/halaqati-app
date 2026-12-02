-- REVIEW/STAGING ONLY; apply with v2 privacy after client compatibility validation.
-- Old administrator consent flags are not proof that the phone owner consented.
begin;
create or replace function public.rc46_set_donor_contact(p_student uuid,p_allowed boolean) returns boolean
language plpgsql security invoker set search_path='' as $$
begin raise exception 'Only the guardian can grant or withdraw phone sharing in v2' using errcode='42501'; end $$;
revoke all on function public.rc46_set_donor_contact(uuid,boolean) from public,anon,authenticated;
-- Preserve legacy JSON contract, not legacy contact exposure or implicit donor scope.
create or replace function public.rc46_awards_payload(p_month date,p_scope text,p_private boolean) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare m date:=date_trunc('month',p_month)::date; sc text:=case when p_scope='category' then 'category' else 'halaqa' end;
 actor_role text; result jsonb;
begin
 select role::text into actor_role from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved';
 if p_private is null or (p_private and actor_role is distinct from 'admin') or (not p_private and actor_role not in ('admin','observer')) or actor_role is null then raise exception 'not allowed' using errcode='42501'; end if;
 if not p_private and not exists(select 1 from public.monthly_award_months where month=m and status='approved') then raise exception 'month not approved' using errcode='42501'; end if;
 with base as (
 select a.*,s.full_name,h.name halaqa_name,c.name category_name,case when sc='halaqa' then a.halaqa_id end gh
 from public.monthly_awards a join public.students s on s.id=a.student_id
 join public.halaqas h on h.id=a.halaqa_id and h.halaqa_type='regular'
 left join public.student_categories c on c.id=a.category_id
 where a.month=m and a.scope=sc and a.track='general_hifz'
 and (actor_role='admin' and halaqati_awards_private.admin_scope(a.halaqa_id)
 or actor_role='observer' and halaqati_awards_private.scope_role(a.halaqa_id)='donor')
 ), groups as (select distinct gh,category_id from base)
 select jsonb_build_object('month',m,'scope',sc,'status',(select status from public.monthly_award_months where month=m),
 'groups',coalesce((select jsonb_agg(jsonb_build_object(
 'halaqa_id',g.gh,'halaqa_name',(select max(b.halaqa_name) from base b where b.gh is not distinct from g.gh and b.category_id is not distinct from g.category_id and sc='halaqa'),
 'category_id',g.category_id,'category_name',coalesce((select max(b.category_name) from base b where b.category_id is not distinct from g.category_id),'غير مصنف'),
 'students',(select count(*) from base b where b.gh is not distinct from g.gh and b.category_id is not distinct from g.category_id),
 'winners',coalesce((select jsonb_agg(jsonb_build_object(
 'award_id',w.id,'student_id',w.student_id,'name',w.full_name,'rank',w.rank,'score',w.total_score,
 'hifz_pct',case when p_private then w.hifz_pct end,'sard_pct',case when p_private then w.sard_pct end,
 'attendance_pct',case when p_private then w.attendance_pct end,'behavior',case when p_private then w.behavior_score end,
 'quality',case when p_private then w.quality_score end,'pages',case when p_private then w.pages end,'halaqa_name',w.halaqa_name,
 'contact_allowed',false,'phone',null) order by w.rank)
 from base w where w.gh is not distinct from g.gh and w.category_id is not distinct from g.category_id and w.rank is not null),'[]'::jsonb),
 'best_miss',case when p_private then (select jsonb_build_object('name',x.full_name,'score',x.total_score,'reason',x.reason)
 from base x where x.gh is not distinct from g.gh and x.category_id is not distinct from g.category_id and x.rank is null order by x.total_score desc nulls last limit 1) end)
 order by g.gh,g.category_id) from groups g),'[]'::jsonb),'tathbit','[]'::jsonb) into result;
 return result;
end $$;
revoke all on function public.rc46_awards_payload(date,text,boolean) from public,anon,authenticated;
-- Retain owner-only legacy mutation compatibility and protect global historic months.
-- The existing automatic job can still invoke its old implementation through the
-- cron endpoint, which is no longer executable by signed-in clients.
alter function public.rc46_compute_awards(date) rename to rc46_compute_awards_legacy_internal;
alter function public.rc46_approve_awards(date) rename to rc46_approve_awards_legacy_internal;
alter function public.rc46_exclude_award(date,uuid,text) rename to rc46_exclude_award_legacy_internal;
revoke all on function public.rc46_compute_awards_legacy_internal(date),public.rc46_approve_awards_legacy_internal(date),public.rc46_exclude_award_legacy_internal(date,uuid,text) from public,anon,authenticated;
create function public.rc46_compute_awards(p_month date default date_trunc('month',current_date-interval '1 day')::date) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||date_trunc('month',p_month)::date::text,0));
 if exists(select 1 from halaqati_awards_private.runs where month=date_trunc('month',p_month)::date) then raise exception 'v2 month cannot be recomputed with legacy rules' using errcode='55000'; end if;
 return public.rc46_compute_awards_legacy_internal(p_month);
end $$;
create function public.rc46_approve_awards(p_month date) returns boolean
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||date_trunc('month',p_month)::date::text,0));
 if exists(select 1 from halaqati_awards_private.runs where month=date_trunc('month',p_month)::date) then raise exception 'v2 month cannot be approved with legacy rules' using errcode='55000'; end if;
 return public.rc46_approve_awards_legacy_internal(p_month);
end $$;
create function public.rc46_exclude_award(p_month date,p_student uuid,p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||date_trunc('month',p_month)::date::text,0));
 if exists(select 1 from halaqati_awards_private.runs where month=date_trunc('month',p_month)::date) or exists(select 1 from public.monthly_award_months where month=date_trunc('month',p_month)::date and status='approved') then raise exception 'historical or v2 month protected' using errcode='55000'; end if;
 return public.rc46_exclude_award_legacy_internal(p_month,p_student,p_reason);
end $$;
revoke all on function public.rc46_compute_awards(date),public.rc46_approve_awards(date),public.rc46_exclude_award(date,uuid,text) from public,anon,authenticated;
grant execute on function public.rc46_compute_awards(date),public.rc46_approve_awards(date),public.rc46_exclude_award(date,uuid,text) to authenticated;
create or replace function public.rc46_cron_compute() returns jsonb
language plpgsql security definer set search_path='' as $$
declare m date:=date_trunc('month',current_date-interval '1 day')::date;
begin
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 if exists(select 1 from halaqati_awards_private.runs where month=m) or exists(select 1 from public.monthly_award_months where month=m and status='approved') then return jsonb_build_object('skipped',true,'month',m); end if;
 return public.rc46_compute_awards_legacy_internal(m);
end $$;
revoke all on function public.rc46_cron_compute() from public,anon,authenticated;
commit;
