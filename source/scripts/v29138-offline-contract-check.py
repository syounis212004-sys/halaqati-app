"""Source wiring gate; runtime fixture/device tests remain separate."""
from pathlib import Path
base = Path("app/src/main/java/com/mohammedsamir/halaqati")
repo = (base / "data/HalaqatiRepository.kt").read_text()
cache = (base / "data/LocalCache.kt").read_text()
ui = (base / "ui/screens/CoreScreens.kt").read_text()
assert "PlanEvidenceState" in repo
assert "lastKnownPlanProgress" in repo and "lastKnownPlanProgress()" in ui
assert "publishAcknowledgedEvidence" in repo
assert "PLAN_ACK_PREFIX" in cache
assert "CoreWriteScopeRules" in cache or "CoreWriteScopeRules" in repo
assert "StudentPhotoBackfillWorker" in repo
assert "المقرر الحالي غير متاح" in ui
print("2.91.38 offline durability source wiring verified")
