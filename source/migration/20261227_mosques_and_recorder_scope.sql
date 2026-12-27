-- Review-only migration: Mosque catalog + recorder mosque-scope enforcement for competition_v2.
-- Do NOT apply without explicit owner approval.
--
-- Verified live DB helpers used:
--   public.current_role()            -- returns public.app_role only if active, approved, not frozen
--   public.my_association()          -- returns profiles.association_id for (select auth.uid())
--   public.is_platform_owner()       -- returns true only for active, approved, unfrozen owner admin
--   public.assoc_ok(uuid)            -- association tenant check (null OR my_association OR owner)
--   public.assoc_writable(uuid)      -- association active + subscription/grace check (null OR owner OR active)
--   public.halaqati_set_updated_at() -- sets new.updated_at := now()
--   public.rc_audit(text,text,text,jsonb)
--
-- Signature / PostgREST compatibility note:
--   PostgREST rejects overloaded functions when optional trailing params match a shorter call (PGRST203).
--   Therefore we REPLACE (drop old signature + create new signature with DEFAULT NULL trailing param):
--     - public.contest_v2_assign_recorder (8 args -> 9 args with p_mosque_ids uuid[] default null)
--     - public.contest_v2_record          (9 args -> 10 args with p_mosque_id uuid default null)
--   Both existing 8-arg / 9-arg named and positional callers continue working seamlessly, AND new
--   callers can pass p_mosque_ids / p_mosque_id.
--   competition_v2_private.activate_verified() allowlist is updated to match the new signatures so
--   fresh staging rehearsals still pass its catalog check.
--   competition_v2_private.can_record (6 args) and apply_record (8 args) keep their exact signatures
--   to avoid PostgreSQL overload ambiguity; new helpers can_record_at_mosque and apply_record_with_mosque
--   are added cleanly alongside them.
--
-- Legacy null-association note:
--   In live data (as of 2026-12-27), 2 halaqas (including the halaqa referenced by all 4 existing
--   contests) have association_id IS NULL while the single platform owner admin also has
--   association_id IS NULL. Where halaqa.association_id IS NOT NULL we enforce strict equality
--   (m.association_id = h.association_id). Where halaqa.association_id IS NULL we fall back to
--   public.assoc_ok(m.association_id) so existing contests remain usable without breaking isolation.

begin;

-- 1. public.mosques catalog table (soft-delete only via active = false)
create table if not exists public.mosques (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete cascade,
  name text not null,
  normalized_name text generated always as (lower(regexp_replace(btrim(name), '\s+', ' ', 'g'))) stored,
  center_id uuid null references public.centers(id) on delete set null,
  active boolean not null default true,
  created_by uuid null references public.profiles(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint mosques_name_length_check check (char_length(btrim(name)) between 2 and 120)
);

create unique index if not exists mosques_assoc_normalized_active_uidx
  on public.mosques (association_id, normalized_name)
  where active;

create index if not exists mosques_association_id_idx
  on public.mosques (association_id);

create index if not exists mosques_center_id_idx
  on public.mosques (center_id)
  where center_id is not null;

create index if not exists mosques_created_by_idx
  on public.mosques (created_by)
  where created_by is not null;

drop trigger if exists trg_mosques_updated_at on public.mosques;
create trigger trg_mosques_updated_at
  before update on public.mosques
  for each row
  execute function public.halaqati_set_updated_at();

alter table public.mosques enable row level security;

revoke all on table public.mosques from public, anon;
grant select, insert, update on table public.mosques to authenticated;

drop policy if exists mosques_select on public.mosques;
create policy mosques_select on public.mosques
  for select to authenticated
  using (
    (select public.current_role()) is not null
    and public.assoc_ok(association_id)
  );

drop policy if exists mosques_insert on public.mosques;
create policy mosques_insert on public.mosques
  for insert to authenticated
  with check (
    (select public.current_role()) in (
      'admin'::public.app_role,
      'supervisor'::public.app_role,
      'teacher'::public.app_role
    )
    and public.assoc_ok(association_id)
    and public.assoc_writable(association_id)
    and (
      center_id is null
      or exists (
        select 1 from public.centers c
        where c.id = center_id
          and c.association_id = mosques.association_id
      )
    )
  );

drop policy if exists mosques_update on public.mosques;
create policy mosques_update on public.mosques
  for update to authenticated
  using (
    (select public.current_role()) in (
      'admin'::public.app_role,
      'supervisor'::public.app_role,
      'teacher'::public.app_role
    )
    and public.assoc_ok(association_id)
    and public.assoc_writable(association_id)
  )
  with check (
    (select public.current_role()) in (
      'admin'::public.app_role,
      'supervisor'::public.app_role,
      'teacher'::public.app_role
    )
    and public.assoc_ok(association_id)
    and public.assoc_writable(association_id)
    and (
      center_id is null
      or exists (
        select 1 from public.centers c
        where c.id = center_id
          and c.association_id = mosques.association_id
      )
    )
  );

-- 2. Nullable mosque_id links on competition_v2_private tables (keep mosque text for backward compat)
alter table competition_v2_private.prayer_facts
  add column if not exists mosque_id uuid null references public.mosques(id) on delete set null;

alter table competition_v2_private.corrections
  add column if not exists mosque_id uuid null references public.mosques(id) on delete set null;

do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conrelid = 'competition_v2_private.prayer_facts'::regclass
      and conname = 'prayer_facts_mosque_id_status_check'
  ) then
    alter table competition_v2_private.prayer_facts
      add constraint prayer_facts_mosque_id_status_check
      check (status = 'in_mosque' or mosque_id is null);
  end if;

  if not exists (
    select 1 from pg_constraint
    where conrelid = 'competition_v2_private.corrections'::regclass
      and conname = 'corrections_mosque_id_status_check'
  ) then
    alter table competition_v2_private.corrections
      add constraint corrections_mosque_id_status_check
      check ((kind = 'fact' and proposed_status = 'in_mosque') or mosque_id is null);
  end if;
