# P0 استمرار R2 — لا إذن تنفيذ P1
الفرع الحالي يستند إلى 49b353b6abae0b777676ce4ddb41540b4005fbf3، والقاعدة التشغيلية b244d5f4.
## أدلة جديدة
- بصمات الدوال الـ12 تطابقت مع manifest السابق. تم التقاط 37 trigger وتعريفاتها وحالة تشغيلها، وACL الفعلية anon/authenticated للدوال، وحالة RLS وعدد السياسات على 7 جداول. هذا snapshot لا يثبت صحة كل سياسة أو أذونات RPC، ويلزم rehearsal على staging.
- PostgreSQL production version 17.6؛ aa_mushaf_marks_guard_v1 BEFORE INSERT/UPDATE يسبق rc15_guard_recitation_track ترتيبًا أبجديًا. اختبار فقدان الرد يجب أن يراعي أن EXCLUDED في ON CONFLICT يحمل آثار BEFORE INSERT. لا نفترض أن إعادة التحويل حتمًا تفشل. اختبر نفس مسار EXCLUDED والـ fixture دون الادعاء بمحاكاة HTTP كاملة.
- Web pinned 36e5317bc38bfc23cfec7af09da018b9ee74a519: web-src/src/core/runtime.js:357 يقوم upsert(d,{onConflict:'id'}).select('id').single() للسجل الحالي، وinsert للسجل الجديد؛ L358 يحذف السجلات غير المحتفظ بها. native/students.js:420 يكتب track_code مباشرة. plans/runtime.js:198 قراءة محدودة 10000؛ لا دليل اكتمال. أي tightening يكسر POST/upsert القديم ممنوع. يلزم أيضًا حماية عمليات حذف متعددة الصفوف وعدم فقدان علامات المصحف عند تعديلات قديمة.
- NativeAppUpdater.kt:18 مصدر التحديث https://syounis212004-sys.github.io/halaqati-web/version.json؛ ملف version.json في commit الويب أعلاه يشير إلى 2.91.23/29124 وmandatory=false. لم يتحقق endpoint المنشور أو شهادة توقيع APK. لا ادعاء أن 2.91.41/29142 محجوز نهائيًا. يجب عدم إعادة نشر APK أقدم أو تغيير manifest قبل اعتماد بوابات النشر.
## تشغيل الأدلة
- PostgreSQL: اختبارات تاريخ المسار مع جلسة سابقة، وتحويل المراجعة، وإعادة إرسال upsert بعد canonicalization، بالإضافة إلى probes السابقة.
- Kotlin: selftest يستدعي الدوال الحقيقية دون إعادة تنفيذها، ويثبت الفرق بين terminal وexpectedStart، مع positive controls للتثبيت. ليس اختبار repository/Room أو UI كاملًا.
- Android: CI مستقل لا ينتج APK للنشر ولا يتصل بالإنتاج، يشغّل Gradle/Robolectric ويفحص schema. اختبارات الانحدار الموجودة controls وليست بديلًا عن اختبار repository end-to-end جديد.
## بوابات
G0 CLOSED؛ G1 OPEN (endpoint/signing/version reservation)؛ G2 OPEN (reference/ACL/trigger inventory captured, policy/rehearsal not complete)؛ G3 OPEN (runtime evidence expanded, missing full offline/Room/as-of/scheduler and conflict flows)؛ G4 OPEN (Web source paths pinned, no runtime parity)؛ G5 OPEN (independent sign-off). لا ترحيل ولا تعديل تشغيل ولا إصدار قبل إغلاق جميعها.
