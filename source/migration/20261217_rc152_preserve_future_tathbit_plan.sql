-- Halaqati RC: 2026-12-17 future-started tathbit plans
-- Source of truth: current production function body after the targeted hotfix.
-- A plan already scheduled for later this month must NOT be cloned back to the first day
-- of the month just because it has not started today.
-- Maintains existing role checks on public.rc152_roll_tathbit_months() and existing grants.
-- Production deployed 2026-12-17; migration records that deployed fix.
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
    select p.id,p.target_pages,
      halaqati_awards_private.covered_lines(p.student_id,coalesce(p.halaqa_id,st.halaqa_id),p.id,null,'tathbit',p.start_date,p.end_date) as pages,
      (select count(*) from public.recitation_entries e join public.sessions se on se.id=e.session_id
       where e.plan_id=p.id and se.status='closed' and se.session_date between p.start_date and p.end_date
       and e.activity_type::text in ('tathbit','review_far') and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')) as sessions
    from public.smart_plans p join public.students st on st.id=p.student_id
    where p.plan_type='tathbit' and p.frozen_at is null and p.end_date<current_date and p.status<>'archived'
      and coalesce(p.legacy,false)=false
  )
  update public.smart_plans p set status='completed',frozen_at=now(),
   frozen_summary=jsonb_build_object('completed_pages',d.pages,'target_pages',d.target_pages,
      'recitations',d.sessions,'percent',case when d.target_pages>0 and d.pages is not null then round(least(100,d.pages*100.0/d.target_pages),1) end,
      'frozen_on',current_date,'calculation','qcf_range_v1')
  from done d where d.id=p.id;
  get diagnostics v_frozen = row_count;

  for r in
    select distinct on (s.id) s.id as sid, s.halaqa_id as shalaqa, p.*
      from public.students s
      join public.smart_plans p on p.student_id = s.id and p.plan_type = 'tathbit' and p.legacy = false
     where s.track_code = 'tathbit' and coalesce(s.status::text, 'active') = 'active' and s.withdrawn_at is null
       and exists (select 1 from public.halaqas h where h.id=s.halaqa_id and coalesce(h.halaqa_type,'regular')='regular')
       and not exists (select 1 from public.smart_plans q
                        where q.student_id = s.id and q.plan_type = 'tathbit' and q.status <> 'archived'
                          and q.end_date >= current_date)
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
end $function$

