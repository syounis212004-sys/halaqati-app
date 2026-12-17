-- All checks run as the real non-owner fixture role, not an owner bypassing RLS.
set role authenticated;
select set_config('fixture.actor','10000000-0000-0000-0000-000000000001',false);
do $test$
declare h uuid:='20000000-0000-0000-0000-000000000001'; proof jsonb; token text;
begin
 proof:=public.report_v2_recorded_attendance_evidence(h,'2026-12-10','2026-12-10');
 if proof is null or proof->>'official' is distinct from 'false' or proof->>'scope' is distinct from 'recorded_visible_rows_only'
    or jsonb_array_length(proof->'rows') is distinct from 1 or proof#>>'{rows,0,status}' is distinct from 'present'
    or proof#>>'{rows,0,session_id}' is distinct from '40000000-0000-0000-0000-000000000001' then
   raise exception 'bad recorded evidence: %',proof;
 end if;
 token:=proof->>'evidence_digest';
 if length(token) is distinct from 64 or public.report_v2_recorded_attendance_evidence(h,'2026-12-10','2026-12-10')->>'evidence_digest' is distinct from token then raise exception 'digest not deterministic'; end if;
 if public.report_v2_recorded_attendance_evidence(h,'2026-12-11','2026-12-11')->>'row_count' is distinct from '0' then raise exception 'authorized empty evidence not recognized'; end if;
 if public.report_v2_recorded_attendance_evidence('20000000-0000-0000-0000-000000000002','2026-12-10','2026-12-10') is not null then raise exception 'foreign scope'; end if;
 if public.report_v2_recorded_attendance_evidence(h,'2026-12-11','2026-12-10') is not null then raise exception 'reversed period'; end if;
 perform set_config('fixture.digest',token,false);
 perform set_config('fixture.actor','10000000-0000-0000-0000-000000000002',false);
 if coalesce(public.report_v2_recorded_attendance_evidence(h,'2026-12-10','2026-12-10')->>'evidence_digest',token)=token then raise exception 'cross-account digest reusable'; end if;
 perform set_config('fixture.actor','10000000-0000-0000-0000-000000000003',false);
 if public.report_v2_recorded_attendance_evidence(h,'2026-12-10','2026-12-10') is not null then raise exception 'guardian allowed'; end if;
 perform set_config('fixture.actor','10000000-0000-0000-0000-000000000004',false);
 if public.report_v2_recorded_attendance_evidence(h,'2026-12-10','2026-12-10') is not null then raise exception 'frozen allowed'; end if;
end $test$;
reset role;
update public.attendance_records set status='late' where id='50000000-0000-0000-0000-000000000001';
set role authenticated;
select set_config('fixture.actor','10000000-0000-0000-0000-000000000001',false);
do $test$ begin
 if coalesce(public.report_v2_recorded_attendance_evidence('20000000-0000-0000-0000-000000000001','2026-12-10','2026-12-10')->>'evidence_digest',current_setting('fixture.digest'))=current_setting('fixture.digest') then raise exception 'stale digest'; end if;
end $test$;
reset role;
delete from public.staff_scope where actor='10000000-0000-0000-0000-000000000001';
set role authenticated;
do $test$ begin
 if public.report_v2_recorded_attendance_evidence('20000000-0000-0000-0000-000000000001','2026-12-10','2026-12-10') is not null then raise exception 'revoked access'; end if;
end $test$;
reset role;
do $test$ begin
 if has_function_privilege('anon','public.report_v2_recorded_attendance_evidence(uuid,date,date)','execute') then raise exception 'anon execute'; end if;
 if (select prosecdef from pg_proc where oid='public.report_v2_recorded_attendance_evidence(uuid,date,date)'::regprocedure) then raise exception 'definer bypass'; end if;
end $test$;
-- Oversized or malformed evidence is unavailable, never a truncated "complete" snapshot.
insert into public.attendance_records
select ('60000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid,
       '40000000-0000-0000-0000-000000000001',
       '30000000-0000-0000-0000-000000000001','present'
from generate_series(1,1000) g(n);
set role authenticated;
select set_config('fixture.actor','10000000-0000-0000-0000-000000000002',false);
do $test$ begin
 if public.report_v2_recorded_attendance_evidence('20000000-0000-0000-0000-000000000001','2026-12-10','2026-12-10') is not null then raise exception 'truncated evidence certified'; end if;
 if public.report_v2_recorded_attendance_evidence('20000000-0000-0000-0000-000000000001','2026-01-01','2027-01-02') is not null then raise exception 'unbounded date range'; end if;
end $test$;
reset role;
delete from public.attendance_records where id::text like '60000000-%';
update public.attendance_records set status='unknown' where id='50000000-0000-0000-0000-000000000001';
set role authenticated;
do $test$ begin
 if public.report_v2_recorded_attendance_evidence('20000000-0000-0000-0000-000000000001','2026-12-10','2026-12-10') is not null then raise exception 'malformed evidence certified'; end if;
end $test$;
reset role;
