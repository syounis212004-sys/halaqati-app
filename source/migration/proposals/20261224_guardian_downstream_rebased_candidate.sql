-- Candidate: downstream approved guardian links and independent halaqas.
-- Exact live production definitions captured 2026-12-24; apply only after disposable fixture tests.
-- rc_create_link_request / rc_review_request / rc_pending_requests changes are separate companion migration.
-- No existing association or student row is modified by this DDL.

-- Read policy guard must recognize suspended/pending guardians, not only current_role().
CREATE OR REPLACE FUNCTION halaqati_scope_private.is_guardian_account()
 RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path TO ''
 AS $function$
 SELECT EXISTS (SELECT 1 FROM public.profiles p WHERE p.id=auth.uid() AND
   (p.role='guardian'::public.app_role OR (p.approval_status='pending' AND p.requested_role='guardian'::public.app_role)));
 $function$;
REVOKE ALL ON FUNCTION halaqati_scope_private.is_guardian_account() FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION halaqati_scope_private.is_guardian_account() TO authenticated;

-- Harden independently deployed relationship helper without changing its ABI or ACL.
CREATE OR REPLACE FUNCTION public.rc_guardian_owns_halaqa(p_halaqa_id uuid)
 RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path TO ''
 AS $function$
  select coalesce(public."current_role"()='guardian'::public.app_role,false)
    and exists (
      select 1
      from public.student_guardians sg
      join public.students s on s.id = sg.student_id
      where sg.guardian_id = (select auth.uid())
        and (
          s.halaqa_id = p_halaqa_id
          or exists (
            select 1 from public.student_halaqa_memberships m
            where m.student_id = s.id and m.halaqa_id = p_halaqa_id and m.status = 'active'
          )
        )
    );
 $function$;

CREATE OR REPLACE FUNCTION public.rc18_guardian_owns_student(p_student_id uuid)
 RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path TO ''
 AS $function$
 SELECT public."current_role"()='guardian'::public.app_role AND EXISTS (
   SELECT 1 FROM public.student_guardians sg WHERE sg.guardian_id=auth.uid() AND sg.student_id=p_student_id
 );
 $function$;

