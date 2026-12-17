-- Single-statement migration. No approval, no changes to original recitations.
do $migration$
declare a public.smart_plan_month_archives%rowtype; definition text; old_text text; new_text text;
begin
 perform set_config('lock_timeout','5s',true);
 perform set_config('statement_timeout','60s',true);
 lock table public.smart_plan_month_archives in share row exclusive mode;
 select * into a from public.smart_plan_month_archives where id='41328ba1-d541-451b-a348-e4423d76db2b' and period_month=date '2026-11-01' and plan_type='hifz';
 if not found then raise exception 'Historical archive missing'; end if;
 if a.snapshot->>'verification' is distinct from 'v29130_verified' then
  if a.snapshot->>'recovered_by' is distinct from 'rc20_2_rollover_guard' or a.target_pages<>20 or a.sard_target_pages<>20 or a.done_pages<>2.60 or a.sard_done_pages<>0
  or not exists(select 1 from public.management_audit_log l where l.entity_table='smart_plans' and l.entity_id=a.source_plan_id::text and l.before_data->>'start_date'='2026-11-01' and l.after_data->>'start_date'='2026-12-01' and (l.before_data->>'target_pages')::numeric=20 and (l.before_data->'settings'->>'sard_target_pages')::numeric=20)
  or (select count(*) from public.smart_plan_month_archives x where x.student_id=a.student_id and x.halaqa_id=a.halaqa_id and x.period_month=a.period_month and x.plan_type='hifz')<>1
  or not exists(select 1 from public.smart_plan_phases ph where ph.plan_id=a.source_plan_id and ph.phase_type='hifz' and halaqati_awards_private.covered_lines(a.student_id,a.halaqa_id,a.source_plan_id,ph.id,'hifz',a.period_month,date '2026-11-30')=a.done_pages)
  or not exists(select 1 from public.smart_plan_phases ph where ph.plan_id=a.source_plan_id and ph.phase_type='sard' and halaqati_awards_private.covered_lines(a.student_id,a.halaqa_id,a.source_plan_id,ph.id,'sard',a.period_month,date '2026-11-30')=a.sard_done_pages)
  then raise exception 'Archive evidence changed'; end if;
  update public.smart_plan_month_archives set snapshot=snapshot||jsonb_build_object('verification','v29130_verified','v29131_verified_at',clock_timestamp()) where id=a.id;
 end if;
 if not exists(select 1 from public.smart_plan_month_archives where id=a.id and snapshot->>'verification'='v29130_verified') then raise exception 'Archive verification failed'; end if;
 execute $create$
 create or replace function halaqati_awards_private.v29131_archive_changed(m date,h uuid,t text,computed timestamptz)
 returns boolean language sql stable set search_path='' as $body$
 select exists(select 1 from public.smart_plan_month_archives a where a.halaqa_id=h and a.period_month=m
 and ((t='general_hifz' and a.plan_type='hifz') or (t='tathbit' and a.plan_type='tathbit') or t='improvement')
 and a.snapshot->>'verification'='v29130_verified'
 and (a.archived_at>computed or (a.snapshot->>'v29131_verified_at')::timestamptz>computed))
 $body$
 $create$;
 revoke all on function halaqati_awards_private.v29131_archive_changed(date,uuid,text,timestamptz) from public,anon,authenticated;
 definition:=pg_get_functiondef('halaqati_awards_private.read_snapshot(date,uuid,text)'::regprocedure);
 if strpos(definition,'v29131_archive_changed')=0 then
  old_text:=$old$'policy',rr.policy,'policy_version',rr.policy_version,'computed_at',rr.computed_at,'rows',rows);$old$;
  new_text:=$new$'policy',rr.policy,'policy_version',rr.policy_version,'computed_at',rr.computed_at,'needs_recompute',rr.status='draft' and actor_role in ('admin','staff') and halaqati_awards_private.v29131_archive_changed(rr.month,rr.halaqa_id,rr.track,rr.computed_at),'rows',rows);$new$;
  if strpos(definition,old_text)=0 then raise exception 'Unexpected read_snapshot definition'; end if;
  execute replace(definition,old_text,new_text);
 end if;
 definition:=pg_get_functiondef('halaqati_awards_private.review_snapshot(date,uuid,text,bigint,text,uuid,text)'::regprocedure);
 if strpos(definition,'v29131_archive_changed')=0 then
  old_text:=$old$ if p_action='approve' then$old$;
  new_text:=$new$ if p_action='approve' then
  if halaqati_awards_private.v29131_archive_changed(m,p_halaqa,p_track,latest.computed_at) then raise exception 'archive changed; recompute draft' using errcode='55000'; end if;$new$;
  if strpos(definition,old_text)=0 then raise exception 'Unexpected review_snapshot definition'; end if;
  execute replace(definition,old_text,new_text);
 end if;
end $migration$;
