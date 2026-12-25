-- Halaqati 2.91.30 incident repair: November/December 2026.
-- This copy is a rehearsal: ROLLBACK is mandatory until validation succeeds.
-- Does not rewrite award runs/results/certificates or recitation content.
begin;
set local lock_timeout='5s';
set local statement_timeout='120s';
select pg_advisory_xact_lock(hashtextextended('halaqati:v29130:nov-dec-repair',0));
lock table public.smart_plans,public.smart_plan_phases,public.smart_plan_phase_states,
 public.recitation_entries,public.sessions,public.attendance_records,
 public.smart_plan_events,public.smart_plan_health_daily,public.smart_plan_month_archives,
 public.monthly_award_months,halaqati_awards_private.runs in share row exclusive mode;

create temp table repair_plans on commit drop as
select p.id old_plan,p.student_id,p.halaqa_id,to_jsonb(p) current_plan,l.before_data historical_plan,l.id audit_id,
 h.id old_hifz,s.id old_sard,to_jsonb(h) hifz_phase,to_jsonb(s) sard_phase,
 (l.before_data->>'target_pages')::numeric htarget,(l.before_data->'settings'->>'sard_target_pages')::numeric starget,
 gen_random_uuid() new_plan,gen_random_uuid() new_hifz,gen_random_uuid() new_sard
from public.smart_plans p
join lateral(select id,before_data from public.management_audit_log
 where entity_table='smart_plans' and entity_id=p.id::text and action='UPDATE'
 and before_data->>'start_date'='2026-11-01' and before_data->>'end_date'='2026-11-30'
 and after_data->>'start_date'='2026-12-01' order by created_at desc,id desc limit 1) l on true
join public.smart_plan_phases h on h.plan_id=p.id and h.phase_type='hifz' and h.status='active'
join public.smart_plan_phases s on s.plan_id=p.id and s.phase_type='sard' and s.status='active'
where p.scope_type='student' and p.plan_type='hifz' and not p.legacy and p.status='active'
 and p.period_month=date '2026-11-01' and p.start_date=date '2026-12-01' and p.end_date=date '2026-12-31';

do $$ declare n int; affected int; begin
 select count(*) into n from repair_plans;
 select count(*) into affected from public.smart_plans where scope_type='student' and plan_type='hifz'
 and not legacy and status='active' and period_month=date '2026-11-01' and start_date=date '2026-12-01';
 if n=0 and affected=0 then
  if (select count(*) from public.smart_plan_month_archives where period_month=date '2026-11-01'
   and snapshot->>'recovered_by'='v29130_nov_dec')<>36 then raise exception 'No matching incident or incomplete earlier repair'; end if;
  return;
 end if;
 if n<>36 or affected<>36 then raise exception 'Unexpected incident population: % / %',n,affected; end if;
 if exists(select 1 from public.monthly_award_months where month=date '2026-11-01' and status='approved')
 or exists(select 1 from halaqati_awards_private.runs where month=date '2026-11-01' and status='approved')
 then raise exception 'November already approved; do not change evidence automatically'; end if;
 if exists(select 1 from repair_plans p where p.htarget is null or p.htarget<=0 or p.starget is null or p.starget<=0
 or p.historical_plan->>'student_id' is distinct from p.student_id::text
 or p.historical_plan->>'halaqa_id' is distinct from p.halaqa_id::text
 or p.historical_plan->>'quality_gate_enabled' is distinct from p.current_plan->>'quality_gate_enabled'
 or p.historical_plan->'settings'->>'route_direction' is distinct from p.current_plan->'settings'->>'route_direction'
 or p.historical_plan->'settings'->>'sard_route_direction' is distinct from p.current_plan->'settings'->>'sard_route_direction'
 or (p.hifz_phase->>'target_pages')::numeric is distinct from p.htarget
 or (p.sard_phase->>'target_pages')::numeric is distinct from p.starget
 or p.hifz_phase->>'start_date'<>'2026-12-01' or p.hifz_phase->>'end_date'<>'2026-12-22'
 or p.sard_phase->>'start_date'<>'2026-12-23' or p.sard_phase->>'end_date'<>'2026-12-31'
 or exists(select 1 from public.smart_plan_phase_states ps where ps.phase_id in(p.old_hifz,p.old_sard)
 and (ps.student_id<>p.student_id or ps.target_pages_override is not null or ps.start_date_override is not null or ps.end_date_override is not null))
 or exists(select 1 from public.smart_plan_month_archives ar where ar.student_id=p.student_id and ar.halaqa_id=p.halaqa_id and ar.period_month=date '2026-11-01' and ar.plan_type='hifz')
 or exists(select 1 from public.smart_plans q where q.id<>p.old_plan and q.student_id=p.student_id and q.halaqa_id=p.halaqa_id and q.plan_type='hifz' and q.status in ('active','paused','draft') and q.start_date<=date '2026-12-31' and q.end_date>=date '2026-12-01'))
 then raise exception 'Historical plan or phase evidence changed'; end if;
 if exists(select 1 from public.smart_plan_events e join repair_plans p on p.old_plan=e.plan_id where e.event_date>=date '2026-12-01' or e.event_type in('manual_credit','manual_debit') and e.event_date between date '2026-11-01' and date '2026-11-30')
 then raise exception 'Unexpected manual adjustment or December phase event'; end if;
