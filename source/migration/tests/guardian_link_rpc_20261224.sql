\set ON_ERROR_STOP on
-- DISPOSABLE EMPTY PostgreSQL database only. Never execute production.
-- Invoke: psql -X -v ON_ERROR_STOP=1 -v rpc_before=/path/to/rpc-rollback.sql -v rpc_after=/path/to/rpc-candidate.sql -d guardian_rpc_fixture -f guardian_rpc_20261224.sql
-- Minimal synthetic schema adapted from source/migration/tests/guardian_link_review_scope.sql.
-- Auth simulated via auth.uid(), then all endpoint calls use SET ROLE authenticated. Exact live function bodies used, not mocked. Companion RLS fixture covers table/record isolation.
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='anon') THEN CREATE ROLE anon; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='authenticated') THEN CREATE ROLE authenticated; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='service_role') THEN CREATE ROLE service_role; END IF;
END $$;
CREATE SCHEMA auth;
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$ SELECT nullif(current_setting('fixture.uid',true),'')::uuid $$;
GRANT USAGE ON SCHEMA auth TO authenticated, anon, service_role;
CREATE TYPE public.app_role AS ENUM ('guardian','teacher','supervisor','admin','observer','student');
CREATE TABLE public.profiles(
 id uuid PRIMARY KEY, role public.app_role NOT NULL DEFAULT 'guardian', requested_role public.app_role,
 association_id uuid, approval_status text NOT NULL DEFAULT 'pending', active boolean NOT NULL DEFAULT false,
 frozen boolean NOT NULL DEFAULT false, onboarded boolean NOT NULL DEFAULT true,
 is_platform_owner boolean NOT NULL DEFAULT false, full_name text, email text, phone text, created_at timestamptz DEFAULT now(),
 approved_at timestamptz, approved_by uuid, rejection_reason text
);
CREATE TABLE public.associations(id uuid PRIMARY KEY,status text,subscription_expires_at date,grace_days int);
CREATE TABLE public.halaqas(id uuid PRIMARY KEY,name text,association_id uuid,supervisor_id uuid);
CREATE TABLE public.halaqa_teachers(halaqa_id uuid,teacher_id uuid,PRIMARY KEY(halaqa_id,teacher_id));
CREATE TABLE public.halaqa_supervisors(halaqa_id uuid,supervisor_id uuid);
CREATE TABLE public.students(
 id uuid PRIMARY KEY,association_id uuid,full_name text,status text NOT NULL DEFAULT 'active',
 halaqa_id uuid REFERENCES public.halaqas,primary_teacher_id uuid REFERENCES public.profiles,
 national_id text,date_of_birth date
);
CREATE TABLE public.guardian_link_requests(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),guardian_id uuid REFERENCES public.profiles,
 student_id uuid REFERENCES public.students,status text NOT NULL DEFAULT 'pending',
 teacher_id uuid,teacher_at timestamptz,admin_id uuid,admin_at timestamptz,reason text,created_at timestamptz DEFAULT now(),
 UNIQUE(guardian_id,student_id)
);
CREATE TABLE public.student_guardians(
 student_id uuid REFERENCES public.students,guardian_id uuid REFERENCES public.profiles,relation text,is_primary boolean DEFAULT false NOT NULL,
 created_at timestamptz DEFAULT now(),PRIMARY KEY(student_id,guardian_id)
);
CREATE TABLE public.rc_link_attempts(user_id uuid REFERENCES public.profiles,ok boolean NOT NULL,created_at timestamptz DEFAULT now());
CREATE TABLE public.notifications(recipient_id uuid REFERENCES public.profiles,kind text,title text,body text,source_key text,data jsonb,UNIQUE(recipient_id,source_key));
CREATE TABLE public.management_audit_log(actor_id uuid,entity_table text,entity_id text,action text,after_data jsonb);
CREATE FUNCTION public.fixture_uuid(n int) RETURNS uuid LANGUAGE sql IMMUTABLE AS $$ SELECT ('00000000-0000-4000-8000-'||lpad(n::text,12,'0'))::uuid $$;
CREATE FUNCTION public.fixture_assert(ok boolean,msg text) RETURNS void LANGUAGE plpgsql AS $$ BEGIN IF ok IS DISTINCT FROM true THEN RAISE EXCEPTION 'REGRESSION_FAIL %',msg; END IF; END $$;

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

CREATE OR REPLACE FUNCTION public.is_admin()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select coalesce(public.current_role()='admin',false) $function$;

