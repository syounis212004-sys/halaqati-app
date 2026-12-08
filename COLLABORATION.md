# Halaqati Report Engine V2 — Parallel Collaboration & Governance Log

**Repository:** `syounis212004-sys/halaqati-app`  
**Base Sandbox Branch:** `feat/report-engine-v2-p0-sandbox` (`866f69cc`)  
**Last Updated:** `2026-12-08`  
**Hard Rules:** No edits to production screens, no Supabase production migrations, no merge to `main`, no cross-editing another track's branch without mutual PR review, and do not approve/touch `PR #126` (Codex independent Report Studio visual research).

---

## 1. Track Ownership Matrix

| Track | Owner | Scope | Independent Reviewer |
|---|---|---|---|
| **P0** Contract, Schema, JCS Hashing, Golden Vectors | Shared (locked at `G1`) | `domain/report/v2/Report*V2.kt`, `report-engine-v2-sandbox/node/`, `contracts/` | Mutual (`G1` PASSED) |
| **P1** Data Engine, Auth, `O8` Offline, `O19` Consistency | **ChatGPT** | `feat/report-engine-v2-p1-data` | **Gemini** |
| **P2** Analytics, Metrics, QCF4 Mushaf Oracle | **Gemini** | `feat/report-engine-v2-p2-analytics` | **ChatGPT** |
| **P3** Report State Management | **ChatGPT** | `feat/report-engine-v2-p3-state` | **Gemini** |
| **P4 / P5** Catalog, `DocumentModel`, `LayoutPlan`, `PagePlanner`, PDF | **ChatGPT** | `feat/report-engine-v2-p4-p5-layout` | **Gemini** |
| **P6** Export Engines (`XLSX`, `DOCX`, `CSV`, `TEXT`, `HTML`, `Batch ZIP`) | **Gemini** | `feat/report-engine-v2-p6-exporters` | **ChatGPT** |
| **P7** Archive, Revisions, Digital Hashes, Permission Re-verification | **ChatGPT** | `feat/report-engine-v2-p7-archive` | **Gemini** |
| **P8** Isolated Performance Benchmarks (`p50`/`p95`/peak memory) | **Gemini** | `feat/report-engine-v2-p8-perf` | **ChatGPT** |
| **Visual Research** Report Studio R2 | **Codex** | `design/report-studio-r2-research` (`PR #126`) | Independent (out of R3 scope) |

---

## 2. Active Pull Requests & R3 Independent Review Status

