-- REVIEW ONLY: guard primitives for a separate-month identity rollout.
-- Install only after recovery, caller migration, and staging validation.
-- The legacy monthly rollover RPC must be migrated first: reusing a plan
-- across a month will then fail closed rather than silently corrupt history.
create or replace function halaqati_awards_private.v29130_month_identity_guard()
returns trigger language plpgsql set search_path='' as $$
begin
 if new.scope_type='student' and new.student_id is not null
 and not coalesce(new.legacy,false) and new.plan_type='hifz'
 and new.period_month is not null then
  if new.period_month<>date_trunc('month',new.start_date)::date
     or new.end_date<new.start_date then
   raise exception 'month and plan dates disagree' using errcode='23514';
  end if;
  if tg_op='UPDATE' then
   if date_trunc('month',old.start_date)::date<>date_trunc('month',new.start_date)::date then
    raise exception 'new month requires new plan identity' using errcode='23514';
   end if;
   if old.period_month is not null and old.period_month<>date_trunc('month',old.start_date)::date
      and new.period_month is distinct from old.period_month
      and not exists(select 1 from public.smart_plan_month_archives ar
       where ar.student_id=old.student_id and ar.halaqa_id=old.halaqa_id
       and ar.source_plan_id=old.id and ar.period_month=old.period_month
       and ar.snapshot->>'verification'='v29130_verified') then
    raise exception 'historical month must be verified before date repair' using errcode='23514';
   end if;
  end if;
 end if;
 return new;
end $$;
revoke all on function halaqati_awards_private.v29130_month_identity_guard() from public;
drop trigger if exists zz_v29130_month_identity on public.smart_plans;
create trigger zz_v29130_month_identity before insert or update of period_month,start_date,end_date on public.smart_plans
for each row execute function halaqati_awards_private.v29130_month_identity_guard();

-- Serialize competing inserts at the database level, including older clients.
-- Restrict to explicit monthly regular plans; ad-hoc and other tracks are unchanged.
create unique index if not exists v29130_one_live_monthly_hifz_idx
 on public.smart_plans(student_id,halaqa_id,period_month)
 where scope_type='student' and plan_type='hifz' and not coalesce(legacy,false)
 and period_month is not null and status in ('active','paused');

-- Verified snapshots must not be overwritten by legacy ON CONFLICT updates.
create or replace function halaqati_awards_private.v29130_frozen_archive_guard()
returns trigger language plpgsql set search_path='' as $$
begin
 if old.snapshot->>'verification'='v29130_verified' then
  return old;
 end if;
 return new;
end $$;
revoke all on function halaqati_awards_private.v29130_frozen_archive_guard() from public;
drop trigger if exists zz_v29130_frozen_archive on public.smart_plan_month_archives;
create trigger zz_v29130_frozen_archive before update on public.smart_plan_month_archives
for each row execute function halaqati_awards_private.v29130_frozen_archive_guard();

-- Private helper for the awards engine. No default 0 for ambiguous archives.
-- Only verified snapshots may be read by the final integration; candidate
-- recovery rows intentionally have a different verification tag.
create or replace function halaqati_awards_private.v29130_archive_percent(s uuid,h uuid,m date,k text)
returns numeric language sql stable set search_path='' as $$
 with candidates as (
  select case when k='sard' then sard_target_pages else target_pages end target,
         case when k='sard' then sard_done_pages else done_pages end done
  from public.smart_plan_month_archives
  where student_id=s and halaqa_id=h and period_month=m
   and snapshot->>'verification'='v29130_verified'
   and ((k in ('hifz','sard') and plan_type='hifz') or (k='tathbit' and plan_type='tathbit'))
 )
 select case when count(*)=1 and min(target)>0 and min(done)>=0 then min(done)*100/min(target) end
 from candidates
$$;
revoke all on function halaqati_awards_private.v29130_archive_percent(uuid,uuid,date,text) from public;
