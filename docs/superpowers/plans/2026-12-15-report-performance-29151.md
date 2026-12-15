# Report performance 2.91.51 implementation plan

> Superpowers systematic debugging, TDD, Ponytail; base 707b6897 (2.91.50 / 29152).

Goal: eliminate avoidable repeated report work without changing the Emerald design, report semantics, RLS or official publication.

- [ ] Pin regression test: leave/reopen same authorized request; failed revalidation discards old output; explicit reset invalidates. Run against baseline.
- [ ] Retain one bounded in-memory result only within the existing account/scope ViewModel and reuse after fresh verification; preserve cancellation, request/epoch isolation and explicit refresh.
- [ ] Bind rendered PDF cache to the verified generation rather than the preview dialog; exact model/style key, memory cap, cancellation. Preserve full export checks.
- [ ] Trace verification, model comparison, PDF staging/cache and publication independently; collect cold and warm timings on Android; preserve 19-family checks.
- [ ] Investigate server-issued source + access revision proof: existing review-only source_revision proposal is not sufficient for permission/roster/branding completeness. Do not deploy or substitute locally guessed proof. Keep complete authorized reads until a staged, security-reviewed contract proves equivalence.
- [ ] Investigate print-layout reuse only when page geometry/font/layout parity is established. Preserve independent PDF verification and watermark.
- [ ] Graphify refresh, compile, full tests, emulator PDF, Playwright/Perfetto, signed release gate. No rollout until verified.

Acceptance: same report warm <1s after verification; style <1s; column changes 1–2s; cached PDF <1s after verification; first monthly report and medium PDF 2–5s under appropriate network/device. Targets, not measured results. 30 independent trials per scenario, median and P95. Never weaken access checks or use production pupil records in CI.

Environment limitation: connector-only Git edits; no local Android SDK/checkout, so actual red/green and physical-phone performance remain pending CI/device evidence.
