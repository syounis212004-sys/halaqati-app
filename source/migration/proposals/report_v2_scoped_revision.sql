-- Isolated rehearsal ONLY. Does not replace or enable the V2 endpoint.
-- Staff group reports require whole-circle RLS on sessions and their children.
-- Before promotion, prove this invariant for every policy and role, verify immediate FKs,
-- test concurrent writes/deadlocks and measure WAL. Rotate the reset token on any RLS,
-- function or schema change and after replication/restore or trigger bypass.
begin;
create schema report_clock;
revoke all on schema report_clock from public;
-- Random generations avoid exposing write counts. One row per touched scope, never per recitation.
create table report_clock.versions (
 kind text not null, scope uuid not null, token uuid not null default gen_random_uuid(),
 primary key(kind,scope)
);
insert into report_clock.versions(kind,scope) values ('reset','00000000-0000-0000-0000-000000000000');
alter table report_clock.versions enable row level security;
create policy visible on report_clock.versions for select to authenticated using (
 case kind
 when 'reset' then true
 when 'actor' then scope = (select auth.uid())
 when 'circle' then exists(select from public.halaqas h where h.id=scope and public.can_manage_halaqa(h.id))
 when 'session' then exists(select from public.sessions s where s.id=scope and public.can_manage_halaqa(s.halaqa_id))
 when 'center' then exists(select from public.centers c where c.id=scope)
 when 'association' then exists(select from public.associations a where a.id=scope)
 else false end
);
grant usage on schema report_clock to authenticated;
grant select on report_clock.versions to authenticated;

create function report_clock.bump() returns trigger language plpgsql security definer set search_path='' as $$
declare ids text;
begin
 if tg_op='TRUNCATE' then
  update report_clock.versions set token=gen_random_uuid() where kind='reset';
  return null;
 end if;
 ids:=concat_ws(' union ',
  case when tg_op<>'INSERT' then format('select %I id from prior_rows',tg_argv[1]) end,
  case when tg_op<>'DELETE' then format('select %I id from new_rows',tg_argv[1]) end);
 execute format('insert into report_clock.versions(kind,scope)
   select $1,id from (%s) q where id is not null group by id order by id
   on conflict(kind,scope) do update set token=excluded.token',ids) using tg_argv[0];
 return null;
end $$;
revoke all on function report_clock.bump() from public;
do $$
declare r record; op text; refs text;
begin
 for r in select * from (values
  ('attendance_records','session','session_id'),('recitation_entries','session','session_id'),
  ('student_daily_notes','session','session_id'),('sessions','circle','halaqa_id'),
  ('students','circle','halaqa_id'),('student_categories','circle','halaqa_id'),
  ('student_halaqa_memberships','circle','halaqa_id'),('halaqa_teachers','circle','halaqa_id'),
  ('halaqa_supervisors','circle','halaqa_id'),('halaqas','circle','id'),
  ('centers','center','id'),('associations','association','id'),('profiles','actor','id')
 ) m(tbl,kind,col) loop
  foreach op in array array['insert','delete','update','truncate'] loop
   refs:=case op when 'insert' then 'referencing new table as new_rows'
    when 'delete' then 'referencing old table as prior_rows'
    when 'update' then 'referencing old table as prior_rows new table as new_rows' else '' end;
   execute format('create trigger report_clock_%s after %s on public.%I %s
    for each statement execute function report_clock.bump(%L,%L)',op,op,r.tbl,refs,r.kind,r.col);
  end loop;
 end loop;
end $$;

-- STABLE keeps the cold V2 snapshot and generations on the same MVCC snapshot.
-- Each proof checks current actor, circle, policy visibility and the rollout switches.
create function public.report_v2_scoped_revision(
 p_halaqa uuid,p_from date,p_to date,p_track text,p_kind text,p_revision text default null
) returns jsonb language plpgsql stable security invoker set search_path='' set timezone='UTC' as $$
declare actor uuid:=auth.uid(); staff text; center uuid; association uuid;
 result jsonb; proof text; denied constant jsonb:='{"schemaVersion":2,"status":"denied"}';
 unsupported constant jsonb:='{"schemaVersion":2,"status":"unsupported"}';
begin
 if (public.report_v2_atomic_revision_enabled() and
    (public.report_v2_source_capabilities()->>'atomicSourcesEnabled')::boolean) is not true then return unsupported; end if;
 select p.role::text,h.center_id,h.association_id into staff,center,association
 from public.profiles p cross join public.halaqas h
 where current_user='authenticated' and p.id=actor and p.active and not p.frozen
 and p.approval_status='approved' and p.role::text in ('admin','supervisor','teacher')
 and h.id=p_halaqa and h.active and public.can_manage_halaqa(h.id)
 and public.assoc_ok(h.association_id) and public."current_role"()::text=p.role::text
 and case when isfinite(p_from) and isfinite(p_to) then p_to-p_from between 0 and 366 else false end
 and p_track in ('all','general_hifz','tathbit')
 and p_kind in ('all','tasmee','sard','review','test','tajweed','tilawah','lesson','other')
 and (p_revision is null or p_revision ~ '^[0-9a-f]{64}$');
 if not found then return denied; end if;

 if (center is not null and not exists(select from public.centers c where c.id=center))
    or (association is not null and not exists(select from public.associations a where a.id=association))
 then return unsupported; end if;
 if p_revision is null then
  result:=public.report_v2_atomic_revision(p_halaqa,p_from,p_to,p_track,p_kind,null);
  if result->>'status' is distinct from 'snapshot' then return result; end if;
  -- Historical references outside the current roster need V2. Include filtered-out
  -- students too: a later track change could make them appear.
  if exists (
   select from public.sessions s join (
    select session_id,student_id from public.attendance_records
    union all select session_id,student_id from public.recitation_entries
   ) e on e.session_id=s.id
   where s.halaqa_id=p_halaqa and s.session_date between p_from and p_to
   and not exists(select from public.students st where st.id=e.student_id and st.halaqa_id=p_halaqa)
  ) or exists (
   select from public.students st where st.halaqa_id=p_halaqa and st.category_id is not null
   and not exists(select from public.student_categories c where c.id=st.category_id and c.halaqa_id=p_halaqa)
  ) then return unsupported; end if;
 end if;

 -- The join scales with sessions, not individual attendance and recitation records.
 with keys(kind,scope) as (
  values ('reset','00000000-0000-0000-0000-000000000000'::uuid),('actor',actor),
   ('circle',p_halaqa),('center',center),('association',association)
  union all select 'session',s.id from public.sessions s where s.halaqa_id=p_halaqa
   and s.session_date between p_from and p_to and (p_kind='all' or s.session_type::text=p_kind)
 )
 select encode(sha256(convert_to(jsonb_build_array('scoped-v1',actor,staff,p_halaqa,
  p_from,p_to,p_track,p_kind,jsonb_agg(jsonb_build_array(k.kind,k.scope,v.token)
  order by k.kind,k.scope))::text,'UTF8')),'hex')
 into proof from keys k left join report_clock.versions v using(kind,scope)
 having count(v.token) filter(where k.kind='reset')=1;
 if proof is null then return denied; end if;
 if p_revision is null then return jsonb_set(result,'{revision}',to_jsonb(proof)); end if;
 return jsonb_build_object('schemaVersion',2,'role',staff,'revision',proof,'snapshot',null,
  'status',case when p_revision=proof then 'match' else 'changed' end);
end $$;
revoke all on function public.report_v2_scoped_revision(uuid,date,date,text,text,text) from public,anon,service_role;
grant execute on function public.report_v2_scoped_revision(uuid,date,date,text,text,text) to authenticated;
commit;
