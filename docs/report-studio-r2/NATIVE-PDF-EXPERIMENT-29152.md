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
