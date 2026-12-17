-- Halaqati 2.91.39 — consolidated review candidate (NOT validated for production).
-- Base SHA-256: 6376167b83516077b35ec16d8c6287f3ee6bcec66482a7ddfb41dd275ffbd79e
-- Includes catalog-fingerprinted association lookup hardening, scoped live overview,
-- conservative XID retention fence and a private scheduler registration routine.
-- Requires new disposable PostgreSQL 17 rehearsal, cross-request UI/role tests and
-- Edge Function FCM dispatch verification. This file deliberately does NOT activate V2.
-- Apply only after this exact consolidated file passes independent review/CI.
-- No fixture rows, no secret, no old contest rewrite, no old scoring change.
-- All DDL is atomic; schema drift aborts the transaction.
begin;
set local lock_timeout='5s';
set local statement_timeout='120s';
do $preflight$
begin
 if current_user <> 'postgres' then raise exception 'Expected postgres administrative migration owner'; end if;
 if current_setting('server_version_num')::int < 170000 then raise exception 'PostgreSQL 17+ required'; end if;
 if to_regnamespace('competition_v2_private') is not null or exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname like 'contest_v2_%') then raise exception 'V2 already installed; do not overwrite'; end if;
 if to_regprocedure('extensions.pgp_sym_encrypt(text,text,text)') is null or to_regprocedure('extensions.gen_random_bytes(integer)') is null then raise exception 'Expected pgcrypto in extensions'; end if;
 if to_regprocedure('public.rc24_issue_certificate(uuid,text,date,jsonb)') is null or to_regprocedure('public.rc121_certificate_scope_guard()') is null then raise exception 'Existing RC24/RC121 required'; end if;
 if pg_get_functiondef('public.rc121_certificate_scope_guard()'::regprocedure) is distinct from $expected_guard$CREATE OR REPLACE FUNCTION public.rc121_certificate_scope_guard()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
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
end $function$
$expected_guard$ then raise exception 'Certificate guard changed since read-only catalog review'; end if;
 if not exists(select 1 from pg_constraint where conrelid='public.notifications'::regclass and contype='u' and pg_get_constraintdef(oid)='UNIQUE (recipient_id, source_key)') then raise exception 'Notification dedupe contract changed'; end if;
 if not exists(select 1 from pg_proc p where p.oid='public.rc24_issue_certificate(uuid,text,date,jsonb)'::regprocedure
   and p.prosecdef and p.proconfig @> array['search_path=pg_catalog, public, extensions']) then raise exception 'RC24 issue function security/search_path contract changed'; end if;
 if exists(select 1 from (values ('recipient_id','uuid'),('source_key','text'),('push_status','text'),('data','jsonb')) expected(name,typ)
   where not exists(select 1 from pg_attribute a where a.attrelid='public.notifications'::regclass and a.attname=expected.name
     and not a.attisdropped and a.attnotnull and format_type(a.atttypid,a.atttypmod)=expected.typ)) then raise exception 'Notification column contract changed'; end if;
 if btrim(pg_get_functiondef('public.rc121_issue_certificate(uuid,date)'::regprocedure), E' \n\r\t') is distinct from $expected_issue_0$CREATE OR REPLACE FUNCTION public.rc121_issue_certificate(p_certificate_id uuid, p_issue_date date DEFAULT CURRENT_DATE)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  c public.certificates%rowtype;
  issued public.certificates%rowtype;
  number text;
  allowed boolean := false;

begin

  select *
  into c
  from public.certificates
  where id=p_certificate_id
  for update;

  if not found then
    raise exception 'RC12.1: certificate not found';
  end if;

  allowed :=
    public.is_admin()

    or c.created_by=auth.uid()

    or exists(
      select 1
      from public.halaqa_teachers ht
      where ht.halaqa_id=c.halaqa_id
        and ht.teacher_id=auth.uid()
    )

    or exists(
      select 1
      from public.halaqa_supervisors hs
      where hs.halaqa_id=c.halaqa_id
        and hs.supervisor_id=auth.uid()
    );

  if not allowed then
    raise exception 'RC12.1: certificate access denied';
  end if;

  if c.status='issued' then
    return to_jsonb(c);
  end if;

  if c.status='voided' then
    raise exception 'RC12.1: voided certificate cannot be issued';
  end if;

  number :=
    coalesce(
      c.certificate_number,

      public.rc121_next_certificate_number(
        coalesce(
          p_issue_date,
          current_date
        )
      )
    );

  update public.certificates

  set
    certificate_number =
      number,

    issue_date =
      coalesce(
        p_issue_date,
        current_date
      ),

    status =
      'issued',

    issued_by =
      auth.uid(),

    issued_at =
      now(),

    updated_at =
      now()

  where id=p_certificate_id

  returning *
  into issued;

  return to_jsonb(issued);

end;
$function$$expected_issue_0$ then raise exception 'Legacy issue function changed since catalog review: rc121_issue_certificate'; end if;
 if btrim(pg_get_functiondef('public.rc24_issue_certificate(uuid,text,date,jsonb)'::regprocedure), E' \n\r\t') is distinct from $expected_issue_1$CREATE OR REPLACE FUNCTION public.rc24_issue_certificate(p_certificate_id uuid, p_series_key text, p_issue_date date, p_render_snapshot jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'pg_catalog', 'public', 'extensions'
AS $function$

declare

  c public.certificates%rowtype;

  v_number text;

  v_code text;

  v_snapshot jsonb;

  v_hash text;

  v_revision_id uuid;

begin

  select *
  into c

  from public.certificates

  where id=p_certificate_id

  for update;

  if not found then

    raise exception
      'RC24: certificate not found';

  end if;

  if not public.rc24_can_manage_certificate(
    p_certificate_id
  ) then

    raise exception
      'RC24: certificate access denied';

  end if;

  if c.status='voided' then

    raise exception
      'RC24: voided certificate cannot be issued';

  end if;

  if c.status='issued' then

    return to_jsonb(c);

  end if;

  if coalesce(
       p_render_snapshot->>'schema',
       ''
     )
     <>
     'halaqati_certificate_render_v2'
  then

    raise exception
      'RC24: invalid render snapshot schema';

  end if;

  if coalesce(
       p_render_snapshot->>'student_name',
       ''
     )=''
     or coalesce(
       p_render_snapshot->>'title',
       ''
     )=''
     or coalesce(
       p_render_snapshot->>'achievement',
       ''
     )=''
  then

    raise exception
      'RC24: incomplete required render content';

  end if;

  if coalesce(
       p_render_snapshot->>'student_id',
       ''
     )
     <>
     c.student_id::text
  then

    raise exception
      'RC24: snapshot student mismatch';

  end if;

  if coalesce(
       p_render_snapshot->>'series_key',
       ''
     )
     <>
     p_series_key
  then

    raise exception
      'RC24: snapshot series mismatch';

  end if;

  if extract(
       year
       from p_issue_date
     )::integer
     <>
     extract(
       year
       from coalesce(
         (
           p_render_snapshot->>'issue_date'
         )::date,
         p_issue_date
       )
     )::integer
  then

    raise exception
      'RC24: snapshot issue year mismatch';

  end if;

  select code
  into v_code

  from public.certificate_series

  where series_key=p_series_key
    and active=true;

  if v_code is null then

    raise exception
      'RC24: certificate series disabled or unknown';

  end if;

  v_number :=
    public.rc24_next_certificate_number(
      p_series_key,
      p_issue_date
    );

  v_snapshot :=
    jsonb_set(
      p_render_snapshot,
      '{official_number}',
      to_jsonb(v_number),
      true
    );

  v_hash :=
    encode(
      digest(
        v_snapshot::text,
        'sha256'
      ),
      'hex'
    );

  insert into public.certificate_revisions(
    certificate_id,
    revision_no,
    render_snapshot,
    content_hash,
    note,
    created_by
  )

  values(
    c.id,
    1,
    v_snapshot,
    v_hash,
    'الإصدار الأول',
    auth.uid()
  )

  returning id
  into v_revision_id;

  update public.certificates

  set
    certificate_number=v_number,

    issue_date=p_issue_date,

    status='issued',

    issued_by=auth.uid(),

    issued_at=now(),

    series_key=p_series_key,

    series_code_at_issue=v_code,

    current_revision_id=v_revision_id,

    revision_count=1,

    legacy_number=false,

    legacy_partial=false,

    snapshot=
      jsonb_build_object(
        'schema',
        'halaqati_certificate_archive_lite_v2',

        'student_name',
        v_snapshot->>'student_name',

        'series_key',
        p_series_key,

        'revision_no',
        1,

        'render_schema',
        'halaqati_certificate_render_v2',

        'storage_policy',
        'metadata_only_no_pdf_no_assets'
      ),

    updated_at=now()

  where id=c.id

  returning *
  into c;

  return
    to_jsonb(c)

    ||

    jsonb_build_object(
      'revision_id',
      v_revision_id,

      'revision_no',
      1,

      'render_snapshot',
      v_snapshot
    );

end;

$function$$expected_issue_1$ then raise exception 'Legacy issue function changed since catalog review: rc24_issue_certificate'; end if;
end
$preflight$;

-- foundation
create schema competition_v2_private;
revoke all on schema competition_v2_private from public,anon,authenticated;
create table competition_v2_private.config(singleton boolean primary key check(singleton), enabled boolean not null default false);
insert into competition_v2_private.config(singleton,enabled) values(true,false);
create table competition_v2_private.contests(
 id uuid primary key default gen_random_uuid(), creator_key uuid not null,
 creator_id uuid references public.profiles(id) on delete set null,
 creator_role text not null check(creator_role in ('admin','supervisor','teacher','donor')),
 name text not null check(char_length(name) between 3 and 80), title text not null check(char_length(title) between 3 and 120),
 conditions text not null check(char_length(conditions) between 10 and 2000), reward text not null check(char_length(reward) between 3 and 500),
 approval_status text not null default 'pending' check(approval_status in ('pending','approved','rejected')),
 run_status text check(run_status in ('upcoming','active','paused','in_review','finalized','archived','cancelled')),
 decided_by uuid references public.profiles(id) on delete set null, decided_at timestamptz, reject_reason text,
 created_at timestamptz not null default now(),
 review_version int not null default 0 check(review_version>=0), result_version int not null default 0 check(result_version>=0),
 review_dirty boolean not null default false,
 check((approval_status='approved')=(run_status is not null))
);
create index on competition_v2_private.contests(creator_id);
create index on competition_v2_private.contests(decided_by);
create table competition_v2_private.rules(
 contest_id uuid not null references competition_v2_private.contests(id) on delete cascade, version int not null check(version>0),
 starts_on date not null, ends_on date not null check(ends_on-starts_on between 0 and 364),
 timezone text not null, prayers text[] not null check(cardinality(prayers) between 1 and 5 and prayers <@ array['fajr','dhuhr','asr','maghrib','isha'] and array_position(prayers,null) is null),
 approved_mosques text[], excuse_policy text not null check(excuse_policy in ('exclude_from_denom','keep_in_denom')),
 min_rate int check(min_rate between 0 and 100), min_coverage int check(min_coverage between 0 and 100),
 winners_count int not null check(winners_count between 1 and 5000),
 tie_policy text not null check(tie_policy in ('shared_rank','streak_then_shared','rate_then_shared')),
 initial_grace_days int not null check(initial_grace_days between 0 and 365), edit_grace_days int not null check(edit_grace_days between 0 and 365),
 review_hours int not null check(review_hours between 1 and 8760), frozen_at timestamptz,
 late_join_until date check(late_join_until between starts_on and ends_on),
 show_rank_to_guardian boolean not null default false,
 achievement_certificates boolean not null default false,
 primary key(contest_id,version)
);
create table competition_v2_private.scopes(
 contest_id uuid not null references competition_v2_private.contests(id) on delete cascade,
 halaqa_key uuid not null, halaqa_id uuid references public.halaqas(id) on delete set null, name_snapshot text not null,
 primary key(contest_id,halaqa_key)
);
create index on competition_v2_private.scopes(halaqa_id);
create table competition_v2_private.participants(
 contest_id uuid not null references competition_v2_private.contests(id) on delete cascade,
 student_key uuid not null, student_id uuid references public.students(id) on delete set null,
 name_snapshot text not null, joined_on date not null,
 primary key(contest_id,student_key)
);
create index on competition_v2_private.participants(student_id);

create table competition_v2_private.participant_scope_snapshots(
 contest_id uuid not null,student_key uuid not null,halaqa_key uuid not null,halaqa_name text not null,center_name text not null,primary_at_join boolean not null,
 primary key(contest_id,student_key,halaqa_key),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key) on delete cascade,
 foreign key(contest_id,halaqa_key) references competition_v2_private.scopes(contest_id,halaqa_key) on delete cascade
);
alter table competition_v2_private.participant_scope_snapshots enable row level security;

create table competition_v2_private.receipts(
 actor_key uuid not null, op_id uuid not null, payload jsonb not null, response jsonb not null,
 primary key(actor_key,op_id)
);
do $$ declare t text; begin
 foreach t in array array['config','contests','rules','scopes','participants','receipts'] loop
   execute format('alter table competition_v2_private.%I enable row level security',t);
 end loop;
end $$;
revoke all on all tables in schema competition_v2_private from public,anon,authenticated;

create function competition_v2_private.actor_role() returns text
language sql stable security definer set search_path='' as $$
 select case when p.role::text='observer' then 'donor' else p.role::text end
 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
$$;
create function competition_v2_private.owner() returns boolean
language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
 and p.role::text='admin' and p.is_platform_owner)
$$;
create function competition_v2_private.live_halaqas() returns setof uuid
language sql stable security definer set search_path='' as $$
 select h.id from public.halaqas h
 left join public.associations a on a.id=h.association_id
 left join public.centers c on c.id=h.center_id
 where h.active and h.archived_at is null
 and (h.association_id is null or (a.status='active' and a.retired_at is null))
 and (h.center_id is null or c.active)
$$;
create function competition_v2_private.scope_allowed(p_halaqa uuid) returns boolean
language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.halaqas h where h.id=p_halaqa and h.id in (select competition_v2_private.live_halaqas()) and
  (competition_v2_private.owner()
  or (competition_v2_private.actor_role()='admin' and exists(select 1 from public.profiles p where p.id=auth.uid() and p.association_id is not null and p.association_id=h.association_id))
  or (competition_v2_private.actor_role()='teacher' and exists(select 1 from public.halaqa_teachers t where t.teacher_id=auth.uid() and t.halaqa_id=h.id))
  or (competition_v2_private.actor_role()='supervisor' and (h.supervisor_id=auth.uid() or exists(select 1 from public.halaqa_supervisors s where s.supervisor_id=auth.uid() and s.halaqa_id=h.id)))
  or (competition_v2_private.actor_role()='donor' and exists(select 1 from public.donor_halaqas d where d.donor_id=auth.uid() and d.halaqa_id=h.id and d.active))))
$$;
create function competition_v2_private.eligible_students(p_scopes uuid[]) returns setof uuid
language sql stable security definer set search_path='' as $$
 select s.id from public.students s where s.status='active' and s.withdrawn_at is null
 and (s.halaqa_id=any(p_scopes) or exists(select 1 from public.student_halaqa_memberships m where m.student_id=s.id and m.halaqa_id=any(p_scopes) and m.status='active' and m.ended_at is null))
$$;

create function competition_v2_private.capture_participant_scopes(p_contest uuid,p_student uuid default null) returns void
language sql set search_path='' as $$
 insert into competition_v2_private.participant_scope_snapshots
 select p.contest_id,p.student_key,sc.halaqa_key,sc.name_snapshot,coalesce(ce.name,sc.name_snapshot),coalesce(st.halaqa_id=h.id,false)
 from competition_v2_private.participants p join public.students st on st.id=p.student_id
 join competition_v2_private.scopes sc on sc.contest_id=p.contest_id
 join public.halaqas h on h.id=sc.halaqa_id left join public.centers ce on ce.id=h.center_id
 where p.contest_id=p_contest and (p_student is null or p.student_key=p_student)
 and st.status='active' and st.withdrawn_at is null
 and (st.halaqa_id=h.id or exists(select 1 from public.student_halaqa_memberships m where m.student_id=st.id and m.halaqa_id=h.id and m.status='active' and m.ended_at is null))
 on conflict do nothing
$$;
create function competition_v2_private.capture_participant_scope_insert() returns trigger
language plpgsql set search_path='' as $$
begin
 perform competition_v2_private.capture_participant_scopes(new.contest_id,new.student_key);
 return new;
end $$;
create trigger capture_participant_scope_insert after insert on competition_v2_private.participants
 for each row execute function competition_v2_private.capture_participant_scope_insert();
revoke all on function competition_v2_private.capture_participant_scopes(uuid,uuid),competition_v2_private.capture_participant_scope_insert() from public,anon,authenticated;

create function competition_v2_private.replay(p_op uuid,p_payload jsonb) returns jsonb
language plpgsql volatile security definer set search_path='' as $$
declare saved competition_v2_private.receipts%rowtype;
begin
 if auth.uid() is null or p_op is null then raise exception using errcode='22023',message='Operation id required'; end if;
 perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||p_op::text,29139));
 select * into saved from competition_v2_private.receipts where actor_key=auth.uid() and op_id=p_op;
 if found then
  if saved.payload is distinct from p_payload then raise exception using errcode='22023',message='Operation id reused with different payload'; end if;
  return saved.response;
 end if;
 return null;
end $$;

create function public.contest_v2_capabilities() returns jsonb
language sql stable security definer set search_path='' as $$
 select jsonb_build_object('version',1,'enabled',competition_v2_private.actor_role() is not null and
 (select enabled from competition_v2_private.config where singleton),'server_time',now())
$$;

