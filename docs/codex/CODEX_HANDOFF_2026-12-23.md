# Codex handoff — حلقاتي | 2026-12-23

## الوضع الحالي

هذه الحزمة للتسليم والتنفيذ لاحقاً عبر Codex. لم تُنفذ أي تغييرات Android أو SQL، ولم تُطبق أي Migration، ولم يصدر APK. الفرع الجديد مبني على رأس PR #138 ليحافظ على عمل Halaqati Spatial وجلسات التسميع السابق، وPR #137 جزء من السياق. لا دمج للإنتاج أو PR السابق، ولا إلغاء أو استبدال لمجهود سابق.

- المستودع: `syounis212004-sys/halaqati-app`
- الفرع: `codex/guardian-mushaf-stability-handoff-20261223`
- الفرع الأساس: `codex/session-steps-cairo-20261222` (PR #138 مفتوح؛ مبني على `candidate/2.91.59-mushaf`).
- الوثيقة المرجعية: [المواصفات والخلفية](../superpowers/specs/2026-12-23-halaqati-guardian-mushaf-stability.md)
- خطة التنفيذ مع الاختبارات والأوامر: [Implementation plan](../superpowers/plans/2026-12-23-halaqati-guardian-mushaf-stability.md)
- PR #139: إصلاح تسجيل ولي الأمر في الحلقات المستقلة SQL-only، ما زال Draft بحسب التحقق من GitHub. مطابقة NULL الصحيحة، توقف الإسناد التلقائي غير المرغوب، مراجعة المحفظ المستقل. نجح 12/12 اختبار شرط SQL قراءة فقط، لم يثبت RPC end-to-end أو تطبيق إنتاجي. افحص الحالة الفعلية قبل اعتمادها. لا تفترض أنه منشور. لا تعيد نقل الطلاب للجمعية المحذوفة أو الموقوفة.
- ملاحظات الصور الخاصة ليست مرفوعة بصورتها الأصلية لحماية أسماء الطلاب وهوياتهم وتواريخ ميلادهم. المواصفات تنقل المتطلبات الوظيفية والبصرية المحددة منها. استخدم بيانات اختبار وهمية أو صور مخفية الهوية فقط في GitHub.

## الأمر الجاهز لإرساله إلى Codex

```text
ابدأ تنفيذ حزمة حلقاتي الفعلية في المستودع syounis212004-sys/halaqati-app، على الفرع codex/guardian-mushaf-stability-handoff-20261223، ولا تنشئ فرعاً منفصلاً يتجاهل PR #138. اقرأ أولاً AGENTS.md وdocs/PROJECT_MEMORY.md ثم هذا الملف وملفي المواصفات والخطة المشار إليهما. استخدم مهارات Halaqati App Development وSystematic Debugging وTDD وSecurity Hardening وUI UX Pro Max وVerification Before Completion وGraphify وفق تعليمات المستودع. حافظ على التصميم الحالي قيد التطوير ولا تنشئ نموذجاً تجريبياً بدلاً من الكود الإنتاجي.

ابدأ بـ P0: إلغاء جلسات الحسابات المحذوفة أو الموقوفة بشكل آمن على الخادم وAndroid ومنع وصولها ومزامنتها فور التأكد مع الحفاظ على Offline للحسابات السليمة؛ وإصلاح انتقال الطالب الخاتم إلى مسار التثبيت تلقائياً من المصدر الموثوق لمحرك الخطط، مع الأرشفة الدقيقة وعدم فقد التاريخ أو إنشاء خطط مكررة. افحص الحالات المشابهة قراءة فقط ولا تغيّر بيانات طالب فعلي قبل الاعتماد.

ثم نفذ P1: تعديل مصحف الطالب بأدوات مستقلة للصفحة والمواضع وتصميم أصغر وحركات واضحة دون تغيير الرسم العثماني أو تسجيل علامات خاطئة أثناء التكبير؛ وفصل حالة آخر جلسة عن آخر تسميع فعلي في واجهة ولي الأمر؛ وعرض نوع التسميع والسورة والآيات والصفحات الفعلية والجودة والأخطاء والتلقين، والغياب بعذر/بدون أو عدم التسميع بشكل صحيح؛ وإعادة تصميم بطاقة الطالب والترحيب والآية والنشاط والمقرر اليومي بسطر واحد.

التزم Cairo وRTL والوضعين الفاتح والداكن. الزخارف الإسلامية مطلوبة وثابتة الهوية، لا تحذفها ولا تجعل التصميم Flat. نفّذ تدرجات متعددة الطبقات وعمق بصري ثلاثي الأبعاد وظلال ناعمة وإضاءة متناسقة وأيقونات موحدة من المكتبات المتوافقة مثل Material Symbols/Phosphor وMaterial 3 Expressive بعد تحقق التوافق والترخيص، مع Compose spring/press/number animations واستجابة لمسية وتخفيف الحركة عند الحاجة. لا تستخدم صور AI ولا أصولاً ثقيلة. لا تغيّر قواعد التقييم أو خطط الصفحات أو مساري الطلبة أو حماية RLS.

نفذ خطة TDD على مراحل، أصلح السبب الجذري وليس العرض، وافحص SQL في staging فقط، حافظ على offline/outbox وحسابات وصلاحيات مستقلة والجمعيات الفعلية. فعّل GitHub Actions للفرع حسب الـ workflows الفعلية، راقب البناء حتى نهاية كل تشغيل وأصلح الفشل وأعده تلقائياً، واستخرج لقطات شاشة Android فعلية للثيمين وفيديو للحركات بدون بيانات شخصية، واكتب تقريراً يثبت كل اختبار بالنتيجة والرابط. حدّث Graphify وPROJECT_MEMORY. ارفع commits للحزمة على نفس الفرع/PR المخصص وابقه Draft. لا تدمج إلى الإنتاج أو تطبق SQL على الإنتاج أو تنشر APK دون موافقتي. لا تطلب موافقات صغيرة على تفاصيل التصميم؛ اطلب فقط عند قرار أمني/مالي/هجرة بيانات يحتاج إذناً حقيقياً. إذا تعذر اختبار معين، اذكره صراحة ولا تدّع اكتمال التنفيذ.
```

## أوامر بداية العمل (من نسخة Git حقيقية مصادق عليها)

```bash
git fetch origin
git switch codex/guardian-mushaf-stability-handoff-20261223 || git switch --track origin/codex/guardian-mushaf-stability-handoff-20261223
git status -sb
git log -5 --oneline
cat AGENTS.md
bash tools/knowledge/bootstrap.sh
cat docs/PROJECT_MEMORY.md
graphify query "guardian home latest attendance recitation student Mushaf navigation and mark rendering" --budget 900
graphify query "revoked account lifecycle session and offline outbox security" --budget 900
graphify query "khatm smart plan completion stabilization track transition archive" --budget 900
cat docs/superpowers/specs/2026-12-23-halaqati-guardian-mushaf-stability.md
cat docs/superpowers/plans/2026-12-23-halaqati-guardian-mushaf-stability.md
gh workflow list --all
```

لا تنفذ أي أمر ينقل / يحذف بيانات إنتاجية أو يدمج البرانش. تحقق من توفر Gradle CLI وGitHub CLI وبيئة الاختبار وSupabase staging قبل أمر build/migration؛ الخطة تحتوي أوامر التحقق والتعامل مع فشل CI. استعمل نتائج Graphify خطوة خطوة ثم حدّث graph/snapshot طبق AGENTS.md. حافظ على أي تعديلات موجودة للمستخدم.
