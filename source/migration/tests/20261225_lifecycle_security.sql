-- Disposable security regression. A client must never read or forge receipts.
\set ON_ERROR_STOP on
DO $$BEGIN
 IF has_table_privilege('authenticated','halaqati_student_lifecycle_private.status_receipts','INSERT')
 OR has_table_privilege('authenticated','halaqati_student_lifecycle_private.status_receipts','SELECT')
 OR has_table_privilege('anon','halaqati_student_lifecycle_private.status_receipts','INSERT') THEN
  RAISE EXCEPTION 'Receipt table is directly accessible to an API role';
 END IF;
END$$;
SELECT 'PASS receipt table ACL' AS result;

DO $$BEGIN
 IF NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='halaqati_lifecycle_executor' AND NOT rolbypassrls AND NOT rolsuper AND NOT rolcanlogin)
    OR pg_has_role('authenticated','halaqati_lifecycle_executor','MEMBER')
    OR NOT pg_has_role('halaqati_lifecycle_executor','authenticated','USAGE') THEN
   RAISE EXCEPTION 'Unsafe executor/RLS inheritance';
 END IF;
 IF has_function_privilege('anon','public.rc_student_status_change_v1(uuid,uuid,timestamptz,text,uuid,timestamptz)','EXECUTE') THEN
  RAISE EXCEPTION 'Anonymous RPC privilege';
 END IF;
END$$;
SET ROLE authenticated;
SET request.jwt.claim.sub='20000000-0000-4000-8000-000000000001';
DO $$BEGIN
 BEGIN
  INSERT INTO halaqati_student_lifecycle_private.status_receipts(request_id,actor_id,student_id,intent,result,previous_status)
  VALUES(gen_random_uuid(),auth.uid(),'30000000-0000-4000-8000-000000000001','{}','{"ok":true}','{}');
  RAISE EXCEPTION 'forged receipt accepted';
 EXCEPTION WHEN insufficient_privilege THEN NULL; END;
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id='40000000-0000-4000-8000-000000000001') THEN
  RAISE EXCEPTION 'independent scope wrongly blocked by creator association';
 END IF;
END$$;
SET request.jwt.claim.sub='20000000-0000-4000-8000-000000000003';
DO $$BEGIN
 IF NOT EXISTS(SELECT 1 FROM public.students WHERE id='30000000-0000-4000-8000-000000000001') THEN
  RAISE EXCEPTION 'guardian fixture cannot read own student';
 END IF;
 BEGIN
  PERFORM public.rc_student_status_change_v1(gen_random_uuid(),'30000000-0000-4000-8000-000000000001',now(),'inactive');
  RAISE EXCEPTION 'guardian could change status';
 EXCEPTION WHEN insufficient_privilege THEN NULL; END;
END$$;
RESET ROLE;
SELECT 'PASS receipt ACL, guardian deny, independent manager and constrained executor' AS result;
