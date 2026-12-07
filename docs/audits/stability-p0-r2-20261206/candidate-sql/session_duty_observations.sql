-- Candidate only: first observed duty, not a reconstructed or server-computed score.
-- Install only after staging approval. No production activation.
CREATE SCHEMA IF NOT EXISTS halaqati_stability_private;
REVOKE ALL ON SCHEMA halaqati_stability_private FROM PUBLIC,anon;
CREATE TABLE IF NOT EXISTS halaqati_stability_private.session_duty_rollout (
 singleton boolean PRIMARY KEY DEFAULT true CHECK(singleton), enabled boolean NOT NULL DEFAULT false
);
INSERT INTO halaqati_stability_private.session_duty_rollout VALUES(true,false) ON CONFLICT DO NOTHING;
CREATE TABLE IF NOT EXISTS halaqati_stability_private.session_duty_observations (
 session_id uuid NOT NULL, student_id uuid NOT NULL, plan_id uuid NOT NULL,
 activity_key text NOT NULL CHECK(activity_key IN ('hifz','sard','review','tathbit')),
 session_date date NOT NULL, session_halaqa_id uuid NOT NULL, plan_updated_at timestamptz NOT NULL, student_track text,
 actor_id uuid NOT NULL, captured_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 duty jsonb NOT NULL, PRIMARY KEY(session_id,student_id,plan_id,activity_key)
);
-- Older dormant installations have no trustworthy scope provenance; those rows remain excluded.
ALTER TABLE halaqati_stability_private.session_duty_observations ADD COLUMN IF NOT EXISTS session_halaqa_id uuid;
ALTER TABLE halaqati_stability_private.session_duty_rollout ENABLE ROW LEVEL SECURITY;
ALTER TABLE halaqati_stability_private.session_duty_observations ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON halaqati_stability_private.session_duty_rollout, halaqati_stability_private.session_duty_observations FROM PUBLIC,anon,authenticated;
CREATE OR REPLACE FUNCTION halaqati_stability_private.session_duty_enabled() RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $fn$
 SELECT auth.uid() IS NOT NULL AND coalesce(public."current_role"()::text IN ('admin','supervisor','teacher'),false)
 AND coalesce((SELECT enabled FROM halaqati_stability_private.session_duty_rollout WHERE singleton),false)
$fn$;
CREATE OR REPLACE FUNCTION halaqati_stability_private.read_session_duty(p_session_id uuid) RETURNS jsonb
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $fn$
DECLARE v_session public.sessions%rowtype; v_halaqa public.halaqas%rowtype;
BEGIN
 IF NOT halaqati_stability_private.session_duty_enabled() THEN RAISE EXCEPTION 'سجل المقرر التاريخي غير متاح' USING ERRCODE='42501'; END IF;
 SELECT * INTO v_session FROM public.sessions WHERE id=p_session_id;
 IF NOT FOUND OR NOT coalesce(public.can_manage_halaqa(v_session.halaqa_id),false) THEN RAISE EXCEPTION 'الجلسة خارج النطاق' USING ERRCODE='42501'; END IF;
 SELECT * INTO v_halaqa FROM public.halaqas WHERE id=v_session.halaqa_id;
 IF NOT FOUND OR NOT coalesce(public.assoc_ok(v_halaqa.association_id),false) THEN RAISE EXCEPTION 'الجلسة خارج النطاق' USING ERRCODE='42501'; END IF;
 RETURN jsonb_build_object('version',1,'session_id',p_session_id,'session_date',v_session.session_date,
  'source','observed_before_recitation','rows',coalesce((SELECT jsonb_agg(jsonb_build_object(
    'student_id',o.student_id,'plan_id',o.plan_id,'activity_key',o.activity_key,'plan_updated_at',o.plan_updated_at,
    'student_track',o.student_track,'captured_at',o.captured_at,'duty',o.duty)
    ORDER BY o.student_id,o.plan_id,o.activity_key) FROM halaqati_stability_private.session_duty_observations o WHERE o.session_id=p_session_id AND o.session_date=v_session.session_date AND o.session_halaqa_id=v_session.halaqa_id),'[]'::jsonb));
END $fn$;
CREATE OR REPLACE FUNCTION halaqati_stability_private.capture_session_duty(p_session_id uuid,p_rows jsonb) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $fn$
DECLARE v_session public.sessions%rowtype; v_halaqa public.halaqas%rowtype; v_student public.students%rowtype; v_plan public.smart_plans%rowtype;
 v_row jsonb; v_duty jsonb; v_sid uuid; v_pid uuid; v_key text; v_revision timestamptz; v_keys jsonb; v_pages numeric;
 v_skipped integer:=0; v_inserted integer:=0; v_n integer;
