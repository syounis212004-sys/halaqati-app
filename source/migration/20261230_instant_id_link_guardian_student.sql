-- Instant guardian & student linking by national ID only (no approval wait)
-- User-approved policy:
--   - Single factor: student national_id only (optional p_birth_date accepted for backwards compatibility).
--   - Strict limit: max 3 failed attempts per user per hour; 4th attempt is rejected.
--   - Instant approval & link for guardian (student_guardians) and student (students.user_id).
--   - Immediate notification to halaqa teachers and association admins + audit log entry.

create or replace function public.rc_instant_link_by_national_id(
    p_user uuid,
    p_role text,
    p_national_id text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_nid text;
    v_sid uuid;
    v_name text;
    v_student_assoc uuid;
    v_student_user_id uuid;
    v_match_count bigint;
    v_fails integer;
    v_profile public.profiles%rowtype;
    v_role_label text;
    t record;
begin
    if p_user is null or p_user is distinct from auth.uid() then
        return jsonb_build_object('ok', false, 'error', 'تعذر التحقق من نطاق الحساب');
    end if;

    if p_role not in ('guardian', 'student') then
        return jsonb_build_object('ok', false, 'error', 'نوع الحساب غير صالح للربط الفوري');
    end if;

    select * into v_profile
    from public.profiles
    where id = p_user
      and not coalesce(frozen, false)
    for update;

    if not found then
        return jsonb_build_object('ok', false, 'error', 'تعذر التحقق من نطاق الحساب');
    end if;

    if not (
        v_profile.approval_status = 'pending'
        or (v_profile.approval_status = 'approved' and v_profile.active and v_profile.role::text = p_role)
    ) then
        return jsonb_build_object('ok', false, 'error', 'حالة الحساب لا تسمح بهذا الإجراء');
    end if;

    v_nid := regexp_replace(translate(coalesce(p_national_id, ''), '٠١٢٣٤٥٦٧٨٩', '0123456789'), '\s', '', 'g');
    if v_nid !~ '^[0-9]{5,20}$' then
        return jsonb_build_object('ok', false, 'error', 'رقم هوية الطالب غير صالح');
    end if;

    -- Strict cap: 3 failed attempts per hour per user.
    select count(*) into v_fails
    from public.rc_link_attempts
    where user_id = p_user
      and not ok
      and created_at > now() - interval '1 hour';

    if v_fails >= 3 then
        return jsonb_build_object(
            'ok', false,
            'error', 'تجاوزت الحد المسموح (3 محاولات غير صحيحة). حاول بعد ساعة أو تواصل مع الإدارة.'
        );
    end if;

    select s.id, s.full_name, s.association_id, s.user_id, count(*) over ()
      into v_sid, v_name, v_student_assoc, v_student_user_id, v_match_count
    from public.students s
    where regexp_replace(translate(coalesce(s.national_id, ''), '٠١٢٣٤٥٦٧٨٩', '0123456789'), '\s', '', 'g') = v_nid
      and s.status = 'active'
    limit 1;

    if v_sid is null or v_match_count <> 1 then
        insert into public.rc_link_attempts(user_id, ok) values (p_user, false);
        return jsonb_build_object(
            'ok', false,
            'error', 'رقم الهوية غير مطابق لأي طالب فعّال (المتبقي: ' || greatest(0, 2 - v_fails) || ' محاولة).'
        );
    end if;

    if p_role = 'student' and v_student_user_id is not null and v_student_user_id <> p_user then
        insert into public.rc_link_attempts(user_id, ok) values (p_user, false);
        return jsonb_build_object('ok', false, 'error', 'هذا الطالب مرتبط بحساب طالب آخر مسبقًا');
    end if;

    if p_role = 'guardian' and exists (
        select 1 from public.student_guardians where student_id = v_sid and guardian_id = p_user
    ) then
        return jsonb_build_object('ok', false, 'error', 'هذا الطالب مرتبط بحسابك مسبقًا');
    end if;

    insert into public.rc_link_attempts(user_id, ok) values (p_user, true);

    if p_role = 'guardian' then
        insert into public.student_guardians (student_id, guardian_id, relation, is_primary)
        values (
            v_sid,
            p_user,
            'ولي أمر',
            not exists (select 1 from public.student_guardians sg where sg.student_id = v_sid and sg.is_primary)
        )
        on conflict (student_id, guardian_id) do nothing;
        v_role_label := 'ولي أمر';
    else
        update public.students
           set user_id = p_user
         where id = v_sid
           and (user_id is null or user_id = p_user);
        v_role_label := 'طالب';
    end if;

    -- Activate pending guardian/student account immediately without waiting for approval.
    if v_profile.approval_status = 'pending' then
        perform set_config('halaqati.review_ok', '1', true);
        perform set_config('halaqati.guardian_link_approval', '1', true);
        update public.profiles
           set role = p_role::public.app_role,
               requested_role = p_role::public.app_role,
               approval_status = 'approved',
               active = true,
               approved_at = coalesce(approved_at, now()),
               rejection_reason = null,
               association_id = coalesce(association_id, v_student_assoc),
               onboarded = true
         where id = p_user;
        perform set_config('halaqati.guardian_link_approval', '', true);
        perform set_config('halaqati.review_ok', '', true);
    end if;

    -- Notify halaqa teachers and association admins immediately.
    for t in
        select distinct u.id
        from (
            select s.primary_teacher_id as id from public.students s where s.id = v_sid and s.primary_teacher_id is not null
            union
            select ht.teacher_id from public.students s join public.halaqa_teachers ht on ht.halaqa_id = s.halaqa_id where s.id = v_sid
            union
            select p.id from public.profiles p
            where p.role = 'admin' and p.approval_status = 'approved' and p.active and not p.frozen
              and (p.is_platform_owner or (v_student_assoc is not null and p.association_id = v_student_assoc))
        ) u
        join public.profiles reviewer on reviewer.id = u.id
        where reviewer.active and not coalesce(reviewer.frozen, false)
    loop
        perform public.rc_approval_notify(
            t.id,
            'انضمام ' || v_role_label || ' جديد',
            'تم ربط حساب ' || v_role_label || ' (' || coalesce(nullif(trim(v_profile.full_name), ''), 'مستخدم') || ') مباشرةً بالطالب ' || coalesce(v_name, '') || ' عبر رقم الهوية.',
            'instant-link:' || p_role || ':' || p_user::text || ':' || v_sid::text || ':' || to_char(now(), 'YYYYMMDDHH24MISS')
        );
    end loop;

    perform public.rc_audit(
        case when p_role = 'guardian' then 'student_guardians' else 'students' end,
        v_sid::text,
        'rc_instant_link_' || p_role,
        jsonb_build_object('user_id', p_user, 'student_id', v_sid, 'mode', 'national_id_only')
    );

    return jsonb_build_object('ok', true, 'linked', true, 'student_id', v_sid, 'student_name', v_name, 'role', p_role);
end;
$$;

revoke all on function public.rc_instant_link_by_national_id(uuid, text, text) from public, anon, authenticated;

-- Backwards-compatible guardian link RPC: now links immediately by national ID only (p_birth_date optional).
create or replace function public.rc_request_guardian_link(
    p_national_id text,
    p_birth_date date default null
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    uid uuid := auth.uid();
begin
    if uid is null then
        raise exception 'غير مسجّل الدخول';
    end if;
    return public.rc_instant_link_by_national_id(uid, 'guardian', p_national_id);
end;
$$;

-- New student self-link RPC by national ID only.
create or replace function public.rc_request_student_link(
    p_national_id text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    uid uuid := auth.uid();
begin
    if uid is null then
        raise exception 'غير مسجّل الدخول';
    end if;
    return public.rc_instant_link_by_national_id(uid, 'student', p_national_id);
end;
$$;

-- Update rc_complete_signup to support student + instant guardian/student link by national ID only.
create or replace function public.rc_complete_signup(
    p_name text,
    p_phone text,
    p_role text,
    p_national_id text default null::text,
    p_birth_date date default null::date
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    uid uuid := auth.uid();
    me public.profiles%rowtype;
    res jsonb;
    t record;
begin
    if uid is null then raise exception 'غير مسجّل الدخول'; end if;
    select * into me from public.profiles where id = uid for update;
    if not found then raise exception 'لا يوجد ملف لهذا الحساب'; end if;
    if me.approval_status <> 'pending' then
        return jsonb_build_object('ok', false, 'error', 'حالة الحساب لا تسمح بهذا الإجراء');
    end if;
    if p_role not in ('guardian', 'student', 'teacher', 'supervisor', 'observer') then
        return jsonb_build_object('ok', false, 'error', 'نوع الحساب غير صالح');
    end if;
    if length(trim(coalesce(p_name, ''))) < 3 then
        return jsonb_build_object('ok', false, 'error', 'اكتب الاسم الكامل');
    end if;

    -- Save name & phone before instant link notification reads them;
    -- keep onboarded = false for guardian/student until instant link succeeds so they can retry up to 3 times.
    perform set_config('halaqati.review_ok', '1', true);
    update public.profiles
       set full_name = trim(p_name),
           phone = nullif(trim(coalesce(p_phone, '')), ''),
           requested_role = p_role::public.app_role,
           onboarded = (p_role not in ('guardian', 'student'))
     where id = uid;
    perform set_config('halaqati.review_ok', '', true);

    if p_role in ('guardian', 'student') then
        res := public.rc_instant_link_by_national_id(uid, p_role, p_national_id);
        if not coalesce((res ->> 'ok')::boolean, false) then
            return res;
        end if;
        perform public.rc_audit('profiles', uid::text, 'rc_complete_signup_instant', jsonb_build_object('role', p_role));
        return res;
    end if;

    if p_role = 'teacher' then
        for t in select id from public.profiles where role in ('supervisor', 'admin') and approval_status = 'approved' and active loop
            perform public.rc_approval_notify(t.id, 'طلب حساب محفّظ',
                'طلب جديد من ' || trim(p_name) || ' لحساب محفّظ. راجعه من «طلبات الاعتماد».',
                'acct-req:' || uid::text || ':' || to_char(now(), 'YYYYMMDDHH24MISS'));
        end loop;
    elsif p_role = 'supervisor' then
        for t in select id from public.profiles where role = 'admin' and approval_status = 'approved' and active loop
            perform public.rc_approval_notify(t.id, 'طلب حساب مشرف',
                'طلب جديد من ' || trim(p_name) || ' لحساب مشرف حلقات. راجعه من «طلبات الاعتماد».',
                'acct-req:' || uid::text || ':' || to_char(now(), 'YYYYMMDDHH24MISS'));
        end loop;
    elsif p_role = 'observer' then
        for t in select id from public.profiles where role = 'admin' and approval_status = 'approved' and active loop
            perform public.rc_approval_notify(t.id, 'طلب حساب مانح',
                'طلب جديد من ' || trim(p_name) || ' لحساب مانح. راجعه من «طلبات الاعتماد».',
                'acct-req:' || uid::text || ':' || to_char(now(), 'YYYYMMDDHH24MISS'));
        end loop;
    end if;

    perform public.rc_audit('profiles', uid::text, 'rc_complete_signup', jsonb_build_object('role', p_role));
    return jsonb_build_object('ok', true, 'stage', case when p_role = 'teacher' then 'supervisor' else 'admin' end);
end;
$$;

grant execute on function public.rc_request_guardian_link(text, date) to authenticated;
grant execute on function public.rc_request_student_link(text) to authenticated;
grant execute on function public.rc_complete_signup(text, text, text, text, date) to authenticated;
