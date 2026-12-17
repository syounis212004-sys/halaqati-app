-- Period-scoped archives for multi-month custom plans. Paused plans stay paused.
-- Past whole-plan archive rows remain unchanged and need a separately audited repair.
BEGIN;
CREATE OR REPLACE FUNCTION halaqati_plan_private.month_nominal_target(
  p_target numeric, p_start date, p_end date, p_weekdays smallint[],
  p_catchup smallint, p_from date, p_until date
) RETURNS numeric LANGUAGE sql IMMUTABLE SET search_path=pg_catalog AS $$
 WITH days AS (
   SELECT val::date AS d FROM generate_series(p_start::timestamp,p_end::timestamp,interval '1 day') AS x(val)
   WHERE extract(dow from val)::smallint=ANY(p_weekdays)
     AND extract(dow from val)::smallint IS DISTINCT FROM p_catchup
 ), counts AS (
   SELECT count(*) FILTER (WHERE d<=p_until) n1,count(*) FILTER (WHERE d<p_from) n0,count(*) n FROM days
 )
 SELECT CASE WHEN n=0 THEN 0 ELSE round(coalesce(p_target,0)*n1/n,2)-round(coalesce(p_target,0)*n0/n,2) END FROM counts;
$$;
REVOKE ALL ON FUNCTION halaqati_plan_private.month_nominal_target(numeric,date,date,smallint[],smallint,date,date) FROM public,anon,authenticated;

create or replace function public.rc18_archive_finished_plans(p_as_of date default current_date)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  p record;
  s record;
  v_month_start date := date_trunc('month',least(p_as_of,(now() at time zone 'Asia/Gaza')::date))::date;
  v_multi boolean;
  v_from date;
  v_until date;
  v_period date;
  v_hifz numeric; v_sard numeric; v_tathbit numeric;
  v_target numeric; v_sard_target numeric;
  v_present integer; v_absent integer; v_quality numeric;
  v_first jsonb; v_last jsonb;
  v_count integer := 0;
