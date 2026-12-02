-- REVIEW/STAGING ONLY. Install after policy and preview proposals.
begin;
create table halaqati_awards_private.notification_options(
 halaqa_id uuid primary key references public.halaqas(id) on delete restrict,
 guardians boolean not null default true,
 teachers boolean not null default true
);
create table halaqati_awards_private.contact_consents(
 guardian_id uuid not null references public.profiles(id) on delete cascade,
 student_id uuid not null references public.students(id) on delete cascade,
 donor_id uuid not null references public.profiles(id) on delete cascade,
 halaqa_id uuid not null references public.halaqas(id) on delete cascade,
 phone_snapshot text not null,
 granted_at timestamptz not null default clock_timestamp(),
 revoked_at timestamptz,
 primary key(guardian_id,student_id,donor_id,halaqa_id)
);
create table halaqati_awards_private.category_mapping(
 category_id uuid primary key references public.student_categories(id) on delete restrict,
 common_key text not null check(length(btrim(common_key)) between 1 and 100)
);
create table halaqati_awards_private.global_runs(
 id bigint generated always as identity primary key,
 month date not null,
 track text not null,
 policy jsonb not null,
 source_ids bigint[] not null,
 rows jsonb not null,
 status text not null default 'draft' check(status in ('draft','approved')),
 computed_by uuid not null,
 reopen_reason text,
 computed_at timestamptz not null default clock_timestamp(),
 approved_by uuid,
 approved_at timestamptz,
 check ((status='approved')=(approved_by is not null and approved_at is not null))
);
create index awards_global_scope on halaqati_awards_private.global_runs(month,track,id desc);
alter table halaqati_awards_private.notification_options enable row level security;
alter table halaqati_awards_private.contact_consents enable row level security;
alter table halaqati_awards_private.category_mapping enable row level security;
alter table halaqati_awards_private.global_runs enable row level security;
revoke all on table halaqati_awards_private.notification_options,halaqati_awards_private.contact_consents,halaqati_awards_private.category_mapping,halaqati_awards_private.global_runs from public,anon,authenticated;

-- Per-scope preferences; authorization checked in the server, including on reads.
create function halaqati_awards_private.notifications_config(h uuid,g boolean,t boolean) returns jsonb
language plpgsql security definer set search_path='' as $$
declare opt halaqati_awards_private.notification_options%rowtype;
begin
 if h is null or not halaqati_awards_private.admin_scope(h) then raise exception 'not allowed' using errcode='42501'; end if;
 if (g is null)<>(t is null) then raise exception 'both notification flags required' using errcode='22023'; end if;
 if g is not null then insert into halaqati_awards_private.notification_options values(h,g,t)
 on conflict(halaqa_id) do update set guardians=excluded.guardians,teachers=excluded.teachers; end if;
 select * into opt from halaqati_awards_private.notification_options where halaqa_id=h;
 return jsonb_build_object('guardians',coalesce(opt.guardians,true),'teachers',coalesce(opt.teachers,true));
end $$;

-- Approval and its notifications commit together; the existing recipient/source unique key
-- prevents duplicate notifications when a request is retried.
create function halaqati_awards_private.notify_approval() returns trigger
language plpgsql security definer set search_path='' as $$
declare opt halaqati_awards_private.notification_options%rowtype;
begin
 if old.status<>'draft' or new.status<>'approved' then return new; end if;
 select * into opt from halaqati_awards_private.notification_options where halaqa_id=new.halaqa_id;
 if coalesce(opt.guardians,true) then
 insert into public.notifications(recipient_id,sender_id,halaqa_id,student_id,kind,title,body,source_key,deep_link)
 select distinct g.guardian_id,new.approved_by,new.halaqa_id,r.student_id,'awards_approved',
 'اعتُمد التكريم الشهري','يمكنك الاطلاع على نتيجة ابنك في التكريم الشهري.',
 'award-v2:'||new.id||':'||r.student_id,'awards'
 from halaqati_awards_private.results r join public.student_guardians g on g.student_id=r.student_id
 join public.profiles p on p.id=g.guardian_id and p.active and not p.frozen and p.approval_status='approved' and p.role::text='guardian'
 where r.run_id=new.id on conflict(recipient_id,source_key) do nothing;
 end if;
 if coalesce(opt.teachers,true) then
 insert into public.notifications(recipient_id,sender_id,halaqa_id,kind,title,body,source_key,deep_link)
 select distinct h.teacher_id,new.approved_by,new.halaqa_id,'awards_approved','اعتُمد التكريم الشهري',
 'تم اعتماد نتائج التكريم في حلقتك.','award-v2:'||new.id||':staff','awards'
 from public.halaqa_teachers h join public.profiles p on p.id=h.teacher_id and p.active and not p.frozen and p.approval_status='approved' and p.role::text='teacher'
 where h.halaqa_id=new.halaqa_id on conflict(recipient_id,source_key) do nothing;
 end if;
 return new;
