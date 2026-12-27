-- Review-only migration: allow active, approved, unfrozen admins to delete observer_requests
-- within their writable association (or platform owner across associations / legacy null-association rows).
-- Do NOT apply without explicit owner approval.
--
-- Verified live DB helpers used:
--   public.is_admin()
--   public.is_platform_owner()
--   public.my_association()
--   public.assoc_writable(uuid)
--   public.assoc_of_halaqa(uuid)
--   public.assoc_of_student(uuid)
--   public.rc_audit(text, text, text, jsonb)
--
-- Note on live public.observer_requests constraints:
--   No child table references observer_requests.id; status is CHECK ('pending','approved','declined').
--   Deleting the row does not remove notifications already delivered to recipients (source_key='obs:'||id).

begin;

create or replace function public.rc_observer_delete_request(p_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_uid uuid := (select auth.uid());
  v_req public.observer_requests%rowtype;
  v_assoc uuid;
  v_deleted_id uuid;
  v_deleted_status text;
begin
  if v_uid is null
     or not (select public.is_admin())
     or not exists (
       select 1
       from public.profiles p
       where p.id = v_uid
         and p.role = 'admin'::public.app_role
         and p.active = true
         and coalesce(p.frozen, false) = false
         and p.approval_status = 'approved'
     ) then
    raise exception 'حذف طلبات المراقب من صلاحية مسؤول النظام فقط' using errcode = '42501';
  end if;

  if p_id is null then
    raise exception 'يجب تحديد معرف الطلب' using errcode = '22023';
  end if;

  select * into v_req
  from public.observer_requests
  where id = p_id
  for update;

  if v_req.id is null then
    raise exception 'طلب المراقب غير موجود' using errcode = 'P0002';
  end if;

  v_assoc := coalesce(
    public.assoc_of_halaqa(v_req.halaqa_id),
    public.assoc_of_student(v_req.student_id),
    (select p.association_id from public.profiles p where p.id = v_req.observer_id)
  );

  if not (
    (select public.is_platform_owner())
    or (v_assoc is not null and v_assoc = (select public.my_association()))
  )
     or not public.assoc_writable(v_assoc) then
    raise exception 'لا تملك صلاحية حذف هذا الطلب' using errcode = '42501';
  end if;

  delete from public.observer_requests
  where id = v_req.id
  returning id, status into v_deleted_id, v_deleted_status;

  perform public.rc_audit(
    'observer_requests',
    v_deleted_id::text,
    'rc_observer_delete_request',
    jsonb_build_object(
      'status', v_deleted_status,
      'observer_id', v_req.observer_id,
      'student_id', v_req.student_id,
      'halaqa_id', v_req.halaqa_id,
      'kind', v_req.kind,
      'association_id', v_assoc
    )
  );

  return jsonb_build_object(
    'ok', true,
    'id', v_deleted_id,
    'status', v_deleted_status
  );
end
$function$;

revoke all on function public.rc_observer_delete_request(uuid) from public, anon;
grant execute on function public.rc_observer_delete_request(uuid) to authenticated;

notify pgrst, 'reload schema';

commit;