BEGIN
 IF NOT halaqati_stability_private.session_duty_enabled() THEN RAISE EXCEPTION 'سجل المقرر التاريخي غير متاح' USING ERRCODE='42501'; END IF;
 IF jsonb_typeof(p_rows) IS DISTINCT FROM 'array' OR octet_length(p_rows::text)>2000000 THEN RAISE EXCEPTION 'حمولة المقرر غير صالحة' USING ERRCODE='22023'; END IF;
 IF jsonb_array_length(p_rows)>512 THEN RAISE EXCEPTION 'تجاوز عدد المقررات الحد المسموح' USING ERRCODE='22023'; END IF;
 -- The same row lock is used by rc_finish_session_v13, so no creation after a concurrent close.
 SELECT * INTO v_session FROM public.sessions WHERE id=p_session_id FOR UPDATE;
 IF NOT FOUND OR NOT coalesce(public.can_manage_halaqa(v_session.halaqa_id),false) THEN RAISE EXCEPTION 'الجلسة خارج النطاق' USING ERRCODE='42501'; END IF;
 SELECT * INTO v_halaqa FROM public.halaqas WHERE id=v_session.halaqa_id;
 IF NOT FOUND OR NOT coalesce(public.assoc_ok(v_halaqa.association_id),false) OR NOT coalesce(public.assoc_writable(v_halaqa.association_id),false) THEN RAISE EXCEPTION 'الجمعية خارج النطاق' USING ERRCODE='42501'; END IF;
 IF v_session.status<>'open' OR v_session.session_date IS DISTINCT FROM (clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date OR coalesce((v_session.activity_data->>'archived')::boolean,false) OR v_session.session_type::text NOT IN ('tasmee','sard','review','test') OR coalesce(v_halaqa.halaqa_type,'regular')<>'regular' THEN
  RAISE EXCEPTION 'لا يمكن إنشاء لقطة جديدة لجلسة مغلقة أو غير مؤهلة' USING ERRCODE='PT409';
 END IF;
 FOR v_row IN SELECT value FROM jsonb_array_elements(p_rows) LOOP
  IF jsonb_typeof(v_row) IS DISTINCT FROM 'object' THEN RAISE EXCEPTION 'مقرر غير صالح' USING ERRCODE='22023'; END IF;
  v_sid:=(v_row->>'student_id')::uuid; v_pid:=(v_row->>'plan_id')::uuid; v_key:=v_row->>'activity_key';
  v_revision:=(v_row->>'plan_updated_at')::timestamptz;
  v_duty:=v_row->'duty';
  IF v_sid IS NULL OR v_pid IS NULL OR v_revision IS NULL OR v_key IS NULL OR v_key NOT IN ('hifz','sard','review','tathbit')
    OR jsonb_typeof(v_duty) IS DISTINCT FROM 'object' THEN RAISE EXCEPTION 'مقرر غير صالح' USING ERRCODE='22023'; END IF;
  SELECT * INTO v_student FROM public.students WHERE id=v_sid;
  IF NOT FOUND OR v_student.halaqa_id IS DISTINCT FROM v_session.halaqa_id OR NOT coalesce(public.assoc_ok(v_student.association_id),false) THEN RAISE EXCEPTION 'الطالب خارج نطاق الجلسة' USING ERRCODE='42501'; END IF;
  SELECT * INTO v_plan FROM public.smart_plans WHERE id=v_pid;
  IF NOT FOUND OR v_plan.halaqa_id IS DISTINCT FROM v_session.halaqa_id OR NOT coalesce(
      (v_plan.scope_type='student' AND v_plan.student_id=v_sid) OR
      (v_plan.scope_type='category' AND v_plan.category_id=v_student.category_id) OR v_plan.scope_type='halaqa',false)
  THEN RAISE EXCEPTION 'الخطة خارج نطاق الطالب' USING ERRCODE='42501'; END IF;
  -- The first confirmed observation stays unchanged on replay, even if the plan is later edited.
  IF EXISTS(SELECT 1 FROM halaqati_stability_private.session_duty_observations WHERE session_id=p_session_id AND student_id=v_sid AND plan_id=v_pid AND activity_key=v_key) THEN CONTINUE; END IF;
  IF v_student.status<>'active' OR v_plan.status<>'active' OR v_plan.updated_at IS DISTINCT FROM v_revision OR v_session.session_date NOT BETWEEN v_plan.start_date AND v_plan.end_date
    OR EXISTS(SELECT 1 FROM public.recitation_entries WHERE session_id=p_session_id AND student_id=v_sid) THEN v_skipped:=v_skipped+1; CONTINUE; END IF;
  v_keys:=v_duty->'line_keys'; v_pages:=(v_duty->>'pages')::numeric;
  -- Only exact QCF evidence is frozen; missing line keys do not become an invented assignment.
  IF jsonb_typeof(v_keys) IS DISTINCT FROM 'array' OR v_pages IS NULL OR NOT(v_pages>0 AND v_pages<=604)
    OR (v_duty->>'kind') IS DISTINCT FROM v_key THEN RAISE EXCEPTION 'نطاق المقرر غير صالح' USING ERRCODE='22023'; END IF;
  IF jsonb_array_length(v_keys) NOT BETWEEN 1 AND 9060 OR abs(v_pages-jsonb_array_length(v_keys)::numeric/15)>0.01
     OR EXISTS(SELECT 1 FROM jsonb_array_elements(v_keys) j WHERE jsonb_typeof(j) IS DISTINCT FROM 'string' OR
        CASE WHEN j#>>'{}' ~ '^[1-9][0-9]{0,2}:([1-9]|1[0-5])$' THEN split_part(j#>>'{}',':',1)::int NOT BETWEEN 1 AND 604 ELSE true END)
     OR jsonb_array_length(v_keys)<>(SELECT count(DISTINCT x) FROM jsonb_array_elements_text(v_keys) x)
    THEN RAISE EXCEPTION 'مفاتيح QCF غير صالحة' USING ERRCODE='22023'; END IF;
  -- Rebuild a minimal payload; never store arbitrary client notes, names or hidden fields.
  INSERT INTO halaqati_stability_private.session_duty_observations(session_id,student_id,plan_id,activity_key,session_date,session_halaqa_id,plan_updated_at,student_track,actor_id,duty)
  VALUES(p_session_id,v_sid,v_pid,v_key,v_session.session_date,v_session.halaqa_id,v_revision,v_student.track_code,auth.uid(),
    jsonb_build_object('kind',v_duty->>'kind','pages',v_pages,'line_keys',v_keys))
  ON CONFLICT DO NOTHING;
  GET DIAGNOSTICS v_n=ROW_COUNT; v_inserted:=v_inserted+v_n;
 END LOOP;
 RETURN halaqati_stability_private.read_session_duty(p_session_id)||jsonb_build_object('inserted',v_inserted,'skipped',v_skipped);
END $fn$;
REVOKE ALL ON FUNCTION halaqati_stability_private.session_duty_enabled(),halaqati_stability_private.read_session_duty(uuid),halaqati_stability_private.capture_session_duty(uuid,jsonb) FROM PUBLIC,anon,authenticated;
GRANT USAGE ON SCHEMA halaqati_stability_private TO authenticated;
GRANT EXECUTE ON FUNCTION halaqati_stability_private.session_duty_enabled(),halaqati_stability_private.read_session_duty(uuid),halaqati_stability_private.capture_session_duty(uuid,jsonb) TO authenticated;
CREATE OR REPLACE FUNCTION public.rc_stability_session_duty_capabilities() RETURNS jsonb
LANGUAGE sql STABLE SECURITY INVOKER SET search_path='' AS $fn$ SELECT jsonb_build_object('version',1,'enabled',halaqati_stability_private.session_duty_enabled()) $fn$;
CREATE OR REPLACE FUNCTION public.rc_stability_session_duties(p_session_id uuid) RETURNS jsonb
LANGUAGE sql STABLE SECURITY INVOKER SET search_path='' AS $fn$ SELECT halaqati_stability_private.read_session_duty(p_session_id) $fn$;
CREATE OR REPLACE FUNCTION public.rc_stability_capture_session_duties(p_session_id uuid,p_rows jsonb) RETURNS jsonb
LANGUAGE sql SECURITY INVOKER SET search_path='' AS $fn$ SELECT halaqati_stability_private.capture_session_duty(p_session_id,p_rows) $fn$;
REVOKE ALL ON FUNCTION public.rc_stability_session_duty_capabilities(),public.rc_stability_session_duties(uuid),public.rc_stability_capture_session_duties(uuid,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.rc_stability_session_duty_capabilities(),public.rc_stability_session_duties(uuid),public.rc_stability_capture_session_duties(uuid,jsonb) TO authenticated;
