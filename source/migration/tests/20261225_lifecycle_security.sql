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
