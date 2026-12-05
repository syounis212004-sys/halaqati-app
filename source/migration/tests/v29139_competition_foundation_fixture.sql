-- Synthetic catalog: never connect this fixture to a production database.
\set ON_ERROR_STOP on
do $$ begin if current_database()<>'competition_fixture' then raise exception 'Fixture database required'; end if; end $$;
select set_config('halaqati.synthetic_fixture','yes',false);
do $$ begin
 if not exists(select 1 from pg_roles where rolname='anon') then create role anon; end if;
 if not exists(select 1 from pg_roles where rolname='authenticated') then create role authenticated; end if;
end $$;
create schema auth;
create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.jwt.claim.sub',true),'')::uuid $$;
create table public.associations(id uuid primary key,name text,status text,retired_at timestamptz);
create table public.centers(id uuid primary key,association_id uuid,name text,active boolean);
create table public.profiles(id uuid primary key,full_name text,role text,active boolean,frozen boolean,approval_status text,is_platform_owner boolean,association_id uuid);
create table public.halaqas(id uuid primary key,name text,active boolean,archived_at timestamptz,association_id uuid,center_id uuid,supervisor_id uuid);
create table public.students(id uuid primary key,full_name text,user_id uuid,halaqa_id uuid,status text,withdrawn_at timestamptz);
create table public.student_halaqa_memberships(student_id uuid,halaqa_id uuid,status text,ended_at timestamptz);
create table public.halaqa_teachers(teacher_id uuid,halaqa_id uuid);
create table public.halaqa_supervisors(supervisor_id uuid,halaqa_id uuid);
create table public.donor_halaqas(donor_id uuid,halaqa_id uuid,active boolean);
create table public.student_guardians(student_id uuid,guardian_id uuid);
create table public.donor_contests(id uuid primary key,title text,status text);
insert into public.donor_contests values('00000000-0000-0000-0000-000000000099','legacy announcement','approved');
-- Fixture identities: actor 1 platform owner, 2 local admin, 3 supervisor, 4 unrelated teacher, 5/6 guardians, 7 donor.
insert into public.associations values ('10000000-0000-0000-0000-000000000001','A','active',null),('10000000-0000-0000-0000-000000000002','B','active',null);
insert into public.centers values ('20000000-0000-0000-0000-000000000001','10000000-0000-0000-0000-000000000001','Center A',true);
insert into public.profiles values
 ('00000000-0000-0000-0000-000000000001','Owner','admin',true,false,'approved',true,null),
 ('00000000-0000-0000-0000-000000000002','Local admin','admin',true,false,'approved',false,'10000000-0000-0000-0000-000000000001'),
 ('00000000-0000-0000-0000-000000000003','Supervisor','supervisor',true,false,'approved',false,'10000000-0000-0000-0000-000000000001'),
 ('00000000-0000-0000-0000-000000000004','Other teacher','teacher',true,false,'approved',false,'10000000-0000-0000-0000-000000000002'),
 ('00000000-0000-0000-0000-000000000005','Guardian A','guardian',true,false,'approved',false,null),
 ('00000000-0000-0000-0000-000000000006','Guardian B','guardian',true,false,'approved',false,null),
 ('00000000-0000-0000-0000-000000000007','Donor','observer',true,false,'approved',false,null);
insert into public.halaqas values
 ('30000000-0000-0000-0000-000000000001','Circle A1',true,null,'10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000003'),
 ('30000000-0000-0000-0000-000000000002','Circle A2',true,null,'10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000001',null),
 ('30000000-0000-0000-0000-000000000003','Circle B',true,null,'10000000-0000-0000-0000-000000000002',null,null),
 ('30000000-0000-0000-0000-000000000004','Independent',true,null,null,null,null);
insert into public.halaqa_supervisors values('00000000-0000-0000-0000-000000000003','30000000-0000-0000-0000-000000000002');
insert into public.halaqa_teachers values('00000000-0000-0000-0000-000000000004','30000000-0000-0000-0000-000000000003');
insert into public.donor_halaqas values('00000000-0000-0000-0000-000000000007','30000000-0000-0000-0000-000000000001',true);
insert into public.students values
 ('40000000-0000-0000-0000-000000000001','Student A1',null,'30000000-0000-0000-0000-000000000001','active',null),
 ('40000000-0000-0000-0000-000000000002','Student A2',null,'30000000-0000-0000-0000-000000000002','active',null),
 ('40000000-0000-0000-0000-000000000003','Student B',null,'30000000-0000-0000-0000-000000000003','active',null),
 ('40000000-0000-0000-0000-000000000004','Withdrawn',null,'30000000-0000-0000-0000-000000000001','withdrawn',now()),
 ('40000000-0000-0000-0000-000000000005','Independent student',null,'30000000-0000-0000-0000-000000000004','active',null);
insert into public.student_halaqa_memberships values ('40000000-0000-0000-0000-000000000001','30000000-0000-0000-0000-000000000002','active',null);
insert into public.student_guardians values ('40000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000005'),('40000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000006');
create function public.fixture_meta() returns jsonb language sql immutable as $$ select '{"name":"Prayer challenge","title":"Fajr challenge","conditions":"Record the prayer as observed.","reward":"Certificate"}'::jsonb $$;
create function public.fixture_rules() returns jsonb language sql stable as $$
 select jsonb_build_object('starts_on',(now() at time zone 'Asia/Gaza')::date+1,'ends_on',(now() at time zone 'Asia/Gaza')::date+40,'timezone','Asia/Gaza','prayers',array['fajr'],'min_rate',90,'min_coverage',75)
