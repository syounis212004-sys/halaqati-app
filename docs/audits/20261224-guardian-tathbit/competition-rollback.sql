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
  if v_role is distinct from 'guardian'::public.app_role then raise exception 'guardian access only'; end if;
  if p_from is null or p_to is null or p_from > p_to then raise exception 'invalid date range'; end if;
  if not exists (select 1 from public.student_guardians sg join public.students s0 on s0.id = sg.student_id
                  where sg.student_id = p_student_id and sg.guardian_id = auth.uid() and s0.status = 'active') then
    raise exception 'student is not linked to this guardian';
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
$function$;
