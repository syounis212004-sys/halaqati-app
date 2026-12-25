"""Source contract checks for 2.91.30; runtime tests remain separate."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=root/"app/src/main/java/com/mohammedsamir/halaqati/ui/screens"
v2=(ui/"AwardsV2Screen.kt").read_text()
legacy=(ui/"AwardsScreen.kt").read_text()
assert 'var archive by rememberSaveable(profile.id) { mutableStateOf(false) }' in v2, "V2 must open first"
assert "أرشيف التكريم المعتمد سابقًا" not in v2
assert 'if (tab == 4 && onOpenArchive != null)' in v2
assert 'AwardSelection("الحلقة أو البرنامج"' in v2
assert 'AwardSelection("نوع التكريم"' in v2
assert 'AwardSelection("الفئة"' in v2
assert '&& !staleDraft' in v2 and 'needs_recompute' in v2
assert "تجربة محرك التكريم المطور" not in v2
assert 'list.filter { it.optString("status") == "approved" }' in legacy, "Historical portal must not expose drafts"
assert all(x not in legacy for x in ("computeAwards(", "approveAwards(", "excludeAward(")), "Historical portal must not mutate old results"
print("2.91.30 award portal source contracts passed")

repo=(ui.parent.parent/"data/HalaqatiRepository.kt").read_text()
core=(ui/"CoreScreens.kt").read_text()
assert "fun studentPlanMonthHistoryResult(" in repo, "Archive must report fresh/cache/unavailable"
assert "AppGraph.repo.studentPlanMonthHistoryResult(student.id)" in core
assert "if (!loading && fresh && rows.isEmpty())" in core
assert "val percent = if (target > .001 && done != null) done * 100.0 / target else null" in core
assert "عرض تفاصيل الشهر" in core and "الإنجاز غير متحقق منه" in core

assert "val incompleteCount =" in v2
assert '"الإدارة"' in v2 and "if (tab == 4" in v2
assert "incompleteCount == 0" in v2
assert "eligibilityFilter" in v2
assert 'Text("المركز ${row.optInt("rank")}"' in v2
