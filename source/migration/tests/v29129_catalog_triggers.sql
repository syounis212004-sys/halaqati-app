-- Catalog-only extension; synthetic data only. Real trigger and legacy function bodies.
SET search_path=public,extensions;
SET check_function_bodies=off;
CREATE SEQUENCE IF NOT EXISTS management_audit_log_id_seq;
CREATE TABLE public."management_audit_log" (
"id" bigint DEFAULT nextval('management_audit_log_id_seq'::regclass) NOT NULL,
"actor_id" uuid DEFAULT auth.uid(),
"entity_table" text NOT NULL,
"entity_id" text,
"action" text NOT NULL,
"before_data" jsonb,
"after_data" jsonb,
"created_at" timestamp with time zone DEFAULT now() NOT NULL
);
CREATE TABLE public."smart_plan_month_archives" (
"id" uuid DEFAULT gen_random_uuid() NOT NULL,
"student_id" uuid NOT NULL,
"halaqa_id" uuid NOT NULL,
"source_plan_id" uuid,
"period_month" date NOT NULL,
"plan_type" text NOT NULL,
"plan_title" text NOT NULL,
"target_pages" numeric(10,2) DEFAULT 0 NOT NULL,
"done_pages" numeric(10,2) DEFAULT 0 NOT NULL,
"sard_target_pages" numeric(10,2) DEFAULT 0 NOT NULL,
"sard_done_pages" numeric(10,2) DEFAULT 0 NOT NULL,
"attendance_present" integer DEFAULT 0 NOT NULL,
"attendance_absent" integer DEFAULT 0 NOT NULL,
"quality_percent" numeric(7,2),
"start_anchor" jsonb,
"end_anchor" jsonb,
"snapshot" jsonb DEFAULT '{}'::jsonb NOT NULL,
"archived_at" timestamp with time zone DEFAULT now() NOT NULL,
"created_by" uuid DEFAULT auth.uid()
);
CREATE TABLE public."monthly_award_exclusions" (
"month" date NOT NULL,
"student_id" uuid NOT NULL,
"reason" text NOT NULL,
"excluded_by" uuid,
"created_at" timestamp with time zone DEFAULT now() NOT NULL
);
ALTER TABLE public."management_audit_log" ADD CONSTRAINT "management_audit_log_pkey" PRIMARY KEY (id);
ALTER TABLE public."monthly_award_exclusions" ADD CONSTRAINT "monthly_award_exclusions_pkey" PRIMARY KEY (month, student_id);
ALTER TABLE public."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_pkey" PRIMARY KEY (id);
ALTER TABLE public."smart_plan_month_archives" ADD CONSTRAINT "smart_plan_month_archives_student_id_source_plan_id_period__key" UNIQUE (student_id, source_plan_id, period_month);
CREATE UNIQUE INDEX monthly_awards_uq ON public.monthly_awards USING btree (month, scope, student_id);
CREATE OR REPLACE FUNCTION public.halaqati_normalize_smart_plan_scope_target()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
begin
  if new.scope_type = 'student' then
    new.category_id := null;
  elsif new.scope_type = 'category' then
    new.student_id := null;
  elsif new.scope_type = 'halaqa' then
    new.student_id := null;
    new.category_id := null;
  end if;
  return new;
end;
$function$;
CREATE OR REPLACE FUNCTION public.rc121_protect_issued_certificate()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
begin
  if old.status='issued' then

    if new.certificate_number is distinct from old.certificate_number
       or new.student_id is distinct from old.student_id
       or new.halaqa_id is distinct from old.halaqa_id
       or new.certificate_type is distinct from old.certificate_type
       or new.title is distinct from old.title
       or new.issue_date is distinct from old.issue_date
       or new.source_plan_id is distinct from old.source_plan_id
       or new.source_phase_id is distinct from old.source_phase_id
       or new.template_id is distinct from old.template_id
       or new.start_surah is distinct from old.start_surah
       or new.start_ayah is distinct from old.start_ayah
       or new.end_surah is distinct from old.end_surah
       or new.end_ayah is distinct from old.end_ayah
       or new.start_page is distinct from old.start_page
       or new.end_page is distinct from old.end_page
       or new.pages_count is distinct from old.pages_count
       or new.juz_count is distinct from old.juz_count
       or new.snapshot is distinct from old.snapshot
    then
      raise exception 'RC12.1: issued certificate content is immutable; create a replacement certificate instead';
    end if;

    if new.status not in ('issued','voided') then
      raise exception 'RC12.1: issued certificate can only remain issued or be voided';
    end if;
  end if;

  return new;
