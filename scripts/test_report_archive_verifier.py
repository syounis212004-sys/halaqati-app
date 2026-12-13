"""Offline verification against a disposable independent key, never a production identity."""
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
import uuid
from report_archive_verifier import verified_insert

def fixture(author, artifact, circle, content):
    return dict(protocol="halaqati-archive-v1", account_id=author, artifact_id=artifact,
                circle_id=circle, scope_revision=1, source_revision=1, format="pdf",
                artifact_hash=hashlib.sha256(content).hexdigest(), request_hash="a"*64,
                snapshot_hash="b"*64, style_hash="c"*64, document_hash="d"*64,
                source_complete=True, obligations_proven=True, metrics_proven=True,
                trusted_render_proven=True, snapshot_state="verified_complete")

def signed_test_input(claims):
    with tempfile.TemporaryDirectory() as folder:
        def run(*args):
            return subprocess.check_output(["openssl", *args],cwd=folder)
        run("genpkey","-algorithm","ED25519","-out","key.pem")
        public=run("pkey","-in","key.pem","-pubout","-outform","DER")[-32:]
        body=json.dumps(claims,sort_keys=True,separators=(",",":")).encode()
        Path(folder,"body").write_bytes(body)
        return body,run("pkeyutl","-sign","-inkey","key.pem","-rawin","-in","body"),public

class ArchiveVerifierTest(unittest.TestCase):
    def setUp(self):
        self.claims=fixture(*(str(uuid.uuid4()) for _ in range(3)),b"test")
    def test_integrity(self):
        body,sig,key=signed_test_input(self.claims)
        self.assertIn("for share", verified_insert(body,sig,key).lower())
        for invalid in [(body+b" ",sig,key),(body,sig,bytes(32)),(body,sig[:-1],key)]:
            with self.assertRaises(ValueError):
                verified_insert(*invalid)
    def test_incomplete_even_when_signed(self):
        for field,value in dict(source_complete=False,metrics_proven=1,obligations_proven=False,
                                trusted_render_proven=False,snapshot_state="partial",source_revision=0,
                                scope_revision=True,format="html",extra=True,account_id="bad").items():
            with self.subTest(field=field),self.assertRaises(ValueError):
                verified_insert(*signed_test_input({**self.claims, field:value}))

if __name__ == "__main__":
    unittest.main()
