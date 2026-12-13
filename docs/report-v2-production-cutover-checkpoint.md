# Report Engine V2 production cutover — recovery checkpoint

Base: 2.91.46 / code 29147, `873fc74cbf886838c92bf460021c41fdf0a3cdeb`.
This is a draft recovery checkpoint, **NOT READY FOR PRODUCTION**.

## Recovered without rewriting
- P2 analytics and original JVM tests, exact blobs from `3a56cb675fee48c076554afe8310f3746b2f6268`; existing P0 contract blob and QCF4 asset match.
- P1 data sandbox (`455e809c`), P3 state (`1a07110f`), P4/P5 layout (`eec22023`), P7 archive (`ff660cfe`), P8 performance (`62885cfe`).
- Premium V2 reference designs, handoff, tests and samples from `a57dad372085454523a1f755c0026da2ac1bc03d`.
- Existing P0 contracts, P6 exporters, current native Studio V3 and other release fixes are preserved.

## Blocking defect
`ReportsAndTools.kt` routes non-extended families to `ReportHtmlRenderer.build`, extended families to `studioHtml`, and spreadsheet/word/image/text exports to `NativeReportExport`. Existing premium draft preview explicitly disallows official export. A successful build is not acceptance. Run `python3 source/scripts/verify-report-v2-cutover.py` (expected failure until routes are migrated). This is only a negative static check; helper refactors and other entry points require separate review.

## Remaining integration gates
1. Resolve data authorization/snapshot binding, completeness and offline consistency in the real app; no fabricated provenance, no client-side authorization bypass.
2. Integrate P2 and verified catalog projections for all 19 families, including guardian authorization, into DocumentModel.
3. Bind shared StyleConfig, trusted assets, measured LayoutPlan and approved Premium V2 renderer for preview and final PDF; preserve Cairo and existing V3 shell.
4. Route all supported exports and archives through verified V2 data, with no silent legacy fallback; preserve historical artifacts and shared certificate services.
5. Run isolated tests, Android compile/instrumentation, permission and account-switch regressions, real scoped snapshot tests, all-family PDF/Excel artifact comparisons, pagination and performance checks. A signed release must not be produced until acceptance evidence exists.

No changes to Supabase, release signing, current production branch or app runtime routing in this checkpoint. No device tests or signed APK verified.

## Checkpoint 2 — canonical preparation and export lease
- Moved the original P1 and P3 JVM cores and cross-phase coordinator to app main sources (preserving packages); standalone JVM integration now consumes the actual app P0/P2/P6 sources rather than duplicate pinned copies.
- Added a one-use, online-only staging candidate with a re-read of the same authorized request before and after staging. Scope/account changes, blocking warnings, expiry, changed snapshot hash, style edits and replacement candidates deny publication. No file publication or real trusted server port is wired yet.
- Added new regression cases to the original P1/P3/integration test suites. These cases are **not yet confirmed passing**.
- Read-only production catalog inspection on 2026-12-12 found no Report Engine V2 consistent-snapshot or scoped permission-revision RPC by report/snapshot/epoch name. Existing live reader itself says draft only. No production data, SQL mutation, new grant or RLS change.
- The new validation workflow runs contracts, three JVM modules, two synthetic Premium render probes and Android compile in independent jobs, with a separate blocking legacy-route check. It does not sign or publish anything. Full previous 2.91.46 workflow and signing identity remain unchanged.
- Decision: do not substitute legacy REST summaries, UI role claims, or fixtures for a verified production source. Runtime V2 data/renderer/exports and all-family acceptance remain open.

