-- Review-only atomic visible evidence, not an official snapshot or roster proof.
-- Install only in a separate rehearsal database after Phase Four scope isolation.
begin;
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
commit;
