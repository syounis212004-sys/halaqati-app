-- REVIEW/STAGING ONLY. Reuse the official RC24 numbering and revision system.
begin;
create table halaqati_awards_private.certificate_links(
 month date not null,
 halaqa_id uuid not null,
 track text not null,
 student_id uuid not null,
 run_id bigint not null references halaqati_awards_private.runs(id) on delete restrict,
 certificate_id uuid not null unique references public.certificates(id) on delete restrict deferrable initially deferred,
 primary key(month,halaqa_id,track,student_id)
);
alter table halaqati_awards_private.certificate_links enable row level security;
revoke all on table halaqati_awards_private.certificate_links from public,anon,authenticated;
-- Preserve the RC121 invariants. A secondary-scope exception can only be
-- backed by a private reservation tied to an approved result, not client JSON.
create or replace function public.rc121_certificate_scope_guard() returns trigger
language plpgsql security definer set search_path='' as $$
declare student_halaqa uuid; source_plan uuid; source_type text;
begin
 select s.halaqa_id into student_halaqa from public.students s where s.id=new.student_id;
 if not found then raise exception 'RC12.1: certificate student not found'; end if;
 if new.halaqa_id is null then new.halaqa_id:=student_halaqa;
 elsif student_halaqa is distinct from new.halaqa_id and not (
  new.certificate_type='achievement' and new.series_key='monthly' and new.source_plan_id is null and new.source_phase_id is null
  and exists(select 1 from halaqati_awards_private.certificate_links l join halaqati_awards_private.runs a on a.id=l.run_id
   join halaqati_awards_private.results r on r.run_id=a.id and r.student_id=l.student_id
   where l.certificate_id=new.id and l.student_id=new.student_id and l.halaqa_id=new.halaqa_id
   and a.halaqa_id=l.halaqa_id and a.month=l.month and a.track=l.track and a.status='approved' and r.winner and r.certificate)
 ) then raise exception 'RC12.1: certificate halaqa does not match student halaqa' using errcode='23514'; end if;
 if new.source_phase_id is not null then
  select p.plan_id,p.phase_type into source_plan,source_type from public.smart_plan_phases p where p.id=new.source_phase_id;
  if not found then raise exception 'RC12.1: source phase not found'; end if;
  if new.source_plan_id is null then new.source_plan_id:=source_plan;
  elsif new.source_plan_id is distinct from source_plan then raise exception 'RC12.1: source phase does not belong to source plan'; end if;
  if new.certificate_type in ('hifz','sard') and source_type is distinct from new.certificate_type then raise exception 'RC12.1: certificate type does not match source phase'; end if;
 end if;
 if new.source_plan_id is not null and not exists(select 1 from public.smart_plans sp where sp.id=new.source_plan_id and sp.halaqa_id=student_halaqa and (sp.student_id is null or sp.student_id=new.student_id)) then raise exception 'RC12.1: source plan does not belong to certificate student/halaqa'; end if;
 if tg_op='INSERT' and new.status='draft' and new.certificate_number is not null then raise exception 'RC12.1: draft certificate numbers are allocated only at issue time'; end if;
 if tg_op='UPDATE' and old.status='draft' and new.status='draft' and new.certificate_number is distinct from old.certificate_number then raise exception 'RC12.1: draft certificate number cannot be edited directly'; end if;
 return new;
