\set ON_ERROR_STOP on
-- New standalone PG17 fixture; no prior report regression suite.
create role anon;
create role authenticated;
create table public.sessions(id uuid primary key,halaqa_id uuid not null,session_date date not null,session_type text not null,status text not null,activity_data jsonb default '{}');
create table public.students(id uuid primary key,halaqa_id uuid,status text);
create table public.student_halaqa_memberships(student_id uuid,halaqa_id uuid,status text);
create function public.fx(n integer) returns uuid language sql immutable as $$select ('00000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid$$;
insert into public.students values(fx(21),fx(11),'active'),(fx(22),fx(12),'active'),(fx(23),fx(11),'withdrawn'),(fx(24),fx(12),'active');
insert into public.student_halaqa_memberships values(fx(22),fx(11),'active'),(fx(21),fx(11),'active'),(fx(24),fx(11),'completed');
-- Predates installation: no artificial backfill.
insert into public.sessions values(fx(31),fx(11),'2026-08-24','tasmee','closed','{}');
\ir ../proposals/report_v2_session_close_roster.sql
do $new$
declare today date:=(clock_timestamp() at time zone 'Asia/Gaza')::date; r jsonb; before_count integer;
begin
 if halaqati_report_v2_private.close_roster_at(fx(31))->>'state' is distinct from 'unknown' then raise exception 'history invented'; end if;
 insert into public.sessions values(fx(32),fx(11),today,'tasmee','open','{}');
 update public.sessions set status='closed' where id=fx(32);
 r:=halaqati_report_v2_private.close_roster_at(fx(32));
 if r->>'state' is distinct from 'observed_at_close' or jsonb_array_length(r->'roster')<>2
 or r#>>'{roster,0,studentId}' is distinct from fx(21)::text or r#>>'{roster,0,primary}' is distinct from 'true'
 or r#>>'{roster,1,studentId}' is distinct from fx(22)::text or r#>>'{roster,1,secondary}' is distinct from 'true'
 or r->>'historicalObligation' is distinct from 'unknown' or r->>'official' is distinct from 'false'
 then raise exception 'close roster mismatch: %',r; end if;
 update public.students set halaqa_id=fx(12) where id=fx(21);
 delete from public.student_halaqa_memberships where student_id=fx(21);
 if halaqati_report_v2_private.close_roster_at(fx(32)) is distinct from r then raise exception 'transfer rewrote snapshot'; end if;
 update public.sessions set status='open' where id=fx(32);
 if halaqati_report_v2_private.close_roster_at(fx(32))->>'state' is distinct from 'unknown' then raise exception 'reopened snapshot still current'; end if;
 update public.sessions set status='closed' where id=fx(32);
 if jsonb_array_length(halaqati_report_v2_private.close_roster_at(fx(32))->'roster')<>1 then raise exception 'reclose not captured'; end if;
 update public.sessions set session_date=today-1 where id=fx(32);
 if halaqati_report_v2_private.close_roster_at(fx(32))->>'state' is distinct from 'unknown' then raise exception 'identity changed snapshot reused'; end if;
 insert into public.sessions values(fx(33),fx(11),today-1,'tasmee','open','{}');
 update public.sessions set status='closed' where id=fx(33);
 if halaqati_report_v2_private.close_roster_at(fx(33))->>'state' is distinct from 'unknown' then raise exception 'late sync invented history'; end if;
 insert into public.sessions values(fx(34),fx(11),today,'tasmee','closed','{}');
 if halaqati_report_v2_private.close_roster_at(fx(34))->>'state' is distinct from 'unknown' then raise exception 'imported closed snapshot invented'; end if;
 select count(*) into before_count from halaqati_report_v2_private.session_close_roster;
 begin
  insert into public.sessions values(fx(35),fx(11),today,'tasmee','open','{}');
  update public.sessions set status='closed' where id=fx(35);
  raise exception using errcode='P0002';
 exception when no_data_found then null; end;
 if (select count(*) from halaqati_report_v2_private.session_close_roster)<>before_count then raise exception 'rollback not atomic'; end if;
 begin
  delete from halaqati_report_v2_private.session_close_roster;
  raise exception 'snapshot deletion accepted';
 exception when object_not_in_prerequisite_state then null; end;
 if has_table_privilege('authenticated','halaqati_report_v2_private.session_close_roster','SELECT')
 or has_function_privilege('authenticated','halaqati_report_v2_private.capture_close_roster()','EXECUTE')
 or has_function_privilege('anon','halaqati_report_v2_private.close_roster_at(uuid)','EXECUTE') then raise exception 'private roster leaked'; end if;
end $new$;
select 'PASS new close roster: exact v13 membership rule, immutable transfers, reopen/reclose, identity change, delayed close, rollback and ACL';
