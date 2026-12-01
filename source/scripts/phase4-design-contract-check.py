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
assert 'OrgStat("مسؤولون",' in read('screens/OrgScreen.kt')
assert 'Icons.AutoMirrored.Filled.ArrowBack' in read('screens/SmartPlanPhasesUi.kt')
for name in ('components/RubStar.kt','screens/DonorScreen.kt'):
    assert 'LocalReducedMotion.current' in read(name)
bench = (root / 'benchmark/src/main/java/com/mohammedsamir/halaqati/benchmark/JourneyBenchmarks.kt').read_text()
assert bench.count('if (fixtureRole() == "teacher") "طلابي" else "الطلاب"') == 2
assert 'RoleNavigationPolicy.isStaff(profile.role)) DashboardScreen' in read('HalaqatiApp.kt')
print('Phase-four targeted source wiring checks passed (not runtime tests)')