end $$;
create trigger award_v2_notify_approval after update of status on halaqati_awards_private.runs
 for each row execute function halaqati_awards_private.notify_approval();

-- Serialize creation of new scope runs against month-wide approval.
create or replace function halaqati_awards_private.lock_scope(m date,h uuid,t text) returns void
language plpgsql volatile set search_path='' as $$
begin
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 perform pg_advisory_xact_lock(hashtextextended('awards-run-v2:'||m::text||':'||h::text||':'||t,0));
end $$;

-- All currently computed, latest draft scopes under the caller's administration.
-- A stale review is rejected; failure of any scope rolls back the entire approval.
create function halaqati_awards_private.month_review(m date,p_expected bigint[],p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare ids bigint[]; payload jsonb; row_record record;
begin
 m:=halaqati_awards_private.month_key(m);
 if not exists(select 1 from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved' and role::text='admin') then raise exception 'not allowed' using errcode='42501'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-month-review:'||m::text,0));
 select coalesce(array_agg(id order by id),'{}'),coalesce(jsonb_agg(jsonb_build_object('id',id,'halaqa_id',halaqa_id,'halaqa_name',halaqa_name,'track',track,'missing',missing) order by id),'[]')
 into ids,payload from (
 select l.*,h.name halaqa_name,(select count(*) from halaqati_awards_private.results r where r.run_id=l.id and jsonb_array_length(r.grade->'missing')>0 and r.grade->>'state'<>'excluded') missing
 from (select distinct on(halaqa_id,track) * from halaqati_awards_private.runs where month=m and halaqati_awards_private.admin_scope(halaqa_id) order by halaqa_id,track,id desc) l
 join public.halaqas h on h.id=l.halaqa_id where l.status='draft'
 ) q;
 if p_expected is null then return jsonb_build_object('month',m,'scopes',payload); end if;
 if cardinality(ids)=0 or ids is distinct from (select coalesce(array_agg(x order by x),'{}') from unnest(p_expected) x) then raise exception 'reviewed scopes changed; reload' using errcode='40001'; end if;
 for row_record in select * from halaqati_awards_private.runs where id=any(ids) order by halaqa_id,track loop
 perform halaqati_awards_private.review_snapshot(m,row_record.halaqa_id,row_record.track,row_record.id,'approve',null,p_reason);
 end loop;
 return jsonb_build_object('month',m,'approved',cardinality(ids));
end $$;
create function halaqati_awards_private.review_inbox(m date,h uuid,t text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if h is null or not halaqati_awards_private.admin_scope(h) then raise exception 'not allowed' using errcode='42501'; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('id',l.id,'student_id',l.student_id,'name',s.full_name,'reason',l.reason,'created_at',l.created_at,'run_id',l.run_id) order by l.id desc)
 from halaqati_awards_private.review_log l left join public.students s on s.id=l.student_id
 where l.month=m and l.halaqa_id=h and l.track=t and l.action='suggest'),'[]');
end $$;

-- Consent is per phone owner, student, recipient and circle. A changed phone,
-- revoked link, removed donor assignment or inactive account immediately invalidates it.
create function halaqati_awards_private.contact_options(s uuid,h uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if halaqati_awards_private.scope_role(h) is distinct from 'guardian' or not exists(select 1 from public.student_guardians where guardian_id=auth.uid() and student_id=s)
 or not exists(select 1 from halaqati_awards_private.results r join halaqati_awards_private.runs rr on rr.id=r.run_id where r.student_id=s and rr.halaqa_id=h and rr.status='approved' and r.winner)
 then raise exception 'not allowed' using errcode='42501'; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('donor_id',d.donor_id,'name',p.full_name,'allowed',coalesce(c.revoked_at is null and c.phone_snapshot=g.phone,false)) order by p.full_name,d.donor_id)
 from public.donor_halaqas d join public.profiles p on p.id=d.donor_id and p.role::text='observer' and p.active and not p.frozen and p.approval_status='approved'
 join public.profiles g on g.id=auth.uid()
 left join halaqati_awards_private.contact_consents c on c.guardian_id=g.id and c.student_id=s and c.donor_id=d.donor_id and c.halaqa_id=h
 where d.halaqa_id=h and d.active),'[]');
