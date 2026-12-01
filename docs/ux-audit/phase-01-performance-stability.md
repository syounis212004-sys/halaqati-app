# Halaqati Android — Phase 1: Performance & Stability
## ملف إحاطة ومراجعة فنية مستقلة للذكاء الاصطناعي

## قرار المراجعة المدمج — 2026-12-01 (ChatGPT + Gemini)

**هذا القسم هو خطة المرحلة الأولى المنقحة المقترحة؛ يتقدم على الأحكام الأولية أدناه. لا توجد موافقة تنفيذ أو تغييرات production.** تقرير Gemini المرفق راجع main عند 0840bc871dba43f18b51087ff6302c7593b9ae1d وأعلن 16/19 confirmed و3 partial وN1–N5. أُعيدت المطابقة المستهدفة على latest release v2.91.23 عند 6cf326ef90b6d411337debd4c76c43dccb77a030، وهو متقدم عن main بـ149 commit بحسب مقارنة سابقة، وأُعيد تأكيد latest release في هذه الجولة. لا يُستدل من ذلك على تطابق APK byte-for-byte. [مصدر الإصدار](https://github.com/syounis212004-sys/halaqati-app/tree/6cf326ef90b6d411337debd4c76c43dccb77a030). [المراجعة الأصلية قبل التعديل](https://github.com/syounis212004-sys/halaqati-app/blob/cbb80a117ac97412f35598616cb1fc27376bbbac/docs/ux-audit/phase-01-performance-stability.md). [سجل القرارات](phase-01-review-ledger.md).

### منهج الحكم
مراجعة نص HTML المرفق كاملاً (P01–P19 وN1–N5) ومقارنته بالتقرير الأصلي وكود الإصدار المنشور. قُرئت Ponytail audit/review وPROJECT_MEMORY؛ Superpowers TDD/systematic debugging كما في المراجعة السابقة. Graphify CLI غير متاح في connector؛ metadata السابقة للإصدار لا تثبت تطابق graph مع source tree؛ يجب bootstrap/status/query في بيئة التنفيذ قبل أي patch. لا Gradle أو Android SDK أو قياس ميداني أو فحص Supabase live في هذه الجولة. الأرقام النظرية ليست مقاسات. القرارات أدناه مقترحات فنية لا موافقة مستخدم. الرموز R= data/HalaqatiRepository.kt؛ Core=ui/screens/CoreScreens.kt؛ Dashboard=ui/dashboard/DashboardViewModel.kt؛ Coordinator=data/ConnectivitySyncCoordinator.kt؛ باقي الملفات تحت source/app/src/main/java/com/mohammedsamir/halaqati/ إلا Gradle/benchmark.

### مقارنة البنود الأصلية — الإصدار المرجعي الجديد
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

### حزم التنفيذ المنقحة (Superpowers + Ponytail)
0. **بوابة المرجع والقياس قبل التغيير:** تأكيد intended branch على release الأحدث، لا دمج 149 commit عشوائيًا، تشغيل Graphify bootstrap/status/query (sync, cache, dashboard, roster). قراءة الاختبارات القائمة FullRefreshPolicyTest, SessionPendingMergeTest, LocalCacheTest, RequestStatsTest, DashboardRulesTest. تفعيل opt-in benchmark P17/P18 وإصلاح عداد UTF8 P19؛ قياس baseline بارد/دافئ، role-specific، 40 طالبًا، شبكة ضعيفة. إذا تعذر الجهاز، سجل limitation وعدادات استدعاء الاختبارات، ولا ادعاء تسريع. إصلاحات سلامة البيانات يمكن اختبارها بالتوازي دون انتظار قياس ميداني؛ لا تستبدل baseline بعد التعديلات.
1. **سلامة المزامنة** P01+N1 (جزء timestamps وremote outcome)، P02+P03؛ اختبارات no-op/partial/retry/fallback/owner and pending writes. لا تغير سياسة retry أو توقيت metadata بلا اختبار.
2. **اتساق الكاش** P05 + W05 من المرحلة الثانية؛ أعد إنتاج السباق والتراجع قبل تعديل التخزين. حافظ على atomic/durable outbox وRLS وaccount scope.
3. **إزالة التكرار** P06/P07/P10+N2+N3، ثم P04 وP08+N1 (fresh base inputs). احفظ one-shot open today، وأزل فقط القراءات المكررة ضمن العقد نفسها. لا إعادة كتابة CoreScreens/Repository بسبب حجم الملف.
4. **الرئيسية** P12/P13/P14+N4+N5a؛ local UI first، latest owner/job generation، reuse attendance، coalesce secondary signals. N5b parse once فقط مع P19 بعد اختبار error semantics. P16 regression فقط.
5. **قرار القياس** P09/P11/P15 معلقة حتى القياس؛ لا تعديل إذا لا عائد مثبت. إعادة الاختبارات، قياس before/after، Ponytail review وGraphify update/snapshot على فرع التنفيذ، تحقق من signing/build workflows المعتادة فقط بعد موافقة المستخدم.

### ملفات مرشحة وحدود التغيير
- Repository, AppGraph, AppViewModel, ConnectivitySyncCoordinator, CoreScreens, DashboardViewModel, HalaqatiApp, SupabaseApi, RequestStats, settings.gradle.kts وJourneyBenchmarks؛ benchmark build/root plugin config فقط إذا يلزم opt-in.
- GuardianHomeViewModel لا patch P16؛ regression فقط. LocalCache/OfflineQueue/OfflineDatabase فقط إذا فشل test وأثبت ضرورة تعديلها، دون schema changes غير مبررة. FullRefreshPolicy وStartupBenchmark يتركان إذا كانت القاعدة صحيحة. لا تغيير Mushaf، معادلات الخطط، RLS، SQL، توقيع أو نشر.
- اختبارات جديدة صغيرة إن لزم: remote fallback vs success، flush blocked/partial، repeated manual sync، concurrent roster save + remote refresh، undo، load count + one-shot، cancellation، reversed dashboard responses/account changes، UTF8. اختبارات phase 2 المذكورة تبقى منفصلة مع ربط W05/W15.
- حالة التوثيق: reviewed/proposed؛ لا production approval، لم يشغّل build أو migrations. نتائج التشغيل والقياس مطلوبة قبل إعلان النجاح.

---

## الأرشيف: التقرير الأولي الأصلي (main 0840bc8؛ محفوظ دون حذف)
الأحكام والخطة التالية تاريخية، والقسم المنقح أعلاه هو المرجع المقترح عند التنفيذ.

# Halaqati Android — Phase 1: Performance & Stability
## ملف إحاطة ومراجعة فنية مستقلة للذكاء الاصطناعي

- تاريخ التقرير: 2026-12-01
- نوع المهمة: مراجعة للقراءة فقط (Read-only audit)، وليست طلب تنفيذ.
- المستودع: https://github.com/syounis212004-sys/halaqati-app
- الفرع المرجعي: `main`
- Commit الذي فُحص: `0840bc871dba43f18b51087ff6302c7593b9ae1d`
- المصدر القابل للتعديل: `source/`، وليس أرشيفات Release ZIP التاريخية.
- لا توجد تعديلات منفذة نتيجة هذا التقرير.

## 0. تعليمات إلى نموذج الذكاء الاصطناعي المراجع

أريد رأيًا فنيًا مستقلاً في التقرير التالي. لا تفترض أن استنتاجات المراجع الأول صحيحة لمجرد ورودها هنا. اقرأ الكود الفعلي في المستودع، وابدأ بـ Graphify الموجود فيه، ثم تحقق من الدوال والمستدعين والاختبارات. افحص أحدث نسخة من `main` واذكر Commit الذي فحصته؛ إذا اختلف عن النسخة المرجعية، ميّز بين المشكلة القديمة والحالة الحالية.

المطلوب مراجعة الأداء والاستقرار فقط، دون تنفيذ أي تعديل أو إضافة ميزة أو تغيير قواعد العمل أو نشر إصدار أو تعديل Supabase. استخدم Ponytail Audit وPonytail Review لاختيار أصغر إصلاح كافٍ، وSuperpowers (systematic-debugging وwriting-plans) للتحقق والتخطيط. اقرأ تعليمات المهارات نفسها إن أمكن. إذا تعذر تشغيل مهارة أو الوصول إلى المستودع أو Graphify، صرّح بذلك، ولا تدّع تنفيذها.

لكل بند P01–P19 أعطني:
1. الحكم: CONFIRMED / PARTIALLY CONFIRMED / REJECTED / ALREADY FIXED / NEEDS RUNTIME MEASUREMENT / NOT VERIFIED.
2. الأدلة: اسم الملف، الدالة، الأسطر، والمستدعون ذوو الصلة، مع رابط GitHub مثبت إلى Commit إن أمكن.
3. سيناريو قابل لإعادة الإنتاج، وما إذا كان الخلل ثابتًا من الكود أم يحتاج تجربة.
4. الأثر على المستخدم، وعلى سلامة البيانات، واستهلاك الشبكة، والأداء.
5. أقل تعديل لازم، وما يجب المحافظة عليه، واختبار يثبت التصحيح.
6. ما إذا كان البند يتداخل مع بند آخر ويمكن دمجه معه.

اكتشف أيضًا أي خلل جوهري لم يذكره التقرير في نطاق هذه المرحلة، لكن لا تضف بنودًا عامة غير مسندة. لا تخترع نتائج Profiling أو أزمنة تحميل أو نسب تحسين. لا تعتبر كبر حجم ملف أو وجود عملية خلفية أو استخدام JSON أو Coroutine خللًا بحد ذاته. لا تعمم من وجود مسار محتمل إلى ادعاء حدوث انهيار أو فقدان بيانات في الإنتاج.

في النهاية أعطني: جدول الأحكام لجميع البنود، قائمة البنود الجديدة الموثقة، ترتيبًا نهائيًا للأولويات، الملفات التي تحتاج تعديلًا بالفعل، الملفات التي لا تحتاج تعديلًا، وخطة تنفيذ/اختبار بأقل نطاق ممكن. لا تعدّل أي ملف ولا تنشئ PR ولا تنشر Release. لا تعرض بيانات الطلاب أو الأسر أو مفاتيح الوصول.

## 1. شرح أساسي للمشروع

حلقاتي (Halaqati) تطبيق عربي لإدارة حلقات القرآن الكريم والبرامج التعليمية، يدعم واجهة RTL. النسخة المعنية هنا هي Android الأصلية؛ توجد نسخة Web مستقلة لكن لا تدخل في هذا التدقيق.

### الأدوار ومسارات الاستخدام

- المحفظ: حضور الطلاب، تسجيل التسميع والحفظ والسرد والتلاوة والتجويد، التقييم التربوي، متابعة الخطط والجلسات.
- المشرف: متابعة الحلقات والمحفظين والزيارات والنتائج والتقارير.
- مسؤول النظام: إدارة الحسابات والصلاحيات والأطر والحلقات والبرامج والبيانات.
- ولي الأمر: متابعة الأبناء وحضورهم وخططهم وتقدمهم وإنجازاتهم.
- المانح/المراقب: الاطلاع على المعلومات المسموح بها ومتابعة أثر الدعم.
- الطالب وأدوار محدودة أخرى: وفق سياسة الصلاحيات الموجودة.

سيناريو حمل مهم: محفظ يعمل مع نحو 40 طالبًا في جلسة يومية، ويسجل حالات الحضور والتسميع والتقييم بسرعة متتابعة، وقد ينقطع الإنترنت أو يضعف أثناء العمل. ينبغي ألا تضيع أي بيانات محلية أو تتغير حالة طالب نتيجة سباق عمليات أو تحديث قديم.

### التقنية والبنية الحالية

- Kotlin + Jetpack Compose، مع ViewModels وحالة واجهات وCoroutines/StateFlow.
- Room للتخزين المحلي، LocalCache وOfflineQueue (Outbox) مرتبطان بالحساب.
- Supabase عبر REST/PostgREST وRPC، مع RLS وصلاحيات الأدوار.
- `HalaqatiRepository.kt` طبقة مشتركة للقراءة والحفظ والكاش والحسابات.
- `ConnectivitySyncCoordinator.kt` ينسق المزامنة عند الاتصال، وWorkManager يوفر الاستمرارية الخلفية.
- محرك الخطط الذكية يشتق الواجبات والتقدم من التسميعات والمراحل والبيانات الأخرى.
- مصحف تفاعلي لتسجيل النطاقات والأخطاء؛ قواعده وحساباته لا تتغير ضمن إصلاحات الأداء العامة دون دليل.
- توجد عدادات `RequestStats` وسجل توقيت `PerfLog` وملفات Macrobenchmark وBaseline Profile.

مسار البيانات المبسط:

```text
Compose UI / Screen State / ViewModels
                  |
           HalaqatiRepository
            /               \
Room: LocalCache + Outbox    SupabaseApi / REST / RPC
            \               /
        ConnectivitySyncCoordinator + WorkManager
```

أهداف المرحلة الأولى: سرعة ظهور المحتوى، استجابة الحفظ والتفاعل، منع التعليق والعمل المكرر، اتساق المزامنة والكاش، تقليل استهلاك الشبكة والذاكرة، وإثبات النتائج بالاختبارات. لا تشمل إعادة تصميم واجهات أو إضافة ميزات أو تغيير قواعد الحفظ أو إزالة صلاحيات.

## 2. مصادر المعرفة والمهارات وحدود المراجعة السابقة

- `AGENTS.md`: تعليمات المشروع، Graphify أولًا، الحفاظ على RTL وعقود البيانات والأمان وعدم تغيير الإنتاج أثناء المراجعة.
- `docs/PROJECT_MEMORY.md`: القرارات والقيود والمشكلات المعروفة.
- `.codex/skills/graphify/SKILL.md`: تعليمات Graphify.
- `.claude/skills/ponytail/SKILL.md`, `.claude/skills/ponytail-audit/SKILL.md`, `.claude/skills/ponytail-review/SKILL.md`: تعليمات التبسيط والتدقيق والمراجعة.
- Superpowers: https://github.com/obra/superpowers — قرئت تعليمات `skills/writing-plans/SKILL.md` من المصدر، ولم تنفذ خطة على المستودع.
- `graphify-out/coverage.json`: 6,728 عقدة، 18,184 علاقة، 734 ملفًا، Graphify 0.9.121، وشجرة المصدر `98faee54d62393e535dfb01776fb14cbb959d2bb` مطابقة للشجرة المفحوصة. هناك 21 ملفًا بتغطية AST جزئية بحسب التقرير.
- `graphify-out/graph.json`: نحو 10.96 MB؛ تعذر استرجاعه كاملًا عبر الاتصال السابق. لم يُشغّل Graphify CLI في التدقيق السابق. فُحصت بيانات التغطية والمصدر مباشرة، بما في ذلك الملفات المركزية الكبيرة والمسارات المعنية، وليس كل الملفات المفهرسة.
- لم تُشغّل اختبارات Android أو Profiling، ولم تُقَس قاعدة Supabase الحية. لا يوجد إثبات ميداني لحدوث ANR أو OOM أو فقدان دائم للبيانات أو ارتفاع Recomposition أو ضعف فهارس SQL.

عند توفر البيئة المحلية، اتبع `AGENTS.md` لتشغيل Graphify bootstrap/status ثم `graphify query` و`graphify path` و`graphify explain` قبل قراءة المصدر. لا تعِد بناء الرسم بلا ضرورة، ولا ترفع أي تغيير أثناء التدقيق. راجع أحدث شجرة مصدر لا أرشيفًا قديمًا.

## 3. قائمة النتائج الأولية (19 بندًا)

جميع مسارات Kotlin المختصرة في هذا القسم تسبقها:
`source/app/src/main/java/com/mohammedsamir/halaqati/`

رابط أساس المصدر المثبت:
https://github.com/syounis212004-sys/halaqati-app/tree/0840bc871dba43f18b51087ff6302c7593b9ae1d/source/app/src/main/java/com/mohammedsamir/halaqati

التصنيفات أدناه أحكام التدقيق الأول وليست أحكام المراجع المستقل.

### P01 — نجاح زائف للمزامنة الشاملة (Full refresh)

**الحكم الأولي:** خلل ثابت من مسار المصدر؛ أولوية حرجة.
**الملفات:** `data/HalaqatiRepository.kt` L990–998 (`refreshStudents`)، L1102–1110 (`refreshSessions`)، L1146–1154 (`refreshPlans`)، L6563–6573 وL6624–6634 (`fullRefreshNow`)، `data/FullRefreshPolicy.kt` L16–35، `data/AppGraph.kt` L103–109.
**الدليل:** دوال القراءة تعيد الكاش عند فشل الشبكة (`getOrElse { return stale }` أو local fallback). لكن `fullRefreshNow` يسجل `results[step] = runCatching(block).isSuccess` ثم يستخدم نجاح خطوات الطلاب والجلسات والخطط لتحديث وقت المزامنة. الانتهاء بلا استثناء لا يثبت نجاح القراءة البعيدة. العامل FullSyncWorker يعيد Result.success إذا لم يرم الاستدعاء استثناء.
**السيناريو:** اتصال ظاهر على الجهاز لكن طلب الخادم يفشل، وتعود القراءات بقيم مخزنة؛ قد يسجل اكتمال السحب رغم عدم تحديث البيانات.
**الأثر:** بيانات قديمة، تأخير إعادة المحاولة، حالة مزامنة مضللة.
**أقل تعديل:** تمييز نتيجة القراءة البعيدة الحقيقية عن fallback في مسار المزامنة فقط؛ إبقاء الكاش متاحًا للشاشات. تحقق من سياسة إعادة المحاولة الفعلية وتواريخ lastPull/lastPush.
**الاختبار:** محاكاة خطأ اتصال/HTTP لكل خطوة حرجة؛ لا نجاح زائف، لا حذف للكاش، وتوقيت إعادة محاولة صحيح. راجع `FullRefreshPolicyTest.kt` واختبر تكامل المستودع لا المنطق المجرد فقط.

### P02 — ازدواج مسار المزامنة اليدوية

**الحكم الأولي:** استدعاءان مثبتان؛ أولوية عالية.
**الملفات:** `ui/AppViewModel.kt` L289–309، `data/ConnectivitySyncCoordinator.kt` L63–82، `data/AppGraph.kt` L50، `data/HalaqatiRepository.kt` L6510–6518.
**الدليل:** `sync()` تستدعي `requestImmediateSync()` ثم تنشئ Coroutine تستدعي `repo.syncNow()` مباشرة. المنسق نفسه يملك callback يستدعي `repo.syncNow()`؛ pushLock ينظم المسارات بالتتابع، ولا يعني ذلك بالضرورة تكرار رفع السجل نفسه.
**السيناريو:** ضغطة مزامنة واحدة أثناء الاتصال قد تبدأ جولتي فحص للطابور.
**الأثر:** عمل محلي زائد وانتظار على القفل وتغير حالة المزامنة.
**أقل تعديل:** مسار واحد مشترك للمزامنة اليدوية مع نتيجة حقيقية وحالة تنفيذ قابلة للمتابعة؛ المحافظة على WorkManager وOutbox وأمان الإرسال.
**الاختبار:** ضغطة واحدة وضغطات متكررة بالتزامن مع مزامنة تلقائية، عدّ جولات flush وتحقق من عدم فقدان أو تكرار العمليات.

### P03 — مؤشر المزامنة ينتهي قبل العمل الفعلي

**الحكم الأولي:** سباق حالة ممكن من المصدر؛ أولوية عالية.
**الملف:** `ui/AppViewModel.kt` L39–74 وL289–329.
**الدليل:** `sync()` تضبط `syncing = true`، لكن `refreshSync()` تطلق Coroutine جديدة وتضع `syncing = false` دائمًا. تستدعى من مراقبي الاتصال والتغييرات المحلية والمزامنة ودوريًا. يمكن أن تنشر قراءة حالة قديمة أو تنهي المؤشر قبل انتهاء العمل.
**أقل تعديل:** مصدر واحد لحالة التنفيذ الفعلي، مع عدم محو حالة التنفيذ أو الخطأ بنتيجة قراءة قديمة؛ ينسق مع P02.
**الاختبار:** مزامنة بطيئة، ثم تغير localMutationEpoch/online أثناءها؛ يبقى المؤشر صحيحًا حتى تنتهي العملية ويعكس فشلها إن حدث.

### P04 — بيانات تقدم الطلاب قد لا تتحدث بعد التسميع

**الحكم الأولي:** آلية إعادة التحميل غير كافية مثبتة؛ الأثر النهائي يحتاج اختبار المسار الكامل.
**الملف:** `ui/screens/CoreScreens.kt`، `StudentsScreen` L205–239.
**الدليل:** تحميل `planSnapshots` و`reportSummary` مربوط بـ `LaunchedEffect(rows.map { it.id }.joinToString("|"))`. تغيير التسميع أو الإنجاز لا يغير معرفات الطلاب. إعادة تحميل قائمة الطلاب عند syncEpoch لا تضمن إعادة تشغيل هذا الأثر.
**أقل تعديل:** ربط تحديث المؤشرات بإشارات التغييرات ذات الصلة الموجودة مثل localMutationEpoch/حدث السحب، دون تحميل جميع القوائم عند كل عملية.
**الاختبار:** تغيير تسميع لطالب مع ثبات القائمة، محليًا ومن جهاز آخر؛ تحقق من تحديث المؤشرات دون تغيير المعادلات أو إحداث عاصفة تحديثات. لا تفترض أن هذا سبب جميع نسب الإنجاز الخاطئة سابقًا.

### P05 — تعارض read-modify-write في كاش الجلسة

**الحكم الأولي:** مسار سباق مثبت؛ حدوث اختفاء السجل في الواجهة أو فقدان دائم يحتاج اختبارًا. أولوية مرتفعة بسبب سلامة البيانات.
**الملفات:** `data/HalaqatiRepository.kt` L3988–4012 (`queued`)، L5612–5631 (`upsertSessionScopedCache`)، L5838–5889 (`warmRecentSessionDetails`/`refreshSessionDetails`)، L5900–5927 (`saveAttendanceLocalFirst`)، `ui/screens/CoreScreens.kt` L2257–2271، `data/LocalCache.kt` L8–18.
**الدليل:** قراءة JSON ثم دمجه ثم كتابة المصفوفة ليست معاملة ذرية في الدالة. عمليتا حفظ قد تقرآن النسخة نفسها ثم تستبدل إحداهما الأخرى. التحديث البعيد يكتب الكاش نفسه. Outbox يخفف الخطر ولا يثبت فقدانًا دائمًا.
**أقل تعديل:** اختبار التداخل، ثم حماية read-modify-write والدمج مع العمليات المحلية بمسار/معاملة محلية مناسبة؛ لا قفل شامل للشبكة أو المستودع.
**الاختبار:** حفظ A وB بالتوازي مع تحديث بعيد، ثم flush وإعادة فتح الجلسة وإعادة تشغيل التطبيق. يجب الحفاظ على السجلين وآخر تعديل لكل سجل.

### P06 — تكرار تحميل شاشة الجلسات عند فتحها

**الحكم الأولي:** تكرار الاستدعاء مثبت؛ عدد طلبات الشبكة والأثر الزمني غير مقاسين.
**الملف:** `ui/screens/CoreScreens.kt`، `SessionsScreen` L1343–1368 وL1424–1429.
**الدليل:** `LaunchedEffect(syncEpoch)` و`LaunchedEffect(showArchived)` و`LaunchedEffect(openTodayOnLaunch)`، والأخيران يستدعيان reload عند الدخول؛ الأول أيضًا إذا كان epoch>0. كل reload يقرأ الجلسات والطلاب والحلقات والعضويات.
**أقل تعديل:** تحميل أولي واحد وتحديثات لاحقة واضحة للأرشيف والمزامنة؛ المحافظة على فتح جلسة اليوم تلقائيًا.
**الاختبار:** عدّ عمليات reload عند دخول شاشة الجلسات بعد مزامنة سابقة، وتبديل الأرشيف وفتح جلسة اليوم.

### P07 — تكرار تحميل الطلاب والخطط

**الحكم الأولي:** تكرار الاستدعاء مثبت.
**الملف:** `ui/screens/CoreScreens.kt`، `StudentsScreen` L138–174 وL205–207، `PlansScreen` L4278–4334 وL4337–4340.
**الدليل:** كلا الشاشتين تستخدمان `LaunchedEffect(Unit)` لتحميل أولي و`LaunchedEffect(syncEpoch)` يعيد التحميل عندما epoch>0؛ عند دخول الشاشة بعد مزامنة قديمة يعمل المساران.
**أقل تعديل:** توحيد تحميل أولي وتحديثات جديدة مع منع نشر نتائج قديمة؛ لا تفقد تحديثًا حدث أثناء التحميل.
**الاختبار:** دخول الشاشة مع epoch صفر وغير صفر، وتغيره أثناء العمل؛ عدّ الاستدعاءات وتحقق من أحدث حالة. يفضل دمج الحل مع P06 إن أمكن دون تعقيد.

### P08 — تكرار جلب مدخلات الخطط عند التحديث الإجباري

**الحكم الأولي:** استدعاءات القراءة المتكررة مثبتة للحساب الذي يملك canManage عند الاتصال؛ أثر الشبكة يحتاج عدًّا.
**الملفات:** `ui/screens/CoreScreens.kt` L4278–4322؛ `data/HalaqatiRepository.kt` L2052–2084؛ `ui/dashboard/DashboardViewModel.kt` L126–151.
**الدليل:** `planSnapshots(forceRefresh=true)` تجلب students وplans، ثم شاشة الخطط تستدعي `plans(forceRefresh=true)` و`students(forceRefresh=true)` مرة أخرى. يوجد أصلًا معامل `baseInputsFresh` مستخدم في الرئيسية.
**أقل تعديل:** إعادة استخدام المدخلات المحدثة بعد نجاحها الحقيقي، ومنع جلبها مرة أخرى. راعِ P01، والمراحل، وتجديد الخطط الشهرية، والبيانات المحلية غير المرسلة.
**الاختبار:** عدّ طلبات الطلاب والخطط عند تحديث إجباري؛ لا تكرار غير لازم، والنتائج والصلاحيات نفسها.

### P09 — تحميل متسلسل لمصادر مستقلة قبل إظهار البيانات

**الحكم الأولي:** التسلسل مثبت؛ مقدار البطء والحاجة للتوازي يجب قياسهما.
**الملفات:** `ui/screens/CoreScreens.kt` L138–159، L1343–1360، L4278–4322؛ `data/SupabaseApi.kt` L28–37.
**الدليل:** الطلاب/الجلسات والحلقات والفئات والعضويات تقرأ بالتتابع، وقد تنتظر الشبكة قبل نشر الحالة. API لديه connect timeout 12s وread timeout 20s. هذه ليست أزمنة تحميل مقاسة أو حدًا كليًا مضمونًا.
**أقل تعديل:** عرض المتاح محليًا أولًا، وتوازٍ محدود فقط للقراءات المستقلة إذا أثبت القياس فائدته؛ لا زيادة عشوائية للطلبات أو المهلات.
**الاختبار:** مقارنة زمن ظهور البيانات وعدد الطلبات والبايتات على شبكة ضعيفة، كاش بارد ودافئ، ومراقبة اتساق النتائج.

### P10 — قراءات متعددة للطابور داخل تحميل تفاصيل الجلسة

**الحكم الأولي:** تكرار محلي مثبت؛ أثر الأداء يحتاج قياسًا.
**الملفات:** `ui/screens/CoreScreens.kt` L2197–2243 وL2355–2361؛ `data/HalaqatiRepository.kt` L1672–1698 وL1701–1727 وL1730–1777.
**الدليل:** `loadRosterLocal()` يقرأ `queueSnapshot(1000)`، ثم دوال attendance/notes/recitations تقرأ الطابور مرة أخرى كل واحدة بحدود 1200/1200/1500 على الترتيب. أربع قراءات في الاستدعاء الواحد قبل أي قراءات أخرى محتملة. عند فتح الجلسة يوجد تحميل دون الخطط ثم معها ثم بعد التحديث البعيد.
**أقل تعديل:** مشاركة لقطة طابور ملائمة ضمن دورة واحدة، أو قراءة موجهة للجلسة إن ثبتت الحاجة؛ فصل قراءة الخطط عن إعادة قراءة بيانات الجلسة. لا توحد الحدود بطريقة تسقط عمليات معلقة أو blocked/conflict.
**الاختبار:** جلسة 40 طالبًا وطابور كبير يتجاوز الحدود، اتصال مقطوع، عدّ قراءات Room والتحقق من كل البيانات وحالات الطابور.

### P11 — مسار كاش الخطط يقرأ أهلية الحلقات قبل فحص الذاكرة

**الحكم الأولي:** قراءة إضافية مثبتة، أثرها وحاجة التعديل مشروطان.
**الملف:** `data/HalaqatiRepository.kt` L155–163 وL2039–2066.
**الدليل:** `planSnapshotsImpl()` تستدعي `smartPlanIneligibleHalaqaIds()` (تقرأ جدول الحلقات) قبل `planMemoryValid(today)`؛ قد تستدعي Room/JSON أو الشبكة حسب صلاحية الكاش. نتيجة الخطط مخزنة 60 ثانية أثناء الاتصال، وأطول دون اتصال.
**أقل تعديل:** اربط صلاحية كاش الخطط بصلاحية معلومات الأهلية وتجنب القراءة غير اللازمة فقط؛ لا تنقل شرط الأهلية أو تحذفه دون إثبات صحة قواعد البرامج.
**الاختبار:** استدعاء متكرر مع كاش صالح ثم تغيير أهلية حلقة؛ عدّ القراءات وتحقق من تطبيق القواعد نفسها.

### P12 — تداخل تسخين البيانات مع حسابات الرئيسية

**الحكم الأولي:** مسارات متداخلة مثبتة، تكرار التنفيذ الفعلي يحتاج تتبعًا.
**الملفات:** `ui/HalaqatiApp.kt` L301–314؛ `ui/dashboard/DashboardViewModel.kt` L43–55، L117–154، L223–249؛ `data/HalaqatiRepository.kt` L2052–2084 وL3512–3525.
**الدليل:** MainShell ينفذ warm.planSnapshots وwarm.monthSummary عند الدخول وعند syncEpoch، بينما DashboardViewModel يقرأ ويحسب الخطط ثم يجلب تحديثًا. الكاش وحده لا يضمن مشاركة حساب جارٍ قبل تخزين النتيجة.
**أقل تعديل:** مشاركة العمل الجاري للطلب نفسه أو جدولة التسخين بعد المسار المهم، مع احترام الحساب والتاريخ وخيار forceRefresh والإلغاء. لا تلغِ warm-up كاملًا دون قياس.
**الاختبار:** بدء تطبيق بارد/دافئ مع تتبع PerfLog؛ تحقق من عدد الحسابات والنتائج بعد تحديثات الحساب والبيانات.

### P13 — التحميل المحلي للرئيسية ليس محليًا بالضرورة

**الحكم الأولي:** مسار مثبت يمكن أن ينتظر الشبكة قبل نشر الحالة.
**الملفات:** `ui/dashboard/DashboardViewModel.kt` L223–249؛ `data/HalaqatiRepository.kt` L2039–2084 وL2337–2377.
**الدليل:** `loadCached` تقرأ البيانات المحلية، ثم تنتظر `planSnapshots(forceRefresh=false)` قبل نشر `loaded=true`. الدالة يمكن أن تحدث بيانات التسميعات الحديثة من الشبكة أو تقرأ جداول غير مخزنة. forceRefresh=false لا يعني offline-only.
**أقل تعديل:** نشر الحالة الأساسية المحلية أولًا ثم استكمال مؤشرات الخطط، مع تمييز الحالات غير المتاحة عن الصفر وعدم تقديم معلومات مضللة.
**الاختبار:** وجود كاش مع خادم بطيء/غير مستجيب؛ قياس time-to-first-useful-content والتأكد من سلامة المؤشرات بعد اكتمال التحديث.

### P14 — localMutationEpoch يعيد حسابات ثانوية بصورة متكررة

**الحكم الأولي:** إشارات متكررة مثبتة؛ تكلفة التنفيذ والتأثير يحتاجان القياس.
**الملفات:** `data/HalaqatiRepository.kt` L168–171، L3988–4012، L6464–6474؛ `ui/dashboard/DashboardViewModel.kt` L35–40 وL61–110.
**الدليل:** epoch يتغير عند إضافة عمليات محلية ومعالجة كل عملية من الطابور وغيرها، ويؤدي إلى قراءة مؤشرات الحضور والخطط في الرئيسية. collectLatest يلغي coroutine السابقة لكنه لا يوقف بالضرورة كل العمل المتزامن الذي بدأ.
**أقل تعديل:** تجميع تحديثات المؤشرات الثانوية ذات الصلة، مع إبقاء الحفظ الدائم وتحديث حالة الطالب فوريين. تحقق من ترتيب الإشارة والكتابة في الكاش.
**الاختبار:** رصد 40 طالبًا متتابعين، عدّ الحسابات والقراءات، تحقق من وصول المؤشر النهائي الصحيح وعدم فقدان أي سجل.

### P15 — كاش التقارير لا يحذف المفاتيح المنتهية تلقائيًا

**الحكم الأولي:** نمو ممكن مثبت من البنية؛ لا يوجد إثبات OOM أو memory leak في الإنتاج. أولوية منخفضة نسبيًا.
**الملف:** `data/HalaqatiRepository.kt` L173–175 وL3512–3525.
**الدليل:** `ConcurrentHashMap<String, SummaryMemo>` بمفاتيح الحساب والتواريخ والمسار والحلقة ونوع الجلسة. TTL=60s عند الاسترجاع، لكن المفاتيح المنتهية لا تحذف تلقائيًا في الدالة؛ توجد clear عند التغيير المحلي والخروج.
**أقل تعديل:** إزالة المنتهي أو حد صغير للنتائج إن ثبت نمو مؤثر، دون مكتبة جديدة أو تغيير التقارير.
**الاختبار:** تغيير نطاقات التقارير مرات كثيرة دون تعديل البيانات، قياس حجم الكاش والذاكرة واستمرار صحة الحسابات.

### P16 — تداخل تحديثات ولي الأمر للابن نفسه

**الحكم الأولي:** مسار سباق مثبت؛ يحتاج تجربة تأخر الاستجابات.
**الملفات:** `ui/guardian/GuardianHomeViewModel.kt` L48–85؛ `ui/guardian/GuardianHomeScreen.kt` L53–55 وL77.
**الدليل:** `select()` يلغي refreshJob السابق، لكن `refresh()` المباشر يخلق Job جديدًا دون إلغاء السابق. التحقق من selectedId وحده لا يفرق بين طلبين للابن نفسه؛ طلب أقدم قد ينتهي بعد الأحدث.
**أقل تعديل:** إدارة طلب التحديث في refresh نفسها بحيث لا تنشر نتيجة طلب قديم، مع معالجة loading/error والإلغاء، والمحافظة على الكاش والصلاحيات والـRPC.
**الاختبار:** طلبان للابن نفسه باستجابات معكوسة الترتيب، تبديل سريع بين الأبناء، اتصال منقطع؛ لا تظهر نتائج غير ملائمة أو قديمة بعد الأحدث.

### P17 — وحدة Macrobenchmark ليست مضمنة في Gradle المرجعي

**الحكم الأولي:** مؤكد من إعدادات المشروع المفحوصة.
**الملفات (مسارات كاملة):** `source/settings.gradle.kts` L8–9، `source/benchmark/build.gradle.kts`، `source/benchmark/src/main/java/com/mohammedsamir/halaqati/benchmark/JourneyBenchmarks.kt` و`StartupBenchmark.kt`، `source/app/src/main/baseline-prof.txt`.
**الدليل:** settings.gradle.kts يحتوي `include(":app")` فقط، بينما وحدة benchmark موجودة، وتعليق JourneyBenchmarks يطلب تفعيلها. قد توجد اختبارات أخرى مثل DkPerfTest؛ لا تعمم بأن كل قياس معطل.
**أقل تعديل:** تفعيل وحدة القياس في مسار مناسب بعد التحقق من إعدادات البناء وCI، دون تعطيل أو تغيير بناء Release الحالي.
**الاختبار:** Gradle يتعرف على المهمة، وقياس صالح على جهاز/محاكي مناسب، مع استمرار بناء التطبيق.

### P18 — اختبارات الرحلات تتجاوز الشاشة أو القائمة المطلوبة بصمت

**الحكم الأولي:** خلل في صحة القياس مثبت.
**الملف:** `source/benchmark/src/main/java/com/mohammedsamir/halaqati/benchmark/JourneyBenchmarks.kt` L20–30 وL52–68.
**الدليل:** `device.wait(Until.findObject(By.text(text)), 3_000)?.click()` يتجاوز الزر المفقود، و`device.findObject(By.scrollable(true)) ?: return` يتجاوز التمرير. قد ينجح الاختبار دون قياس الرحلة المقصودة. StartupBenchmark يقيس بدء التشغيل دون اشتراط حساب؛ لا يثبت سرعة الوصول لمحتوى الحساب.
**أقل تعديل:** تحديد حساب وتهيئة مناسبة لكل رحلة، وفشل صريح إذا لم يصل للاختبار المطلوب، والتحقق من الشاشة والعنصر والنتيجة. اختبار بدء بمحتوى حقيقي إضافة إلى القياس الحالي حسب الحاجة.
**الاختبار:** عنصر موجود/مفقود وحساب غير صحيح؛ تأكد أن المسار غير المنفذ يفشل، وأن الأرقام مرتبطة بالرحلة المقصودة.

### P19 — عداد حجم الاستجابة يحسب طول النص لا بايتات UTF-8

**الحكم الأولي:** خلل تشخيصي ثابت، وليس دليلًا على أن التطبيق يستهلك بيانات زائدة.
**الملفات:** `data/SupabaseApi.kt` L63، `data/RequestStats.kt`، `source/app/src/test/java/com/mohammedsamir/halaqati/data/RequestStatsTest.kt`.
**الدليل:** `RequestStats.global.record(method, url, text.length.toLong())` في DEBUG يحسب وحدات UTF-16 النصية لا عدد بايتات UTF-8. مثال: `مرحبا` خمس وحدات نصية وعشرة بايتات UTF-8.
**أقل تعديل:** قياس بايتات محتوى الاستجابة بدقة، وتسمية المؤشر decoded payload bytes، لا إجمالي استهلاك الشبكة بعد الضغط والترويسات. راجع أيضًا هل تحسب الطلبات الفاشلة قبل استلام الاستجابة عند تفسير العدادات؛ لا تضف رصدًا مكلفًا دون حاجة.
**الاختبار:** نص عربي وإنجليزي ورموز Unicode، والتحقق من عدم تخزين معلمات حساسة أو تفعيل الرصد غير اللازم في Release.

## 4. ما يجب المحافظة عليه (Ponytail: لا تغييرات بلا سبب)

- OfflineQueue مرتبط بالحساب ويدعم dedupe وتخزينًا دائمًا. لا تستبدله أو تفقد blocked/conflict أو العمليات غير المرسلة.
- OfflineDatabase يحتوي معاملات ذرية لاستبدال بعض البيانات؛ لا تغير Schema أو migrations بلا حاجة مثبتة.
- SyncRetryPolicy موجود: 5 و15 و45 و120 و300 ثانية. لا تغير فترات إعادة المحاولة بلا اختبار.
- AppGraph يستخدم مزامنة شاملة دورية كل 3 ساعات وحارس Outbox كل 15 دقيقة؛ لا تفترض أن المزامنة الشاملة تعمل كل 15 دقيقة.
- SupabaseApi يدعم Pagination للحدود الكبيرة؛ لا ترفع حدود الصفوف أو تستبدل API دون دليل.
- RefreshGate يخفف بعض القراءات الثقيلة، وRequestStats محدود المفاتيح، وPerfLog محدود بنحو 60 إدخالًا.
- NourLists يستخدم LazyListScope؛ لا تعد بناء القوائم أو تفترض أن كل قائمة تفتقر إلى المفاتيح المستقرة.
- حافظ على RLS، صلاحيات الأدوار، فصل الحسابات، قواعد أهلية الحلقات، حسابات الخطط والتسميع والمصحف، وقواعد دمج البيانات المحلية والبعيدة.
- لا زيادة عشوائية للذاكرة أو timeouts أو أحجام تحميل البيانات، ولا مكتبات جديدة أو إعادة هيكلة شاملة لمجرد كبر حجم ملف المستودع.
- لا تغير Supabase الحي ولا فهارس SQL دون دليل وقياس وخطة مستقلة معتمدة.

## 5. الملفات المستهدفة مبدئيًا (وليست قائمة تعديل إلزامية)

| الملف تحت مسار Kotlin الأساسي ما لم يُذكر غير ذلك | المسؤولية | البنود |
|---|---|---|
| data/HalaqatiRepository.kt | المزامنة والكاش والقراءات والحسابات | P01,P02,P05,P08,P10–P15 |
| ui/screens/CoreScreens.kt | تحميل الجلسات والطلاب والخطط | P04–P10 |
| ui/AppViewModel.kt | حالة المزامنة اليدوية | P02,P03 |
| data/ConnectivitySyncCoordinator.kt | تنسيق التنفيذ | P02,P03 |
| ui/dashboard/DashboardViewModel.kt | تحميل الرئيسية والحسابات | P08,P12–P14 |
| ui/HalaqatiApp.kt | تسخين البيانات | P12 |
| data/FullRefreshPolicy.kt | نجاح السحب وإعادة المحاولة | P01 |
| data/AppGraph.kt | Workers وإرجاع النتائج عند الحاجة | P01–P03 |
| ui/guardian/GuardianHomeViewModel.kt | طلبات ولي الأمر | P16 |
| data/SupabaseApi.kt | قياس حجم المحتوى | P19 |
| data/LocalCache.kt / OfflineDatabase.kt / OfflineQueue.kt | مشروطة بإثبات الحاجة إلى تغيير الذرية أو قراءة الطابور | P05,P10 |
| source/settings.gradle.kts / source/benchmark/build.gradle.kts | إعدادات القياس | P17 |
| source/benchmark/src/main/java/com/mohammedsamir/halaqati/benchmark/JourneyBenchmarks.kt | صحة مسار القياس | P18 |
| source/benchmark/src/main/java/com/mohammedsamir/halaqati/benchmark/StartupBenchmark.kt | بدء التشغيل وظهور المحتوى | P17,P18 |

اختبارات موجودة تستحق إعادة الاستخدام: `FullRefreshPolicyTest.kt`, `LocalCacheTest.kt`, `RequestStatsTest.kt`, `SyncRetryPolicyTest.kt`, `SyncErrorRulesClassifyTest.kt`, `SessionPendingMergeTest.kt`, `SessionWorkflowRulesTest.kt`, اختبارات Dashboard وMushaf/DkPerf. وجود الاختبار لا يثبت أنه يغطي السيناريو المعني.

## 6. خطة تنفيذ مقترحة للمراجعة فقط (Superpowers)

لا تبدأ التنفيذ بناء على هذا الملف. تحقق من الترتيب والتداخلات واقترح تعديل الخطة إذا وجدت مبررًا.

1. **القياس المرجعي:** P17–P19. إصلاح صلاحية القياس، تسجيل baseline لرحلات الاستخدام، وتحديد حدود كل مؤشر. لا تعطل مسار البناء الحالي.
2. **سلامة المزامنة والبيانات:** P01–P05. ابدأ باختبارات الفشل والتداخل. نسق P02/P03، وحقق في P05 قبل تعديل التخزين.
3. **تقليل تكرار التحميل:** P06–P10. امنع التحميل الأولي المكرر، استعد استخدام المدخلات والقراءات الموجودة، اختبر الأرشيف والجلسة اليومية والبرامج.
4. **الكاش والحسابات الخلفية وولي الأمر:** P11–P16. اختر التحسينات المبررة بالقياس، مع الحفاظ على الدقة والأمان؛ لا تضف طبقات عامة بلا حاجة.
5. **مراجعة نهائية:** إعادة الاختبارات، مقارنة baseline، مراجعة Ponytail للتغييرات الفعلية والمستدعين، اختبار عدم فقدان البيانات والأدوار، وتحديث Graphify في مرحلة تنفيذ لاحقة إذا تغير المصدر.

في التنفيذ المستقبلي المعتمد: لكل إصلاح اختبار يعيد إنتاج المشكلة، تشغيله قبل الإصلاح، أصغر تعديل، تشغيله بعد الإصلاح، ثم اختبارات الانحدار. لا تجمع تغييرات مستقلة ضخمة ولا تعدل الواجهات أو معادلات العمل ضمن هذا النطاق.

## 7. معايير القبول والقياس

| الرحلة | ما يجب إثباته |
|---|---|
| فتح التطبيق مع حساب محفوظ وشبكة ضعيفة | ظهور محتوى محلي مفيد قبل أي عمل ثقيل غير لازم |
| فتح الجلسات بعد syncEpoch سابق | دورة تحميل أولية واحدة، وعدم فقدان فتح جلسة اليوم |
| رصد 40 طالبًا بسرعة | حفظ دائم كامل، لا فقدان/تكرار سجلات، عدد قراءات وحسابات معقول ومقاس |
| انقطاع الإنترنت أثناء التسميع ثم عودته | استمرار الحفظ، إرسال صحيح، عدم فقدان blocked/conflict أو عمليات حساب آخر |
| فشل سحب الطلاب/الجلسات/الخطط | عدم إعلان نجاح سحب زائف، الحفاظ على البيانات المحلية |
| تحديث الخطط إجباريًا | عدم تكرار جلب المدخلات دون حاجة، النتائج نفسها |
| تبديل الأبناء وتحديث الابن نفسه بسرعة | النتيجة الأحدث للابن المحدد، حالة تحميل صحيحة |
| الضغط المتكرر على المزامنة | عدم تكرار الجولات غير اللازمة، حالة مؤشر مطابقة للتنفيذ |
| إعادة فتح التطبيق/قتله | بقاء البيانات غير المرسلة وسلامة كاش الحساب |
| تمرير القوائم والمصحف | قياس frame timing/jank من رحلة تحققت شروطها |
| الاستخدام الطويل وتغيير التقارير | قياس نمو الذاكرة وحدود الكاش قبل الحكم |

المقاييس المقترحة: time-to-first-useful-content، cold/warm startup، frame timing P50/P95/P99، عدد الطلبات وdecoded payload bytes، قراءات Room، زمن planSnapshots/reportSummary، زمن حفظ محلي، سلامة Outbox، وعدد مرات التحديث. اختبر على جهاز منخفض/متوسط القدرة واتصال طبيعي وضعيف ومنقطع. لا تسجل بيانات تعريف الطلاب في سجلات القياس. لا توجد حاليًا نسب تحسن مقاسة في هذا التقرير.

## 8. مراجع تقنية مساعدة للتحقق (ليست أدلة على خلل داخل المشروع)

- Android offline-first: https://developer.android.com/topic/architecture/data-layer/offline-first
- Compose performance: https://developer.android.com/develop/ui/compose/performance
- Macrobenchmark overview: https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview
- Android app startup: https://developer.android.com/topic/performance/vitals/launch-time
- Baseline Profiles: https://developer.android.com/topic/performance/baselineprofiles/overview

## 9. نموذج إخراج المراجع المستقل

```text
Commit inspected:
Graphify execution and coverage:
Skills actually used:
Runtime tests actually executed:
Blockers/limitations:

ID | Verdict | Evidence (file:line) | Reproduction | Impact | Minimal fix | Test | Priority
P01 | ...
...
P19 | ...

New verified findings (if any):
Rejected/unnecessary changes:
Merged or overlapping findings:
Final priority and implementation order:
Exact files to modify if approved:
Files to leave unchanged:
Remaining measurement and access requirements:
```

**السؤال النهائي للمراجع:** هل البنود التسعة عشر صحيحة وضرورية فعلًا؟ أيها يحتاج إصلاحًا الآن، وأيها يجب دمجه أو استبعاده أو تأجيله حتى القياس؟ وهل توجد مشكلة أداء أو استقرار مثبتة في الكود لم يلتفت إليها المراجع الأول؟ أريد تقريرًا يستند إلى المصدر لا إلى التخمين.