create function public.contest_v2_create(p_op_id uuid,p_meta jsonb,p_scope_kind text,p_scope_ids uuid[],p_student_ids uuid[],p_rules jsonb)
returns jsonb language plpgsql volatile security definer set search_path='' as $$
declare actor text:=competition_v2_private.actor_role(); scopes uuid[]; students uuid[]; chosen uuid[];
  d1 date; d2 date; late_until date; zone text; prayers text[]; mosques text[]; policy text; nr int; nc int; winners int; tie text;
  initial_days int; edit_days int; review int; reveal_rank boolean; achievement boolean; cid uuid; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if actor is null or actor not in ('admin','supervisor','teacher','donor') or not (select enabled from competition_v2_private.config where singleton) then
  raise exception using errcode='42501',message='Competition creation not allowed';
 end if;
 if actor='donor' and p_student_ids is not null then raise exception using errcode='42501',message='Donor may propose whole scope only'; end if;
 if p_scope_kind not in ('halaqa','multiple_halaqas','center','association') or p_scope_kind is null
 or cardinality(p_scope_ids) is null or cardinality(p_scope_ids) not between 1 and 500
 or array_position(p_scope_ids,null) is not null
 or (select count(distinct x) from unnest(p_scope_ids) x)<>cardinality(p_scope_ids)
 or (p_scope_kind<>'multiple_halaqas' and cardinality(p_scope_ids)<>1) then
  raise exception using errcode='22023',message='Invalid competition scope';
 end if;
 select array_agg(h.id order by h.id) into scopes from public.halaqas h
 where h.id in (select competition_v2_private.live_halaqas()) and
  case p_scope_kind when 'center' then h.center_id=any(p_scope_ids)
  when 'association' then h.association_id=any(p_scope_ids) else h.id=any(p_scope_ids) end;
 if scopes is null or (p_scope_kind in ('halaqa','multiple_halaqas') and cardinality(scopes)<>cardinality(p_scope_ids))
 or exists(select 1 from unnest(scopes) h where not competition_v2_private.scope_allowed(h)) then
  raise exception using errcode='42501',message='Competition scope not allowed';
 end if;
 payload:=jsonb_build_object('action','create','meta',p_meta,'scope_kind',p_scope_kind,'scope_ids',p_scope_ids,'student_ids',p_student_ids,'rules',p_rules);
 response:=competition_v2_private.replay(p_op_id,payload); if response is not null then return response; end if;
 if jsonb_typeof(p_meta) is distinct from 'object' or jsonb_typeof(p_rules) is distinct from 'object'
 or jsonb_typeof(p_rules->'prayers') is distinct from 'array' then raise exception using errcode='22023',message='Invalid contest rules'; end if;
 if exists(select 1 from jsonb_object_keys(p_rules) k(key) where k.key not in
 ('starts_on','ends_on','timezone','prayers','approved_mosques','excuse_policy','min_rate','min_coverage','winners_count','tie_policy','initial_grace_days','edit_grace_days','review_hours','late_join_until','show_rank_to_guardian','achievement_certificates')) then
  raise exception using errcode='22023',message='Unsupported contest rule';
 end if;
 d1:=(p_rules->>'starts_on')::date; d2:=(p_rules->>'ends_on')::date; zone:=p_rules->>'timezone';
 late_until:=(p_rules->>'late_join_until')::date;
 if late_until is not null and (d1 is null or d2 is null or late_until not between d1 and d2) then raise exception using errcode='22023',message='Invalid late join deadline'; end if;
 prayers:=array(select jsonb_array_elements_text(p_rules->'prayers'));
 if d1 is null or d2 is null or d2-d1 not between 0 and 364
 or zone is null or not exists(select 1 from pg_catalog.pg_timezone_names z where z.name=zone)
 or cardinality(prayers) not between 1 and 5 or array_position(prayers,null) is not null
 or not(prayers <@ array['fajr','dhuhr','asr','maghrib','isha'])
 or (select count(distinct x) from unnest(prayers) x)<>cardinality(prayers) then
   raise exception using errcode='22023',message='Invalid dates, timezone or prayers';
 end if;
 if p_rules ? 'approved_mosques' and jsonb_typeof(p_rules->'approved_mosques')<>'null' then
   if jsonb_typeof(p_rules->'approved_mosques')<>'array' then raise exception using errcode='22023',message='Invalid mosque list'; end if;
   mosques:=array(select btrim(x) from jsonb_array_elements_text(p_rules->'approved_mosques') x);
   if cardinality(mosques) not between 1 and 100 or array_position(mosques,null) is not null
   or exists(select 1 from unnest(mosques) x where char_length(x) not between 1 and 120)
   or (select count(distinct x) from unnest(mosques) x)<>cardinality(mosques) then
     raise exception using errcode='22023',message='Invalid mosque list';
   end if;
 end if;
 policy:=coalesce(p_rules->>'excuse_policy','keep_in_denom'); nr:=(p_rules->>'min_rate')::int; nc:=(p_rules->>'min_coverage')::int;
 winners:=coalesce((p_rules->>'winners_count')::int,3); tie:=coalesce(p_rules->>'tie_policy','shared_rank');
 initial_days:=coalesce((p_rules->>'initial_grace_days')::int,7); edit_days:=coalesce((p_rules->>'edit_grace_days')::int,3);
 review:=coalesce((p_rules->>'review_hours')::int,72);
 if p_rules ? 'show_rank_to_guardian' and jsonb_typeof(p_rules->'show_rank_to_guardian') is distinct from 'boolean' then raise exception using errcode='22023',message='Invalid rank visibility'; end if;
 reveal_rank:=coalesce((p_rules->>'show_rank_to_guardian')::boolean,false);
 if p_rules ? 'achievement_certificates' and jsonb_typeof(p_rules->'achievement_certificates') is distinct from 'boolean' then raise exception using errcode='22023',message='Invalid achievement certificate policy'; end if;
 achievement:=coalesce((p_rules->>'achievement_certificates')::boolean,false);
 select array_agg(x order by x) into students from competition_v2_private.eligible_students(scopes) x;
 if p_student_ids is not null then
   chosen:=array(select distinct x from unnest(p_student_ids) x order by x);
   if cardinality(chosen)=0 or array_position(chosen,null) is not null or students is null or not(chosen<@students) then
     raise exception using errcode='42501',message='Participant not in authorized scope';
   end if;
 else chosen:=students; end if;
 if chosen is null or cardinality(chosen) not between 1 and 10000 then raise exception using errcode='22023',message='Invalid participant count'; end if;
 insert into competition_v2_private.contests(creator_key,creator_id,creator_role,name,title,conditions,reward)
 values(auth.uid(),auth.uid(),actor,btrim(p_meta->>'name'),btrim(p_meta->>'title'),btrim(p_meta->>'conditions'),btrim(p_meta->>'reward'))
 returning id into cid;
 insert into competition_v2_private.rules values(cid,1,d1,d2,zone,prayers,mosques,policy,nr,nc,winners,tie,initial_days,edit_days,review,null,late_until,reveal_rank,achievement);
 insert into competition_v2_private.scopes select cid,h.id,h.id,h.name from public.halaqas h where h.id=any(scopes);
 insert into competition_v2_private.participants select cid,s.id,s.id,s.full_name,d1 from public.students s where s.id=any(chosen);
 response:=jsonb_build_object('id',cid,'approval_status','pending');
 insert into competition_v2_private.receipts values(auth.uid(),p_op_id,payload,response);
 return response;
end $$;

create function public.contest_v2_decide(p_op_id uuid,p_contest_id uuid,p_decision text,p_reason text default null)
returns jsonb language plpgsql volatile security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; rules competition_v2_private.rules%rowtype; scope_ids uuid[]; live_students uuid[]; payload jsonb; response jsonb; today date;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then
  raise exception using errcode='42501',message='Only active platform owner may approve';
 end if;
 if p_decision is null or p_decision not in ('approve','reject') or (p_decision='reject' and char_length(btrim(coalesce(p_reason,''))) not between 3 and 500) then
  raise exception using errcode='22023',message='Invalid decision';
 end if;
 payload:=jsonb_build_object('action','decide','contest_id',p_contest_id,'decision',p_decision,'reason',p_reason);
 response:=competition_v2_private.replay(p_op_id,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest_id for update;
 if not found or c.approval_status<>'pending' then raise exception using errcode='22023',message='Contest is not pending'; end if;
 if p_decision='approve' then
   select * into strict rules from competition_v2_private.rules where contest_id=c.id and version=1;
   today:=(now() at time zone rules.timezone)::date;
   if today>rules.starts_on then raise exception using errcode='22023',message='Approval must precede or coincide with start date'; end if;
   if exists(select 1 from competition_v2_private.scopes s where s.contest_id=c.id and (s.halaqa_id is null or not competition_v2_private.scope_allowed(s.halaqa_id))) then
     raise exception using errcode='42501',message='Scope is no longer active';
   end if;
   select array_agg(halaqa_id) into scope_ids from competition_v2_private.scopes where contest_id=c.id;
   live_students:=array(select competition_v2_private.eligible_students(scope_ids));
   if exists(select 1 from competition_v2_private.participants s where s.contest_id=c.id and (s.student_id is null or not(s.student_id=any(live_students)))) then
     raise exception using errcode='42501',message='Participant eligibility changed';
   end if;
   delete from competition_v2_private.participant_scope_snapshots where contest_id=c.id;
   perform competition_v2_private.capture_participant_scopes(c.id,null);
   update competition_v2_private.rules set frozen_at=now() where contest_id=c.id and version=1;
   update competition_v2_private.contests set approval_status='approved',run_status=case when today=rules.starts_on then 'active' else 'upcoming' end,
   decided_by=auth.uid(),decided_at=now() where id=c.id returning * into c;
 else
   update competition_v2_private.contests set approval_status='rejected',reject_reason=btrim(p_reason),decided_by=auth.uid(),decided_at=now()
   where id=c.id returning * into c;
 end if;
 response:=jsonb_build_object('id',c.id,'approval_status',c.approval_status,'run_status',c.run_status);
 insert into competition_v2_private.receipts values(auth.uid(),p_op_id,payload,response);
 return response;
end $$;

create function public.contest_v2_list() returns jsonb
language sql stable security definer set search_path='' as $$
 select coalesce(jsonb_agg(to_jsonb(v) order by v.created_at desc,v.id),'[]'::jsonb) from (
  select c.id,c.name,c.title,c.approval_status,case when c.run_status='upcoming' and (now() at time zone r.timezone)::date>=r.starts_on then 'active' else c.run_status end as run_status,c.created_at,r.starts_on,r.ends_on
  from competition_v2_private.contests c join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
  where competition_v2_private.actor_role() is not null and (select enabled from competition_v2_private.config where singleton) and
    (competition_v2_private.owner() or c.creator_id=auth.uid() or
      (c.approval_status='approved' and (
        (competition_v2_private.actor_role() in ('admin','teacher','supervisor') and exists(select 1 from competition_v2_private.scopes s where s.contest_id=c.id and competition_v2_private.scope_allowed(s.halaqa_id)))
        or (competition_v2_private.actor_role() in ('guardian','student') and exists(
          select 1 from competition_v2_private.participants p join public.students s on s.id=p.student_id where p.contest_id=c.id and
            (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid())))))))
  order by c.created_at desc,c.id limit 100
 ) v
$$;
revoke all on all functions in schema competition_v2_private from public,anon,authenticated;
revoke all on function public.contest_v2_capabilities(),public.contest_v2_create(uuid,jsonb,text,uuid[],uuid[],jsonb),
 public.contest_v2_decide(uuid,uuid,text,text),public.contest_v2_list() from public,anon,authenticated;
grant execute on function public.contest_v2_capabilities(),public.contest_v2_create(uuid,jsonb,text,uuid[],uuid[],jsonb),
 public.contest_v2_decide(uuid,uuid,text,text),public.contest_v2_list() to authenticated;

-- recording
alter table competition_v2_private.participants add column left_on date check(left_on>=joined_on);
create table competition_v2_private.recorders(
 contest_id uuid not null, halaqa_key uuid not null, actor_key uuid not null,
 actor_id uuid references public.profiles(id) on delete set null,
 prayers text[] not null, valid_from date not null, valid_until date not null check(valid_until>=valid_from),
 active boolean not null, primary key(contest_id,halaqa_key,actor_key),
 foreign key(contest_id,halaqa_key) references competition_v2_private.scopes(contest_id,halaqa_key)
);
create index on competition_v2_private.recorders(actor_id);
create table competition_v2_private.prayer_facts(
 student_key uuid not null, student_id uuid references public.students(id) on delete set null,
 day date not null, prayer text not null check(prayer in ('fajr','dhuhr','asr','maghrib','isha')),
 status text not null check(status in ('in_mosque','outside_mosque','not_prayed')),
 mosque text, revision int not null check(revision>0), changed_at timestamptz not null default now(),
 primary key(student_key,day,prayer),
 check((status='in_mosque' and mosque is not null and char_length(btrim(mosque)) between 1 and 120) or (status<>'in_mosque' and mosque is null))
);
create index on competition_v2_private.prayer_facts(student_id);
create table competition_v2_private.prayer_overrides(
 contest_id uuid not null, student_key uuid not null, day date not null,
 prayer text not null check(prayer in ('fajr','dhuhr','asr','maghrib','isha')),
 status text not null check(status in ('excused','condition_unmet','none')),
 revision int not null check(revision>0), changed_at timestamptz not null default now(),
 primary key(contest_id,student_key,day,prayer),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key)
);
create table competition_v2_private.suspended_prayers(
 contest_id uuid not null references competition_v2_private.contests(id),
 day date not null, prayer text not null check(prayer in ('fajr','dhuhr','asr','maghrib','isha')),
 primary key(contest_id,day,prayer)
);
create table competition_v2_private.corrections(
 id uuid primary key default gen_random_uuid(), contest_id uuid not null, student_key uuid not null,
 day date not null, prayer text not null, kind text not null check(kind in ('fact','override')),
 proposed_status text not null, mosque text, expected_revision int not null check(expected_revision>=0),
 observed_revision int not null check(observed_revision>=0), requester_key uuid not null,
 reason text not null check(reason in ('revision_conflict','past_window','contest_closed')),
 state text not null default 'pending' check(state in ('pending','approved','rejected')),
 reviewer_key uuid, reviewed_at timestamptz, requested_at timestamptz not null default now(),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key)
);
create index on competition_v2_private.corrections(contest_id,state,student_key);
create table competition_v2_private.recording_audit(
 id bigint generated always as identity primary key, contest_id uuid not null references competition_v2_private.contests(id),
 actor_key uuid not null, action text not null, details jsonb not null, created_at timestamptz not null default now()
);
create index on competition_v2_private.recording_audit(contest_id,id);
do $$ declare t text; begin
 foreach t in array array['recorders','prayer_facts','prayer_overrides','suspended_prayers','corrections','recording_audit'] loop
   execute format('alter table competition_v2_private.%I enable row level security',t);
 end loop;
end $$;
revoke all on all tables in schema competition_v2_private from public,anon,authenticated;

create function competition_v2_private.student_in_scope(p_student uuid,p_halaqa uuid) returns boolean
language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.students s where s.id=p_student and s.status='active' and s.withdrawn_at is null
 and (s.halaqa_id=p_halaqa or exists(select 1 from public.student_halaqa_memberships m where m.student_id=s.id and m.halaqa_id=p_halaqa and m.status='active' and m.ended_at is null)))
$$;
create function competition_v2_private.can_record(p_contest uuid,p_student uuid,p_day date,p_prayer text,p_today date,p_review boolean) returns boolean
language sql stable security definer set search_path='' as $$
 select coalesce((select enabled from competition_v2_private.config where singleton),false)
 and competition_v2_private.actor_role() is not null
 and exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=p_student and p.student_id is not null)
 and (competition_v2_private.owner() or exists(
  select 1 from competition_v2_private.scopes s
  where s.contest_id=p_contest and s.halaqa_id in (select competition_v2_private.live_halaqas())
  and competition_v2_private.student_in_scope(p_student,s.halaqa_id)
  and (
   (competition_v2_private.scope_allowed(s.halaqa_id) and
    (case when p_review then competition_v2_private.actor_role()='supervisor' else competition_v2_private.actor_role() in ('admin','supervisor','teacher') end))
   or (not p_review and competition_v2_private.actor_role() in ('admin','teacher','supervisor') and exists(select 1 from competition_v2_private.recorders a where a.contest_id=s.contest_id and a.halaqa_key=s.halaqa_key
      and a.actor_id=auth.uid() and a.active and p_prayer=any(a.prayers)
      and p_day between a.valid_from and a.valid_until and p_today between a.valid_from and a.valid_until))
  )))
$$;
create function public.contest_v2_assign_recorder(p_op uuid,p_contest uuid,p_actor uuid,p_halaqa uuid,p_prayers text[],p_from date,p_until date,p_active boolean)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 payload:=jsonb_build_object('action','assign_recorder','contest',p_contest,'actor',p_actor,'halaqa',p_halaqa,'prayers',p_prayers,'from',p_from,'until',p_until,'active',p_active);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or not (c.run_status in ('upcoming','active','paused') or (c.run_status='in_review' and p_active=false)) then raise exception using errcode='22023',message='Invalid contest state'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 if p_active is null or p_actor is null or p_halaqa is null or p_from is null or p_until is null or p_from<r.starts_on or p_until>r.ends_on or p_until<p_from
 or cardinality(p_prayers) is null or cardinality(p_prayers)=0 or array_position(p_prayers,null) is not null or not(p_prayers<@r.prayers)
 or (select count(distinct x) from unnest(p_prayers) x)<>cardinality(p_prayers) then raise exception using errcode='22023',message='Invalid assignment'; end if;
 if not exists(select 1 from competition_v2_private.scopes where contest_id=p_contest and halaqa_id=p_halaqa) then raise exception using errcode='42501',message='Invalid assignment scope'; end if;
 if p_active and not exists(select 1 from public.profiles p where p.id=p_actor and p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('teacher','supervisor','admin')) then raise exception using errcode='42501',message='Inactive or unauthorized recorder'; end if;
 if p_active then
  insert into competition_v2_private.recorders values(p_contest,p_halaqa,p_actor,p_actor,p_prayers,p_from,p_until,true)
  on conflict(contest_id,halaqa_key,actor_key) do update set actor_id=excluded.actor_id,prayers=excluded.prayers,valid_from=excluded.valid_from,valid_until=excluded.valid_until,active=true;
 else
  update competition_v2_private.recorders set active=false where contest_id=p_contest and halaqa_key=p_halaqa and actor_key=p_actor;
 end if;
 if c.run_status='in_review' then update competition_v2_private.contests set review_dirty=true where id=p_contest; end if;
 response:=jsonb_build_object('status',case when p_active then 'assigned' else 'revoked' end);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'recorder_assignment',payload);
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function competition_v2_private.lock_record(p_student uuid,p_day date,p_prayer text) returns void
language sql volatile set search_path='' as $$ select pg_advisory_xact_lock(hashtextextended('prayer:'||p_student::text||':'||p_day::text||':'||p_prayer,29139)) $$;
create function competition_v2_private.current_revision(p_contest uuid,p_student uuid,p_day date,p_prayer text,p_kind text) returns int
language sql volatile set search_path='' as $$
 select coalesce(case when p_kind='fact' then
  (select revision from competition_v2_private.prayer_facts where student_key=p_student and day=p_day and prayer=p_prayer)
 else (select revision from competition_v2_private.prayer_overrides where contest_id=p_contest and student_key=p_student and day=p_day and prayer=p_prayer) end,0)
$$;
create function competition_v2_private.apply_record(p_contest uuid,p_student uuid,p_day date,p_prayer text,p_kind text,p_status text,p_mosque text,p_revision int) returns int
language plpgsql volatile set search_path='' as $$
begin
 if competition_v2_private.current_revision(p_contest,p_student,p_day,p_prayer,p_kind)<>p_revision then raise exception using errcode='40001',message='Revision changed'; end if;
 if p_kind='fact' then
  insert into competition_v2_private.prayer_facts(student_key,student_id,day,prayer,status,mosque,revision)
  values(p_student,p_student,p_day,p_prayer,p_status,p_mosque,p_revision+1)
  on conflict(student_key,day,prayer) do update set status=excluded.status,mosque=excluded.mosque,revision=excluded.revision,changed_at=now();
 else
  insert into competition_v2_private.prayer_overrides(contest_id,student_key,day,prayer,status,revision)
  values(p_contest,p_student,p_day,p_prayer,p_status,p_revision+1)
  on conflict(contest_id,student_key,day,prayer) do update set status=excluded.status,revision=excluded.revision,changed_at=now();
 end if;
 return p_revision+1;
