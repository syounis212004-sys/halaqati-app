-- Independent circles use NULL association_id by design; NULL is not a wildcard.
-- SQL-only: same RPC signatures, same RLS, same approval stages, same rate limit.
-- Source: inspected deployed definitions 2026-12-23. Stage and approve before deploying.
begin;

CREATE OR REPLACE FUNCTION public.stamp_association()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if new.association_id is null then new.association_id := public.my_association(); end if;
  return new;
end $function$;

CREATE OR REPLACE FUNCTION public.rc_create_link_request(p_guardian uuid, p_national_id text, p_birth_date date)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_nid text;
  v_sid uuid;
  v_fails integer;
  v_status text;
  v_name text;
  v_scope uuid;
  v_match_count bigint;
  t record;
begin
  if p_guardian is null or p_guardian is distinct from auth.uid() then
    return jsonb_build_object('ok', false, 'error', 'تعذر التحقق من نطاق الحساب');
  end if;
  select association_id into v_scope from public.profiles
  where id = p_guardian and not coalesce(frozen,false)
    and (approval_status = 'pending' or (approval_status = 'approved' and role = 'guardian' and active))
  for update;
  if not found then
    return jsonb_build_object('ok', false, 'error', 'تعذر التحقق من نطاق الحساب');
  end if;
  v_nid := regexp_replace(translate(coalesce(p_national_id, ''), '٠١٢٣٤٥٦٧٨٩', '0123456789'), '\s', '', 'g');
  if v_nid !~ '^[0-9]{5,20}$' then
    return jsonb_build_object('ok', false, 'error', 'رقم هوية الطالب غير صالح');
  end if;
  if p_birth_date is null then
    return jsonb_build_object('ok', false, 'error', 'تاريخ ميلاد الطالب مطلوب');
  end if;
  select count(*) into v_fails from public.rc_link_attempts
  where user_id = p_guardian and not ok and created_at > now() - interval '1 hour';
  if v_fails >= 5 then
    return jsonb_build_object('ok', false, 'error', 'محاولات كثيرة غير صحيحة. حاول بعد ساعة أو تواصل مع الإدارة');
  end if;

  select s.id, s.full_name, count(*) over () into v_sid, v_name, v_match_count
  from public.students s
  where regexp_replace(translate(coalesce(s.national_id, ''), '٠١٢٣٤٥٦٧٨٩', '0123456789'), '\s', '', 'g') = v_nid
    and s.date_of_birth = p_birth_date
    and s.status = 'active' and s.association_id is not distinct from v_scope
  limit 1;

  if v_sid is null or v_match_count <> 1 then
    insert into public.rc_link_attempts(user_id, ok) values (p_guardian, false);
    return jsonb_build_object('ok', false, 'error', 'البيانات غير مطابقة لأي طالب مسجّل');
  end if;
  insert into public.rc_link_attempts(user_id, ok) values (p_guardian, true);

  if exists (select 1 from public.student_guardians where student_id = v_sid and guardian_id = p_guardian) then
    return jsonb_build_object('ok', false, 'error', 'هذا الطالب مرتبط بحسابك مسبقًا');
  end if;

  v_status := case when public.rc_student_has_teacher(v_sid) then 'pending' else 'teacher_approved' end;
  insert into public.guardian_link_requests (guardian_id, student_id, status)
  values (p_guardian, v_sid, v_status)
  on conflict (guardian_id, student_id) do update
    set status = excluded.status, reason = null, teacher_id = null, teacher_at = null, admin_id = null, admin_at = null,
        created_at = now()
    where public.guardian_link_requests.status = 'rejected';

  -- tell the people who must act next
  if v_status = 'pending' then
    for t in
      select distinct u.id from (
        select s.primary_teacher_id as id from public.students s where s.id = v_sid and s.primary_teacher_id is not null
        union
        select ht.teacher_id from public.students s join public.halaqa_teachers ht on ht.halaqa_id = s.halaqa_id where s.id = v_sid
      ) u
      join public.profiles reviewer on reviewer.id = u.id
      where reviewer.role = 'teacher' and reviewer.approval_status = 'approved'
        and reviewer.active and not reviewer.frozen
        and reviewer.association_id is not distinct from v_scope
    loop
      perform public.rc_approval_notify(t.id, 'طلب ربط ولي أمر',
        'طلب ولي أمر جديد لربط حسابه بالطالب ' || v_name || '. راجعه من «طلبات الاعتماد».',
        'link-req:' || p_guardian::text || ':' || v_sid::text || ':t:' || to_char(now(), 'YYYYMMDDHH24MISS'));
    end loop;
  else
    for t in select id from public.profiles where role = 'admin' and approval_status = 'approved' and active and not frozen and (is_platform_owner or association_id = v_scope) loop
      perform public.rc_approval_notify(t.id, 'طلب ربط ولي أمر',
        'طلب ولي أمر جديد لربط حسابه بالطالب ' || v_name || ' (لا يوجد محفّظ للحلقة). راجعه من «طلبات الاعتماد».',
        'link-req:' || p_guardian::text || ':' || v_sid::text || ':a:' || to_char(now(), 'YYYYMMDDHH24MISS'));
    end loop;
  end if;

  return jsonb_build_object('ok', true, 'stage', case when v_status = 'pending' then 'teacher' else 'admin' end);
