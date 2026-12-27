-- Review-only migration: allow approved, active admins to add additional equal guardian links
-- directly from GuardianLinkDialog without overwriting existing primary/secondary links.
-- Matches the exact security, lock-order, association-isolation, and audit contract of rc_unlink_guardian.
-- Do NOT apply without explicit owner approval.

create or replace function public.rc_admin_link_guardian(
  p_student_id uuid,
  p_guardian_id uuid,
  p_reason text default null
)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  s public.students%rowtype;
  g public.profiles%rowtype;
  v_reason text := coalesce(nullif(trim(p_reason), ''), 'ربط مباشر من مسؤول النظام');
  v_has_primary boolean;
  v_inserted integer := 0;
begin
  if auth.uid() is null
     or not public.is_admin()
     or not exists (
       select 1 from public.profiles p
       where p.id = auth.uid()
         and p.active
         and not p.frozen
         and p.approval_status = 'approved'
     ) then
    raise exception 'ربط ولي الأمر مباشرةً من صلاحية مسؤول النظام فقط' using errcode = '42501';
  end if;

  if p_student_id is null or p_guardian_id is null then
    raise exception 'يجب تحديد الطالب وحساب ولي الأمر' using errcode = '22023';
  end if;

  select * into s from public.students where id = p_student_id for update;
  if s.id is null
     or not (public.is_platform_owner() or (s.association_id is not null and s.association_id = public.my_association()))
     or not public.assoc_writable(s.association_id) then
    raise exception 'لا تملك صلاحية إدارة ارتباطات هذا الطالب' using errcode = '42501';
  end if;

  select * into g from public.profiles where id = p_guardian_id;
  if g.id is null
     or g.role <> 'guardian'
     or not g.active
     or g.frozen
     or g.approval_status <> 'approved' then
    raise exception 'حساب ولي الأمر غير صالح أو غير معتمد' using errcode = '22023';
  end if;

  if not public.is_platform_owner()
     and g.association_id is not null
     and s.association_id is not null
     and g.association_id <> s.association_id then
    raise exception 'حساب ولي الأمر يتبع جمعية أخرى' using errcode = '42501';
  end if;

  select exists (
    select 1 from public.student_guardians
    where student_id = p_student_id and is_primary
  ) into v_has_primary;

  insert into public.student_guardians (student_id, guardian_id, is_primary)
  values (p_student_id, p_guardian_id, not v_has_primary)
  on conflict (student_id, guardian_id) do nothing;

  get diagnostics v_inserted = row_count;

  if v_inserted > 0 then
    perform public.rc_audit(
      'student_guardians',
      p_student_id::text,
      'rc_admin_link_guardian',
      jsonb_build_object('guardian_id', p_guardian_id, 'reason', v_reason, 'is_primary', not v_has_primary)
    );
  end if;

  return jsonb_build_object('ok', true, 'added', v_inserted > 0, 'is_primary', not v_has_primary);
end
$function$;

revoke all on function public.rc_admin_link_guardian(uuid, uuid, text) from public, anon;
grant execute on function public.rc_admin_link_guardian(uuid, uuid, text) to authenticated;