end $$;
create function public.contest_v2_record(p_op uuid,p_contest uuid,p_student uuid,p_day date,p_prayer text,p_kind text,p_status text,p_mosque text,p_expected int)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; rev int; why text; correction uuid; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if p_kind is null or p_kind not in ('fact','override') or p_status is null or p_expected is null or p_expected<0
 or p_student is null or p_day is null or p_prayer is null
 or (p_kind='fact' and (p_status not in ('in_mosque','outside_mosque','not_prayed') or
  (p_status='in_mosque' and (p_mosque is null or char_length(btrim(p_mosque)) not between 1 and 120)) or
  (p_status<>'in_mosque' and p_mosque is not null)))
 or (p_kind='override' and (p_status not in ('excused','condition_unmet','none') or p_mosque is not null))
 then raise exception using errcode='22023',message='Invalid recording payload'; end if;
 if auth.uid() is null or p_op is null or competition_v2_private.actor_role() is null then raise exception using errcode='42501',message='Operation account required'; end if;
 perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||p_op::text,29139));
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or c.run_status='cancelled' then raise exception using errcode='42501',message='Recording unavailable'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 today:=(now() at time zone r.timezone)::date;
 if not competition_v2_private.can_record(p_contest,p_student,p_day,p_prayer,today,p_kind='override') then raise exception using errcode='42501',message='Recording scope denied'; end if;
 if c.run_status='upcoming' and today>=r.starts_on then
  update competition_v2_private.contests set run_status='active' where id=p_contest returning * into c;
 end if;
 if p_day>today or p_day not between r.starts_on and r.ends_on or not(p_prayer=any(r.prayers))
 or not exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=p_student and p_day>=p.joined_on and (p.left_on is null or p_day<=p.left_on))
 or exists(select 1 from competition_v2_private.suspended_prayers s where s.contest_id=p_contest and s.day=p_day and s.prayer=p_prayer)
 then raise exception using errcode='22023',message='Not a current recording opportunity'; end if;
 payload:=jsonb_build_object('action','record','contest',p_contest,'student',p_student,'day',p_day,'prayer',p_prayer,'kind',p_kind,'status',p_status,'mosque',p_mosque,'expected',p_expected);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 perform competition_v2_private.lock_record(p_student,p_day,p_prayer);
 rev:=competition_v2_private.current_revision(p_contest,p_student,p_day,p_prayer,p_kind);
 why:=case when c.run_status not in ('active','upcoming') then 'contest_closed'
 when rev<>p_expected then 'revision_conflict'
 when today-p_day>case when rev=0 then r.initial_grace_days else r.edit_grace_days end then 'past_window' end;
 if why is not null then
  insert into competition_v2_private.corrections(contest_id,student_key,day,prayer,kind,proposed_status,mosque,expected_revision,observed_revision,requester_key,reason)
  values(p_contest,p_student,p_day,p_prayer,p_kind,p_status,p_mosque,p_expected,rev,auth.uid(),why) returning id into correction;
  response:=jsonb_build_object('status','correction_requested','correction_id',correction,'reason',why,'revision',rev);
 else
  rev:=competition_v2_private.apply_record(p_contest,p_student,p_day,p_prayer,p_kind,p_status,p_mosque,rev);
  response:=jsonb_build_object('status','saved','revision',rev);
 end if;
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'record',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_review_correction(p_op uuid,p_correction uuid,p_approve boolean,p_expected int)
returns jsonb language plpgsql security definer set search_path='' as $$
declare q competition_v2_private.corrections%rowtype; c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; rev int; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if p_approve is null or p_expected is null or p_expected<0 then raise exception using errcode='22023',message='Invalid review'; end if;
 if auth.uid() is null or p_op is null or competition_v2_private.actor_role() is null then raise exception using errcode='42501',message='Operation account required'; end if;
 perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||p_op::text,29139));
 select * into q from competition_v2_private.corrections where id=p_correction;
 if not found then raise exception using errcode='42501',message='Correction unavailable'; end if;
 select * into strict c from competition_v2_private.contests where id=q.contest_id for update;
 select * into strict q from competition_v2_private.corrections where id=p_correction for update;
 select * into strict r from competition_v2_private.rules where contest_id=q.contest_id and version=1;
 today:=(now() at time zone r.timezone)::date;
 if not competition_v2_private.can_record(q.contest_id,q.student_key,q.day,q.prayer,today,true)
 or not(c.run_status='active' or (c.run_status='in_review' and competition_v2_private.owner()))
 then raise exception using errcode='42501',message='Correction review denied'; end if;
 payload:=jsonb_build_object('action','review_correction','id',p_correction,'approve',p_approve,'expected',p_expected);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 if q.state<>'pending' then raise exception using errcode='22023',message='Correction already reviewed'; end if;
 perform competition_v2_private.lock_record(q.student_key,q.day,q.prayer);
 rev:=competition_v2_private.current_revision(q.contest_id,q.student_key,q.day,q.prayer,q.kind);
 if rev<>p_expected then raise exception using errcode='40001',message='Reload correction before review'; end if;
 if p_approve then
  if not exists(select 1 from competition_v2_private.participants p where p.contest_id=q.contest_id and p.student_key=q.student_key and p.student_id is not null and q.day>=p.joined_on and (p.left_on is null or q.day<=p.left_on))
  or exists(select 1 from competition_v2_private.suspended_prayers s where s.contest_id=q.contest_id and s.day=q.day and s.prayer=q.prayer) then raise exception using errcode='22023',message='Opportunity no longer eligible'; end if;
  rev:=competition_v2_private.apply_record(q.contest_id,q.student_key,q.day,q.prayer,q.kind,q.proposed_status,q.mosque,rev);
 end if;
 update competition_v2_private.corrections set state=case when p_approve then 'approved' else 'rejected' end,reviewer_key=auth.uid(),reviewed_at=now() where id=p_correction;
 if c.run_status='in_review' then update competition_v2_private.contests set review_dirty=true where id=q.contest_id; end if;
 response:=jsonb_build_object('status',case when p_approve then 'approved' else 'rejected' end,'revision',rev);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(q.contest_id,auth.uid(),'review_correction',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
revoke all on all functions in schema competition_v2_private from public,anon,authenticated;
revoke all on function public.contest_v2_assign_recorder(uuid,uuid,uuid,uuid,text[],date,date,boolean),
 public.contest_v2_record(uuid,uuid,uuid,date,text,text,text,text,int),public.contest_v2_review_correction(uuid,uuid,boolean,int) from public,anon,authenticated;
grant execute on function public.contest_v2_assign_recorder(uuid,uuid,uuid,uuid,text[],date,date,boolean),
 public.contest_v2_record(uuid,uuid,uuid,date,text,text,text,text,int),public.contest_v2_review_correction(uuid,uuid,boolean,int) to authenticated;

-- One contest per batch; acquire receipt locks first, then process fact keys in a stable order.
create function public.contest_v2_record_batch(p_contest uuid,p_items jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare item record; op uuid; result jsonb; results jsonb:='{}'::jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if auth.uid() is null or competition_v2_private.actor_role() is null or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Recording unavailable'; end if;
 if p_contest is null or jsonb_typeof(p_items) is distinct from 'array' or jsonb_array_length(p_items) not between 1 and 100 then raise exception using errcode='22023',message='Batch must contain 1 to 100 records'; end if;
 for op in select distinct case when pg_input_is_valid(e->>'op_id','uuid') then (e->>'op_id')::uuid end as id
  from jsonb_array_elements(p_items) e order by id
 loop
  if op is not null then perform pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':'||op::text,29139)); end if;
 end loop;
 for item in select e,i from jsonb_array_elements(p_items) with ordinality as t(e,i)
  order by case when pg_input_is_valid(e->>'student_id','uuid') then (e->>'student_id')::uuid end, e->>'day', e->>'prayer',i
 loop
  begin
   if jsonb_typeof(item.e) is distinct from 'object' or coalesce(item.e->>'day','') !~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}$' then raise exception using errcode='22023',message='Invalid batch item'; end if;
   result:=public.contest_v2_record((item.e->>'op_id')::uuid,p_contest,(item.e->>'student_id')::uuid,(item.e->>'day')::date,
    item.e->>'prayer',item.e->>'kind',item.e->>'status',item.e->>'mosque',(item.e->>'expected_revision')::int);
  exception when insufficient_privilege or invalid_parameter_value or invalid_text_representation or invalid_datetime_format or datetime_field_overflow or numeric_value_out_of_range then
   result:=jsonb_build_object('status','error','code',SQLSTATE);
  end;
  results:=results||jsonb_build_object(item.i::text,result);
 end loop;
 return (select jsonb_agg(value order by key::int) from jsonb_each(results));
end $$;

-- Shared current-scope projection for daily reads and competition delta. No fact data is used
-- to determine scope; guardians/students never receive staff revision or mosque fields.
create function competition_v2_private.daily_access(p_contest uuid,p_day date,p_students uuid[] default null)
returns table(student_key uuid,name_snapshot text,prayer text,ord bigint,staff boolean,can_override boolean)
language sql stable security definer set search_path='' as $$
 with context as materialized (
  select r.prayers,(now() at time zone r.timezone)::date today,competition_v2_private.actor_role() role_name,
   competition_v2_private.owner() is_owner
  from competition_v2_private.contests c join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
  where c.id=p_contest and c.approval_status='approved' and c.run_status in ('active','upcoming','paused','in_review')
  and p_day between r.starts_on and least(r.ends_on,(now() at time zone r.timezone)::date)
  and (select enabled from competition_v2_private.config where singleton)
 ), candidates as materialized (
  select p.student_key,p.name_snapshot,p.student_id,x.is_owner,x.role_name,
   (x.role_name in ('guardian','student') and (s.user_id=auth.uid() or exists(
    select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid()))) family
  from competition_v2_private.participants p cross join context x join public.students s on s.id=p.student_id
  where p.contest_id=p_contest and p.student_id is not null and p_day>=p.joined_on and (p.left_on is null or p_day<=p.left_on)
  and (p_students is null or p.student_key=any(p_students)) and x.role_name is not null and x.role_name<>'donor'
 ), scope_rights as materialized (
  select sc.halaqa_id,competition_v2_private.scope_allowed(sc.halaqa_id) allowed,x.role_name
  from competition_v2_private.scopes sc cross join context x
  where sc.contest_id=p_contest and sc.halaqa_id in(select competition_v2_private.live_halaqas()) and not x.is_owner
 ), membership as materialized (
  select p.student_key,s.halaqa_id from candidates p join public.students s on s.id=p.student_id
   join scope_rights sc on sc.halaqa_id=s.halaqa_id where s.status='active' and s.withdrawn_at is null
  union
  select p.student_key,m.halaqa_id from candidates p join public.students s on s.id=p.student_id
   join public.student_halaqa_memberships m on m.student_id=s.id and m.status='active' and m.ended_at is null
   join scope_rights sc on sc.halaqa_id=m.halaqa_id where s.status='active' and s.withdrawn_at is null
 ), implicit as materialized (
  select m.student_key,bool_or(sc.allowed and sc.role_name in ('admin','teacher','supervisor')) can_record,
   bool_or(sc.allowed and sc.role_name='supervisor') can_review
  from membership m join scope_rights sc using(halaqa_id) group by m.student_key
 ), delegated as materialized (
  select distinct m.student_key,q.prayer from membership m cross join context x
  join competition_v2_private.recorders a on a.contest_id=p_contest and a.halaqa_key=m.halaqa_id
   and a.actor_id=auth.uid() and a.active and p_day between a.valid_from and a.valid_until and x.today between a.valid_from and a.valid_until
   and x.role_name in ('admin','teacher','supervisor')
  cross join unnest(a.prayers) q(prayer)
 ), cells as (
  select p.student_key,p.name_snapshot,q.prayer,q.ord,p.family,
   (p.is_owner or coalesce(i.can_record,false) or d.student_key is not null) staff,
   (p.is_owner or coalesce(i.can_review,false)) can_override
  from candidates p cross join context x cross join unnest(x.prayers) with ordinality q(prayer,ord)
  left join implicit i on i.student_key=p.student_key
  left join delegated d on d.student_key=p.student_key and d.prayer=q.prayer
 )
 select c.student_key,c.name_snapshot,c.prayer,c.ord,c.staff,c.staff and c.can_override
 from cells c where c.staff or c.family
$$;

create function competition_v2_private.daily_projection(p_contest uuid,p_day date,p_students uuid[])
returns table(student_key uuid,ord bigint,row_data jsonb)
language sql stable security definer set search_path='' as $$
 select a.student_key,a.ord,
 jsonb_build_object('student_id',a.student_key,'name',a.name_snapshot,'day',p_day,'prayer',a.prayer,'status',
  case when s.contest_id is not null then 'suspended'
   when o.status='excused' then 'excused'
   when f.status is null then 'unrecorded'
   when f.status='not_prayed' then 'not_prayed'
   when f.status='outside_mosque' then 'outside_mosque'
   when o.status='condition_unmet' or (r.approved_mosques is not null and not(f.mosque=any(r.approved_mosques))) then 'condition_unmet'
   else 'qualified' end)
 || case when a.staff then jsonb_build_object('fact_status',f.status,'mosque',f.mosque,'fact_revision',coalesce(f.revision,0),
  'override_status',o.status,'override_revision',coalesce(o.revision,0),'can_override',a.can_override) else '{}'::jsonb end
 from competition_v2_private.daily_access(p_contest,p_day,p_students) a
 join competition_v2_private.rules r on r.contest_id=p_contest and r.version=1
 left join competition_v2_private.prayer_facts f on f.student_key=a.student_key and f.day=p_day and f.prayer=a.prayer
 left join competition_v2_private.prayer_overrides o on o.contest_id=p_contest and o.student_key=a.student_key and o.day=p_day and o.prayer=a.prayer
 left join competition_v2_private.suspended_prayers s on s.contest_id=p_contest and s.day=p_day and s.prayer=a.prayer
$$;
revoke all on function competition_v2_private.daily_access(uuid,date,uuid[]),competition_v2_private.daily_projection(uuid,date,uuid[])
from public,anon,authenticated;

-- Only expose live daily data. Finalized history must use immutable results.
create function public.contest_v2_daily(p_contest uuid,p_day date,p_after_student uuid default null,p_limit int default 100)
returns jsonb language plpgsql stable security definer set search_path='' as $$
declare ids uuid[]; page_ids uuid[]; response jsonb; more boolean;
begin
 if p_limit is null or p_limit not between 1 and 200 then raise exception using errcode='22023',message='Invalid page size'; end if;
 select coalesce(array_agg(student_key order by student_key),'{}'::uuid[]) into ids
 from (select distinct a.student_key from competition_v2_private.daily_access(p_contest,p_day,null) a
 where p_after_student is null or a.student_key>p_after_student order by a.student_key limit p_limit+1) q;
 more:=cardinality(ids)>p_limit;
 page_ids:=ids[1:p_limit];
 select jsonb_build_object('rows',coalesce(jsonb_agg(p.row_data order by p.student_key,p.ord),'[]'::jsonb),
 'next_after',case when more then page_ids[cardinality(page_ids)] else null end) into response
 from competition_v2_private.daily_projection(p_contest,p_day,page_ids) p;
 return response;
end $$;
revoke all on function public.contest_v2_record_batch(uuid,jsonb),public.contest_v2_daily(uuid,date,uuid,int) from public,anon,authenticated;
grant execute on function public.contest_v2_record_batch(uuid,jsonb),public.contest_v2_daily(uuid,date,uuid,int) to authenticated;


-- Delegations grant contest discovery only while their current scope and period are valid.
create function competition_v2_private.scoped_contest_list(p_id uuid) returns jsonb
language sql stable security definer set search_path='' as $$
 select coalesce(jsonb_agg(to_jsonb(v) order by v.created_at desc,v.id),'[]'::jsonb) from (
  select c.id,c.name,c.title,c.approval_status,case when c.run_status='upcoming' and (now() at time zone r.timezone)::date>=r.starts_on then 'active' else c.run_status end as run_status,
   c.created_at,r.starts_on,r.ends_on,r.timezone,(now() at time zone r.timezone)::date as server_day,c.review_version,c.result_version,r.achievement_certificates,c.conditions,c.reward,
   (c.creator_id=auth.uid() and c.approval_status='rejected') as can_resubmit,
   case when c.creator_id=auth.uid() or competition_v2_private.owner() then c.reject_reason end reject_reason,
   competition_v2_private.owner() as can_manage,
   (competition_v2_private.owner() or exists(select 1 from competition_v2_private.recorders a join competition_v2_private.scopes sc using(contest_id,halaqa_key)
    where a.contest_id=c.id and a.actor_id=auth.uid() and a.active and sc.halaqa_id in (select competition_v2_private.live_halaqas()))) as can_signoff
  from competition_v2_private.contests c join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
  where (p_id is null or c.id=p_id) and competition_v2_private.actor_role() is not null and (select enabled from competition_v2_private.config where singleton) and
    (competition_v2_private.owner() or c.creator_id=auth.uid() or
      (c.approval_status='approved' and (
        (competition_v2_private.actor_role() in ('admin','teacher','supervisor') and exists(select 1 from competition_v2_private.scopes s where s.contest_id=c.id and competition_v2_private.scope_allowed(s.halaqa_id)))
        or (competition_v2_private.actor_role() in ('admin','teacher','supervisor') and c.run_status in ('upcoming','active','paused','in_review') and exists(
          select 1 from competition_v2_private.recorders a join competition_v2_private.scopes s on s.contest_id=a.contest_id and s.halaqa_key=a.halaqa_key
          where a.contest_id=c.id and a.actor_id=auth.uid() and a.active
          and s.halaqa_id in (select competition_v2_private.live_halaqas())
          and (c.run_status='in_review' or (now() at time zone r.timezone)::date between a.valid_from and a.valid_until)))
        or (competition_v2_private.actor_role() in ('guardian','student') and exists(
          select 1 from competition_v2_private.participants p join public.students s on s.id=p.student_id where p.contest_id=c.id and
            (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid())))))))
  order by c.created_at desc,c.id limit 100
 ) v
$$;
revoke all on function competition_v2_private.scoped_contest_list(uuid) from public,anon,authenticated;
create or replace function public.contest_v2_list() returns jsonb language sql stable security definer set search_path='' as $$
 select competition_v2_private.scoped_contest_list(null)
$$;
create function public.contest_v2_get(p_contest uuid) returns jsonb language sql stable security definer set search_path='' as $$
 select case when p_contest is null then '{}'::jsonb else coalesce(competition_v2_private.scoped_contest_list(p_contest)->0,'{}'::jsonb) end
$$;
revoke all on function public.contest_v2_list(),public.contest_v2_get(uuid) from public,anon,authenticated;
grant execute on function public.contest_v2_list(),public.contest_v2_get(uuid) to authenticated;

-- results
create table competition_v2_private.reviews(
 contest_id uuid not null references competition_v2_private.contests(id), version int not null check(version>0),
 started_at timestamptz not null default now(), started_by uuid not null, reason text not null,
 primary key(contest_id,version)
);
create table competition_v2_private.review_rows(
 contest_id uuid not null, version int not null, student_key uuid not null, day date not null, prayer text not null,
 status text not null, fact_revision int not null, override_revision int not null,
 primary key(contest_id,version,student_key,day,prayer),
 foreign key(contest_id,version) references competition_v2_private.reviews(contest_id,version),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key)
);
create table competition_v2_private.signoffs(
 contest_id uuid not null, review_version int not null, actor_key uuid not null, signed_at timestamptz not null default now(),
 primary key(contest_id,review_version,actor_key),
 foreign key(contest_id,review_version) references competition_v2_private.reviews(contest_id,version)
);
create table competition_v2_private.result_versions(
 contest_id uuid not null, version int not null check(version>0), review_version int not null,
 finalized_at timestamptz not null default now(), finalized_by uuid not null, superseded_at timestamptz,
 primary key(contest_id,version),
 foreign key(contest_id,review_version) references competition_v2_private.reviews(contest_id,version)
);
create table competition_v2_private.results(
 contest_id uuid not null, version int not null, student_key uuid not null, name_snapshot text not null,
 points int not null, counted int not null, effective int not null, recorded int not null, eligible boolean not null,
 streak int not null, rank int, winner boolean not null,
 primary key(contest_id,version,student_key),
 foreign key(contest_id,version) references competition_v2_private.result_versions(contest_id,version),
 foreign key(contest_id,student_key) references competition_v2_private.participants(contest_id,student_key),
 check(points>=0 and points<=counted and counted<=effective and recorded>=counted),
 check((rank is not null)=eligible), check(not winner or eligible)
);
create index on competition_v2_private.results(contest_id,version,rank,student_key);
do $$ declare t text; begin
 foreach t in array array['reviews','review_rows','signoffs','result_versions','results'] loop
  execute format('alter table competition_v2_private.%I enable row level security',t);
 end loop;
