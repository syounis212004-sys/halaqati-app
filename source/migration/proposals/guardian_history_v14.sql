-- Review only. Same access predicate as v13, including secondary memberships.
begin;
create or replace function public.rc_guardian_activity_overview_v14(p_student_id uuid,p_halaqa_id uuid)
returns jsonb language plpgsql stable security definer set search_path=pg_catalog as $$
declare
 day_gaza date := (now() at time zone 'Asia/Gaza')::date;
 base jsonb;
 last_session jsonb;
 actual jsonb;
 program boolean;
begin
 base := public.rc_guardian_activity_overview_v13(p_student_id,p_halaqa_id,day_gaza);
 if p_student_id is null or p_halaqa_id is null
    or base#>>'{student,id}' is distinct from p_student_id::text
    or base#>>'{student,halaqa_id}' is distinct from p_halaqa_id::text then
    raise exception 'scope denied' using errcode='42501';
 end if;
 program := coalesce(nullif(base#>>'{student,halaqa_type}',''),'regular') <> 'regular';
 select jsonb_build_object('date',s.session_date,'attendance',a.status,
    'recited',exists(select from public.recitation_entries r where r.session_id=s.id
       and r.student_id=p_student_id and r.pages_count>0
       and (not program or r.activity_type::text in ('tilawah','test'))))
 into last_session
 from public.sessions s left join public.attendance_records a
 on a.session_id=s.id and a.student_id=p_student_id
 where s.halaqa_id=p_halaqa_id and s.status='closed' and s.session_date<=day_gaza
 order by s.session_date desc,s.start_time desc nulls last,s.created_at desc,s.id desc limit 1;
 select jsonb_build_object('entry_id',r.id,'date',s.session_date,'activity',
     case when r.activity_type::text='tilawah' and s.session_type::text='tajweed' then 'tajweed' else r.activity_type::text end,
     'start_surah',r.start_surah,'start_ayah',r.start_ayah,'end_surah',r.end_surah,'end_ayah',r.end_ayah,
     'start_page',r.start_page,'end_page',r.end_page,'pages',r.pages_count,
     'quality',r.safety_percentage,'mistakes',r.mistakes,'prompts',r.prompts)
 into actual from public.recitation_entries r join public.sessions s on s.id=r.session_id
 where r.student_id=p_student_id and s.halaqa_id=p_halaqa_id and s.status in ('open','closed')
   and s.session_date<=day_gaza and r.pages_count>0
   and (not program or r.activity_type::text in ('tilawah','test'))
 order by s.session_date desc,r.created_at desc,r.id desc limit 1;
 return base || jsonb_build_object('last_session',last_session,'last_actual',actual);
end $$;
revoke all on function public.rc_guardian_activity_overview_v14(uuid,uuid) from public,anon;
grant execute on function public.rc_guardian_activity_overview_v14(uuid,uuid) to authenticated;
commit;
-- Rollback: drop function public.rc_guardian_activity_overview_v14(uuid,uuid);
