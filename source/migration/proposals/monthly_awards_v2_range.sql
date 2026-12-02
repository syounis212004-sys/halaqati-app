-- STAGING ONLY. Install generated QCF layout after the existing awards proposals.
-- The actual Android QCF asset supplies every ayah's page/line coordinates.
begin;
create function halaqati_awards_private.route_position(s integer,a integer,route text) returns integer
language sql immutable set search_path='' as $$
 select (case when route='reverse_surahs_forward_ayahs' then 200-s else s end)*1000+a
$$;
create function halaqati_awards_private.range_keys(a integer,b integer,route text) returns integer[]
language sql stable security definer set search_path='' as $$
 select coalesce(array_agg(distinct ((q.page-1)*15+l)),'{}'::integer[])
 from halaqati_awards_private.qcf_ayah_layout q cross join lateral generate_series(q.first_line,q.last_line) l
 where halaqati_awards_private.route_position(q.surah,q.ayah,route) between a and b
$$;
-- A passing recitation advances the frontier; a repeat inside it adds no pages.
-- Reverse surah order still traverses each surah's ayahs forwards.
create or replace function halaqati_awards_private.covered_lines(s uuid,h uuid,p uuid,f uuid,k text,lo date,hi date) returns numeric
language plpgsql stable security definer set search_path='' as $$
declare plan_json jsonb; phase_json jsonb; route text; cycle boolean; r record; rows jsonb:='[]'; v jsonb;
 first_pos integer; terminal_pos integer; base_pos integer; frontier integer; sp integer; ep integer;
 covered integer[]:='{}'; fresh integer[]; evaluation text; density numeric; accepted boolean;
begin
 select to_jsonb(x) into plan_json from public.smart_plans x where x.id=p;
 if plan_json is null then return null; end if;
 if f is not null then select to_jsonb(x) into phase_json from public.smart_plan_phases x where x.id=f; end if;
 route:=coalesce(nullif(phase_json->'settings'->>'route_direction',''),
  case when k='sard' then nullif(plan_json->'settings'->>'sard_route_direction','') end,
  nullif(plan_json->'settings'->>'route_direction',''),
  case when k='tathbit' then 'forward_surahs_forward_ayahs' else 'reverse_surahs_forward_ayahs' end);
 if route not in ('forward_surahs_forward_ayahs','reverse_surahs_forward_ayahs') then return null; end if;
 cycle:=k='tathbit' and (coalesce(plan_json->'settings'->>'tathbit_cycle_mode','')='continuous'
  or (coalesce(plan_json->'settings'->>'tathbit_cycle_mode','')='' and plan_json->'settings'->>'continuation_mode'='last_activity'
  and plan_json->>'range_end_surah' is null
  and coalesce(nullif(plan_json->'selected_surahs','null'::jsonb),'[]')='[]'::jsonb
  and coalesce(nullif(plan_json->'selected_juz','null'::jsonb),'[]')='[]'::jsonb
  and coalesce(nullif(plan_json->'selected_rubs','null'::jsonb),'[]')='[]'::jsonb));
 first_pos:=halaqati_awards_private.route_position(case when route='reverse_surahs_forward_ayahs' then 114 else 1 end,1,route);
 terminal_pos:=halaqati_awards_private.route_position(case when route='reverse_surahs_forward_ayahs' then 1 else 114 end,case when route='reverse_surahs_forward_ayahs' then 7 else 6 end,route);
 for r in select e.*,se.session_date from public.recitation_entries e join public.sessions se on se.id=e.session_id
 where e.student_id=s and se.halaqa_id=h and se.session_date between lo and least(hi,current_date)
 and se.status='closed' and (case k when 'hifz' then e.activity_type::text in ('new_hifz','hifz') when 'sard' then e.activity_type::text='sard' when 'tathbit' then e.activity_type::text in ('tathbit','review_far') else false end)
 order by se.session_date,e.created_at,e.id loop
  -- Reject conflicting tags; untagged legacy rows may be matched by the single
  -- effective phase/plan selected by the caller (same activity and period).
  if r.plan_id is not null and r.plan_id<>p or r.selection_data->>'smart_plan_id' is not null and r.selection_data->>'smart_plan_id'<>p::text then continue; end if;
  if f is not null and (r.phase_id is not null and r.phase_id<>f or r.selection_data->>'smart_plan_phase_id' is not null and r.selection_data->>'smart_plan_phase_id'<>f::text) then continue; end if;
  evaluation:=lower(coalesce(r.evaluation::text,''));
  if evaluation in ('','not_rated') and coalesce(r.pages_count,0)>0 then
   density:=(coalesce((to_jsonb(r)->>'mistakes')::numeric,0)+coalesce((to_jsonb(r)->>'prompts')::numeric,0)*0.25)/greatest(1,r.pages_count);
   evaluation:=case when 100-density*15>85 then 'excellent' when 100-density*15>=75 then 'very_good' when 100-density*15>=70 then 'good' else 'repeat' end;
  end if;
  if evaluation in ('repeat','weak','إعادة','ضعيف') then continue; end if;
  accepted:=evaluation in ('good','very_good','excellent') or coalesce((plan_json->>'quality_gate_enabled')::boolean,true)=false;
  if not accepted then return null; end if;
  if not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah=r.start_surah and ayah=r.start_ayah)
   or not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah=r.end_surah and ayah=r.end_ayah) then return null; end if;
  sp:=halaqati_awards_private.route_position(r.start_surah,r.start_ayah,route);
  ep:=halaqati_awards_private.route_position(r.end_surah,r.end_ayah,route);
  if ep<sp then return null; end if;
  if base_pos is null then base_pos:=sp; elsif not cycle then base_pos:=least(base_pos,sp); end if;
  rows:=rows||jsonb_build_array(jsonb_build_object('s',sp,'e',ep));
 end loop;
 if exists(select 1 from public.smart_plan_events e where e.student_id=s and e.plan_id=p and e.event_date between lo and hi and (f is null or e.phase_id=f or e.phase_id is null) and e.event_type in ('manual_credit','manual_debit')) then return null; end if;
 for v in select value from jsonb_array_elements(rows) loop
  sp:=(v->>'s')::int; ep:=(v->>'e')::int;
  if cycle and frontier=terminal_pos and sp=first_pos then
   fresh:=halaqati_awards_private.range_keys(first_pos,ep,route);
  elsif frontier is null or ep>frontier then
   fresh:=halaqati_awards_private.range_keys(coalesce(frontier,base_pos),ep,route);
  else continue; end if;
  select coalesce(array_agg(distinct x),'{}'::int[]) into covered from unnest(covered||fresh) x;
  frontier:=ep;
 end loop;
 return cardinality(covered)::numeric/15;
end $$;
revoke all on function halaqati_awards_private.route_position(integer,integer,text),halaqati_awards_private.range_keys(integer,integer,text),halaqati_awards_private.covered_lines(uuid,uuid,uuid,uuid,text,date,date) from public,anon,authenticated;
commit;
