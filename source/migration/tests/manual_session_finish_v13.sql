\set ON_ERROR_STOP on
-- Disposable database only; model the existing transition permission/locking contract.
create role anon;
create role authenticated;
create schema auth;
create function auth.uid() returns uuid language sql stable as $$select '00000000-0000-0000-0000-000000000099'::uuid$$;
create table public.sessions(id uuid primary key,halaqa_id uuid,session_type text,status text);
create table public.students(id uuid primary key,halaqa_id uuid,status text);
create table public.student_halaqa_memberships(student_id uuid,halaqa_id uuid,status text);
create table public.attendance_records(session_id uuid,student_id uuid,status text,recorded_by uuid,unique(session_id,student_id));
create table public.recitation_entries(session_id uuid,student_id uuid);
create table public.student_daily_notes(session_id uuid,student_id uuid,participation text,created_by uuid,teacher_comment text,behavior_score int,unique(session_id,student_id));
create function public.rc_transition_session_v12(p_session_id uuid,p_expected_status text,p_status text)
returns jsonb language plpgsql security invoker as $$
declare s public.sessions%rowtype;
begin
    if current_setting('fixture.denied',true)='yes' then raise exception 'denied' using errcode='42501'; end if;
    select * into s from public.sessions where id=p_session_id for update;
    if s.status not in (p_expected_status,p_status) then raise exception 'conflict'; end if;
    update public.sessions set status=p_status where id=p_session_id returning * into s;
    return jsonb_build_object('ok',true,'session',to_jsonb(s));
end $$;
\ir ../proposals/manual_session_finish_v13.sql
do $$
declare h uuid := '00000000-0000-0000-0000-000000000001';
    other_h uuid := '00000000-0000-0000-0000-000000000002';
    s uuid := '00000000-0000-0000-0000-000000000003';
    lesson uuid := '00000000-0000-0000-0000-000000000004';
    a uuid := '00000000-0000-0000-0000-000000000010';
    b uuid := '00000000-0000-0000-0000-000000000011';
    c uuid := '00000000-0000-0000-0000-000000000012';
    d uuid := '00000000-0000-0000-0000-000000000013';
    e uuid := '00000000-0000-0000-0000-000000000014';
    f uuid := '00000000-0000-0000-0000-000000000015';
    g uuid := '00000000-0000-0000-0000-000000000016';
    result jsonb;
begin
    insert into sessions values(s,h,'sard','open'),(lesson,h,'lesson','open');
    insert into students values(a,h,'active'),(b,h,'active'),(c,h,'active'),(d,h,'active'),(e,other_h,'active'),(f,other_h,'active'),(g,h,'inactive');
    insert into student_halaqa_memberships values(e,h,'active');
    insert into attendance_records values(s,b,'present',null),(s,c,'late',null),(s,d,'excused',null),(lesson,b,'present',null);
    insert into recitation_entries values(s,c);
    insert into student_daily_notes values(s,b,null,null,'keep',4);
    perform set_config('fixture.denied','yes',true);
    begin
        perform public.rc_finish_session_v13(s,'open');
        raise exception 'unauthorized completion succeeded';
    exception when insufficient_privilege then null; end;
    perform set_config('fixture.denied','no',true);
    if (select status from sessions where id=s)<>'open' then raise exception 'unauthorized closure'; end if;
    result:=public.rc_finish_session_v13(s,'open');
    if (result->>'auto_absent')::int<>2 or (result->>'auto_not_recited')::int<>1 then raise exception 'incorrect closure counts: %',result; end if;
    if (select status from attendance_records where session_id=s and student_id=a)<>'absent'
       or (select status from attendance_records where session_id=s and student_id=b)<>'present'
       or (select status from attendance_records where session_id=s and student_id=d)<>'excused'
       or exists(select 1 from attendance_records where session_id=s and student_id in (f,g)) then raise exception 'attendance changed incorrectly'; end if;
    if not exists(select 1 from student_daily_notes where session_id=s and student_id=b and participation='halaqati:not_recited' and teacher_comment='keep' and behavior_score=4)
       or exists(select 1 from student_daily_notes where session_id=s and student_id=c) then raise exception 'recitation or notes changed incorrectly'; end if;
    perform public.rc_finish_session_v13(s,'open');
    if (select count(*) from attendance_records where session_id=s)<>5 then raise exception 'retry duplicated attendance'; end if;
    perform public.rc_finish_session_v13(lesson,'open');
    if exists(select 1 from student_daily_notes where session_id=lesson) then raise exception 'educational session got recitation markers'; end if;
    if has_function_privilege('anon','public.rc_finish_session_v13(uuid,text)','EXECUTE') then raise exception 'anonymous execution'; end if;
end $$;
