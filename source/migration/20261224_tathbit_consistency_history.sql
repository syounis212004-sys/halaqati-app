-- Keep historical completed plans; report only unresolved mismatches.
-- View remains security_invoker; no data, grants or RLS changes.
CREATE OR REPLACE VIEW public.rc15_tathbit_consistency_issues WITH (security_invoker=true) AS
 SELECT 'tathbit_student_non_tathbit_plan'::text AS issue,
    p.id AS record_id,
    p.student_id,
    p.plan_type AS value
   FROM public.smart_plans p
     JOIN public.students s ON s.id = p.student_id
  WHERE p.scope_type = 'student'::text AND s.track_code = 'tathbit'::text AND p.plan_type <> 'tathbit'::text AND p.status NOT IN ('completed','archived')
UNION ALL
 SELECT 'tathbit_plan_non_tathbit_phase'::text AS issue,
    ph.id AS record_id,
    p.student_id,
    ph.phase_type AS value
   FROM public.smart_plan_phases ph
     JOIN public.smart_plans p ON p.id = ph.plan_id
  WHERE p.plan_type = 'tathbit'::text AND ph.phase_type <> 'tathbit'::text AND ph.status NOT IN ('completed','archived') AND p.status NOT IN ('completed','archived')
UNION ALL
 SELECT 'general_student_tathbit_plan'::text AS issue,
    p.id AS record_id,
    p.student_id,
    p.plan_type AS value
   FROM public.smart_plans p
     JOIN public.students s ON s.id = p.student_id
  WHERE p.scope_type = 'student'::text AND s.track_code <> 'tathbit'::text AND p.plan_type = 'tathbit'::text AND p.status NOT IN ('completed','archived');
