\set ON_ERROR_STOP on
do $$ begin if current_database()<>'competition_fixture' then raise exception 'Fixture only'; end if; end $$;
-- Add only schema stubs required to exercise the exact current production certificate guard.
create schema halaqati_awards_private;
create table halaqati_awards_private.runs(id bigint primary key,halaqa_id uuid,month date,track text,status text);
create table halaqati_awards_private.results(run_id bigint,student_id uuid,winner boolean,certificate boolean);
create table halaqati_awards_private.certificate_links(run_id bigint,student_id uuid,certificate_id uuid,halaqa_id uuid,month date,track text);
create table public.smart_plans(id uuid primary key,halaqa_id uuid,student_id uuid);
create table public.smart_plan_phases(id uuid primary key,plan_id uuid,phase_type text);
alter table public.certificates add column source_plan_id uuid, add column source_phase_id uuid;
-- Match production recipient deletion behavior; existing fixture used NO ACTION.
alter table public.notifications drop constraint notifications_recipient_id_fkey;
alter table public.notifications add constraint notifications_recipient_id_fkey foreign key(recipient_id) references public.profiles(id) on delete cascade;
drop trigger fixture_certificate_scope on public.certificates;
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
create trigger fixture_production_certificate_scope before insert or update on public.certificates for each row execute function public.rc121_certificate_scope_guard();
-- Simulate a generic existing certificate API that permits reading one's own child's issued certificate.
grant select on public.certificates,public.certificate_revisions to authenticated;
create policy fixture_legacy_certificate_read on public.certificates for select to authenticated using(true);
create policy fixture_legacy_revision_read on public.certificate_revisions for select to authenticated using(true);
-- Match Supabase authenticated access to auth.uid in RLS.
grant usage on schema auth to authenticated;
grant execute on function auth.uid() to authenticated;
grant select on public.notifications to authenticated;
create policy fixture_legacy_notification_read on public.notifications for select to authenticated using(true);

-- Real legacy issue/void functions, copied from the read-only catalog for bypass regression tests.
alter table public.certificates add column void_reason text;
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

CREATE OR REPLACE FUNCTION public.rc24_void_certificate(p_certificate_id uuid, p_reason text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'pg_catalog', 'public'
AS $function$

declare
  c public.certificates%rowtype;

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

  if c.status='draft' then

    raise exception
      'RC24: delete draft instead of voiding';

  end if;

  update public.certificates

  set
    status='voided',

    void_reason=
      nullif(
        trim(
          coalesce(
            p_reason,
            ''
          )
        ),
        ''
      ),

    updated_at=now()

  where id=c.id

  returning *
  into c;

  return to_jsonb(c);

end;

$function$;
grant execute on function public.rc121_issue_certificate(uuid,date),public.rc24_void_certificate(uuid,text),public.rc24_issue_certificate(uuid,text,date,jsonb) to authenticated;
