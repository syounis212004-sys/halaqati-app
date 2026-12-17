#!/usr/bin/env python3
"""Targeted new publication test; does not run any previously validated test suite."""
from report_archive_verifier import verified_insert
from test_report_archive_verifier import fixture, signed_test_input
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import uuid

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("local", ROOT/"scripts/report-v2-local-supabase.py")
local = importlib.util.module_from_spec(spec)
spec.loader.exec_module(local)

def main():
    with tempfile.TemporaryDirectory(prefix="report-v2-publish-") as directory:
        work = Path(directory)
        local.run("supabase","init",cwd=work)
        config = work/"supabase/config.toml"
        raw,n = re.subn(r"(?m)^major_version\s*=\s*\d+\s*$","major_version = 17\n",config.read_text())
        assert n == 1
        config.write_text(raw)
        try:
            local.run("supabase","start",cwd=work,capture=True)
            env = json.loads(local.run("supabase","status","-o","json",cwd=work,capture=True).stdout)
            db = local.loopback(env["DB_URL"],("postgres","postgresql"),54322)
            base = local.loopback(env["API_URL"],("http",),54321).rstrip("/")
            anon,service = env["ANON_KEY"],env["SERVICE_ROLE_KEY"]
            def psql(*args,input=None,capture=False,stderr=None):
                return local.run("psql","-X","-v","ON_ERROR_STOP=1",db,*args,cwd=work,input=input,capture=capture,stderr=stderr)
            psql("-f",str(ROOT/"source/migration/tests/report_v2_archive_publication_setup.sql"))
            def actor(role):
                email=uuid.uuid4().hex+"@example.invalid"; password=uuid.uuid4().hex+"aA9!"
                status,user=local.api(base,"/auth/v1/admin/users",service,service,{"email":email,"password":password,"email_confirm":True})
                assert status in (200,201)
                aid=str(uuid.UUID(user["id"]))
                psql("-v","actor="+aid,"-v","role="+role,input="insert into public.fixture_report_actors(id,role,circle) values (:'actor',:'role','00000000-0000-0000-0000-000000000011');")
                status,session=local.api(base,"/auth/v1/token?grant_type=password",anon,payload={"email":email,"password":password})
                assert status==200
                return aid,session["access_token"]
            author,author_token=actor("teacher")
            reviewer,reviewer_token=actor("admin")
            other,other_token=actor("teacher")
            guardian,guardian_token=actor("guardian")
            status,_=local.api(base,"/storage/v1/bucket",service,service,{"id":"halaqati-report-v2-private","name":"halaqati-report-v2-private","public":False,"file_size_limit":8388608})
            assert status in (200,201)
            # Synthetic source proof is intentionally seeded only here; no production attestor.
            artifact=psql("-Atq","-v","author="+author,"-v","reviewer="+reviewer,input="""
select halaqati_report_v2_private.stage_artifact(:'author','00000000-0000-0000-0000-000000000011',1,repeat('a',64),repeat('b',64),repeat('c',64),repeat('d',64),'pdf',encode(sha256(convert_to('%PDF-1.4 synthetic fixture','UTF8')),'hex'),convert_to('%PDF-1.4 synthetic fixture','UTF8')) as artifact \\gset
select :'artifact';
""",capture=True).stdout.strip()
            artifact=str(uuid.UUID(artifact))
            claims=fixture(author,artifact,"00000000-0000-0000-0000-000000000011",b"%PDF-1.4 synthetic fixture")
            for field,value in (("source_revision",2),("scope_revision",2),("artifact_hash","0"*64),
                                ("account_id",other),("snapshot_hash","0"*64),("format","png")):
                invalid=verified_insert(*signed_test_input({**claims,field:value}))
                try:
                    psql(input=invalid,capture=True,stderr=subprocess.PIPE)
                except subprocess.CalledProcessError as error:
                    if "stale or mismatched report proof" not in error.stderr:
                        raise
                else:
                    raise AssertionError("accepted mismatched evidence: "+field)
            statement=verified_insert(*signed_test_input(claims))
            psql(input=statement)
            try:
                psql(input=statement,capture=True,stderr=subprocess.PIPE)
            except subprocess.CalledProcessError as error:
                if "duplicate key" not in error.stderr:
                    raise
            else:
                raise AssertionError("accepted replayed evidence")
            # Prove stale evidence is rejected at review time, before a decision is persisted.
            try:
                psql("-Atq","-v","artifact="+artifact,"-v","reviewer="+reviewer,input="""
begin;
update halaqati_report_v2_private.source_revision set revision=revision+1;
select set_config('request.jwt.claim.sub',:'reviewer',true);
select halaqati_report_v2_private.review_staged_artifact(:'artifact','review_accepted','verified',encode(sha256(convert_to('%PDF-1.4 synthetic fixture','UTF8')),'hex'));
rollback;
""", capture=True, stderr=subprocess.PIPE)
            except subprocess.CalledProcessError as error:
                if "stale review evidence" not in error.stderr:
                    raise
            else:
                raise AssertionError("review accepted changed source revision")
            psql("-Atq","-v","artifact="+artifact,"-v","reviewer="+reviewer,input="""
select set_config('request.jwt.claim.sub',:'reviewer',false) as unused \\gset
select halaqati_report_v2_private.review_staged_artifact(:'artifact','review_accepted','verified',encode(sha256(convert_to('%PDF-1.4 synthetic fixture','UTF8')),'hex')) as unused \\gset
""",capture=True)
            # Enable only in this disposable fixture, after proving disabled default.
            assert psql("-Atc","select enabled from halaqati_report_v2_private.publication_rollout",capture=True).stdout.strip()=="f"
            psql("-c","update halaqati_report_v2_private.publication_rollout set enabled=true; notify pgrst,'reload schema';")
            # Real local service/author tokens are process-only and never logged.
            test_env={**local.ENV,"LOCAL_API":base,"LOCAL_ANON":anon,"LOCAL_SERVICE":service,
                      "AUTHOR_TOKEN":author_token,"OTHER_TOKEN":other_token,"GUARDIAN_TOKEN":guardian_token,
                      "ARTIFACT_ID":artifact,"LOCAL_DB":db}
            subprocess.run(["node",str(ROOT/"source/supabase/functions/halaqati-report-download/live_test.mjs")],
                           check=True,cwd=work,env=test_env)
        finally:
            subprocess.run(["supabase","stop","--no-backup"],cwd=work,env=local.ENV,stdout=subprocess.DEVNULL,check=False)
if __name__=="__main__":main()
