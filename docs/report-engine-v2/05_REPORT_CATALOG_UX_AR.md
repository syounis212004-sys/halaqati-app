# مركز التقارير واستوديو التصميم
## التنقل
مركز مستقل -> نوع -> نطاق وفترة -> filters dependent -> تجهيز -> معاينة -> تخصيص -> تصدير/أرشفة. Draft filters بجانب Applied filters؛ زر تجهيز فعال عند dirty؛ لا export سابق بعنوان جديد. حالات no data / no permission / partial / cached / failed / loading مع الإجراء المناسب. العودة تحفظ draft وفق الحساب ولا تحمل بيانات حساب آخر.
| النوع | المحتوى الافتراضي | مصادر إضافية فوق roster/sessions حسب النوع |
|---|---|---|
| الشامل مختصر | KPIs بحسب المسار، ترتيب واضح، حفظ/سرد/تثبيت، هدف/إنجاز/نسبة، حضور، جودة | recitations attendance plans points |
| الشامل تحليلي | مقارنة مكافئة، فئات أداء بحدود configurable، رسوم، توصيات تفسيرية | previous optional؛ plans |
| سجل التسميعات | مصفوفة يوم/لقاء، إجمالي فترة بكل مجموعة، رمز ونطاق، حالة مستقلة | recitations attendance |
| سجل تفصيلي | التاريخ، اللقاء، النشاط، النطاق، الصفحات، الجودة، الأخطاء، النقاط | recitations attendance |
| أسبوعي/شهري | أهداف ومنجز ومتبقي ومرحلة، شهري يحسب مستقلا | plans phases recitations attendance |
| الخطط | جارية/مجمدة، الفائض والمتبقي والتأخر والتوقع المميز | plans phases states recitations |
| فردي/تطور | الإنجاز والحضور والجودة والنقاط والتربوي، مقارنة | notes plans points recitations attendance |
| ولي الأمر | تقدم ابنه، خططه، تسميعه، تربوي مصرح؛ لا ترتيب/أسماء آخرين | same sources projected by role |
| الحضور | لقاءات وحالات وأعذار وتأخر ونسب وتنبيهات | attendance |
| تربوي | معايير 1–5، الفردي/الجماعي، التطور والملاحظات المصرح بها | evaluations notes |
| نقاط/أوائل | مصادر النقاط، ترتيب/تعادل وعدد قابل للتحديد | points recitations |
| تكريم | نتيجة القواعد القائمة وأسباب عدم التأهل | authoritative honor result |
| البرامج/الدورات | تخصص وتلاوة/تجويد/اختبار وأهلية شهادة | program-specific assessment |
| المسابقات | المشاركون والنتائج المعتمدة V2؛ حدود الدور | authoritative contest results |
لا مصادر غير لازمة؛ optional comparison أو صور لا تعطل تقريرًا إلا إذا اختارها المستخدم كجزء مطلوب. أسماء الطلاب غير مقصوصة؛ no-data sections صريحة؛ إظهار rank criterion. 
## أنماط العرض (تخطيط وصفي لا تنفيذ)
رسمي: شعار ونطاق وفترة ومعرف + KPIs + جدول + توقيع اختياري. مختصر: أرقام مهمة وجدول مضغوط. تحليلي: مؤشرات+مقارنة+رسوم+تفاصيل. مخصص: reorder columns/sections, hide, widths, density, page options, fonts, brand colors، preview live design on same snapshot. 
مصفوفة: RTL اسم على اليمين، إجمالي ثابت مع كل group، خلايا لقاءات منفصلة، النص بوضوح، مفتاح على كل صفحة تحتاجه. لا تفرض 7 أيام إذا فشل القياس؛ خيار يدوي مع warning/تعديل. 
حفظ القالب per owner/reportType/version، restore default، export/import قالب بدون بيانات طلاب (اقتراح)، validation تمنع إخفاء provenance/status في المعتمد. قوالب البرامج لا ترث تسميات حفظ غير ذات صلة. كل الرسوم لها بديل نصي، contrast والطباعة monochrome.
## معايير UX
حالات انتظار مراحل واضحة، cancel، progress based on real units، لا fake percentage؛ إمكانية zoom/navigation، حفظ خيارات العرض لا يعيد network؛ العربية RTL، accessibility labels؛ اختبارات Android/Web keyboard/touch وsmall screen.