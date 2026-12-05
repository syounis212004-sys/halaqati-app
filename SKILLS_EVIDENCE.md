# أدلة المهارات خلال اكتشاف الإصدار 2.91.39

| المصدر | الإجراء والأثر الفعلي |
|---|---|
| cloud-environment-runtime وhalaqati-app-development، حزم الجلسة | فحص فرعي Git ومرجع البناء وقراءة كتالوج الإنتاج فقط. ثبت اختلاف دور admin عن مالك المنصة. |
| .codex/skills/graphify/SKILL.md في المستودعين، 0.9.121 | شُغّل bash tools/knowledge/bootstrap.sh. سجل Android 8149 عقدة و21481 علاقة، وسجل Web 4411 عقدة و7716 علاقة. دل استعلام Android بميزانية 900 على MobileDeltaCursor وOfflineQueue ومسار شهادات المستودع. فُحصت العقود في المصدر. |
| .claude/skills/ui-ux-pro-max في Android | استعلاما search.py عن تقليل الحركة ومفاتيح Compose أعادا prefers-reduced-motion وstable keys. ما زال تطبيقهما في الواجهة واختبارهما مفتوحين. |
| .claude/skills-vendor/verify.py | تحقق المصدر من 49/49 مهارة ضمن manifest. تطابقت بصمات ponytail وponytail-audit وponytail-review بين المستودعين. مراجعة كود المرشح تنتظر وجود فرق تنفيذي. |
| Superpowers، حزم الجلسة | تحققت مراجعة الاكتشاف من ملفات المهارات وقالب requesting-code-review. يلزم تسجيل كل دورة TDD ونتيجة المراجعة المستقلة على commit التنفيذ الفعلي. |
| آليات إنفاذ المستودعين | سجلت مراجعة الاكتشاف نجاح 46 اختبارًا لإنفاذ Android و44 لإنفاذ Claude في Web و13 لإنفاذ Codex في Web. لم تُثبت هذه الاختبارات تشغيل hooks تلقائيًا في الجلسة. |

فحصا Android المنفذان من source/ هما python3 scripts/v29134-delta-contract-check.py وpython3 scripts/v29135-sync-contract-check.py. عاد كلاهما بالرمز 0 على المرجع. قياسات الأداء واختبارات المرشح والمراجعة النهائية مفتوحة.

- راجعت وحدة مستقلة فرق b9998f4..ae3af25 وSQL القياس باستخدام قالب مراجعة الكود وPonytail Review. شمل التصحيح تفعيل فشل pipeline عند غياب سطر القياس، والتحقق من محتوى صف Room خارج التوقيت، ورفض حقول JSON الغائبة في عينة SQL. أعيد تشغيل fixture وقياس SQL بعد التصحيح على قاعدة محلية جديدة. لم تدخل إعادة تشغيل المحاكي في قياسات PostgreSQL.

