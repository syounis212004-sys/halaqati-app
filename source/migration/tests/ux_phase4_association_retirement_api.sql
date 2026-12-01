\set ON_ERROR_STOP on
-- Run after phase_four_association_retirement.sql in the disposable fixture.
\ir ../proposals/ux_phase4_association_retirement_api.sql
insert into public.profiles(id,role,is_platform_owner,active) values
 ('00000000-0000-4000-8000-000000000031','admin',true,true),
 ('00000000-0000-4000-8000-000000000032','admin',false,true),
 ('00000000-0000-4000-8000-000000000033','admin',true,false);
insert into public.associations(id) values('00000000-0000-4000-8000-000000000034');
do $acl$ begin
 if has_function_privilege('anon','public.rc_retire_association_v1(uuid)','EXECUTE')
 or has_function_privilege('authenticated','halaqati_lifecycle_private.retire_association(uuid)','EXECUTE')
 or has_table_privilege('authenticated','halaqati_lifecycle_private.association_retirement_ledger','SELECT')
 then raise exception 'retirement ACL regression'; end if;
end $acl$;
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000032',false);
do $denied$ begin
  begin
    perform public.rc_retire_association_v1('00000000-0000-4000-8000-000000000034');
    raise exception 'non-owner permitted';
  exception when insufficient_privilege then null; end;
end $denied$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000033',false);
do $inactive$ begin
  begin
    perform public.rc_retire_association_v1('00000000-0000-4000-8000-000000000034');
    raise exception 'inactive owner permitted';
  exception when insufficient_privilege then null; end;
end $inactive$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000031',false);
do $owner$ begin
  if (public.rc_retire_association_v1('00000000-0000-4000-8000-000000000034')->>'ok')::boolean is distinct from true
     or (public.rc_retire_association_v1('00000000-0000-4000-8000-000000000034')->>'already_retired')::boolean is distinct from true
  then raise exception 'owner retirement or idempotency failed'; end if;
end $owner$;
reset role;
do $post$ begin
 if not exists(select 1 from public.associations where id='00000000-0000-4000-8000-000000000034' and retired_at is not null)
 then raise exception 'retirement not persisted'; end if;
end $post$;

-- Verify the actual authenticated API on a populated association, with data and money preserved.
insert into public.associations(id) values
 ('00000000-0000-4000-8000-000000000041'),('00000000-0000-4000-8000-000000000042');
insert into public.profiles(id,association_id,role) values
 ('00000000-0000-4000-8000-000000000043','00000000-0000-4000-8000-000000000041','teacher'),
 ('00000000-0000-4000-8000-000000000044','00000000-0000-4000-8000-000000000041','guardian'),
 ('00000000-0000-4000-8000-000000000045','00000000-0000-4000-8000-000000000042','teacher');
insert into public.centers(id,association_id) values
 ('00000000-0000-4000-8000-000000000046','00000000-0000-4000-8000-000000000041');
insert into public.halaqas(id,association_id,center_id) values
 ('00000000-0000-4000-8000-000000000047','00000000-0000-4000-8000-000000000041','00000000-0000-4000-8000-000000000046');
insert into public.students(id,association_id,halaqa_id,primary_teacher_id) values
 ('00000000-0000-4000-8000-000000000048','00000000-0000-4000-8000-000000000041','00000000-0000-4000-8000-000000000047','00000000-0000-4000-8000-000000000043');
insert into public.halaqa_teachers values
 ('00000000-0000-4000-8000-000000000047','00000000-0000-4000-8000-000000000043'),
 ('00000000-0000-4000-8000-000000000047','00000000-0000-4000-8000-000000000045');
insert into public.student_guardians values
 ('00000000-0000-4000-8000-000000000048','00000000-0000-4000-8000-000000000044');
insert into public.sessions values ('00000000-0000-4000-8000-000000000049','00000000-0000-4000-8000-000000000047');
insert into public.recitation_entries values ('00000000-0000-4000-8000-000000000049','00000000-0000-4000-8000-000000000048',3);
insert into public.association_payments values ('00000000-0000-4000-8000-000000000050','00000000-0000-4000-8000-000000000041',100);
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000031',false);
do $cross$ begin
  begin
    perform public.rc_retire_association_v1('00000000-0000-4000-8000-000000000041');
    raise exception 'cross-scope retirement permitted';
  exception when check_violation then null; end;
end $cross$;
reset role;
do $atomic$ begin
  if not exists(select 1 from public.centers where id='00000000-0000-4000-8000-000000000046' and association_id='00000000-0000-4000-8000-000000000041') then
    raise exception 'partial retirement after rejected cross-scope link';
  end if;
end $atomic$;
delete from public.halaqa_teachers where teacher_id='00000000-0000-4000-8000-000000000045';
set role authenticated;
do $populated$ begin
  if (public.rc_retire_association_v1('00000000-0000-4000-8000-000000000041')->>'ok')::boolean is distinct from true then
    raise exception 'populated retirement failed';
  end if;
end $populated$;
reset role;
do $preserve$ begin
  if not exists(select 1 from public.centers where id='00000000-0000-4000-8000-000000000046' and association_id is null)
    or not exists(select 1 from public.halaqas where id='00000000-0000-4000-8000-000000000047' and association_id is null and center_id='00000000-0000-4000-8000-000000000046')
    or not exists(select 1 from public.students where id='00000000-0000-4000-8000-000000000048' and association_id is null and halaqa_id='00000000-0000-4000-8000-000000000047')
    or not exists(select 1 from public.halaqa_teachers where halaqa_id='00000000-0000-4000-8000-000000000047' and teacher_id='00000000-0000-4000-8000-000000000043')
    or not exists(select 1 from public.student_guardians where student_id='00000000-0000-4000-8000-000000000048' and guardian_id='00000000-0000-4000-8000-000000000044')
    or not exists(select 1 from public.recitation_entries where session_id='00000000-0000-4000-8000-000000000049' and student_id='00000000-0000-4000-8000-000000000048' and pages=3)
    or not exists(select 1 from public.association_payments where id='00000000-0000-4000-8000-000000000050' and association_id='00000000-0000-4000-8000-000000000041' and amount=100)
    or not exists(select 1 from public.associations where id='00000000-0000-4000-8000-000000000042' and retired_at is null)
  then raise exception 'authenticated API failed preservation'; end if;
end $preserve$;
