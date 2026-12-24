-- Disposable fixture only: replay exact live partial 2026-12-24 drift after original baseline red.
CREATE OR REPLACE FUNCTION public.rc_guardian_owns_halaqa(p_halaqa_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select (select auth.uid()) is not null
    and exists (
      select 1
      from public.student_guardians sg
      join public.students s on s.id = sg.student_id
      where sg.guardian_id = (select auth.uid())
        and (
          s.halaqa_id = p_halaqa_id
          or exists (
            select 1
            from public.student_halaqa_memberships m
            where m.student_id = s.id
              and m.halaqa_id = p_halaqa_id
              and m.status = 'active'
          )
        )
    );
$function$;
REVOKE ALL ON FUNCTION public.rc_guardian_owns_halaqa(uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.rc_guardian_owns_halaqa(uuid) TO authenticated,service_role;

-- This unrelated current table was not part of the original fixture; reproduce its real relevant schema, with empty option FK substitute.
CREATE TABLE public.reward_options(id uuid PRIMARY KEY);
CREATE TABLE public."reward_requests"(id uuid NOT NULL DEFAULT gen_random_uuid(),
donor_id uuid NOT NULL,
student_id uuid NOT NULL,
month date NOT NULL,
kind text NOT NULL,
option_id uuid,
title text,
amount numeric,
currency text,
note text,
anonymous boolean NOT NULL DEFAULT false,
status text NOT NULL DEFAULT 'requested'::text,
admin_note text,
pay_instructions jsonb,
transfer_ref text,
transfer_image text,
transfer_submitted_at timestamp with time zone,
approved_at timestamp with time zone,
received_at timestamp with time zone,
delivered_at timestamp with time zone,
delivery_text text,
delivery_image text,
thanks_text text,
created_at timestamp with time zone NOT NULL DEFAULT now(),
updated_at timestamp with time zone NOT NULL DEFAULT now());
ALTER TABLE public.reward_requests ADD CONSTRAINT "reward_requests_donor_id_fkey" FOREIGN KEY (donor_id) REFERENCES profiles(id) ON DELETE CASCADE;
ALTER TABLE public.reward_requests ADD CONSTRAINT "reward_requests_kind_check" CHECK ((kind = ANY (ARRAY['cash'::text, 'inkind'::text])));
ALTER TABLE public.reward_requests ADD CONSTRAINT "reward_requests_option_id_fkey" FOREIGN KEY (option_id) REFERENCES reward_options(id) ON DELETE SET NULL;
ALTER TABLE public.reward_requests ADD CONSTRAINT "reward_requests_pkey" PRIMARY KEY (id);
ALTER TABLE public.reward_requests ADD CONSTRAINT "reward_requests_status_check" CHECK ((status = ANY (ARRAY['requested'::text, 'approved'::text, 'rejected'::text, 'cancelled'::text, 'received'::text, 'delivered'::text])));
ALTER TABLE public.reward_requests ADD CONSTRAINT "reward_requests_student_id_fkey" FOREIGN KEY (student_id) REFERENCES students(id) ON DELETE CASCADE;
ALTER TABLE public.reward_requests ENABLE ROW LEVEL SECURITY;
CREATE POLICY "rc66_assoc_isolation" ON public."reward_requests" AS RESTRICTIVE FOR ALL TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
DROP POLICY "rc66_assoc_isolation" ON public."announcements";
CREATE POLICY "rc66_assoc_isolation_read" ON public."announcements" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))) OR rc_guardian_owns_halaqa(halaqa_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."announcements" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."announcements" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."announcements" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
DROP POLICY "rc66_assoc_isolation" ON public."attendance_records";
CREATE POLICY "rc66_assoc_isolation_read" ON public."attendance_records" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."attendance_records" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."attendance_records" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."attendance_records" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));
DROP POLICY "rc66_assoc_isolation" ON public."certificates";
CREATE POLICY "rc66_assoc_isolation_read" ON public."certificates" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."certificates" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."certificates" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."certificates" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
DROP POLICY "rc66_assoc_isolation" ON public."guardian_link_requests";
CREATE POLICY "rc66_assoc_isolation_read" ON public."guardian_link_requests" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id))) OR (guardian_id = ( SELECT auth.uid() AS uid))));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."guardian_link_requests" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."guardian_link_requests" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."guardian_link_requests" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
DROP POLICY "rc66_assoc_isolation" ON public."halaqas";
CREATE POLICY "rc66_assoc_isolation_read" ON public."halaqas" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(association_id)) OR rc_guardian_owns_halaqa(id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."halaqas" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."halaqas" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."halaqas" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));
DROP POLICY "rc66_assoc_isolation" ON public."monthly_awards";
CREATE POLICY "rc66_assoc_isolation_read" ON public."monthly_awards" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."monthly_awards" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."monthly_awards" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."monthly_awards" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
DROP POLICY "rc66_assoc_isolation" ON public."monthly_comments";
CREATE POLICY "rc66_assoc_isolation_read" ON public."monthly_comments" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."monthly_comments" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."monthly_comments" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."monthly_comments" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
DROP POLICY "rc66_assoc_isolation" ON public."recitation_entries";
CREATE POLICY "rc66_assoc_isolation_read" ON public."recitation_entries" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."recitation_entries" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."recitation_entries" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."recitation_entries" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
DROP POLICY "rc66_assoc_isolation" ON public."reward_requests";
CREATE POLICY "rc66_assoc_isolation_read" ON public."reward_requests" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."reward_requests" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."reward_requests" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."reward_requests" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
DROP POLICY "rc66_assoc_isolation" ON public."sessions";
CREATE POLICY "rc66_assoc_isolation_read" ON public."sessions" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(assoc_of_halaqa(halaqa_id)) OR rc_guardian_owns_halaqa(halaqa_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."sessions" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(assoc_of_halaqa(halaqa_id)));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."sessions" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(assoc_of_halaqa(halaqa_id)));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."sessions" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(assoc_of_halaqa(halaqa_id))) WITH CHECK (assoc_ok(assoc_of_halaqa(halaqa_id)));
DROP POLICY "rc66_assoc_isolation" ON public."smart_plan_health_daily";
CREATE POLICY "rc66_assoc_isolation_read" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));
DROP POLICY "rc66_assoc_isolation" ON public."smart_plan_month_archives";
CREATE POLICY "rc66_assoc_isolation_read" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
DROP POLICY "rc66_assoc_isolation" ON public."smart_plan_phase_states";
CREATE POLICY "rc66_assoc_isolation_read" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
DROP POLICY "rc66_assoc_isolation" ON public."smart_plans";
CREATE POLICY "rc66_assoc_isolation_read" ON public."smart_plans" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."smart_plans" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."smart_plans" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."smart_plans" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
DROP POLICY "rc66_assoc_isolation" ON public."student_badge_awards";
CREATE POLICY "rc66_assoc_isolation_read" ON public."student_badge_awards" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."student_badge_awards" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."student_badge_awards" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."student_badge_awards" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
DROP POLICY "rc66_assoc_isolation" ON public."student_daily_notes";
CREATE POLICY "rc66_assoc_isolation_read" ON public."student_daily_notes" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."student_daily_notes" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."student_daily_notes" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."student_daily_notes" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));
DROP POLICY "rc66_assoc_isolation" ON public."student_exams";
CREATE POLICY "rc66_assoc_isolation_read" ON public."student_exams" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."student_exams" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."student_exams" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."student_exams" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));
DROP POLICY "rc66_assoc_isolation" ON public."student_goals";
CREATE POLICY "rc66_assoc_isolation_read" ON public."student_goals" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."student_goals" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."student_goals" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."student_goals" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
DROP POLICY "rc66_assoc_isolation" ON public."student_guardians";
CREATE POLICY "rc66_assoc_isolation_read" ON public."student_guardians" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id))) OR ((guardian_id = ( SELECT auth.uid() AS uid)) OR rc18_guardian_owns_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."student_guardians" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."student_guardians" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."student_guardians" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
DROP POLICY "rc66_assoc_isolation" ON public."student_halaqa_memberships";
CREATE POLICY "rc66_assoc_isolation_read" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
DROP POLICY "rc66_assoc_isolation" ON public."student_points";
CREATE POLICY "rc66_assoc_isolation_read" ON public."student_points" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))) OR rc18_guardian_owns_student(student_id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."student_points" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."student_points" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."student_points" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
DROP POLICY "rc66_assoc_isolation" ON public."students";
CREATE POLICY "rc66_assoc_isolation_read" ON public."students" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(association_id)) OR rc18_guardian_owns_student(id)));
CREATE POLICY "rc66_assoc_isolation_write_del" ON public."students" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_isolation_write_ins" ON public."students" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_isolation_write_upd" ON public."students" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));
GRANT DELETE,INSERT,REFERENCES,SELECT,TRIGGER,TRUNCATE,UPDATE ON public.reward_requests TO service_role;
CREATE POLICY rc66_assoc_write_del ON public.reward_requests AS RESTRICTIVE FOR DELETE TO authenticated USING (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY rc66_assoc_write_ins ON public.reward_requests AS RESTRICTIVE FOR INSERT TO authenticated WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
CREATE POLICY rc66_assoc_write_upd ON public.reward_requests AS RESTRICTIVE FOR UPDATE TO authenticated USING (assoc_writable(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_writable(COALESCE(assoc_of_student(student_id))));