## تنفيذ الأدوات عن بعد بواسطة ChatGPT — 2026-12-05
- Ponytail: استُخدمت تعليمات المهارة الأصلية لاقتراح أصغر تغيير، وهو workflow واحد يعيد استخدام bootstrap وmanage.py وverify.py الموجودة بدل إنشاء محرك أو خدمة أخرى. لا تغيير لكود المنتج.
- Superpowers systematic-debugging (upstream blob 62fc752aaef59a8bbed5d305f4cadc60f8ae07ed) وverification-before-completion (7d45333cc4a49c57a80df6c1fe2fa777a207afbc): قُرئت التعليمات، وحُدد عائق بيئة التنفيذ، ثم جُرب مسار runner وفُحصت سجلات التشغيل النهائي قبل إعلان النجاح. قُرئت TDD (46838cc9e893c06259e3bdad0fc2425b36242f15)، ولم تُنفذ دورة RED/GREEN لكود الميزة لأنها لم تبدأ.
- CI/CD: استُخدم workflow ثابت الأوامر، مقيد بفرع التطوير وصلاحية contents: read، بدون أسرار أو كتابة أو نشر؛ [commit ac56092](https://github.com/syounis212004-sys/halaqati-app/commit/ac56092683b9643efb1161e613854650dfd16c25).
- Graphify: [run 47503675252](https://github.com/syounis212004-sys/halaqati-app/actions/runs/47503675252) completed/success؛ 0.9.121؛ 8161 عقدة، 21509 علاقة، 921 ملفًا، 5 اختبارات knowledge ناجحة، استعلام MobileDeltaCursor OfflineQueue بميزانية 900 أعاد 47 عقدة. AST جزئي في 21 ملفًا معروفًا؛ graph ليس دليلًا كافيًا على السلوك. لا API semantic calls في هذا التشغيل.
- UI/UX Pro Max: search.py أعاد إرشادات reduced motion وstable keys لـJetpack Compose؛ 49/49 بصمات مهارات مطابقة. لم تُطبق نتائج التصميم على واجهة جديدة بعد. توفر Docker وpsql مثبت في runner، لم يُطبق ترحيل أو تُختبر قاعدة مسابقات جديدة. Artifact remote-skill-discovery-evidence (15925238185). لا ادعاء باستخدام شامل لجميع المهارات قبل التطبيق الفعلي.

## التحقق والحساب المستقل — 2026-12-05
- Graphify: استعلام MobileDeltaCursor OfflineQueue في run 47503675252 استُخدم لتوجيه فحص المزامنة الحالية، دون تحميل الرسم الكامل. حُددت مواضع قراءة صاحب Outbox وbearer؛ ما زال اختبار تبديل الحساب الفعلي مفتوحًا.
- Supabase/PostgreSQL + Systematic Debugging: فُحصت عقود v29135 الحالية وfixture v29134/v29135، ثم صُممت إضافة dblink بجلستين حقيقيتين داخل Docker معزول (لا إنتاج). run 47504349282 نجح، وسجلاته تثبت نتائج reverse-commit وscope invalidation.
- TDD/Verification: جرى تشغيل Kotlin 1.9.0 محليًا؛ فشل F01 points على stub مؤقت قبل التنفيذ، ثم نجحت جميع الحالات مع المرشحة الفعلية. تحقق Git blobs الثلاثة من تطابقها مع الملفات المختبرة عند رفع d191429. لم يُشغّل Android build لهذه المرشحة لأنها خارج source/app.
- Ponytail: استخدمنا اختبارًا واحدًا مع fixture قابلة لإعادة الاستخدام، وحسابًا صحيحًا بالضرب التبادلي دون مكتبات جديدة؛ لا محرك مزامنة موازٍ ولا تغيير للميزات الحالية. راجع عقد التجميد والـ RLS والإغلاق في الخطة قبل الربط. مهارات التصميم ليست مطبقة على واجهة جديدة في هذه الشريحة.

## شريحة 2026-12-05
- Ponytail/Ponytail Review: قرأت التعليمات الأصلية وتتبعت flushQueue وwithAuthRetry وSupabaseApi.connection/refresh وSecureSessionStore وcallers cache؛ scope خيطي صغير للمسار synchronous وcompare-and-save بدل قفل الشبكة أثناء الدخول. نقل قواعد مختبرة دون إعادة كتابة أو تبعيات. مراجعة ذاتية لا وكيل مستقل.
- Superpowers: RED/GREEN فعليان للحارس وschedule؛ تطابقت بصمات blobs؛ SQL parity RED على stub ثم GREEN على fixtures نفسها. سجل Tink في 47505772040 كشف need an Android context وصُحح namespace في 66c56a8؛ 47506465943 success. foundation assertions نجحت، لكن لم تحصل على دورة RED مستقلة قبل كتابة كل SQL؛ لا ادعاء TDD كامل لكل بند.
- Supabase/Postgres Best Practices 1.1.1 وsecurity-privileges/lock-deadlock-prevention/schema-foreign-key-indexes: قراءة كتالوج الإنتاج للأعمدة والتعريفات فقط؛ private schema وREVOKE/RLS، EXECUTE محدد، search_path فارغ، مفاتيح مركبة وفهارس FK وreceipts، platform owner النشط. مرجع https://supabase.com/docs/guides/api/securing-your-api. لا إنتاج؛ catalog fixture ليس RLS الإنتاج. سباقات revoke/record/finalize مفتوحة.
- Domain Modeling/Thinking Systems/Pre-Mortem: فصل fact/judgment/opportunity/approval/run state/snapshot/receipt؛ اختبرنا مسار فقد commit متأخر واعتماد مدير محلي ورؤية guardian آخر؛ خطر تغيير نتيجة مجمدة يحتاج إثبات lock-order/snapshot قبل الربط. ADR/glossary يوضحان المفاهيم.
- Graphify 0.9.121: 47505175024 و47505656293 و47505772034 و47506095779 و47506465936 و47507315213 نجحت (آخر graph commit 5810ced). 47506267292 فشل push بسبب تحرك الفرع؛ لا force push. آخر تغييرات تحتاج refresh. مهارات التصميم لم تطبق على شاشات جديدة.

## دفعة الرصد والنتائج — 2026-12-05
- Graphify 0.9.121: remote gate 47508655002 نجح، query "contest_v2_create contest_v2_decide PrayerCompetitionSchedule" --budget 900، 64 عقدة/18 ظاهرة و49/49 integrity؛ graph محدود SQL parser، فُحصت الملفات المعنية من المصدر. آخر graph commit قبل هذا التوثيق 5affce1. لم يُحمّل الرسم الكامل.
- Ponytail/Domain Modeling/Thinking Systems: إعادة استخدام private schema وreceipt/replay ونطاقات foundation بدلاً من جدول رصد لكل مسابقة؛ فصل facts/overrides/snapshots؛ batch واحد لكل مسابقة وحدود صريحة؛ ربط review_version بنتيجة ثابتة. قفل shared/exclusive اختير كأصغر بروتوكول آمن لمرشحة fixture؛ اختبار 100k قبل الترحيل. Self-review فقط.
- Superpowers TDD/Systematic Debugging/Verification: RED 47508819192،47509262247،47509603508،47510233615،47510519255 قبل إضافة الدوال، GREEN 47509022911،47509358190،47509849851،47509992114،47510377205،47510738841. فشل نحوي 47510649378 من تحويل $$ إلى $ عند patch JavaScript، عولج بعد فحص SQL line 69 في 27c89ce. تشغيل نهائي 3/3 success؛ log يحتوي expected RED لحالات parity وليس فشل النهائي. dblink أثبت السباقين بانتظار معاملات حقيقية. لم يُجر اختبار Android جديد لأن source/app لم يتغير في هذه الدفعة.
- Supabase/Postgres: قراءة skill الأصلية + مرجع RLS عبر search_docs؛ تعذر فتح changelog.md، لم يعتمد العمل على API أو ميزة Supabase متغيرة. private schema/RLS/revoke/explicit execute, search_path=''، constraints/FK/index، row locks + revision and idempotency، no production writes. لم يُجر advisors على staging لأنه غير متاح؛ لا claim production security.
- UI/UX Pro Max search script ضمن remote gate نجح، لكن Frontend Design/Android/Motion لم تطبق على شاشة جديدة؛ لا claim implementation UI. Pre-Mortem: سباق التثبيت والتفويض اختُبر، حمل القفل وخروج عضوية خارج V2 ومزامنة الأجهزة الغائبة تبقى بوابات مفتوحة.

## دفعة الأرشفة والمزامنة التفاضلية — 2026-12-05
- Graphify: commit 386d848 حدّث استعلام بوابة المهارات إلى contest_v2_daily contest_v2_progress MobileDeltaCursor OfflineQueue بميزانية 900؛ run 47515959763 نجح (8350 nodes/21983 edges/943 files, 49/49 integrity, five knowledge tests). قرئت ملفات المصدر ذات الصلة فقط؛ graph ليس بديلاً عن التحقق الفعلي من SQL.
- Superpowers TDD/Systematic Debugging/Verification: دورات RED 47516230303 → GREEN 47516335772؛ RED 47516463121 → GREEN 47516581154؛ RED 47516835203 → GREEN 47517072529؛ RED 47517345572 → GREEN 47517407798 لعقد row.id مع MobileDeltaJson. فُحصت logs وjob conclusions؛ فشل parity المتعمد في workflow ليس فشل التشغيل. آخر تشغيل المرجع 3/3 success.
- Ponytail / PostgreSQL / domain modeling: توحيد daily_access وdaily_projection، journal داخلي للمفاتيح فقط مع pg_snapshot visibility بدل watermark sequence، مؤشر مشفر قصير الصلاحية مرتبط بالنطاق، bounded daily snapshot بدل إعادة كل التاريخ عند scope reset. اختبارات dblink وprivacy/grants. مفاتيح التشفير مستقلة في fixture لأن مساعد المؤشرات القديم محصور بالموظفين. راجعت عقد LocalCache وMobileDeltaCursor وMobileDeltaJson من source؛ لم أعدّل Android. Self-review فقط؛ staging/RLS الإنتاج وbenchmark 100k وواجهة المستخدم وmotion وaccessibility غير مكتملة.
## دفعة Android وRoom — 2026-12-05
- Graphify remote gate 47519355753: query LocalCache commitDeltaEntries OfflineQueue flushQueue ContestRules ContestsScreens --budget 900، 8360 nodes و22020 edges، 49/49 skills integrity و5 knowledge tests. Graph refresh 47520830077 success، اللاحق 47521024750 جارٍ عند التوثيق.
- Superpowers TDD/Systematic Debugging/Verification: RED 47519473786 → GREEN 47519547159 لعقد ack؛ RED 47520454040 → GREEN 47520527727 لاكتشاف الراصد المفوض وcan_override وmask. اختبار Android فعلي 47520026890 نجح. اختبار bulk rollback في 320b5a9 ينتظر نتيجة 47521024619؛ ليست كل الدفعة مختبرة أو TDD كاملة.
- Ponytail: إعادة استعمال Room وOutbox وMobileDeltaCursor وLocalCache بلا schema جديد أو dependencies؛ رصد مقيد بالحساب واليوم، فصل proposals عن facts، استثناء queue المسابقات من حارس core. دفعات 100 ومعاملة واحدة محليًا، تأكيد مستقل للخادم.
- Frontend Design/UI/UX Pro Max: قرئت التعليمات والبحث المتعلق بـ Android/RTL؛ شاشة عربية وLazyColumn ومفاتيح ثابتة وحالات وCTA صريح وتأكيد للقرارات، legacy fallback. لم يُجرَ اختبار بصري/لقطات أو اختبار accessibility/motion، ولم تُراجع UI من طرف مستقل.
- Supabase: قراءة skill ودليل RLS وكتالوج الإنتاج لتعريفات شهادة RC24 وscope guard وnotifications فقط؛ لا كتابة إنتاج أو staging، لا ادعاء RLS أو شهادة/إشعار عاملين. لا Codex ولا وكيل مراجعة مستقل.

## دفعة الإدارة والتكريم والويب — 2026-12-05
- Graphify Android 47523137742 success 8407 nodes و49/49 integrity؛ Web 47526531706 graph/UA query نجح لكن غاب verify.py، صحح المسار الفعلي في 455ba6f؛ 47526799666 RED لغياب v2-rules ثم Web build 47527188421 success. لم أستخدم Codex أو أدّع مراجعة مستقلة.
- TDD / systematic debugging: setup 47523311334→47524879603 (تصحيح fixture لطالب ثانوي مستقل)، management 47525140794→47525223447، certificates 47525670440→47525978530، reminder 47526094101→47526196500، benchmark/parity 47526435846→47526671175. Android device runs 47525018797،47525430496،47526265579 success. ليست كل UI مختبرة.
- Ponytail: إعادة استخدام Room/Outbox وRC24 وRC50 والمكونات الموجودة؛ set-based visibility بدلاً من per-row predicate؛ لا dependency إضافية. Supabase skill + read-only catalog؛ isolated SQL only؛ لا staging/production migration. واجهات RTL ومكونات قائمة؛ نسخة skill UI/UX Web غير متاحة في المسار المفحوص، لا ادعاء تحقق بصري أو accessibility أو motion.
