\set ON_ERROR_STOP on
-- Reuse the previous full fixture, then validate the new range contract.
\ir monthly_awards_v2_operations.sql
\ir ../proposals/monthly_awards_v2_qcf_layout.generated.sql
alter table public.recitation_entries add column start_surah smallint;
alter table public.recitation_entries add column start_ayah integer;
alter table public.recitation_entries add column end_surah smallint;
alter table public.recitation_entries add column end_ayah integer;
alter table public.smart_plans add column settings jsonb;
alter table public.smart_plan_phases add column settings jsonb;
\ir ../proposals/monthly_awards_v2_range.sql
update public.smart_plans set settings='{"route_direction":"forward_surahs_forward_ayahs","sard_route_direction":"forward_surahs_forward_ayahs"}' where id='00000000-0000-4000-8000-000000000071';
update public.recitation_entries set start_surah=2,end_surah=2,
 start_ayah=case right(id::text,2) when '74' then 1 when '75' then 20 when '76' then 1 else 30 end,
 end_ayah=case right(id::text,2) when '74' then 5 when '75' then 25 when '76' then 3 else 40 end
 where phase_id='00000000-0000-4000-8000-000000000072';
do $range_test$
declare got numeric; wanted numeric; lo date:=date_trunc('month',current_date)::date; hi date:=(date_trunc('month',current_date)+interval '1 month - 1 day')::date;
begin
 if (select count(*) from halaqati_awards_private.qcf_ayah_layout)<>6236 then raise exception 'QCF layout count'; end if;
 wanted:=cardinality(halaqati_awards_private.range_keys(2001,2025,'forward_surahs_forward_ayahs'))::numeric/15;
 got:=halaqati_awards_private.covered_lines('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011','00000000-0000-4000-8000-000000000071','00000000-0000-4000-8000-000000000072','sard',lo,hi);
 if got is distinct from wanted or got<=0 then raise exception 'range gaps and duplicates % vs %',got,wanted; end if;
 update public.smart_plans set settings='{"route_direction":"reverse_surahs_forward_ayahs"}' where id='00000000-0000-4000-8000-000000000071';
 update public.recitation_entries set start_surah=114,end_surah=114,start_ayah=1,end_ayah=2 where id='00000000-0000-4000-8000-000000000074';
 update public.recitation_entries set start_surah=112,end_surah=112,start_ayah=1,end_ayah=3 where id='00000000-0000-4000-8000-000000000075';
 update public.recitation_entries set start_surah=114,end_surah=114,start_ayah=1,end_ayah=1 where id='00000000-0000-4000-8000-000000000076';
 wanted:=cardinality(halaqati_awards_private.range_keys(86001,88003,'reverse_surahs_forward_ayahs'))::numeric/15;
 got:=halaqati_awards_private.covered_lines('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011','00000000-0000-4000-8000-000000000071','00000000-0000-4000-8000-000000000072','sard',lo,hi);
 if got is distinct from wanted or got<=0 then raise exception 'reverse range % vs %',got,wanted; end if;
 update public.recitation_entries set start_ayah=null where id='00000000-0000-4000-8000-000000000074';
 if halaqati_awards_private.covered_lines('00000000-0000-4000-8000-000000000021','00000000-0000-4000-8000-000000000011','00000000-0000-4000-8000-000000000071','00000000-0000-4000-8000-000000000072','sard',lo,hi) is not null then raise exception 'missing ayah invented'; end if;
end $range_test$;