end $$;

-- Preserve every affected source row except its association metadata.
create temp table repair_recitations on commit drop as
select r.id,p.old_plan,p.new_plan,p.student_id,p.halaqa_id,se.session_date,se.status session_status,
 case when r.activity_type::text='sard' then 'sard' else 'hifz' end activity,
 case when r.activity_type::text='sard' then p.old_sard else p.old_hifz end old_phase,
 case when r.activity_type::text='sard' then p.new_sard else p.new_hifz end new_phase,
 r.plan_id old_plan_tag,r.phase_id old_phase_tag,r.selection_data old_selection,
 to_jsonb(r)-'plan_id'-'phase_id'-'selection_data' original_content,
 r.start_surah,r.start_ayah,r.end_surah,r.end_ayah,r.input_method,r.evaluation::text evaluation,
 r.created_at,r.pages_count,r.safety_percentage,
 case when r.activity_type::text='sard' then p.current_plan->'settings'->>'sard_route_direction'
 else coalesce(p.current_plan->'settings'->>'route_direction','reverse_surahs_forward_ayahs') end route
from repair_plans p join public.recitation_entries r on r.student_id=p.student_id
 join public.sessions se on se.id=r.session_id and se.halaqa_id=p.halaqa_id
where se.session_date between date '2026-11-01' and date '2026-12-31'
 and r.activity_type::text in('new_hifz','hifz','sard');

do $$ begin
 if exists(select 1 from repair_recitations r where
 (r.old_plan_tag is not null and r.old_plan_tag<>r.old_plan)
 or (r.old_selection->>'smart_plan_id' is not null and r.old_selection->>'smart_plan_id'<>r.old_plan::text)
 or (r.old_selection->>'plan_id' is not null and r.old_selection->>'plan_id'<>r.old_plan::text)
 or (r.old_phase_tag is not null and not exists(select 1 from public.smart_plan_phases ph where ph.id=r.old_phase_tag and ph.plan_id=r.old_plan))
 or (r.old_selection->>'smart_plan_phase_id' is not null and not exists(select 1 from public.smart_plan_phases ph where ph.id::text=r.old_selection->>'smart_plan_phase_id' and ph.plan_id=r.old_plan)))
 then raise exception 'Conflicting plan association; review instead of rebinding'; end if;
 if exists(select 1 from repair_recitations where session_date between date '2026-11-01' and date '2026-11-30'
 and session_status='closed' and lower(coalesce(evaluation,'')) not in ('excellent','very_good','good','repeat','weak','إعادة','ضعيف'))
 then raise exception 'Unverified evaluation'; end if;
 if exists(select 1 from repair_recitations where session_date between date '2026-11-01' and date '2026-11-30'
 and session_status<>'closed' and session_status<>'cancelled')
 then raise exception 'Unclosed November session'; end if;
