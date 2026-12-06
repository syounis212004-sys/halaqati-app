#!/usr/bin/env python3
"""Compatibility verifier for the already-committed v2.91.40 repository wiring.

The old patch helper is retired: repository source now includes the reviewed
wiring and additional protection. This command never modifies source files.
"""
from pathlib import Path
import sys

target = Path(__file__).resolve().parents[1] / "app/src/main/java/com/mohammedsamir/halaqati/data/HalaqatiRepository.kt"
if len(sys.argv) > 2:
    target = Path(sys.argv[2])
content = target.read_text(encoding="utf-8")
required = [
    "mobileDeltaCoordinator.runV3(",
    'api.rpc("rc_mobile_delta_v3"',
    "MobileCoreHead.isSupportedProtocol(",
    "cache.activeDeltaCursorMetadata(",
    "cache.hasActiveDeltaCursor(",
    "publishDeltaRead(",
    "mobileDeltaCoordinator.isCurrentRead(",
    "withDeltaCommit(owner, generation)",
    "verifyOperationalSync(owner)",
]
missing = [anchor for anchor in required if anchor not in content]
if missing:
    raise SystemExit("Missing committed wiring: " + ", ".join(missing))
print("OK: reviewed V3 repository wiring already committed; no edits needed")
