# Halaqati Skills Index (`SKILLS_INDEX.md`)

الفهرس المركزي الموحّد لجميع مهارات الوكلاء في مستودع **`syounis212004-sys/halaqati-app`** (متوافق مع **ChatGPT** و**Codex** و**Gemini** و**Claude**).

> **قاعدة الأولوية:** تعليمات المستودع في [`AGENTS.md`](AGENTS.md) و[`CLAUDE.md`](CLAUDE.md) و[`GEMINI.md`](GEMINI.md) وقيود `.claude/enforce/` وملفات `source/` تتقدّم دائمًا على أي قاعدة عامة داخل مهارات الطرف الثالث.  
> **سلامة المشروع:** هذا الفهرس والتعديلات الخاصة بالمهارات لا تعدّل كود التطبيق (`source/`) ولا Supabase ولا workflows النشر.

---

## 1. تعليمات الاكتشاف والاستخدام حسب المنصّة

| المنصّة / الوكيل | نقطة الدخول التلقائية | مسار المهارات الأساسي | طريقة الاستدعاء الموصى بها |
| :--- | :--- | :--- | :--- |
| **Codex** (OpenAI) | [`AGENTS.md`](AGENTS.md) | `.agents/skills/` و`.codex/skills/` | استدعِ `$<skill-name>` (مثل `$ecc`، `$to-spec`، `$anti-slop-ui`، `$ui-design-pipeline`، `$graphify`) أو اقرأ `SKILL.md` مباشرةً. |
| **Claude Code / Claude** | [`CLAUDE.md`](CLAUDE.md) | `.claude/skills/` | عبر أداة المهارات أو `/skill-name`؛ للمهارات الموسومة بـ `disable-model-invocation` (مجموعة `thinking-*`) اقرأ `SKILL.md` وطبّق الإجراء يدويًا. |
| **Gemini / Antigravity** | [`GEMINI.md`](GEMINI.md) + [`AGENTS.md`](AGENTS.md) | `.agents/skills/` و`.claude/skills/` | اقرأ `SKILLS_INDEX.md` أولًا ثم افتح `SKILL.md` للمهارة المناسبة فقط (التحميل التدريجي لتوفير التوكنز). |
| **ChatGPT** (Web / GitHub App) | [`AGENTS.md`](AGENTS.md) + [`SKILLS_INDEX.md`](SKILLS_INDEX.md) | `.agents/skills/` و`.claude/skills/` | اطلب من ChatGPT قراءة `SKILLS_INDEX.md` ثم جلب `SKILL.md` للمهارة المحددة من نفس الفرع دون تحميل المراجع كاملةً إلا عند الحاجة. |

**قاعدة تحميل تدريجي (Token Efficiency):** اقرأ `SKILL.md` فقط عند التوجيه، ولا تحمّل ملفات `references/` أو `examples/` إلا للمرحلة التي تعمل عليها فعلًا.

---

## 2. المهارات الجديدة الموحّدة والأساسية (37 مهارة جديدة + رابطان ← 15 مهارة فاعلة نظيفة)

### أ) مهارات التصميم ومكافحة AI Slop (دمج 24 مهارة ← مهارتان مركزيتان دون فقد أي محتوى فريد)

| المهارة القياسية | المسار الأساسي | رابط `.agents/skills/` | الوظيفة ومتى تُستخدم | الاعتماديات المحلية |
| :--- | :--- | :--- | :--- | :--- |
| `anti-slop-ui` | [`.claude/skills/anti-slop-ui/SKILL.md`](.claude/skills/anti-slop-ui/SKILL.md) | [`.agents/skills/anti-slop-ui`](.agents/skills/anti-slop-ui) | تصميم ومراجعة وتدقيق الواجهات ومنع أنماط AI Slop، وبناء **Visual Contract** قبل تعديل الواجهة. يحتفظ بكامل المراجع والقوالب والسكربتات الفريدة من 9 مهارات سابقة. | `ui-design-pipeline` (اختياري للتسلسل الكامل)، `android-design` / `mobile-android-design` لـ Compose |
| `ui-design-pipeline` | [`.claude/skills/ui-design-pipeline/SKILL.md`](.claude/skills/ui-design-pipeline/SKILL.md) | [`.agents/skills/ui-design-pipeline`](.agents/skills/ui-design-pipeline) | المنسّق الموحّد لتسلسل تصميم الواجهات (Brief → Direction → Dials → Tokens → Composition → Motion → Accessibility → Visual QA → Critic → Pre-Flight). أصلحنا فيه **7 اعتماديات مفقودة** من `ui-master` وواءمناه مع هوية حلقاتي (`HalaqatiTheme` / `Cairo` / RTL). | `anti-slop-ui`, `android-design`, `mobile-android-design`, `animate`, `review-animations`, `break-ui`, `fix-layout-shift`, `halaqati-motion-guidance` |

