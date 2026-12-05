-- CI ONLY; extracted exact R2 performance-only rollback.
\set ON_ERROR_STOP on
DO $$ BEGIN IF current_database()<>'a12_fixture' THEN RAISE EXCEPTION 'Disposable database required'; END IF; END $$;
BEGIN;
SET LOCAL lock_timeout='3s';
CREATE OR REPLACE FUNCTION public.can_view_profile(pid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select coalesce(pid=auth.uid(),false) or ((select public."current_role"()) is not null and (public.is_admin()
  or exists(
    select 1 from public.students s
    where public.can_access_student(s.id)
      and (
        s.user_id=pid
        or s.primary_teacher_id=pid
        or exists(select 1 from public.student_guardians sg where sg.student_id=s.id and sg.guardian_id=pid)
        or exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=s.halaqa_id and ht.teacher_id=pid)
        or (coalesce(public.current_role()::text,'')<>'supervisor' and (
             exists(select 1 from public.halaqa_supervisors hs where hs.halaqa_id=s.halaqa_id and hs.supervisor_id=pid)
             or exists(select 1 from public.halaqas h where h.id=s.halaqa_id and h.supervisor_id=pid)))
      )
  )))
$function$;
ALTER POLICY smart_plan_phase_states_select_access ON public.smart_plan_phase_states
USING (public.rc2750_can_manage_plan_phase(phase_id) OR EXISTS
  (SELECT 1 FROM public.student_guardians sg WHERE sg.student_id=smart_plan_phase_states.student_id AND sg.guardian_id=(SELECT auth.uid())));
