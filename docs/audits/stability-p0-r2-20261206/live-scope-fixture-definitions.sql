-- Live function definitions read-only; no credentials, profile rows or production mutations.
CREATE OR REPLACE FUNCTION public."current_role"()
 RETURNS app_role
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  select role from public.profiles
  where id=auth.uid() and active=true and approval_status='approved'
    and coalesce(frozen,false)=false
$function$;

CREATE OR REPLACE FUNCTION public.my_association()
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select association_id from public.profiles where id = auth.uid() $function$;

CREATE OR REPLACE FUNCTION public.is_platform_owner()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$ select coalesce((select is_platform_owner and role = 'admin' from public.profiles where id = auth.uid() and active is true and approval_status='approved' and frozen is not true), false) $function$;

CREATE OR REPLACE FUNCTION public.is_halaqa_teacher(hid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=hid and ht.teacher_id=auth.uid()) $function$;

CREATE OR REPLACE FUNCTION public.is_halaqa_supervisor(hid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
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

CREATE OR REPLACE FUNCTION public.rc86_admin_scope_halaqa(hid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select exists(select 1 from public.profiles p join public.halaqas h on h.id=hid
  where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
  and p.role::text='admin'
  and (p.is_platform_owner or (h.association_id is not null and p.association_id=h.association_id)))
$function$;

CREATE OR REPLACE FUNCTION public.can_manage_halaqa(hid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select public.rc86_admin_scope_halaqa(hid) or exists(
  select 1 from public.profiles p join public.halaqas h on h.id=hid
  where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
    and (h.association_id is null or h.association_id=p.association_id)
    and ((p.role::text='teacher' and public.is_halaqa_teacher(h.id))
      or (p.role::text='supervisor' and public.is_halaqa_supervisor(h.id)))
)
$function$;

CREATE OR REPLACE FUNCTION public.assoc_ok(a uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select a is null or a = public.my_association() or public.is_platform_owner() $function$;

CREATE OR REPLACE FUNCTION public.assoc_writable(a uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select a is null or public.is_platform_owner() or coalesce((select s.status = 'active' and (s.subscription_expires_at is null or current_date <= s.subscription_expires_at + s.grace_days) from public.associations s where s.id = a), true) $function$;

CREATE OR REPLACE FUNCTION public.rc18_can_manage_student(p_student_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
select exists(select 1 from public.students st where st.id=p_student_id and public.can_manage_halaqa(st.halaqa_id))
$function$;