end $$;
revoke all on function public.rc121_certificate_scope_guard() from public,anon,authenticated;
create function halaqati_awards_private.issue_award_certificate(p_run bigint,p_student uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare rr halaqati_awards_private.runs%rowtype; res halaqati_awards_private.results%rowtype;
 link halaqati_awards_private.certificate_links%rowtype; cid uuid; c public.certificates%rowtype;
 rev public.certificate_revisions%rowtype; h_name text; center_name text; teachers text; supervisors text; title_value text;
 snapshot_value jsonb; issue_day date:=(now() at time zone 'Asia/Gaza')::date;
begin
 select * into rr from halaqati_awards_private.runs where id=p_run;
 if not found or not halaqati_awards_private.admin_scope(rr.halaqa_id) then raise exception 'not allowed' using errcode='42501'; end if;
 perform halaqati_awards_private.lock_scope(rr.month,rr.halaqa_id,rr.track);
 if rr.status<>'approved' or p_run is distinct from (select id from halaqati_awards_private.runs where month=rr.month and halaqa_id=rr.halaqa_id and track=rr.track order by id desc limit 1) then raise exception 'latest scope must be approved' using errcode='55000'; end if;
 select * into res from halaqati_awards_private.results where run_id=p_run and student_id=p_student and certificate and winner;
 if not found then raise exception 'student is not eligible for a certificate' using errcode='42501'; end if;
 select * into link from halaqati_awards_private.certificate_links where month=rr.month and halaqa_id=rr.halaqa_id and track=rr.track and student_id=p_student;
 if found then
  select * into c from public.certificates where id=link.certificate_id;
  if c.status<>'issued' then raise exception 'existing certificate requires manual archive review' using errcode='55000'; end if;
  if not exists(select 1 from halaqati_awards_private.results r where run_id=link.run_id and student_id=p_student and rank is not distinct from res.rank and name=res.name and grade->'score' is not distinct from res.grade->'score') then raise exception 'approved award changed; revise existing certificate in archive' using errcode='55000'; end if;
 else
  -- For a secondary award, verify membership during the award month, including
  -- a participant who has since withdrawn. The reserved link is not client-writable.
  if not exists(select 1 from public.students where id=p_student and halaqa_id=rr.halaqa_id)
   and not exists(select 1 from public.student_halaqa_memberships m join public.halaqas h on h.id=m.halaqa_id
    where m.student_id=p_student and m.halaqa_id=rr.halaqa_id and h.halaqa_type<>'regular'
     and m.joined_at<(rr.month+interval '1 month')::date and (m.ended_at is null or m.ended_at>=rr.month)
     and (m.status='active' or m.ended_at is not null)) then raise exception 'no matching program membership' using errcode='42501'; end if;
  select h.name,coalesce(nullif(btrim(ce.name),''),h.name) into h_name,center_name from public.halaqas h left join public.centers ce on ce.id=h.center_id where h.id=rr.halaqa_id;
  select coalesce(string_agg(distinct p.full_name,'، ' order by p.full_name),'') into teachers from public.halaqa_teachers ht join public.profiles p on p.id=ht.teacher_id where ht.halaqa_id=rr.halaqa_id and p.active and not p.frozen;
  select coalesce(string_agg(distinct p.full_name,'، ' order by p.full_name),'') into supervisors from public.halaqa_supervisors hs join public.profiles p on p.id=hs.supervisor_id where hs.halaqa_id=rr.halaqa_id and p.active and not p.frozen;
  title_value:='شهادة التميز الشهري';
  snapshot_value:=jsonb_build_object('schema','halaqati_certificate_render_v2','student_id',res.student_id,'student_name',res.name,
   'center_name',center_name,'halaqa_name',h_name,'certificate_type','achievement','series_key','monthly','title',title_value,
   'intro','تتشرف '||h_name||' بمنح هذه الشهادة للطالب','achievement','لحصوله على المركز '||res.rank||' في التكريم الشهري لشهر '||to_char(rr.month,'YYYY-MM')||'، بدرجة '||(res.grade->>'score')||' من 100.',
   'dua','بارك الله في علمه وعمله.','issue_date',issue_day,'official_number','','teacher_name',teachers,'supervisor_name',supervisors,
   'style','{}'::jsonb,'asset_refs',jsonb_build_object('policy','local_only'),
   'source',jsonb_build_object('month',to_char(rr.month,'YYYY-MM'),'rank',res.rank,'track',rr.track,'category_name',res.category_name,'award_run_id',p_run),'renderer_version','rc24');
  cid:=gen_random_uuid();
  insert into halaqati_awards_private.certificate_links values(rr.month,rr.halaqa_id,rr.track,p_student,p_run,cid);
  insert into public.certificates(id,student_id,halaqa_id,certificate_type,title,issue_date,status,series_key,snapshot,created_by)
  values(cid,p_student,rr.halaqa_id,'achievement',title_value,issue_day,'draft','monthly','{}',auth.uid());
  perform public.rc24_issue_certificate(cid,'monthly',issue_day,snapshot_value);
  select * into c from public.certificates where id=cid and status='issued';
  if not found then raise exception 'certificate not issued' using errcode='55000'; end if;
 end if;
 select * into rev from public.certificate_revisions where id=c.current_revision_id and certificate_id=c.id;
 if not found then raise exception 'certificate revision missing' using errcode='55000'; end if;
 return jsonb_build_object('record',to_jsonb(c),'revision',to_jsonb(rev));
end $$;
revoke all on function halaqati_awards_private.issue_award_certificate(bigint,uuid) from public,anon,authenticated;
grant execute on function halaqati_awards_private.issue_award_certificate(bigint,uuid) to authenticated;
create function public.rc_awards_v2_issue_certificate(p_run bigint,p_student uuid) returns jsonb
language sql security invoker set search_path='' as $$select halaqati_awards_private.issue_award_certificate(p_run,p_student)$$;
revoke all on function public.rc_awards_v2_issue_certificate(bigint,uuid) from public,anon,authenticated;
grant execute on function public.rc_awards_v2_issue_certificate(bigint,uuid) to authenticated;
commit;
