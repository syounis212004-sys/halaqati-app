-- Review-only: remaining staff family sources in a single statement.
-- Calls existing STABLE awards/competition domain endpoints as caller, never direct private table reads.
begin;
-- Dedicated non-exposed schema; do not grant access to the existing competition private schema.
create schema halaqati_report_v2_competition_api;
revoke all on schema halaqati_report_v2_competition_api from public,anon,authenticated;
grant usage on schema halaqati_report_v2_competition_api to authenticated;
-- Minimal yes/no domain-scope proof. No private result or participant data leaves this function.
create function halaqati_report_v2_competition_api.has_final_scope(p_contest uuid,p_circle uuid,p_version integer)
returns boolean language sql stable security definer set search_path='' as $scope$
 select auth.uid() is not null
 and coalesce(public."current_role"()::text in ('admin','supervisor','teacher'),false)
 and coalesce(public.can_manage_halaqa(p_circle),false)
 and exists(select 1 from public.halaqas h where h.id=p_circle and h.active and public.assoc_ok(h.association_id))
 and coalesce(competition_v2_private.scope_allowed(p_circle),false)
 and exists(select 1 from competition_v2_private.config where singleton and enabled)
 and exists(select 1 from competition_v2_private.contests c join competition_v2_private.scopes s on s.contest_id=c.id
   where c.id=p_contest and s.halaqa_id=p_circle and c.approval_status='approved'
   and c.run_status in ('finalized','archived') and c.result_version=p_version and p_version>0)
