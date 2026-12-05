-- Run in the same psql session as prayer_score_candidate.sql against synthetic fixtures only.
\set ON_ERROR_STOP on
create temp table prayer_score_cases(
  id text primary key, total int, suspended int, enrolled int, qualified int, excused int, unrecorded int,
  policy text, min_rate int, min_coverage int, expected_counted int,
  expected_eligible boolean, expected_complete boolean, expected_ready boolean
);
\copy prayer_score_cases from '/fixture/tests/prayer_scores.tsv' with (format csv, delimiter E'\t', header true, null '-')
do $test$
declare bad text;
begin
  if (select count(*) from prayer_score_cases) <> 15 then
    raise exception 'Expected all 15 shared fixtures';
  end if;
  select c.id into bad
    from prayer_score_cases c
    cross join lateral pg_temp.prayer_score(c.total,c.suspended,c.enrolled,c.qualified,c.excused,c.unrecorded,
        c.policy='exclude',c.min_rate,c.min_coverage) s
    where (s.points,s.counted,s.effective,s.recorded,s.eligible,s.complete,s.ready)
       is distinct from (c.qualified,c.expected_counted,c.total-c.suspended,c.enrolled-c.unrecorded,
        c.expected_eligible,c.expected_complete,c.expected_ready)
    order by c.id limit 1;
  if bad is not null then raise exception 'Prayer score mismatch: %',bad; end if;
  if not exists (select 1 from prayer_score_cases c cross join lateral pg_temp.prayer_score(
    c.total,c.suspended,c.enrolled,c.qualified,c.excused,c.unrecorded,true,c.min_rate,c.min_coverage) s
    where c.id='F11' and s.eligible and not s.complete and not s.ready and s.recorded=195 and s.counted=200)
  then raise exception 'F11 must remain provisional'; end if;
  begin
    perform pg_temp.prayer_score(40,0,40,40,1,0,true,90,75);
    raise exception 'Invalid input was accepted';
  exception when invalid_parameter_value then null; end;
end $test$;

-- Rank peers by merit only. IDs order equal ranks for display, never break the tie.
do $rank$
declare ranks bigint[]; winners int; rate_ranks bigint[]; streak_ranks bigint[];
begin
  with candidates(id,points) as (values ('a',40),('b',39),('c',38),('d',38),('e',38),('f',38),('g',37)),
  ranked as (select id,rank() over(order by points desc) r from candidates)
  select array_agg(r order by id),count(*) filter(where r<=3) into ranks,winners from ranked;
  if ranks is distinct from array[1,2,3,3,3,3,7]::bigint[] or winners<>6 then raise exception 'F13 tie mismatch'; end if;
  with candidates(id,points,counted,ready) as (values ('a',2,4,true),('b',2,3,true),('c',2,3,true),('x',40,40,false)),
  ranked as (select id,rank() over(order by points desc,case when points>0 then counted else 0 end asc) r from candidates where ready)
  select array_agg(r order by id) into rate_ranks from ranked;
  if rate_ranks is distinct from array[3,1,1]::bigint[] then raise exception 'Exact rate tie mismatch'; end if;
  with candidates(id,points,streak) as (values ('a',3,2),('b',3,4)),
  ranked as (select id,rank() over(order by points desc,streak desc) r from candidates)
  select array_agg(r order by id) into streak_ranks from ranked;
  if streak_ranks is distinct from array[2,1]::bigint[] then raise exception 'Streak tie mismatch'; end if;
end $rank$;
select '15 shared score fixtures, provisional F11 and F13 exact ranks passed' as result;
