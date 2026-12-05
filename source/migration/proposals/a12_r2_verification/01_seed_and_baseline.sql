-- All records in this fixture are synthetic, deterministic IDs derived from labels.
\set ON_ERROR_STOP on
DO $$ BEGIN IF current_database()<>'a12_fixture' THEN RAISE EXCEPTION 'Disposable database required'; END IF; END $$;
CREATE TEMP TABLE fixture_actors(label text PRIMARY KEY,id uuid NOT NULL,role public.app_role,active boolean,frozen boolean,approval text,association_id uuid,is_owner boolean);
INSERT INTO fixture_actors SELECT actor,md5(actor)::uuid,role::public.app_role,active,frozen,approval,CASE WHEN assoc IS NULL THEN NULL ELSE md5(assoc)::uuid END,actor='owner' FROM (VALUES
 ('owner','admin',true,false,'approved',NULL::text),('admin-A','admin',true,false,'approved','A'),('admin-frozen','admin',true,true,'approved','A'),('supervisor-A','supervisor',true,false,'approved','A'),('teacher-A','teacher',true,false,'approved','A'),('teacher-B','teacher',true,false,'approved','B'),('guardian-A','guardian',true,false,'approved','A'),('guardian-B','guardian',true,false,'approved','B'),('guardian-frozen','guardian',true,true,'approved','A'),('guardian-inactive','guardian',false,false,'approved','A'),('guardian-pending','guardian',true,false,'pending','A'),('student-A','student',true,false,'approved','A'),('student-B','student',true,false,'approved','B'),('independent','teacher',true,false,'approved',NULL),('observer','observer',true,false,'approved','A')) v(actor,role,active,frozen,approval,assoc);
INSERT INTO public.associations(id,name) VALUES(md5('A')::uuid,'Association A'),(md5('B')::uuid,'Association B');
INSERT INTO auth.users SELECT id FROM fixture_actors;
INSERT INTO public.profiles(id,full_name,role,active,frozen,approval_status,association_id,is_platform_owner)
 SELECT id,label,role,active,frozen,approval,association_id,is_owner FROM fixture_actors;
INSERT INTO public.halaqas(id,name,supervisor_id,association_id) VALUES
 (md5('halaqa-A')::uuid,'Halaqa A',md5('supervisor-A')::uuid,md5('A')::uuid),
 (md5('halaqa-B')::uuid,'Halaqa B',NULL,md5('B')::uuid),
 (md5('halaqa-independent')::uuid,'Independent',NULL,NULL);
INSERT INTO public.students(id,full_name,user_id,primary_teacher_id,halaqa_id,association_id) VALUES
 (md5('sA')::uuid,'Student A',md5('student-A')::uuid,md5('teacher-A')::uuid,md5('halaqa-A')::uuid,md5('A')::uuid),
 (md5('sB')::uuid,'Student B',md5('student-B')::uuid,md5('teacher-B')::uuid,md5('halaqa-B')::uuid,md5('B')::uuid),
 (md5('sI')::uuid,'Student I',NULL,md5('independent')::uuid,md5('halaqa-independent')::uuid,NULL);
INSERT INTO public.halaqa_teachers(halaqa_id,teacher_id) VALUES
 (md5('halaqa-A')::uuid,md5('teacher-A')::uuid),(md5('halaqa-B')::uuid,md5('teacher-B')::uuid),(md5('halaqa-independent')::uuid,md5('independent')::uuid);
INSERT INTO public.halaqa_supervisors(halaqa_id,supervisor_id) VALUES(md5('halaqa-A')::uuid,md5('supervisor-A')::uuid);
INSERT INTO public.student_guardians(student_id,guardian_id) SELECT md5('sA')::uuid,id FROM fixture_actors WHERE label LIKE 'guardian-%' AND label<>'guardian-B';
INSERT INTO public.student_guardians(student_id,guardian_id) VALUES(md5('sB')::uuid,md5('guardian-B')::uuid);
INSERT INTO public.student_categories(id,halaqa_id,name) VALUES (md5('cat-A')::uuid,md5('halaqa-A')::uuid,'Category A'),(md5('cat-B')::uuid,md5('halaqa-B')::uuid,'Category B');
INSERT INTO public.student_halaqa_memberships(id,student_id,halaqa_id,joined_at) VALUES
 (md5('member-A')::uuid,md5('sA')::uuid,md5('halaqa-A')::uuid,'2026-01-01'),
 (md5('member-B')::uuid,md5('sB')::uuid,md5('halaqa-B')::uuid,'2026-01-01'),
 (md5('member-I')::uuid,md5('sI')::uuid,md5('halaqa-independent')::uuid,'2026-01-01');
INSERT INTO public.sessions(id,halaqa_id,session_date,created_by) VALUES
 (md5('session-A')::uuid,md5('halaqa-A')::uuid,'2026-12-01',md5('teacher-A')::uuid),
 (md5('session-B')::uuid,md5('halaqa-B')::uuid,'2026-12-01',md5('teacher-B')::uuid);
