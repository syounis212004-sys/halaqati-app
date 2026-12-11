#!/usr/bin/env bash
# Disposable local/CI PostgreSQL fixture. Never use application DB credentials.
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
container="$(docker run --rm -d -e POSTGRES_PASSWORD=synthetic-fixture -e POSTGRES_DB=report_v2_fixture postgres:17-alpine)"
trap 'docker stop "$container" >/dev/null 2>&1 || true' EXIT
for _ in {1..60}; do
  if docker exec "$container" pg_isready -h 127.0.0.1 -U postgres -d report_v2_fixture >/dev/null 2>&1; then break; fi
  sleep 1
done
docker exec "$container" pg_isready -h 127.0.0.1 -U postgres -d report_v2_fixture
for f in migration/tests/report_v2_recorded_evidence_setup.sql \
         migration/proposals/report_v2_recorded_attendance_evidence.sql \
         migration/tests/report_v2_recorded_evidence_assertions.sql; do
  docker exec -i -e PGPASSWORD=synthetic-fixture "$container" psql -h 127.0.0.1 -X -v ON_ERROR_STOP=1 -U postgres -d report_v2_fixture < "$root/$f"
done
echo "Recorded source evidence fixture passed; no official export authority asserted."
