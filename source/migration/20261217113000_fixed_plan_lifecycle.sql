-- Fixed-duration plan lifecycle. Validate in staging before production rollout.
-- No plan, recitation, historical alert, grant, or cache is rewritten by installation.
-- Positive generated provenance plus exact original calendar boundaries is required.
-- A duration edit or unknown provenance is treated as owner-managed, not normalized.
BEGIN;
CREATE SCHEMA IF NOT EXISTS halaqati_plan_private;
REVOKE ALL ON SCHEMA halaqati_plan_private FROM public,anon,authenticated;

CREATE OR REPLACE FUNCTION halaqati_plan_private.is_generated_month(
  p_type text, p_settings jsonb, p_period date, p_start date, p_end date
) RETURNS boolean LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
 SELECT coalesce(
  p_period = date_trunc('month',p_period::timestamp)::date
  AND p_start = p_period AND p_end = (p_period + interval '1 month - 1 day')::date
  AND CASE
    WHEN p_settings->>'plan_calendar_mode' = 'fixed_duration' THEN false
    WHEN p_settings->>'plan_calendar_mode' = 'generated_month' THEN true
    WHEN p_type = 'tathbit' THEN nullif(p_settings->>'rolled_from','') IS NOT NULL
    WHEN p_type = 'hifz' THEN p_settings->>'rc182_monthly_generated'='true'
      AND p_settings->>'rc182_target_source' IN ('default_25','previous_student_effective_plan')
    ELSE false END,false);
$$;
REVOKE ALL ON FUNCTION halaqati_plan_private.is_generated_month(text,jsonb,date,date,date) FROM public,anon,authenticated;

-- Older apps can PATCH phases directly while leaving server provenance on the
-- parent. Do not normalize a generated plan whose stored phase contract differs.
CREATE OR REPLACE FUNCTION halaqati_plan_private.has_custom_hifz_phase(p_plan uuid, p_period date)
RETURNS boolean LANGUAGE sql STABLE SET search_path=pg_catalog,public AS $$
 SELECT EXISTS (
   SELECT 1 FROM public.smart_plan_phases ph
    WHERE ph.plan_id=p_plan AND ph.status<>'archived'
      AND CASE ph.phase_type
      WHEN 'hifz' THEN ph.phase_order IS DISTINCT FROM 1 OR ph.start_date IS DISTINCT FROM p_period
        OR ph.end_date IS DISTINCT FROM (p_period+21)
      WHEN 'sard' THEN ph.phase_order IS DISTINCT FROM 2 OR ph.start_date IS DISTINCT FROM (p_period+22)
        OR ph.end_date IS DISTINCT FROM (p_period+interval '1 month - 1 day')::date
        OR ph.target_pages IS DISTINCT FROM 25::numeric OR ph.schedule_weekdays IS DISTINCT FROM array[5]::smallint[]
      ELSE true END
 );
$$;
REVOKE ALL ON FUNCTION halaqati_plan_private.has_custom_hifz_phase(uuid,date) FROM public,anon,authenticated;

CREATE OR REPLACE FUNCTION public.rc152_roll_tathbit_months_core()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_frozen int := 0; v_created int := 0;
  v_today date := (now() at time zone 'Asia/Gaza')::date;
  v_month_start date := date_trunc('month',v_today)::date;
  v_month_end date := (date_trunc('month',v_today) + interval '1 month - 1 day')::date;
  r record;
  v_anchor record;
  v_next jsonb;
  v_route text;
  v_continuous boolean;
