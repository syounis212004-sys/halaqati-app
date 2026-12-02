\set ON_ERROR_STOP on
\ir monthly_awards_v2_policy.sql
\ir ../proposals/monthly_awards_v2_preview.sql
insert into public.profiles values
 ('00000000-0000-4000-8000-000000000005','guardian',true,false,'approved',false,null,null),
 ('00000000-0000-4000-8000-000000000006','observer',true,false,'approved',false,null,null),
 ('00000000-0000-4000-8000-000000000007','observer',true,false,'approved',false,null,null);
insert into public.halaqa_teachers values ('00000000-0000-4000-8000-000000000011','00000000-0000-4000-8000-000000000003');
insert into public.donor_halaqas values ('00000000-0000-4000-8000-000000000006','00000000-0000-4000-8000-000000000011',true);
insert into public.students values
 ('00000000-0000-4000-8000-000000000021','A','00000000-0000-4000-8000-000000000011',null,'general_hifz','active',null,current_date-100),
 ('00000000-0000-4000-8000-000000000022','B','00000000-0000-4000-8000-000000000011',null,'general_hifz','active',null,current_date-100);
insert into public.student_guardians values ('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000005');
insert into public.smart_plans(id,student_id,halaqa_id,scope_type,plan_type,legacy,updated_at) values
 ('00000000-0000-4000-8000-000000000031','00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011','student','hifz',false,now());
insert into public.smart_plan_phases
select '00000000-0000-4000-8000-000000000032'::uuid,'00000000-0000-4000-8000-000000000031'::uuid,'hifz',(date_trunc('month',current_date)-interval '1 month')::date,(date_trunc('month',current_date)-interval '1 day')::date,10,'completed'
union all select '00000000-0000-4000-8000-000000000033','00000000-0000-4000-8000-000000000031','sard',(date_trunc('month',current_date)-interval '1 month')::date,(date_trunc('month',current_date)-interval '1 day')::date,10,'completed';
insert into public.smart_plan_phase_states(phase_id,student_id,status,frozen_completed_pages,frozen_target_pages) values
 ('00000000-0000-4000-8000-000000000032','00000000-0000-4000-8000-000000000021','completed',9,10),
 ('00000000-0000-4000-8000-000000000033','00000000-0000-4000-8000-000000000021','completed',10,10);
insert into public.sessions values ('00000000-0000-4000-8000-000000000041','00000000-0000-4000-8000-000000000011',(date_trunc('month',current_date)-interval '1 month')::date,'closed');
insert into public.attendance_records values
 ('00000000-0000-4000-8000-000000000041','00000000-0000-4000-8000-000000000021','present'),
 ('00000000-0000-4000-8000-000000000041','00000000-0000-4000-8000-000000000022','present');
insert into public.student_daily_notes values ('00000000-0000-4000-8000-000000000041','00000000-0000-4000-8000-000000000021','excellent',5);
insert into public.recitation_entries values
 ('00000000-0000-4000-8000-000000000051','00000000-0000-4000-8000-000000000041','00000000-0000-4000-8000-000000000021','new_hifz',100,'excellent',9);
set role authenticated;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000001',false);
do $compute$
declare m date:=(date_trunc('month',current_date)-interval '1 month')::date;
 h uuid:='00000000-0000-4000-8000-000000000011'; p jsonb; r bigint; row_a jsonb; row_b jsonb;
