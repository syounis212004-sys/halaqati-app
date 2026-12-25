-- Phase 3 / SQL-S01. Proposal: review against staging before production deployment.
-- Based on the read-only live definition retrieved 2026-12-01.
-- Preserve function signature, owner, grants, security context and existing freeze logic.
-- Repair only empty active current-month continuation plans; never rewrite recitations or frozen months.
begin;
select pg_advisory_xact_lock(hashtext('halaqati:rc152_roll_tathbit_months_core'));

CREATE OR REPLACE FUNCTION public.rc152_roll_tathbit_months_core()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_frozen int := 0; v_created int := 0;
  v_month_start date := date_trunc('month', current_date)::date;
  v_month_end date := (date_trunc('month', current_date) + interval '1 month - 1 day')::date;
  r record;
  v_anchor record;
  v_next jsonb;
  v_route text;
  v_continuous boolean;
begin
  perform pg_advisory_xact_lock(hashtext('halaqati:rc152_roll_tathbit_months_core'));
  -- RC43: an auto-extended plan of an earlier month never blocks the new month: it ends on the last day of its own month,
  -- so the freeze below closes it with the pages the student actually did and the new month's plan is created.
  update public.smart_plans p
     set end_date = (p.period_month + interval '1 month - 1 day')::date, updated_at = now()
   where p.plan_type = 'tathbit' and p.frozen_at is null and p.status <> 'archived' and coalesce(p.legacy, false) = false
     and p.period_month is not null and p.period_month < v_month_start and p.end_date >= v_month_start;

  with done as (
    select p.id, p.target_pages,
           coalesce(sum(e.pages_count) filter (
             where e.activity_type::text in ('tathbit','review_far')
               and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
           ), 0) as pages,
           count(e.id) filter (
             where e.activity_type::text in ('tathbit','review_far')
               and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
           ) as sessions
      from public.smart_plans p
      left join public.recitation_entries e on e.plan_id = p.id
     where p.plan_type = 'tathbit' and p.frozen_at is null and p.end_date < current_date and p.status <> 'archived'
     group by p.id, p.target_pages
  )
  update public.smart_plans p
     set status = 'completed', frozen_at = now(),
         frozen_summary = jsonb_build_object(
           'completed_pages', d.pages, 'target_pages', d.target_pages, 'recitations', d.sessions,
           'percent', case when d.target_pages > 0 then round(least(100, d.pages * 100.0 / d.target_pages), 1) else 0 end,
           'frozen_on', current_date)
    from done d where d.id = p.id;
  get diagnostics v_frozen = row_count;

  for r in
    select distinct on (s.id) s.id as sid, s.halaqa_id as shalaqa, p.*
      from public.students s
      join public.smart_plans p on p.student_id = s.id and p.plan_type = 'tathbit' and p.legacy = false
     where s.track_code = 'tathbit' and coalesce(s.status::text, 'active') = 'active' and s.withdrawn_at is null
       and exists (select 1 from public.halaqas h where h.id=s.halaqa_id and coalesce(h.halaqa_type,'regular')='regular')
       and not exists (select 1 from public.smart_plans q
                        where q.student_id = s.id and q.plan_type = 'tathbit' and q.status <> 'archived'
                          and current_date between q.start_date and q.end_date)
     order by s.id, p.end_date desc
  loop
    select e.end_surah, e.end_ayah
      into v_anchor
      from public.recitation_entries e
      join public.sessions se on se.id = e.session_id and se.status <> 'cancelled'
     where e.student_id = r.sid
       and se.halaqa_id = r.shalaqa
       and se.session_date < v_month_start
       and e.activity_type::text in ('tathbit','review_far')
       and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
       and e.end_surah is not null and e.end_ayah is not null
     order by se.session_date desc, e.created_at desc
     limit 1;

    v_route := coalesce(nullif(r.settings->>'route_direction',''), 'forward_surahs_forward_ayahs');
    v_continuous := coalesce(r.settings->>'tathbit_cycle_mode' = 'continuous', false)
      or (coalesce(r.settings->>'tathbit_cycle_mode', '') = ''
          and r.settings->>'continuation_mode' = 'last_activity'
          and r.range_end_surah is null
          and coalesce(to_jsonb(r.selected_surahs), '[]'::jsonb) = '[]'::jsonb
          and coalesce(to_jsonb(r.selected_juz), '[]'::jsonb) = '[]'::jsonb
          and coalesce(to_jsonb(r.selected_rubs), '[]'::jsonb) = '[]'::jsonb);
    v_next := case when v_anchor.end_surah is not null then public.rc171_next_quran_location(v_anchor.end_surah, v_anchor.end_ayah, v_route) else null end;
    if v_anchor.end_surah is not null and v_next is null then
      if v_continuous and v_route = 'forward_surahs_forward_ayahs' and v_anchor.end_surah = 114 and v_anchor.end_ayah = 6 then
        v_next := jsonb_build_object('surah', 1, 'ayah', 1);
      elsif v_continuous and v_route = 'reverse_surahs_forward_ayahs' and v_anchor.end_surah = 1 and v_anchor.end_ayah = 7 then
        v_next := jsonb_build_object('surah', 114, 'ayah', 1);
      else
        -- A finite/invalid terminal is not permission to restore an old range.
        continue;
      end if;
    end if;

    insert into public.smart_plans (scope_type, halaqa_id, student_id, plan_type, review_tier, title, goal_unit,
      target_units, target_pages, start_date, end_date, schedule_weekdays, catch_up_weekday, max_daily_multiplier,
      auto_extend, quality_gate_enabled, minimum_evaluation, range_start_page, range_end_page, range_start_surah,
      range_start_ayah, range_end_surah, range_end_ayah, selected_surahs, selected_juz, selected_rubs,
      near_revision_pages, far_revision_pages, milestone_mode, milestone_requires_approval, delay_alert_days,
      home_prep_push, status, note, settings, created_by, period_month)
    values ('student', r.shalaqa, r.sid, 'tathbit', 'none',
      'خطة تثبيت ' || to_char(v_month_start, 'YYYY-MM'), r.goal_unit, r.target_units, r.target_pages,
      v_month_start, v_month_end, r.schedule_weekdays, r.catch_up_weekday, r.max_daily_multiplier,
      false, r.quality_gate_enabled, r.minimum_evaluation,
      case when v_next is null then r.range_start_page else null end,
      case when v_next is null then r.range_end_page else null end,
      coalesce((v_next->>'surah')::smallint, r.range_start_surah),
      coalesce((v_next->>'ayah')::smallint, r.range_start_ayah),
      case when v_next is null then r.range_end_surah else null end,
      case when v_next is null then r.range_end_ayah else null end,
      r.selected_surahs, r.selected_juz, r.selected_rubs,
      r.near_revision_pages, r.far_revision_pages, r.milestone_mode, r.milestone_requires_approval, r.delay_alert_days,
      r.home_prep_push, 'active', r.note,
      (r.settings - 'memorization_line_keys') || case when v_continuous then jsonb_build_object('tathbit_cycle_mode','continuous') else '{}'::jsonb end || jsonb_build_object(
        'rolled_from', r.id,
        'continuation_mode', 'last_activity',
        'continuation_anchor_surah', v_anchor.end_surah,
        'continuation_anchor_ayah', v_anchor.end_ayah
      ),
      r.created_by, v_month_start);
    v_created := v_created + 1;
  end loop;
  return jsonb_build_object('frozen', v_frozen, 'created', v_created);
