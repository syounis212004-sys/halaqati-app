# Halaqati Android — Phase 2: Workflow Optimization
تاريخ 2026-12-01 | Read-only audit | لا تنفيذ ولا إصدار ولا تعديل Supabase.

## مرجع أساسي
حلقاتي تطبيق Android عربي RTL لإدارة حلقات القرآن والبرامج (Kotlin/Compose, Room offline outbox, Supabase/RLS). الأدوار: محفظ، مشرف، مدير، ولي أمر، مانح. الحمل المرجعي: رصد 40 طالبًا مع اتصال متقطع. نطاق هذه المرحلة: سلامة وسلاسة الرحلات الحالية، لا ميزات ولا إعادة تصميم عامة. المرحلة الأولى مستقلة: [التقرير](phase-01-performance-stability.md) و[سجل المقارنة](phase-01-review-ledger.md).
- main = 0840bc871dba43f18b51087ff6302c7593b9ae1d؛ أحدث Release المنشور v2.91.23 (2026-11-30) target = 6cf326ef90b6d411337debd4c76c43dccb77a030. مقارنة GitHub: 149 commits ahead, 0 behind. جميع أدلة المرحلة الثانية أدناه من target المنشور، وليس main الأقدم. لم يُتحقق من تطابق APK بايتًا ببايت.
- Graphify coverage في target: 7296 nodes, 19281 relationships, 819 source files، الإصدار 0.9.121، source_tree في metadata 241db395480cd0daa07ca74340a85f7c5d4eb586 مقابل source tree للـ target 984fd83e5e98867f655a7aa0500ccd2a456c8c5c؛ لا يُدّعى تطابق الرسم مع هذا commit. تعذر تشغيل CLI/graph queries عبر connector. قراءة ملفات المصدر مباشرة، قراءة AGENTS وPROJECT_MEMORY وتعليمات Ponytail audit/review وSuperpowers systematic-debugging/writing-plans؛ لم تُشغّل اختبارات أو profiling أو DB live.
- مبادئ التقييم: Nielsen Norman https://www.nngroup.com/articles/ten-usability-heuristics/ (منع الخطأ، وضوح الحالة، التحكم والتراجع، الكفاءة)؛ Android https://developer.android.com/develop/ui/compose/state-saving (استعادة UI state). الأدلة على مشاكل حلقاتي من كوده، لا من هذه المراجع.
- جميع مسارات Kotlin نسبية إلى source/app/src/main/java/com/mohammedsamir/halaqati/. Links pin: https://github.com/syounis212004-sys/halaqati-app/blob/6cf326ef90b6d411337debd4c76c43dccb77a030/source/app/src/main/java/com/mohammedsamir/halaqati/
- التصنيف: خلل ثابت من مسار الكود (لا يدّعي حدوثه في الإنتاج)؛ خطر مشروط/يحتاج اختبار؛ احتكاك واجهة قابل للقياس. لكل بند أصغر إصلاح، لا إضافات غير لازمة.

## W01 — Quick memorization saving remains stuck on session-open failure (high, confirmed source)
CoreScreens.kt:3851–3864,3936–3984. saving=true قبل ensureSession؛ exception في ensureSession يضع message ولا يستدعي done؛ finally الذي يصفّر saving داخل done فقط. ensureTodaySession قد يفشل عند غياب حلقة/عدم تحقق جدول النشاط (Repository:5761–5798). بعد فشل إنشاء جلسة يصبح زر الحفظ معطلاً. أقل حل: await ensure+save داخل coroutine واحد، finally مشترك، وحفظ المدخلات عند الفشل. اختبار missing membership/schedule/network ثم retry دون خروج.

## W02 — آخر طالب يمكن حفظه مجددًا من المسار السريع (high, source path)
CoreScreens:3817–3849,3936–3985؛ Repository:6354,6455–6461. resetAndMove(1) يحد index عند lastIndex؛ entries لا تحذف الطالب المحفوظ ولا تحدث snapshot داخل success. الزر يمكن أن يصبح متاحًا مجددًا لنفس الطالب وورد قديم؛ clientId للتسميع العادي قد يولد UUID جديدًا. لا أدّعي أن قاعدة البيانات قبلت نسختين. حل: حالة انتهاء صريحة عند آخر طالب، ومراجعة السجل الحالي قبل تسجيل مكرر، لا منع تسميعات إضافية مشروعة. اختبار آخر طالب وضغط متكرر والرجوع لسجل محفوظ.