end $function$;

CREATE OR REPLACE FUNCTION public.rc_pending_requests()
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  uid uuid := auth.uid();
  r text := public.current_role()::text;
  res jsonb;
  scope_id uuid := public.my_association();
  owner boolean := public.is_platform_owner();
begin
  if uid is null or r not in ('admin', 'supervisor', 'teacher') or not exists (
    select 1 from public.profiles reviewer
    where reviewer.id = uid and reviewer.active and not reviewer.frozen
      and reviewer.approval_status = 'approved'
  ) then return '[]'::jsonb; end if;

  select coalesce(jsonb_agg(x order by x ->> 'created_at'), '[]'::jsonb) into res from (
    select jsonb_build_object(
      'kind', 'account', 'id', p.id, 'name', p.full_name, 'email', p.email, 'phone', p.phone,
      'role', p.requested_role::text, 'stage', 'account', 'created_at', p.created_at) as x
    from public.profiles p
    where r in ('admin', 'supervisor')
      and p.approval_status = 'pending' and p.onboarded
      and p.id <> uid and not p.frozen
      and (owner or (scope_id is not null and p.association_id = scope_id))
      and ((r = 'admin' and p.requested_role::text in ('teacher', 'supervisor', 'observer'))
        or (r = 'supervisor' and p.requested_role::text = 'teacher'))
    union all
    select jsonb_build_object(
      'kind', 'link', 'id', l.id, 'name', gp.full_name, 'email', gp.email, 'phone', gp.phone, 'role', 'guardian',
      'student', s.full_name, 'halaqa', h.name,
      'stage', case when l.status = 'teacher_approved' then 'admin' else 'teacher' end,
      'teacher_name', tp.full_name, 'created_at', l.created_at) as x
    from public.guardian_link_requests l
    join public.profiles gp on gp.id = l.guardian_id
    join public.students s on s.id = l.student_id
    left join public.halaqas h on h.id = s.halaqa_id
    left join public.profiles tp on tp.id = l.teacher_id
    where (owner or (scope_id is not null and s.association_id = scope_id)
      or (r = 'teacher' and scope_id is null and s.association_id is null))
      and gp.association_id is not distinct from s.association_id
      and gp.id <> uid
      and ((r = 'admin' and l.status in ('pending', 'teacher_approved'))
       or (r = 'teacher' and l.status = 'pending' and public.rc_is_student_teacher(uid, l.student_id)))
  ) q;
  return res;
end $function$;

