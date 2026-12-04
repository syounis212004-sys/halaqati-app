# التقرير الهندسي المستقل الشامل: مراجعة خطة إعادة هيكلة نظام المسابقات في تطبيق حلقاتي (الإصدار المقترح 2.91.39)

**تاريخ المراجعة:** 4 ديسمبر 2026  
**نطاق المراجعة:** خطة `Halaqati_Competitions_Engineering_Plan_AR.md` مقارنةً بالكود الفعلي المرفق (`ContestRules.kt`، `rules.mjs`، `20261019_v2632_rc27_32_competition_seasons.sql`) وكتالوج الإنتاج (`PRODUCTION_CATALOG_AR.md`، `production_rpc_excerpts.sql`) ومقتطفات الواجهات والـ CI (`UI_AND_CI_EVIDENCE.md`، `web/UI_EVIDENCE.md`).  
**طبيعة المراجعة:** مراجعة ما قبل التنفيذ (Read-Only) — لم يتم تعديل أي كود أو مستودع أو قاعدة بيانات.

---

## 1. الحكم النهائي التنفيذي

### الحكم: `ACCEPT_WITH_CHANGES`

**التبرير الهندسي المختصر:**  
القرارات الوظيفية الـ24 المعتمدة من المستخدم متماسكة وتغطي احتياجات حلقات التحفيظ في بيئة offline-first، كما أن الخطة تتبنى مبادئ صحيحة في فصل `approval_status` عن `run_status`، واعتماد سجل صلاة موحد، وإبقاء المسابقات القديمة إعلانية.  
**إلا أن البدء بالتنفيذ مباشرة على الوضع الراهن غير آمن هندسيًا** لوجود **6 معوقات حرجة (`P0`)** و**6 فجوات مهمة (`P1`)** موثقة بأدلة مباشرة من الكود وكتالوج الإنتاج، أبرزها:
1. قيد المفتاح الأجنبي `donor_contests.donor_id_fkey` مضبوط على `ON DELETE CASCADE`، مما يهدد بفقدان المسابقات والنتائج والشهادات عند حذف حساب المنشئ.
2. الدالة الإنتاجية `contest_decide()` (`production_rpc_excerpts.sql:40`) ومنطق العملاء (`ContestRules.kt:130`، `rules.mjs:73`) ترفض اعتماد أي مسابقة بدون `halaqa_id` مفرد، بينما `contest_visible()` (`production_rpc_excerpts.sql:78`) تنفذ `INNER JOIN` على `halaqa_id`؛ ما يكسر المسابقات متعددة الحلقات أو المركزية.
3. سياسات RLS الحالية على `donor_contests` (`donor_contests_donor_update` و`donor_contests_admin_update`) تتيح كتابة مباشرة عبر PostgREST دون تقييد لأعمدة V2 المقترحة، كما تغيب سياسة `rc66_assoc_isolation` عن جدول `donor_contests`، ولم يُتحقق من `permissive/restrictive` ولا من `proacl` لدوال `SECURITY DEFINER` مثل `contest_notify_related`.
4. خلط الخطة في جدول `student_prayer_records` بين **حقائق الصلاة الموضوعية** وبين **حكم التأهل والعذر الخاص بكل مسابقة** يؤدي إلى تعارض البيانات عند تداخل مسابقتين.
5. غياب بروتوكول قفل متزامن (`FOR SHARE` / `FOR UPDATE`) وفترة مراجعة إلزامية (`in_review`) وتصريح الراصدين وتوجيه المزامنة المتأخرة بعد `finalize`.
6. عدم فصل مهلة الرصد الأولي عن مهلة التعديل مع توقيت الخادم (`Asia/Gaza`) يوقع المستخدمين بين خطر تزوير ساعة الجهاز وخطر رفض سجلات انقطاع الإنترنت لأسبوع في غزة.

بالإضافة إلى ذلك، توجد **بوابة تحقق إلزامية قبل المرحلة 2** لاستكمال فحص 36 ملفًا مرتبطًا بروابط فقط في `SOURCE_MANIFEST.md` وتشغيل استعلامات القراءة فقط في `READ_ONLY_CATALOG_QUERIES.sql` على الإنتاج.

---

## 2. الإفصاح المنهجي: ما قُرئ وشُغّل فعليًا مقابل ما لم يُتَح

التزامًا بقاعدة الشفافية الهندسية (`GEMINI_REVIEW_REQUEST_AR.md` و`Superpowers/verification-before-completion`):

### أ. ملفات قُرئت بالكامل وتُم التحقق من سلامتها
- تم التحقق من `SHA256SUMS.txt` بنجاح لجميع الملفات الـ14 في الحزمة (`14/14 OK`).
- تم التحقق برمجيًا من بصمة Git Blob SHA-1 للملفات المصدرية الثلاثة الكاملة المرفقة:
  - `android/ContestRules.kt` (150 سطرًا) — `3bde0356caa4e619dc95e3f95248870356053ba7` (**مطابق 100%**).
  - `web/rules.mjs` (90 سطرًا) — `f55051c5c01140167d1170c470cc98eee616e839` (**مطابق 100%**).
  - `database/20261019_v2632_rc27_32_competition_seasons.sql` (56 سطرًا) — `cba11e4a26ebbecf998bfa141aae398ca09da8a7` (**مطابق 100%**).
- قُرئت بالكامل ملفات الوثائق والأدلة المرفقة: `GEMINI_REVIEW_REQUEST_AR.md`، `Halaqati_Competitions_Engineering_Plan_AR.md` (334 سطرًا)، `SOURCE_MANIFEST.md`، `source_manifest.json`، `README_AR.md`، `android/UI_AND_CI_EVIDENCE.md`، `web/UI_EVIDENCE.md`، `database/PRODUCTION_CATALOG_AR.md`، `database/production_rpc_excerpts.sql`، `database/READ_ONLY_CATALOG_QUERIES.sql`.

### ب. اختبارات وفحوصات شُغّلت فعليًا في بيئة المراجعة
1. **اختبارات Node.js v18.20.4 الحية على `web/rules.mjs`:**
   - إثبات أن `statusOf('draft')` و`statusOf('in_review')` و`statusOf('finalized')` تُرجع جميعها `'pending'` (`web/rules.mjs:7`).
   - إثبات أن `decisionError('pending', 'approved', '', null)` تُرجع `'halaqa'` (`web/rules.mjs:73`).
   - إثبات أن `validate()` تقبل `startsOn: null, endsOn: null` دون خطأ (`web/rules.mjs:58-62`).
   - إثبات أن `creatorLabel('recorder')` تُرجع `'المانح'` (`web/rules.mjs:9`).
2. **محرك تحقق مرجعي بلغة Python 3.11.2:**
   - تشغيل 12 نموذج اختبار مرجعي (Golden Fixtures) بحسابات صحيحة خالية من أخطاء الفاصلة العائمة (`points * 100 >= min_rate_pct * counted_opps`) والتحقق من كل النتائج المدرجة في القسم 8.

### ج. المهارات والأدوات والملفات غير المتاحة في بيئة المراجعة (إفصاح صريح)
- **Superpowers:** أُرفق الأرشيف الكامل وقُرئت ملفات `READ_FIRST_GEMINI_AR.md` و`skills/requesting-code-review/code-reviewer.md` و`skills/verification-before-completion/SKILL.md` وطبقت قواعدها (التحقق بالأدلة، التمييز بين المقروء والمستنتج، وبند `Declined to judge`).
- **Graphify وPonytail:** لم تكن حزم أو أدوات CLI الخاصة بهما مرفقة أو مثبتة في بيئة التشغيل؛ لذلك **لم يُشغّل Graphify CLI أو Ponytail فعليًا**، واقتُصر التحليل البنيوي والتعاقدي على الملفات المرفقة.
- **36 ملفًا مرتبطًا بروابط فقط في `SOURCE_MANIFEST.md`:** بيئة المراجعة معزولة عن الإنترنت (Sandbox بلا اتصال خارجي وسياسة التصفح رفضت الجلب المباشر من GitHub)، لذلك **لم تُقرأ النسخ الكاملة** من: `ContestsScreens.kt`، `HalaqatiRepository.kt`، `OfflineQueue.kt`، `ConnectivitySyncCoordinator.kt`، `MobileDeltaCursor.kt`، `MobileDeltaJson.kt`، `MobileDeltaMerge.kt`، `SyncErrorRules.kt`، `SyncRetryPolicy.kt`، `OfflineDatabase.kt`، `HalaqatiMigrations.kt`، ملفات ترحيل `20261125` و`20261126` و`v29134` و`v29135`، `halaqati-v29130-validation.yml` الكامل، `web-src/src/features/contests/ui.js` الكامل، `halaqati-notify/index.ts`، ومواصفات محرك الشهادات `rc24`.
- **قاعدة بيانات Supabase الحية وGitHub API:** لم يتم تنفيذ أي استعلام حي على الإنتاج أو فحص الفارق `a633919e..75f7b11c` مباشرة.

