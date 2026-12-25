-- REVIEW ONLY. Roll back application deployment first; synchronise/resolve pending lifecycle RPCs.
-- Leave provenance and receipts for forensic review; no student, plan, phase or history writes.
begin;
drop function if exists public.rc_student_status_change_v1(uuid,uuid,timestamptz,text,uuid,timestamptz);
revoke select,insert on halaqati_student_lifecycle_private.status_receipts from authenticated;
drop trigger if exists zz_student_status_pause_marker on public.smart_plans;
drop function if exists halaqati_student_lifecycle_private.derive_status_pause();
create or replace function public.rc23_guard_smart_plan_consistency()
returns trigger language plpgsql set search_path=pg_catalog,public as $$
begin
  new.milestone_mode := 'none';
  new.milestone_requires_approval := false;
  if new.scope_type='student' and new.student_id is not null and new.status='active'
      and exists(select 1 from public.students s where s.id=new.student_id and s.status<>'active') then
    new.status:='paused';
  end if;
  return new;
end$$;
-- Do not remove existing metadata or receipts; revoke access and require fresh audit
-- before reinstallation, because legacy status changes while disabled lack provenance.
commit;
