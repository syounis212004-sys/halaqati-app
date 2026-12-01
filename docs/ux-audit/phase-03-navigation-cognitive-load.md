# حلقاتي Android — المرحلة الثالثة: خطة التنفيذ الموحّدة
## Navigation, Cognitive Load & Tathbit Continuity
**التاريخ:** 2026-12-01 | **الحالة:** خطة نهائية مقترحة للمراجعة والاعتماد؛ لا تنفيذ كود أو نشر أو ترحيل قاعدة بيانات في هذا الـ commit.

## 0. نقطة الأساس والتوثيق
- المرجع المفحوص الآن: `fix/android-phase2-v29125` عند [a8b1e91bdebca1cd301bed2cec4c982b2fa7f4f7](https://github.com/syounis212004-sys/halaqati-app/tree/a8b1e91bdebca1cd301bed2cec4c982b2fa7f4f7)، versionName 2.91.25 وversionCode 29126، يتقدم 4 commits على a6c8d7ca. لا تبدأ التنفيذ من main القديم أو export/phase3-review-a6c8d7ca.
- Graphify coverage على هذا المرجع: 7347 عقدة، 19422 علاقة، 825 ملفًا، 0.9.121؛ source_tree=87a31f668f0cb219797c3f664e5aac08a30abb5a يطابق شجرة source. 21 parser warnings؛ لا نعتبر coverage قياس أداء أو تدقيق صلاحيات. لم أشغّل CLI أو Gradle أو محاكيًا في إعداد الخطة.
- المالك أكد أن المرحلة الثانية نُشرت؛ GitHub releases/latest أعاد v2.91.23 عند 6cf326ef90b6d411337debd4c76c43dccb77a030. قبل التنفيذ أثبت مصدر التوزيع الفعلي (manifest/APK/Actions) والفرع الأحدث ولا تعُد إلى نسخة أقدم. لا يثبت رقم Gradle وحده النشر.
- المدخلات: تقرير ChatGPT NAV01–NAV19 عند a6c8d7ca، تقرير Gemini المستقل بنفس المرجع (64/64 git blobs، تحليل graph.json محليًا بحسب التقرير، دون CLI/اختبار جهاز؛ 14 ACCEPT، 4 PARTIAL، 1 DUPLICATE)، تحقيق المالك/المحادثة الأخرى SP01–SP05 في تثبيت ديسمبر، وطلب المالك الجديد السماح بتثبيت طالب التثبيت في جلسة السرد. لا تُدرج أسماء أو بيانات طلاب إنتاج في fixtures أو المستودع.
- [خطة المرحلة 2 في المصدر](https://github.com/syounis212004-sys/halaqati-app/blob/a8b1e91bdebca1cd301bed2cec4c982b2fa7f4f7/docs/superpowers/plans/2026-12-01-phase2-workflow-optimization.md). فرق المرحلة 2 يتضمن HalaqatiApp/GuardianHome/GuardianParity/Management/Supervisor/CoreScreens/RecitationDialog/Repository/SupabaseApi/Room والاختبارات. ظهرت آليات guardianFocus وsupervisorFocus صراحة في HalaqatiApp:413–434؛ لا تكرر W09/W10/W11، افحص رحلاتها الجديدة وخصوصيتها. لا تدّع اكتمال اختبار تشغيل من وجود الكود.
- المسارات Kotlin نسبية إلى source/app/src/main/java/com/mohammedsamir/halaqati/ إلا حيث يذكر غير ذلك. أرقام الأسطر من المرجع المحدد فقط؛ أعد ربط الرموز عند تغيّر المصدر.

## 1. قرارات المقارنة مع Gemini
| البند | القرار الموحّد | التنفيذ الأصغر ومعيار القبول |
|---|---|---|
| NAV01 + G3-02 | قبول | HomeShortcuts: استخدام Mushaf.route بدل quran؛ فحص السماح لكل اختصار. المشرف يفتح المصحف لا زر ميت؛ الحاسبة تبقى مستقلة. |
| NAV02 | قبول | إدراج المصحف في drawerItems للمشرف والولي حسب السياسة الحالية؛ اختبر القائمة الفعلية لا moreSections وحدها. |
| NAV03 + G3-01 | قبول مع تشديد | ADMIN/TEACHER/SUPERVISOR فقط عند امتلاك الصلاحية يدخلون مسارات الطالب/المتابعة المسموحة؛ OBSERVER وGUARDIAN لا يدخلان مسارات الموظف. STUDENT ليس موظفًا: لا Ready للواجهة العامة إن لم يثبت عقد عرض الطالب لنفسه؛ إن ثبت العقد استخدم عرضًا محدودًا قائمًا ومصرحًا. UNKNOWN يفشل مغلقًا برسالة مفهومة ولا Ready. لا حذف حسابات أو تغيير دور أو RLS لمجرد الواجهة. لا warmup أو WorkMode أو زر إضافة لأدوار لا تحتاجها. اختبر كل enum وحالة اعتماد/تعطيل. |
| NAV04 | قبول | استبدال TAB_ROUTES الثابت باستنتاج التبويبات الحقيقية حسب الدور والسياق. فصل selectTab عن openDestination. Back من Reports→Students يعود إلى Reports، وتبديل تبويبات المانح لا يكدس سجلًا. لا restoreState شامل. |
| NAV05 | قبول مشروط باختبار | إعادة إنتاج Back في سجل الجلسة المضمّن ثم مشاركة منطق رجوع آمن مع الزر المحلي وgesture والحوار. لا يعتبر Back إنهاءً أو يلغي رصدًا محفوظًا. |
| NAV06 | قبول جزئي | الحفاظ على P06 وadminSessionScope المحلي؛ لا تضاعف SessionsScreen عند session_today ولا تفتح جلسة أخرى بنقر التبويب ذاته. اختبر حال الجلسة المفتوحة/الأرشيف. لا دمج قسري لكل routes. |
| NAV07 | قبول | parse مستقل عن resolve حسب الدور: student:<UUID> وURI القديم؛ الموظف المصرح يفتح الملف المحدد بعد التحقق من النطاق؛ الولي يفتح ابنه المرتبط فقط باستعمال آليات W11/W09. لا تحويل إلى طفل افتراضي عند الرفض. حافظ على auth callback. |
| NAV08 + G3-03 | قبول | حدث رابط له هوية مستقلة عن النص ومملوك للحساب؛ لا focus قبل التحقق، consume مطابق مرة واحدة بعد التوجيه/الرفض، استعادة محدودة أثناء auth/rotation، رفض حدث حساب سابق. chat والتحويلات عبر المسار نفسه دون replay؛ اختبر cold/warm/repeated intent. |
| NAV09 | قبول | NotificationsNativeScreen تعيد استخدام dispatcher للرابط الصالح؛ chat وmarkRead الحاليان محفوظان، النص الطويل قابل للقراءة، الرابط المرفوض رسالة لا وصول. افحص producers الفعليين. |
| NAV10 | مكرر/تحقق فقط | W09 موجود في مرشح 2.91.25؛ اختبر حفظ الطفل والنشاط عبر الملف والإنجاز والمنافسة؛ لا تنفيذ موازٍ. إذا وجدت regression تسجل في ledger واحد. |
| NAV11 | جزئي | W10/W11 موجودان في خطة المرحلة الثانية وfocus في الكود؛ تحقّق من مصدر guardianChildren ونطاق المشرف. الجزء المتبقي: optional activityId من الطالب في البرنامج/الحلقة بعد التحقق من العضوية، مع حفظ selector، وعدم fallback صامت إلى نشاط آخر. لا تخلط صلاحيات العضويات أو تعيد استخدام سياق زيارة كتنقل. |
| NAV12 + G3-05 | قبول | WorkModeHolder حسابي owner-scoped/reset عند logout وتغير الحساب، منع نتيجة تحميل متأخرة من الحساب القديم، WorkModeUi key صحيح. التقارير للولي لا تستعير سياق موظف؛ لا تخفِ تقارير الحفظ، ومع ذلك لا تمنع عرض نشاط برنامج حقيقي للابن إذا كان مرخصًا ومختارًا. |
| NAV13 | قبول مع مراجعة عقد المدير | شرط موحد effective kind + role + scope للتحفيظ السريع في الرئيسية وQuickAdd والوجهة؛ اختبر REGULAR/PROGRAM/MIXED والاختيار داخل MIXED. حافظ على الاستثناء المقصود للمدير إن ثبت وسمح به النطاق. |
| NAV14 | قبول | فحص صلاحية الإجراء قبل bus.request؛ owner/target وconsume(expected/event)، clear عند خروج الحساب أو رفض/إلغاء الطلب؛ حافظ على visit:id وalert. لا queue جديدة دون حاجة. |
| NAV15 | قبول | pending للمزامنة فقط، لا شارة للإشعارات إلا unread موثوق موجود بلا طلبات جديدة. |
| NAV16 | جزئي | البحث العربي باستخدام SessionWorkflowRules.matchesSearch (normalizeSearch خاصة حاليًا)، label واسم الوجهة ومرادفات محدودة؛ نتائج الدور فقط. لا إعادة ترتيب واسعة أو نقل تبويب الإعلانات للطلاب دون تجربة وموافقة. |
| NAV17 | قبول | حفظ فلاتر بدائية للحساب والنطاق والوجهة، EmptyState مع مسح الفلاتر؛ حافظ على W13، موضع القائمة، لا JSON/PII في Bundle. |
| NAV18 + G3-06 | جزئي | AutoMirrored للرجوع؛ وصف زر + «إجراءات المشرف»/«إضافة سريعة»؛ احترام LocalReducedMotion في QuickAddSheet بلا delay أو motion عند التخفيض. إبراز More والهوية وإعادة التصميم الشاملة مؤجلة للمراحل 4/5. |
| NAV19 | قبول | اختبارات سلوكية لكل عقد ومصفوفة الأدوار وCompose/Instrumentation، لا اكتفاء بوجود tokens أو نجاح APK. |

### G3-04 — تنظيف الكود الميت (قرار مقترح مشروط)
- Gemini وجد على a6c8d7ca عدم وجود مستدعين إنتاجيين لـ moreSections/NavigationContract/ui/Navigation.kt وفرع PROGRAM المكرر. Graphify جزئي في 21 ملفًا؛ أعد Graphify query + rg على كامل checkout 2.91.25، بما فيه scripts/tests/onboarding والروابط الديناميكية.
- احذف ui/Navigation.kt والفرع المطابق فقط عند ثبوت انعدام الاستعمال وعدم فقد سلوك. بالنسبة لـ moreSections، اجعل drawerItems الفعلي مرجعًا واحدًا ثم احذف الازدواجية إن لم يعد هناك مستدعٍ حقيقي. **لا تحذف NavigationContract تلقائيًا:** إن كانت صالحة لتوحيد dispatcher الجديد فأعد استخدامها بدل إنشاء طبقة إضافية؛ وإلا احذفها بعد نقل الاختبارات إلى السلوك الفعلي.
- حدّث navigation-contract-check.py والاختبارات في نفس تغيير التنظيف، لا تعطّل gate ولا تحذف فحصًا أمنيًا. ليس مطلوبًا تنظيف كل المشروع.

## 2. SP — خلل التثبيت والترحيل الشهري (حزمة مستقلة حرجة P0/P1)
### الأدلة وحدودها
- التحقيق المرسل من المالك يذكر أن خطة شهر ديسمبر 2026 (50 صفحة) تبدأ القمر:9 رغم آخر تثبيت النبأ→الناس:6 بتاريخ 25 نوفمبر. rc171_next_quran_location يعيد NULL عند نهاية الاتجاه؛ rc152_roll_tathbit_months_core يستعمل COALESCE(next, old range start) فيرجع إلى النطاق السابق. هذه نتيجة تحقيق قاعدة البيانات المرسلة، لا إعادة فحص حي في هذه الجلسة. يجب قراءة pg_get_functiondef والتواقيع والصلاحيات وcron من الإنتاج read-only قبل إعداد migration، وعدم تطبيق نسخة تاريخية من RPC فوق الوظيفة الحية.
- تحقق المصدر a8b1e91: HalaqatiRepository.kt:2210–2395 يعزل progressRecitations داخل فترة الخطة، ويعتمد activity assignment للحفظ/السرد فقط، last التثبيت من الشهر الحالي، guardAssignmentAfterLastRecitation للحفظ فقط؛ activityAssignmentFromAnchor:1875–1943 يستعمل nextLocation ويعود null عند النهاية، fallback للمدى القديم يخص hifz/review/sard. SmartPlanActivityRules.kt: nextLocation وterminalSurah يفرّقان الاتجاهين؛ التثبيت العكسي قد يشمل الفاتحة خلافًا للحفظ والسرد. لا تغير nextLocation العام إلى wrap.
- مصدر تاريخي: source/migration/20260929_v2502_rc15_2_tathbit_core_monthly.sql يعرّف نموذج خطة تثبيت شهرية وguard؛ ليس دليلًا أن جسم RPC الحالي مطابق. افحص rc39 وما تلاه والنسخة الحية.

### SP01 — مصدر واحد لمقرر التثبيت
استخدم resolver التثبيت الحالي/المشترك في repository/engine مع عقد واحد للورد اليومي والورد التالي والبطاقة والجلسة وملف الطالب وولي الأمر. اخر نشاط صحيح مطابق للطالب/النشاط/العضوية المسموح بها واتجاه الخطة، تاريخ <= يوم الحساب، بوابة الجودة الحالية. دعم legacy review_far فقط حين يثبت أنه تثبيت للطالب/الخطة، لا تخلط مراجعة الحفظ العام. حافظ على الخطة اليدوية/نطاقها/بداية الدورة الصريحة ولا تتجاوز blockedByRetry أو milestone أو تعديل معتمد. لا تعتمد max التاريخ أو آخر UUID عشوائيًا؛ tie-break ثابت. لا تعتمد صفحات الشهر السابق في الإنجاز الحالي.

### SP02 — منع الرجوع غير المقصود
حلّ السبب في resolver التثبيت لا نسخ guard الحفظ حرفيًا: قارن الموضع في اتجاه السور الصحيح ومعرف/حدود الدورة، لا ترتيب صفحات رقميًا فقط. التكرار عند عدم اجتياز الجودة أو إعادة تسميع مقصودة صحيح ولا يمنع. آخر نهاية داخل آية/صفحة أو سور متعددة يجب حسابها عبر QuranCore/QuranMetadata. لا تعرض النطاق القديم عند عدم وجود next؛ اختبر توافق نفس snapshot في كل الشاشات.

### SP03 — قاعدة دورة التثبيت المقترحة للمالك
- التثبيت الشهري المستمر يختلف عن الحفظ والسرد وعن خطة تثبيت ذات نطاق ثابت. افصل هدف الشهر عن نهاية دورة التثبيت. إذا كانت سياسة الخطة تثبيتًا دوريًا مستمرًا (تحقق من الإعدادات القديمة، default مقترح لهذه الخطط فقط)، عند بلوغ الحد النهائي يبدأ **الورد التالي** دورة جديدة من أول الحد المصرح حسب الاتجاه: كامل المصحف forward الناس:6→الفاتحة:1؛ reverse_surahs_forward_ayahs الفاتحة:7→الناس:1. لا تغير اتجاه الآيات داخل السورة. لنطاق ثابت محدود غير دوري: اكتمال/انتظار تحديد نطاق جديد؛ لا wrap تلقائي ولا توسيع خارج المحفوظ.
- عند بلوغ نهاية الدورة وسط الشهر: ثبت اكتمال الدورة وحدد بداية الورد التالي، لا تنشئ شهرًا جديدًا أو ترجع العداد الشهري للصفر. إن بقي هدف الشهر فاستمر من الدورة الجديدة دون مضاعفة الإنجاز؛ إن اكتمل الهدف احترم إعداد الاستمرار الفعلي ولا تجبر وردًا آخر. لا تجمع نطاقًا يعبر نهاية المصحف في start/end واحد؛ اعرض نطاقًا صالحًا إلى النهاية ثم الورد التالي، أو تقسيم معتمد إذا دعمه النموذج الحالي.
- يظل nextLocation العام NULL عند النهاية؛ resolve صريح بحالة NEXT / CYCLE_COMPLETE / NEEDS_SCOPE / RETRY حسب العقود الموجودة؛ لا COALESCE مع مدى الشهر السابق. اختر أقل تمثيل يثبت التمييز بين الدورة والنطاق الشهري. لا تفرض schema جديدًا قبل فحص settings/period_month/rolled_from وإمكانية reuse. لا تجعل بيانات طالب لم يختم/مداه غير مصحف كامل تبدأ الفاتحة/الناس بلا إذن.
- **المثال المتوقع** في الحالة المبلّغ عنها إن كان نطاق التثبيت المستمر كامل المصحف والاتجاه forward: آخر تسميع الناس:6، دورة سابقة مكتملة، ورد ديسمبر يبدأ الفاتحة:1؛ 0/50 إنجاز ديسمبر مشروع قبل تسجيل جديد. إن كان النطاق محدودًا أو الاتجاه مختلفًا تُطبق السياسة الفعلية. لا hardcode للطالب أو سورة القمر. هذا اختيار منتج مقترح، ليس حقيقة من تقرير Gemini.

### SP04 — آخر تسميع عبر الشهور دون تلوث الإنجاز
استعمل historical passing anchor لإسناد الورد مع عرض آخر تسميع فعلي (قد يكون غير مجتاز مع تنبيه واضح)، وmonthly recitations للإحصاء والهدف. احفظ سجلات نوفمبر والـ frozen results وsmart_plan_id الأصلي؛ لا تنقل التسميع للشهر الجديد أو تعيد حساب النتائج التاريخية عشوائيًا. bounded history/cache + invalidate على رصد/تعديل/حذف/مزامنة/ترحيل، دون طلب لكل طالب. اختبر offline وغياب التاريخ الموثوق والعودة من ديسمبر إلى نوفمبر.

### SP05 — حالة التأخر والتنبيهات
لا تحسب نقص صفحات أو ترسل إشعار تأخر استنادًا إلى نطاق غير صالح أو دورة مكتملة/تحتاج نطاقًا. أعد حساب expected/actual بعد تصحيح الخطة وفق أيام الجدولة والجودة؛ لا تعطل التنبيه الحقيقي لطالب متأخر. احترم timezone Gaza/تاريخ الجلسة وdedup؛ لا مجرد clamp أو إخفاء رقم.

### SQL-S01 — ترحيل ومعالجة البيانات الحالية
- استخرج تعريفات rc152_roll_tathbit_months_core وrc171_next_quran_location وwrapper/cron/guards والاعتماديات والتواقيع وRLS/grants. فحص تقرير dry-run للحالات غير المتسقة (NULL terminal/مدى قديم/اتجاه/تكرار خطة/تعارض anchor أو نطاق) دون عرض PII. لا تفترض أن الحالة الوحيدة اليوم هي الوحيدة غدًا.
- migration جديدة عبر آلية المشروع/CLI، تعدل أقل منطق مطلوب وتبقي guards/security/search_path/grants كما ينبغي؛ لا توسيع RLS، لا استدعاء anon جديد. ذريّة/idempotent/concurrency-safe بين cron والجهازين، unique month/scope حسب القيد الفعلي؛ احفظ target/schedule/quality settings/أرشيف سابق. يوم الشهر حسب عقد النظام وGaza، اختبر 30/31/فبراير.
- إصلاح خطط الشهر المتأثرة فقط بعد snapshot/preview ومراجعة النطاق الفعلي: لا DELETE للسجلات ولا نقل recitations ولا تعديل خطط فيها تسميع الشهر الجديد دون reconcile. أعد بناء حقول range_start/end (surah/ayah/page/line keys) المتسقة من anchor لا تعديل حقل واحد. لا تعمل rollback للبيانات الصحيحة؛ rollback دالة/نسخ احتياطي محدد واختبار تراجع. لا SQL إنتاج قبل موافقة المالك؛ إذا التنفيذ يدوي سلّم ملف migration منفصلًا مع SQL تحقق pre/post، سجل النتائج. انشر التوافق مع العملاء القديمة قبل APK أو نسّق الترتيب. راجع halaqati-web على المرجع الحالي وأنشئ patch parity منفصلًا في مستودعه عند التنفيذ؛ لا تدّع أنه أصلح في Android فقط.

## 3. SD01 — طلاب التثبيت داخل جلسة السرد (طلب المالك)
**المطلوب:** جلسة sard لحلقة مختلطة تبقى جلسة سرد؛ طالب general_hifz يرى «سرد» فقط؛ طالب tathbit يرى «تسميع التثبيت» وورد تثبيته فقط ولا يرى «سرد» ولا «لا يوجد مقرر حفظ». نفس الحضور والقائمة والملخص. لا جلسة ثانية إجبارية ولا نوع جلسة تثبيت جديد، ولا تغيير session.type.
**إثبات المصدر:** SessionWorkflowRules.kt: planKeysForSession(sard)={sard} وmatchesRecitation(sard,..) يقبل sard وحده، quickActivities(sard,tathbitStudent=true)=emptyList؛ CoreScreens.kt:2578 يمنع snapshotForActivity، 2890 تقريبًا SessionSmartPlanCard يعتمد planKeys، 2970–2990 إجراءات quickActivities. RecitationDialog.kt:476–482 قائمة الأنواع، 661–662 require(matchesRecitation)، 1051–1056 default sard دون اعتبار track. إذًا إظهار الزر وحده لا يكفي.
- عدّل العقد المشترك ليصبح student track + session scope/type + activity؛ استعمل TrackActivityPolicy.isTathbit (بما فيه legacy) وWorkModeRules. sard في حلقة حفظ عادية: eligible tathbit→tathbit؛ general_hifz→sard. لا تسمح للطالب العام بكتابة تثبيت لمجرد sessionType=sard، ولا للبرنامج/tilawah/lesson/test بتثبيت؛ لا broaden matchesRecitation عامة بما يفقد عزل النشاط. التاريخ/تعديل تسميع legacy يظل مقروءًا ووفق سياسة التحرير المعتمدة.
- مسارات UI كلها تعتمد العقد نفسه: quickActivities، planKeys per student، SessionSmartPlanCard، snapshotForActivity/plan selection، initialRecitationActivity/list/submit، last/eligibleLatest، حالة لم يسمع/ملخص. اختبر وجود/عدم وجود خطة، نطاق غير صالح، أكثر من خطة (W04 لا اختيار عشوائي)، تغيير track/عضوية، cached/offline. لا bypass للجودة/التحقق؛ إن لم توجد خطة، اسمح بالتسميع اليدوي فقط إن كان ذلك مسموحًا أصلًا في تثبيت tasmee؛ وإلا رسالة واضحة. لا تصنع خطة تلقائيًا.
- احفظ recitation.activity_type=tathbit وsession_id لنفس جلسة sard، smart_plan_id الصحيح لخطة التثبيت الشهرية مع phase_id=null وفق عقد rc15. لا تحويله إلى sard ولا إنشاء duplicate attendance. استخدم W01–W05 immutable quick-save/cache/outbox وidempotency وundo قبل الإرسال؛ لا تعديل queue/schema لمجرد الزر. تحقق من RPC/DB guards وrc_finish_session_v13 actual function قبل أي ترحيل إضافي؛ إن منع التثبيت داخل sard أصلح allowlist المشروطة فقط دون فتح أي نشاط آخر، ونسّق backward compatibility.
- تقارير الجلسة حسب session.type، الإنجاز/التقارير حسب activity_type؛ التسميع تثبيت يدخل تثبيت فقط ولا يزيد صفحات السرد/الحفظ/مراحلها. طالب مثبت سمع التثبيت يعد RECITED في جلسة اليوم ولا يُصنف لم يحفظ أو غائب عند الإنهاء؛ طالب لم يسمع تتبع القاعدة الحالية للحضور. لا تغيّر الإغلاق الليلي أو إعادة فتح الجلسة أو تفعيل التقييم للتربوي. افحص إحصائيات ولي الأمر وWeb parity.
- نموذج واجهة وظيفي (بيانات افتراضية):
  - رأس الجلسة: «جلسة السرد»؛ حضور/ملخص حالي بدون زيادة بطاقات.
  - طالب الحفظ العام: «السرد · ورد اليوم» ← زر «تسميع السرد».
  - طالب التثبيت: «التثبيت · ورد اليوم» ← زر «تسميع التثبيت»؛ عرض آخر تثبيت ونطاق/تقدم صحيح من SP، وعند الإكمال «اكتملت دورة التثبيت» فقط حين يكون صحيحًا.
  - حفظ محلي/مزامنة/حضور كما هو؛ لا زر سرد لطالب تثبيت، ولا رسالة مقرر حفظ لا علاقة لها به. RTL واللمس والحركة المخفضة وفق المكونات الحالية.

## 4. خريطة الملفات والحزم (لا تعدل إلا اللازم)
| الحزمة | المسارات الأساسية | التبعيات |
|---|---|---|
| 0 Baseline | AGENTS.md, docs/PROJECT_MEMORY.md, graphify-out, .github/workflows/halaqati-v29125-validation.yml, source/app/build.gradle.kts | verify HEAD/release/Actions, graphify query & full grep, baseline tests |
| A أمن التنقل | ui/navigation/RoleNavigationPolicy.kt, AppDestination.kt, NavigationContract.kt, ui/components/HomeShortcuts.kt, GoldenShell.kt, ui/AppViewModel.kt, ui/HalaqatiApp.kt | NAV01–04/07/15/G3-01/02؛ allowlist + scope؛ no RLS expansion |
| B دورة الحياة | MainActivity.kt, data/DeepLinkRules.kt, ui/HalaqatiApp.kt, ui/navigation/AddActionBus.kt, ui/screens/CoreScreens.kt, ui/screens/ManagementScreens.kt, push/NotificationHelper.kt | NAV05–09/14/G3-03؛ preserve P06,W08,W15 |
| C سياق الأدوار | data/WorkModeHolder.kt, HalaqaScopeStore.kt, ui/components/WorkModeUi.kt, ui/screens/ReportsAndTools.kt, DashboardScreen.kt, StudentProfileScreen.kt, ProgramDailyScreen.kt, ui/guardian/GuardianHomeScreen.kt, GuardianParityScreens.kt, SupervisorScreens.kt | NAV10–13/G3-05؛ verify W09/W10/W11 before changes |
| D UX وتنظيف | ui/components/GoldenShell.kt, QuickAddSheet.kt, ui/screens/StudentFollowUpScreen.kt, ReportsAndTools.kt, ManagementScreens.kt, CoreScreens.kt, ui/Navigation.kt, source/scripts/navigation-contract-check.py | NAV16–18/G3-04/06؛ no redesign |
| SP تثبيت | data/HalaqatiRepository.kt, plans/SmartPlanActivityRules.kt, SmartPlanEngine.kt, SmartPlanCoreState.kt, data/SmartPlanAlertRules.kt, actual plan UI callers, source/migration (new migration after live inspection) | SP01–05/SQL-S01; SQL and clients consistent, no destructive writes |
| SD سرد/تثبيت | ui/sessions/SessionWorkflowRules.kt, ui/screens/CoreScreens.kt, RecitationDialog.kt, actual TrackActivityPolicy definition and repo/SQL validators, session reports | SD01; use SP resolver, W01–W06 |
| E tests + release gates | source/app/src/test/.../navigation/*, data/DeepLinkRulesTest.kt, ui/sessions/SessionWorkflowRulesTest.kt, plans/SmartPlan*Test.kt, data/QuickSaveOutboxTest.kt, source/scripts/*, androidTest, benchmark | all current CI; refresh graph; no gate weakened |

## 5. مصفوفة اختبار إلزامية قبل الإصدار
| ID | السيناريو | النجاح |
|---|---|---|
| T01 | كل UserRole، active/approved/unknown وflag on/off | لا لوحة موظف لدور محدود ولا private route بلا صلاحية |
| T02 | مصحف محفظ/مدير/مشرف/ولي من كل نقطة وصول | route=mushaf، الحاسبة مستقلة، back صحيح |
| T03 | Reports→Students→Back؛ المانح يبدل التبويبات 10 مرات | أصل صحيح وسجل محدود |
| T04 | session_today، نطاق مدير، Back/gesture وحوار/transition | لا إعادة فتح قسرية، لا إنهاء أو حذف، استعادة موضع |
| T05 | student UUID صالح/غير صالح/غير مرتبط؛ cold/warm، repeat/rotation، auth | فتح المقصود مرة لكل حدث، لا focus مسموم، auth مستقل |
| T06 | notifications داخلية chat/student/text/invalid وpending 5 unread 0 | نفس الموجه وmarkRead، رقم صحيح |
| T07 | ولي طفلان وعضويتان، برنامج ثانوي، تبديل الحسابات/role/offline | حفظ سياق مرتبط فقط، لا حالة قديمة أو أعمدة مفقودة |
| T08 | REGULAR/PROGRAM/MIXED وquick-add سريع/logout | إذن صحيح، consume مرة واحدة، لا طلبات يتيمة |
| T09 | بحث عربي بالهمزة/تشكيل/طلابي، نتائج فارغة، RTL 320/360dp/كبر الخط/reduced motion | نتائج مسموحة فقط وحفظ حالة وعودة سليمة |
| T10 | تثبيت forward الناس:6/reverse الفاتحة:7، حدود محدودة، عدم وجود anchor | دورة صحيحة أو إكمال/احتياج نطاق؛ لا fallback قديم |
| T11 | نهاية الشهر مع تسميع سابق؛ 50 صفحة، هدف مكتمل/متجاوز، جودة فاشلة | فصل التاريخ عن الإنجاز، لا مضاعفة ولا إنذار زائف |
| T12 | cron مرتين وجهازان، plans بها/بلا تسميع حالي، تغير نطاق يدوي | idempotent/atomic؛ لا تكرار خطة أو فقد تاريخ؛ dry-run يطابق repair |
| T13 | sard mixed roster (40 طالبًا) وtathbit مع خطة/بدون/متعددة | سرد للعام فقط، تثبيت للمثبت فقط، ward صحيح؛ لا اختيار خطة عشوائي |
| T14 | تسجيل تثبيت في sard offline → reconnect → double tap/undo/reopen | سجل واحد، نفس session_id، plan_id صحيح، phase_id null؛ attendance محفوظة |
| T15 | إنهاء sard: تثبيت مسمّع/حاضر بلا تسميع/غير مرصود/غياب صريح | لا غياب أو not_recited لطالب أدى واجبه، حافظ على العقد السابق |
| T16 | خطط الطالب/الجلسات/ولي الأمر/تقرير Android وWeb | نفس الورد/anchor، تثبيت لا يرفع sard، لا اختلاف بعد sync |
| T17 | اختبارات المرحلة 1 و2 وSQL/RLS/Room/benchmark/device | لا regression؛ أثبت تشغيل الاختبار وعدم تخطي selector مفقود |

## 6. التنفيذ والتحقق والنشر
1. افتح AGENTS وproject memory وPonytail/Ponytail-review، Superpowers systematic-debugging/writing-plans/TDD/verification-before-completion، UI/UX Pro Max، Android Design، Frontend Design، Halaqati Motion Guidance، Graphify وMonitor حسب المتاح. سجل ما شُغّل فعلًا. لا تعدّ مجرد قراءة تعليمات تشغيلًا. استخدم graphify query محدودًا (NAV/WorkMode/recitation/tathbit/RPC) وrg caller check وbaseline، ولا dump graph.
2. أولوية P0/P1: صلاحيات G3-01 وحزمة SP وSD؛ نفّذ SP/SQL قبل SD إذا كان الورد يعتمد عليها، مستقلين في commits مع اختبارات؛ بقية A→B→C→D؛ دمج تغييرات الملفات المشتركة دون تعارض. لا merge أو نشر قبل E. لا تعد بناء التطبيق من الصفر.
3. RED tests → أقل fix → GREEN → integration → device/RTL/weak internet → review. استخدم نفس آلية آخر Actions ناجحة (راجع workflow/j logs والـ signed artifact؛ مرشح 2.91.25 مع validation خاص)، لا تعطّل أي workflow، لا ترفع heap، حافظ على التوازي والاختبارات والتوقيع. أعد Graphify بعد تعديل source وتحقق source_tree. تقرير أدلة لكل بند: FIXED / VERIFIED_ALREADY / DEFERRED / BLOCKED، مع commit/اختبار/نتيجة فعلية. لا تعتبر 18/18 للنسخة السابقة نجاحًا للمرحلة الثالثة.
4. SQL: فصل migration/repair review عن التطبيق؛ تحقق staging/transaction/permissions/rollback/after queries، ثم production فقط بعد الاعتماد؛ تحقق parity Web بفرع مستقل؛ لا وصول لبيانات إنتاج داخل tests. إصدار Android بتوقيع وآلية تحديث معتمدة فقط بعد تحقق المرجع والنشر الفعلي وmanifest/signature. إذا تعذر جهاز/SQL أو release verification قل ذلك ولا أعلن اكتمالًا.

## 7. قرارات تحتاج اعتماد المالك قبل كتابة الكود
- التثبيت المستمر المتكرر كامل المصحف: بدء دورة جديدة من بداية الاتجاه بعد terminal، بينما النطاق المحدود غير الدوري يتوقف. هذا اقتراح منتج صريح؛ لا ترحيل بيانات قبل تأكيده أو وجود سياسة حالية موثقة مطابقة. اختر نطاق/اتجاه حقيقي لكل خطة.
- STUDENT: السماح بعرض شخصي محدود فقط عندما يكون العقد والصلاحيات موجودين بالفعل، وإلا fail closed؛ UNKNOWN fail closed. لا ميزة طالب جديدة.
- تنظيف G3-04 مشروط بإثبات عدم الاستعمال على 2.91.25 وإبقاء الاختبارات/العقود. استخدام NavigationContract إن أمكن بدل طبقة جديدة.
- طلب SD01 ثابت من المالك: تفعيل تسميع التثبيت في جلسة سرد للطالب المثبت دون تغيير نوع الجلسة أو عدادات السرد.
- لا إعادة ترتيب تبويبات عامة أو إعادة تصميم شاملة في Phase 3؛ هذه قرارات مؤجلة للمرحلتين 4/5.
**حالة هذه الوثيقة:** خطة مرفوعة فقط؛ لا تعديل Kotlin/SQL، لا تطبيق migration ولا build/release. مصدر أدلة Supabase المباشرة هو التحقيق المرسل، ولم يُعاد تشغيله في هذه الجولة. لا اختبارات جديدة أو Graphify CLI هنا. 