INSERT INTO public.smart_plans(id,halaqa_id,student_id,title,target_units,target_pages,start_date,end_date,created_by)
 VALUES (md5('plan-A')::uuid,md5('halaqa-A')::uuid,md5('sA')::uuid,'Plan A',10,10,'2026-12-01','2026-12-31',md5('teacher-A')::uuid),
 (md5('plan-B')::uuid,md5('halaqa-B')::uuid,md5('sB')::uuid,'Plan B',10,10,'2026-12-01','2026-12-31',md5('teacher-B')::uuid);
INSERT INTO public.smart_plan_phases(id,plan_id,phase_order,phase_type,title,start_date,end_date,target_units,target_pages,created_by)
 VALUES (md5('phase-A')::uuid,md5('plan-A')::uuid,1,'hifz','Phase A','2026-12-01','2026-12-31',10,10,md5('teacher-A')::uuid),
 (md5('phase-B')::uuid,md5('plan-B')::uuid,1,'hifz','Phase B','2026-12-01','2026-12-31',10,10,md5('teacher-B')::uuid);
INSERT INTO public.smart_plan_phase_states(id,phase_id,student_id) VALUES
 (md5('state-A')::uuid,md5('phase-A')::uuid,md5('sA')::uuid),
 (md5('state-B')::uuid,md5('phase-B')::uuid,md5('sB')::uuid);
INSERT INTO public.smart_plan_events(id,client_event_id,plan_id,student_id,event_type,created_by,phase_id)
 VALUES (md5('event-A')::uuid,md5('client-A')::uuid,md5('plan-A')::uuid,md5('sA')::uuid,'phase_started',md5('teacher-A')::uuid,md5('phase-A')::uuid),
 (md5('event-B')::uuid,md5('client-B')::uuid,md5('plan-B')::uuid,md5('sB')::uuid,'phase_started',md5('teacher-B')::uuid,md5('phase-B')::uuid);
INSERT INTO public.smart_plan_month_archives(id,student_id,halaqa_id,period_month,plan_type,plan_title) VALUES
 (md5('archive-A')::uuid,md5('sA')::uuid,md5('halaqa-A')::uuid,'2026-11-01','hifz','Synthetic archive'),
 (md5('archive-B')::uuid,md5('sB')::uuid,md5('halaqa-B')::uuid,'2026-11-01','hifz','Synthetic archive');
INSERT INTO public.recitation_entries(id,session_id,student_id,activity_type,created_by,phase_id,plan_id,start_page,end_page,pages_count)
 VALUES (md5('rec-A')::uuid,md5('session-A')::uuid,md5('sA')::uuid,'new_hifz',md5('teacher-A')::uuid,md5('phase-A')::uuid,md5('plan-A')::uuid,10,11,1),
 (md5('rec-B')::uuid,md5('session-B')::uuid,md5('sB')::uuid,'new_hifz',md5('teacher-B')::uuid,md5('phase-B')::uuid,md5('plan-B')::uuid,10,11,1);
INSERT INTO public.attendance_records(id,session_id,student_id,recorded_by) VALUES
 (md5('attendance-A')::uuid,md5('session-A')::uuid,md5('sA')::uuid,md5('teacher-A')::uuid),
 (md5('attendance-B')::uuid,md5('session-B')::uuid,md5('sB')::uuid,md5('teacher-B')::uuid);
-- Capture pre-migration reality, only active approved identities are equivalence candidates.
CREATE TEMP TABLE baseline_profiles(actor uuid,target uuid,allowed boolean);
CREATE TEMP TABLE baseline_rows(actor uuid,tab text,hash text);
CREATE TEMP TABLE baseline_epochs(stage text,epoch uuid);
INSERT INTO baseline_epochs SELECT 'before',epoch FROM rc_internal.mobile_sync_config;
GRANT SELECT ON fixture_actors,baseline_profiles,baseline_rows TO authenticated;
GRANT INSERT ON baseline_profiles,baseline_rows TO authenticated;
SET ROLE authenticated;
DO $$ DECLARE a record; t record; tab text; sig text; BEGIN
 FOR a IN SELECT id FROM fixture_actors WHERE active AND NOT frozen AND approval='approved' LOOP
  PERFORM set_config('request.jwt.claim.sub',a.id::text,false);
  FOR t IN SELECT id FROM fixture_actors UNION ALL SELECT md5('unknown')::uuid LOOP
    INSERT INTO baseline_profiles VALUES(a.id,t.id,public.can_view_profile(t.id));
  END LOOP;
  FOREACH tab IN ARRAY ARRAY['students','student_guardians','smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events','smart_plan_month_archives','sessions','attendance_records','recitation_entries','student_halaqa_memberships'] LOOP
   EXECUTE format('SELECT md5(coalesce(string_agg(to_jsonb(t)::text,chr(10) ORDER BY to_jsonb(t)::text),'''')) FROM public.%I t',tab) INTO sig;
   INSERT INTO baseline_rows VALUES(a.id,tab,sig);
  END LOOP;
 END LOOP;
END $$;
SELECT set_config('request.jwt.claim.sub',md5('teacher-A')::uuid::text,false);
EXPLAIN (ANALYZE,BUFFERS,TIMING OFF) SELECT id FROM public.profiles;
RESET ROLE;
SELECT set_config('request.jwt.claim.sub','',false);
SELECT 'Synthetic baseline captured' AS result,(SELECT count(*) FROM baseline_profiles) AS profile_comparisons,(SELECT count(*) FROM baseline_rows) AS rls_comparisons;
