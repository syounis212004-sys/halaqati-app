"""Source wiring checks supplement (not replace) JVM and Android regressions."""
from pathlib import Path
b=Path("app/src/main/java/com/mohammedsamir/halaqati")
repo=(b/"data/HalaqatiRepository.kt").read_text()
vm=(b/"ui/AppViewModel.kt").read_text()
core=(b/"ui/screens/CoreScreens.kt").read_text()
api=(b/"data/SupabaseApi.kt").read_text()
dashboard=(b/"ui/dashboard/DashboardViewModel.kt").read_text()
for step, call in [("STUDENTS","refreshStudents(requireRemote = true)"),("SESSIONS","refreshSessions(includeArchived = false, requireRemote = true)"),("PLANS","refreshPlans(requireRemote = true)")]:
    assert f"step(FullRefreshPolicy.Step.{step}) {{ {call} }}" in repo
assert 'check(success) { "Critical remote refresh failed" }' in repo
assert 'lastPushAt = now, lastPullAt = now' not in repo
assert 'repo.syncNow()' not in vm and 'AppGraph.connectivity.requestImmediateSync()' in vm
assert 'state.copy(syncing = current.syncing, error = current.error)' in vm
assert 'prefetchedQueue = q' in core and 'queueSnapshot(1500)' in core
assert 'RequestStats.global.recordResponse(method, url, text)' in api
assert 'refreshGeneration == generation' in dashboard
assert 'include(":benchmark")' in Path("settings.gradle.kts").read_text()
print("Phase 1 source wiring checks passed; runtime and physical baseline remain separate")
