# مواصفات تجربة المصحف المرجعية (Spec v2.1 → 2.91.59)

المرجع المعماري المغلق لمسار المصحف التفاعلي في تطبيق **حلقاتي (Halaqati Android)**، موثّقاً بعد تدقيق فرع `candidate/2.91.58-mushaf` (المصدر `b3cb86a` والبناء الموقّع `cf97332`) وتحديثات حزمة `2.91.59`.

---

## 1. جرد الإنجاز المثبّت في `2.91.58`

| المحور الهندسي | الحالة | الدليل المصدري |
|---|---|---|
| الرسم الموضعي بالطبقات الثلاث فوق `DkBitmaps` دون إبطال الكاش | مكتمل | `MushafDkPage.kt` (`853471cc`, `b3cb86a0`) |
| حارس المقرر + Clamp باتجاه السحب + تبهيت الكلمات خارج المقرر | مكتمل | `MushafScreen.kt`, `MushafEngine.clipped` |
| المسودة المحلية `Room` بمفتاح مركّب + حماية تعديل الملاحظات لـ `V4/V7` | مكتمل | `RecitationDialog.kt`, `HalaqatiRepository.saveMushafNote` |
| آلة الإيماءات وقفل التكبير `GestureStateMachine` (`LONG_PRESS_MS = 320L`) | مكتمل | `MushafDkPage.kt`, `MushafScreen.kt`, `MushafWordLensTest.kt` |
| العدسة العائمة الملتصقة بالصفحة مع مطابقة ألوان العلامة (`nearestInk`) | مكتمل (جاري تسريعها في `2.91.59`) | `MushafWordLens.kt` |
| الترحيل `103_mushaf_scoped_marking.sql` | مختبَر على PostgreSQL 17 بـ CI؛ بانتظار التطبيق على Supabase الحي | `source/migration/manual/103_mushaf_scoped_marking.sql` |

---

## 2. مواصفة حزمة `2.91.59`

### 2.1 نظام حركة قلب صفحات المصحف الواقعي (60fps — GPU فقط)
- **التنفيذ المصدري:** `MushafMotion.kt` (`MushafTurnStyle`, `MushafMotionPrefs`, `computeMushafPageTurn`, `Modifier.mushafPageTurn`, `rememberMushafBookEntrance`).
- **الاتجاه والزاوية (RTL):** الصفحة المغادرة (`offset < 0`) تُطوى حول محور الكعب الأيمن `TransformOrigin(1f, 0.5f)` بزاوية `rotationY: 0° → -28°` ومسافة كاميرا `12f * density` وشفافية `1.0 → 0.75` مع تدرّج ظل كعب ديناميكي (`alpha 0.0–0.28`).
- **الصفحة القادمة (`offset >= 0`):** ترتفع بنعومة من العمق (`scale: 0.96f → 1.0f`, `alpha: 0.65f → 1.0f`) دون أي إعادة رسم لصور `DkBitmaps`.
- **عزل اللمس:** الإبقاء على حارس `abs(offset) < 0.999f` حتى لا تعترض الصفحة المجاورة غير المرئية أي لمسة.
- **الاستجابة اللمسية وفتح الدفّة:** `HapticFeedbackType.TextHandleMove` خفيف عند استقرار `settledPage`، مع انتقال فتح لطيف `180ms` عبر `rememberMushafBookEntrance`.
- **التوافق وإمكانية الوصول:**
  - يتعطّل الدوران ثلاثي الأبعاد والظل تلقائياً عند `LocalReducedMotion.current == true` أو التكبير (`zoom > 1.02f`) أو فتح العدسة (`activeId != null`).
  - يتوفر خيار تبديل محلي (`MushafMotionPrefs`) بين **حركة المصحف الورقي (`BOOK_FOLD`)** و**التمرير الكلاسيكي (`CLASSIC`)** في `QuickAppearanceRow` أو شريط إعدادات المصحف.

### 2.2 تسريع العدسة العائمة وتموضعها الآمن
- **السحب المباشر داخل العدسة:** إضافة `detectDragGestures` بجانب `detectTapGestures` في `MushafWordLens.kt` لمسح الحروف والحركات بسلاسة مع نبضة لمسية خفيفة عند تغيّر الرمز.
- **الاقتراح الذكي للنوع:** تقليص النقرات من 4 إلى 2 عبر اقتراح تلقائي (`suggestMarkKindForCodePoint`) يميّز الحركات (`MarkKind.Harakah`) عن الحروف (`MarkKind.Word`) عند اللمس أو السحب المباشر على الكلمة المكبّرة، مع إبقاء حرية التعديل اليدوي وزر «اعتماد التحديد» متوافقَين مع اختبارات الانحدار.
- **حماية التداخل مع `MushafDock`:** حساب التموضع الرأسي عبر `computeLensVerticalLayout` بطرح `dockBottomInsetPx` الصريح من المساحة المتاحة حتى لا تتداخل العدسة مع الشريط السفلي في الهواتف الصغيرة.

### 2.3 تنقل مريح وتنبيه غير متكرر
- **Debounced Snackbar:** استبدال `Toast.makeText` الخام لرسالة «الموضع خارج المقرر» بـ `SnackbarHostState` محمي بـ `OutsideScopeDebouncer(1_400L)` لمنع تكدّس التنبيهات عند النقر السريع.
- **تنقل سلس أثناء التظليل والممحاة:** إتاحة أزرار/حواف تنقل خفيفة للصفحة السابقة والتالية عندما يكون `userScrollEnabled` معطّلاً في وضعَي `Tool.Highlight` و`Tool.Erase`.

### 2.4 الحفاظ على ثوابت التقييم والأوفلاين
- عدم المساس بقواعد التقييم `V7` أو السجلات التاريخية `V4/V7` أو تعديلات الملاحظات (`PATCH` فقط عبر `saveMushafNote`).
- عدم استنتاج الحرف العربي من رقم الـ glyph؛ الاعتماد الحصري على `InkFocus(index, code, version)` مع `DK_VERSION`.

---

## 3. بوابات الإطلاق الإنتاجي الإلزامية قبل التعميم

1. **قاعدة البيانات (Supabase الحي `xlxzwucqdtggkfwwqibk`):**
   - أخذ لقطة أساس جديدة لأعداد `recitation_entries`، ثم تطبيق `source/migration/manual/103_mushaf_scoped_marking.sql`.
   - التحقق من قبول الحقول (`dk_index`, `dk_code`, `dk_version`, `whole_prompt`) وبقاء 14 سياسة RLS وجميع سجلات `V4/V7` بلا تغيير.
2. **اختبار الجهاز الفعلي (10 دقائق — 8 سيناريوهات):**
   - وضع الطيران + قتل العملية واستعادة المسودة، التكبير بإصبعين ثم رفع إصبع، قلب العدسة في السطر الأول والأخير مع `MushafDock`، معايرة `320ms`، وسلاسة قلب الصفحة 60fps في الوضعين العادي ومخفف الحركة.
3. **اختبارات CI والانحدار:**
   - نجاح `mushaf-v2-checks.yml` بالكامل (`MushafMotionTest`, `MushafWordLensTest`, `MushafMarkRenderingTest`, `PlanOfflineColdReopenDeviceTest`, `ZoomPinchTest`, `DkHitAccuracyTest`, واختبار SQL 103) قبل بناء APK موقّع نهائي.
