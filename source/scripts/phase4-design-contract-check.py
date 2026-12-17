from pathlib import Path
root = Path(__file__).resolve().parents[1]
ui = root / 'app/src/main/java/com/mohammedsamir/halaqati/ui'
def read(path): return (ui / path).read_text()
for package in ('screens', 'guardian'):
    cards = read(f'{package}/UnifiedCards.kt')
    assert cards.count('components.unified') == 7
    assert 'androidx.compose.material3.Card(' not in cards
tabs = read('components/SegmentedTabs.kt')
assert 'LocalReducedMotion.current' in tabs and 'offset { IntOffset(' in tabs
assert 'height(44.dp)' not in tabs and 'HalaqatiUiTokens.TouchTarget' in tabs
assert '"مسؤولون" to admins' in read('screens/OrgScreen.kt') and 'OwnerOrgStats(' in read('screens/OrgScreen.kt')
assert 'Icons.AutoMirrored.Filled.ArrowBack' in read('screens/SmartPlanPhasesUi.kt')
for name in ('components/RubStar.kt','screens/DonorScreen.kt'):
    assert 'LocalReducedMotion.current' in read(name)
bench = (root / 'benchmark/src/main/java/com/mohammedsamir/halaqati/benchmark/JourneyBenchmarks.kt').read_text()
assert bench.count('if (fixtureRole() == "teacher") "طلابي" else "الطلاب"') == 2
assert 'RoleNavigationPolicy.isStaff(profile.role)) DashboardScreen' in read('HalaqatiApp.kt')
org = read('screens/OrgScreen.kt')
assert 'retireAssociationConfirmed(a.id, profile.id)' in org and 'OrgSummaryRules.ASSOCIATIONS' in org and 'retired_at=is.null' in read('screens/OrgSummaryRules.kt')
assert 'حذف الجمعية' in org and 'independentCenters' in org
repo = (root / 'app/src/main/java/com/mohammedsamir/halaqati/data/HalaqatiRepository.kt').read_text()
body = repo.split('fun retireAssociationConfirmed(', 1)[1].split('fun deleteConfirmed(', 1)[0]
assert 'requireConfirmedMutationConnection()' in body and 'queue.size(expectedOwner) == 0' in body
assert 'rc_retire_association_v1' in body and 'result.optBoolean("ok", false)' in body
assert 'api.delete' not in body and 'rpcWrite' not in body
print('Phase-four targeted source wiring checks passed (not runtime tests)')