CREATE OR REPLACE FUNCTION public.can_access_student(sid uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
select case when public."current_role"()='guardian'::public.app_role then coalesce(public.rc18_guardian_owns_student(sid),false)
  when public."current_role"() is null then false
  else exists(
  select 1 from public.students s where s.id=sid and (
    public.rc86_admin_scope_halaqa(s.halaqa_id)
    or public.is_halaqa_supervisor(s.halaqa_id)
    or public.is_halaqa_teacher(s.halaqa_id)
    or public.rc21_secondary_student_access(s.id)
    or s.user_id=auth.uid()
    or exists(select 1 from public.student_guardians sg where sg.student_id=s.id and sg.guardian_id=auth.uid())
  )
) end
$function$;

CREATE OR REPLACE FUNCTION public.guardian_student_directory()
 RETURNS TABLE(full_name text, halaqa_name text)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select s.full_name, h.name
  from public.students s
  join public.halaqas h on h.id=s.halaqa_id
  where s.status='active'
    and public."current_role"()='guardian'::public.app_role
    and exists (
      select 1
      from public.students own_s
      join public.student_guardians sg on sg.student_id=own_s.id
      where sg.guardian_id=auth.uid()
        and own_s.status='active'
        and own_s.id=s.id
    )
  order by h.name,s.full_name
$function$;

CREATE OR REPLACE FUNCTION public.list_guardian_accounts()
 RETURNS TABLE(id uuid, full_name text, email text, phone text)
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if public."current_role"() is null or public."current_role"() not in ('admin'::public.app_role,'supervisor'::public.app_role,'teacher'::public.app_role) then
    raise exception 'not allowed' using errcode = '42501';
  end if;
  return query
  select p.id,p.full_name,p.email,p.phone
  from public.profiles p
  where p.role='guardian'::public.app_role
    and p.approval_status='approved'
    and p.active=true and not p.frozen
    and (public.is_platform_owner()
      or exists(select 1 from public.student_guardians sg where sg.guardian_id=p.id and public.can_administer_student(sg.student_id))
      or exists(select 1 from public.guardian_link_requests lr where lr.guardian_id=p.id and lr.status in ('pending','teacher_approved','approved') and public.can_administer_student(lr.student_id)))
  order by p.full_name;
end;
$function$;

CREATE OR REPLACE FUNCTION public.rc_unlink_guardian(p_student_id uuid, p_guardian_id uuid, p_reason text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare s public.students%rowtype; v_count integer; v_reason text:=nullif(trim(p_reason),'');
begin
  if auth.uid() is null or not public.is_admin() or not exists(select 1 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved') then
    raise exception 'إزالة ارتباط ولي الأمر من صلاحية مسؤول النظام' using errcode='42501';
  end if;
  if v_reason is null then raise exception 'سبب إزالة الارتباط مطلوب' using errcode='22023'; end if;
  -- same lock order as review (request first, then student)
  perform 1 from public.guardian_link_requests where student_id=p_student_id and guardian_id=p_guardian_id for update;
  select * into s from public.students where id=p_student_id for update;
  if s.id is null or not public.can_administer_student(p_student_id) or not public.assoc_writable(s.association_id) then
    raise exception 'لا تملك صلاحية إدارة ارتباطات هذا الطالب' using errcode='42501';
  end if;
  delete from public.student_guardians where student_id=p_student_id and guardian_id=p_guardian_id;
  get diagnostics v_count=row_count;
  if v_count=0 then return jsonb_build_object('ok',true,'removed',false); end if;
  update public.guardian_link_requests set status='rejected',reason='إزالة الارتباط: '||v_reason,admin_id=auth.uid(),admin_at=now()
    where student_id=p_student_id and guardian_id=p_guardian_id and status in ('pending','teacher_approved','approved');
  -- maintain a single pointer for old clients; all remaining links retain equal access.
  if not exists(select 1 from public.student_guardians where student_id=p_student_id and is_primary) then
    update public.student_guardians set is_primary=true where student_id=p_student_id and guardian_id=(
      select guardian_id from public.student_guardians where student_id=p_student_id order by created_at,guardian_id limit 1);
  end if;
  perform public.rc_audit('student_guardians',p_student_id::text,'rc_unlink_guardian',jsonb_build_object('guardian_id',p_guardian_id,'reason',v_reason));
  return jsonb_build_object('ok',true,'removed',true);
end $function$;

CREATE OR REPLACE FUNCTION public.set_student_primary_guardian(p_student_id uuid, p_guardian_id uuid DEFAULT NULL::uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare s public.students%rowtype;
begin
  select * into s from public.students where id=p_student_id for update;
  if auth.uid() is null or s.id is null or not public.can_administer_student(p_student_id)  then
    raise exception 'لا تملك صلاحية إدارة ارتباطات هذا الطالب' using errcode='42501';
  end if;
  if p_guardian_id is null then
    if exists(select 1 from public.student_guardians where student_id=p_student_id) then
      raise exception 'إزالة الارتباطات تتطلب اختيار ولي الأمر المحدد من إدارة الارتباطات الجديدة' using errcode='22023';
    end if;
    return;
  end if;
  if exists(select 1 from public.student_guardians where student_id=p_student_id and guardian_id=p_guardian_id) then return; end if;
  raise exception 'يجب إرسال طلب ربط ولي الأمر واعتماده من طلبات الاعتماد' using errcode='42501';
end $function$;

CREATE OR REPLACE FUNCTION public.report_v2_atomic_session_candidate(p_halaqa uuid, p_from date, p_to date, p_track text, p_kind text, p_student uuid, p_family text DEFAULT 'session'::text)
 RETURNS jsonb
 LANGUAGE sql
 STABLE
 SET search_path TO ''
AS $function$
with valid as materialized (
 select p_halaqa is not null and p_from is not null and p_to is not null
 and isfinite(p_from) and isfinite(p_to) and p_from<=p_to
 and case when isfinite(p_from) and isfinite(p_to) then p_to-p_from<=366 else false end
 and p_track in ('all','general_hifz','tathbit')
 and p_kind in ('all','tasmee','sard','review','test','tajweed','tilawah','lesson','other')
 and p_family in ('session','individual','behavior','points','program','guardian','guardian_staff')
 and (p_family<>'guardian' or (p_student is not null and p_track='all' and p_kind='all')) as ok
), allowed as materialized (
 select h.id from public.halaqas h
 where (select ok from valid) is true and h.id=p_halaqa and auth.uid() is not null
 and h.active and (public.assoc_ok(h.association_id) OR (p_family='guardian' and public.rc18_guardian_owns_student(p_student)))
 and ((p_family<>'guardian' and public."current_role"()::text in ('admin','supervisor','teacher') and public.can_manage_halaqa(h.id))
   or (p_family='guardian' and public."current_role"()::text='guardian' and exists (
     select 1 from public.students st join public.student_guardians g on g.student_id=st.id
     where st.id=p_student and st.status='active' and st.halaqa_id=h.id and g.guardian_id=auth.uid()
   )))
 and (p_family<>'program' or (h.active and nullif(h.halaqa_type,'') is not null and h.halaqa_type<>'regular'))
), sessions as materialized (
 select s.id,s.session_date,s.session_type::text as kind,s.status
 from public.sessions s join allowed h on h.id=s.halaqa_id
 where s.session_date between p_from and p_to and s.status<>'cancelled'
 and (p_kind='all' or s.session_type::text=p_kind)
 order by s.session_date,s.id limit 10001
), attendance as materialized (
 select a.id,a.session_id,a.student_id,a.status::text as status
 from public.attendance_records a join sessions s on s.id=a.session_id
 where p_family in ('session','individual','program','guardian','guardian_staff') and (p_student is null or a.student_id=p_student) order by a.id limit 10001
), recitations as materialized (
 select r.id,r.session_id,r.student_id,r.activity_type::text as activity,
 r.start_surah::text,r.start_ayah::text,r.end_surah::text,r.end_ayah::text,
 r.start_page::text,r.end_page::text,r.pages_count::text,r.mistakes::text,r.prompts::text,r.safety_percentage::text,r.evaluation::text,r.scoring_version::text,
 case when p_family in ('session','individual','points','program') then r.points::text end as points,
 case when p_family='program' and jsonb_typeof(r.selection_data#>'{tilawah_assessment,overall_score}')='number' then r.selection_data#>>'{tilawah_assessment,overall_score}' end as program_score
 from public.recitation_entries r join sessions s on s.id=r.session_id
 where p_family<>'behavior' and (p_student is null or r.student_id=p_student) order by r.id limit 10001
), behavior as materialized (
 select n.id,n.session_id,n.student_id,n.behavior::text,n.behavior_score::text
 from public.student_daily_notes n join sessions s on s.id=n.session_id
 where p_family in ('individual','behavior','guardian_staff') and (p_student is null or n.student_id=p_student)
 order by n.id limit 10001
), referenced as materialized (
 select student_id from attendance union select student_id from recitations union select student_id from behavior
), identities as materialized (
 select x.student_id,st.full_name,st.track_code::text as track
 from referenced x left join public.students st on st.id=x.student_id
), selected as materialized (
 select * from identities where p_track='all' or track=p_track or (p_track='general_hifz' and track='sard')
)
select case
 when (select ok from valid) is not true then jsonb_build_object('status','invalid_request','official',false)
 when not exists(select 1 from allowed) then jsonb_build_object('status','denied','official',false)
 when (select count(*) from sessions)>10000 or (select count(*) from attendance)+(select count(*) from recitations)+(select count(*) from behavior)>10000
 then jsonb_build_object('status','limit_exceeded','official',false)
 -- A moved student can have visible session evidence but an inaccessible identity.
 -- Do not silently inner-join it away, infer the name, or override student RLS.
 when exists(select 1 from identities where full_name is null or btrim(full_name)='')
 then jsonb_build_object('status','identity_unavailable','official',false)
 else jsonb_build_object(
 'status','diagnostic','official',false,'readMethod','single_statement','scopeId',p_halaqa,
 'from',p_from,'to',p_to,'track',p_track,'sessionType',p_kind,'studentId',p_student,
 'trackBasis','current_visible_track','historicalRoster','unknown','family',p_family,
 'sessions',coalesce((select jsonb_agg(jsonb_build_object('sessionId',id,'date',session_date,'kind',kind,'status',status) order by session_date,id) from sessions),'[]'::jsonb),
 'attendance',coalesce((select jsonb_agg(jsonb_build_object('recordId',a.id,'sessionId',a.session_id,'studentId',a.student_id,'name',i.full_name,'track',i.track,'status',a.status) order by a.id) from attendance a join selected i using(student_id)),'[]'::jsonb),
 'recitations',coalesce((select jsonb_agg(jsonb_build_object('recordId',r.id,'sessionId',r.session_id,'studentId',r.student_id,'name',i.full_name,'track',i.track,'activity',r.activity,
 'startSurah',r.start_surah,'startAyah',r.start_ayah,'endSurah',r.end_surah,'endAyah',r.end_ayah,'startPage',r.start_page,'endPage',r.end_page,'pages',r.pages_count,'mistakes',r.mistakes,'prompts',r.prompts,'quality',r.safety_percentage,'evaluation',r.evaluation,'scoringVersion',r.scoring_version,'points',r.points,'programScore',r.program_score) order by r.id) from recitations r join selected i using(student_id)),'[]'::jsonb),
 'behavior',coalesce((select jsonb_agg(jsonb_build_object('recordId',n.id,'sessionId',n.session_id,'studentId',n.student_id,'name',i.full_name,'track',i.track,'behavior',n.behavior,'score',n.behavior_score) order by n.id) from behavior n join selected i using(student_id)),'[]'::jsonb))
 end
$function$;

CREATE OR REPLACE FUNCTION public.stamp_association()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  -- Halaqas/students use explicit association and actual parent, never the actor.
  if tg_table_name='profiles' then
    -- New guardian accounts do not inherit an association; leave explicit values unchanged.
    if new.role::text='guardian' OR coalesce(new.requested_role::text,'')='guardian' then return new; end if;
  end if;
  if new.association_id is null then new.association_id := public.my_association(); end if;
  return new;
end $function$;

DROP TRIGGER "rc66_stamp_association" ON public."halaqas";

DROP TRIGGER "rc90_halaqa_assoc_students" ON public."halaqas";
CREATE TRIGGER rc90_halaqa_assoc_students AFTER UPDATE ON public.halaqas FOR EACH ROW WHEN (OLD.association_id IS DISTINCT FROM NEW.association_id) EXECUTE FUNCTION public.rc90_halaqa_assoc_students();

DROP TRIGGER "rc66_stamp_association" ON public."students";

DROP TRIGGER "rc90_student_assoc" ON public."students";
CREATE TRIGGER rc90_student_assoc BEFORE INSERT OR UPDATE OF halaqa_id,association_id ON public.students FOR EACH ROW EXECUTE FUNCTION public.rc90_student_assoc();

-- Production 2026-12-24 drift: 20 touched tables already have a four-policy split.
-- Remove exactly those known split policies; preserve independent unrelated splits.
DO $drift$
DECLARE tbl text; pol text;
BEGIN
 FOREACH tbl IN ARRAY ARRAY['announcements','attendance_records','certificates','guardian_link_requests','halaqas','monthly_comments','recitation_entries','sessions','smart_plan_health_daily','smart_plan_month_archives','smart_plan_phase_states','smart_plans','student_badge_awards','student_daily_notes','student_exams','student_goals','student_guardians','student_halaqa_memberships','student_points','students'] LOOP
   FOREACH pol IN ARRAY ARRAY['rc66_assoc_isolation_read','rc66_assoc_isolation_write_del','rc66_assoc_isolation_write_ins','rc66_assoc_isolation_write_upd'] LOOP
     EXECUTE format('DROP POLICY %I ON public.%I',pol,tbl);
   END LOOP;
 END LOOP;
END $drift$;

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."announcements";
CREATE POLICY "rc66_assoc_read_v2" ON public."announcements" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND halaqa_id IS NOT NULL AND public.can_access_halaqa(halaqa_id)) ELSE (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."announcements" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."announcements" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."announcements" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."attendance_records";
CREATE POLICY "rc66_assoc_read_v2" ON public."attendance_records" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."attendance_records" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_update_v2" ON public."attendance_records" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."attendance_records" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id))));

DROP POLICY "rc66_assoc_isolation" ON public."certificate_revisions";
CREATE POLICY "rc66_assoc_read_v2" ON public."certificate_revisions" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND EXISTS (SELECT 1 FROM public.certificates c WHERE c.id=certificate_revisions.certificate_id AND c.status='issued' AND public.rc18_guardian_owns_student(c.student_id))) ELSE (assoc_ok(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."certificate_revisions" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."certificate_revisions" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."certificate_revisions" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(competition_v2_private.assoc_of_certificate_policy(certificate_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."certificates";
CREATE POLICY "rc66_assoc_read_v2" ON public."certificates" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND status='issued' AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."certificates" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."certificates" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."certificates" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."guardian_link_requests";
CREATE POLICY "rc66_assoc_read_v2" ON public."guardian_link_requests" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((guardian_id=auth.uid() AND status='approved' AND public.rc18_guardian_owns_student(student_id)) OR public.can_administer_student(student_id));
CREATE POLICY "rc66_assoc_insert_v2" ON public."guardian_link_requests" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_update_v2" ON public."guardian_link_requests" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."guardian_link_requests" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."halaqas";
CREATE POLICY "rc66_assoc_read_v2" ON public."halaqas" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.can_access_halaqa(id)) ELSE (assoc_ok(COALESCE(association_id))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."halaqas" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_update_v2" ON public."halaqas" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_delete_v2" ON public."halaqas" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(association_id)));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."monthly_comments";
CREATE POLICY "rc66_assoc_read_v2" ON public."monthly_comments" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."monthly_comments" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."monthly_comments" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."monthly_comments" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));

DROP POLICY "rc66_assoc_isolation" ON public."notifications";
CREATE POLICY "rc66_assoc_read_v2" ON public."notifications" AS RESTRICTIVE FOR SELECT TO "authenticated" USING ((assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id)))) OR (recipient_id=auth.uid()));
CREATE POLICY "rc66_assoc_insert_v2" ON public."notifications" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_update_v2" ON public."notifications" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."notifications" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_session(session_id))));

DROP POLICY "rc66_assoc_isolation" ON public."profiles";
CREATE POLICY "rc66_assoc_read_v2" ON public."profiles" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (id = auth.uid()) ELSE (assoc_ok(COALESCE(association_id))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."profiles" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_update_v2" ON public."profiles" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_delete_v2" ON public."profiles" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(association_id)));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."recitation_entries";
CREATE POLICY "rc66_assoc_read_v2" ON public."recitation_entries" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."recitation_entries" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."recitation_entries" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."recitation_entries" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."sessions";
CREATE POLICY "rc66_assoc_read_v2" ON public."sessions" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.can_access_halaqa(halaqa_id)) ELSE (assoc_ok(assoc_of_halaqa(halaqa_id))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."sessions" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(assoc_of_halaqa(halaqa_id)));
CREATE POLICY "rc66_assoc_update_v2" ON public."sessions" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(assoc_of_halaqa(halaqa_id))) WITH CHECK (assoc_ok(assoc_of_halaqa(halaqa_id)));
CREATE POLICY "rc66_assoc_delete_v2" ON public."sessions" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(assoc_of_halaqa(halaqa_id)));

