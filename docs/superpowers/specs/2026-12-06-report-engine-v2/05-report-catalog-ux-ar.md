# مركز التقارير واستوديو التصميم
## رحلة الاستخدام
مركز بطاقات مصنفة: إداري (شامل/حضور/أوائل)، تعليمي (سجل/خطط/أسبوعي/شهري/تطور/فردي)، تربوي، برامج، مسابقات، أرشيف. نطاق متدرج حسب role; فلاتر تابعة تعيد تصحيح الاختيارات غير الصالحة. Presets: يوم/أسبوع/شهر/فصل/سنة/custom. زر تجهيز صريح، حالة progress source/analytics/layout/export. إذا تغيير فلتر يظهر "تغيرت الفلاتر؛ جهّز التقرير" ويعطل export. لا تخلط no-data success مع failure. 
| نوع التقرير | المحتوى الأدنى | إتاحة/متطلبات |
|---|---|---|
| شامل مختصر | KPI حسب المسار، الاسم والفئة والإنجاز والهدف والنسبة والحضور والجودة والنقاط | نطاقات إدارية مصرح بها |
| شامل تحليلي | السابق + workload، اتجاهات زمنية، تصنيف حدود، رسوم وملاحظات مفسرة | optional comparison snapshot |
| سجل تسميعات matrix | صف طالب، جلسات/أيام، نشاط ونطاق، حالات، إجمالي الفترة كل block | عدم إخفاء present only، اختياري صفحات/جودة/أخطاء |
| سجل تفصيلي | صف تسميعة + جلسة وحضورها، date, activity, range, pages, quality, mistakes | كل سجل قابل للتتبع |
| أسبوعي | لكل أسبوع هدف/منجز/متبقي/حضور/جودة | إعادة حساب interval لا جمع spans |
| شهري | ملخص مستقل وتحليل أسابيع ومراحل | frozen rules |
| الخطط | أهداف/فائض/تأخر/مراحل نشطة ومجمدة وتوقع موسوم | لا هدف مختلق |
| فردي | صفحة هوية مختصرة، خطة، تسميع، نقاط، حضور، تربوي وتطور | اختيار عدة أفراد موحد أو ZIP منفصل |
| ولي الأمر | تقدم ابنه والهدف والحضور والتسميعات والتربوي المصرح | لا بيانات أو ترتيب غير مصرح عن الآخرين |
| حضور | معدلات مع مقام معلوم، جدول جلسات، أعذار وتأخر/غير مرصود | تنبيهات وفق قواعد معتمدة |
| تربوي | معايير ودرجات 1–5 وعدد تقييمات وتطور وملاحظات مصرح بها | فردي وجماعي منفصل |
| نقاط | المصدر ونوع النقطة والإجمالي والنطاق | غير منسوب منفصل |
| أوائل | top N قابل للتحديد، tie/criteria/filter ظاهر | rank الواحد=1؛ عند cut tie policy معلنة |
| تكريم | نتيجة قواعد المحرك الموجود وأسباب عدم التأهل | لا قواعد أهلية جديدة؛ weights الحالية intact |
| برامج/دورات | تخصص/نوع تقييم، تلاوة وتجويد واختبار، أهلية الشهادة | لا قوالب حفظ عامة |
| مسابقات | نتائج V2 المعتمدة، حالة المسابقة، المشاركون وفق الصلاحيات | لا كشف رتب مخفية لولي الأمر؛ لا تعديل السجل |
## Studio
قوالب رسمي، مختصر، تحليلي، مخصص. حفظ profile per user/reportType/role scope؛ versioning وreset. ColumnSpec وSectionSpec قابلة reorder/visibility/width؛ الأعمدة اللازمة للمعنى (معيار الترتيب/وحدة/حالة البيانات) لا يمكن حذف سياقها. معاينة multipage zoom وتنقل دون إعادة تحميل. لا يحفظ قالب بيانات طالب. إعادة ضبط لا تمس snapshot.
## Wireframes نصية (اقتراح)
- شاشة ضيقة: scope + period في شريط sticky، بطاقات عمودين عند العرض الكافي، زر تجهيز أسفل الشاشة. حالة dirty وlast sync واضحة.
- التقرير الأول: هوية أعلى (اختيار شعار واحد أو مجموعة مختصرة)، فترة ومعيار ونطاق، 4–6 KPI؛ جدول متوازن، هوية مختصرة بالاستكمال، رقم x/y.
- مصفوفة: الاسم والإجمالي ثابتان، 4–7 أيام مبدئيا بحسب قياس الخط لا سقف صلب؛ more groups، أي يوم متعدد اللقاءات يملك subdivisions واضحة. خلية: رمز النشاط ثم السورة والآيات، الحضور سطر مستقل. لا لون وحده. blank = ليس متوقعا فقط إذا معرّف؛ غير مرصود له رمز.
- فردي: ملخص ومقارنة وخطط ثم تفاصيل وتربوي؛ page boundaries بين الطلاب إن أمكن. ألوان high contrast وطباعة اقتصادية.
## Design tokens المقترحة
Cairo default، بديل Noto Sans Arabic/Amiri بعد license/shape spike؛ body 10–11 pt متوازن، compact لا يقل 8.5 pt إلا إذا أثبتت الطباعة؛ عنوان 16–20، جدول 9–11، خط separation 0.4pt، margins A4 10mm بداية. أحجام/ألوان placeholders للاختبار وليست قبول تصميم. تحقق على monochrome، نص قابل للبحث، RTL، أسماء 5–7 كلمات، 320dp screen.

## r2 detailed design
R2-13: chart model only from snapshot typed series; SVG vector inline with text labels/units, local escaped data, no remote JS; monochrome distinguish hatch/line/dash/markers, fallback table same values, accessibility description. Max 6 series or split panels; no chart for incompatible units. T27 PDF searchable labels and mono readability.
R2-26: forecast card shows sample count, current rate, remaining scheduled sessions, assumption and "تقدير وليس إنجازا" or unavailable reason; use 04 formula. T28 insufficient 4 vs 5 eligible sessions, 1 vs 2 scheduled, zero target, missing schedule.
R2-34/35: behavior evaluation rows by criterion/date/authorized student; score 1–5 or not assessed, per-criterion average and count, trend only comparable rubric/version, group aggregate no internal notes, guardian authorized notes only. No automatic judgment; T28 missing evaluation and role redaction.
R2-43/44: course completion uses authoritative program criteria and issued/eligible/pending certificate status, no forged completion; competition V2 consumes authoritative approved outcomes, frozen status and ties, rank hidden where configured (including sorting side channels), empty/disabled feature explicit, no activation. T29 test across roles, status and tie rules.
R3-17: optional blank lines with role labels, no actual signature by default. Authorized uploaded signature/stamp only via explicitly granted scoped asset, not teacher impersonation or inherited template asset; image decorative, not digital approval. Keep block together or repeat context on next page, never footer-only page. Watermark drafts even if stamp shown; T27/T21.
R2-50: P4 local style persistence keyed by owner/role/type/schema (no report data, no signature asset bytes), reset, migration from invalid saved style, cloud sharing out of scope until separately approved. P7 archives not a prerequisite.
