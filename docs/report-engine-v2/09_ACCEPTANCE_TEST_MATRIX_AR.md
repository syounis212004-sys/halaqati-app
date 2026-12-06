# Acceptance tests (planned, not run)
| ID | test / expected | layer |
|---|---|---|
| T01 | 41 current vs 44 historical; 2 withdrawn+1 suspended; no invented dates; scope duplicates | data |
| T02 | old matrix 1015.92 exact fixture; new workload 1326.17, separate achievement golden | characterization |
| T03 | reverse single/multiple + cross-surah + decimals + repeated ranges; never abs(page) shortcut | analytics |
| T04 | exact phase frozen; partial period compute from entries; overlapping phases no double | analytics |
| T05 | per-session attendance, absent-only, present-only, unknown, duplicate, conflict; 27 vs old 24 | analytics |
| T06 | change dates/track/type while loading; old epoch ignored; no stale export | UI |
| T07 | cancellation + concurrent source change; detect drift, retry or fail | data |
| T08 | missing notes/attendance cache, table failure, successful empty, pending outbox; no false zero | data |
| T09 | 1 student podium rank1; 3/44/121/1000 rows; caps 10k/50k/200k and +1; no PNG loss | export |
| T10 | long Arabic name, mixed script date and range, font embedded, minimum readable size | PDF |
| T11 | 44 general +3 tathbit, four paper sizes, orientation/density, headers, i/N, no blank/footer-only pages | PDF |
| T12 | all report types with program-only fields, no hifz leak, customization & zero/no-plan distinction | UI |
| T13 | snapshot parity across XLSX DOCX PNG CSV PDF; canonical values before rounding, row-ID coverage, true OOXML | export |
| T14 | bonus scoped/unattributed, ties/criterion, honor/contest authoritative only | analytics |
| T15 | p95 cold/warm, network bytes, heap, selective parallel fetch, no UI freeze | perf |
| T16 | roles/account changes, RLS, scoped link expiration, revoked permission, cross-scope export denies | security |
| T17 | reverse bounds 604->594/591 and 10 zeroed synthetic cases; 47 reverse of 81 old fixture | analytics |
| T18 | KPI absence matches declared per-session denominator; multi-session same-day distinguish | analytics |
| T19 | real PDFs in CI and page images/text extraction, no blank pages, bidi | PDF |
| T20 | immutable archive revision/hash tamper; approval rejects stale/partial/pending; retention | archive |
| T21 | zero target/no-plan, >100%, weighted quality, unassessed, rounding | analytics |
| T22 | reports by student/center/association, distinct union and scope permissions | data |
| T23 | report design change no network; defaults restore, role isolation, field allowlist | UI |
| T24 | formulas injection/XSS/filenames, corrupt fonts/assets, resource limits, cancel cleanup | security |
| T25 | Android/Web shared golden request and metric vectors; snapshot normalized parity | CI |
| T26 | B1/B2/A12/RLS/plan/contest/honor regression suite & old client compatibility | regression |
| T27 | batch partial failure manifest, no silent missing rows, share cancellation | export |
| T28 | comparison previous equivalent period, N/A zero base, forecast label | analytics |
| T29 | all 143 acceptance checks traced; review evidence before release | governance |
## Evidence protocol
Tests fail closed; record commit/device/API/WebView/browser/fonts/locale/timezone, fixture hash, expected vs actual, screenshots and PDF text, OOXML validation, p50/p95 and peak heap, logs redacted. Unit tests for calculation and parser; property tests idempotence and order stability; integration for repository fault; instrumentation/Playwright for actual UI and rendering. Baseline tests may intentionally expose defects; distinguish characterization expected old output from new normative expected output. CI cannot merely grep. Golden fixture synthetic only; no raw production records or PDF names in repository. Actual production parity read-only during authorized test, separate secure channel.