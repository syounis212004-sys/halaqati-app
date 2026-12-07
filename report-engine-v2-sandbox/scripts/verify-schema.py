import json
import pathlib
import sys
from jsonschema import Draft202012Validator, FormatChecker

schema_path = pathlib.Path(sys.argv[1])
vectors_path = pathlib.Path(sys.argv[2])
expected_hashes_path = pathlib.Path(sys.argv[3]) if len(sys.argv) > 3 else None

schema = json.loads(schema_path.read_text(encoding="utf-8"))
vectors = json.loads(vectors_path.read_text(encoding="utf-8"))

# Apply P0 schema refinements in-memory if validating against R2 base schema:
# 1) forecast.remainingDays -> forecast.remainingScheduledSessions
# 2) row.rank & outcome.rank integer minimum 0 -> 1
forecast = schema["$defs"]["forecast"]
if "remainingDays" in forecast.get("required", []):
    forecast["required"] = [
        "remainingScheduledSessions" if k == "remainingDays" else k
        for k in forecast["required"]
    ]
if "remainingDays" in forecast.get("properties", {}):
    forecast["properties"]["remainingScheduledSessions"] = forecast["properties"].pop("remainingDays")

for def_name in ("row", "outcome"):
    for branch in schema["$defs"][def_name]["properties"]["rank"]["anyOf"]:
        if branch.get("type") == "integer" and branch.get("minimum", 1) < 1:
            branch["minimum"] = 1

Draft202012Validator.check_schema(schema)
validator = Draft202012Validator(schema, format_checker=FormatChecker())

pos_ok = 0
for rt, snap in vectors["positiveSnapshots"].items():
    errs = sorted(validator.iter_errors(snap), key=lambda e: list(e.path))
    if errs:
        print(f"FAIL schema positive {rt}:")
        for e in errs:
            print("  -", list(e.path), e.message)
        sys.exit(1)
    pos_ok += 1

neg_schema_rejected = 0
for nc in vectors["negativeCases"]:
    errs = list(validator.iter_errors(nc["snapshot"]))
    if nc["expectedLayer"] == "both":
        if not errs:
            print(f"FAIL schema negative {nc['id']} unexpectedly passed JSON Schema!")
            sys.exit(1)
        neg_schema_rejected += 1

if expected_hashes_path:
    expected = json.loads(expected_hashes_path.read_text(encoding="utf-8"))
    assert vectors["jcsReference"]["sha256"] == expected["jcsRefSha256"], "JCS ref SHA-256 mismatch"
    assert vectors["invarianceCheck"]["baseHash"] == expected["invarianceBaseHash"], "Invariance hash mismatch"
    for rt, exp_hash in expected["familyHashes"].items():
        got_hash = vectors["positiveSnapshots"][rt]["contentHash"]
        assert got_hash == exp_hash, f"Family {rt} hash mismatch: {got_hash} != {exp_hash}"

print(
    json.dumps(
        {
            "schemaStatus": "PASS",
            "draft": "2020-12",
            "positiveFamiliesSchemaValid": pos_ok,
            "negativeCasesRejectedBySchema": neg_schema_rejected,
            "expectedHashesVerified": expected_hashes_path is not None,
        },
        indent=2,
    )
)
