-- Correct only demonstrably stale zero completion events, preserving the original payload.
update public.smart_plan_events e
set payload = coalesce(e.payload,'{}'::jsonb) || jsonb_build_object(
    'completed_pages',st.frozen_completed_pages,
    'completion_percent',st.completion_percent,
    'phase_recovery_original',jsonb_build_object('completed_pages',e.payload->'completed_pages','completion_percent',e.payload->'completion_percent'))
from public.smart_plan_phase_states st
join public.smart_plan_phases ph on ph.id=st.phase_id
where e.student_id=st.student_id and e.phase_id=st.phase_id and e.plan_id=ph.plan_id
  and e.event_type='phase_completed' and st.status='completed'
  and e.payload->>'completed_pages'='0'
  and st.frozen_completed_pages>0 and st.frozen_target_pages>0
  and (e.payload->>'target_pages')::numeric=st.frozen_target_pages
  and e.event_date=coalesce(st.end_date_override,ph.end_date)+1
  and exists(select 1 from public.recitation_entries r join public.sessions s on s.id=r.session_id
      where r.phase_id=ph.id and r.student_id=st.student_id and r.pages_count>0
      and s.status::text is distinct from 'cancelled'
      and (r.plan_id is null or r.plan_id=ph.plan_id)
      and s.session_date between coalesce(st.start_date_override,ph.start_date) and coalesce(st.end_date_override,ph.end_date));
-- A newly written stale completion event must use the already-frozen positive result.
create or replace function public.rc_guard_zero_phase_completion_event()
returns trigger language plpgsql security invoker set search_path = '' as $$
declare v_state public.smart_plan_phase_states%rowtype;
begin
  if new.event_type <> 'phase_completed' or coalesce(new.payload->>'completed_pages','') not in ('0','0.0','0.00') then return new; end if;
  select st.* into v_state from public.smart_plan_phase_states st
    join public.smart_plan_phases ph on ph.id=st.phase_id
    where st.phase_id=new.phase_id and st.student_id=new.student_id and ph.plan_id=new.plan_id
      and st.status='completed' and st.frozen_completed_pages>0;
  if found and v_state.frozen_target_pages>0 then
    new.payload := new.payload || jsonb_build_object('completed_pages',v_state.frozen_completed_pages,'target_pages',v_state.frozen_target_pages,'completion_percent',v_state.completion_percent);
  end if;
  return new;
end;
$$;
revoke all on function public.rc_guard_zero_phase_completion_event() from public, anon, authenticated;
create trigger rc_guard_zero_phase_completion_event before insert or update on public.smart_plan_events for each row execute function public.rc_guard_zero_phase_completion_event();