end $$;

-- Calculate the actual approved first-to-furthest span, not summed pages.
create temp table repair_ranges on commit drop as
with passing as (
 select r.*,halaqati_awards_private.route_position(start_surah,start_ayah,route) sp,
 halaqati_awards_private.route_position(end_surah,end_ayah,route) ep,
 (select max(ayah) from halaqati_awards_private.qcf_ayah_layout where surah=r.start_surah) max_a
 from repair_recitations r where session_status='closed' and session_date between date '2026-11-01' and date '2026-11-30'
 and lower(evaluation) in('excellent','very_good','good')
), validated as (
 select p.*, case when ep>=sp then true when route='reverse_surahs_forward_ayahs' and start_surah<end_surah
 and ((input_method='pages' and old_selection->>'quran_traversal_direction'='PAGE_ORDER_FORWARD')
 or (input_method='juz' and old_selection->>'quran_traversal_direction'='EXPLICIT_SEGMENTS'
 and old_selection->'quran_segments'=jsonb_build_array(format('%s:%s-%s:%s:ascending',start_surah,start_ayah,end_surah,end_ayah))))
 and jsonb_typeof(old_selection->'qcf_line_keys')='array'
 and not exists(select 1 from unnest(halaqati_awards_private.range_keys(
 halaqati_awards_private.route_position(start_surah,start_ayah,'forward_surahs_forward_ayahs'),
 halaqati_awards_private.route_position(end_surah,end_ayah,'forward_surahs_forward_ayahs'),'forward_surahs_forward_ayahs')) line
 where not exists(select 1 from jsonb_array_elements_text(old_selection->'qcf_line_keys') j
 where j=(((line-1)/15+1)::text||':'||((line-1)%15+1)::text))) then true else false end supported
 from passing p
)
select v.*,case when supported and ep>=sp then sp when supported then halaqati_awards_private.route_position(end_surah,1,route) end ns,
case when supported and ep>=sp then ep when supported then halaqati_awards_private.route_position(start_surah,max_a,route) end ne
from validated v;

do $$ begin
 if exists(select 1 from repair_ranges r where not supported or ns is null or ne is null or ns>ne
 or route not in('forward_surahs_forward_ayahs','reverse_surahs_forward_ayahs')
 or not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah=r.start_surah and ayah=r.start_ayah)
 or not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah=r.end_surah and ayah=r.end_ayah))
 then raise exception 'Missing or unsupported Quran range evidence'; end if;
 if exists(select 1 from repair_plans) and
 ((select count(*) from repair_ranges where activity='hifz')<>475 or
 (select count(*) from repair_ranges where activity='sard')<>77 or
 (select count(*) from repair_ranges where ep<sp)<>3)
 then raise exception 'November evidence counts changed'; end if;
end $$;

create temp table repair_totals on commit drop as
with spans as (
 select old_plan,activity,route,(array_agg(ns order by session_date,created_at,id))[1] first_pos,max(ne) last_pos
 from repair_ranges group by old_plan,activity,route
), calculated as (
 select old_plan,activity,cardinality(halaqati_awards_private.range_keys(first_pos,last_pos,route))::numeric/15 done
 from spans
)
select p.*,coalesce(h.done,0) hdone,coalesce(s.done,0) sdone from repair_plans p
 left join calculated h on h.old_plan=p.old_plan and h.activity='hifz'
 left join calculated s on s.old_plan=p.old_plan and s.activity='sard';

do $$ begin
 if exists(select 1 from repair_plans) and (
 (select count(*) from repair_totals)<>36 or (select count(*) from repair_totals where hdone>0)<>36
 or (select count(*) from repair_totals where sdone=0)<>6
 or (select round(sum(hdone),2) from repair_totals)<>664.80
 or (select round(sum(sdone),2) from repair_totals)<>507.20)
 then raise exception 'Reconstructed range totals differ from reviewed evidence'; end if;
end $$;

