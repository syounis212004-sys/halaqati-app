-- UI-002 CANDIDATE ONLY. Apply only to disposable staging, then owner-approved production.
-- No data edits during installation; preserve historical plan types on status/metadata updates.
BEGIN;
CREATE OR REPLACE FUNCTION public.rc15_normalize_smart_plan()
RETURNS trigger LANGUAGE plpgsql SET search_path TO 'public' AS $function$
BEGIN
  IF TG_OP='UPDATE' AND (OLD.status IN ('archived','completed') OR OLD.frozen_at IS NOT NULL)
     AND (NEW.plan_type IS DISTINCT FROM OLD.plan_type OR NEW.scope_type IS DISTINCT FROM OLD.scope_type
          OR NEW.student_id IS DISTINCT FROM OLD.student_id) THEN
    RAISE EXCEPTION 'لا يمكن إعادة تصنيف خطة تاريخية' USING ERRCODE='23514';
  END IF;
  IF NEW.scope_type='student' THEN
    NEW.category_id:=NULL;
    -- Insertion/new ownership retains normal track normalization. An unchanged owner
    -- must never cause a status-only update to relabel historic general memorization.
    IF coalesce(NEW.legacy,false)=false
       AND (TG_OP='INSERT' OR NEW.student_id IS DISTINCT FROM OLD.student_id
            OR NEW.scope_type IS DISTINCT FROM OLD.scope_type OR NEW.plan_type IS DISTINCT FROM OLD.plan_type)
       AND EXISTS(SELECT 1 FROM public.students s WHERE s.id=NEW.student_id AND s.track_code='tathbit') THEN
      NEW.plan_type:='tathbit';
      NEW.review_tier:='none';
    ELSIF coalesce(NEW.legacy,false)=false AND NEW.plan_type<>'tathbit'
          AND NEW.status IN ('active','draft')
          AND EXISTS(SELECT 1 FROM public.students s WHERE s.id=NEW.student_id AND s.track_code='tathbit') THEN
      RAISE EXCEPTION 'تغير مسار الطالب؛ لا يمكن تنشيط خطة الحفظ السابقة' USING ERRCODE='PT409';
    END IF;
  ELSIF NEW.scope_type='category' THEN NEW.student_id:=NULL;
  ELSIF NEW.scope_type='halaqa' THEN NEW.student_id:=NULL; NEW.category_id:=NULL;
  END IF;
  IF NEW.plan_type='tathbit' AND NEW.period_month IS NULL
     AND (TG_OP='INSERT' OR NEW.plan_type IS DISTINCT FROM OLD.plan_type) THEN
    NEW.period_month:=date_trunc('month',NEW.start_date)::date;
  END IF;
  RETURN NEW;
END $function$;

-- Only invoked after the caller has locked the student & validated its scope. The
-- function cannot be executed directly by API roles. Archive all elapsed slices of
-- one exact individual plan; existing archive rows are immutable. No phase mutation.
CREATE OR REPLACE FUNCTION halaqati_stability_private.archive_individual_plan(p_plan_id uuid,p_day date)
RETURNS jsonb LANGUAGE plpgsql SET search_path='' AS $archive$
DECLARE
 p public.smart_plans%rowtype;
 v_month date;
 v_period date;
 v_from date;
 v_until date;
 v_nominal_until date;
 v_multi boolean;
 v_hifz numeric;
 v_sard numeric;
 v_tathbit numeric;
 v_quality numeric;
 v_target numeric;
 v_sard_target numeric;
 v_present integer;
 v_absent integer;
 v_first jsonb;
 v_last jsonb;
 v_rows integer;