begin
 p:=public.rc_awards_v2_compute(m,h,'general_hifz',null,null);
 r:=(p->>'run_id')::bigint;
 select x into row_a from jsonb_array_elements(p->'rows') x where x->>'name'='A';
 select x into row_b from jsonb_array_elements(p->'rows') x where x->>'name'='B';
 if r is null or jsonb_array_length(p->'rows')<>2 or row_a->'grade'->>'state'<>'eligible' or (row_a->'grade'->>'score')::numeric<>96 or row_b->'grade'->>'state'<>'incomplete' or row_b->'grade'->'score'<>'null'::jsonb then raise exception 'unexpected draft %',p; end if;
 begin perform public.rc_awards_v2_review(m,h,'general_hifz',r,'approve',null,'approve reviewed'); raise exception 'incomplete approval allowed'; exception when object_not_in_prerequisite_state then null; end;
 p:=public.rc_awards_v2_review(m,h,'general_hifz',r,'exclude','00000000-0000-4000-8000-000000000022','missing evidence reviewed');
 r:=(p->>'run_id')::bigint;
 if not exists(select 1 from jsonb_array_elements(p->'rows') x where x->>'name'='B' and x->'grade'->>'state'='excluded') then raise exception 'exclusion not reflected'; end if;
 p:=public.rc_awards_v2_review(m,h,'general_hifz',r,'restore','00000000-0000-4000-8000-000000000022','restore for review');
 r:=(p->>'run_id')::bigint;
 if not exists(select 1 from jsonb_array_elements(p->'rows') x where x->>'name'='B' and x->'grade'->>'state'='incomplete') then raise exception 'restore not reflected'; end if;
 p:=public.rc_awards_v2_review(m,h,'general_hifz',r,'exclude','00000000-0000-4000-8000-000000000022','missing evidence reviewed');
 r:=(p->>'run_id')::bigint;
 p:=public.rc_awards_v2_review(m,h,'general_hifz',r,'approve',null,'approved reviewed scope');
 if p->>'status'<>'approved' then raise exception 'approval failed'; end if;
 perform set_config('fixture.approved',r::text,false);
 begin perform public.rc_awards_v2_compute(m,h,'general_hifz',r,null); raise exception 'approved overwrite allowed'; exception when object_not_in_prerequisite_state then null; end;
 p:=public.rc_awards_v2_compute(m,h,'general_hifz',r,'correction requested');
 if p->>'status'<>'draft' or (p->>'run_id')::bigint=r then raise exception 'reopen did not create revision'; end if;
 perform set_config('fixture.draft',p->>'run_id',false);
end $compute$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000003',false);
do $staff$
declare m date:=(date_trunc('month',current_date)-interval '1 month')::date; h uuid:='00000000-0000-4000-8000-000000000011'; r bigint:=current_setting('fixture.draft')::bigint;
begin
 if (public.rc_awards_v2_snapshot(m,h,'general_hifz')->>'run_id')::bigint<>r then raise exception 'staff draft scope failed'; end if;
 perform public.rc_awards_v2_review(m,h,'general_hifz',r,'suggest','00000000-0000-4000-8000-000000000021','check evidence');
 begin perform public.rc_awards_v2_review(m,h,'general_hifz',r,'approve',null,'attempt approval'); raise exception 'staff approved'; exception when insufficient_privilege then null; end;
end $staff$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000005',false);
do $guardian$
declare p jsonb;
begin
 p:=public.rc_awards_v2_snapshot((date_trunc('month',current_date)-interval '1 month')::date,'00000000-0000-4000-8000-000000000011','general_hifz');
 if jsonb_array_length(p->'rows')<>1 or p->'rows'->0->>'name'<>'A' or (p->>'run_id')::bigint<>current_setting('fixture.approved')::bigint then raise exception 'guardian leaked other rows or draft'; end if;
 begin perform public.rc_awards_v2_snapshot((date_trunc('month',current_date)-interval '1 month')::date,'00000000-0000-4000-8000-000000000012','program'); raise exception 'guardian unrelated scope'; exception when insufficient_privilege then null; end;
end $guardian$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000006',false);
do $donor$
declare p jsonb;
begin
 p:=public.rc_awards_v2_snapshot((date_trunc('month',current_date)-interval '1 month')::date,'00000000-0000-4000-8000-000000000011','general_hifz');
 if jsonb_array_length(p->'rows')<>1 or p->'rows'->0->>'name'<>'A' or p->'rows'->0->'metrics'<>'null'::jsonb or p::text like '%phone%' then raise exception 'donor leakage'; end if;
end $donor$;
select set_config('fixture.actor','00000000-0000-4000-8000-000000000007',false);
do $unassigned$ begin
 begin perform public.rc_awards_v2_snapshot((date_trunc('month',current_date)-interval '1 month')::date,'00000000-0000-4000-8000-000000000011','general_hifz'); raise exception 'unassigned donor admitted'; exception when insufficient_privilege then null; end;
end $unassigned$;
reset role;
do $history$ begin
 if not exists(select 1 from halaqati_awards_private.runs where id=current_setting('fixture.approved')::bigint and status='approved') then raise exception 'approved snapshot lost'; end if;
 if has_table_privilege('authenticated','halaqati_awards_private.results','SELECT') or has_function_privilege('anon','public.rc_awards_v2_snapshot(date,uuid,text)','EXECUTE') then raise exception 'results ACL failed'; end if;
end $history$;