CREATE OR REPLACE FUNCTION public.assoc_writable(a uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select a is null or public.is_platform_owner() or coalesce((select s.status = 'active' and (s.subscription_expires_at is null or current_date <= s.subscription_expires_at + s.grace_days) from public.associations s where s.id = a), true) $function$;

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

CREATE OR REPLACE FUNCTION public.can_administer_student(sid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select exists(
  select 1 from public.students s
  where s.id=sid and public.can_manage_halaqa(s.halaqa_id)
)
$function$;

CREATE OR REPLACE FUNCTION public.rc_is_student_teacher(p_user uuid, p_student uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select exists (
    select 1 from public.students s
    where s.id = p_student
      and (
        s.primary_teacher_id = p_user
        or exists (select 1 from public.halaqa_teachers ht where ht.halaqa_id = s.halaqa_id and ht.teacher_id = p_user)
      )
  )
$function$;

CREATE OR REPLACE FUNCTION public.rc_approval_notify(p_to uuid, p_title text, p_body text, p_key text)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  insert into public.notifications (recipient_id, kind, title, body, source_key, data)
  values (p_to, 'announcement', p_title, p_body, p_key, '{}'::jsonb)
  on conflict (recipient_id, source_key) do nothing;
exception when others then
  null; -- a notification problem must never block an approval
end $function$;

CREATE OR REPLACE FUNCTION public.rc_audit(p_table text, p_id text, p_action text, p_data jsonb)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  insert into public.management_audit_log (actor_id, entity_table, entity_id, action, after_data)
  values (auth.uid(), p_table, p_id, p_action, p_data);
exception when others then
  null;
end $function$;

CREATE OR REPLACE FUNCTION public.rc_unlink_guardian(p_student_id uuid, p_guardian_id uuid, p_reason text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare s public.students%rowtype; v_count integer; v_reason text:=nullif(trim(p_reason),'');
begin
  if auth.uid() is null or not public.is_admin() or not exists(select 1 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved') then
    raise exception 'إزالة ارتباط ولي الأمر من صلاحية مسؤول النظام' using errcode='42501';
  end if;
  if v_reason is null then raise exception 'سبب إزالة الارتباط مطلوب' using errcode='22023'; end if;
  -- same lock order as review (request first, then student)
  perform 1 from public.guardian_link_requests where student_id=p_student_id and guardian_id=p_guardian_id for update;
  select * into s from public.students where id=p_student_id for update;
  if s.id is null or not (public.is_platform_owner() or (s.association_id is not null and s.association_id=public.my_association())) or not public.assoc_writable(s.association_id) then
    raise exception 'لا تملك صلاحية إدارة ارتباطات هذا الطالب' using errcode='42501';
  end if;
  delete from public.student_guardians where student_id=p_student_id and guardian_id=p_guardian_id;
  get diagnostics v_count=row_count;
  if v_count=0 then return jsonb_build_object('ok',true,'removed',false); end if;
  update public.guardian_link_requests set status='rejected',reason='إزالة الارتباط: '||v_reason,admin_id=auth.uid(),admin_at=now()
    where student_id=p_student_id and guardian_id=p_guardian_id and status in ('pending','teacher_approved','approved');
  -- maintain a single pointer for old clients; all remaining links retain equal access.
  if not exists(select 1 from public.student_guardians where student_id=p_student_id and is_primary) then
    update public.student_guardians set is_primary=true where student_id=p_student_id and guardian_id=(
      select guardian_id from public.student_guardians where student_id=p_student_id order by created_at,guardian_id limit 1);
  end if;
  perform public.rc_audit('student_guardians',p_student_id::text,'rc_unlink_guardian',jsonb_build_object('guardian_id',p_guardian_id,'reason',v_reason));
  return jsonb_build_object('ok',true,'removed',true);
end $function$;

CREATE OR REPLACE FUNCTION public.rc_complete_signup(p_name text, p_phone text, p_role text, p_national_id text DEFAULT NULL::text, p_birth_date date DEFAULT NULL::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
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
  if p_role not in ('guardian', 'teacher', 'supervisor', 'observer') then
    return jsonb_build_object('ok', false, 'error', 'نوع الحساب غير صالح');
  end if;
  if length(trim(coalesce(p_name, ''))) < 3 then
    return jsonb_build_object('ok', false, 'error', 'اكتب الاسم الكامل');
  end if;

  if p_role = 'guardian' then
    res := public.rc_create_link_request(uid, p_national_id, p_birth_date);
    if not coalesce((res ->> 'ok')::boolean, false) then
      return res;
    end if;
  end if;

  perform set_config('halaqati.review_ok', '1', true);
  update public.profiles
     set full_name = trim(p_name),
         phone = nullif(trim(coalesce(p_phone, '')), ''),
         requested_role = p_role::public.app_role,
         onboarded = true
   where id = uid;
  perform set_config('halaqati.review_ok', '', true);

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
  return coalesce(res, jsonb_build_object('ok', true, 'stage', case when p_role = 'teacher' then 'supervisor' else 'admin' end));
end $function$;

-- Install exact previous live RPC definitions as the red baseline.
\i :rpc_before
-- Fixture reproduces actual authenticated/anon EXECUTE boundary. No direct table privilege granted to end users.
REVOKE EXECUTE ON FUNCTION public.rc_create_link_request(uuid,text,date),public.rc_student_has_teacher(uuid),public.rc_is_student_teacher(uuid,uuid),public.rc_approval_notify(uuid,text,text,text),public.rc_audit(text,text,text,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.rc_create_link_request(uuid,text,date),public.rc_student_has_teacher(uuid),public.rc_is_student_teacher(uuid,uuid),public.rc_approval_notify(uuid,text,text,text),public.rc_audit(text,text,text,jsonb) TO service_role;
REVOKE EXECUTE ON FUNCTION public.rc_request_guardian_link(text,date),public.rc_review_request(text,uuid,text,text),public.rc_pending_requests(),public.rc_complete_signup(text,text,text,text,date),public.rc_unlink_guardian(uuid,uuid,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.rc_request_guardian_link(text,date),public.rc_review_request(text,uuid,text,text),public.rc_pending_requests(),public.rc_complete_signup(text,text,text,text,date),public.rc_unlink_guardian(uuid,uuid,text) TO authenticated,service_role;
CREATE FUNCTION public.fixture_expect_review_denied(p_kind text,p_id uuid,p_action text) RETURNS boolean LANGUAGE plpgsql AS $$ BEGIN
  PERFORM public.rc_review_request(p_kind,p_id,p_action); RETURN false;
EXCEPTION WHEN insufficient_privilege THEN RETURN true; END $$;
CREATE FUNCTION public.fixture_expect_unlink_denied(p_sid uuid,p_gid uuid) RETURNS boolean LANGUAGE plpgsql AS $$ BEGIN
  PERFORM public.rc_unlink_guardian(p_sid,p_gid,'fixture denied'); RETURN false;
EXCEPTION WHEN insufficient_privilege THEN RETURN true; END $$;

INSERT INTO public.associations VALUES
(fixture_uuid(1000),'active',current_date+30,0),(fixture_uuid(1001),'active',current_date+30,0);
INSERT INTO public.halaqas(id,name,association_id) VALUES
(fixture_uuid(100),'independent',NULL),(fixture_uuid(101),'association A',fixture_uuid(1000)),
(fixture_uuid(102),'association B',fixture_uuid(1001)),(fixture_uuid(103),'association A other',fixture_uuid(1000));
INSERT INTO public.profiles(id,role,requested_role,association_id,approval_status,active,frozen,onboarded,is_platform_owner,full_name) VALUES
(fixture_uuid(1),'guardian','guardian',NULL,'pending',false,false,true,false,'Guardian independent pending'),
(fixture_uuid(2),'guardian','guardian',NULL,'approved',true,false,true,false,'Guardian failed-attempt counter'),
(fixture_uuid(3),'guardian','guardian',fixture_uuid(1000),'approved',true,false,true,false,'Guardian legacy'),
(fixture_uuid(4),'guardian','guardian',NULL,'pending',false,true,true,false,'Guardian frozen'),
(fixture_uuid(5),'guardian','guardian',NULL,'approved',false,false,true,false,'Guardian inactive'),
(fixture_uuid(6),'guardian','teacher',fixture_uuid(1000),'pending',false,false,true,false,'Teacher signup pending'),
(fixture_uuid(7),'guardian',NULL,NULL,'pending',false,false,false,false,'Guardian fresh signup'),
(fixture_uuid(10),'teacher',NULL,fixture_uuid(1000),'approved',true,false,true,false,'Assigned teacher A'),
(fixture_uuid(11),'teacher',NULL,fixture_uuid(1001),'approved',true,false,true,false,'Assigned teacher B'),
(fixture_uuid(12),'teacher',NULL,fixture_uuid(1000),'approved',true,false,true,false,'Unassigned teacher A'),
(fixture_uuid(13),'teacher',NULL,fixture_uuid(1001),'approved',false,false,true,false,'Inactive teacher B'),
(fixture_uuid(14),'teacher',NULL,fixture_uuid(1000),'approved',true,true,true,false,'Frozen teacher A'),
(fixture_uuid(15),'teacher',NULL,fixture_uuid(1000),'approved',true,false,true,false,'Other teacher A'),
(fixture_uuid(20),'admin',NULL,fixture_uuid(1000),'approved',true,false,true,false,'Admin A'),
(fixture_uuid(21),'admin',NULL,fixture_uuid(1001),'approved',true,false,true,false,'Admin B'),
(fixture_uuid(22),'admin',NULL,NULL,'approved',true,false,true,false,'Unscoped non-owner admin'),
(fixture_uuid(23),'admin',NULL,NULL,'approved',true,false,true,true,'Platform owner'),
(fixture_uuid(24),'admin',NULL,NULL,'approved',true,true,true,true,'Frozen platform owner');
INSERT INTO public.halaqa_teachers VALUES
(fixture_uuid(100),fixture_uuid(10)),(fixture_uuid(100),fixture_uuid(14)),
(fixture_uuid(101),fixture_uuid(10)),(fixture_uuid(101),fixture_uuid(14)),
(fixture_uuid(102),fixture_uuid(13)),(fixture_uuid(103),fixture_uuid(15));
INSERT INTO public.students(id,association_id,full_name,status,halaqa_id,primary_teacher_id,national_id,date_of_birth) VALUES
(fixture_uuid(201),NULL,'Independent child','active',fixture_uuid(100),fixture_uuid(10),'111111111',date '2014-01-01'),
(fixture_uuid(202),fixture_uuid(1000),'Child A','active',fixture_uuid(101),fixture_uuid(10),'222222222',date '2014-02-02'),
(fixture_uuid(203),fixture_uuid(1001),'Child B','active',fixture_uuid(102),fixture_uuid(13),'333333333',date '2014-03-03'),
(fixture_uuid(204),fixture_uuid(1000),'Child A other halaqa','active',fixture_uuid(103),fixture_uuid(15),'444444444',date '2014-04-04'),
(fixture_uuid(205),fixture_uuid(1000),'Inactive child','inactive',fixture_uuid(101),fixture_uuid(10),'555555555',date '2014-05-05'),
(fixture_uuid(206),fixture_uuid(1000),'Ambiguous A','active',fixture_uuid(101),fixture_uuid(10),'666666666',date '2014-06-06'),
(fixture_uuid(207),fixture_uuid(1001),'Ambiguous B','active',fixture_uuid(102),fixture_uuid(13),'666666666',date '2014-06-06'),
(fixture_uuid(208),fixture_uuid(1000),'Legacy child','active',fixture_uuid(101),fixture_uuid(10),'777777777',date '2014-07-07'),
(fixture_uuid(209),fixture_uuid(1000),'Fresh signup child','active',fixture_uuid(101),fixture_uuid(10),'888888888',date '2014-08-08'),
(fixture_uuid(210),fixture_uuid(1000),'Unrelated child same ring','active',fixture_uuid(101),fixture_uuid(10),'999999999',date '2014-09-09');
INSERT INTO public.student_guardians(student_id,guardian_id,relation,is_primary) VALUES(fixture_uuid(208),fixture_uuid(3),'legacy',true);

-- RED: entirely valid ID+DOB but independent guardian unsuccessfully requests associated child.
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(1)::text,false);
SELECT fixture_assert((public.rc_request_guardian_link('222222222',date '2014-02-02')->>'ok')::boolean IS FALSE,'red original must reject valid associated child');
RESET ROLE;
SELECT fixture_assert((SELECT count(*) FROM public.rc_link_attempts WHERE user_id=fixture_uuid(1) AND NOT ok)=1,'red failed-attempt tracking');
SELECT fixture_assert((SELECT count(*) FROM public.guardian_link_requests)=0,'red request not created');
\echo REGRESSION_RED reproduced existing association-dependent denial

-- Reproduce actual partial production update recorded 06:16 UTC on the same disposable model.
\i :rpc_partial
BEGIN;
SET LOCAL ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(1)::text,true);
SELECT fixture_assert((public.rc_request_guardian_link('222222222',date '2014-02-02')->>'ok')::boolean,'partial production update now accepts valid associated request');
SELECT set_config('fixture.uid',fixture_uuid(10)::text,true);
SELECT fixture_assert(public.rc_pending_requests()='[]'::jsonb,'partial production update still hides associated request from assigned teacher');
RESET ROLE;
ROLLBACK;
\echo REGRESSION_PARTIAL current production accepts link request but queue remains blocked
-- GREEN: install the exact candidate over the partial update. ACLs must remain unchanged.
\i :rpc_after
SELECT fixture_assert(NOT has_function_privilege('authenticated','public.rc_create_link_request(uuid,text,date)','EXECUTE') AND NOT has_function_privilege('anon','public.rc_create_link_request(uuid,text,date)','EXECUTE') AND has_function_privilege('service_role','public.rc_create_link_request(uuid,text,date)','EXECUTE'),'private create ACL');
SELECT fixture_assert(NOT has_function_privilege('authenticated','public.rc_student_has_teacher(uuid)','EXECUTE') AND NOT has_function_privilege('authenticated','public.rc_is_student_teacher(uuid,uuid)','EXECUTE') AND NOT has_function_privilege('authenticated','public.rc_approval_notify(uuid,text,text,text)','EXECUTE'),'private helper ACL');
SELECT fixture_assert(has_function_privilege('authenticated','public.rc_request_guardian_link(text,date)','EXECUTE') AND NOT has_function_privilege('anon','public.rc_request_guardian_link(text,date)','EXECUTE') AND has_function_privilege('authenticated','public.rc_review_request(text,uuid,text,text)','EXECUTE') AND NOT has_function_privilege('anon','public.rc_review_request(text,uuid,text,text)','EXECUTE'),'authenticated wrapper ACL');

-- Cases 1,2: success for valid independent guardian with independent and associated child.
-- Request response carries no child identifier/name. Actual teacher puts request in teacher stage.
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(1)::text,false);
DO $$ DECLARE a jsonb; BEGIN
 a:=public.rc_request_guardian_link('111111111',date '2014-01-01');
 PERFORM fixture_assert(a=jsonb_build_object('ok',true,'stage','teacher'),'independent child request minimal response');
 a:=public.rc_request_guardian_link('٢٢٢٢٢٢٢٢٢',date '2014-02-02');
 PERFORM fixture_assert(a=jsonb_build_object('ok',true,'stage','teacher'),'associated child request minimal response');
 -- Request stage does not expose student records via this RPC; RLS tested in companion fixture.
 PERFORM fixture_assert(public.rc_pending_requests()='[]'::jsonb,'pending guardian cannot see staff queue');
END $$;
RESET ROLE;
SELECT id AS req_i FROM public.guardian_link_requests WHERE student_id=fixture_uuid(201) AND guardian_id=fixture_uuid(1) \gset
SELECT id AS req_a FROM public.guardian_link_requests WHERE student_id=fixture_uuid(202) AND guardian_id=fixture_uuid(1) \gset
SELECT fixture_assert(NOT EXISTS(SELECT 1 FROM public.student_guardians WHERE guardian_id=fixture_uuid(1)),'no pre-approval relation');
SELECT fixture_assert((SELECT count(*) FROM public.notifications)=2 AND NOT EXISTS(SELECT 1 FROM public.notifications WHERE recipient_id<>fixture_uuid(10)),'initial notifications only assigned active teacher; frozen/unassigned/wrong scope excluded');

-- Case 8: duplicate request is idempotent without duplicate row/notification.
SELECT pg_sleep(1.05);
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(1)::text,false);
SELECT fixture_assert(public.rc_request_guardian_link('222222222',date '2014-02-02')=jsonb_build_object('ok',true,'stage','teacher'),'pending duplicate gives stage, not another effect');
RESET ROLE;
SELECT fixture_assert((SELECT count(*) FROM public.guardian_link_requests WHERE guardian_id=fixture_uuid(1))=2 AND (SELECT count(*) FROM public.notifications)=2,'duplicate preserves requests and notifications');

-- Case 9: staff scopes. Actual can_administer_student confirms NULL independent ring belongs to platform owner OR explicit teacher, not unscoped admin.
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(12)::text,false);
SELECT fixture_assert(public.rc_pending_requests()='[]'::jsonb,'same-association unassigned teacher queue empty');
SELECT fixture_assert(public.fixture_expect_review_denied('link',:'req_a'::uuid,'approve'),'same-association unassigned teacher denied');
SELECT set_config('fixture.uid',fixture_uuid(11)::text,false);
SELECT fixture_assert(public.fixture_expect_review_denied('link',:'req_a'::uuid,'approve'),'wrong-association teacher denied');
SELECT set_config('fixture.uid',fixture_uuid(21)::text,false);
SELECT fixture_assert(public.fixture_expect_review_denied('link',:'req_a'::uuid,'approve'),'wrong-association admin denied');
SELECT fixture_assert(NOT public.can_administer_student(fixture_uuid(202)),'actual wrong association administration denied');
SELECT set_config('fixture.uid',fixture_uuid(22)::text,false);
SELECT fixture_assert(NOT public.can_administer_student(fixture_uuid(201)),'actual null association non-owner administration denied');
SELECT fixture_assert(public.rc_pending_requests()='[]'::jsonb AND public.fixture_expect_review_denied('link',:'req_i'::uuid,'approve'),'NULL-scope admin independent request denied');
SELECT set_config('fixture.uid',fixture_uuid(23)::text,false);
SELECT fixture_assert(public.can_administer_student(fixture_uuid(201)),'actual platform owner independent administration permitted');
SELECT fixture_assert(public.rc_pending_requests() @> jsonb_build_array(jsonb_build_object('id',:'req_i'::uuid)),'owner can view independent request');
SELECT set_config('fixture.uid',fixture_uuid(10)::text,false);
SELECT fixture_assert(public.can_administer_student(fixture_uuid(201)),'actual teacher can administer assigned independent student even with assoc');
SELECT fixture_assert(public.rc_pending_requests() @> jsonb_build_array(jsonb_build_object('id',:'req_i'::uuid),jsonb_build_object('id',:'req_a'::uuid)),'assigned teacher queue both targets');
SELECT fixture_assert((public.rc_review_request('link',:'req_i'::uuid,'approve')->>'ok')::boolean AND (public.rc_review_request('link',:'req_a'::uuid,'approve')->>'ok')::boolean,'teacher review both requests');
RESET ROLE;
SELECT fixture_assert(NOT EXISTS(SELECT 1 FROM public.student_guardians WHERE guardian_id=fixture_uuid(1)),'teacher stage not final approval');
SELECT fixture_assert((SELECT array_agg(recipient_id ORDER BY recipient_id) FROM public.notifications WHERE source_key='link-tok:'||:'req_i')=ARRAY[fixture_uuid(23)],'independent owner notification only');
SELECT fixture_assert((SELECT array_agg(recipient_id ORDER BY recipient_id) FROM public.notifications WHERE source_key='link-tok:'||:'req_a')=ARRAY[fixture_uuid(20),fixture_uuid(23)],'association A owner+target admin notification only');
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(1)::text,false);
SELECT fixture_assert(public.rc_request_guardian_link('222222222',date '2014-02-02')=jsonb_build_object('ok',true,'stage','admin'),'duplicate teacher-approved returns actual existing stage');
SELECT set_config('fixture.uid',fixture_uuid(20)::text,false);
SELECT fixture_assert((public.rc_review_request('link',:'req_a'::uuid,'approve')->>'ok')::boolean,'target association admin approve');
SELECT fixture_assert(NOT (public.rc_review_request('link',:'req_a'::uuid,'approve')->>'ok')::boolean,'approval replay has no new effect');
SELECT set_config('fixture.uid',fixture_uuid(23)::text,false);
SELECT fixture_assert((public.rc_review_request('link',:'req_i'::uuid,'approve')->>'ok')::boolean,'platform owner independent approve');
RESET ROLE;
SELECT fixture_assert((SELECT count(*) FROM public.student_guardians WHERE guardian_id=fixture_uuid(1))=2,'two approved relations');
SELECT fixture_assert(EXISTS(SELECT 1 FROM public.profiles WHERE id=fixture_uuid(1) AND association_id IS NULL AND approval_status='approved' AND active),'approval did not join association');
SELECT fixture_assert((SELECT count(*) FROM public.notifications WHERE recipient_id=fixture_uuid(1) AND source_key LIKE 'link-ok:%')=2,'only two approval notices');

-- Cases 3,4: approved guardian may add children in other halaqas AND associations without broad membership.
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(1)::text,false);
SELECT fixture_assert(public.rc_request_guardian_link('333333333',date '2014-03-03')=jsonb_build_object('ok',true,'stage','admin'),'associated B child; inactive primary teacher correctly falls back admin');
SELECT fixture_assert(public.rc_request_guardian_link('444444444',date '2014-04-04')=jsonb_build_object('ok',true,'stage','teacher'),'other halaqa child eligible');
RESET ROLE;
SELECT id AS req_b FROM guardian_link_requests WHERE student_id=fixture_uuid(203) AND guardian_id=fixture_uuid(1) \gset
SELECT id AS req_o FROM guardian_link_requests WHERE student_id=fixture_uuid(204) AND guardian_id=fixture_uuid(1) \gset
SELECT fixture_assert((SELECT array_agg(recipient_id ORDER BY recipient_id) FROM public.notifications WHERE source_key LIKE 'link-req:'||fixture_uuid(1)::text||':'||fixture_uuid(203)::text||':a:%')=ARRAY[fixture_uuid(21),fixture_uuid(23)],'fallback correct B admin+owner only');
SELECT fixture_assert((SELECT array_agg(recipient_id ORDER BY recipient_id) FROM public.notifications WHERE source_key LIKE 'link-req:'||fixture_uuid(1)::text||':'||fixture_uuid(204)::text||':t:%')=ARRAY[fixture_uuid(15)],'second halaqa correct assigned teacher only');
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(10)::text,false);
SELECT fixture_assert(public.fixture_expect_review_denied('link',:'req_o'::uuid,'approve'),'teacher A cannot review other halaqa');
SELECT set_config('fixture.uid',fixture_uuid(15)::text,false);
SELECT fixture_assert((public.rc_review_request('link',:'req_o'::uuid,'approve')->>'ok')::boolean,'other assigned teacher review');
SELECT set_config('fixture.uid',fixture_uuid(20)::text,false);
SELECT fixture_assert((public.rc_review_request('link',:'req_o'::uuid,'approve')->>'ok')::boolean,'other halaqa target admin approval');
SELECT set_config('fixture.uid',fixture_uuid(21)::text,false);
SELECT fixture_assert((public.rc_review_request('link',:'req_b'::uuid,'approve')->>'ok')::boolean,'second association admin approval');
RESET ROLE;
SELECT fixture_assert((SELECT count(*) FROM public.student_guardians WHERE guardian_id=fixture_uuid(1))=4 AND (SELECT association_id IS NULL FROM public.profiles WHERE id=fixture_uuid(1)),'independent guardian has four explicit links without membership');
SELECT fixture_assert(NOT EXISTS(SELECT 1 FROM public.student_guardians WHERE guardian_id=fixture_uuid(1) AND student_id=fixture_uuid(210)),'no unrelated student association-wide link');

