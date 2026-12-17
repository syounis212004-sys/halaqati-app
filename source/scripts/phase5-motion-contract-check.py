from pathlib import Path
root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/mohammedsamir/halaqati/ui"
def read(p): return (ui / p).read_text()
assert "registerContentObserver" in read("theme/Motion.kt") and "unregisterContentObserver" in read("theme/Motion.kt")
assert "systemReduced || preferences.motion" in read("theme/Theme.kt")
assert "ANIMATOR_DURATION_SCALE" not in read("onboarding/OnboardingScreen.kt")
kit = read("components/HalaqatiMotionKit.kt")
assert kit.index("if (!active || reduced || !foreground) return this") < kit.index("rememberInfiniteTransition")
assert "progress.snapTo(1f)" in kit
assert "rememberInfiniteTransition" not in read("components/HalaqatiInsightKit.kt")
motion = read("components/HalaqatiMotion.kt")
assert "isPlaying = !reduced && foreground" in motion and "pop.snapTo(1f)" in motion
assert "LiveRegionMode.Polite" in motion and "LiveRegionMode.Polite" in read("components/Components.kt")
assert "heading()" in read("components/NourKit.kt") and "heading()" in read("components/EntityKit.kt")
assert "stateDescription" in read("components/EducationRatingSlider.kt")
assert '"importexport"' in read("components/HalaqatiNavMotion.kt")
wf = (root.parent / ".github/workflows/halaqati-v29128-validation.yml").read_text()
assert "PhaseFiveMotionAccessibilityTest" in wf and "PhaseFourDesignComponentsTest" in wf
assert "cancel-in-progress: false" in wf and "refs/heads/fix/android-phase5-v29128" in wf
print("Phase 5 source wiring verified; not runtime evidence")