CREATE OR REPLACE FUNCTION public.rc_mobile_delta_v2(p_dataset text, p_cursor text DEFAULT NULL::text, p_from date DEFAULT NULL::date, p_to date DEFAULT NULL::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SET search_path TO ''
AS $function$
declare projection text; ceiling int; meta jsonb; state jsonb; ver text; dep text; scope text;
 phase text; old_snapshot pg_snapshot; target_snapshot pg_snapshot; last_id uuid; total int:=0;
 page jsonb; more boolean; n int; inserted int; next_id uuid; new_cursor text; issued bigint;
 fallback constant jsonb:='{"fallback_required":true}'::jsonb;
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 meta:=rc_internal.mobile_meta();
 if coalesce((meta->>'fallback_required')::boolean,true) then return fallback; end if;
 if p_dataset<>'plan_recitations' and (p_from is not null or p_to is not null) then raise exception 'unexpected evidence window' using errcode='22023'; end if;
 case p_dataset
 when 'students' then
  ceiling:=20000;
  projection:='select id,full_name,user_id,halaqa_id,primary_teacher_id,date_of_birth,phone,guardian_phone,enrollment_date,status,notes,target_pages_weekly,target_review_pages_weekly,created_at,updated_at,guardian_email,gender,national_id,program_name,school_grade,address,category_id,track_code,withdrawn_at,withdrawn_by,donor_contact_allowed,association_id from public.students';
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
  projection:='select * from public.smart_plans';
 when 'phases' then
  ceiling:=50000;
  projection:='select * from public.smart_plan_phases';
 when 'states' then
  ceiling:=5000;
  projection:='select * from public.smart_plan_phase_states';
 when 'events' then
  ceiling:=60000;
  projection:='select id,client_event_id,plan_id,phase_id,student_id,event_type,payload,event_date,created_at from public.smart_plan_events';
 when 'plan_recitations' then
  ceiling:=60000;
  if p_from is null or p_to is null or p_from>p_to then raise exception 'invalid evidence range' using errcode='22023'; end if;
  projection:='select r.id,r.session_id,r.student_id,r.phase_id,r.plan_id,r.activity_type,r.input_method,r.start_surah,r.start_ayah,r.end_surah,r.end_ayah,r.start_page,r.end_page,r.pages_count,r.evaluation,r.mistakes,r.prompts,r.selection_data,r.created_at,jsonb_build_object(''session_date'',s.session_date,''status'',s.status) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id where s.session_date between $1 and $2';
 when 'dashboard_recitations' then
  ceiling:=1200;
  projection:='select r.id,r.session_id,r.student_id,r.activity_type,r.pages_count,r.mistakes,r.prompts,r.evaluation,r.safety_percentage,r.created_at,jsonb_build_object(''session_date'',s.session_date) sessions from public.recitation_entries r join public.sessions s on s.id=r.session_id order by r.created_at desc,r.id limit 1200';
 else raise exception 'unsupported sync dataset' using errcode='22023';
 end case;

 scope:=meta->>'scope_hash'; ver:=meta->'versions'->>p_dataset; dep:=meta->>'recitation_deps';
 issued:=extract(epoch from now())::bigint;
 target_snapshot:=pg_current_snapshot();
 if length(target_snapshot::text)>850 then return fallback; end if;
 if p_cursor is null then
  phase:='snapshot';
 else
  state:=rc_internal.mobile_open(p_cursor);
  if state is null or state->>'dataset' is distinct from p_dataset or state->>'scope' is distinct from scope
   or state->>'from' is distinct from p_from::text or state->>'to' is distinct from p_to::text
   or not (state ? 'issued') or (state->>'issued')::bigint < issued-2592000 then return fallback; end if;
  phase:=state->>'phase'; total:=(state->>'count')::int;
  if total is null or total<0 or total>ceiling then return fallback; end if;
  if phase='ready' then
   if state->>'version'=ver then
    return jsonb_build_object('fallback_required',false,'snapshot',false,'cursor',p_cursor,'has_more',false,'count',total,'upserts','[]'::jsonb,'deletes','[]'::jsonb);
   end if;
   if p_dataset<>'plan_recitations' or state->>'deps' is distinct from dep then return fallback; end if;
   phase:='delta'; old_snapshot:=(state->>'snapshot')::pg_snapshot;
  elsif phase in ('snapshot','delta') then
   -- A page never mixes two data versions; the client discards partial windows on fallback.
   if state->>'version' is distinct from ver or state->>'deps' is distinct from dep then return fallback; end if;
   target_snapshot:=(state->>'snapshot')::pg_snapshot;
   last_id:=(state->>'last')::uuid;
   if phase='delta' then old_snapshot:=(state->>'old_snapshot')::pg_snapshot; end if;
  else return fallback;
  end if;
 end if;
 if phase='delta' then
  if old_snapshot is null or length(old_snapshot::text)>850 then return fallback; end if;
  execute format($delta$
   with changed as materialized (
    select row_id::uuid id,bool_or(mobile_op='I') inserted
    from rc_internal.change_log
    where tbl='recitation_entries' and mobile_op in ('I','U')
      and mobile_xid>=pg_snapshot_xmin($4) and not pg_visible_in_snapshot(mobile_xid,$4)
      and pg_visible_in_snapshot(mobile_xid,$5)
    group by row_id
   ), candidates as materialized (
    select q.id,to_jsonb(q) payload,c.inserted
    from changed c join (%s) q on q.id=c.id
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*) filter(where inserted),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $delta$,projection) into page using p_from,p_to,last_id,old_snapshot,target_snapshot;
 else
  execute format($snapshot$
   with candidates as materialized (
    select q.id,to_jsonb(q) payload from (%s) q
    where ($3 is null or q.id>$3) order by q.id limit 501
   ), part as (select * from candidates order by id limit 500)
   select jsonb_build_object('more',(select count(*)>500 from candidates),'n',count(*),
    'inserted',count(*),'last',(array_agg(id order by id desc))[1],
    'rows',coalesce(jsonb_agg(jsonb_build_object('id',id,'version',md5(payload::text),'row',payload) order by id),'[]'::jsonb)) from part
  $snapshot$,projection) into page using p_from,p_to,last_id;
 end if;
 more:=(page->>'more')::boolean; n:=(page->>'n')::int; inserted:=(page->>'inserted')::int;
 next_id:=(page->>'last')::uuid; total:=total+inserted;
 if total>ceiling then raise exception 'sync dataset exceeds verified window' using errcode='54000'; end if;
 if more and (n<>500 or next_id is null) then raise exception 'invalid sync page' using errcode='22000'; end if;
 new_cursor:=rc_internal.mobile_seal(jsonb_build_object('owner',auth.uid(),'dataset',p_dataset,
  'scope',scope,'from',p_from,'to',p_to,'version',ver,'deps',dep,
  'phase',case when more then phase else 'ready' end,'snapshot',target_snapshot::text,
  'old_snapshot',case when more and phase='delta' then old_snapshot::text else null end,
  'last',case when more then next_id else null end,'count',total,'issued',issued));
 if new_cursor is null then return fallback; end if;
 return jsonb_build_object('fallback_required',false,'snapshot',phase='snapshot','cursor',new_cursor,
  'has_more',more,'count',case when more then null else total end,'upserts',page->'rows','deletes','[]'::jsonb);
end $function$;
CREATE OR REPLACE FUNCTION public.rc_mobile_delta_batch_v2(p_requests jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE
 SET search_path TO ''
AS $function$
declare item record; result jsonb:='{}';
begin
 if auth.uid() is null then raise exception 'sync authorization required' using errcode='42501'; end if;
 if p_requests is null or jsonb_typeof(p_requests)<>'object' or octet_length(p_requests::text)>16000 then raise exception 'invalid batch' using errcode='22023'; end if;
 for item in select key,value from jsonb_each(p_requests) loop
  if item.key not in ('halaqas_summary','categories_summary','memberships') or jsonb_typeof(item.value)<>'object' then raise exception 'invalid batch dataset' using errcode='22023'; end if;
  result:=result||jsonb_build_object(item.key,public.rc_mobile_delta_v2(item.key,item.value->>'cursor',null,null));
 end loop;
 return jsonb_build_object('datasets',result);
end $function$;
DROP FUNCTION rc_internal.a12_mobile_dispatch_v2(jsonb);
UPDATE rc_internal.mobile_sync_config SET epoch=gen_random_uuid() WHERE singleton;
COMMIT;