## Checkpoint 3 — first server evidence boundary (not production cutover)
- Previous Android compile finished successfully; seven of eight independent validation jobs passed, the legacy-route gate still fails.
- Candidate SQL at `source/migration/proposals/report_v2_session_evidence_candidate.sql`: one STABLE SECURITY INVOKER statement, explicit staff/circle authorization and existing restrictive RLS, bounded visible sessions/attendance/recitation links. No official snapshot, no silent truncation or guardian bulk access. Candidate is not installed on production.
- SQL fixture run 48959606226 passed role isolation, frozen and unassigned access denial, empty/invalid period distinction, anonymous ACL and overflow refusal.
- Added typed Kotlin decoder and staging-only repository adapter, bound to current account, session, scope and local mutation epoch. New decoder tests pending CI. No UI invocation or change to old export paths yet.
- Blocking work: authoritative historical roster and expected-session facts, authorization revision proof, complete dependencies by family, verified projection, Premium DOM measurement and export publication. Only apply proposal to a disposable/staging DB after reviewing full-schema RLS; no request to paste SQL into production.

## Checkpoint 4 — resume after Codex limit
- Remote PR #130 was still at 6c1c1ae7; no later Codex commits were visible. Unpushed cloud changes cannot be recovered via this GitHub connection.
- Run 48959781007: all three decoder tests passed; Android compiled, 7/8 cutover lanes passed; legacy routes remain. Generic Android CI run 48959783567 failed eight contract tests because P0 golden vectors were missing (479 total, 29 skipped). Restored the prior CI fixture-generation fix from PR #124 with mandatory output check in 5d5352b3; new CI results pending.
- Shared typed P4-to-P6 bridge moved from sandbox into Android app source. Original synthetic tests retain their synthetic-only marker checks. Added narrow compact-report candidate projection from a coordinator ticket using snapshot names, track/category, canonical metrics, sessions, explicit metric-state section and draft watermark. It does not compute or invent metrics and rejects unknown metric keys and non-compact families. Staged XLSX/DOCX tests added; not yet verified on CI.
- Compact projection is not a production DocumentModel/layout/style/renderer integration and does not establish completeness of a real report. No trusted production port, full catalog mapping, official output, UI switch, DB mutation, signing or publication yet.

## Checkpoint 5 — actual Studio V3 preview routes and measured pages
- 17553b3a: actual app-source live diagnostic routing for 7 families, including compact. Original Premium V2 CSS/components and StyleConfig loaded by an isolated local-only WebView, no legacy renderer or export fallback for these selected staff families. Unsupported scope/filter choices explicitly blocked. The other 12 families and non-staff paths remain unmigrated. **Not release-ready: 7 existing report export paths are deliberately disabled in this draft branch.**
- 420de20b: reused exact P4/P5 pagination algorithm and DOM-measurement approach for optional A4 portrait/landscape diagnostic pages, with repeated headers, footers, embedded Cairo and fail-closed geometry checks. Browser run 48970138830 / job 150618839595 passed actual host rendering for all 7 families, empty set and XSS/non-official gates. Real Chromium test PDF: compact 121 rows/9 pages; recitation log 200 rows/30 pages (synthetic records, all rows and font/page counts checked). Not Android PDF output or real-account data verification.
- Production catalog read-only inspection found secondary participant membership dates and student track history but no authoritative primary circle transfer ledger; management audit history does not establish primary membership history. Do not infer past membership from current student.halaqa_id or fabricate denominator.
- P2 change in this checkpoint: model unknown expected membership explicitly. Observed recorded statuses remain separate from expected attendance. Unknown obligations never become absence, unrecorded or not_expected; expected rate returns unknown, recorded rate uses its own denominator. Added integration tests. No production snapshot builder wired yet.
- No change to production database, signing credentials, current release, offline plan logic or published APK. Remaining: verified atomic complete source adapter and historical membership semantics, 12 family projections and guardian scope, actual Android verified PDF/export publication, full catalog/device acceptance, signed release.

## Checkpoint 6 — Office draft download candidate
- Previous head 50f653b0: full Execution v1.2 validation passed all 10 jobs (run 48970660946); cutover validation 7/8, legacy gate remains red.
- 0c51840e: canonical diagnostic model to actual P6 XLSX/DOCX, distinct from official snapshot. Explicit watermark on each live-diagnostic Excel data sheet, adjusted frozen/header/filter rows, original watermark on DOCX, model-hash and draft-state checks, regression test.
- This commit wires Office buttons in the seven live routes: re-read before generation, validate exact preview model, re-read before and after writing pending MediaStore bytes, verify SHA-256, publish only after success; abort removes pending file. Android 10+ only, no unmarked/legacy fallback. Cancellation follows report scope. These new changes are pending CI/device verification.
- No official export claim. Android PDF publication, remaining 12 families, verified complete atomic data source, guardian scope and signed release still open. No production database write.

