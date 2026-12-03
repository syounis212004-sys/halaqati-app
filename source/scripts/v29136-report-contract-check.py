from pathlib import Path
base=Path("app/src/main/java/com/mohammedsamir/halaqati")
repo=(base/"data/HalaqatiRepository.kt").read_text()
ui=(base/"ui/screens/ReportsAndTools.kt").read_text()
assert 'ReportEvidenceIndex(' in repo and 'evidence.matching(studentId' in repo
assert 'reportSummary (fetch)' in repo and 'reportSummary (compute)' in repo and 'reportSummary (total)' in repo
assert 'newFixedThreadPool(3)' in repo and 'reportFetchPool.invokeAll' in repo
assert 'ReportInputFingerprint.digest' in repo and 'putBoundedReport' in repo
assert 'verifiedLocal == coreLocalStamp(owner)' in repo
assert 'AppGraph.repo.readReportPreview(key)' in ui and 'AppGraph.repo.writeReportPreview(key, raw)' in ui
print("v29136 report wiring checks passed")