## W03 — مدخلات التحفيظ السريع تنتقل بين الطلاب/المسارات (high, source)
CoreScreens:3846–3849,3869–3870,3894–3903,3938–3966. تغيير track يغيّر index فقط؛ counters/attendance تبقى. خيارات track والحضور والعدادات غير معطلة أثناء saving؛ entry محفوظ قبل فتح الجلسة لكن index/attendance/errors تُقرأ لاحقًا. حل: تثبيت لقطة studentId/scope/assignment/attendance/counters عند الضغط، منع تعديل هذه المدخلات أثناء الحفظ، وإعادة ضبطها عند تغيير هوية الطالب. اختبار طالب A أخطأ مرتين ثم مسار B؛ اتصال بطيء مع ضغط الأزرار أثناء حفظ A.

## W04 — نطاق التحفيظ السريع والخطة المختارة (high, conditional)
CoreScreens:3817–3837,3851–3858 مقابل 188–205 ومسار الطلاب الذي يفحص العضويات والنطاق. المسار السريع يجلب كل الطلاب النشطين المسموحين من repository، يختار firstOrNull snapshot ويصفي بحسب track فقط؛ يفضّل student.halaqaId على snapshot.plan.halaqaId. مع عضويات أو خطط متعددة قد يعرض/يحفظ ورد نشاط آخر. لا ادعاء بتجاوز RLS. حل: إعادة استخدام نطاق الحلقة الفعلي وقواعد مطابقة الخطة للجلسة الموجودة؛ لا إنشاء محددات جديدة إن وجد النطاق بالفعل. اختبار طالب له حلقة أساسية وعضوية ثانوية ووردان، محفظ متعدد الأنشطة.

## W05 — Undo للتحفيظ السريع لا يستعيد كاش الحضور (high, confirmed source)
Repository:6175–6202,6469–6482؛ CoreScreens:3911–3926. saveAttendanceLocalFirst يضيف outbox ويكتب optimistic attendance cache؛ undoPendingQuickSave يحذف عمليات الطابور معًا ويزيل recitation cache/plan cache لكنه لا يستعيد attendance cache السابق. إذا لم تبدأ المزامنة، تراجع ناجح ظاهريًا يمكن أن يترك حضورًا/غيابًا محليًا. حل: حفظ baseline للحضور قبل العملية، واستعادته فقط عند نجاح التراجع الآمن؛ منع مسح حضور سابق، إعادة قراءة الحالة. اختبار offline unmarked->present->undo، absent->present->undo، وبعد sync لا حذف تلقائي. مرتبط P05 المرحلة الأولى؛ لا تكرر إصلاح ذرية الكاش.

## W06 — الطالب الذي له تسميع بلا حضور مصنف غير مرصود (high, conditional)
SessionWorkflowRules:107–126؛ CoreScreens:2542–2549,3171 وما بعده؛ Repository:6455–6461. فرع null/unmarked لا ينظر إلى hasRecitations، وتسميع Repository لا يسجل حضورًا بنفس الاستدعاء. SQL proposal manual_session_finish_v13.sql:29–44 يتجنب تسجيل الغياب إذا كان له تسميع؛ مع ذلك قد يعرض العميل UNMARKED. تحقق من triggers الفعلية وعدم تسجيل حضور من مسار آخر؛ لا تدّع غيابًا فعليًا. حل: سياسة واحدة متفق عليها للعرض والتسوية، preserve explicit absent/excused/history؛ اختبار offline حفظ من نموذج التسميع قبل الحضور ثم sync/finish.

## W07 — تغيير نطاق الحفظ بعد وضع علامات (high, source risk)
RecitationDialog.kt:119–124,216–222,489–515,749–759,783–788. تغيير النطاق يزيد mushafEpoch فيعيد جلسة علامات الحفظ، ولا يعيد العدادات النصية في onConfirm؛ حماية tilawahMarks موجودة للتلاوة الحديثة. قد تختفي العلامات مع بقاء عدادات النطاق القديم. الحل: اختبار تغيير النطاق أولاً، إظهار تأكيد عند تغيير فعلي ومع وجود علامات، الحفاظ على اتساق العدد اليدوي ومجموع العلامات وover-limit، لا تغيير محرك MushafEngine ولا TilawahMarks. اختبار تراجع/تغيير نفس النطاق/نطاق مختلف/علامة يدوية.

## W08 — الخروج من نموذج الحفظ العادي بدون تنبيه أو استعادة (medium, confirmed behavior)
RecitationDialog:109–124,396–409,413,426,606. closeKeepingDraft يحفظ مسودة التلاوة الجديدة، لكنه ينفذ close() مباشرة لغير التلاوة أو legacy. قيم النموذج العادي في remember. عند إغلاق نموذج طويل عن غير قصد قد يفقد المستخدم مدخلاته غير المحفوظة. حل: تأكيد فقد المدخلات فقط عند تغير فعلي، لا إضافة نظام مسودات شامل ولا تكرار نظام مسودة التلاوة. اختبار زر إلغاء/خارج sheet/رجوع بعد رصد أخطاء، والنموذج غير المتغير يغلق بلا احتكاك.

