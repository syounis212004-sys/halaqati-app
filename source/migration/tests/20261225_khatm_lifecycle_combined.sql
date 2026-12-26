\set ON_ERROR_STOP on
-- Disposable integration fixture. Run both exact proposals in the required order.
\ir 20261225_khatm_transition_history_test.sql
ALTER TABLE public.students ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now(), ADD COLUMN withdrawn_at timestamptz, ADD COLUMN withdrawn_by uuid;
ALTER TABLE public.smart_plans ADD COLUMN milestone_mode text DEFAULT 'none', ADD COLUMN milestone_requires_approval boolean DEFAULT false;
ALTER TABLE public.students ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.smart_plans ENABLE ROW LEVEL SECURITY;
CREATE POLICY combined_students_staff ON public.students FOR ALL TO authenticated USING(public.can_manage_halaqa(halaqa_id)) WITH CHECK(public.can_manage_halaqa(halaqa_id));
CREATE POLICY combined_plans_staff ON public.smart_plans FOR ALL TO authenticated USING(public.can_manage_halaqa(halaqa_id)) WITH CHECK(public.can_manage_halaqa(halaqa_id));
GRANT SELECT, UPDATE, INSERT ON public.students, public.smart_plans TO authenticated;
GRANT SELECT ON public.halaqas TO authenticated;
create function public.assoc_of_halaqa(h uuid) returns uuid language sql stable as $$ select association_id from public.halaqas where id=h $$;
create function public.assoc_of_student(s uuid) returns uuid language sql stable as $$ select association_id from public.students where id=s $$;
create function public.assoc_of_profile(u uuid) returns uuid language sql stable as $$ select null::uuid $$;
create function public.rc18_guardian_owns_student(s uuid) returns boolean language sql stable as $$select false$$;
-- Mirror the production restrictive plan policies, including creator association fallback.
create policy rc66_assoc_isolation_read on public.smart_plans as restrictive for select to authenticated
using(public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))) or public.rc18_guardian_owns_student(student_id));
create policy rc66_assoc_isolation_write_upd on public.smart_plans as restrictive for update to authenticated
using(public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))))
with check(public.assoc_ok(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))));
create policy rc66_assoc_write_upd on public.smart_plans as restrictive for update to authenticated
using(public.assoc_writable(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))))
with check(public.assoc_writable(coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id),public.assoc_of_profile(created_by))));

CREATE FUNCTION public.combined_touch_updated_at() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN NEW.updated_at=clock_timestamp(); RETURN NEW; END$$;
CREATE TRIGGER combined_students_touch BEFORE UPDATE ON public.students FOR EACH ROW EXECUTE FUNCTION public.combined_touch_updated_at();
CREATE TRIGGER combined_plans_touch BEFORE UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION public.combined_touch_updated_at();
-- Match existing production RC23 status pause trigger, then install exact candidate.
CREATE FUNCTION public.rc23_pause_plans_for_nonactive_student() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,public AS $$
BEGIN IF OLD.status='active' AND NEW.status<>'active' THEN UPDATE public.smart_plans SET status='paused',updated_at=now() WHERE scope_type='student' AND student_id=NEW.id AND status='active'; END IF; RETURN NEW; END$$;
CREATE TRIGGER rc23_pause_plans_for_nonactive_student AFTER UPDATE OF status ON public.students FOR EACH ROW EXECUTE FUNCTION public.rc23_pause_plans_for_nonactive_student();
\ir ../proposals/20261225_student_status_lifecycle.sql
CREATE TRIGGER rc23_guard_smart_plan_consistency BEFORE INSERT OR UPDATE ON public.smart_plans FOR EACH ROW EXECUTE FUNCTION public.rc23_guard_smart_plan_consistency();
CREATE TEMP TABLE combined_history_before AS SELECT md5(coalesce((SELECT jsonb_agg(to_jsonb(x) ORDER BY x.id)::text FROM public.recitation_entries x), '')||coalesce((SELECT jsonb_agg(to_jsonb(x) ORDER BY x.id)::text FROM public.smart_plan_month_archives x), '')||coalesce((SELECT jsonb_agg(to_jsonb(x) ORDER BY x.id)::text FROM public.smart_plan_phases x), '')||coalesce((SELECT jsonb_agg(to_jsonb(x) ORDER BY x.phase_id,x.student_id)::text FROM public.smart_plan_phase_states x), '')) digest;
SET ROLE authenticated;
DO $$ DECLARE sid uuid:=public.fixture_uuid(3); pid uuid:=public.fixture_uuid(41); a jsonb; s_time timestamptz; p_time timestamptz; BEGIN
 PERFORM set_config('fixture.role','teacher',false);
 SELECT updated_at INTO s_time FROM public.students WHERE id=sid;
 a:=public.rc_student_status_change_v1(public.fixture_uuid(71),sid,s_time,'inactive');
 IF NOT (a->>'ok')::boolean OR NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=pid AND status='paused' AND plan_type='tathbit' AND student_status_paused_at IS NOT NULL) THEN RAISE EXCEPTION 'combined status pause misclassified plan'; END IF;
 SELECT updated_at INTO s_time FROM students WHERE id=sid;
 SELECT updated_at INTO p_time FROM smart_plans WHERE id=pid;
 a:=public.rc_student_status_change_v1(public.fixture_uuid(72),sid,s_time,'active',pid,p_time);
 IF NOT (a->>'ok')::boolean OR NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=pid AND status='active' AND plan_type='tathbit' AND student_status_paused_at IS NULL) THEN RAISE EXCEPTION 'combined explicit resume failed'; END IF;
 IF NOT EXISTS(SELECT 1 FROM smart_plans WHERE id=public.fixture_uuid(13) AND status='paused' AND plan_type<>'tathbit') THEN RAISE EXCEPTION 'combined resume altered previous general plan'; END IF;
END$$;
RESET ROLE;
DO $$ DECLARE actual text; BEGIN
 SELECT md5(coalesce((SELECT jsonb_agg(to_jsonb(x) ORDER BY x.id)::text FROM public.recitation_entries x), '')||coalesce((SELECT jsonb_agg(to_jsonb(x) ORDER BY x.id)::text FROM public.smart_plan_month_archives x), '')||coalesce((SELECT jsonb_agg(to_jsonb(x) ORDER BY x.id)::text FROM public.smart_plan_phases x), '')||coalesce((SELECT jsonb_agg(to_jsonb(x) ORDER BY x.phase_id,x.student_id)::text FROM public.smart_plan_phase_states x), '')) INTO actual;
 IF actual IS DISTINCT FROM (SELECT digest FROM combined_history_before) THEN RAISE EXCEPTION 'combined proposals changed historical evidence'; END IF;
 RAISE NOTICE 'PASS combined khatm + lifecycle trigger interoperability and historical evidence';
END$$;
