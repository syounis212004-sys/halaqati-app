# Halaqati Report Engine V2 Implementation Plan
> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax. STOP before implementation until Gemini review and owner approval.
**Goal:** trustworthy, configurable reports with one analytical snapshot across Android and web, full export and archive.
**Architecture:** incremental strangler, typed source results, deterministic metrics, shared contract, measured layout, separately gated archive. **Tech Stack:** Kotlin/Compose, Room, Supabase REST/RLS, Vite JS, existing Android WebView vector print; libraries pending spike. **Spec:** ../specs/2026-12-06-report-engine-v2/README.md
## Global constraints
Android baseline b244d5f4678fc8017b74df54669769b61a2467bd, minSdk23/target36/JDK17/Gradle8.13. Web separate repo main inspected at 36e5317bc38bfc23cfec7af09da018b9ee74a519. All R1-01…24/R2-01…52/R3-01…67 mandatory. No production writes, releases or version bump during plan. No RLS/A12 weakening or B1/B2 contract changes. No real student data public. No generic table() behavior changes outside reports. Feature disabled until explicit gates. New paths below are proposals; check tree at start and record differences.
## Review focus
Historical gaps, late epoch/race and revoked permissions, reversed spans and frozen subperiods, actual PDF Arabic and overflow, huge exports/cancel, cross-platform parity. Tests below pin each.
## P0 Contract, baseline and isolation (C/Q)
Files: new domain/report/ReportRequest.kt, ReportSnapshot.kt, ReportSource.kt under source/app/src/main/java/com/mohammedsamir/halaqati/; tests corresponding src/test; shared schema in specs; web-src/src/features/reports/v2/contracts.js and golden tests in separate repo. Interfaces: canonicalRequestKey(request): String; validateSnapshot(snapshot): ValidationResult; hashSnapshot(snapshot): String. 
- [ ] Re-read base and existing workflows; create implementation branch/worktree only after review; verify version current; pin web base.
- [ ] Write golden T20 canonical decimal/null/hash/request ordering and state invariants, legacy characterization for matrix zero, 121-row behavior, single-student podium; baseline tests red where intended, not mistaken for release failures.
- [ ] Add DTO/schema, shared golden test vectors and serializer, validate cross-source state; no transport/render dependencies.
- [ ] Run existing tests and new Kotlin/Node parity; use existing debug fixture prep from workflow. Record baseline and diff; commit independently.
## P1 Authorized Data Engine (D/S)
Files create data/reports/ReportDataEngine.kt, ReportSourceAdapter.kt, ReportCache.kt; modify repository only for report-specific adapters, existing ReportEvidenceIndex/ReportInputFingerprint, SupabaseApi if needed in isolated method; tests ReportDataEngineTest, ReportScopeSecurityTest. Interface suspend prepare(request): SourceBundle; SourceBundle includes required source states, stable scope, watermark, pending flag, eligible roster/session refs.
- [ ] Red T01,T05,T06,T07,T08,T09,T23,T26: fake paged provider, cache fail/empty, cap, change watermark, old result, permission loss, member moved. Assert never ready partial, distinct student IDs and session ids, historical unknown flagged.
- [ ] Implement report-only strict read adapter with explicit source outcomes; preserve general table callers. Dependency set by report type, pagination complete marker, bounded retries and concurrent sources; no fabricated consistency.
- [ ] Build historical roster with date/evidence fallback documented, active mode, expected held sessions per role/track. Isolate cache by account/permission/scope; complete-only store, savedAt and lease, invalidate on change/revoke.
- [ ] Run red/green suite with no network fixture, test B1/B2/A12 existing gates; commit.
## P2 Analytics and metrics (A)
Files new domain/report/ReportAnalytics.kt, ReportMetrics.kt, AttendanceMetrics.kt, PlanMetrics.kt; reuse plans/HifzSpanRules.kt, PlanRangeRebaseRules.kt, ReportScopeRules.kt. Retire report-only sardPages as calculation after compatibility checks. Interface compute(bundle,metricVersion): ReportSnapshot; metric IDs in 04.
- [ ] Red T02–04,T05,T14,T17,T18: synthetic 142 lines reverse repeated => 9.47 display and 19 workload, weighted 80, no-plan null, >100, exact and subperiod frozen, same-day independent attendance, bonus scoped, 1/1/3 ties (pending ADR).
- [ ] Implement pure functions using Quran route engine, exact lines / decimal canonical, distinguish achievement and raw; validate phase overlap and use frozen only valid, no invented goal. Attendance from held sessions not evidence days; rank, quality, category, points definitions. Do not change upstream plan/award semantics.
- [ ] Run fixture and edge tests, cross-check raw SQL aggregate privately only with consent, capture unexplained differences and stop if any; commit.
## P3 State and shared document model (C/U)
Files new ui/screens/reports/ReportViewModel.kt, ReportCenterScreen.kt; documents/reports/ReportDocumentModel.kt, ReportCatalog.kt; integrate existing ui/screens/ReportsAndTools.kt narrowly. Web equivalent v2/state.js, model.js. Interface buildDocument(snapshot, style): DocumentModel; export eligibility same key/version/scope/epoch.
- [ ] Red T06,T08,T25: stale filter cannot export; success empty separate partial; dirty style does not refetch.
- [ ] Implement ViewModel draft/prepare/cancel/ready/error, scope/facet dependency, progress stages; document model typed sections/columns/metrics. Feature flag off by default. 
- [ ] Test UI navigation and no stale export, compare document model Android/web; commit.
## P4 Report catalog and studio (U/L/S)
Files ui/screens/reports/{ReportFilters,ReportPreview,ReportStudio,ReportCatalogCards}.kt; documents/reports/templates/ (one file per report family); ReportStudioControls adapter; web features/reports/v2/{catalog,studio,templates}.js. Inputs Snapshot + Style -> DocumentModel.
- [ ] Red T12,T14,T24 plus tests for every catalog type; parent cannot see peer, program no irrelevant hifz, one leader=1, comparison no plan not fabricated, tie cutoff, attendance-only works, award eligibility unchanged.
- [ ] Build center, filters, summary compact/detail, matrix/detail, weekly/monthly/plan, individual/guardian, attendance/behavior, ranking/points/awards, program/competition templates; optional comparisons/forecast with clear labels.
- [ ] Build style profiles and accessible preview, hide/reorder width/section controls; enforce field permission in model, not CSS; run UI/role tests per family, split commits by family.
## P5 PDF layout and Arabic rendering (L)
Files documents/reports/{PagePlanner,ReportHtmlAdapter,ReportLayoutTokens}.kt and versioned assets/documents/report-v2.css; integrate VectorDocumentRenderer/HtmlDocumentPreview/HalaqatiWebViewPdfWriter only as needed. Web v2/layout.js. Interface plan(model,style,measure): LayoutPlan; renderPdf(plan): Artifact.
- [ ] Spike compare existing WebView with Paged.js custom page planning. Record fonts, license, real PDFs, page bounds, minSdk23/Android16, web output; decide with Gemini. No dependency before gate.
- [ ] Red T10,T11,T19,T22 real PDF pages, long row, headers, no footer-only, count x/y, RTL/date, names not clipped, missing image, print mono; use synthetic 1/3/44 and larger.
- [ ] Implement measured planner with explicit pages/headers/footers and row split safe fallback; repeat matrix total, actual page validation; escaped text/assets, no external script/network. Use Cairo default, alternatives after verified.
- [ ] Generate artifacts in CI, inspect actual extracted text and raster pages; record pass/fail for each paper/density; commit.
## P6 Export adapters and batch (E)
Files documents/reports/export/{XlsxWriter,DocxWriter,PngWriter,CsvWriter,TextWriter,BatchExporter,ExportCoordinator}.kt; integrate NativeReportExport and DocumentExportManager; web v2/export equivalents. Interface export(snapshot,model,layout?,format,cancellation): ArtifactResult. 
- [ ] Spike actual XLSX/DOCX open, memory and APK budget; decide candidate OOXML vs library. 
- [ ] Red T09,T13,T22,T23: 121 rows all exported, numeric xlsx, DOCX zip MIME Arabic, CSV formula, cancel cleanup, same selected cells, metadata. 
- [ ] Implement writer per format; use common projection and versioned metadata; atomic temp writes, safe file names/URI grants; batch all-or-explicit failure, no official partial. 
- [ ] Test readback and actual files, compare manifests and row coverage, Office viewer open; commit each adapter separately.
## P7 Archive, security and revisions (R/S)
Files data/reports/{ReportArchive,ReportAudit,ReportStyleStore}.kt, UI ArchiveScreen, web equivalents; Supabase migration only if separately reviewed, path determined by existing migration conventions. Interface saveDraft(snapshot,style), approve(id), revise(id), listAuthorized(query), openAuthorized(id). 
- [ ] Red T21,T22,T23: owner vs unrelated roles, private link expiry, revoked scope, hash mismatch, revision preserves original, pending denied, retention no approved auto delete.
- [ ] Implement local draft/revision/style storage; design server archive additive/RLS/Storage/audit only after separately approved SQL evidence; no service_role client.
- [ ] Test staging under real role JWT fixtures, rollback disable, orphan cleanup, audit no PII; independent review before any production migration; commit.
## P8 Full parity, performance, rollout (Q)
Files proposed .github/workflows/report-engine-v2-validation.yml, source/scripts/report-v2-*.py, source/app/src/androidTest/.../reports/, web-src/scripts/report-v2*.test.mjs. No workflow added by this plan.
- [ ] Verify requirements 143 rows, every REP/GEM/CT mapped to test and pass evidence; generate synthetic large and private fixture strategy. 
- [ ] Run Kotlin and existing Android suite with fixture setup (from source: gradle :app:testDebugUnitTest, gradle :app:assembleDebug; instrumentation requires emulator and connectedDebugAndroidTest); confirm exact task names from build before execution. On web inspect package.json then npm ci and configured test/build; run shared golden.
- [ ] Actual outputs and role/cross-account/offline gates, perf p50/p95 network and memory, no ANR, cancellation, regression B1/B2/A12 and plans/awards/competitions. Store artifacts safe and link evidence.
- [ ] Signed candidate no publish via separately reviewed workflow, test owner device, Gemini independent evidence review; resolve P0/P1; obtain explicit user approval before production activation/release. Rollback flag disable test; preserve archives.
## Review checklist
Every requirement in registry assigned phase; coverage not yet proof of implementation. Open ADRs 01…18 must be resolved before affected phase; review outcome logged. No plan task claims tests have run. Proposed module paths may change after pinned web read; document exact changes. Do not launch any product work from plan branch until acceptance.
