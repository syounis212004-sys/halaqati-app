# Android onboarding implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**Goal:** Native offline Arabic onboarding with general and role-specific chapters before authentication.
**Architecture:** Keep existing auth state as the sole security boundary; isolated UI-only pager, role content, sample scene state, no repositories. Reuse existing theme, assets and motion.
**Tech Stack:** Kotlin, Compose, HorizontalPager, Canvas, existing navigation, JUnit4/Compose tests.
**Spec:** docs/onboarding/PHASE_B_DESIGN.md

## Global constraints
No Supabase/RLS/auth rules, web repo, production data, Quran edits, dependency upgrades, main merge, release publication or new account types. Debug APK only for initial comparison. Keep Graphify fresh.

## Parallel work packages
### 1. Auth entry and pager state
Files: ui/HalaqatiApp.kt; new ui/onboarding/OnboardingScreen.kt; tests under existing app/src/test and androidTest.
- [ ] Test SignedOut/Error/Ready/other state behavior and local back/recreation; first establish failure.
- [ ] Implement local rememberSaveable page/role/auth UI state only, preserve callbacks and errors; protected states unchanged.
- [ ] Run tests including logout, auth return, session expiry, skip, RTL.

### 2. Content and roles
Files: new ui/onboarding/OnboardingContent.kt and role-specific previews; verify RoleNavigationPolicy, Models, signup flow and AppDestination.
- [ ] Test all advertised role features against navigation policy and verified source; avoid claim of write permissions.
- [ ] Implement immutable general + role chapter definitions; no account mutation.
- [ ] Verify all chapters and role switching offline; confirm STUDENT signup availability separately.

### 3. Native scenes and assets
Files: new ui/onboarding/OnboardingScenes.kt; existing theme and drawables reused.
- [ ] Render existing debug storyboards at phone/tablet/large font and both themes.
- [ ] Replace conceptual fixtures with matched real UI samples; no PII, no network.
- [ ] Test lifecycle animation cancellation, reduced motion, accessible labels and >=48dp.
- [ ] For Mushaf only use validated local asset and isolated session; require existing rendering regression test before showing marks.
- [ ] Review screenshots and improve once.

### 4. CI and integration
Files: .github/workflows/onboarding-v29119-validation.yml; existing knowledge tools.
- [ ] Validate SDK fix in Actions, record debug baseline on original source.
- [ ] Compile integrated feature; run unit and instrumented test jobs, screenshot job when emulator available.
- [ ] Compare equivalent APK variants and measure release-mode performance when possible; never claim unmeasured 60fps.
- [ ] graphify update . + snapshot, update PROJECT_MEMORY, commit reviewed generated graph.
- [ ] Draft PR with real screenshots and results; do not merge or publish.

## Review focus
Auth failures must not disappear; role choice cannot change authority; reduced motion and large font must stay usable; air-plane mode must not attempt demo requests; actual Mushaf marks and Quran source must not drift; existing protected states must remain unchanged.
