-- Disposable synthetic PostgreSQL 17 fixture. NOT production schema; never run against production.
\set ON_ERROR_STOP on
DO $$ BEGIN IF current_database() <> 'a1_fixture' THEN RAISE EXCEPTION 'Disposable database a1_fixture required'; END IF; END $$;
SET search_path=pg_catalog,public;
CREATE ROLE authenticated NOLOGIN;
CREATE ROLE anon NOLOGIN;
CREATE SCHEMA auth;
CREATE SCHEMA rc_internal;
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$ SELECT nullif(current_setting('request.jwt.claim.sub',true),'')::uuid $$;
GRANT USAGE ON SCHEMA auth TO authenticated;
GRANT EXECUTE ON FUNCTION auth.uid() TO authenticated;
CREATE TYPE public.app_role AS ENUM ('admin','supervisor','teacher','guardian','student','donor');
CREATE TABLE public.profiles(id uuid PRIMARY KEY, role public.app_role NOT NULL, active boolean, frozen boolean, approval_status text, association_id uuid);
CREATE TABLE public.halaqas(id uuid PRIMARY KEY, supervisor_id uuid, association_id uuid);
CREATE TABLE public.students(id uuid PRIMARY KEY, user_id uuid, primary_teacher_id uuid, halaqa_id uuid);
CREATE TABLE public.student_guardians(student_id uuid, guardian_id uuid, PRIMARY KEY(student_id,guardian_id));
CREATE TABLE public.halaqa_teachers(halaqa_id uuid, teacher_id uuid, PRIMARY KEY(halaqa_id,teacher_id));
CREATE TABLE public.halaqa_supervisors(halaqa_id uuid, supervisor_id uuid, PRIMARY KEY(halaqa_id,supervisor_id));
CREATE TABLE public.fixture_access(actor uuid, student_id uuid, PRIMARY KEY(actor,student_id));
CREATE TABLE public.smart_plans(id uuid PRIMARY KEY);
CREATE TABLE public.smart_plan_phases(id uuid PRIMARY KEY);
CREATE TABLE public.smart_plan_events(id uuid PRIMARY KEY);
CREATE TABLE public.smart_plan_phase_states(id uuid PRIMARY KEY,student_id uuid,phase_id uuid);
CREATE TABLE rc_internal.mobile_sync_config(singleton boolean PRIMARY KEY CHECK(singleton),epoch uuid NOT NULL);
INSERT INTO rc_internal.mobile_sync_config VALUES(true,gen_random_uuid());
CREATE FUNCTION public.can_access_student(sid uuid) RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$ SELECT EXISTS(SELECT 1 FROM public.fixture_access a WHERE a.actor=auth.uid() AND a.student_id=sid) $$;

CREATE OR REPLACE FUNCTION public."current_role"()
 RETURNS app_role
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select role from public.profiles
  where id=auth.uid() and active=true and approval_status='approved'
    and (coalesce(frozen,false)=false or role='admin')
$function$;
CREATE OR REPLACE FUNCTION public.is_admin()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select coalesce(public.current_role()='admin',false) $function$;
CREATE OR REPLACE FUNCTION public.can_view_profile(pid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select pid=auth.uid() or public.is_admin()
  or exists(
    select 1 from public.students s
    where public.can_access_student(s.id)
      and (
        s.user_id=pid
        or s.primary_teacher_id=pid
        or exists(select 1 from public.student_guardians sg where sg.student_id=s.id and sg.guardian_id=pid)
        or exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=s.halaqa_id and ht.teacher_id=pid)
        or (coalesce(public.current_role()::text,'')<>'supervisor' and (
             exists(select 1 from public.halaqa_supervisors hs where hs.halaqa_id=s.halaqa_id and hs.supervisor_id=pid)
             or exists(select 1 from public.halaqas h where h.id=s.halaqa_id and h.supervisor_id=pid)))
      )
  )
$function$;

