"""Phase 2 source wiring checks: runtime/visual proof remains in Android CI."""
from pathlib import Path
b=Path("app/src/main/java/com/mohammedsamir/halaqati")
core=(b/"ui/screens/CoreScreens.kt").read_text()
repo=(b/"data/HalaqatiRepository.kt").read_text()
api=(b/"data/SupabaseApi.kt").read_text()
dialog=(b/"ui/screens/RecitationDialog.kt").read_text()
management=(b/"ui/screens/ManagementScreens.kt").read_text()
nav=(b/"ui/HalaqatiApp.kt").read_text()
dao=Path("offline-db/src/main/java/com/mohammedsamir/halaqati/data/OfflineDatabase.kt").read_text()
quick=core[core.index("fun QuickMemorizationScreen("):core.index("fun PlansScreen(")]
assert "saveQuickMemorization" in quick and "ensureSession(entry)" not in quick
assert "savedMistakes" in quick and "selectedStudentId" in quick
assert "restoreQuickSave(owner, receipt.writes, receipt.previousWrites)" in repo
assert "byDedupe(owner, it.dedupe) != it" in dao
assert "POST_IF_ABSENT" in repo and "resolution=ignore-duplicates" in api
assert "saveRecitationForSession" in dialog and "isNew = existing == null" in dialog
assert "retainHistoricalOverLimit" in dialog and "confirmValueChange" in dialog
assert "guardianChildren(forceRefresh = online || force, requireFresh = online)" in management
assert "rows = listOf(row)" in management and "initialStudentId=deepLinkedStudentId" in nav
assert "onOpenSyncCenter" in core and "onOpenSyncCenter={ navigate(\"sync_center\") }" in nav
assert "تقييم الحاضرين غير المقيّمين" in core
wf=Path("../.github/workflows/halaqati-v29125-validation.yml").read_text()
assert "fix/android-phase2-v29125" in wf and "cancel-in-progress: false" in wf
assert "phase1-performance-contract-check.py phase2-workflow-contract-check.py" in wf
print("Phase 2 source wiring checks passed; Android/SQL/physical acceptance remains separate")
