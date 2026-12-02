"""Source wiring checks, not runtime performance proof."""
from pathlib import Path
r=Path("app/src/main/java/com/mohammedsamir/halaqati")
repo=(r/"data/HalaqatiRepository.kt").read_text()
cache=(r/"data/LocalCache.kt").read_text()
vm=(r/"ui/dashboard/DashboardViewModel.kt").read_text()
report=(r/"ui/screens/ReportsAndTools.kt").read_text()
sql=Path("migration/manual/v29134_mobile_delta.sql").read_text()
assert "rc_mobile_delta_v1" in repo and "security invoker" in sql.lower()
assert "cache.commitDeltaEntries" in repo and "db.runInTransaction" in cache
assert "fun cachedPlanSnapshots" in repo and "cachedOnlyRows = local?.recitations" in repo
assert "evidenceCovers(owner, from, to)" in repo
assert "existing.key == memoKey" in repo and "planMemo = nextMemo" in repo
assert "fun refreshMobileCoreNow()" in repo and "MobileCoreDeltaWorker" in repo
assert "queueSnapshot(1).isNotEmpty()" in repo
assert "repository.cachedPlanSnapshots" in vm
assert "hasPreviewData" in report and "!loading && hasPreviewData" in report
assert "revoke all on function public.rc_mobile_delta_v1" in sql
print("Mobile delta source contracts passed")
