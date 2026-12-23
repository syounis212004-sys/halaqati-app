# Halaqati Guardian, Mushaf and Stability Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: use superpowers:executing-plans or subagent-driven-development if delegation is explicitly enabled. Steps use checkboxes for tracking. This is a handoff to Codex; do not execute during the handoff-writing turn.

**Goal:** Restore safe lifecycle revocation, canonical khatm-to-stabilization and a reliable, premium guardian/Mushaf experience without disrupting offline-first behavior.

**Architecture:** Maintain backend authorization and authoritative plan/event state; Android observes and renders that state via existing scoped repository, Room and Compose. Work in independently tested vertical slices, backend-first for P0, then guardian data contracts, then UI and verification. No unrelated refactors.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3 / Expressive where current supported API allows, Compose Animation, Room, Supabase PostgreSQL/RLS/RPC, GitHub Actions.

**Spec:** [Halaqati 2026-12-23 specification](../specs/2026-12-23-halaqati-guardian-mushaf-stability.md)

## Global constraints

- Branch inherited PR #138; preserve #137 and #138 behavior, compare branch base/head. #139 independent guardian registration SQL separate; do not assume merged or deployed.
- True Cairo, Arabic RTL, light/dark, cohesive ornaments and dimensional gradient icons; not flat UI. Preserve minSdk 23 and Android 16/17 compatibility; actual build toolchain is source of truth. Pages-only, exactly two student tracks; preserve approved evaluation logic.
- No production writes/migrations/release/merge without approval. Keep account/circle scoping, RLS, credentials, sensitive logs, Room/outbox and healthy offline-first behavior. Synthetic test records only. No external web repo edit.
- Read AGENTS.md, docs/PROJECT_MEMORY.md, relevant installed Halaqati / security / systematic-debugging / TDD / verification / UI UX Pro Max skills. Bootstrap Graphify first; use existing tests/CI, verify and refresh graph. No placeholder files/speculative symbols turned into production code.

## Task 0 — Baseline and trace map

**Files to locate:** AGENTS.md, docs/PROJECT_MEMORY.md, `tools/knowledge/bootstrap.sh`, `tools/knowledge/manage.py`, `source/app/build.gradle.kts`, `source/migration/`, `source/scripts/`, `.github/workflows/`.
Known native paths under `source/app/src/main/java/com/mohammedsamir/halaqati/`: `data/HalaqatiRepository.kt`, `ui/AppViewModel.kt`, `ui/screens/AuthScreens.kt`, `ui/HalaqatiApp.kt`. Confirm current paths using Graphify rather than relying on historical line numbers.

- [ ] Checkout existing handoff branch without reset; `git status -sb; git log -5 --oneline; git diff --stat origin/codex/session-steps-cairo-20261222...HEAD`. Verify no unexpected/crucial working-tree edits. Never force push.
- [ ] Run `bash tools/knowledge/bootstrap.sh`; `cat docs/PROJECT_MEMORY.md`. Query `graphify query "account deletion authorization revocation auth session AppViewModel resume reconnect outbox flush" --budget 900`; `graphify query "khatm completion smart plan stabilization student track history canonical daily duty" --budget 900`; `graphify query "guardian dashboard latest session attendance recitation quality student Mushaf mark navigation" --budget 900`; `graphify query "theme icon components ornament student hero card" --budget 900`. Verify exact paths and symbols with `graphify explain` and bounded reads.
- [ ] Inspect active PR #138, #137 and #139; document which changes are inherited and whether #139 is relevant. Determine deployed DB schema vs branch migration signatures. Read targeted RLS/RPC/account and track definitions via Supabase read-only introspection; never print PII.
- [ ] Discover actual test/build entry points: in `source/` run `./gradlew :app:tasks --all`; from repository root run `gh workflow list --all` and inspect named workflow triggers, inputs, secrets usage without exposing values. If dependency installation or test infrastructure fails, report precise error and adapt using documented project tooling. Baseline the relevant suites before changes.
- [ ] Write a narrow trace map (actual file/symbol/path and failing behavior) in development notes; don't claim anything is root cause until reproduced.

## Task 1 — P0 account deletion: server authorization

**Interfaces:** existing admin delete or deactivate flow -> deployed user/profile/session lifecycle -> authenticated access predicate -> all protected table/RPC/write paths. Reuse established trusted functions; no new client-supplied role/privileges. Define an authoritative revocation result that Android can interpret.

