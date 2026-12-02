-- Read-only range preview fixtures, verified against deployed QCF ayah layout.
-- These validate the proposed first-record-to-farthest-end span calculation;
-- not a substitute for Kotlin/SQL integration, cyclic tathbit or quality tests.
begin transaction read only;
with fixtures(case_id,route,seq,start_surah,start_ayah,end_surah,end_ayah) as (
 values
 ('gap_and_repeat','forward_surahs_forward_ayahs',1,2,1,2,5),
 ('gap_and_repeat','forward_surahs_forward_ayahs',2,2,10,2,20),
 ('gap_and_repeat','forward_surahs_forward_ayahs',3,2,1,2,5),
 ('reverse_surahs','reverse_surahs_forward_ayahs',1,114,1,114,6),
 ('reverse_surahs','reverse_surahs_forward_ayahs',2,112,1,112,4),
 ('earlier_repeat','forward_surahs_forward_ayahs',1,2,10,2,20),
 ('earlier_repeat','forward_surahs_forward_ayahs',2,2,1,2,5),
 ('bad_direction','forward_surahs_forward_ayahs',1,2,20,2,10)
), positions as (
 select case_id,route,seq,
 halaqati_awards_private.route_position(start_surah,start_ayah,route) sp,
 halaqati_awards_private.route_position(end_surah,end_ayah,route) ep
 from fixtures
), spans as (
 select case_id,route,(array_agg(sp order by seq))[1] first_sp,max(ep) farthest_ep,
 bool_or(ep<sp) invalid from positions group by case_id,route
), results as (
 select case_id,case when not invalid and farthest_ep>=first_sp then
 cardinality(halaqati_awards_private.range_keys(first_sp,farthest_ep,route)) else null end actual_lines
 from spans
), expected as (
 select 'gap_and_repeat' case_id,cardinality(halaqati_awards_private.range_keys(2001,2020,'forward_surahs_forward_ayahs')) expected_lines
 union all select 'reverse_surahs',cardinality(halaqati_awards_private.range_keys(86001,88004,'reverse_surahs_forward_ayahs'))
 union all select 'earlier_repeat',cardinality(halaqati_awards_private.range_keys(2010,2020,'forward_surahs_forward_ayahs'))
 union all select 'bad_direction',null::integer
) select r.case_id,r.actual_lines,e.expected_lines,r.actual_lines is not distinct from e.expected_lines passed from results r join expected e using(case_id) order by r.case_id;
rollback;
