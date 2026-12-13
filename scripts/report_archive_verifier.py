"""Server worker boundary. The caller supplies a deployment-pinned public key,
never a key from the submitted envelope. No signing keys or client RPC here.
Run the resulting statement only on the private verifier connection.
"""
import hashlib
import json
import re
import uuid
from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey

IDS = ("artifact_id", "account_id", "circle_id")
HASHES = ("request_hash", "snapshot_hash", "style_hash", "document_hash", "artifact_hash")
FLAGS = ("source_complete", "metrics_proven", "obligations_proven", "trusted_render_proven")
REVISIONS = ("scope_revision", "source_revision")

def verified_insert(body: bytes, signature: bytes, pinned_key: bytes) -> str:
    if len(body) > 4096 or len(signature) != 64 or pinned_key == bytes(32):
        raise ValueError("Invalid envelope")
    try:
        Ed25519PublicKey.from_public_bytes(pinned_key).verify(signature, body)
    except InvalidSignature as error:
        raise ValueError("Invalid independent signature") from error
    c = json.loads(body)
    if not isinstance(c, dict) or set(c) != {*IDS, *HASHES, *FLAGS, *REVISIONS,
                                             "format", "protocol", "snapshot_state"}:
        raise ValueError("Unexpected evidence schema")
    if json.dumps(c, sort_keys=True, separators=(",", ":")).encode() != body:
        raise ValueError("Noncanonical evidence")
    if (c["protocol"] != "halaqati-archive-v1" or c["snapshot_state"] != "verified_complete"
            or any(c[k] is not True for k in FLAGS)
            or any(type(c[k]) is not int or not 0 < c[k] < 2**63 for k in REVISIONS)
            or any(not isinstance(c[k], str) or str(uuid.UUID(c[k])) != c[k] for k in IDS)
            or any(not isinstance(c[k], str) or not re.fullmatch("[0-9a-f]{64}", c[k]) for k in HASHES)
            or c["format"] not in ("pdf", "png", "xlsx", "docx")):
        raise ValueError("Incomplete or malformed evidence")
    key_id = hashlib.sha256(pinned_key).hexdigest()
    digest = hashlib.sha256(pinned_key + signature + body).hexdigest()
    # Only validated UUIDs, lowercase hex, enumerations and bounded integers
    # enter this private statement. Lock both clocks until the receipt commits.
    predicates = " and ".join(f"a.{k}='{c[k]}'" for k in (*HASHES, "account_id", "circle_id", "format"))
    return f"""
do $verify$
declare scope_rev bigint; source_rev bigint;
begin
 select revision into strict scope_rev from halaqati_report_v2_private.scope_revision where singleton for share;
 select revision into strict source_rev from halaqati_report_v2_private.source_revision where singleton for share;
 insert into halaqati_report_v2_private.archive_source_attestation
 (artifact_id, verifier_id, proof_hash, source_complete, obligations_proven, metrics_proven,
  trusted_render_proven, proof_origin, source_revision, verified_snapshot_hash)
 select a.id,'ed25519:{key_id}','{digest}',true,true,true,true,
        'independent_server_verifier',source_rev,a.snapshot_hash
 from halaqati_report_v2_private.staged_artifact a
 where a.id='{c["artifact_id"]}' and {predicates}
   and scope_rev={c["scope_revision"]} and a.scope_revision=scope_rev
   and source_rev={c["source_revision"]}
   and a.artifact_hash=encode(sha256(a.artifact_bytes),'hex');
 if not found then raise exception 'stale or mismatched report proof' using errcode='55000'; end if;
end $verify$;
"""


def main():
    """Private worker input: signed manifest bytes and detached signature.
    PG service credentials and the trusted Ed25519 key belong to the operator.
    Never expose this process or its database role through the application API.
    """
    import argparse
    import os
    from pathlib import Path
    import subprocess

    parser = argparse.ArgumentParser()
    parser.add_argument("manifest", type=Path)
    parser.add_argument("signature", type=Path)
    args = parser.parse_args()
    key = bytes.fromhex(os.environ["REPORT_ARCHIVE_VERIFIER_PUBLIC_KEY_HEX"])
    with args.manifest.open("rb") as doc, args.signature.open("rb") as sig:
        sql = verified_insert(doc.read(4097), sig.read(65), key)
    if not os.environ.get("PGSERVICE"):
        raise RuntimeError("Private verifier PGSERVICE required")
    subprocess.run(["psql", "-X", "-w", "-v", "ON_ERROR_STOP=1"],
                   input=sql, text=True, check=True)


if __name__ == "__main__":
    main()