- [ ] Add failing staging regression with synthetic account authorized before removal; capture existing JWT/session, delete/deactivate via actual server-side authorized path. Assert immediately: old token may be cryptographically valid, but protected SELECT/RPC/INSERT/UPDATE denial is observed; refresh cannot restore permission; unrelated active account still succeeds; freeze/approval state remains distinct and correct. Test direct RPC and table access, not only UI. Use current docs for Supabase Auth token/session behavior; never paste signing/refresh tokens into output.
- [ ] Run failing test in isolated database against baseline; record exact denied/not-denied behavior and trace which RLS/RPC or auth control is missing. If branch costs or staging authorization are required, pause and request that one necessary approval. Do not run destructive tests on production.
- [ ] Implement smallest backend fix to enforce current account existence/active/approved/nonrevoked state before protected access. Preserve existing membership/role checks and RLS, restrict any internal function ACL, set secure search path; prefer existing trusted predicates. Use appropriate Auth revocation session methods in trusted server-side operation only; never expose role key or bypass RLS. Atomic lifecycle handling and audit; distinguish deleted/disabled/frozen/pending and recoverable network error. Keep approved user access/circle scope intact.
- [ ] Test original scenario and cross-role, pending, frozen, stale JWT and timeout/refresh, ACL/security advisor and data integrity checks. Document migration rollback and verify idempotency/security. Stage only. Commit with a focused message e.g. `fix(auth): enforce revoked account access at server`.

## Task 2 — P0 account deletion: Android session observer

**Files:** verify AppViewModel, repository/Auth session implementation, app lifecycle/resume observer, Room account-scoped data and Outbox dispatch. Reuse existing navigation and account-state sealed classes rather than creating parallel auth flows.

- [ ] Add failing lifecycle regression: a signed-in user opens the app; authoritative check reports deleted/revoked; app exits protected state without manual signout. On resume/reconnect, auth validation runs before protected fetch/queue flush. Unrelated healthy account's local queue/cache stays intact. A no-network/5xx timeout remains an offline state (not automatic deletion). Use fake/predictable auth API and account scoped test DB to assert call order and final states.
- [ ] Run targeted unit/integration test before implementation. Trace foreground/resume/connectivity, refresh and outbox ownership.
- [ ] Implement a single account-state arbiter using existing lifecycle mechanisms. Cancel job/subscription/timeouts and clear confirmed revoked session + only its sensitive cache according to existing offline durability rules. Prevent unauthorized pending outbox delivery; do not delete healthy unsynced records. Do not repeatedly log out due to transient timeout. Handle confirmed revoked state once without deadlocks/looping.
- [ ] Re-run test and simulate background/resume, reconnect/offline, reauth, switch user and revoked outbox. Verify no accidental profile data visible after revoke and server denies access. Check UI navigation; commit `fix(auth): invalidate revoked Android sessions before sync`.

## Task 3 — P0 khatm: canonical track transition and archive

**Files:** use exact Graphify-resolved persisted smart-plan engine/RPC, student_track_history trigger, plans/events, daily duty, Kotlin domain/repository/cache. Review existing track completion policy before editing. Do not introduce a third track.

- [ ] Reproduce read-only real case from private chat with authorized record selection and no PII output. Compare authoritative completion source to displayed general track and incompatible active plans; inspect persisted track history and all existing completion triggers. Read-only cohort counts of proven full-completion and mismatched track; avoid guessed completion and do not backfill prod.
- [ ] Build failing SQL/integration fixtures: partial completion => general unchanged; accepted complete Quran event => تثبيت immediately; active old memorization+sard => closed/archived; existing completed recitations preserved; two duplicate/replayed/concurrent completion events => exactly one transition, at most one authorized stabilization plan. Assert canonical plan assignment uses current track, not fabricated ayah range. Cover no eligible stabilization plan/first day/start-date schedule and no premature delay.
- [ ] Run baseline test; trace the first broken boundary. Write the minimal transactional server fix using existing authoritative completion condition and existing stabilization plan initialization. Serialize/unique-idempotency on existing event/student keys as appropriate; close only incompatible active/future plans with audit trail, never rewrite or delete historical recitations. Prevent old/offline replay resurrecting incompatible plans; use existing compatibility contract, migration and versioned RPC where needed.
- [ ] Test correct and incorrect completion, high contention/retry, replay, rollback, duplicate plans, historical integrity, and track history. Provide review-only repair SQL for proven legacy candidates, dry-run counts + explicit approval gate. Do not apply to a real student during this task.
- [ ] Reconcile Android model, offline sync/cache invalidation, plan cards/stage, daily assignment, guardian, reports and ranking to the same persisted track. If mobile code currently owns completion events, ensure it queues authorized server transition and renders canonical state after sync, never invents data. Test clean second device/session.
- [ ] Commit `fix(plans): transition completed students to stabilization atomically`. Record actual graduation/history behavior and required migration order.