end $$;
create function halaqati_awards_private.set_contact(s uuid,h uuid,d uuid,allowed boolean) returns jsonb
language plpgsql security definer set search_path='' as $$
declare phone_value text;
begin
 select phone into phone_value from public.profiles where id=auth.uid() and active and not frozen and approval_status='approved' and role::text='guardian';
 if not found or allowed is null then raise exception 'not allowed' using errcode='42501'; end if;
 if not allowed then
 update halaqati_awards_private.contact_consents set revoked_at=clock_timestamp() where guardian_id=auth.uid() and student_id=s and halaqa_id=h and donor_id=d and revoked_at is null;
 return jsonb_build_object('allowed',false);
 end if;
 if nullif(btrim(phone_value),'') is null then raise exception 'guardian phone missing' using errcode='22023'; end if;
 if not exists(select 1 from jsonb_array_elements(halaqati_awards_private.contact_options(s,h)) x where x->>'donor_id'=d::text) then raise exception 'not allowed' using errcode='42501'; end if;
 insert into halaqati_awards_private.contact_consents(guardian_id,student_id,donor_id,halaqa_id,phone_snapshot)
 values(auth.uid(),s,d,h,phone_value) on conflict(guardian_id,student_id,donor_id,halaqa_id)
 do update set phone_snapshot=excluded.phone_snapshot,granted_at=clock_timestamp(),revoked_at=null;
 return jsonb_build_object('allowed',true);
end $$;
create function halaqati_awards_private.contact_read(s uuid,h uuid,m date,t text) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if halaqati_awards_private.scope_role(h) is distinct from 'donor' then raise exception 'not allowed' using errcode='42501'; end if;
 if not exists(select 1 from halaqati_awards_private.results r where r.student_id=s and r.winner and r.run_id=(
 select id from halaqati_awards_private.runs where month=m and halaqa_id=h and track=t and status='approved' order by id desc limit 1)) then return '[]'; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('name',p.full_name,'phone',p.phone) order by p.id)
 from halaqati_awards_private.contact_consents c join public.profiles p on p.id=c.guardian_id
 join public.student_guardians g on g.guardian_id=p.id and g.student_id=s
 where c.student_id=s and c.halaqa_id=h and c.donor_id=auth.uid() and c.revoked_at is null and p.active and not p.frozen and p.approval_status='approved' and p.role::text='guardian' and p.phone=c.phone_snapshot),'[]');
end $$;

-- Explicit category mapping, never inferred from identical category names.
create function halaqati_awards_private.map_category(c uuid,k text) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 if c is null or not exists(select 1 from public.student_categories where id=c) then raise exception 'unknown category' using errcode='22023'; end if;
 if k is null or btrim(k)='' then delete from halaqati_awards_private.category_mapping where category_id=c;
 else
 if length(btrim(k))>100 then raise exception 'invalid category key' using errcode='22023'; end if;
 insert into halaqati_awards_private.category_mapping values(c,btrim(k)) on conflict(category_id) do update set common_key=excluded.common_key;
 end if;
 return jsonb_build_object('category_id',c,'key',nullif(btrim(k),''));
end $$;
create function halaqati_awards_private.category_maps(h uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('id',c.id,'name',c.name,'key',cm.common_key) order by c.name,c.id)
 from public.student_categories c left join halaqati_awards_private.category_mapping cm on cm.category_id=c.id where c.halaqa_id=h),'[]'::jsonb);
end $$;
revoke all on function halaqati_awards_private.category_maps(uuid) from public,anon,authenticated;
grant execute on function halaqati_awards_private.category_maps(uuid) to authenticated;
create function public.rc_awards_v2_category_maps(p_halaqa uuid) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.category_maps(p_halaqa)$$;
revoke all on function public.rc_awards_v2_category_maps(uuid) from public,anon,authenticated;
grant execute on function public.rc_awards_v2_category_maps(uuid) to authenticated;