---

## 3. جدول الاكتشافات الهندسية والأمنية والمعمارية

| ID | الأولوية | الحكم | الدليل (`file:line` / `pg_catalog`) | سبب الخطر | أصغر تعديل آمن | الاختبار المقترح |
|---|---|---|---|---|---|---|
| **F-01** | **P0** | `REJECT` | `PRODUCTION_CATALOG_AR.md:34-35`؛ `Plan:205,214` | `donor_contests.donor_id_fkey` معرف بـ `ON DELETE CASCADE` و`halaqa_id_fkey` بـ `ON DELETE SET NULL`. حذف حساب المنشئ سيحذف صف المسابقة ويؤدي إلى فقدان النتائج والشهادات المعتمدة أو فشل الحذف. | تحويل `donor_id` إلى `NULLABLE` وتعديل `donor_id_fkey` إلى `ON DELETE SET NULL` مع حفظ `creator_name_snapshot` في جدول امتداد V2 (`contest_v2_configs`)، واعتماد `ON DELETE RESTRICT` على جداول النتائج المعتمدة. | اختبار SQL: إنشاء مسابقة V2 واعتماد نتائجها ثم حذف حساب المنشئ؛ التحقق من بقاء المسابقة والنتائج والشهادات مع `donor_id IS NULL`. |
| **F-02** | **P0** | `REJECT` | `production_rpc_excerpts.sql:38-43,78-80`؛ `ContestRules.kt:130`؛ `rules.mjs:73` | `contest_decide()` ترفض الاعتماد إذا كان `target IS NULL` (`halaqa required`)، و`contest_visible()` تنفذ `INNER JOIN halaqas h ON h.id = c.halaqa_id`. مسابقة V2 بنطاق متعدد الحلقات/مركز/جمعية إما ستُرفض عند الاعتماد أو ستختفي من `contest_visible()` أو تُعتمد خطأً كحلقة واحدة من عميل قديم. | إضافة `contest_kind text NOT NULL DEFAULT 'announcement'` (مع جدول امتداد `contest_v2_configs`). تعديل `contest_decide()` لترفض أي مسابقة `contest_kind <> 'announcement'` برمز `use_v2_approve`، وحصر `contest_visible()` القديمة على الإعلانات (أو عرض بطاقة قراءة فقط آمنة بدون `INNER JOIN` قاتل). | اختبار توافق خلفي: استدعاء `contest_decide()` القديمة على مسابقة V2 يجب أن يُرجع خطأ صريحًا دون تعديل الحالة؛ واستدعاء `contest_visible()` لا يُسقط المسابقات القديمة. |
| **F-03** | **P0** | `REJECT` | `PRODUCTION_CATALOG_AR.md:61,67-78,82,93` | (1) سياسات `donor_contests_donor_update` و`donor_contests_admin_update` تسمح بكتابة مباشرة على الجدول دون تقييد أعمدة V2؛ فيستطيع مانح تعديل `contest_kind` أو `run_status` عبر PostgREST إذا أُضيفت مباشرة للجدول. (2) غياب `rc66_assoc_isolation` عن `donor_contests` وغياب حقل `permissive` في الكتالوج (إن كانت `competition_seasons_select` بـ `USING true` مع `rc66` بصيغة `PERMISSIVE` فسيحصل تسرب بين الجمعيات). (3) عدم التحقق من `proacl` لدوال `SECURITY DEFINER` مثل `contest_notify_related`؛ وجود `EXECUTE` لـ `PUBLIC/authenticated` يسمح بإرسال إشعارات مزورة لأي حلقة. | (1) عزل كامل إعدادات وحالة V2 في جداول جديدة مع `REVOKE INSERT, UPDATE, DELETE FROM anon, authenticated` وتمرير كل الكتابات عبر RPCs محصنة. (2) إضافة Trigger يمنع تغيير `contest_kind` في `donor_contests`. (3) تشغيل `READ_ONLY_CATALOG_QUERIES.sql:8-10` للتحقق من `permissive` و`proacl` وسحب `EXECUTE` على `contest_notify_related` من `PUBLIC, anon, authenticated`. | اختبار اختراق SQL: محاولة `UPDATE donor_contests SET contest_kind='prayer_v1'` كمستخدم مانح عبر PostgREST يجب أن تفشل؛ استدعاء `contest_notify_related` من مستخدم عادي يجب أن يرجع `42501`. |
| **F-04** | **P0** | `REJECT` | `Plan:105-116,210` | جدول `student_prayer_records` المقترح يخلط في عمود واحد بين الحقائق الموضوعية (`صلى في المسجد`) وبين الأحكام الخاصة بكل مسابقة (`عذر معتمد`، `لم يحقق شرطًا إضافيًا`). عند اشتراك طالب في مسابقتين متداخلتين بسياسات مسجد أو عذر مختلفة، يتعارض الصف الواحد ويفسد حساب إحدى المسابقتين. | فصل النموذج إلى جدولين: (أ) `student_prayer_facts` للحقائق الموضوعية فقط (`prayed_in_mosque`, `prayed_outside_mosque`, `not_prayed`, `mosque_id`, `mosque_label`, `condition_flags`)، و(ب) `contest_prayer_overrides` للأعذار المعتمدة وحالات الاستبعاد الخاصة بكل مسابقة `(contest_id, student_id, prayer_date, prayer_code)`، مع جدول `contest_suspended_days` لتعليق الأيام الطارئة. | اختبار تكامل: طالب مشترك في «فرسان الفجر — مسجد محدد» و«الصلوات الخمس — أي مسجد»؛ تسجيل عذر في الأولى لا يغيّر حقيقة الصلاة ولا يؤثر على الثانية. |
| **F-05** | **P0** | `PARTIAL` | `Plan:148-150,230` | غياب آلية قفل تمنع سباق `prayer_records_upsert_batch` مع `contest_v2_finalize`، وعدم تحديد نافذة مراجعة إلزامية أو تصريح للراصدين قبل الإغلاق، وعدم تحديد مصير السجلات المتأخرة القادمة من جهاز كان منقطعًا لأيام بعد `finalize`. | (1) فرض الانتقال `active -> in_review -> finalized` مع نافذة مراجعة قابلة للضبط (افتراضي 48–72 ساعة) وسجل `contest_recorder_signoffs`. (2) أخذ قفل `FOR SHARE` على `contest_v2_configs` أثناء `upsert_batch` وقفل `FOR UPDATE` أثناء `contest_v2_finalize` مع مفتاح `p_idempotency_key`. (3) السجلات الواصلة بعد `finalized` لا تعدل `contest_results` أبدًا، بل تُعاد برمز `CONTEST_FINALIZED_LATE_SYNC` وتُحوّل تلقائيًا إلى `contest_correction_requests` لتُعالج فقط عبر `contest_v2_reopen` وإصدار `result_version + 1`. | اختبار تزامن (Concurrency) في Postgres: تشغيل `upsert_batch` و`finalize` في جلستين متوازيتين؛ التحقق من عدم ضياع أي صف وعدم تكرار الشهادات عند إعادة إرسال نفس `p_idempotency_key`. |
| **F-06** | **P0** | `PARTIAL` | `Plan:105,123-124,301`؛ `ContestRules.kt:83-99`؛ `rules.mjs:20-43` | الكود الحالي يعتمد `LocalDate` بلا منطقة زمنية (`ZoneId` غير مستخدم). الخطة تقترح مهلة 3 أيام لكنها تطلب بنفس الوقت قبول انقطاع إنترنت لأسبوع في غزة (القسم 27) دون الثقة بساعة الجهاز. تطبيق مهلة 3 أيام بتوقيت الخادم على الرصد الأولي سيرفض سجلات انقطاع أسبوع شرعية، بينما الوثوق بتوقيت الجهاز يفتح ثغرة تلاعب. | (1) تخزين `timezone` (`Asia/Gaza` افتراضيًا) في `contest_rules` وحساب `v_today = (now() AT TIME ZONE timezone)::date` على الخادم فقط. (2) رفض التواريخ المستقبلية (`prayer_date > v_today`) وخارج نطاق المسابقة صراحةً. (3) فصل المهلتين: `edit_grace_days` (افتراضي 3 أيام) لتعديل سجل موجود (`revision >= 1`) بتوقيت الخادم، و`initial_record_grace_days` (افتراضي 7 أيام أو حتى إغلاق `in_review`) للرصد الأولي لسجل غير موجود مسبقًا؛ وما يتجاوز ذلك يتحول تلقائيًا لطلب تصحيح معتمد مع حفظ `client_recorded_at` و`server_received_at` ووسم `clock_skew_warning`. | اختبار وحدة وSQL: محاكاة جهاز منقطع 6 أيام ثم مزامنة رصد أولي (يُقبل)، ومحاولة تعديل رصد قديم عمره 4 أيام بساعة جهاز مزورة (يُرفض ويتحول لطلب تصحيح). |
| **F-07** | **P1** | `REJECT` | `ContestRules.kt:13`؛ `rules.mjs:7` (مُثبت حيًا في Node.js) | `ContestStatus.from()` و`statusOf()` يحوّلان أي قيمة غير معروفة إلى `PENDING` (`بانتظار المدير`). إدخال أي حالة جديدة (`draft`، `in_review`، `finalized`) في عمود `donor_contests.status` سيجعل النسخ القديمة تعرض المسابقات المنتهية أو المسودات كطلبات معلقة! | إبقاء `donor_contests.status` محصورًا في `pending | approved | rejected` إلى الأبد، ووضع `run_status` في `contest_v2_configs`، وإبقاء المسودات (`draft`) محليًا أو في جدول `contest_v2_drafts` مستقل لا يُدرج في `donor_contests` إلا عند الإرسال الفعلي للاعتماد. | اختبار توافق: إرسال بيانات مسابقة V2 بحالة `in_review`/`finalized` ومراقبة أن عملاء 2.91.38 لا يظهرون أي مسودة أو حالة خاطئة في قائمة الاعتماد. |
| **F-08** | **P1** | `PARTIAL` | `production_rpc_excerpts.sql:11-23`؛ `PRODUCTION_CATALOG_AR.md:11-17` | دالة `contest_creator_halaqas()` لا تتحقق من `h.archived_at IS NULL` ولا من `assoc_ok(h.association_id)` للمدير، ولا تفحص `centers.manager_id` أو `students.primary_teacher_id`، ولا تحسم التعامل مع الجمعيات المتقاعدة (`associations.retired_at`) أو العضويات الثانوية (`halaqas.allow_secondary_members`) أو الحلقات المستقلة (`association_id IS NULL`). | إنشاء دالة مساعدة جديدة `contest_v2_authorized_halaqas(p_user_id)` تتحقق من `active = true AND archived_at IS NULL` واستبعاد الجمعيات المتقاعدة (`retired_at IS NULL`) مع دعم الحلقات المستقلة عبر `LEFT JOIN`، واستخدام `SELECT DISTINCT` على `(contest_id, student_id)` عند توسيع النطاق، وحسم شمول البرامج الخاصة (`halaqa_type`) عبر خيار صريح في المعالج. | اختبار SQL بجمعية نشطة وجمعية متقاعدة وحلقة مستقلة وطالب له عضوية ثانوية: التحقق من عدم استبعاد الحلقة المستقلة وعدم تكرار الطالب. |
| **F-09** | **P1** | `PARTIAL` | `Plan:129-146` | (1) مقارنة النسبة بـ Float قد تسبب انحرافًا بين SQL/Kotlin/JS عند حدود مثل `90%`. (2) مقام التغطية للانضمام المتأخر غير محسوم (مقابل كامل المسابقة أم أيام المشاركة؟). (3) تعريف السلسلة (`streak`) في المسابقات متعددة الصلوات غير محدد. (4) الترتيب عند التعادل لم يحدد `RANK()` مقابل `DENSE_RANK()`. | (1) اعتماد الضرب التبادلي بالأعداد الصحيحة: `points * 100 >= min_rate_pct * counted_opps`. (2) مقام التغطية = الفرص الكلية الفعالة للمسابقة (`total_opps - suspended_opps`) لحماية العدالة مع الانضمام المتأخر. (3) السلسلة = أيام مكتملة الصلوات المطلوبة (الأيام المعلقة والأعذار المستبعدة شفافة لا تكسر ولا تزيد؛ غير المرصود يكسر). (4) اعتماد `RANK()` القياسي مع فرز العرض الثابت بـ `full_name ASC, student_id ASC` دون استخدامه لكسر التعادل. | تشغيل ملف Golden Fixtures JSON الموحد (12+ حالة) داخل اختبارات JUnit (Kotlin) وNode test (JS) وpgTAP/SQL (Postgres) مع تطابق 100%. |
| **F-10** | **P1** | `NOT_VERIFIED` | `Plan:235-252`؛ `SOURCE_MANIFEST.md:18-26,36-38` | (1) استخدام `updated_at` وحده كـ Delta Cursor يسبب فوات صفوف في المعاملات المتزامنة (MVCC commit order). (2) لم يُتح فحص `OfflineQueue.kt` و`OfflineDatabase.kt` و`HalaqatiMigrations.kt` و`v29135_scoped_delta.sql` في هذه البيئة. (3) استخدام `localStorage` على الويب غير صالح لتخزين 10,000–20,000 سجل صلاة. | (1) اعتماد عمود `sync_seq BIGSERIAL` متزايد رتيبًا (أو cursor مركب `(sync_seq, id)`) مع `tombstones` صريحة عند سحب التفويض أو نقل الطالب. (2) ربط كل صف في Room/IndexedDB بـ `account_user_id` وعدم مسح الـ Outbox عند `401`/Logout. (3) إلزام `IndexedDB` على الويب + التحقق من ملفات المزامنة الحالية في بوابة المرحلة 1 قبل التنفيذ. | اختبار تكامل Offline: معاملتان متزامنتان بترتيب commit معكوس، سحب تفويض راصد مع عمليات معلقة، وتبديل الحساب على نفس الجهاز؛ التحقق من عدم تسرب أو فقدان أي عملية. |
| **F-11** | **P1** | `NOT_VERIFIED` | `Plan:12,16,309`؛ `UI_AND_CI_EVIDENCE.md:3,33-54` | (1) commit البناء الناجح لـ 2.91.38 (`a633919e`) يختلف عن رأس الفرع (`75f7b11c`)، ومقتطف `ContestsScreens.kt` قُرئ من الفرع لا من commit البناء. (2) workflow الفعلي `halaqati-v29130-validation.yml` يبني من `source/` لا من ZIP، ويشمل فحص `git diff --exit-code -- app/schemas`. (3) `ContestsFeature.enabled` (`ContestRules.kt:149`) علم واحد لـ V1 ولا يصلح لتعطيل V2 بشكل مستقل. | (1) حسم الفارق `git log a633919e..75f7b11c` وتثبيت commit أساس واحد قبل فتح فرع `feature/competitions-engine-v29139`. (2) إضافة علم مستقل `ContestsV2Feature.enabled` (افتراضي `false` ويُفعّل بعد فحص وجود RPCs V2). (3) تصدير schema Room وتحديث `app/schemas/` ضمن نفس الـ commit. | تشغيل `halaqati-v29130-validation.yml` بالكامل (compile, room schema diff, unit tests, lint, SQL contract check) والتحقق من عدم كسر V1 عند `ContestsV2Feature.enabled = false`. |
| **F-12** | **P1** | `PARTIAL` | `ContestRules.kt:65,116-118`؛ `rules.mjs:9,58-62`؛ `Plan:179,191,195` | (1) `validate()` تقبل تواريخ فارغة وبلا حد أقصى للمدة (خطر DoS بمسابقة 50 سنة). (2) `creatorLabel` تُرجع `"المانح"` لأي دور جديد غير معرف. (3) خطر تسرب استنتاجي (Inference IDOR) إذا استطاع ولي الأمر أو المانح قراءة `contest_v2_leaderboard` أو إحصائيات يومية لحلقة فيها طالبان فقط. | (1) فرض `starts_on` و`ends_on` إلزاميين لـ V2 مع قيد `ends_on - starts_on BETWEEN 0 AND 365`. (2) خريطة أدوار صريحة بدون fallback صامت إلى المانح. (3) منع `guardian` و`donor` تمامًا من `contest_v2_leaderboard` (`42501`)؛ ولي الأمر يقرأ `contest_v2_student_progress` لأبنائه فقط، والمانح يقرأ `contest_v2_summary` التجميعي فقط دون صفوف صلاة فردية. | اختبار IDOR: استدعاء `contest_v2_leaderboard` بـ JWT ولي أمر ومانح يجب أن يرجع `42501`؛ محاولة إنشاء مسابقة مدتها 400 يوم تُرفض بـ `22023`. |
| **F-13** | **P2** | `PARTIAL` | `production_rpc_excerpts.sql:53-58`؛ `Plan:199` | جدول `notifications` يستخدم قيد تفرد `(recipient_id, source_key)` ومفتاحًا بنمط `contest:<id>:decision`. اقتراح الخطة `contest:<id>:<event>:<date>:<recipient>` يكرر `recipient` بلا داعٍ. كما أن `halaqati-notify/index.ts` لم يُقرأ للتحقق من قائمة `kind` المدعومة. | توحيد `source_key` على الصيغة `contest_v2:<contest_id>:<event>:<date_or_ver>` (معتمدًا على `recipient_id` في المفتاح المركب)، ومنع ذكر حالة الصلاة أو الغياب في نص إشعار شاشة القفل، وفحص `halaqati-notify/index.ts` قبل إضافة أنواع `kind` جديدة. | اختبار SQL: تشغيل تذكير اليوم مرتين لا يُنشئ إشعارًا مكررًا؛ فحص نص الإشعار للتأكد من خلوه من تفاصيل العبادة الحساسة. |
| **F-14** | **P2** | `PARTIAL` | `Plan:216,254-266` | مستهدفات الأداء في الخطة نظرية (بدون baseline فعلي)، ولم تُحدد استراتيجية فهارس مركبة تغطي استعلامات الرصد الجماعي والـ Delta والترتيب، ولا ضمان عدم تأثير استعلامات المسابقات على التسميع والخطط. | تعريف فهارس مركبة دقيقة (مذكورة في القسم 5) وإلزام `EXPLAIN (ANALYZE, BUFFERS)` على fixture بـ 500 طالب × 40 يومًا × 5 صلوات (100,000 صف)، وفصل جداول وqueries المسابقات بالكامل عن مسارات التسميع والخطط والتقارير. | قياس p50/p95 قبل وبعد الدمج على نفس الجهاز/الـ fixture والتأكد من عدم حدوث `Seq Scan` على `student_prayer_facts` أو تراجع سرعة شاشات التسميع. |
| **F-15** | **P2** | `NOT_VERIFIED` | `Plan:152-180`؛ `SOURCE_MANIFEST.md:48` | مواصفات محرك الشهادات الحالي (`rc24-certificate-archive-rendering-core-design.md`) و`ContestsScreens.kt` الكامل لم تُتح للقراءة؛ لا يمكن الجزم بتوافق قالب الشهادات الحالي مع شهادة المراكز المشتركة ونسخ `result_version` بدون قراءته. | جعل فحص محرك الشهادات `rc24` بوابة قبل المرحلة 7، وإضافة `result_version` و`superseded_at` إلى سجل شهادات المسابقة، مع حجب نشر صور أو بيانات قاصرين في مشاركة الشهادات دون إذن. | اختبار توليد شهادة عربية RTL لمركز مشترك وإعادة إصدار `result_version = 2` مع وسم النسخة الأولى كملغاة/مستبدلة في الأرشيف. |
| **F-16** | **P3** | `ACCEPT_WITH_CHANGES` | `Plan:271-282,307-310` | ترتيب الإطلاق في الخطة سليم إجمالًا، لكنه يحتاج تعريفًا صريحًا لـ «حالة الترحيل الجزئي» (عميل 2.91.39 يتصل بقاعدة لم يُطبق عليها SQL بعد) ولخطة تراجع فورية بلا حذف بيانات. | إضافة دالة فحص قدرة `contest_v2_capabilities()` (أو معالجة خطأ `42883 undefined_function` بصمت في العميل) لتعطيل واجهات V2 تلقائيًا عند غياب الترحيل مع استمرار V1 بالكامل. | اختبار عميل 2.91.39 أمام قاعدة بيانات 2.91.38 (بدون ترحيل V2): التطبيق يعمل بلا انهيار وتبقى مسابقات V1 فعالة. |