CREATE OR REPLACE FUNCTION public.rc_review_request(p_kind text, p_id uuid, p_action text, p_reason text DEFAULT NULL::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  uid uuid := auth.uid();
  r text := public.current_role()::text;
  tp public.profiles%rowtype;
  l public.guardian_link_requests%rowtype;
  v_reason text := nullif(trim(coalesce(p_reason, '')), '');
  student public.students%rowtype;
  scope_id uuid := public.my_association();
  owner boolean := public.is_platform_owner();
  a record;
begin
  if uid is null or r not in ('admin', 'supervisor', 'teacher') or not exists (
    select 1 from public.profiles reviewer
    where reviewer.id = uid and reviewer.active and not reviewer.frozen
      and reviewer.approval_status = 'approved'
  ) then
    raise exception 'لا تملك صلاحية مراجعة الطلبات';
  end if;
  if p_action is null or p_action not in ('approve', 'reject') then raise exception 'إجراء غير صالح'; end if;

  if p_kind = 'account' then
    select * into tp from public.profiles where id = p_id for update;
    if not found then return jsonb_build_object('ok', false, 'error', 'الطلب غير موجود'); end if;
    if tp.id = uid or (
      (r = 'admin' or (r = 'supervisor' and tp.requested_role::text = 'teacher'))
      and (owner or tp.association_id = scope_id)
    ) is not true then
      raise exception 'لا تملك صلاحية على هذا الطلب' using errcode = '42501';
    end if;
    if tp.approval_status <> 'pending' or tp.frozen or not tp.onboarded then
      return jsonb_build_object('ok', false, 'error', 'تمت معالجة هذا الطلب مسبقًا');
    end if;
    if coalesce(tp.requested_role, tp.role)::text = 'guardian' then
      return jsonb_build_object('ok', false, 'error', 'راجع طلب الربط الخاص بولي الأمر');
    end if;
    if tp.requested_role is null or tp.requested_role::text not in ('teacher', 'supervisor', 'observer') then
      raise exception 'نوع الحساب المطلوب غير صالح';
    end if;

    perform set_config('halaqati.review_ok', '1', true);
    if p_action = 'approve' then
      update public.profiles
         set role = tp.requested_role, approval_status = 'approved', active = true,
             approved_at = now(), approved_by = uid, rejection_reason = null
       where id = p_id;
      perform public.rc_approval_notify(p_id, 'تم اعتماد حسابك', 'تم اعتماد حسابك. يمكنك الآن استخدام التطبيق.',
        'acct-ok:' || p_id::text || ':' || to_char(now(), 'YYYYMMDDHH24MISS'));
    else
      update public.profiles
         set approval_status = 'rejected', active = false, rejection_reason = v_reason
       where id = p_id;
    end if;
    perform set_config('halaqati.review_ok', '', true);
    perform public.rc_audit('profiles', p_id::text, 'rc_review_account_' || p_action,
      jsonb_build_object('by_role', r, 'role', tp.requested_role::text, 'reason', v_reason));
    return jsonb_build_object('ok', true);

  elsif p_kind = 'link' then
    select * into l from public.guardian_link_requests where id = p_id for update;
    if not found then return jsonb_build_object('ok', false, 'error', 'الطلب غير موجود'); end if;
    select * into tp from public.profiles where id = l.guardian_id for update;
    select * into student from public.students where id = l.student_id for update;
    if student.id is null or tp.id is null or tp.id = uid
       or not (r = 'admin' or (r = 'teacher' and public.rc_is_student_teacher(uid, l.student_id)))
       or not (owner or coalesce(student.association_id = scope_id, false)
         or (r = 'teacher' and scope_id is null and student.association_id is null))
       or tp.association_id is distinct from student.association_id then
      raise exception 'لا تملك صلاحية على هذا الطلب' using errcode = '42501';
    end if;
    if p_action = 'approve' and (
      student.status <> 'active' or tp.frozen or not tp.onboarded
      or not ((tp.approval_status = 'pending' and tp.requested_role::text = 'guardian')
           or (tp.approval_status = 'approved' and tp.role::text = 'guardian' and tp.active))
    ) is not false then
      return jsonb_build_object('ok', false, 'error', 'حالة الطالب أو حساب ولي الأمر لا تسمح بالربط');
    end if;
    if r = 'admin' and p_action = 'approve' and exists (
      select 1 from public.student_guardians sg join public.students child on child.id = sg.student_id
      where sg.guardian_id = tp.id and child.association_id is distinct from student.association_id
    ) then
      return jsonb_build_object('ok', false, 'error', 'يرتبط هذا الحساب بطالب في جمعية أخرى');
    end if;

    if r = 'teacher' then
      if l.status <> 'pending' then
        return jsonb_build_object('ok', false, 'error', 'تمت معالجة هذا الطلب مسبقًا');
      end if;
      if p_action = 'approve' then
        update public.guardian_link_requests
           set status = 'teacher_approved', teacher_id = uid, teacher_at = now() where id = p_id;
        for a in select id from public.profiles where role = 'admin' and approval_status = 'approved' and active and not frozen
          and (is_platform_owner or association_id = student.association_id) loop
          perform public.rc_approval_notify(a.id, 'وافق المحفّظ على طلب ولي أمر',
            'وافق المحفّظ على ربط ولي أمر بالطالب ' || coalesce(student.full_name, '') || '. بانتظار تأكيدك من «طلبات الاعتماد».',
            'link-tok:' || p_id::text);
        end loop;
      else
        update public.guardian_link_requests
           set status = 'rejected', teacher_id = uid, teacher_at = now(), reason = v_reason where id = p_id;
        perform public.rc_approval_notify(l.guardian_id, 'تم رفض طلب الربط',
          coalesce(v_reason, 'رفض محفّظ الحلقة طلب ربط حسابك بالطالب.'),
          'link-rej:' || p_id::text || ':' || to_char(now(), 'YYYYMMDDHH24MISS'));
      end if;

    elsif r = 'admin' then
      if l.status not in ('pending', 'teacher_approved') then
        return jsonb_build_object('ok', false, 'error', 'تمت معالجة هذا الطلب مسبقًا');
      end if;
      if p_action = 'approve' then
        update public.guardian_link_requests
           set status = 'approved', admin_id = uid, admin_at = now() where id = p_id;
        if tp.approval_status = 'pending' then
          perform set_config('halaqati.review_ok', '1', true);
          perform set_config('halaqati.guardian_link_approval', '1', true);
          update public.profiles
             set role = 'guardian', approval_status = 'approved', active = true,
                 approved_at = now(), approved_by = uid, rejection_reason = null
           where id = l.guardian_id;
          perform set_config('halaqati.guardian_link_approval', '', true);
          perform set_config('halaqati.review_ok', '', true);
        end if;
        insert into public.student_guardians (student_id, guardian_id, relation, is_primary)
        values (l.student_id, l.guardian_id, 'ولي أمر',
          not exists (select 1 from public.student_guardians existing where existing.student_id = l.student_id and existing.is_primary))
        on conflict (student_id, guardian_id) do nothing;
        perform public.rc_approval_notify(l.guardian_id, 'تم اعتماد طلب الربط',
          'تم ربط حسابك بالطالب ' || coalesce(student.full_name, '') || '. يمكنك متابعة ابنك الآن.',
          'link-ok:' || p_id::text);
      else
        update public.guardian_link_requests
           set status = 'rejected', admin_id = uid, admin_at = now(), reason = v_reason where id = p_id;
        perform public.rc_approval_notify(l.guardian_id, 'تم رفض طلب الربط',
          coalesce(v_reason, 'رفض مسؤول النظام طلب ربط حسابك بالطالب.'),
          'link-rej:' || p_id::text || ':' || to_char(now(), 'YYYYMMDDHH24MISS'));
      end if;
    else
      raise exception 'لا تملك صلاحية على هذا الطلب';
    end if;

    perform public.rc_audit('guardian_link_requests', p_id::text, 'rc_review_link_' || p_action,
      jsonb_build_object('by_role', r, 'student_id', l.student_id, 'guardian_id', l.guardian_id, 'reason', v_reason));
    return jsonb_build_object('ok', true);
  end if;

  raise exception 'نوع الطلب غير صالح';
end $function$;

-- Reassert existing internal-only grants (CREATE OR REPLACE preserves ACLs).
revoke execute on function public.rc_create_link_request(uuid,text,date) from public, anon, authenticated;
revoke execute on function public.stamp_association() from public, anon, authenticated;

-- Owner confirmed the obsolete "first association" is not the independent circles' tenant.
-- Detach ONLY pending, unonboarded guardians with no requests/links; never move a student,
-- an approved user, another association's members, or reactivate/delete an association.
do $cleanup$
begin
  if (select count(*) from public.associations where name = 'الجمعية الأولى' and status = 'suspended') > 1 then
    raise exception 'Ambiguous obsolete association; stop for manual review';
  end if;
  perform set_config('halaqati.review_ok','1',true);
  update public.profiles p
     set association_id = null
    from public.associations a
   where p.association_id = a.id and a.name = 'الجمعية الأولى' and a.status = 'suspended'
     and p.approval_status = 'pending' and p.role = 'guardian' and p.requested_role = 'guardian'
     and not p.onboarded and not p.frozen and p.approved_by is null
     and not p.is_platform_owner
     and not exists(select 1 from public.guardian_link_requests l where l.guardian_id=p.id)
     and not exists(select 1 from public.student_guardians l where l.guardian_id=p.id);
  perform set_config('halaqati.review_ok','',true);
end $cleanup$;

commit;