insert into public.smart_plan_month_archives(student_id,halaqa_id,source_plan_id,period_month,plan_type,plan_title,
 target_pages,done_pages,sard_target_pages,sard_done_pages,attendance_present,attendance_absent,quality_percent,
 start_anchor,end_anchor,snapshot,created_by)
select p.student_id,p.halaqa_id,p.old_plan,date '2026-11-01','hifz',p.historical_plan->>'title',
 p.htarget,p.hdone,p.starget,p.sdone,a.present,a.absent,q.quality,
 q.first_anchor,q.last_anchor,
 jsonb_build_object('recovered_by','v29130_nov_dec','verification','v29130_verified','audit_id',p.audit_id,
 'start_date','2026-11-01','end_date','2026-11-30','calculation','first_accepted_to_furthest_qcf_range',
 'activities',jsonb_build_array(jsonb_build_object('key','hifz','target_pages',p.htarget,'done_pages',p.hdone),
 jsonb_build_object('key','sard','target_pages',p.starget,'done_pages',p.sdone))),
 null
from repair_totals p
cross join lateral(select count(*) filter(where ar.status::text in('present','late'))::int present,
 count(*) filter(where ar.status::text='absent')::int absent from public.attendance_records ar
 join public.sessions se on se.id=ar.session_id where ar.student_id=p.student_id and se.halaqa_id=p.halaqa_id and se.status='closed'
 and se.session_date between date '2026-11-01' and date '2026-11-30') a
cross join lateral(select round(avg(r.safety_percentage),1) quality,
 (array_agg(jsonb_build_object('date',r.session_date,'start_surah',r.start_surah,'start_ayah',r.start_ayah,'end_surah',r.end_surah,'end_ayah',r.end_ayah) order by r.session_date,r.created_at,r.id))[1] first_anchor,
 (array_agg(jsonb_build_object('date',r.session_date,'start_surah',r.start_surah,'start_ayah',r.start_ayah,'end_surah',r.end_surah,'end_ayah',r.end_ayah) order by r.session_date desc,r.created_at desc,r.id desc))[1] last_anchor
 from repair_ranges r where r.old_plan=p.old_plan) q;

-- Keep historical IDs and their events; create independent December IDs.
update public.smart_plans sp set start_date=date '2026-11-01',end_date=date '2026-11-30',
 period_month=date '2026-11-01',status='completed',target_pages=p.htarget,target_units=(p.historical_plan->>'target_units')::numeric,
 settings=p.historical_plan->'settings',frozen_at=now(),frozen_summary=jsonb_build_object('v29130_recovered',true,
 'target_pages',p.htarget,'completed_pages',p.hdone,'sard_target_pages',p.starget,'sard_completed_pages',p.sdone)
from repair_totals p where sp.id=p.old_plan;

update public.smart_plan_phases ph set
 start_date=case when ph.id=p.old_hifz then date '2026-11-01' else date '2026-11-23' end,
 end_date=case when ph.id=p.old_hifz then date '2026-11-22' else date '2026-11-30' end,
 status='completed',completed_at=coalesce(ph.completed_at,now())
from repair_totals p where ph.id in(p.old_hifz,p.old_sard);

insert into public.smart_plans
select (jsonb_populate_record(null::public.smart_plans,p.current_plan||jsonb_build_object('id',p.new_plan,
 'period_month','2026-12-01','start_date','2026-12-01','end_date','2026-12-31','status','active',
 'frozen_at',null,'frozen_summary',null,'revision',1,'created_at',now(),'updated_at',now(),
 'settings',(p.current_plan->'settings')||jsonb_build_object('v29130_source_plan_id',p.old_plan,'rc182_source_plan_id',p.old_plan)))).*
from repair_totals p;

insert into public.smart_plan_phases
select (jsonb_populate_record(null::public.smart_plan_phases,v.row||jsonb_build_object('id',v.new_id,'plan_id',p.new_plan,
 'status','active','completed_at',null,'revision',1,'created_at',now(),'updated_at',now()))).*
from repair_totals p cross join lateral(values(p.hifz_phase,p.new_hifz),(p.sard_phase,p.new_sard)) v(row,new_id);

