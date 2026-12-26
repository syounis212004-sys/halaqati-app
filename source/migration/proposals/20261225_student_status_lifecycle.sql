-- REVIEW / STAGING ONLY. No historical rows are backfilled: a legacy pause's cause is unknown.
-- Public RPC remains invoker; private worker uses a NOLOGIN/NOBYPASSRLS role inheriting authenticated RLS.
-- No API role can read or insert receipts directly.
begin;
alter table public.smart_plans add column if not exists student_status_paused_at timestamptz;
create schema if not exists halaqati_student_lifecycle_private;
revoke all on schema halaqati_student_lifecycle_private from public, anon;
grant usage on schema halaqati_student_lifecycle_private to authenticated;
-- Carefully scoped worker identity, never a JWT role. Fail closed on an unexpected preexisting role.
do $$begin
  if not exists(select 1 from pg_roles where rolname='halaqati_lifecycle_executor') then
    create role halaqati_lifecycle_executor nologin nosuperuser nocreaterole nocreatedb noreplication nobypassrls inherit;
  end if;
  if exists(select 1 from pg_roles where rolname='halaqati_lifecycle_executor'
       and (rolcanlogin or rolsuper or rolcreaterole or rolcreatedb or rolreplication or rolbypassrls or not rolinherit))
     or pg_has_role('authenticated','halaqati_lifecycle_executor','MEMBER')
     or pg_has_role('anon','halaqati_lifecycle_executor','MEMBER') then
    raise exception 'Unsafe lifecycle executor role';
  end if;
end$$;
grant authenticated to halaqati_lifecycle_executor with inherit true, set false;
grant halaqati_lifecycle_executor to current_user with inherit true, set true;
grant usage,create on schema halaqati_student_lifecycle_private to halaqati_lifecycle_executor;
create table if not exists halaqati_student_lifecycle_private.status_receipts (
  request_id uuid primary key,
  actor_id uuid not null,
  student_id uuid not null,
  intent jsonb not null,
  result jsonb not null,
  previous_status jsonb not null,
  created_at timestamptz not null default now()
);
alter table halaqati_student_lifecycle_private.status_receipts enable row level security;
revoke all on halaqati_student_lifecycle_private.status_receipts from public,anon,authenticated;
grant select,insert on halaqati_student_lifecycle_private.status_receipts to halaqati_lifecycle_executor;
drop policy if exists own_status_receipts_read on halaqati_student_lifecycle_private.status_receipts;
create policy own_status_receipts_read on halaqati_student_lifecycle_private.status_receipts for select to halaqati_lifecycle_executor
  using(actor_id=(select auth.uid()));
drop policy if exists own_status_receipts_create on halaqati_student_lifecycle_private.status_receipts;
create policy own_status_receipts_create on halaqati_student_lifecycle_private.status_receipts for insert to halaqati_lifecycle_executor
  with check(actor_id=(select auth.uid()) and exists(select 1 from public.students s where s.id=student_id and public.can_manage_halaqa(s.halaqa_id)));

-- The creator's association is not ownership for an independently managed circle.
-- Preserve original predicates for other users; permit only already-authorized managers.
alter policy rc66_assoc_isolation_read on public.smart_plans using
  (public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))) or public.rc18_guardian_owns_student(student_id) or (public.can_manage_halaqa(halaqa_id) is true and public.assoc_of_halaqa(halaqa_id) is null and public.assoc_of_student(student_id) is null));
alter policy rc66_assoc_isolation_write_upd on public.smart_plans using (public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))) or (public.can_manage_halaqa(halaqa_id) is true and public.assoc_of_halaqa(halaqa_id) is null and public.assoc_of_student(student_id) is null))
  with check (public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))) or (public.can_manage_halaqa(halaqa_id) is true and public.assoc_of_halaqa(halaqa_id) is null and public.assoc_of_student(student_id) is null));
alter policy rc66_assoc_write_upd on public.smart_plans using (public.assoc_writable(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))) or (public.can_manage_halaqa(halaqa_id) is true and public.assoc_of_halaqa(halaqa_id) is null and public.assoc_of_student(student_id) is null))
  with check (public.assoc_writable(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))) or (public.can_manage_halaqa(halaqa_id) is true and public.assoc_of_halaqa(halaqa_id) is null and public.assoc_of_student(student_id) is null));

