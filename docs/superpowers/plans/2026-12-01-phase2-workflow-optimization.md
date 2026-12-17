# Phase 2 — workflow optimization candidate (2.91.25 / 29126)
Base: a6c8d7caf26481d236c25e3ad1f1d9ba07667d0d (Phase 1 validated source, run 46639094716).
Approved consolidated plan: https://github.com/syounis212004-sys/halaqati-app/blob/docs/ux-audit-2026-12-01/docs/ux-audit/phase-02-workflow-optimization.md

- W01–W05/G01/G02/R01: one immutable quick-save request; scope validation; atomic Room cache/outbox writes; undo compares exact never-attempted rows and restores prior attendance including its original outbox operation. Completed duty tracking and local record duplicate guard. W04/G04 use selected-plan scope and reject ambiguous plans rather than choosing an arbitrary one.
- W06/G06: production rc_finish_session_v13 definition checked read-only; preview excludes recited students from auto-absence. New same-day open-session recitation creates only missing attendance via persisted conditional POST (ignore duplicates on server), preserving explicit statuses; fetch actual attendance after ack. No production DDL.
- W07/G03/W08: no reset on equal range, confirm actual range/activity changes, invalidate old flags, guard unsaved dismissal; preserve V2 draft path.
- W09–W11/G05: guardian child source + selected child analytics, retain child shortcut identity, focus selected supervisor card using navigation context not visit bus.
- W12–W14: direct simple attendance actions on collapsed unmarked cards, explicit per-student write guard, scoped saveable filter/child identity, existing bulk eligibility/filter only.
- W15: reuse Phase 1 single-flight sync, direct sync-centre navigation for blocked operations and explicit retry; keep server close guard.
- Candidate uses inherited validation gates and new QuickSaveOutboxTest / source wiring check. Preserve version 2.91.24 signed artifact and workflow. Do not promote until build, graph update, actual device/RTL and data regression review pass. No production DB mutations or release publication.
- Known verification limits: no local Gradle/SDK/Graphify runner in connector session; Graphify query and bootstrap/refresh occur in CI; no claim of TDD RED/GREEN, runtime success, physical device measurement or production end-to-end behavior. Confirm UI 360dp density and cross-device conflict handling before release.
