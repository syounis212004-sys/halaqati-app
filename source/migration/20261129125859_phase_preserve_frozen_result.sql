CREATE OR REPLACE FUNCTION public.rc_phase_frozen_zero_guard()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO ''
AS $function$
declare v_pages numeric;
begin
  if new.status <> 'completed' then return new; end if;
  -- A stale offline client must not erase a previously frozen result.
  -- An intentional recomputation can reopen the phase first.
  if tg_op = 'UPDATE' then
    if old.status = 'completed' and old.frozen_completed_pages > 0
       and coalesce(new.frozen_completed_pages,0) = 0
       and new.phase_id = old.phase_id and new.student_id = old.student_id
       and new.start_date_override is not distinct from old.start_date_override
       and new.end_date_override is not distinct from old.end_date_override then
      new.frozen_completed_pages := old.frozen_completed_pages;
      new.frozen_target_pages := coalesce(new.frozen_target_pages,old.frozen_target_pages);
      new.completion_percent := case when new.frozen_target_pages > 0
        then round(new.frozen_completed_pages/new.frozen_target_pages*100,2)
        else old.completion_percent end;
      return new;
    end if;
  end if;
  if coalesce(new.frozen_completed_pages,0) = 0 then
    select coalesce(sum(r.pages_count),0) into v_pages
    from public.smart_plan_phases ph
    join public.recitation_entries r on r.phase_id=ph.id and r.student_id=new.student_id
    join public.sessions s on s.id=r.session_id
    where ph.id=new.phase_id
      and (r.plan_id is null or r.plan_id=ph.plan_id)
      and s.status::text is distinct from 'cancelled'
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
$function$
;
revoke all on function public.rc_phase_frozen_zero_guard() from public, anon, authenticated;
