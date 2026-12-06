# قاموس الحسابات
Approved: R1-01..24. التفاصيل هنا مقترح تنفيذ يجب تدقيقه مقابل الكود الحالي.
| المقياس | تعريف/قاعدة | حالة عدم توفر |
|---|---|---|
| roster historical | من تقاطع عضويته المثبتة مع الفترة أو دليل لقاء مصرح به داخل الفترة؛ الحالة الحالية ووقت الحالة منفصلان؛ الدليل ليس إثبات كامل لمدة العضوية | historicalStatus unknown؛ لا تلفيق تواريخ |
| roster current | active + عضوية حالية مع نطاق مصرح؛ لا تسقط المصدر التاريخي دون اختيار صريح | warning |
| workload | sum pages_count لكل سجل مؤهل، بما فيه التكرار، منفصل لكل نشاط؛ record dedup by id | unknown/partial عند فشل المصدر |
| hifz achievement | نطاق متصل على المسار من أول بداية إلى آخر نهاية، باستخدام HifzSpanRules/counter المعتمد و15 سطرًا لكل صفحة؛ لا جمع التكرار؛ ليس union ولا عدد الآيات التي سمعت فعليًا | fallback pages_count للمدخل بلا ayah مع وسم mixed/approximate، لا اختراع |
| sard achievement | نفس قاعدة المسار وكسور الآيات، لا abs(page difference) ولا max(0,end-start+1)؛ اختبار reverse_surahs_forward_ayahs | مثل الحفظ |
| review/tathbit | sum الصفحات المسمعة فعليًا بالتكرار | unknown |
| plan target | الهدف المعتمد للفترة/المرحلة حسب smart plan rules؛ no-plan -> null | لا خطة |
| plan achieved | المجمد فقط إذا نافذة التقرير مطابقة للمرحلة الفعلية؛ للفترة الفرعية evidence في التقاطع؛ خطة متعددة المراحل تجمع الأجزاء غير المتداخلة حسب التعريف، لا تجمع spans المتداخلة بلا قاعدة | unknown مع mismatch |
| completion % | achieved/target ×100 بلا cap؛ target<=0 -> N/A لا infinity | null |
| remaining/surplus | max(target-achieved,0) / max(achieved-target,0) | null |
| quality | sum(valid quality × positive eligible pages)/sum(valid positive pages)؛ count assessed وcoverage؛ مقياس الجودة والسلامة منفصلان حيث المصدر مختلف؛ لا 0 للغير مقيم | N/A إذا denominator=0 |
| attendance | لكل eligible session/student حالة present/late/absent/excused/unrecorded؛ present-no-recitation derived؛ cancelled excluded؛ eligibility حسب العضوية والمسار واللقاء | unrecorded وليس absent |
| attendance rate | PROPOSED (present+late)/(present+late+absent+excused) ×100 مع عرض unrecorded separately؛ نسبة الاستثناء من المعذور اختيار يحتاج قرار قبل التنفيذ | N/A |
| points | recitation points + authorized scoped bonus؛ global/unattributed منفصل لا تكرر في الحلقات؛ لا إعادة تعريف scoring | unattributed/unknown |
| ranking | sort selected metric, tie equal normalized values -> shared rank (competition 1,1,3 مقترح)؛ stable name/id tie order ليس rank-break؛ criterion ظاهر ولو أخفي العمود | unknown ranked last منفصلة |
| honor/competition/cert | read authoritative rules/results؛ no independent eligibility logic | unavailable |
| period comparison | نفس scope/metric/version والمدة المكافئة؛ label differences/unknown؛ delta absolute وpercent only if baseline>0 | N/A |
| forecast | معدل فعلي × eligible remaining days؛ label estimate + sample and assumptions | N/A |
قواعد الجمع: عدم خلط workload مع achievement؛ مجموع الطالب/النطاق مع distinct IDs وattribution، لا جمع achievement الأسبوعي للحصول على شهري إذا كانت spans تتداخل؛ حساب الشهر من evidence الشهر مباشرة. النطاق المتصل قد يشمل فجوات وهذا قرار المنتج؛ لا تسميته صفحات مسموعة فعلًا. decimals دون double rounding؛ exact frozen source، precision/version في metadata. حالات non-evaluated, no-plan, unobserved, unavailable ليست صفرًا. 
قواعد مجمدة: 2026-11 عينة hifz 664.79 +2.60، sard 507.22 +27.74 من PDF، الأخيرة لم تعد حسابها من الآيات؛ يجب characterization قبل اعتماد Golden الجديد.