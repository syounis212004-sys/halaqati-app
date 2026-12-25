-- Recover zeroed frozen phase results using only explicitly tagged in-period entries.
-- Preserve nonzero historical totals and existing RLS/scope validation.
create or replace function public.rc_phase_frozen_zero_guard()
returns trigger language plpgsql security invoker set search_path = '' as $$
declare v_pages numeric;
begin
  if new.status <> 'completed' then return new; end if;
  if coalesce(new.frozen_completed_pages,0) = 0 then
    select coalesce(sum(r.pages_count),0) into v_pages
    from public.smart_plan_phases ph
    join public.recitation_entries r on r.phase_id=ph.id and r.student_id=new.student_id
    join public.sessions s on s.id=r.session_id
    where ph.id=new.phase_id
      and (r.plan_id is null or r.plan_id=ph.plan_id)
      and s.session_date between coalesce(new.start_date_override,ph.start_date) and coalesce(new.end_date_override,ph.end_date)
      and ((ph.phase_type='hifz' and r.activity_type::text in ('hifz','new_hifz')) or (ph.phase_type='sard' and r.activity_type::text='sard'));
    if v_pages>0 then
      new.frozen_completed_pages := v_pages;
      if new.frozen_target_pages>0 then
        new.completion_percent := round(v_pages/new.frozen_target_pages*100,2);
      end if;
    end if;
  end if;
  if new.frozen_completed_pages>0 and new.frozen_target_pages>0 and coalesce(new.completion_percent,0)=0 then
    new.completion_percent := round(new.frozen_completed_pages/new.frozen_target_pages*100,2);
  end if;
  return new;
end;
$$;
revoke all on function public.rc_phase_frozen_zero_guard() from public, anon, authenticated;
drop trigger if exists zz_rc_phase_frozen_zero_guard on public.smart_plan_phase_states;
create trigger zz_rc_phase_frozen_zero_guard before insert or update on public.smart_plan_phase_states for each row execute function public.rc_phase_frozen_zero_guard();

-- Repair only explicitly provable zeros and mathematically impossible zero percentages.
with evidence as (
 select st.id, sum(r.pages_count) as actual
 from public.smart_plan_phase_states st
 join public.smart_plan_phases ph on ph.id=st.phase_id
 join public.smart_plans p on p.id=ph.plan_id
 join public.students student on student.id=st.student_id and student.halaqa_id=p.halaqa_id
 join public.recitation_entries r on r.phase_id=ph.id and r.student_id=st.student_id
 join public.sessions s on s.id=r.session_id
 where st.status='completed' and coalesce(st.frozen_completed_pages,0)=0
   and (p.scope_type<>'student' or p.student_id=student.id)
   and (p.scope_type<>'category' or p.category_id=student.category_id)
   and (r.plan_id is null or r.plan_id=ph.plan_id)
   and s.session_date between coalesce(st.start_date_override,ph.start_date) and coalesce(st.end_date_override,ph.end_date)
   and ((ph.phase_type='hifz' and r.activity_type::text in ('hifz','new_hifz')) or (ph.phase_type='sard' and r.activity_type::text='sard'))
 group by st.id having sum(r.pages_count)>0
)
update public.smart_plan_phase_states st
set frozen_completed_pages=e.actual,
    completion_percent=case when st.frozen_target_pages>0 then round(e.actual/st.frozen_target_pages*100,2) else st.completion_percent end,
    updated_at=now()
from evidence e where st.id=e.id;
update public.smart_plan_phase_states st set completion_percent=round(st.frozen_completed_pages/st.frozen_target_pages*100,2),updated_at=now()
where st.status='completed' and st.frozen_completed_pages>0 and st.frozen_target_pages>0 and st.completion_percent=0
and exists(select 1 from public.smart_plan_phases ph join public.smart_plans p on p.id=ph.plan_id join public.students s on s.id=st.student_id and s.halaqa_id=p.halaqa_id where ph.id=st.phase_id and (p.scope_type<>'student' or p.student_id=s.id) and (p.scope_type<>'category' or p.category_id=s.category_id));