end $$;
revoke all on all tables in schema competition_v2_private from public,anon,authenticated;

create function competition_v2_private.opportunities(p_contest uuid,p_student uuid default null)
returns table(student_key uuid,day date,prayer text,status text,fact_revision int,override_revision int)
language sql stable set search_path='' as $$
 select p.student_key, r.starts_on+days.offset_day, q.prayer,
  case when sp.contest_id is not null then 'suspended'
   when r.starts_on+days.offset_day<p.joined_on or (p.left_on is not null and r.starts_on+days.offset_day>p.left_on) then 'not_enrolled'
   when o.status='excused' then 'excused'
   when f.status is null then 'unrecorded'
   when f.status='not_prayed' then 'not_prayed'
   when f.status='outside_mosque' then 'outside_mosque'
   when o.status='condition_unmet' or (r.approved_mosques is not null and not(f.mosque=any(r.approved_mosques))) then 'condition_unmet'
   else 'qualified' end,
  case when sp.contest_id is not null or r.starts_on+days.offset_day<p.joined_on or (p.left_on is not null and r.starts_on+days.offset_day>p.left_on) then 0 else coalesce(f.revision,0) end,
  case when sp.contest_id is not null or r.starts_on+days.offset_day<p.joined_on or (p.left_on is not null and r.starts_on+days.offset_day>p.left_on) then 0 else coalesce(o.revision,0) end
 from competition_v2_private.rules r join competition_v2_private.participants p on p.contest_id=r.contest_id
 cross join lateral generate_series(0,r.ends_on-r.starts_on) days(offset_day)
 cross join unnest(r.prayers) q(prayer)
 left join competition_v2_private.prayer_facts f on f.student_key=p.student_key and f.day=r.starts_on+days.offset_day and f.prayer=q.prayer
 left join competition_v2_private.prayer_overrides o on o.contest_id=p_contest and o.student_key=p.student_key and o.day=r.starts_on+days.offset_day and o.prayer=q.prayer
 left join competition_v2_private.suspended_prayers sp on sp.contest_id=p_contest and sp.day=r.starts_on+days.offset_day and sp.prayer=q.prayer
 where r.contest_id=p_contest and r.version=1 and (p_student is null or p.student_key=p_student)
$$;
create function competition_v2_private.overview_opportunities(p_contest uuid,p_students uuid[],p_through date)
returns table(student_key uuid,day date,prayer text,status text,fact_revision int,override_revision int)
language sql stable set search_path='' as $$
 select p.student_key, r.starts_on+days.offset_day, q.prayer,
  case when sp.contest_id is not null then 'suspended'
   when r.starts_on+days.offset_day<p.joined_on or (p.left_on is not null and r.starts_on+days.offset_day>p.left_on) then 'not_enrolled'
   when o.status='excused' then 'excused'
   when f.status is null then 'unrecorded'
   when f.status='not_prayed' then 'not_prayed'
   when f.status='outside_mosque' then 'outside_mosque'
   when o.status='condition_unmet' or (r.approved_mosques is not null and not(f.mosque=any(r.approved_mosques))) then 'condition_unmet'
   else 'qualified' end,
  case when sp.contest_id is not null or r.starts_on+days.offset_day<p.joined_on or (p.left_on is not null and r.starts_on+days.offset_day>p.left_on) then 0 else coalesce(f.revision,0) end,
  case when sp.contest_id is not null or r.starts_on+days.offset_day<p.joined_on or (p.left_on is not null and r.starts_on+days.offset_day>p.left_on) then 0 else coalesce(o.revision,0) end
 from competition_v2_private.rules r join competition_v2_private.participants p on p.contest_id=r.contest_id
 cross join lateral generate_series(0,least(r.ends_on,p_through)-r.starts_on) days(offset_day)
 cross join unnest(r.prayers) q(prayer)
 left join competition_v2_private.prayer_facts f on f.student_key=p.student_key and f.day=r.starts_on+days.offset_day and f.prayer=q.prayer
 left join competition_v2_private.prayer_overrides o on o.contest_id=p_contest and o.student_key=p.student_key and o.day=r.starts_on+days.offset_day and o.prayer=q.prayer
 left join competition_v2_private.suspended_prayers sp on sp.contest_id=p_contest and sp.day=r.starts_on+days.offset_day and sp.prayer=q.prayer
 where r.contest_id=p_contest and r.version=1 and p.student_key=any(p_students)
$$;
create function competition_v2_private.capture_review(p_contest uuid,p_reason text) returns jsonb
language plpgsql set search_path='' as $$
declare v int;
begin
 update competition_v2_private.contests set review_version=review_version+1,review_dirty=false,run_status='in_review'
 where id=p_contest returning review_version into v;
 insert into competition_v2_private.reviews(contest_id,version,started_by,reason) values(p_contest,v,auth.uid(),p_reason);
 insert into competition_v2_private.review_rows select p_contest,v,q.* from competition_v2_private.opportunities(p_contest) q;
 return jsonb_build_object('status','in_review','review_version',v);