-- Existing RC23 callers (including old clients) are retained. Lock the student before activating
-- a plan to serialize against a concurrent status change; a deadlock rolls back instead of
-- allowing a partially active state. No implicit resume after status returns to active.
create or replace function public.rc23_guard_smart_plan_consistency()
returns trigger language plpgsql set search_path=pg_catalog,public as $$
declare v_status text;
begin
  new.milestone_mode := 'none';
  new.milestone_requires_approval := false;
  if new.scope_type='student' and new.student_id is not null and new.status='active' then
    select s.status into v_status from public.students s where s.id=new.student_id and s.halaqa_id=new.halaqa_id for share;
    if not found then raise exception using errcode='42501',message='Student scope not available'; end if;
    if v_status<>'active' then new.status:='paused'; end if;
  end if;
  return new;
end$$;

-- Keep older status writers scoped to the student's own primary circle.
create or replace function public.rc23_pause_plans_for_nonactive_student()
returns trigger language plpgsql set search_path=pg_catalog,public as $$
begin
  if old.status='active' and new.status<>'active' then
    update public.smart_plans set status='paused',updated_at=now()
      where scope_type='student' and student_id=new.id and halaqa_id=new.halaqa_id and status='active';
  end if;
  return new;
end$$;

-- Server-derived provenance: clients cannot stamp a manual/legacy pause as status-induced.
-- Leave same-row metadata intact during an ordinary edit, but invalidate provenance if the
-- target/scope/type/dates change, or if a plan leaves paused status.
create or replace function halaqati_student_lifecycle_private.derive_status_pause()
returns trigger language plpgsql set search_path=pg_catalog,public as $$
begin
  if tg_op='INSERT' then
    new.student_status_paused_at:=null;
  elsif new.status='paused' and old.status='active' and new.scope_type='student'
      and new.student_id=old.student_id and new.halaqa_id=old.halaqa_id
      and new.plan_type=old.plan_type and new.start_date=old.start_date and new.end_date=old.end_date
      and exists(select 1 from public.students s where s.id=new.student_id and s.status<>'active') then
    new.student_status_paused_at:=clock_timestamp();
  elsif old.status='paused' and new.status='paused'
      and new.student_id is not distinct from old.student_id
      and new.halaqa_id=old.halaqa_id and new.scope_type=old.scope_type
      and new.plan_type=old.plan_type and new.start_date=old.start_date and new.end_date=old.end_date then
    new.student_status_paused_at:=old.student_status_paused_at;
  else
    new.student_status_paused_at:=null;
  end if;
  return new;
end$$;
revoke all on function halaqati_student_lifecycle_private.derive_status_pause() from public,anon,authenticated;
drop trigger if exists zz_student_status_pause_marker on public.smart_plans;
create trigger zz_student_status_pause_marker before insert or update on public.smart_plans
for each row execute function halaqati_student_lifecycle_private.derive_status_pause();

create or replace function halaqati_student_lifecycle_private.change_status(
  p_request_id uuid, p_student_id uuid, p_expected_updated_at timestamptz, p_status text,
  p_resume_plan_id uuid default null, p_expected_plan_updated_at timestamptz default null
) returns jsonb language plpgsql security definer set search_path='' as $$
declare
  actor uuid:=auth.uid();
  s public.students%rowtype;
  p public.smart_plans%rowtype;
  previous halaqati_student_lifecycle_private.status_receipts%rowtype;
  v_intent jsonb;
  v_result jsonb;
  v_prior jsonb;
  today date:=(now() at time zone 'Asia/Gaza')::date;
