-- Run only in an isolated test database or a rollback-only transaction.
-- Production smoke check: the installed helper must still be false and grants restricted.
select public.report_v2_core_revision_enabled() as enabled;
select p.prosecdef as security_definer,p.provolatile as volatility,p.proconfig
from pg_proc p where p.oid='public.report_v2_core_revision(uuid,date,date,text)'::regprocedure;
select has_function_privilege('anon','public.report_v2_core_revision(uuid,date,date,text)','EXECUTE') as anon_can_execute,
       has_function_privilege('authenticated','public.report_v2_core_revision(uuid,date,date,text)','EXECUTE') as authenticated_can_execute,
       has_function_privilege('service_role','public.report_v2_core_revision(uuid,date,date,text)','EXECUTE') as service_can_execute;
-- Full fixture gate before activation: synthetic approved staff with circle access,
-- denied different circle, guardian, frozen staff, deleted rows, edited note, changes
-- to roster/category/center/logo, old/new fingerprints, empty and >5000 rows,
-- atomic source enabled fallback, 30 cold/warm trials; compare against current reader.
-- Do not turn on in production based only on the disabled smoke check.
