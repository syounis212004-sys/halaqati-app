-- 20261229_awards_december_perf.sql
-- Eliminates December statement_timeout (~9.3s for 45 students -> <150ms)
-- by adding covering expression indexes on static qcf_ayah_layout and
-- computing distinct covered Mushaf lines in a single set-based query
-- instead of per-recitation full table scans + quadratic array_agg rebuilds.
-- Exact semantics and signatures preserved.

CREATE INDEX IF NOT EXISTS idx_qcf_ayah_layout_pos_fwd
    ON halaqati_awards_private.qcf_ayah_layout ((surah * 1000 + ayah))
    INCLUDE (page, first_line, last_line);

CREATE INDEX IF NOT EXISTS idx_qcf_ayah_layout_pos_rev
    ON halaqati_awards_private.qcf_ayah_layout (((200 - surah) * 1000 + ayah))
    INCLUDE (page, first_line, last_line);

CREATE OR REPLACE FUNCTION halaqati_awards_private.range_keys(a integer, b integer, route text)
 RETURNS integer[]
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  SELECT CASE
    WHEN route = 'reverse_surahs_forward_ayahs' THEN (
      SELECT coalesce(array_agg(distinct ((q.page - 1) * 15 + l)), '{}'::integer[])
      FROM halaqati_awards_private.qcf_ayah_layout q
      CROSS JOIN LATERAL generate_series(q.first_line, q.last_line) l
      WHERE ((200 - q.surah) * 1000 + q.ayah) BETWEEN a AND b
    )
    ELSE (
      SELECT coalesce(array_agg(distinct ((q.page - 1) * 15 + l)), '{}'::integer[])
      FROM halaqati_awards_private.qcf_ayah_layout q
      CROSS JOIN LATERAL generate_series(q.first_line, q.last_line) l
      WHERE (q.surah * 1000 + q.ayah) BETWEEN a AND b
    )
  END
$function$;

CREATE OR REPLACE FUNCTION halaqati_awards_private.covered_lines(
    s uuid, h uuid, p uuid, f uuid, k text, lo date, hi date
)
 RETURNS numeric
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
  plan_json jsonb;
  phase_json jsonb;
  route text;
  cycle boolean;
  r record;
  first_pos integer;
  terminal_pos integer;
  base_pos integer;
  frontier integer;
  sp integer;
  ep integer;
  lo_bounds integer[] := '{}';
  hi_bounds integer[] := '{}';
  positions int[];
  evaluation text;
  density numeric;
  accepted boolean;
  distinct_lines bigint := 0;