end $$;

create index if not exists prayer_facts_mosque_id_idx
  on competition_v2_private.prayer_facts (mosque_id)
  where mosque_id is not null;

create index if not exists corrections_mosque_id_idx
  on competition_v2_private.corrections (mosque_id)
  where mosque_id is not null;

-- 3. Nullable mosque_ids scope array on competition_v2_private.recorders
--    null = all contest mosques (backward compatible); non-empty array = restricted to those mosques for in_mosque.
alter table competition_v2_private.recorders
  add column if not exists mosque_ids uuid[] null;

do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conrelid = 'competition_v2_private.recorders'::regclass
      and conname = 'recorders_mosque_ids_nonempty_check'
  ) then
    alter table competition_v2_private.recorders
      add constraint recorders_mosque_ids_nonempty_check
      check (
        mosque_ids is null
        or (cardinality(mosque_ids) > 0 and array_position(mosque_ids, null) is null)
      );
  end if;
end $$;

create index if not exists recorders_mosque_ids_gin_idx
  on competition_v2_private.recorders using gin (mosque_ids)
  where mosque_ids is not null;

-- 4. Safe public RPCs for mosque catalog management
create or replace function public.rc_mosques_list()
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $function$
declare
  v_uid uuid := (select auth.uid());
begin
  if v_uid is null or (select public.current_role()) is null then
    raise exception 'يجب تسجيل الدخول بحساب معتمد ونشط لعرض المساجد' using errcode = '42501';
  end if;

  return coalesce((
    select jsonb_agg(
      jsonb_build_object(
        'id', m.id,
        'association_id', m.association_id,
        'name', m.name,
        'normalized_name', m.normalized_name,
        'center_id', m.center_id,
        'active', m.active,
        'created_at', m.created_at,
        'updated_at', m.updated_at
      )
      order by m.name, m.id
    )
    from public.mosques m
    where m.active = true
      and public.assoc_ok(m.association_id)
  ), '[]'::jsonb);
end
$function$;

revoke all on function public.rc_mosques_list() from public, anon;
grant execute on function public.rc_mosques_list() to authenticated;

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

    if p_association_id is not null and p_association_id <> v_existing.association_id then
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
      where m.association_id = v_assoc
        and m.normalized_name = v_norm
        and m.active = true
        and m.id <> p_id
    ) then
      raise exception 'يوجد مسجد نشط بنفس الاسم في هذه الجمعية' using errcode = '23505';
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

    if v_assoc is null then
      raise exception 'يجب تحديد الجمعية المرتبطة بالمسجد' using errcode = '22023';
    end if;

    if not exists (select 1 from public.associations a where a.id = v_assoc) then
      raise exception 'الجمعية المحددة غير موجودة' using errcode = '22023';
    end if;

    if not public.assoc_ok(v_assoc) or not public.assoc_writable(v_assoc) then
      raise exception 'لا تملك صلاحية إضافة مسجد في هذه الجمعية' using errcode = '42501';
    end if;

    if p_active and exists (
      select 1 from public.mosques m
      where m.association_id = v_assoc
        and m.normalized_name = v_norm
        and m.active = true
    ) then
      raise exception 'يوجد مسجد نشط بنفس الاسم في هذه الجمعية' using errcode = '23505';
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

-- 5. Private competition_v2 helpers preserving existing 6-arg can_record and 8-arg apply_record signatures
create or replace function competition_v2_private.can_record_at_mosque(
  p_contest uuid,
  p_student uuid,
  p_day date,
  p_prayer text,
  p_today date,
  p_mosque_id uuid
)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
  select competition_v2_private.can_record(p_contest, p_student, p_day, p_prayer, p_today, false)
  and (
    competition_v2_private.owner()
    or (
      -- Verify mosque (when specified) belongs to an association valid for a live scope containing the student.
      (
        p_mosque_id is null
        or exists (
          select 1
          from public.mosques m
          join competition_v2_private.scopes s on s.contest_id = p_contest
          join public.halaqas h on h.id = s.halaqa_id
          where m.id = p_mosque_id
            and s.halaqa_id in (select competition_v2_private.live_halaqas())
            and competition_v2_private.student_in_scope(p_student, s.halaqa_id)
            and (
              (h.association_id is not null and m.association_id = h.association_id)
              or (h.association_id is null and public.assoc_ok(m.association_id))
            )
        )
      )
      and exists (
        select 1
        from competition_v2_private.scopes s
        where s.contest_id = p_contest
          and s.halaqa_id in (select competition_v2_private.live_halaqas())
          and competition_v2_private.student_in_scope(p_student, s.halaqa_id)
          and (
            (
              competition_v2_private.scope_allowed(s.halaqa_id)
              and competition_v2_private.actor_role() in ('admin', 'supervisor', 'teacher')
            )
            or (
              competition_v2_private.actor_role() in ('admin', 'teacher', 'supervisor')
              and exists (
                select 1
                from competition_v2_private.recorders a
                where a.contest_id = s.contest_id
                  and a.halaqa_key = s.halaqa_key
                  and a.actor_id = (select auth.uid())
                  and a.active
                  and p_prayer = any(a.prayers)
                  and p_day between a.valid_from and a.valid_until
                  and p_today between a.valid_from and a.valid_until
                  and (
                    a.mosque_ids is null
                    or (p_mosque_id is not null and p_mosque_id = any(a.mosque_ids))
                  )
              )
            )
          )
      )
    )
  )
