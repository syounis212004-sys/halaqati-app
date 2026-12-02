from pathlib import Path
root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/mohammedsamir/halaqati/ui"
org = (ui / "screens/OrgScreen.kt").read_text()
rules = (ui / "screens/OrgSummaryRules.kt").read_text()
nav = (ui / "HalaqatiApp.kt").read_text()
assert "retired_at=is.null" in rules
assert org.count("OrgSummaryRules.ASSOCIATIONS") == 2
assert "select=id&limit=200" not in org
assert "requireKnownResult = true" in org
assert "localMutationEpoch.collectAsState()" in org and "syncEpoch.collectAsState()" in org
assert "nav.returnToHome()" in nav
assert "if (destination == AppDestination.Home) { navigateTo(destination); return }" in nav
assert "popBackStack(AppDestination.Home.route, inclusive = false)" in (ui / "navigation/HomeNavigation.kt").read_text()
awards = (ui / "screens/AwardsScreen.kt").read_text()
assert 'LaunchedEffect(profile.id, month, scopeKind, revision)' in awards
assert 'awardPayloadMatches(payload, selectedMonth, selectedScope)' in awards
assert 'SegmentedTabs(listOf("الملخص", "الترتيب", "الأهلية", "الإعدادات")' in awards
assert 'optJSONArray("tathbit")' in awards
assert 'setDonorContact(' not in awards
print("Organization, home navigation and legacy awards source contract verified")
