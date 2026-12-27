-- Review-only migration: detect student category drift in halaqati_awards_private.read_snapshot.
-- Preserves ALL existing permissions, donor redaction, ordering, and fields verbatim.
-- Do NOT apply without explicit owner approval.
--
-- Changes inside halaqati_awards_private.read_snapshot(date, uuid, text):
--   1. Joins public.students and public.student_categories (matching compute_core's exact
--      c.id = s.category_id and c.halaqa_id = p_halaqa scope condition).
--   2. Adds per-row fields:
--        current_category_id   uuid    (current category in p_halaqa, or snapshot value if student row absent)
--        current_category_name text    (current category name in p_halaqa, or snapshot value if student row absent)
--        category_stale        boolean (true when student exists and current category_id <> snapshot category_id)
--   3. Adds draft-level category_stale boolean and sets needs_recompute = true when status = 'draft',
--      actor_role in ('admin','staff'), and either archive changed OR any row has category_stale = true.
--
-- Verified live state (2026-12-27):
--   Latest run for month='2026-11-01', halaqa_id='c6c109b3-b65b-4f23-9066-991e3cc61019',
--   track='general_hifz' is run_id = 2 (status = 'draft').
--   Two rows are currently stale in run_id = 2:
--     * عمر محمد حمدان أبو هجرس: فئة البراعم -> فئة السنابل
--     * مؤمن صالح بيومي العقاد:  null        -> فئة الرواد

begin;

create or replace function halaqati_awards_private.read_snapshot(
  p_month date,
  p_halaqa uuid,
  p_track text
)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $function$
declare
  actor_role text;
  rr halaqati_awards_private.runs%rowtype;
  m date;
  rows jsonb;
  v_category_stale boolean := false;
begin
  m := halaqati_awards_private.month_key(p_month);
  actor_role := halaqati_awards_private.scope_role(p_halaqa);
  if actor_role is null then
    raise exception 'not allowed' using errcode = '42501';
  end if;
  if p_track not in ('general_hifz', 'tathbit', 'program', 'improvement', 'attendance', 'behavior') or p_track is null then
    raise exception 'invalid track' using errcode = '22023';
  end if;

  select * into rr
  from halaqati_awards_private.runs
  where month = m
    and halaqa_id = p_halaqa
    and track = p_track
    and (actor_role in ('admin', 'staff') or status = 'approved')
  order by id desc
  limit 1;

  if not found then
    return jsonb_build_object(
      'month', m,
      'halaqa_id', p_halaqa,
      'track', p_track,
      'status', 'unavailable',
      'rows', '[]'::jsonb
    );
  end if;

  select exists (
    select 1
    from halaqati_awards_private.results r
    join public.students s on s.id = r.student_id
    left join public.student_categories sc
      on sc.id = s.category_id and sc.halaqa_id = p_halaqa
    where r.run_id = rr.id
      and sc.id is distinct from r.category_id
  )
  into v_category_stale;

  select coalesce(jsonb_agg(
    jsonb_build_object(
      'student_id', r.student_id,
      'name', r.name,
      'category_id', r.category_id,
      'category_name', r.category_name,
      'current_category_id', case when s.id is not null then sc.id else r.category_id end,
      'current_category_name', case when s.id is not null then sc.name else r.category_name end,
      'category_stale', (s.id is not null and sc.id is distinct from r.category_id),
      'grade', case when actor_role = 'donor' then jsonb_build_object('score', r.grade->'score', 'state', r.grade->'state') else r.grade end,
      'metrics', case when actor_role <> 'donor' then r.metrics end,
      'rank', r.rank,
      'winner', r.winner,
      'certificate', r.certificate
    )
    order by r.category_id, r.rank nulls last, r.name, r.student_id
  ), '[]'::jsonb)
  into rows
  from halaqati_awards_private.results r
  left join public.students s on s.id = r.student_id
  left join public.student_categories sc
    on sc.id = s.category_id and sc.halaqa_id = p_halaqa
  where r.run_id = rr.id
    and (
      actor_role in ('admin', 'staff')
      or actor_role = 'guardian' and exists (
        select 1 from public.student_guardians g
        where g.guardian_id = (select auth.uid()) and g.student_id = r.student_id
      )
      or actor_role = 'donor' and r.winner
    );

  return jsonb_build_object(
    'month', m,
    'halaqa_id', p_halaqa,
    'track', p_track,
    'status', rr.status,
    'run_id', rr.id,
    'policy', rr.policy,
    'policy_version', rr.policy_version,
    'computed_at', rr.computed_at,
    'category_stale', v_category_stale,
    'needs_recompute', (
      rr.status = 'draft'
      and actor_role in ('admin', 'staff')
      and (
        halaqati_awards_private.v29131_archive_changed(rr.month, rr.halaqa_id, rr.track, rr.computed_at)
        or v_category_stale
      )
    ),
    'rows', rows
  );
end
$function$;

revoke all on function halaqati_awards_private.read_snapshot(date, uuid, text) from public, anon;
grant execute on function halaqati_awards_private.read_snapshot(date, uuid, text) to authenticated;

notify pgrst, 'reload schema';

commit;

-- MANUAL ONLY (run after explicit owner approval; do NOT uncomment in migration):
-- Recomputes the 2026-11-01 general_hifz draft run (expected latest run_id = 2) so
-- عمر محمد حمدان أبو هجرس moves to فئة السنابل and مؤمن صالح بيومي العقاد moves to فئة الرواد:
--
-- Authenticated admin session (PostgREST / app JWT):
-- select public.rc_awards_v2_compute('2026-11-01'::date, 'c6c109b3-b65b-4f23-9066-991e3cc61019'::uuid, 'general_hifz', 2::bigint, null);
--
-- Or in SQL Editor (where auth.uid() is null, supply an approved admin profile UUID):
-- select halaqati_awards_private.compute_core('2026-11-01'::date, 'c6c109b3-b65b-4f23-9066-991e3cc61019'::uuid, 'general_hifz', 2::bigint, null, '<ADMIN_PROFILE_UUID>'::uuid);