---

## 4. جدول مطابقة القرارات الـ24 المعتمدة من المستخدم

| # | القرار المعتمد | حالة التغطية في الخطة | التقييم الهندسي والتعديل المطلوب |
|---|---|---|---|
| 1 | محرك قابل للتوسع مع البدء بالصلاة | مدعوم | سليم (`contest_kind = 'prayer_v1'`). لا يُبنى DSL عام في V1. |
| 2 | النطاق: حلقة أو مركز أو جمعية أو عدة حلقات | يحتاج تعديلًا (`F-02`, `F-08`) | يتطلب جدول `contest_scopes` وفصل مسار الاعتماد عن `contest_decide()` القديمة ودعم الحلقات المستقلة. |
| 3 | المشاركون: اختيار جماعي وفردي | مدعوم مع تحسين (`F-08`) | إضافة قيد `UNIQUE (contest_id, student_id)` لمنع تكرار طالب ذي عضوية ثانوية. |
| 4 | الاعتماد: مدير النظام فقط | يحتاج تحققًا (`F-03`, `F-08`) | التحقق من تعريف `is_admin()` في الإنتاج لضمان حصره بمدير النظام لا مدير الجمعية. |
| 5 | سجل صلوات موحد يتفعل حسب الحاجة | يحتاج تعديلًا (`F-04`) | يجب فصله إلى `student_prayer_facts` (حقائق) + `contest_prayer_overrides` (أعذار/أحكام لكل مسابقة). |
| 6 | تحديد الصلوات لكل مسابقة | مدعوم | تخزين `prayer_codes text[]` مقيدة بـ `('fajr','dhuhr','asr','maghrib','isha')` وغير فارغة. |
| 7 | الحالات التفصيلية | يحتاج تعديلًا (`F-04`) | اشتقاق «لم يحقق شرطًا إضافيًا» و«عذر معتمد» على مستوى المسابقة وليس كحالة عالمية وحيدة. |
| 8 | الرصد: المحفظ والمشرف ومسؤول رصد معين | يحتاج تعديلًا (`F-08`, `F-10`) | تقييد `contest_recorders` بـ `(contest_id, scope, prayer_codes, valid_from, valid_until, revoked_at)` وفحصه في كل كتابة. |
| 9 | المكان: أي مسجد معتمد وفق القواعد | مدعوم مع توثيق | إضافة سياسة `mosque_policy` (`any_mosque` أو `approved_list`) بدون GPS أو تصوير. |
| 10 | غير المرصود يبقى معلقًا حتى المراجعة | مدعوم مع ضبط (`F-05`) | عدم توليد صفوف غياب افتراضية، وعرض `unrecorded_count` صراحةً في بوابة `finalize`. |
| 11 | التعديل: مهلة محددة ثم اعتماد | يحتاج تعديلًا (`F-06`) | فصل `edit_grace_days` (3 أيام) عن `initial_record_grace_days` (7 أيام للانقطاع) بتوقيت الخادم `Asia/Gaza`. |
| 12 | العذر: سياسة تُحدد عند الإنشاء | يحتاج تعديلًا (`F-04`, `F-09`) | تطبيق العذر في `contest_prayer_overrides` لكل مسابقة وربطه بـ `excuse_policy` و`min_coverage_pct`. |
| 13 | النقاط: نقطة لكل صلاة محققة للشروط | مدعوم | `points = COUNT(*) WHERE qualified = true`. |
| 14 | التعادل: سياسة معلنة مسبقًا لكل مسابقة | يحتاج تعديلًا (`F-09`) | تثبيت `RANK()` القياسي وتعريف `streak` للمسابقات متعددة الصلوات ومنع كسر التعادل بالاسم أو ID. |
| 15 | الفائزون: عدد قابل للتخصيص (الافتراضي 3) | مدعوم مع ضبط (`F-09`) | حسم سياسة التعادل على المركز الأخير (`include_all_tied_last` مقابل سقف محدد) وتثبيتها في `contest_rules`. |
| 16 | حد التأهل: اختياري قابل للتعديل | يحتاج تعديلًا (`F-09`) | استخدام ضرب تبادلي صحيح (`points * 100 >= min_rate_pct * counted_opps`) بلا Float. |
| 17 | الانضمام المتأخر: مسموح وفق ضوابط معلنة | يحتاج تعديلًا (`F-09`) | تثبيت `late_join_policy` ومقام التغطية مقابل الفرص الكلية الفعالة للمسابقة. |
| 18 | التكريم: المراكز وشهادات الإنجاز | مشروط ببوابة (`F-15`) | فحص محرك الشهادات `rc24` ودعم نسخ الشهادات عند إعادة الفتح (`result_version`). |
| 19 | المتصدرون: الإدارة والمحفظ؛ ولي الأمر يرى ابنه فقط | يحتاج تشديدًا (`F-12`) | حظر `contest_v2_leaderboard` على ولي الأمر والمانح بـ `42501` لمنع التسرب الاستنتاجي. |
| 20 | الإشعارات: تذكير وملخص دوري وإعلان نتائج | يحتاج تعديلًا (`F-13`) | مواءمة `source_key` مع `(recipient_id, source_key)` وحماية نص شاشة القفل وفحص `halaqati-notify`. |
| 21 | ولي الأمر: تقويم الصلوات والتقدم والنتائج | مدعوم | عبر `contest_v2_student_progress` فقط مع التحقق الخادمي من علاقة ولي الأمر بالطالب. |
| 22 | التصميم: واجهة موحدة جديدة ولوحات متابعة | مشروط ببوابة (`F-15`) | الالتزام بالـ RTL وتقليل الحركة وTalkBack ومكونات التطبيق المشتركة بعد فحص `ContestsScreens.kt`. |
| 23 | المسابقات القديمة تبقى إعلانية مع دعم الجديد | يحتاج تعديلًا (`F-02`, `F-07`) | إبقاء `donor_contests.status` دون حالات جديدة وعزل V2 في جدول امتداد وحماية RPC القديمة. |
| 24 | المنصات: Android وWeb وSupabase بتوافق كامل | يحتاج تعديلًا (`F-10`, `F-11`) | fixtures مشتركة بين Kotlin/JS/SQL، وIndexedDB للويب، وتثبيت commit البناء الأساسي. |

