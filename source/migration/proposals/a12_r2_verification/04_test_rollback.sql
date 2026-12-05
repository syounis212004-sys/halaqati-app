-- After extracting and running original performance-only rollback.
\set ON_ERROR_STOP on
DO $$ BEGIN IF current_database()<>'a12_fixture' THEN RAISE EXCEPTION 'Disposable database required'; END IF; END $$;
INSERT INTO baseline_epochs SELECT 'rollback',epoch FROM rc_internal.mobile_sync_config;
DO $$ BEGIN
 IF (SELECT count(DISTINCT epoch) FROM baseline_epochs)<>3 THEN RAISE EXCEPTION 'Rollback failed cursor epoch rotation'; END IF;
 IF to_regprocedure('rc_internal.a12_mobile_dispatch_v2(jsonb)') IS NOT NULL THEN RAISE EXCEPTION 'Dispatcher not removed'; END IF;
 IF (SELECT count(*) FROM pg_policy WHERE polname='a12_operational_actor' AND NOT polpermissive)<>11 THEN RAISE EXCEPTION 'Security guard removed by performance rollback'; END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.profiles'::regclass AND conname='a12_platform_owner_not_frozen' AND convalidated) THEN RAISE EXCEPTION 'Owner guard removed by rollback'; END IF;
 IF md5(pg_get_functiondef('public.rc_mobile_delta_v2(text,text,date,date)'::regprocedure))<>'60aa96dd0841171ebb0c10f8702f06c3' THEN RAISE EXCEPTION 'Legacy single delta not restored'; END IF;
 IF md5(pg_get_functiondef('public.rc_mobile_delta_batch_v2(jsonb)'::regprocedure))<>'6aaf845e1c5e957b17dfc0d50f18cef7' THEN RAISE EXCEPTION 'Legacy batch delta not restored'; END IF;
END $$;
SET ROLE authenticated;
SELECT set_config('request.jwt.claim.sub',md5('admin-frozen')::uuid::text,false);
DO $$ BEGIN
 IF public."current_role"() IS NOT NULL OR rc_internal.sync_allowed() OR EXISTS(SELECT 1 FROM public.students) THEN RAISE EXCEPTION 'Frozen security lost on rollback'; END IF;
END $$;
SELECT set_config('request.jwt.claim.sub',md5('teacher-A')::uuid::text,false);
DO $$ DECLARE r jsonb; BEGIN
 r:=public.rc_mobile_delta_v2('students',NULL,NULL,NULL);
 IF r->>'fallback_required' IS DISTINCT FROM 'false' THEN RAISE EXCEPTION 'Legacy sync after rollback failed'; END IF;
END $$;
RESET ROLE;
SELECT set_config('request.jwt.claim.sub','',false);
SELECT 'A12 exact performance rollback preserves security and sync PASSED' AS result;
