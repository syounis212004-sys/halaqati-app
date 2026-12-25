#!/usr/bin/env bash
set -euo pipefail
# CI fixture credentials, never connected to a deployed project.
root="$(cd "$(dirname "$0")/.." && pwd)"
[[ "${PGHOST:-}" == localhost ]] || { echo "Disposable localhost database required"; exit 2; }
db="${1:-actual_scope}"
psql -X -v ON_ERROR_STOP=1 -d "$db" -f "$root/migration/tests/stability_v29141_postgrest_fixture.sql"
tmp="$(mktemp -d)"
pid=""
trap 'if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; fi; rm -rf "$tmp"' EXIT
curl -fsSL --retry 3 -o "$tmp/postgrest.tar.xz" https://github.com/PostgREST/postgrest/releases/download/v13.0.4/postgrest-v13.0.4-linux-static-x86-64.tar.xz
echo "a0052c8d4726f52349e0298f98da51140ef4941855548590ee88331afa617811  $tmp/postgrest.tar.xz" | sha256sum -c -
tar -xJf "$tmp/postgrest.tar.xz" -C "$tmp"
export FIXTURE_JWT_SECRET="fixture-only-stability-v29141-jwt-signature" 
export PGRST_JWT_SECRET="$FIXTURE_JWT_SECRET"
export PGRST_DB_URI="postgres://stability_fixture_authenticator:fixture_http_only@localhost:5432/$db"
export PGRST_DB_SCHEMAS=public PGRST_DB_ANON_ROLE=anon PGRST_SERVER_HOST=127.0.0.1 PGRST_SERVER_PORT=38141
"$tmp/postgrest" >"$tmp/postgrest.log" 2>&1 & pid=$!
for i in {1..30}; do
  if curl -fsS http://127.0.0.1:38141/ >/dev/null; then break; fi
  sleep 1
done
if ! python3 "$root/scripts/test-stability-postgrest.py"; then cat "$tmp/postgrest.log"; exit 1; fi
psql -X -v ON_ERROR_STOP=1 -d "$db" <<'SQL'
DO $$ BEGIN
 IF (SELECT count(*) FROM halaqati_stability_private.khatm_approvals WHERE student_id=fixture_uuid(7))<>1 OR
    (SELECT count(*) FROM public.smart_plans WHERE student_id=fixture_uuid(7) AND plan_type='tathbit')<>1 THEN
  RAISE EXCEPTION 'HTTP race created duplicates';
 END IF;
END $$;
SQL