BEGIN
 SELECT * INTO p FROM public.smart_plans sp WHERE sp.id=p_plan_id FOR UPDATE;
 IF NOT FOUND OR p.scope_type<>'student' OR p.student_id IS NULL OR coalesce(p.legacy,false) THEN
   RAISE EXCEPTION 'الخطة الفردية غير قابلة للأرشفة الآمنة' USING ERRCODE='22023';
 END IF;
 IF p_day IS NULL OR p_day>(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date THEN
   RAISE EXCEPTION 'تاريخ الأرشفة غير صالح' USING ERRCODE='22023';
 END IF;
 IF p.status NOT IN ('archived','completed') AND p.frozen_at IS NULL THEN
   v_multi:=date_trunc('month',p.start_date::timestamp)<>date_trunc('month',p.end_date::timestamp);
   -- The old whole-plan archive may already contain totals for every month. Never
   -- create overlapping slices next to it; require explicit audited correction.
   IF v_multi AND EXISTS(SELECT 1 FROM public.smart_plan_month_archives ar
        WHERE ar.source_plan_id=p.id AND coalesce(ar.snapshot->>'plan_period_basis','')<>'fixed_duration_month') THEN
     RAISE EXCEPTION 'توجد أرشفة سابقة لكامل الخطة؛ تحتاج مراجعة قبل حفظ الفترات' USING ERRCODE='PT409';
   END IF;
   FOR v_month IN SELECT g::date FROM generate_series(
      date_trunc('month',p.start_date::timestamp),
      date_trunc('month',least(p.end_date,p_day)::timestamp),interval '1 month') g
   LOOP
     v_period:=CASE WHEN v_multi THEN v_month ELSE coalesce(p.period_month,v_month) END;
     IF EXISTS(SELECT 1 FROM public.smart_plan_month_archives ar WHERE ar.source_plan_id=p.id
               AND ar.student_id=p.student_id AND ar.period_month=v_period) THEN CONTINUE; END IF;
     v_from:=greatest(v_month,p.start_date);
     v_nominal_until:=least((v_month+interval '1 month - 1 day')::date,p.end_date);
     v_until:=least(p_day,v_nominal_until);
     -- A future-starting plan in the current month has no past evidence to freeze.
     IF v_until<v_from THEN CONTINUE; END IF;
     WITH rec AS (
       SELECT r.*,se.session_date FROM public.recitation_entries r
       JOIN public.sessions se ON se.id=r.session_id AND se.halaqa_id=p.halaqa_id
       WHERE r.student_id=p.student_id AND se.session_date BETWEEN v_from AND v_until
         AND se.status<>'cancelled'
         AND lower(coalesce(r.evaluation::text,'')) NOT IN ('repeat','weak','إعادة','ضعيف')
         AND (r.plan_id=p.id OR EXISTS(SELECT 1 FROM public.smart_plan_phases ph WHERE ph.id=r.phase_id AND ph.plan_id=p.id))
     )
     SELECT coalesce(sum(pages_count) FILTER(WHERE activity_type::text='new_hifz'),0),
            coalesce(sum(pages_count) FILTER(WHERE activity_type::text='sard'),0),
            coalesce(sum(pages_count) FILTER(WHERE activity_type::text IN ('tathbit','review_far')),0),
            round(avg(safety_percentage) FILTER(WHERE safety_percentage IS NOT NULL),1),
            (SELECT jsonb_build_object('date',session_date,'start_surah',start_surah,'start_ayah',start_ayah,
             'end_surah',end_surah,'end_ayah',end_ayah,'pages',pages_count) FROM rec ORDER BY session_date,created_at,id LIMIT 1),
            (SELECT jsonb_build_object('date',session_date,'start_surah',start_surah,'start_ayah',start_ayah,
             'end_surah',end_surah,'end_ayah',end_ayah,'pages',pages_count) FROM rec ORDER BY session_date DESC,created_at DESC,id DESC LIMIT 1)
     INTO v_hifz,v_sard,v_tathbit,v_quality,v_first,v_last FROM rec;
     SELECT coalesce(sum(t.target) FILTER(WHERE t.phase_type='hifz'),0),
            coalesce(sum(t.target) FILTER(WHERE t.phase_type='sard'),0)
     INTO v_target,v_sard_target FROM (
       SELECT ph.phase_type,
        CASE WHEN v_multi THEN halaqati_plan_private.month_nominal_target(
          coalesce(ps.target_pages_override,ps.frozen_target_pages,ph.target_pages,
                   CASE WHEN ph.goal_mode='juz' THEN ph.target_units*20 ELSE NULL END,0),
          greatest(ph.start_date,p.start_date),least(ph.end_date,p.end_date),
          coalesce(nullif(ph.schedule_weekdays,'{}'::smallint[]),p.schedule_weekdays),
          NULL::smallint,v_from,v_nominal_until)
        ELSE coalesce(ps.target_pages_override,ps.frozen_target_pages,ph.target_pages,
                   CASE WHEN ph.goal_mode='juz' THEN ph.target_units*20 ELSE NULL END,0) END AS target
       FROM public.smart_plan_phases ph
       LEFT JOIN public.smart_plan_phase_states ps ON ps.phase_id=ph.id AND ps.student_id=p.student_id
       WHERE ph.plan_id=p.id AND ph.status<>'archived'
     ) t;
     IF v_multi AND (p.plan_type='tathbit' OR NOT EXISTS(SELECT 1 FROM public.smart_plan_phases ph
            WHERE ph.plan_id=p.id AND ph.phase_type='hifz' AND ph.status<>'archived')) THEN
       v_target:=halaqati_plan_private.month_nominal_target(p.target_pages,p.start_date,p.end_date,p.schedule_weekdays,p.catch_up_weekday,v_from,v_nominal_until);
     ELSIF NOT v_multi THEN v_target:=coalesce(nullif(v_target,0),p.target_pages,0);
     END IF;
     SELECT count(*) FILTER(WHERE ar.status::text IN ('present','late')),
            count(*) FILTER(WHERE ar.status::text='absent')
     INTO v_present,v_absent FROM public.attendance_records ar
     JOIN public.sessions se ON se.id=ar.session_id AND se.halaqa_id=p.halaqa_id
     WHERE ar.student_id=p.student_id AND se.session_date BETWEEN v_from AND v_until AND se.status<>'cancelled';
     INSERT INTO public.smart_plan_month_archives(student_id,halaqa_id,source_plan_id,period_month,plan_type,plan_title,
       target_pages,done_pages,sard_target_pages,sard_done_pages,attendance_present,attendance_absent,quality_percent,
       start_anchor,end_anchor,snapshot,created_by)
     VALUES(p.student_id,p.halaqa_id,p.id,v_period,p.plan_type,p.title,
       v_target,CASE WHEN p.plan_type='tathbit' THEN v_tathbit ELSE v_hifz END,v_sard_target,v_sard,
       v_present,v_absent,v_quality,v_first,v_last,
       jsonb_build_object('scope_type',p.scope_type,'student_id',p.student_id,'start_date',p.start_date,'end_date',p.end_date,
        'status',p.status,'period_start',v_from,'period_end',v_until,'whole_plan_target_pages',p.target_pages,
        'plan_period_basis',CASE WHEN v_multi THEN 'fixed_duration_month' ELSE 'original_month' END,
        'monthly_target_basis',CASE WHEN v_multi THEN 'nominal_scheduled_day_share' ELSE 'whole_month_goal' END,
        'capture_basis','explicit_individual_archive','recorded_through',v_until,'partial_period',v_until<v_nominal_until,
        'evidence_basis','explicit_plan_or_phase','activities',CASE WHEN p.plan_type='tathbit' THEN jsonb_build_array(
          jsonb_build_object('key','tathbit','target_pages',v_target,'done_pages',v_tathbit))
        ELSE jsonb_build_array(jsonb_build_object('key','hifz','target_pages',v_target,'done_pages',v_hifz),
          jsonb_build_object('key','sard','target_pages',v_sard_target,'done_pages',v_sard)) END),auth.uid())
     ON CONFLICT(student_id,source_plan_id,period_month) DO NOTHING;
   END LOOP;
   UPDATE public.smart_plans SET status='archived',updated_at=now(),revision=revision+1
    WHERE id=p.id;
   p.status:='archived';
 END IF;
 SELECT count(*) INTO v_rows FROM public.smart_plan_month_archives ar WHERE ar.source_plan_id=p.id;
 RETURN jsonb_build_object('plan_id',p.id,'status',p.status,'snapshot_rows',v_rows);
END $archive$;
REVOKE ALL ON FUNCTION halaqati_stability_private.archive_individual_plan(uuid,date) FROM PUBLIC,anon,authenticated;

-- Retain the existing RPC name/return keys and legacy/shared path. The improved
-- individual path never runs the global rollover pass; it snapshots only its target.
CREATE OR REPLACE FUNCTION public.rc201_archive_plan_with_snapshot(p_plan_id uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $function$
DECLARE
 p public.smart_plans%rowtype;
 s public.students%rowtype;
 v_archive jsonb;
 v_rows integer;
BEGIN
 IF auth.uid() IS NULL THEN RAISE EXCEPTION 'authentication required' USING ERRCODE='42501'; END IF;
 PERFORM pg_advisory_xact_lock(hashtext('halaqati:rc152_roll_tathbit_months_core'));
 SELECT * INTO p FROM public.smart_plans WHERE id=p_plan_id;
 IF NOT FOUND OR NOT coalesce(public.can_manage_halaqa(p.halaqa_id),false)
    OR NOT EXISTS(SELECT 1 FROM public.halaqas h WHERE h.id=p.halaqa_id
       AND public.assoc_ok(h.association_id) AND public.assoc_writable(h.association_id)) THEN
   RAISE EXCEPTION 'plan access denied' USING ERRCODE='42501';
 END IF;
 IF p.scope_type='student' THEN
   SELECT * INTO s FROM public.students WHERE id=p.student_id FOR UPDATE;
   IF NOT FOUND OR s.halaqa_id IS DISTINCT FROM p.halaqa_id
      OR s.association_id IS DISTINCT FROM (SELECT h.association_id FROM public.halaqas h WHERE h.id=s.halaqa_id)
       OR NOT coalesce(public.assoc_ok(s.association_id),false)
      OR NOT coalesce(public.assoc_writable(s.association_id),false) THEN
     RAISE EXCEPTION 'plan access denied' USING ERRCODE='42501';
   END IF;
   PERFORM 1 FROM public.smart_plans sp WHERE sp.id=p_plan_id AND sp.student_id=s.id AND sp.halaqa_id=s.halaqa_id
      AND sp.scope_type='student' AND coalesce(sp.legacy,false)=coalesce(p.legacy,false) FOR UPDATE;
   IF NOT FOUND THEN RAISE EXCEPTION 'plan changed; refresh' USING ERRCODE='PT409'; END IF;
   IF NOT coalesce(p.legacy,false) THEN
     RETURN halaqati_stability_private.archive_individual_plan(p_plan_id,(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date)
       || jsonb_build_object('archive_pass',jsonb_build_object('targeted',true));
   END IF;
 END IF;
 -- A target-specific archive must not run a global rollover that rewrites unrelated history.
 -- Shared/legacy plans require already captured evidence; otherwise return an explicit review error.
 PERFORM 1 FROM public.smart_plans sp WHERE sp.id=p_plan_id AND sp.halaqa_id=p.halaqa_id
   AND sp.scope_type=p.scope_type AND sp.student_id IS NOT DISTINCT FROM p.student_id
   AND sp.updated_at IS NOT DISTINCT FROM p.updated_at FOR UPDATE;
 IF NOT FOUND OR public.can_manage_halaqa(p.halaqa_id) IS NOT TRUE
   OR NOT EXISTS(SELECT 1 FROM public.halaqas h WHERE h.id=p.halaqa_id
     AND public.assoc_ok(h.association_id) IS TRUE AND public.assoc_writable(h.association_id) IS TRUE)
   THEN RAISE EXCEPTION 'plan changed or access denied' USING ERRCODE='PT409'; END IF;
 v_archive:=jsonb_build_object('targeted',true,'existing_snapshot_only',true);
 SELECT count(*) INTO v_rows FROM public.smart_plan_month_archives ar WHERE ar.source_plan_id=p.id;
 IF p.start_date<=(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date AND v_rows=0 THEN
   RAISE EXCEPTION 'لا توجد نسخة أرشيف للخطة المشتركة أو القديمة؛ راجعها قبل الأرشفة' USING ERRCODE='PT409';
 END IF;
 UPDATE public.smart_plans SET status='archived',updated_at=now(),revision=revision+1 WHERE id=p.id AND status<>'archived';
 RETURN jsonb_build_object('plan_id',p.id,'status','archived','snapshot_rows',v_rows,'archive_pass',v_archive);
END $function$;
REVOKE ALL ON FUNCTION public.rc201_archive_plan_with_snapshot(uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.rc201_archive_plan_with_snapshot(uuid) TO authenticated;

-- Separate explicit transition leaves a configured plan absent, rather than inventing
-- start point, direction, quota or schedule. The existing configured RPC stays v1.
CREATE TABLE IF NOT EXISTS halaqati_stability_private.khatm_transitions (
 request_id uuid PRIMARY KEY,student_id uuid NOT NULL UNIQUE,actor_id uuid NOT NULL,
 reason text NOT NULL,transitioned_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
ALTER TABLE halaqati_stability_private.khatm_transitions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON halaqati_stability_private.khatm_transitions FROM PUBLIC,anon,authenticated;
CREATE OR REPLACE FUNCTION halaqati_stability_private.approve_khatm_transition(p_student_id uuid,p_request_id uuid,p_reason text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $transition$
DECLARE
 s public.students%rowtype;
 old_request halaqati_stability_private.khatm_transitions%rowtype;
 v_actor uuid:=auth.uid();
 v_day date:=(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date;
 v_plan uuid;
BEGIN
 IF NOT halaqati_stability_private.khatm_enabled() OR v_actor IS NULL THEN
   RAISE EXCEPTION 'اعتماد الختم غير مفعّل أو غير مخول' USING ERRCODE='42501'; END IF;
 IF p_student_id IS NULL OR p_request_id IS NULL OR nullif(btrim(p_reason),'') IS NULL OR length(p_reason)>1000 THEN
   RAISE EXCEPTION 'إعدادات اعتماد الختم غير صالحة' USING ERRCODE='22023'; END IF;
 PERFORM pg_advisory_xact_lock(hashtext('halaqati:rc152_roll_tathbit_months_core'));
 SELECT * INTO s FROM public.students WHERE id=p_student_id FOR UPDATE;
 IF NOT FOUND OR s.status<>'active' OR NOT coalesce(public.can_manage_halaqa(s.halaqa_id),false)
      OR NOT coalesce(public.assoc_ok(s.association_id),false) OR NOT coalesce(public.assoc_writable(s.association_id),false)
      OR NOT EXISTS(SELECT 1 FROM public.halaqas h WHERE h.id=s.halaqa_id
          AND h.association_id IS NOT DISTINCT FROM s.association_id
          AND coalesce(nullif(h.halaqa_type,''),'regular')='regular'
          AND public.assoc_ok(h.association_id) AND public.assoc_writable(h.association_id)) THEN
   RAISE EXCEPTION 'الطالب خارج نطاق الاعتماد أو غير نشط' USING ERRCODE='42501';
 END IF;
 SELECT * INTO old_request FROM halaqati_stability_private.khatm_transitions WHERE request_id=p_request_id;
 IF FOUND THEN
   IF old_request.student_id<>p_student_id OR old_request.actor_id<>v_actor OR old_request.reason IS DISTINCT FROM btrim(p_reason)
      OR s.track_code IS DISTINCT FROM 'tathbit' THEN
     RAISE EXCEPTION 'طلب اعتماد مكرر بمحتوى مختلف أو تغيّر المسار' USING ERRCODE='PT409'; END IF;
   RETURN jsonb_build_object('ok',true,'request_id',p_request_id,'plan_id',NULL,'awaiting_configuration',true);
 END IF;
 IF s.track_code IS DISTINCT FROM 'general_hifz'
    OR EXISTS(SELECT 1 FROM halaqati_stability_private.khatm_approvals WHERE student_id=p_student_id OR request_id=p_request_id)
    OR EXISTS(SELECT 1 FROM halaqati_stability_private.khatm_transitions WHERE student_id=p_student_id) THEN
   RAISE EXCEPTION 'تغير مسار الطالب أو يوجد اعتماد سابق؛ حدّث البيانات' USING ERRCODE='PT409'; END IF;
 IF EXISTS(SELECT 1 FROM public.smart_plans p WHERE p.student_id=s.id AND p.scope_type='student'
     AND p.plan_type='tathbit' AND p.status IN ('active','draft','paused') AND p.end_date>=v_day) THEN
   RAISE EXCEPTION 'توجد خطة تثبيت حالية أو قادمة؛ راجعها قبل الاعتماد' USING ERRCODE='PT409'; END IF;
 FOR v_plan IN SELECT p.id FROM public.smart_plans p WHERE p.scope_type='student' AND p.student_id=s.id
      AND p.halaqa_id=s.halaqa_id AND p.plan_type<>'tathbit' AND p.status IN ('active','draft') AND p.frozen_at IS NULL
      ORDER BY p.id FOR UPDATE
 LOOP
   PERFORM halaqati_stability_private.archive_individual_plan(v_plan,v_day);
 END LOOP;
 -- A remaining active general plan in another halaqa or frozen inconsistency needs
 -- staff review, not a partial transition or guessed archive history.
 IF EXISTS(SELECT 1 FROM public.smart_plans p WHERE p.scope_type='student' AND p.student_id=s.id
       AND p.plan_type<>'tathbit' AND p.status IN ('active','draft')) THEN
   RAISE EXCEPTION 'توجد خطة حفظ غير قابلة للأرشفة الآمنة؛ راجعها قبل الاعتماد' USING ERRCODE='PT409'; END IF;
 UPDATE public.students SET track_code='tathbit' WHERE id=s.id;
 INSERT INTO halaqati_stability_private.khatm_transitions(request_id,student_id,actor_id,reason)
 VALUES(p_request_id,p_student_id,v_actor,btrim(p_reason));
 RETURN jsonb_build_object('ok',true,'request_id',p_request_id,'plan_id',NULL,'awaiting_configuration',true);
END $transition$;
REVOKE ALL ON FUNCTION halaqati_stability_private.approve_khatm_transition(uuid,uuid,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION halaqati_stability_private.approve_khatm_transition(uuid,uuid,text) TO authenticated;
CREATE OR REPLACE FUNCTION public.rc_stability_approve_khatm_transition(p_student_id uuid,p_request_id uuid,p_reason text)
RETURNS jsonb LANGUAGE sql SECURITY INVOKER SET search_path='' AS $wrapper$
 SELECT halaqati_stability_private.approve_khatm_transition(p_student_id,p_request_id,p_reason);
$wrapper$;
REVOKE ALL ON FUNCTION public.rc_stability_approve_khatm_transition(uuid,uuid,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.rc_stability_approve_khatm_transition(uuid,uuid,text) TO authenticated;
CREATE OR REPLACE FUNCTION public.rc_stability_khatm_capabilities()
RETURNS jsonb LANGUAGE sql STABLE SECURITY INVOKER SET search_path='' AS $cap$
 SELECT jsonb_build_object('version',1,'enabled',halaqati_stability_private.khatm_enabled(),
                          'transition_only',halaqati_stability_private.khatm_enabled())
$cap$;
NOTIFY pgrst, 'reload schema';
COMMIT;
