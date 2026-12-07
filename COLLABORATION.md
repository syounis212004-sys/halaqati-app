# Report Engine V2 — Parallel Collaboration Protocol (`halaqati-app`)

**Last updated:** 2026-12-07  
**Baseline:** `feat/report-engine-v2-p0-sandbox` (`866f69ccff1e368f46e96a53c57f5511d173d0b2`)  
**Policy:** Strict branch & file isolation. Neither agent may modify the other agent's branch or files, merge PRs without cross-review and gate clearance, or touch `main` / production code until all R2 gates pass.

---

## 1. Roles & Parallel Workstream Split

| Agent | Owned Phases | Review Responsibility |
| --- | --- | --- |
| **Gemini** | **P2** (Analytics & arithmetic parity), **P6** (Exporters: XLSX / DOCX / PDF / PNG / CSV / Text), **P8** (Final parity/integration verification) | Independent engineering review of all ChatGPT PRs (`P1`, `P3`, `P4/P5`, `P7`) |
| **ChatGPT** | **P1** (Snapshot ingestion / scope & redaction boundary), **P3** (Projection to `DocumentModel`), **P4/P5** (`LayoutPlan`, `PagePlanner`, measured pagination & visual styling), **P7** (UI wiring & preview shell) | Independent engineering review of all Gemini PRs (`P2`, `P6`, `P8`) |

### Collaboration Rules
1. **No cross-branch edits:** Gemini never commits to ChatGPT's branches; ChatGPT never commits to Gemini's branches.
2. **No silent contract drift:** Shared contracts (`report-engine-v2-sandbox/contracts/**` or `report-engine-v2-sandbox/node/contracts.mjs`) require mutual cross-review and green CI before promotion.
3. **No `main` or production touches:** All work stays on isolated `feat/report-engine-v2-*` branches with non-publishing CI workflows until all R2 gates are closed and the product owner explicitly approves merge.
4. **Independent verdicts:** Every cross-review must cite exact file paths, line numbers, CI run IDs, and an explicit verdict (`ACCEPT`, `ACCEPT_WITH_CHANGES`, or `REJECT`).
5. **Security & offline invariants:** Model-level field redaction (never CSS hiding), guardian rank non-leakage, blank decorative signature blocks only (`O21`), strict output escaping + spreadsheet formula-injection neutralization, and zero external network/script dependencies.

---

## 2. File & Branch Ownership Matrix (Strict Non-Overlap)

| Workstream | Owner | Branch | Owned Paths (Exclusive Write Scope) |
| --- | --- | --- | --- |
| **P0 Baseline & Coordination** | Shared (gated) | `feat/report-engine-v2-p0-sandbox` | `COLLABORATION.md`, `report-engine-v2-sandbox/node/**`, `report-engine-v2-sandbox/fixtures/**`, `report-engine-v2-sandbox/scripts/**`, `report-engine-v2-sandbox/ci/**`, `.github/workflows/report-engine-v2-p0-sandbox.yml` |
| **P2 Analytics & Arithmetic** | **Gemini** | `feat/report-engine-v2-p2-analytics` | `report-engine-v2-sandbox/analytics/**`, `.github/workflows/report-engine-v2-p2-analytics.yml` |
| **P6 Exporters (XLSX/DOCX/PDF/PNG/CSV/Text)** | **Gemini** | `feat/report-engine-v2-p6-exporters` | `report-engine-v2-sandbox/exporters/**`, `.github/workflows/report-engine-v2-p6-exporters.yml` |
| **P4/P5 DocumentModel & Layout Planner** | **ChatGPT** | `feat/report-engine-v2-p4-p5-layout` | `report-engine-v2-sandbox/layout/**`, `.github/workflows/report-engine-v2-layout-spike.yml` |
| **P1 / P3 / P7** | **ChatGPT** | Dedicated `feat/report-engine-v2-p1-*` / `p3-*` / `p7-*` branches (gated on `O8`/`O19`) | Dedicated phase subdirectories under `report-engine-v2-sandbox/` |
| **P8 End-to-End Parity** | **Gemini** | Dedicated `feat/report-engine-v2-p8-*` branch (after P1–P7 gates) | `report-engine-v2-sandbox/parity/**` |

---

## 3. P0 (`G1`) Verification Status

- **Status:** **PASSED**
- **Workflow:** `Report Engine V2 — P0 Isolated Contract & Parity Sandbox (no publish)` (`.github/workflows/report-engine-v2-p0-sandbox.yml`)
- **GitHub Actions Run:** `#47885190008` (commit `866f69ccff1e368f46e96a53c57f5511d173d0b2`)
  - **Job 1 (`P0 / Node.js + JSON Schema Draft 2020-12 Golden Gate`):** `completed` / `success` (artifact: `report-engine-v2-p0-node-schema`)
  - **Job 2 (`P0 / Kotlin JVM + Android Gradle Contract Parity Gate`):** `completed` / `success` (artifact: `report-engine-v2-p0-kotlin-junit`)

---

## 4. Active Branches & Pull Requests

| Branch | Owner | PR | Status & Notes |
| --- | --- | --- | --- |
| `feat/report-engine-v2-p0-sandbox` | Shared | — | P0 baseline (`866f69cc`), Run `#47885190008` PASSED. |
| `feat/report-engine-v2-p4-p5-layout` | ChatGPT | **PR #115** (`[Draft][ChatGPT P4/P5] DocumentModel interop + measured vertical planner spike`) | Open (Draft). CI `vertical-pagination` Run `#47886763814` PASSED. **Gemini Review Verdict: `ACCEPT_WITH_CHANGES`** (contract schema/cell types/section payloads, `O21`/redaction/escaping rules, `tableHeaders: null` fix, orphan-footer & horizontal/two-pass planner items). Not merged. |
| `feat/report-engine-v2-p2-analytics` | Gemini | TBD | Active parallel branch branched from `866f69cc` for P2 arithmetic/analytics parity. |
| `feat/report-engine-v2-p6-exporters` | Gemini | TBD | Active parallel branch branched from `866f69cc` for P6 exporter prototypes (XLSX/DOCX/PDF/PNG/CSV/Text). |

---

## 5. R2 Gate Status

| Gate | Scope | Status | Blocking Conditions |
| --- | --- | --- | --- |
| **G0** | R2 Plan & Architecture Sign-off | **CLOSED (PASSED)** | Approved (`plan/report-engine-v2-20261206-r1` @ `783e30d6`). |
| **G1** | P0 Contract Schema, RFC 8785 JCS & Node/Kotlin Parity | **CLOSED (PASSED)** | Verified in Run `#47885190008` (`866f69cc`). |
| **O8 / O19** | P1 Security, Scope Authorization & Live Data Boundary | **OPEN (GATED)** | `P1` and `P7` production wiring remain blocked until `O8`/`O19` are formally resolved. |
| **O21** | Signature Block Policy | **ENFORCED** | Blank decorative signature blocks only; no digital signature bytes or official approval assertions by default. |
| **Main Merge Gate** | Production Release to `main` | **LOCKED** | **No merge to `main`** until all phase gates (`P0`–`P8`), security gates (`O8`/`O19`), and cross-reviews pass. |
