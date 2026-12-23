-- Review only. Install after stability track history. No historical repair on install.
begin;
create or replace function halaqati_stability_private.proven_hifz(p_student uuid)
returns boolean language sql stable security definer set search_path=pg_catalog as $$
-- Same global ayah offsets as the stability Mushaf guard.
with metadata as (
 select array[0,7,293,493,669,789,954,1160,1235,1364,1473,1596,1707,1750,1802,1901,2029,2140,2250,2348,2483,2595,2673,2791,2855,2932,3159,3252,3340,3409,3469,3503,3533,3606,3660,3705,3788,3970,4058,4133,4218,4272,4325,4414,4473,4510,4545,4583,4612,4630,4675,4735,4784,4846,4901,4979,5075,5104,5126,5150,5163,5177,5188,5199,5217,5229,5241,5271,5323,5375,5419,5447,5475,5495,5551,5591,5622,5672,5712,5758,5800,5829,5848,5884,5909,5931,5948,5967,5993,6023,6043,6058,6079,6090,6098,6106,6125,6130,6138,6146,6157,6168,6176,6179,6188,6193,6197,6204,6207,6213,6216,6221,6225,6230,6236]::integer[] as prefix
), evidence as (
 select r.* from public.recitation_entries r
 join public.sessions se on se.id=r.session_id
 left join public.smart_plan_phases ph on ph.id=r.phase_id
 join public.smart_plans p on p.id=coalesce(ph.plan_id,r.plan_id) and p.student_id=r.student_id
   and p.scope_type='student' and p.halaqa_id=se.halaqa_id and p.plan_type='hifz'
 where r.student_id=p_student and se.status in ('open','closed')
   and se.session_date <= (now() at time zone 'Asia/Gaza')::date
   and r.activity_type='new_hifz' and r.pages_count>0
   and r.evaluation::text in ('good','very_good','excellent')
   and r.input_method='ayahs' and (r.phase_id is null or ph.id is not null)
   and (r.plan_id is null or p.id=r.plan_id)
), segments as (
 select regexp_match(seg,'^([1-9][0-9]{0,2}):([1-9][0-9]{0,2})-([1-9][0-9]{0,2}):([1-9][0-9]{0,2}):(ascending|descending)$') m
 from evidence r cross join lateral jsonb_array_elements_text(
   case when jsonb_typeof(r.selection_data->'quran_segments')='array' then r.selection_data->'quran_segments'
        when not (coalesce(r.selection_data,'{}') ?| array['quran_segments','qcf_line_keys'])
        then jsonb_build_array(format('%s:%s-%s:%s:ascending',start_surah,start_ayah,end_surah,end_ayah))
        else '[]'::jsonb end) seg
), bounds as (
 select prefix[m[1]::int]+m[2]::int lo,prefix[m[3]::int]+m[4]::int hi,
        m[5] direction,m[1]=m[3] same_surah
 from segments cross join metadata
 where m[2]::int<=prefix[m[1]::int+1]-prefix[m[1]::int]
   and m[4]::int<=prefix[m[3]::int+1]-prefix[m[3]::int]
)
select coalesce(range_agg(int4range(least(lo,hi),greatest(lo,hi),'[]')) @> int4range(1,6236,'[]'),false)
from bounds where (direction='ascending' and lo<=hi) or (direction='descending' and same_surah and lo>=hi);
$$;
revoke all on function halaqati_stability_private.proven_hifz(uuid) from public,anon,authenticated;

create or replace function halaqati_stability_private.apply_verified_khatm()
returns trigger language plpgsql security definer set search_path=pg_catalog as $$
begin
 if new.activity_type <> 'new_hifz' or new.evaluation::text not in ('good','very_good','excellent')
    or new.pages_count<=0 then return new; end if;
 perform 1 from public.students where id=new.student_id and status='active'
    and track_code='general_hifz' for no key update;
 if not found or not halaqati_stability_private.proven_hifz(new.student_id) then return new; end if;
 -- Archive BEFORE changing track. rc15_normalize_smart_plan otherwise rewrites plan_type.
 update public.smart_plans set status='archived',
    settings=coalesce(settings,'{}') || jsonb_build_object('archive_reason','verified_khatm','completion_entry',new.id)
 where student_id=new.student_id and scope_type='student' and plan_type::text in ('hifz','sard')
   and status in ('active','draft','paused') and frozen_at is null
   and end_date >= (now() at time zone 'Asia/Gaza')::date;
 update public.students set track_code='tathbit' where id=new.student_id and track_code='general_hifz';
 -- Only approve_khatm has the teacher-approved route, start, schedule and target.
 return new;
end $$;
revoke all on function halaqati_stability_private.apply_verified_khatm() from public,anon,authenticated;
drop trigger if exists verified_khatm on public.recitation_entries;
create trigger verified_khatm after insert or update of evaluation,pages_count,selection_data,start_surah,start_ayah,end_surah,end_ayah,phase_id,plan_id,activity_type
on public.recitation_entries for each row execute function halaqati_stability_private.apply_verified_khatm();

create or replace function halaqati_stability_private.guard_khatm_replay()
returns trigger language plpgsql security definer set search_path=pg_catalog as $$
declare current_track text;
begin
 if new.scope_type<>'student' or new.status not in ('active','draft') then return new; end if;
 select track_code into current_track from public.students where id=new.student_id for no key update;
 if current_track='tathbit' and (new.plan_type<>'tathbit' or
     (tg_op='UPDATE' and old.settings->>'archive_reason'='verified_khatm')) then
   raise exception 'incompatible plan after khatm' using errcode='23514';
 end if;
 return new;
end $$;
revoke all on function halaqati_stability_private.guard_khatm_replay() from public,anon,authenticated;
drop trigger if exists aa_guard_khatm_replay on public.smart_plans;
create trigger aa_guard_khatm_replay before insert or update on public.smart_plans
 for each row execute function halaqati_stability_private.guard_khatm_replay();
commit;
-- Read-only candidate count after isolated installation, without returning identities:
-- select count(*) from public.students s where s.status='active' and s.track_code='general_hifz'
-- and halaqati_stability_private.proven_hifz(s.id);
-- Rollback: drop triggers verified_khatm and aa_guard_khatm_replay on the tables above,
-- then drop the three private functions. Never undo history automatically.
