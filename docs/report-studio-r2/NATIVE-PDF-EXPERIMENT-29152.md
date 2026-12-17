# Native PDF report experiment — 29152
Status: isolated experiment, no production routing or publication.

Base: release/emerald-v29152-candidate @ 707b68970cb5631f2da1103ee7b7818fd0093691.
Reference: user-provided Halaqat 2.5.0 XAPK; observed dedicated PDF generators, PDF components, local statistics and isolate symbols. These indicate design directions, not measured performance or recovered source. Do not copy competitor code/assets.

## Findings
- LivePremiumDocumentPreview uses an isolated local WebView and waits for measured layout.
- LivePremiumPdfDraftV2.stage creates another private WebView, waits for measured pages, prints and validates each PDF page.
- LivePremiumImageV2.PreviewPdf already caches one verified staged PDF per preview; publication revalidates identity and evidence.
- The live reader is network-only diagnostic evidence, not authorized complete offline snapshot.
- Keep canonical Report Engine V2, all 19 families, RTL Cairo, configurable columns (including hifz/sard start/end), PDF/XLSX/DOCX/PNG, existing role gates, draft provenance and existing export path intact.

## Phases and gates
P0: capture baseline using same model, identical style, device, warm/cold conditions and data sizes 20/120/1000 rows. Separate read, revalidation, model, preview layout, PDF write, validation and publication; record median/p95, peak memory, PDF bytes/pages and failures.
P1: Android-test-only native PdfDocument + StaticLayout proof. Synthetic fixture only, no repository/permissions integration or publish. RTL Arabic, Cairo, repeated table headers, measured rows, pagination and permanent synthetic draft marker. Test cancellation/resource bounds before real integration.
P2: benchmark exact same canonical model and content on both paths; compare page text/cell coverage, Arabic shaping, page geometry and visual review. Run on min API and API 35/36+; never claim synthetic timings are production.
P3: shared renderer components and specialized layouts; explicitly reject unsupported sections/styles instead of dropping content. Test landscape/portrait, page splits, long Arabic, numeric/date bidi, charts, identity, notices, KPI and signatures.
P4: add renderer selection only after parity, draft-only first; preserve all 19 report types, styles and existing fallback. Reuse one verified artifact for preview/save/share without skipping revalidation.
P5: local-first only after account/scope/version/TTL and pending-edit gates, logout invalidation, complete-source proof, RLS and guardian isolation. Offline results must be clearly labeled drafts; official publication continues to require authorized fresh evidence.
P6: CI and device tests; compare P50/P95 and memory with baseline; acceptance target >=30% lower PDF staging p95 with no content or visual regression. No production merge, version bump, signing or release until review and complete gates.

## Initial implementation
The Android instrumentation spike intentionally accepts only a synthetic row fixture; no real students, no permission bypass, no export action. It reports local native rendering duration; this is not a head-to-head benchmark until the equivalent WebView fixture is implemented and tested. Production behavior is unchanged.

## Pre-build checkpoint (2026-12-15)
Implemented in app main source, intentionally not reachable from production:
- NativeReportPlanV2: canonical diagnostic bridge validation, visible section ordering, guardian scope contract, notices/KPIs/identity/tables, explicit missing values, custom column order, repeated context and complete column bands. Rejects unsupported section kinds or KPI semantics.
- NativeReportPdfV2: Cairo and StaticLayout RTL text, page dimensions A4/A3/Letter, landscape, density, margins, accent, grid/ruled/striped tables, repeated headers, measured multiline rows, per-page mandatory draft marker, numbered pages, optional brand text, size/page/cell bounds, cancellation checks and private temp file cleanup. Native font sizing converts CSS px to PDF pt.
- JVM tests: monthly Quran ranges, single-child model, tampered model, column bands, synthetic fixtures for all 19 families.
- Android tests: original synthetic spike and same-model direct PDF versus WebView timing, at 20/120/1000 rows, alternating order. Two measurements per engine are a smoke test, NOT a reliable p95. Log tag NativeReportComparison. No Android build or device test requested at this checkpoint.

Remaining hard gates: cover/pattern/organization logo support; specialized calendars, charts, badges, full visual parity and PDF text extraction/cell coverage, actual device timings and memory, all 19 families on actual authorized inputs. Current native layout uses generic tables for all section types and must not be treated as an Emerald replacement. Keep production UI/export on current renderer; no automatic native selection until all parity and scope checks pass. Do not introduce offline source reads or weaken revalidation merely to speed up saving. Authorized snapshot/local store and pending-edit isolation remain P5 design/verification work.

