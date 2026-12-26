-- REVIEW ONLY. Roll back application deployment first; synchronise/resolve pending lifecycle RPCs.
-- Leave provenance and receipts for forensic review; no student, plan, phase or history writes.
begin;
drop function if exists public.rc_student_status_change_v1(uuid,uuid,timestamptz,text,uuid,timestamptz);
drop function if exists halaqati_student_lifecycle_private.change_status(uuid,uuid,timestamptz,text,uuid,timestamptz);
revoke select,insert on halaqati_student_lifecycle_private.status_receipts from authenticated,halaqati_lifecycle_executor;
alter policy rc66_assoc_isolation_read on public.smart_plans using (public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))) or public.rc18_guardian_owns_student(student_id));
alter policy rc66_assoc_isolation_write_upd on public.smart_plans using (public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by)))) with check (public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))));
alter policy rc66_assoc_write_upd on public.smart_plans using (public.assoc_writable(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by)))) with check (public.assoc_writable(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))));
create or replace function public.rc23_pause_plans_for_nonactive_student()
returns trigger language plpgsql set search_path=pg_catalog,public as $$
begin
 if old.status='active' and new.status<>'active' then
  update public.smart_plans set status='paused',updated_at=now() where scope_type='student' and student_id=new.id and status='active';
 end if;
 return new;
end$$;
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
notify pgrst, 'reload schema';
commit;
