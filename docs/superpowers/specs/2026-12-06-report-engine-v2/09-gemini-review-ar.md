# طلب مراجعة مستقلة قبل التنفيذ
اقرأ README ثم كل ملفات الحزمة وملف التنفيذ المرتبط. لا تعديل أو ترحيل أو تشغيل workflow أو نشر. مرجع Android مثبت b244d5f4678fc8017b74df54669769b61a2467bd، Web 36e5317bc38bfc23cfec7af09da018b9ee74a519. هذه خطة وليست كودا جديدا. لا تكتف بقبول الخطة؛ راجعها ناقدا. المستودع عام فلا تضع فيه بيانات طلاب أو عينات إنتاج. راجع 143 بندا R1/R2/R3 وتأكد من traceability لكل مرحلة.
## محاور الحكم
- P0 correctness: roster التاريخي، lack of history، attendance denominator، reverse route/line fractions، gap policy، frozen exact vs full phase، missing vs zero، concurrent pages consistency، scoped bonus، numeric rounding.
- Security: RLS/A12 B1/B2 unchanged، guardian/donor، permission lease/revocation، archive/share/approval، fail closed، privacy.
- Architecture: contract schema/versioning/hash/epoch، one model، Android/web separately pinned، tests and compatibility; find contradictions or unimplemented interfaces.
- Rendering: actual vector/text/search/font support, measured pages, Bidi, output file format, PNG coverage, Office candidate license/minSdk and budget; don't assume browser equals WebView.
- Test coverage: map REP-01..25 GEM-01..05 CT-01 to T01..26; fixture synthetic limitations; verify actual baseline test commands and future paths. Identify missing tests and proposed failure behavior.
- Delivery: phased flags, versioning, staging and rollback, no auto release, no premature DB migrations.
## Output required
1. Verdict ACCEPT / ACCEPT_WITH_CHANGES / REJECT; separate plan readiness from production readiness.
2. Table ID, claim, verdict, exact file/line evidence, P0/P1/P2, correction, test. Distinguish assumptions and code inspected vs unavailable.
3. Check all 143 requirements and mapping, list gaps. Explicitly challenge proposed defaults in 10-open-decisions-ar.md.
4. Review architecture and library alternatives with primary references, no claims of benchmark success.
5. Gate list with blocking items, revised plan suggestions and smallest safe next action. No production credentials, queries or private data needed.
Return full Arabic Markdown. User will bring response back to ChatGPT, then both reviewers reconcile before implementation.

## r2 follow-up
Read 11-r2-review-disposition-ar.md, 12-web-baseline-ar.md, contracts/canonical-hashing-ar.md, contracts/validation-rules-ar.md, fixtures/qcf4-real-ayah-spans.json and updated plan. Review PLN-01..12 closure on paper vs actual test evidence. Critically inspect schema family coverage, content/envelope hash separation, actual pinned Quran oracle, scoped watermark, Storage RLS, cache policy, pure Kotlin OOXML and PdfRenderer. Return Plan Readiness separately; P0 remains blocked until independent verdict and owner approval of unresolved security/metric policy. No code or database writes.