$function$;

revoke all on function competition_v2_private.can_record_at_mosque(uuid, uuid, date, text, date, uuid) from public, anon, authenticated;

create or replace function competition_v2_private.apply_record_with_mosque(
  p_contest uuid,
  p_student uuid,
  p_day date,
  p_prayer text,
  p_kind text,
  p_status text,
  p_mosque text,
  p_revision integer,
  p_mosque_id uuid
)
returns integer
language plpgsql
set search_path = ''
as $function$
begin
  if competition_v2_private.current_revision(p_contest, p_student, p_day, p_prayer, p_kind) <> p_revision then
    raise exception using errcode = '40001', message = 'Revision changed';
  end if;
  if p_kind = 'fact' then
    insert into competition_v2_private.prayer_facts(student_key, student_id, day, prayer, status, mosque, mosque_id, revision)
    values (p_student, p_student, p_day, p_prayer, p_status, p_mosque, p_mosque_id, p_revision + 1)
    on conflict (student_key, day, prayer) do update
      set status = excluded.status,
          mosque = excluded.mosque,
          mosque_id = excluded.mosque_id,
          revision = excluded.revision,
          changed_at = now();
  else
    insert into competition_v2_private.prayer_overrides(contest_id, student_key, day, prayer, status, revision)
    values (p_contest, p_student, p_day, p_prayer, p_status, p_revision + 1)
    on conflict (contest_id, student_key, day, prayer) do update
      set status = excluded.status,
          revision = excluded.revision,
          changed_at = now();
  end if;
  return p_revision + 1;
end
$function$;

revoke all on function competition_v2_private.apply_record_with_mosque(uuid, uuid, date, text, text, text, text, integer, uuid) from public, anon, authenticated;

-- 6. Replace public.contest_v2_assign_recorder (8 -> 9 args with default null p_mosque_ids)
drop function if exists public.contest_v2_assign_recorder(uuid, uuid, uuid, uuid, text[], date, date, boolean);

