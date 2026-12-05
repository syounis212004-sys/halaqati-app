-- Test exact installed A12-R2, synthetic users/roles; not production.
\set ON_ERROR_STOP on
DO $$ BEGIN IF current_database()<>'a12_fixture' THEN RAISE EXCEPTION 'Disposable database required'; END IF; END $$;
INSERT INTO baseline_epochs SELECT 'installed',epoch FROM rc_internal.mobile_sync_config;
DO $$ BEGIN
 IF (SELECT count(DISTINCT epoch) FROM baseline_epochs)<>2 THEN RAISE EXCEPTION 'Epoch not rotated'; END IF;
 BEGIN
  UPDATE public.profiles SET frozen=true WHERE id=md5('owner')::uuid;
  RAISE EXCEPTION 'Owner freeze was incorrectly accepted';
 EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE '%a12_platform_owner_not_frozen%' THEN RAISE; END IF;
 END;
 IF NOT EXISTS(SELECT 1 FROM public.profiles WHERE id=md5('owner')::uuid AND NOT frozen) THEN RAISE EXCEPTION 'Owner guard rollback broken'; END IF;
 UPDATE public.profiles SET frozen=true WHERE id=md5('admin-A')::uuid;
 UPDATE public.profiles SET frozen=false WHERE id=md5('admin-A')::uuid;
