-- REVIEW/STAGING ONLY; install after line evidence and legacy privacy proposals.
begin;
create table halaqati_awards_private.scheduler_config(
 singleton boolean primary key default true check(singleton),
 actor uuid not null references public.profiles(id),
 enabled boolean not null default false,
 first_month date not null
);
alter table halaqati_awards_private.scheduler_config enable row level security;
revoke all on table halaqati_awards_private.scheduler_config from public,anon,authenticated;
create function halaqati_awards_private.configure_scheduler(p_enabled boolean,p_first_month date) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 if p_enabled is null or p_first_month is null or p_first_month<>date_trunc('month',p_first_month)::date then raise exception 'invalid scheduler configuration' using errcode='22023'; end if;
 insert into halaqati_awards_private.scheduler_config values(true,auth.uid(),p_enabled,p_first_month)
 on conflict(singleton) do update set actor=excluded.actor,enabled=excluded.enabled,first_month=excluded.first_month;
 return jsonb_build_object('enabled',p_enabled,'first_month',p_first_month);
end $$;
create function halaqati_awards_private.scheduler_status() returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 return coalesce((select jsonb_build_object('enabled',enabled,'first_month',first_month) from halaqati_awards_private.scheduler_config where singleton),jsonb_build_object('enabled',false,'first_month',date_trunc('month',current_date)::date));
end $$;
-- No JWT impersonation: unexposed worker invokes a private core as the explicitly
-- configured, currently active owner. Never auto-approve or overwrite a draft.
create function halaqati_awards_private.compute_previous_month(p_day date) returns jsonb
language plpgsql security definer set search_path='' as $$
declare cfg halaqati_awards_private.scheduler_config%rowtype; m date; h record; t text; n int:=0; errors jsonb:='[]';
begin
 m:=(date_trunc('month',p_day)-interval '1 month')::date;
 select * into cfg from halaqati_awards_private.scheduler_config where singleton and enabled;
 if not found or m<cfg.first_month or p_day>current_date or not exists(select 1 from public.profiles where id=cfg.actor and active and not frozen and approval_status='approved' and role::text='admin' and is_platform_owner) then return jsonb_build_object('computed',0,'skipped',true); end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 if exists(select 1 from public.monthly_award_months where month=m and status='approved') then return jsonb_build_object('computed',0,'skipped',true); end if;
 for h in select id,coalesce(halaqa_type,'regular') kind from public.halaqas where active order by id loop
 foreach t in array (case when h.kind='regular' then array['general_hifz','tathbit','attendance','behavior','improvement'] else array['program','attendance','behavior','improvement'] end) loop
 if jsonb_typeof(halaqati_awards_private.policy_lookup(h.id,t)->'policy') is distinct from 'object' or exists(select 1 from halaqati_awards_private.runs where month=m and halaqa_id=h.id and track=t) then continue; end if;
 begin
 perform halaqati_awards_private.compute_core(m,h.id,t,null,null,cfg.actor);
 n:=n+1;
 exception when others then errors:=errors||jsonb_build_array(jsonb_build_object('halaqa_id',h.id,'track',t,'sqlstate',sqlstate));
 end;
 end loop;
 end loop;
 return jsonb_build_object('month',m,'computed',n,'errors',errors);
end $$;
revoke all on function halaqati_awards_private.configure_scheduler(boolean,date),halaqati_awards_private.scheduler_status(),halaqati_awards_private.compute_previous_month(date) from public,anon,authenticated;
grant execute on function halaqati_awards_private.configure_scheduler(boolean,date),halaqati_awards_private.scheduler_status() to authenticated;
create function public.rc_awards_v2_scheduler(p_enabled boolean default null,p_first_month date default null) returns jsonb
language plpgsql security invoker set search_path='' as $$
begin
 if p_enabled is null then return halaqati_awards_private.scheduler_status(); end if;
 return halaqati_awards_private.configure_scheduler(p_enabled,p_first_month);
end $$;
revoke all on function public.rc_awards_v2_scheduler(boolean,date) from public,anon,authenticated;
grant execute on function public.rc_awards_v2_scheduler(boolean,date) to authenticated;
-- Prevent the old automatic compute from competing with the opt-in v2 worker.
create or replace function public.rc46_cron_compute() returns jsonb
language plpgsql security definer set search_path='' as $$
declare m date:=date_trunc('month',current_date-interval '1 day')::date;
begin
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 if exists(select 1 from halaqati_awards_private.scheduler_config sc join public.profiles p on p.id=sc.actor
 where sc.singleton and sc.enabled and sc.first_month<=m and p.active and not p.frozen and p.approval_status='approved' and p.is_platform_owner and p.role::text='admin')
 or exists(select 1 from halaqati_awards_private.runs where month=m) or exists(select 1 from public.monthly_award_months where month=m and status='approved') then return jsonb_build_object('skipped',true,'month',m); end if;
 return public.rc46_compute_awards_legacy_internal(m);
end $$;
revoke all on function public.rc46_cron_compute() from public,anon,authenticated;
commit;
