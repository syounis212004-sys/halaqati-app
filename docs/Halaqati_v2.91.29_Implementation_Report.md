# حلقاتي — تقرير التنفيذ v2.91.29
التاريخ: 2026-12-02. مرجع الأساس 2.91.28، commit 5950d79c. هذا مرشح اختبار، وليس إصدار إنتاج.
## حالة القرارات الـ38
الرمز **م**: مرفوع في الكود، لا يعني نجاح البناء النهائي أو تشغيله على الإنتاج. **ج**: جزئي/يحتاج تحققًا أو بيانات إضافية.
| # | القرار | الحالة والدليل |
|---|---|---|
| 1 | اسم الهيكل الإداري | م — OrgSummaryCard |
| 2 | العدادات الثلاثة | م — OrgSummaryRules؛ استبعاد المحذوف منطقيًا |
| 3 | الرئيسية مع حماية البيانات | ج — returnToHome + DraftExitGuard للتحفيظ السريع وسياسة التكريم؛ RecitationDialog له حماية سابقة، بقية النماذج/موت العملية لم تثبت |
| 4 | أوزان مجموعها 100 | م — validate_policy + AwardPolicyEditor |
| 5 | عام وتخصيص الحلقة | م — policy_lookup/save_policy |
| 6 | شروط التأهل والغياب | م — minimums/max_absences |
| 7 | 90% بالضبط | م — اختبار SQL inclusive |
| 8 | خطط بحسب المسار | ج — linked/frozen evidence؛ الخطط الغامضة والتاريخية لا تزال ناقصة |
| 9 | لا اختراع درجات | م — grade missing/null |
| 10 | الاختبارات والتربية اختيارية | م — observed_metrics + weights |
| 11 | مسار تثبيت | م — tathbit |
| 12 | تكريم البرامج | م — program policy؛ تخصيص الحلقة/البرنامج |
| 13 | التحسن والحضور والسلوك | م — optional policies؛ baseline checks |
| 14 | عدد المكرمين قابل للتعديل | م — winner_count |
| 15 | محلي وعام | م — global_board |
| 16 | ربط الفئات الموحدة | م — category_mapping |
| 17 | جميع الطلاب والأسباب | ج — all computed roster results؛ التاريخ الأساسي غير مؤكد |
| 18 | الاستبعاد والإلغاء | م — review_snapshot + log |
| 19 | اعتماد الحلقة/الشهر | ج — scope approval + atomic calculated-scope month review، لا يحسب تلقائيًا نطاقًا مفقودًا عند الاعتماد |
| 20 | إعادة فتح مع سجل | م — immutable revisions + reason |
| 21 | الأشهر السابقة | ج — month navigation؛ حسب بيانات موثقة، لا إعادة تفسير القديم |
| 22 | نتائج أولية | ج — حساب الشهر الحالي يدويًا، لا refresh آلي أثناء الشهر إلا عند الطلب |
| 23 | حساب بداية الشهر واعتماد يدوي | م — scheduler disabled by default + optional activation proposal |
| 24 | حماية النتائج المعتمدة | م — separate v2 snapshots, legacy protection |
| 25 | استحقاق الشهادات حسب السياسة | م — certificate_count |
| 26 | فردي وجماعي | م — RC24, identity link, PDF archive؛ secondary reservation؛ اختبار حقيقي مطلوب |
| 27 | صلاحيات المحفظ والمشرف | م — scope_role + suggestions |
| 28 | ولي الأمر أبناءه فقط | م — guardian filtered payload |
| 29 | المانح بعد الاعتماد | م — explicit assignment + approved winners |
| 30 | إشعارات قابلة للتخصيص | م — notify trigger unique key |
| 31 | موافقة هاتف قابلة للسحب | م — scoped revocable consent; no offline phone cache |
| 32 | أربع تبويبات | م — AwardsV2Screen |
| 33 | منصة 3 مراكز | م — grouped podium |
| 34 | تفاصيل الطالب | م — grade breakdown/reasons |
| 35 | الفلاتر والبحث | م — month/halaqa/track/category/name |
| 36 | تفضيلات الحساب | م — per-account preferences |
| 37 | PDF/Excel | م — AwardsV2Export/NativeReportExport |
| 38 | القراءة دون إنترنت | ج — per-account cache; revocation cannot be checked while offline |
## نتائج التحقق
آخر Run 46851321763: 10 بوابات أولية ناجحة، بما فيها awards-v2-sql وGraphify وUI/UX Pro Max، وفشل compileDebugKotlin في HalaqatiRepository.kt:3278 (mixed String/JSONObject). تم إصلاح مصدر الخطأ في المرشح التالي. لم ينتج APK موقّع من ذلك البناء.
## قرارات وموانع الإصدار
- لا توجد بيانات مؤكدة لإعادة بناء كل تغييرات الحلقة الأساسية والفئة والمسار تاريخيًا. لا تقديرات مصطنعة. SmartPlanEngine الحالي يستخدم RC36 continuous span بينما شروط التكريم ترفض الفجوات؛ لا تغيير صامت لمحرك الخطط.
- شهادات العضوية الثانوية محصورة في نتيجة معتمدة وربط خاص ومشاركة موثقة في الشهر؛ لا توسعة عامة لصلاحيات الشهادات. تحسن المقارنة بالنقاط المئوية والسياسة الأساسية نفسها.
- اختبارات PostgreSQL معزولة؛ RC24 numbering stub وليس الخادم الحقيقي. يلزم staging كامل، RLS وlegacy compatibility، اختبار جهاز، حماية كل نموذج وإثبات تطابق الحساب. لم يطبق أي ترحيل إنتاج، ولا cron، ولا نشر.
- الإصدار 2.91.29 code 29130؛ workflow والتوقيع والذاكرة والاختبارات السابقة باقية. لا يدّعي هذا التقرير إغلاق القرارات الجزئية أو النجاح النهائي.
