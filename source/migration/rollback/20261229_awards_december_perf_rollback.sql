-- Rollback for 20261229_awards_december_perf.sql
DROP INDEX IF EXISTS halaqati_awards_private.idx_qcf_ayah_layout_pos_fwd;
DROP INDEX IF EXISTS halaqati_awards_private.idx_qcf_ayah_layout_pos_rev;

CREATE OR REPLACE FUNCTION halaqati_awards_private.range_keys(a integer, b integer, route text)
 RETURNS integer[]
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
 select coalesce(array_agg(distinct ((q.page-1)*15+l)),'{}'::integer[])
 from halaqati_awards_private.qcf_ayah_layout q cross join lateral generate_series(q.first_line,q.last_line) l
 where halaqati_awards_private.route_position(q.surah,q.ayah,route) between a and b
$function$;
