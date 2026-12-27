-- Performance optimization: wrap per-query invariant auth.uid() and zero-arg RLS helper calls
-- in scalar subqueries (InitPlan) so Postgres evaluates them once per query instead of once per row.
-- Preserves 100% of existing function signatures, search_path, STABLE SECURITY DEFINER, grants,
-- and RLS policy semantics.

create or replace function public."current_role"()
 returns app_role
 language sql
 stable security definer
 set search_path to ''
as $function$
  select role from public.profiles
  where id = (select auth.uid()) and active = true and approval_status = 'approved'
    and coalesce(frozen, false) = false
$function$;

create or replace function public.my_association()
 returns uuid
 language sql
 stable security definer
 set search_path to 'public'
as $function$
  select association_id from public.profiles where id = (select auth.uid())
$function$;

create or replace function public.is_platform_owner()
 returns boolean
 language sql
 stable security definer
 set search_path to ''
as $function$
  select coalesce((
    select is_platform_owner and role = 'admin'
    from public.profiles
    where id = (select auth.uid())
      and active is true
      and approval_status = 'approved'
      and frozen is not true
  ), false)
$function$;

create or replace function public.assoc_ok(a uuid)
 returns boolean
 language sql
 stable security definer
 set search_path to 'public'
as $function$
  select a is null or a = (select public.my_association()) or (select public.is_platform_owner())
$function$;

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
      and hs.supervisor_id = (select auth.uid())
  ) or exists(
    select 1
    from public.halaqas h
    where h.id = hid
      and h.supervisor_id = (select auth.uid())
  )
$function$;

create or replace function public.is_halaqa_teacher(hid uuid)
 returns boolean
 language sql
 stable security definer
 set search_path to 'public'
as $function$
  select exists(
    select 1 from public.halaqa_teachers ht
    where ht.halaqa_id = hid and ht.teacher_id = (select auth.uid())
  )
$function$;

create or replace function public.rc18_guardian_owns_student(p_student_id uuid)
 returns boolean
 language sql
 stable security definer
 set search_path to 'public'
as $function$
  select (select auth.uid()) is not null and exists (
    select 1
      from public.student_guardians sg
     where sg.guardian_id = (select auth.uid())
       and sg.student_id = p_student_id
  );
$function$;

-- Hot RLS policies: wrap bare zero-arg calls so Postgres uses InitPlan evaluation.

drop policy if exists contest_v2_notice_privacy on public.notifications;
create policy contest_v2_notice_privacy on public.notifications
  as restrictive for select to authenticated
  using ((coalesce(source_key, ''::text) !~~ 'contest_v2:%'::text) or (recipient_id = (select auth.uid())));

drop policy if exists notifications_select_access on public.notifications;
create policy notifications_select_access on public.notifications
  as permissive for select to authenticated
  using (
    (recipient_id = (select auth.uid()))
    or (select public.is_admin())
    or ((sender_id = (select auth.uid())) and ((select public."current_role"()) = any (array['admin'::app_role, 'supervisor'::app_role])))
  );

drop policy if exists halaqas_select on public.halaqas;
create policy halaqas_select on public.halaqas
  as permissive for select to authenticated
  using (
    (select public.is_platform_owner())
    or ((select public.is_admin()) and (association_id is not null) and (association_id = (select public.my_association())))
    or ((((select public."current_role"())::text) = 'supervisor'::text) and (supervisor_id = (select auth.uid())))
    or public.can_access_halaqa(id)
  );

drop policy if exists halaqas_insert on public.halaqas;
create policy halaqas_insert on public.halaqas
  as permissive for insert to authenticated
  with check (
    ((select public."current_role"()) = any (array['admin'::app_role, 'supervisor'::app_role]))
    and ((select public.is_admin()) or (supervisor_id = (select auth.uid())))
  );

drop policy if exists rc18_guardian_students_privacy on public.students;
create policy rc18_guardian_students_privacy on public.students
  as restrictive for select to authenticated
  using (((select public."current_role"()) is distinct from 'guardian'::app_role) or public.rc18_guardian_owns_student(id));

drop policy if exists rc18_guardian_recitations_privacy on public.recitation_entries;
create policy rc18_guardian_recitations_privacy on public.recitation_entries
  as restrictive for select to authenticated
  using (((select public."current_role"()) is distinct from 'guardian'::app_role) or public.rc18_guardian_owns_student(student_id));