---

## 5. نموذج البيانات المصحح (مقترح مراجعة — لا يُنفذ الآن)

### القرار المعماري: جدول امتداد `contest_v2_configs` بدل تعديل أعمدة `donor_contests`
- نُبقي `donor_contests` جدول الهوية والإعلان المشترك، ونُجري عليه تعديلين صغيرين وآمنين فقط:
  1. تعديل `donor_id` ليقبل `NULL` وتغيير `donor_contests_donor_id_fkey` إلى `ON DELETE SET NULL` (لإغلاق `F-01`).
  2. إضافة عمود غير قابل للتعديل `contest_kind text NOT NULL DEFAULT 'announcement' CHECK (contest_kind IN ('announcement', 'prayer_v1'))` مع Trigger يمنع تعديله بعد الإنشاء (لإغلاق `F-02` و`F-03`).
- تُبنى كل جداول V2 الجديدة مع `ENABLE ROW LEVEL SECURITY` وسحب مباشر لجميع صلاحيات الكتابة (`REVOKE INSERT, UPDATE, DELETE FROM anon, authenticated`):

```sql
-- 1) امتداد المسابقة التفاعلية (1:1 مع donor_contests)
CREATE TABLE public.contest_v2_configs (
  contest_id uuid PRIMARY KEY REFERENCES public.donor_contests(id) ON DELETE RESTRICT,
  run_status text NOT NULL DEFAULT 'upcoming'
    CHECK (run_status IN ('upcoming','active','paused','in_review','finalized','archived','cancelled')),
  active_rules_version int NOT NULL DEFAULT 1,
  approved_result_version int NULL,
  creator_name_snapshot text NOT NULL,
  review_grace_hours int NOT NULL DEFAULT 48 CHECK (review_grace_hours BETWEEN 0 AND 336),
  finalized_at timestamptz NULL,
  finalized_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  finalized_idempotency_key text NULL,
  sync_seq bigserial NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now()
);

-- 2) قواعد المسابقة بنسخ مجمدة عند البدء
CREATE TABLE public.contest_rules (
  contest_id uuid NOT NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE RESTRICT,
  version int NOT NULL CHECK (version >= 1),
  template_code text NOT NULL CHECK (template_code IN ('fajr_knights','five_prayers','custom_prayers')),
  prayer_codes text[] NOT NULL CHECK (
    cardinality(prayer_codes) BETWEEN 1 AND 5
    AND prayer_codes <@ ARRAY['fajr','dhuhr','asr','maghrib','isha']::text[]
  ),
  timezone text NOT NULL DEFAULT 'Asia/Gaza',
  starts_on date NOT NULL,
  ends_on date NOT NULL,
  mosque_policy text NOT NULL CHECK (mosque_policy IN ('any_mosque','approved_list')),
  approved_mosque_ids uuid[] NULL,
  excuse_policy text NOT NULL CHECK (excuse_policy IN ('keep_in_denom','exclude_from_denom')),
  min_rate_pct int NULL CHECK (min_rate_pct IS NULL OR min_rate_pct BETWEEN 1 AND 100),
  min_coverage_pct int NULL CHECK (min_coverage_pct IS NULL OR min_coverage_pct BETWEEN 1 AND 100),
  winners_count int NOT NULL DEFAULT 3 CHECK (winners_count BETWEEN 1 AND 100),
  tie_policy text NOT NULL CHECK (tie_policy IN ('shared_rank','streak_then_shared','rate_then_shared')),
  last_rank_tie_mode text NOT NULL DEFAULT 'include_all_tied' CHECK (last_rank_tie_mode IN ('include_all_tied','strict_cap')),
  late_join_allowed boolean NOT NULL DEFAULT false,
  late_join_deadline date NULL,
  edit_grace_days int NOT NULL DEFAULT 3 CHECK (edit_grace_days BETWEEN 0 AND 30),
  initial_record_grace_days int NOT NULL DEFAULT 7 CHECK (initial_record_grace_days BETWEEN 1 AND 60),
  show_rank_to_guardian boolean NOT NULL DEFAULT true,
  donor_show_winners boolean NOT NULL DEFAULT false,
  frozen_at timestamptz NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (contest_id, version),
  CHECK (ends_on >= starts_on AND (ends_on - starts_on) <= 365)
);

-- 3) النطاق المعتمد (Snapshot)
CREATE TABLE public.contest_scopes (
  contest_id uuid NOT NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE RESTRICT,
  halaqa_id uuid NOT NULL REFERENCES public.halaqas(id) ON DELETE RESTRICT,
  source_scope_type text NOT NULL CHECK (source_scope_type IN ('halaqa','multi_halaqa','center','association')),
  center_id_snapshot uuid NULL,
  association_id_snapshot uuid NULL,
  halaqa_name_snapshot text NOT NULL,
  PRIMARY KEY (contest_id, halaqa_id)
);

-- 4) المشاركون المعتمدون (Snapshot، لا تكرار للطالب)
CREATE TABLE public.contest_participants (
  contest_id uuid NOT NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE RESTRICT,
  student_id uuid NOT NULL REFERENCES public.students(id) ON DELETE RESTRICT,
  enrolled_halaqa_id uuid NOT NULL REFERENCES public.halaqas(id) ON DELETE RESTRICT,
  join_date date NOT NULL,
  status text NOT NULL DEFAULT 'active' CHECK (status IN ('active','withdrawn','transferred_kept','excluded')),
  withdrawn_date date NULL,
  sync_seq bigserial NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (contest_id, student_id)
);

-- 5) تفويض مسؤولي الرصد وتوقيع الإغلاق
CREATE TABLE public.contest_recorders (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  contest_id uuid NOT NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE RESTRICT,
  recorder_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  halaqa_id uuid NULL REFERENCES public.halaqas(id) ON DELETE RESTRICT, -- NULL = كل حلقات المسابقة
  prayer_codes text[] NOT NULL,
  valid_from timestamptz NOT NULL DEFAULT now(),
  valid_until timestamptz NULL,
  revoked_at timestamptz NULL,
  revoked_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  granted_by uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  sync_seq bigserial NOT NULL
);

CREATE TABLE public.contest_recorder_signoffs (
  contest_id uuid NOT NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE RESTRICT,
  recorder_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  signed_off_at timestamptz NOT NULL DEFAULT now(),
  note text NULL,
  PRIMARY KEY (contest_id, recorder_id)
);

-- 6) سجل حقائق الصلاة الموحد (حقائق موضوعية فقط، بدون عذر أو حكم مسابقة)
CREATE TABLE public.student_prayer_facts (
  student_id uuid NOT NULL REFERENCES public.students(id) ON DELETE RESTRICT,
  prayer_date date NOT NULL,
  prayer_code text NOT NULL CHECK (prayer_code IN ('fajr','dhuhr','asr','maghrib','isha')),
  fact_status text NOT NULL CHECK (fact_status IN ('prayed_in_mosque','prayed_outside_mosque','not_prayed')),
  mosque_id uuid NULL,
  mosque_label text NULL,
  evidence_source text NOT NULL DEFAULT 'direct_observation'
    CHECK (evidence_source IN ('direct_observation','mosque_roll','verified_attestation')),
  condition_flags jsonb NOT NULL DEFAULT '{}'::jsonb,
  revision int NOT NULL DEFAULT 1 CHECK (revision >= 1),
  recorded_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  client_recorded_at timestamptz NULL,
  server_received_at timestamptz NOT NULL DEFAULT now(),
  clock_skew_warning boolean NOT NULL DEFAULT false,
  origin_contest_id uuid NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE SET NULL,
  last_op_id uuid NOT NULL,
  sync_seq bigserial NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (student_id, prayer_date, prayer_code)
);

-- 7) الأعذار والاستبعادات الخاصة بكل مسابقة + الأيام المعلقة للطوارئ
CREATE TABLE public.contest_prayer_overrides (
  contest_id uuid NOT NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE RESTRICT,
  student_id uuid NOT NULL REFERENCES public.students(id) ON DELETE RESTRICT,
  prayer_date date NOT NULL,
  prayer_code text NOT NULL CHECK (prayer_code IN ('fajr','dhuhr','asr','maghrib','isha')),
  override_type text NOT NULL CHECK (override_type IN ('excused','disqualified_rule')),
  reason_code text NOT NULL CHECK (reason_code IN ('illness','travel','family_emergency','weather_safety','rule_unmet','other')),
  approved_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  revision int NOT NULL DEFAULT 1,
  sync_seq bigserial NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (contest_id, student_id, prayer_date, prayer_code)
);

CREATE TABLE public.contest_suspended_days (
  contest_id uuid NOT NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE RESTRICT,
  suspended_date date NOT NULL,
  prayer_code text NOT NULL CHECK (prayer_code IN ('all','fajr','dhuhr','asr','maghrib','isha')),
  reason text NOT NULL,
  created_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (contest_id, suspended_date, prayer_code)
);

-- 8) طلبات التصحيح (خارج المهلة أو المزامنة المتأخرة بعد finalize) والنتائج والتدقيق
CREATE TABLE public.contest_correction_requests (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  contest_id uuid NOT NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE RESTRICT,
  student_id uuid NOT NULL REFERENCES public.students(id) ON DELETE RESTRICT,
  prayer_date date NOT NULL,
  prayer_code text NOT NULL,
  requested_fact_status text NULL,
  requested_override_type text NULL,
  base_revision int NOT NULL DEFAULT 0,
  source text NOT NULL CHECK (source IN ('past_grace_edit','late_offline_sync','post_finalize_dispute')),
  reason text NOT NULL CHECK (char_length(btrim(reason)) BETWEEN 3 AND 500),
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','approved','rejected')),
  requested_by uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  decided_by uuid NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
  decided_at timestamptz NULL,
  op_id uuid NOT NULL UNIQUE,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE public.contest_results (
  contest_id uuid NOT NULL REFERENCES public.contest_v2_configs(contest_id) ON DELETE RESTRICT,
  result_version int NOT NULL CHECK (result_version >= 1),
  student_id uuid NOT NULL REFERENCES public.students(id) ON DELETE RESTRICT,
  rules_version int NOT NULL,
  points int NOT NULL,
  counted_opportunities int NOT NULL,
  effective_contest_opportunities int NOT NULL,
  recorded_opportunities int NOT NULL,
  unrecorded_opportunities int NOT NULL,
  excused_opportunities int NOT NULL,
  longest_streak int NOT NULL,
  rate_display numeric(5,2) NULL,
  coverage_display numeric(5,2) NULL,
  eligible boolean NOT NULL,
  rank int NULL,
  is_winner boolean NOT NULL DEFAULT false,
  approved_by uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
  approved_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (contest_id, result_version, student_id)
);

-- جدول إثبات idempotency لعمليات الرصد (مع TTL أو تنظيف دوري بعد 90 يومًا)
CREATE TABLE public.contest_op_receipts (
  op_id uuid PRIMARY KEY,
  actor_id uuid NOT NULL,
  result_json jsonb NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
```