## Checkpoint 7 — after 16908fb5, diagnostic cutover only

- Studio V3 routes all 19 family choices through scoped reads and the restored Premium host. Selected-student reports recheck the student and scope. The guardian reader uses fresh child links and the guardian presentation cannot pass P6. Only one circle/program at a time. No fallback to old tables, HTML or cached preview.
- The shared draft model drives PDF, PNG, XLSX and DOCX. Android 10+ PDF and PNG sharing follows verified MediaStore publication. A4 style settings affect the preview and measured print path. No official archive or release.
- Isolated PostgreSQL 17 rehearsal uses synthetic foundation tables, RC21, checked-in restrictive policies and audited helpers. The complete remote baseline is absent. No production changes. Current links do not prove historic membership. Course records do not prove completion. Separate reads and revalidation do not constitute an atomic snapshot. P2 verified snapshot integration is outstanding.
- Run source/scripts/verify-report-v2-cutover.py, the PostgreSQL rehearsal, Android unit tests and API 35 PDF job. Inspect the new device artifact before considering release. The live browser fixture exercises all 19 with synthetic rows, not a signed-in Android end-to-end test.

## Checkpoint 8 — recorded metrics and validation

- RecordedAttendanceProjection.kt runs P2 for closed sessions with visible attendance. Unknown historic obligations stay unknown. It produces observed counts and conflicts only, never an expected-attendance percentage. No archive publication, verified snapshot, or production database update.
- Local synthetic Kotlin models passed through the live browser host for 19 types. Chromium printed 18 types (59 pages at wide margins and 12 px). Guardian was preview only. The P6 writers produced 36 Office files checked for XML, the Arabic fixture name and watermark. These are not real-account tests.
- The original negative legacy gate is unchanged. The separate v29136 bounded-cache check checks account isolation and forbids cached fallback in the new network route. The outcome JSON Robolectric tests use Android Application to avoid initializing production AndroidKeyStore.

## Checkpoint 9 — forward history and conservative authorization revision proposal
- Reviewed production schema via read-only catalog: primary membership lives on students.halaqa_id; secondary memberships are dated; existing session-duty observation is plan-specific, not full roster proof.
- New review-only private ledger records primary circle/status/track observations from installation onward, not retroactive membership. Baseline and trigger installation are atomic under table locks. A transactional global scope revision invalidates when profiles, associations, circles, staff assignments, guardians, students or secondary memberships change. No client access or official receipt. Requires contention, retention, rollback, privilege, and full-schema staging review before deployment. Revision does not substitute for current authorization, time-dependent expiry or proof of full source coverage.
- Added disposable PG17 rehearsal using the existing scope fixture; checks baseline after transfer, forward observations, rollback, ACL and invalidation. No production DDL or RLS changes. The new code is not yet used by the app; expected session obligations still require verified evidence.

## Checkpoint 10 — P2 attendance conflict completeness and Android artifact review
- Scope rehearsal of ca7cfb3e passed (run 48977784788). Still no production install.
- Downloaded actual Android artifact 16617053411 from 9af718f run 48975921257 and rendered first page of each 18 family PDFs. Catalog contains 21 pages total, and separate 45-record attendance PDF has three pages. Visual issues: strong background decoration and table headers with no body rows. Added explicit empty-section text (presentation-only, not an invented record), reduced live pattern opacity .07 to .025, and browser coverage.
- Attendance-only reader now fetches the recitation links needed for the P2 conflict computation when closed attendance is present, strips support note/name text and ignores unmatched links; no extra attendance rows displayed or exported. Revalidation includes the supporting links, so a changed conflict source invalidates the draft. No expected-membership rate is inferred. Two Android JVM regressions added; new head CI pending.
- Official snapshots, authorized archive publication and release acceptance remain blocked. Current reads are still separate statements; forward ledger has not been integrated into auth or session roster proof. The previous artifact visual review does not establish real-account or current-head output correctness.