REVOKE ALL ON FUNCTION public.can_view_profile(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.can_view_profile(uuid) TO authenticated;
CREATE FUNCTION public.can_manage_halaqa(hid uuid) RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT public.is_admin() $$;
CREATE FUNCTION public.rc2750_can_manage_plan_phase(p_phase_id uuid) RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT public.is_admin() OR (public."current_role"()='teacher' AND p_phase_id=md5('phase-A')::uuid) $$;
CREATE FUNCTION public.rc18_guardian_owns_student(p_student_id uuid) RETURNS boolean LANGUAGE sql STABLE AS $$ SELECT EXISTS(SELECT 1 FROM public.student_guardians WHERE student_id=p_student_id AND guardian_id=auth.uid()) $$;
ALTER TABLE public.students ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.student_guardians ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.smart_plans ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.smart_plan_phases ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.smart_plan_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.smart_plan_phase_states ENABLE ROW LEVEL SECURITY;
GRANT SELECT ON public.profiles, public.students,public.student_guardians,public.smart_plans,public.smart_plan_phases,public.smart_plan_events,public.smart_plan_phase_states TO authenticated;
GRANT INSERT,UPDATE ON public.students TO authenticated;
CREATE POLICY students_insert ON public.students FOR INSERT TO public WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY students_update ON public.students FOR UPDATE TO public USING (can_manage_halaqa(halaqa_id)) WITH CHECK (can_manage_halaqa(halaqa_id));
CREATE POLICY guardians_select ON public.student_guardians FOR SELECT TO authenticated USING (guardian_id=(SELECT auth.uid()) OR public.can_access_student(student_id));
CREATE POLICY profiles_select ON public.profiles FOR SELECT TO authenticated USING (public.can_view_profile(id));
CREATE POLICY fixture_plans ON public.smart_plans FOR SELECT TO authenticated USING (true);
CREATE POLICY fixture_phases ON public.smart_plan_phases FOR SELECT TO authenticated USING (true);
CREATE POLICY fixture_events ON public.smart_plan_events FOR SELECT TO authenticated USING (true);
CREATE POLICY smart_plan_phase_states_manage_access ON public.smart_plan_phase_states FOR ALL TO authenticated USING (rc2750_can_manage_plan_phase(phase_id)) WITH CHECK (rc2750_can_manage_plan_phase(phase_id));
CREATE POLICY smart_plan_phase_states_select_access ON public.smart_plan_phase_states FOR SELECT TO authenticated USING (rc2750_can_manage_plan_phase(phase_id) OR (EXISTS (SELECT 1 FROM student_guardians sg WHERE sg.student_id=smart_plan_phase_states.student_id AND sg.guardian_id=(SELECT auth.uid()))));
CREATE POLICY rc18_guardian_phase_states_privacy ON public.smart_plan_phase_states AS RESTRICTIVE FOR SELECT TO authenticated USING ((public."current_role"() IS DISTINCT FROM 'guardian'::public.app_role) OR public.rc18_guardian_owns_student(student_id));
INSERT INTO public.profiles
SELECT md5(actor)::uuid, role::public.app_role, active, frozen, approval, CASE WHEN assoc IS NULL THEN NULL ELSE md5(assoc)::uuid END
FROM (VALUES ('owner','admin',true,false,'approved',NULL),('admin-A','admin',true,false,'approved','A'),('admin-frozen','admin',true,true,'approved','A'),('supervisor-A','supervisor',true,false,'approved','A'),('teacher-A','teacher',true,false,'approved','A'),('teacher-B','teacher',true,false,'approved','B'),('guardian-A','guardian',true,false,'approved','A'),('guardian-B','guardian',true,false,'approved','B'),('guardian-frozen','guardian',true,true,'approved','A'),('guardian-inactive','guardian',false,false,'approved','A'),('guardian-pending','guardian',true,false,'pending','A'),('student-A','student',true,false,'approved','A'),('student-B','student',true,false,'approved','B'),('independent','teacher',true,false,'approved',NULL),('donor','donor',true,false,'approved','A')) v(actor,role,active,frozen,approval,assoc);
INSERT INTO public.halaqas VALUES (md5('halaqa-A')::uuid,md5('supervisor-A')::uuid,md5('A')::uuid),(md5('halaqa-B')::uuid,NULL,md5('B')::uuid),(md5('halaqa-independent')::uuid,NULL,NULL);
INSERT INTO public.students VALUES (md5('sA')::uuid,md5('student-A')::uuid,md5('teacher-A')::uuid,md5('halaqa-A')::uuid),(md5('sB')::uuid,md5('student-B')::uuid,md5('teacher-B')::uuid,md5('halaqa-B')::uuid),(md5('sI')::uuid,NULL,md5('independent')::uuid,md5('halaqa-independent')::uuid);
INSERT INTO public.halaqa_teachers VALUES (md5('halaqa-A')::uuid,md5('teacher-A')::uuid),(md5('halaqa-B')::uuid,md5('teacher-B')::uuid),(md5('halaqa-independent')::uuid,md5('independent')::uuid);
INSERT INTO public.halaqa_supervisors VALUES (md5('halaqa-A')::uuid,md5('supervisor-A')::uuid);
INSERT INTO public.student_guardians SELECT md5('sA')::uuid,md5(a)::uuid FROM unnest(ARRAY['guardian-A','guardian-frozen','guardian-inactive','guardian-pending']) a;
INSERT INTO public.student_guardians VALUES (md5('sB')::uuid,md5('guardian-B')::uuid);
INSERT INTO public.fixture_access SELECT md5(a)::uuid,md5('sA')::uuid FROM unnest(ARRAY['owner','admin-A','admin-frozen','supervisor-A','teacher-A','guardian-A','guardian-frozen','guardian-inactive','guardian-pending','student-A']) a;
INSERT INTO public.fixture_access SELECT md5(a)::uuid,md5('sB')::uuid FROM unnest(ARRAY['owner','teacher-B','guardian-B','student-B']) a;
INSERT INTO public.fixture_access VALUES (md5('independent')::uuid,md5('sI')::uuid);
INSERT INTO public.smart_plans VALUES (md5('plan')::uuid);
INSERT INTO public.smart_plan_phases VALUES (md5('phase-A')::uuid);
INSERT INTO public.smart_plan_events VALUES (md5('event')::uuid);
INSERT INTO public.smart_plan_phase_states VALUES (md5('state-A')::uuid,md5('sA')::uuid,md5('phase-A')::uuid),(md5('state-B')::uuid,md5('sB')::uuid,md5('phase-B')::uuid);
CREATE TEMP TABLE expected_profile(actor uuid,target uuid,allowed boolean);
CREATE TEMP TABLE expected_states(actor uuid,expected_ids uuid[]);
CREATE TEMP TABLE epochs(stage text PRIMARY KEY,epoch uuid);
INSERT INTO epochs SELECT 'baseline',epoch FROM rc_internal.mobile_sync_config;
DO $$ DECLARE a record; t record; BEGIN
 FOR a IN SELECT id FROM public.profiles UNION ALL SELECT NULL::uuid LOOP
  PERFORM set_config('request.jwt.claim.sub',coalesce(a.id::text,''),false);
  FOR t IN SELECT id FROM public.profiles UNION ALL SELECT md5('unknown')::uuid UNION ALL SELECT NULL::uuid LOOP
   INSERT INTO expected_profile VALUES(a.id,t.id,public.can_view_profile(t.id));
  END LOOP;
 END LOOP;
END $$;
GRANT SELECT,INSERT ON expected_states TO authenticated;
SET ROLE authenticated;
-- RED: the vulnerable synthetic baseline really exposes the linked state to a frozen guardian.
SELECT set_config('request.jwt.claim.sub',md5('guardian-frozen')::uuid::text,false);
DO $$ BEGIN IF (SELECT count(*) FROM public.smart_plan_phase_states) <> 1 THEN RAISE EXCEPTION 'RED did not reproduce frozen guardian baseline'; END IF; END $$;
DO $$ DECLARE actor text; BEGIN
 FOREACH actor IN ARRAY ARRAY['owner','admin-A','admin-frozen','supervisor-A','teacher-A','teacher-B','guardian-A','guardian-B','student-A','student-B','independent','donor'] LOOP
  PERFORM set_config('request.jwt.claim.sub',md5(actor)::uuid::text,false);
  INSERT INTO expected_states SELECT md5(actor)::uuid,coalesce(array_agg(id ORDER BY id),'{}'::uuid[]) FROM public.smart_plan_phase_states;
 END LOOP;
END $$;
RESET ROLE;
\ir 01_A1_security_CANDIDATE.sql
INSERT INTO epochs SELECT 'security',epoch FROM rc_internal.mobile_sync_config;
\ir 02_A1_performance_CANDIDATE.sql
INSERT INTO epochs SELECT 'performance',epoch FROM rc_internal.mobile_sync_config;
DO $$ DECLARE x record; BEGIN
 FOR x IN SELECT * FROM expected_profile LOOP
  PERFORM set_config('request.jwt.claim.sub',coalesce(x.actor::text,''),false);
  IF public.can_view_profile(x.target) IS DISTINCT FROM x.allowed THEN RAISE EXCEPTION 'Profile equivalence failed'; END IF;
 END LOOP;
 IF (SELECT count(DISTINCT epoch) FROM epochs) <> 3 THEN RAISE EXCEPTION 'Epoch not changed on each package'; END IF;
 IF has_function_privilege('anon','public.can_view_profile(uuid)','EXECUTE') THEN RAISE EXCEPTION 'ACL widened'; END IF;
 IF (SELECT count(*) FROM pg_policy WHERE polname='a1_operational_plan_read' AND NOT polpermissive AND polcmd='r' AND polroles=ARRAY['authenticated'::regrole::oid])<>4 THEN RAISE EXCEPTION 'Restrictive gates missing'; END IF;
 IF (SELECT count(*) FROM pg_policy WHERE polrelid='public.students'::regclass AND polname IN ('students_insert','students_update') AND polroles=ARRAY['authenticated'::regrole::oid])<>2 THEN RAISE EXCEPTION 'Student role narrowing failed'; END IF;
END $$;
SET ROLE authenticated;
DO $$ DECLARE x record; actual uuid[]; actor text; BEGIN
 FOR x IN SELECT * FROM expected_states LOOP
  PERFORM set_config('request.jwt.claim.sub',x.actor::text,false);
  SELECT coalesce(array_agg(id ORDER BY id),'{}'::uuid[]) INTO actual FROM public.smart_plan_phase_states;
  IF actual IS DISTINCT FROM x.expected_ids THEN RAISE EXCEPTION 'Active/existing admin role rows changed'; END IF;
 END LOOP;
 FOREACH actor IN ARRAY ARRAY['guardian-frozen','guardian-inactive','guardian-pending'] LOOP
  PERFORM set_config('request.jwt.claim.sub',md5(actor)::uuid::text,false);
  IF EXISTS(SELECT 1 FROM public.smart_plan_phase_states) OR EXISTS(SELECT 1 FROM public.smart_plans) OR EXISTS(SELECT 1 FROM public.smart_plan_phases) OR EXISTS(SELECT 1 FROM public.smart_plan_events) THEN RAISE EXCEPTION 'Plan read guard failed: %',actor; END IF;
 END LOOP;
END $$;
SELECT set_config('request.jwt.claim.sub',md5('guardian-A')::uuid::text,false);
EXPLAIN (ANALYZE, BUFFERS, TIMING OFF) SELECT id FROM public.profiles;
RESET ROLE;
\ir 03_A1_performance_ROLLBACK_STAGING.sql
DO $$ BEGIN IF (SELECT count(*) FROM pg_policy WHERE polname='a1_operational_plan_read' AND NOT polpermissive)<>4 THEN RAISE EXCEPTION 'Rollback removed security fix'; END IF; END $$;
SELECT 'A1 synthetic SQL checks passed' AS result;