**الفهارس المركبة الأساسية المطلوبة:**
- `CREATE INDEX idx_prayer_facts_sync ON public.student_prayer_facts (sync_seq, student_id);`
- `CREATE INDEX idx_prayer_facts_date_code ON public.student_prayer_facts (prayer_date, prayer_code, student_id);`
- `CREATE INDEX idx_participants_student ON public.contest_participants (student_id, contest_id);`
- `CREATE INDEX idx_participants_sync ON public.contest_participants (contest_id, sync_seq);`
- `CREATE INDEX idx_recorders_active ON public.contest_recorders (recorder_id, contest_id) WHERE revoked_at IS NULL;`
- `CREATE INDEX idx_overrides_sync ON public.contest_prayer_overrides (contest_id, sync_seq);`
- `CREATE INDEX idx_results_winners ON public.contest_results (contest_id, result_version, rank) WHERE is_winner = true;`

---

## 6. عقود RPC المصححة ورموز الأخطاء الموحدة

كل الدوال أدناه `SECURITY DEFINER` مع `SET search_path TO 'public', 'pg_temp'`، وسحب `EXECUTE` من `PUBLIC, anon` ومنحه فقط لـ `authenticated` مع فحص `auth.uid()` والصلاحيات داخل الجسم:

| الدالة | المدخلات الرئيسية | السلوك والضمانات |
|---|---|---|
| `contest_v2_capabilities()` | — | تُرجع `{ "version": "2.91.39", "enabled": true, "server_time": "..." }` للتحقق الآمن من وجود الترحيل. |
| `contest_v2_create(...)` | `p_meta, p_scope_type, p_scope_ids, p_rules, p_student_ids, p_idempotency_key` | تتحقق من `contest_v2_authorized_halaqas()`، تنشئ صف `donor_contests` (`contest_kind='prayer_v1'`, `status='pending'`) + `contest_v2_configs` + `contest_rules(v1)` + `contest_scopes` + `contest_participants` في معاملة واحدة ذرية. |
| `contest_v2_decide(...)` | `p_contest_id, p_decision, p_reason` | لمدير النظام فقط (`is_admin()`). تتحقق من `contest_kind = 'prayer_v1'` وتجمد `contest_rules.frozen_at` وتضبط `run_status` (`upcoming` أو `active` حسب `starts_on`) وترسل الإشعارات. |
| `contest_v2_enroll(...)` | `p_contest_id, p_student_ids, p_join_date` | إدراج idempotent (`ON CONFLICT DO NOTHING`) يتحقق من `late_join_allowed` و`late_join_deadline` ومن انتماء الطالب لنطاق المسابقة. |
| `contest_v2_assign_recorder(...)` | `p_contest_id, p_recorder_id, p_halaqa_id, p_prayer_codes, p_valid_until` | تفويض محصور بنطاق المسابقة؛ لا يمنح أي دور آخر. |
| `contest_v2_revoke_recorder(...)` | `p_recorder_assignment_id, p_reason` | تضبط `revoked_at = now()` وتُحدّث `sync_seq` لإصدار `tombstone` للعميل في الـ Delta القادم. |
| `prayer_records_upsert_batch(...)` | `p_contest_id, p_items jsonb` (كل عنصر: `op_id, student_id, prayer_date, prayer_code, fact_status, mosque_id, mosque_label, expected_revision, client_recorded_at`) | تأخذ `FOR SHARE` على `contest_v2_configs`. تعالج كل عنصر باستقلالية (لا تسقط الدفعة بسبب عنصر واحد): تتحقق من `contest_op_receipts(op_id)` للـ idempotency، وتفحص التفويض والتاريخ المحلي والمهلتين (`initial_record_grace_days` / `edit_grace_days`) و`expected_revision`. تُرجع مصفوفة نتائج لكل عنصر (`applied`, `duplicate_noop`, `conflict`, `routed_to_correction`, `rejected`). |
| `prayer_records_decide_correction(...)` | `p_request_id, p_approve, p_note` | للمشرف المخول أو مدير النظام (ومدير النظام فقط بعد `in_review` أو بعد إعادة الفتح). تطبق التعديل مع زيادة `revision` وسجل تدقيق. |
| `contest_v2_recorder_signoff(...)` | `p_contest_id, p_note` | يقرّ الراصد بانتهاء مزامنة أجهزته خلال مرحلة `in_review`. |
| `contest_v2_finalize(...)` | `p_contest_id, p_idempotency_key, p_force_with_unrecorded, p_reason` | لمدير النظام فقط. تأخذ `FOR UPDATE` على `contest_v2_configs`، تتحقق من `run_status = 'in_review'` ومن عدم وجود طلبات تصحيح معلقة، تحسب `contest_results` بـ `result_version = COALESCE(approved_result_version, 0) + 1`، تحدّث `run_status = 'finalized'` وتولد سجل الشهادات بشكل idempotent. |
| `contest_v2_reopen(...)` | `p_contest_id, p_reason` | لمدير النظام فقط. تعيد `finalized -> in_review` مع تسجيل إلزامي في `contest_audit_log` دون حذف `contest_results` السابقة. |
| `contest_v2_summary(p_contest_id)` | `p_contest_id` | تجميعي فقط حسب الدور (للمانح: أرقام إجمالية بلا صفوف صلاة فردية). |
| `contest_v2_student_progress(...)` | `p_contest_id, p_student_id` | لولي الأمر (أبناؤه فقط) أو الطاقم المخول. تُرجع تقويم الطالب ونقاطه ونسبته ورتبته فقط إن سمحت القاعدة. |
| `contest_v2_leaderboard(...)` | `p_contest_id, p_halaqa_id, p_limit, p_offset` | محظور على `guardian` و`donor` (`42501`). مرقم الصفحات ومقيد بنطاق المشرف/المحفظ. |
| `contest_v2_delta(...)` | `p_cursor_seq bigint, p_contest_ids uuid[], p_limit int` | يُرجع فقط التغييرات ذات `sync_seq > p_cursor_seq` ضمن نطاق المستخدم + `tombstones` (مسابقات سُحب الوصول إليها أو طلاب نُقلوا) + `next_cursor_seq` + `has_more`. |

