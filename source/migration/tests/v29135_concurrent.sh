#!/usr/bin/env bash
set -euo pipefail
db="$1"
run() { psql -X -qAt -U postgres -d "$db" -v ON_ERROR_STOP=1 "$@"; }
# The long transaction obtains its XID and inserts first; the short one commits first.
run <<'SQL' &
begin;
insert into recitation_entries(id,session_id,student_id,pages_count,created_at,owner) values
('20000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000011','00000000-0000-0000-0000-000000000031',1,now(),'00000000-0000-0000-0000-000000000001');
select pg_advisory_xact_lock(29135);
select pg_sleep(12);
commit;
SQL
long=$!
trap 'kill "$long" 2>/dev/null || true' EXIT
for i in $(seq 1 60); do
  if [[ "$(run -c "select exists(select 1 from pg_locks where locktype='advisory' and objid=29135 and granted)")" == t ]]; then break; fi
  sleep 0.1
done
[[ "$(run -c "select exists(select 1 from pg_locks where locktype='advisory' and objid=29135 and granted)")" == t ]]
run -c "insert into recitation_entries(id,session_id,student_id,pages_count,created_at,owner) values ('20000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000011','00000000-0000-0000-0000-000000000031',1,now(),'00000000-0000-0000-0000-000000000001')"
cursor=$(run <<'SQL'
set request.jwt.claim.sub='00000000-0000-0000-0000-000000000001';
set role authenticated;
select public.rc_mobile_delta_v2('plan_recitations',null,'2026-12-01','2026-12-31')->>'cursor' as c \gset
select public.rc_mobile_delta_v2('plan_recitations',:'c','2026-12-01','2026-12-31')->>'cursor';
SQL
)
# Assert that the first snapshot was made before the long commit.
[[ "$(run -c "select exists(select 1 from pg_locks where locktype='advisory' and objid=29135 and granted)")" == t ]]
wait "$long"
trap - EXIT
result=$(run -v token="$cursor" <<'SQL'
set request.jwt.claim.sub='00000000-0000-0000-0000-000000000001';
set role authenticated;
select (r->>'count'='508' and r->>'snapshot'='false' and jsonb_array_length(r->'upserts')=1 and r->'upserts'->0->>'id'='20000000-0000-0000-0000-000000000001')
from (select public.rc_mobile_delta_v2('plan_recitations',:'token','2026-12-01','2026-12-31') r) q;
SQL
)
[[ "$result" == t ]]
echo "v29135 late commit fixture passed"
