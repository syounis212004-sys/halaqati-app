#!/usr/bin/env bash
set -euo pipefail
# Only the workflow's disposable PostgreSQL service is accepted.
[[ "${PGDATABASE:-}" == status_lifecycle_fixture && "${PGHOST:-}" == localhost ]] || { echo "Refusing non-fixture database"; exit 2; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
rev=$(psql -XAtq -v ON_ERROR_STOP=1 -c "select updated_at from public.students where id='30000000-0000-4000-8000-000000000001'")
call() {
  PGAPPNAME="$1" psql -XAtq -v ON_ERROR_STOP=1 -v rev="$rev" -v hold="$2" <<'SQL'
begin;
set local role authenticated;
set local request.jwt.claim.sub='20000000-0000-4000-8000-000000000001';
select public.rc_student_status_change_v1('f0000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001',:'rev'::timestamptz,'inactive');
select pg_sleep(:hold);
commit;
SQL
}
call lifecycle_first 5 > "$tmp/first" & first=$!
for i in $(seq 1 50); do
  if [[ $(psql -XAtq -c "select count(*) from pg_stat_activity where application_name='lifecycle_first' and wait_event='PgSleep'") == 1 ]]; then break; fi
  sleep .1
done
[[ $(psql -XAtq -c "select count(*) from pg_stat_activity where application_name='lifecycle_first' and wait_event='PgSleep'") == 1 ]] || { wait "$first"; echo 'First transaction did not hold lock'; exit 1; }
call lifecycle_second 0 > "$tmp/second" & second=$!
blocked=0
for i in $(seq 1 30); do
  if [[ $(psql -XAtq -c "select count(*) from pg_stat_activity where application_name='lifecycle_second' and wait_event_type='Lock'") == 1 ]]; then blocked=1; break; fi
  sleep .1
done
wait "$first"; wait "$second"
[[ "$blocked" == 1 ]] || { echo 'Concurrent request did not wait for lock'; exit 1; }
grep '^{' "$tmp/first" > "$tmp/a"; grep '^{' "$tmp/second" > "$tmp/b"
cmp "$tmp/a" "$tmp/b"
psql -X -v ON_ERROR_STOP=1 <<'SQL'
do $$begin
 if (select count(*) from halaqati_student_lifecycle_private.status_receipts where request_id='f0000000-0000-4000-8000-000000000001' and (result->>'ok')::boolean)<>1
   or not exists(select 1 from public.students where id='30000000-0000-4000-8000-000000000001' and status='inactive')
   then raise exception 'Concurrent duplicate not committed exactly once'; end if;
end$$;
select 'PASS simultaneous same-request retry, identical acknowledgement, single receipt' as result;
SQL
