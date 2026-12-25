# سجل المشكلات والأدلة
المصدر: قراءة Android عند commit المرجعي، مراجعة Gemini المستقلة، عينتا PDF ومراجعتان SELECT فقط. تتفق القراءتان على أسباب اختلاف roster والغياب، وتعيدان إنتاج رقم المصفوفة القديمة. لا ننشر عينات أو بيانات فردية أو الأرقام الخاصة بمؤسسة محددة في مستودع عام. لا نخلط إثبات عيب برمجي مع إثبات وقوعه بكل حالة.
| المشكلة | مستوى | دليل الكود/الملاحظة | العلاج | قبول |
|---|---|---|---|---|
| REP-01 | P0 | Repository status=active مقابل detail/absence by session؛ Matrix يدمج المشاركين | roster تاريخي موحد أو active حسب الطلب | T01 |
| REP-02/GEM-01 | P0 | RecitationMatrix.sardPages uses max(end)-min(start)+1؛ اتجاه عكسي وكسور | مقياسان وHifzSpanRules | T02–04,T17 |
| REP-03/GEM-03 | P0/P1 | KPI absences.size مقابل خلايا تستبعد التسميع | session-level، KPI يطابق التعريف | T05,T18 |
| REP-04 | P1 | تذييل منفرد وصفحة شبه فارغة | pagination measured | T11,T19 |
| REP-05 | P1 | الإجمالي فقط في أول مجموعة | كل مجموعة نفس الأعمدة الثابتة | T11 |
| REP-06 | P1 | rangeHtml ضيق وBidi | عزل واتجاه وتفاف | T10 |
| REP-07 | P1 | days من recitations/absence لا sessions | جلسات ذات صلة وحالات مستقلة | T05 |
| REP-08 | P1 | halaqaSection/Studio لا يعرضان الهدف والنسبة والجودة | قاموس أعمدة وقالب | T08,T12 |
| REP-09 | P1 | مساحة مهدرة/صفوف واسعة | كثافة وقياس | T10,T11 |
| REP-10/11/12 | P2 | غياب ترقيم وترويسة متكررة وتباين ضعيف | صفحة x/y + هوية + رموز | T11,T19 |
| REP-13 | P0 | ReportsAndTools remember للفلاتر دون reload؛ أثر LaunchedEffect | immutable request + epoch | T06 |
| REP-14 | P0 | NativeReportCache جزئي | حالات مصادر واكتمال | T07,T08 |
| REP-15 | P1 | scopedHalaqaIds non-null يستبعد bonus | attribution موثق أو غير منسوب | T14 |
| REP-16 | P1 | exportTable generic لعدة أنواع | typed document model | T13 |
| REP-17 | P1 | PDF برامج يعيد قوالب حفظ | catalogue program | T12 |
| REP-18 | P2 | report.css nowrap/clip وfit script؛ خطر لا قص مثبت بالعينة | wrap/min font | T10 |
| REP-19 | P1 | hasPreviewData detailRows only | حضور فقط/empty known | T05 |
| REP-20 | P1 | PNG take(120) | صور متعددة وكشف عدد الصفوف | T09,T13 |
| REP-21 | P2 | podium single -> 3 | rank 1 | T14 |
| REP-22 | P1 | تحميل متسلسل لكل المصادر | dependency graph | T15 |
| REP-23 | P2 | ReportsAndTools 5191 سطر عند المرجع | فصل الشاشة والتنسيق | T16 |
| REP-24 | P1 | SupabaseApi.select يدعم offset لكن سقوف 10k/50k/200k بلا حالة truncation | كشف السقف واتساق المصادر | T09 |
| REP-25 | P1 | completedFor frozen positive دون تقييد الفترة | فترة فعالة مطابقة | T04 |
| GEM-02 | P1 | ترتيب بالنقاط وعمود قد يخفى | معيار ظاهر دائمًا | T14 |
| GEM-04 | P1 | اختبارات CI الحالية ليست كافية؛ وجود RecitationMatrixSelfTest لا يثبت تشغيل كل حالات regression | مصفوفة CI | T19,T20 |
| GEM-05 | P2 | LocalCache.putBoundedReport json.length>3_800_000 (محارف، ليس بايت) يعود بصمت | نتيجة cache write واضحة | T07 |
| CT-01 | P0 | Repository.table L3699–3756 fallback cached/empty في بعض الإخفاقات | typed source result | T07 |
## نقاط لا نبالغ في حسمها
- فروق المجموع بين PDF قابلة للتفكيك جبريا ولكن فرق السرد لا يساوي وحده خسارة السرد العكسي؛ raw vs span vs frozen والتقريب. العيب ثابت، صحة جميع spans لا تزال تحتاج oracle مصحف.
- لا تداخل غياب وتسميع في العينة المدققة، لكن اختبار التداخل إلزامي. بعض الطلاب غير النشطين لهم أدلة تاريخية، ولا يجوز اختراع تواريخ عضوية عند غيابها.
- النجاح السابق لبناء 2.91.40 run 47641514888 لا يساوي نجاح المحرك الجديد. لا قياسات أداء ميدانية حديثة.
## مصادر الكود
Android base source/app/src/main/java/com/mohammedsamir/halaqati/: data/HalaqatiRepository.kt (3699–3756, 5063–5545)، data/SupabaseApi.kt (357–383)، data/LocalCache.kt (222)، data/ReportEvidenceIndex.kt، data/ReportInputFingerprint.kt، plans/HifzSpanRules.kt، plans/PlanRangeRebaseRules.kt، plans/ReportScopeRules.kt، ui/screens/ReportsAndTools.kt (161–669)، ui/screens/NativeReportExport.kt، ui/screens/ReportStudioControls.kt، documents/RecitationMatrix.kt، documents/ReportHtmlRenderer.kt، documents/VectorDocumentRenderer.kt، documents/HtmlDocumentPreview.kt، documents/DocumentExportManager.kt. CSS source/app/src/main/assets/documents/report.css. Android writer source/app/src/main/java/android/print/HalaqatiWebViewPdfWriter.java. Existing tests source/scripts/kotlin-selftest/RecitationMatrixSelfTest.kt, source/scripts/rc20-report-layout-visual-check.py, source/scripts/v29136-report-contract-check.py.
Web candidates at separately verified tree: web-src/src/features/native/reports.js, features/reports/{lazy,runtime,vector-pdf-runtime}.js, styles/native-reports.css, scripts/reports-v2404.test.mjs, reports-photo-xss.test.mjs. Re-read implementation before porting; no claim of full audit web.
