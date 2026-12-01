# Phase 1 — independent review and decision ledger

Status: GEMINI RECEIVED / RECONCILED / PROPOSED ONLY. Awaiting explicit implementation approval. Original main 0840bc8; latest published v2.91.23 6cf326ef90b6d411337debd4c76c43dccb77a030. No code/DB/build changes. Primary: [consolidated phase 1](phase-01-performance-stability.md).

## مقارنة البنود الأصلية — الإصدار المرجعي الجديد
| البند | Gemini (main القديم) | الحكم المدمج | أدلة الإصدار المنشور (ملف:أسطر) | التعديل المقترح ومعيار القبول |
|---|---|---|---|---|
| P01 | CONFIRMED | ACCEPT (refined) | R:1046–1054,1158–1163,1202–1207,6888–6973; AppGraph:108–111 | تمييز remote success/fallback وno-op/throttle/failure؛ لا يكفي Boolean أو نجاح flush بدون throw. اختبر أخطاء 500/timeout، offline، blocked، partial، retry 5min/30min؛ lastPull فقط لسحب حقيقي وlastPush لرفع مؤكد، لا محو أخطاء قائمة. markPulled للطلاب لا يمثل السحب الشامل. |
| P02 | CONFIRMED | ACCEPT | AppViewModel:289–309; Coordinator:63–82; R:6849–6856 | مسار يدوي واحد وتوحيد single-flight مع التلقائي؛ الحفاظ على pushLock وWorkManager. عدّ flush عند الضغط المتكرر. |
| P03 | CONFIRMED | ACCEPT | AppViewModel:289–329 | دمج P02؛ مصدر حالة واحد وحماية من النتائج القديمة، لا إطفاء syncing أو مسح الخطأ بسبب قراءة metadata. اختبر المزامنة البطيئة. |
| P04 | CONFIRMED | ACCEPT (refined) | Core:237–268 | المفتاح الآن IDs + halaqaFilter، لكنه لا يتضمن تغيير التسميع نفسه. تحديث المؤشرات حسب scope/event مع coalescing، لا كل الطلاب لكل نقرة؛ اختبار ثبات IDs وتغير الإنجاز. |
| P05 | CONFIRMED | NEEDS TEST (high) | R:5863–5890,6161+,6175–6202; Core:2395–2409 | read-modify-write غير ذري؛ اختبار متزامن قبل الإصلاح. قفل محلي ضيق لكل مسار قراءة/دمج/حذف/كتابة وتحقق من ترتيب remote snapshot/local pending؛ القفل وحده لا يمنع stale overwrite. دمج W05؛ لا ادعاء فقد دائم. |
| P06 | CONFIRMED | ACCEPT (refined) | Core:1515–1533 | تحميل أولي واحد؛ افصل حدث فتح جلسة اليوم one-shot عن تغير epoch أو الأرشيف حتى لا يعاد فتحها بعد خروج المستخدم. اختبار العودة والأرشيف. |
| P07 | CONFIRMED | ACCEPT | Core:237–238,4127–4130 | توحيد التحميل في الطلاب والخطط دون إسقاط تغير epoch أثناء العمل، واختبار صفر وغير صفر. |
| P08 | CONFIRMED | ACCEPT (refined) | Core:4068–4085; R:2113–2124 | إعادة استعمال مدخلات حديثة حقًا بعد P01؛ لا تمرر true لمجرد isSuccess على fallback. preserve rolled monthly plans, phase data, scopes. عد الطلبات. |
| P09 | PARTIAL | DEFER / MEASURE | Core:4068–4090; SupabaseApi:28–37 | أزل التكرار ثم قس البارد والدافئ؛ لا parallel fan-out قبل إثبات فائدته. |
| P10 | CONFIRMED | ACCEPT | Core:2333–2347,2384–2392,2493–2499; R:1728–1824 | دمج N2 (مكرر)؛ مشاركة snapshot دون إسقاط حدود 1000/1200/1500 أو blocked، فصل الخطط من roster، local-first. العد النظري أربعة queue reads/دورة، 12–16 مشروط، لا قياس Room/شبكة. |
| P11 | PARTIAL | DEFER / MEASURE | R:2095+,2113–2118 | لا تجاوز eligibility أو cache scope/invalidations لتوفير قراءة غير مقاسة. قياس بعد إزالة التكرار. |
| P12 | CONFIRMED | ACCEPT (measure first) | HalaqatiApp:301–304; Dashboard:44–55,151–152,224–249; R:3620–3633 | تداخل warmup/compute ممكن؛ نسق in-flight حسب owner/scope/date/generation، لا تأخير 1500ms اعتباطي ولا قفل شبكة؛ قس الاستدعاءات قبل/بعد. |
| P13 | CONFIRMED | ACCEPT | Dashboard:224–249; R:2113–2139 | انشر cached basic state قبل حساب الخطط؛ المؤشرات التي لم تحسب تظهر unavailable/loading لا صفرًا مضللًا؛ اختبار cache جزئي وشبكة بطيئة. |
| P14 | CONFIRMED | ACCEPT (refined) | Dashboard:36–40,62–110,302–304; R:175–182 | تجميع المؤشرات الثانوية فقط، وتوحيد قراءة حضور اليوم (N5a)، لا تأخير durable save أو immediate roster. لا تثبيت 350ms بلا قياس؛ اختبار 40 طالب. |
| P15 | PARTIAL | DEFER | R:182,3620–3633 | لا دليل OOM؛ افحص حجم cache والـTTL أولًا، لا تنظيف opportunistic لمجرد لمس الملف. |
| P16 | CONFIRMED | ALREADY FIXED (old path replaced) | GuardianHomeViewModel:19–28,43–50,54–76,80–97 | childrenJob gate وoverviewJob.cancel والتحقق من student/activity موجودة. استبعد patch القديم؛ اختبر rapid refresh/select/account change فقط؛ W09/W11 مستقلان. |
| P17 | CONFIRMED | ACCEPT (measurement gate) | source/settings.gradle.kts:9; source/benchmark/build.gradle.kts:1–30 | include :app و:offline-db لا :benchmark. تفعيل opt-in بعد التحقق من plugin/build type؛ لا تعديل :offline-db أو workflow العادي. Baseline قبل أي إصلاح أداء. |
| P18 | CONFIRMED | ACCEPT (refined) | JourneyBenchmarks:21–27,52–68 | fail explicitly للرحلات المطلوبة حسب role؛ أصلح reports route بدل pressMenu، افصل baseline profile حسب الدور كي لا يفشل عمدًا بسبب صفحات غير مصرح بها. حافظ على StartupBenchmark المحايد. |
| P19 | CONFIRMED | ACCEPT (diagnostic) | SupabaseApi:60–76 | decoded UTF-8 response bytes لا wire bytes؛ لا تعتمد 40–50% تخمينًا؛ اختبر العربي/ASCII وطلبات الفشل separately. دمج N5b parse once منخفض المخاطر. |