-- Cases 5,6,7: invalid ID/birth, inactive and ambiguous identity return generic identical denial; fifth failure then lockout.
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(2)::text,false);
DO $$ DECLARE a jsonb; expected jsonb:=jsonb_build_object('ok',false,'error','البيانات غير مطابقة لأي طالب مسجّل'); BEGIN
 a:=public.rc_request_guardian_link('000000001',date '2014-02-02'); PERFORM fixture_assert(a=expected,'wrong ID generic denial');
 a:=public.rc_request_guardian_link('222222222',date '2014-02-03'); PERFORM fixture_assert(a=expected,'wrong DOB generic denial');
 a:=public.rc_request_guardian_link('555555555',date '2014-05-05'); PERFORM fixture_assert(a=expected,'inactive child generic denial');
 a:=public.rc_request_guardian_link('666666666',date '2014-06-06'); PERFORM fixture_assert(a=expected,'ambiguous identity across associations generic denial');
 a:=public.rc_request_guardian_link('000000002',date '2014-02-02'); PERFORM fixture_assert(a=expected,'fifth failure generic denial');
 a:=public.rc_request_guardian_link('222222222',date '2014-02-02'); PERFORM fixture_assert(a=jsonb_build_object('ok',false,'error','محاولات كثيرة غير صحيحة. حاول بعد ساعة أو تواصل مع الإدارة'),'five failed attempts block valid retry');
