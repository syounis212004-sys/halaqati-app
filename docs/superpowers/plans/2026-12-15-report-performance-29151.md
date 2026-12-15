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

### Follow-up: exact paged artifact and network boundary (2026-12-15)
- Paged Android 10+ preview stages once, renders the resulting PDF lazily, and saves the exact prepared artifact. Continuous mode retains existing HTML. No template or new library. Zoom is via controls; PDF preview is rasterized, not selectable text.
- The ready artifact skips the redundant pre-render full read for PDF-only save; before pending write, before visibility, and before sharing remain independent full authorized rereads. PNG/Office retain existing validation. No cached authorization, TTL bypass or silent fallback.
- Remaining server acceleration requires a staged contract: scope/account/role/linked-child access verified under current RLS, authoritative change proof covering all evidence including deleted rows, membership, logos, roster and permissions, atomic comparison with the exact evidence snapshot, fail-closed on unsupported/changed/revoked proof. The existing source_revision proposal is review-only and is not sufficient. Prefer a single authorized RPC for cheap validation after proving full coverage; no production schema changes approved or applied.
- Sources: Android https://developer.android.com/reference/android/webkit/WebView (drawing undefined during print), https://developer.android.com/training/printing/html-docs (one print job per WebView), https://github.com/Cap-go/capacitor-printer/issues/17 (thread affinity), https://github.com/PostgREST/postgrest/discussions/5442 (authorization and concurrency test), https://www.reddit.com/r/SaaS/comments/1qqacnk/using_supabase_slow_query_reports_llms_to_fix/ (anecdotal round-trip consolidation). These support design choices, not device performance claims.
- Previous CI 49518105001 and Graphify 49518104650 failed on 100-line project memory cap. Preserve the cap and fix the document, not the checks. Browser-layout and PDF probe passed on previous commit; updated Android compile/device results pending.

### Core revision rollout approved by owner
- Installed additive migration `report_v2_core_revision_v1_disabled` on the actual PostgreSQL 17 project. Verified gate false, invoker, stable, anon/service-role denied, authenticated granted. No tables, triggers, policy or student data modified.
- Four unfiltered comprehensive report families use one RLS-visible snapshot and a content proof computed from the same statement. Later verification compares the exact authorized source digest, not a local hash, global counter or TTL. Existing atomic capability takes precedence. Unsupported old server retains full-read route; a proof-bearing draft fails closed if proof unavailable or changed. No global write amplification or unrelated-circle invalidation.
- Independent Postgres 17 fixture exercises actual SQL, isolation, denial, change/deletion, branding/category, disabled and revocation. Android synthetic parity test added; stage and production authenticated parity/latency still required before enabling. Server still computes scoped digest; actual CPU/IO savings cannot be asserted before measurement.
- Rollback/disable is `create or replace function public.report_v2_core_revision_enabled() returns boolean language sql stable security invoker set search_path='' as $$ select false $$;` (leave RPC installed so proof-bearing drafts fail closed). Do not enable based only on synthetic fixture success.

### Unified Atomic revision V2
- The previous core-only RPC conflicts with the active Atomic capability; V2 uses the existing exact atomic evidence function under a single stable invoker statement and includes scoped roster/categories, closed dates and branding. Android reuses the existing projection, metric and support paths; six staff group families and track/kind/audience filters are eligible. Guardian, individual, plans, awards, contests and special families remain unchanged.
- One snapshot on cold generation (legacy still double-reads), proof-only response on every later required authorization check. Prepared PDF checks its exact immutable draft/columns model once for repeated exports. Publication checks and share checks remain; no RLS changes or trigger write amplification.
- Benchmark actual SQL in the disposable fixture: 30 interleaved old atomic-only and new proof runs plus 30 full new snapshots, 900 added recitations; compare median/P95 and response bytes. Old baseline is conservative (atomic only, excludes separate roster, branding and client round trips). Real policy CPU and Android/network performance must be measured independently; no fabricated percentages.
- V1 remains disabled. V2 installed disabled only after ACL verification; activation requires actual staging parity and mobile tests. No global revision oracle.

### Measured hash overhead and optimization
Initial real PostgreSQL 17 fixture (run 49522736679, 30 trials each): old atomic only 18.646 ms median / 21.364 ms P95 / 447627 B; new full 38.947 / 43.833 / 448602 B; proof 35.037 / 36.303 / 156 B. Proof transfers 99.965% fewer uncompressed JSON bytes but costs 87.9% more SQL time than atomic-only in this small fixture. Do not call this an overall latency improvement. Optimize by serializing atomic/metadata separately once, hashing the byte parts, and assembling full payload only for new snapshots. Repeat 30 trials in the same runner before and after. Cache only explicit negative capability for 60 s per account/token to avoid repeated optional probes while disabled; never cache authorization or freshness.
