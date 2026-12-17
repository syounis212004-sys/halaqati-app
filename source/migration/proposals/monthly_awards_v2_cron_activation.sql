-- OPTIONAL DEPLOYMENT STEP ONLY AFTER FULL STAGING ACCEPTANCE.
-- pg_cron must be installed. Daily retry is idempotent; on first local day it
-- computes last month, on later days it only fills scopes still missing.
-- The owner must explicitly enable the scheduler and choose the first month.
begin;
select cron.schedule('halaqati-awards-v2-month-preview','30 2 * * *',
 $$select halaqati_awards_private.compute_previous_month((now() at time zone 'Asia/Gaza')::date);$$);
commit;
