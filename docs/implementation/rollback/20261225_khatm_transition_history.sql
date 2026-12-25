-- Restore original function definitions observed in production 2026-12-25.
-- Do not reverse student transitions or delete archives; this is code rollback only.
BEGIN;
CREATE OR REPLACE FUNCTION public.rc15_normalize_smart_plan()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
begin
  if new.scope_type = 'student' then
    new.category_id := null;
    if coalesce(new.legacy, false) = false
       and exists (select 1 from public.students s where s.id = new.student_id and s.track_code = 'tathbit') then
      new.plan_type := 'tathbit';
      new.review_tier := 'none';
    end if;
  elsif new.scope_type = 'category' then
    new.student_id := null;
  elsif new.scope_type = 'halaqa' then
    new.student_id := null;
    new.category_id := null;
  end if;
  if new.plan_type = 'tathbit' and new.period_month is null then
    new.period_month := date_trunc('month', new.start_date)::date;
  end if;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION public.rc201_archive_plan_with_snapshot(p_plan_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_plan public.smart_plans%rowtype;
  v_archive jsonb := '{}'::jsonb;
  v_snapshot_rows integer := 0;
begin
  if auth.uid() is null then raise exception 'authentication required'; end if;
  select sp.* into v_plan
    from public.smart_plans sp
   where sp.id=p_plan_id
     and (
       public.is_admin()
       or exists(select 1 from public.halaqa_teachers ht where ht.halaqa_id=sp.halaqa_id and ht.teacher_id=auth.uid())
       or exists(select 1 from public.halaqa_supervisors hs where hs.halaqa_id=sp.halaqa_id and hs.supervisor_id=auth.uid())
     );
  if not found then raise exception 'plan access denied'; end if;

  -- rc18_archive_finished_plans is idempotent (ON CONFLICT updates the immutable month row),
  -- and now also understands plans that were already marked archived by older clients.
  v_archive := public.rc18_archive_finished_plans(current_date);

  update public.smart_plans
     set status='archived', updated_at=now(), revision=revision+1
   where id=p_plan_id;

  select count(*) into v_snapshot_rows
    from public.smart_plan_month_archives a
   where a.source_plan_id=p_plan_id;

  return jsonb_build_object(
    'plan_id',p_plan_id,
    'status','archived',
    'snapshot_rows',v_snapshot_rows,
    'archive_pass',coalesce(v_archive,'{}'::jsonb)
  );
end;
$function$;
CREATE OR REPLACE FUNCTION public.rc_stability_khatm_capabilities()
 RETURNS jsonb
 LANGUAGE sql
 STABLE
 SET search_path TO ''
AS $function$
 SELECT jsonb_build_object('version',1,'enabled',halaqati_stability_private.khatm_enabled())
$function$;
REVOKE ALL ON FUNCTION public.rc_stability_approve_khatm_transition(uuid,uuid,text) FROM PUBLIC,anon,authenticated;
REVOKE ALL ON FUNCTION halaqati_stability_private.approve_khatm_transition(uuid,uuid,text) FROM PUBLIC,anon,authenticated;
DROP FUNCTION public.rc_stability_approve_khatm_transition(uuid,uuid,text);
DROP FUNCTION halaqati_stability_private.approve_khatm_transition(uuid,uuid,text);
DROP FUNCTION halaqati_stability_private.archive_individual_plan(uuid,date);
-- The private ledger is intentionally retained, even after function rollback.
COMMIT;
