# اختبارات القبول وخطة النشر
كل اختبار ينفذ أولا red عند وصف العيب ثم green. Baseline legacy characterization tests تحفظ السلوك التاريخي (بما فيه خطأ معروف) منفصلة عن acceptance الجديد. المجموعة الخاصة الحقيقية تُستخرج بإذن منفصل وتزال المعرفات/النصوص؛ لا ترفع إلى public repo. fixture المرفق synthetic ليس إعادة تشغيل قاعدة الإنتاج. 
| Test | Scenario / oracle | المرحلة |
|---|---|---|
| T01 | historical includes formerly active evidence; active mode excludes; multiple memberships dedup; unknown dates flagged | P1 |
| T02 | hifz repeated span vs raw; reverse route, 15 line oracle, loose case flagged | P2 |
| T03/T17 | reverse sard start> end, no 0, fractions, same route oracle | P2 |
| T04 | exact phase frozen vs partial month, overlapping phase/zero frozen/no plan | P2 |
| T05 | held present-only day included; absence-only usable, two same-day meetings different statuses, unrecorded | P1/P2 |
| T06 | from/to/track/session change while load; old epoch result rejected, export disabled | P1/P3 |
| T07 | API exception empty vs valid [] vs cached/expired/partial; large cache write failure explicit | P1 |
| T08 | notes/absence fail, comparison fail, no plan, permission missing; no official export | P1/P3 |
| T09 | 121+ students, 10k+ rows, boundary limits and incomplete page, duplicate id; no truncation | P1/P6 |
| T10 | long Arabic names/ayahs, bidi dates, glyphs/search text/no clip, fonts embed | P5 |
| T11/T19 | actual PDF 1/3/44 artificial roster, multiple paper formats, pages x/y and headings, no blank/footer-only | P5 |
| T12 | programs no hifz-only KPI; guardian redaction; all catalog types | P4 |
| T13 | PDF DOCX XLSX PNG CSV text, typed metric value/row parity; real OOXML unzip; PNG all pages | P6 |
| T14 | rank one=1, ties, hidden criterion always shown, bonus scope; honor 90% rule remains existing | P2/P4 |
| T15 | slow network, dependency selection, p50/p95, bytes, cancellation, cache reuse | P8 |
| T16 | regression current plans, B1/B2/A12, offline, competitions and awards | P8 |
| T18 | KPI matches declared session count, no suppressing conflicting same-day sessions | P2 |
| T20 | Android and JS consume same golden fixture/schema and outputs within canonical decimal exact | P0/P8 |
| T21 | archive revision/hash/audit/role checks/revoked access/share TTL, no overwrite | P7 |
| T22 | malicious markup/photo urls/CSV formulas/filename/path & scope bypass | P5/P6/P7 |
| T23 | race permissions revoked while exporting, cancel temporary file, pending edits denial | P1/P6/P7 |
| T24 | template reorder/change style without data refetch, persist reset | P4/P5 |
| T25 | no rows with known empty has report metadata and state not partial; unsupported type explicit | P3 |
| T26 | snapshot consistency with concurrent update between REST pages; retry or partial | P1 |
## Proposed performance budgets (not approved)
Measure 5 warmup + 20 runs, p50/p95, cold and warm, Android low memory device minSdk23 available emulator + physical representative weak device and Android 16, 300 KB/s throttled + RTT 200 ms; record device, rows, payload bytes, GC, main-thread stalls, APK delta. For 44 synthetic students/month 600 recitations: cached analytics p95 <=1 s, cached preview <=2 s, fresh <=8 s on throttled network if payload fits, PDF <=5 s after snapshot, cancellation <=500ms UI response. For 10k rows: no ANR/OOM, complete or explicitly rejected under memory bound, streaming and bounded workers; propose added peak heap <=64 MiB and added APK <=3 MiB pending measurement. Never treat target as measured. Large association size based on staging cardinality; report source caps not data loss.
## Build gates
Reference workflow .github/workflows/halaqati-v29140-full-regression.yml (Java17 Gradle8.13 Android SDK36, debug fixtures, no publish). Do not edit it until reviewed. Add dedicated report-v2 validation workflow after implementation approval: schema/fixture lint, pure Kotlin + node golden, Android unit tests with existing fixture setup, Android instrumentation, real PDF page count/extracted text/font checks + raster visual review, office validators, security regression, performance artifact. Web separate branch uses npm ci and existing npm scripts after inspecting package.json; no production deploy. Existing source/scripts/v29136-report-contract-check.py and rc20-report-layout-visual-check.py remain but not sufficient.
## Rollout
G0 Gemini review ACCEPT or addressed changes; G1 baseline + fixture complete; G2 data/analytics deterministic; G3 UI and export parity; G4 archive/security staging; G5 all tests + weak device evidence; G6 signed candidate private distribution, user acceptance, independent review evidence; G7 explicit publish approval. feature flags scoped user/test cohort default false; fallback legacy clearly labeled (do not use for official known incorrect analytics). Rollback disable V2 without weakening RLS or sync, preserve archived files, stop rollout if mismatch/permission leak/OOM/stale export, candidate version/versionCode chosen after checking latest build. No gate satisfied solely by build success.

## r2 added acceptance cases
| Test | Oracle | Phase |
|---|---|---|
| T27 | SVG bar/line/distribution values equal snapshot; local vector text extraction, mono labels, optional signature block blank/default and authorized stamp only, no orphan footer or fake approval | P4/P5/P7 |
| T28 | behavior 1–5, missing count, unauthorized note not serialized, page-weighted 80 and program rubric equal weight only with declared scale; forecast 4/5 samples, 1/2 future, missing calendar/target => unavailable; estimate marked | P2/P4 |
| T29 | course authorized eligibility vs issued/pending, programme-specific scale, V2 disabled/draft/approved/closed, hidden parent rank not inferable via order, tied rank as engine | P4/P7 |
| T30 | HTTPS Web Share supported, canShare false, cancellation and unsupported download fallback, no unauthorized URL/blob leak, permission recheck | P6/P7 |
T20 expanded: 19 schema report families complete and empty/partial; source knownEmpty/truncated/count, ratio denominator zero invalid, sample counts, canonical UTF-16 JCS + decimal normalization with varied timestamps, hash change when semantics change; foreign refs and role redaction via semantic validator. T26 scoped revision unrelated December change does not invalidate November; relevant edit, membership, delete/move/permission does; single consistent statement preferred. T05 explicit fixture 9 denominator/3 unrecorded/1 inconsistency. T02/T03/T17 actual pinned QCF4 line-key oracle (7/2 distinct lines). T21 known foreign object key signing denied including direct Storage endpoint. T23 cached duration tests depend on approved policy; no bypass A12. T13 PdfRenderer handles 121+ rows via page count/row manifest and memory/cancel; no claim of bitwise visual match. T24 local profile P4. No gate satisfied from document lint only.
