-- Forward migration: allow student role self-only access in guardian-scoped read RPCs

-- and enforce uniqueness on normalized non-empty students.national_id.

-- Safe helper: allows a guardian to read ONLY their linked children,
-- or a student to read ONLY their own row (s.user_id = auth.uid()).
CREATE OR REPLACE FUNCTION public.rc_can_read_student_self_or_guardian(p_student_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE SECURITY DEFINER
SET search_path TO 'public', 'pg_temp'
AS $function$
  SELECT (
    public.current_role() = 'guardian'::public.app_role
    AND EXISTS (
      SELECT 1 FROM public.student_guardians sg
      WHERE sg.student_id = p_student_id AND sg.guardian_id = auth.uid()
    )
  ) OR (
    public.current_role() = 'student'::public.app_role
    AND EXISTS (
      SELECT 1 FROM public.students s
      WHERE s.id = p_student_id AND s.user_id = auth.uid()
    )
  );
$function$;

CREATE OR REPLACE FUNCTION public.guardian_children()
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_result jsonb;
begin
  if public.current_role() = 'student'::public.app_role then
    select coalesce(jsonb_agg(jsonb_build_object(
        'id', s.id,
        'full_name', s.full_name,
        'status', s.status,
        'track_code', s.track_code,
        'halaqa_id', s.halaqa_id,
        'category_id', s.category_id,
        'primary_teacher_id', s.primary_teacher_id,
        'target_pages_weekly', s.target_pages_weekly,
        'target_review_pages_weekly', s.target_review_pages_weekly,
        'updated_at', s.updated_at
      ) order by s.full_name), '[]'::jsonb)
      into v_result
      from public.students s
     where s.user_id = auth.uid()
       and s.status = 'active';
    return v_result;
  end if;

  if public.current_role() is distinct from 'guardian'::public.app_role then
    raise exception 'guardian access only';
  end if;

  select coalesce(jsonb_agg(jsonb_build_object(
      'id', s.id,
      'full_name', s.full_name,
      'status', s.status,
      'track_code', s.track_code,
      'halaqa_id', s.halaqa_id,
      'category_id', s.category_id,
      'primary_teacher_id', s.primary_teacher_id,
      'target_pages_weekly', s.target_pages_weekly,
      'target_review_pages_weekly', s.target_review_pages_weekly,
      'updated_at', s.updated_at
    ) order by s.full_name), '[]'::jsonb)
    into v_result
    from public.student_guardians sg
    join public.students s on s.id = sg.student_id
   where sg.guardian_id = auth.uid()
     and s.status = 'active';

  return v_result;
end;
$function$
;

CREATE OR REPLACE FUNCTION public.guardian_child_overview(p_student_id uuid, p_today date DEFAULT CURRENT_DATE)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_student record;
  v_track text;
  v_is_program boolean;
  v_month_start date := date_trunc('month', p_today)::date;
  v_plan record;
  v_result jsonb;
begin
  if public.current_role() not in ('guardian'::public.app_role, 'student'::public.app_role) then
    raise exception 'guardian access only';
  end if;

  if not public.rc_can_read_student_self_or_guardian(p_student_id) then
    raise exception 'student is not linked to this account';
  end if;

  select s.id, s.full_name, s.track_code, s.status, s.halaqa_id, s.category_id,
         c.name as category_name, h.name as halaqa_name, h.halaqa_type
    into v_student
    from public.students s
    left join public.student_categories c on c.id = s.category_id
    left join public.halaqas h on h.id = s.halaqa_id
   where s.id = p_student_id and s.status = 'active';

  if v_student.id is null then raise exception 'student not found'; end if;
  v_is_program := coalesce(nullif(v_student.halaqa_type, ''), 'regular') <> 'regular';
  v_track := case
    when v_is_program then null
    when v_student.track_code = 'tathbit' then 'tathbit'
    else 'general_hifz'
  end;

  select p.id, p.plan_type, p.title, p.start_date, p.end_date, p.target_pages, p.settings
    into v_plan
    from public.smart_plans p
   where not v_is_program and p.status = 'active' and p.legacy is not true
     and p.halaqa_id = v_student.halaqa_id
     and (
       p.student_id = p_student_id
       or (p.scope_type = 'category' and p.category_id = v_student.category_id and p.halaqa_id = v_student.halaqa_id)
       or (p.scope_type = 'halaqa' and p.halaqa_id = v_student.halaqa_id)
     )
     and p_today between p.start_date and p.end_date
     and ((v_track = 'tathbit') = (p.plan_type = 'tathbit'))
   order by case
              when p.student_id = p_student_id then 3
              when p.scope_type = 'category' and p.category_id = v_student.category_id then 2
              when p.scope_type = 'halaqa' then 1
              else 0
            end desc,
            p.start_date desc
   limit 1;

  with rec as (
    select r.*, se.session_date,
           (lower(coalesce(r.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')) as accepted
      from public.recitation_entries r
      join public.sessions se on se.id = r.session_id and se.status <> 'cancelled'
     where r.student_id = p_student_id and se.halaqa_id = v_student.halaqa_id
       and (not v_is_program or r.activity_type::text in ('tilawah', 'test'))
       and se.session_date between least(v_month_start, coalesce(v_plan.start_date, v_month_start)) and p_today
  ), att as (
    select ar.status::text as status, se.session_date
      from public.attendance_records ar
      join public.sessions se on se.id = ar.session_id and se.status <> 'cancelled'
     where ar.student_id = p_student_id and se.halaqa_id = v_student.halaqa_id
       and se.session_date between v_month_start and p_today
  ), phase_summary as (
    select ph.phase_type,
           sum(coalesce(
             ps.target_pages_override,
             ps.frozen_target_pages,
             case when ph.goal_mode = 'juz' then ph.target_units * 20 else ph.target_pages end,
             0
           ))::numeric as target_pages
      from public.smart_plan_phases ph
      left join public.smart_plan_phase_states ps
        on ps.phase_id = ph.id and ps.student_id = p_student_id
     where v_plan.id is not null
       and ph.plan_id = v_plan.id
       and ph.status <> 'archived'
       and coalesce(ps.status, 'not_started') <> 'skipped'
     group by ph.phase_type
  ), plan_rec as (
    select r.*
    from rec r
    where v_plan.id is not null
      and r.accepted
      and r.session_date between v_plan.start_date and v_plan.end_date
      and (
        r.plan_id = v_plan.id
        or exists (select 1 from public.smart_plan_phases ph where ph.id = r.phase_id and ph.plan_id = v_plan.id)
        or (r.plan_id is null and r.phase_id is null) -- legacy/import fallback
      )
  ), facts as (
    select
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text = 'new_hifz'), 0)::numeric as month_hifz,
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text in ('review_near','review_far')), 0)::numeric as month_review,
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text = 'sard'), 0)::numeric as month_sard,
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text in ('tathbit','review_far') and v_track = 'tathbit'), 0)::numeric as month_tathbit,
      coalesce((select sum(pages_count) from plan_rec where activity_type::text = 'new_hifz'), 0)::numeric as plan_hifz,
      coalesce((select sum(pages_count) from plan_rec where activity_type::text = 'sard'), 0)::numeric as plan_sard,
      coalesce((select sum(pages_count) from plan_rec where activity_type::text in ('tathbit','review_far')), 0)::numeric as plan_tathbit,
      coalesce((select target_pages from phase_summary where phase_type = 'hifz'), v_plan.target_pages, 0)::numeric as hifz_target,
      coalesce((select target_pages from phase_summary where phase_type = 'sard'), 0)::numeric as sard_target,
      coalesce((select target_pages from phase_summary where phase_type = 'tathbit'), v_plan.target_pages, 0)::numeric as tathbit_target
  )
  select jsonb_build_object(
    'student', jsonb_build_object(
      'id', v_student.id, 'full_name', v_student.full_name, 'track', v_track,
      'category_name', v_student.category_name, 'halaqa_name', v_student.halaqa_name,
      'halaqa_id', v_student.halaqa_id, 'halaqa_type', coalesce(v_student.halaqa_type, 'regular')
    ),
    'today', jsonb_build_object(
      'session_exists', exists (select 1 from public.sessions se where se.halaqa_id = v_student.halaqa_id and se.session_date = p_today and se.status <> 'cancelled'),
      'session_started', exists (select 1 from public.sessions se where se.halaqa_id = v_student.halaqa_id and se.session_date = p_today and se.status in ('open','closed')),
      'attendance', (select a.status from att a where a.session_date = p_today limit 1),
      'recited', exists (select 1 from rec where session_date = p_today and activity_type::text <> 'test'),
      'pages', coalesce((select sum(pages_count) from rec where session_date = p_today), 0),
      'ranges', coalesce((
        select jsonb_agg(jsonb_build_object(
          'activity', activity_type, 'start_surah', start_surah, 'start_ayah', start_ayah,
          'end_surah', end_surah, 'end_ayah', end_ayah, 'pages', pages_count
        ) order by created_at) from rec where session_date = p_today
      ), '[]'::jsonb)
    ),
    'month', jsonb_build_object(
      'hifz', f.month_hifz, 'review', f.month_review, 'sard', f.month_sard, 'tathbit', f.month_tathbit,
      'points', coalesce((select sum(points) from rec where session_date >= v_month_start), 0),
      'quality', (select round(avg(safety_percentage), 1) from rec where session_date >= v_month_start and safety_percentage is not null),
      'mistakes', coalesce((select sum(mistakes) from rec where session_date >= v_month_start), 0),
      'present', (select count(*) from att where status in ('present','late')),
      'absent', (select count(*) from att where status = 'absent'),
      'excused', (select count(*) from att where status = 'excused'),
      'late', (select count(*) from att where status = 'late'),
      'sessions', (select count(*) from att)
    ),
    'plan', case when v_plan.id is null then null else jsonb_build_object(
      'id', v_plan.id, 'type', v_plan.plan_type, 'title', v_plan.title,
      'start_date', v_plan.start_date, 'end_date', v_plan.end_date,
      'target_pages', case when v_track = 'tathbit' then f.tathbit_target else f.hifz_target end,
      'done_pages', case when v_track = 'tathbit' then f.plan_tathbit else f.plan_hifz end,
      'sard_target_pages', f.sard_target,
      'activities', case
        when v_track = 'tathbit' then jsonb_build_array(
          jsonb_build_object('key','tathbit','label','التثبيت','target_pages',f.tathbit_target,'done_pages',f.plan_tathbit)
        )
        else jsonb_build_array(
          jsonb_build_object('key','hifz','label','الحفظ','target_pages',f.hifz_target,'done_pages',f.plan_hifz)
        ) || case when f.sard_target > 0 or f.plan_sard > 0 or exists (select 1 from phase_summary where phase_type='sard')
             then jsonb_build_array(jsonb_build_object('key','sard','label','السرد','target_pages',f.sard_target,'done_pages',f.plan_sard))
             else '[]'::jsonb end
      end
    ) end,
    'latest', coalesce((
      select jsonb_agg(x order by x->>'date' desc) from (
        select jsonb_build_object(
          'date', session_date, 'activity', activity_type, 'start_surah', start_surah, 'start_ayah', start_ayah,
          'end_surah', end_surah, 'end_ayah', end_ayah, 'pages', pages_count, 'evaluation', evaluation,
          'mistakes', mistakes, 'prompts', prompts, 'quality', safety_percentage
        ) as x from rec order by session_date desc, created_at desc limit 5
      ) t
    ), '[]'::jsonb),
    'updated_at', now()
  ) into v_result
  from facts f;

  return v_result;