$$;


-- Synthetic RC24 catalog with the three actual numbering/revision functions.
-- This is NOT the full production certificate policy/trigger suite.
create schema if not exists extensions;
create extension if not exists pgcrypto with schema extensions;
create table public.certificate_series(series_key text primary key,code text not null unique,active boolean not null);
insert into public.certificate_series values('rank','R',true),('general','G',true);
create table public.certificate_number_counters(issue_year int,series_key text,last_value bigint not null,updated_at timestamptz not null,primary key(issue_year,series_key));
create table public.certificates(
 id uuid primary key default gen_random_uuid(),student_id uuid not null references public.students(id),halaqa_id uuid references public.halaqas(id),
 certificate_number text unique,certificate_type text not null,title text not null,status text not null,issue_date date,series_key text,
 series_code_at_issue text,current_revision_id uuid,revision_count int not null default 0,legacy_number boolean not null default false,
 legacy_partial boolean not null default false,snapshot jsonb not null default '{}',created_by uuid,issued_by uuid,issued_at timestamptz,updated_at timestamptz default now()
);
create table public.certificate_revisions(id uuid primary key default gen_random_uuid(),certificate_id uuid not null references public.certificates(id),revision_no int not null,render_snapshot jsonb not null,content_hash text not null,note text,created_by uuid,unique(certificate_id,revision_no));
create table public.notifications(
 id uuid primary key default gen_random_uuid(),recipient_id uuid not null references public.profiles(id),sender_id uuid,halaqa_id uuid,student_id uuid,
 kind text not null,title text not null,body text not null,source_key text not null,deep_link text,data jsonb not null default '{}',
 push_status text not null default 'pending',read_at timestamptz,created_at timestamptz not null default now(),updated_at timestamptz not null default now(),
 unique(recipient_id,source_key)
);
create function public.current_role() returns text language sql stable security definer set search_path='' as $$
 select p.role from public.profiles p where p.id=auth.uid() and p.active and not p.frozen and p.approval_status='approved'
$$;
create function public.is_admin() returns boolean language sql stable security definer set search_path='' as $$ select public.current_role()='admin' $$;
-- Model the primary-halaqa restriction; do not bypass it for historical/secondary scopes.
create function public.fixture_certificate_scope() returns trigger language plpgsql set search_path='' as $$
begin
 if not exists(select 1 from public.students s where s.id=new.student_id and s.halaqa_id=new.halaqa_id) then raise exception 'Certificate scope mismatch' using errcode='23514'; end if;
 return new;
end $$;
create trigger fixture_certificate_scope before insert or update on public.certificates for each row execute function public.fixture_certificate_scope();
alter table public.certificates enable row level security;
alter table public.certificate_revisions enable row level security;
alter table public.notifications enable row level security;
revoke all on public.certificates,public.certificate_revisions,public.notifications,public.certificate_number_counters,public.certificate_series from public,anon,authenticated;

CREATE OR REPLACE FUNCTION public.rc24_can_manage_certificate(p_certificate_id uuid)
 RETURNS boolean
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'pg_catalog', 'public'
AS $function$

  select exists(

    select 1

    from public.certificates c

    where c.id=p_certificate_id

      and (

        public.is_admin()

        or c.created_by=(
          select auth.uid()
        )

        or exists(
          select 1

          from public.halaqa_teachers ht

          where ht.halaqa_id=c.halaqa_id

            and ht.teacher_id=(
              select auth.uid()
            )
        )

        or exists(
          select 1

          from public.halaqa_supervisors hs

          where hs.halaqa_id=c.halaqa_id

            and hs.supervisor_id=(
              select auth.uid()
            )
        )

      )

  );

$function$;

CREATE OR REPLACE FUNCTION public.rc24_next_certificate_number(p_series_key text, p_issue_date date DEFAULT CURRENT_DATE)
 RETURNS text
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'pg_catalog', 'public'
AS $function$

declare

  v_year integer :=
    extract(
      year
      from coalesce(
        p_issue_date,
        current_date
      )
    )::integer;

  v_code text;
  v_seq bigint;

begin

  if not (
    public.is_admin()
    or public.current_role()::text in (
      'teacher',
      'supervisor'
    )
  ) then

    raise exception
      'RC24: certificate numbering is restricted to staff';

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

  insert into public.certificate_number_counters(
    issue_year,
    series_key,
    last_value,
    updated_at
  )

  values(
    v_year,
    p_series_key,
    1,
    now()
  )

  on conflict(
    issue_year,
    series_key
  )

  do update set

    last_value=
      public.certificate_number_counters.last_value+1,

    updated_at=
      now()

  returning last_value
  into v_seq;

  return
    'HAL-CERT-'
    ||
    v_year::text
    ||
    '-'
    ||
    v_code
    ||
    '-'
    ||
    lpad(
      v_seq::text,
      5,
      '0'
    );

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
revoke all on function public.rc24_can_manage_certificate(uuid),public.rc24_next_certificate_number(text,date),public.rc24_issue_certificate(uuid,text,date,jsonb) from public,anon,authenticated;