update public.recitation_entries r set
 plan_id=case when x.session_date<date '2026-12-01' then x.old_plan else x.new_plan end,
 phase_id=case when x.session_date<date '2026-12-01' then x.old_phase else x.new_phase end,
 selection_data=(x.old_selection-'plan_id')||jsonb_build_object(
 'smart_plan_id',case when x.session_date<date '2026-12-01' then x.old_plan else x.new_plan end,
 'smart_plan_phase_id',case when x.session_date<date '2026-12-01' then x.old_phase else x.new_phase end)
from repair_recitations x where r.id=x.id;

-- Freeze historical state without importing it into the December phase states.
update public.smart_plan_phase_states ps set
 status=case when v.done>0 then 'completed' else 'not_started' end,
 frozen_completed_pages=case when v.done>0 then v.done end,
 frozen_target_pages=case when v.done>0 then v.target end,
 completion_percent=round(v.done*100/v.target,2),
 completed_at=case when v.done>0 then coalesce(ps.completed_at,now()) end,updated_at=now()
from repair_totals p cross join lateral(values(p.old_hifz,p.hdone,p.htarget),(p.old_sard,p.sdone,p.starget)) v(phase,done,target)
where ps.phase_id=v.phase and ps.student_id=p.student_id;

insert into public.smart_plan_phase_states(phase_id,student_id,status,carry_shortfall_pages,settings,updated_by)
select v.phase,p.student_id,case when exists(select 1 from repair_recitations r where r.old_plan=p.old_plan and r.new_phase=v.phase
 and r.session_date>=date '2026-12-01' and r.session_status='closed' and r.evaluation in('excellent','very_good','good')) then 'active' else 'not_started' end,
 0,jsonb_build_object('v29130_month_isolated',true),null
from repair_totals p cross join lateral(values(p.new_hifz),(p.new_sard)) v(phase);

-- Only derived health cache is invalidated; raw sessions/recitations are retained.
delete from public.smart_plan_health_daily hd using repair_totals p where hd.plan_id=p.old_plan and hd.day>=date '2026-12-01';

-- October: prove the inflation is exactly the sum of duplicate phase targets.
-- A mixed 20/30 hifz target remains unresolved; its sard target can be corrected.
create temp table repair_october on commit drop as
with evidence as (
 select ar.id,ar.target_pages,ar.sard_target_pages,(l.before_data->>'target_pages')::numeric ht,
 (l.before_data->'settings'->>'sard_target_pages')::numeric st,ph.*
 from public.smart_plan_month_archives ar join lateral(select before_data from public.management_audit_log
 where entity_table='smart_plans' and entity_id=ar.source_plan_id::text and date_trunc('month',(before_data->>'start_date')::date)::date=ar.period_month
 order by created_at desc,id desc limit 1) l on true
 cross join lateral(select count(*) filter(where phase_type='hifz') hn,sum(target_pages) filter(where phase_type='hifz') hs,
 count(*) filter(where phase_type='hifz' and target_pages=(l.before_data->>'target_pages')::numeric) hagree,
 count(*) filter(where phase_type='sard') sn,sum(target_pages) filter(where phase_type='sard') ss,
 count(*) filter(where phase_type='sard' and target_pages=(l.before_data->'settings'->>'sard_target_pages')::numeric) sagree,
 count(*) filter(where ps.target_pages_override is not null) overrides
 from public.smart_plan_phases ph left join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=ar.student_id
 where ph.plan_id=ar.source_plan_id) ph
 where ar.period_month=date '2026-10-01' and ar.plan_type='hifz' and not(ar.snapshot?'v29130_target_repair')
)
select *,hn>1 and target_pages=hs and hagree=hn and overrides=0 and ht>0 fix_h,
 sn>1 and sard_target_pages=ss and sagree=sn and overrides=0 and st>0 fix_s
from evidence where (hn>1 and target_pages=hs and hagree=hn and overrides=0 and ht>0)
 or (sn>1 and sard_target_pages=ss and sagree=sn and overrides=0 and st>0);