$scope$;
revoke all on function halaqati_report_v2_competition_api.has_final_scope(uuid,uuid,integer) from public,anon,authenticated;
grant execute on function halaqati_report_v2_competition_api.has_final_scope(uuid,uuid,integer) to authenticated;
create function public.report_v2_atomic_special_candidate(p_halaqa uuid,p_from date,p_to date,p_track text,p_kind text,p_family text)
returns jsonb language sql stable security invoker set search_path='' as $body$
with recursive valid as materialized (
 select p_halaqa is not null and p_from is not null and p_to is not null and isfinite(p_from) and isfinite(p_to)
 and p_from<=p_to and case when isfinite(p_from) and isfinite(p_to) then p_to-p_from<=366 else false end
 and p_family in ('plans','awards','competition') and p_kind='all'
 and (p_track='all' or p_family='awards' and p_track in ('general_hifz','tathbit'))
 and (p_family<>'awards' or case when isfinite(p_from) and isfinite(p_to) then date_trunc('month',p_to::timestamp)<=date_trunc('month',p_from::timestamp)+interval '11 months' else false end) as ok
), allowed as materialized (
 select h.id,h.halaqa_type from public.halaqas h where (select ok from valid) is true
 and h.id=p_halaqa and h.active and auth.uid() is not null
 and public."current_role"()::text in ('admin','supervisor','teacher')
 and public.can_manage_halaqa(h.id) and public.assoc_ok(h.association_id)
 and (p_family<>'awards' or p_track='all' or coalesce(nullif(h.halaqa_type,''),'regular')='regular')
), plans as materialized (
 select p.id,p.halaqa_id,p.title,p.scope_type,p.student_id,p.start_date,p.end_date,p.plan_type,p.target_pages::text as pages,p.status,
 case when p.scope_type='student' then s.full_name when p.scope_type='category' then 'نطاق الفئة' when p.scope_type='halaqa' then 'نطاق الحلقة' end as subject
 from public.smart_plans p join allowed a on a.id=p.halaqa_id
 left join public.students s on s.id=p.student_id
 where p_family='plans' and p.start_date<=p_to and p.end_date>=p_from
 and (p.scope_type<>'student' or s.halaqa_id=a.id) order by p.id limit 1000
), phase_evidence as materialized (
 -- Each existing student-phase state is actual assignment evidence for individual,
 -- category or circle plans. Never expand a group plan using the current roster.
 select ph.id,p.id as plan_id,st.student_id,s.full_name as subject,ph.phase_type,st.status,p.scope_type,
 coalesce(st.start_date_override,ph.start_date) as phase_from,
 coalesce(st.end_date_override,ph.end_date) as phase_to,
 st.completed_at,st.frozen_completed_pages as done,st.frozen_target_pages as target,
 (select count(*) from public.smart_plan_events e where e.plan_id=p.id and e.phase_id=ph.id
  and e.student_id=st.student_id and e.event_type='phase_completed'
  and e.event_date=coalesce(st.end_date_override,ph.end_date)+1 and e.event_date<=p_to
  and (case when length(e.payload->>'completed_pages')<=64 and e.payload->>'completed_pages' ~ '^[0-9]+([.][0-9]+)?$'
   then (e.payload->>'completed_pages')::numeric end)=st.frozen_completed_pages
  and (case when length(e.payload->>'target_pages')<=64 and e.payload->>'target_pages' ~ '^[0-9]+([.][0-9]+)?$'
   then (e.payload->>'target_pages')::numeric end)=st.frozen_target_pages) as matching_events
 from plans p join public.smart_plan_phases ph on ph.plan_id=p.id
 join public.smart_plan_phase_states st on st.phase_id=ph.id
 join public.students s on s.id=st.student_id and s.halaqa_id=p.halaqa_id
 where (p.scope_type in ('halaqa','category') or (p.scope_type='student' and st.student_id=p.student_id))
 and coalesce(st.start_date_override,ph.start_date)<=p_to
 and coalesce(st.end_date_override,ph.end_date)>=p_from
 order by ph.id,st.student_id limit 1000
), goal_evidence as materialized (
 select g.id,g.student_id,s.full_name,g.period_start,g.period_end,
 g.target_hifz_pages,g.target_sard_pages,g.target_review_pages
 from allowed a join public.students s on s.halaqa_id=a.id
 join public.student_goals g on g.student_id=s.id
 where p_family='plans' and g.period_start<=p_to and g.period_end>=p_from
 order by g.id limit 1000
), month_archive_evidence as materialized (
 -- Preserve the legacy archive as a distinct recorded source; never treat it as
 -- current goal fulfillment, as-of membership, or official V2 publication.
 select m.id,m.student_id,s.full_name,m.period_month,m.plan_type,m.target_pages,m.done_pages,
 m.sard_target_pages,m.sard_done_pages
 from allowed a join public.smart_plan_month_archives m on m.halaqa_id=a.id
 join public.students s on s.id=m.student_id and s.halaqa_id=a.id
 where p_family='plans' and m.period_month=date_trunc('month',m.period_month::timestamp)::date
 and m.period_month<=p_to and (m.period_month+interval '1 month - 1 day')::date>=p_from
 order by m.id limit 1000
), award_scopes as materialized (
 select d::date as month,t.track,a.id as circle from allowed a
 cross join lateral generate_series(date_trunc('month',p_from::timestamp),date_trunc('month',p_to::timestamp),interval '1 month') d
 cross join lateral unnest(case when coalesce(nullif(a.halaqa_type,''),'regular')<>'regular' then array['program']
 when p_track='all' then array['general_hifz','tathbit'] else array[p_track] end) t(track)
 where p_family='awards'
), snapshots as materialized (
 select s.*,public.rc_awards_v2_snapshot(s.month,s.circle,s.track) as data from award_scopes s
), award_rows as materialized (
 select x.month,x.track,x.data->>'run_id' as run_id,r
 from snapshots x cross join lateral jsonb_array_elements(case when x.data->>'status'='approved' then x.data->'rows' else '[]'::jsonb end) r
 where r->'winner'='true'::jsonb
), roster as materialized (
 select s.id from public.students s join allowed a on a.id=s.halaqa_id
 where p_family='competition' and s.status='active' order by s.id limit 1000
), contests_raw as materialized (
 select public.contest_v2_list() as data from allowed where p_family='competition'
), contests as materialized (
 select c from contests_raw x cross join lateral jsonb_array_elements(x.data) c
 where c->>'run_status' in ('finalized','archived') and c->>'approval_status'='approved'
 and (c->>'starts_on')::date<=p_to and (c->>'ends_on')::date>=p_from
 and halaqati_report_v2_competition_api.has_final_scope((c->>'id')::uuid,p_halaqa,(c->>'result_version')::integer)
), pages(contest,depth,data) as (
 select c,1,public.contest_v2_results((c->>'id')::uuid,null,200) from contests
 union all
 select contest,depth+1,public.contest_v2_results((contest->>'id')::uuid,(data->>'next_after')::uuid,200)
 from pages where data->>'next_after' is not null and depth<5
), contest_rows as materialized (
 select contest,r from pages cross join lateral jsonb_array_elements(data->'rows') r
 join roster on roster.id::text=r->>'student_key'
), rows_out as materialized (
 select id::text as id,student_id::text as student,subject as name,start_date::text as day,
 'تعريف الخطة الحالي: '||title||' · النوع: '||plan_type||' · إلى: '||end_date||' · الهدف المسجل: '||coalesce(pages,'غير مسجل')||' ص · الحالة: '||status||' · ليس مقررًا يوميًا ولا إنجازًا' as detail
 from plans
 union all
 select 'phase:'||id::text||':'||student_id::text,student_id::text,subject,greatest(phase_from,p_from)::text,
 'مرحلة '||phase_type||' ('||phase_from||' – '||phase_to||') · '||case scope_type when 'category' then 'خطة فئة · ' when 'halaqa' then 'خطة حلقة · ' else 'خطة فردية · ' end||
 case
 when phase_from<p_from or phase_to>p_to then 'فترة جزئية: نسبة الإنجاز غير متاحة'
 when phase_from>phase_to or status is distinct from 'completed' or completed_at is null
 or (completed_at at time zone 'Asia/Gaza')::date>p_to
 then 'لا توجد مرحلة مكتملة موثقة'
 when done is null or target is null or done<=0 or target<=0
 or done::text in ('NaN','Infinity','-Infinity') or target::text in ('NaN','Infinity','-Infinity')
 then 'القيمة المجمّدة ناقصة أو صفر مشكوك فيه: نسبة الإنجاز غير متاحة'
 else 'إنجاز مجمّد مسجل: '||done||' / '||target||' ص · '||
 round(done*100/target,2)||'% · '||case when matching_events=1 then 'سجل إكمال مطابق' when matching_events>1 then 'سجلات إكمال مكررة؛ يلزم تحقق' else 'لا يوجد سجل إكمال مطابق ضمن الفترة' end||' (غير معتمد للتقرير الرسمي)'
 end
 from phase_evidence
 union all
 select 'goal:'||id::text,student_id::text,full_name,greatest(period_start,p_from)::text,
 'هدف طالب مسجل ('||period_start||' – '||period_end||') · حفظ: '||coalesce(target_hifz_pages::text,'غير مسجل')||
 ' ص · سرد: '||coalesce(target_sard_pages::text,'غير مسجل')||
 ' ص · مراجعة: '||coalesce(target_review_pages::text,'غير مسجل')||
 ' ص · '||case when period_start<p_from or period_end>p_to then 'سياق فقط؛ لا تقسيم نسبي للهدف' else 'هدف مسجل؛ الإنجاز غير مثبت' end
 from goal_evidence
 union all
 select 'month-archive:'||id::text,student_id::text,full_name,greatest(period_month,p_from)::text,
 'أرشيف خطة سابق · '||to_char(period_month,'YYYY-MM')||' · النوع: '||plan_type||' · '||
 case when period_month<p_from or (period_month+interval '1 month - 1 day')::date>p_to
 then 'شهر جزئي: لا تعرض أرقام الشهر الكامل'
 else 'الإنجاز / الهدف المسجل: '||coalesce(done_pages::text,'غير مسجل')||' / '||coalesce(target_pages::text,'غير مسجل')||
 ' ص · السرد: '||coalesce(sard_done_pages::text,'غير مسجل')||' / '||coalesce(sard_target_pages::text,'غير مسجل')||
 ' ص · أرقام أرشيفية دون إثبات اكتمال أو اعتماد رسمي'
 end
 from month_archive_evidence
 union all
 select run_id||':'||(r->>'student_id'),r->>'student_id',r->>'name',greatest(p_from,month)::text,
 'تكريم معتمد لشهر '||to_char(month,'YYYY-MM')||' · المسار '||track||' · المركز '||(r->>'rank')
 from award_rows
 union all
 select (contest->>'id')||':'||(r->>'student_key'),r->>'student_key',r->>'name_snapshot',least(p_to,(contest->>'ends_on')::date)::text,
 (contest->>'name')||' ('||(contest->>'starts_on')||' – '||(contest->>'ends_on')||') · المركز العام '||coalesce(r->>'rank','غير مصنف')||' · النقاط '||(r->>'points')||' · طلاب الحلقة الأساسية الحاليون'
 from contest_rows
)
select case
 when (select ok from valid) is not true then jsonb_build_object('status','invalid_request','official',false)
 when not exists(select 1 from allowed) then jsonb_build_object('status','denied','official',false)
 when (select count(*) from plans)>=1000 or (select count(*) from phase_evidence)>=1000 or (select count(*) from goal_evidence)>=1000 or (select count(*) from month_archive_evidence)>=1000 or (select count(*) from roster)>=1000 or exists(select 1 from contests_raw where jsonb_array_length(data)>=100)
 or exists(select 1 from pages where depth=5 and data->>'next_after' is not null)
 or (select count(*) from rows_out)>=1000 then jsonb_build_object('status','limit_exceeded','official',false)
 when exists(select 1 from snapshots where data->>'halaqa_id' is distinct from circle::text or data->>'track' is distinct from track or data->>'month' is distinct from month::text or data->>'status' is null)
 or exists(select 1 from plans where subject is null or end_date<start_date or (scope_type='student') is distinct from (student_id is not null))
 or exists(select 1 from pages where jsonb_typeof(data->'rows') is distinct from 'array'
  or (jsonb_array_length(data->'rows')>0 and data->>'result_version' is distinct from contest->>'result_version')
  or (data->>'next_after' is not null and jsonb_array_length(data->'rows')=0))
 or exists(select 1 from phase_evidence where phase_from>phase_to)
 or exists(select 1 from goal_evidence where period_end<period_start)
 or exists(select 1 from rows_out where id is null or name is null or detail is null or day is null)
 or (select count(*) from rows_out)<>(select count(distinct id) from rows_out)
 then jsonb_build_object('status','source_unavailable','official',false)
 else jsonb_build_object('status','diagnostic','official',false,'readMethod','single_statement','scopeId',p_halaqa,
 'from',p_from,'to',p_to,'track',p_track,'sessionType',p_kind,'family',p_family,
 'rows',coalesce((select jsonb_agg(jsonb_build_object('id',id,'studentId',student,'name',name,'date',day,'detail',detail) order by day,id) from rows_out),'[]'::jsonb))
 end
$body$;
revoke all on function public.report_v2_atomic_special_candidate(uuid,date,date,text,text,text) from public,anon,authenticated;
grant execute on function public.report_v2_atomic_special_candidate(uuid,date,date,text,text,text) to authenticated;
commit;