**رموز الأخطاء الموحدة (`ERRCODE` + `message` ثابتة):**  
`ERR_NOT_ALLOWED (42501)`، `ERR_USE_V2_APPROVE (22023)`، `ERR_FUTURE_DATE`، `ERR_OUT_OF_CONTEST_RANGE`، `ERR_BEFORE_JOIN_DATE`، `ERR_EDIT_GRACE_EXPIRED`، `ERR_REVISION_CONFLICT`، `ERR_CONTEST_FINALIZED_LATE_SYNC`، `ERR_PENDING_CORRECTIONS_EXIST`، `ERR_UNRECORDED_REQUIRES_FORCE`، `ERR_RECORDER_REVOKED`.

---

## 7. مصفوفة الصلاحيات الأمنية (RBAC & RLS Matrix)

| الدور | إنشاء مسابقة | اعتماد/إغلاق/إعادة فتح | تفويض راصد | رصد صلاة | طلب/اعتماد تصحيح | لوحة المتصدرين | تقدم طالب فردي | سجل الصلاة الموحد |
|---|---|---|---|---|---|---|---|---|
| **مدير النظام** | نعم | **نعم (حصريًا)** | نعم | إدارة وتعديل موثق | اعتماد الكل | نعم (ضمن النطاق) | نعم | ضمن الصلاحية |
| **مشرف** | ضمن حلقاته/مركزه | لا | ضمن نطاقه | ضمن نطاقه | طلب + اعتماد خلال `active/in_review` | ضمن نطاقه فقط | ضمن نطاقه فقط | ضمن نطاقه فقط |
| **محفظ** | حلقاته فقط | لا | لا (أو بإذن الإدارة) | طلابه فقط | طلب فقط | طلاب حلقاته فقط | طلابه فقط | طلابه فقط |
| **مسؤول رصد معين** | لا (إلا بدوره الأصلي) | لا | لا | **نطاق وتواريخ وصلوات التفويض فقط** | طلب فقط | **لا** (إلا قائمة طلاب رصده) | لا (إلا حالة الرصد) | **محظور خارج التفويض** |
| **ولي الأمر** | لا | لا | لا | **لا** | لا (V1) | **محظور (`42501`)** | **أبناؤه فقط** | **أبناؤه فقط** |
| **المانح** | اقتراح ضمن حلقاته | لا | لا | **لا** | لا | **محظور (`42501`)** | **محظور** (يرى `summary` تجميعي فقط) | **محظور تمامًا** |
| **طالب (إن وجد حسابه)** | لا | لا | لا | لا | لا | حسب إعداد المسابقة | نفسه فقط | نفسه فقط |
| **`anon`** | محظور | محظور | محظور | محظور | محظور | محظور | محظور | محظور |

