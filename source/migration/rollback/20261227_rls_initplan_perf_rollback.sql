-- Rollback for 20261227_rls_initplan_perf.sql
-- Restores the exact previous helper function bodies and RLS policy expressions.

create or replace function public."current_role"()
 returns app_role
 language sql
 stable security definer
 set search_path to ''
as $function$
  select role from public.profiles
  where id=auth.uid() and active=true and approval_status='approved'
    and coalesce(frozen,false)=false
$function$;

create or replace function public.my_association()
 returns uuid
 language sql
 stable security definer
 set search_path to 'public'
as $function$ select association_id from public.profiles where id = auth.uid() $function$;

create or replace function public.is_platform_owner()
 returns boolean
 language sql
 stable security definer
 set search_path to ''
as $function$ select coalesce((select is_platform_owner and role = 'admin' from public.profiles where id = auth.uid() and active is true and approval_status='approved' and frozen is not true), false) $function$;

create or replace function public.assoc_ok(a uuid)
 returns boolean
 language sql
 stable security definer
 set search_path to 'public'
as $function$ select a is null or a = public.my_association() or public.is_platform_owner() $function$;

create or replace function public.is_halaqa_supervisor(hid uuid)
 returns boolean
 language sql
 stable security definer
 set search_path to 'public'
as $function$
  select exists(
    select 1
    from public.halaqa_supervisors hs
    where hs.halaqa_id = hid
      and hs.supervisor_id = auth.uid()
  ) or exists(
    select 1
    from public.halaqas h
    where h.id = hid
      and h.supervisor_id = auth.uid()
  )
$function$;

create or replace function public.is_halaqa_teacher(hid uuid)
 returns boolean
 language sql
 stable security definer
 set search_path to 'public'
as $function$ select exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=hid and ht.teacher_id=auth.uid()) $function$;

create or replace function public.rc18_guardian_owns_student(p_student_id uuid)
 returns boolean
 language sql
 stable security definer
 set search_path to 'public'
as $function$
  select auth.uid() is not null and exists (
    select 1
      from public.student_guardians sg
     where sg.guardian_id = auth.uid()
       and sg.student_id = p_student_id
  );
$function$;

drop policy if exists contest_v2_notice_privacy on public.notifications;
create policy contest_v2_notice_privacy on public.notifications
  as restrictive for select to authenticated
  using ((coalesce(source_key, ''::text) !~~ 'contest_v2:%'::text) or (recipient_id = auth.uid()));

drop policy if exists notifications_select_access on public.notifications;
create policy notifications_select_access on public.notifications
  as permissive for select to authenticated
  using ((recipient_id = (select (select auth.uid()) as uid)) or (select is_admin() as is_admin) or ((sender_id = (select (select auth.uid()) as uid)) and ("current_role"() = any (array['admin'::app_role, 'supervisor'::app_role]))));

drop policy if exists halaqas_select on public.halaqas;
create policy halaqas_select on public.halaqas
  as permissive for select to authenticated
  using (is_platform_owner() or (is_admin() and (association_id is not null) and (association_id = my_association())) or ((("current_role"())::text = 'supervisor'::text) and (supervisor_id = (select auth.uid() as uid))) or can_access_halaqa(id));

drop policy if exists halaqas_insert on public.halaqas;
create policy halaqas_insert on public.halaqas
  as permissive for insert to authenticated
  with check (("current_role"() = any (array['admin'::app_role, 'supervisor'::app_role])) and ((select is_admin() as is_admin) or (supervisor_id = (select (select auth.uid()) as uid))));

drop policy if exists rc18_guardian_students_privacy on public.students;
create policy rc18_guardian_students_privacy on public.students
  as restrictive for select to authenticated
  using (("current_role"() is distinct from 'guardian'::app_role) or rc18_guardian_owns_student(id));

drop policy if exists rc18_guardian_recitations_privacy on public.recitation_entries;
create policy rc18_guardian_recitations_privacy on public.recitation_entries
  as restrictive for select to authenticated
  using (("current_role"() is distinct from 'guardian'::app_role) or rc18_guardian_owns_student(student_id));
