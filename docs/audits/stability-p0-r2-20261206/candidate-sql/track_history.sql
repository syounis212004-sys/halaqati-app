-- CANDIDATE ONLY; requires staging role/trigger rehearsal and version drift preflight.
-- No direct writes to history by API roles. The history starts at installation,
-- not at enrollment; no invented transitions before the observed baseline.
CREATE SCHEMA IF NOT EXISTS halaqati_stability_private;
REVOKE ALL ON SCHEMA halaqati_stability_private FROM PUBLIC, anon, authenticated;
CREATE TABLE IF NOT EXISTS public.student_track_history (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 student_id uuid NOT NULL REFERENCES public.students(id) ON DELETE RESTRICT,
 effective_date date NOT NULL,
 track_code text CHECK (track_code IS NULL OR track_code IN ('general_hifz','tathbit')),
 previous_track_code text CHECK (previous_track_code IS NULL OR previous_track_code IN ('general_hifz','tathbit')),
 event_kind text NOT NULL CHECK (event_kind IN ('baseline','change')),
 actor_id uuid,
 recorded_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX IF NOT EXISTS student_track_history_lookup ON public.student_track_history(student_id,effective_date DESC,id DESC);
ALTER TABLE public.student_track_history ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.student_track_history FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.student_track_history TO authenticated;
DROP POLICY IF EXISTS stability_track_read ON public.student_track_history;
CREATE POLICY stability_track_read ON public.student_track_history FOR SELECT TO authenticated
 USING (public."current_role"() IS NOT NULL AND public.rc18_can_manage_student(student_id));
-- Lock out concurrent track edits during baseline capture/trigger installation.
LOCK TABLE public.students IN SHARE ROW EXCLUSIVE MODE;
INSERT INTO public.student_track_history(student_id,effective_date,track_code,event_kind)
SELECT s.id,(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date,s.track_code,'baseline'
FROM public.students s WHERE NOT EXISTS (SELECT 1 FROM public.student_track_history h WHERE h.student_id=s.id);
CREATE OR REPLACE FUNCTION halaqati_stability_private.record_track_history()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $history$
BEGIN
 IF TG_OP = 'INSERT' THEN
   INSERT INTO public.student_track_history(student_id,effective_date,track_code,event_kind,actor_id)
   VALUES (NEW.id,(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date,NEW.track_code,'baseline',auth.uid());
 ELSIF NEW.track_code IS DISTINCT FROM OLD.track_code THEN
   INSERT INTO public.student_track_history(student_id,effective_date,track_code,previous_track_code,event_kind,actor_id)
   VALUES (NEW.id,(clock_timestamp() AT TIME ZONE 'Asia/Gaza')::date,NEW.track_code,OLD.track_code,'change',auth.uid());
 END IF;
 RETURN NEW;
END $history$;
REVOKE ALL ON FUNCTION halaqati_stability_private.record_track_history() FROM PUBLIC,anon,authenticated;
DROP TRIGGER IF EXISTS stability_student_track_history ON public.students;
CREATE TRIGGER stability_student_track_history AFTER INSERT OR UPDATE OF track_code ON public.students
FOR EACH ROW EXECUTE FUNCTION halaqati_stability_private.record_track_history();
-- Remove the historical type rewrite only. Explicit transition/plan creation is separate.
CREATE OR REPLACE FUNCTION public.rc151_student_track_changed()
RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $track$
BEGIN RETURN NEW; END $track$;
CREATE OR REPLACE FUNCTION public.rc15_guard_recitation_track()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO 'public'
AS $function$
declare
  v_tathbit boolean;
  v_plan_type text;
  v_date date;
  v_program boolean;
  v_saved public.recitation_entries%rowtype;
  v_track text;
  v_has_track boolean;
begin
  select coalesce(nullif(h.halaqa_type, ''), 'regular') <> 'regular'
    into v_program
    from public.sessions s join public.halaqas h on h.id = s.halaqa_id
    where s.id = new.session_id;

  -- Programs assess recitation independently of the student's memorization track.
  -- Preserve RLS and any membership checks on the existing write path.
  if coalesce(v_program, false) and new.activity_type::text not in ('tilawah', 'test') then
    raise exception 'جلسات البرامج تقبل التلاوة والاختبار فقط' using errcode = '23514';
  end if;
  if coalesce(v_program, false) or new.activity_type::text = 'tilawah' then
    new.plan_id := null;
    new.phase_id := null;
    return new;
  end if;

  -- Preserve an existing entry's recorded classification on metadata edits, including legacy upserts.
  -- No new row receives this exception: identity, student, session and activity must match.
  if TG_OP = 'UPDATE' then
    v_saved := OLD;
  else
    select * into v_saved from public.recitation_entries where id = new.id;
  end if;
  if v_saved.id is not null and v_saved.student_id = new.student_id
     and v_saved.session_id = new.session_id and v_saved.activity_type = new.activity_type
     and (new.plan_id is null or new.plan_id is not distinct from v_saved.plan_id)
     and (new.phase_id is null or new.phase_id is not distinct from v_saved.phase_id) then
    new.plan_id := v_saved.plan_id;
    new.phase_id := v_saved.phase_id;
    return new;
  end if;
  select s.session_date into v_date from public.sessions s where s.id = new.session_id;
  select h.track_code into v_track from public.student_track_history h
   where h.student_id = new.student_id and h.effective_date <= v_date
   order by h.effective_date desc,h.id desc limit 1;
  v_has_track := FOUND;
  if not v_has_track then
    -- Do not invent a historical track for new late entries from before the history baseline
    -- once a real transition has occurred. Existing exact-identity edits are handled above.
    if exists (select 1 from public.student_track_history h where h.student_id = new.student_id and h.event_kind = 'change') then
      raise exception 'مسار الطالب التاريخي غير مؤكد؛ يحتاج السجل إلى مراجعة مخولة' using errcode='23514';
    end if;
    select s.track_code into v_track from public.students s where s.id = new.student_id;
  end if;
  v_tathbit := v_track = 'tathbit';
  if coalesce(v_tathbit, false) then
    if new.activity_type::text not in ('tathbit','test') then
      if new.activity_type::text in ('review','review_near','review_far') then
        new.activity_type := 'tathbit'::public.activity_type;
      else
        raise exception 'طالب مسار التثبيت يُسجَّل له تثبيت فقط' using errcode = '23514';
      end if;
    end if;
    new.phase_id := null;
    if new.plan_id is not null then
      select p.plan_type into v_plan_type from public.smart_plans p where p.id = new.plan_id;
      if v_plan_type is distinct from 'tathbit' then new.plan_id := null; end if;
    end if;
    if new.plan_id is null then
      select s.session_date into v_date from public.sessions s where s.id = new.session_id;
      select p.id into new.plan_id from public.smart_plans p
       where p.student_id = new.student_id and p.plan_type = 'tathbit' and p.status <> 'archived'
         and coalesce(v_date, current_date) between p.start_date and p.end_date
       order by p.start_date desc limit 1;
    end if;
  else
    if new.activity_type::text = 'tathbit' then
      raise exception 'التثبيت نشاط خاص بطلاب مسار التثبيت' using errcode = '23514';
    end if;
    if new.plan_id is not null
       and exists (select 1 from public.smart_plans p where p.id = new.plan_id and p.plan_type = 'tathbit') then
      new.plan_id := null;
    end if;
  end if;
  return new;
end $function$;
