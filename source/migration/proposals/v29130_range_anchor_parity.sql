-- Canonicalize only structured forward input with verifiable Quran line evidence.
create or replace function halaqati_awards_private.v29130_normalized_positions(
 s1 int,a1 int,s2 int,a2 int,route text,input_method text,selection jsonb
) returns int[] language plpgsql stable set search_path='' as $$
declare sp int; ep int; max_a int; fkeys int[]; stored int[]; item text; pg int; ln int;
 begin
 if route not in ('forward_surahs_forward_ayahs','reverse_surahs_forward_ayahs')
 or not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah=s1 and ayah=a1)
 or not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah=s2 and ayah=a2) then return null; end if;
 sp:=halaqati_awards_private.route_position(s1,a1,route);
 ep:=halaqati_awards_private.route_position(s2,a2,route);
 if ep>=sp then return array[sp,ep]; end if;
 if route<>'reverse_surahs_forward_ayahs' or s1>=s2
 or not coalesce((input_method='pages' and selection->>'quran_traversal_direction'='PAGE_ORDER_FORWARD')
 or (input_method='juz' and selection->>'quran_traversal_direction'='EXPLICIT_SEGMENTS'
 and selection->'quran_segments'=jsonb_build_array(format('%s:%s-%s:%s:ascending',s1,a1,s2,a2))),false)
 or jsonb_typeof(selection->'qcf_line_keys') is distinct from 'array' then return null; end if;
 stored:='{}';
 for item in select value from jsonb_array_elements_text(selection->'qcf_line_keys') loop
  if item !~ '^[0-9]{1,3}:[0-9]{1,2}$' then return null; end if;
  pg:=split_part(item,':',1)::int; ln:=split_part(item,':',2)::int;
  if pg not between 1 and 604 or ln not between 1 and 15 then return null; end if;
  stored:=array_append(stored,(pg-1)*15+ln);
 end loop;
 fkeys:=halaqati_awards_private.range_keys(
 halaqati_awards_private.route_position(s1,a1,'forward_surahs_forward_ayahs'),
 halaqati_awards_private.route_position(s2,a2,'forward_surahs_forward_ayahs'),'forward_surahs_forward_ayahs');
 if cardinality(fkeys)=0 or not (fkeys <@ stored)
 or (input_method='juz' and not (stored <@ fkeys)) then return null; end if;
 select max(ayah) into max_a from halaqati_awards_private.qcf_ayah_layout where surah=s1;
 return array[halaqati_awards_private.route_position(s2,1,route),
 halaqati_awards_private.route_position(s1,max_a,route)];
end $$;
revoke all on function halaqati_awards_private.v29130_normalized_positions(int,int,int,int,text,text,jsonb) from public,anon,authenticated;

-- REVIEW ONLY. Preserve existing signature, authorization and quality rules.
-- Use first accepted chronological anchor, not minimum later start.
CREATE OR REPLACE FUNCTION halaqati_awards_private.covered_lines(s uuid, h uuid, p uuid, f uuid, k text, lo date, hi date)
 RETURNS numeric
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare plan_json jsonb; phase_json jsonb; route text; cycle boolean; r record; rows jsonb:='[]'; v jsonb;
 first_pos integer; terminal_pos integer; base_pos integer; frontier integer; sp integer; ep integer;
 covered integer[]:='{}'; fresh integer[]; positions int[]; evaluation text; density numeric; accepted boolean;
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
  positions:=halaqati_awards_private.v29130_normalized_positions(r.start_surah,r.start_ayah,r.end_surah,r.end_ayah,route,r.input_method::text,r.selection_data);
  if positions is null then return null; end if;
  sp:=positions[1]; ep:=positions[2];
  if base_pos is null then base_pos:=sp; end if;
  rows:=rows||jsonb_build_array(jsonb_build_object('s',sp,'e',ep));
 end loop;
 if exists(select 1 from public.smart_plan_events e where e.student_id=s and e.plan_id=p and e.event_date between lo and hi and (f is null or e.phase_id=f or e.phase_id is null) and e.event_type in ('manual_credit','manual_debit')) then return null; end if;
 for v in select value from jsonb_array_elements(rows) loop
  sp:=(v->>'s')::int; ep:=(v->>'e')::int;
  if not cycle and ep<base_pos then continue; end if;
  if cycle and frontier=terminal_pos and sp=first_pos then
   fresh:=halaqati_awards_private.range_keys(first_pos,ep,route);
  elsif frontier is null or ep>frontier then
   fresh:=halaqati_awards_private.range_keys(coalesce(frontier,base_pos),ep,route);
  else continue; end if;
  select coalesce(array_agg(distinct x),'{}'::int[]) into covered from unnest(covered||fresh) x;
  frontier:=ep;
 end loop;
 return cardinality(covered)::numeric/15;
end $function$;
