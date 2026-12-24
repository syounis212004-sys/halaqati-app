-- Run after baseline fixture, BEFORE candidate, should demonstrate old defects.
BEGIN;
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-0000-0000-000000000001',true);
SELECT set_config('request.jwt.claim.role','authenticated',true);

SELECT public.fixture_assert((SELECT count(*) FROM public.students)=1,'old association filter hides both associated children');
SELECT public.fixture_assert((SELECT count(*) FROM public.recitation_entries)<3,'old association filter hides associated recitations');
SELECT public.fixture_assert((public.report_v2_atomic_session_candidate('10000000-0000-0000-0000-000000000021',current_date,current_date,'all','all','10000000-0000-0000-0000-000000000031','guardian')->>'status')='denied','old atomic report rejects associated child');
SELECT public.fixture_assert((SELECT count(*) FROM public.guardian_student_directory())=4,'old directory leaks unrelated peer same circle');
RESET ROLE;
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-0000-0000-000000000006',true);
SELECT set_config('request.jwt.claim.role','authenticated',true);

INSERT INTO public.halaqas(id,name) VALUES ('10000000-0000-0000-0000-000000000026','fixture old default');
SELECT public.fixture_assert((SELECT association_id='10000000-0000-0000-0000-000000000011' FROM public.halaqas WHERE id='10000000-0000-0000-0000-000000000026'),'old trigger stamps associated actor default');
RESET ROLE;
ROLLBACK;
SELECT 'DOWNSTREAM BASELINE DEFECTS REPRODUCED' AS outcome;