## Task 4 — P1 guardian data: distinguish last session vs last recitation

**Files:** graph-resolved Android guardian data/overview types and screens; inspect live `guardian_child_overview`, `rc_guardian_activity_overview_v12/v13` and related SQL only where actually used by app. Keep compatibility for existing guardian clients and cache payloads.

- [ ] Add fixture matrix: attended+recited, present/no recitation, absent, excused, unknown attendance, no session, not started; most recent actual recitation occurred before last absent session; multiple children, secondary halaqa/activity; no recitations. Assert last session and actual recitation dates differ correctly where required; actual type/range/pages, quality, errors and prompts come from one persisted recitation, not guessed from daily duty. Cross-student lookup denied.
- [ ] Run tests on current data projection/RPC; inspect timezone/day boundaries and server-supported scope, choose exact semantics (latest relevant completed past session) without treating missing data as absence.
- [ ] Implement minimal scoped query/projection preserving existing RPC clients/roles; provide separate fields for latest session and latest actual recitation, including loading/stale/empty. No overloaded last-recitation date for both; no client-side attendance guesses. Use existing scoring and page range. Ensure no general teacher data exposed to guardian or cross-association.
- [ ] Implement repository DTO mapping and Room/cache strategy with migration if required; test old payload, offline, refresh, switching child/activity, midnight/date handling. Guard older server compatibility where safe, show unknown rather than fictional values.
- [ ] Verify staging RPC for correct guardian, unrelated guardian/teacher, independent circle and real association. Commit `feat(guardian): expose actual session and recitation separately`.

## Task 5 — P1 design system: ornaments, dimension, icon and motion

**Files:** Graphify theme/tokens/components, existing student/avatar/icon/ornament/animation helpers, dependency catalog/Gradle. Reuse assets; don't make prototype-only screens or add library blindly.

- [ ] Audit current theme palette, gradients, surfaces, corner radii, elevation, decorative pattern shapes/opacity, typography and icon families; capture baseline light/dark Android screenshots on actual screens. Identify reusable approved ornaments; no AI assets.
- [ ] Create/extend shared tokens/components for deep green+warm gold, multi-stop linear/radial gradients, coherent layered shadow+highlight, consistent geometric ornaments, icon depth/weight and Cairo. Use existing Material Symbols/Material3 Compose and Phosphor only if verified compatible/licensed and efficient; build programmatic gradient/icon wrappers over real glyphs, not mixed emoji or fake 3D assets. Preserve visual accessibility (contrast, tap target, focus/semantics, RTL).
- [ ] Add semantic screenshot/layout checks across phone widths, light/dark and larger text. Provide reduced-motion option/behavior, subtle spring/haptic interactions; benchmark render/jank (avoid unnecessary recomposition and expensive shaders/textures). Ensure practical slow network/low-end compatibility and no unnecessary asset bloat.
- [ ] Commit focused reusable changes and test evidence; do not systematically repaint unrelated stable screens. Use in tasks 6/7.

## Task 6 — P1 student Mushaf UI overhaul

**Files:** graph-resolved Mushaf screens/renderer, `MushafMotion.kt` if present, student follow-up, annotation snapshot and paging state, navigation. Preserve exact renderer and mark data contracts including prior #137 fixes.

- [ ] Capture actual existing screen; add failing behavioral/instrumentation tests for non-overlapping toolbar/metadata, mark navigation vs page navigation, filter scope and correct selected mark, pinch/pan/rotation input lock, no accidental record on multi-touch. Test RTL direction, page turn, offline cached marks and state restoration, recitation/activity key isolation; no parent mark editing.
- [ ] Replace oversized chrome with compact Cairo header "مصحف الطالب", small aligned icon controls (close/index/page), separate mark controls/counts, clear return to actual daily assignment. Preserve full source digits/labels, contextual surah/part, reading room. Keep title/subtitle fit and no blocking popup navigation. Smooth reveal/collapse chrome. Real annotations must not cover letters; preserve exact Uthmani glyphs, bitmap cache boundaries and semantic marks; no invented Quran.
- [ ] Apply shared ornament/gradient/icon/motion tokens where appropriate, not behind dense verse letters. Ensure right/left page direction and arrow accessibility labels reflect actual action rather than similar unlabelled glyphs. Animate only real page/mark transition. Verify dark/light, zoom, rotation, small screen, keyboard/accessibility; capture screenshot and motion video.
- [ ] Run existing Mushaf regression tests and user follow-up flow. Commit `feat(mushaf): refine student reading chrome and mark navigation`.