Next commands (after explicit build approval, from source/):
- ./gradlew :app:testDebugUnitTest --tests '*NativeReportPlanV2Test'
- ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.mohammedsamir.halaqati.reports.experiment.NativeReportComparisonTest
- Repeat on target devices; retain timing, page count, text/cell and visual results before selecting renderer. Do not sign/publish an APK from this experiment before acceptance.

No version bump, RLS/Supabase change, main merge, build, or release requested.

## Follow-up pre-build checkpoint
- Added direct vector ornament and cover, bounded inline PNG/JPEG logo decoding, RTL page branding, section-specific table treatments, and packing of measured fragments into shared pages. Added recorded attendance/page KPI bar charts only when the source values are visible, comparable and nonnegative; missing metrics are not interpreted as zero.
- Added explicit DEBUG-only switch in the actual report preview, disabled for guardian reports and continuous mode. The current WebView remains the default for both build types. Native preview uses a bounded cached PDF and page-by-page rendering. Saving and sharing use the identical artifact and the original guarded publication pathway; a missing cache entry is an error, not permission to render another file. Cache keys distinguish engines, model and settings.
- Added tests for engine cache separation and native cover, synthetic logos, economic mode and three paper formats. Existing 19-family projection and same-model timing tests remain pending execution.
- No automatic promotion to production. Native specialized layouts are approximations, not exact Emerald V4.3 parity. Remaining: explicit visual parity for all families, weekly/trend and other specialized charts, decorative ranking/card fidelity, stress/memory/PDF text extraction/RTL verification and actual performance measurements. Native preview currently uses page navigation, not WebView pinch zoom. Native report cache is bounded at 6 MiB; larger reports fail the experiment rather than silently change the renderer. No durable offline authorization/permission epoch or completeness proof was found in the current reader; local-source substitution remains blocked. Do not relax fresh revalidation or guardian scope. No Android build or release was manually triggered.

## Combined implementation checkpoint — 2026-12-15
Changes prepared in independent chart, preview/rendering, and QA lanes; branch writes serialized to avoid competing updates.
- Added weekly recorded totals, current student-category and behavior charts, respecting hidden chart keys and visible source sections. Missing numeric evidence remains missing. Existing attendance/page charts remain. The direct renderer uses horizontal bars rather than reproducing every Emerald chart geometry.
- Added interactive pinch/pan and explicit zoom/reset controls (1–4x). Direct bitmap preview removes PNG encoding/decoding from page navigation; PNG export still uses print rendering. Current preview is page-by-page and bounded; it is not a high-resolution tiled zoom viewer.
- Native staging records model/layout preparation, writing and verification separately. Benchmark supports 2–30 measured iterations plus warm-up; use 20+ for a preliminary p95, record native heap snapshots (not peak RSS).
- Added all-19-family synthetic device staging test for both engines, retaining model/PDF pairs and summary CSV in the app-private synthetic QA directory. Added host-side Poppler extraction and geometry audit; it is a smoke check, not cell-by-cell semantic or visual parity.
- Reviewed local-source gate: ReportStudioLiveReader explicitly lacks a durable permission epoch and re-reads current evidence. A persistent/offline data substitution cannot be safely completed using only this renderer branch. Existing in-memory verified model reuse remains available. No schema, RLS, credentials, or local authorization changes. Do not allow offline official output or reuse revoked-scope data.

Pre-build commands (run only after build approval):
```sh
cd source
./gradlew :app:testDebugUnitTest --tests '*NativeReportPlanV2Test' --tests '*LivePremiumStyleTest'
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.mohammedsamir.halaqati.reports.experiment.NativeReportFamilyParityTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.mohammedsamir.halaqati.reports.experiment.NativeReportComparisonTest -Pandroid.testInstrumentationRunnerArguments.nativeReportRepeats=20
```
Collect synthetic QA artifacts from the debug app sandbox using adb run-as, then run source/scripts/native-report-qa-audit.py against the extracted directory. Review Arabic shaping, all visible canonical cells, page geometry, visual styling and measured latency on actual devices before considering release routing. No Android build or test run was triggered manually here; the new code is uncompiled and results remain unknown. No main merge or APK release.

## Consolidated pre-build checkpoint (2026-12-15)
Supersedes the remaining implementation statements in the earlier checkpoints. The branch advanced independently from 22a09942 to 35cc1dd5 before this pass; those commits add direct page bitmaps, pinch zoom, weekly/category/behavior charts, stage timings, configurable repeated benchmark samples and paired native/WebView QA artifacts for 19 synthetic families.

