-- Isolated calculation candidate, not a production migration.
-- pg_temp keeps every object session-local; do not install in public.
create temp table if not exists prayer_score_session_marker(id int);
create or replace function pg_temp.prayer_score(
  total int, suspended int, enrolled int, qualified int, excused int, unrecorded int,
  exclude_excuses boolean, min_rate int, min_coverage int
) returns table(points int, counted int, effective int, recorded int, eligible boolean, complete boolean, ready boolean)
language plpgsql immutable set search_path = pg_catalog as $$
begin
  if total is null or suspended is null or enrolled is null or qualified is null
    or excused is null or unrecorded is null or exclude_excuses is null
    or total < 0 or suspended not between 0 and total
    or enrolled not between 0 and total-suspended
    or qualified < 0 or excused < 0 or unrecorded < 0
    or qualified::bigint+excused+unrecorded > enrolled
    or (min_rate is not null and min_rate not between 0 and 100)
    or (min_coverage is not null and min_coverage not between 0 and 100)
  then raise exception using errcode='22023',message='Invalid prayer score inputs'; end if;
  points := qualified;
  effective := total-suspended;
  counted := enrolled-case when exclude_excuses then excused else 0 end;
  recorded := enrolled-unrecorded;
  eligible := counted>0
    and (min_rate is null or points::bigint*100>=min_rate::bigint*counted)
    and (min_coverage is null or (effective>0 and counted::bigint*100>=min_coverage::bigint*effective));
  complete := unrecorded=0;
  ready := eligible and complete;
  return next;
end;
$$;
