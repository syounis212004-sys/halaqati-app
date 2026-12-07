#!/usr/bin/env python3
"""Exercise actual candidate RPCs through disposable PostgREST JWT role routing."""
import base64
import concurrent.futures
import hashlib
import hmac
import json
import os
import time
import urllib.error
import urllib.request

BASE = os.environ.get("FIXTURE_POSTGREST_URL", "http://127.0.0.1:38141")
SECRET = os.environ["FIXTURE_JWT_SECRET"].encode()

def uuid(n):
    return f"00000000-0000-4000-8000-{n:012d}"

def token(actor):
    def enc(data):
        return base64.urlsafe_b64encode(data).rstrip(b"=")
    header = enc(b'{"alg":"HS256","typ":"JWT"}')
    payload = enc(json.dumps({"role": "authenticated", "sub": uuid(actor), "exp": int(time.time()) + 600}).encode())
    value = header + b"." + payload
    return (value + b"." + enc(hmac.digest(SECRET, value, hashlib.sha256))).decode()

def rpc(name, args, actor=None):
    headers = {"Content-Type": "application/json"}
    if actor is not None:
        headers["Authorization"] = "Bearer " + token(actor)
    req = urllib.request.Request(BASE + "/rpc/" + name, json.dumps(args).encode(), headers)
    try:
        with urllib.request.urlopen(req, timeout=15) as res:
            return res.status, json.load(res)
    except urllib.error.HTTPError as err:
        return err.code, json.load(err)

def deny(name, args, actor):
    code, data = rpc(name, args, actor)
    assert code in (401, 403, 404), (name, actor, code, data)

def history(actor, student):
    req = urllib.request.Request(BASE + "/student_track_history?student_id=eq." + uuid(student),
                                 headers={"Authorization": "Bearer " + token(actor)})
    with urllib.request.urlopen(req, timeout=15) as res:
        return json.load(res)

assert history(10, 5), "assigned teacher cannot read own historical scope"
assert not history(11, 5), "unassigned teacher read protected history"
assert not history(14, 5), "guardian read staff history"
assert not history(15, 5), "frozen account read historical scope"

approve = dict(p_student_id=uuid(7), p_request_id=uuid(604), p_expected_track="general_hifz",
               p_start_surah=57, p_start_ayah=1, p_route="reverse_surahs_forward_ayahs",
               p_target_pages=60, p_continuous=True, p_reason="fixture HTTP concurrent replay",
               p_schedule=[0, 1, 2, 3, 4, 5, 6])
for actor in (None, 11, 14, 15, 16, 17, 21):
    deny("rc_stability_approve_khatm", approve, actor)
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    results = list(pool.map(lambda _: rpc("rc_stability_approve_khatm", approve, 10), range(2)))
assert all(code == 200 and data["ok"] and data["plan_id"] == uuid(604) for code, data in results), results
assert rpc("rc_stability_approve_khatm", {**approve, "p_target_pages": 61}, 10)[0] == 409

read={"p_session_id":uuid(700)}
capture={**read, "p_rows":[{"student_id":uuid(5),"plan_id":uuid(800),"activity_key":"hifz",
    "plan_updated_at":"2026-12-01T00:00:00Z","duty":{"kind":"hifz","pages":0.13,"line_keys":["523:1","523:2"]}}]}
for actor in (None, 11, 14, 15, 16, 17, 21):
    deny("rc_stability_session_duties", read, actor)
    deny("rc_stability_capture_session_duties", capture, actor)
code,data=rpc("rc_stability_capture_session_duties",capture,10)
assert code==200 and data["inserted"]==1, (code,data)
code,data=rpc("rc_stability_capture_session_duties",capture,10)
assert code==200 and data["inserted"]==0 and len(data["rows"])==1, (code,data)
code,data=rpc("rc_stability_session_duties",read,10)
assert code==200 and data["rows"][0]["duty"]["line_keys"]==["523:1","523:2"], (code,data)
print("PASS: authenticated JWT scope, deny roles, concurrent approval, receipt replay, immutable capture/read")