begin
  if auth.uid() is null then raise exception 'authentication required'; end if;
  if p_as_of is null then raise exception 'month date required'; end if;

  for p in
    select sp.* from public.smart_plans sp
     where coalesce(sp.legacy,false)=false
       and sp.start_date < v_month_start
       and sp.status in ('active','completed')
       and (sp.end_date < v_month_start OR date_trunc('month',sp.start_date) <> date_trunc('month',sp.end_date))
       and public.rc182_can_manage_halaqa(sp.halaqa_id)
  loop
    v_multi := date_trunc('month',p.start_date) <> date_trunc('month',p.end_date);
    -- Previously frozen whole-plan archives remain intact. Do not create period rows
    -- next to a legacy full-total row (the result would double-count historical facts).
    IF v_multi AND EXISTS (
      SELECT 1 FROM public.smart_plan_month_archives ar
       WHERE ar.source_plan_id=p.id AND coalesce(ar.snapshot->>'plan_period_basis','')<>'fixed_duration_month'
    ) THEN CONTINUE; END IF;
    FOR v_period IN
      SELECT CASE WHEN v_multi THEN months::date ELSE coalesce(p.period_month,months::date) END
        FROM generate_series(date_trunc('month',p.start_date), date_trunc('month',least(p.end_date,v_month_start-1)), interval '1 month') AS x(months)
    LOOP
    v_from := CASE WHEN v_multi THEN greatest(v_period,p.start_date) ELSE p.start_date END;
    v_until := CASE WHEN v_multi THEN least((v_period+interval '1 month - 1 day')::date,p.end_date) ELSE p.end_date END;

    for s in
      select distinct st.*
        from public.students st
       where
         (p.scope_type='student' and st.id=p.student_id)
         or (
           p.scope_type='category'
           and st.category_id=p.category_id and st.halaqa_id=p.halaqa_id
           and (st.enrollment_date is null or st.enrollment_date<=v_until)
         )
         or (
           p.scope_type='halaqa'
           and st.halaqa_id=p.halaqa_id
           and (st.enrollment_date is null or st.enrollment_date<=v_until)
         )
         or exists (
           select 1 from public.recitation_entries rr
           join public.sessions ss on ss.id=rr.session_id
           where rr.student_id=st.id and ss.session_date between v_from and v_until
             and (rr.plan_id=p.id or exists(select 1 from public.smart_plan_phases pp where pp.id=rr.phase_id and pp.plan_id=p.id))
         )
    loop
      with rec as (
        select r.*,se.session_date
          from public.recitation_entries r
          join public.sessions se on se.id=r.session_id and se.halaqa_id=p.halaqa_id
             and (case when v_multi then se.status='closed' else se.status<>'cancelled' end)
         where r.student_id=s.id
           and se.session_date between v_from and v_until
           and lower(coalesce(r.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
           and (
             r.plan_id=p.id
             or exists(select 1 from public.smart_plan_phases ph where ph.id=r.phase_id and ph.plan_id=p.id)
             or (not v_multi and r.plan_id is null and r.phase_id is null)
           )
      )
      select coalesce(sum(pages_count) filter(where activity_type::text='new_hifz'),0),
             coalesce(sum(pages_count) filter(where activity_type::text='sard'),0),
             coalesce(sum(pages_count) filter(where activity_type::text in ('tathbit','review_far')),0),
             round(avg(safety_percentage) filter(where safety_percentage is not null),1),
             (select jsonb_build_object('date',session_date,'start_surah',start_surah,'start_ayah',start_ayah,'end_surah',end_surah,'end_ayah',end_ayah,'pages',pages_count) from rec order by session_date,created_at limit 1),
             (select jsonb_build_object('date',session_date,'start_surah',start_surah,'start_ayah',start_ayah,'end_surah',end_surah,'end_ayah',end_ayah,'pages',pages_count) from rec order by session_date desc,created_at desc limit 1)
        into v_hifz,v_sard,v_tathbit,v_quality,v_first,v_last from rec;

      select coalesce(sum(t.target) filter(where t.phase_type='hifz'),0),
             coalesce(sum(t.target) filter(where t.phase_type='sard'),0)
        into v_target,v_sard_target
        from (
          select ph.phase_type,
            case when v_multi then halaqati_plan_private.month_nominal_target(
              coalesce(ps.target_pages_override,ps.frozen_target_pages,ph.target_pages,
                       case when ph.goal_mode='juz' then ph.target_units*20 else null end,0),
              greatest(ph.start_date,p.start_date),least(ph.end_date,p.end_date),
              coalesce(nullif(ph.schedule_weekdays,'{}'::smallint[]),p.schedule_weekdays),
              NULL::smallint,v_from,v_until
            ) else coalesce(ps.target_pages_override,ps.frozen_target_pages,ph.target_pages,
                       case when ph.goal_mode='juz' then ph.target_units*20 else null end,0) end as target
          from public.smart_plan_phases ph
          left join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=s.id
          where ph.plan_id=p.id and ph.status<>'archived'
        ) t;
      if v_multi and (p.plan_type='tathbit' or not exists (
        select 1 from public.smart_plan_phases ph where ph.plan_id=p.id and ph.phase_type='hifz' and ph.status<>'archived'
      )) then
        v_target := halaqati_plan_private.month_nominal_target(p.target_pages,p.start_date,p.end_date,
                            p.schedule_weekdays,p.catch_up_weekday::smallint,v_from,v_until);
      elsif not v_multi then
        v_target := coalesce(nullif(v_target,0),p.target_pages,0);
      end if;

      select count(*) filter(where ar.status::text in ('present','late')),
             count(*) filter(where ar.status::text='absent')
        into v_present,v_absent
        from public.attendance_records ar
        join public.sessions se on se.id=ar.session_id and se.halaqa_id=p.halaqa_id
          and (case when v_multi then se.status='closed' else se.status<>'cancelled' end)
       where ar.student_id=s.id and se.session_date between v_from and v_until;

      insert into public.smart_plan_month_archives(
        student_id,halaqa_id,source_plan_id,period_month,plan_type,plan_title,
        target_pages,done_pages,sard_target_pages,sard_done_pages,
        attendance_present,attendance_absent,quality_percent,start_anchor,end_anchor,snapshot,created_by
      ) values (
        s.id,p.halaqa_id,p.id,v_period,p.plan_type,p.title,
        coalesce(v_target,0),case when p.plan_type='tathbit' then coalesce(v_tathbit,0) else coalesce(v_hifz,0) end,
        coalesce(v_sard_target,0),coalesce(v_sard,0),coalesce(v_present,0),coalesce(v_absent,0),v_quality,v_first,v_last,
        jsonb_build_object(
          'scope_type',p.scope_type,'category_id',p.category_id,'student_id',p.student_id,
          'start_date',p.start_date,'end_date',p.end_date,'status',p.status,
          'period_start',v_from,'period_end',v_until,'whole_plan_target_pages',p.target_pages,
          'plan_period_basis',case when v_multi then 'fixed_duration_month' else 'original_month' end,
          'monthly_target_basis',case when v_multi then 'nominal_scheduled_day_share' else 'whole_month_goal' end,
          'activities',case when p.plan_type='tathbit' then jsonb_build_array(
            jsonb_build_object('key','tathbit','target_pages',coalesce(v_target,0),'done_pages',coalesce(v_tathbit,0))
          ) else jsonb_build_array(
            jsonb_build_object('key','hifz','target_pages',coalesce(v_target,0),'done_pages',coalesce(v_hifz,0)),
            jsonb_build_object('key','sard','target_pages',coalesce(v_sard_target,0),'done_pages',coalesce(v_sard,0))
          ) end
        ),auth.uid()
      ) on conflict(student_id,source_plan_id,period_month) do update set
        target_pages=excluded.target_pages,done_pages=excluded.done_pages,
        sard_target_pages=excluded.sard_target_pages,sard_done_pages=excluded.sard_done_pages,
        attendance_present=excluded.attendance_present,attendance_absent=excluded.attendance_absent,
        quality_percent=excluded.quality_percent,start_anchor=excluded.start_anchor,end_anchor=excluded.end_anchor,
        snapshot=excluded.snapshot,archived_at=now();
      v_count := v_count+1;
    end loop;
    END LOOP;

    IF p.end_date < v_month_start THEN
    update public.smart_plans
       set status='completed', period_month=case when v_multi then period_month else coalesce(p.period_month,date_trunc('month',p.start_date)::date) end, frozen_at=coalesce(frozen_at,now()),
           frozen_summary=coalesce(frozen_summary,'{}'::jsonb) || jsonb_build_object('rc18_archived',true,'archived_at',now()),
           updated_at=now(), revision=revision+1
     where id=p.id and status in ('active','completed');

    update public.smart_plan_phases
       set status='completed', completed_at=coalesce(completed_at,now()), updated_at=now(), revision=revision+1
     where plan_id=p.id and status not in ('completed','archived','paused');
    END IF;
  end loop;

  return jsonb_build_object('archived_rows',v_count,'through',v_month_start-1);
end;
$$;
revoke all on function public.rc18_archive_finished_plans(date) from public, anon;
grant execute on function public.rc18_archive_finished_plans(date) to authenticated;
COMMIT;