---

## 8. قواعد الحساب الموحدة و12 نموذج اختبار مرجعي (Golden Fixtures)

### الصيغ الحسابية الحتمية (تُنفذ حرفيًا في SQL وKotlin وJS)
1. **الأيام الشاملة:** `total_days = (ends_on - starts_on) + 1`، و`total_contest_opps = total_days * cardinality(prayer_codes)`.
2. **الفرص الفعالة للمسابقة:** `effective_contest_opps = total_contest_opps - suspended_opps`.
3. **فرص الطالب الأساسية:** `student_base_opps = effective_contest_opps` (أو للانضمام المتأخر: الفرص غير المعلقة من `join_date` حتى `ends_on`).
4. **المقام المحتسب (`counted_opps`):**
   - إذا `excuse_policy = 'exclude_from_denom'`: `counted_opps = student_base_opps - excused_opps`.
   - إذا `excuse_policy = 'keep_in_denom'`: `counted_opps = student_base_opps`.
5. **شرط الأهلية (بدون Float مطلقًا):**
   - `rate_computable = (counted_opps > 0)`
   - `rate_ok = (min_rate_pct IS NULL) OR (rate_computable AND points * 100 >= min_rate_pct * counted_opps)`
   - `cov_ok = (min_coverage_pct IS NULL) OR (effective_contest_opps > 0 AND counted_opps * 100 >= min_coverage_pct * effective_contest_opps)`
   - `eligible = rate_computable AND rate_ok AND cov_ok`
6. **السلسلة (`longest_streak`) في المسابقات متعددة الصلوات:** يوم مكتمل = كل الصلوات المطلوبة وغير المستبعدة فيه محققة (`points_on_day = required_non_excused_on_day`). اليوم المعلق بالكامل أو المعذور بالكامل (مع `exclude_from_denom`) **شفاف** (لا يزيد ولا يكسر). اليوم غير المرصود أو الناقص **يكسر السلسلة**.
7. **الترتيب:** `RANK() OVER (ORDER BY eligible DESC, points DESC, <tie_metric> DESC)`؛ والترتيب المظهري داخل نفس الرتبة فقط بـ `full_name ASC, student_id ASC`.

### جدول النماذج المرجعية الـ12 (تم التحقق من جميع نتائجها برمجيًا بـ Python 3.11.2)

