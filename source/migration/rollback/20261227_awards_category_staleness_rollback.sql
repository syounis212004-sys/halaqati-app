-- Rollback for 20261227_awards_category_staleness.sql
-- Restores the exact prior live definition and ACL of halaqati_awards_private.read_snapshot.

begin;

create or replace function halaqati_awards_private.read_snapshot(p_month date, p_halaqa uuid, p_track text)
returns jsonb
language plpgsql
stable
security definer
set search_path to ''
as $function$
declare actor_role text; rr halaqati_awards_private.runs%rowtype; m date; rows jsonb;
begin
 m:=halaqati_awards_private.month_key(p_month);
 actor_role:=halaqati_awards_private.scope_role(p_halaqa);
 if actor_role is null then raise exception 'not allowed' using errcode='42501'; end if;
 if p_track not in ('general_hifz','tathbit','program','improvement','attendance','behavior') or p_track is null then raise exception 'invalid track' using errcode='22023'; end if;
 select * into rr from halaqati_awards_private.runs where month=m and halaqa_id=p_halaqa and track=p_track
 and (actor_role in ('admin','staff') or status='approved') order by id desc limit 1;
 if not found then return jsonb_build_object('month',m,'halaqa_id',p_halaqa,'track',p_track,'status','unavailable','rows','[]'::jsonb); end if;
 select coalesce(jsonb_agg(jsonb_build_object('student_id',r.student_id,'name',r.name,'category_id',r.category_id,'category_name',r.category_name,
  'grade',case when actor_role='donor' then jsonb_build_object('score',r.grade->'score','state',r.grade->'state') else r.grade end,
  'metrics',case when actor_role<>'donor' then r.metrics end,'rank',r.rank,'winner',r.winner,'certificate',r.certificate) order by r.category_id,r.rank nulls last,r.name,r.student_id),'[]'::jsonb)
 into rows from halaqati_awards_private.results r where r.run_id=rr.id and
 (actor_role in ('admin','staff') or actor_role='guardian' and exists(select 1 from public.student_guardians g where g.guardian_id=auth.uid() and g.student_id=r.student_id)
  or actor_role='donor' and r.winner);
 return jsonb_build_object('month',m,'halaqa_id',p_halaqa,'track',p_track,'status',rr.status,'run_id',rr.id,
  'policy',rr.policy,'policy_version',rr.policy_version,'computed_at',rr.computed_at,'needs_recompute',rr.status='draft' and actor_role in ('admin','staff') and halaqati_awards_private.v29131_archive_changed(rr.month,rr.halaqa_id,rr.track,rr.computed_at),'rows',rows);
end $function$;

revoke all on function halaqati_awards_private.read_snapshot(date, uuid, text) from public, anon;
grant execute on function halaqati_awards_private.read_snapshot(date, uuid, text) to authenticated;

notify pgrst, 'reload schema';

commit;