DROP POLICY "rc66_assoc_isolation" ON public."smart_plan_events";
CREATE POLICY "rc66_assoc_read_v2" ON public."smart_plan_events" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."smart_plan_events" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."smart_plan_events" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."smart_plan_events" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."smart_plan_health_daily";
CREATE POLICY "rc66_assoc_read_v2" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));
CREATE POLICY "rc66_assoc_update_v2" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."smart_plan_health_daily" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_plan(plan_id))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."smart_plan_month_archives";
CREATE POLICY "rc66_assoc_read_v2" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."smart_plan_month_archives" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."smart_plan_phase_states";
CREATE POLICY "rc66_assoc_read_v2" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_update_v2" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."smart_plan_phase_states" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id))));

DROP POLICY "rc66_assoc_isolation" ON public."smart_plan_phases";
CREATE POLICY "rc66_assoc_read_v2" ON public."smart_plan_phases" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND EXISTS (SELECT 1 FROM public.smart_plans sp WHERE sp.id=smart_plan_phases.plan_id)) ELSE (assoc_ok(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."smart_plan_phases" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."smart_plan_phases" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."smart_plan_phases" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_plan(plan_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."smart_plans";
CREATE POLICY "rc66_assoc_read_v2" ON public."smart_plans" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND EXISTS (SELECT 1 FROM public.students sx WHERE sx.halaqa_id=smart_plans.halaqa_id AND public.rc18_guardian_owns_student(sx.id) AND (smart_plans.scope_type='halaqa' OR (smart_plans.scope_type='category' AND smart_plans.category_id=sx.category_id) OR (smart_plans.scope_type='student' AND smart_plans.student_id=sx.id)))) ELSE (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."smart_plans" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."smart_plans" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."smart_plans" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."student_badge_awards";
CREATE POLICY "rc66_assoc_read_v2" ON public."student_badge_awards" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."student_badge_awards" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_update_v2" ON public."student_badge_awards" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."student_badge_awards" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id))));

DROP POLICY "rc66_assoc_isolation" ON public."student_categories";
CREATE POLICY "rc66_assoc_read_v2" ON public."student_categories" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND EXISTS (SELECT 1 FROM public.students sx WHERE sx.category_id=student_categories.id AND public.rc18_guardian_owns_student(sx.id))) ELSE (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."student_categories" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."student_categories" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."student_categories" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."student_daily_notes";
CREATE POLICY "rc66_assoc_read_v2" ON public."student_daily_notes" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND parent_visible AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."student_daily_notes" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."student_daily_notes" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."student_daily_notes" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_session(session_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."student_exams";
CREATE POLICY "rc66_assoc_read_v2" ON public."student_exams" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."student_exams" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));
CREATE POLICY "rc66_assoc_update_v2" ON public."student_exams" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."student_exams" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), competition_v2_private.assoc_of_certificate_policy(certificate_id))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."student_goals";
CREATE POLICY "rc66_assoc_read_v2" ON public."student_goals" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."student_goals" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."student_goals" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."student_goals" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."student_guardians";
CREATE POLICY "rc66_assoc_read_v2" ON public."student_guardians" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND guardian_id = auth.uid() AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."student_guardians" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_update_v2" ON public."student_guardians" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."student_guardians" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."student_halaqa_memberships";
CREATE POLICY "rc66_assoc_read_v2" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_update_v2" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."student_halaqa_memberships" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."student_points";
CREATE POLICY "rc66_assoc_read_v2" ON public."student_points" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(student_id)) ELSE (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."student_points" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_update_v2" ON public."student_points" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by)))) WITH CHECK (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));
CREATE POLICY "rc66_assoc_delete_v2" ON public."student_points" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(assoc_of_student(student_id), assoc_of_profile(created_by))));

DROP POLICY IF EXISTS "rc66_assoc_isolation" ON public."students";
CREATE POLICY "rc66_assoc_read_v2" ON public."students" AS RESTRICTIVE FOR SELECT TO "authenticated" USING (CASE WHEN halaqati_scope_private.is_guardian_account() THEN (public."current_role"()='guardian'::public.app_role AND public.rc18_guardian_owns_student(id)) ELSE (assoc_ok(COALESCE(association_id))) END);
CREATE POLICY "rc66_assoc_insert_v2" ON public."students" AS RESTRICTIVE FOR INSERT TO "authenticated" WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_update_v2" ON public."students" AS RESTRICTIVE FOR UPDATE TO "authenticated" USING (assoc_ok(COALESCE(association_id))) WITH CHECK (assoc_ok(COALESCE(association_id)));
CREATE POLICY "rc66_assoc_delete_v2" ON public."students" AS RESTRICTIVE FOR DELETE TO "authenticated" USING (assoc_ok(COALESCE(association_id)));

ALTER POLICY rc42_link_requests_read ON public.guardian_link_requests USING ((guardian_id=auth.uid() AND status='approved' AND public.rc18_guardian_owns_student(student_id)) OR public.can_administer_student(student_id));