| Fixture ID | السيناريو | الإعدادات (`total / susp / enrolled / qual / exc / unrec`, السياسة, حد النسبة, حد التغطية) | `points` | `counted_opps` | `rate_display` | `completeness` | `coverage` | `eligible` |
|---|---|---|---:|---:|---:|---:|---:|---|
| **F01** | التزام كامل 40/40 | `40/0/40/40/0/0`, exclude, 90%, 75% | 40 | 40 | `100.00%` | `100.00%` | `100.00%` | `true` |
| **F02** | حد 90% بالضبط (36/40) | `40/0/40/36/0/0`, exclude, 90%, 75% | 36 | 40 | `90.00%` | `100.00%` | `100.00%` | `true` |
| **F03** | أقل من 90% (35/40) | `40/0/40/35/0/0`, exclude, 90%, 75% | 35 | 40 | `87.50%` | `100.00%` | `100.00%` | `false` |
| **F04** | 3 أعذار مستبعدة (35/37) | `40/0/40/35/3/0`, exclude, 90%, 75% | 35 | 37 | `94.59%` | `100.00%` | `92.50%` | `true` |
| **F05** | 3 أعذار غير مستبعدة (35/40) | `40/0/40/35/3/0`, keep, 90%, 75% | 35 | 40 | `87.50%` | `100.00%` | `100.00%` | `false` |
| **F06** | مقام صفر (كل الأيام معذورة) | `10/0/10/0/10/0`, exclude, 90%, 75% | 0 | 0 | `NULL` | `100.00%` | `0.00%` | `false` |
| **F07** | فشل حد التغطية (12 عذرًا) | `40/0/40/28/12/0`, exclude, 90%, 75% | 28 | 28 | `100.00%` | `100.00%` | `70.00%` | `false` |
| **F08** | انضمام متأخر يوم 11 (تغطية 75% بالضبط) | `40/0/30/29/0/0`, exclude, 90%, 75% | 29 | 30 | `96.67%` | `100.00%` | `75.00%` | `true` |
| **F09** | انضمام متأخر يوم 21 (فشل التغطية 50%) | `40/0/20/20/0/0`, exclude, 90%, 75% | 20 | 20 | `100.00%` | `100.00%` | `50.00%` | `false` |
| **F10** | تعليق طارئ ليومين (38 فرصة فعالة) | `40/2/38/35/0/0`, exclude, 90%, 75% | 35 | 38 | `92.11%` | `100.00%` | `100.00%` | `true` |
| **F11** | الصلوات الخمس 40 يومًا (5 غير مرصود) | `200/0/200/180/0/5`, exclude, 90%, 75% | 180 | 200 | `90.00%` | `97.50%` | `100.00%` | `true` |
| **F12** | حد الفاصلة العائمة (27/30 = 90%) | `30/0/30/27/0/0`, exclude, 90%, 75% | 27 | 30 | `90.00%` | `100.00%` | `100.00%` | `true` |

**نموذج التعادل (F13 — تعادل 4 طلاب على المركز الثالث مع `winners_count = 3`):**
- الطالب أ: 40 نقطة ← `rank = 1`, `is_winner = true`
- الطالب ب: 39 نقطة ← `rank = 2`, `is_winner = true`
- الطلاب ج، د، هـ، و: 38 نقطة (متساوون في معيار التعادل) ← جميعهم `rank = 3`, ووفق `last_rank_tie_mode = 'include_all_tied'` يكون الأربعة `is_winner = true` (إجمالي 6 مكرّمين)، والطالب ز (37 نقطة) يحصل على `rank = 7`, `is_winner = false`.

---

## 9. خطة الترحيل الآمن والمزامنة التفاضلية والتراجع

1. **ترتيب التنفيذ الآمن (SQL أولًا ← ثم Staging ← ثم العملاء ← ثم تفعيل Flag):**
   - **خطوة 1:** تطبيق ترحيل SQL إضافي (Additive) فقط على Staging، والتحقق من عدم كسر أي RPC من العقود الستة القديمة.
   - **خطوة 2:** تشغيل اختبارات `RLS/IDOR` و`EXPLAIN ANALYZE` واختبارات التزامن (`finalize` ضد `upsert_batch`) على Staging.
   - **خطوة 3:** نشر Android 2.91.39 (`versionCode 29140` بعد التأكد من عدم استخدامه) وWeb V1 مع `ContestsV2Feature.enabled = false` افتراضيًا (أو مرتبط باستجابة `contest_v2_capabilities()`).
   - **خطوة 4:** تطبيق ترحيل SQL على الإنتاج بإذن صريح، ثم تفعيل Flag تدريجيًا لجمعية/حلقة تجريبية قبل التعميم.
2. **بروتوكول المزامنة التفاضلية (Android Room + Web IndexedDB):**
   - **الكتابة الذرية:** حفظ سجل الصلاة محليًا + إدراج عملية في Outbox بـ `op_id` (UUID v4 ثابت عند إعادة المحاولة) و`account_user_id` داخل معاملة Room/IndexedDB واحدة؛ لا تأكيد للمستخدم قبل نجاح المعاملة المحلية.
   - **تقدم الـ Cursor:** يُحفظ `next_cursor_seq` داخل نفس المعاملة التي تدمج دفعة `contest_v2_delta` وتطبق `tombstones`؛ لا يُحدّث الـ cursor أبدًا قبل نجاح الدمج.
   - **معالجة 401 وتبديل الحساب:** خطأ 401 يوقف المزامنة مؤقتًا دون مسح Outbox؛ تسجيل الدخول بحساب مختلف يبدّل namespace القراءة والكتابة دون إرسال عمليات الحساب السابق بـ JWT الحساب الجديد.
   - **Room Migration:** ترقية صريحة `Migration(N, N+1)` دون `fallbackToDestructiveMigration` مع تحديث `app/schemas/` وتمرير فحص `git diff --exit-code -- app/schemas`.
3. **التراجع الآمن (Non-Destructive Rollback):**
   - إطفاء Feature Flag (أو إرجاع `enabled: false` من `contest_v2_capabilities()`) يعيد جميع العملاء فورًا إلى V1 دون حذف أي جدول أو صف من `student_prayer_facts` أو `contest_results`.

---

## 10. بوابات التحقق الإلزامية قبل البدء بالتنفيذ

نظرًا لأن 36 ملفًا وبيانات كتالوج كاملة لم تكن متاحة في هذه البيئة، يجب إغلاق البوابات الخمس الآتية **قبل كتابة أول سطر ترحيل SQL**:

1. **بوابة كتالوج Supabase (قراءة فقط):** تشغيل `database/READ_ONLY_CATALOG_QUERIES.sql` على الإنتاج للتحقق من:
   - عمود `permissive` لسياسات `competition_seasons` و`donor_contests`.
   - `proacl` لجميع دوال `contest_*` (خاصة `contest_notify_related`) وتعريف `is_admin()` و`assoc_ok()` و`contest_user_halaqas()`.
   - وجود أو غياب جدول عضويات الطلاب الثانوية واسمه الدقيق.
2. **بوابة مطابقة Git & CI:** فحص الفارق `git log --stat a633919e..75f7b11c` في `halaqati-app` وتحديد commit الأساس المعتمد، ومراجعة خطوة التوقيع الكاملة في `.github/workflows/halaqati-v29130-validation.yml`.
3. **بوابة بنية Offline الحالية:** قراءة `OfflineQueue.kt` و`OfflineDatabase.kt` و`HalaqatiMigrations.kt` و`MobileDeltaMerge.kt` و`v29135_scoped_delta.sql` في Android، وقراءة طبقة التخزين المحلي الحالية في Web (`app.js` / `ui.js`) لضمان دمج V2 داخل نفس محرك المزامنة دون محرك موازٍ.
4. **بوابة محرك الشهادات والإشعارات:** قراءة `2026-10-09-rc24-certificate-archive-rendering-core-design.md` و`halaqati-notify/index.ts`.
5. **بوابة تحديث Graphify وقياسات Baseline:** تشغيل Graphify على المستودعين في البيئة المتصلة، وتسجيل قياسات p50/p95 الأساسية لشاشات التسميع والمزامنة في 2.91.38 قبل بدء المرحلة 2.

---

## 11. ما استُبعد من الحكم (Declined to Judge)

وفقًا لمنهجية المراجعة الهندسية الصارمة (`Superpowers/code-reviewer.md`):
- **تفاصيل الكود الداخلي للـ 36 ملفًا غير المرفقة** (مثل `HalaqatiRepository.kt`، `OfflineDatabase.kt`، `ContestsScreens.kt` الكامل، `halaqati-notify/index.ts`): استُبعد الحكم القطعي على سطورها لعدم توفرها محليًا في بيئة المراجعة، ورُبطت ببوابات التحقق في القسم 10.
- **حالة `permissive/restrictive` ومنح `proacl` الفعلية في الإنتاج:** لم تُجزم بوجود ثغرة فعلية حاليًا في الإنتاج لغياب هذه الأعمدة عن `PRODUCTION_CATALOG_AR.md`، وصُنفت كـ `P0 Gate` يجب تأكيده عبر `READ_ONLY_CATALOG_QUERIES.sql`.
- **تصميم قوالب المستقبل (الحفظ والمراجعة والأخلاق والفرق):** خارج نطاق V1 وفق قرارات المستخدم المعتمدة.
