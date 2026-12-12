# الأصول والتراخيص والأدلة — تسليم هندسي

تم الفحص في 2026-12-10. هذا جرد تقني لمصادر وتراخيص الملفات الموزعة، لا استشارة قانونية ولا موافقة على إدراج أصول جديدة في APK. الحقوق والبيانات الخاصة الموجودة في ملف PDF الذي رفعه المستخدم لا تنقل إلى حزمة التصميم؛ النماذج هنا ببيانات اصطناعية فقط.

| الأصل الفعلي | المصدر والتحقق | الترخيص والإسناد | أثر هندسي |
|---|---|---|---|
| [Cairo المضمّن للنماذج](../../cairo.ttf) | SHA-256: `667c987182391c91f4e57a2f455b1794fb5e3ee6ca4ef3383e86bb690fa9c964`؛ مطابق بايتًا لـ`source/app/src/main/res/font/cairo.ttf` و`source/app/src/main/assets/documents/cairo.ttf`. `fontTools` يثبت محوري `wght` 200–1000 و`slnt` -11–11، وترويسة الخط تذكر Cairo Project وOFL 1.1. | [نسخة OFL الموزعة](../../sprint/CAIRO-OFL.txt)؛ [مصدر Google Fonts](https://github.com/google/fonts/tree/main/ofl/cairo). تساوي نسخ المشروع لا يثبت أن أحدث ملف upstream مطابق، لذلك لا نثبت نسخة upstream بغير مقارنة. | `tokens.css` يستخدم الخط محليًا. قِس واختبر تضمين الخط نفسه في Android والمخطط؛ لا تعتمد على fallback أو على تحميل شبكة. راجع أوزان الخط وتشغيل النص العربي المختلط. |
| [زخرفة eight-point-stars](../../premium/assets/pattern.png) | SHA-256: `7cda6adb67d8c0e6a54e3d35a99ecfde6fcd2360cfa88dbb450e35009f09e368`، وهي مطابقة بايتًا لـ[الملف المثبّت](https://github.com/evoluteur/islamic-patterns/blob/6b3815b6757c0ec0f286741a16c4bb22f169078d/img/classics/eight-point-stars.png). | [MIT License الموزعة](../../premium/assets/PATTERN-LICENSE.txt)، copyright Olivier Giulieri. احتفظ بالنص عند التوزيع وفق الترخيص. | `paper.svg` يضم نسخة base64 للصورة مع معالجة لونية؛ خلفية الصفحة نموذج Chromium. خيار الإخفاء/الاقتصادي لا يعني الطباعة بلا هوامش على كل طابعة. |
| Material Symbols outlined 24px: `auto_stories`, `calendar_month`, `monitoring`, `person`, `school` | الملفات في [assets](../../premium/assets/) طابقت بايتًا المسارات المناظرة في [Google material-design-icons](https://github.com/google/material-design-icons/tree/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/symbols/web) عند الالتزام `10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7` الذي فُحص؛ لا يُفهم منه أنه تثبيت أو تحديث تلقائي. | [Apache License 2.0 الموزعة](../../premium/assets/MATERIAL-LICENSE.txt)؛ احتفظ بإشعارات الترخيص ذات الصلة عند إعادة التوزيع. | صور SVG محلية، لا تتطلب تبعية إنتاجية. في Android راجع قابلية استخدام Material Symbols الحالية والمقاس والتباين والتسميات بدل إضافة حزمة دون قياس. |
| لقطات صفحات خارجية `reference-*` | [أدلة استكشاف سابقة](../../evidence/)، وليست أصول واجهة أو مادة مملوكة للمشروع. | حقوقها لأصحاب المواقع؛ لا توزعها كأصول المنتج دون مراجعة الحقوق والغرض. | تُستبعد من APK وأي حزمة أصول إنتاجية؛ لا يعتمد منها نص أو علامة أو بيانات. |
| [لوحة استكشاف مولّدة](../../sprint/art-direction.png) | مستند تصور بصري لا يُستخدم في القوالب أو المحرك. | راجع سياسة استخدام المخرجات وحقوق أي عناصر قبل أي توزيع إنتاجي. | ليست بديلًا لمكونات قابلة للوصول أو HTML/PDF فعلي. |

ملاحظة عملية: التذييلات والشعارات الاصطناعية ليست إثباتًا لشعار جهة أو صورة توقيع أو اعتماد رسمي. أي شعار جهة يُتعامل معه كمدخل محلي محدود النوع والحجم والأبعاد، وتُطبق صلاحياته قبل التخزين والعرض؛ آلية النموذج الحالية ليست بديلًا عن ذلك.

## خريطة الأدلة والحدود

- [الهوية والرموز](../STYLE-GUIDE.md)، [`tokens.css`](../tokens.css)، [`components.css`](../components.css)، [`components.js`](../components.js). هي مكوّنات HTML اختبارية، وليست واجهة Compose أو عقدًا ثابتًا.
- [عينة الطالب المعتمدة بصريًا](../../student-flex/) والـ[معرض](../index.html) و[المركز](../center.html) وروابط [PDF](../pdf/) و[اللقطات](../screens/). عند `d98d1fc` جُردت 70 PDF في مجلد المعرض؛ هذا العدد لا يثبت تحقق كل حالات البيانات.
- [نتائج التحصين](../HARDENING-EVIDENCE.md): فحص 57/57 ملف عائلة و21,066 خلية مقارنة بنفس المصدر، وملخص 70 PDF/Cairo وترقيم. هذا فحص مقابل مرجع DOM من **نفس المصدر**، لا oracle مستقلًا للبيانات أو لسلامة المحارف والرسوم غير الجدولية أو الحقوق.
- [مصفوفات 44/121/200 × 31](../matrix-audit.txt): فحص الخلايا ومعرّفات الجلسات/المجموعات في عينة Chromium. قارن [محددات الفحص](../HARDENING-EVIDENCE.md) ولا تعمم على LayoutPlan الفعلي.
- [المحول وStyleConfig التجريبي](../STYLE-CONFIG-EXPERIMENT.md)، و[دليل التحقق من التباين والحالات](../EDITOR-LAYOUT-SPRINT.md)، و[فحص فصل الرأس التجريبي وحدوده](../tools/PAGINATION-PROBE-EVIDENCE.md).
- [قيود الحالة](../STATUS.md)، و[خطة Android](../ANDROID-INTEGRATION.md)، و[خريطة العقود](FAMILY-COMPONENT-MAP.md). اقرأ جميع حدود الاختبار قبل نقل النماذج إلى تكامل هندسي.
