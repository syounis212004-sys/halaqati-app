-- CI ONLY: isolated synthetic a12_fixture. Never run this file on production.
\set ON_ERROR_STOP on
BEGIN;
DO $guard$
BEGIN
  IF current_database()<>'a12_fixture' THEN RAISE EXCEPTION 'Requires isolated a12_fixture'; END IF;
  IF NOT EXISTS(SELECT 1 FROM rc_internal.b1_shadow_config WHERE singleton AND state='dormant')
     OR EXISTS(SELECT 1 FROM rc_internal.b1_scope_counters)
     OR EXISTS(SELECT 1 FROM pg_trigger WHERE tgfoid IN
       ('rc_internal.b1_capture_global_event()'::regprocedure,
        'rc_internal.b1_capture_recitation_scope()'::regprocedure,
        'rc_internal.b1_invalidate_shadow()'::regprocedure))
     THEN RAISE EXCEPTION 'B1 install was not dormant'; END IF;
  IF has_function_privilege('authenticated','rc_internal.b1_shadow_meta()','EXECUTE')
     OR has_table_privilege('authenticated','rc_internal.b1_scope_counters','SELECT')
     THEN RAISE EXCEPTION 'B1 exposure'; END IF;
END $guard$;
LOCK TABLE public.recitation_entries,rc_internal.change_log IN ACCESS EXCLUSIVE MODE;
CREATE TRIGGER b1_shadow_global_insert AFTER INSERT ON rc_internal.change_log
  FOR EACH ROW EXECUTE FUNCTION rc_internal.b1_capture_global_event();
CREATE TRIGGER b1_shadow_recitation_iud AFTER INSERT OR UPDATE OR DELETE ON public.recitation_entries
  FOR EACH ROW EXECUTE FUNCTION rc_internal.b1_capture_recitation_scope();
CREATE TRIGGER b1_shadow_illegal_log_change AFTER UPDATE OR TRUNCATE ON rc_internal.change_log
  FOR EACH STATEMENT EXECUTE FUNCTION rc_internal.b1_invalidate_shadow();
UPDATE rc_internal.b1_shadow_config
   SET state='shadow',generation=gen_random_uuid(),started_at=clock_timestamp()
 WHERE singleton AND state='dormant';
COMMIT;

-- Verify scoped real source-row UPDATE, cross-session isolation, owner parity,
-- movement invalidation and rollback. All synthetic fixtures.
DO $tests$
DECLARE
  a uuid:=md5('session-A')::uuid;
  b uuid:=md5('session-B')::uuid;
  ra uuid:=md5('rec-A')::uuid;
  rb uuid:=md5('rec-B')::uuid;
  teacher_a uuid;
  platform_owner uuid;
  base_a jsonb; after_a jsonb; base_owner jsonb; after_owner jsonb;
  old_total numeric; old_a numeric; old_b numeric; old_ra numeric; old_rb numeric;