end $$;
create function public.contest_v2_begin_review(p_op uuid,p_contest uuid,p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_reason is null or char_length(btrim(p_reason)) not between 3 and 500 then raise exception using errcode='22023',message='Review reason required'; end if;
 payload:=jsonb_build_object('action','begin_review','contest',p_contest,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or c.run_status not in ('active','upcoming','paused','in_review') then raise exception using errcode='22023',message='Contest cannot enter review'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 if (now() at time zone r.timezone)::date<=r.ends_on then raise exception using errcode='22023',message='Contest window has not ended'; end if;
 response:=competition_v2_private.capture_review(p_contest,btrim(p_reason));
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'begin_review',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_signoff(p_op uuid,p_contest uuid,p_review int) returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if (competition_v2_private.actor_role() is null or competition_v2_private.actor_role() not in ('admin','teacher','supervisor')) or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Signoff denied'; end if;
 if not (competition_v2_private.owner() or exists(select 1 from competition_v2_private.recorders a join competition_v2_private.scopes s using(contest_id,halaqa_key)
  where a.contest_id=p_contest and a.actor_id=auth.uid() and a.active and s.halaqa_id in (select competition_v2_private.live_halaqas()))) then
  raise exception using errcode='42501',message='Not an assigned recorder'; end if;
 payload:=jsonb_build_object('action','signoff','contest',p_contest,'review',p_review);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.run_status<>'in_review' or p_review is distinct from c.review_version or c.review_dirty then raise exception using errcode='22023',message='Review version not current'; end if;
 -- Recheck after taking the contest lock: an assignment may have been revoked while waiting.
 if competition_v2_private.actor_role() is null or competition_v2_private.actor_role() not in ('admin','teacher','supervisor') or not (competition_v2_private.owner() or exists(select 1 from competition_v2_private.recorders a join competition_v2_private.scopes s using(contest_id,halaqa_key)
  where a.contest_id=p_contest and a.actor_id=auth.uid() and a.active and s.halaqa_id in (select competition_v2_private.live_halaqas()))) then raise exception using errcode='42501',message='Recorder revoked'; end if;
 insert into competition_v2_private.signoffs(contest_id,review_version,actor_key) values(p_contest,p_review,auth.uid()) on conflict do nothing;
 response:=jsonb_build_object('status','signed','review_version',p_review);
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_finalize(p_op uuid,p_contest uuid,p_review int) returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; v int; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 payload:=jsonb_build_object('action','finalize','contest',p_contest,'review',p_review);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.run_status<>'in_review' or p_review is distinct from c.review_version or c.review_dirty then raise exception using errcode='22023',message='Review version not current'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 if not exists(select 1 from competition_v2_private.reviews z where z.contest_id=p_contest and z.version=p_review and now()>=z.started_at+make_interval(hours=>r.review_hours)) then raise exception using errcode='22023',message='Review window not elapsed'; end if;
 if exists(select 1 from competition_v2_private.corrections q where q.contest_id=p_contest and q.state='pending') then raise exception using errcode='22023',message='Pending corrections'; end if;
 if exists(
  select 1 from (select student_key,day,prayer,status,fact_revision,override_revision from competition_v2_private.review_rows where contest_id=p_contest and version=p_review) s
  full join competition_v2_private.opportunities(p_contest) l using(student_key,day,prayer)
  where (s.status,s.fact_revision,s.override_revision) is distinct from (l.status,l.fact_revision,l.override_revision)
 ) then raise exception using errcode='22023',message='Review snapshot stale; start a fresh review'; end if;
 if exists(select 1 from competition_v2_private.review_rows where contest_id=p_contest and version=p_review and status='unrecorded') then raise exception using errcode='22023',message='Unrecorded opportunities must be resolved'; end if;
 if not exists(select 1 from competition_v2_private.signoffs where contest_id=p_contest and review_version=p_review and actor_key=auth.uid()) then raise exception using errcode='22023',message='Owner signoff missing'; end if;
 if exists(select 1 from competition_v2_private.recorders a where a.contest_id=p_contest and a.active and
  (a.actor_id is null or not exists(select 1 from public.profiles p where p.id=a.actor_id and p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('admin','teacher','supervisor'))
  or not exists(select 1 from competition_v2_private.signoffs s where s.contest_id=p_contest and s.review_version=p_review and s.actor_key=a.actor_key))) then raise exception using errcode='22023',message='Recorder signoffs missing; resolve revoked accounts explicitly'; end if;
 v:=c.result_version+1;
 insert into competition_v2_private.result_versions(contest_id,version,review_version,finalized_by) values(p_contest,v,p_review,auth.uid());
 with rows as (
  select student_key,day,status from competition_v2_private.review_rows where contest_id=p_contest and version=p_review
 ), daily as (
  select student_key,day,count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom')) required,
   count(*) filter(where status='qualified') points
  from rows group by student_key,day
 ), runs as (
  select student_key,points=required as complete,sum(case when points=required then 0 else 1 end) over(partition by student_key order by day) grp from daily where required>0
 ), streak_groups as (
  select student_key,grp,count(*)::int n from runs where complete group by student_key,grp
 ), streaks as (
  select student_key,max(n) streak from streak_groups group by student_key
 ), totals as (
  select student_key,count(*) filter(where status='qualified')::int points,
   count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom'))::int counted,
   count(*) filter(where status<>'suspended')::int effective,
   count(*) filter(where status not in ('suspended','not_enrolled','unrecorded'))::int recorded
  from rows group by student_key
 ), scored as (
  select t.*,coalesce(s.streak,0) streak,
   (t.counted>0 and (r.min_rate is null or t.points::bigint*100>=r.min_rate::bigint*t.counted)
   and (r.min_coverage is null or (t.effective>0 and t.counted::bigint*100>=r.min_coverage::bigint*t.effective))) eligible
  from totals t left join streaks s using(student_key)
 ), ranked as (
  select student_key,rank() over(order by points desc,
   case when r.tie_policy='streak_then_shared' then streak else 0 end desc,
   case when r.tie_policy='rate_then_shared' and points>0 then counted else 0 end asc)::int rank
  from scored where eligible
 )
 insert into competition_v2_private.results(contest_id,version,student_key,name_snapshot,points,counted,effective,recorded,eligible,streak,rank,winner)
 select p_contest,v,s.student_key,p.name_snapshot,s.points,s.counted,s.effective,s.recorded,s.eligible,s.streak,k.rank,coalesce(k.rank<=r.winners_count,false)
 from scored s join competition_v2_private.participants p on p.contest_id=p_contest and p.student_key=s.student_key
 left join ranked k on k.student_key=s.student_key;
 update competition_v2_private.result_versions set superseded_at=now() where contest_id=p_contest and version<v and superseded_at is null;
 update competition_v2_private.contests set run_status='finalized',result_version=v where id=p_contest;
 response:=jsonb_build_object('status','finalized','result_version',v);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'finalize',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_reopen(p_op uuid,p_contest uuid,p_reason text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_reason is null or char_length(btrim(p_reason)) not between 3 and 500 then raise exception using errcode='22023',message='Reopen reason required'; end if;
 payload:=jsonb_build_object('action','reopen','contest',p_contest,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.run_status not in ('finalized','archived') or c.result_version=0 then raise exception using errcode='22023',message='No finalized result to reopen'; end if;
 response:=competition_v2_private.capture_review(p_contest,btrim(p_reason));
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'reopen',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_results(p_contest uuid,p_after_student uuid default null,p_limit int default 100) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare v int; role_name text:=competition_v2_private.actor_role(); reveal_rank boolean; response jsonb;
begin
 if p_limit is null or p_limit not between 1 and 200 then raise exception using errcode='22023',message='Invalid result page size'; end if;
 if role_name is null or role_name='donor' or not(select enabled from competition_v2_private.config where singleton) then return jsonb_build_object('rows','[]'::jsonb,'result_version',null,'next_after',null); end if;
 select c.result_version,r.show_rank_to_guardian into v,reveal_rank from competition_v2_private.contests c join competition_v2_private.rules r on r.contest_id=c.id and r.version=1 where c.id=p_contest;
 with visible as not materialized (
  select a.student_key,a.name_snapshot,a.points,a.counted,a.effective,a.recorded,a.eligible,a.streak,a.rank,a.winner,
   case when role_name in ('guardian','student') and not reveal_rank then 0 else a.rank end sort_rank
  from competition_v2_private.results a join competition_v2_private.participants p on p.contest_id=a.contest_id and p.student_key=a.student_key
  where a.contest_id=p_contest and a.version=v
  and (competition_v2_private.owner()
   or (role_name in ('admin','teacher','supervisor') and p.student_id is not null and exists(select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and competition_v2_private.scope_allowed(s.halaqa_id) and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
   or (role_name in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid())))))
 ), anchor as (select sort_rank,student_key from visible where student_key=p_after_student),
 candidates as (
  select a.* from visible a where p_after_student is null or exists(select 1 from anchor k where
   (k.sort_rank is not null and (a.sort_rank is null or a.sort_rank>k.sort_rank))
   or (a.sort_rank is not distinct from k.sort_rank and a.student_key>k.student_key))
  order by a.sort_rank nulls last,a.student_key limit p_limit+1
 ), page as (select * from candidates order by sort_rank nulls last,student_key limit p_limit)
 select jsonb_build_object('rows',coalesce((select jsonb_agg(case when role_name in ('guardian','student') and not reveal_rank then to_jsonb(page)-'rank'-'sort_rank' else to_jsonb(page)-'sort_rank' end order by sort_rank nulls last,student_key) from page),'[]'::jsonb),
 'result_version',case when exists(select 1 from page) then v else null end,
 'next_after',case when (select count(*) from candidates)>p_limit then (select student_key from page order by sort_rank desc nulls first,student_key desc limit 1) else null end) into response;
 return response;
end $$;
revoke all on all functions in schema competition_v2_private from public,anon,authenticated;
revoke all on function public.contest_v2_begin_review(uuid,uuid,text),public.contest_v2_signoff(uuid,uuid,int),public.contest_v2_finalize(uuid,uuid,int),public.contest_v2_reopen(uuid,uuid,text),public.contest_v2_results(uuid,uuid,int) from public,anon,authenticated;
grant execute on function public.contest_v2_begin_review(uuid,uuid,text),public.contest_v2_signoff(uuid,uuid,int),public.contest_v2_finalize(uuid,uuid,int),public.contest_v2_reopen(uuid,uuid,text),public.contest_v2_results(uuid,uuid,int) to authenticated;

-- Single-participant projection: live dates for staff, immutable published snapshot for guardians.
create function public.contest_v2_progress(p_contest uuid,p_student uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; p competition_v2_private.participants%rowtype;
 role_name text:=competition_v2_private.actor_role(); published boolean; review_no int; through_day date; response jsonb; final_row competition_v2_private.results%rowtype;
begin
 if role_name is null or role_name='donor' or not(select enabled from competition_v2_private.config where singleton) then return '{"available":false}'::jsonb; end if;
 select * into c from competition_v2_private.contests where id=p_contest;
 if not found or c.approval_status<>'approved' or c.run_status='cancelled' then return '{"available":false}'::jsonb; end if;
 select * into p from competition_v2_private.participants where contest_id=p_contest and student_key=p_student;
 if not found or not (
  competition_v2_private.owner()
  or (role_name in ('admin','teacher','supervisor') and p.student_id is not null and exists(
    select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and competition_v2_private.scope_allowed(s.halaqa_id) and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
  or (role_name in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and
    (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid()))))
 ) then return '{"available":false}'::jsonb; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 published:=c.result_version>0 and (c.run_status in ('finalized','archived') or role_name in ('guardian','student'));
 if published then
  select review_version into strict review_no from competition_v2_private.result_versions where contest_id=p_contest and version=c.result_version;
  select * into strict final_row from competition_v2_private.results where contest_id=p_contest and version=c.result_version and student_key=p_student;
  through_day:=r.ends_on;
 else
  through_day:=least((now() at time zone r.timezone)::date,r.ends_on);
 end if;
 with source_rows as (
  select z.day,z.prayer,z.status from competition_v2_private.review_rows z where published and z.contest_id=p_contest and z.version=review_no and z.student_key=p_student
  union all
  select q.day,q.prayer,q.status from competition_v2_private.opportunities(p_contest,p_student) q where not published and q.day<=through_day
 ), totals as (
  select count(*) filter(where status='qualified')::int points,
   count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom'))::int counted,
   count(*) filter(where status<>'suspended')::int effective,
   count(*) filter(where status not in ('suspended','not_enrolled'))::int enrolled,
   count(*) filter(where status not in ('suspended','not_enrolled','unrecorded'))::int recorded,
   count(*) filter(where status='unrecorded')::int unrecorded
  from source_rows
 ), daily as (
  select day,count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom')) required,
   count(*) filter(where status='qualified') points from source_rows group by day
 ), runs as (
  select points=required as complete,sum(case when points=required then 0 else 1 end) over(order by day) grp from daily where required>0
 ), streaks as (
  select count(*)::int n from runs where complete group by grp
 ), scored as (
  select t.*, (counted>0 and (r.min_rate is null or points::bigint*100>=r.min_rate::bigint*counted)
   and (r.min_coverage is null or (effective>0 and counted::bigint*100>=r.min_coverage::bigint*effective))) eligible
  from totals t
 )
 select jsonb_build_object('available',true,'mode',case when published then 'published' else 'live' end,
  'result_version',case when published then c.result_version else null end,'through',through_day,
  'score',jsonb_build_object('points',points,'counted',counted,'effective',effective,'enrolled',enrolled,'recorded',recorded,'unrecorded',unrecorded,
   'rate',case when counted>0 then jsonb_build_object('numerator',points,'denominator',counted) else null end,
   'coverage',case when effective>0 then jsonb_build_object('numerator',counted,'denominator',effective) else null end,
   'completeness',case when enrolled>0 then jsonb_build_object('numerator',recorded,'denominator',enrolled) else null end,
   'eligible',eligible,'complete',unrecorded=0,'ready',eligible and unrecorded=0,'streak',coalesce((select max(n) from streaks),0))
   || case when published then jsonb_build_object('winner',final_row.winner) else '{}'::jsonb end
   || case when published and (role_name not in ('guardian','student') or r.show_rank_to_guardian) then jsonb_build_object('rank',final_row.rank) else '{}'::jsonb end,
  'calendar',coalesce((select jsonb_agg(jsonb_build_object('day',z.day,'prayer',z.prayer,'status',z.status) order by z.day,array_position(r.prayers,z.prayer))
    from source_rows z where z.day>=p.joined_on and (p.left_on is null or z.day<=p.left_on)),'[]'::jsonb))
 into response from scored;
 return response;
end $$;
revoke all on function public.contest_v2_progress(uuid,uuid) from public,anon,authenticated;
grant execute on function public.contest_v2_progress(uuid,uuid) to authenticated;

-- lifecycle
create function public.contest_v2_participation(p_op uuid,p_contest uuid,p_students uuid[],p_action text,p_reason text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; scope_ids uuid[]; ids uuid[]; changed int; effective_day date; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_action is null or p_action not in ('enroll','withdraw') or p_reason is null or char_length(btrim(p_reason)) not between 3 and 500
 or cardinality(p_students) is null or cardinality(p_students) not between 1 and 1000 or array_position(p_students,null) is not null then
  raise exception using errcode='22023',message='Invalid participant change';
 end if;
 payload:=jsonb_build_object('action','participation','contest',p_contest,'students',p_students,'change',p_action,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or c.run_status not in ('upcoming','active','paused') then raise exception using errcode='22023',message='Participant roster is locked'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 today:=(now() at time zone r.timezone)::date;
 if today>r.ends_on then raise exception using errcode='22023',message='Contest window has ended'; end if;
 ids:=array(select distinct x from unnest(p_students) x order by x);
 if p_action='enroll' then
  if today>r.starts_on and (r.late_join_until is null or today>r.late_join_until) then raise exception using errcode='22023',message='Late enrollment window closed'; end if;
  select array_agg(s.halaqa_id) into scope_ids from competition_v2_private.scopes s
   where s.contest_id=p_contest and s.halaqa_id in (select competition_v2_private.live_halaqas());
  if scope_ids is null or exists(select 1 from unnest(ids) x where not exists(select 1 from competition_v2_private.eligible_students(scope_ids) e where e=x)) then
   raise exception using errcode='42501',message='Participant outside current scope';
  end if;
  if exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=any(ids) and p.left_on is not null) then
   raise exception using errcode='22023',message='Withdrawn participant cannot be silently reenrolled';
  end if;
  -- The contest row lock serializes enrollment; include historical/withdrawn identities in the cap.
  if (select count(*) from competition_v2_private.participants p where p.contest_id=p_contest)
   + (select count(*) from unnest(ids) u(id) where not exists(
      select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=u.id))>10000 then
   raise exception using errcode='22023',message='Participant limit exceeded';
  end if;
  effective_day:=greatest(today,r.starts_on);
  insert into competition_v2_private.participants(contest_id,student_key,student_id,name_snapshot,joined_on)
  select p_contest,s.id,s.id,s.full_name,effective_day from public.students s where s.id=any(ids)
  on conflict(contest_id,student_key) do nothing;
  get diagnostics changed=row_count;
  response:=jsonb_build_object('status','enrolled','changed',changed,'joined_on',effective_day);
 else
  if today<r.starts_on then raise exception using errcode='22023',message='Withdrawal is only available from the start date'; end if;
  if exists(select 1 from unnest(ids) x where not exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=x and p.joined_on<=today)) then
   raise exception using errcode='22023',message='Student is not an enrolled participant';
  end if;
  update competition_v2_private.participants set left_on=today where contest_id=p_contest and student_key=any(ids) and left_on is null;
  get diagnostics changed=row_count;
  response:=jsonb_build_object('status','withdrawn','changed',changed,'left_on',today);
 end if;
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'participation',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_suspend(p_op uuid,p_contest uuid,p_day date,p_prayers text[],p_active boolean,p_reason text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; changed int; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_day is null or p_active is null or p_reason is null or char_length(btrim(p_reason)) not between 3 and 500
 or cardinality(p_prayers) is null or cardinality(p_prayers) not between 1 and 5 or array_position(p_prayers,null) is not null then raise exception using errcode='22023',message='Invalid suspension'; end if;
 payload:=jsonb_build_object('action','suspend','contest',p_contest,'day',p_day,'prayers',p_prayers,'active',p_active,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' or c.run_status not in ('upcoming','active','paused','in_review') then raise exception using errcode='22023',message='Contest is locked'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 if p_day not between r.starts_on and r.ends_on or not(p_prayers<@r.prayers) then raise exception using errcode='22023',message='Suspension outside rule opportunities'; end if;
 if p_active then
  insert into competition_v2_private.suspended_prayers(contest_id,day,prayer)
  select p_contest,p_day,x from unnest(p_prayers) x on conflict do nothing;
 else
  delete from competition_v2_private.suspended_prayers where contest_id=p_contest and day=p_day and prayer=any(p_prayers);
 end if;
 get diagnostics changed=row_count;
 if c.run_status='in_review' and changed>0 then update competition_v2_private.contests set review_dirty=true where id=p_contest; end if;
 response:=jsonb_build_object('status',case when p_active then 'suspended' else 'resumed' end,'changed',changed);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'suspend',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
create function public.contest_v2_transition(p_op uuid,p_contest uuid,p_action text,p_reason text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; today date; next_status text; payload jsonb; response jsonb;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not (select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Owner required'; end if;
 if p_action is null or p_action not in ('pause','resume','archive','cancel') or p_reason is null or char_length(btrim(p_reason)) not between 3 and 500 then raise exception using errcode='22023',message='Invalid state change'; end if;
 payload:=jsonb_build_object('action','transition','contest',p_contest,'transition',p_action,'reason',p_reason);
 response:=competition_v2_private.replay(p_op,payload); if response is not null then return response; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.approval_status<>'approved' then raise exception using errcode='22023',message='Contest not approved'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 today:=(now() at time zone r.timezone)::date;
 next_status:=case
 when p_action='pause' and c.run_status in ('active','upcoming') and today between r.starts_on and r.ends_on then 'paused'
 when p_action='resume' and c.run_status='paused' and today<=r.ends_on then case when today<r.starts_on then 'upcoming' else 'active' end
 when p_action='archive' and c.run_status='finalized' and c.result_version>0 then 'archived'
 when p_action='cancel' and c.run_status in ('upcoming','active','paused','in_review') and c.result_version=0 then 'cancelled' end;
 if next_status is null then raise exception using errcode='22023',message='Invalid transition'; end if;
 update competition_v2_private.contests set run_status=next_status where id=p_contest;
 response:=jsonb_build_object('run_status',next_status);
 insert into competition_v2_private.recording_audit(contest_id,actor_key,action,details) values(p_contest,auth.uid(),'transition',jsonb_build_object('input',payload,'result',response));
 insert into competition_v2_private.receipts values(auth.uid(),p_op,payload,response);
 return response;
end $$;
revoke all on function public.contest_v2_participation(uuid,uuid,uuid[],text,text),public.contest_v2_suspend(uuid,uuid,date,text[],boolean,text),public.contest_v2_transition(uuid,uuid,text,text) from public,anon,authenticated;
grant execute on function public.contest_v2_participation(uuid,uuid,uuid[],text,text),public.contest_v2_suspend(uuid,uuid,date,text[],boolean,text),public.contest_v2_transition(uuid,uuid,text,text) to authenticated;


-- Private delta journal candidate; initial sync must still read a permission-scoped snapshot.
-- Only keys and transaction visibility are recorded. No public RPC is provided at this layer.
create table competition_v2_private.change_journal(
 id bigint generated always as identity primary key,
 txid xid8 not null default pg_current_xact_id(),
 recorded_at timestamptz not null default clock_timestamp(),
 change_kind text not null check(change_kind in ('fact','override','suspension','scope_reset')),
 contest_id uuid,
 student_key uuid,
 day date,
 prayer text check(prayer in ('fajr','dhuhr','asr','maghrib','isha')),
 operation text not null check(operation in ('INSERT','UPDATE','DELETE')),
 check((change_kind='scope_reset' and contest_id is not null and student_key is null and day is null and prayer is null)
 or (day is not null and prayer is not null and (
 (change_kind='fact' and contest_id is null and student_key is not null)
 or (change_kind='override' and contest_id is not null and student_key is not null)
 or (change_kind='suspension' and contest_id is not null and student_key is null))))
);
create index on competition_v2_private.change_journal(txid,id);
create index on competition_v2_private.change_journal(recorded_at,id);
create table competition_v2_private.journal_retention(
 singleton boolean primary key check(singleton), pruned_max_xid xid8, last_pruned_at timestamptz
);
insert into competition_v2_private.journal_retention(singleton) values(true);
alter table competition_v2_private.journal_retention enable row level security;
-- A cursor which might have missed a deleted event must resnapshot, not silently advance.
create function competition_v2_private.prune_change_journal() returns integer
language plpgsql security definer set search_path='' as $$
declare cutoff timestamptz:=clock_timestamp()-interval '45 days';
 n integer; max_deleted xid8;
begin
 if not coalesce((select enabled from competition_v2_private.config where singleton),false) then return 0; end if;
 if not pg_try_advisory_xact_lock(29139,102) then return 0; end if;
 with candidates as (
  select j.id from competition_v2_private.change_journal j where j.recorded_at<cutoff
  order by j.recorded_at,j.id limit 5000 for update skip locked
 ), removed as (
  delete from competition_v2_private.change_journal j using candidates c where j.id=c.id returning j.txid
 ) select count(*)::integer,(select r.txid from removed r order by r.txid desc limit 1) into n,max_deleted from removed;
 if n>0 then
  update competition_v2_private.journal_retention set pruned_max_xid=
   case when pruned_max_xid is null or pruned_max_xid<max_deleted then max_deleted else pruned_max_xid end,
   last_pruned_at=clock_timestamp() where singleton;
 end if;
 return n;
end $$;
alter table competition_v2_private.change_journal enable row level security;
revoke all on competition_v2_private.change_journal from public,anon,authenticated;
revoke all on sequence competition_v2_private.change_journal_id_seq from public,anon,authenticated;

create function competition_v2_private.log_prayer_change() returns trigger
language plpgsql set search_path='' as $$
declare k text; before_key jsonb; after_key jsonb;
begin
 k:=case tg_table_name when 'prayer_facts' then 'fact' when 'prayer_overrides' then 'override' when 'suspended_prayers' then 'suspension' end;
 if k is null then raise exception 'Unexpected competition journal source'; end if;
 if tg_op<>'INSERT' then
  before_key:=jsonb_build_array(to_jsonb(old)->>'contest_id',to_jsonb(old)->>'student_key',old.day,old.prayer);
 end if;
 if tg_op<>'DELETE' then
  after_key:=jsonb_build_array(to_jsonb(new)->>'contest_id',to_jsonb(new)->>'student_key',new.day,new.prayer);
 end if;
 if tg_op='UPDATE' and new is not distinct from old then return null; end if;
 if tg_op='DELETE' or (tg_op='UPDATE' and before_key is distinct from after_key) then
  insert into competition_v2_private.change_journal(change_kind,contest_id,student_key,day,prayer,operation)
  values(k,(before_key->>0)::uuid,(before_key->>1)::uuid,(before_key->>2)::date,before_key->>3,'DELETE');
 end if;
 if tg_op<>'DELETE' then
  insert into competition_v2_private.change_journal(change_kind,contest_id,student_key,day,prayer,operation)
  values(k,(after_key->>0)::uuid,(after_key->>1)::uuid,(after_key->>2)::date,after_key->>3,
   case when tg_op='UPDATE' and before_key is distinct from after_key then 'INSERT' else tg_op end);
 end if;
 return null;
end $$;
create trigger competition_v2_fact_journal after insert or update or delete on competition_v2_private.prayer_facts
for each row execute function competition_v2_private.log_prayer_change();
create trigger competition_v2_override_journal after insert or update or delete on competition_v2_private.prayer_overrides
for each row execute function competition_v2_private.log_prayer_change();
create trigger competition_v2_suspension_journal after insert or update or delete on competition_v2_private.suspended_prayers
for each row execute function competition_v2_private.log_prayer_change();

-- A scope change invalidates that contest's cached window, not other product datasets.
-- Current permissions in external tables must still be revalidated by the eventual RPC.
create function competition_v2_private.log_scope_change() returns trigger
language plpgsql set search_path='' as $$
declare old_c uuid; new_c uuid; old_row jsonb; new_row jsonb; id_field text;
begin
 id_field:=case when tg_table_name='contests' then 'id' else 'contest_id' end;
 if tg_op<>'INSERT' then old_row:=to_jsonb(old);old_c:=(old_row->>id_field)::uuid; end if;
 if tg_op<>'DELETE' then new_row:=to_jsonb(new);new_c:=(new_row->>id_field)::uuid; end if;
 if tg_op='UPDATE' then
  if old_row is not distinct from new_row then return null; end if;
  if tg_table_name='contests' and old_c is not distinct from new_c
  and (old_row->'approval_status',old_row->'run_status',old_row->'result_version') is not distinct from
      (new_row->'approval_status',new_row->'run_status',new_row->'result_version') then return null; end if;
 end if;
 if old_c is not null and old_c is distinct from new_c then
  insert into competition_v2_private.change_journal(change_kind,contest_id,operation) values('scope_reset',old_c,'DELETE');
 end if;
 if new_c is not null then
  insert into competition_v2_private.change_journal(change_kind,contest_id,operation) values('scope_reset',new_c,tg_op);
 end if;
 return null;
end $$;
do $$ declare t text; begin
 foreach t in array array['contests','rules','scopes','participants','recorders'] loop
  execute format('create trigger competition_v2_scope_journal after insert or update or delete on competition_v2_private.%I for each row execute function competition_v2_private.log_scope_change()',t);
 end loop;
end $$;

-- XID visibility, not allocation order, determines the next window.
create function competition_v2_private.changes_between(p_old pg_snapshot,p_new pg_snapshot)
returns table(change_kind text,contest_id uuid,student_key uuid,day date,prayer text,operation text)
language sql stable set search_path='' as $$
 select j.change_kind,j.contest_id,j.student_key,j.day,j.prayer,j.operation
 from competition_v2_private.change_journal j
 where j.txid>=pg_snapshot_xmin(p_old) and j.txid<pg_snapshot_xmax(p_new)
 and not pg_visible_in_snapshot(j.txid,p_old) and pg_visible_in_snapshot(j.txid,p_new)
 order by j.id
$$;
revoke all on function competition_v2_private.log_prayer_change(),competition_v2_private.log_scope_change(),
competition_v2_private.changes_between(pg_snapshot,pg_snapshot) from public,anon,authenticated;


-- Fixture-only cursor key, isolated from the existing recitation sync protocol.
-- Staff-only rc_internal.mobile_seal is not usable for guardian competition cursors.
-- pgcrypto is checked in the preflight; do not relocate existing extensions.
create table competition_v2_private.delta_config(singleton boolean primary key check(singleton),secret text not null);
insert into competition_v2_private.delta_config values(true,encode(extensions.gen_random_bytes(32),'hex'));
alter table competition_v2_private.delta_config enable row level security;
revoke all on competition_v2_private.delta_config from public,anon,authenticated;

create function competition_v2_private.delta_seal(p_state jsonb) returns text
language plpgsql stable set search_path='' as $$
declare k text; token text;
begin
 if p_state->>'owner' is distinct from auth.uid()::text or octet_length(p_state::text)>2700 then return null; end if;
 select secret into strict k from competition_v2_private.delta_config where singleton;
 token:=replace(encode(extensions.pgp_sym_encrypt(p_state::text,k,'cipher-algo=aes256,compress-algo=0'),'base64'),E'\n','');
 if length(token)>4096 then return null; end if;
 return token;
end $$;
create function competition_v2_private.delta_open(p_token text) returns jsonb
language plpgsql stable set search_path='' as $$
declare k text; state jsonb;
begin
 if p_token is null or length(p_token)>4096 then return null; end if;
 select secret into strict k from competition_v2_private.delta_config where singleton;
 begin
  state:=extensions.pgp_sym_decrypt(decode(p_token,'base64'),k)::jsonb;
 exception when others then return null;
 end;
 if state->>'owner' is distinct from auth.uid()::text or state->>'protocol' is distinct from 'contest_daily_1' then return null; end if;
 return state;
end $$;
revoke all on function competition_v2_private.delta_seal(jsonb),competition_v2_private.delta_open(text) from public,anon,authenticated;

-- Bounded per-contest, per-day projection. A visibility change resets only this dataset.
-- Cursor expires after 30 days; preserve receipts and journal until retention is separately verified.
create function public.contest_v2_delta(p_contest uuid,p_day date,p_cursor text default null,p_limit integer default 100)
returns jsonb language plpgsql stable security definer set search_path='' as $$
declare
 role_name text:=competition_v2_private.actor_role();
 visible_ids uuid[]; scope_hash text; total int; issued bigint; cursor_issued bigint; pruned_max xid8;
 current_snap pg_snapshot:=pg_current_snapshot(); target_snap pg_snapshot; old_snap pg_snapshot;
 state jsonb; phase text; last_id uuid; ids uuid[]; page_ids uuid[];
 more boolean; rows_json jsonb; token text;
 fallback constant jsonb:='{"fallback_required":true,"purge_cached":true}'::jsonb;
begin
 if p_limit is null or p_limit not between 1 and 200 or p_contest is null or p_day is null then
  raise exception using errcode='22023',message='Invalid competition delta request'; end if;
 if role_name is null or role_name='donor' or not coalesce((select enabled from competition_v2_private.config where singleton),false)
 or length(current_snap::text)>850 then return fallback; end if;
 issued:=extract(epoch from now())::bigint;
 cursor_issued:=issued;
 select pruned_max_xid into strict pruned_max from competition_v2_private.journal_retention where singleton;
 -- Only access keys/masks, not the fact/override payloads, enter the scope fingerprint.
 select coalesce(array_agg(v.student_key order by v.student_key),'{}'::uuid[]),
 encode(extensions.digest(role_name||':'||coalesce(string_agg(v.student_key::text||':'||v.mask,';' order by v.student_key),''),'sha256'),'hex')
 into visible_ids,scope_hash
 from (select a.student_key,string_agg(a.prayer||':'||a.staff::text||':'||a.can_override::text,',' order by a.ord) mask
 from competition_v2_private.daily_access(p_contest,p_day,null) a group by a.student_key) v;
 total:=cardinality(visible_ids);
 if total>10000 then return fallback; end if;
 target_snap:=current_snap;
 if p_cursor is null then
  phase:='snapshot';
 else
  state:=competition_v2_private.delta_open(p_cursor);
  if state is null or state->>'contest' is distinct from p_contest::text or state->>'day' is distinct from p_day::text
   or state->>'scope' is distinct from scope_hash or (state->>'count')::int is distinct from total
   or not(state ? 'issued') or (state->>'issued')::bigint<issued-2592000 then return fallback; end if;
  phase:=state->>'phase';
  if phase='ready' then
   old_snap:=(state->>'snapshot')::pg_snapshot;
   phase:='delta';
  elsif phase in ('snapshot','delta') then
   cursor_issued:=(state->>'issued')::bigint;
   target_snap:=(state->>'snapshot')::pg_snapshot;
   last_id:=(state->>'last')::uuid;
   if target_snap is null or last_id is null then return fallback; end if;
   if pruned_max is not null and pg_snapshot_xmin(target_snap)<=pruned_max then return fallback; end if;
   if phase='delta' then old_snap:=(state->>'old_snapshot')::pg_snapshot; end if;
   -- Across HTTP requests the old MVCC snapshot cannot be reopened. Reject a
   -- partially read window if its authorized projection changed since page 1.
   if exists(select 1 from competition_v2_private.change_journal j
    where j.txid>=pg_snapshot_xmin(target_snap) and j.txid<pg_snapshot_xmax(current_snap)
    and not pg_visible_in_snapshot(j.txid,target_snap) and pg_visible_in_snapshot(j.txid,current_snap)
    and ((j.change_kind='scope_reset' and j.contest_id=p_contest)
     or (j.day=p_day and ((j.change_kind='suspension' and j.contest_id=p_contest)
      or (j.student_key=any(visible_ids) and (j.change_kind='fact' or (j.change_kind='override' and j.contest_id=p_contest)))))))
   then return fallback; end if;
  else return fallback;
  end if;
 end if;
 if phase='delta' then
  if old_snap is null or length(old_snap::text)>850 or length(target_snap::text)>850 then return fallback; end if;
  if pruned_max is not null and pg_snapshot_xmin(old_snap)<=pruned_max then return fallback; end if;
  -- Scope-level and whole-prayer changes require a scoped snapshot; ordinary
  -- fact edits/deletions and private overrides send only affected students.
  if exists(select 1 from competition_v2_private.change_journal j
   where j.txid>=pg_snapshot_xmin(old_snap) and j.txid<pg_snapshot_xmax(target_snap)
   and not pg_visible_in_snapshot(j.txid,old_snap) and pg_visible_in_snapshot(j.txid,target_snap)
   and j.contest_id=p_contest and (j.change_kind='scope_reset' or (j.change_kind='suspension' and j.day=p_day)))
  then return fallback; end if;
  select coalesce(array_agg(q.student_key order by q.student_key),'{}'::uuid[]) into ids
  from (select distinct j.student_key from competition_v2_private.change_journal j
   where j.txid>=pg_snapshot_xmin(old_snap) and j.txid<pg_snapshot_xmax(target_snap)
   and not pg_visible_in_snapshot(j.txid,old_snap) and pg_visible_in_snapshot(j.txid,target_snap)
   and j.day=p_day and j.student_key=any(visible_ids)
   and (j.change_kind='fact' or (j.change_kind='override' and j.contest_id=p_contest))
   and (last_id is null or j.student_key>last_id)
   order by j.student_key limit p_limit+1) q;
 else
  select coalesce(array_agg(q.student_key order by q.student_key),'{}'::uuid[]) into ids
  from (select v as student_key from unnest(visible_ids) v
   where last_id is null or v>last_id order by v limit p_limit+1) q;
 end if;
 more:=cardinality(ids)>p_limit;
 page_ids:=ids[1:p_limit];
 select coalesce(jsonb_agg(jsonb_build_object('id',q.student_key,'version',md5(q.payload::text),'row',q.payload) order by q.student_key),'[]'::jsonb)
 into rows_json
 from (select p.student_key,jsonb_build_object('id',p.student_key,'student_id',p.student_key,'rows',jsonb_agg(p.row_data order by p.ord)) payload
 from competition_v2_private.daily_projection(p_contest,p_day,page_ids) p group by p.student_key) q;
 if jsonb_array_length(rows_json)<>cardinality(page_ids) then return fallback; end if;
 token:=competition_v2_private.delta_seal(jsonb_build_object('protocol','contest_daily_1','owner',auth.uid(),'contest',p_contest,'day',p_day,
 'scope',scope_hash,'count',total,'issued',case when more then cursor_issued else issued end,'phase',case when more then phase else 'ready' end,
 'snapshot',target_snap::text,'old_snapshot',case when more and phase='delta' then old_snap::text else null end,
 'last',case when more then page_ids[cardinality(page_ids)] else null end));
 if token is null then return fallback; end if;
 return jsonb_build_object('fallback_required',false,'snapshot',phase='snapshot','cursor',token,'has_more',more,
 'count',case when more then null else total end,'upserts',rows_json,'deletes','[]'::jsonb);
end $$;
revoke all on function public.contest_v2_delta(uuid,date,text,integer) from public,anon,authenticated;
grant execute on function public.contest_v2_delta(uuid,date,text,integer) to authenticated;


-- Creation picker: whole expanded scope must be authorized; donors receive counts only.
create function public.contest_v2_setup(p_scope_kind text default null,p_scope_ids uuid[] default null) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare actor text:=competition_v2_private.actor_role(); allowed uuid[]; selected uuid[]; hs jsonb; cs jsonb; ass jsonb; students jsonb:='[]'; n int:=0;
begin
 if actor is null or actor not in ('admin','teacher','supervisor','donor') or not (select enabled from competition_v2_private.config where singleton) then
 return jsonb_build_object('halaqas','[]'::jsonb,'centers','[]'::jsonb,'associations','[]'::jsonb,'students','[]'::jsonb,'participant_count',0,'can_create',false); end if;
 select coalesce(array_agg(h),'{}') into allowed from competition_v2_private.live_halaqas() h where competition_v2_private.scope_allowed(h);
 select coalesce(jsonb_agg(jsonb_build_object('id',h.id,'name',h.name) order by h.name,h.id),'[]') into hs from public.halaqas h where h.id=any(allowed);
 select coalesce(jsonb_agg(jsonb_build_object('id',c.id,'name',c.name) order by c.name,c.id),'[]') into cs from public.centers c
 where exists(select 1 from public.halaqas h where h.center_id=c.id and h.id=any(allowed)) and not exists(
 select 1 from public.halaqas h where h.center_id=c.id and h.id in (select competition_v2_private.live_halaqas()) and not(h.id=any(allowed)));
 select coalesce(jsonb_agg(jsonb_build_object('id',a.id,'name',a.name) order by a.name,a.id),'[]') into ass from public.associations a
 where exists(select 1 from public.halaqas h where h.association_id=a.id and h.id=any(allowed)) and not exists(
 select 1 from public.halaqas h where h.association_id=a.id and h.id in (select competition_v2_private.live_halaqas()) and not(h.id=any(allowed)));
 if p_scope_kind is not null or p_scope_ids is not null then
  if p_scope_kind is null or p_scope_kind not in ('halaqa','multiple_halaqas','center','association') or coalesce(cardinality(p_scope_ids),0) not between 1 and 500
  or array_position(p_scope_ids,null) is not null or (select count(distinct x) from unnest(p_scope_ids) x)<>cardinality(p_scope_ids)
  or (p_scope_kind<>'multiple_halaqas' and cardinality(p_scope_ids)<>1) then raise exception using errcode='22023',message='Invalid picker scope'; end if;
  select array_agg(h.id) into selected from public.halaqas h where h.id in (select competition_v2_private.live_halaqas())
    and case p_scope_kind when 'center' then h.center_id=any(p_scope_ids) when 'association' then h.association_id=any(p_scope_ids) else h.id=any(p_scope_ids) end;
  if selected is null or not(selected<@allowed) or (p_scope_kind in ('halaqa','multiple_halaqas') and cardinality(selected)<>cardinality(p_scope_ids)) then raise exception using errcode='42501',message='Picker scope denied'; end if;
  select count(*) into n from competition_v2_private.eligible_students(selected);
  if n>10000 then raise exception using errcode='22023',message='Participant limit exceeded'; end if;
  if actor<>'donor' then
    select coalesce(jsonb_agg(jsonb_build_object('id',s.id,'name',s.full_name) order by s.full_name,s.id),'[]') into students from public.students s where s.id in (select competition_v2_private.eligible_students(selected));
  end if;
 end if;
 return jsonb_build_object('halaqas',hs,'centers',cs,'associations',ass,'students',students,'participant_count',n,'can_create',true,'all_only',actor='donor');
end $$;

create function public.contest_v2_corrections(p_contest uuid,p_after uuid default null,p_limit int default 100) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; d date; rows jsonb; next_key uuid;
begin
 if p_limit is null or p_limit not between 1 and 200 then raise exception using errcode='22023',message='Invalid page size'; end if;
 select * into c from competition_v2_private.contests where id=p_contest;
 if not found or c.run_status not in ('active','paused','in_review') then return jsonb_build_object('rows','[]'::jsonb,'next_after',null); end if;
 select (now() at time zone timezone)::date into d from competition_v2_private.rules where contest_id=p_contest and version=1;
 with visible as (
  select q.id,p.name_snapshot,q.student_key,q.day,q.prayer,q.kind,q.proposed_status,q.mosque,q.reason,q.observed_revision,
   competition_v2_private.current_revision(q.contest_id,q.student_key,q.day,q.prayer,q.kind) as current_revision,
   (c.run_status='active' or (c.run_status='in_review' and competition_v2_private.owner())) as can_decide
  from competition_v2_private.corrections q join competition_v2_private.participants p using(contest_id,student_key)
  where q.contest_id=p_contest and q.state='pending' and (p_after is null or q.id>p_after)
   and competition_v2_private.can_record(q.contest_id,q.student_key,q.day,q.prayer,d,true)
  order by q.id limit p_limit+1
 ), page as (select * from visible order by id limit p_limit)
 select coalesce(jsonb_agg(to_jsonb(page) order by id),'[]'),case when (select count(*) from visible)>p_limit then (select id from page order by id desc limit 1) end
 into rows,next_key from page;
 return jsonb_build_object('rows',rows,'next_after',next_key);
end $$;
revoke all on function public.contest_v2_setup(text,uuid[]),public.contest_v2_corrections(uuid,uuid,int) from public,anon,authenticated;
grant execute on function public.contest_v2_setup(text,uuid[]),public.contest_v2_corrections(uuid,uuid,int) to authenticated;


create function public.contest_v2_manage(p_contest uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; ids uuid[]; available jsonb; participants jsonb; scopes jsonb; recorders jsonb; staff jsonb;
begin
 if not competition_v2_private.owner() or not(select enabled from competition_v2_private.config where singleton) then return jsonb_build_object('available',false); end if;
 select * into c from competition_v2_private.contests where id=p_contest;
 if not found then return jsonb_build_object('available',false); end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 select coalesce(array_agg(s.halaqa_id) filter(where s.halaqa_id in(select competition_v2_private.live_halaqas())),'{}'),
  coalesce(jsonb_agg(jsonb_build_object('id',s.halaqa_id,'name',s.name_snapshot) order by s.name_snapshot),'[]')
 into ids,scopes from competition_v2_private.scopes s where s.contest_id=p_contest;
 select coalesce(jsonb_agg(jsonb_build_object('id',p.student_key,'name',p.name_snapshot,'joined_on',p.joined_on,'left_on',p.left_on,'live',p.student_id is not null) order by p.name_snapshot,p.student_key),'[]')
 into participants from competition_v2_private.participants p where p.contest_id=p_contest;
 select coalesce(jsonb_agg(jsonb_build_object('id',s.id,'name',s.full_name) order by s.full_name,s.id),'[]') into available
 from public.students s where s.id in(select competition_v2_private.eligible_students(ids))
 and not exists(select 1 from competition_v2_private.participants p where p.contest_id=p_contest and p.student_key=s.id);
 select coalesce(jsonb_agg(jsonb_build_object('actor_id',a.actor_key,'name',coalesce(p.full_name,'حساب محذوف'),'halaqa_id',a.halaqa_key,'prayers',a.prayers,'from',a.valid_from,'until',a.valid_until,'active',a.active) order by p.full_name,a.actor_key,a.halaqa_key),'[]')
 into recorders from competition_v2_private.recorders a left join public.profiles p on p.id=a.actor_id where a.contest_id=p_contest;
 select coalesce(jsonb_agg(jsonb_build_object('id',p.id,'name',p.full_name) order by p.full_name,p.id),'[]') into staff
 from public.profiles p where p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('teacher','supervisor','admin');
 return jsonb_build_object('available',true,'scopes',scopes,'participants',participants,'eligible',available,'recorders',recorders,'staff',staff,
  'starts_on',r.starts_on,'ends_on',r.ends_on,'prayers',r.prayers,'late_join_until',r.late_join_until,'run_status',c.run_status,'server_day',(now() at time zone r.timezone)::date);
end $$;

-- A requester may resolve their own durable receipt without redisclosing student data.
create function public.contest_v2_correction_receipts(p_ids uuid[]) returns jsonb
language plpgsql stable security definer set search_path='' as $$
begin
 if coalesce(cardinality(p_ids),0) not between 1 and 100 then raise exception using errcode='22023',message='Invalid receipt page size'; end if;
 if competition_v2_private.actor_role() is null or not(select enabled from competition_v2_private.config where singleton) then return '[]'::jsonb; end if;
 return coalesce((select jsonb_agg(jsonb_build_object('id',q.id,'state',q.state) order by q.id)
 from competition_v2_private.corrections q where q.id=any(p_ids) and q.requester_key=auth.uid()),'[]'::jsonb);
end $$;
revoke all on function public.contest_v2_manage(uuid),public.contest_v2_correction_receipts(uuid[]) from public,anon,authenticated;
grant execute on function public.contest_v2_manage(uuid),public.contest_v2_correction_receipts(uuid[]) to authenticated;


-- RC24 is still the only certificate engine. This link binds an official document to a frozen result.
create table competition_v2_private.certificate_links(
 contest_id uuid not null, result_version int not null, student_key uuid not null,
 kind text not null check(kind in ('rank','achievement')), certificate_id uuid unique references public.certificates(id) on delete set null deferrable initially deferred,
 halaqa_key uuid not null,
 foreign key(contest_id,student_key,halaqa_key) references competition_v2_private.participant_scope_snapshots(contest_id,student_key,halaqa_key),
 primary key(contest_id,result_version,student_key,kind),
 foreign key(contest_id,result_version,student_key) references competition_v2_private.results(contest_id,version,student_key)
);
alter table competition_v2_private.certificate_links enable row level security;
revoke all on competition_v2_private.certificate_links from public,anon,authenticated;


-- Candidate for the existing RC12.1 guard's additional narrow award exception.
-- The real production guard is NOT replaced by this fixture.
create function competition_v2_private.certificate_scope_authorized(p_id uuid,p_student uuid,p_halaqa uuid,p_type text,p_series text) returns boolean
language sql stable set search_path='' as $$
 select p_type='achievement' and exists(
 select 1 from competition_v2_private.certificate_links l
 join competition_v2_private.results z on z.contest_id=l.contest_id and z.version=l.result_version and z.student_key=l.student_key
 join competition_v2_private.participants p on p.contest_id=l.contest_id and p.student_key=l.student_key
 join competition_v2_private.scopes s on s.contest_id=l.contest_id and s.halaqa_key=l.halaqa_key
 join competition_v2_private.rules r on r.contest_id=l.contest_id and r.version=1
 where l.certificate_id=p_id and p.student_id=p_student and s.halaqa_id=p_halaqa
 and ((l.kind='rank' and p_series='rank' and z.winner) or (l.kind='achievement' and p_series='general' and r.achievement_certificates and z.eligible and z.points>0)))
$$;
CREATE OR REPLACE FUNCTION public.rc121_certificate_scope_guard()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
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
  or (new.source_plan_id is null and new.source_phase_id is null and competition_v2_private.certificate_scope_authorized(new.id,new.student_id,new.halaqa_id,new.certificate_type,new.series_key))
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
end $function$;
revoke all on function competition_v2_private.certificate_scope_authorized(uuid,uuid,uuid,text,text) from public,anon,authenticated;

create function competition_v2_private.certificate_payload(p_id uuid) returns jsonb
language sql stable set search_path='' as $$
 select jsonb_build_object('available',true,'record',to_jsonb(c),'revision',to_jsonb(r))
 from public.certificates c join public.certificate_revisions r on r.id=c.current_revision_id and r.certificate_id=c.id
 where c.id=p_id and c.status='issued'
$$;

create function public.contest_v2_issue_certificate(p_contest uuid,p_student uuid,p_version int,p_kind text default 'rank') returns jsonb
language plpgsql security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype; res competition_v2_private.results%rowtype; p competition_v2_private.participants%rowtype;
 cid uuid; h_id uuid; h_name text; center_name text; cert_title text; series text; details text; snap jsonb; issue_day date;
begin
 perform pg_advisory_xact_lock_shared(29139,100);
 if not competition_v2_private.owner() or not(select enabled from competition_v2_private.config where singleton) then raise exception using errcode='42501',message='Certificate issuance denied'; end if;
 if p_kind is null or p_kind not in ('rank','achievement') then raise exception using errcode='22023',message='Invalid certificate kind'; end if;
 select * into c from competition_v2_private.contests where id=p_contest for update;
 if not found or c.run_status not in ('finalized','archived') or p_version is distinct from c.result_version or p_version<=0 then raise exception using errcode='22023',message='Latest published result required'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 select * into res from competition_v2_private.results where contest_id=p_contest and version=p_version and student_key=p_student;
 if not found or (p_kind='rank' and not res.winner) or (p_kind='achievement' and not(r.achievement_certificates and res.eligible and res.points>0)) then raise exception using errcode='42501',message='Student does not qualify for this certificate'; end if;
 select certificate_id into cid from competition_v2_private.certificate_links where contest_id=p_contest and result_version=p_version and student_key=p_student and kind=p_kind;
 if found then
  snap:=competition_v2_private.certificate_payload(cid);
  if snap is null then raise exception using errcode='55000',message='Existing certificate requires archive review'; end if;
  return snap;
 end if;
 select * into strict p from competition_v2_private.participants where contest_id=p_contest and student_key=p_student;
 -- Keep the original approved/enrolled circle, even when the student's current primary circle changes.
 select sc.halaqa_id,ps.halaqa_name,ps.center_name into h_id,h_name,center_name
 from competition_v2_private.participant_scope_snapshots ps
 join competition_v2_private.scopes sc using(contest_id,halaqa_key)
 join public.students st on st.id=p.student_id
 where ps.contest_id=p_contest and ps.student_key=p_student and sc.halaqa_id is not null
 order by ps.primary_at_join desc,ps.halaqa_key limit 1;
 if not found then raise exception using errcode='55000',message='Historical student or circle was deleted; certificate archive review required'; end if;
 issue_day:=(now() at time zone r.timezone)::date;
 cert_title:=case when p_kind='rank' then 'شهادة تميز في مسابقة' else 'شهادة إنجاز في مسابقة' end;
 series:=case when p_kind='rank' then 'rank' else 'general' end;
 details:=c.name||' — '||r.starts_on||' إلى '||r.ends_on||' — '||res.points||' من '||res.counted
  ||case when p_kind='rank' then ' — المركز '||res.rank else '' end;
 snap:=jsonb_build_object('schema','halaqati_certificate_render_v2','student_id',p.student_id,'student_name',res.name_snapshot,
  'center_name',center_name,'halaqa_name',h_name,'certificate_type','achievement','series_key',series,'title',cert_title,
  'intro','تتشرف إدارة حلقاتي بمنح هذه الشهادة للطالب','achievement',details,'dua','بارك الله في علمه وعمله.',
  'issue_date',issue_day,'official_number','','teacher_name','','supervisor_name','','style','{}'::jsonb,
  'asset_refs',jsonb_build_object('policy','local_only'),'renderer_version','rc24',
  'source',jsonb_build_object('contest_id',p_contest,'result_version',p_version,'kind',p_kind,'halaqa_key',h_id,'starts_on',r.starts_on,'ends_on',r.ends_on,'points',res.points,'counted',res.counted,'rank',case when p_kind='rank' then res.rank end));
 cid:=gen_random_uuid();
 insert into competition_v2_private.certificate_links(contest_id,result_version,student_key,kind,certificate_id,halaqa_key)
 values(p_contest,p_version,p_student,p_kind,cid,h_id);
 insert into public.certificates(id,student_id,halaqa_id,certificate_type,title,issue_date,status,series_key,snapshot,created_by)
 values(cid,p.student_id,h_id,'achievement',cert_title,issue_day,'draft',series,'{}',auth.uid());
 perform public.rc24_issue_certificate(cid,series,issue_day,snap);
 snap:=competition_v2_private.certificate_payload(cid);
 if snap is null then raise exception using errcode='55000',message='RC24 did not issue a certificate'; end if;
 return snap;
end $$;

create function public.contest_v2_certificate(p_contest uuid,p_student uuid,p_kind text default 'rank') returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; p competition_v2_private.participants%rowtype; role_name text:=competition_v2_private.actor_role(); cid uuid;
begin
 if role_name is null or role_name='donor' or not(select enabled from competition_v2_private.config where singleton) then return '{"available":false}'; end if;
 select * into c from competition_v2_private.contests where id=p_contest and result_version>0 and run_status in ('finalized','archived');
 if not found then return '{"available":false}'; end if;
 select * into p from competition_v2_private.participants where contest_id=p_contest and student_key=p_student;
 if not found or not(
  competition_v2_private.owner()
  or (role_name in ('admin','teacher','supervisor') and p.student_id is not null and exists(select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and competition_v2_private.scope_allowed(s.halaqa_id) and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
  or (role_name in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid()))))
 ) then return '{"available":false}'; end if;
 -- A rank document reveals rank even if the list hides it.
 if p_kind='rank' and role_name in ('guardian','student') and not exists(select 1 from competition_v2_private.rules r where r.contest_id=p_contest and r.version=1 and r.show_rank_to_guardian) then return '{"available":false,"reason":"rank_hidden"}'; end if;
 select certificate_id into cid from competition_v2_private.certificate_links where contest_id=p_contest and result_version=c.result_version and student_key=p_student and kind=p_kind;
 return coalesce(competition_v2_private.certificate_payload(cid),'{"available":false}'::jsonb);
end $$;

-- Only generic event notices; no names, prayer facts, scores or rank on a lock screen.
create function competition_v2_private.publish_notice(p_contest uuid,p_event text,p_key text) returns int
language plpgsql set search_path='' as $$
declare c competition_v2_private.contests%rowtype; n int;
begin
 if p_event not in ('approved','results','summary','request') or p_key is null or char_length(p_key)>40 then raise exception using errcode='22023',message='Invalid competition event'; end if;
 if not(select enabled from competition_v2_private.config where singleton) then return 0; end if;
 select * into c from competition_v2_private.contests where id=p_contest;
 if not found or (p_event='request' and c.approval_status<>'pending') or (p_event<>'request' and c.approval_status<>'approved')
 or (p_event='results' and (c.result_version<=0 or p_key<>c.result_version::text)) then return 0; end if;
 with staff as (
  select ht.teacher_id uid from competition_v2_private.scopes sc join public.halaqa_teachers ht on ht.halaqa_id=sc.halaqa_id where sc.contest_id=p_contest and sc.halaqa_id in(select competition_v2_private.live_halaqas())
  union select hs.supervisor_id from competition_v2_private.scopes sc join public.halaqa_supervisors hs on hs.halaqa_id=sc.halaqa_id where sc.contest_id=p_contest and sc.halaqa_id in(select competition_v2_private.live_halaqas())
  union select h.supervisor_id from competition_v2_private.scopes sc join public.halaqas h on h.id=sc.halaqa_id where sc.contest_id=p_contest and h.id in(select competition_v2_private.live_halaqas())
 ), family as (
  select s.user_id uid from competition_v2_private.participants p join public.students s on s.id=p.student_id where p.contest_id=p_contest
  union select g.guardian_id from competition_v2_private.participants p join public.student_guardians g on g.student_id=p.student_id where p.contest_id=p_contest
 ), recipients as (
  select p.id uid from public.profiles p where p_event='request' and p.role::text='admin' and p.is_platform_owner
  union select uid from staff where p_event<>'request'
  union select uid from family where p_event<>'request'
  union select c.creator_id where p_event in ('approved','results')
 )
 insert into public.notifications(recipient_id,sender_id,kind,title,body,source_key,deep_link,data)
 select p.id,null,'system','تحديث في المسابقات',
 case p_event when 'request' then 'يوجد طلب مسابقة بانتظار الاعتماد.' when 'approved' then 'تم اعتماد مسابقة. افتح التطبيق للاطلاع.'
 when 'results' then 'تتوفر نتائج معتمدة. افتح التطبيق للاطلاع.' else 'يتوفر ملخص للمسابقة. افتح التطبيق للاطلاع.' end,
 'contest_v2:'||p_contest||':'||p_event||':'||p_key,'contest:'||p_contest,jsonb_build_object('contest_id',p_contest,'event',p_event)
 from recipients u join public.profiles p on p.id=u.uid where p.active and not p.frozen and p.approval_status='approved'
 on conflict(recipient_id,source_key) do nothing;
 get diagnostics n=row_count;
 return n;
end $$;

create function competition_v2_private.contest_notice_trigger() returns trigger
language plpgsql set search_path='' as $$
begin
 if tg_op='INSERT' then perform competition_v2_private.publish_notice(new.id,'request','1');
 else
  if old.approval_status is distinct from new.approval_status and new.approval_status='approved' then perform competition_v2_private.publish_notice(new.id,'approved','1'); end if;
  if new.result_version>old.result_version and new.run_status='finalized' then perform competition_v2_private.publish_notice(new.id,'results',new.result_version::text); end if;
 end if;
 return new;
end $$;
create trigger contest_v2_notice after insert or update of approval_status,result_version on competition_v2_private.contests for each row execute function competition_v2_private.contest_notice_trigger();
revoke all on all functions in schema competition_v2_private from public,anon,authenticated;
revoke all on function public.contest_v2_issue_certificate(uuid,uuid,int,text),public.contest_v2_certificate(uuid,uuid,text) from public,anon,authenticated;
grant execute on function public.contest_v2_issue_certificate(uuid,uuid,int,text),public.contest_v2_certificate(uuid,uuid,text) to authenticated;


-- Internal scheduling candidate. Uses the contest timezone; no client execution or cron installation.
create function competition_v2_private.due_reminder_recipients(p_now timestamptz)
returns table(contest_id uuid,day date,recipient_id uuid)
language sql stable set search_path='' as $$
 with due as (
 select c.id,(p_now at time zone r.timezone)::date d,r.prayers from competition_v2_private.contests c
 join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
 where (select enabled from competition_v2_private.config where singleton) and c.approval_status='approved'
 and c.run_status in ('active','upcoming')
 and (p_now at time zone r.timezone)::date between r.starts_on and r.ends_on
 and (p_now at time zone r.timezone)::time>=time '21:30'
 ), missing as (
 select distinct d.id,d.d,sc.halaqa_id,q.prayer from due d
 join competition_v2_private.scopes sc on sc.contest_id=d.id and sc.halaqa_id in(select competition_v2_private.live_halaqas())
 join competition_v2_private.participants p on p.contest_id=d.id and p.student_id is not null and p.joined_on<=d.d and (p.left_on is null or p.left_on>=d.d)
 cross join unnest(d.prayers) q(prayer)
 left join competition_v2_private.prayer_facts f on f.student_key=p.student_key and f.day=d.d and f.prayer=q.prayer
 left join competition_v2_private.prayer_overrides o on o.contest_id=d.id and o.student_key=p.student_key and o.day=d.d and o.prayer=q.prayer
 left join competition_v2_private.suspended_prayers sp on sp.contest_id=d.id and sp.day=d.d and sp.prayer=q.prayer
 where f.student_key is null and o.status is distinct from 'excused' and sp.contest_id is null
 and competition_v2_private.student_in_scope(p.student_id,sc.halaqa_id)
 ), recipients as (
 select m.id,m.d,ht.teacher_id uid from missing m join public.halaqa_teachers ht on ht.halaqa_id=m.halaqa_id
 union select m.id,m.d,hs.supervisor_id from missing m join public.halaqa_supervisors hs on hs.halaqa_id=m.halaqa_id
 union select m.id,m.d,h.supervisor_id from missing m join public.halaqas h on h.id=m.halaqa_id
 union select m.id,m.d,a.actor_id from missing m join competition_v2_private.recorders a on a.contest_id=m.id and a.halaqa_key=m.halaqa_id
  and a.active and m.d between a.valid_from and a.valid_until and m.prayer=any(a.prayers)
 )
 select distinct u.id,u.d,p.id from recipients u join public.profiles p on p.id=u.uid
 where p.active and not p.frozen and p.approval_status='approved' and p.role::text in ('admin','teacher','supervisor')
$$;

create function competition_v2_private.refresh_notices(p_now timestamptz default now()) returns jsonb
language plpgsql set search_path='' as $$
declare inserted int; cancelled int; summaries int:=0; item record;
begin
 if p_now is null then raise exception using errcode='22023',message='Invalid scheduler time'; end if;
 -- Serialize the scheduler itself, not unrelated student/plan writes.
 perform pg_advisory_xact_lock(29139,101);
 with expected as materialized (select * from competition_v2_private.due_reminder_recipients(p_now)),
 removed as (
 delete from public.notifications n where n.kind='system' and n.push_status='pending'
 and n.source_key like 'contest_v2:%:reminder:%'
 and not exists(select 1 from expected e where n.recipient_id=e.recipient_id and n.source_key='contest_v2:'||e.contest_id||':reminder:'||e.day)
 returning n.id
 ), added as (
 insert into public.notifications(recipient_id,kind,title,body,source_key,deep_link,data)
 select e.recipient_id,'system','تذكير بالمتابعة','يوجد رصد يحتاج المراجعة. افتح التطبيق للاطلاع.',
 'contest_v2:'||e.contest_id||':reminder:'||e.day,'contest:'||e.contest_id,jsonb_build_object('contest_id',e.contest_id,'event','reminder','day',e.day)
 from expected e on conflict(recipient_id,source_key) do nothing returning id
 )
 select (select count(*) from added),(select count(*) from removed) into inserted,cancelled;
 for item in select c.id,(p_now at time zone r.timezone)::date d from competition_v2_private.contests c
 join competition_v2_private.rules r on r.contest_id=c.id and r.version=1
 where c.approval_status='approved' and c.run_status in ('active','upcoming')
 and (p_now at time zone r.timezone)::date between r.starts_on and r.ends_on
 and (p_now at time zone r.timezone)::time>=time '21:30'
 and ((p_now at time zone r.timezone)::date-r.starts_on+1)%7=0
 loop
 summaries:=summaries+competition_v2_private.publish_notice(item.id,'summary',item.d::text);
 end loop;
 return jsonb_build_object('reminders',inserted,'cancelled_pending',cancelled,'summaries',summaries);
end $$;
revoke all on function competition_v2_private.due_reminder_recipients(timestamptz),competition_v2_private.refresh_notices(timestamptz) from public,anon,authenticated;


-- Live leaderboard is explicitly provisional. Staff rank is scoped, family sees only its own rows.
create function public.contest_v2_overview(p_contest uuid,p_offset int default 0,p_limit int default 100) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; r competition_v2_private.rules%rowtype;
 actor text:=competition_v2_private.actor_role(); is_owner boolean:=competition_v2_private.owner();
 through_day date; response jsonb; donor_count int;
begin
 if p_offset is null or p_offset not between 0 and 10000 or p_limit is null or p_limit not between 1 and 200 then raise exception using errcode='22023',message='Invalid overview page'; end if;
 if actor is null or not coalesce((select enabled from competition_v2_private.config where singleton),false) then return '{"available":false}'; end if;
 select * into c from competition_v2_private.contests where id=p_contest and approval_status='approved' and run_status in ('upcoming','active','paused','in_review');
 if not found then return '{"available":false}'; end if;
 select * into strict r from competition_v2_private.rules where contest_id=p_contest and version=1;
 through_day:=least((now() at time zone r.timezone)::date,r.ends_on);
 if actor='donor' then
  if c.creator_id is distinct from auth.uid() or exists(select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and not competition_v2_private.scope_allowed(s.halaqa_id)) then return '{"available":false}'; end if;
  select count(*) into donor_count from competition_v2_private.participants p where p.contest_id=p_contest;
  return jsonb_build_object('available',donor_count>=10,'mode','aggregate','participant_count',case when donor_count>=10 then donor_count end,'rows','[]'::jsonb);
 end if;
 with visible as materialized (
  select p.student_key,p.name_snapshot
  from competition_v2_private.participants p where p.contest_id=p_contest and (
   is_owner
   or (actor in ('admin','teacher','supervisor') and p.student_id is not null and exists(
    select 1 from competition_v2_private.scopes s where s.contest_id=p_contest and competition_v2_private.scope_allowed(s.halaqa_id)
      and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
   or (actor in ('guardian','student') and exists(select 1 from public.students s where s.id=p.student_id and
    (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid())))))
 ), ranking_members as materialized (
  select p.student_key from competition_v2_private.participants p where p.contest_id=p_contest and
   (p.student_key in(select v.student_key from visible v) or (actor in ('guardian','student') and r.show_rank_to_guardian and exists(select 1 from visible)))
 ), source_rows as materialized (
  select q.student_key,q.day,q.status from competition_v2_private.overview_opportunities(
   p_contest,array(select m.student_key from ranking_members m),through_day) q
 ), daily as (
  select student_key,day,count(*) filter(where status not in ('suspended','not_enrolled') and not(status='excused' and r.excuse_policy='exclude_from_denom')) required,
   count(*) filter(where status='qualified') points from source_rows group by student_key,day
 ), runs as (
  select student_key,points=required complete,sum(case when points=required then 0 else 1 end) over(partition by student_key order by day) grp from daily where required>0
 ), streak_groups as (
  select student_key,grp,count(*)::int n from runs where complete group by student_key,grp
 ), streaks as (
  select student_key,max(n) streak from streak_groups group by student_key
 ), totals as (
  select m.student_key,count(*) filter(where q.status='qualified')::int points,
   count(*) filter(where q.status not in ('suspended','not_enrolled') and not(q.status='excused' and r.excuse_policy='exclude_from_denom'))::int counted,
   count(*) filter(where q.status<>'suspended')::int effective,
   count(*) filter(where q.status not in ('suspended','not_enrolled'))::int enrolled,
   count(*) filter(where q.status not in ('suspended','not_enrolled','unrecorded'))::int recorded,
   count(*) filter(where q.status='unrecorded')::int unrecorded
  from ranking_members m left join source_rows q using(student_key) group by m.student_key
 ), scored as (
  select t.*,coalesce(s.streak,0) streak,
   (counted>0 and (r.min_rate is null or points::bigint*100>=r.min_rate::bigint*counted)
     and (r.min_coverage is null or (effective>0 and counted::bigint*100>=r.min_coverage::bigint*effective))) eligible
  from totals t left join streaks s using(student_key)
 ), ranked as (
  select student_key,rank() over(order by points desc,case when r.tie_policy='streak_then_shared' then streak else 0 end desc,
    case when r.tie_policy='rate_then_shared' and points>0 then counted else 0 end asc)::int rank
  from scored where eligible
 ), own_rows as materialized (
  select s.*,v.name_snapshot,k.rank,(s.eligible and s.unrecorded=0) ready
  from scored s join visible v using(student_key) left join ranked k using(student_key)
 ), page as (
  select * from own_rows order by
   case when actor in ('guardian','student') and not r.show_rank_to_guardian then null else rank end nulls last,
   case when actor in ('guardian','student') and not r.show_rank_to_guardian then null else points end desc nulls last,
   name_snapshot,student_key offset p_offset limit p_limit
 )
 select jsonb_build_object('available',exists(select 1 from visible),'mode','live','through',through_day,
 'scope',case when is_owner then 'contest' when actor in ('guardian','student') then 'family' else 'visible' end,
 'participant_count',(select count(*) from own_rows),'next_offset',case when (select count(*) from own_rows)>p_offset+p_limit then p_offset+p_limit end,'offset',p_offset,'points',(select coalesce(sum(points),0) from own_rows),
 'counted',(select coalesce(sum(counted),0) from own_rows),'unrecorded',(select coalesce(sum(unrecorded),0) from own_rows),
 'recorded',(select coalesce(sum(recorded),0) from own_rows),'enrolled',(select coalesce(sum(enrolled),0) from own_rows),
 'rows',coalesce((select jsonb_agg(case when actor in ('guardian','student') and not r.show_rank_to_guardian
    then to_jsonb(page)-'rank' else to_jsonb(page) end order by
    case when actor in ('guardian','student') and not r.show_rank_to_guardian then null else rank end nulls last,
    case when actor in ('guardian','student') and not r.show_rank_to_guardian then null else points end desc nulls last,name_snapshot,student_key) from page),'[]'::jsonb))
 into response;
 return response;
end $$;
revoke all on function public.contest_v2_overview(uuid,int,int) from public,anon,authenticated;
grant execute on function public.contest_v2_overview(uuid,int,int) to authenticated;


-- A committed creation and a user-requested abandonment are mutually exclusive receipts.
create function public.contest_v2_abandon_create(p_op uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare old competition_v2_private.receipts%rowtype; result jsonb;
begin
 perform pg_advisory_xact_lock(29139,100);
 if competition_v2_private.actor_role() not in ('admin','teacher','supervisor','donor') or competition_v2_private.actor_role() is null
 or not coalesce((select enabled from competition_v2_private.config where singleton),false) then raise exception using errcode='42501',message='Create cancellation denied'; end if;
 if p_op is null then raise exception using errcode='22023',message='Operation required'; end if;
 select * into old from competition_v2_private.receipts where actor_key=auth.uid() and op_id=p_op;
 if found then
  if old.payload->>'action'='create' then return jsonb_build_object('status','submitted','id',old.response->>'id'); end if;
  if old.payload->>'action'='abandoned_create' then return old.response; end if;
  raise exception using errcode='22023',message='Operation has a different purpose';
 end if;
 result:='{"status":"abandoned"}'::jsonb;
 insert into competition_v2_private.receipts values(auth.uid(),p_op,'{"action":"abandoned_create"}'::jsonb,result);
 return result;
end $$;

-- Rejected requests stay immutable; copy the author's editable inputs into a new local draft.
create function public.contest_v2_rejected_draft(p_contest uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare c competition_v2_private.contests%rowtype; req jsonb; sids uuid[]; picker jsonb; allowed_ids uuid[]; chosen jsonb; k text;
begin
 if competition_v2_private.actor_role() is null or not coalesce((select enabled from competition_v2_private.config where singleton),false) then return '{"available":false}'; end if;
 select * into c from competition_v2_private.contests where id=p_contest and creator_id=auth.uid() and approval_status='rejected';
 if not found then return '{"available":false}'; end if;
 select payload into req from competition_v2_private.receipts where actor_key=auth.uid() and payload->>'action'='create' and response->>'id'=p_contest::text;
 if not found then return '{"available":false}'; end if;
 k:=req->>'scope_kind'; sids:=array(select jsonb_array_elements_text(req->'scope_ids')::uuid);
 begin
  picker:=public.contest_v2_setup(k,sids);
  if not coalesce((picker->>'can_create')::boolean,false) then raise exception using errcode='42501',message='Scope unavailable'; end if;
  if jsonb_typeof(req->'student_ids')='array' and not coalesce((picker->>'all_only')::boolean,false) then
   allowed_ids:=array(select (x->>'id')::uuid from jsonb_array_elements(picker->'students') x);
   select coalesce(jsonb_agg(x),'[]') into chosen from jsonb_array_elements(req->'student_ids') x where (x#>>'{}')::uuid=any(allowed_ids);
  elsif jsonb_typeof(req->'student_ids')='array' then chosen:='[]';
  else chosen:='null'; end if;
 exception when insufficient_privilege or invalid_parameter_value then
  sids:='{}'; chosen:='[]';
 end;
 return jsonb_build_object('available',true,'reason',c.reject_reason,'draft',jsonb_build_object('p_meta',req->'meta','p_scope_kind',k,
   'p_scope_ids',to_jsonb(sids),'p_student_ids',chosen,'p_rules',req->'rules'));
end $$;
revoke all on function public.contest_v2_abandon_create(uuid),public.contest_v2_rejected_draft(uuid) from public,anon,authenticated;
grant execute on function public.contest_v2_abandon_create(uuid),public.contest_v2_rejected_draft(uuid) to authenticated;



-- Protect the existing generic certificate tables as well as the new RPCs.
-- This predicate does not alter unrelated RC24 or monthly-award rows.
create function competition_v2_private.certificate_read_allowed(p_certificate uuid) returns boolean
language sql stable security definer set search_path='' as $$
 select not exists(select 1 from competition_v2_private.certificate_links l where l.certificate_id=p_certificate)
 or exists(select 1 from competition_v2_private.certificate_links l
 join competition_v2_private.participants p on p.contest_id=l.contest_id and p.student_key=l.student_key
 join competition_v2_private.rules r on r.contest_id=l.contest_id and r.version=1
 join competition_v2_private.contests c on c.id=l.contest_id and c.result_version=l.result_version
 join competition_v2_private.result_versions v on v.contest_id=l.contest_id and v.version=l.result_version
 where l.certificate_id=p_certificate and c.run_status in ('finalized','archived') and v.superseded_at is null
 and coalesce((select enabled from competition_v2_private.config where singleton),false) and competition_v2_private.actor_role() is not null
 and (competition_v2_private.owner()
 or (competition_v2_private.actor_role() in ('admin','teacher','supervisor') and p.student_id is not null and exists(
 select 1 from competition_v2_private.scopes s where s.contest_id=l.contest_id and competition_v2_private.scope_allowed(s.halaqa_id)
 and competition_v2_private.student_in_scope(p.student_id,s.halaqa_id)))
 or (competition_v2_private.actor_role() in ('guardian','student') and (l.kind<>'rank' or r.show_rank_to_guardian)
 and exists(select 1 from public.students s where s.id=p.student_id and
 (s.user_id=auth.uid() or exists(select 1 from public.student_guardians g where g.student_id=s.id and g.guardian_id=auth.uid()))))))
$$;
revoke all on function competition_v2_private.certificate_read_allowed(uuid) from public,anon,authenticated;
grant execute on function competition_v2_private.certificate_read_allowed(uuid) to authenticated;
create policy contest_v2_certificate_privacy on public.certificates as restrictive for select to authenticated using(competition_v2_private.certificate_read_allowed(id));
create policy contest_v2_revision_privacy on public.certificate_revisions as restrictive for select to authenticated using(competition_v2_private.certificate_read_allowed(certificate_id));

-- Preserve the original legacy functions except for a narrow linked-award guard.
CREATE OR REPLACE FUNCTION public.rc121_issue_certificate(p_certificate_id uuid, p_issue_date date DEFAULT CURRENT_DATE)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  c public.certificates%rowtype;
  issued public.certificates%rowtype;
  number text;
  allowed boolean := false;

begin

  select *
  into c
  from public.certificates
  where id=p_certificate_id
  for update;

  if not found then
    raise exception 'RC12.1: certificate not found';
  end if;

  -- Linked competition awards use only the scoped V2 read/issue path.
  if exists(select 1 from competition_v2_private.certificate_links l where l.certificate_id=c.id) then
    raise exception using errcode='55000',message='Use the competition certificate workflow';
  end if;

  allowed :=
    public.is_admin()

    or c.created_by=auth.uid()

    or exists(
      select 1
      from public.halaqa_teachers ht
      where ht.halaqa_id=c.halaqa_id
        and ht.teacher_id=auth.uid()
    )

    or exists(
      select 1
      from public.halaqa_supervisors hs
      where hs.halaqa_id=c.halaqa_id
        and hs.supervisor_id=auth.uid()
    );

  if not allowed then
    raise exception 'RC12.1: certificate access denied';
  end if;

  if c.status='issued' then
    return to_jsonb(c);
  end if;

  if c.status='voided' then
    raise exception 'RC12.1: voided certificate cannot be issued';
  end if;

  number :=
    coalesce(
      c.certificate_number,

      public.rc121_next_certificate_number(
        coalesce(
          p_issue_date,
          current_date
        )
      )
    );

  update public.certificates

  set
    certificate_number =
      number,

    issue_date =
      coalesce(
        p_issue_date,
        current_date
      ),

    status =
      'issued',

    issued_by =
      auth.uid(),

    issued_at =
      now(),

    updated_at =
      now()

  where id=p_certificate_id

  returning *
  into issued;

  return to_jsonb(issued);

end;
$function$;

CREATE OR REPLACE FUNCTION public.rc24_issue_certificate(p_certificate_id uuid, p_series_key text, p_issue_date date, p_render_snapshot jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'pg_catalog', 'public', 'extensions'
AS $function$

declare

  c public.certificates%rowtype;

  v_number text;

  v_code text;

  v_snapshot jsonb;

  v_hash text;

  v_revision_id uuid;

begin

  select *
  into c

  from public.certificates

  where id=p_certificate_id

  for update;

  if not found then

    raise exception
      'RC24: certificate not found';

  end if;

  -- Linked competition awards use only the scoped V2 read/issue path.
  if exists(select 1 from competition_v2_private.certificate_links l where l.certificate_id=c.id)
    and (c.status<>'draft' or not competition_v2_private.owner() or not coalesce((select enabled from competition_v2_private.config where singleton),false)) then
    raise exception using errcode='55000',message='Use the competition certificate workflow';
  end if;

  if not public.rc24_can_manage_certificate(
    p_certificate_id
  ) then

    raise exception
      'RC24: certificate access denied';

  end if;

  if c.status='voided' then

    raise exception
      'RC24: voided certificate cannot be issued';

  end if;

  if c.status='issued' then

    return to_jsonb(c);

  end if;

  if coalesce(
       p_render_snapshot->>'schema',
       ''
     )
     <>
     'halaqati_certificate_render_v2'
  then

    raise exception
      'RC24: invalid render snapshot schema';

  end if;

  if coalesce(
       p_render_snapshot->>'student_name',
       ''
     )=''
     or coalesce(
       p_render_snapshot->>'title',
       ''
     )=''
     or coalesce(
       p_render_snapshot->>'achievement',
       ''
     )=''
  then

    raise exception
      'RC24: incomplete required render content';

  end if;

  if coalesce(
       p_render_snapshot->>'student_id',
       ''
     )
     <>
     c.student_id::text
  then

    raise exception
      'RC24: snapshot student mismatch';

  end if;

  if coalesce(
       p_render_snapshot->>'series_key',
       ''
     )
     <>
     p_series_key
  then

    raise exception
      'RC24: snapshot series mismatch';

  end if;

  if extract(
       year
       from p_issue_date
     )::integer
     <>
     extract(
       year
       from coalesce(
         (
           p_render_snapshot->>'issue_date'
         )::date,
         p_issue_date
       )
     )::integer
  then

    raise exception
      'RC24: snapshot issue year mismatch';

  end if;

  select code
  into v_code

  from public.certificate_series

  where series_key=p_series_key
    and active=true;

  if v_code is null then

    raise exception
      'RC24: certificate series disabled or unknown';

  end if;

  v_number :=
    public.rc24_next_certificate_number(
      p_series_key,
      p_issue_date
    );

  v_snapshot :=
    jsonb_set(
      p_render_snapshot,
      '{official_number}',
      to_jsonb(v_number),
      true
    );

  v_hash :=
    encode(
      digest(
        v_snapshot::text,
        'sha256'
      ),
      'hex'
    );

  insert into public.certificate_revisions(
    certificate_id,
    revision_no,
    render_snapshot,
    content_hash,
    note,
    created_by
  )

  values(
    c.id,
    1,
    v_snapshot,
    v_hash,
    'الإصدار الأول',
    auth.uid()
  )

  returning id
  into v_revision_id;

  update public.certificates

  set
    certificate_number=v_number,

    issue_date=p_issue_date,

    status='issued',

    issued_by=auth.uid(),

    issued_at=now(),

    series_key=p_series_key,

    series_code_at_issue=v_code,

    current_revision_id=v_revision_id,

    revision_count=1,

    legacy_number=false,

    legacy_partial=false,

    snapshot=
      jsonb_build_object(
        'schema',
        'halaqati_certificate_archive_lite_v2',

        'student_name',
        v_snapshot->>'student_name',

        'series_key',
        p_series_key,

        'revision_no',
        1,

        'render_schema',
        'halaqati_certificate_render_v2',

        'storage_policy',
        'metadata_only_no_pdf_no_assets'
      ),

    updated_at=now()

  where id=c.id

  returning *
  into c;

  return
    to_jsonb(c)

    ||

    jsonb_build_object(
      'revision_id',
      v_revision_id,

      'revision_no',
      1,

      'render_snapshot',
      v_snapshot
    );

end;

$function$;

-- Stop old revision/void/issue RPCs from modifying a frozen linked result.
create function competition_v2_private.guard_linked_certificate() returns trigger
language plpgsql security definer set search_path='' as $$
begin
 if exists(select 1 from competition_v2_private.certificate_links l where l.certificate_id=old.id) then
  if tg_op='DELETE' then raise exception using errcode='55000',message='Linked competition certificate requires archive review'; end if;
  if old.status<>'draft' and new is distinct from old then
   -- Only platform owner may void a superseded award, preserving its entire historical content.
   if not (old.status='issued' and new.status='voided' and competition_v2_private.owner()
    and coalesce((select enabled from competition_v2_private.config where singleton),false)
    and char_length(btrim(coalesce(to_jsonb(new)->>'void_reason',''))) between 3 and 500
    and (to_jsonb(new)-array['status','void_reason','updated_at'])=(to_jsonb(old)-array['status','void_reason','updated_at'])
    and exists(select 1 from competition_v2_private.certificate_links l
     join competition_v2_private.result_versions v on v.contest_id=l.contest_id and v.version=l.result_version
     where l.certificate_id=old.id and v.superseded_at is not null))
   then raise exception using errcode='55000',message='Linked competition certificate is frozen'; end if;
  end if;
 end if;
 if tg_op='DELETE' then return old; end if;
 return new;
end $$;
create trigger contest_v2_guard_linked_certificate before update or delete on public.certificates for each row execute function competition_v2_private.guard_linked_certificate();
create function competition_v2_private.guard_linked_revision() returns trigger
language plpgsql security definer set search_path='' as $$
declare cid uuid;
begin
 cid:=case when tg_op='INSERT' then new.certificate_id else old.certificate_id end;
 if exists(select 1 from competition_v2_private.certificate_links l join public.certificates c on c.id=l.certificate_id where l.certificate_id=cid and (tg_op<>'INSERT' or c.status<>'draft'))
 or (tg_op='UPDATE' and exists(select 1 from competition_v2_private.certificate_links l where l.certificate_id=new.certificate_id)) then
  raise exception using errcode='55000',message='Linked competition certificate revision is frozen';
 end if;
 if tg_op='DELETE' then return old; end if;
 return new;
end $$;
create trigger contest_v2_guard_linked_revision before insert or update or delete on public.certificate_revisions for each row execute function competition_v2_private.guard_linked_revision();

-- Notifications never contain prayer facts. Existing non-V2 notification policies are unchanged.
create policy contest_v2_notice_privacy on public.notifications as restrictive for select to authenticated
using(coalesce(source_key,'') not like 'contest_v2:%' or recipient_id=auth.uid());
-- Keep scheduling dormant until explicit rollout. No push credentials or network calls in migration.
create function competition_v2_private.run_notice_job() returns void
language plpgsql security definer set search_path='' as $$
begin
 if coalesce((select enabled from competition_v2_private.config where singleton),false) then
  perform competition_v2_private.refresh_notices(now());
 end if;
end $$;

-- REVIEW FOLLOW-UP: legacy association lookup. Preserve the exact existing RLS expressions
-- while hiding the linked award association from the directly callable legacy RPC.
do $legacy_assoc_preflight$
declare actual text; t text; expected_expr text; rec record; found_count integer;
begin
 select pg_get_functiondef('public.assoc_of_certificate(uuid)'::regprocedure) into actual;
 if btrim(actual,E' \n\r\t') is distinct from $old_assoc$CREATE OR REPLACE FUNCTION public.assoc_of_certificate(c uuid)
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select coalesce(public.assoc_of_halaqa(halaqa_id), public.assoc_of_student(student_id)) from public.certificates where id = c $function$$old_assoc$ then
  raise exception 'Legacy association helper changed; review required'; end if;
 select count(*) into found_count from pg_catalog.pg_policies where schemaname='public'
 and (qual ilike '%assoc_of_certificate(%' or with_check ilike '%assoc_of_certificate(%');
 if found_count<>8 then raise exception 'Unexpected legacy association policy count: %',found_count; end if;
 foreach t in array array['certificate_revisions','student_exams'] loop
  expected_expr:=case t when 'certificate_revisions' then 'COALESCE(assoc_of_certificate(certificate_id), assoc_of_profile(created_by))'
   else 'COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_certificate(certificate_id))' end;
  for rec in select * from (values
   ('rc66_assoc_isolation','ALL','assoc_ok('||expected_expr||')','assoc_ok('||expected_expr||')'),
   ('rc66_assoc_write_del','DELETE','assoc_writable('||expected_expr||')',null::text),
   ('rc66_assoc_write_ins','INSERT',null::text,'assoc_writable('||expected_expr||')'),
   ('rc66_assoc_write_upd','UPDATE','assoc_writable('||expected_expr||')','assoc_writable('||expected_expr||')')
  ) e(name,cmd,qual,check_expr) loop
   if not exists(select 1 from pg_catalog.pg_policies p where p.schemaname='public' and p.tablename=t and p.policyname=rec.name
    and p.cmd=rec.cmd and p.permissive='RESTRICTIVE' and p.roles=array['authenticated']::name[]
    and p.qual is not distinct from rec.qual and p.with_check is not distinct from rec.check_expr) then
    raise exception 'Legacy policy changed: %.%',t,rec.name;
   end if;
  end loop;
 end loop;
end $legacy_assoc_preflight$;
create function competition_v2_private.assoc_of_certificate_policy(c uuid) returns uuid
language sql stable security definer set search_path='' as $$
 select coalesce(public.assoc_of_halaqa(halaqa_id),public.assoc_of_student(student_id)) from public.certificates where id=c
$$;
-- Rewrite only eight inspected policies, retaining command, restrictive mode, roles and null semantics.
do $legacy_policy_rebind$
declare rec record; new_qual text; new_check text;
begin
 for rec in select * from pg_catalog.pg_policies where schemaname='public'
  and tablename in ('certificate_revisions','student_exams') and (qual ilike '%assoc_of_certificate(%' or with_check ilike '%assoc_of_certificate(%') loop
  new_qual:=replace(rec.qual,'assoc_of_certificate(','competition_v2_private.assoc_of_certificate_policy(');
  new_check:=replace(rec.with_check,'assoc_of_certificate(','competition_v2_private.assoc_of_certificate_policy(');
  execute format('alter policy %I on public.%I%s%s',rec.policyname,rec.tablename,
   case when new_qual is null then '' else ' using ('||new_qual||')' end,
   case when new_check is null then '' else ' with check ('||new_check||')' end);
 end loop;
end $legacy_policy_rebind$;
create or replace function public.assoc_of_certificate(c uuid) returns uuid
language sql stable security definer set search_path='' as $$
 select case when competition_v2_private.certificate_read_allowed(c)
 then competition_v2_private.assoc_of_certificate_policy(c) else null::uuid end
$$;
-- Prepare the scheduler and explicit activation grant list. Neither is executed by this installation.
-- FCM dispatch requires a separately tested Edge Function and authorization rechecks.
-- Never set enabled manually or grant all contest_v2_* functions by wildcard.
create function competition_v2_private.register_verified_jobs() returns void
language plpgsql security invoker set search_path='' as $$
begin
 if current_user<>'postgres' then raise exception 'Administrative scheduler required'; end if;
 if not coalesce((select enabled from competition_v2_private.config where singleton),false) then
  raise exception 'Activation must be verified before scheduling'; end if;
 if to_regprocedure('cron.schedule(text,text,text)') is null then raise exception 'pg_cron missing'; end if;
 perform cron.schedule('halaqati-competition-v2-notices','*/10 * * * *','select competition_v2_private.run_notice_job()');
 perform cron.schedule('halaqati-competition-v2-journal-retention','17 * * * *','select competition_v2_private.prune_change_journal()');
end $$;

revoke all on all tables in schema competition_v2_private from public,anon,authenticated;
revoke all on all sequences in schema competition_v2_private from public,anon,authenticated;
revoke all on all functions in schema competition_v2_private from public,anon,authenticated;
-- RLS resolves this pre-bound helper by OID; do not grant private schema USAGE or expose it as a public RPC.
grant execute on function competition_v2_private.certificate_read_allowed(uuid),competition_v2_private.assoc_of_certificate_policy(uuid) to authenticated;
do $dormant$ declare fn record; begin
 for fn in select p.oid::regprocedure as signature from pg_proc p join pg_namespace n on n.oid=p.pronamespace
 where n.nspname='public' and p.proname like 'contest_v2_%' and p.proname<>'contest_v2_capabilities'
 loop execute format('revoke all on function %s from public,anon,authenticated',fn.signature); end loop;
end $dormant$;
do $checks$
begin
 if (select enabled from competition_v2_private.config where singleton) is distinct from false then raise exception 'Feature must remain disabled'; end if;
 if has_function_privilege('authenticated','competition_v2_private.prune_change_journal()','EXECUTE') or has_function_privilege('authenticated','competition_v2_private.register_verified_jobs()','EXECUTE') then raise exception 'Internal maintenance exposed'; end if;
 if has_schema_privilege('authenticated','competition_v2_private','usage') or has_schema_privilege('anon','competition_v2_private','usage') then raise exception 'Private schema leaked'; end if;
 if exists(select 1 from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='competition_v2_private' and c.relkind='r' and not c.relrowsecurity) then raise exception 'Private RLS missing'; end if;
 if exists(select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname like 'contest_v2_%' and (has_function_privilege('anon',p.oid,'EXECUTE') or (p.proname<>'contest_v2_capabilities' and has_function_privilege('authenticated',p.oid,'EXECUTE')))) then raise exception 'Dormant function exposed'; end if;
end
$checks$;
notify pgrst,'reload schema';
commit;

-- Verification: expected enabled=false. Do not toggle until the rollout gates pass.
select public.contest_v2_capabilities();