END $$;
RESET ROLE;
SELECT fixture_assert((SELECT count(*) FROM public.rc_link_attempts WHERE user_id=fixture_uuid(2) AND not ok)=5 AND NOT EXISTS(SELECT 1 FROM guardian_link_requests WHERE guardian_id=fixture_uuid(2)),'five failures persisted, no request');

-- Frozen/inactive/non-guardian/null operational role checks.
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(4)::text,false);
SELECT fixture_assert(NOT (public.rc_request_guardian_link('222222222',date '2014-02-02')->>'ok')::boolean,'frozen guardian rejected');
SELECT set_config('fixture.uid',fixture_uuid(5)::text,false);
SELECT fixture_assert(NOT (public.rc_request_guardian_link('222222222',date '2014-02-02')->>'ok')::boolean,'inactive guardian rejected');
SELECT set_config('fixture.uid',fixture_uuid(6)::text,false);
SELECT fixture_assert(NOT (public.rc_request_guardian_link('222222222',date '2014-02-02')->>'ok')::boolean,'pending non-guardian requested role rejected');
SELECT fixture_assert(public.rc_pending_requests()='[]'::jsonb,'NULL operational role sees no staff queue');
DO $$ BEGIN
 BEGIN
   PERFORM public.rc_review_request('link',gen_random_uuid(),'approve');
   RAISE EXCEPTION 'REGRESSION_FAIL null role review accepted';
 EXCEPTION WHEN raise_exception THEN
   IF SQLERRM LIKE 'REGRESSION_FAIL%' THEN RAISE; END IF;
 END;
