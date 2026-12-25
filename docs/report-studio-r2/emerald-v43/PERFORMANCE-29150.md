# Report extraction performance — Emerald V4.3 / 2.91.48 candidate

## Root causes and focused changes
* Measured DOM pagination cloned a full table for every row and searched all rows repeatedly. Now index rows once, clone only the row/header shell, build pages in a detached fragment and perform the same overflow/coverage checks after insertion. Preserve fonts, exact page dimensions, watermark, semantic cells and style.
* Reader made authorization calls after branches that never ran. Remove only those redundant checks; keep authorization before and after actual source attempts, final read and fresh revalidation before export/visibility/share. No cache-based authorization.
* REST capped each source and combined diagnostic model at 999 records. Existing id.asc / limit=1000 requests now page with the same authenticated query, exact Content-Range on each page, stable unique increasing IDs, unchanged total and a 5000-row hard ceiling for combined evidence/model. Non-pageable queries keep prior strict validation. No partial or unknown-count success. The 5000 bound is deliberate, not unlimited export. Existing 300-page, model-byte and PDF-byte limits remain. These REST pages are non-atomic diagnostic evidence; even matching counts do not prove a snapshot. Existing whole-evidence rereads and draft watermark remain mandatory. No change to database, RLS, production RPC capability or official exports.
* Compose canonical model preparation runs on Dispatchers.Default, keyed by draft, scope and column options, while export remains unavailable until the new model is ready.

## Evidence
* Baseline 2.91.47 full signed candidate run 49221337569: success.
* First focused renderer test run 49225213495, job 151435850754: PASS 19 families and 75/121/200/900-row cases. For 900 rows, 61 pages, at most one body row per deep clone and 1800 cloned rows total (measurement and placement), 421 ms browser probe (excluding PDF print for this large fixture). This is a CI browser measurement, not mobile wall-clock extraction. The first full run was superseded by further commits; do not treat its results as final candidate acceptance.
* Standalone Kotlin probe of the exact pagination helper: 8 checks passed including 1750 rows in two requests, exact 1000, empty, unknown count, duplicate/out-of-order IDs, partial page, changed count and >5000.
* New regression suite: 1694-row month model/revalidation and browser coverage, authorization revocation tests, device synthetic 200-row PDF extraction timing (modelMs, pdfMs, pages) in cutover-android-premium-pdf/performance.txt. Existing 19-family Android PDF, archive, contracts, source/lint and signed identity checks retained.
* No end-to-end physical phone/network performance claim. Large real-data extraction and current/historical roster completeness still need controlled device validation. Offline extraction is not enabled by these changes.

## Release gate
Version 2.91.48 (29150), optional update only. Reuse existing regression and signing pipeline, with the independent report validation as an additional prerequisite for original-key signing. The signed candidate is not a public rollout; do not upload a new updater manifest or publish until all gates have passed and artifact is inspected.
