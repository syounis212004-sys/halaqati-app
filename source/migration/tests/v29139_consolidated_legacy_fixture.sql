\set ON_ERROR_STOP on
do $$ begin
 if current_database()<>'competition_fixture' or current_setting('halaqati.synthetic_fixture',true) is distinct from 'yes' then raise exception 'Fixture only'; end if;
end $$;
-- Synthetic tables and identity mappings. Only the association helper and the
-- eight policy expressions below mirror their inspected production definitions.
create table public.student_exams(id uuid primary key default gen_random_uuid(),halaqa_id uuid,student_id uuid,certificate_id uuid);
alter table public.student_exams enable row level security;
create function public.assoc_of_halaqa(h uuid) returns uuid language sql stable security definer set search_path='' as $$ select association_id from public.halaqas where id=h $$;
create function public.assoc_of_student(s uuid) returns uuid language sql stable security definer set search_path='' as $$ select public.assoc_of_halaqa(halaqa_id) from public.students where id=s $$;
create function public.assoc_of_profile(u uuid) returns uuid language sql stable security definer set search_path='' as $$ select association_id from public.profiles where id=u $$;
create function public.my_association() returns uuid language sql stable security definer set search_path='' as $$ select public.assoc_of_profile(auth.uid()) $$;
create function public.is_platform_owner() returns boolean language sql stable security definer set search_path='' as $$ select coalesce((select is_platform_owner from public.profiles where id=auth.uid()),false) $$;
create function public.assoc_ok(a uuid) returns boolean language sql stable security definer set search_path='public' as $$ select a is null or a=public.my_association() or public.is_platform_owner() $$;
-- Fixture models active associations; production subscription state is not copied.
create function public.assoc_writable(a uuid) returns boolean language sql stable security definer set search_path='public' as $$ select a is null or public.is_platform_owner() or coalesce((select status='active' from public.associations where id=a),true) $$;
CREATE OR REPLACE FUNCTION public.assoc_of_certificate(c uuid)
 RETURNS uuid
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$ select coalesce(public.assoc_of_halaqa(halaqa_id), public.assoc_of_student(student_id)) from public.certificates where id = c $function$;
revoke all on function public.assoc_of_certificate(uuid) from public,anon;
grant execute on function public.assoc_of_certificate(uuid) to authenticated;
create policy rc66_assoc_isolation on public.certificate_revisions as restrictive for all to authenticated using (assoc_ok(COALESCE(assoc_of_certificate(certificate_id), assoc_of_profile(created_by)))) with check (assoc_ok(COALESCE(assoc_of_certificate(certificate_id), assoc_of_profile(created_by))));
create policy rc66_assoc_write_del on public.certificate_revisions as restrictive for delete to authenticated using (assoc_writable(COALESCE(assoc_of_certificate(certificate_id), assoc_of_profile(created_by))));
create policy rc66_assoc_write_ins on public.certificate_revisions as restrictive for insert to authenticated with check (assoc_writable(COALESCE(assoc_of_certificate(certificate_id), assoc_of_profile(created_by))));
create policy rc66_assoc_write_upd on public.certificate_revisions as restrictive for update to authenticated using (assoc_writable(COALESCE(assoc_of_certificate(certificate_id), assoc_of_profile(created_by)))) with check (assoc_writable(COALESCE(assoc_of_certificate(certificate_id), assoc_of_profile(created_by))));
create policy rc66_assoc_isolation on public.student_exams as restrictive for all to authenticated using (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_certificate(certificate_id)))) with check (assoc_ok(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_certificate(certificate_id))));
create policy rc66_assoc_write_del on public.student_exams as restrictive for delete to authenticated using (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_certificate(certificate_id))));
create policy rc66_assoc_write_ins on public.student_exams as restrictive for insert to authenticated with check (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_certificate(certificate_id))));
create policy rc66_assoc_write_upd on public.student_exams as restrictive for update to authenticated using (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_certificate(certificate_id)))) with check (assoc_writable(COALESCE(assoc_of_halaqa(halaqa_id), assoc_of_student(student_id), assoc_of_certificate(certificate_id))));