## Task 7 — P1 guardian home redesign

**Files:** graph-resolved guardian dashboard/home and data-presenter state using task 4, shared components from task 5.
- [ ] Add/fix UI tests: greeting/avatar+name at top; active circle name moved to compact identity section; no fake activity dropdown for one activity; switch correctly for multiple activities/children. Today assignment visually one compact line and full description accessible. On narrow screens or accessibility text scale, use concise summary + tap to expand without illegible ellipsis. Last session/recitation separated; absence/present-no-recitation/no-session not conflated; dates/ranges/quality/prompts/errors visible, open correct student Mushaf.
- [ ] Build real Compose screen (no mockup substitution) with dimensional student avatar, Cairo RTL, unified geometric ornament patterns, gradients/layers/highlight and consistent icons. Maintain greeting and verse separately/compact; preserve all navigation/actions. No ornamental text/duplicate heading noise. Replace "تنبيهات" only in assessment contexts.
- [ ] Exercise fixtures from task 4, offline cached state and switching children, no data/error/loading, multi-activity. Inspect full-height screenshots light/dark (small phone and larger text), no clipped/overlapped labels, no inaccessible controls. Capture actual motion video showing transitions, press behavior and card responsiveness.
- [ ] Commit `feat(guardian): redesign family dashboard with dimensional design system`.

## Task 8 — Integration, release gate and handoff

- [ ] Review diff for scope: no secret/PII, unintended RLS relaxation, new track, scoring changes, unreviewed production changes, repo contamination. Verify dependent PRs and actual version/release source (pinned ZIP may be separate), no publishing. Test full role matrix and independent circle behavior; note #139's separate SQL status.
- [ ] In `source/` run discovered relevant tasks, normally `./gradlew :app:testDebugUnitTest :app:assembleDebug`; run connected tests only with emulators/devices configured (discover actual variants; don't claim these commands exist without verifying `:app:tasks`). Run project SQL/contract checks and staging migration smoke, security advisors. Save precise command+result, not raw sensitive dumps.
- [ ] Refresh Graphify using `GRAPHIFY_VIZ_NODE_LIMIT=0 graphify update .`; execute interpreter in `graphify-out/.graphify_python` with `tools/knowledge/manage.py snapshot`, review generated graph/manifest, update `docs/PROJECT_MEMORY.md` under 100 lines. If unavailable, report actual blocker and do not mark complete.
- [ ] `git status -sb; git diff --check; git log -8 --oneline`; push only named branch: `git push -u origin codex/guardian-mushaf-stability-handoff-20261223`. Keep integration PR draft targeting the inherited #138 head; no merge/reset. Inspect any branch updates before rebasing; never force push without authorization.
- [ ] Discover and monitor existing CI with `gh run list --branch codex/guardian-mushaf-stability-handoff-20261223 --limit 10`. Identify expected run, `gh run watch <actual-run-id> --exit-status`; failed run: `gh run view <actual-run-id> --log-failed`, diagnose/fix/retest/push and watch new run until terminal. If no workflow triggers on candidate branch, use actual approved workflow dispatch on this branch, not production deploy triggers. Use `gh run download <actual-run-id>` for verified screenshot/video/test artifacts. No fabricated workflow names/run IDs.
- [ ] Final report: changed files/functions, exact root causes, test matrix and pass/fail counts, before/after screenshots with no PII, motion/video artifact links, SQL migration/rollback/staging status, branch/PR/commit/build link, known limitations and explicit pending production approval. User does not want tiny design approvals; security/production gates remain non-negotiable.

## Definition of Done

All task acceptance criteria satisfied in an actual isolated test environment, Android + backend evidence and stage migrations verified, tests/CI terminal green, review-only repair commands documented, user can inspect PR and screenshot/video artifacts. If any test or deployment gate is not run, mark it unverified, not done. This plan file alone does not count as implementing any task.
