#!/usr/bin/env bash
# Retry dependency throttling only. Never retry/suppress compilation or test failures.
set -euo pipefail
prefix="$1"; shift
mkdir -p "$(dirname "$prefix")"
for attempt in 1 2 3; do
  log="$prefix-$attempt.log"
  set +e
  gradle "$@" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  set -e
  if [ "$status" -eq 0 ]; then exit 0; fi
  if [ "$attempt" -eq 3 ] || ! grep -q 'Received status code 429' "$log"; then exit "$status"; fi
  sleep "$((attempt * 20))"
done
exit 1
