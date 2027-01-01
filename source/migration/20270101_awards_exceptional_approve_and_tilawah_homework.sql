-- Allow exceptional monthly awards approval with required reason (3..1000 chars)
-- and expose non-scoring tilawah_assessment.homework_done in guardian overview v13.

CREATE OR REPLACE FUNCTION halaqati_awards_private.review_snapshot(
  p_month date,
  p_halaqa uuid,
  p_track text,
  p_expected bigint,
  p_action text,
  p_student uuid,
  p_reason text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO ''
AS $function$
declare m date; latest halaqati_awards_private.runs%rowtype; actor_role text;
begin
 m:=halaqati_awards_private.month_key(p_month);
 actor_role:=halaqati_awards_private.scope_role(p_halaqa);
 if actor_role is null or actor_role not in ('admin','staff') or (actor_role='staff' and p_action is distinct from 'suggest') then raise exception 'not allowed' using errcode='42501'; end if;
 if p_action not in ('exclude','restore','approve','suggest') or p_action is null or p_reason is null or length(btrim(p_reason)) not between 3 and 1000 then raise exception 'invalid review' using errcode='22023'; end if;
 perform halaqati_awards_private.lock_scope(m,p_halaqa,p_track);
 select * into latest from halaqati_awards_private.runs where month=m and halaqa_id=p_halaqa and track=p_track order by id desc limit 1;
 if latest.id is null or latest.id is distinct from p_expected then raise exception 'results changed; reload' using errcode='40001'; end if;
 if p_action<>'suggest' and exists(select 1 from public.monthly_award_months where month=m and status='approved') then raise exception 'legacy approved month preserved' using errcode='55000'; end if;
 if p_action<>'suggest' and latest.status<>'draft' then raise exception 'reopen approved scope first' using errcode='55000'; end if;
 if p_action<>'approve' and not exists(select 1 from halaqati_awards_private.results where run_id=latest.id and student_id=p_student) then raise exception 'student outside result scope' using errcode='42501'; end if;
 if p_action='approve' then
  if halaqati_awards_private.v29131_archive_changed(m,p_halaqa,p_track,latest.computed_at) then raise exception 'archive changed; recompute draft' using errcode='55000'; end if;
  if m>=date_trunc('month',current_date)::date then raise exception 'current month is preliminary' using errcode='55000'; end if;
  if not exists(select 1 from halaqati_awards_private.results where run_id=latest.id) then raise exception 'empty scope' using errcode='55000'; end if;
  update halaqati_awards_private.runs set status='approved',approved_by=auth.uid(),approved_at=clock_timestamp() where id=latest.id;
  insert into halaqati_awards_private.review_log(month,halaqa_id,track,action,reason,actor,run_id)
  values(m,p_halaqa,p_track,'approve',btrim(p_reason),auth.uid(),latest.id);
  return halaqati_awards_private.read_snapshot(m,p_halaqa,p_track);
 end if;
 insert into halaqati_awards_private.review_log(month,halaqa_id,track,student_id,action,reason,actor,run_id)
 values(m,p_halaqa,p_track,p_student,p_action,btrim(p_reason),auth.uid(),latest.id);
 if p_action in ('exclude','restore') then return halaqati_awards_private.compute_snapshot(m,p_halaqa,p_track,latest.id); end if;
 return halaqati_awards_private.read_snapshot(m,p_halaqa,p_track);
end $function$;

CREATE OR REPLACE FUNCTION public.rc_guardian_activity_overview_v13(
  p_student_id uuid,
  p_halaqa_id uuid,
  p_today date DEFAULT ((now() AT TIME ZONE 'Asia/Gaza'::text))::date
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $function$
declare base jsonb; summary jsonb;
begin
  if auth.uid() is null or public.current_role() is distinct from 'guardian'::public.app_role then
    raise exception 'guardian only' using errcode='42501';
  end if;
  base:=public.rc_guardian_activity_overview_v12(p_student_id,p_halaqa_id,p_today);
  select coalesce(jsonb_agg(jsonb_build_object(
    'date',x.session_date,'quality',x.safety_percentage,'major',greatest(coalesce(x.mistakes,0),0),
    'minor',case when jsonb_typeof(x.a->'lahn_khafi')='number' then least(greatest((x.a->>'lahn_khafi')::numeric,0),100000) else null end,
    'ward_reviewed',case when jsonb_typeof(x.a->'ward_reviewed')='boolean' then x.a->'ward_reviewed' else null end,
    'homework_done',case when jsonb_typeof(x.a->'homework_done')='boolean' then x.a->'homework_done' else null end,
    'corrected',coalesce((select count(*) from jsonb_array_elements(case when jsonb_typeof(x.a->'marks')='array' then x.a->'marks' else '[]'::jsonb end) m where m->>'correction_state'='corrected'),0),
    'followed',case when jsonb_typeof(x.a->'followed_refs')='array' then jsonb_array_length(x.a->'followed_refs') else 0 end
  ) order by x.session_date desc,x.created_at desc),'[]'::jsonb) into summary
  from (
    select s.session_date,r.created_at,r.safety_percentage,r.mistakes,r.selection_data->'tilawah_assessment' a
    from public.recitation_entries r join public.sessions s on s.id=r.session_id
    where r.student_id=p_student_id and s.halaqa_id=p_halaqa_id and s.status::text<>'cancelled'
      and r.activity_type::text='tilawah' and s.session_date<=p_today
    order by s.session_date desc,r.created_at desc limit 5
  ) x;
  return base || jsonb_build_object('tilawah_summary',summary);
end $function$;