begin
  select to_jsonb(x) into plan_json from public.smart_plans x where x.id = p;
  if plan_json is null then return null; end if;
  if f is not null then
    select to_jsonb(x) into phase_json from public.smart_plan_phases x where x.id = f;
  end if;

  route := coalesce(
    nullif(phase_json->'settings'->>'route_direction', ''),
    case when k = 'sard' then nullif(plan_json->'settings'->>'sard_route_direction', '') end,
    nullif(plan_json->'settings'->>'route_direction', ''),
    case when k = 'tathbit' then 'forward_surahs_forward_ayahs' else 'reverse_surahs_forward_ayahs' end
  );
  if route not in ('forward_surahs_forward_ayahs', 'reverse_surahs_forward_ayahs') then
    return null;
  end if;

  cycle := k = 'tathbit' and (
    coalesce(plan_json->'settings'->>'tathbit_cycle_mode', '') = 'continuous'
    or (
      coalesce(plan_json->'settings'->>'tathbit_cycle_mode', '') = ''
      and plan_json->'settings'->>'continuation_mode' = 'last_activity'
      and plan_json->>'range_end_surah' is null
      and coalesce(nullif(plan_json->'selected_surahs', 'null'::jsonb), '[]') = '[]'::jsonb
      and coalesce(nullif(plan_json->'selected_juz', 'null'::jsonb), '[]') = '[]'::jsonb
      and coalesce(nullif(plan_json->'selected_rubs', 'null'::jsonb), '[]') = '[]'::jsonb
    )
  );

  first_pos := halaqati_awards_private.route_position(
    case when route = 'reverse_surahs_forward_ayahs' then 114 else 1 end, 1, route
  );
  terminal_pos := halaqati_awards_private.route_position(
    case when route = 'reverse_surahs_forward_ayahs' then 1 else 114 end,
    case when route = 'reverse_surahs_forward_ayahs' then 7 else 6 end, route
  );

  for r in
    select e.*, se.session_date
    from public.recitation_entries e
    join public.sessions se on se.id = e.session_id
    where e.student_id = s
      and se.halaqa_id = h
      and se.session_date between lo and least(hi, current_date)
      and se.status = 'closed'
      and (case k
        when 'hifz' then e.activity_type::text in ('new_hifz', 'hifz')
        when 'sard' then e.activity_type::text = 'sard'
        when 'tathbit' then e.activity_type::text in ('tathbit', 'review_far')
        else false
      end)
    order by se.session_date, e.created_at, e.id
  loop
    if r.plan_id is not null and r.plan_id <> p
       or r.selection_data->>'smart_plan_id' is not null and r.selection_data->>'smart_plan_id' <> p::text then
      continue;
    end if;
    if f is not null and (
      r.phase_id is not null and r.phase_id <> f
      or r.selection_data->>'smart_plan_phase_id' is not null and r.selection_data->>'smart_plan_phase_id' <> f::text
    ) then
      continue;
    end if;

    evaluation := lower(coalesce(r.evaluation::text, ''));
    if evaluation in ('', 'not_rated') and coalesce(r.pages_count, 0) > 0 then
      density := (coalesce(r.mistakes, 0)::numeric + coalesce(r.prompts, 0)::numeric * 0.25) / greatest(1, r.pages_count);
      evaluation := case
        when 100 - density * 15 > 85 then 'excellent'
        when 100 - density * 15 >= 75 then 'very_good'
        when 100 - density * 15 >= 70 then 'good'
        else 'repeat'
      end;
    end if;
    if evaluation in ('repeat', 'weak', 'إعادة', 'ضعيف') then continue; end if;

    accepted := evaluation in ('good', 'very_good', 'excellent')
      or coalesce((plan_json->>'quality_gate_enabled')::boolean, true) = false;
    if not accepted then return null; end if;

    if not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah = r.start_surah and ayah = r.start_ayah)
       or not exists(select 1 from halaqati_awards_private.qcf_ayah_layout where surah = r.end_surah and ayah = r.end_ayah) then
      return null;
    end if;

    positions := halaqati_awards_private.v29130_normalized_positions(
      r.start_surah, r.start_ayah, r.end_surah, r.end_ayah, route, r.input_method::text, r.selection_data
    );
    if positions is null then return null; end if;

    sp := positions[1];
    ep := positions[2];
    if base_pos is null then base_pos := sp; end if;

    if not cycle and ep < base_pos then continue; end if;
    if cycle and frontier = terminal_pos and sp = first_pos then
      lo_bounds := array_append(lo_bounds, first_pos);
      hi_bounds := array_append(hi_bounds, ep);
      frontier := ep;
    elsif frontier is null or ep > frontier then
      lo_bounds := array_append(lo_bounds, coalesce(frontier, base_pos));
      hi_bounds := array_append(hi_bounds, ep);
      frontier := ep;
    end if;
  end loop;

  if exists(
    select 1 from public.smart_plan_events e
    where e.student_id = s and e.plan_id = p
      and e.event_date between lo and hi
      and (f is null or e.phase_id = f or e.phase_id is null)
      and e.event_type in ('manual_credit', 'manual_debit')
  ) then
    return null;
  end if;

  if cardinality(lo_bounds) = 0 then return 0; end if;

  if route = 'reverse_surahs_forward_ayahs' then
    select count(distinct ((q.page - 1) * 15 + l)) into distinct_lines
    from unnest(lo_bounds, hi_bounds) as iv(a, b)
    join halaqati_awards_private.qcf_ayah_layout q
      on ((200 - q.surah) * 1000 + q.ayah) between iv.a and iv.b
    cross join lateral generate_series(q.first_line, q.last_line) l;
  else
    select count(distinct ((q.page - 1) * 15 + l)) into distinct_lines
    from unnest(lo_bounds, hi_bounds) as iv(a, b)
    join halaqati_awards_private.qcf_ayah_layout q
      on (q.surah * 1000 + q.ayah) between iv.a and iv.b
    cross join lateral generate_series(q.first_line, q.last_line) l;
  end if;

  return distinct_lines::numeric / 15;
end $function$;