END $$;
SELECT set_config('fixture.uid',fixture_uuid(24)::text,false);
SELECT fixture_assert(public.rc_pending_requests()='[]'::jsonb,'frozen owner queue empty');
SELECT set_config('fixture.uid',fixture_uuid(20)::text,false);
SELECT fixture_assert((public.rc_review_request('account',fixture_uuid(6),'approve')->>'ok')::boolean,'legacy non-guardian staff account approval preserved');

-- Fresh signup before requested_role set: exact public rc_complete_signup privately calls create then sets onboarding.
SELECT set_config('fixture.uid',fixture_uuid(7)::text,false);
SELECT fixture_assert(public.rc_complete_signup('Fresh guardian','0500000000','guardian','888888888',date '2014-08-08')=jsonb_build_object('ok',true,'stage','teacher'),'fresh signup pre-onboard request works');
RESET ROLE;
SELECT fixture_assert(EXISTS(SELECT 1 FROM public.profiles WHERE id=fixture_uuid(7) AND requested_role='guardian' AND onboarded AND association_id IS NULL AND approval_status='pending'),'fresh signup preserves independent pending profile');
SELECT fixture_assert(NOT EXISTS(SELECT 1 FROM public.student_guardians WHERE guardian_id=fixture_uuid(7)),'fresh signup no preapproval link');