END $$;
CREATE TEMP TABLE fixture_cursors(actor uuid,dataset text,cursor text);
GRANT SELECT,INSERT,UPDATE ON fixture_cursors TO authenticated;
SET ROLE authenticated;
DO $$ DECLARE x record; sig text; a record; tab text; n integer; result jsonb; BEGIN
 FOR x IN SELECT * FROM baseline_profiles LOOP
  PERFORM set_config('request.jwt.claim.sub',x.actor::text,false);
  IF public.can_view_profile(x.target) IS DISTINCT FROM x.allowed THEN RAISE EXCEPTION 'Active profile equivalence failed: % -> %',x.actor,x.target; END IF;
 END LOOP;
 FOR x IN SELECT * FROM baseline_rows LOOP
  PERFORM set_config('request.jwt.claim.sub',x.actor::text,false);
  EXECUTE format('SELECT md5(coalesce(string_agg(to_jsonb(t)::text,chr(10) ORDER BY to_jsonb(t)::text),'''')) FROM public.%I t',x.tab) INTO sig;
  IF sig IS DISTINCT FROM x.hash THEN RAISE EXCEPTION 'Active RLS equivalence failed: % table %',x.actor,x.tab; END IF;
 END LOOP;
 FOR a IN SELECT * FROM fixture_actors WHERE NOT (active AND NOT frozen AND approval='approved') UNION ALL SELECT 'unknown',md5('unknown')::uuid,'guardian'::public.app_role,false,false,'approved',NULL::uuid,false LOOP
  PERFORM set_config('request.jwt.claim.sub',a.id::text,false);
  IF public."current_role"() IS NOT NULL OR rc_internal.sync_allowed() OR public.is_platform_owner() THEN RAISE EXCEPTION 'Inactive/frozen authorization leak: %',a.label; END IF;
  IF public.can_view_profile(md5('owner')::uuid) THEN RAISE EXCEPTION 'Frozen actor can see owner profile: %',a.label; END IF;
  FOREACH tab IN ARRAY ARRAY['students','student_guardians','smart_plans','smart_plan_phases','smart_plan_phase_states','smart_plan_events','smart_plan_month_archives','sessions','attendance_records','recitation_entries','student_halaqa_memberships'] LOOP
   EXECUTE format('SELECT count(*) FROM public.%I',tab) INTO n;
   IF n<>0 THEN RAISE EXCEPTION 'Frozen actor % access to % (% rows)',a.label,tab,n; END IF;
  END LOOP;
  result:=public.rc_mobile_delta_v2('plans',NULL,NULL,NULL);
  IF result->>'fallback_required' IS DISTINCT FROM 'true' THEN RAISE EXCEPTION 'Frozen sync not fail closed: %',a.label; END IF;
 END LOOP;
END $$;
SELECT set_config('request.jwt.claim.sub',md5('owner')::uuid::text,false);
DO $$ BEGIN
 IF NOT public.is_platform_owner() OR (SELECT count(*) FROM public.students)<>3 THEN RAISE EXCEPTION 'Owner scope denied'; END IF;
END $$;
SELECT set_config('request.jwt.claim.sub',md5('guardian-A')::uuid::text,false);
DO $$ BEGIN
 IF NOT EXISTS(SELECT 1 FROM public.students WHERE id=md5('sA')::uuid) OR EXISTS(SELECT 1 FROM public.students WHERE id=md5('sB')::uuid) THEN RAISE EXCEPTION 'Guardian scope mismatch'; END IF;
 IF NOT EXISTS(SELECT 1 FROM public.smart_plan_phase_states WHERE id=md5('state-A')::uuid) OR EXISTS(SELECT 1 FROM public.smart_plan_phase_states WHERE id=md5('state-B')::uuid) THEN RAISE EXCEPTION 'Guardian phase state scope mismatch'; END IF;
END $$;
SELECT set_config('request.jwt.claim.sub',md5('independent')::uuid::text,false);
DO $$ BEGIN
 IF NOT EXISTS(SELECT 1 FROM public.students WHERE id=md5('sI')::uuid) OR EXISTS(SELECT 1 FROM public.students WHERE id IN (md5('sA')::uuid,md5('sB')::uuid)) THEN RAISE EXCEPTION 'Independent teacher scope mismatch'; END IF;
END $$;
SELECT set_config('request.jwt.claim.sub',md5('teacher-A')::uuid::text,false);
DO $$ DECLARE r jsonb; d text; n integer; BEGIN
 IF public."current_role"() IS DISTINCT FROM 'teacher'::public.app_role THEN RAISE EXCEPTION 'Teacher denied'; END IF;
 IF NOT EXISTS(SELECT 1 FROM public.students WHERE id=md5('sA')::uuid) THEN RAISE EXCEPTION 'Teacher cannot read assigned student'; END IF;
 IF EXISTS(SELECT 1 FROM public.students WHERE id=md5('sB')::uuid) THEN RAISE EXCEPTION 'Cross association student exposure'; END IF;
 r:=public.rc_mobile_delta_batch_v2('{"halaqas_summary":{},"categories_summary":{},"memberships":{}}'::jsonb);
 IF (SELECT count(*) FROM jsonb_object_keys(r->'datasets'))<>3 THEN RAISE EXCEPTION 'Batch shape invalid'; END IF;
 FOREACH d IN ARRAY ARRAY['students','halaqas_summary','categories_summary','memberships','sessions','plans','phases','states','events','plan_recitations','dashboard_recitations'] LOOP
  r:=CASE WHEN d='plan_recitations' THEN public.rc_mobile_delta_v2(d,NULL,'2026-12-01','2026-12-31') ELSE public.rc_mobile_delta_v2(d,NULL,NULL,NULL) END;
  IF r->>'fallback_required' IS DISTINCT FROM 'false' OR r->>'snapshot' IS DISTINCT FROM 'true' OR r->>'cursor' IS NULL OR jsonb_typeof(r->'upserts')<>'array' THEN
   RAISE EXCEPTION 'Initial projection failed %: %',d,r;
  END IF;
  INSERT INTO fixture_cursors VALUES(auth.uid(),d,r->>'cursor');
 END LOOP;
END $$;
RESET ROLE;
-- Changed recitation must be delivered by v2 MVCC incremental flow.
UPDATE public.recitation_entries SET pages_count=2 WHERE id=md5('rec-A')::uuid;
SET ROLE authenticated;
SELECT set_config('request.jwt.claim.sub',md5('teacher-A')::uuid::text,false);
DO $$ DECLARE r jsonb;c text; BEGIN
 SELECT cursor INTO c FROM fixture_cursors WHERE actor=auth.uid() AND dataset='plan_recitations';
 r:=public.rc_mobile_delta_v2('plan_recitations',c,'2026-12-01','2026-12-31');
 IF r->>'fallback_required' IS DISTINCT FROM 'false' OR r->>'snapshot' IS DISTINCT FROM 'false'
 OR jsonb_array_length(r->'upserts')<>1 OR r->'upserts'->0->'row'->>'id' IS DISTINCT FROM md5('rec-A')::uuid::text
 THEN RAISE EXCEPTION 'MVCC recitation delta failed: %',r; END IF;
 UPDATE fixture_cursors SET cursor=r->>'cursor' WHERE actor=auth.uid() AND dataset='plan_recitations';
END $$;
-- Another identity cannot use teacher-A cursor.
SELECT set_config('request.jwt.claim.sub',md5('teacher-B')::uuid::text,false);
DO $$ DECLARE r jsonb;c text; BEGIN
 SELECT cursor INTO c FROM fixture_cursors WHERE actor=md5('teacher-A')::uuid AND dataset='students';
 r:=public.rc_mobile_delta_v2('students',c,NULL,NULL);
 IF r->>'fallback_required' IS DISTINCT FROM 'true' THEN RAISE EXCEPTION 'Cross identity cursor accepted'; END IF;
END $$;
SELECT set_config('request.jwt.claim.sub',md5('teacher-A')::uuid::text,false);
EXPLAIN (ANALYZE,BUFFERS,TIMING OFF) SELECT id FROM public.profiles;
RESET ROLE;
SELECT set_config('request.jwt.claim.sub','',false);
SELECT 'A12 exact migration, active/frozen role matrix, owner guard, all datasets, cross cursor and MVCC delta PASSED' AS result;
