# خريطة تسليم العائلات والمكونات — Premium V2

حالة مرجعية بتاريخ 2026-12-10: هوية المنتج المعتمدة عند `d22922aec824af2c1d71456ff7a80a4f05c624c9`، وPR #126 مسودة عند `d98d1fc6588e52c2ea2b484b0e6a52ad4f6e0501`. هذه الخريطة للربط الهندسي والمراجعة، وليست تصريحًا بتغيير عقد أو دليلًا على تشغيل أي مكوّن مع بيانات مصرح بها. لا تشمل ملفات عينات المستخدم أو معلومات طلاب حقيقية.

## دلالة الأعمدة

- **Snapshot:** الاسم مثبت في [P0](../../../../source/app/src/main/java/com/mohammedsamir/halaqati/domain/report/v2/ReportContractV2.kt). حقول `rows`, `metrics`, `payload` حاويات عامة؛ ليست ضمانًا لتوفر حقل معين لكل عائلة. أي حقل أدناه **مشروط بمصدر مصرح به** وليس طلبًا لاشتقاقه.
- **DocumentModel:** أسماء الأقسام الواردة في العمود هي مقترحات معنوية، وليست مفاتيح إلزامية ثبت اعتمادها. مرجع إسقاط P4/P5 الاصطناعي ومسودة النموذج وخريطة المفاتيح المطبقة في [CONTRACT-MAPPING.md](../CONTRACT-MAPPING.md). لا يُعد إسقاط الكتالوج حد تفويض.
- **المكوّن:** تتشارك جميع العائلات في ترويسة وسياق وتحذير وجدول/نص والتذييل حسب البيانات؛ أنواع الرسم والحقول الإضافية أدناه تصف التصميم المقصود أو العينة ولا تعني أنها مضمونة في كل حالة. إذا كانت قيمة مجهولة فلا تتحول إلى صفر، وإذا غاب الرسم يُعرض بديله الجدولي أو لا يُعرض أصلًا.
- **LayoutPlan/TBD:** كل صف يحتاج مخططًا مقاسًا مرتبطًا بـDocumentModel والخط وحجم الورق؛ الحقول والصفوف والسياق المرخصة تُتحقق من وصولها داخل النتيجة. المخطط الحالي spike لا يثبت تكامل Android أو تجزئة الصف الأطول من الصفحة. لقطات Chromium ليست LayoutPlan إنتاجيًا.
- **التصدير:** PDF عينة HTML/Chromium مستقل لكل نوع متاح في [pdf](../pdf/). P6 كتّاب CSV/TEXT/HTML/XLSX/DOCX وBatch ZIP معزولة؛ لا تعني مصادقة أو تطابقًا بصريًا مع PDF أو أن كل صيغة رُبطت بهذه العائلات. راجع [#118](https://github.com/syounis212004-sys/halaqati-app/pull/118).

## Snapshot → DocumentModel → Visual Components → LayoutPlan → Export

| `reportType` المثبت | أقسام مرشحة مشروطة بالبيانات المخولة | مكونات/أولوية الصفحات | وحدة النموذج الحالية |
|---|---|---|---|
| `summary_compact` | `metrics`, `rows` وسياق | KPI وجدول ملخص؛ أعمدة الهوية | `families-analytics.js` |
| `summary_analytic` | `metrics`, `rows`, مقارنات/`charts` إن وجدت | KPI ورسم بقيم ووحدات وجدول بديل، ثم تفاصيل | `families-analytics.js` |
| `recitation_matrix` | `sessions`, `matrixCells`, هوية وصفوف إن وجدت | مصفوفة حسب الجلسة ونوع/نطاق التسميع؛ فصل أفقي وعمودي وتكرار الهوية والمجموع والسياق | `families-recitation.js` |
| `recitation_log` | `recitationLog` وتاريخه ونوعه ونطاقه وقيمه المتاحة | جدول زمني بمعلومات وسياق مكررين | `families-recitation.js` |
| `weekly` | جلسات وفترات ومؤشرات متاحة | ملخص أسبوعي وجدول؛ المقارنة إن توفرت | `families-analytics.js` |
| `monthly` | فترات ومؤشرات وصفوف و`charts` إن وجدت | ملخص شهري واتجاهات مدعومة وجدول | `families-analytics.js` |
| `plans` | `planPhases`, `forecasts` إن وجدت | مستهدف/منجز، أشرطة أو bullet؛ يوسم `estimated` ولا يحسب منه القالب | `families-analytics.js` |
| `individual` | صف الطالب، تسميعه وملاحظاته وروافعه المفوضة | هوية، نقاط، حضور، تقدم، رسم وقيم بديلة؛ مرجع المظهر `student-flex` | `families-education.js`؛ المعاينة المعتمدة في `../student-flex/` |
| `guardian` | إسقاط الطفل والملاحظات المصرح بها فقط | عرض عائلي بلا صفوف أقران أو رتبة أو استنتاج رتبة؛ التنقيح قبل العرض | `families-education.js`؛ المحول التجريبي يحجبه |
| `student_trend` | فترات وقيم مع وحدة ومصدرها إن وجدت | خط بفجوات للمجهول وجدول قيم، لا صِفر بديلًا | `families-education.js` |
| `attendance` | حالات جلسات ومقام معتمد إن وجدت | حالات منفصلة ورسم توزيع وجدول؛ المقام والنسبة من المحرك | `families-education.js` |
| `behavior_individual` | `behaviorEvaluations` ومعايير وملاحظات مسموحة | معايير وصفية وجدول بديل وسجل؛ غير المقيم مميز | `families-education.js` |
| `behavior_group` | معايير وصفوف مقيمة داخل نطاق مفوض | توزيع/مقارنة وجداول؛ لا تجمع مجهولًا في صفر | `families-education.js` |
| `points` | `pointEvents`, رصيد وفترة إن وُجدت | فصل الرصيد عن حركات الإضافة/الخصم ووحداتها | `families-programs.js` |
| `leaders` | ترتيب بالنقاط وقواعد أهلية/تعادل وظهور إن توفرت | جدول ترتيب مشروط بالصلاحية وسياسة التعادل | `families-programs.js` |
| `awards` | `outcomes`, شروط وأسباب متاحة | قائمة استحقاق وتوقيع زخرفي فارغ اختياري فقط | `families-programs.js` |
| `program` | نتائج ومراحل و`assessments` متاحة للبرنامج | تقدم/مشاركة؛ لا يفترض أعمدة الحفظ | `families-programs.js` |
| `course_completion` | تقييمات ونتائج وشروط إكمال متاحة | حالات إكمال ومتطلبات وجدول مشاركين مخولين | `families-programs.js` |
| `competition` | نتائج وفئات وترتيب وقواعد ظهور/تعادل مخولة | نتائج وتكريم مشروط بسياسة النشر | `families-programs.js` |

لكل صف أعلاه تنطبق سلسلة التصدير نفسها: **Authorized Snapshot → إسقاط دلالي متحقق → DocumentModel → قياس وخطة → المعاينة والتصدير الموافقان للخطة**. هذا التسلسل مستهدف للتكامل وليس ما تنفذه ملفات النماذج. [المحول المعزول](../document-model-adapter.js) يقبل عينات اصطناعية محدودة ويحجب `guardian`؛ لا يتحقق من هوية المستخدم أو ينفذ التخطيط أو يحسب hashes. لا يُستعمل ذلك لمحتوى حقيقي.

## مراجعات المصدر المجمّدة

| مسار | رأس PR المقروء في 2026-12-10 | ملاحظة |
|---|---|---|
| [#115 P4/P5](https://github.com/syounis212004-sys/halaqati-app/pull/115) | `eec22023bd040104b486f7395becabbe7aa04ed6` | مسودة نموذج/تخطيط؛ الصف الطويل والقياس والتكامل مفتوحة |
| [#117 P2](https://github.com/syounis212004-sys/halaqati-app/pull/117) | `3a56cb675fee48c076554afe8310f3746b2f6268` | دلالات التقييم/الحضور والتقدير؛ لا تستبدل null بـ0 |
| [#118 P6](https://github.com/syounis212004-sys/halaqati-app/pull/118) | `091cfc52783b74853199c9c7c57f00aefbe3c3eb` | صيَغ تجريبية؛ المعاني لا تطابق بيكسليًا بالضرورة |
| [#119 P1](https://github.com/syounis212004-sys/halaqati-app/pull/119) | `455e809cba452c4eba7432442801403c8ba15b60` | منافذ وfixtures تفويض/بيانات، لا تحقق إنتاجي |
| [#120 P7](https://github.com/syounis212004-sys/halaqati-app/pull/120) | `ff660cfe988b11233ce9431229ed2560da26690d` | أرشفة تجريبية وإعادة تحقق |
| [#121 P8](https://github.com/syounis212004-sys/halaqati-app/pull/121) | `62885cfe360415840dceb634138d87f1327ee5e9` | benchmark اصطناعي، لا أداء جهاز |
| [#122 تكامل](https://github.com/syounis212004-sys/halaqati-app/pull/122) | `3ea3e8b2787b688b94ae9d081b324e307aad9f96` | مسودة O8 مستقلة؛ لا تغني عن staging وR3 |
