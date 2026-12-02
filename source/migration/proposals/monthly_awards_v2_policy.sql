-- REVIEW/STAGING ONLY. Additive v2 policy contract; no changes to rc46 or approved data.
begin;
create schema if not exists halaqati_awards_private;
revoke all on schema halaqati_awards_private from public,anon,authenticated;
create table halaqati_awards_private.policies(
 version bigint generated always as identity primary key,
 halaqa_id uuid references public.halaqas(id) on delete restrict,
 track text not null check(track in ('general_hifz','tathbit','program','improvement','attendance','behavior')),
 policy jsonb not null,
 created_by uuid not null,
 created_at timestamptz not null default clock_timestamp()
);
create index award_policy_scope_version on halaqati_awards_private.policies(halaqa_id,track,version desc);
alter table halaqati_awards_private.policies enable row level security;
revoke all on table halaqati_awards_private.policies from public,anon,authenticated;

create function halaqati_awards_private.admin_scope(p_halaqa uuid) returns boolean
language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved' and p.role::text='admin'
 and (p.is_platform_owner or (p_halaqa is not null and p.association_id is not null and exists(
 select 1 from public.halaqas h where h.id=p_halaqa and h.association_id=p.association_id))))
$$;

create function halaqati_awards_private.validate_policy(p_track text,p jsonb) returns void
language plpgsql immutable set search_path='' as $$
declare k text; v jsonb; total numeric:=0; n numeric; allowed text[];
begin
 allowed:=case p_track
 when 'general_hifz' then array['hifz','sard','attendance','behavior','quality','exam','education']
 when 'tathbit' then array['tathbit','attendance','behavior','quality','exam','education']
 when 'program' then array['attendance','behavior','quality','exam','education']
 when 'improvement' then array['improvement']
 when 'attendance' then array['attendance']
 when 'behavior' then array['behavior'] else null end;
 if allowed is null or jsonb_typeof(p) is distinct from 'object'
 or jsonb_typeof(p->'weights') is distinct from 'object'
 or jsonb_typeof(p->'minimums') is distinct from 'object'
 or exists(select 1 from jsonb_object_keys(p) q(key) where key not in ('weights','minimums','max_absences','winner_count','certificate_count'))
 then raise exception 'invalid policy shape' using errcode='22023'; end if;
 for k,v in select key,value from jsonb_each(p->'weights') loop
  if not(k=any(allowed)) or jsonb_typeof(v)<>'number' then raise exception 'invalid weight %',k using errcode='22023'; end if;
  n:=(v#>>'{}')::numeric;
  if n<0 or n>100 or n<>trunc(n) then raise exception 'invalid weight value %',k using errcode='22023'; end if;
  total:=total+n;
 end loop;
 if total<>100 then raise exception 'weights must sum to 100' using errcode='22023'; end if;
 for k,v in select key,value from jsonb_each(p->'minimums') loop
  if not(k=any(allowed)) or jsonb_typeof(v)<>'number' then raise exception 'invalid threshold %',k using errcode='22023'; end if;
  n:=(v#>>'{}')::numeric;
  if n<0 or n>100 then raise exception 'threshold outside 0..100' using errcode='22023'; end if;
 end loop;
 if p_track='general_hifz' and not ((p->'minimums') ?& array['hifz','sard']) or p_track='tathbit' and not ((p->'minimums') ? 'tathbit') then
  raise exception 'required plan thresholds absent' using errcode='22023'; end if;
 foreach k in array array['max_absences','winner_count','certificate_count'] loop
  if jsonb_typeof(p->k) is distinct from 'number' then raise exception 'invalid %',k using errcode='22023'; end if;
  n:=(p->>k)::numeric;
  if n<0 or n>1000 or n<>trunc(n) then raise exception 'invalid %',k using errcode='22023'; end if;
 end loop;
 if (p->>'winner_count')::numeric<1 or (p->>'certificate_count')::numeric>(p->>'winner_count')::numeric then raise exception 'invalid award count' using errcode='22023'; end if;
end $$;

-- Pure server grading. A missing value is not a zero; no implicit renormalization.
create function halaqati_awards_private.grade(p jsonb,m jsonb,absences integer) returns jsonb
language plpgsql immutable set search_path='' as $$
declare k text; v jsonb; w numeric; x numeric; minimum numeric; total numeric:=0;
 missing text[]:='{}'; unmet text[]:='{}'; breakdown jsonb:='{}';
begin
 for k in select key from jsonb_object_keys(p->'weights') q(key)
 union select key from jsonb_object_keys(p->'minimums') q(key) loop
  w:=coalesce((p->'weights'->>k)::numeric,0);
  minimum:=(p->'minimums'->>k)::numeric;
  if w=0 and minimum is null then continue; end if;
  v:=m->k;
  if jsonb_typeof(v) is distinct from 'number' then
   missing:=array_append(missing,k); breakdown:=breakdown||jsonb_build_object(k,jsonb_build_object('value',null,'weight',w,'points',null)); continue;
  end if;
  x:=(v#>>'{}')::numeric;
  if x<0 then missing:=array_append(missing,k); continue; end if;
  if minimum is not null and x<minimum then unmet:=array_append(unmet,k); end if;
  total:=total+w*least(x,100)/100;
  breakdown:=breakdown||jsonb_build_object(k,jsonb_build_object('value',x,'weight',w,'points',round(w*least(x,100)/100,2)));
 end loop;
 if absences is null then missing:=array_append(missing,'absences');
 elsif absences>(p->>'max_absences')::integer then unmet:=array_append(unmet,'absences'); end if;
 return jsonb_build_object('state',case when cardinality(unmet)>0 then 'ineligible' when cardinality(missing)>0 then 'incomplete' else 'eligible' end,
 'score',case when cardinality(missing)=0 then round(total,2) end,'missing',to_jsonb(missing),'unmet',to_jsonb(unmet),'breakdown',breakdown);
end $$;

create function halaqati_awards_private.policy_lookup(p_halaqa uuid,p_track text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare local_row halaqati_awards_private.policies%rowtype; global_row halaqati_awards_private.policies%rowtype;
begin
 if p_track not in ('general_hifz','tathbit','program','improvement','attendance','behavior') or p_track is null then raise exception 'invalid track' using errcode='22023'; end if;
 select * into local_row from halaqati_awards_private.policies where halaqa_id is not distinct from p_halaqa and track=p_track order by version desc limit 1;
 if found then return jsonb_build_object('source',case when p_halaqa is null then 'global' else 'halaqa' end,'policy',local_row.policy,'version',local_row.version,'local_version',local_row.version); end if;
 select * into global_row from halaqati_awards_private.policies where halaqa_id is null and track=p_track order by version desc limit 1;
 if found then return jsonb_build_object('source','global','policy',global_row.policy,'version',global_row.version,'local_version',null); end if;
 return jsonb_build_object('source','default','version',null,'local_version',null,'policy',case when p_track='general_hifz' then
 '{"weights":{"hifz":40,"sard":30,"attendance":10,"behavior":10,"quality":10},"minimums":{"hifz":90,"sard":100},"max_absences":2,"winner_count":3,"certificate_count":1}'::jsonb end);
end $$;

create function halaqati_awards_private.policy_for(p_halaqa uuid,p_track text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(p_halaqa) then raise exception 'not allowed' using errcode='42501'; end if;
 return halaqati_awards_private.policy_lookup(p_halaqa,p_track);
end $$;

create function halaqati_awards_private.save_policy(p_halaqa uuid,p_track text,p_policy jsonb,p_expected bigint) returns jsonb
language plpgsql security definer set search_path='' as $$
declare v bigint; previous bigint;
begin
 if not halaqati_awards_private.admin_scope(p_halaqa) then raise exception 'not allowed' using errcode='42501'; end if;
 if p_halaqa is not null and not exists(select 1 from public.halaqas where id=p_halaqa and active) then raise exception 'inactive or unknown halaqa' using errcode='22023'; end if;
 perform halaqati_awards_private.validate_policy(p_track,p_policy);
 perform pg_advisory_xact_lock(hashtextextended('awards-policy-v2:'||coalesce(p_halaqa::text,'global')||':'||p_track,0));
 select version into previous from halaqati_awards_private.policies where halaqa_id is not distinct from p_halaqa and track=p_track order by version desc limit 1;
 if previous is distinct from p_expected then raise exception 'policy changed; reload' using errcode='40001'; end if;
 insert into halaqati_awards_private.policies(halaqa_id,track,policy,created_by) values(p_halaqa,p_track,p_policy,auth.uid()) returning version into v;
 return jsonb_build_object('version',v,'local_version',v,'policy',p_policy,'source',case when p_halaqa is null then 'global' else 'halaqa' end);
end $$;
revoke all on all functions in schema halaqati_awards_private from public,anon,authenticated;
grant usage on schema halaqati_awards_private to authenticated;
grant execute on function halaqati_awards_private.policy_for(uuid,text),halaqati_awards_private.save_policy(uuid,text,jsonb,bigint) to authenticated;

create function public.rc_award_policy_v2(p_halaqa uuid,p_track text) returns jsonb
language sql stable security invoker set search_path='' as $$select halaqati_awards_private.policy_for(p_halaqa,p_track)$$;
create function public.rc_save_award_policy_v2(p_halaqa uuid,p_track text,p_policy jsonb,p_expected bigint) returns jsonb
language sql security invoker set search_path='' as $$select halaqati_awards_private.save_policy(p_halaqa,p_track,p_policy,p_expected)$$;
revoke all on function public.rc_award_policy_v2(uuid,text),public.rc_save_award_policy_v2(uuid,text,jsonb,bigint) from public,anon,authenticated;
grant execute on function public.rc_award_policy_v2(uuid,text),public.rc_save_award_policy_v2(uuid,text,jsonb,bigint) to authenticated;
commit;
