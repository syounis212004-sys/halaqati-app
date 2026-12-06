# سجل التشخيص ومصدره
المصدر: الكود في b244d5f4678fc8017b74df54669769b61a2467bd، عينتا PDF (22 و4 صفحات) بتاريخ 6 ديسمبر، الفترة 1–30 نوفمبر 2026، مراجعتا ChatGPT وGemini وSELECT مستقلان. لا نرفع العينات بأسماء الطلاب ولا معرّفاتهم. CI 47641514888 ناجح للمرشح، ليس إثبات سلامة المخرجات.
## إعادة إنتاج الفروق
44 مقابل 41: 2 منسحب + 1 موقوف، 13 تسميعة و14.74 صفحة و22 غيابًا. الجميع في الحلقة الأساسية حاليًا؛ تاريخ تغيير الحالة غير محسوم من withdrawn_at الفارغ. 228 = 205 غائب نشط + 1 بعذر + 22 غير نشط؛ الحضور النشط 820+2 متأخر. لا تداخل غياب/تسميع ولا تكرار غياب باليوم في هذه العينة. 27 لقاء غير ملغى؛ 570 تسميعة للحفظ العام؛ التثبيت 3 طلاب، 31 تسميعة، 134.41 صفحة، 47 حضورًا،31 غيابًا،24 يومًا ظاهرًا.
الحفظ الخام 698.18 نشط +14.74=712.92؛ السرد الخام 613.25؛ كل الخام 1326.17. المصفوفة 712.92+303=1015.92 مطابق PDF. الشامل 667.39+534.96=1202.35؛ الفرق 186.43=231.96−30.79−14.74. لا تنسب 231.96 كلها إلى الاتجاه العكسي: تعريف النطاق والتجميد والتقريب أيضًا. 81 سجل سرد، 47 عكسي، 32 طالبًا، 10 صُفّر سردهم و121.19 صفحة خام لهم؛ لا تعني 121.19 إنجازًا فريدًا. مجمد الحفظ 664.79 (36)، السرد 507.22 (30). المتبقي 2.60 و27.74؛ لم يعد تشغيل حاسب الآيات لحالات السرد غير المجمدة. 
## القضايا
| ID | الخلل | أولوية | دليل/موضع |
|---|---|---|---|
| REP-01 | roster الحالي يستبعد التاريخي | P0 | repository reportSummary vs RecitationMatrix.build |
| REP-02 | معادلة سرد عكسي + تعريفات متباينة | P0 | RecitationMatrix.sardPages، HifzSpanRules |
| REP-03 | فرق الغياب 22 | P0 | roster، matrix absences |
| REP-04 | صفحات تذييل منفردة/هدر | P1 | PDF ص19،22 |
| REP-05 | الإجمالي في أول مجموعة فقط | P1 | ReportHtmlRenderer 296–305 |
| REP-06 | bidi وتقسيم النطاق | P1 | renderer rangeHtml |
| REP-07 | الخانة الفارغة ودلالات الحضور | P1 | Matrix.build |
| REP-08 | نقص الهدف والجودة والنسبة | P1 | halaqaSection، ReportStudioControls |
| REP-09 | توزيع الأعمدة | P1 | PDF الشامل |
| REP-10 | الترقيم | P2 | footer |
| REP-11 | هوية الاستكمال | P2 | header |
| REP-12 | التباين | P2 | CSS |
| REP-13 | فلاتر جديدة على بيانات قديمة | P0 | ReportsAndTools 310–358 |
| REP-14 | كاش جزئي قابل للتصدير | P0 | reload، NativeReportCache |
| REP-15 | استبعاد bonus scoped | P1 | repository 5220–5244؛ لا نوسع الصلاحية |
| REP-16 | صيغ متناقضة | P1 | exportTable / NativeReportExport |
| REP-17 | البرامج ترث قالب الحفظ | P1 | renderer |
| REP-18 | خطر قص الاسم لا حالة مثبتة | P2 | CSS وfitTable |
| REP-19 | منع سجل الغياب فقط | P1 | hasPreviewData |
| REP-20 | PNG أول 120 | P1 | NativeReportExport 155–185 |
| REP-21 | طالب واحد يعرض الثالث | P1 | leaders |
| REP-22 | جلب متسلسل غير مخصص | P1 | reload |
| REP-23 | ملف شاشة ضخم 5191 سطرًا | P2 | ReportsAndTools |
| REP-24 | سقف صامت رغم pagination | P1 | SupabaseApi.select 357–386؛ حدود 10k تفاصيل، 200k ملخص و50k طلاب |
| REP-25 | مجمد مرحلة في فترة فرعية | P1 | completedFor |
| GEM-01 | تصفير السرد العكسي | P0 | بيانات الإنتاج |
| GEM-02 | ترتيب نقاط مخفية | P1 | ordered وعمود قابل للإخفاء |
| GEM-03 | KPI خام vs خلايا يومية | P1 | build؛ لا أثر في عينة نوفمبر |
| GEM-04 | قصور التغطية | P1 | selftest موجود؛ تشغيل CI ومدى التغطية يحتاج إثبات |
| GEM-05 | حد كاش 3,800,000 محرف لا بايت | P2 | LocalCache.putBoundedReport |
| CT-01 | فشل table() يعيد empty/cache | P0 | repository 3699–3756 |
مسارات المصدر: source/app/src/main/java/com/mohammedsamir/halaqati/{ui/screens/ReportsAndTools.kt,ui/screens/ReportStudioControls.kt,data/HalaqatiRepository.kt,data/SupabaseApi.kt,data/LocalCache.kt,data/ReportEvidenceIndex.kt,data/ReportInputFingerprint.kt,plans/ReportScopeRules.kt,plans/HifzSpanRules.kt,documents/ReportHtmlRenderer.kt,documents/RecitationMatrix.kt,documents/NativeReportExport.kt,documents/VectorDocumentRenderer.kt,documents/HtmlDocumentPreview.kt,documents/DocumentExportManager.kt}; source/app/src/main/assets/documents/report.css؛ source/scripts/kotlin-selftest/RecitationMatrixSelfTest.kt. الخطوط والمواقع المرجعية من الأساس فقط.