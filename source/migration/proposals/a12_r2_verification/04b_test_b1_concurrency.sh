#!/usr/bin/env bash
# CI ONLY: two independent sessions on a12_fixture; no production credentials.
set -Eeuo pipefail
container="${1:-a12-r2-fixture}"
psqlq(){ docker exec -i "$container" psql -U postgres -d a12_fixture -v ON_ERROR_STOP=1 -Atq "$@"; }
[[ "$(psqlq -c 'select current_database()')" == "a12_fixture" ]]
[[ "$(psqlq -c "select state from rc_internal.b1_shadow_config where singleton")" == "shadow" ]]
base="$(psqlq -c "select coalesce(sum(event_n),0) from rc_internal.b1_scope_counters where scope_kind='all' and tbl='recitation_entries'")"
base_a="$(psqlq -c "select coalesce(sum(event_n),0) from rc_internal.b1_scope_counters where scope_kind='session' and scope_key=md5('session-A')::uuid")"
base_b="$(psqlq -c "select coalesce(sum(event_n),0) from rc_internal.b1_scope_counters where scope_kind='session' and scope_key=md5('session-B')::uuid")"
late_id="$(psqlq -c "select id from public.recitation_entries where teacher_note='B1 synthetic late'")"
fast_id="$(psqlq -c "select id from public.recitation_entries where teacher_note='B1 synthetic fast'")"
[[ -n "$late_id" && -n "$fast_id" && "$late_id" != "$fast_id" ]]
# Late transaction reserves sequence and increments its own bucket but does not
# commit. An advisory xact lock is a reliable marker the UPDATE has finished.
psqlq > /tmp/b1-ci-late.log 2>&1 <<SQL &
BEGIN;
UPDATE public.recitation_entries SET teacher_note='B1 late committed' WHERE id='$late_id'::uuid;
SELECT pg_advisory_xact_lock(20261205,091);
SELECT pg_sleep(8);
COMMIT;
SQL
late_pid=$!
trap 'kill "$late_pid" 2>/dev/null || true; cat /tmp/b1-ci-late.log >&2 || true' ERR
ready=false
for _ in $(seq 1 60); do
  if [[ "$(psqlq -c "select exists(select 1 from pg_locks where locktype='advisory' and classid=20261205 and objid=91 and granted)")" == t ]]; then ready=true; break; fi
  sleep .1
done
[[ "$ready" == true ]]
# Fast transaction commits an independent bucket before the earlier sequence.
psqlq -c "update public.recitation_entries set teacher_note='B1 fast committed' where id='$fast_id'::uuid"
mid="$(psqlq -c "select sum(event_n) from rc_internal.b1_scope_counters where scope_kind='all' and tbl='recitation_entries'")"
mid_a="$(psqlq -c "select sum(event_n) from rc_internal.b1_scope_counters where scope_kind='session' and scope_key=md5('session-A')::uuid")"
mid_b="$(psqlq -c "select sum(event_n) from rc_internal.b1_scope_counters where scope_kind='session' and scope_key=md5('session-B')::uuid")"
mid_seq="$(psqlq -c "select max(seq) from rc_internal.change_log where tbl='recitation_entries'")"
[[ "$mid" -eq "$((base+1))" && "$mid_a" -eq "$base_a" && "$mid_b" -eq "$((base_b+1))" ]]
wait "$late_pid"
end="$(psqlq -c "select sum(event_n) from rc_internal.b1_scope_counters where scope_kind='all' and tbl='recitation_entries'")"
end_a="$(psqlq -c "select sum(event_n) from rc_internal.b1_scope_counters where scope_kind='session' and scope_key=md5('session-A')::uuid")"
end_b="$(psqlq -c "select sum(event_n) from rc_internal.b1_scope_counters where scope_kind='session' and scope_key=md5('session-B')::uuid")"
end_seq="$(psqlq -c "select max(seq) from rc_internal.change_log where tbl='recitation_entries'")"
[[ "$end" -eq "$((base+2))" && "$end_a" -eq "$((base_a+1))" && "$end_b" -eq "$((base_b+1))" && "$end_seq" -eq "$mid_seq" ]]
echo "B1 LATE COMMIT PASSED: max_seq unchanged ($mid_seq), committed counts $base -> $mid -> $end; session-A changes only after late commit."
trap - ERR
# Cleanly stop shadow instrumentation on this disposable test database.
psqlq <<'SQL'
BEGIN;
DROP TRIGGER b1_shadow_global_insert ON rc_internal.change_log;
DROP TRIGGER b1_shadow_recitation_iud ON public.recitation_entries;
DROP TRIGGER b1_shadow_illegal_log_change ON rc_internal.change_log;
UPDATE rc_internal.b1_shadow_config SET state='invalid' WHERE singleton;
COMMIT;
SQL
