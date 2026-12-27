-- Rollback for 20261227_mosques_nullable_association.sql
-- Fails safely if any mosque row currently has association_id IS NULL.

begin;

alter table public.mosques
  alter column association_id set not null;

drop index if exists public.mosques_assoc_normalized_active_uidx;
create unique index mosques_assoc_normalized_active_uidx
  on public.mosques (association_id, normalized_name)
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
  if v_uid is null or v_role is null or v_role not in ('admin'::public.app_role,'supervisor'::public.app_role,'teacher'::public.app_role) then
    raise exception 'لا تملك صلاحية إدارة المساجد' using errcode = '42501';
  end if;
  if p_active is null or char_length(v_name) not between 2 and 120 then
    raise exception 'اسم المسجد يجب أن يكون بين حرفين و120 حرفاً' using errcode = '22023';
  end if;
  if p_id is not null then
    select * into v_existing from public.mosques where id = p_id for update;
    if v_existing.id is null then raise exception 'المسجد غير موجود' using errcode = '22023'; end if;
    if not public.assoc_ok(v_existing.association_id) or not public.assoc_writable(v_existing.association_id) then
      raise exception 'لا تملك صلاحية تعديل هذا المسجد' using errcode = '42501';
    end if;
    v_assoc := v_existing.association_id;
    update public.mosques set name = v_name, center_id = p_center_id, active = p_active where id = p_id returning * into v_row;
  else
    v_assoc := case when v_is_owner then coalesce(p_association_id, v_my_assoc) else v_my_assoc end;
    if v_assoc is null then raise exception 'يجب تحديد الجمعية المرتبطة بالمسجد' using errcode = '22023'; end if;
    insert into public.mosques (association_id, name, center_id, active, created_by)
    values (v_assoc, v_name, p_center_id, p_active, v_uid)
    returning * into v_row;
  end if;
  return jsonb_build_object('id', v_row.id, 'association_id', v_row.association_id, 'name', v_row.name, 'normalized_name', v_row.normalized_name, 'center_id', v_row.center_id, 'active', v_row.active, 'created_at', v_row.created_at, 'updated_at', v_row.updated_at);
end
$function$;

notify pgrst, 'reload schema';

commit;
