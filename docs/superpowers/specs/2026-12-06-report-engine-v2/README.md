# Halaqati Report Engine V2 — حزمة التصميم والمراجعة
الحالة: PLAN ONLY / REVIEW REQUIRED. لا تنفيذ، لا ترحيل، لا إصدار، لا تفعيل. المرجع Android 2.91.40 (b244d5f4678fc8017b74df54669769b61a2467bd)، branch feat/android-v29140-b1-b2-sync، versionCode 29141. الويب مستودع منفصل syounis212004-sys/halaqati-web؛ head main وقت الإعداد 36e5317bc38bfc23cfec7af09da018b9ee74a519، يعاد تثبيته عند التنفيذ.
## ترتيب القراءة
1. [المتطلبات الـ143](01-requirements-ar.md)
2. [التشخيص والتتبع](02-evidence-traceability-ar.md)
3. [المعمارية](03-architecture-ar.md)
4. [قاموس المقاييس](04-metrics-contract-ar.md)
5. [تجربة الاستخدام والقوالب](05-report-catalog-ux-ar.md)
6. [الإخراج والبدائل التقنية](06-rendering-export-adr-ar.md)
7. [الأمان والأرشفة وOffline](07-security-offline-archive-ar.md)
8. [خطة التنفيذ](../../plans/2026-12-06-report-engine-v2.md)
9. [اختبارات القبول](08-verification-release-ar.md)
10. [عقد JSON](contracts/report-snapshot.schema.json)، [fixture صناعي](fixtures/synthetic-matrix.json)، [خطة فحصه](fixtures/README.md)
11. [تعليمات Gemini](09-gemini-review-ar.md)
12. [القرارات المفتوحة](10-open-decisions-ar.md)
## حدود
المستودع عام؛ لا أسماء، ولا معرفات الطلاب، ولا صور أو PDF حقيقية أو سجلات إنتاج تفصيلية أو مفاتيح. الأمثلة اصطناعية. التشخيص الخاص يبقى في المحادثة وحزمة المراجعة المحلية. لا تعني موافقة المتطلبات أن التنفيذ أو الاختبارات نجحت. لا تسمح هذه الوثائق بتغيير نظام تكريم أو مسابقة أو خطة ذكية أو B1/B2 أو A12 دون مراجعة مستقلة. معايير الأداء والمكتبات المقترحة ليست قرارات نهائية.

## r2 review amendment
- [Review dispositions PLN-01..12](11-r2-review-disposition-ar.md)
- [Pinned web baseline inspection](12-web-baseline-ar.md)
- [Canonical hashing](contracts/canonical-hashing-ar.md), [semantic validation](contracts/validation-rules-ar.md)
- [Actual QCF4-coordinate fixture](fixtures/qcf4-real-ayah-spans.json)
- r2 is a planning correction only. G0 not approved; no runtime code, CI execution, production writes, or independent second verdict.

- [Full requirement → test mapping](13-requirement-test-map-ar.md)
- [R2 reconciliation verification](14-r2-reconciliation-ar.md)
