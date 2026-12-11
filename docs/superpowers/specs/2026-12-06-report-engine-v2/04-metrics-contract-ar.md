# قاموس المقاييس والعقد الحسابي
القرارات R1-01…24 ملزمة. المقاييس تعرف بالنشاط والنطاق والفترة ووحدة القياس؛ لا يعاد حسابها داخل renderer.
| ID | تعريف | وحدة / مفقود |
|---|---|---|
| roster_count | distinct eligible student IDs وفق rosterMode والفترة | طالب |
| workload_pages | مجموع pages_count الموثق للسجلات المسموح بها بما فيها التكرار، مفصولا بالنشاط | صفحة؛ invalid/unknown لا صفر |
| hifz_achievement_pages | HifzSpanRules.pages للـ new_hifz وفق المسار المعتمد من أول إلى آخر آية، 15 سطرا/صفحة حسب محرك المصحف الحالي، بلا مضاعفة التكرار | صفحة |
| sard_achievement_pages | نفس قاعدة النطاق وroute؛ لا max(endPage)-min(startPage)+1 ولا abs() | صفحة |
| review_pages/tathbit_pages | حجم عمل فعلي يشمل التكرار | صفحة |
| program_activity | تلاوة/تجويد/اختبار وفق تعريف نوع البرنامج؛ لا فرض وحدة حفظ | نشاط/صفحة/درجة حسب المصدر |
| target_pages | هدف خطة فعلية مطابقة للنشاط والفترة والنطاق؛ لا خطة => null | صفحة |
| achievement_percent | 100*achievement/target إذا target>0؛ لا cap | % أو null |
| remaining_pages / surplus_pages | max(target-achievement,0) / max(achievement-target,0) | صفحة أو null |
| attendance_present | present + late مع فصل العد الأصلي | لقاء |
| absent_unexcused / excused | حالات attendance لكل session_id/student_id منفصلة | لقاء |
| unrecorded | لقاء منعقد واجب على عضو ولا يوجد سجل مرصود؛ لا غياب تلقائي | لقاء |
| attended_no_recitation | حاضر/متأخر في اللقاء ولا تسميع صالح مرتبط به | لقاء |
| quality_weighted | sum(safety_percentage*positive pages)/sum(positive pages) للتسميعات المقيمة فقط؛ count evaluated مستقل | % أو null إذا لا وزن |
| recitation_points / bonus_points | المصدر الأول من السجلات، الثاني من نطاق استحقاق صريح؛ غير منسوب لا يوزع افتراضيا | نقطة |
| rank | معيار معلن قابل للتخصيص، ties مشتركة؛ tie secondary stable id للعرض فقط | rank |
| behavior_scores | معيار 1–5 مع count actual، ملاحظات حسب الإذن، غير مقيم null | درجة |
| forecast | معدل فعلي من نافذة معلنة * الأيام المؤهلة المتبقية؛ لا توقع عند عدم كفاية العينة | تقدير موسوم |
## قواعد حاسمة
- الفترة المحلية inclusive [from,to]، session_date أساس اللقاء؛ لا cancelled؛ relevant held لا يفترض كل lesson واجب لكل مسار. من لا عضوية له في ذلك اليوم ليس expected. multiple sessions/day محفوظة. daily matrix تجمع عرضا لا إسقاطا؛ غياب وتسميع في لقاءين يظهران معا. duplicate conflicting attendance لنفس المفتاح = diagnostic inconsistency.
- achievement vs workload: النطاق المتصل قد يشمل فجوات؛ هذا قرار معتمد للحفظ والسرد، ليس اتحاد الآيات الفعلية. الاستثناءات للـ loose recitations أو route مجهول تحتاج سياسة مذكورة في open-decisions؛ لا تزعم أن النطاق يثبت كل آية سُمّعت. لا تجمع span أسبوعي مع span آخر لتوليد span الشهر؛ يعاد الحساب من سجلات الفترة.
- frozen only إذا الفترة المطلوبة تتطابق مع effective phase window، أو التقرير يغطي phase كاملة ضمن partition موثق دون double count. إذا تداخل جزئي يعاد من أدلة التقاطع؛ لا استخدام قيمة الشهر في أسبوع. أولوية الخطة الفردية/الفئة/الحلقة تطابق المنطق الحالي بعد توصيفه؛ لا جمع خطة متداخلة مرتين. خطة بلا هدف لا %؛ صفر هدف غير قابل للقسمة.
- تسجيلات raw ذات rounding من المصدر لا تحول إلى صفحات صحيحة؛ احسب line counts الصحيحة داخليا عند توافرها؛ decimal strings canonical، عرض مقترح 2 decimals half-up؛ مجموع المؤشر من unrounded، فرق rounding المطبوع يبين عند الحاجة.
- نقاط: bonus غير منسوب لا يضم لكل حلقة، يظهر منفصلا في النطاق العام المصرح به أو غير قابل للاحتساب. ranking ties المقترح competition 1,1,3 لا dense؛ ينتظر review. إذا معيار مخفي يظل وصفه واضحا.
- حضور: denominator المقترح expected held student-session، unrecorded منفصل، rate=null إذا denominator صفر؛ لا تخلط نسبة المسجلين مع المتوقعين. مراجعة الأعذار والتأخر مع قواعد التكريم القائمة؛ لا تغيير أهلية التكريم. 
- أداء الطالب: الحدود متغيرة محفوظة ونسخة rules، بلا خطة ليس needs follow-up تلقائيا. التوصيات مؤشرات تفسيرية لا أحكام شخصية.
## مثال صناعي
طالب له تسميع حقيقي 3.5+3.5 مع تكرار، workload 7؛ oracle span 3.5، achievement 3.5. هدف 2.5 => 140%. مقيم 2 صفحة بنسبة 90 و1 صفحة بنسبة 60 => 80% موزون. سجل غير مقيم 5 صفحات لا يدخل المقام. ثلاث حالات present/absent/unrecorded على 3 لقاءات؛ لا يختفي الغياب إذا حضر لقاء آخر في اليوم.

