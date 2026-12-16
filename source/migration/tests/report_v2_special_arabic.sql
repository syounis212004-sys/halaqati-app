\set ON_ERROR_STOP on
\ir report_v2_atomic_special_candidate.sql
update public.smart_plans set target_pages=20.500 where id=public.fixture_id(181);
create temporary table before_ar as
select oid,proowner,proacl,proconfig,prosecdef,provolatile from pg_proc
where oid='public.report_v2_atomic_special_candidate(uuid,date,date,text,text,text)'::regprocedure;
set role authenticated;
select set_config('fixture.actor',public.fixture_id(1)::text,false);
create temporary table original as
select family,public.report_v2_atomic_special_candidate(public.fixture_id(11),'2026-11-01','2026-11-30','all','all',family) as body
from unnest(array['plans','awards','competition']) family;
reset role;
\ir ../proposals/report_v2_special_arabic.sql
do $acl$
begin
 if exists(select * from before_ar except select oid,proowner,proacl,proconfig,prosecdef,provolatile from pg_proc)
 then raise exception 'special RPC ownership, ACL or security contract changed'; end if;
end $acl$;
set role authenticated;
do $test$
declare
 family_record record;
 h uuid:=public.fixture_id(11);
 b jsonb;
 detail_text text;
 actor integer;
begin
 for family_record in select * from original loop
  perform set_config('fixture.actor',public.fixture_id(1)::text,true);
  b:=public.report_v2_atomic_special_candidate(h,'2026-11-01','2026-11-30','all','all',family_record.family);
  if b->>'status' is distinct from 'diagnostic' or b-'rows' is distinct from family_record.body-'rows'
   or jsonb_array_length(b->'rows')=0
   or (select jsonb_agg(x-'detail' order by n) from jsonb_array_elements(b->'rows') with ordinality r(x,n))
    is distinct from (select jsonb_agg(x-'detail' order by n) from jsonb_array_elements(family_record.body->'rows') with ordinality r(x,n))
   then raise exception 'metadata or ordered rows changed for %', family_record.family; end if;
  select string_agg(x->>'detail',' ') into detail_text from jsonb_array_elements(b->'rows') x;
  if detail_text ~ '(hifz|sard|tathbit|review|active|program|general_hifz|[0-9][.]0+%|20[.]500)'
   or (family_record.family='plans' and (detail_text not like '%20.5 ص%' or detail_text not like '%نشطة%' or detail_text not like '%مرحلة حفظ%' or detail_text not like '%80\%%' or detail_text not like '%مرحلة سرد%'))
   or (family_record.family='awards' and detail_text not like '%المسار الحفظ والسرد%' and detail_text not like '%المسار البرنامج%')
   or (family_record.family='competition' and detail_text not like '%النقاط 12%')
   then raise exception 'display mismatch: %',detail_text; end if;
  foreach actor in array array[4,5] loop
   perform set_config('fixture.actor',public.fixture_id(actor)::text,true);
   b:=public.report_v2_atomic_special_candidate(h,'2026-11-01','2026-11-30','all','all',family_record.family);
   if b is distinct from '{"status":"denied","official":false}'::jsonb then raise exception 'unexpected disclosure'; end if;
  end loop;
 end loop;
end $test$;
reset role;
select 'PASS localized special reports, unchanged order, data scope, ACL, guardian and foreign staff denial';