## Checkpoint 11 — P7 local immutable draft binding
- Android encrypted draft archive v2 AAD binds snapshot, style, document hashes, output format and optional parent revision ID; previous v1 AAD and files remain readable with original binding. Revision must use same request/account/scope/epoch/engine and format, reauthorize and read the parent before and just before publication, write a distinct ID, never overwrite. New device regression covers wrong hash/format, v1 downgrade, denied parent, cross-scope revision and immutable original bytes. Same-run Android device workflow now explicitly runs archive tests.
- These are private encrypted draft primitives, not official authorization or validation of an arbitrary file format. No official approval, publication or UI activation for partial data. No cloud archive or production schema write. Verification pending on latest commit.

## Checkpoints 12–14 — atomic session source and observed P2 workload
- 4ec9c1a2: scoped SQL SECURITY INVOKER candidate reads sessions, attendance and recitations together in one statement. Scope/role/filter validation, explicit missing identity, bounded rows; no historical-roster or official claim. PG17 rehearsal passed run 48979307434. Current track filter disclosed as current, not historical. No production installation.
- e75a0331: strict decoder binds request, references, identities, decimal strings, and fingerprint; Android reader chooses atomic source for eight families only in debug builds with REPORT_V2_ATOMIC_SESSION_ENABLED=true on non-production URL. Enabled-source failures fail closed without REST fallback; normal build default unchanged. Revalidation includes fingerprint. Unit and reader regression coverage added.
- Latest: P2 computes recorded decimal workload and evaluated positive-page-weighted quality grouped by comparable activity and scoring version, closed sessions only; missing pages and unevaluated rows not inferred as zero, program assessment excluded from page-quality aggregation. Typed table feeds same preview and Office model. Source adds evaluation and scoring_version. No plan achievement or expected attendance rates inferred. Verification pending for latest head.
- Remaining: production-equivalent staging, permission proof/complete source for all 19 families, historical obligation and exact plan spans, P7 official approval and storage. No signed release, no production writes.

## Independent archive evidence intake
- Private worker scripts/report_archive_verifier.py consumes canonical JSON and a detached Ed25519 signature. Requires cryptography, psql, a protected PGSERVICE and deployment-pinned REPORT_ARCHIVE_VERIFIER_PUBLIC_KEY_HEX. Never obtain the pin from a client or provision fixture keys outside test environments.
- It binds all stage hashes, bytes, identity, scope, format and both revision clocks before an immutable insert. It cannot issue evidence or approve a review. An independently operated producer must verify source completeness, historical obligations, metrics and server rendering before signing. The production signer and deployment have not been established here.
- scripts/report-v2-live-publication.py uses a disposable fixture signer and tests mismatches and replay before review. No production grants or deployment.

## Production evidence activation and administrator review
- On 2026-12-13 all four installed function bodies matched the checked-in source. The read-only contract checked 96 columns, 5 enums and 8 RPCs without mismatches. Rehearsed grants with rollback, then applied report_v2_source_rollout_enable.sql with transactional denial and scoped diagnostic checks. No business records or RLS policies changed. This enables diagnostic evidence, never official status. Rollback via report_v2_source_rollout_disable.sql.
- Review policy is administrator only, distinct from author. The source revision proposal also checks the current revision and binding at decision time. Do not deploy the experimental archive triggers or enable publication without verified source generation, a trusted renderer, independent signing and live access tests. No production archive deployment.

### Scoped self-service
Normal exports require no reviewer. A4 is selected by default. Each selected circle uses its own reader, model and export. Guardian exports require one linked child and preserve the single-child model restrictions. The device catalog now expects 19 PDFs. These files retain the direct-records watermark and do not enter the independently reviewed archive.
