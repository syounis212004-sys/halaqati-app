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
