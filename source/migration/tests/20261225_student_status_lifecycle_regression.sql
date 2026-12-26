-- Run against the disposable fixture after the candidate. Retain IDs/content exactly.
create temp table original_evidence as select public.lifecycle_evidence_digest() as digest;
set role authenticated;
set request.jwt.claim.sub='20000000-0000-4000-8000-000000000001';
do $$
declare s constant uuid:='30000000-0000-4000-8000-000000000001';
 p constant uuid:='40000000-0000-4000-8000-000000000001';
 manual constant uuid:='40000000-0000-4000-8000-000000000002';
 r uuid; v timestamptz; pv timestamptz; s2 uuid:='30000000-0000-4000-8000-000000000002';
 p2 uuid:='40000000-0000-4000-8000-000000000005'; out jsonb; oldv timestamptz; oldp timestamptz; v_status text;
begin
  foreach v_status in array array['inactive','suspended','withdrawn'] loop
    select updated_at into v from public.students where id=s;
    r:=gen_random_uuid();
    out:=public.rc_student_status_change_v1(r,s,v,v_status);
    if not (out->>'ok')::boolean then raise exception 'Deactivate failed %',v_status; end if;
    if not exists(select 1 from public.smart_plans where id=p and status='paused' and student_status_paused_at is not null)
      or not exists(select 1 from public.smart_plans where id=manual and status='paused' and student_status_paused_at is null)
      then raise exception 'Pause provenance wrong'; end if;
    if public.rc_student_status_change_v1(r,s,v,v_status)<>out then raise exception 'Retry not idempotent'; end if;
    begin
      perform public.rc_student_status_change_v1(r,s,v,'active');
      raise exception 'Request id reused with different intent';
    exception when invalid_parameter_value then null; end;
    if v_status='withdrawn' and not exists(select 1 from public.students where id=s and withdrawn_at is not null and withdrawn_by=auth.uid())
      then raise exception 'Withdrawal markers not set'; end if;
    if (public.rc_student_status_change_v1(gen_random_uuid(),s,v,'active')->>'conflict')::boolean is not true
      then raise exception 'Stale edit accepted'; end if;
    select updated_at into v from public.students where id=s;
    select updated_at into pv from public.smart_plans where id=manual;
    if (public.rc_student_status_change_v1(gen_random_uuid(),s,v,'active',manual,pv)->>'conflict')::boolean is not true
      then raise exception 'Manual pause resumed'; end if;
    select updated_at into pv from public.smart_plans where id=p;
    r:=gen_random_uuid(); out:=public.rc_student_status_change_v1(r,s,v,'active',p,pv);
    if (out->>'ok')::boolean is not true then raise exception 'Explicit resume rejected'; end if;
    if not exists(select 1 from public.students where id=s and status='active' and withdrawn_at is null and withdrawn_by is null) then raise exception 'Current withdrawal eligibility not restored'; end if;
    if not exists(select 1 from public.smart_plans where id=p and status='active' and student_status_paused_at is null)
      or not exists(select 1 from public.smart_plans where id=manual and status='paused')
      then raise exception 'Resume state wrong'; end if;
    if public.rc_student_status_change_v1(r,s,v,'active',p,pv)<>out then raise exception 'Resume retry not idempotent'; end if;
    raise notice 'PASS % deactivate and explicit resume',v_status;
  end loop;
  -- Legacy client status-only edits still pause and record provenance, but never resume blindly.
  update public.students set status='inactive' where id=s;
  update public.students set status='active' where id=s;
  if not exists(select 1 from public.smart_plans where id=p and status='paused' and student_status_paused_at is not null)
    then raise exception 'Legacy reactivation resumed automatically'; end if;
  -- Client cannot manufacture provenance on an already manually paused plan.
  update public.smart_plans set student_status_paused_at=now() where id=manual;
  if exists(select 1 from public.smart_plans where id=manual and student_status_paused_at is not null)
    then raise exception 'Client forged pause origin'; end if;
  -- Explicit "new plan" choice leaves every prior plan paused; no plan auto-created.
  select updated_at into v from public.students where id=s;
  perform public.rc_student_status_change_v1(gen_random_uuid(),s,v,'inactive');
  select updated_at into v from public.students where id=s;
  perform public.rc_student_status_change_v1(gen_random_uuid(),s,v,'active');
  if exists(select 1 from public.smart_plans where student_id=s and status='active')
    then raise exception 'New-plan choice resumed an old plan'; end if;
  -- Expired tathbit plan is paused but not resumed; historical dates remain unchanged.
  select updated_at into v from public.students where id=s2;
  perform public.rc_student_status_change_v1(gen_random_uuid(),s2,v,'suspended');
  select updated_at into v from public.students where id=s2;
  select updated_at into pv from public.smart_plans where id=p2;
  if (public.rc_student_status_change_v1(gen_random_uuid(),s2,v,'active',p2,pv)->>'conflict')::boolean is not true
    then raise exception 'Expired tathbit resumed'; end if;
  if (public.rc_student_status_change_v1(gen_random_uuid(),s2,v,'active')->>'ok')::boolean is not true
    then raise exception 'New continuation choice failed'; end if;
  if not exists(select 1 from public.smart_plans where id=p2 and status='paused' and end_date<current_date)
    then raise exception 'Expired dates rewritten'; end if;
  -- Legacy pre-migration pause has no proof and cannot be resumed by this RPC.
  select updated_at into v from public.students where id='30000000-0000-4000-8000-000000000004';
  select updated_at into pv from public.smart_plans where id='40000000-0000-4000-8000-000000000006';
  if (public.rc_student_status_change_v1(gen_random_uuid(),'30000000-0000-4000-8000-000000000004',v,'active',
     '40000000-0000-4000-8000-000000000006',pv)->>'conflict')::boolean is not true then raise exception 'Unknown legacy pause resumed'; end if;
  begin
    perform public.rc_student_status_change_v1(gen_random_uuid(),'30000000-0000-4000-8000-000000000003',now(),'withdrawn');
    raise exception 'Cross-circle write unexpectedly succeeded';
  exception when insufficient_privilege then null; end;
  raise notice 'PASS legacy client, explicit new plan, forged marker, expired/unknown pause, cross-circle denial';
end$$;
set request.jwt.claim.sub='20000000-0000-4000-8000-000000000002';
do $$begin
  begin
    perform public.rc_student_status_change_v1(gen_random_uuid(),'30000000-0000-4000-8000-000000000001',now(),'inactive');
    raise exception 'Other circle could deactivate student';
  exception when insufficient_privilege then null; end;
  begin
    perform 1 from halaqati_student_lifecycle_private.status_receipts;
    raise exception 'Other actor could read private receipts';
  exception when insufficient_privilege then null; end;
end$$;
reset role;
do $$begin
  if (select digest from original_evidence) is distinct from public.lifecycle_evidence_digest() then
    raise exception 'Historical attendance/recitation/phase/archive/guardian/plan content changed';
  end if;
  if (select count(*) from public.smart_plans)<>6 or (select count(*) from public.students)<>4 then
    raise exception 'Duplicate or deleted plan/student';
  end if;
  if not exists(select 1 from public.smart_plans where id='40000000-0000-4000-8000-000000000003' and status='archived')
    or not exists(select 1 from public.smart_plans where id='40000000-0000-4000-8000-000000000004' and status='completed') then
    raise exception 'Historical final status changed';
  end if;
end$$;
select 'PASS student lifecycle data-preservation and authorization regression' as result;