### ب) مهارات سير العمل والتنسيق (2)

| المهارة | المسار القياسي | متى تُستخدم | ملاحظات |
| :--- | :--- | :--- | :--- |
| `ecc` | [`.agents/skills/ecc/SKILL.md`](.agents/skills/ecc/SKILL.md) | سير العمل الهندسي الافتراضي (Research First → Plan → TDD → Security → Self-Review). | تم توضيح أن إضافة ECC المحلية اختيارية ولا تُفترض في البيئات السحابية. |
| `antigravity-mastery` | [`.agents/skills/antigravity-mastery/SKILL.md`](.agents/skills/antigravity-mastery/SKILL.md) | تصميم مسارات العمل الوكيلة، توجيه النماذج، كتابة `AGENTS.md` الرشيق، وأقفال الأمان `hooks.json`. | تمت إضافة أولوية قواعد مستودع حلقاتي. |

### ج) مهارات الهندسة والمواصفات (Matt Pocock — 5 مهارات جديدة + رابطان رمزيان)

| المهارة | المسار القياسي | متى تُستخدم |
| :--- | :--- | :--- |
| `to-spec` | [`.agents/skills/to-spec/SKILL.md`](.agents/skills/to-spec/SKILL.md) | تحويل النقاش الحالي إلى مواصفة (`SPEC`) قابلة للتنفيذ. |
| `to-tickets` | [`.agents/skills/to-tickets/SKILL.md`](.agents/skills/to-tickets/SKILL.md) | تقسيم الخطة أو المواصفة إلى تذاكر رأسية مع حدود الاعتمادية (`blocking edges`). |
| `implement-spec` | [`.agents/skills/implement-spec/SKILL.md`](.agents/skills/implement-spec/SKILL.md) | تنفيذ مخرجات `to-spec` و`to-tickets` في الشيفرة. |
| `diagnosing-bugs` | [`.agents/skills/diagnosing-bugs/SKILL.md`](.agents/skills/diagnosing-bugs/SKILL.md) | حلقة تشخيص منهجية للأخطاء الصعبة وتراجعات الأداء. |
| `writing-for-agents` | [`.agents/skills/writing-for-agents/SKILL.md`](.agents/skills/writing-for-agents/SKILL.md) | كتابة وتحسين المهارات وملفات `AGENTS.md` / `CLAUDE.md` / `GEMINI.md`. |
| `grill-me` | [`.agents/skills/grill-me`](.agents/skills/grill-me) → [`.claude/skills/grill-me/SKILL.md`](.claude/skills/grill-me/SKILL.md) | استجواب نقدي لتوضيح الغموض قبل كتابة الشيفرة (رابط رمزي، الأصل محفوظ). |
| `improve-codebase-architecture` | [`.agents/skills/improve-codebase-architecture`](.agents/skills/improve-codebase-architecture) → [`.claude/skills/improve-codebase-architecture/SKILL.md`](.claude/skills/improve-codebase-architecture/SKILL.md) | تحسين معمارية الشيفرة وتقليل الاقتران (رابط رمزي، الأصل محفوظ). |

### د) مهارات صقل الواجهات والحركة (Emil Kowalski — 6 مهارات)

| المهارة | المسار القياسي | متى تُستخدم |
| :--- | :--- | :--- |
| `emil-design-eng` | [`.agents/skills/emil-design-eng/SKILL.md`](.agents/skills/emil-design-eng/SKILL.md) | فلسفة هندسة التصميم وتفاصيل التفاعل التي تجعل التطبيق سلسًا ومصقولًا. |
| `animate` | [`.agents/skills/animate/SKILL.md`](.agents/skills/animate/SKILL.md) | بناء الحركة من الصفر (القرار، الغرض، الخصائص، المنحنى، المدة، المقاطعة، الخروج). |
| `review-animations` | [`.agents/skills/review-animations/SKILL.md`](.agents/skills/review-animations/SKILL.md) | مراجعة شيفرة الحركة بمعيار جودة صارم. |
| `break-ui` | [`.agents/skills/break-ui/SKILL.md`](.agents/skills/break-ui/SKILL.md) | اختبار الواجهة ببيانات الحالة الأسوأ (أسماء طويلة، نص عربي/لاتيني، أعداد ضخمة، حالات فارغة). |
| `fix-layout-shift` | [`.agents/skills/fix-layout-shift/SKILL.md`](.agents/skills/fix-layout-shift/SKILL.md) | اكتشاف وإصلاح كل إزاحات التخطيط (`CLS` / قفز المحتوى عند التحميل أو التفاعل). |
| `learn-taste` | [`.agents/skills/learn-taste/SKILL.md`](.agents/skills/learn-taste/SKILL.md) | تحويل تصحيحات التصميم في الجلسة إلى قواعد موثقة في `DESIGN.md` أو مهارة مشروع أو فحص lint. |

