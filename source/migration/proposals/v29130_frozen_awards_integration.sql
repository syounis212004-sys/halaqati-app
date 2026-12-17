-- REVIEW ONLY. Depends on v29130_month_invariants.sql and verified archive recovery.
-- Preserve RPC signature and ACL. Historical verified evidence wins; duplicate
-- verified evidence produces NULL, never an arbitrary phase or default zero.
CREATE OR REPLACE FUNCTION halaqati_awards_private.frozen_phase_percent(s uuid, h uuid, m date, k text)
 RETURNS numeric
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 with candidate as (
  select coalesce(ps.frozen_target_pages,ps.target_pages_override,ph.target_pages) target,
   ps.frozen_completed_pages done,ps.frozen_target_pages frozen_target,ps.status,
   coalesce(ps.start_date_override,ph.start_date) starts,coalesce(ps.end_date_override,ph.end_date) ends,
   sp.id plan_id,ph.id phase_id
  from public.smart_plans sp join public.smart_plan_phases ph on ph.plan_id=sp.id
  left join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=s
  where sp.student_id=s and (sp.halaqa_id=h or sp.halaqa_id is null)
   and sp.scope_type='student' and sp.plan_type='hifz' and coalesce(sp.legacy,false)=false and ph.phase_type=k
   and coalesce(sp.period_month,date_trunc('month',sp.start_date)::date)=m
   and date_trunc('month',sp.start_date)::date=m
   and (m<date_trunc('month',timezone('Asia/Gaza',now()))::date or ph.status<>'archived')
   and coalesce(ps.start_date_override,ph.start_date)<(m+interval '1 month')::date
   and coalesce(ps.end_date_override,ph.end_date)>=m
 )
 select case when exists(select 1 from public.smart_plan_month_archives ar
 where ar.student_id=s and ar.halaqa_id=h and ar.period_month=m and ar.plan_type='hifz'
 and ar.snapshot->>'verification'='v29130_verified')
 then halaqati_awards_private.v29130_archive_percent(s,h,m,k)
 when (select count(*) from candidate)=1 then (
 select case when target>0 and starts>=m and ends<(m+interval '1 month')::date then
  case when status='completed' and done is not null and frozen_target>0 then done*100/target
   when status in ('active','not_started') then halaqati_awards_private.covered_lines(s,h,plan_id,phase_id,k,starts,ends)*100/target end end
 from candidate) end
$function$;
CREATE OR REPLACE FUNCTION halaqati_awards_private.frozen_tathbit_percent(s uuid, h uuid, m date)
 RETURNS numeric
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 with candidate as (select * from public.smart_plans where student_id=s and (halaqa_id=h or halaqa_id is null)
 and plan_type='tathbit' and period_month=m and coalesce(legacy,false)=false
 and date_trunc('month',start_date)::date=m)
 select case when exists(select 1 from public.smart_plan_month_archives ar
 where ar.student_id=s and ar.halaqa_id=h and ar.period_month=m and ar.plan_type='tathbit'
 and ar.snapshot->>'verification'='v29130_verified')
 then halaqati_awards_private.v29130_archive_percent(s,h,m,'tathbit')
 when (select count(*) from candidate)=1 then (
 select case when frozen_at is not null and jsonb_typeof(frozen_summary->'completed_pages')='number' and jsonb_typeof(frozen_summary->'target_pages')='number'
 then (frozen_summary->>'completed_pages')::numeric*100/nullif((frozen_summary->>'target_pages')::numeric,0)
 when status='active' and target_pages>0 and start_date>=m and end_date<(m+interval '1 month')::date
 then halaqati_awards_private.covered_lines(s,h,id,null,'tathbit',start_date,end_date)*100/target_pages end from candidate) end
$function$;
