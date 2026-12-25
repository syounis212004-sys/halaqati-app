#!/usr/bin/env python3
"""Structural guard for the one-scroll-path session roster; device test verifies gestures."""
from pathlib import Path

screen = (Path(__file__).resolve().parents[1] / "app/src/main/java/com/mohammedsamir/halaqati/ui/screens/CoreScreens.kt").read_text()
# Scope the guard to the roster, not unrelated animations in CoreScreens.
start = screen.index("internal fun SessionRosterScreen(")
end = screen.index("\n@Composable", start)
roster = screen[start:end]
assert "headerExpanded" not in roster, "Index-driven/discontinuous roster header"
assert 'item(key = "session-roster-expanded-header"' in roster, "Expanded controls must be part of the lazy list"
assert roster.index("LazyColumn(") < roster.index('item(key = "session-roster-expanded-header"') < roster.index("items(visibleStudents"), "Header and cards must share one viewport"
assert 'rosterListState.animateScrollToItem(0)' in roster, "Search must return smoothly to the header"
assert 'clipToBounds().testTag("session-roster-scroll")' in roster, "Constrain card drawing to measured list viewport"
assert 'val visibleFraction' in roster and 'header.offset + header.size' in roster, "Use measured scroll pixels, not index thresholds"
assert 'items(visibleStudents, key = { it.id }' in roster, "Retain stable roster identity"
print("session roster motion contract passed")
