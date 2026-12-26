#!/usr/bin/env bash
set -euo pipefail
[[ "${PGDATABASE:-}" == status_lifecycle_fixture && "${PGHOST:-}" == localhost ]] || { echo 'Refusing non-fixture database'; exit 2; }
tmp=$(mktemp -d)
trap 'docker logs dec25-postgrest 2>/dev/null || true; docker rm -f dec25-postgrest >/dev/null 2>&1 || true; rm -rf "$tmp"' EXIT
psql -X -v ON_ERROR_STOP=1 -f source/migration/tests/20261225_student_status_lifecycle_setup.sql
psql -X -v ON_ERROR_STOP=1 <<'SQL'
create role authenticator login noinherit password 'fixture_authenticator_only';
grant anon, authenticated to authenticator;
SQL
# Public image pinned by its multi-platform digest, synthetic JWT only.
export FIXTURE_JWT_SECRET='fixture-only-not-a-production-secret-dec25-2026'
docker run -d --name dec25-postgrest --network host \
 -e PGRST_DB_URI='postgres://authenticator:fixture_authenticator_only@127.0.0.1:5432/status_lifecycle_fixture' \
 -e PGRST_DB_ANON_ROLE=anon -e PGRST_DB_SCHEMAS=public \
 -e PGRST_JWT_SECRET="$FIXTURE_JWT_SECRET" -e PGRST_SERVER_PORT=3001 \
 postgrest/postgrest@sha256:e9490aa503a5fb07d8e8c80da46e5c0c193894e583b59ed9077e74c4101ffae2
for i in $(seq 1 50); do
 if curl -fsS http://127.0.0.1:3001/ >/dev/null; then break; fi
 sleep .2
done
curl -fsS http://127.0.0.1:3001/ >/dev/null
token() {
 python3 - "$1" <<'PY'
import base64,hmac,hashlib,json,os,sys,time
def enc(v): return base64.urlsafe_b64encode(v).rstrip(b'=').decode()
h=enc(json.dumps({"alg":"HS256","typ":"JWT"},separators=(',',':')).encode())
p=enc(json.dumps({"role":"authenticated","sub":sys.argv[1],"exp":int(time.time())+600},separators=(',',':')).encode())
s=enc(hmac.new(os.environ["FIXTURE_JWT_SECRET"].encode(),f"{h}.{p}".encode(),hashlib.sha256).digest())
print(f"{h}.{p}.{s}")
PY
}
teacher=$(token '20000000-0000-4000-8000-000000000001')
guardian=$(token '20000000-0000-4000-8000-000000000003')
rev=$(psql -XAtq -v ON_ERROR_STOP=1 -c "select updated_at from public.students where id='30000000-0000-4000-8000-000000000001'")
payload=$(python3 - "$rev" <<'PY'
import json,sys
print(json.dumps({"p_request_id":"f0000000-0000-4000-8000-000000000002","p_student_id":"30000000-0000-4000-8000-000000000001","p_expected_updated_at":sys.argv[1],"p_status":"inactive","p_resume_plan_id":None,"p_expected_plan_updated_at":None}))
PY
)
rpc() {
 curl -sS -o "$2" -w '%{http_code}' -H "Authorization: Bearer $1" -H 'Content-Type: application/json' -d "$payload" http://127.0.0.1:3001/rpc/rc_student_status_change_v1
}
[[ $(rpc "$teacher" "$tmp/before") == 404 ]]
python3 - "$tmp/before" <<'PY'
import json,sys
assert json.load(open(sys.argv[1]))["code"]=="PGRST202"
PY
echo 'PASS reproduced PGRST202 before migration'
psql -X -v ON_ERROR_STOP=1 -f source/migration/proposals/20261225_student_status_lifecycle.sql
# No restart and no manual listener notification: migration must refresh the existing cache.
for i in $(seq 1 50); do
 code=$(rpc "$teacher" "$tmp/after")
 if [[ "$code" == 200 ]]; then break; fi
 [[ "$code" == 404 ]] || { cat "$tmp/after"; exit 1; }
 sleep .2
done
[[ "$code" == 200 ]] || { cat "$tmp/after"; exit 1; }
python3 - "$tmp/after" <<'PY'
import json,sys
a=json.load(open(sys.argv[1])); assert a["ok"] is True and a["status"]=="inactive"
PY
[[ $(rpc "$teacher" "$tmp/retry") == 200 ]]
cmp "$tmp/after" "$tmp/retry"
[[ $(rpc "$guardian" "$tmp/guardian") == 403 ]]
code=$(curl -sS -o "$tmp/private" -w '%{http_code}' -H "Authorization: Bearer $teacher" -H 'Accept-Profile: halaqati_student_lifecycle_private' http://127.0.0.1:3001/status_receipts)
[[ "$code" == 406 ]]
echo 'PASS real HTTP before/after schema-cache reload, authenticated retry, guardian denial, private schema unexposed'
