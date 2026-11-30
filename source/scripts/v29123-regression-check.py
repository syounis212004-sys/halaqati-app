from pathlib import Path
b=Path('app/src/main/java/com/mohammedsamir/halaqati')
r=(b/'ui/screens/RecitationDialog.kt').read_text()
c=(b/'ui/screens/CoreScreens.kt').read_text()
m=(b/'ui/screens/MushafScreen.kt').read_text()
d=(b/'ui/screens/DashboardScreen.kt').read_text()
repo=(b/'data/HalaqatiRepository.kt').read_text()
assert r.count('CompactTilawahCounter("')==3
assert 'حفظ مسودة" else "إلغاء", maxLines = 1, softWrap = false' in r
assert 'if (adminScope) adminSessionScope = id else' in c
assert 'UserRole.ADMIN ||' in d
assert 'applyTilawah(listOf(id), pg)' in m and 'else MushafDock(' in m
assert 'Tool.Tap -> TilawahMarks.toggleWord(' in m
assert 'Tool.Highlight -> TilawahMarks.markSpan(' in m
assert 'onSetOccurrences = ' in m
assert 'rpcObject("rc_finish_session_v13"' in repo
assert 'closeConfirm = true' in c and 'خروج مؤقت' in c
print('2.91.23 screen separation and manual close contracts passed')
