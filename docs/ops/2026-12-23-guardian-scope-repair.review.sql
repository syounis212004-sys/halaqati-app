-- REVIEW ONLY: execute on an isolated staging database with synthetic fixtures first.
-- Never run as an automatic migration. The platform owner must verify the intended
-- association and exact circle/account IDs, including any pending account to move.
-- No RLS, RPC, roles, approval flags or rate-limit changes.
begin;
set local lock_timeout = '5s';
set local statement_timeout = '30s';

do $repair$
declare
  -- Fill these ONLY after owner-approved mapping. Defaults deliberately fail closed.
  target_scope uuid := null;
  circle_ids uuid[] := array[]::uuid[];
  legacy_profile_ids uuid[] := array[]::uuid[];
  pending_profile_ids uuid[] := array[]::uuid[];
  affected_students integer;
begin
  if current_user <> 'postgres' or auth.uid() is not null then
    raise exception 'Privileged maintenance transaction only';
  end if;
  if target_scope is null or cardinality(circle_ids) = 0
     or cardinality(legacy_profile_ids) = 0 then
    raise exception 'Owner-approved association, circles and legacy reviewers required';
  end if;

  lock table public.associations, public.halaqas, public.students,
    public.profiles, public.halaqa_teachers, public.student_guardians
    in share row exclusive mode;

  if not exists (select 1 from public.associations a
    where a.id = target_scope and a.status = 'active'
      and (a.subscription_expires_at is null
        or current_date <= a.subscription_expires_at + a.grace_days)) then
    raise exception 'Target association is absent, suspended or expired';
  end if;

  if (select count(*) from public.halaqas h where h.id = any(circle_ids)
        and h.association_id is null and h.center_id is null) <> cardinality(circle_ids) then
    raise exception 'Circle mapping changed or contains already scoped/center-owned circles';
  end if;
  if exists (select 1 from public.students s where s.halaqa_id = any(circle_ids)
    and s.association_id is not null and s.association_id <> target_scope) then
    raise exception 'Conflicting student association; manual reconciliation required';
  end if;
  if (select count(*) from public.profiles p where p.id = any(legacy_profile_ids)
        and p.association_id is null and p.approval_status = 'approved'
        and not p.is_platform_owner) <> cardinality(legacy_profile_ids) then
    raise exception 'Invalid legacy profile mapping';
  end if;
  if (select count(*) from public.profiles p
    join public.associations a on a.id = p.association_id
    where p.id = any(pending_profile_ids) and p.approval_status = 'pending'
      and not p.onboarded and not p.frozen and not p.is_platform_owner
      and a.status = 'suspended') <> cardinality(pending_profile_ids) then
    raise exception 'Pending mapping changed; do not automatically move scoped accounts';
  end if;

  -- All existing assigned teachers and linked guardians/supervisors of the selected
  -- circles must already have the target scope or be explicitly mapped above.
  if exists (
    select 1 from (
      select ht.teacher_id id from public.halaqa_teachers ht where ht.halaqa_id = any(circle_ids)
      union select s.primary_teacher_id from public.students s where s.halaqa_id = any(circle_ids)
      union select h.supervisor_id from public.halaqas h where h.id = any(circle_ids)
      union select sg.guardian_id from public.student_guardians sg
        join public.students s on s.id = sg.student_id where s.halaqa_id = any(circle_ids)
    ) refs join public.profiles p on p.id = refs.id
    where p.association_id is distinct from target_scope and not p.is_platform_owner
      and not (p.id = any(legacy_profile_ids))
  ) then raise exception 'Missing owner-approved reviewer/guardian mapping'; end if;

  -- Do not move a linked existing guardian across association boundaries.
  if exists (select 1 from public.student_guardians sg
    join public.students s on s.id = sg.student_id
    where sg.guardian_id = any(legacy_profile_ids)
      and not (s.halaqa_id = any(circle_ids))
      and s.association_id is distinct from target_scope) then
    raise exception 'Guardian has other children outside selected/target scope';
  end if;

  select count(*) into affected_students from public.students
    where halaqa_id = any(circle_ids) and association_id is null;

  -- Existing server-side trigger rc90_halaqa_assoc_students propagates circle scope.
  update public.halaqas set association_id = target_scope where id = any(circle_ids);
  if exists (select 1 from public.students where halaqa_id = any(circle_ids)
    and association_id is distinct from target_scope) then
    raise exception 'Student scope cascade failed';
  end if;

  -- Existing protected-field maintenance guard, transaction-local, only in this
  -- privileged owner-reviewed operation; never exposed in client or new RPC.
  perform set_config('halaqati.review_ok','1',true);
  update public.profiles set association_id = target_scope
    where id = any(legacy_profile_ids) or id = any(pending_profile_ids);
  perform set_config('halaqati.review_ok','',true);
  if exists (select 1 from public.profiles where
      (id = any(legacy_profile_ids) or id = any(pending_profile_ids))
      and association_id is distinct from target_scope) then
    raise exception 'Profile mapping failed';
  end if;
  raise notice 'Verified staged scope repair: % students; % circles; % legacy accounts; % pending accounts',
    affected_students, cardinality(circle_ids), cardinality(legacy_profile_ids), cardinality(pending_profile_ids);
end
$repair$;

-- Default is ALWAYS rollback. Only after staging RPC + RLS tests and explicit
-- production authorization may an operator prepare a separate reviewed deployment.
rollback;
