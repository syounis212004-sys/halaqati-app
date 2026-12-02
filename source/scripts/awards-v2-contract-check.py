from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=root/"app/src/main/java/com/mohammedsamir/halaqati/ui"
repo=(ui.parent/"data/HalaqatiRepository.kt").read_text()
screen=(ui/"screens/AwardsV2Screen.kt").read_text()
sql=(root/"migration/proposals/monthly_awards_v2_policy.sql").read_text()
runs=(root/"migration/proposals/monthly_awards_v2_preview.sql").read_text()
wf=(root.parent/".github/workflows/halaqati-v29129-validation.yml").read_text()
for endpoint in ("rc_award_policy_v2","rc_save_award_policy_v2","rc_awards_v2_context","rc_awards_v2_snapshot","rc_awards_v2_compute","rc_awards_v2_review"):
    assert endpoint in repo and endpoint in sql+runs
assert "weights must sum to 100" in sql and "x<minimum" in sql
assert "cardinality(missing)=0" in sql
assert "legacy approved month preserved" in runs and "approved scope requires explicit reopen reason" in runs
assert "scope_role" in runs and "student_guardians" in runs and "donor_halaqas" in runs
assert "phone" not in runs
assert "cache.get(owner, key, null)" in repo and 'cache.invalidate(owner, "award-v2:")' in repo
assert "snapshot = null" in screen and "awardV2Policy" in screen and "saveAwardV2Policy" in screen
assert "NativeReportExport.exportXlsx" in screen and "AwardsV2Export.pdf" in screen
assert "awards-v2-sql:" in wf and "manual-finish-sql, awards-v2-sql]" in wf
assert "cancel-in-progress: false" in wf
print("Awards v2 source wiring checked; SQL fixtures and Android execution are separate gates")