-- Case 12 old link retained; Case 15 unlink checks target admin scope and does not touch other relationships.
SELECT fixture_assert(EXISTS(SELECT 1 FROM public.student_guardians WHERE guardian_id=fixture_uuid(3) AND student_id=fixture_uuid(208)),'legacy association relation preserved');
SET ROLE authenticated;
SELECT set_config('fixture.uid',fixture_uuid(21)::text,false);
SELECT fixture_assert(public.fixture_expect_unlink_denied(fixture_uuid(202),fixture_uuid(1)),'wrong-association unlink denied');
SELECT set_config('fixture.uid',fixture_uuid(20)::text,false);
SELECT fixture_assert((public.rc_unlink_guardian(fixture_uuid(202),fixture_uuid(1),'fixture accepted')->>'removed')::boolean,'target admin unlink successful');
RESET ROLE;
SELECT fixture_assert(NOT EXISTS(SELECT 1 FROM public.student_guardians WHERE guardian_id=fixture_uuid(1) AND student_id=fixture_uuid(202)) AND (SELECT count(*) FROM public.student_guardians WHERE guardian_id=fixture_uuid(1))=3,'unlink only targeted relation');
SELECT fixture_assert(EXISTS(SELECT 1 FROM public.guardian_link_requests WHERE id=:'req_a'::uuid AND status='rejected'),'unlink request status recorded for re-request');
SELECT fixture_assert(EXISTS(SELECT 1 FROM public.profiles WHERE id=fixture_uuid(1) AND active AND approval_status='approved' AND association_id IS NULL),'unlink preserves independent approved profile');
\echo REGRESSION_GREEN guardian linking: independent/same and cross associations, multi-halaqa, 5 failure throttle, generic invalid/duplicate response, scoped approvals and notifications, existing links, pending/active signup, role/ACL tests, unlink
-- Companion actual RLS fixture must prove cases 10/11/14/15 resource access before/after linking/unlink. No production data.
