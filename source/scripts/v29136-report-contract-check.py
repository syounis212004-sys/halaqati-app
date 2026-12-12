from pathlib import Path
base=Path("app/src/main/java/com/mohammedsamir/halaqati")
repo=(base/"data/HalaqatiRepository.kt").read_text()
ui=(base/"ui/screens/ReportsAndTools.kt").read_text()
assert 'ReportEvidenceIndex(' in repo and 'evidence.matching(studentId' in repo
assert 'reportSummary (fetch)' in repo and 'reportSummary (compute)' in repo and 'reportSummary (total)' in repo
assert 'newFixedThreadPool(3)' in repo and 'reportFetchPool.invokeAll' in repo
assert 'ReportInputFingerprint.digest' in repo and 'putBoundedReport' in repo
assert 'verifiedLocal == coreLocalStamp(owner)' in repo
# The old bounded preview API remains account scoped. Studio V2 reads network evidence only.
cache = repo[repo.index("fun readReportPreview("):repo.index("private fun reportPreviewScope(")]
assert cache.count('if (!key.startsWith("$owner|"))') == 2
assert 'envelope.optString("scope") != scope || currentUserId() != owner' in cache
assert 'if (currentUserId() == owner) cache.putBoundedReport(owner' in cache
live = (base/"ui/screens/ReportStudioLivePreview.kt").read_text()
reader = (base/"data/report/ReportStudioLiveReader.kt").read_text()
assert "ReportStudioLivePreview(" in ui and "reader.readReport(" in live
assert "reader.revalidate(it)" in live and "AppGraph.repo.currentUserId() == accountId" in live
for route in (ui, live, reader):
    assert "readReportPreview(" not in route and "writeReportPreview(" not in route
    assert "NativeReportCache" not in route
print("v29136 report wiring checks passed")