Follow-on lanes completed in code:
- Rendering: semantic weighted widths with a preserved minimum, correct scoped matrix layout selection, measured variable-height Arabic header and section heading, retained non-overlapping ornament, independent expected/measured/drawn cell counts (header/empty placeholder excluded).
- Preview/performance: explicit cleanup of unpublished bitmaps, remove a redundant post-stage fresh re-read while preserving one pre-stage and one post-stage fresh read and all publication checks. Local binding/epoch/pending-edit mismatch denies immediately before remote source or profile reads. No local mismatch authorizes any access.
- QA: scoped comprehensive fixture with chart and branding checks, weighted-column test, stale-draft no-remote-call test, independent host PDF text/watermark smoke audit. All Android/JVM tests and PDF artifacts still require execution.

After explicit Android-build authorization, run from source/:
1. ./gradlew :app:testDebugUnitTest --tests '*NativeReportPlanV2Test' --tests '*LivePremiumStyleTest' --tests '*ReportStudioLiveReaderTest'
2. ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.mohammedsamir.halaqati.reports.experiment.NativeReportFamilyParityTest
3. ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.mohammedsamir.halaqati.reports.experiment.NativeReportComparisonTest -Pandroid.testInstrumentationRunnerArguments.nativeReportRepeats=20
4. Collect private synthetic artifacts with adb run-as on the debug test device (directory files/native-report-synthetic-qa); use python3 scripts/native-report-pdf-text-audit.py <artifact-directory> --out <audit.json>. Requires Poppler pdftotext. Extraction can be ambiguous for Arabic or reordered glyphs, repeated values, and compact chart layouts; a smoke pass is not proof of cell ownership, counts, visual parity or safe production release. Review all pages, especially charts, matrix and monthly range columns. Heap samples are not peak memory.

Remaining release blockers, not marked complete: build/device test results, visual comparison and text/cell audit of actual PDFs, p95 and memory results on target hardware, specialized visual parity (including full ranking and card layouts). Native remains DEBUG opt-in only, paged, non-guardian; default remains WebView. No Android build manually initiated in this pass. Do not publish. Local-first real data requires a server-backed authorization/completeness/version proof and secure account-bound storage; current session binding explicitly requires an online account and current revalidation does a fresh report read. No safe durable offline authorization contract exists in this reader. Reuse of an already verified preview artifact is not permission to read offline or skip revalidation.

## Final pre-build implementation checkpoint
Implemented additional work on the isolated branch:
- Native renderer: summary rows follow the canonical WebView order, KPI deltas and severity are retained, blank decorative signature lines supported, rounded panels, and 512-entry render-local short-text measurement cache. No competitor assets or source imported.
- Expanded QA fixtures: scoped two-student/two-week data, hifz/sard/tathbit, attendance, behavior, archives, badges and branded cover. The 19-family runner removes only its own previous synthetic QA directory before creating new outputs.
- Preview: one descriptor-backed PDF page reader per mounted preview, serialized rendering and cleanup on cancellation. Temporary pathname is unlinked immediately after opening on Android/Linux; the inode remains open through the descriptor. Page turning no longer writes a complete PDF or reports a false render failure. Added lifecycle tests including invalid index, double close and no named temp files.
- Security: mounted preview hides on observed profile/role/owner/mutation invalidation; fresh online authorization and source revalidation remain required for saving and sharing. The existing ordinary release cannot expose the trial; debug and the explicitly opted-in existing benchmark variant may expose it. WebView stays default and guardian reports do not enter the native trial.
- QA gates: independent per-page geometry, Arabic text and watermark audit; exact 19-family inventory; 20 post-warm-up samples per engine at 20/120/1000 rows; run identifiers to reject stale/duplicate logs; p95 gate requires >=30% reduction for each size. Host-only equivalent performance-audit logic passed six synthetic smoke assertions locally; no actual device measurement or Android build was performed. A standalone Kotlin cache syntax smoke invocation timed out; this is not an Android compile result.

Explicit preflight entrypoint from source/ on an isolated debug test device with adb and Poppler:
`bash scripts/native-report-preflight.sh /absolute/new-qa-output-directory`

Do not use the production student's device/data for synthetic QA. The script writes test logs, PDFs, JSON and performance gate results; manual visual and security review remain mandatory. The optional benchmark variant is built separately using the existing includeBenchmark property, not a published release.

Not resolved by source-only work: actual compile and device execution, visual equivalence and performance on target hardware, memory peak measurement, exact visual treatment of every ranking/card, and full local-first evidence. The existing repository's Room-based legacy report cache and atomic evidence fingerprint are not authorization receipts or proof of complete historical sources. The new native trial does not read them as authoritative data. Offline source substitution needs a separate reviewed server-backed scoped freshness/completeness contract and explicit offline revocation policy; do not weaken revalidation. No database migration, production merge, version change or build manually requested.
