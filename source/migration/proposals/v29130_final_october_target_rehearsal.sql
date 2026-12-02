-- Halaqati 2.91.30: final October target clarification, after the main migration.
-- The final approved target was changed from 30 to 20 on 2026-10-16 and closed at 20 on 2026-11-01.
-- Award results, certificates, recitation evidence and other archive records remain unchanged.
begin;
set local lock_timeout='5s';
set local statement_timeout='60s';
lock table public.smart_plan_month_archives in access exclusive mode;
lock table public.smart_plans,public.smart_plan_phases,public.smart_plan_phase_states,public.management_audit_log in share mode;
create temp table oct_final on commit drop as
select ar.id, ar.target_pages old_target, change.id change_audit_id, closing.id closing_audit_id
from public.smart_plan_month_archives ar
join lateral(select id from public.management_audit_log where entity_table='smart_plans'
 and entity_id=ar.source_plan_id::text and action='UPDATE' and before_data->>'start_date'='2026-10-01'
 and before_data->>'target_pages'='30.00' and after_data->>'target_pages'='20.00'
 and timezone('Asia/Gaza',created_at)::date=date '2026-10-16' order by created_at desc,id desc limit 1) change on true
join lateral(select id from public.management_audit_log where entity_table='smart_plans'
 and entity_id=ar.source_plan_id::text and action='UPDATE' and before_data->>'start_date'='2026-10-01'
 and before_data->>'target_pages'='20.00' and after_data->>'target_pages'='20.00'
 and after_data->>'status'='completed' and timezone('Asia/Gaza',created_at)::date=date '2026-11-01'
 order by created_at desc,id desc limit 1) closing on true
where ar.period_month=date '2026-10-01' and ar.plan_type='hifz' and ar.target_pages=50
 and ar.snapshot->'v29130_target_repair'->>'hifz_requires_review'='true'
 and (select count(*) from public.smart_plan_phases ph where ph.plan_id=ar.source_plan_id and ph.phase_type='hifz')=2
 and exists(select 1 from public.smart_plan_phases ph where ph.plan_id=ar.source_plan_id and ph.phase_type='hifz' and ph.status='completed' and ph.target_pages=20 and ph.start_date=date '2026-10-01')
 and exists(select 1 from public.smart_plan_phases ph where ph.plan_id=ar.source_plan_id and ph.phase_type='hifz' and ph.status='archived' and ph.target_pages=30)
 and not exists(select 1 from public.smart_plan_phases ph join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=ar.student_id where ph.plan_id=ar.source_plan_id and ph.phase_type='hifz' and ps.target_pages_override is not null);
do $$ begin
 if (select count(*) from oct_final)>1 then raise exception 'Ambiguous target repair'; end if;
 if (select count(*) from oct_final)=0 and (select count(*) from public.smart_plan_month_archives where period_month=date '2026-10-01' and snapshot->'v29130_target_repair'->>'final_target_verified'='true' and target_pages=20)<>1 then raise exception 'Expected historical evidence not found'; end if;
 if not exists(select 1 from pg_trigger where tgrelid='public.smart_plan_month_archives'::regclass and tgname='zz_v29130_frozen_archive' and tgenabled='O') then raise exception 'Archive protection is not enabled'; end if;
end $$;
-- Only this named protection trigger is suspended under the exclusive transaction lock.
-- It is restored before commit; no other session observes the temporary change.
alter table public.smart_plan_month_archives disable trigger zz_v29130_frozen_archive;
update public.smart_plan_month_archives ar set target_pages=20,
 snapshot=jsonb_set(ar.snapshot,'{v29130_target_repair}',(ar.snapshot->'v29130_target_repair')||
 jsonb_build_object('hifz_corrected',true,'hifz_requires_review',false,'final_target_verified',true,'change_audit_id',p.change_audit_id,'closing_audit_id',p.closing_audit_id),false)
 || case when jsonb_typeof(ar.snapshot->'activities')='array' then jsonb_build_object('activities',
 (select coalesce(jsonb_agg(case when item->>'key'='hifz' then item||jsonb_build_object('target_pages',20) else item end order by n),'[]') from jsonb_array_elements(ar.snapshot->'activities') with ordinality v(item,n))) else '{}'::jsonb end
 || case when jsonb_typeof(ar.snapshot->'phases')='array' then jsonb_build_object('phases',
 (select coalesce(jsonb_agg(case when item->>'key'='hifz' then item||jsonb_build_object('target_pages',20) else item end order by n),'[]') from jsonb_array_elements(ar.snapshot->'phases') with ordinality v(item,n))) else '{}'::jsonb end
from oct_final p where ar.id=p.id;
alter table public.smart_plan_month_archives enable trigger zz_v29130_frozen_archive;
do $$ begin
 if exists(select 1 from oct_final p join public.smart_plan_month_archives ar on ar.id=p.id where ar.target_pages<>20 or ar.snapshot->'v29130_target_repair'->>'hifz_requires_review'<>'false') then raise exception 'Final target repair failed'; end if;
 if not exists(select 1 from pg_trigger where tgrelid='public.smart_plan_month_archives'::regclass and tgname='zz_v29130_frozen_archive' and tgenabled='O') then raise exception 'Protection was not restored'; end if;
end $$;
select (select count(*) from oct_final) final_corrected,(select count(*) from public.smart_plan_month_archives where snapshot->'v29130_target_repair'->>'hifz_requires_review'='true') remaining_review;
rollback;
