# Phase 2 — Independent Review Ledger (ChatGPT + Gemini)
2026-12-01 | Documentation-only | [الخطة المدمجة](phase-02-workflow-optimization.md)

## Provenance
- Baseline source: v2.91.23 `6cf326ef90b6d411337debd4c76c43dccb77a030`; original Phase 2 blob `f9944c39b88750894783c68bb451746ee01ee5f3`, original docs head `2a08df6739ab23530dd1790e7cbd93b8bed7fe53`.
- Independent reviewer: user-supplied Halaqati Phase2 Independent Review Report.md, sections 1–4. Review bundle `0bb64a3fb478a5b76059f4fcd72ecf91c5f75a23`.
- Gemini: 12 ACCEPT, 3 PARTIAL (W06, W12, W13), 0 REJECT; static review, not execution. ChatGPT compared original report and Phase 1 ledger and checked pinned source segments. Original report preserved in merged document.

## Decision matrix
| Item | Original | Gemini | Merged rationale |
|---|---|---|---|
| W01 | source | ACCEPT | One coroutine, shared finally, preserve input and cancellation. |
| W02 | source | ACCEPT | Completion state + current record + operation identity; not student-only dedupe. |
| W03 | source | ACCEPT | Immutable input; prevent cross-student/track changes during busy states. |
| W04 | conditional | ACCEPT | G04 expands same rule; no blind plan-id priority without scope validation. |
| W05 | source | ACCEPT | P05 + R01: previous cache AND previous pending operation, guard concurrent sync/edits. |
| W06 | conditional | PARTIAL | G06 corrects diagnosis; preserve explicit unit-test contract; attendance conditional creation only if approved, preview mirrors confirmed RPC. |
| W07 | source risk | ACCEPT | G03 expands reset to activity and range; consistent manual/derived errors and over-limit. |
| W08 | behavior | ACCEPT | Protect all dismissal paths including swipe; no unnecessary drafts system. |
| W09 | source | ACCEPT | W11 first, valid selected child, account-scoped context. |
| W10 | source | ACCEPT | Focus existing list; AddActionBus conditional on safe routing, not mandatory. |
| W11 | source contract | ACCEPT | Use guardianChildren for GUARDIAN; no broadened RPC or claim of confirmed leak. G05 with role checks. |
| W12 | friction | PARTIAL | Accept intent, test safe touch size, RTL density, W14; do not mandate 2 buttons regardless of outcome. |
| W13 | source risk | PARTIAL | Lower priority, existing scroll saver preserved, stable IDs and scoped restoration. |
| W14 | friction | ACCEPT | Surface existing bulk only, preserve eligibility and filtered / onlyUnrated. |
| W15 | overlap | ACCEPT | P01–P03 first; confirmed RPC, unified sync and explicit retry, no bypass. |

## Added findings / ID reconciliation
| ID | Classification | Reason |
|---|---|---|
| Gemini G01 | confirms previous ChatGPT G01 | partial write; merge W01–W05/P05 |
| Gemini G02 | confirms previous ChatGPT G02 | undo cursor; merge W02/W03/W05 |
| Gemini G03 | new | activity switch leaves old range and marks; merge W07 |
| Gemini G04 | new caller, same root | PlansScreen scope; merge W04 |
| Gemini G05 | new | 3N guardianDashboard calls; merge W11 |
| Gemini G06 | refined diagnosis | not independent W06 task |
| R01 (prior ChatGPT G03) | retain as regression gate | previous pending attendance dedupe must not be lost; W05/P05 |

## Explicit corrections / rejected shortcuts
- Do not alter SessionWorkflowRules.studentState(null,...,hasRecitations=true) to RECITED just to conceal a missing attendance record. Pinned test explicitly expects UNMARKED. Product decision about creating attendance requires approved behavior, server verification, and concurrency-safe implementation.
- No unconditional overwrite of absent/excused/late or historical attendance; no rollback after sync started without proof; no undo that removes another pending update.
- No savedStudentIds-only dedupe, no firstOrNull scope choice, no blind swapping of halaqa priority, no raw studentIndex restoration.
- No claims of immediate remote unlink detection offline; no expansion of guardianDashboard permissions. Source shows per-student RPC calls; request count reduction is theoretical until measured. No measured 85–95% attendance distribution.
- No blanket clearing of existing recitation flags; no change of MushafEngine or TilawahMarks just for UI reset.
- No arbitrary navigation bus reuse without checking existing visit/add consumption, no new screen if focus works.
- No claim of broken scroll saving: rememberLazyListState already saves it; simple state restoration must be owner/session-scoped.
- No duplication of P05 or P01–P03. P16 old path already fixed on review baseline; run regressions only. P08 informs scope choices, not a new network optimization project.
- No production modification or build run authorized by documentation merge. Actual current implementation branch, production RPC/triggers, refreshed graph, tests and performance still need verification before implementation/release.

## Approval boundary
User requested the merged document uploaded to GitHub, not code changes. Recommendations on W06/W10 are included as proposed product choices; no approval of live SQL, code, branch merging or publishing is inferred. All 15 original items retained, 6 Gemini additions integrated, R01 retained. No new separate patch for a merged finding.
