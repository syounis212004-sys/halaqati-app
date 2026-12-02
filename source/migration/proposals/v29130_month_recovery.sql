-- REVIEW-ONLY repair candidate for the known November rollover incident.
-- Do not run in production until SQL/Android parity, staging and review pass.
-- Default ROLLBACK is intentional; no historical award approval is touched.
begin;
set local lock_timeout = '5s';
set local statement_timeout = '120s';
select pg_advisory_xact_lock(hashtextextended('halaqati:month-recovery:2026-11',0));
lock table public.smart_plans, public.smart_plan_phases, public.smart_plan_phase_states,
 public.recitation_entries, public.sessions, public.attendance_records,
 public.smart_plan_month_archives, public.monthly_award_months in share row exclusive mode;

create temporary table v29130_recovery on commit drop as
with affected as (
 select p.id,p.student_id,p.halaqa_id,l.id audit_id,l.before_data b,p.settings current_settings,p.quality_gate_enabled
 from public.smart_plans p join lateral (
 select id,before_data from public.management_audit_log where entity_table='smart_plans' and entity_id=p.id::text and action='UPDATE'
 and (before_data->>'start_date')::date between date '2026-11-01' and date '2026-11-30'
 and (after_data->>'start_date')::date>=date '2026-12-01' order by created_at desc,id desc limit 1
 ) l on true
 where p.scope_type='student' and p.plan_type='hifz' and not coalesce(p.legacy,false) and p.status='active'
 and p.period_month=date '2026-11-01' and p.start_date=date '2026-12-01'
), evidence as materialized (
 select a.id,a.student_id,a.halaqa_id,a.audit_id,a.b,
 (a.b->>'target_pages')::numeric hifz_target,(a.b->'settings'->>'sard_target_pages')::numeric sard_target,
 h.id hifz_phase,s.id sard_phase,
 halaqati_awards_private.covered_lines(a.student_id,a.halaqa_id,a.id,h.id,'hifz',date '2026-11-01',date '2026-11-30') hifz_done,
 halaqati_awards_private.covered_lines(a.student_id,a.halaqa_id,a.id,s.id,'sard',date '2026-11-01',date '2026-11-30') sard_done
 from affected a
 join lateral (select (array_agg(ph.id))[1] id from public.smart_plan_phases ph where ph.plan_id=a.id and ph.phase_type='hifz' and ph.status='active' having count(*)=1) h on true
 join lateral (select (array_agg(ph.id))[1] id from public.smart_plan_phases ph where ph.plan_id=a.id and ph.phase_type='sard' and ph.status='active' having count(*)=1) s on true
 where (a.b->>'student_id')::uuid=a.student_id and (a.b->>'halaqa_id')::uuid=a.halaqa_id
 and (a.b->>'quality_gate_enabled')::boolean is not distinct from a.quality_gate_enabled
 and a.b->'settings'->>'route_direction' is not distinct from a.current_settings->>'route_direction'
 and a.b->'settings'->>'sard_route_direction' is not distinct from a.current_settings->>'sard_route_direction'
 and not exists (select 1 from public.smart_plan_month_archives x where x.student_id=a.student_id and x.halaqa_id=a.halaqa_id and x.period_month=date '2026-11-01' and x.plan_type='hifz')
 and not exists(select 1 from public.monthly_award_months m where m.month=date '2026-11-01' and m.status='approved')
), checked as (
 select *, hifz_target>0 and sard_target>0 and hifz_done is not null and sard_done is not null as ready from evidence
)
select * from checked;

-- Strictly no guessing: any unsupported direction or missing evidence remains
-- outside the archive. Recheck current target and phase overrides before insert.
delete from v29130_recovery e
where exists (
 select 1 from public.smart_plan_phases ph
 left join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=e.student_id
 where ph.id in (e.hifz_phase,e.sard_phase)
 and (ps.target_pages_override is not null or ps.start_date_override is not null or ps.end_date_override is not null
 or ph.target_pages is distinct from case when ph.id=e.hifz_phase then e.hifz_target else e.sard_target end)
);

insert into public.smart_plan_month_archives
 (student_id,halaqa_id,source_plan_id,period_month,plan_type,plan_title,target_pages,done_pages,
 sard_target_pages,sard_done_pages,attendance_present,attendance_absent,quality_percent,
 snapshot,created_by)
select e.student_id,e.halaqa_id,e.id,date '2026-11-01','hifz',coalesce(e.b->>'title','الخطة الشهرية'),
 e.hifz_target,e.hifz_done,e.sard_target,e.sard_done,a.present,a.absent,q.quality,
 jsonb_build_object('recovered_by','v29130_candidate','audit_id',e.audit_id,
 'start_date',e.b->>'start_date','end_date',e.b->>'end_date',
 'calculation','covered_lines','verification','requires_android_parity',
 'activities',jsonb_build_array(
 jsonb_build_object('key','hifz','target_pages',e.hifz_target,'done_pages',e.hifz_done),
 jsonb_build_object('key','sard','target_pages',e.sard_target,'done_pages',e.sard_done)
 )),null
from v29130_recovery e
cross join lateral (
 select count(*) filter(where ar.status::text in ('present','late'))::integer present,
 count(*) filter(where ar.status::text='absent')::integer absent
 from public.attendance_records ar join public.sessions se on se.id=ar.session_id
 where ar.student_id=e.student_id and se.halaqa_id=e.halaqa_id and se.status='closed'
 and se.session_date between date '2026-11-01' and date '2026-11-30'
) a
cross join lateral (
 select round(avg(r.safety_percentage),1) quality
 from public.recitation_entries r join public.sessions se on se.id=r.session_id
 where r.student_id=e.student_id and se.halaqa_id=e.halaqa_id and se.status='closed'
 and se.session_date between date '2026-11-01' and date '2026-11-30'
 and r.activity_type::text in ('hifz','new_hifz','sard')
 and lower(coalesce(r.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
) q
where e.ready
on conflict(student_id,source_plan_id,period_month) do nothing;

-- No dates or phase states are modified by this isolated repair candidate.
select count(*) as evidence_rows,count(*) filter(where ready) as computable,
 count(*) filter(where not ready) as unresolved from v29130_recovery;
select count(*) as candidate_archives from public.smart_plan_month_archives
where period_month=date '2026-11-01' and snapshot->>'recovered_by'='v29130_candidate';

rollback;