begin
  if actor is null or p_request_id is null or p_student_id is null or p_expected_updated_at is null
      or p_status is null or p_status not in ('active','inactive','suspended','withdrawn')
      or ((p_resume_plan_id is null) <> (p_expected_plan_updated_at is null))
      or (p_resume_plan_id is not null and p_status<>'active') then
    raise exception using errcode='22023',message='Invalid student status request';
  end if;
  -- Serialize request IDs as well as student/plan rows. Replays never mutate historical data.
  perform pg_advisory_xact_lock(hashtextextended('halaqati-status:'||p_request_id::text,0));
  select * into s from public.students where id=p_student_id for update;
  if not found or public.can_manage_halaqa(s.halaqa_id) is not true
     or public.assoc_ok(s.association_id) is not true or public.assoc_writable(s.association_id) is not true
     or not exists(select 1 from public.halaqas h where h.id=s.halaqa_id
        and h.association_id is not distinct from s.association_id
        and public.assoc_ok(h.association_id) is true and public.assoc_writable(h.association_id) is true) then
    raise exception using errcode='42501',message='Student scope not available';
  end if;
  v_intent:=jsonb_build_object('student_id',p_student_id,'status',p_status,'expected',p_expected_updated_at,
    'resume_plan_id',p_resume_plan_id,'expected_plan',p_expected_plan_updated_at);
  select * into previous from halaqati_student_lifecycle_private.status_receipts where request_id=p_request_id;
  if found then
    if previous.actor_id<>actor or previous.student_id<>p_student_id or previous.intent<>v_intent then
      raise exception using errcode='22023',message='Request id reused with different intent';
    end if;
    return previous.result;
  end if;
  if s.updated_at is distinct from p_expected_updated_at then
    return jsonb_build_object('ok',false,'conflict',true,'error','تغير سجل الطالب؛ راجع الحالة وأعد الاختيار');
  end if;
  if p_resume_plan_id is not null then
    select * into p from public.smart_plans where id=p_resume_plan_id and student_id=s.id
      and halaqa_id=s.halaqa_id and scope_type='student' for update;
    if not found or p.updated_at is distinct from p_expected_plan_updated_at
        or p.status<>'paused' or p.student_status_paused_at is null
        or p.end_date<today or p.frozen_at is not null or coalesce(p.legacy,false)
        or ((s.track_code='general_hifz' and p.plan_type in ('hifz','review','sard'))
               or (s.track_code='tathbit' and p.plan_type='tathbit')) is not true then
      return jsonb_build_object('ok',false,'conflict',true,'error','الخطة ليست مؤهلة للاستئناف؛ راجعها أو أنشئ متابعة جديدة بتواريخ صالحة');
    end if;
    if exists(select 1 from public.smart_plans x where x.student_id=s.id and x.scope_type='student'
       and x.halaqa_id=s.halaqa_id and x.status='active' and x.id<>p_resume_plan_id
       and x.end_date>=today) then
      return jsonb_build_object('ok',false,'conflict',true,'error','توجد خطة فردية أخرى فعالة؛ راجعها قبل الاستئناف');
    end if;
  end if;
  -- withdrawn_at/by are current eligibility markers used by rollover and competitions.
  -- Preserve the previous values in the private immutable receipt before clearing on activation.
  v_prior:=jsonb_build_object('status',s.status,'withdrawn_at',s.withdrawn_at,'withdrawn_by',s.withdrawn_by);
  if s.status<>p_status or (p_status='active' and s.withdrawn_at is not null) then
    update public.students set status=p_status,
      withdrawn_at=case when p_status='withdrawn' then coalesce(withdrawn_at,now())
                        when p_status='active' then null else withdrawn_at end,
      withdrawn_by=case when p_status='withdrawn' then coalesce(withdrawn_by,actor)
                        when p_status='active' then null else withdrawn_by end
      where id=s.id returning * into s;
    if not found or s.status<>p_status then raise exception 'Status not acknowledged'; end if;
  end if;
  if p_status<>'active' and exists(select 1 from public.smart_plans x where x.student_id=s.id
       and x.scope_type='student' and x.halaqa_id=s.halaqa_id and x.status='active') then
    raise exception 'Plan pause not acknowledged';
  end if;
  if p_resume_plan_id is not null then
    update public.smart_plans set status='active' where id=p_resume_plan_id returning * into p;
    if not found or p.status<>'active' then raise exception 'Resume not acknowledged'; end if;
  end if;
  v_result:=jsonb_build_object('ok',true,'request_id',p_request_id,'student_id',s.id,
    'status',s.status,'resume_plan_id',p_resume_plan_id);
  insert into halaqati_student_lifecycle_private.status_receipts(request_id,actor_id,student_id,intent,result,previous_status)
    values(p_request_id,actor,s.id,v_intent,v_result,v_prior) on conflict(request_id) do nothing;
  if not found then raise exception using errcode='22023',message='Request id unavailable'; end if;
  return v_result;
end$$;
alter function halaqati_student_lifecycle_private.change_status(uuid,uuid,timestamptz,text,uuid,timestamptz) owner to halaqati_lifecycle_executor;
revoke create on schema halaqati_student_lifecycle_private from halaqati_lifecycle_executor;
revoke all on function halaqati_student_lifecycle_private.change_status(uuid,uuid,timestamptz,text,uuid,timestamptz) from public,anon,authenticated;
grant execute on function halaqati_student_lifecycle_private.change_status(uuid,uuid,timestamptz,text,uuid,timestamptz) to authenticated;
create or replace function public.rc_student_status_change_v1(
 p_request_id uuid,p_student_id uuid,p_expected_updated_at timestamptz,p_status text,
 p_resume_plan_id uuid default null,p_expected_plan_updated_at timestamptz default null
) returns jsonb language sql security invoker set search_path='' as $$
 select halaqati_student_lifecycle_private.change_status($1,$2,$3,$4,$5,$6)
$$;
revoke all on function public.rc_student_status_change_v1(uuid,uuid,timestamptz,text,uuid,timestamptz) from public,anon;
grant execute on function public.rc_student_status_change_v1(uuid,uuid,timestamptz,text,uuid,timestamptz) to authenticated;
notify pgrst, 'reload schema';
commit;
