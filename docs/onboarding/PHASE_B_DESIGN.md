# حلقاتي Android — تصميم الجولة التعريفية (Phase B)
Status: first native signed-out integration, storyboard/preview studies; not a finished onboarding or screenshot review.
Current source base: 47e9eafb201fc33044b179778858cc33de006b45 (2.91.19); earlier design research was on RC115 and is historical. Evidence: Actions run 46232992818, Graphify job 141252751684 and design job 141252751708.

## Scope and evidence
Graphify queries located MainActivity, HalaqatiApp, AppViewModel, RoleNavigationPolicy, Theme, MushafScreenContent and MushafEngine.Session. Verified current HalaqatiApp branches Loading, SignedOut, Error, NeedsSetup, Pending, Frozen, Recovery, Ready; only SignedOut and login/register navigation are in scope. Keep error text and all authenticated states unchanged. MainActivity splash/forced update remain unchanged until offline behavior is verified. No write/network dependency in the tour itself.
RoleNavigationPolicy is a UI navigation allowlist, not evidence of all server write permissions. Use scoped wording, no promise of writes until verified.

| Feature | Admin | Teacher | Supervisor | Guardian | Observer (المانح) |
|---|---|---|---|---|---|
| Halaqas / students / sessions | yes | yes | follow-up | no staff routes | no |
| Smart plans | yes | yes (regular work mode) | no | children's plans | no |
| Reports / exams | yes | yes | yes | children's reports/exams | no staff reports |
| Mushaf | yes | yes | yes | yes | no |
| Certificates | yes | yes | no | achievements (not issuance) | no |
| Supervision / visits | yes | no | yes | no | no |
| Org / team | yes | no | yes (scope) | no | no |
| Users | yes | no | no | no | no |
| Donor awards / support / impact / stats | admin awards/support/chats | no | no | no | dedicated routes |
STUDENT and UNKNOWN also exist in enum. STUDENT has Home, GuardianProfile, Contests and Settings routes; do not advertise a selectable account type without verifying signup policy. OBSERVER is the actual enum behind donor, not DONOR. Contests are feature-flagged; omit from previews until checked. No payments claims.

## Brainstorming decision
A: full-screen screenshots only — fidelity but static, heavy and accessibility issues.
B: native Compose story chapters, a real logo, existing theme, isolated sample interactions and approved UI fixtures — chosen; balances fidelity, small APK and accessibility.
C: separate Lottie-heavy cinematic system — rejected; duplicates existing motion stack and risks battery, complexity and offline assets.
Signature visual: eight-point geometric rosette behind a distinct scene per chapter, not identical cards. Phone frames only where explaining actual UI. Use a calm opening and one deliberate motion focal point per scene. No blur/glass or new fonts.

## Design system
Use HalaqatiTheme, HalaqatiUiTokens, HalaqatiDesignColors, Cairo typography; do not override the app palette globally. Existing anchors Ink #163C32, Hero #103E32, Background #F7F8F3, Soft #EAF1E9, Gold #86621F, GoldSoft #F5EDD9. Dark uses existing semantic dark scheme, not inverted light. Text on colored surfaces uses corresponding on-colors. Gold ornament can use lighter decorative accent; text uses semantic colors. Verify contrast 4.5:1, touch >=48dp, 8dp spacing, 16dp gutters, 28dp hero corners; text 28–32sp headline, 16sp body, 14sp minimum useful labels with font scaling. All RTL, safe insets, scroll for large font/small viewport.

## Journey
Loading → existing session state check → Ready/other existing protected state unchanged.
SignedOut → general pages G1–G6 → role selector → role-specific pager → closing.
Login/register/skip available during all stages; auth UI back → prior tour state. Auth errors stay visible. Role choice local-only; do not share with account registration. Logout returns to G1. Rotation restores page/role/auth subroute; no first-run-only preference. Android Back moves one chapter or from auth back to tour; initial page uses existing system Back behavior. No demo account, no AppGraph/data repository in preview.

## Storyboard
| ID | Scene | Motion | Local interaction / evidence |
|---|---|---|---|
| G1 | real launcher_legacy logo, rosette, headline | 320ms reveal + 360ms scale | discover, login, register |
| G2 | phone frame with students/session sample, floating attendance summary | 120ms stagger | sample attendance toggle, no saved state |
| G3 | approved Mushaf fixture, word selection, error/prompt/undo + counters | touch ripple, score transition | gated on existing MushafMarkRenderingTest and verified renderer; no fabricated Quran or changed coordinates |
| G4 | weekly calendar and 3 track progress | 450ms progress reveal | choose a day; distinguish tracks, regular mode only |
| G5 | report progress and achievement | animated chart 450ms | choose illustrative week, labels not color alone |
| G6 | role relationship rosette | 5-node stagger | select role after general tour |
| R | role selector | 180ms selection feedback | no auth mutation |
| T1/T2/T3 | teacher students/sessions; recitation; plans/reports/certificates | touch / progress | scoped samples |
| S1/S2 | supervisor halaqas/teachers/visits; reports/comparison | stagger / chart | scoped samples, no smart plan/certificate controls |
| P1/P2 | parent child's plans/reports/exams; achievements | progress / reveal | view-only demo |
| A1/A2 | admin org/users/approvals; halaqas/reports | hierarchy / cards | local sample, no real permissions |
| D1/D2 | donor awards/support; impact/stats | reveal / chart | no payment or financial claims |
| END | logo and rosette | single reveal | login/register/change role/replay |
Each scene should have a distinct hero, two short lines of copy and stable controls. Reduced motion uses final state immediately. Cancel effects on offscreen and lifecycle below STARTED; no infinite animation. Existing motion preferences + system duration scale; use native Compose, existing Lottie only if strictly needed.

## Preview scope
Debug-only OnboardingStoryboardPreviews.kt enumerates G1–G6, R, all role scenes and END with the real theme and logo. Its geometric/metric mockup scenes are layout studies, NOT actual screenshots or verified feature replicas. G3 intentionally uses an explicit fixture-pending placeholder rather than inventing Quran content. Production feature integration and visual snapshots still pending.

## Skill evidence and decisions
- Ponytail: one-line SDK root fix, reuse existing theme/assets and Compose dependencies; no memory/dependency changes.
- Superpowers systematic-debugging: log error at sdkmanager tools, compare RC115 setup-android@v4 with explicit platform-tools, verify corrected CI step before claiming build success.
- Superpowers brainstorming + writing-plans: alternatives A/B/C above; user brief supplies approval of native pager and phase B; production integration remains gated by actual tests and user review before main.
- UI/UX Pro Max: successful design-system/Compose/accessibility searches; first style/product RTL queries had zero matches; refined to educational/minimalism in corrected workflow. Rejected Apple Liquid Glass and Latin font recommendation; retained chapter storytelling, progress and reduced motion.
- Anthropic Frontend Design: distinctive focal composition, no identical SaaS cards, deliberate type hierarchy and two-pass review; no web code.
- Android official performance/adaptive/testing: existing stack; review relevant reference files during implementation, no Navigation3 migration or framework upgrades. Runtime measurements not yet made.
- Graphify graph query was actually executed; use only relevant paths. Refresh incremental graph before PR.

## Acceptance before implementation complete
Previews in both modes rendered and inspected, actual source UI fixtures with fake data approved, Mushaf marks verified, actual auth back/recreation and role test matrix, airplane mode, TalkBack and 48dp, screenshot review + second pass, baseline/candidate APK size and release-mode performance when environment supports. No merge/release before user approval.
