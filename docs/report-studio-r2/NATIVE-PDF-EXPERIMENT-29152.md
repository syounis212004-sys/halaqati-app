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