begin
  perform pg_advisory_xact_lock(hashtext('halaqati:rc152_roll_tathbit_months_core'));
  -- Never shorten a stored plan. Generated months already end at their month boundary.
  with done as (
    select p.id,p.target_pages,
      halaqati_awards_private.covered_lines(p.student_id,coalesce(p.halaqa_id,st.halaqa_id),p.id,null,'tathbit',p.start_date,p.end_date) as pages,
      (select count(*) from public.recitation_entries e join public.sessions se on se.id=e.session_id
       where e.plan_id=p.id and se.status='closed' and se.session_date between p.start_date and p.end_date
       and e.activity_type::text in ('tathbit','review_far') and lower(coalesce(e.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')) as sessions
    from public.smart_plans p join public.students st on st.id=p.student_id
    where p.plan_type='tathbit' and p.frozen_at is null and p.end_date<v_today and p.status in ('active','completed')
      and coalesce(p.legacy,false)=false
      and (auth.uid() is null or public.rc182_can_manage_halaqa(coalesce(p.halaqa_id,st.halaqa_id)))
  )
  update public.smart_plans p set status='completed',frozen_at=now(),
   frozen_summary=jsonb_build_object('completed_pages',d.pages,'target_pages',d.target_pages,
      'recitations',d.sessions,'percent',case when d.target_pages>0 and d.pages is not null then round(least(100,d.pages*100.0/d.target_pages),1) end,
      'frozen_on',v_today,'calculation','qcf_range_v1')
  from done d where d.id=p.id;
  get diagnostics v_frozen = row_count;

  for r in
    select latest.*
      from (
        select distinct on (s.id) s.id as sid,s.halaqa_id as shalaqa,p.*
        from public.students s
        join public.smart_plans p on p.student_id=s.id and p.scope_type='student'
          and p.plan_type='tathbit' and coalesce(p.legacy,false)=false
          and (p.halaqa_id is null or p.halaqa_id=s.halaqa_id)
        where s.track_code='tathbit' and coalesce(s.status::text,'active')='active'
          and s.withdrawn_at is null and p.end_date<v_today
          and (auth.uid() is null or public.rc182_can_manage_halaqa(s.halaqa_id))
          and exists (select 1 from public.halaqas h where h.id=s.halaqa_id and coalesce(h.halaqa_type,'regular')='regular')
          and not exists (
            select 1 from public.smart_plans q
            where q.student_id=s.id and q.scope_type='student' and q.plan_type='tathbit'
              and coalesce(q.legacy,false)=false and q.status<>'archived'
              and (q.halaqa_id is null or q.halaqa_id=s.halaqa_id)
              and q.end_date>=v_today
          )
        order by s.id,p.end_date desc,p.updated_at desc,p.id
      ) latest
      where latest.status in ('active','completed')
        and (
          halaqati_plan_private.is_generated_month(latest.plan_type::text,latest.settings,latest.period_month,latest.start_date,latest.end_date)
          or (latest.settings->>'tathbit_cycle_mode'='continuous'
              and coalesce(latest.settings->>'plan_calendar_mode','')<>'fixed_duration'
              and latest.start_date=latest.period_month
              and latest.end_date=(latest.period_month+interval '1 month - 1 day')::date)
        )
  loop
    select e.end_surah, e.end_ayah
      into v_anchor
      from public.recitation_entries e
      join public.sessions se on se.id = e.session_id and se.status = 'closed'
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
      (coalesce(r.settings,'{}'::jsonb) - 'memorization_line_keys') || case when v_continuous then jsonb_build_object('tathbit_cycle_mode','continuous') else '{}'::jsonb end || jsonb_build_object(
        'rolled_from', r.id,
        'plan_calendar_mode', 'generated_month',
        'continuation_mode', 'last_activity',
        'continuation_anchor_surah', v_anchor.end_surah,
        'continuation_anchor_ayah', v_anchor.end_ayah
      ),
      r.created_by, v_month_start);
    v_created := v_created + 1;
  end loop;
  return jsonb_build_object('frozen', v_frozen, 'created', v_created);
end $function$;

CREATE OR REPLACE FUNCTION public.rc182_start_month(p_month_start date DEFAULT (date_trunc('month'::text, (CURRENT_DATE)::timestamp with time zone))::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  st record;
  oldp public.smart_plans%rowtype;
  curp public.smart_plans%rowtype;
  v_month_start date := date_trunc('month',p_month_start)::date;
  v_month_end date := (date_trunc('month',p_month_start)+interval '1 month - 1 day')::date;
  v_hifz_end date;
  v_sard_start date;
  v_hifz_target numeric;
  v_plan_id uuid;
  v_hifz_phase_id uuid;
  v_sard_phase_id uuid;
  v_created integer := 0;
  v_normalized integer := 0;
  v_missing integer := 0;
  v_rebound integer := 0;
  v_title text;
  v_schedule smallint[];
  rec record;
begin
  if auth.uid() is null then raise exception 'authentication required'; end if;
  if not public.is_admin()
     and not exists(select 1 from public.halaqa_teachers ht where ht.teacher_id=auth.uid())
     and not exists(select 1 from public.halaqa_supervisors hs where hs.supervisor_id=auth.uid()) then
    raise exception 'monthly plan management denied';
  end if;

  perform pg_advisory_xact_lock(hashtext('halaqati:monthly_hifz_lifecycle'));
  v_hifz_end := least(v_month_end, v_month_start + 21);
  v_sard_start := least(v_month_end, v_month_start + 22);
  perform public.rc18_archive_finished_plans(least(v_month_start,(now() at time zone 'Asia/Gaza')::date));

  for st in
    select s.* from public.students s
     where s.status='active'
       and s.track_code<>'tathbit' and s.withdrawn_at is null
       and s.halaqa_id is not null
       and public.rc182_can_manage_halaqa(s.halaqa_id)
       and exists (select 1 from public.halaqas h where h.id=s.halaqa_id and coalesce(h.halaqa_type,'regular')='regular')
     order by s.halaqa_id,s.full_name
  loop
    v_plan_id := null; v_hifz_phase_id := null; v_sard_phase_id := null;
    v_hifz_target := null; v_title := null; v_schedule := null;

    -- Retain any effective plan; a group plan is not permission to create an overlapping individualized default.
    select sp.* into curp
      from public.smart_plans sp
     where coalesce(sp.legacy,false)=false and sp.plan_type<>'tathbit'
       and sp.halaqa_id=st.halaqa_id and sp.status<>'archived'
       and sp.start_date<=v_month_end and sp.end_date>=v_month_start
       and (sp.student_id=st.id
            or (sp.scope_type='category' and sp.category_id=st.category_id)
            or sp.scope_type='halaqa')
     order by (sp.student_id=st.id) desc nulls last,sp.start_date desc,sp.id limit 1;
    if curp.id is not null then continue; end if;

    select sp.* into oldp
      from public.smart_plans sp
     where coalesce(sp.legacy,false)=false
       and sp.plan_type<>'tathbit'
       and sp.end_date < v_month_start
       and sp.status in ('active','paused','completed','archived')
       and (
         (sp.student_id=st.id and sp.halaqa_id=st.halaqa_id)
         or (sp.scope_type='category' and sp.category_id=st.category_id and sp.halaqa_id=st.halaqa_id)
         or (sp.scope_type='halaqa' and sp.halaqa_id=st.halaqa_id)
       )
     order by sp.end_date desc,
              case when sp.student_id=st.id then 3 when sp.scope_type='category' then 2 else 1 end desc,
              sp.updated_at desc
     limit 1;

    -- Do not fall back to an older plan when the latest relevant student plan was stopped.
    if oldp.id is not null and oldp.student_id=st.id and oldp.status in ('archived','paused') then
      continue;
    end if;
      if oldp.id is not null then
        v_title := regexp_replace(oldp.title,'\s*[·-]?\s*\d{4}[-/]\d{1,2}\s*$','') || ' · ' || to_char(v_month_start,'YYYY-MM');
        v_schedule := oldp.schedule_weekdays;
        select coalesce(
          ps.target_pages_override,ps.frozen_target_pages,ph.target_pages,
          case when ph.goal_mode='juz' then ph.target_units*20 else null end,
          oldp.target_pages
        ) into v_hifz_target
        from public.smart_plan_phases ph
        left join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=st.id
        where ph.plan_id=oldp.id and ph.phase_type='hifz' and ph.status<>'archived'
        order by ph.phase_order limit 1;
        v_hifz_target := coalesce(v_hifz_target,oldp.target_pages);
      else
        v_missing := v_missing+1;
        v_title := 'الخطة الشهرية · ' || to_char(v_month_start,'YYYY-MM');
        v_schedule := array[0,1,2,3,4]::smallint[];
        v_hifz_target := 25;
      end if;

      v_hifz_target := greatest(coalesce(v_hifz_target,25),0.01);
      insert into public.smart_plans(
        scope_type,halaqa_id,student_id,category_id,parent_plan_id,plan_type,review_tier,title,
        goal_unit,target_units,target_pages,start_date,end_date,schedule_weekdays,catch_up_weekday,
        max_daily_multiplier,auto_extend,quality_gate_enabled,minimum_evaluation,
        range_start_page,range_end_page,range_start_surah,range_start_ayah,range_end_surah,range_end_ayah,
        selected_surahs,selected_juz,selected_rubs,near_revision_pages,far_revision_pages,
        milestone_mode,milestone_requires_approval,delay_alert_days,home_prep_push,status,note,settings,
        period_month,legacy,created_by
      ) values (
        'student',st.halaqa_id,st.id,null,null,'hifz',coalesce(oldp.review_tier,'none'),v_title,
        'pages',v_hifz_target,v_hifz_target,v_month_start,v_month_end,coalesce(v_schedule,array[0,1,2,3,4]::smallint[]),oldp.catch_up_weekday,
        coalesce(oldp.max_daily_multiplier,1.5),coalesce(oldp.auto_extend,true),coalesce(oldp.quality_gate_enabled,true),coalesce(oldp.minimum_evaluation,'very_good'),
        oldp.range_start_page,oldp.range_end_page,oldp.range_start_surah,oldp.range_start_ayah,oldp.range_end_surah,oldp.range_end_ayah,
        coalesce(oldp.selected_surahs,'{}'::smallint[]),coalesce(oldp.selected_juz,'{}'::smallint[]),coalesce(oldp.selected_rubs,'{}'::smallint[]),
        coalesce(oldp.near_revision_pages,7),coalesce(oldp.far_revision_pages,20),coalesce(oldp.milestone_mode,'juz'),
        coalesce(oldp.milestone_requires_approval,true),coalesce(oldp.delay_alert_days,3),coalesce(oldp.home_prep_push,true),
        'active',oldp.note,
        coalesce(oldp.settings,'{}'::jsonb) || jsonb_build_object(
          'plan_calendar_mode','generated_month',
          'rc182_monthly_generated',true,'rc182_source_plan_id',oldp.id,'rc182_target_source',case when oldp.id is null then 'default_25' else 'previous_student_effective_plan' end,
          'rc182_hifz_days','1-22','rc182_sard_target_pages',25,'rc182_sard_start_day',23
        ),v_month_start,false,auth.uid()
      ) returning id into v_plan_id;
      v_created := v_created+1;

    select ph.id into v_hifz_phase_id from public.smart_plan_phases ph
     where ph.plan_id=v_plan_id and ph.phase_type='hifz' and ph.status<>'archived'
     order by ph.phase_order limit 1;
    if v_hifz_phase_id is null then
      insert into public.smart_plan_phases(
        plan_id,phase_order,phase_type,title,start_date,end_date,schedule_weekdays,goal_mode,goal_unit,
        target_units,target_pages,distribution_mode,start_mode,allow_surplus,status,settings,created_by
      ) values (
        v_plan_id,1,'hifz','مرحلة الحفظ',v_month_start,v_hifz_end,coalesce(v_schedule,array[0,1,2,3,4]::smallint[]),
        'pages','pages',v_hifz_target,v_hifz_target,'flexible','last_activity',true,'active',
        jsonb_build_object('rc182_monthly_generated',true,'continuation_mode','last_activity'),auth.uid()
      ) returning id into v_hifz_phase_id;
    else
      update public.smart_plan_phases set phase_order=1,title='مرحلة الحفظ',start_date=v_month_start,end_date=v_hifz_end,
        goal_mode='pages',goal_unit='pages',target_units=v_hifz_target,target_pages=v_hifz_target,
        distribution_mode='flexible',start_mode='last_activity',status=case when status='completed' then 'completed' else 'active' end,
        completed_at=case when status='completed' then completed_at else null end,
        settings=coalesce(settings,'{}'::jsonb)||jsonb_build_object('rc182_monthly_generated',true,'continuation_mode','last_activity'),
        updated_at=now(),revision=revision+1 where id=v_hifz_phase_id;
    end if;

    select ph.id into v_sard_phase_id from public.smart_plan_phases ph
     where ph.plan_id=v_plan_id and ph.phase_type='sard' and ph.status<>'archived'
     order by ph.phase_order limit 1;
    if v_sard_phase_id is null then
      insert into public.smart_plan_phases(
        plan_id,phase_order,phase_type,title,start_date,end_date,schedule_weekdays,goal_mode,goal_unit,
        target_units,target_pages,distribution_mode,start_mode,allow_surplus,status,settings,created_by
      ) values (
        v_plan_id,2,'sard','مرحلة السرد',v_sard_start,v_month_end,array[5]::smallint[],
        'pages','pages',25,25,'flexible','last_activity',true,'active',
        jsonb_build_object('rc182_monthly_generated',true,'fixed_sard_target',25,'continuation_mode','last_activity'),auth.uid()
      ) returning id into v_sard_phase_id;
    else
      update public.smart_plan_phases set phase_order=2,title='مرحلة السرد',start_date=v_sard_start,end_date=v_month_end,
        goal_mode='pages',goal_unit='pages',target_units=25,target_pages=25,
        distribution_mode='flexible',start_mode='last_activity',status=case when status='completed' then 'completed' else 'active' end,
        completed_at=case when status='completed' then completed_at else null end,
        settings=coalesce(settings,'{}'::jsonb)||jsonb_build_object('rc182_monthly_generated',true,'fixed_sard_target',25,'continuation_mode','last_activity'),
        updated_at=now(),revision=revision+1 where id=v_sard_phase_id;
    end if;

    insert into public.smart_plan_phase_states(phase_id,student_id,status,target_pages_override,carry_shortfall_pages,settings,updated_by)
    values(v_hifz_phase_id,st.id,'not_started',null,0,jsonb_build_object('rc182_monthly_generated',true),auth.uid())
    on conflict(phase_id,student_id) do update set
      updated_by=auth.uid(),updated_at=now(),
      settings=coalesce(public.smart_plan_phase_states.settings,'{}'::jsonb)||jsonb_build_object('rc182_monthly_generated',true);

    insert into public.smart_plan_phase_states(phase_id,student_id,status,target_pages_override,carry_shortfall_pages,settings,updated_by)
    values(v_sard_phase_id,st.id,'not_started',null,0,jsonb_build_object('rc182_monthly_generated',true),auth.uid())
    on conflict(phase_id,student_id) do update set
      target_pages_override=null,frozen_target_pages=null,
      updated_by=auth.uid(),updated_at=now(),
      settings=coalesce(public.smart_plan_phase_states.settings,'{}'::jsonb)||jsonb_build_object('rc182_monthly_generated',true,'fixed_sard_target',25);

    for rec in
      select re.id from public.recitation_entries re
      join public.sessions se on se.id=re.session_id
      where re.student_id=st.id and se.halaqa_id=st.halaqa_id and se.session_date between v_month_start and v_month_end
        and se.status<>'cancelled' and re.plan_id is null and re.phase_id is null
    loop
      perform public.rc182_rebind_recitation(rec.id);
      v_rebound := v_rebound+1;
    end loop;
  end loop;

  if v_month_start=date_trunc('month', (now() at time zone 'Asia/Gaza'))::date
     and to_regprocedure('public.rc152_roll_tathbit_months()') is not null then
    perform public.rc152_roll_tathbit_months();
  end if;

  return jsonb_build_object(
    'month',v_month_start,'month_end',v_month_end,'hifz_end',v_hifz_end,'sard_start',v_sard_start,
    'sard_target_pages',25,'created_plans',v_created,'normalized_plans',v_normalized,
    'missing_source_students',v_missing,'rebound_recitations',v_rebound
  );
end;
$function$;

CREATE OR REPLACE FUNCTION public.rc19_start_month_pre_rc191(p_month_start date DEFAULT (date_trunc('month'::text, (CURRENT_DATE)::timestamp with time zone))::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_base jsonb;
  st record;
  p public.smart_plans%rowtype;
  dup record;
  v_month_start date := date_trunc('month',p_month_start)::date;
  v_month_end date := (date_trunc('month',p_month_start)+interval '1 month - 1 day')::date;
  v_hifz_end date;
  v_sard_start date;
  v_hifz_phase uuid;
  v_sard_phase uuid;
  v_hifz_target numeric;
  v_hifz_done numeric;
  v_sard_done numeric;
  v_hifz_state text;
  v_sard_state text;
  v_students integer := 0;
  v_repaired_phases integer := 0;
  v_archived_duplicates integer := 0;
  v_missing integer := 0;
  v_verified integer := 0;
begin
  if auth.uid() is null then raise exception 'authentication required'; end if;
  perform pg_advisory_xact_lock(hashtext('halaqati:monthly_hifz_lifecycle'));
  v_hifz_end := least(v_month_end,v_month_start+21);
  v_sard_start := least(v_month_end,v_month_start+22);

  -- First create any missing individualized plans using the already deployed RC18.2 inheritance logic.
  v_base := public.rc182_start_month(v_month_start);

  for st in
    select s.* from public.students s
    where s.status='active' and s.track_code<>'tathbit' and s.halaqa_id is not null
      and s.withdrawn_at is null and public.rc182_can_manage_halaqa(s.halaqa_id)
      and exists (select 1 from public.halaqas h where h.id=s.halaqa_id and coalesce(h.halaqa_type,'regular')='regular')
    order by s.halaqa_id,s.full_name
  loop
    v_students := v_students+1;
    v_hifz_phase := null; v_sard_phase := null;

    select sp.* into p from public.smart_plans sp
     where coalesce(sp.legacy,false)=false and sp.scope_type='student' and sp.student_id=st.id
       and sp.plan_type='hifz' and sp.halaqa_id=st.halaqa_id and sp.status='active'
       and halaqati_plan_private.is_generated_month(sp.plan_type::text,sp.settings,sp.period_month,sp.start_date,sp.end_date)
       and sp.start_date<=v_month_end and sp.end_date>=v_month_start
       and not halaqati_plan_private.has_custom_hifz_phase(sp.id,sp.period_month)
     order by sp.updated_at desc,sp.created_at desc,sp.id limit 1;

    if p.id is null then
      v_missing := v_missing+1;
      continue;
    end if;

    -- Never mass-archive competing plans here; uncertain overlaps must remain intact.
    if exists (
      select 1 from public.smart_plans other
       where other.id<>p.id and other.halaqa_id=st.halaqa_id and coalesce(other.legacy,false)=false
         and other.plan_type<>'tathbit' and other.status<>'archived'
         and other.start_date<=v_month_end and other.end_date>=v_month_start
         and not halaqati_plan_private.is_generated_month(other.plan_type::text,other.settings,other.period_month,other.start_date,other.end_date)
         and (other.student_id=st.id or (other.scope_type='category' and other.category_id=st.category_id) or other.scope_type='halaqa')
    ) then continue; end if;

    select ph.id,coalesce(ps.target_pages_override,ph.target_pages,p.target_pages)
      into v_hifz_phase,v_hifz_target
      from public.smart_plan_phases ph
      left join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=st.id
     where ph.plan_id=p.id and ph.phase_type='hifz' and ph.status<>'archived'
     order by ph.phase_order limit 1;
    v_hifz_target:=greatest(coalesce(v_hifz_target,p.target_pages,25),0.01);

    if v_hifz_phase is null then
      insert into public.smart_plan_phases(
        plan_id,phase_order,phase_type,title,start_date,end_date,schedule_weekdays,goal_mode,goal_unit,
        target_units,target_pages,distribution_mode,start_mode,allow_surplus,status,settings,created_by
      ) values (
        p.id,1,'hifz','مرحلة الحفظ',v_month_start,v_hifz_end,coalesce(p.schedule_weekdays,array[0,1,2,3,4]::smallint[]),
        'pages','pages',v_hifz_target,v_hifz_target,'flexible','last_activity',true,'active',
        jsonb_build_object('rc19_monthly_generated',true,'continuation_mode','last_activity'),auth.uid()
      ) returning id into v_hifz_phase;
      v_repaired_phases:=v_repaired_phases+1;
    else
      update public.smart_plan_phases set
        phase_order=1,title='مرحلة الحفظ',start_date=v_month_start,end_date=v_hifz_end,
        schedule_weekdays=coalesce(nullif(schedule_weekdays,'{}'::smallint[]),coalesce(p.schedule_weekdays,array[0,1,2,3,4]::smallint[])),
        goal_mode='pages',goal_unit='pages',target_units=v_hifz_target,target_pages=v_hifz_target,
        distribution_mode='flexible',start_mode='last_activity',status='active',completed_at=null,
        settings=coalesce(settings,'{}'::jsonb)||jsonb_build_object('rc19_monthly_generated',true,'continuation_mode','last_activity'),
        updated_at=now(),revision=revision+1 where id=v_hifz_phase and status<>'completed';
      v_repaired_phases:=v_repaired_phases+1;
    end if;

    select ph.id into v_sard_phase from public.smart_plan_phases ph
     where ph.plan_id=p.id and ph.phase_type='sard' and ph.status<>'archived'
     order by ph.phase_order limit 1;
    if v_sard_phase is null then
      insert into public.smart_plan_phases(
        plan_id,phase_order,phase_type,title,start_date,end_date,schedule_weekdays,goal_mode,goal_unit,
        target_units,target_pages,distribution_mode,start_mode,allow_surplus,status,settings,created_by
      ) values (
        p.id,2,'sard','مرحلة السرد',v_sard_start,v_month_end,array[5]::smallint[],
        'pages','pages',25,25,'flexible','last_activity',true,'active',
        jsonb_build_object('rc19_monthly_generated',true,'fixed_sard_target',25,'continuation_mode','last_activity'),auth.uid()
      ) returning id into v_sard_phase;
      v_repaired_phases:=v_repaired_phases+1;
    else
      update public.smart_plan_phases set
        phase_order=2,title='مرحلة السرد',start_date=v_sard_start,end_date=v_month_end,
        schedule_weekdays=array[5]::smallint[],goal_mode='pages',goal_unit='pages',target_units=25,target_pages=25,
        distribution_mode='flexible',start_mode='last_activity',status='active',completed_at=null,
        settings=coalesce(settings,'{}'::jsonb)||jsonb_build_object('rc19_monthly_generated',true,'fixed_sard_target',25,'continuation_mode','last_activity'),
        updated_at=now(),revision=revision+1 where id=v_sard_phase and status<>'completed';
      v_repaired_phases:=v_repaired_phases+1;
    end if;

    select coalesce(sum(re.pages_count),0) into v_hifz_done
      from public.recitation_entries re join public.sessions se on se.id=re.session_id
     where re.student_id=st.id and se.halaqa_id=st.halaqa_id and se.session_date between v_month_start and v_hifz_end and se.status='closed' and (re.plan_id=p.id or (re.plan_id is null and re.phase_id is null))
       and re.activity_type::text in ('new_hifz','hifz')
       and lower(coalesce(re.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف');
    select coalesce(sum(re.pages_count),0) into v_sard_done
      from public.recitation_entries re join public.sessions se on se.id=re.session_id
     where re.student_id=st.id and se.halaqa_id=st.halaqa_id and se.session_date between v_sard_start and v_month_end and se.status='closed' and (re.plan_id=p.id or (re.plan_id is null and re.phase_id is null))
       and re.activity_type::text='sard'
       and lower(coalesce(re.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف');

    v_hifz_state := case
      when v_hifz_done>=v_hifz_target then 'completed'
      when current_date<v_month_start then 'not_started'
      when current_date between v_month_start and v_hifz_end and v_hifz_done>0 then 'active'
      when current_date between v_month_start and v_hifz_end then 'not_started'
      else 'active'
    end;
    v_sard_state := case
      when v_sard_done>=25 then 'completed'
      when current_date<v_sard_start then 'not_started'
      when current_date between v_sard_start and v_month_end and v_sard_done>0 then 'active'
      when current_date between v_sard_start and v_month_end then 'not_started'
      else 'active'
    end;

    insert into public.smart_plan_phase_states(phase_id,student_id,status,target_pages_override,carry_shortfall_pages,settings,updated_by)
    values(v_hifz_phase,st.id,v_hifz_state,null,0,jsonb_build_object('rc19_repaired',true),auth.uid())
    on conflict(phase_id,student_id) do update set
      status=v_hifz_state,
      frozen_completed_pages=case when v_hifz_state='completed' then greatest(coalesce(public.smart_plan_phase_states.frozen_completed_pages,0),v_hifz_done) else null end,
      frozen_target_pages=case when v_hifz_state='completed' then v_hifz_target else null end,
      completion_percent=case when v_hifz_target>0 then round(least(100,v_hifz_done/v_hifz_target*100),1) else null end,
      completed_at=case when v_hifz_state='completed' then coalesce(public.smart_plan_phase_states.completed_at,now()) else null end,
      updated_by=auth.uid(),updated_at=now(),settings=coalesce(public.smart_plan_phase_states.settings,'{}'::jsonb)||jsonb_build_object('rc19_repaired',true)
     where public.smart_plan_phase_states.status<>'completed';

    insert into public.smart_plan_phase_states(phase_id,student_id,status,target_pages_override,carry_shortfall_pages,settings,updated_by)
    values(v_sard_phase,st.id,v_sard_state,null,0,jsonb_build_object('rc19_repaired',true,'fixed_sard_target',25),auth.uid())
    on conflict(phase_id,student_id) do update set
      status=v_sard_state,target_pages_override=null,
      frozen_completed_pages=case when v_sard_state='completed' then greatest(coalesce(public.smart_plan_phase_states.frozen_completed_pages,0),v_sard_done) else null end,
      frozen_target_pages=case when v_sard_state='completed' then 25 else null end,
      completion_percent=round(least(100,v_sard_done/25*100),1),
      completed_at=case when v_sard_state='completed' then coalesce(public.smart_plan_phase_states.completed_at,now()) else null end,
      updated_by=auth.uid(),updated_at=now(),settings=coalesce(public.smart_plan_phase_states.settings,'{}'::jsonb)||jsonb_build_object('rc19_repaired',true,'fixed_sard_target',25)
     where public.smart_plan_phase_states.status<>'completed';

    update public.smart_plans set
      start_date=v_month_start,end_date=v_month_end,period_month=v_month_start,target_pages=v_hifz_target,target_units=v_hifz_target,
      status=case when status='paused' then 'paused' else 'active' end,
      settings=coalesce(settings,'{}'::jsonb)||jsonb_build_object(
        'rc19_monthly_generated',true,'rc19_hifz_start_day',1,'rc19_hifz_end_day',22,
        'rc19_sard_start_day',23,'rc19_sard_target_pages',25,'sard_target_pages',25,'monthly_hifz_target_pages',v_hifz_target
      ),updated_at=now(),revision=revision+1
     where id=p.id;

    if exists(select 1 from public.smart_plan_phases where id=v_hifz_phase and start_date=v_month_start and end_date=v_hifz_end and target_pages=v_hifz_target and status='active')
       and exists(select 1 from public.smart_plan_phases where id=v_sard_phase and start_date=v_sard_start and end_date=v_month_end and target_pages=25 and status='active') then
      v_verified:=v_verified+1;
    end if;
  end loop;

  return coalesce(v_base,'{}'::jsonb) || jsonb_build_object(
    'rc19',true,'month',v_month_start,'month_end',v_month_end,'hifz_end',v_hifz_end,'sard_start',v_sard_start,
    'students_checked',v_students,'verified_students',v_verified,'repaired_phases',v_repaired_phases,
    'archived_duplicate_plans',v_archived_duplicates,'missing_students',v_missing,'sard_target_pages',25
  );
end;
$function$;

CREATE OR REPLACE FUNCTION public.rc191_isolate_cross_month_phases(p_month_start date DEFAULT (date_trunc('month'::text, (CURRENT_DATE)::timestamp with time zone))::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_month_start date := date_trunc('month',p_month_start)::date;
  v_month_end date := (date_trunc('month',p_month_start)+interval '1 month - 1 day')::date;
  r record;
  v_count integer := 0;
  v_base integer;
begin
  if auth.uid() is null then raise exception 'authentication required'; end if;

  perform pg_advisory_xact_lock(hashtext('halaqati:monthly_hifz_lifecycle'));
  for r in
    select distinct sp.id as plan_id
    from public.smart_plans sp
    where coalesce(sp.legacy,false)=false
      and sp.scope_type='student'
      and sp.plan_type='hifz'
      and sp.status='active'
      and halaqati_plan_private.is_generated_month(sp.plan_type::text,sp.settings,sp.period_month,sp.start_date,sp.end_date)
      and sp.start_date<=v_month_end and sp.end_date>=v_month_start
      and public.rc182_can_manage_halaqa(sp.halaqa_id)
      and not halaqati_plan_private.has_custom_hifz_phase(sp.id,sp.period_month)
      and exists (
        select 1
        from public.smart_plan_phases ph
        join public.recitation_entries re on re.phase_id=ph.id
        join public.sessions se on se.id=re.session_id
        where ph.plan_id=sp.id
          and ph.status not in ('archived','completed')
          and ph.phase_type in ('hifz','sard')
          and se.status<>'cancelled'
          and se.session_date < v_month_start
      )
  loop
    -- RC43: archived phases get brand-new order numbers above every existing one. The old "+100" collided with the
    -- (plan_id, phase_order) unique key as soon as a plan had been archived once before, so the monthly start failed.
    select coalesce(max(phase_order),0) into v_base from public.smart_plan_phases where plan_id=r.plan_id;
    with target as (
      select id, row_number() over (order by phase_order, created_at) as rn
      from public.smart_plan_phases
      where plan_id=r.plan_id and phase_type in ('hifz','sard') and status not in ('archived','completed')
    )
    update public.smart_plan_phases ph
       set status='archived',
           phase_order=v_base+t.rn,
           settings=coalesce(ph.settings,'{}'::jsonb)||jsonb_build_object(
             'rc191_cross_month_archived',true,
             'rc191_archived_for_month',v_month_start
           ),
           updated_at=now(),revision=ph.revision+1
      from target t
     where ph.id=t.id;
    v_count:=v_count+1;
  end loop;

  return jsonb_build_object('month',v_month_start,'isolated_plans',v_count);
end;
$function$;

CREATE OR REPLACE FUNCTION public.rc19_start_month(p_month_start date DEFAULT (date_trunc('month'::text, (CURRENT_DATE)::timestamp with time zone))::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_iso jsonb;
  v_result jsonb;
begin
  perform pg_advisory_xact_lock(hashtext('halaqati:monthly_hifz_lifecycle'));
  v_iso := public.rc191_isolate_cross_month_phases(p_month_start);
  v_result := public.rc19_start_month_pre_rc191(p_month_start);
  return coalesce(v_result,'{}'::jsonb) || jsonb_build_object('rc191_phase_isolation',v_iso);
end;
$function$;

-- Business-day eligibility is derived from the currently applicable plan/phase,
-- not from a device-submitted scheduled flag. Historical rows/notify receipts
-- remain untouched; invalidated days are excluded when calculating current streaks.
CREATE OR REPLACE FUNCTION halaqati_plan_private.health_day(
  p_plan public.smart_plans, p_day date
) RETURNS boolean LANGUAGE sql STABLE SET search_path=pg_catalog,public AS $$
 SELECT coalesce(p_day between p_plan.start_date and p_plan.end_date
   AND p_day <= (now() AT TIME ZONE 'Asia/Gaza')::date
   AND p_plan.status = 'active'
   AND (p_plan.catch_up_weekday IS NULL OR p_plan.catch_up_weekday<>extract(dow from p_day)::int)
   AND CASE WHEN p_plan.plan_type='hifz' AND EXISTS (
     SELECT 1 FROM public.smart_plan_phases ph WHERE ph.plan_id=p_plan.id AND ph.status<>'archived'
   ) THEN EXISTS (
     SELECT 1 FROM public.smart_plan_phases ph
     WHERE ph.plan_id=p_plan.id AND ph.phase_type='hifz'
       AND ph.status not in ('archived','paused')
       AND p_day between ph.start_date and ph.end_date
       AND extract(dow from p_day)::smallint=ANY(coalesce(nullif(ph.schedule_weekdays,'{}'::smallint[]),p_plan.schedule_weekdays))
   ) ELSE extract(dow from p_day)::smallint=ANY(p_plan.schedule_weekdays) END,false);
$$;
REVOKE ALL ON FUNCTION halaqati_plan_private.health_day(public.smart_plans,date) FROM public,anon,authenticated;

CREATE OR REPLACE FUNCTION halaqati_plan_private.closed_health_session(
  p_halaqa uuid, p_student uuid, p_day date
) RETURNS boolean LANGUAGE sql STABLE SET search_path=pg_catalog,public AS $$
 SELECT EXISTS (
   SELECT 1 FROM public.sessions se
   WHERE se.halaqa_id=p_halaqa AND se.session_date=p_day AND se.status='closed'
     AND se.session_type::text='tasmee' AND coalesce(se.activity_data->>'archived','false')<>'true'
 ) AND NOT EXISTS (
   SELECT 1 FROM public.sessions se
   WHERE se.halaqa_id=p_halaqa AND se.session_date=p_day AND se.status='open'
     AND se.session_type::text='tasmee' AND coalesce(se.activity_data->>'archived','false')<>'true'
 ) AND NOT EXISTS (
   SELECT 1 FROM public.sessions se JOIN public.attendance_records ar ON ar.session_id=se.id AND ar.student_id=p_student
   WHERE se.halaqa_id=p_halaqa AND se.session_date=p_day AND se.status='closed'
     AND se.session_type::text='tasmee' AND coalesce(se.activity_data->>'archived','false')<>'true'
     AND ar.status::text ='excused'
 );
$$;
REVOKE ALL ON FUNCTION halaqati_plan_private.closed_health_session(uuid,uuid,date) FROM public,anon,authenticated;

CREATE OR REPLACE FUNCTION public.rc19_record_plan_health(
  p_plan_id uuid,p_student_id uuid,p_day date,p_scheduled boolean,p_health text,
  p_ratio numeric,p_expected_pages numeric,p_completed_pages numeric,p_behind_pages numeric
) RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path=public AS $$
DECLARE
  v_plan public.smart_plans%rowtype;
  v_student public.students%rowtype;
  r record;
  v_final boolean;
  v_streak int := 0;
  v_episode date := p_day;
  v_notified timestamptz;
BEGIN
  IF auth.uid() IS NULL THEN RAISE EXCEPTION 'authentication required'; END IF;
  IF p_day IS NULL OR p_plan_id IS NULL OR p_student_id IS NULL THEN RAISE EXCEPTION 'health snapshot arguments required'; END IF;
  IF p_health IS NULL OR p_health NOT IN ('blue','green','yellow','red','gray') THEN RAISE EXCEPTION 'invalid plan health'; END IF;
  SELECT * INTO v_student FROM public.students WHERE id=p_student_id;
  IF v_student.halaqa_id IS NULL OR NOT public.rc182_can_manage_halaqa(v_student.halaqa_id) THEN
    RAISE EXCEPTION 'plan health management denied';
  END IF;
  SELECT * INTO v_plan FROM public.smart_plans sp WHERE sp.id=p_plan_id AND sp.halaqa_id=v_student.halaqa_id
    AND (sp.student_id=p_student_id OR (sp.scope_type='category' AND sp.category_id=v_student.category_id)
      OR sp.scope_type='halaqa');
  IF NOT FOUND THEN RAISE EXCEPTION 'plan/student mismatch'; END IF;
  IF v_student.status::text<>'active' OR v_student.withdrawn_at IS NOT NULL
    OR (v_plan.plan_type='tathbit') IS DISTINCT FROM (v_student.track_code='tathbit')
    OR v_plan.status<>'active' OR p_day NOT BETWEEN v_plan.start_date AND v_plan.end_date
    OR p_day>(now() AT TIME ZONE 'Asia/Gaza')::date
  THEN
    RETURN jsonb_build_object('health','gray','ratio',1,'lag_percent',0,'red_streak',0,
      'should_notify',false,'episode_key',to_char(p_day,'YYYY-MM-DD'),'snapshot_accepted',false);
  END IF;
  v_final := coalesce(p_scheduled,false) AND halaqati_plan_private.health_day(v_plan,p_day);
  IF v_final AND NOT halaqati_plan_private.closed_health_session(v_student.halaqa_id,p_student_id,p_day) THEN
    RETURN jsonb_build_object('health',p_health,'ratio',coalesce(p_ratio,1),'lag_percent',0,'red_streak',0,
      'should_notify',false,'episode_key',to_char(p_day,'YYYY-MM-DD'),'snapshot_accepted',false,
      'retry_when_session_closed',true);
  END IF;

  INSERT INTO public.smart_plan_health_daily(plan_id,student_id,day,scheduled,health,ratio,expected_pages,completed_pages,behind_pages,updated_at)
    VALUES(p_plan_id,p_student_id,p_day,v_final,p_health,coalesce(p_ratio,1),
      greatest(coalesce(p_expected_pages,0),0),greatest(coalesce(p_completed_pages,0),0),greatest(coalesce(p_behind_pages,0),0),now())
  ON CONFLICT(plan_id,student_id,day) DO UPDATE SET
    scheduled=excluded.scheduled,health=excluded.health,ratio=excluded.ratio,
    expected_pages=excluded.expected_pages,completed_pages=excluded.completed_pages,behind_pages=excluded.behind_pages,updated_at=now();

  IF v_final AND p_health='red' THEN
    FOR r IN
      -- A closed eligible session missing its snapshot is an unknown day,
      -- not permission to join two disjoint red episodes.
      SELECT days.day,coalesce(h.health,'gray') AS health
      FROM (
        SELECT distinct se.session_date AS day
        FROM public.sessions se
        WHERE se.halaqa_id=v_student.halaqa_id AND se.status='closed' AND se.session_type::text='tasmee'
          AND se.session_date BETWEEN greatest(v_plan.start_date,p_day-60) AND p_day
      ) days
      LEFT JOIN public.smart_plan_health_daily h ON h.plan_id=p_plan_id AND h.student_id=p_student_id
        AND h.day=days.day AND h.scheduled
      WHERE halaqati_plan_private.health_day(v_plan,days.day)
        AND halaqati_plan_private.closed_health_session(v_student.halaqa_id,p_student_id,days.day)
      ORDER BY days.day DESC LIMIT 31
    LOOP
      EXIT WHEN r.health<>'red';
      v_streak:=v_streak+1;
      v_episode:=r.day;
    END LOOP;
  END IF;
  SELECT max(notification_sent_at) INTO v_notified FROM public.smart_plan_health_daily
  WHERE plan_id=p_plan_id AND student_id=p_student_id
    AND notification_sent_at IS NOT NULL AND day BETWEEN v_plan.start_date AND p_day;
  RETURN jsonb_build_object('health',p_health,'ratio',coalesce(p_ratio,1),
    'lag_percent',round(greatest(0,(1-coalesce(p_ratio,1))*100),1),'red_streak',v_streak,
    'should_notify',v_streak>=2 AND (v_notified IS NULL OR (v_notified AT TIME ZONE 'Asia/Gaza')::date<=p_day-3),
    'episode_key',to_char(v_episode,'YYYY-MM-DD'),'snapshot_accepted',true);
END $$;
REVOKE ALL ON FUNCTION public.rc19_record_plan_health(uuid,uuid,date,boolean,text,numeric,numeric,numeric,numeric) FROM public,anon;
GRANT EXECUTE ON FUNCTION public.rc19_record_plan_health(uuid,uuid,date,boolean,text,numeric,numeric,numeric,numeric) TO authenticated;

CREATE OR REPLACE FUNCTION public.rc19_mark_plan_health_notified(p_plan_id uuid,p_student_id uuid,p_day date)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=public AS $$
DECLARE v_halaqa uuid;
BEGIN
  SELECT halaqa_id INTO v_halaqa FROM public.students WHERE id=p_student_id;
  IF auth.uid() IS NULL OR v_halaqa IS NULL OR NOT public.rc182_can_manage_halaqa(v_halaqa) THEN
    RAISE EXCEPTION 'plan health management denied';
  END IF;
  UPDATE public.smart_plan_health_daily h SET notification_sent_at=now(),updated_at=now()
   FROM public.smart_plans sp
   WHERE h.plan_id=p_plan_id AND h.student_id=p_student_id AND h.day=p_day
     AND h.scheduled AND h.health='red' AND h.notification_sent_at IS NULL
     AND sp.id=h.plan_id AND sp.halaqa_id=v_halaqa
     AND halaqati_plan_private.health_day(sp,p_day)
     AND halaqati_plan_private.closed_health_session(v_halaqa,p_student_id,p_day);
END $$;
REVOKE ALL ON FUNCTION public.rc19_mark_plan_health_notified(uuid,uuid,date) FROM public,anon;
GRANT EXECUTE ON FUNCTION public.rc19_mark_plan_health_notified(uuid,uuid,date) TO authenticated;

COMMIT;
