\set ON_ERROR_STOP on
-- Disposable PostgreSQL, synthetic accounts/children only. Never production.
do $$ begin
  if current_database() <> 'guardian_competition_fixture' then raise exception 'fixture DB only'; end if;
  if not exists(select 1 from pg_roles where rolname='authenticated') then create role authenticated; end if;
end $$;
create schema auth;
create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('fixture.actor',true),'')::uuid $$;
create type public.app_role as enum ('guardian','teacher','admin');
create type public.activity_type as enum ('new_hifz','review_near','review_far','tilawah','sard','test','tathbit');
create table public.profiles(id uuid primary key, role public.app_role, active bool, approval_status text, frozen bool);
create table public.halaqas(id uuid primary key,name text,center_id uuid,association_id uuid,active bool default true);
create table public.student_categories(id uuid primary key,name text);
create table public.students(id uuid primary key,full_name text,status text,track_code text,halaqa_id uuid,category_id uuid);
create table public.student_guardians(student_id uuid,guardian_id uuid,primary key(student_id,guardian_id));
create table public.sessions(id uuid primary key,halaqa_id uuid,status text,session_date date);
create table public.recitation_entries(student_id uuid,session_id uuid,activity_type public.activity_type,pages_count numeric,points numeric);
create function public."current_role"() returns app_role language sql stable security definer set search_path to '' as $$
select role from public.profiles where id=auth.uid() and active=true and approval_status='approved' and coalesce(frozen,false)=false
$$;
create function public.fixture_uuid(i integer) returns uuid language sql immutable as $$select ('00000000-0000-4000-8000-'||lpad(i::text,12,'0'))::uuid$$;
insert into profiles values (fixture_uuid(100),'guardian',true,'approved',false),(fixture_uuid(101),'guardian',false,'pending',false),(fixture_uuid(102),'guardian',true,'approved',false);
insert into halaqas values (fixture_uuid(1),'A',fixture_uuid(50),fixture_uuid(70),true),(fixture_uuid(2),'B',fixture_uuid(50),fixture_uuid(70),true),
(fixture_uuid(3),'other center',fixture_uuid(51),fixture_uuid(70),true),(fixture_uuid(4),'other association',fixture_uuid(50),fixture_uuid(71),true),
(fixture_uuid(5),'independent A',null,null,true),(fixture_uuid(6),'independent B',null,null,true);
insert into student_categories values(fixture_uuid(80),'category');
insert into students values
(fixture_uuid(10),'child','active','general_hifz',fixture_uuid(1),fixture_uuid(80)),
(fixture_uuid(11),'peer A','active','general_hifz',fixture_uuid(1),fixture_uuid(80)),
(fixture_uuid(12),'peer B','active','general_hifz',fixture_uuid(2),null),
(fixture_uuid(13),'other center','active','general_hifz',fixture_uuid(3),null),
(fixture_uuid(14),'other association','active','general_hifz',fixture_uuid(4),null),
(fixture_uuid(15),'independent child','active','general_hifz',fixture_uuid(5),null),
(fixture_uuid(16),'independent peer','active','general_hifz',fixture_uuid(5),null),
(fixture_uuid(17),'independent other','active','general_hifz',fixture_uuid(6),null);
insert into student_guardians values (fixture_uuid(10),fixture_uuid(100)),(fixture_uuid(15),fixture_uuid(100)),(fixture_uuid(10),fixture_uuid(101));
insert into sessions select fixture_uuid(200+i),fixture_uuid(i),'closed',current_date from generate_series(1,6) i;
insert into recitation_entries values
(fixture_uuid(10),fixture_uuid(201),'new_hifz',5,5),
(fixture_uuid(11),fixture_uuid(201),'new_hifz',6,10),
(fixture_uuid(12),fixture_uuid(202),'new_hifz',2,2),
(fixture_uuid(13),fixture_uuid(203),'new_hifz',100,100),
(fixture_uuid(14),fixture_uuid(204),'new_hifz',100,100),
(fixture_uuid(15),fixture_uuid(205),'new_hifz',3,3),
(fixture_uuid(16),fixture_uuid(205),'new_hifz',4,4),
(fixture_uuid(17),fixture_uuid(206),'new_hifz',100,100),
(fixture_uuid(10),fixture_uuid(204),'new_hifz',100,100);
CREATE OR REPLACE FUNCTION public.guardian_competition_board_range(p_student_id uuid, p_track text DEFAULT 'hifz'::text, p_scope text DEFAULT 'center'::text, p_from date DEFAULT CURRENT_DATE, p_to date DEFAULT CURRENT_DATE)
 RETURNS TABLE(rank_no integer, total_students integer, student_id uuid, full_name text, category_name text, halaqa_name text, pages numeric, points numeric, is_my_child boolean, avg_pages numeric)
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_role public.app_role; v_category uuid; v_halaqa uuid; v_program text;
begin
  v_role := public.current_role();
  if v_role is distinct from 'guardian'::public.app_role then raise exception 'guardian access only'; end if;
  if p_from is null or p_to is null or p_from > p_to then raise exception 'invalid date range'; end if;
  if not exists (select 1 from public.student_guardians sg join public.students s0 on s0.id = sg.student_id
                  where sg.student_id = p_student_id and sg.guardian_id = auth.uid() and s0.status = 'active') then
    raise exception 'student is not linked to this guardian';
  end if;
  if p_scope not in ('center','category','halaqa') then raise exception 'invalid scope'; end if;

  select s0.category_id, s0.halaqa_id, case when s0.track_code = 'tathbit' then 'tathbit' else 'general_hifz' end
    into v_category, v_halaqa, v_program from public.students s0 where s0.id = p_student_id;

  -- The program track is the student's own; tathbit students only compete in tathbit.
  if v_program = 'tathbit' then p_track := 'tathbit';
  elsif p_track not in ('hifz','review','sard') then raise exception 'invalid track';
  end if;
  if p_scope = 'category' and v_category is null then return; end if;

  return query
  with eligible as (
    select s0.id, s0.full_name, c.name as cat_name, h.name as hq_name
      from public.students s0
      left join public.student_categories c on c.id = s0.category_id
      join public.halaqas h on h.id = s0.halaqa_id
     where s0.status = 'active'
       and (case when s0.track_code = 'tathbit' then 'tathbit' else 'general_hifz' end) = v_program
       and (p_scope = 'center' or (p_scope = 'category' and s0.category_id = v_category)
            or (p_scope = 'halaqa' and s0.halaqa_id = v_halaqa))
  ), scored as (
    select e.id as sid, e.full_name as sname, e.cat_name, e.hq_name,
           coalesce(sum(case when se.id is not null and (
                 (p_track = 'hifz' and r.activity_type = 'new_hifz'::public.activity_type)
              or (p_track = 'review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type))
              or (p_track = 'sard' and r.activity_type = 'sard'::public.activity_type)
              or (p_track = 'tathbit' and r.activity_type::text <> 'test'))
             then r.pages_count else 0 end),0)::numeric as pg,
           coalesce(sum(case when se.id is not null and (
                 (p_track = 'hifz' and r.activity_type = 'new_hifz'::public.activity_type)
              or (p_track = 'review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type))
              or (p_track = 'sard' and r.activity_type = 'sard'::public.activity_type)
              or (p_track = 'tathbit' and r.activity_type::text <> 'test'))
             then r.points else 0 end),0)::numeric as pts
      from eligible e
      left join public.recitation_entries r on r.student_id = e.id
      left join public.sessions se on se.id = r.session_id and se.status <> 'cancelled'
           and se.session_date between p_from and p_to
     group by e.id, e.full_name, e.cat_name, e.hq_name
  ), ranked as (
    select sc.*, row_number() over(order by sc.pts desc, sc.pg desc, sc.sname asc)::int as rn,
           count(*) over()::int as cnt, avg(sc.pg) over()::numeric as avpg
      from scored sc
  ), mine as (select rr.rn as my_rank from ranked rr where rr.sid = p_student_id)
  select rr.rn, rr.cnt, rr.sid, rr.sname, rr.cat_name, rr.hq_name, rr.pg, rr.pts, (rr.sid = p_student_id), round(rr.avpg,2)
    from ranked rr cross join mine mm
   where rr.rn <= 5 or abs(rr.rn - mm.my_rank) <= 2
   order by rr.rn;
end;
$function$;
revoke all on function public.guardian_competition_board_range(uuid,text,text,date,date) from public;
grant execute on function public.guardian_competition_board_range(uuid,text,text,date,date) to authenticated;
set role authenticated;
select set_config('fixture.actor', fixture_uuid(100)::text,false);
do $$begin
 if (select count(*) from guardian_competition_board_range(fixture_uuid(10),'hifz','center',current_date,current_date) where student_id<>fixture_uuid(10))=0 then raise exception 'RED fixture failed to reproduce peer leak'; end if;
 raise notice 'RED previous guardian competition endpoint exposed unlinked peers';
end$$;
reset role;
CREATE OR REPLACE FUNCTION public.guardian_competition_board_range(p_student_id uuid, p_track text DEFAULT 'hifz'::text, p_scope text DEFAULT 'center'::text, p_from date DEFAULT CURRENT_DATE, p_to date DEFAULT CURRENT_DATE)
 RETURNS TABLE(rank_no integer, total_students integer, student_id uuid, full_name text, category_name text, halaqa_name text, pages numeric, points numeric, is_my_child boolean, avg_pages numeric)
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_role public.app_role; v_category uuid; v_halaqa uuid; v_program text; v_center uuid; v_assoc uuid;
begin
  v_role := public.current_role();
  if v_role is distinct from 'guardian'::public.app_role then raise exception 'guardian access only' using errcode='42501'; end if;
  if p_from is null or p_to is null or p_from > p_to then raise exception 'invalid date range'; end if;
  if not exists (select 1 from public.student_guardians sg join public.students s0 on s0.id = sg.student_id
                  where sg.student_id = p_student_id and sg.guardian_id = auth.uid() and s0.status = 'active') then
    raise exception 'student is not linked to this guardian' using errcode='42501';
  end if;
  if p_scope is null or p_scope not in ('center','category','halaqa') then raise exception 'invalid scope'; end if;

  select s0.category_id, s0.halaqa_id, case when s0.track_code = 'tathbit' then 'tathbit' else 'general_hifz' end
    into v_category, v_halaqa, v_program from public.students s0 where s0.id = p_student_id;
  select h.center_id, h.association_id into v_center, v_assoc from public.halaqas h where h.id = v_halaqa and h.active;
  if not found then return; end if;

  -- The program track is the student's own; tathbit students only compete in tathbit.
  if v_program = 'tathbit' then p_track := 'tathbit';
  elsif p_track is null or p_track not in ('hifz','review','sard') then raise exception 'invalid track';
  end if;
  if p_scope = 'category' and v_category is null then return; end if;

  return query
  with eligible as (
    select s0.id, s0.full_name, s0.halaqa_id as home_halaqa_id, c.name as cat_name, h.name as hq_name
      from public.students s0
      left join public.student_categories c on c.id = s0.category_id
      join public.halaqas h on h.id = s0.halaqa_id
     where s0.status = 'active' and h.active
       and h.association_id is not distinct from v_assoc
       and (case when s0.track_code = 'tathbit' then 'tathbit' else 'general_hifz' end) = v_program
       and ((p_scope = 'center' and ((v_center is not null and h.center_id = v_center) or (v_center is null and h.id = v_halaqa)))
            or (p_scope = 'category' and s0.category_id = v_category and h.id = v_halaqa)
            or (p_scope = 'halaqa' and h.id = v_halaqa))
  ), scored as (
    select e.id as sid, e.full_name as sname, e.cat_name, e.hq_name,
           coalesce(sum(case when se.id is not null and (
                 (p_track = 'hifz' and r.activity_type = 'new_hifz'::public.activity_type)
              or (p_track = 'review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type))
              or (p_track = 'sard' and r.activity_type = 'sard'::public.activity_type)
              or (p_track = 'tathbit' and r.activity_type::text <> 'test'))
             then r.pages_count else 0 end),0)::numeric as pg,
           coalesce(sum(case when se.id is not null and (
                 (p_track = 'hifz' and r.activity_type = 'new_hifz'::public.activity_type)
              or (p_track = 'review' and r.activity_type in ('review_near'::public.activity_type,'review_far'::public.activity_type,'tilawah'::public.activity_type))
              or (p_track = 'sard' and r.activity_type = 'sard'::public.activity_type)
              or (p_track = 'tathbit' and r.activity_type::text <> 'test'))
             then r.points else 0 end),0)::numeric as pts
      from eligible e
      left join public.recitation_entries r on r.student_id = e.id
      left join public.sessions se on se.id = r.session_id and se.status <> 'cancelled' and se.halaqa_id = e.home_halaqa_id
           and se.session_date between p_from and p_to
     group by e.id, e.full_name, e.cat_name, e.hq_name
  ), ranked as (
    select sc.*, row_number() over(order by sc.pts desc, sc.pg desc, sc.sname asc, sc.sid asc)::int as rn,
           count(*) over()::int as cnt, avg(sc.pg) over()::numeric as avpg
      from scored sc
  )
  -- Compute the exact rank across the correctly scoped cohort, but never expose peer rows.
  select rr.rn, rr.cnt, rr.sid, rr.sname, rr.cat_name, rr.hq_name, rr.pg, rr.pts, true, round(rr.avpg,2)
    from ranked rr
   where rr.sid = p_student_id;
end;
$function$;
-- Replace same signature, preserving grant.
set role authenticated;
select set_config('fixture.actor', fixture_uuid(100)::text,false);
do $$ declare v record; begin
 select * into strict v from guardian_competition_board_range(fixture_uuid(10),'hifz','center',current_date,current_date);
 if v.student_id<>fixture_uuid(10) or not v.is_my_child or v.total_students<>3 or v.rank_no<>2 or v.pages<>5 or v.points<>5 or v.avg_pages<>4.33 then raise exception 'center own rank or cohort changed: %',v; end if;
 select * into strict v from guardian_competition_board_range(fixture_uuid(10),'hifz','halaqa',current_date,current_date);
 if v.total_students<>2 or v.rank_no<>2 or v.avg_pages<>5.50 then raise exception 'halaqa own rank bug: %',v; end if;
 select * into strict v from guardian_competition_board_range(fixture_uuid(10),'hifz','category',current_date,current_date);
 if v.total_students<>2 or v.rank_no<>2 or v.avg_pages<>5.50 then raise exception 'category own rank bug: %',v; end if;
 select * into strict v from guardian_competition_board_range(fixture_uuid(15),'hifz','center',current_date,current_date);
 if v.total_students<>2 or v.rank_no<>2 or v.avg_pages<>3.50 then raise exception 'independent no-center fallback bug: %',v; end if;
 begin
  perform * from guardian_competition_board_range(fixture_uuid(11),'hifz','center',current_date,current_date);
  raise exception 'unlinked peer access';
 exception when insufficient_privilege then null; end;
 raise notice 'PASS only own rank, exact center/association/category/halaqa, independent center fallback, peer denial';
end$$;
select set_config('fixture.actor',fixture_uuid(101)::text,false);
do $$begin
 begin
  perform * from guardian_competition_board_range(fixture_uuid(10),'hifz','center',current_date,current_date);
  raise exception 'pending guardian accessed child before approval';
 exception when insufficient_privilege then null; end;
end$$;
reset role;
delete from student_guardians where student_id=fixture_uuid(10) and guardian_id=fixture_uuid(100);
set role authenticated;
select set_config('fixture.actor',fixture_uuid(100)::text,false);
do $$begin
 begin
  perform * from guardian_competition_board_range(fixture_uuid(10),'hifz','center',current_date,current_date);
  raise exception 'unlinked guardian retained access';
 exception when insufficient_privilege then null; end;
 raise notice 'PASS pending and unlink revoke access';
end$$;
reset role;