BEGIN
  IF NOT EXISTS(SELECT 1 FROM public.recitation_entries WHERE id=ra AND session_id=a)
     OR NOT EXISTS(SELECT 1 FROM public.recitation_entries WHERE id=rb AND session_id=b)
    THEN RAISE EXCEPTION 'Expected synthetic rec-A and rec-B rows'; END IF;
  SELECT ht.teacher_id INTO STRICT teacher_a FROM public.sessions s
     JOIN public.halaqa_teachers ht ON ht.halaqa_id=s.halaqa_id WHERE s.id=a LIMIT 1;
  SELECT id INTO STRICT platform_owner FROM public.profiles WHERE is_platform_owner AND role='admin';
  PERFORM set_config('request.jwt.claim.sub',teacher_a::text,true);
  IF NOT EXISTS(SELECT 1 FROM public.sessions s WHERE s.id=a AND public.can_manage_halaqa(s.halaqa_id))
     OR EXISTS(SELECT 1 FROM public.sessions s WHERE s.id=b AND public.can_manage_halaqa(s.halaqa_id))
    THEN RAISE EXCEPTION 'Teacher A fixture scope is not isolated'; END IF;
  base_a:=rc_internal.b1_shadow_meta();
  IF base_a->>'ready' IS DISTINCT FROM 'true' THEN RAISE EXCEPTION 'B1 shadow not ready: %',base_a; END IF;
  PERFORM set_config('request.jwt.claim.sub',platform_owner::text,true);
  base_owner:=rc_internal.b1_shadow_meta();
  IF base_owner->>'ready' IS DISTINCT FROM 'true' THEN RAISE EXCEPTION 'Owner shadow not ready'; END IF;

  UPDATE public.recitation_entries SET pages_count=pages_count WHERE id=rb;
  after_owner:=rc_internal.b1_shadow_meta();
  IF base_owner->>'recitation_signature' IS NOT DISTINCT FROM after_owner->>'recitation_signature'
     THEN RAISE EXCEPTION 'Owner did not observe session-B write'; END IF;
  PERFORM set_config('request.jwt.claim.sub',teacher_a::text,true);
  after_a:=rc_internal.b1_shadow_meta();
  IF base_a->>'recitation_signature' IS DISTINCT FROM after_a->>'recitation_signature'
     OR base_a->>'global_probe_signature' IS NOT DISTINCT FROM after_a->>'global_probe_signature'
     THEN RAISE EXCEPTION 'Unrelated session polluted teacher-A scoped token or global event missing'; END IF;
  UPDATE public.recitation_entries SET pages_count=pages_count WHERE id=ra;
  IF rc_internal.b1_shadow_meta()->>'recitation_signature' IS NOT DISTINCT FROM after_a->>'recitation_signature'
    THEN RAISE EXCEPTION 'Teacher-A did not observe own-session write'; END IF;

  SELECT coalesce(sum(event_n),0) INTO old_total FROM rc_internal.b1_scope_counters
    WHERE scope_kind='all' AND tbl='recitation_entries';
  SELECT coalesce(sum(event_n),0),coalesce(sum(reset_n),0) INTO old_a,old_ra
    FROM rc_internal.b1_scope_counters WHERE scope_kind='session' AND scope_key=a;
  SELECT coalesce(sum(event_n),0),coalesce(sum(reset_n),0) INTO old_b,old_rb
    FROM rc_internal.b1_scope_counters WHERE scope_kind='session' AND scope_key=b;
  BEGIN
    UPDATE public.recitation_entries SET session_id=b WHERE id=ra;
    IF (SELECT coalesce(sum(event_n),0) FROM rc_internal.b1_scope_counters WHERE scope_kind='session' AND scope_key=a)<>old_a+1
       OR (SELECT coalesce(sum(reset_n),0) FROM rc_internal.b1_scope_counters WHERE scope_kind='session' AND scope_key=a)<>old_ra+1
       OR (SELECT coalesce(sum(event_n),0) FROM rc_internal.b1_scope_counters WHERE scope_kind='session' AND scope_key=b)<>old_b+1
       OR (SELECT coalesce(sum(reset_n),0) FROM rc_internal.b1_scope_counters WHERE scope_kind='session' AND scope_key=b)<>old_rb+1
      THEN RAISE EXCEPTION 'OLD/NEW move not captured in both scopes'; END IF;
    RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='forced move rollback';
  EXCEPTION WHEN SQLSTATE 'P0002' THEN NULL;
  END;
  IF NOT EXISTS(SELECT 1 FROM public.recitation_entries WHERE id=ra AND session_id=a)
     OR (SELECT coalesce(sum(event_n),0) FROM rc_internal.b1_scope_counters WHERE scope_kind='all' AND tbl='recitation_entries')<>old_total
     OR (SELECT coalesce(sum(event_n),0) FROM rc_internal.b1_scope_counters WHERE scope_kind='session' AND scope_key=a)<>old_a
     OR (SELECT coalesce(sum(event_n),0) FROM rc_internal.b1_scope_counters WHERE scope_kind='session' AND scope_key=b)<>old_b
    THEN RAISE EXCEPTION 'Move / counters escaped rollback'; END IF;

  BEGIN
    DELETE FROM public.recitation_entries WHERE id=ra;
    IF (SELECT coalesce(sum(reset_n),0) FROM rc_internal.b1_scope_counters WHERE scope_kind='session' AND scope_key=a)<>old_ra+1
       THEN RAISE EXCEPTION 'Delete not captured as reset'; END IF;
    RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='forced delete rollback';
  EXCEPTION WHEN SQLSTATE 'P0002' THEN NULL;
  END;
  BEGIN
    UPDATE rc_internal.change_log SET row_id=row_id WHERE seq=(SELECT min(seq) FROM rc_internal.change_log);
    IF rc_internal.b1_shadow_meta()->>'ready' IS DISTINCT FROM 'false' THEN RAISE EXCEPTION 'Illegal log update did not invalidate shadow'; END IF;
    RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='forced invalidation rollback';
  EXCEPTION WHEN SQLSTATE 'P0002' THEN NULL;
  END;
  IF rc_internal.b1_shadow_meta()->>'ready' IS DISTINCT FROM 'true' THEN RAISE EXCEPTION 'Rollback failed to recover shadow'; END IF;
  PERFORM set_config('request.jwt.claim.sub','',true);
END $tests$;
-- Prepare separate real source rows in distinct global hash buckets so a
-- late-commit race can be measured without artificial contention.
WITH chosen_a AS (SELECT md5('b1-ci-late-A')::uuid AS id),
 chosen_b AS (
   SELECT md5('b1-ci-fast-B-'||g)::uuid AS id
   FROM generate_series(1,128) g
   WHERE (hashtextextended((md5('b1-ci-fast-B-'||g)::uuid)::text,0)&31)
         <> (hashtextextended((SELECT id::text FROM chosen_a),0)&31)
   ORDER BY g LIMIT 1
 )
INSERT INTO public.recitation_entries(id,session_id,student_id,activity_type,pages_count,teacher_note)
 SELECT c.id,r.session_id,r.student_id,r.activity_type,0,'B1 synthetic late'
 FROM chosen_a c JOIN public.recitation_entries r ON r.id=md5('rec-A')::uuid
 UNION ALL
 SELECT c.id,r.session_id,r.student_id,r.activity_type,0,'B1 synthetic fast'
 FROM chosen_b c JOIN public.recitation_entries r ON r.id=md5('rec-B')::uuid;
SELECT 'B1 DORMANT/SCOPED/OWNER/MOVE/DELETE/ROLLBACK/INVALIDATION PASSED' AS result;
