# حلقاتي Android — المرحلة الرابعة المنقحة
## Design System Refinement & Safe Association Management
**2026-12-01 | القرار ACCEPT_WITH_CHANGES | خطة تنفيذ معتمدة النطاق للمراجعة، مؤجلة حتى إغلاق G0 | 2.91.27 مقترح (versionCode أعلى من آخر مرشح فعلي).**

> للمنفذ: استخدم Superpowers writing-plans / executing-plans / TDD / systematic-debugging / verification-before-completion وPonytail + Ponytail-review؛ راجع AGENTS.md وProject Memory. لا تنفيذ قبل G0. هذه الوثيقة فقط، لا تغيير مصدر أو SQL أو نشر.

## 0. المصادر والمرجع
- خطة ChatGPT الأصلية DS01–DS27 بتاريخ 1 ديسمبر، وتقرير المالك المرفق Halaqati Phase4 Gemini Independent Review.md (مراجعة مستقلة على 10af41f4، 140 ملف UI وفق التقرير، 386/389 مطابقون حسب فحصه؛ الثلاثة workflows نُقلت عمدًا). التقرير لم يشغّل CLI/Gradle/device ولم يفحص الإنتاج. لا ندّعي إعادة فحص كل ملف مستقلًا.
- [المرجع المفحوص](https://github.com/syounis212004-sys/halaqati-app/tree/10af41f4b4791043dc0cd7f64a2f57de435a203f)؛ [حزمة المراجعة](https://github.com/syounis212004-sys/halaqati-app/tree/export/phase4-review-10af41f4)؛ [بناء المرحلة الثالثة](https://github.com/syounis212004-sys/halaqati-app/actions/runs/46665050995) كان in_progress عند المراجعة؛ لا يُعتمد رقم run إذا خلفه run أحدث ناجح على رأس الفرع.
- Graphify 0.9.121: 7347 nodes / 19422 edges / 825 files؛ coverage.source_tree=87a31f668f0cb219797c3f664e5aac08a30abb5a؛ المصدر الحالي=40642cb24cee6ee9d3399ead24cd5feb4b6518a5؛ mismatch مؤكد. نجاح job Graphify لا يثبت حفظ الفهرس النهائي. 21 parser-warning files. لم نشغل CLI في هذه الجولة؛ اقرأ Graphify أولًا عند توفر checkout، ثم تحقق من callers الفعليين.
- [المرحلة الأولى](phase-01-performance-stability.md)، [الثانية](phase-02-workflow-optimization.md)، [الثالثة](phase-03-navigation-cognitive-load.md)، سجلات المراجعة السابقة محفوظة. هذه مرحلة UX ديسمبر لا مرحلة v1.2 المسماة phase_four في SQL التاريخي.

## 1. قرار المقارنة والدمج
اعتماد توحيد المكونات القائمة تدريجيًا بدل إعادة كتابة التصميم أو تعديل عشرات الشاشات؛ Gemini أدق في تحديد مواضع المصدر، وخطة ChatGPT أوسع في تغطية الشاشات ومعايير القبول. نحتفظ بالأهداف والاختبارات لجميع DS01–27، ونحول إعادة التصميم واسعة النطاق إلى تحقق فقط. لا ترحيل 441 موضعًا إلى NourCard (342 Card +99 ElevatedCard وفق Gemini؛ الأرقام جرد نصي وليست call graph). DS02 مكتمل كأساس الخطوط لا كضمان عدم قص النص. هناك 9 ACCEPT، 10 PARTIAL، 1 ALREADY_DONE، 7 DEFER وفق مصفوفة التقرير. G0 شرط مسبق، ثم ثلاث حزم A/B/C. بندا المالك DS28–29 إلزاميان داخل A، وحذف الجمعية استثناء وظيفي/خادمي محدد وليس تفويضًا عامًا بتغيير البيانات أو RLS. إذا تعذر إثبات مسار خادمي آمن، لا تعتبر المرحلة الرابعة كاملة ولا تشحن زر حذف غير عامل.

## 2. G0 — إغلاق المرحلة الثالثة والتحقق التراكمي
| مجموعة | حالة آخر مرجع | شرط عدم الانحدار |
|---|---|---|
| P01–P08,P10,P12–P14,P16,P19 | موجودة برمجيًا؛ بناء 2.91.24 و2.91.25 ناجح سابقًا، لا قياس ميداني | مزامنة single-flight، الكاش الفوري، Room atomic، عزل الحساب، مؤشرات غير مزيفة |
| P09/P11/P15 | مؤجلة بالقياس | لا تحسينات تخمينية |
| P17–P18 | benchmark opt-in؛ G4-05 عطل محدد | أصلح قبل قياس baseline؛ لا selector اختياري يخفي الفشل |
| W01–W15 | مرشح 2.91.25 ناجح 18/18، عقود موجودة؛ التشغيل الواقعي يحتاج دليلًا | حفظ/undo ذري، immutable request، عدم تكرار، حضور مشروط، نطاق الخطة والابن، حفظ مسودة، فلاتر وعودة، تعارض جهازين |
| NAV01–19/G3 | تنفيذ جزئي على 10af41f4؛ لا اعتماد كامل | كل دور وصلاحية، back stack، deep links، account scope، filtered navigation، fail closed |
| G4-08/NAV03 | تحققنا من HalaqatiApp.kt:542: home default else DashboardScreen | إغلاق صريح STUDENT/UNKNOWN قبل Phase4؛ لا لوحة موظف، لا warmup غير مصرح، مسار طالب ذاتي فقط إذا عقده قائم؛ UNKNOWN fail closed. اختبار router وauth والـdeep link، لا ادعاء تسريب بيانات إنتاج من static فقط |
| SD01 | قواعد تثبيت طالب التثبيت داخل sard موجودة حسب المصدر/التقرير؛ اختبارات فعلية لازمة | نفس session_id، نشاط tathbit لا sard، عدم خلط الحسابات والحضور |
| SP01–SP05/SQL-S01 | لا دليل إتمام خادمي؛ الحزمة المفلترة لا تكفي لإثبات غياب migration من المستودع أو الإنتاج | راجع المصدر الكامل والدوال الحية read-only والledger؛ استكمل على المرحلة الثالثة لا في التصميم؛ وثق الترحيل/الإصلاح والتحقق؛ لا إعادة تشغيل SQL قديم أو تغيير الإنتاج دون موافقة صريحة |
- [ ] أثبت commit أخضر نهائي للمرحلة الثالثة، versionName/versionCode وartifact/signature، run كامل (ليس نجاح graph وحده).
- [ ] أغلق G4-08 وSP/SD وفق الخطة الثالثة مع نتائج الاختبارات؛ لا تعتبر عدم توفر صلاحيات قاعدة البيانات إتمامًا.
- [ ] bootstrap/status ثم graphify update . وsnapshot؛ تحقق تطابق source_tree مع git tree؛ query محدود لكل حزمة (UnifiedCards→callers، SegmentedTabs، OrgScreen→association lifecycle/RLS، JourneyBenchmarks→RoleNavigationPolicy). لا dump graph.
- [ ] أثبت baseline للرحلات والأداء؛ أصلح G4-05 كشرط للقياس (commit اختبار معزول في C أو قبل baseline، لا إعادة إصلاحه).
- [ ] افتح فرع Phase4 من آخر commit أخضر ومفهرس، لا main القديم أو export. لا بدء تنفيذ هذه الوثيقة الآن.

## 3. مصفوفة DS01–DS29 النهائية
| ID | قرار Gemini/الدمج | العمل الملزم أو التحقق | الحزمة |
|---|---|---|---|
| DS01 | ACCEPT | ألوان دلالية فعلية وثيمات، لا palette جديد؛ G4-03/07 | A |
| DS02 | ALREADY_DONE + audit | CairoTypography.kt:59–75؛ لا إعادة كتابة Cairo/Amiri؛ اختبر fontScale 1/1.3/2 والأسماء | B |
| DS03 | PARTIAL | HalaqatiUiTokens موجودة؛ إصلاح TouchTarget المثبت دون تضخيم القوائم | B |
| DS04 | ACCEPT | توحيد UnifiedCards بالتفويض مع الحفاظ على signatures | A |
| DS05 | PARTIAL | NourButton قائم؛ تدقيق أزرار التأكيد/الحذف/busy دون wrappers | A |
| DS06 | ACCEPT | ArrowBack AutoMirrored + أوصاف أيقونية، لا عكس المصحف | B |
| DS07 | PARTIAL | حالات no data/0/empty/error/local؛ إصلاح مثبت فقط، لا إعادة بناء EmptyState ونظائره | C |
| DS08 | PARTIAL | IME/insets/إغلاق المسودة، دون تغيير W08 أو حقول التسميع | B/C |
| DS09 | ACCEPT | SegmentedTabs واحتفاظ الفلاتر | B |
| DS10 | DEFER redesign | الرئيسية تدقيق تباين TodayHero وصلاحيات، لا rearrange | A/C |
| DS11 | DEFER redesign | الطلاب: اختبر الأسماء الكاملة/scroll، إصلاح قص مثبت فقط؛ لا ورد صفر | C |
| DS12 | DEFER redesign | الجلسات: حفظ الكثافة والضغطات والملخص المصغر، لا تغيير إنهاء الجلسة | C |
| DS13 | DEFER redesign | التسميع: حماية W01–W08، V2 وحفص والحقول الحالية؛ IME فقط عند عيب مثبت | C |
| DS14 | DEFER redesign | المصحف: لا تغيير engine/marks/cache/خط/ألوان دلالية؛ regression فقط | C |
| DS15 | PARTIAL | أيقونة RTL وحالات الخطة دون تعديل الحساب أو clamp | B/C |
| DS16 | PARTIAL | ألوان EntityKit/زخارف Girih؛ OrgScreen DS28 وDS29 إلزاميان | A |
| DS17 | DEFER redesign | البرامج: اختبار العزل وعدم ظهور حقول حفظ غير مناسبة | C |
| DS18 | PARTIAL | اختبار Slider null/1–5 وعدم حفظ أثناء تمرير رأسي؛ semantics عند الحاجة | B/C |
| DS19 | PARTIAL | إصلاح بطاقات ولي الأمر وReducedMotion للمانح؛ صلاحيات دون تغيير | A/B |
| DS20 | DEFER redesign | التقارير/المخططات/PDF: تباين وتمرير فقط | C |
| DS21 | PARTIAL | GoldenShell/AwardsScreen: إصلاح تباين مثبت، بقية الشاشات تحقق، onboarding لا إعادة تصميم | A/C |
| DS22 | ACCEPT | ContrastTest STATUS_LIGHT/DARK وEntityColors والثيمات الخمسة | A |
| DS23 | ACCEPT | 320/360/393–430/600dp، orientation وfontScale 2؛ إصلاح قص مثبت | B |
| DS24 | ACCEPT | ReducedMotion للثلاثة ملفات، لا نظام حركة جديد | B |
| DS25 | ACCEPT | إصلاح benchmark + matrix اختبار | C |
| DS26 | ACCEPT | CI آخر أخضر، جميع jobs/check IDs/signing محفوظة | C |
| DS27 | ACCEPT | أدلة قبول وGraphify/مرشح موقع، لا نشر قبل اعتماد | C |
| DS28 | OWNER / إلزامي | كلمة «مسؤولون» كاملة في الهيكل الإداري | A |
| DS29 | OWNER / إلزامي P0 data safety | خيار «حذف الجمعية» فعال وآمن للمسؤول العام، حفظ الحلقات والمراكز وكل السجلات والروابط | A مستقل وظيفيًا |

## 4. A — البطاقات والتباين وإدارة الجمعية
### A1 / G4-01,G4-02
- [ ] قارن ui/screens/UnifiedCards.kt وui/guardian/UnifiedCards.kt الستة overloads وكل parameters/callers. guardian يتجاهل shape، يفرض حدًا في الفاتح، ولا يراعي NourDepth.Row حسب التقرير. baseline screenshots وRED tests للفروق (shape صريح/افتراضي، clickable/nonclickable، enabled، border صريح/افتراضي، elevation/colors، Row، light/dark).
- [ ] استخرج أقل تنفيذ مشترك في ui/components/UnifiedCardsImpl.kt أو إعادة استخدام مكافئ قائم؛ دع الدوال الحالية تفوّض إليه بأسماء واضحة، لا recursive overload أو ambiguity مع Material. حافظ على signatures/defaults/semantics وNourButton والتوافق؛ لا تبديل 441 مستدعيًا إلى NourCard أو دمج EntityCard/BorderedCard لمجرد الاسم.
- [ ] GREEN compile + tests + Preview لولي الأمر وبقية الأدوار. مراجعة Ponytail بعد كل diff. تقدير ~30 سطرًا ليس شرطًا؛ الاكتمال أهم.
### A2 / G4-03,G4-07
- [ ] جرد 66 hex في 11 ملفًا بحسب Gemini (أعد الجرد عند المرجع الجديد). الأولوية EntityKit, GoldenShell, TodayHero, AwardsScreen, DonorScreen؛ استبدل فقط الألوان التي تفشل contrast أو تخالف theme contract. راعِ alpha/gradient actual composite/background، الخمسة ثيمات والـdark، لا تغيير جميع literals.
- [ ] احتفظ بألوان Girih/Mushaf/التلاوة المقصودة ما لم يثبت عيب بصري مستقل؛ لا تعديل engine، cache، علامات الكلمات، خط المصحف. اللون لا يختصر معنى الغياب أو الخطأ أو المزامنة.
- [ ] وسّع ContrastTest.kt لأزواج HalaqatiPalette.textPairs() وSTATUS_LIGHT/DARK وEntityColors (النص فوق الخلفية الفعلية؛ 4.5:1 عادي، 3:1 للنص الكبير حسب المعيار، عناصر UI الضرورية 3:1). اختبار ثيمات مخصصة ولقطات HalaqaCardPreview/PremiumUi/guardian. 
### A3 / DS28 — «مسؤولون»
- الدليل المباشر: صورة المالك لشاشة الهيكل الإداري؛ OrgScreen.kt:396 OwnerHero يستعمل OrgStat("مسؤولو جمعيات", ...)؛ OrgStat:448–453 يضع label في maxLines=1 داخل أربع أعمدة موزونة. صيغة الإضافة «مسؤولو جمعيات» صحيحة نحويًا كعبارة كاملة، لكن الواجهة تظهر «مسؤولو» وحدها. المطلوب تسمية مستقلة حرفيًا «مسؤولون» بدل العبارة الطويلة.
- [ ] استبدال النص في OwnerHero فقط، إبقاء العدد r.associations.sumOf { it.admins.size } كما هو؛ لا تعديل طريقة الحساب أو صلاحيات المسؤولين. تحقق من كامل الحروف بصريًا وsemantics عند 320/360dp وfontScale 1/1.3/2؛ إذا استمر القص اسمح التفافًا/تخطيطًا تكيفيًا محدودًا للمؤشر بدل تصغير النص أو قص النون. حافظ على ارتفاع Hero المناسب. لقطة المالك تظهر احتمال تداخل عنوان «إدارة النظام» مع الأعلى؛ تحقق من scroll/insets واصلح فقط إن أعيد إنتاجه، لا اعتباره عيبًا مؤكدًا.
### A4 / DS29 — حذف الجمعية مع حفظ البنية (استثناء وظيفي بإذن المالك)
- دليل المصدر المباشر: OrgScreen.kt:181 يستدعي AssociationCard فقط onEdit/onOpen؛ 458–474 قائمة النقاط الثلاث تحوي «تعديل البيانات والشعار» و«إدارة الجمعية ومسؤوليها» فقط؛ 310–312 الحذف الموجود يخص centers وليس associations. loadOrg:61–94 يعتمد association_id وis_platform_owner؛ OrgRoot:183+ يعرض الحلقات التي association_id=null. لا مسار حذف جمعية UI على المرجع.
- يوجد أصل سابق مهم: source/migration/proposals/phase_four_association_retirement.sql هو REVIEW-ONLY، logical retirement مع retired_at/status=suspended، private ledger وprivate SECURITY INVOKER retire_association(uuid)، ممنوع من authenticated/anon، يعتمد payment FK RESTRICT وindependent-scope RLS؛ ليس RPC جاهزًا. fixture source/migration/tests/phase_four_association_retirement.sql يحفظ IDs والعلاقات والدفعات ويختبر retry ورفض غير المالك والتعارض؛ ليس إثبات RLS إنتاج. source/migration/proposals/phase_four_independent_scope.sql كذلك review-only. لا إعادة تطبيق المقترح القديم أو افتراض schema الحالي. لا generic deleteConfirmed("associations",...) ولا hard delete مباشر ولا service key في العميل.
- [ ] G-ORG prerequisite: Graphify ثم callers/RPC/FK/triggers/policies/permissions/read-only live catalog، ledger والترحيلات المطبقة، ربط دفعات/مراكز/حلقات/برامج/طلاب/عضويات/حسابات/إسنادات/جلسات/تسميع/خطط وأولياء الأمور. تحقق من API موجود آمن أولًا. الهدف حذف من القائمة النشطة وفصل الكيانات لا محو تاريخ الجمعية المالي. اعتماد retirement المنطقي كأقل حل آمن مقترح؛ لا حذف مادي إذا يحطم FK أو تاريخًا.
- [ ] استعمل backend قائم إن ثبت أنه ذري/idempotent وآمن وصالح لجميع الأدوار؛ وإلا استخرج migration جديدة صغيرة من المقترح بعد مطابقة الإنتاج وstaging full schema. owner-only (active, approved, unfrozen, platform owner) enforced server-side، grants/search_path مقيدان، anon denied، عدم مساواة NULL tenant مع NULL tenant. افحص locks/concurrency على staging، recheck authorization inside transaction؛ لا إسنادات تُزال تلقائيًا عند تضارب cross-scope، أوقف العملية برسالة عربية واضحة واطلب معالجة مدروسة. حفظ سجل تدقيق داخلي غير قابل للوصول لعميل غير مصرح. لا DDL/repair/production apply قبل موافقة مستقلة؛ سلم SQL وpre/post/rollback إن لزم.
- [ ] UI: onDelete اختياري في AssociationCard يستدعي تأكيدًا باسم الجمعية في قائمة النقاط الثلاث للمسؤول العام فقط، real ID nonblank لا fallback الوهمي. نص «حذف الجمعية؟ ستبقى المراكز والحلقات والطلاب والمحفظون والمشرفون وبياناتهم، وتصبح الأطر مستقلة. لن تُحذف سجلاتهم.» زر إلغاء/حذف باللون الدلالي، busy guard ومرة واحدة؛ لا إجراء نهائي offline أو queue destructive. لا نجاح قبل ack خادمي مؤكد؛ فشل/انقطاع بعد إرسال: reconcile مع الخادم ثم retry idempotent لا duplicate. لا توسعة صلاحيات بمجرد UI.
- [ ] بعد نجاح مؤكد: refresh once + account scoped invalidation، العودة لقائمة الهيكل، الجمعية المختارة تختفي من كل selectors النشطة، العدادات تتحدث، المراكز والحلقات والبرامج المستقلة تظهر وتظل قابلة للإدارة والربط من جديد. OrgScreen loadOrg حاليا لا يظهر المراكز المستقلة ككيانات منفصلة بوضوح في root branch؛ تحقق وأضف أقل عرض لازم إذا كانت مخفية، دون إزالة center_id أو تفكيك البنية. حافظ على كل الروابط والـIDs، السجلات المالية، صلاحيات إسناد مباشر، وخصوصية غير المرتبطين. أرشيف مالي ليس قائمة جمعية نشطة؛ لا تغيير دور حساب أو حذف مستخدم لمجرد الحذف.
- [ ] اختبار جمعية فارغة مثل صورة المالك، جمعية بها مركز/برنامج/طلاب/معلم/مشرف/ولي متعدد/مدفوعات/تسميع وخطط، جمعية أخرى غير متأثرة، cross-scope رفض بلا partial write، owner مقابل admin عادي/guardian/anon، إلغاء/ضعف اتصال/retry/double tap/rotation/تبديل حساب، إعادة تسجيل دخول وأجهزة أخرى، اختبارات RLS actual authenticated roles وليست fixture owner فقط. تحقق pre/post counts وIDs، view filters، cache/outbox. لا release مع زر ميت أو حذف غير آمن؛ إذا backend غير متاح سجل BLOCKED وابقِ نشر Phase4 غير معتمد. لا ترحيل DB متعلق بالتصميم غير DS29، ولا SP SQL هنا.

## 5. B — اللمس وRTL والتكيف والحركة
- [ ] G4-04: SegmentedTabs.kt:48–50: height(44.dp) → heightIn(min=HalaqatiUiTokens.TouchTarget) مع قياس touch target الفعلي وعدم قص نص fontScale=2؛ راجع RTL وموقع selected indicator. ReducedMotion snap/without animation، اقرأ State داخل lambda offset { IntOffset(...) } فعليًا (لا قراءة x مسبقًا في composition؛ offset اتجاهي RTL كما العقد، لا absoluteOffset دون دليل). RED/GREEN Compose test 320dp وRTL وtab selection/semantics؛ لا إعادة كتابة الفلاتر.
- [ ] G4-06: RubStar.kt وDonorScreen.kt وSegmentedTabs.kt فقط، احترام LocalReducedMotion؛ InfiniteTransition لا يستمر عند التخفيض (لا tween(0) loop). اختبر الحالة الثابتة والعودة normal؛ لا motion engine. SmartPlanPhasesUi.kt:109 Icons.AutoMirrored.Filled.ArrowBack؛ contentDescription مناسب؛ لا عكس رموز المصحف.
- [ ] Cairo/Amiri لا تغيير scale؛ 320/360/393–430/600dp وlandscape وfontScale 1/1.3/2، RTL، TalkBack، 48dp touch، أسماء عربية طويلة؛ تحقق من keyboard/IME والرجوع والتأكيد. لا إعادة ترتيب القوائم أو نقل وظائف المرحلة الثالثة. Slider: null != 0، 1–5، عدم حفظ بالتمرير العمودي، onValueChangeFinished بعد touched؛ اختبار جهاز ولا تغيير EducationScoreRules.

## 6. C — اختبار وبناء واعتماد
- [ ] G4-05: JourneyBenchmarks.kt:66–69 يستخدم openDrawerRoute("الطلاب") للثلاثة أدوار بينما المحفظ "طلابي". صحح بحسب fixtureRole الفعلي أو stable semantics selector قائم (الأقل تغييرًا)؛ لا تغيير نص UI لأجل test. تحقق من signatures؛ تأكيد route required لا skip؛ run فعلي admin/supervisor/teacher، opt-in benchmark موجود، baseline قبل/بعد على نفس الجهاز والبيانات والإصدار.
- [ ] اكتب RED ثم GREEN للعيوب المثبتة، أعد الاختبارات بعد refactor. لا ادعاء قياس من نجاح compile أو static gate. قياس first useful local content، frame timing/jank، ضغطات 40 طالبًا والطلبات على نفس ظروف الشبكة؛ لا ادعاء نسب تحسين بلا أرقام.
| ID | السيناريو ومعيار القبول |
|---|---|
| D4-T01 | 40 طالبًا/scroll/عودة: نفس الموضع ولا ضغطات إضافية أو طلبات لكل طالب |
| D4-T02 | حفظ/undo/double tap/weak network/offline: سجل واحد وبيانات محفوظة، صريح attendance preserved |
| D4-T03 | أدوار وdeep links/account swap: لا وصول غير مصرح، لا state قديم |
| D4-T04 | سرد مختلط وورد تثبيت صحيح، no plan/complete/0 distinct، لا clamp يخفي الخطأ |
| D4-T05 | MushafMarkRenderingTest/DkHitAccuracyTest/DkRenderCostTest/ZoomPinchTest/TilawahScoreV2Test/TilawahMarksTest: لا تغيير العلامات أو cache أو العقود |
| D4-T06 | UI RTL/320/360/600dp/large fonts/long name/48dp/IME/Back: لا قص أو overlap، DS28 النص كامل |
| D4-T07 | ContrastTest + guardian/screens Card shape/border/depth/click/5 themes/dark؛ HalaqaCardPreviewTest |
| D4-T08 | zero/no data/loading/local/synced/error/filtered: لا أرقام مختلقة ولا حجب الكاش |
| D4-T09 | EducationRatingSlider: لا حفظ عند scroll، 1–5/null وsemantics وReducedMotion |
| D4-T10 | ReportStudioScrollTest/ReportScopeRulesTest/ProgramStageRulesTest/SmartPlanUiRulesTest/SmartPlanHealthRulesTest (تحقق الأسماء الموجودة)؛ لا تغيير export |
| D4-T11 | OnboardingDeviceTest/OnboardingVisualTest/OnboardingContentTest؛ لا تغيير مشاهد فعلية |
| D4-T12 | benchmark required route للثلاثة أدوار وreduced motion tabs/RubStar/Donor |
| D4-T13 | DS29 empty org + populated org، all preserved IDs/counters/payment archive، no cross-tenant access |
| D4-T14 | DS29 confirm/cancel, owner-only/server denial, failure/retry/concurrent edits, offline no mutation, real rebind |
- [ ] CI: اقرأ آخر workflow أخضر للمرحلة الثالثة وjobs actual (لا تعتمد عدّ 16 YAML jobs من Gemini مقابل 18 execution checks في 2.91.25). حافظ على job IDs/check names/required status، branch conditions وconcurrency non-cancelling، Java/Gradle/heap 4096MiB حسب baseline، المرايا المعتمدة، SQL six gates وsource gates/compile/test/lint/Room/device/graph/design/unified/signed/candidate/knowledge. أضف الاختبارات في jobs القائمة بلا أسماء متداخلة ولا تعطيل ولا زيادة heap. افحص actual logs للفشل. اجعل اختبار retirement fixture ضمن lifecycle gate إذا لزم، لا ادعاء تحقق RLS كامل من fixture فقط.
- [ ] graphify update . + snapshot + exact source tree match، Project Memory concise، signed artifact verified same signer/version/update compatibility، لا rebuild للنشر دون سبب، لا public rollout قبل اعتماد. سجّل APK/run/commit/test result.
- [ ] سجل قبول لكل DS/G4: FIXED / VERIFIED_ALREADY / DEFERRED / BLOCKED، test evidence + commit + limitation. 27 بندًا أصلية + بندا المالك = 29. لا release مع G0 أو DS29 غير مغلق؛ DEFER redesign لا يعني حذف الاختبار.

## 7. حدود وقرارات المراجعة
- 3 حزم تنفيذ A/B/C + G0؛ DS28 تصحيح نص مثبت، DS29 وظيفة مع حماية بيانات. لا إعادة كتابة App/UI أو مكتبات أو ميزات جديدة؛ لا تغيير Room/outbox/SmartPlanEngine/MushafEngine/Onboarding/RecitationDialog behavior ضمن المرحلة البصرية. DS29 هو الاستثناء المحدد، SQL محتمل مشروط؛ لا ادعاء صفر ترحيلات.
- خطة Gemini هي أساس تضييق التنفيذ؛ نرفض تفسير DEFER على أنه إسقاط اختبارات الشاشات، ونرفض تفسير static review على أنه runtime/security leak proven. إصلاح G4-08 في الثالثة؛ G4-05 قبل قياس baseline لا مرتين. G4-01/02 دمج واحد، G4-03/07 دمج واحد، G4-04/06 لا تكرار.
- لم نشغّل graphify CLI أو Gradle أو محاكي أو Supabase حي في هذه المراجعة. لم ننفذ أو ننشر أي تغيير. قراءة مقترح retirement التاريخي واختباره ليست موافقة على تطبيقه. لا نسخ صورة المالك أو بيانات إنتاج إلى المستودع. مصدر التقرير Gemini المرفق محفوظ لدى المالك، هذه الوثيقة تسجل دمجه مع القرارات والأدلة.
