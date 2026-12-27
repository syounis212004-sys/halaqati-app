-- Allow standalone (association_id IS NULL) mosques to match halaqas/students/profiles
-- when no active association is configured, while preserving strict tenant isolation
-- whenever association_id IS NOT NULL.

begin;

alter table public.mosques
  alter column association_id drop not null;

drop index if exists public.mosques_assoc_normalized_active_uidx;
create unique index mosques_assoc_normalized_active_uidx
  on public.mosques (coalesce(association_id, '00000000-0000-0000-0000-000000000000'::uuid), normalized_name)
  where active;

create or replace function public.rc_mosque_upsert(
  p_id uuid,
  p_name text,
  p_center_id uuid default null,
  p_active boolean default true,
  p_association_id uuid default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_uid uuid := (select auth.uid());
  v_role public.app_role := (select public.current_role());
  v_is_owner boolean := (select public.is_platform_owner());
  v_my_assoc uuid := (select public.my_association());
  v_name text := regexp_replace(btrim(coalesce(p_name, '')), '\s+', ' ', 'g');
  v_norm text := lower(regexp_replace(btrim(coalesce(p_name, '')), '\s+', ' ', 'g'));
  v_existing public.mosques%rowtype;
  v_center_assoc uuid;
  v_assoc uuid;
  v_row public.mosques%rowtype;
begin
  if v_uid is null
     or v_role is null
     or v_role not in (
       'admin'::public.app_role,
       'supervisor'::public.app_role,
       'teacher'::public.app_role
     ) then
    raise exception 'لا تملك صلاحية إدارة المساجد' using errcode = '42501';
  end if;

  if p_active is null or char_length(v_name) not between 2 and 120 then
    raise exception 'اسم المسجد يجب أن يكون بين حرفين و120 حرفاً' using errcode = '22023';
  end if;

  if p_id is not null then
    select * into v_existing from public.mosques where id = p_id for update;
    if v_existing.id is null then
      raise exception 'المسجد غير موجود' using errcode = '22023';
    end if;

    if not public.assoc_ok(v_existing.association_id)
       or not public.assoc_writable(v_existing.association_id) then
      raise exception 'لا تملك صلاحية تعديل هذا المسجد' using errcode = '42501';
    end if;

    if p_association_id is not null and p_association_id is distinct from v_existing.association_id then
      raise exception 'لا يمكن نقل المسجد إلى جمعية أخرى' using errcode = '42501';
    end if;

    v_assoc := v_existing.association_id;

    if p_center_id is not null then
      select c.association_id into v_center_assoc
      from public.centers c
      where c.id = p_center_id;
      if not found then
        raise exception 'المركز المحدد غير موجود' using errcode = '22023';
      end if;
      if v_center_assoc is distinct from v_assoc then
        raise exception 'المركز المحدد لا يتبع نفس جمعية المسجد' using errcode = '42501';
      end if;
    end if;

    if p_active and exists (
      select 1 from public.mosques m
      where m.association_id is not distinct from v_assoc
        and m.normalized_name = v_norm
        and m.active = true
        and m.id <> p_id
    ) then
      raise exception 'يوجد مسجد نشط بنفس الاسم في هذا النطاق' using errcode = '23505';
    end if;

    update public.mosques
    set name = v_name,
        center_id = p_center_id,
        active = p_active
    where id = p_id
    returning * into v_row;

    perform public.rc_audit(
      'mosques',
      v_row.id::text,
      'rc_mosque_update',
      jsonb_build_object(
        'association_id', v_row.association_id,
        'name', v_row.name,
        'center_id', v_row.center_id,
        'active', v_row.active
      )
    );
  else
    if p_center_id is not null then
      select c.association_id into v_center_assoc
      from public.centers c
      where c.id = p_center_id;
      if not found then
        raise exception 'المركز المحدد غير موجود' using errcode = '22023';
      end if;
      if p_association_id is not null and v_center_assoc is not null and v_center_assoc <> p_association_id then
        raise exception 'الجمعية المحددة لا تطابق جمعية المركز' using errcode = '22023';
      end if;
      v_assoc := coalesce(v_center_assoc, case when v_is_owner then p_association_id else v_my_assoc end);
    else
      if not v_is_owner and p_association_id is not null and p_association_id is distinct from v_my_assoc then
        raise exception 'لا تملك صلاحية إنشاء مسجد في جمعية أخرى' using errcode = '42501';
      end if;
      v_assoc := case when v_is_owner then coalesce(p_association_id, v_my_assoc) else v_my_assoc end;
    end if;

    if v_assoc is not null and not exists (select 1 from public.associations a where a.id = v_assoc) then
      raise exception 'الجمعية المحددة غير موجودة' using errcode = '22023';
    end if;

    if not public.assoc_ok(v_assoc) or not public.assoc_writable(v_assoc) then
      raise exception 'لا تملك صلاحية إضافة مسجد في هذه الجمعية' using errcode = '42501';
    end if;

    if p_active and exists (
      select 1 from public.mosques m
      where m.association_id is not distinct from v_assoc
        and m.normalized_name = v_norm
        and m.active = true
    ) then
      raise exception 'يوجد مسجد نشط بنفس الاسم في هذا النطاق' using errcode = '23505';
    end if;

    insert into public.mosques (association_id, name, center_id, active, created_by)
    values (v_assoc, v_name, p_center_id, p_active, v_uid)
    returning * into v_row;

    perform public.rc_audit(
      'mosques',
      v_row.id::text,
      'rc_mosque_create',
      jsonb_build_object(
        'association_id', v_row.association_id,
        'name', v_row.name,
        'center_id', v_row.center_id,
        'active', v_row.active
      )
    );
  end if;

  return jsonb_build_object(
    'id', v_row.id,
    'association_id', v_row.association_id,
    'name', v_row.name,
    'normalized_name', v_row.normalized_name,
    'center_id', v_row.center_id,
    'active', v_row.active,
    'created_at', v_row.created_at,
    'updated_at', v_row.updated_at
  );
end
$function$;

revoke all on function public.rc_mosque_upsert(uuid, text, uuid, boolean, uuid) from public, anon;
grant execute on function public.rc_mosque_upsert(uuid, text, uuid, boolean, uuid) to authenticated;

notify pgrst, 'reload schema';

commit;