end;
$function$
;

CREATE OR REPLACE FUNCTION public.guardian_child_photo(p_student_id uuid)
 RETURNS text
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if public.current_role() not in ('guardian'::public.app_role, 'student'::public.app_role) then
    raise exception 'guardian access only';
  end if;
  if not public.rc_can_read_student_self_or_guardian(p_student_id) then
    raise exception 'student is not linked to this account';
  end if;
  return (select s.photo_path from public.students s where s.id = p_student_id);
end $function$
;

CREATE OR REPLACE FUNCTION public.guardian_competition_board(p_student_id uuid, p_track text DEFAULT 'hifz'::text, p_scope text DEFAULT 'center'::text, p_period text DEFAULT 'month'::text)
 RETURNS TABLE(rank_no integer, total_students integer, student_id uuid, full_name text, category_name text, halaqa_name text, pages numeric, points numeric, is_my_child boolean, avg_pages numeric)
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_role public.app_role;
  v_category uuid;
  v_halaqa uuid;
begin
  v_role := public.current_role();
  if v_role not in ('guardian'::public.app_role, 'student'::public.app_role) then
    raise exception 'guardian access only';
  end if;
  if not (public.rc_can_read_student_self_or_guardian(p_student_id) and exists (select 1 from public.students s0 where s0.id = p_student_id and s0.status = 'active')) then
    raise exception 'student is not linked to this account';
  end if;

  if p_track not in ('hifz','review','sard') then raise exception 'invalid track'; end if;
  if p_scope not in ('center','category','halaqa') then raise exception 'invalid scope'; end if;
  if p_period not in ('day','month') then raise exception 'invalid period'; end if;

  select s0.category_id, s0.halaqa_id into v_category, v_halaqa
  from public.students s0 where s0.id = p_student_id;

  if p_scope = 'category' and v_category is null then return; end if;

  return query
  with eligible as (
    select s0.id, s0.full_name, s0.category_id, s0.halaqa_id,
           c.name as cat_name, h.name as hq_name
    from public.students s0
    left join public.student_categories c on c.id = s0.category_id
    join public.halaqas h on h.id = s0.halaqa_id
    where s0.status = 'active'
      and (
        p_scope = 'center'
        or (p_scope = 'category' and s0.category_id = v_category)
        or (p_scope = 'halaqa' and s0.halaqa_id = v_halaqa)
      )
  ), scored as (
    select e.id as sid, e.full_name as sname, e.cat_name, e.hq_name,
           coalesce(sum(case
             when se.id is not null and p_track = 'hifz' and r.activity_type = 'new_hifz'::public.activity_type then r.pages_count
             when se.id is not null and p_track = 'review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type) then r.pages_count
             when se.id is not null and p_track = 'sard' and r.activity_type = 'sard'::public.activity_type then r.pages_count
             else 0 end),0)::numeric as pg,
           coalesce(sum(case
             when se.id is not null and p_track = 'hifz' and r.activity_type = 'new_hifz'::public.activity_type then r.points
             when se.id is not null and p_track = 'review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type) then r.points
             when se.id is not null and p_track = 'sard' and r.activity_type = 'sard'::public.activity_type then r.points
             else 0 end),0)::numeric as pts
    from eligible e
    left join public.recitation_entries r on r.student_id = e.id
    left join public.sessions se on se.id = r.session_id
      and ((p_period = 'day' and se.session_date = current_date)
        or (p_period = 'month' and se.session_date >= date_trunc('month', current_date)::date
            and se.session_date < (date_trunc('month', current_date) + interval '1 month')::date))
    group by e.id, e.full_name, e.cat_name, e.hq_name
  ), ranked as (
    select sc.*,
           row_number() over(order by sc.pts desc, sc.pg desc, sc.sname asc)::int as rn,
           count(*) over()::int as cnt,
           avg(sc.pg) over()::numeric as avpg
    from scored sc
  ), mine as (
    select rr.rn as my_rank from ranked rr where rr.sid = p_student_id
  )
  select rr.rn, rr.cnt, rr.sid, rr.sname, rr.cat_name, rr.hq_name,
         rr.pg, rr.pts, (rr.sid = p_student_id), round(rr.avpg,2)
  from ranked rr cross join mine mm
  where rr.rn <= 5 or abs(rr.rn - mm.my_rank) <= 2
  order by rr.rn;
