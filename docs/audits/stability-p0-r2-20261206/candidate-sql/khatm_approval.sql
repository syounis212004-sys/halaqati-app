-- CANDIDATE ONLY: install track_history.sql first. Explicit approval, not inferred Quran coverage.
CREATE TABLE IF NOT EXISTS halaqati_stability_private.khatm_rollout (
 singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
 enabled boolean NOT NULL DEFAULT false
);
ALTER TABLE halaqati_stability_private.khatm_rollout ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON halaqati_stability_private.khatm_rollout FROM PUBLIC,anon,authenticated;
INSERT INTO halaqati_stability_private.khatm_rollout(singleton,enabled) VALUES(true,false) ON CONFLICT(singleton) DO NOTHING;
CREATE OR REPLACE FUNCTION halaqati_stability_private.khatm_enabled()
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $cap$
 SELECT auth.uid() IS NOT NULL AND coalesce(public."current_role"()::text IN ('admin','teacher','supervisor'),false)
 AND coalesce((SELECT enabled FROM halaqati_stability_private.khatm_rollout WHERE singleton),false)
$cap$;
REVOKE ALL ON FUNCTION halaqati_stability_private.khatm_enabled() FROM PUBLIC,anon,authenticated;
GRANT USAGE ON SCHEMA halaqati_stability_private TO authenticated;
GRANT EXECUTE ON FUNCTION halaqati_stability_private.khatm_enabled() TO authenticated;
CREATE OR REPLACE FUNCTION public.rc_stability_khatm_capabilities()
RETURNS jsonb LANGUAGE sql STABLE SECURITY INVOKER SET search_path='' AS $cap$
 SELECT jsonb_build_object('version',1,'enabled',halaqati_stability_private.khatm_enabled())
$cap$;
REVOKE ALL ON FUNCTION public.rc_stability_khatm_capabilities() FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.rc_stability_khatm_capabilities() TO authenticated;