## r2 clarifications (technical proposals pending review)
- Historical membership dates unknown: no full-month denominator assumption. Use evidence window first-to-last eligible session only if coverage valid, mark estimated and disclose window; single evidence day may not imply membership between dates. If insufficient evidence or rate misleading, null/unknown; never feed estimated denominator to official award eligibility. Known membership dates use actual overlap.
- Frozen null = no frozen record; zero = legitimate only if existing authoritative state/recovery semantics confirm; legacy suspect zero flagged, consult SmartPlanPhaseEngine.recoverFrozenZero and tests, never treat all zeros as null or overwrite. Phase fully covered partition cannot double count; exact subperiod recompute. Loose records always workload; estimated achievement separately labelled, totals with estimates tagged, no silently exact aggregate.
- Quality for page-based activity positive pages weighted; separate program rubric metrics for non-page assessments (equal weight per actual scored evaluation only if programme defines comparable scores, mark method; never average incompatible scales). no ratings => unknown. evaluatedCount and sampleCount independent.
- Ties 1,1,3 and include tied at Top N as proposal; "أفضل 3 (4 بسبب التعادل)" label. Existing award/competition rank rules untouched. Calendar month comparison previous full calendar month, disclose day/session/roster counts and no false normalized rate; custom previous equal duration. Target not_applicable for subperiod without approved phase or target rule; show month target separately.
- Forecast proposal: at least 5 eligible held sessions with valid observations and positive known target, at least 2 future scheduled eligible sessions before phase end, no uncertain membership, no incomplete source. Project from observed achievement / eligible held sessions (including known zero), times remaining scheduled eligible sessions; show window, sample and assumptions, no official eligibility, missing schedule => not_applicable. Because span is nonadditive this is heuristic, no promise, not a prediction of unique future verses. Don't use per-student forecast to infer other students.
