-- Reviewed live-schema candidate, not an authorization to apply.
-- The final SELECT is deliberately read-only: three ambiguous records must not
-- become zero or a fabricated archive. covered_lines parity with Android remains a release gate.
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
) select count(*) candidates,count(*) filter(where ready) complete_evidence,count(*) filter(where not ready) requires_review,count(*) filter(where sard_done=0) known_zero_sard,round(sum(hifz_done),2) hifz_pages,round(sum(sard_done),2) sard_pages from checked;