CREATE TABLE IF NOT EXISTS halaqati_stability_private.khatm_approvals (
 request_id uuid PRIMARY KEY,
 student_id uuid NOT NULL,
 actor_id uuid NOT NULL,
 arguments jsonb NOT NULL,
 plan_id uuid NOT NULL UNIQUE,
 approved_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
ALTER TABLE halaqati_stability_private.khatm_approvals ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON halaqati_stability_private.khatm_approvals FROM PUBLIC,anon,authenticated;

CREATE OR REPLACE FUNCTION halaqati_stability_private.approve_khatm(
 p_student_id uuid,p_request_id uuid,p_expected_track text,p_start_surah int,p_start_ayah int,
 p_route text,p_target_pages numeric,p_continuous boolean,p_reason text,p_schedule smallint[]
) RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $approve$
DECLARE
 v_student public.students%rowtype;
 v_actor uuid:=auth.uid();
 v_role text;
 v_day date:=(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date;
 v_end date:=(date_trunc('month',v_day::timestamp)+interval '1 month - 1 day')::date;
 v_counts constant int[]:=ARRAY[7,286,200,176,120,165,206,75,129,109,123,111,43,52,99,128,111,110,98,135,112,78,118,64,77,227,93,88,69,60,34,30,73,54,45,83,182,88,75,85,54,53,89,59,37,35,38,29,18,45,60,49,62,55,78,96,29,22,24,13,14,11,11,18,12,12,30,52,52,44,28,28,20,56,40,31,50,40,46,42,29,19,36,25,22,17,19,26,30,20,15,21,11,8,8,19,5,8,8,11,11,8,3,9,5,4,7,3,6,3,5,4,5,6];
 v_args jsonb;
 v_previous halaqati_stability_private.khatm_approvals%rowtype;
BEGIN
 IF NOT halaqati_stability_private.khatm_enabled() THEN RAISE EXCEPTION 'اعتماد الختم غير مفعّل أو غير مخول' USING ERRCODE='42501'; END IF;
 v_role:=public."current_role"()::text;
 IF v_actor IS NULL OR v_role IS NULL OR v_role NOT IN ('admin','teacher','supervisor') THEN
  RAISE EXCEPTION 'صلاحية اعتماد الختم غير متاحة' USING ERRCODE='42501';
 END IF;
 IF p_student_id IS NULL OR p_request_id IS NULL OR p_expected_track IS NULL OR p_expected_track NOT IN ('general_hifz','tathbit')
    OR p_start_surah IS NULL OR p_start_surah NOT BETWEEN 1 AND 114
    OR p_start_ayah IS NULL OR p_start_ayah NOT BETWEEN 1 AND v_counts[p_start_surah]
    OR p_route IS NULL OR p_route NOT IN ('forward_surahs_forward_ayahs','reverse_surahs_forward_ayahs')
    OR p_target_pages IS NULL OR NOT (p_target_pages>0 AND p_target_pages<=604)
    OR p_continuous IS NULL OR nullif(btrim(p_reason),'') IS NULL OR length(p_reason)>1000
    OR p_schedule IS NULL OR cardinality(p_schedule) NOT BETWEEN 1 AND 7
    OR EXISTS(SELECT 1 FROM unnest(p_schedule) x WHERE x IS NULL OR x NOT BETWEEN 0 AND 6)
    OR cardinality(p_schedule)<>(SELECT count(DISTINCT x) FROM unnest(p_schedule) x) THEN
  RAISE EXCEPTION 'إعدادات اعتماد الختم غير صالحة' USING ERRCODE='22023';
 END IF;
 -- Match the existing rollover locks before the student lock to serialize plan creation.
 PERFORM pg_advisory_xact_lock(hashtext('halaqati:rc152_roll_tathbit_months_core'));
 SELECT * INTO v_student FROM public.students WHERE id=p_student_id FOR UPDATE;
 IF NOT FOUND OR NOT public.can_manage_halaqa(v_student.halaqa_id)
    OR NOT public.assoc_ok(v_student.association_id) OR NOT public.assoc_writable(v_student.association_id)
    OR v_student.status<>'active'
    OR NOT EXISTS(SELECT 1 FROM public.halaqas h WHERE h.id=v_student.halaqa_id AND coalesce(nullif(h.halaqa_type,''),'regular')='regular') THEN
  RAISE EXCEPTION 'الطالب خارج نطاق الاعتماد أو غير نشط' USING ERRCODE='42501';
 END IF;
 v_args:=jsonb_build_object('student',p_student_id,'expected_track',p_expected_track,'surah',p_start_surah,'ayah',p_start_ayah,'route',p_route,'pages',p_target_pages,'continuous',p_continuous,'reason',btrim(p_reason),'schedule',to_jsonb(p_schedule));
 SELECT * INTO v_previous FROM halaqati_stability_private.khatm_approvals WHERE request_id=p_request_id;
 IF FOUND THEN
  IF v_previous.student_id<>p_student_id OR v_previous.actor_id<>v_actor OR v_previous.arguments IS DISTINCT FROM v_args THEN
    RAISE EXCEPTION 'طلب اعتماد مكرر بمحتوى مختلف' USING ERRCODE='PT409';
  END IF;
  RETURN jsonb_build_object('ok',true,'request_id',p_request_id,'plan_id',v_previous.plan_id);
 END IF;
 IF v_student.track_code IS DISTINCT FROM p_expected_track THEN RAISE EXCEPTION 'تغير مسار الطالب؛ حدّث البيانات' USING ERRCODE='PT409'; END IF;
 IF EXISTS(SELECT 1 FROM halaqati_stability_private.khatm_approvals WHERE student_id=p_student_id) THEN
  RAISE EXCEPTION 'يوجد اعتماد سابق؛ استخدم تصحيح الاعتماد المخول' USING ERRCODE='PT409';
 END IF;
 IF EXISTS(SELECT 1 FROM public.smart_plans p WHERE p.student_id=p_student_id AND p.plan_type='tathbit' AND p.status IN ('active','paused','draft') AND p.end_date>=v_day) THEN
  RAISE EXCEPTION 'توجد خطة تثبيت حالية أو قادمة؛ راجعها قبل الاعتماد' USING ERRCODE='PT409';
 END IF;
 -- Keep historical plan type, dates, achieved work and phase states intact.
 -- Pause only unfinished individual general plans, not completed/frozen history or shared plans.
 UPDATE public.smart_plans SET status='paused'
 WHERE student_id=p_student_id AND scope_type='student' AND plan_type<>'tathbit'
   AND status IN ('active','draft') AND frozen_at IS NULL AND end_date>=v_day;
 UPDATE public.students SET track_code='tathbit' WHERE id=p_student_id;
 INSERT INTO public.smart_plans(id,scope_type,halaqa_id,student_id,plan_type,review_tier,title,
   goal_unit,target_units,target_pages,start_date,end_date,schedule_weekdays,auto_extend,
   range_start_surah,range_start_ayah,status,settings,created_by,period_month)
 VALUES(p_request_id,'student',v_student.halaqa_id,p_student_id,'tathbit','none','خطة تثبيت بعد اعتماد الختم',
   'pages',p_target_pages,p_target_pages,v_day,v_end,p_schedule,false,
   p_start_surah,p_start_ayah,'active',
   jsonb_build_object('route_direction',p_route,'tathbit_cycle_mode',CASE WHEN p_continuous THEN 'continuous' ELSE 'finite' END,'continuation_mode','manual','khatm_request_id',p_request_id),
   v_actor,date_trunc('month',v_day::timestamp)::date);
 INSERT INTO halaqati_stability_private.khatm_approvals(request_id,student_id,actor_id,arguments,plan_id)
 VALUES(p_request_id,p_student_id,v_actor,v_args,p_request_id);
 RETURN jsonb_build_object('ok',true,'request_id',p_request_id,'plan_id',p_request_id);
END $approve$;
REVOKE ALL ON FUNCTION halaqati_stability_private.approve_khatm(uuid,uuid,text,int,int,text,numeric,boolean,text,smallint[]) FROM PUBLIC,anon,authenticated;
GRANT USAGE ON SCHEMA halaqati_stability_private TO authenticated;
GRANT EXECUTE ON FUNCTION halaqati_stability_private.approve_khatm(uuid,uuid,text,int,int,text,numeric,boolean,text,smallint[]) TO authenticated;
CREATE OR REPLACE FUNCTION public.rc_stability_approve_khatm(
 p_student_id uuid,p_request_id uuid,p_expected_track text,p_start_surah int,p_start_ayah int,
 p_route text,p_target_pages numeric,p_continuous boolean,p_reason text,p_schedule smallint[]
) RETURNS jsonb LANGUAGE sql SECURITY INVOKER SET search_path='' AS $wrapper$
 SELECT halaqati_stability_private.approve_khatm(p_student_id,p_request_id,p_expected_track,p_start_surah,p_start_ayah,p_route,p_target_pages,p_continuous,p_reason,p_schedule);
$wrapper$;
REVOKE ALL ON FUNCTION public.rc_stability_approve_khatm(uuid,uuid,text,int,int,text,numeric,boolean,text,smallint[]) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.rc_stability_approve_khatm(uuid,uuid,text,int,int,text,numeric,boolean,text,smallint[]) TO authenticated;