## W09 — فقد سياق الابن عند اختصارات الرئيسية (high, confirmed routing)
GuardianHomeScreen:167–171؛ HalaqatiApp:477–478,495؛ GuardianParityScreens:48,73,199,219؛ ManagementScreens:2594–2640. اختصارات الابن ترسل route بلا studentId رغم state.selectedId وselectedActivity. الإنجاز والمنافسة تبدأ باختيار أول ابن؛ صفحة الملف ترتب بناء initialStudentId لكن الاختصار لا يرسله. حل: تمرير معرف الابن المختار إلى المسارات الموجودة، والتحقق من قائمة الأبناء المصرح بها، وعدم تغيير نطاق إحصاءات النشاط إلا حيث تدعمه الشاشة. اختبار ولي أمر له ابنان، اختيار الثاني ثم الإنجاز/المنافسة/الملف.

## W10 — نقر بطاقة الحلقة في غرفة عمليات المشرف يفقد الحلقة (medium, source)
SupervisorScreens:153–172,297–316,339–379. onOpen لبطاقة الحلقة navigate("halaqas") فقط، وبطاقات البرامج لا توفر onOpen، وبطاقات صفحة الحلقات onOpen=null. أزرار الزيارة والتنبيه تمرر h.id بالفعل. حل: استخدم مسار الحلقات الحالي مع تمرير التركيز أو توسيع الحلقة المقصودة، لا إضافة شاشة أو صلاحيات، اختبار 5 حلقات وبرنامج. إذا لم يوجد مسار تفاصيل مقصود، يجب ألا توحي البطاقة بانتقال تفصيلي.

## W11 — مصدر قائمة ملف الأبناء لا يتبع عقد الربط الصريح (high, source contract)
ManagementScreens:2594–2640 يستدعي repo.students() ثم planSnapshots وguardianDashboard لكل طالب. Repository:811–831 يوثّق صراحة أن واجهات ولي الأمر يجب أن تستخدم guardianChildren() المصرح به لا الطلاب العامة. GuardianParityScreens تستخدم المصدر الصحيح. حل: التحقق من جميع مستدعي GuardianProfileNativeScreen ثم استخدام guardianChildren عند GUARDIAN فقط وscope صحيح؛ لا تعديل RLS دون دليل. لا ادعاء بتسريب فعلي أو عرض غير مصرح؛ اختبار عدة أبناء، فك ارتباط، حساب جديد، cached/offline. أولوية سلامة وصحة السياق.

## W12 — خطوات الحضور المتكررة للمحفظ (medium, measurable friction)
CoreScreens:2745–2786,2820–2844,3726–3761. افتراضيًا فتح بطاقة ثم فتح قائمة ثم اختيار حاضر/غائب؛ العذر والتأخر يحتاجان تفاصيل، وهي مشروعة. 40 طالبًا = حتى 120 نقرة لتسجيل كل الحالات البسيطة وفق المسار المطوي، حساب نظري لا قياس جهاز. تحسين: إظهار الحضور/الغياب الشائعين بأقل تغيير للبطاقة أو قائمة الحضور الموجودة، وإبقاء الخيارات التفصيلية. قارن نقرات فعلية ولا تضف شريطًا يزحم القائمة إذا لا يحسنها. حفظ الحالة صريح؛ لا حضور تلقائي بمجرد التمرير.

## W13 — فقد سياق البحث/التصفية عند إعادة إنشاء واجهة الجلسة (medium, source risk)
CoreScreens:2310–2324,2574–2587,2719–2725؛ QuickMemorizationScreen:3802–3815. query/track/statusFilter/sortMode/expandedStudentId وindex في remember، لا rememberSaveable. القائمة تستخدم rememberLazyListState ومفاتيح ثابتة بالفعل. اختبار إعادة إنشاء Activity والعودة من ملف/تسميع، لا ندعي فقدانها مع كل تنقل. حفظ المعرفات/الفلاتر البسيطة فقط ضمن session/account، لا خرائط طلاب كاملة في Bundle.

## W14 — التقييم التربوي الجماعي مخفي في قائمة الفلاتر (medium, workflow friction)
CoreScreens:2679–2688,2790–2796,2855–2860؛ EducationRatingSlider.kt:15–33؛ EducationScoreRules.kt:9,18–19. التقييم الفردي 1–5 والتفصيلي والجماعي موجود أصلًا؛ الجماعي متاح داخل قائمة التصفية فقط ويشمل الحاضرين غير المقيّمين ضمن filtered. حل: إظهار الإجراء الجماعي القائم عند وجود مرشحين بمكان واضح دون تغيير نطاق الفلتر أو استبدال الدرجات، مع عدد المستفيدين والتأكيد الموجود. اختبار 40 طالبًا وفيهم غائب ومقيم مسبقًا وفلتر جزئي. لا إضافة ميزات ولا حفظ درجة عند عدم اختيار المستخدم.