create function halaqati_awards_private.global_board(m date,t text,p_expected bigint,p_action text,p_reason text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare prev halaqati_awards_private.global_runs%rowtype; cfg jsonb; sources bigint[]; payload jsonb; out_id bigint; role_value text;
begin
 m:=halaqati_awards_private.month_key(m);
 if t is null or t not in ('general_hifz','tathbit','program','improvement','attendance','behavior') then raise exception 'invalid track' using errcode='22023'; end if;
 select p.role::text into role_value from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved';
 if role_value is null then raise exception 'not allowed' using errcode='42501'; end if;
 if p_action='read' then
 select * into prev from halaqati_awards_private.global_runs where month=m and track=t and (halaqati_awards_private.admin_scope(null) or status='approved') order by id desc limit 1;
 if not found then return jsonb_build_object('status','unavailable','rows','[]'::jsonb); end if;
 select coalesce(jsonb_agg(x order by x->>'category', (x->>'rank')::int),'[]') into payload from jsonb_array_elements(prev.rows) x
 where halaqati_awards_private.admin_scope(null)
 or halaqati_awards_private.scope_role((x->>'halaqa_id')::uuid) in ('admin','staff')
 or role_value='guardian' and exists(select 1 from public.student_guardians g where g.guardian_id=auth.uid() and g.student_id=(x->>'student_id')::uuid)
 or role_value='observer' and (x->>'winner')::boolean and halaqati_awards_private.scope_role((x->>'halaqa_id')::uuid)='donor';
 return jsonb_build_object('id',prev.id,'status',prev.status,'rows',payload);
 end if;
 if not halaqati_awards_private.admin_scope(null) then raise exception 'platform owner required' using errcode='42501'; end if;
 if p_action not in ('compute','approve','reopen') or p_action is null then raise exception 'invalid global action' using errcode='22023'; end if;
 perform pg_advisory_xact_lock(hashtextextended('awards-global:'||m::text||':'||t,0));
 select * into prev from halaqati_awards_private.global_runs where month=m and track=t order by id desc limit 1;
 if prev.id is distinct from p_expected then raise exception 'board changed; reload' using errcode='40001'; end if;
 if p_action='approve' then
 if prev.status is distinct from 'draft' or m>=date_trunc('month',current_date)::date then raise exception 'not approvable' using errcode='55000'; end if;
 update halaqati_awards_private.global_runs set status='approved',approved_by=auth.uid(),approved_at=clock_timestamp() where id=prev.id;
 return halaqati_awards_private.global_board(m,t,null,'read');
 end if;
 if prev.status='approved' and p_action<>'reopen' or p_action='reopen' and prev.status is distinct from 'approved' then raise exception 'explicit reopen required' using errcode='55000'; end if;
 if p_action='reopen' and (p_reason is null or length(btrim(p_reason)) not between 3 and 1000) then raise exception 'reopen reason required' using errcode='22023'; end if;
 cfg:=halaqati_awards_private.policy_for(null,t)->'policy';
 if jsonb_typeof(cfg) is distinct from 'object' then raise exception 'global policy missing' using errcode='22023'; end if;
 select coalesce(array_agg(id order by id),'{}') into sources from (
 select distinct on(halaqa_id) * from halaqati_awards_private.runs where month=m and track=t and status='approved' order by halaqa_id,id desc
 ) a where exists(select 1 from halaqati_awards_private.results r join halaqati_awards_private.category_mapping cm on cm.category_id=r.category_id where r.run_id=a.id);
 if cardinality(sources)=0 then raise exception 'no approved explicitly mapped categories' using errcode='55000'; end if;
 if exists(select 1 from halaqati_awards_private.runs where id=any(sources) and policy is distinct from cfg) then raise exception 'local policies differ from global policy; cannot compare' using errcode='55000'; end if;
 if t='improvement' and exists(
  select 1 from halaqati_awards_private.results r join halaqati_awards_private.category_mapping cm on cm.category_id=r.category_id
  where r.run_id=any(sources) and r.grade->>'state'='eligible'
  group by cm.common_key having count(*) filter(where jsonb_typeof(r.metrics->'baseline_policy') is distinct from 'object' or r.metrics->>'baseline_track' is null)>0
   or count(distinct jsonb_build_array(r.metrics->'baseline_track',r.metrics->'baseline_policy'))<>1
 ) then raise exception 'improvement baselines differ across circles; cannot compare' using errcode='55000'; end if;
 if exists(select 1 from halaqati_awards_private.results r join halaqati_awards_private.category_mapping cm on cm.category_id=r.category_id where r.run_id=any(sources) and r.grade->>'state'='eligible' group by r.student_id,cm.common_key having count(*)>1) then raise exception 'duplicate participant in common category' using errcode='55000'; end if;
 with ranked as (
 select r.student_id,r.name,rr.halaqa_id,cm.common_key category,r.grade->'score' score,
 row_number() over(partition by cm.common_key order by (r.grade->>'score')::numeric desc,
 coalesce((r.metrics->>'quality')::numeric,-1) desc,coalesce((r.metrics->>'behavior')::numeric,-1) desc,
 coalesce((r.metrics->>'attendance')::numeric,-1) desc,r.student_id)::int rank
 from halaqati_awards_private.results r join halaqati_awards_private.runs rr on rr.id=r.run_id
 join halaqati_awards_private.category_mapping cm on cm.category_id=r.category_id where r.run_id=any(sources) and r.grade->>'state'='eligible')
 select coalesce(jsonb_agg(jsonb_build_object('student_id',student_id,'name',name,'halaqa_id',halaqa_id,'category',category,'score',score,'rank',rank,'winner',rank<=(cfg->>'winner_count')::int) order by category,rank),'[]') into payload from ranked;
 if jsonb_array_length(payload)=0 then raise exception 'no eligible participants' using errcode='55000'; end if;
 insert into halaqati_awards_private.global_runs(month,track,policy,source_ids,rows,computed_by,reopen_reason) values(m,t,cfg,sources,payload,auth.uid(),case when p_action='reopen' then btrim(p_reason) end) returning id into out_id;
 return halaqati_awards_private.global_board(m,t,null,'read');
end $$;

revoke all on function halaqati_awards_private.notifications_config(uuid,boolean,boolean),halaqati_awards_private.notify_approval(),
 halaqati_awards_private.month_review(date,bigint[],text),halaqati_awards_private.review_inbox(date,uuid,text),halaqati_awards_private.contact_options(uuid,uuid),
 halaqati_awards_private.set_contact(uuid,uuid,uuid,boolean),halaqati_awards_private.contact_read(uuid,uuid,date,text),
 halaqati_awards_private.map_category(uuid,text),halaqati_awards_private.global_board(date,text,bigint,text,text) from public,anon,authenticated;
grant execute on function halaqati_awards_private.notifications_config(uuid,boolean,boolean),halaqati_awards_private.month_review(date,bigint[],text),
 halaqati_awards_private.review_inbox(date,uuid,text),halaqati_awards_private.contact_options(uuid,uuid),
 halaqati_awards_private.set_contact(uuid,uuid,uuid,boolean),halaqati_awards_private.contact_read(uuid,uuid,date,text),
 halaqati_awards_private.map_category(uuid,text),halaqati_awards_private.global_board(date,text,bigint,text,text) to authenticated;

create function public.rc_awards_v2_notifications(p_halaqa uuid,p_guardians boolean,p_teachers boolean) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.notifications_config(p_halaqa,p_guardians,p_teachers)$$;
create function public.rc_awards_v2_month_review(p_month date,p_expected bigint[],p_reason text) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.month_review(p_month,p_expected,p_reason)$$;
create function public.rc_awards_v2_inbox(p_month date,p_halaqa uuid,p_track text) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.review_inbox(p_month,p_halaqa,p_track)$$;
create function public.rc_awards_v2_contact_options(p_student uuid,p_halaqa uuid) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.contact_options(p_student,p_halaqa)$$;
create function public.rc_awards_v2_contact_consent(p_student uuid,p_halaqa uuid,p_donor uuid,p_allowed boolean) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.set_contact(p_student,p_halaqa,p_donor,p_allowed)$$;
create function public.rc_awards_v2_contact_read(p_student uuid,p_halaqa uuid,p_month date,p_track text) returns jsonb language sql stable security invoker set search_path='' as $$select halaqati_awards_private.contact_read(p_student,p_halaqa,p_month,p_track)$$;
create function public.rc_awards_v2_map_category(p_category uuid,p_key text) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.map_category(p_category,p_key)$$;
create function public.rc_awards_v2_global(p_month date,p_track text,p_expected bigint,p_action text,p_reason text default null) returns jsonb language sql security invoker set search_path='' as $$select halaqati_awards_private.global_board(p_month,p_track,p_expected,p_action,p_reason)$$;
revoke all on function public.rc_awards_v2_notifications(uuid,boolean,boolean),public.rc_awards_v2_month_review(date,bigint[],text),public.rc_awards_v2_inbox(date,uuid,text),
 public.rc_awards_v2_contact_options(uuid,uuid),public.rc_awards_v2_contact_consent(uuid,uuid,uuid,boolean),public.rc_awards_v2_contact_read(uuid,uuid,date,text),
 public.rc_awards_v2_map_category(uuid,text),public.rc_awards_v2_global(date,text,bigint,text,text) from public,anon,authenticated;
grant execute on function public.rc_awards_v2_notifications(uuid,boolean,boolean),public.rc_awards_v2_month_review(date,bigint[],text),public.rc_awards_v2_inbox(date,uuid,text),
 public.rc_awards_v2_contact_options(uuid,uuid),public.rc_awards_v2_contact_consent(uuid,uuid,uuid,boolean),public.rc_awards_v2_contact_read(uuid,uuid,date,text),
 public.rc_awards_v2_map_category(uuid,text),public.rc_awards_v2_global(date,text,bigint,text,text) to authenticated;
commit;