end;
$function$;
CREATE OR REPLACE FUNCTION public.rc121_touch_updated_at()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
begin
  new.updated_at := now();
  return new;
end;
$function$;
CREATE OR REPLACE FUNCTION public.rc151_archive_foreign_phases()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
begin
  if new.plan_type = 'tathbit' and (tg_op = 'INSERT' or old.plan_type is distinct from 'tathbit') then
    update public.smart_plan_phases set status = 'archived'
     where plan_id = new.id and status <> 'archived';
  end if;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION public.rc15_normalize_smart_plan()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
begin
  if new.scope_type = 'student' then
    new.category_id := null;
    if coalesce(new.legacy, false) = false
       and exists (select 1 from public.students s where s.id = new.student_id and s.track_code = 'tathbit') then
      new.plan_type := 'tathbit';
      new.review_tier := 'none';
    end if;
  elsif new.scope_type = 'category' then
    new.student_id := null;
  elsif new.scope_type = 'halaqa' then
    new.student_id := null;
    new.category_id := null;
  end if;
  if new.plan_type = 'tathbit' and new.period_month is null then
    new.period_month := date_trunc('month', new.start_date)::date;
  end if;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION public.rc18_audit_management_mutation()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  insert into public.management_audit_log(actor_id,entity_table,entity_id,action,before_data,after_data)
  values(auth.uid(),tg_table_name,coalesce(to_jsonb(new)->>'id',to_jsonb(old)->>'id'),tg_op,
         case when tg_op in ('UPDATE','DELETE') then to_jsonb(old) else null end,
         case when tg_op in ('INSERT','UPDATE') then to_jsonb(new) else null end);
  if tg_op = 'DELETE' then
    return old;
  end if;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION public.rc202_snapshot_plan_before_month_rollover()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_old_month date;
  v_new_month date;
  v_month_end date;
  v_hifz numeric := 0;
  v_sard numeric := 0;
  v_tathbit numeric := 0;
  v_target numeric := 0;
  v_sard_target numeric := 0;
  v_present integer := 0;
  v_absent integer := 0;
  v_quality numeric;
  v_first jsonb;
  v_last jsonb;
  v_phases jsonb;
