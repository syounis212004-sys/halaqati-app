from pathlib import Path
b=Path("app/src/main/java/com/mohammedsamir/halaqati")
r=(b/"data/HalaqatiRepository.kt").read_text()
d=(b/"ui/screens/RecitationDialog.kt").read_text()
m=(b/"ui/screens/MushafScreen.kt").read_text()
s=(b/"ui/screens/StudentMushafFollowup.kt").read_text()
sql=Path("migration/manual/v29137_mushaf_marks_guard.sql").read_text()
assert 'selectionData.put("mushaf_marks_v1"' in r and 'markSessionRecitationsStale' in r
assert 'mushafSession.marksSnapshot() != initialMarks' in d and 'MushafMarkJson.encode' in d
assert 'if (persistReaderPage && !demoMode)' in m and 'else if (!readOnly && ids.isNotEmpty())' in m
assert 'readOnly = true, followupDetails' in s and 'decodeHistory' in s
assert 'mushaf_marks:selection_data->mushaf_marks_v1' in r and 'maxEntries = 10' in r
assert "aa_mushaf_marks_guard_v1" in sql and "PT409" in sql and "recitation_mushaf_scoring_trigger" in sql
print("v29137 mushaf source wiring passed")