create or replace function public.contest_v2_assign_recorder(
  p_op uuid,
  p_contest uuid,
  p_actor uuid,
  p_halaqa uuid,
  p_prayers text[],
  p_from date,
  p_until date,
  p_active boolean,
  p_mosque_ids uuid[] default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  c competition_v2_private.contests%rowtype;
  r competition_v2_private.rules%rowtype;
  v_halaqa_assoc uuid;
  v_valid_mosques integer;
  payload jsonb;
  response jsonb;
begin
  perform pg_advisory_xact_lock_shared(29139, 100);
  if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then
    raise exception using errcode = '42501', message = 'Owner required';
  end if;

  payload := jsonb_build_object(
    'action', 'assign_recorder',
    'contest', p_contest,
    'actor', p_actor,
    'halaqa', p_halaqa,
    'prayers', p_prayers,
    'from', p_from,
    'until', p_until,
    'active', p_active
  );
  if p_mosque_ids is not null then
    payload := payload || jsonb_build_object('mosque_ids', p_mosque_ids);
  end if;

  response := competition_v2_private.replay(p_op, payload);
  if response is not null then return response; end if;

  select * into c from competition_v2_private.contests where id = p_contest for update;
  if not found or c.approval_status <> 'approved' or not (c.run_status in ('upcoming', 'active', 'paused') or (c.run_status = 'in_review' and p_active = false)) then
    raise exception using errcode = '22023', message = 'Invalid contest state';
  end if;

  select * into strict r from competition_v2_private.rules where contest_id = p_contest and version = 1;

  if p_active is null or p_actor is null or p_halaqa is null or p_from is null or p_until is null
     or p_from < r.starts_on or p_until > r.ends_on or p_until < p_from
     or cardinality(p_prayers) is null or cardinality(p_prayers) = 0
     or array_position(p_prayers, null) is not null
     or not (p_prayers <@ r.prayers)
     or (select count(distinct x) from unnest(p_prayers) x) <> cardinality(p_prayers) then
    raise exception using errcode = '22023', message = 'Invalid assignment';
  end if;

  if not exists (select 1 from competition_v2_private.scopes where contest_id = p_contest and halaqa_id = p_halaqa) then
    raise exception using errcode = '42501', message = 'Invalid assignment scope';
  end if;

  if p_mosque_ids is not null then
    if cardinality(p_mosque_ids) = 0
       or array_position(p_mosque_ids, null) is not null
       or (select count(distinct x) from unnest(p_mosque_ids) x) <> cardinality(p_mosque_ids) then
      raise exception using errcode = '22023', message = 'Invalid mosque scope';
    end if;

    select h.association_id into v_halaqa_assoc from public.halaqas h where h.id = p_halaqa;

    select count(*) into v_valid_mosques
    from public.mosques m
    where m.id = any(p_mosque_ids)
      and m.active = true
      and (
        (v_halaqa_assoc is not null and m.association_id = v_halaqa_assoc)
        or (v_halaqa_assoc is null and public.assoc_ok(m.association_id))
      );

    if v_valid_mosques <> cardinality(p_mosque_ids) then
      raise exception using errcode = '22023', message = 'One or more mosques are inactive or outside halaqa association';
    end if;
  end if;

  if p_active and not exists (
    select 1 from public.profiles p
    where p.id = p_actor and p.active and not p.frozen and p.approval_status = 'approved'
      and p.role::text in ('teacher', 'supervisor', 'admin')
  ) then
    raise exception using errcode = '42501', message = 'Inactive or unauthorized recorder';
  end if;

  if p_active then
    insert into competition_v2_private.recorders(
      contest_id, halaqa_key, actor_key, actor_id, prayers, valid_from, valid_until, active, mosque_ids
    )
    values (
      p_contest, p_halaqa, p_actor, p_actor, p_prayers, p_from, p_until, true, p_mosque_ids
    )
    on conflict (contest_id, halaqa_key, actor_key) do update
      set actor_id = excluded.actor_id,
          prayers = excluded.prayers,
          valid_from = excluded.valid_from,
          valid_until = excluded.valid_until,
          active = true,
          mosque_ids = excluded.mosque_ids;
  else
    update competition_v2_private.recorders
    set active = false
    where contest_id = p_contest and halaqa_key = p_halaqa and actor_key = p_actor;
  end if;

  if c.run_status = 'in_review' then
    update competition_v2_private.contests set review_dirty = true where id = p_contest;
  end if;

  response := jsonb_build_object('status', case when p_active then 'assigned' else 'revoked' end);
  insert into competition_v2_private.recording_audit(contest_id, actor_key, action, details)
    values (p_contest, (select auth.uid()), 'recorder_assignment', payload);
  insert into competition_v2_private.receipts values ((select auth.uid()), p_op, payload, response);
  return response;
end
$function$;

revoke all on function public.contest_v2_assign_recorder(uuid, uuid, uuid, uuid, text[], date, date, boolean, uuid[]) from public, anon;
grant execute on function public.contest_v2_assign_recorder(uuid, uuid, uuid, uuid, text[], date, date, boolean, uuid[]) to authenticated;

-- 7. Update public.contest_v2_manage to include mosques array and recorders[].mosque_ids
create or replace function public.contest_v2_manage(p_contest uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $function$
declare
  c competition_v2_private.contests%rowtype;
  r competition_v2_private.rules%rowtype;
  ids uuid[];
  available jsonb;
  participants jsonb;
  scopes jsonb;
  recorders jsonb;
  staff jsonb;
  mosques jsonb;
begin
  if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then
    return jsonb_build_object('available', false);
  end if;

  select * into c from competition_v2_private.contests where id = p_contest;
  if not found then
    return jsonb_build_object('available', false);
  end if;

  select * into strict r from competition_v2_private.rules where contest_id = p_contest and version = 1;

  select coalesce(array_agg(s.halaqa_id) filter (where s.halaqa_id in (select competition_v2_private.live_halaqas())), '{}'),
         coalesce(jsonb_agg(jsonb_build_object('id', s.halaqa_id, 'name', s.name_snapshot) order by s.name_snapshot), '[]')
  into ids, scopes
  from competition_v2_private.scopes s
  where s.contest_id = p_contest;

  select coalesce(jsonb_agg(
    jsonb_build_object('id', p.student_key, 'name', p.name_snapshot, 'joined_on', p.joined_on, 'left_on', p.left_on, 'live', p.student_id is not null)
    order by p.name_snapshot, p.student_key
  ), '[]')
  into participants
  from competition_v2_private.participants p
  where p.contest_id = p_contest;

  select coalesce(jsonb_agg(jsonb_build_object('id', s.id, 'name', s.full_name) order by s.full_name, s.id), '[]')
  into available
  from public.students s
  where s.id in (select competition_v2_private.eligible_students(ids))
    and not exists (select 1 from competition_v2_private.participants p where p.contest_id = p_contest and p.student_key = s.id);

  select coalesce(jsonb_agg(
    jsonb_build_object(
      'actor_id', a.actor_key,
      'name', coalesce(p.full_name, 'حساب محذوف'),
      'halaqa_id', a.halaqa_key,
      'prayers', a.prayers,
      'from', a.valid_from,
      'until', a.valid_until,
      'active', a.active,
      'mosque_ids', a.mosque_ids
    )
    order by p.full_name, a.actor_key, a.halaqa_key
  ), '[]')
  into recorders
  from competition_v2_private.recorders a
  left join public.profiles p on p.id = a.actor_id
  where a.contest_id = p_contest;

  select coalesce(jsonb_agg(jsonb_build_object('id', p.id, 'name', p.full_name) order by p.full_name, p.id), '[]')
  into staff
  from public.profiles p
  where p.active and not p.frozen and p.approval_status = 'approved' and p.role::text in ('teacher', 'supervisor', 'admin');

  select coalesce(jsonb_agg(
    jsonb_build_object(
      'id', m.id,
      'name', m.name,
      'association_id', m.association_id,
      'center_id', m.center_id
    )
    order by m.name, m.id
  ), '[]')
  into mosques
  from public.mosques m
  where m.active = true
    and exists (
      select 1
      from competition_v2_private.scopes s
      join public.halaqas h on h.id = s.halaqa_id
      where s.contest_id = p_contest
        and s.halaqa_id in (select competition_v2_private.live_halaqas())
        and (
          (h.association_id is not null and m.association_id = h.association_id)
          or (h.association_id is null and public.assoc_ok(m.association_id))
        )
    );

  return jsonb_build_object(
    'available', true,
    'scopes', scopes,
    'participants', participants,
    'eligible', available,
    'recorders', recorders,
    'staff', staff,
    'mosques', mosques,
    'starts_on', r.starts_on,
    'ends_on', r.ends_on,
    'prayers', r.prayers,
    'late_join_until', r.late_join_until,
    'run_status', c.run_status,
    'server_day', (now() at time zone r.timezone)::date
  );
end
$function$;

revoke all on function public.contest_v2_manage(uuid) from public, anon;
grant execute on function public.contest_v2_manage(uuid) to authenticated;

-- 8. Replace public.contest_v2_record (9 -> 10 args with default null p_mosque_id)
drop function if exists public.contest_v2_record(uuid, uuid, uuid, date, text, text, text, text, integer);

create or replace function public.contest_v2_record(
  p_op uuid,
  p_contest uuid,
  p_student uuid,
  p_day date,
  p_prayer text,
  p_kind text,
  p_status text,
  p_mosque text,
  p_expected integer,
  p_mosque_id uuid default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  c competition_v2_private.contests%rowtype;
  r competition_v2_private.rules%rowtype;
  today date;
  rev int;
  why text;
  correction uuid;
  v_mosque_id uuid;
  v_mosque text;
  v_mosque_norm text;
  v_match_count int;
  v_uid uuid := (select auth.uid());
  payload jsonb;
  response jsonb;
begin
  perform pg_advisory_xact_lock_shared(29139, 100);

  if p_kind is null or p_kind not in ('fact', 'override') or p_status is null or p_expected is null or p_expected < 0
     or p_student is null or p_day is null or p_prayer is null
     or (p_kind = 'fact' and (
          p_status not in ('in_mosque', 'outside_mosque', 'not_prayed')
          or (p_status = 'in_mosque' and p_mosque_id is null and (p_mosque is null or char_length(btrim(p_mosque)) not between 1 and 120))
          or (p_status <> 'in_mosque' and (p_mosque is not null or p_mosque_id is not null))
        ))
     or (p_kind = 'override' and (p_status not in ('excused', 'condition_unmet', 'none') or p_mosque is not null or p_mosque_id is not null))
  then
    raise exception using errcode = '22023', message = 'Invalid recording payload';
  end if;

  if v_uid is null or p_op is null or competition_v2_private.actor_role() is null then
    raise exception using errcode = '42501', message = 'Operation account required';
  end if;

  perform pg_advisory_xact_lock(hashtextextended(v_uid::text || ':' || p_op::text, 29139));

  select * into c from competition_v2_private.contests where id = p_contest for update;
  if not found or c.approval_status <> 'approved' or c.run_status = 'cancelled' then
    raise exception using errcode = '42501', message = 'Recording unavailable';
  end if;

  select * into strict r from competition_v2_private.rules where contest_id = p_contest and version = 1;
  today := (now() at time zone r.timezone)::date;

  -- Resolve canonical mosque_id / mosque text for in_mosque facts
  if p_kind = 'fact' and p_status = 'in_mosque' then
    if p_mosque_id is not null then
      select m.id, m.name into v_mosque_id, v_mosque
      from public.mosques m
      where m.id = p_mosque_id and m.active = true;
      if not found then
        raise exception using errcode = '22023', message = 'Unknown or inactive mosque';
      end if;
    else
      v_mosque := btrim(p_mosque);
      v_mosque_norm := lower(regexp_replace(v_mosque, '\s+', ' ', 'g'));
      select count(*), min(m.id::text)::uuid
      into v_match_count, v_mosque_id
      from public.mosques m
      where m.active = true
        and m.normalized_name = v_mosque_norm
        and exists (
          select 1
          from competition_v2_private.scopes s
          join public.halaqas h on h.id = s.halaqa_id
          where s.contest_id = p_contest
            and s.halaqa_id in (select competition_v2_private.live_halaqas())
            and competition_v2_private.student_in_scope(p_student, s.halaqa_id)
            and (
              (h.association_id is not null and m.association_id = h.association_id)
              or (h.association_id is null and public.assoc_ok(m.association_id))
            )
        );
      if v_match_count <> 1 then
        v_mosque_id := null;
      end if;
    end if;

    if not competition_v2_private.can_record_at_mosque(p_contest, p_student, p_day, p_prayer, today, v_mosque_id) then
      raise exception using errcode = '42501', message = 'Recording scope denied';
    end if;
  else
    v_mosque := null;
    v_mosque_id := null;
    if not competition_v2_private.can_record(p_contest, p_student, p_day, p_prayer, today, p_kind = 'override') then
      raise exception using errcode = '42501', message = 'Recording scope denied';
    end if;
  end if;

  if c.run_status = 'upcoming' and today >= r.starts_on then
    update competition_v2_private.contests set run_status = 'active' where id = p_contest returning * into c;
  end if;

  if p_day > today or p_day not between r.starts_on and r.ends_on or not (p_prayer = any(r.prayers))
     or not exists (select 1 from competition_v2_private.participants p where p.contest_id = p_contest and p.student_key = p_student and p_day >= p.joined_on and (p.left_on is null or p_day <= p.left_on))
     or exists (select 1 from competition_v2_private.suspended_prayers s where s.contest_id = p_contest and s.day = p_day and s.prayer = p_prayer)
  then
    raise exception using errcode = '22023', message = 'Not a current recording opportunity';
  end if;

  payload := jsonb_build_object(
    'action', 'record',
    'contest', p_contest,
    'student', p_student,
    'day', p_day,
    'prayer', p_prayer,
    'kind', p_kind,
    'status', p_status,
    'mosque', p_mosque,
    'expected', p_expected
  );
  if p_mosque_id is not null then
    payload := payload || jsonb_build_object('mosque_id', p_mosque_id);
  end if;

  response := competition_v2_private.replay(p_op, payload);
  if response is not null then return response; end if;

  perform competition_v2_private.lock_record(p_student, p_day, p_prayer);
  rev := competition_v2_private.current_revision(p_contest, p_student, p_day, p_prayer, p_kind);
  why := case
    when c.run_status not in ('active', 'upcoming') then 'contest_closed'
    when rev <> p_expected then 'revision_conflict'
    when today - p_day > case when rev = 0 then r.initial_grace_days else r.edit_grace_days end then 'past_window'
  end;

  if why is not null then
    insert into competition_v2_private.corrections(
      contest_id, student_key, day, prayer, kind, proposed_status, mosque, mosque_id,
      expected_revision, observed_revision, requester_key, reason
    )
    values (
      p_contest, p_student, p_day, p_prayer, p_kind, p_status, v_mosque, v_mosque_id,
      p_expected, rev, v_uid, why
    )
    returning id into correction;
    response := jsonb_build_object('status', 'correction_requested', 'correction_id', correction, 'reason', why, 'revision', rev);
  else
    rev := competition_v2_private.apply_record_with_mosque(p_contest, p_student, p_day, p_prayer, p_kind, p_status, v_mosque, rev, v_mosque_id);
    response := jsonb_build_object('status', 'saved', 'revision', rev);
  end if;

  insert into competition_v2_private.recording_audit(contest_id, actor_key, action, details)
    values (p_contest, v_uid, 'record', jsonb_build_object('input', payload, 'result', response));
  insert into competition_v2_private.receipts values (v_uid, p_op, payload, response);
  return response;
end
$function$;

revoke all on function public.contest_v2_record(uuid, uuid, uuid, date, text, text, text, text, integer, uuid) from public, anon;
grant execute on function public.contest_v2_record(uuid, uuid, uuid, date, text, text, text, text, integer, uuid) to authenticated;

-- 9. Update public.contest_v2_record_batch to forward optional mosque_id from each JSON item
create or replace function public.contest_v2_record_batch(p_contest uuid, p_items jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  item record;
  op uuid;
  v_mosque_id uuid;
  result jsonb;
  results jsonb := '{}'::jsonb;
begin
  perform pg_advisory_xact_lock_shared(29139, 100);
  if (select auth.uid()) is null or competition_v2_private.actor_role() is null or not (select enabled from competition_v2_private.config where singleton) then
    raise exception using errcode = '42501', message = 'Recording unavailable';
  end if;
  if p_contest is null or jsonb_typeof(p_items) is distinct from 'array' or jsonb_array_length(p_items) not between 1 and 100 then
    raise exception using errcode = '22023', message = 'Batch must contain 1 to 100 records';
  end if;

  for op in
    select distinct case when pg_input_is_valid(e->>'op_id', 'uuid') then (e->>'op_id')::uuid end as id
    from jsonb_array_elements(p_items) e
    order by id
  loop
    if op is not null then
      perform pg_advisory_xact_lock(hashtextextended((select auth.uid())::text || ':' || op::text, 29139));
    end if;
  end loop;

  for item in
    select e, i from jsonb_array_elements(p_items) with ordinality as t(e, i)
    order by case when pg_input_is_valid(e->>'student_id', 'uuid') then (e->>'student_id')::uuid end, e->>'day', e->>'prayer', i
  loop
    begin
      if jsonb_typeof(item.e) is distinct from 'object' or coalesce(item.e->>'day', '') !~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}$' then
        raise exception using errcode = '22023', message = 'Invalid batch item';
      end if;
      v_mosque_id := case
        when item.e ? 'mosque_id' and jsonb_typeof(item.e->'mosque_id') <> 'null' then (item.e->>'mosque_id')::uuid
        else null
      end;
      result := public.contest_v2_record(
        (item.e->>'op_id')::uuid,
        p_contest,
        (item.e->>'student_id')::uuid,
        (item.e->>'day')::date,
        item.e->>'prayer',
        item.e->>'kind',
        item.e->>'status',
        item.e->>'mosque',
        (item.e->>'expected_revision')::int,
        v_mosque_id
      );
    exception when insufficient_privilege or invalid_parameter_value or invalid_text_representation or invalid_datetime_format or datetime_field_overflow or numeric_value_out_of_range then
      result := jsonb_build_object('status', 'error', 'code', SQLSTATE);
    end;
    results := results || jsonb_build_object(item.i::text, result);
  end loop;

  return (select jsonb_agg(value order by key::int) from jsonb_each(results));
end
$function$;

revoke all on function public.contest_v2_record_batch(uuid, jsonb) from public, anon;
grant execute on function public.contest_v2_record_batch(uuid, jsonb) to authenticated;

-- 10. Update public.contest_v2_review_correction so approved corrections preserve mosque_id
create or replace function public.contest_v2_review_correction(
  p_op uuid,
  p_correction uuid,
  p_approve boolean,
  p_expected integer
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  q competition_v2_private.corrections%rowtype;
  c competition_v2_private.contests%rowtype;
  r competition_v2_private.rules%rowtype;
  today date;
  rev int;
  v_uid uuid := (select auth.uid());
  payload jsonb;
  response jsonb;
begin
  perform pg_advisory_xact_lock_shared(29139, 100);
  if p_approve is null or p_expected is null or p_expected < 0 then
    raise exception using errcode = '22023', message = 'Invalid review';
  end if;
  if v_uid is null or p_op is null or competition_v2_private.actor_role() is null then
    raise exception using errcode = '42501', message = 'Operation account required';
  end if;
  perform pg_advisory_xact_lock(hashtextextended(v_uid::text || ':' || p_op::text, 29139));
  select * into q from competition_v2_private.corrections where id = p_correction;
  if not found then
    raise exception using errcode = '42501', message = 'Correction unavailable';
  end if;
  select * into strict c from competition_v2_private.contests where id = q.contest_id for update;
  select * into strict q from competition_v2_private.corrections where id = p_correction for update;
  select * into strict r from competition_v2_private.rules where contest_id = q.contest_id and version = 1;
  today := (now() at time zone r.timezone)::date;
  if not competition_v2_private.can_record(q.contest_id, q.student_key, q.day, q.prayer, today, true)
     or not (c.run_status = 'active' or (c.run_status = 'in_review' and competition_v2_private.owner())) then
    raise exception using errcode = '42501', message = 'Correction review denied';
  end if;
  payload := jsonb_build_object('action', 'review_correction', 'id', p_correction, 'approve', p_approve, 'expected', p_expected);
  response := competition_v2_private.replay(p_op, payload);
  if response is not null then return response; end if;
  if q.state <> 'pending' then
    raise exception using errcode = '22023', message = 'Correction already reviewed';
  end if;
  perform competition_v2_private.lock_record(q.student_key, q.day, q.prayer);
  rev := competition_v2_private.current_revision(q.contest_id, q.student_key, q.day, q.prayer, q.kind);
  if rev <> p_expected then
    raise exception using errcode = '40001', message = 'Reload correction before review';
  end if;
  if p_approve then
    if not exists (select 1 from competition_v2_private.participants p where p.contest_id = q.contest_id and p.student_key = q.student_key and p.student_id is not null and q.day >= p.joined_on and (p.left_on is null or q.day <= p.left_on))
       or exists (select 1 from competition_v2_private.suspended_prayers s where s.contest_id = q.contest_id and s.day = q.day and s.prayer = q.prayer) then
      raise exception using errcode = '22023', message = 'Opportunity no longer eligible';
    end if;
    rev := competition_v2_private.apply_record_with_mosque(q.contest_id, q.student_key, q.day, q.prayer, q.kind, q.proposed_status, q.mosque, rev, q.mosque_id);
  end if;
  update competition_v2_private.corrections
  set state = case when p_approve then 'approved' else 'rejected' end,
      reviewer_key = v_uid,
      reviewed_at = now()
  where id = p_correction;
  if c.run_status = 'in_review' then
    update competition_v2_private.contests set review_dirty = true where id = q.contest_id;
  end if;
  response := jsonb_build_object('status', case when p_approve then 'approved' else 'rejected' end, 'revision', rev);
  insert into competition_v2_private.recording_audit(contest_id, actor_key, action, details)
    values (q.contest_id, v_uid, 'review_correction', jsonb_build_object('input', payload, 'result', response));
  insert into competition_v2_private.receipts values (v_uid, p_op, payload, response);
  return response;
end
$function$;

revoke all on function public.contest_v2_review_correction(uuid, uuid, boolean, integer) from public, anon;
grant execute on function public.contest_v2_review_correction(uuid, uuid, boolean, integer) to authenticated;

-- 11. Keep competition_v2_private.activate_verified() allowlist in sync for fresh staging rehearsals
create or replace function competition_v2_private.activate_verified()
returns jsonb
language plpgsql
set search_path = ''
as $function$
declare
  sig regprocedure;
  allowed regprocedure[] := array[
    'public.contest_v2_abandon_create(uuid)'::regprocedure,
    'public.contest_v2_assign_recorder(uuid,uuid,uuid,uuid,text[],date,date,boolean,uuid[])'::regprocedure,
    'public.contest_v2_begin_review(uuid,uuid,text)'::regprocedure,
    'public.contest_v2_capabilities()'::regprocedure,
    'public.contest_v2_certificate(uuid,uuid,text)'::regprocedure,
    'public.contest_v2_correction_receipts(uuid[])'::regprocedure,
    'public.contest_v2_corrections(uuid,uuid,integer)'::regprocedure,
    'public.contest_v2_create(uuid,jsonb,text,uuid[],uuid[],jsonb)'::regprocedure,
    'public.contest_v2_daily(uuid,date,uuid,integer)'::regprocedure,
    'public.contest_v2_decide(uuid,uuid,text,text)'::regprocedure,
    'public.contest_v2_delta(uuid,date,text,integer)'::regprocedure,
    'public.contest_v2_finalize(uuid,uuid,integer)'::regprocedure,
    'public.contest_v2_get(uuid)'::regprocedure,
    'public.contest_v2_issue_certificate(uuid,uuid,integer,text)'::regprocedure,
    'public.contest_v2_list()'::regprocedure,
    'public.contest_v2_manage(uuid)'::regprocedure,
    'public.contest_v2_overview(uuid,integer,integer)'::regprocedure,
    'public.contest_v2_participation(uuid,uuid,uuid[],text,text)'::regprocedure,
    'public.contest_v2_progress(uuid,uuid)'::regprocedure,
    'public.contest_v2_record(uuid,uuid,uuid,date,text,text,text,text,integer,uuid)'::regprocedure,
    'public.contest_v2_record_batch(uuid,jsonb)'::regprocedure,
    'public.contest_v2_rejected_draft(uuid)'::regprocedure,
    'public.contest_v2_reopen(uuid,uuid,text)'::regprocedure,
    'public.contest_v2_results(uuid,uuid,integer)'::regprocedure,
    'public.contest_v2_review_correction(uuid,uuid,boolean,integer)'::regprocedure,
    'public.contest_v2_setup(text,uuid[])'::regprocedure,
    'public.contest_v2_signoff(uuid,uuid,integer)'::regprocedure,
    'public.contest_v2_suspend(uuid,uuid,date,text[],boolean,text)'::regprocedure,
    'public.contest_v2_transition(uuid,uuid,text,text)'::regprocedure
  ];
  jobs text[] := array[
    'halaqati-competition-v2-notices',
    'halaqati-competition-v2-journal-retention',
    'halaqati-competition-v2-push',
    'halaqati-competition-v2-cache-cleanup'
  ];
begin
  if current_user <> 'postgres' then raise exception 'Administrative activation required'; end if;
  perform pg_advisory_xact_lock(29139, 104);
  if (select enabled from competition_v2_private.config where singleton) then raise exception 'Competition already active'; end if;
  if not exists (
    select 1 from competition_v2_private.rollout_readiness r
    where r.singleton and r.passed and r.worker_version = '29139-push-v1'
      and r.checked_at > clock_timestamp() - interval '15 minutes'
  ) then raise exception 'Firebase dry-run not verified; request a new probe'; end if;
  if exists (
    select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
    where n.nspname = 'public' and p.proname like 'contest_v2_%'
      and (
        not (p.oid = any(allowed::oid[]))
        or not p.prosecdef
        or has_function_privilege('anon', p.oid, 'EXECUTE')
        or (p.proname <> 'contest_v2_capabilities' and has_function_privilege('authenticated', p.oid, 'EXECUTE'))
      )
  ) then raise exception 'Unexpected competition RPC catalog/grants'; end if;
  if has_schema_privilege('authenticated', 'competition_v2_private', 'USAGE')
     or has_schema_privilege('anon', 'competition_v2_private', 'USAGE')
     or exists (select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace where n.nspname = 'competition_v2_private' and c.relkind = 'r' and not c.relrowsecurity)
     or exists (
       select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
       where n.nspname = 'public' and p.proname like 'competition_push_%'
         and (has_function_privilege('authenticated', p.oid, 'EXECUTE') or has_function_privilege('anon', p.oid, 'EXECUTE') or not has_function_privilege('service_role', p.oid, 'EXECUTE'))
     )
  then raise exception 'Private schema/worker isolation failed'; end if;
  if exists (select 1 from cron.job j where j.jobname = any(jobs)) then raise exception 'Unexpected existing V2 scheduler jobs'; end if;
  foreach sig in array allowed loop execute format('grant execute on function %s to authenticated', sig); end loop;
  update competition_v2_private.config set enabled = true where singleton;
  perform competition_v2_private.register_verified_jobs();
  if (select count(*) from cron.job j where j.jobname = any(jobs) and j.active) <> 4 then raise exception 'Expected four active competition jobs'; end if;
  if exists (select 1 from unnest(allowed) fn where not has_function_privilege('authenticated', fn, 'EXECUTE')) then raise exception 'Client grant incomplete'; end if;
  perform pg_notify('pgrst', 'reload schema');
  return competition_v2_private.rollout_status();
end
$function$;

notify pgrst, 'reload schema';

commit;