begin
  if old.scope_type <> 'student' or old.student_id is null then return new; end if;
  v_old_month := date_trunc('month',coalesce(old.period_month,old.start_date))::date;
  v_new_month := date_trunc('month',coalesce(new.period_month,new.start_date))::date;
  if v_old_month is null or v_new_month is null or v_new_month <= v_old_month then return new; end if;
  if exists(select 1 from public.smart_plan_month_archives a where a.student_id=old.student_id and a.source_plan_id=old.id and a.period_month=v_old_month) then return new; end if;
  v_month_end := (v_old_month + interval '1 month - 1 day')::date;
  with rec as (
    select r.*,se.session_date from public.recitation_entries r
    join public.sessions se on se.id=r.session_id and se.status<>'cancelled'
    where r.student_id=old.student_id and se.session_date between v_old_month and v_month_end
      and lower(coalesce(r.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')
  )
  select coalesce(sum(pages_count) filter(where activity_type::text in ('new_hifz','hifz')),0),
         coalesce(sum(pages_count) filter(where activity_type::text='sard'),0),
         coalesce(sum(pages_count) filter(where activity_type::text in ('tathbit','review_far')),0),
         round(avg(safety_percentage) filter(where safety_percentage is not null),1),
         (select jsonb_build_object('date',session_date,'start_surah',start_surah,'start_ayah',start_ayah,'end_surah',end_surah,'end_ayah',end_ayah,'pages',pages_count) from rec order by session_date,created_at limit 1),
         (select jsonb_build_object('date',session_date,'start_surah',start_surah,'start_ayah',start_ayah,'end_surah',end_surah,'end_ayah',end_ayah,'pages',pages_count) from rec order by session_date desc,created_at desc limit 1)
    into v_hifz,v_sard,v_tathbit,v_quality,v_first,v_last from rec;
  v_target := coalesce(old.target_pages,0);
  v_sard_target := case when old.plan_type='tathbit' then 0 else coalesce(nullif(old.settings->>'sard_target_pages','')::numeric,nullif(old.settings->>'rc182_sard_target_pages','')::numeric,nullif(old.settings->>'rc19_sard_target_pages','')::numeric,25) end;
  select count(*) filter(where ar.status::text in ('present','late')),count(*) filter(where ar.status::text='absent') into v_present,v_absent
  from public.attendance_records ar join public.sessions se on se.id=ar.session_id and se.status<>'cancelled'
  where ar.student_id=old.student_id and se.session_date between v_old_month and v_month_end;
  v_phases := case when old.plan_type='tathbit' then jsonb_build_array(jsonb_build_object('order',1,'key','tathbit','title','التثبيت','target_pages',v_target,'done_pages',v_tathbit,'status',case when v_target>0 and v_tathbit>=v_target then 'completed' else 'ended' end)) else jsonb_build_array(jsonb_build_object('order',1,'key','hifz','title','مرحلة الحفظ','target_pages',v_target,'done_pages',v_hifz,'status',case when v_target>0 and v_hifz>=v_target then 'completed' else 'ended' end),jsonb_build_object('order',2,'key','sard','title','مرحلة السرد','target_pages',v_sard_target,'done_pages',v_sard,'status',case when v_sard_target>0 and v_sard>=v_sard_target then 'completed' else 'ended' end)) end;
  insert into public.smart_plan_month_archives(student_id,halaqa_id,source_plan_id,period_month,plan_type,plan_title,target_pages,done_pages,sard_target_pages,sard_done_pages,attendance_present,attendance_absent,quality_percent,start_anchor,end_anchor,snapshot,created_by)
  values(old.student_id,old.halaqa_id,old.id,v_old_month,old.plan_type,coalesce(old.title,'الخطة الشهرية'),v_target,case when old.plan_type='tathbit' then v_tathbit else v_hifz end,v_sard_target,v_sard,v_present,v_absent,v_quality,v_first,v_last,jsonb_build_object('scope_type',old.scope_type,'student_id',old.student_id,'start_date',old.start_date,'end_date',old.end_date,'status',old.status,'recovered_by','rc20_2_rollover_guard','phases',v_phases),auth.uid())
  on conflict(student_id,source_plan_id,period_month) do nothing;
  return new;
end;
$function$;
CREATE OR REPLACE FUNCTION public.rc23_guard_smart_plan_consistency()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'pg_catalog', 'public'
AS $function$
begin
  new.milestone_mode := 'none';
  new.milestone_requires_approval := false;

  if new.scope_type = 'student' and new.student_id is not null and new.status = 'active' then
    if exists (
      select 1 from public.students s
      where s.id = new.student_id and s.status <> 'active'
    ) then
      new.status := 'paused';
    end if;
  end if;
  return new;
end;
$function$;
CREATE OR REPLACE FUNCTION public.rc32_is_observer()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select exists(select 1 from public.profiles p
    where p.id = auth.uid() and p.active = true and p.approval_status = 'approved' and p.role::text = 'observer')
$function$;
CREATE OR REPLACE FUNCTION public.rc46_admin_awards(p_month date, p_scope text DEFAULT 'halaqa'::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if not public.is_admin() then raise exception 'not allowed' using errcode = '42501'; end if;
  return public.rc46_awards_payload(p_month, p_scope, true);
end $function$;
CREATE OR REPLACE FUNCTION public.rc46_approve_awards(p_month date)
 RETURNS boolean
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare m date := date_trunc('month', p_month)::date; o record;
begin
  if not public.is_admin() then raise exception 'not allowed' using errcode = '42501'; end if;
  update public.monthly_award_months set status = 'approved', approved_by = auth.uid(), approved_at = now() where month = m and status = 'draft';
  if not found then return false; end if;
  for o in select id from public.profiles where role::text = 'observer' and active = true and approval_status = 'approved' loop
    insert into public.notifications (recipient_id, sender_id, kind, title, body, source_key, deep_link)
    values (o.id, auth.uid(), 'awards_approved', 'اعتُمد تكريم شهر ' || to_char(m, 'YYYY-MM'),
            'اطّلع على أفضل الطلاب في كل فئة لهذا الشهر.', 'awards:' || m::text, 'home')
    on conflict (recipient_id, source_key) do nothing;
  end loop;
  return true;
end $function$;
CREATE OR REPLACE FUNCTION public.rc46_award_months()
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if not (public.rc32_is_observer() or public.is_admin()) then raise exception 'not allowed' using errcode = '42501'; end if;
  return coalesce((select jsonb_agg(jsonb_build_object('month', am.month, 'status', am.status, 'approved_at', am.approved_at, 'computed_at', am.computed_at) order by am.month desc)
    from public.monthly_award_months am where public.is_admin() or am.status = 'approved'), '[]'::jsonb);
end $function$;
CREATE OR REPLACE FUNCTION public.rc46_awards_payload(p_month date, p_scope text, p_private boolean)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare m date := date_trunc('month', p_month)::date; sc text := case when p_scope = 'category' then 'category' else 'halaqa' end; result jsonb;
begin
  with base as (
    select a.*, s.full_name, s.guardian_phone, s.donor_contact_allowed, h.name as halaqa_name, c.name as category_name,
           case when sc = 'halaqa' then a.halaqa_id end as gh
      from public.monthly_awards a
      join public.students s on s.id = a.student_id
      join public.halaqas h on h.id = a.halaqa_id and h.halaqa_type = 'regular'
      left join public.student_categories c on c.id = a.category_id
     where a.month = m and a.scope = sc and a.track = 'general_hifz' and public.rc48_donor_scope_ok(a.halaqa_id)
  ), groups as (
    select distinct gh, category_id from base
  )
  select jsonb_build_object(
    'month', m, 'scope', sc,
    'status', (select status from public.monthly_award_months where month = m),
    'groups', coalesce((
      select jsonb_agg(jsonb_build_object(
        'halaqa_id', g.gh,
        'halaqa_name', (select max(b.halaqa_name) from base b where b.gh is not distinct from g.gh and b.category_id is not distinct from g.category_id and sc = 'halaqa'),
        'category_id', g.category_id,
        'category_name', coalesce((select max(b.category_name) from base b where b.category_id is not distinct from g.category_id), 'غير مصنف'),
        'students', (select count(*) from base b where b.gh is not distinct from g.gh and b.category_id is not distinct from g.category_id),
        'winners', coalesce((select jsonb_agg(jsonb_build_object(
              'award_id', w.id, 'student_id', w.student_id, 'name', w.full_name, 'rank', w.rank, 'score', w.total_score,
              'hifz_pct', w.hifz_pct, 'sard_pct', w.sard_pct, 'attendance_pct', w.attendance_pct, 'behavior', w.behavior_score,
              'quality', w.quality_score, 'pages', w.pages, 'halaqa_name', w.halaqa_name,
              'contact_allowed', w.donor_contact_allowed,
              'phone', case when p_private or w.donor_contact_allowed then w.guardian_phone end) order by w.rank)
            from base w where w.gh is not distinct from g.gh and w.category_id is not distinct from g.category_id and w.rank is not null), '[]'::jsonb),
        'best_miss', case when p_private then (select jsonb_build_object('name', x.full_name, 'score', x.total_score, 'reason', x.reason)
                from base x where x.gh is not distinct from g.gh and x.category_id is not distinct from g.category_id and x.rank is null
                order by x.total_score desc nulls last limit 1) end
      ) order by g.gh, g.category_id) from groups g), '[]'::jsonb),
    'tathbit', '[]'::jsonb
  ) into result;
  return result;
end $function$;
CREATE OR REPLACE FUNCTION public.rc46_compute_awards(p_month date DEFAULT (date_trunc('month'::text, (CURRENT_DATE - '1 day'::interval)))::date)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare m date := date_trunc('month', p_month)::date; me date := (date_trunc('month', p_month) + interval '1 month - 1 day')::date;
        v_status text; n_rows int; n_win int; v_run timestamptz := clock_timestamp();
begin
  if auth.uid() is not null and not public.is_admin() then raise exception 'not allowed' using errcode = '42501'; end if;
  select status into v_status from public.monthly_award_months where month = m;
  if v_status = 'approved' then raise exception 'month already approved' using errcode = 'P0001'; end if;
  insert into public.monthly_award_months(month, status, computed_at) values (m, 'draft', now())
    on conflict (month) do update set computed_at = now();

  insert into public.monthly_awards (month, scope, halaqa_id, category_id, student_id, track, rank, eligible, total_score,
        hifz_pct, sard_pct, tathbit_pct, attendance_pct, behavior_score, quality_score, pages, unexcused_absences, reason, run_at)
  with st as (
    select s.id, s.halaqa_id, s.category_id, s.track_code
      from public.students s
     where s.status = 'active' and s.withdrawn_at is null and s.halaqa_id is not null
       and not exists (select 1 from public.monthly_award_exclusions x where x.month = m and x.student_id = s.id)
  ), calc as (
    select st.*,
      hp.tgt as hifz_tgt, sp2.tgt as sard_tgt, tp.tgt as tath_tgt,
      coalesce(hd.v,0) as hifz_done, coalesce(sd.v,0) as sard_done, coalesce(td.v,0) as tath_done,
      att.present_n, att.absent_n, att.excused_n,
      beh.v as behavior, q.v as quality
    from st
    left join lateral (
      select coalesce(ps.target_pages_override, ph.target_pages) tgt, ph.start_date, ph.end_date
        from public.smart_plans sp join public.smart_plan_phases ph on ph.plan_id = sp.id and ph.phase_type = 'hifz' and ph.start_date >= m and ph.end_date <= me
        left join public.smart_plan_phase_states ps on ps.phase_id = ph.id and ps.student_id = sp.student_id
       where sp.student_id = st.id and coalesce(sp.legacy,false) = false and sp.scope_type = 'student' and sp.plan_type = 'hifz'
       order by (ph.status = 'archived'), sp.updated_at desc limit 1) hp on st.track_code <> 'tathbit'
    left join lateral (
      select coalesce(ps.target_pages_override, ph.target_pages) tgt, ph.start_date, ph.end_date
        from public.smart_plans sp join public.smart_plan_phases ph on ph.plan_id = sp.id and ph.phase_type = 'sard' and ph.start_date >= m and ph.end_date <= me
        left join public.smart_plan_phase_states ps on ps.phase_id = ph.id and ps.student_id = sp.student_id
       where sp.student_id = st.id and coalesce(sp.legacy,false) = false and sp.scope_type = 'student' and sp.plan_type = 'hifz'
       order by (ph.status = 'archived'), sp.updated_at desc limit 1) sp2 on st.track_code <> 'tathbit'
    left join lateral (
      select p.target_pages tgt, p.frozen_summary from public.smart_plans p
       where p.student_id = st.id and p.plan_type = 'tathbit' and p.period_month = m and coalesce(p.legacy,false) = false
       order by p.updated_at desc limit 1) tp on st.track_code = 'tathbit'
    left join lateral (
      select sum(re.pages_count) v from public.recitation_entries re join public.sessions se on se.id = re.session_id
       where re.student_id = st.id and re.activity_type::text = 'new_hifz' and se.status <> 'cancelled'
         and se.session_date between hp.start_date and hp.end_date
         and lower(coalesce(re.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')) hd on true
    left join lateral (
      select case when count(*) filter (where re.start_page is not null and re.end_page is not null) > 0
                  then greatest(max(re.end_page) - min(re.start_page) + 1, 0) else coalesce(sum(re.pages_count),0) end v
        from public.recitation_entries re join public.sessions se on se.id = re.session_id
       where re.student_id = st.id and re.activity_type::text = 'sard' and se.status <> 'cancelled'
         and se.session_date between sp2.start_date and sp2.end_date
         and lower(coalesce(re.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')) sd on true
    left join lateral (
      select sum(re.pages_count) v from public.recitation_entries re join public.sessions se on se.id = re.session_id
       where re.student_id = st.id and re.activity_type::text in ('tathbit','review_far') and se.status <> 'cancelled'
         and se.session_date between m and me
         and lower(coalesce(re.evaluation::text,'')) not in ('repeat','weak','إعادة','ضعيف')) td on true
    left join lateral (
      select count(*) filter (where ar.status::text in ('present','late')) present_n,
             count(*) filter (where ar.status::text = 'absent') absent_n,
             count(*) filter (where ar.status::text = 'excused') excused_n
        from public.attendance_records ar join public.sessions se on se.id = ar.session_id
       where ar.student_id = st.id and se.session_date between m and me and se.status <> 'cancelled' and se.halaqa_id = st.halaqa_id) att on true
    left join lateral (
      select avg(case n.behavior::text when 'excellent' then 100 when 'good' then 85 when 'normal' then 70 when 'needs_attention' then 40 when 'warning' then 20 end) v
        from public.student_daily_notes n join public.sessions se on se.id = n.session_id
       where n.student_id = st.id and se.session_date between m and me and se.status <> 'cancelled') beh on true
    left join lateral (
      select avg(re.safety_percentage) v from public.recitation_entries re join public.sessions se on se.id = re.session_id
       where re.student_id = st.id and se.session_date between m and me and se.status <> 'cancelled'
         and re.safety_percentage is not null
         and not (re.evaluation::text = 'not_rated' and coalesce(re.pages_count,0) = 0 and re.safety_percentage = 0)) q on true
  ), sc as (
    select calc.*,
      case when hifz_tgt > 0 then hifz_done * 100.0 / hifz_tgt end as hifz_pct,
      case when sard_tgt > 0 then sard_done * 100.0 / sard_tgt end as sard_pct,
      case when tath_tgt > 0 then tath_done * 100.0 / tath_tgt end as tath_pct,
      case when coalesce(present_n,0) + coalesce(absent_n,0) > 0 then coalesce(present_n,0) * 100.0 / (coalesce(present_n,0) + coalesce(absent_n,0)) else 0 end as att_pct,
      coalesce(behavior, 70) as beh_score, coalesce(quality, 0) as qual_score,
      coalesce(absent_n,0) as unexcused
    from calc
  ), scored as (
    select sc.*,
      round((40 * least(coalesce(hifz_pct,0),100) / 100 + 30 * least(coalesce(sard_pct,0),100) / 100
            + 10 * att_pct / 100 + 10 * beh_score / 100 + 10 * qual_score / 100)::numeric, 2) as total,
      (track_code <> 'tathbit' and hifz_pct > 90 and sard_pct >= 100 and unexcused <= 2) as ok
    from sc
  ), scoped as (
    select scored.*, s.scope from scored cross join (values ('halaqa'), ('category')) s(scope)
  ), ranked as (
    select scoped.*,
      case when ok then row_number() over (
        partition by scope, (case when scope = 'halaqa' then halaqa_id end), category_id, ok
        order by total desc, (coalesce(hifz_done,0) + coalesce(sard_done,0)) desc, qual_score desc, beh_score desc, att_pct desc, id) end as rn
    from scoped
  )
  select m, scope, halaqa_id, category_id, id, case when track_code = 'tathbit' then 'tathbit' else 'general_hifz' end,
         case when ok and rn <= 3 then rn::int end, coalesce(ok,false), total,
         round(hifz_pct::numeric,1), round(sard_pct::numeric,1), round(tath_pct::numeric,1), round(att_pct::numeric,1),
         round(beh_score::numeric,1), round(qual_score::numeric,1), round((coalesce(hifz_done,0) + coalesce(sard_done,0) + coalesce(tath_done,0))::numeric,2), unexcused,
         case when track_code = 'tathbit' then null else nullif(concat_ws(' · ',
              case when hifz_tgt is null then 'لا خطة حفظ' when coalesce(hifz_pct,0) <= 90 then 'الحفظ ' || round(coalesce(hifz_pct,0)) || '٪ (يلزم أكثر من 90٪)' end,
              case when sard_tgt is null then 'لا خطة سرد' when coalesce(sard_pct,0) < 100 then 'السرد ' || round(coalesce(sard_pct,0)) || '٪ (يلزم 100٪)' end,
              case when unexcused > 2 then 'غياب ' || unexcused || ' جلسات (الحد 2)' end), '') end,
         v_run
    from ranked
  on conflict (month, scope, student_id) do update set
    halaqa_id = excluded.halaqa_id, category_id = excluded.category_id, track = excluded.track, rank = excluded.rank,
    eligible = excluded.eligible, total_score = excluded.total_score, hifz_pct = excluded.hifz_pct, sard_pct = excluded.sard_pct,
    tathbit_pct = excluded.tathbit_pct, attendance_pct = excluded.attendance_pct, behavior_score = excluded.behavior_score,
    quality_score = excluded.quality_score, pages = excluded.pages, unexcused_absences = excluded.unexcused_absences,
    reason = excluded.reason, run_at = excluded.run_at;
  get diagnostics n_rows = row_count;
  update public.monthly_awards set rank = null, eligible = false, reason = 'استُبعد من هذا الحساب'
   where month = m and (run_at is null or run_at < v_run);
  select count(*) into n_win from public.monthly_awards where month = m and scope = 'halaqa' and rank = 1;
  return jsonb_build_object('month', m, 'rows', n_rows, 'first_place_halaqa_scope', n_win);
end $function$;
CREATE OR REPLACE FUNCTION public.rc46_cron_compute()
 RETURNS jsonb
 LANGUAGE sql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select public.rc46_compute_awards((date_trunc('month', current_date - interval '1 day'))::date)
$function$;
CREATE OR REPLACE FUNCTION public.rc46_donor_awards(p_month date, p_scope text DEFAULT 'halaqa'::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if not (public.rc32_is_observer() or public.is_admin()) then raise exception 'not allowed' using errcode = '42501'; end if;
  if not public.is_admin() and not exists (select 1 from public.monthly_award_months where month = date_trunc('month', p_month)::date and status = 'approved') then
    raise exception 'month not approved' using errcode = 'P0001';
  end if;
  return public.rc46_awards_payload(p_month, p_scope, false);
end $function$;
CREATE OR REPLACE FUNCTION public.rc46_exclude_award(p_month date, p_student uuid, p_reason text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare m date := date_trunc('month', p_month)::date;
begin
  if not public.is_admin() then raise exception 'not allowed' using errcode = '42501'; end if;
  if char_length(btrim(coalesce(p_reason, ''))) < 3 then raise exception 'reason required' using errcode = 'P0001'; end if;
  insert into public.monthly_award_exclusions(month, student_id, reason, excluded_by) values (m, p_student, btrim(p_reason), auth.uid())
    on conflict (month, student_id) do update set reason = excluded.reason, excluded_by = excluded.excluded_by, created_at = now();
  return public.rc46_compute_awards(m);
end $function$;
CREATE OR REPLACE FUNCTION public.rc46_set_donor_contact(p_student uuid, p_allowed boolean)
 RETURNS boolean
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if not public.is_admin() then raise exception 'not allowed' using errcode = '42501'; end if;
  update public.students set donor_contact_allowed = coalesce(p_allowed, false) where id = p_student;
  return found;
end $function$;
CREATE OR REPLACE FUNCTION public.rc48_donor_scope_ok(p_halaqa uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public', 'pg_temp'
AS $function$
  select case
    when public.is_admin() then true
    when public.rc50_is_guardian() then p_halaqa in (select public.rc50_guardian_halaqas())
    when not public.rc32_is_observer() then false
    when not exists (select 1 from public.donor_halaqas d where d.donor_id = auth.uid() and d.active) then true
    else exists (select 1 from public.donor_halaqas d where d.donor_id = auth.uid() and d.active and d.halaqa_id = p_halaqa)
  end
$function$;
CREATE OR REPLACE FUNCTION public.rc50_guardian_halaqas()
 RETURNS SETOF uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public', 'pg_temp'
AS $function$
  select s.halaqa_id from public.student_guardians sg join public.students s on s.id = sg.student_id
   where sg.guardian_id = auth.uid() and s.status = 'active' and s.halaqa_id is not null
  union select m.halaqa_id from public.student_halaqa_memberships m
          join public.students s on s.id = m.student_id join public.student_guardians sg on sg.student_id = s.id
   where sg.guardian_id = auth.uid() and s.status = 'active' and m.status = 'active' and m.ended_at is null
$function$;
CREATE OR REPLACE FUNCTION public.rc50_is_guardian()
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public', 'pg_temp'
AS $function$
  select exists(select 1 from public.profiles p where p.id = auth.uid() and p.active = true and p.approval_status = 'approved' and p.role::text = 'guardian')
$function$;
CREATE OR REPLACE FUNCTION public.smart_plan_set_updated_at()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   begin
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     new.updated_at := now();
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       new.revision := old.revision + 1;
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         new.created_by := old.created_by;
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           new.created_at := old.created_at;
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             return new;
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             end;
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             $function$;
CREATE OR REPLACE FUNCTION public.touch_notification_updated_at()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$ begin new.updated_at=now(); return new; end; $function$;
CREATE SCHEMA halaqati_repair_private;
CREATE OR REPLACE FUNCTION halaqati_repair_private.guard_plan_program_scope()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'pg_catalog', 'public'
AS $function$
BEGIN
 IF EXISTS (SELECT 1 FROM public.halaqas h WHERE h.id=NEW.halaqa_id AND coalesce(h.halaqa_type,'regular')<>'regular') THEN
   RAISE EXCEPTION 'خطط الحفظ غير متاحة لهذا البرنامج في الإصدار الحالي' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $function$;
CREATE TRIGGER trg_certificates_protect_issued BEFORE UPDATE ON public.certificates FOR EACH ROW EXECUTE FUNCTION rc121_protect_issued_certificate();
CREATE TRIGGER trg_certificates_touch BEFORE UPDATE ON public.certificates FOR EACH ROW EXECUTE FUNCTION rc121_touch_updated_at();
CREATE TRIGGER notifications_touch_updated_at BEFORE UPDATE ON public.notifications FOR EACH ROW EXECUTE FUNCTION touch_notification_updated_at();
CREATE TRIGGER rc151_archive_foreign_phases AFTER INSERT OR UPDATE OF plan_type ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc151_archive_foreign_phases();
CREATE TRIGGER rc15_normalize_smart_plan BEFORE INSERT OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc15_normalize_smart_plan();
CREATE TRIGGER rc18_audit_smart_plans AFTER INSERT OR DELETE OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc18_audit_management_mutation();
CREATE TRIGGER rc202_snapshot_plan_before_month_rollover BEFORE UPDATE OF start_date, end_date, period_month ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc202_snapshot_plan_before_month_rollover();
CREATE TRIGGER rc23_guard_smart_plan_consistency BEFORE INSERT OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION rc23_guard_smart_plan_consistency();
CREATE TRIGGER smart_plans_set_updated_at BEFORE UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION smart_plan_set_updated_at();
CREATE TRIGGER trg_halaqati_normalize_smart_plan_scope_target BEFORE INSERT OR UPDATE OF scope_type, student_id, category_id ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION halaqati_normalize_smart_plan_scope_target();
CREATE TRIGGER zz_halaqati_guard_plan_program_scope BEFORE INSERT OR UPDATE OF halaqa_id ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION halaqati_repair_private.guard_plan_program_scope();
SET check_function_bodies=on;