## W15 — توجيه المستخدم عند فشل إنهاء الجلسة (medium, workflow; overlap P01/P02)
CoreScreens:2982–2992,3059–3095؛ Repository:6070–6093. الإنهاء الحالي يستدعي RPC rc_finish_session_v13 ويشترط اتصالًا وغياب pending مرتبط بالجلسة. هذه حماية صحيحة؛ زر الخروج المؤقت لا ينهي الجلسة. إذا رفض بسبب الطابور، يظهر message في حوار الإنهاء ولا مسار تصحيح مباشر في الحوار. اختبر وجود عملية معلقة ثم blocked. الحل: توجيه واضح إلى المزامنة/مركز المزامنة الموجود، مع إعادة المحاولة الواعية؛ لا إغلاق محلي إجباري ولا تجاوز حماية الخادم. migration موجودة في proposals/manual_session_finish_v13.sql؛ تطبيقها على الإنتاج لم يُتحقق منه.

## ما لا يحتاج تعديلًا من الأدلة
- جلسة سرد مخصصة (SessionWorkflowRules:68–97) ونوع نشاط التلاوة/الاختبار، إزالة review المستقلة الجديدة مع قراءة التاريخ، جدول النشاط القابل للتهيئة (Repository:5782–5798). لا إعادة تطبيق قواعد قديمة.
- التقييم التربوي Slider موجود والتقييم الجماعي موجود، حافظ على onlyUnrated وeligibility، لا تستخدم درجة وسطية كدرجة محفوظة.
- الملخص يعتمد students كلها بدل filtered (CoreScreens:2587)، frozenRank يمنع قفز البطاقات أثناء الرصد (2574–2578).
- إغلاق يدوي مؤكد عبر RPC وخروج مؤقت منفصل؛ الحفاظ على قابلية تعديل الجلسة المنتهية وفق canRecord.
- مسودة التلاوة وإعادة تحميل علامات التلاوة وإصلاح toggle في v2.91.23 موجودة؛ لا تكرار تغييرها دون اختبار.
- GuardianHomeViewModel الحالي يلغي overviewJob عند تبديل الابن/النشاط ويستخدم guardianChildren؛ لا ننقل تلقائيًا P16 القديم.
- dashboard الحالي presentSet = state.presentIds (DashboardScreen:102)، فلا نسجل عدّ جميع المتوقعين كحاضرين كمشكلة حاضرة.
- approvals hub موثق في PROJECT_MEMORY؛ لا إنشاء شاشة اعتماد ثانية.
- لا إعادة بناء التنقل العام، لا تغيير الهوية أو الحركة في Phase 2؛ تخص مراحل لاحقة.

## خطة Superpowers (اعتماد قبل التنفيذ)
A: revalidate baseline وGraphify query على فرع الإصدار الفعلي، اختبارات فاشلة W01–W05؛ أصغر إصلاح state/undo، مراجعة Ponytail.
B: اختبار W06–W08 في نموذج تسميع فعلي وoffline، أصلح فقط المثبت؛ لا معادلات أو migrations عشوائية.
C: W09–W11 تمرير context وإعادة استخدام مصادر scope المعتمدة، اختبارات RLS/linked children محليًا/staging.
D: W12–W15 UX friction: مقارنة عدد النقرات/العودة/استعادة الحالة قبل وبعد. حماية الحضور والدرجات والبيانات. ربط مرحلة 1 دون تكرار.
E: رحلة 40 طالبًا، آخر طالب، نشاطان، طفلان، غائب وحاضر، إعادة إنشاء Activity، انقطاع/عودة الشبكة، إغلاق ثم تعديل، رجوع وتراجع. تشغيل اختبارات SessionWorkflowRulesTest وEducationScoreRulesTest وTilawahMarksTest والاختبارات الموجودة وإضافة أصغر regression tests فقط. لا اختبارات منفذة في هذا التقرير؛ لا نتائج نسبية مخترعة.

## قيود وقرار
لا تعديل source أو main أو DB، لا بناء/نشر. لم تُفحص كل شاشة ثانوية (تبرعات/شهادات/مسابقات/استيراد وتصدير) أو كل SQL تاريخي، لم أشغل Graphify CLI ولا APK أو اختبار استخدام، ولم أراجع قاعدة الإنتاج. أولويات W01–W05 وW09/W11 للتحقق والإصلاح قبل تحسينات الضغطات؛ W06/W07 مشروطان بإعادة الإنتاج؛ لا تنفيذ إلى أن يعتمد المستخدم البنود. أعد فحص Phase 1 على release قبل أي تعديل.