end;
$function$
;

CREATE OR REPLACE FUNCTION public.guardian_competition_board_range(p_student_id uuid, p_track text DEFAULT 'hifz'::text, p_scope text DEFAULT 'center'::text, p_from date DEFAULT CURRENT_DATE, p_to date DEFAULT CURRENT_DATE)
 RETURNS TABLE(rank_no integer, total_students integer, student_id uuid, full_name text, category_name text, halaqa_name text, pages numeric, points numeric, is_my_child boolean, avg_pages numeric)
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_role public.app_role; v_category uuid; v_halaqa uuid; v_program text;
begin
  v_role := public.current_role();
  if v_role not in ('guardian'::public.app_role, 'student'::public.app_role) then
    raise exception 'guardian access only';
  end if;
  if p_from is null or p_to is null or p_from > p_to then raise exception 'invalid date range'; end if;
  if not (public.rc_can_read_student_self_or_guardian(p_student_id) and exists (select 1 from public.students s0 where s0.id = p_student_id and s0.status = 'active')) then
    raise exception 'student is not linked to this account';
  end if;
  if p_scope not in ('center','category','halaqa') then raise exception 'invalid scope'; end if;

  select s0.category_id, s0.halaqa_id, case when s0.track_code = 'tathbit' then 'tathbit' else 'general_hifz' end
    into v_category, v_halaqa, v_program from public.students s0 where s0.id = p_student_id;

  -- The program track is the student's own; tathbit students only compete in tathbit.
  if v_program = 'tathbit' then p_track := 'tathbit';
  elsif p_track not in ('hifz','review','sard') then raise exception 'invalid track';
  end if;
  if p_scope = 'category' and v_category is null then return; end if;

  return query
  with eligible as (
    select s0.id, s0.full_name, c.name as cat_name, h.name as hq_name
      from public.students s0
      left join public.student_categories c on c.id = s0.category_id
      join public.halaqas h on h.id = s0.halaqa_id
     where s0.status = 'active'
       and (case when s0.track_code = 'tathbit' then 'tathbit' else 'general_hifz' end) = v_program
       and (p_scope = 'center' or (p_scope = 'category' and s0.category_id = v_category)
            or (p_scope = 'halaqa' and s0.halaqa_id = v_halaqa))
  ), scored as (
    select e.id as sid, e.full_name as sname, e.cat_name, e.hq_name,
           coalesce(sum(case when se.id is not null and (
                 (p_track = 'hifz' and r.activity_type = 'new_hifz'::public.activity_type)
              or (p_track = 'review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type))
              or (p_track = 'sard' and r.activity_type = 'sard'::public.activity_type)
              or (p_track = 'tathbit' and r.activity_type::text <> 'test'))
             then r.pages_count else 0 end),0)::numeric as pg,
           coalesce(sum(case when se.id is not null and (
                 (p_track = 'hifz' and r.activity_type = 'new_hifz'::public.activity_type)
              or (p_track = 'review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type))
              or (p_track = 'sard' and r.activity_type = 'sard'::public.activity_type)
              or (p_track = 'tathbit' and r.activity_type::text <> 'test'))
             then r.points else 0 end),0)::numeric as pts
      from eligible e
      left join public.recitation_entries r on r.student_id = e.id
      left join public.sessions se on se.id = r.session_id and se.status <> 'cancelled'
           and se.session_date between p_from and p_to
     group by e.id, e.full_name, e.cat_name, e.hq_name
  ), ranked as (
    select sc.*, row_number() over(order by sc.pts desc, sc.pg desc, sc.sname asc)::int as rn,
           count(*) over()::int as cnt, avg(sc.pg) over()::numeric as avpg
      from scored sc
  ), mine as (select rr.rn as my_rank from ranked rr where rr.sid = p_student_id)
  select rr.rn, rr.cnt, rr.sid, rr.sname, rr.cat_name, rr.hq_name, rr.pg, rr.pts, (rr.sid = p_student_id), round(rr.avpg,2)
    from ranked rr cross join mine mm
   where rr.rn <= 5 or abs(rr.rn - mm.my_rank) <= 2
   order by rr.rn;
end;
$function$
;

CREATE OR REPLACE FUNCTION public.rc18_can_view_student(p_student_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select public.rc_can_read_student_self_or_guardian(p_student_id)
      or public.rc18_can_manage_student(p_student_id);
$function$
;

CREATE OR REPLACE FUNCTION public.rc_guardian_activities_v12(p_student_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
begin
  if not public.rc_can_read_student_self_or_guardian(p_student_id) then
    raise exception 'لا تملك صلاحية عرض هذا الطالب' using errcode='42501';
  end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object('id',h.id,'name',h.name,'type',h.halaqa_type,'primary',s.halaqa_id=h.id)
      order by (s.halaqa_id=h.id) desc nulls last,h.name)
    from public.students s join public.halaqas h on h.id=s.halaqa_id or exists(
      select 1 from public.student_halaqa_memberships m where m.student_id=s.id and m.halaqa_id=h.id and m.status='active')
    where s.id=p_student_id and s.status='active'
  ),'[]'::jsonb);
end $function$
;

CREATE OR REPLACE FUNCTION public.rc_guardian_activity_overview_v12(p_student_id uuid, p_halaqa_id uuid, p_today date DEFAULT ((now() AT TIME ZONE 'Asia/Gaza'::text))::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
  v_student record;
  v_track text;
  v_is_program boolean;
  v_month_start date := date_trunc('month', p_today)::date;
  v_plan record;
  v_result jsonb;
begin
  if public.current_role() not in ('guardian'::public.app_role, 'student'::public.app_role) then
    raise exception 'guardian access only' using errcode='42501';
  end if;

  if not public.rc_can_read_student_self_or_guardian(p_student_id) then
    raise exception 'student is not linked to this account' using errcode='42501';
  end if;

  select s.id, s.full_name, s.track_code, s.status, h.id as halaqa_id,
         case when s.halaqa_id=h.id then s.category_id else null end as category_id,
         case when s.halaqa_id=h.id then c.name else null end as category_name, h.name as halaqa_name, h.halaqa_type
    into v_student
    from public.students s
    left join public.student_categories c on c.id = s.category_id
    join public.halaqas h on h.id = p_halaqa_id
   where s.id = p_student_id and s.status = 'active'
     and (s.halaqa_id=h.id or exists(select 1 from public.student_halaqa_memberships m
       where m.student_id=s.id and m.halaqa_id=h.id and m.status='active'));

  if v_student.id is null then raise exception 'student not found' using errcode='42501'; end if;
  v_is_program := coalesce(nullif(v_student.halaqa_type, ''), 'regular') <> 'regular';
  v_track := case
    when v_is_program then null
    when v_student.track_code = 'tathbit' then 'tathbit'
    else 'general_hifz'
  end;

  select p.id, p.plan_type, p.title, p.start_date, p.end_date, p.target_pages, p.settings
    into v_plan
    from public.smart_plans p
   where not v_is_program and p.status = 'active' and p.legacy is not true
     and p.halaqa_id = v_student.halaqa_id
     and (
       p.student_id = p_student_id
       or (p.scope_type = 'category' and p.category_id = v_student.category_id and p.halaqa_id = v_student.halaqa_id)
       or (p.scope_type = 'halaqa' and p.halaqa_id = v_student.halaqa_id)
     )
     and p_today between p.start_date and p.end_date
     and ((v_track = 'tathbit') = (p.plan_type = 'tathbit'))
   order by case
              when p.student_id = p_student_id then 3
              when p.scope_type = 'category' and p.category_id = v_student.category_id then 2
              when p.scope_type = 'halaqa' then 1
              else 0
            end desc,
            p.start_date desc
   limit 1;

  with rec as (
    select r.*, se.session_date,
           case when r.activity_type::text='tilawah' and se.session_type::text='tajweed' then 'tajweed' else r.activity_type::text end as report_activity,
           (lower(coalesce(r.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')) as accepted
      from public.recitation_entries r
      join public.sessions se on se.id = r.session_id and se.status <> 'cancelled'
     where r.student_id = p_student_id and se.halaqa_id = v_student.halaqa_id
       and (not v_is_program or r.activity_type::text in ('tilawah', 'test'))
       and se.session_date between least(v_month_start, coalesce(v_plan.start_date, v_month_start)) and p_today
  ), att as (
    select ar.status::text as status, se.session_date
      from public.attendance_records ar
      join public.sessions se on se.id = ar.session_id and se.status <> 'cancelled'
     where ar.student_id = p_student_id and se.halaqa_id = v_student.halaqa_id
       and se.session_date between v_month_start and p_today
  ), phase_summary as (
    select ph.phase_type,
           sum(coalesce(
             ps.target_pages_override,
             ps.frozen_target_pages,
             case when ph.goal_mode = 'juz' then ph.target_units * 20 else ph.target_pages end,
             0
           ))::numeric as target_pages
      from public.smart_plan_phases ph
      left join public.smart_plan_phase_states ps
        on ps.phase_id = ph.id and ps.student_id = p_student_id
     where v_plan.id is not null
       and ph.plan_id = v_plan.id
       and ph.status <> 'archived'
       and coalesce(ps.status, 'not_started') <> 'skipped'
     group by ph.phase_type
  ), plan_rec as (
    select r.*
    from rec r
    where v_plan.id is not null
      and r.accepted
      and r.session_date between v_plan.start_date and v_plan.end_date
      and (
        r.plan_id = v_plan.id
        or exists (select 1 from public.smart_plan_phases ph where ph.id = r.phase_id and ph.plan_id = v_plan.id)
        or (r.plan_id is null and r.phase_id is null) -- legacy/import fallback
      )
  ), facts as (
    select
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text = 'new_hifz'), 0)::numeric as month_hifz,
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text in ('review_near','review_far')), 0)::numeric as month_review,
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text = 'sard'), 0)::numeric as month_sard,
      coalesce((select sum(pages_count) from rec where accepted and session_date >= v_month_start and activity_type::text in ('tathbit','review_far') and v_track = 'tathbit'), 0)::numeric as month_tathbit,
      coalesce((select sum(pages_count) from plan_rec where activity_type::text = 'new_hifz'), 0)::numeric as plan_hifz,
      coalesce((select sum(pages_count) from plan_rec where activity_type::text = 'sard'), 0)::numeric as plan_sard,
      coalesce((select sum(pages_count) from plan_rec where activity_type::text in ('tathbit','review_far')), 0)::numeric as plan_tathbit,
      coalesce((select target_pages from phase_summary where phase_type = 'hifz'), v_plan.target_pages, 0)::numeric as hifz_target,
      coalesce((select target_pages from phase_summary where phase_type = 'sard'), 0)::numeric as sard_target,
      coalesce((select target_pages from phase_summary where phase_type = 'tathbit'), v_plan.target_pages, 0)::numeric as tathbit_target
  )
  select jsonb_build_object(
    'student', jsonb_build_object(
      'id', v_student.id, 'full_name', v_student.full_name, 'track', v_track,
      'category_name', v_student.category_name, 'halaqa_name', v_student.halaqa_name,
      'halaqa_id', v_student.halaqa_id, 'halaqa_type', coalesce(v_student.halaqa_type, 'regular')
    ),
    'today', jsonb_build_object(
      'session_exists', exists (select 1 from public.sessions se where se.halaqa_id = v_student.halaqa_id and se.session_date = p_today and se.status <> 'cancelled'),
      'session_started', exists (select 1 from public.sessions se where se.halaqa_id = v_student.halaqa_id and se.session_date = p_today and se.status in ('open','closed')),
      'attendance', (select a.status from att a where a.session_date = p_today limit 1),
      'recited', exists (select 1 from rec where session_date = p_today and activity_type::text <> 'test'),
      'pages', coalesce((select sum(pages_count) from rec where session_date = p_today), 0),
      'ranges', coalesce((
        select jsonb_agg(jsonb_build_object(
          'activity', report_activity, 'start_surah', start_surah, 'start_ayah', start_ayah,
          'end_surah', end_surah, 'end_ayah', end_ayah, 'pages', pages_count
        ) order by created_at) from rec where session_date = p_today
      ), '[]'::jsonb)
    ),
    'month', jsonb_build_object(
      'hifz', f.month_hifz, 'review', f.month_review, 'sard', f.month_sard, 'tathbit', f.month_tathbit,
      'points', coalesce((select sum(points) from rec where session_date >= v_month_start), 0),
      'quality', (select round(avg(safety_percentage), 1) from rec where session_date >= v_month_start and safety_percentage is not null),
      'mistakes', coalesce((select sum(mistakes) from rec where session_date >= v_month_start), 0),
      'present', (select count(*) from att where status in ('present','late')),
      'absent', (select count(*) from att where status = 'absent'),
      'excused', (select count(*) from att where status = 'excused'),
      'late', (select count(*) from att where status = 'late'),
      'sessions', (select count(*) from att)
    ),
    'plan', case when v_plan.id is null then null else jsonb_build_object(
      'id', v_plan.id, 'type', v_plan.plan_type, 'title', v_plan.title,
      'start_date', v_plan.start_date, 'end_date', v_plan.end_date,
      'target_pages', case when v_track = 'tathbit' then f.tathbit_target else f.hifz_target end,
      'done_pages', case when v_track = 'tathbit' then f.plan_tathbit else f.plan_hifz end,
      'sard_target_pages', f.sard_target,
      'activities', case
        when v_track = 'tathbit' then jsonb_build_array(
          jsonb_build_object('key','tathbit','label','التثبيت','target_pages',f.tathbit_target,'done_pages',f.plan_tathbit)
        )
        else jsonb_build_array(
          jsonb_build_object('key','hifz','label','الحفظ','target_pages',f.hifz_target,'done_pages',f.plan_hifz)
        ) || case when f.sard_target > 0 or f.plan_sard > 0 or exists (select 1 from phase_summary where phase_type='sard')
             then jsonb_build_array(jsonb_build_object('key','sard','label','السرد','target_pages',f.sard_target,'done_pages',f.plan_sard))
             else '[]'::jsonb end
      end
    ) end,
    'latest', coalesce((
      select jsonb_agg(x order by x->>'date' desc) from (
        select jsonb_build_object(
          'date', session_date, 'activity', report_activity, 'start_surah', start_surah, 'start_ayah', start_ayah,
          'end_surah', end_surah, 'end_ayah', end_ayah, 'pages', pages_count, 'evaluation', evaluation,
          'mistakes', mistakes, 'prompts', prompts, 'quality', safety_percentage
        ) as x from rec order by session_date desc, created_at desc limit 5
      ) t
    ), '[]'::jsonb),
    'updated_at', now()
  ) into v_result
  from facts f;

  return v_result || jsonb_build_object('educational_assessments', coalesce((
    select jsonb_agg(x.row order by x.session_date desc) from (
      select se.session_date, jsonb_build_object('session_id',a.session_id,'metric',a.metric,'score',a.score,
          'sessions',jsonb_build_object('session_date',se.session_date,'title',se.title,'halaqa_id',se.halaqa_id,
            'halaqas',jsonb_build_object('name',v_student.halaqa_name))) as row
      from public.educational_assessments a join public.sessions se on se.id=a.session_id
      where a.student_id=p_student_id and se.halaqa_id=p_halaqa_id and se.status<>'cancelled'
        and se.session_date between v_month_start and p_today
      order by se.session_date desc, a.metric limit 300
    ) x
  ), '[]'::jsonb));
end;
$function$
;

CREATE UNIQUE INDEX IF NOT EXISTS students_national_id_norm_uidx
  ON public.students (regexp_replace(national_id, '\D', '', 'g'))
  WHERE nullif(regexp_replace(coalesce(national_id, ''), '\D', '', 'g'), '') IS NOT NULL;