### الإضافات N1–N5: ما يقبل وما يدمج أو يؤجل
| Gemini ID | الحكم المدمج | دليل v2.91.23 | القرار والحدود |
|---|---|---|---|
| N1 | PARTIAL ACCEPT / MERGE P01+P08 | R:6909–6944,6963–6969,6839,6995–6998 | قبول إعادة جلب students/plans في planSnapshots مع force وlastPushAt الذي يكتب من pull، لكن lastPushAt ليس جديدًا بالكامل (P01) وflushQueue يرمي بعض الأخطاء ويواصل/يحجب بعضها؛ لا اعتبار return count دليل نجاح كامل. رفض دمج projections الحلقات والإشراف بالجملة: queries مختلفة وcache key query.hashCode (R:2912–2950). اختبار كل مستدعٍ وoffline قبل إزالة أي warmup. |
| N2 | DUPLICATE P10 (+ P06/P07 pattern) | Core:2333–2347,2384–2392,2493–2499 | التقرير الأصلي P10 صرّح بـ initial/with plans/remote refresh؛ Gemini أوضح رابع استدعاء عند epoch>0. لا مهمة جديدة. الرقم 12–16 نظري ومشروط، لا قياس ولا كل القراءة من Room بالضرورة. |
| N3 | ACCEPT NEW | Core:2379–2381 | catch Exception يلتقط CancellationException؛ أعد رمي الإلغاء وافحص runCatching الداخلية حتى لا تنشر stale results أو خطأ وهميًا. اختبار cancel وتبديل الجلسة قبل إكمال I/O. |
| N4 | ACCEPT NEW (refined) | Dashboard:44–55,118–140,208–220 | refresh يطلق jobs بلا latest guard؛ قبول single-flight/latest generation مع owner guard، إلغاء منظم، منع bind/cache load القديم من الكتابة. لا تكتف بإلغاء job مع blocking I/O/runCatching. 8 requests حد نظري لا قياس. |
| N5a | ACCEPT / MERGE P14 | Dashboard:91,100,302–304 | قراءة attendance مرتين في دورة refreshLocalAttendanceSignals؛ reuse snapshot واحدة مع نفس نطاق اليوم والحالات. تفصيل جديد تحت P14 لا مشروع مستقل. |
| N5b | PARTIAL / MERGE P19 | SupabaseApi:64–76 | JSONObject ثلاث مرات عند خطأ؛ parse مرة واحدة مع نفس fallbacks. عدم disconnect ليس دليل leak لأن stream يغلق؛ تحقق lifecycle/keep-alive في اختبار قبل أي تغيير disconnect/finally، لا تعطيل إعادة استخدام الاتصال لمجرد غياب finally. |

### تصحيح أخطاء التقرير المستقل
- N2 هو تكرار roster المذكور أصلاً في P10؛ N4 هو سباق Dashboard وليس roster. بعض إحالات Gemini تخلط N2/N4 وN3. نعتمد عناوين البنود ومواقعها لا الإحالات الخاطئة.
- لا ادعاء بـ5 أعطال مستقلة جديدة: N1 تحسين/توسيع P01/P08؛ N2 مكرر؛ N3 وN4 جديدان يستحقان إصلاحًا؛ N5 مكونان فرعيان يدمجان في P14/P19. 
- P16 القديم استُبدل في release؛ لا تنقل patch refreshJob إلى ViewModel الجديد. اختبارات الانحدار تبقى.
- تأجيل P09/P11/P15 متفق عليه. لا ادعاء أن الأثر ضئيل أو كبير قبل القياس.
- رفض استخدام استعلام واحد للحلقات/الإشراف بلا إثبات تطابق شروطه وأعمدته وكاش المستدعين؛ لا تغيير keep-alive لمجرد عدم disconnect؛ لا fixed delay 350 أو 1500ms كحل إلزامي.
- Gemini قال 10 ملفات، لكن جدول الملفات يحوي أكثر من 10 عند عد الملفات منفردة؛ لا نعتمد العدد سقفًا أو مبررًا للتعديل.



Implementation order, test gates and limitations: see consolidated primary report. Original review process preserved in Git history. Gemini supplied HTML in chat; original attachment retained there; decisions use its original IDs. No acceptance implies user approval to implement.
