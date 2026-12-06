# المعمارية المقترحة — Report Engine V2
## اختيار الاتجاه
معتمد: incremental strangler. البديلان: إعادة كتابة كاملة (مخاطر RLS والمزامنة والخطط والوقت)، خدمة مركزية إجبارية (تضر Offline وتزيد تسرب البيانات وتكلفة النقل). نحتفظ بجلب Supabase وRoom/B1/B2 الحاليين بعقود صارمة للتقارير فقط. لا تغيير عام في table() ولا إعادة احتساب قواعد التكريم/المسابقة.
```mermaid
flowchart TD
 Q[ReportRequest] --> D[Authorized Data Engine]
 D -->|Complete Fresh or Cached| A[Analytics]
 D -->|Partial or Failed| X[Diagnostic Preview only]
 A --> S[Immutable ReportSnapshot]
 S --> M[Document model and LayoutPlan]
 M --> P[PDF / Preview]
 M --> O[XLSX DOCX PNG CSV Text]
 S --> R[Archive / revision]
```
## حدود الوحدة والواجهات (اقتراح تنفيذي)
- domain/report/ReportRequest.kt: canonical scope IDs sorted, tenant/user authorization context not caller role claim, LocalDate inclusive, timezone business, report type, track/activity/category/student filters, rosterMode, session types, metricVersion. Style not part of data key. requestKey SHA-256 canonical bytes; auth context in key; sequence/epoch independent.
- domain/report/ReportSource.kt: sealed SourceResult<T> Fresh(data,readAt,version), Cached(data,savedAt,version), Partial(reason,missing,cursor), Failed(reason); explicit knownEmpty on successful [] only. Never mix invisible failures into zero. Required vs optional source distinction typed, optional failure visible.
- data/reports/ReportDataEngine.kt: suspend prepare(request): SourceBundle; source dependencies by report type; query allowed scope using existing authorization, fetch ordered unique ids, bounded concurrency max 2–3 initially; keyset or stable version protocol; pagination complete marker and check before render. No DB writes. Cancel old coroutines + reject late epoch.
- domain/report/ReportAnalytics.kt: compute(bundle): ReportSnapshot; deterministic, decimal or exact line counts, pure transforms, no view/SQL access. Source dates and effective membership as-of. HifzSpanRules route/mushaf data version checked; no new duplicated span engine. If inputs missing cannot assert exact achievement.
- domain/report/ReportSnapshot.kt: immutable canonical typed DTO, schemaVersion, metricVersion, requestKey, authorizedScopeDigest, sourceManifest, freshness, completeness, pendingLocalEdits, rows and totals, content hash. no photo bytes/PII by default. null not zero. stable serialization shared with web; monetary-style rounding for display only, not intermediate totals.
- documents/reports/ReportDocumentModel.kt: ordered sections, typed ColumnSpec (metricId, label, unit, alignment, width, min, allowed roles), rows stable IDs, text spans, chart datasets, legend, headers/footers, warnings. Only projects snapshot; never calculates metrics. ReportStyle changes do not change snapshot/hash.
- documents/reports/PagePlanner.kt: plan(model,style,measure): LayoutPlan with ordered pages, repeat headers and row segments, bounds, reason if impossible. Adapter measurements use actual font and paper; render verification catches overflow. Exports typed model; data parity across formats, visual parity not required for XLSX/CSV.
- ui/screens/reports/ReportCenterScreen.kt + ReportViewModel.kt: Draft/Preparing/Ready/Partial/Failed state; on dirty draft keep old preview labeled previous, disable export until matching complete snapshot. Export takes snapshot + style copies, no mutable current controls.
- Web separate repo: equivalent module under web-src/src/features/reports/v2/; JSON schema + golden vectors pinned to same contract commit; use existing app auth and offline storage. No Kotlin/JS drift allowed; choose shared library vs independent adapters after spike; versioned contract and tests mandatory.
## Invariants
1. requested scope subset authorized scope; deny overbroad selections, never silently union unauthorized. RLS remains authority, local guards defense-in-depth.
2. zero = known measured zero; notApplicable, unknown, missing, truncated distinguish. Partial never official; diagnostics on-screen only.
3. requestKey, authScopeDigest, epoch, metricVersion must match before publication or export. Revocation checked before archive/share. No old data renamed.
4. Input fingerprint includes all data affecting calculation: sessions, roster history, recitations, attendance, plans/phase state, points, notes where relevant, mushaf version, permission epoch; stable deterministic sort.
5. Multi-source consistent read: prefer authorized single transaction/RPC if necessary after DBA review; current multi-page REST cannot promise MVCC consistency. If no snapshot token, verify dependency-specific scope AND period revision before/after (including affected old and new partitions on move/delete, relevant historical roster and plan/permission epochs); unrelated future session writes must not invalidate historical reads. No generic circle/account watermark as proof. Prefer a single authorized SQL statement/RPC SECURITY INVOKER with a consistent snapshot and RLS; if scoped proof unavailable, never label strict complete/official based on a weak token; bounded retry then diagnostic partial. See r2 consistency contract.
6. Dedupe by source primary ID (not name/date), keep session_id; scope overlap primary+secondary once. Temporal membership uncertainty explicitly labelled. Never aggregate across incomparable units.
7. One complete immutable snapshot feeds all export jobs. Archive approved revisions immutable, hash integrity not a signature.
## Source dependencies
Roster/permissions/sessions for every relevant institutional report; recitations for workload/quality; attendance for rate; plan states/phase+plans for achievement/targets; notes for تربوي only; points for ranking; authorized award outcome for التكريم; approved competition outcome for V2; program definition/assessments for courses. Fetch only selected report dependencies; for comparison period create separate request and snapshot. Photos optional, local fallback. A role denied source cannot be treated empty. Decisions for historical membership unknown and target prorating in open-decisions.

## r2 scoped consistency and cross-platform contract
Version coverage includes affected scope and period for sessions/recitations/attendance and date-independent roster/authorization/plan dependencies when they affect this request; deletion tombstones included, no max(updated_at) alone. For multi-page offset, mutable rows can shift; stable keyset order and verify membership/count/version on complete read. RLS INVOKER single SQL statement preferred, not multiple statements merely inside one RPC unless same transaction snapshot proven. Historical November read during unrelated December change succeeds; November edit, transfer affecting November, permission revoke, or deletion invalidates. If no reliable scope token exists, document that as blocker before P1 official path; do not alter B1/B2. ContentHash semantic allowlist and envelopeHash in contracts/canonical-hashing-ar.md. Schema r2 typed payloads for 19 report families; validator rules in contracts/validation-rules-ar.md. Role redaction before snapshot and before hash. P0 must validate schema and all families, not merely JSON parse.
