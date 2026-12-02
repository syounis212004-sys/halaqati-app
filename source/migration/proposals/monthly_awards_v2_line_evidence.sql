-- REVIEW/STAGING ONLY. Evidence-based live progress using explicit recorded line keys.
-- A missing link, unknown rating, or invalid line key never becomes an invented percentage.
begin;
create function halaqati_awards_private.covered_lines(s uuid,h uuid,p uuid,f uuid,k text,lo date,hi date) returns numeric
language sql stable security definer set search_path='' as $$
 with candidates as (
  select r.id,r.created_at,se.session_date,r.evaluation::text evaluation,r.selection_data->'qcf_line_keys' keys,
  case when f is not null then
    (r.phase_id=f or (r.phase_id is null and r.selection_data->>'smart_plan_phase_id'=f::text))
    and (r.phase_id is null or r.selection_data->>'smart_plan_phase_id' is null or r.selection_data->>'smart_plan_phase_id'=f::text)
    and (r.plan_id is null or r.plan_id=p) and (r.selection_data->>'smart_plan_id' is null or r.selection_data->>'smart_plan_id'=p::text)
  else (r.plan_id=p or (r.plan_id is null and r.selection_data->>'smart_plan_id'=p::text))
    and (r.plan_id is null or r.selection_data->>'smart_plan_id' is null or r.selection_data->>'smart_plan_id'=p::text)
  end linked,
  case when f is not null then r.phase_id is null and r.selection_data->>'smart_plan_phase_id' is null
  else r.plan_id is null and r.selection_data->>'smart_plan_id' is null end unassigned
  from public.recitation_entries r join public.sessions se on se.id=r.session_id
  where r.student_id=s and se.halaqa_id=h and se.session_date between lo and least(hi,current_date)
  and se.status='closed' and (case k when 'hifz' then r.activity_type::text in ('new_hifz','hifz')
  when 'sard' then r.activity_type::text='sard' when 'tathbit' then r.activity_type::text in ('tathbit','review_far') else false end)
 ), records as (select * from candidates where linked is true),
 invalid as (select 1 from candidates where unassigned union all
  select 1 from records where evaluation is null or evaluation not in ('excellent','very_good','good','repeat','weak','إعادة','ضعيف')
  or jsonb_typeof(keys) is distinct from 'array' or jsonb_array_length(case when jsonb_typeof(keys)='array' then keys else '[]'::jsonb end)=0
  union all select 1 from records r cross join lateral jsonb_array_elements_text(case when jsonb_typeof(r.keys)='array' then r.keys else '[]'::jsonb end) x(key)
  where key !~ '^([1-9][0-9]{0,2}):([1-9]|1[0-5])$' or case when key ~ '^[0-9]{1,3}:[0-9]{1,2}$' then split_part(key,':',1)::int>604 else true end
  union all select 1 from public.smart_plan_events e where e.student_id=s and e.plan_id=p and e.event_date between lo and hi
   and (f is null or e.phase_id=f or e.phase_id is null) and e.event_type in ('manual_credit','manual_debit')),
 line_states as (
  select distinct on (x.key) x.key,r.evaluation from records r
  cross join lateral jsonb_array_elements_text(case when jsonb_typeof(r.keys)='array' then r.keys else '[]'::jsonb end) x(key)
  order by x.key,r.session_date desc,r.created_at desc nulls last,r.id desc)
 select case when exists(select 1 from invalid) then null else
 (select count(*)::numeric/15 from line_states where evaluation in ('excellent','very_good','good')) end
$$;
revoke all on function halaqati_awards_private.covered_lines(uuid,uuid,uuid,uuid,text,date,date) from public,anon,authenticated;

-- Retain known frozen phase results. For active exact-month phases use distinct
-- recited lines, not an envelope between the first and last page.
create or replace function halaqati_awards_private.frozen_phase_percent(s uuid,h uuid,m date,k text) returns numeric
language sql stable security definer set search_path='' as $$
 with candidate as (
  select coalesce(ps.frozen_target_pages,ps.target_pages_override,ph.target_pages) target,
   ps.frozen_completed_pages done,ps.frozen_target_pages frozen_target,ps.status,
   coalesce(ps.start_date_override,ph.start_date) starts,coalesce(ps.end_date_override,ph.end_date) ends,
   sp.id plan_id,ph.id phase_id
  from public.smart_plans sp join public.smart_plan_phases ph on ph.plan_id=sp.id
  left join public.smart_plan_phase_states ps on ps.phase_id=ph.id and ps.student_id=s
  where sp.student_id=s and (sp.halaqa_id=h or sp.halaqa_id is null)
   and sp.scope_type='student' and sp.plan_type='hifz' and coalesce(sp.legacy,false)=false and ph.phase_type=k
   and coalesce(ps.start_date_override,ph.start_date)<(m+interval '1 month')::date
   and coalesce(ps.end_date_override,ph.end_date)>=m
 )
 select case when (select count(*) from candidate)=1 then (
 select case when target>0 and starts>=m and ends<(m+interval '1 month')::date then
  case when status='completed' and done is not null and frozen_target>0 then done*100/target
   when status='active' then halaqati_awards_private.covered_lines(s,h,plan_id,phase_id,k,starts,ends)*100/target end end
 from candidate) end
$$;
create or replace function halaqati_awards_private.frozen_tathbit_percent(s uuid,h uuid,m date) returns numeric
language sql stable security definer set search_path='' as $$
 with candidate as (select * from public.smart_plans where student_id=s and (halaqa_id=h or halaqa_id is null)
 and plan_type='tathbit' and period_month=m and coalesce(legacy,false)=false)
 select case when (select count(*) from candidate)=1 then (
 select case when frozen_at is not null and jsonb_typeof(frozen_summary->'completed_pages')='number' and jsonb_typeof(frozen_summary->'target_pages')='number'
 then (frozen_summary->>'completed_pages')::numeric*100/nullif((frozen_summary->>'target_pages')::numeric,0)
 when status='active' and target_pages>0 and start_date>=m and end_date<(m+interval '1 month')::date
 then halaqati_awards_private.covered_lines(s,h,id,null,'tathbit',start_date,end_date)*100/target_pages end from candidate) end
$$;
commit;
