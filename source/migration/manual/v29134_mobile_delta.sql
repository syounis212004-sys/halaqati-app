-- Android local-first candidate. Apply only after the role and runtime fixtures pass.
-- A visible-set manifest is deliberately used instead of exposing private change-log IDs.
-- It checks current RLS on every call, including permission loss, edits, and deletion.
-- The server hashes visible projected rows; this reduces transfer, not necessarily server CPU.
create or replace function public.rc_mobile_delta_v1(
 p_dataset text, p_known jsonb default '{}'::jsonb, p_from date default null, p_to date default null
) returns jsonb language plpgsql stable security invoker set search_path='' as $fn$
declare projection text; response jsonb; ceiling int;
begin
 if auth.uid() is null or public.rc_change_head()<0 then
  raise exception 'sync authorization required' using errcode='42501';
 end if;
 if p_known is null or jsonb_typeof(p_known)<>'object' or octet_length(p_known::text)>8000000 then
  raise exception 'invalid sync manifest' using errcode='22023';
 end if;
 case p_dataset
 when 'students' then
  ceiling:=20000;
  projection:='select id,full_name,user_id,halaqa_id,primary_teacher_id,date_of_birth,phone,guardian_phone,enrollment_date,status,notes,target_pages_weekly,target_review_pages_weekly,created_at,updated_at,guardian_email,gender,national_id,program_name,school_grade,address,category_id,track_code,withdrawn_at,withdrawn_by,donor_contact_allowed,association_id from public.students order by full_name,id limit 20001';
 when 'halaqas_summary' then
  ceiling:=200;
  projection:='select id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on from public.halaqas order by name,id limit 200';
 when 'categories_summary' then
  ceiling:=500;
  projection:='select id,halaqa_id,name,active from public.student_categories order by name,id limit 500';
 when 'memberships' then
  ceiling:=2000;
  projection:='select * from public.student_halaqa_memberships order by created_at,id limit 2000';
 when 'sessions' then
  ceiling:=300;
  projection:='select * from public.sessions where status<>''cancelled'' order by session_date desc,id limit 300';
 when 'plans' then
  ceiling:=50000;
  projection:='select * from public.smart_plans order by updated_at desc,id limit 50001';
 when 'phases' then
  ceiling:=50000;
  projection:='select * from public.smart_plan_phases order by plan_id,phase_order,id limit 50001';
 when 'states' then
  ceiling:=5000;
  projection:='select * from public.smart_plan_phase_states order by updated_at desc,id limit 5001';
 when 'events' then
  ceiling:=60000;
  projection:='select id,client_event_id,plan_id,phase_id,student_id,event_type,payload,event_date,created_at from public.smart_plan_events order by created_at desc,id limit 60001';
 when 'plan_recitations' then
  ceiling:=60000;
  if p_from is null or p_to is null or p_from>p_to then raise exception 'invalid evidence range' using errcode='22023'; end if;
  projection:='select r.id,r.session_id,r.student_id,r.phase_id,r.plan_id,r.activity_type,r.input_method,r.start_surah,r.start_ayah,r.end_surah,r.end_ayah,r.start_page,r.end_page,r.pages_count,r.evaluation,r.mistakes,r.prompts,r.selection_data,r.created_at,jsonb_build_object(''session_date'',s.session_date,''status'',s.status) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id where s.session_date between $1 and $2 order by r.created_at desc,r.id limit 60001';
 when 'dashboard_recitations' then
  ceiling:=1200;
  projection:='select r.id,r.session_id,r.student_id,r.activity_type,r.pages_count,r.mistakes,r.prompts,r.evaluation,r.safety_percentage,r.created_at,jsonb_build_object(''session_date'',s.session_date) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id order by r.created_at desc,r.id limit 1200';
 else raise exception 'unsupported sync dataset' using errcode='22023';
 end case;
 execute format($query$
  with visible as materialized (select q.id::text id,to_jsonb(q) payload from (%s) q),
  versioned as materialized (select id,payload,md5(payload::text) version from visible)
  select jsonb_build_object(
    'count',(select count(*) from versioned),
    'upserts',coalesce((select jsonb_agg(jsonb_build_object('id',id,'version',version,'row',payload)) from versioned where ($3->>id) is distinct from version),'[]'::jsonb),
    'deletes',coalesce((select jsonb_agg(k) from jsonb_object_keys($3) k where not exists(select 1 from versioned v where v.id=k)),'[]'::jsonb))
 $query$,projection) into response using p_from,p_to,p_known;
 if (response->>'count')::int>ceiling then raise exception 'sync dataset exceeds verified window' using errcode='54000'; end if;
 return response;
end $fn$;
revoke all on function public.rc_mobile_delta_v1(text,jsonb,date,date) from public,anon;
grant execute on function public.rc_mobile_delta_v1(text,jsonb,date,date) to authenticated;