end $function$;

with candidates as (
  select p.id,
    case when p.settings->>'route_direction' = 'reverse_surahs_forward_ayahs' then 114 else 1 end as next_surah
  from public.smart_plans p
  where p.plan_type = 'tathbit' and p.status = 'active'
    and coalesce(p.legacy,false) = false and p.frozen_at is null
    and p.period_month = date_trunc('month',current_date)::date
    and p.settings->>'continuation_mode' = 'last_activity'
    and coalesce(p.settings->>'tathbit_cycle_mode','') in ('','continuous')
    and p.range_end_surah is null
    and coalesce(to_jsonb(p.selected_surahs),'[]'::jsonb) = '[]'::jsonb
    and coalesce(to_jsonb(p.selected_juz),'[]'::jsonb) = '[]'::jsonb
    and coalesce(to_jsonb(p.selected_rubs),'[]'::jsonb) = '[]'::jsonb
    and ((coalesce(p.settings->>'route_direction','forward_surahs_forward_ayahs') = 'forward_surahs_forward_ayahs'
          and p.settings->>'continuation_anchor_surah' = '114' and p.settings->>'continuation_anchor_ayah' = '6')
       or (p.settings->>'route_direction' = 'reverse_surahs_forward_ayahs'
          and p.settings->>'continuation_anchor_surah' = '1' and p.settings->>'continuation_anchor_ayah' = '7'))
    and not exists (select 1 from public.recitation_entries e where e.plan_id = p.id)
    and not exists (
      select 1 from public.recitation_entries e join public.sessions se on se.id = e.session_id
      where e.student_id = p.student_id and se.halaqa_id = p.halaqa_id
        and se.session_date >= p.period_month
        and e.activity_type::text in ('tathbit','review_far'))
)
update public.smart_plans p
set range_start_surah = c.next_surah, range_start_ayah = 1,
    range_start_page = null, range_end_page = null, range_end_surah = null, range_end_ayah = null,
    settings = (p.settings - 'memorization_line_keys') || jsonb_build_object('tathbit_cycle_mode','continuous'),
    updated_at = now()
from candidates c
where p.id = c.id
  and (p.range_start_surah is distinct from c.next_surah or p.range_start_ayah is distinct from 1
    or p.range_start_page is not null or p.range_end_page is not null
    or p.settings->>'tathbit_cycle_mode' is distinct from 'continuous');

commit;