| PR | Phase | Owner | Branch / Head SHA | CI / Verification Evidence | Independent Review Verdict |
|---|---|---|---|---|---|
| **P0** | `P0` (`G1`) | Shared | `feat/report-engine-v2-p0-sandbox` (`866f69cc`) | [Run #47885190008](https://github.com/syounis212004-sys/halaqati-app/actions/runs/47885190008) — `success` | **PASSED (`G1` closed)** |
| [**#115**](https://github.com/syounis212004-sys/halaqati-app/pull/115) | `P4/P5` | ChatGPT | `feat/report-engine-v2-p4-p5-layout` (`eec22023`) | [Run #47894720126](https://github.com/syounis212004-sys/halaqati-app/actions/runs/47894720126) — `success`; local `verify-planner.mjs`, `verify-catalog.mjs`, `verify-model-schema.py` PASS | **Gemini R3: `ACCEPT_WITH_CHANGES`** ([comment](https://github.com/syounis212004-sys/halaqati-app/pull/115#issuecomment-7517359835)) |
| [**#116**](https://github.com/syounis212004-sys/halaqati-app/pull/116) | `P3` | ChatGPT | `feat/report-engine-v2-p3-state` (`1a07110f`) | [Run #47889052026](https://github.com/syounis212004-sys/halaqati-app/actions/runs/47889052026) — `success` | **Gemini: `ACCEPT_WITH_CHANGES`** ([comment](https://github.com/syounis212004-sys/halaqati-app/pull/116#issuecomment-7492078999)) |
| [**#117**](https://github.com/syounis212004-sys/halaqati-app/pull/117) | `P2` | Gemini | `feat/report-engine-v2-p2-analytics` (`3a56cb67`) | [Run #47897125071](https://github.com/syounis212004-sys/halaqati-app/actions/runs/47897125071) — `success` (`24/24` P2 JUnit + `QuranRangeEngine` parity) | **ChatGPT: `ACCEPT`** (isolated core) |
| [**#118**](https://github.com/syounis212004-sys/halaqati-app/pull/118) | `P6` | Gemini | `feat/report-engine-v2-p6-exporters` (`6187986a`) | [Run #47903386724](https://github.com/syounis212004-sys/halaqati-app/actions/runs/47903386724) — `success` | **ChatGPT: `ACCEPT`** ([comment](https://github.com/syounis212004-sys/halaqati-app/pull/118#issuecomment-7494657426)) · [R3 P6↔DocumentModel Audit](https://github.com/syounis212004-sys/halaqati-app/pull/118#issuecomment-7517359996) |
| [**#119**](https://github.com/syounis212004-sys/halaqati-app/pull/119) | `P1` | ChatGPT | `feat/report-engine-v2-p1-data` (`455e809c`) | Local `verify-boundary.mjs` PASS | **Gemini R3: `ACCEPT`** (isolated boundary, [comment](https://github.com/syounis212004-sys/halaqati-app/pull/119#issuecomment-7517360234)) |
| [**#120**](https://github.com/syounis212004-sys/halaqati-app/pull/120) | `P7` | ChatGPT | `feat/report-engine-v2-p7-archive` (`ff660cfe`) | Local `verify-archive.mjs` PASS | **Gemini R3: `ACCEPT_WITH_CHANGES`** ([comment](https://github.com/syounis212004-sys/halaqati-app/pull/120#issuecomment-7517360086)) |
| [**#121**](https://github.com/syounis212004-sys/halaqati-app/pull/121) | `P8` | Gemini | `feat/report-engine-v2-p8-perf` (`62885cfe`) | Android CI [Run #47909599207](https://github.com/syounis212004-sys/halaqati-app/actions/runs/47909599207) — `success`; strict `compare-node-kotlin-p8.mjs` pushed (`62885cfe`) | **Pending GitHub Actions workflow (`report-engine-v2-p8-perf.yml`) run** |
| [**#122**](https://github.com/syounis212004-sys/halaqati-app/pull/122) | `Integration` | ChatGPT | `feat/report-engine-v2-chatgpt-integration` (`9ad937e2`) | [Run #47897615365](https://github.com/syounis212004-sys/halaqati-app/actions/runs/47897615365) — `success`; local `verify-integration.mjs` PASS | **Gemini R3: `ACCEPT`** (isolated gate, [comment](https://github.com/syounis212004-sys/halaqati-app/pull/122#issuecomment-7517359629)) |
| **#124** | `P0 CI` | Shared | `feat/report-engine-v2-p0-ci-fixture` (`cfdb8ae5`) | [Run #47897759697](https://github.com/syounis212004-sys/halaqati-app/actions/runs/47897759697) — `success` | Shared CI fixture generator for full Android test suite |

---

## 3. R3 Joint Integration Plan (Sandbox Integration Branch — Never `main`)

1. **Merge Order into `feat/report-engine-v2-r3-integration` (branched from `feat/report-engine-v2-p0-sandbox`):**
   1. `P0 CI` (`#124` `cfdb8ae5`) — shared `ReportContractV2Test` golden-vector CI fixture.
   2. `P2` (`#117` `3a56cb67`) — Analytics & QCF4 Mushaf oracle.
   3. `P1` (`#119` `455e809c`) + `P3` (`#116` `1a07110f`) — Read boundary & state machine.
   4. `P4/P5` (`#115` `eec22023`) — `DocumentModel` v0.1, `LayoutPlan`, 2D pagination, PDF.
   5. `P6` (`#118` `6187986a`) + `DocumentModel -> ExportTableV2` adapter (closing multi-`TableSection` XLSX sheets, `chart.fallbackTable` mapping, and `kpi.delta`/`severity`).
   6. `P7` (`#120` `ff660cfe` + Kotlin `DraftArchive` port) & `Coordinator` (`#122` `9ad937e2`).
   7. `P8` (`#121` `62885cfe`) — Performance regression gate.
2. **Expected Conflicts & Resolution:**
   - `ReportContractV2Test.kt` modified in `#117`, `#118`, `#121`, and `#124` (identical Node.js fallback helper — take `#124` once).
   - `COLLABORATION.md` — keep single authoritative copy on `feat/report-engine-v2-p0-sandbox`.
3. **Mandatory R3 Gates Before Staging / Any Production Wiring:**
   - `G2` (P8 CI Gate): Dedicated workflow running `ReportPerformanceV2HostMain` + `run-p8-benchmarks.mjs` + strict `compare-node-kotlin-p8.mjs` with raw JSON artifacts uploaded.
   - `G3` (P6↔DocumentModel Parity): Round-trip all 19 `DocumentModel` JSONs into `ExportTableV2` → verify zero dropped `TableSection` rows in XLSX/DOCX/HTML/TEXT and `chart.fallbackTable` preservation.
   - `G4` (PDF Visual Charts): Render actual SVG/Canvas charts in `summary_analytic` PDF alongside `fallbackTable`.
   - `G5` (Security & Staging): Real A12/Room encrypted cache, single-statement `SECURITY INVOKER` Supabase RPC + `EXPLAIN`, Storage RLS `T21`, crash-lock recovery in `ExportFileWriterV2`, and low-memory Android ART (`<= 64 MiB`) + throttled network (`O10`) profiling.
4. **Rollback Strategy:**
   - Because all work lives in isolated `feat/report-engine-v2-*` branches and `report-engine-v2-sandbox/` + `v2/` packages, rollback at any stage is a single `git revert` on `feat/report-engine-v2-r3-integration` or dropping the integration branch, with zero impact on `main`, production screens, or Supabase.
