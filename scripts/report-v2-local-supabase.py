#!/usr/bin/env python3
"""Synthetic local Supabase rehearsal: real Auth JWT, PostgREST, PG17, no hosted project."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parents[1]
ENV = {k: v for k, v in os.environ.items()
       if not k.startswith(("SUPABASE_", "PG")) and k not in ("DATABASE_URL", "DB_URL")}
ENV["CI"] = "true"

def run(*args, cwd, capture=False, **kwargs):
    return subprocess.run(args, cwd=cwd, env=ENV, check=True, text=True,
                          stdout=subprocess.PIPE if capture else None, **kwargs)

def loopback(url, scheme, port):
    p = urllib.parse.urlsplit(url)
    if p.scheme not in scheme or p.hostname not in ("localhost", "127.0.0.1") or p.port != port:
        raise RuntimeError("Non-local endpoint rejected")
    return url

def api(base, path, key, token=None, payload=None):
    headers = {"apikey": key, "Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(base + path, headers=headers,
        data=None if payload is None else json.dumps(payload).encode(),
        method="GET" if payload is None else "POST")
    # Redirects are not necessary for these local endpoints.
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, *args, **kwargs):
            return None
    try:
        with urllib.request.build_opener(NoRedirect()).open(req, timeout=20) as res:
            return res.status, json.loads(res.read())
    except urllib.error.HTTPError as e:
        # Retain only the SQL/PostgREST code and message from synthetic local errors.
        try:
            err = json.loads(e.read())
            return e.code, {k: err[k] for k in ('code', 'message') if k in err}
        except (ValueError, TypeError):
            return e.code, {}

def storage_request(base, path, key, token=None, payload=None, mime="application/octet-stream"):
    headers = {"apikey": key, "Content-Type": mime, "Cache-Control": "no-store",
               "x-upsert": "false"}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(base + path, headers=headers, data=payload,
                                method="GET" if payload is None else "POST")
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, *args, **kwargs):
            return None
    try:
        with urllib.request.build_opener(NoRedirect()).open(req, timeout=20) as res:
            return res.status, res.read()
    except urllib.error.HTTPError as exc:
        return exc.code, b""

def check_private_storage(base, anon, service, teacher, guardian):
    bucket = "report-v2-fixture-" + uuid.uuid4().hex[:12]
    status, _ = api(base, "/storage/v1/bucket", service, service,
                    {"id": bucket, "name": bucket, "public": False,
                     "file_size_limit": 8388608, "allowed_mime_types": ["application/pdf"]})
    assert status in (200, 201), f"Private bucket create failed: HTTP {status}"
    payload = b"%PDF-1.4\nSynthetic private rehearsal only\n%%EOF\n"
    digest = hashlib.sha256(payload).hexdigest()
    name = uuid.uuid4().hex + "/" + digest + ".pdf"
    object_path = "/storage/v1/object/" + bucket + "/" + name
    download_path = "/storage/v1/object/authenticated/" + bucket + "/" + name
    status, _ = storage_request(base, object_path, service, service, payload, "application/pdf")
    assert status in (200, 201), f"Private object upload failed: HTTP {status}"
    status, _ = storage_request(base, object_path, service, service, b"replacement", "application/pdf")
    assert status in (400, 409), f"Immutable name overwrite was not refused: HTTP {status}"
    status, contents = storage_request(base, download_path, service, service)
    assert status == 200 and hashlib.sha256(contents).hexdigest() == digest, "Server read/hash mismatch"
    for token in (teacher, guardian, None):
        status, _ = storage_request(base, download_path, anon, token)
        assert status in (400, 401, 403, 404), f"Client direct object read exposed: HTTP {status}"
    status, _ = storage_request(base, "/storage/v1/object/public/" + bucket + "/" + name, anon)
    assert status in (400, 401, 403, 404), f"Public URL exposed private object: HTTP {status}"
    status, _ = storage_request(base, "/storage/v1/object/" + bucket + "/client.pdf",
                                anon, teacher, payload, "application/pdf")
    assert status in (400, 401, 403, 404), "Client upload into private archive accepted"
    print("PASS private Storage: server hash, duplicate rejection, teacher/guardian/anon read and client upload denial")

def main():
    with tempfile.TemporaryDirectory(prefix="report-v2-local-") as directory:
        work = Path(directory)
        run("supabase", "--version", cwd=work)
        run("supabase", "init", "--help", cwd=work, capture=True)
        run("supabase", "init", cwd=work)
        config = work / "supabase/config.toml"
        raw = config.read_text()
        raw, count = re.subn(r"(?m)^major_version\s*=\s*\d+\s*$", "major_version = 17\n", raw)
        if count != 1:
            raise RuntimeError("Unexpected CLI configuration; refusing to start")
        # Explicit project id makes Docker selection deterministic and local-only.
        raw, projects = re.subn(r"(?m)^project_id\s*=.*$", 'project_id = "' + work.name + '"', raw)
        if projects != 1:
            raise RuntimeError("Unexpected project ID config")
        config.write_text(raw)
        # Copy only checked-in SQL, no dumps, no credentials, no production rows.
        for rel in ("source/migration", "docs/audits/stability-p0-r2-20261206"):
            shutil.copytree(ROOT / rel, work / rel,
                            ignore=shutil.ignore_patterns("*.pdf", "*.zip", "*.png", "*.apk"))
        fixture = work / "source/migration/tests/phase_four_independent_scope.sql"
        raw = fixture.read_text()
        fake_schema = "create schema auth;\n"
        fake_uid = "create function auth.uid() returns uuid language sql stable as $f$ select nullif(current_setting('fixture.actor',true),'')::uuid $f$;\n"
        if raw.count(fake_schema) != 1 or raw.count(fake_uid) != 1:
            raise RuntimeError("Fixture auth stub changed; review required")
        fixture.write_text(raw.replace(fake_schema, "").replace(fake_uid, ""))
        # SQL fixtures simulate identities using the real Auth function's legacy
        # claim GUC. The REST smoke below uses a real signed access token.
        for p in work.rglob("*.sql"):
            s = p.read_text()
            if "fixture.actor" in s:
                p.write_text(s.replace("fixture.actor", "request.jwt.claim.sub"))
        started = False
        try:
            run("supabase", "start", "--help", cwd=work, capture=True)
            started = True
            run("supabase", "start", cwd=work, capture=True)
            run("supabase", "status", "--help", cwd=work, capture=True)
            env = json.loads(run("supabase", "status", "-o", "json", cwd=work, capture=True).stdout)
            db = loopback(env["DB_URL"], ("postgres", "postgresql"), 54322)
            base = loopback(env["API_URL"], ("http",), 54321).rstrip("/")
            anon = env["ANON_KEY"]
            service = env["SERVICE_ROLE_KEY"]
            def psql(*args, capture=False, **kwargs):
                return run("psql", "-X", "-v", "ON_ERROR_STOP=1", db, *args,
                           cwd=work, capture=capture, **kwargs)
            major = psql("-Atc", "select current_setting('server_version_num')::int / 10000",
                         capture=True).stdout.strip()
            assert major == "17", "Wrong PostgreSQL major"
            psql("-f", str(work / "source/migration/tests/report_v2_atomic_special_candidate.sql"))
            # The final SQL test deliberately transfers the student away. Restore only the
            # synthetic fixture for a positive staff transport test, not a production row.
            psql("-c", "update public.students set halaqa_id=fixture_id(11) where id=fixture_id(21); update public.recitation_entries set activity_type='new_hifz' where activity_type='hifz';")
            # Create two real local Auth users, not fabricated hosted accounts.
            def actor(label, role):
                email = label + "-" + uuid.uuid4().hex + "@example.invalid"
                password = uuid.uuid4().hex + "aA9!"
                status, user = api(base, "/auth/v1/admin/users", service, service,
                                   {"email": email, "password": password, "email_confirm": True})
                assert status in (200, 201), "Local Auth create failed"
                actor_id = str(uuid.UUID(user["id"]))
                psql("-v", "actor=" + actor_id, "-v", "role=" + role, input=
                     "insert into public.profiles(id,role,active,approval_status) values (:'actor',:'role',true,'approved');")
                status, session = api(base, "/auth/v1/token?grant_type=password", anon, payload=
                                      {"email": email, "password": password})
                assert status == 200 and session.get("access_token"), "Local sign-in failed"
                return actor_id, session["access_token"]
            teacher_id, teacher = actor("teacher", "teacher")
            _, guardian = actor("guardian", "guardian")
            # Independent of the report RPC test. A private bucket has no client policies.
            check_private_storage(base, anon, service, teacher, guardian)
            circle = "00000000-0000-0000-0000-000000000011"
            foreign = "00000000-0000-0000-0000-000000000013"
            psql("-v", "actor=" + teacher_id, "-v", "circle=" + circle,
                 input="insert into public.halaqa_teachers(halaqa_id,teacher_id) values (:'circle',:'actor'); notify pgrst,'reload schema';")
            # The local REST service can start before fixture RPCs are created. Explicitly
            # reload its schema via a container restart, rather than relying on a cache notification.
            containers = run('docker', 'ps', '--format', '{{.Names}}', cwd=work, capture=True).stdout.splitlines()
            rest = [name for name in containers if name.startswith('supabase_rest_') and name.endswith(work.name)]
            if len(rest) != 1:
                raise RuntimeError('Expected one isolated PostgREST container: ' + repr(rest))
            run('docker', 'restart', rest[0], cwd=work, capture=True)
            endpoint = "/rest/v1/rpc/report_v2_atomic_session_candidate"
            request = {"p_halaqa": circle, "p_from": "2026-11-01", "p_to": "2026-11-30",
                       "p_track": "all", "p_kind": "all", "p_student": None, "p_family": "session"}
            for _ in range(45):
                status, result = api(base, endpoint, anon, teacher, request)
                if status == 200 or status in (400, 401, 403, 500):
                    break
                time.sleep(1)
            assert status == 200 and result.get("status") == "diagnostic" and result.get("official") is False, f"Staff RPC failed: HTTP {status}, {result.get('code')}, {result.get('message')}, status={result.get('status')}"
            assert len(result["sessions"]) >= 1, "Vacuous staff test"
            assert any(row["activity"] == "new_hifz" for row in result["recitations"]), "Production activity value not exercised"
            status, result = api(base, endpoint, anon, teacher, dict(request, p_halaqa=foreign))
            assert status == 200 and result == {"status": "denied", "official": False}, "Foreign circle exposed"
            status, result = api(base, endpoint, anon, guardian, request)
            assert status == 200 and result == {"status": "denied", "official": False}, "Guardian got staff data"
            status, _ = api(base, endpoint, anon, None, request)
            assert status in (401, 403, 404), "Anonymous RPC callable"
            psql("-v", "actor=" + teacher_id, input="delete from public.halaqa_teachers where teacher_id=:'actor';")
            status, result = api(base, endpoint, anon, teacher, request)
            assert status == 200 and result == {"status": "denied", "official": False}, "Revoked assignment still accepted"
            print("PASS real local Auth JWT + PostgREST staff/foreign/guardian/anon/revocation checks")
            # New rollout gate test: actual JWT, direct RPC disabled, enable, disable.
            psql("-f", str(work/"source/migration/proposals/report_v2_source_rollout_disabled.sql"))
            caps="/rest/v1/rpc/report_v2_source_capabilities"
            def capability(expected):
                for _ in range(45):
                    status,result=api(base,caps,anon,teacher,{})
                    if status==200 and result.get("atomicSourcesEnabled") is expected:
                        assert result=={"schemaVersion":1,"atomicSourcesEnabled":expected,"official":False}
                        return
                    time.sleep(1)
                raise AssertionError("Capability rollout did not match server ACL")
            capability(False)
            status,_=api(base,endpoint,anon,teacher,request)
            assert status in (401,403,404), "Disabled candidate RPC still exposed"
            psql("-f", str(work/"source/migration/proposals/report_v2_source_rollout_enable.sql"))
            capability(True)
            status,result=api(base,endpoint,anon,teacher,request)
            assert status==200 and result=={"status":"denied","official":False}, "Rollout bypassed live authorization"
            # Restore only synthetic teacher assignment to check the real enabled routes.
            psql("-v","actor="+teacher_id,"-v","circle="+circle,input="insert into public.halaqa_teachers(halaqa_id,teacher_id) values (:'circle',:'actor');")
            status,result=api(base,endpoint,anon,teacher,request)
            assert status==200 and result.get("status")=="diagnostic" and result.get("official") is False
            for family in ("plans","awards","competition"):
                status,result=api(base,"/rest/v1/rpc/report_v2_atomic_special_candidate",anon,teacher,
                    {"p_halaqa":circle,"p_from":"2026-11-01","p_to":"2026-11-30","p_track":"all","p_kind":"all","p_family":family})
                assert status==200 and result.get("status")=="diagnostic" and result.get("official") is False, f"Enabled {family} route failed: {status}, {result.get('status')}"
            psql("-f",str(work/"source/migration/proposals/report_v2_source_rollout_disable.sql"))
            capability(False)
            print("PASS new production ACL rollout: disabled/enable/revoke, current auth remains enforced")
        finally:
            if started:
                subprocess.run(["supabase", "stop", "--no-backup"], cwd=work,
                               env=ENV, stdout=subprocess.DEVNULL, check=False)

if __name__ == "__main__":
    main()
