"""Baseline structural evidence only: success here is NOT a release gate."""
from pathlib import Path
p=Path(__file__).resolve().parents[1]/"app/src/main/java/com/mohammedsamir/halaqati"
repo=(p/"data/HalaqatiRepository.kt").read_text()
ui=(p/"ui/screens/CoreScreens.kt").read_text()
rules=(p/"plans/SmartPlanActivityRules.kt").read_text()
def check(name, present):
    if not present: raise AssertionError("Baseline changed or probe invalid: "+name)
    print("OBSERVED_STATIC_RED "+name)
check("BUG-02/12 future coverage", "maxOf(today, enginePlans.maxOf { it.endDate })" in repo)
check("BUG-04 missing manual hifz override", repo.count("startOverride = explicitPhaseStart ?: tathbitStart")>=2)
check("BUG-11 future evidence", 'row.type != "tathbit" || it.date <= today' in repo and 'activity != "sard" -> passingRecitations' in repo)
check("BUG-15 cancellation", 'CancellationException("V3 synchronization incomplete:' in repo)
check("BUG-07 upsert transport", 'queued("POST", "/rest/v1/recitation_entries?on_conflict=id"' in repo)
check("BUG-08 all plans cleared", "planSnapshotsByStudent = emptyMap(); planEvidenceUnavailable = true" in ui)
check("BUG-09 generic route boundary", "val nextSurah = anchorEnd.surah - 1" in rules and 'activity in setOf("hifz", "sard") -> 2' in rules)
bundle=repo.split("fun createSmartPlanBundle(",1)[1].split("fun queueSnapshot",1)[0]
check("BUG-14 bundle cache missing phases/states", "upsertPlanCache" in bundle and "runInTransaction" not in bundle)
for name in ("queued","upsertPlanCache"):
    body=repo.split("fun "+name+"(",1)[1].split("\n    private fun ",1)[0]
    check("BUG-13 "+name+" direct clear", "planSnapshotMemory = emptyList()" in body and "invalidatePlanSnapshotMemory()" not in body.split("planSnapshotMemory = emptyList()",1)[0])
print("STATIC BASELINE PROBES COMPLETE — runtime gates remain OPEN")
