-- Halaqati 2.91.30: November 2026 month rollover preflight.
-- READ ONLY. Not a migration, not an archive repair, not an award computation.
-- Run with privileged SQL editor only; no row-level personal data returned.
-- Tested on live schema 2026-12-02 before any production mutation.
-- Expected at audit time: 36 affected plans, 36 computable hifz previews;
-- sard: 30 students with records, 27 computable, 3 reversed-direction cases.
-- Missing records / conflicting anchors are NULL, not zero. This preliminary
-- range preview does not yet enforce every Kotlin quality/manual-credit rule,
-- and uses historical plan settings (phase-specific overrides need review).
-- Never use these numbers for final approval without cross-engine parity.

begin transaction read only;

select period_month, date_trunc('month',start_date)::date as start_month,
 status, count(*) as plans, count(distinct student_id) as students
from public.smart_plans
where start_date >= date '2026-09-01' or period_month >= date '2026-09-01'
group by 1,2,3 order by 1,2,3;

select period_month,plan_type,count(*) as archives,
 count(distinct student_id) as students,
 count(*) filter(where target_pages=0 and done_pages>0) as zero_target,
 count(*) filter(where target_pages>0 and done_pages=0) as zero_done
from public.smart_plan_month_archives group by 1,2 order by 1,2;

select month,status,count(*) from public.monthly_award_months
group by 1,2 order by 1,2;

with affected as (
 select id,student_id from public.smart_plans
 where status='active' and period_month='2026-11-01' and start_date>='2026-12-01'
), evidence as (
 select a.id,a.student_id,l.before_data
 from affected a left join lateral (
 select before_data from public.management_audit_log
 where entity_table='smart_plans' and entity_id=a.id::text and action='UPDATE'
 and (before_data->>'start_date')::date between '2026-11-01' and '2026-11-30'
 and (after_data->>'start_date')::date >= '2026-12-01'
 order by created_at desc,id desc limit 1
 ) l on true
)
select count(*) affected,count(before_data) original_plan_evidence,
 count(*) filter(where before_data ? 'target_pages') target_evidence,
 count(*) filter(where exists(select 1 from public.smart_plan_month_archives ar
 where ar.student_id=e.student_id and ar.period_month='2026-11-01')) already_archived
from evidence e;

with affected as (
 select p.id,p.student_id,p.halaqa_id,l.id audit_id,l.before_data b
 from public.smart_plans p join lateral (
 select id,before_data from public.management_audit_log
 where entity_table='smart_plans' and entity_id=p.id::text and action='UPDATE'
 and (before_data->>'start_date')::date between '2026-11-01' and '2026-11-30'
 and (after_data->>'start_date')::date >= '2026-12-01'
 order by created_at desc,id desc limit 1
 ) l on true where p.status='active' and p.period_month='2026-11-01' and p.start_date>='2026-12-01'
), tracks as (
 select a.*,k.activity,
 case when k.activity='sard' then coalesce(nullif(b->'settings'->>'sard_route_direction',''),nullif(b->'settings'->>'route_direction',''),'reverse_surahs_forward_ayahs') else coalesce(nullif(b->'settings'->>'route_direction',''),'reverse_surahs_forward_ayahs') end route
 from affected a cross join (values ('hifz'),('sard')) k(activity)
), rec as (
 select t.id,t.activity,t.route,r.id rec_id,se.session_date,r.created_at,
 halaqati_awards_private.route_position(r.start_surah,r.start_ayah,t.route) sp,
 halaqati_awards_private.route_position(r.end_surah,r.end_ayah,t.route) ep,
 r.pages_count,
 not exists(select 1 from halaqati_awards_private.qcf_ayah_layout q where q.surah=r.start_surah and q.ayah=r.start_ayah) or not exists(select 1 from halaqati_awards_private.qcf_ayah_layout q where q.surah=r.end_surah and q.ayah=r.end_ayah) bad_anchor,
 coalesce(r.selection_data->>'smart_plan_id',t.id::text)<>t.id::text or (r.plan_id is not null and r.plan_id<>t.id) conflicting_plan
 from tracks t join public.recitation_entries r on r.student_id=t.student_id
 join public.sessions se on se.id=r.session_id and se.halaqa_id=t.halaqa_id
 where se.session_date>=date '2026-11-01' and se.session_date<date '2026-12-01' and se.status='closed'
 and (case t.activity when 'hifz' then r.activity_type::text in ('new_hifz','hifz') else r.activity_type::text='sard' end)
 and lower(coalesce(r.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
), agg as (
 select id,activity,route,count(*) recs, (array_agg(sp order by session_date,created_at,rec_id))[1] first_sp,min(sp) min_sp,max(ep) farthest_ep, sum(pages_count) sum_pages,
 count(*) filter(where bad_anchor or ep<sp or conflicting_plan) bad
 from rec group by id,activity,route
), preview as (
 select t.id,t.activity,coalesce(a.recs,0) recs,coalesce(a.bad,0) bad,a.first_sp,a.min_sp,a.farthest_ep,a.sum_pages,
 case when a.recs>0 and a.bad=0 and a.farthest_ep>=a.first_sp and t.route in ('forward_surahs_forward_ayahs','reverse_surahs_forward_ayahs') then cardinality(halaqati_awards_private.range_keys(a.first_sp,a.farthest_ep,t.route))::numeric/15 end candidate_pages
 from tracks t left join agg a on a.id=t.id and a.activity=t.activity
) select activity,count(*) students, count(*) filter(where recs>0) with_records, count(*) filter(where bad>0) bad_records_students, count(*) filter(where min_sp<first_sp) earlier_than_first, count(candidate_pages) computable_preview,round(sum(candidate_pages),2) range_pages,round(sum(sum_pages),2) raw_pages_sum from preview group by activity order by activity;

rollback;
