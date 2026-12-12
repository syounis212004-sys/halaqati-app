-- Additive installation only; leaves both report source RPCs inaccessible to app accounts.
begin;
-- Review-only atomic visible evidence, not an official snapshot or roster proof.
-- Install only in a separate rehearsal database after Phase Four scope isolation.

create function public.report_v2_atomic_session_candidate(
 p_halaqa uuid,p_from date,p_to date,p_track text,p_kind text,p_student uuid,p_family text default 'session')
returns jsonb language sql stable security invoker set search_path='' as $body$
with valid as materialized (
 select p_halaqa is not null and p_from is not null and p_to is not null
 and isfinite(p_from) and isfinite(p_to) and p_from<=p_to
 and case when isfinite(p_from) and isfinite(p_to) then p_to-p_from<=366 else false end
 and p_track in ('all','general_hifz','tathbit')
 and p_kind in ('all','tasmee','sard','review','test','tajweed','tilawah','lesson','other')
 and p_family in ('session','individual','behavior','points','program','guardian','guardian_staff')
 and (p_family<>'guardian' or (p_student is not null and p_track='all' and p_kind='all')) as ok
), allowed as materialized (
 select h.id from public.halaqas h
 where (select ok from valid) is true and h.id=p_halaqa and auth.uid() is not null
 and h.active and public.assoc_ok(h.association_id)
 and ((p_family<>'guardian' and public."current_role"()::text in ('admin','supervisor','teacher') and public.can_manage_halaqa(h.id))
   or (p_family='guardian' and public."current_role"()::text='guardian' and exists (
     select 1 from public.students st join public.student_guardians g on g.student_id=st.id
     where st.id=p_student and st.status='active' and st.halaqa_id=h.id and g.guardian_id=auth.uid()
   )))
 and (p_family<>'program' or (h.active and nullif(h.halaqa_type,'') is not null and h.halaqa_type<>'regular'))
), sessions as materialized (
 select s.id,s.session_date,s.session_type::text as kind,s.status
 from public.sessions s join allowed h on h.id=s.halaqa_id
 where s.session_date between p_from and p_to and s.status<>'cancelled'
 and (p_kind='all' or s.session_type::text=p_kind)
 order by s.session_date,s.id limit 10001
), attendance as materialized (
 select a.id,a.session_id,a.student_id,a.status::text as status
 from public.attendance_records a join sessions s on s.id=a.session_id
 where p_family in ('session','individual','program','guardian','guardian_staff') and (p_student is null or a.student_id=p_student) order by a.id limit 10001
), recitations as materialized (
 select r.id,r.session_id,r.student_id,r.activity_type::text as activity,
 r.start_surah::text,r.start_ayah::text,r.end_surah::text,r.end_ayah::text,
 r.start_page::text,r.end_page::text,r.pages_count::text,r.mistakes::text,r.prompts::text,r.safety_percentage::text,r.evaluation::text,r.scoring_version::text,
 case when p_family in ('session','individual','points','program') then r.points::text end as points,
 case when p_family='program' and jsonb_typeof(r.selection_data#>'{tilawah_assessment,overall_score}')='number' then r.selection_data#>>'{tilawah_assessment,overall_score}' end as program_score
 from public.recitation_entries r join sessions s on s.id=r.session_id
 where p_family<>'behavior' and (p_student is null or r.student_id=p_student) order by r.id limit 10001
), behavior as materialized (
 select n.id,n.session_id,n.student_id,n.behavior::text,n.behavior_score::text
 from public.student_daily_notes n join sessions s on s.id=n.session_id
 where p_family in ('individual','behavior','guardian_staff') and (p_student is null or n.student_id=p_student)
 order by n.id limit 10001
), referenced as materialized (
 select student_id from attendance union select student_id from recitations union select student_id from behavior
), identities as materialized (
 select x.student_id,st.full_name,st.track_code::text as track
 from referenced x left join public.students st on st.id=x.student_id
), selected as materialized (
 select * from identities where p_track='all' or track=p_track or (p_track='general_hifz' and track='sard')
)
select case
 when (select ok from valid) is not true then jsonb_build_object('status','invalid_request','official',false)
 when not exists(select 1 from allowed) then jsonb_build_object('status','denied','official',false)
 when (select count(*) from sessions)>10000 or (select count(*) from attendance)+(select count(*) from recitations)+(select count(*) from behavior)>10000
 then jsonb_build_object('status','limit_exceeded','official',false)
 -- A moved student can have visible session evidence but an inaccessible identity.
 -- Do not silently inner-join it away, infer the name, or override student RLS.
 when exists(select 1 from identities where full_name is null or btrim(full_name)='')
 then jsonb_build_object('status','identity_unavailable','official',false)
 else jsonb_build_object(
 'status','diagnostic','official',false,'readMethod','single_statement','scopeId',p_halaqa,
 'from',p_from,'to',p_to,'track',p_track,'sessionType',p_kind,'studentId',p_student,
 'trackBasis','current_visible_track','historicalRoster','unknown','family',p_family,
 'sessions',coalesce((select jsonb_agg(jsonb_build_object('sessionId',id,'date',session_date,'kind',kind,'status',status) order by session_date,id) from sessions),'[]'::jsonb),
 'attendance',coalesce((select jsonb_agg(jsonb_build_object('recordId',a.id,'sessionId',a.session_id,'studentId',a.student_id,'name',i.full_name,'track',i.track,'status',a.status) order by a.id) from attendance a join selected i using(student_id)),'[]'::jsonb),
 'recitations',coalesce((select jsonb_agg(jsonb_build_object('recordId',r.id,'sessionId',r.session_id,'studentId',r.student_id,'name',i.full_name,'track',i.track,'activity',r.activity,
 'startSurah',r.start_surah,'startAyah',r.start_ayah,'endSurah',r.end_surah,'endAyah',r.end_ayah,'startPage',r.start_page,'endPage',r.end_page,'pages',r.pages_count,'mistakes',r.mistakes,'prompts',r.prompts,'quality',r.safety_percentage,'evaluation',r.evaluation,'scoringVersion',r.scoring_version,'points',r.points,'programScore',r.program_score) order by r.id) from recitations r join selected i using(student_id)),'[]'::jsonb),
 'behavior',coalesce((select jsonb_agg(jsonb_build_object('recordId',n.id,'sessionId',n.session_id,'studentId',n.student_id,'name',i.full_name,'track',i.track,'behavior',n.behavior,'score',n.behavior_score) order by n.id) from behavior n join selected i using(student_id)),'[]'::jsonb))
 end
$body$;
revoke all on function public.report_v2_atomic_session_candidate(uuid,date,date,text,text,uuid,text) from public,anon,authenticated;
grant execute on function public.report_v2_atomic_session_candidate(uuid,date,date,text,text,uuid,text) to authenticated;

-- Review-only: remaining staff family sources in a single statement.
-- Calls existing STABLE awards/competition domain endpoints as caller, never direct private table reads.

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

-- Install after both candidate sources; default to disabled by ACL.
-- No existing report RPC, table or role policy is modified.

revoke all on function public.report_v2_atomic_session_candidate(uuid,date,date,text,text,uuid,text),
 public.report_v2_atomic_special_candidate(uuid,date,date,text,text,text),
 halaqati_report_v2_competition_api.has_final_scope(uuid,uuid,integer)
 from public,anon,authenticated,service_role;
revoke all on schema halaqati_report_v2_competition_api from public,anon,authenticated,service_role;
create function public.report_v2_source_capabilities()
returns jsonb language sql stable security invoker set search_path='' as $$
 select jsonb_build_object('schemaVersion',1,'atomicSourcesEnabled',
 auth.uid() is not null
 and has_function_privilege(current_user,'public.report_v2_atomic_session_candidate(uuid,date,date,text,text,uuid,text)','EXECUTE')
 and has_function_privilege(current_user,'public.report_v2_atomic_special_candidate(uuid,date,date,text,text,text)','EXECUTE')
 and has_schema_privilege(current_user,'halaqati_report_v2_competition_api','USAGE')
 and coalesce((select has_function_privilege(current_user,p.oid,'EXECUTE') from pg_catalog.pg_proc p join pg_catalog.pg_namespace n on n.oid=p.pronamespace where n.nspname='halaqati_report_v2_competition_api' and p.proname='has_final_scope' and p.proargtypes='2950 2950 23'::oidvector),false),
 'official',false)
$$;
revoke all on function public.report_v2_source_capabilities() from public,anon,authenticated,service_role;
grant execute on function public.report_v2_source_capabilities() to authenticated;
notify pgrst,'reload schema';

commit;