do $$ begin
 if (select count(*) from repair_october) not in(0,9) then raise exception 'Unexpected October evidence population'; end if;
 if exists(select 1 from repair_october) and ((select count(*) from repair_october where fix_h)<>8 or
 (select count(*) from repair_october where fix_s)<>9) then raise exception 'Unexpected October target evidence'; end if;
end $$;

update public.smart_plan_month_archives ar set
 target_pages=case when p.fix_h then p.ht else ar.target_pages end,
 sard_target_pages=case when p.fix_s then p.st else ar.sard_target_pages end,
 snapshot=ar.snapshot||jsonb_build_object('v29130_target_repair',jsonb_build_object(
 'old_target_pages',ar.target_pages,'old_sard_target_pages',ar.sard_target_pages,'hifz_corrected',p.fix_h,
 'sard_corrected',p.fix_s,'hifz_requires_review',not p.fix_h))
 || case when jsonb_typeof(ar.snapshot->'activities')='array' then jsonb_build_object('activities',
 (select coalesce(jsonb_agg(case when item->>'key'='hifz' and p.fix_h then item||jsonb_build_object('target_pages',p.ht)
 when item->>'key'='sard' and p.fix_s then item||jsonb_build_object('target_pages',p.st) else item end order by n),'[]')
 from jsonb_array_elements(ar.snapshot->'activities') with ordinality v(item,n))) else '{}'::jsonb end
 || case when jsonb_typeof(ar.snapshot->'phases')='array' then jsonb_build_object('phases',
 (select coalesce(jsonb_agg(case when item->>'key'='hifz' and p.fix_h then item||jsonb_build_object('target_pages',p.ht)
 when item->>'key'='sard' and p.fix_s then item||jsonb_build_object('target_pages',p.st) else item end order by n),'[]')
 from jsonb_array_elements(ar.snapshot->'phases') with ordinality v(item,n))) else '{}'::jsonb end
from repair_october p where ar.id=p.id;

-- Abort all writes if any original recitation content changed, links or states failed.
do $$ begin
 if exists(select 1 from repair_recitations x left join public.recitation_entries r on r.id=x.id
 where r.id is null or (to_jsonb(r)-'plan_id'-'phase_id'-'selection_data') is distinct from x.original_content
 or (r.selection_data-'plan_id'-'smart_plan_id'-'smart_plan_phase_id') is distinct from (x.old_selection-'plan_id'-'smart_plan_id'-'smart_plan_phase_id')
 or r.plan_id is distinct from case when x.session_date<date '2026-12-01' then x.old_plan else x.new_plan end
 or r.phase_id is distinct from case when x.session_date<date '2026-12-01' then x.old_phase else x.new_phase end)
 then raise exception 'Recitation preservation failed'; end if;
 if exists(select 1 from repair_totals p where not exists(select 1 from public.smart_plan_month_archives ar
 where ar.source_plan_id=p.old_plan and ar.student_id=p.student_id and ar.period_month=date '2026-11-01'
 and abs(ar.done_pages-p.hdone)<0.01 and abs(ar.sard_done_pages-p.sdone)<0.01)
 or not exists(select 1 from public.smart_plans n where n.id=p.new_plan and n.period_month=date '2026-12-01' and n.status='active')
 or not exists(select 1 from public.smart_plans o where o.id=p.old_plan and o.period_month=date '2026-11-01' and o.status='completed')
 or (select count(*) from public.smart_plan_phase_states ps where ps.phase_id in(p.new_hifz,p.new_sard)
 and ps.frozen_completed_pages is null and ps.frozen_target_pages is null and ps.completed_at is null and ps.carry_shortfall_pages=0)<>2)
 then raise exception 'Month separation postcondition failed'; end if;
end $$;

select (select count(*) from repair_plans) restored_november,
 (select count(*) from repair_plans) independent_december_plans,
 (select count(*) from repair_recitations where session_date>=date '2026-12-01') preserved_december_recitations,
 (select count(*) from repair_ranges where ep<sp) normalized_structured_ranges,
 (select count(*) from repair_october where fix_h) corrected_october_hifz,
 (select count(*) from repair_october where fix_s) corrected_october_sard;
rollback;