---

## 3. جدول التتبع: قبل الدمج ← بعد الدمج (24 مهارة Anti-Slop/UI)

كل النصوص والمراجع والقوالب والسكربتات والتراخيص الفريدة من فرع `chore/install-anti-slop-ui-skills` **محفوظة بالكامل** داخل المهارَتين المركزيتين:

| المهارة السابقة | الوجهة الجديدة (دون فقد محتوى) |
| :--- | :--- |
| `anti-ai-slop-ui` | `.claude/skills/anti-slop-ui/references/anti-ai-slop-ui/` + `references/sources/anti-ai-slop-ui.md` + `scripts/anti-ai-slop-ui__ui_lint.py` + `licenses/anti-ai-slop-ui.LICENSE` |
| `anti-slop` | `.claude/skills/anti-slop-ui/references/anti-slop/` + `references/sources/anti-slop.md` + `licenses/anti-slop.LICENSE` |
| `design-anti-slop` | `.claude/skills/anti-slop-ui/references/design-anti-slop/` + `references/sources/design-anti-slop.md` |
| `design-slop` | `.claude/skills/anti-slop-ui/references/design-slop/` + `references/sources/design-slop.md` + `scripts/design-slop__*` + `licenses/design-slop.LICENSE` |
| `frontend-craft` | `.claude/skills/anti-slop-ui/references/frontend-craft/` + `references/sources/frontend-craft.md` |
| `no-slop-design` | `.claude/skills/anti-slop-ui/references/no-slop-design/` + `references/sources/no-slop-design.md` + `licenses/no-slop-design.LICENSE` |
| `no-slop-ui` | `.claude/skills/anti-slop-ui/references/no-slop-ui/` + `references/sources/no-slop-ui.md` + `scripts/no-slop-ui__validate_skill_repo.py` + `licenses/no-slop-ui.LICENSE` |
| `ui-anti-slop` | `.claude/skills/anti-slop-ui/references/sources/ui-anti-slop.md` |
| `ui-anti-slop-codex` | `.claude/skills/anti-slop-ui/references/ui-anti-slop-codex/` + `references/sources/ui-anti-slop-codex.md` + `agents/openai.yaml` + `licenses/ui-anti-slop-codex.LICENSE` |
| `ui-master` | `.claude/skills/ui-design-pipeline/SKILL.md` (نسخة منسّقة ومُصلحة) + `references/stages/ui-master.md` |
| `ui-creative-director` .. `ui-preflight` (14 مهارة) | `.claude/skills/ui-design-pipeline/references/stages/<old-name>.md` |

---

## 4. المهارات الموجودة مسبقًا في `main` (محفوظة كما هي 100%)

- **`.codex/skills/graphify/SKILL.md`** (ورمزيًا في `.agents/skills/graphify`) — الرسم المعرفي الإلزامي للمشروع قبل البحث في الشيفرة.
- **`.agents/skills/` الأساسية (16 مدخلًا):** `halaqati-app-development`, `ci-cd-and-automation`, `code-review-and-quality`, `debugging-and-error-recovery`, `frontend-ui-engineering`, `openai-playwright`, `performance-optimization`, `security-best-practices`, `supabase`, `supabase-postgres-best-practices`, `test-driven-development`, بالإضافة إلى الروابط الرمزية `android-design`, `frontend-design`, `graphify`, `mobile-android-design`, `ui-ux-pro-max`.
- **`.claude/skills/` المخصصة للمشروع:** `halaqati-motion-guidance`, `engineering-discovery`, `android-design`, `android-design-explore`, `mobile-android-design`, `frontend-design`, `ui-ux-pro-max`, `60fps-animation`, `accessible-animation`, `lottie-animation`, `micro-interaction`, `wnb-compose-animation`, `ponytail`, `ponytail-audit`, `ponytail-review`.
- **المهارات المورّدة المحققة بالهاش (49/49 عبر `python3 .claude/skills-vendor/verify.py`):** 28 مهارة `thinking-*` + 10 مهارات `mattpocock/skills` + 11 مهارة `BMAD-METHOD`. **لا تُعدَّل مباشرة.**

---

## 5. فحوصات التحقق

- تحقق سلامة المهارات المورّدة:
  ```bash
  python3 .claude/skills-vendor/verify.py
  ```
- تحقق حالة الرسم المعرفي:
  ```bash
  $(cat graphify-out/.graphify_python) tools/knowledge/manage.py status
  ```
