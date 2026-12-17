# إعادة تشغيل أدلة Chromium

من جذر المستودع شغّل خادم الملفات من الجذر التصميمي: `python3 -m http.server 4793 --bind 127.0.0.1 --directory docs/report-studio-r2`.

- `node docs/report-studio-r2/system-v2/tools/render.cjs` يولد العينات الـ57 ولقطات المعرض، ويعيد استخدام PDF الطالب المعتمد من `student-flex`.
- `node docs/report-studio-r2/system-v2/tools/matrix.cjs` يولد مصفوفات 44 و121 و200 طالب ×31 جلسة.
- `node docs/report-studio-r2/system-v2/tools/render-extras.cjs` يولد عينات الورق والحالات والطباعة الاقتصادية.
- `python3 docs/report-studio-r2/system-v2/verify-matrix.py` يقارن خلايا المصفوفة بين DOM وPDF بعد تطبيع المحارف؛ راجع تعليق حدوده داخل الملف.
- `python3 docs/report-studio-r2/system-v2/tools/optimize.py` يزيل كائنات PDF المتكررة بعد التأكد من تطابق نص كل صفحة.
- `python3 docs/report-studio-r2/system-v2/tools/audit.py` يولد `pdf-audit.json`؛ `node .../tools/viewport.cjs` يولد `viewport-audit.json`؛ `node .../tools/center-check.cjs` يفحص ربط المركز بالمعرض.

الأدوات تتطلب Chromium وNode/Playwright وPoppler وPyMuPDF في بيئة التطوير، وليست تبعيات إنتاجية. افتح خادمًا محليًا فقط؛ لا ترسل بيانات حقيقية إليها.
