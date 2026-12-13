/* Design fixtures only. Values and names are synthetic; this is not an analytics engine. */
(function () {
  'use strict';
  const U = window.HalaqatiReportUI;
  const families = window.HalaqatiFamilies = window.HalaqatiFamilies || {};
  const names = ['عبد الرحمن محمد عبد الله القحطاني','محمد عبد العزيز إبراهيم السلمي','يوسف أحمد محمد العمري','أحمد خالد عبد الرحمن الحربي','عمر إبراهيم عبد الله الغامدي','إبراهيم صالح عبد الرحمن المدني','خالد عبد الله محمد الزهراني','عبد العزيز يوسف عبد الله المطيري'];
  const n = size => size === 'long' ? 40 : size === 'medium' ? 14 : 4;
  const number = x => String(x).replace(/\d/g, d => '٠١٢٣٤٥٦٧٨٩'[Number(d)]);
  function article(title, subtitle, scope='حلقة الإمام نافع', period='١–٣٠ نوفمبر ٢٠٢٦') {
    const a = document.createElement('article'); a.className = 'rpt-document'; a.dir = 'rtl';
    a.append(U.mast({title,subtitle}), U.context([{label:'النطاق',value:scope},{label:'الفترة',value:period},{label:'حالة البيانات',value:'اصطناعية للتصميم'}]), U.warning({title:'نموذج توضيحي',message:'الأسماء والقيم أمثلة اصطناعية، وليست نتائج فعلية أو مؤشرات معتمدة.'}));
    return a;
  }
  function addTable(a,title,columns,rows,caption) {
    a.append(U.sectionTitle(title),U.table({columns,rows,contextText:'حلقة الإمام نافع · '+(a.dataset.period||'نوفمبر ٢٠٢٦')+' · بيانات اصطناعية',caption}));
  }
  function close(a) { a.append(U.footer({note:'بيانات اصطناعية · غير معتمد'})); return a; }
  function rows(size, map) { return Array.from({length:n(size)},(_,i)=>map(i)); }
  function name(i) {return names[i%names.length] + (i>=names.length ? ' — مثال '+number(i+1) : '');}
  function sampleTrend(a) {
    const title=U.sectionTitle('قراءة توضيحية للحضور'); a.append(title);
    const p=document.createElement('p');p.textContent='نسب حضور اصطناعية لأربعة أسابيع من نوفمبر؛ المقارنة بالفترة السابقة ومقامات الأسابيع غير متاحة.';a.append(p);
    const ns='http://www.w3.org/2000/svg', svg=document.createElementNS(ns,'svg');
    svg.setAttribute('viewBox','0 0 360 120'); svg.setAttribute('role','img'); svg.setAttribute('aria-label','نسب الحضور الاصطناعية للأسبوع الأول إلى الرابع: ٧٨، ٨٢، ٨٤، ٨٦ بالمئة');svg.setAttribute('style','display:block;width:100%;max-width:550px;height:130px');
    const line=(x1,y1,x2,y2)=>{const e=document.createElementNS(ns,'line');for(const [k,v] of Object.entries({x1,y1,x2,y2,stroke:'#b2c3b8','stroke-width':'1'}))e.setAttribute(k,v);svg.append(e)};
    line(35,12,35,88);line(35,88,345,88);line(35,50,345,50);line(35,12,345,12);
    const poly=document.createElementNS(ns,'polyline');poly.setAttribute('points','50,29 140,26 235,24 330,23');poly.setAttribute('fill','none');poly.setAttribute('stroke','#245a43');poly.setAttribute('stroke-width','3');svg.append(poly);
    [['١٠٠٪',18,16],['٥٠٪',18,54],['٠٪',18,91],['٧٨٪',50,23],['٨٢٪',140,20],['٨٤٪',235,18],['٨٦٪',330,17],['الأول',50,108],['الثاني',140,108],['الثالث',235,108],['الرابع',330,108]].forEach(([t,x,y])=>{const e=document.createElementNS(ns,'text');e.setAttribute('x',x);e.setAttribute('y',y);e.setAttribute('font-size','10');e.setAttribute('text-anchor','middle');e.setAttribute('fill','#1e3d2b');e.textContent=t;svg.append(e)});a.append(svg);
    a.append(U.table({columns:['الأسبوع','الحضور المسجل'],rows:[['الأول','٧٨٪'],['الثاني','٨٢٪'],['الثالث','٨٤٪'],['الرابع','٨٦٪']],caption:'بديل نصي لقيم الرسم الاصطناعية'}));
  }
  // Explicit illustration only: no student assignment or metric is inferred.
  function samplePlanBullet(a) {
    const section=document.createElement('section');
    section.style.breakInside='avoid';
    section.append(U.sectionTitle('مثال توضيحي: مقارنة المنجز بالمستهدف'));
    const note=document.createElement('p');
    note.textContent='خطة افتراضية مستقلة عن الطلاب والصفوف أدناه: المستهدف ٢٠ صفحة والمنجز ١٢ صفحة. لا تمثل خطة معتمدة أو تكليفًا قادمًا.';
    section.append(note);
    const ns='http://www.w3.org/2000/svg',svg=document.createElementNS(ns,'svg');
    svg.setAttribute('viewBox','0 0 360 94');svg.setAttribute('role','img');
    svg.setAttribute('aria-label','مثال اصطناعي: المنجز ١٢ صفحة، والمستهدف ٢٠ صفحة، على مقياس من صفر إلى ٣٠ صفحة');
    svg.setAttribute('style','display:block;width:100%;max-width:550px;height:110px');
    function shape(tag,attrs,text){const el=document.createElementNS(ns,tag);for(const [key,value] of Object.entries(attrs))el.setAttribute(key,value);if(text)el.textContent=text;svg.append(el)}
    shape('rect',{x:36,y:27,width:300,height:21,fill:'#e4eae5'});
    shape('rect',{x:36,y:32,width:120,height:11,fill:'#24684e'});
    shape('line',{x1:236,y1:20,x2:236,y2:55,stroke:'#253a31','stroke-width':3});
    shape('text',{x:156,y:19,'text-anchor':'middle','font-size':11,fill:'#1b4431'},'المنجز ١٢');
    shape('text',{x:236,y:14,'text-anchor':'middle','font-size':11,fill:'#1b4431'},'المستهدف ٢٠');
    [['٠',36],['١٠',136],['٢٠',236],['٣٠ صفحة',336]].forEach(([v,x])=>shape('text',{x,y:70,'text-anchor':'middle','font-size':10,fill:'#29483b'},v));
    section.append(svg,U.table({columns:['العينة الافتراضية','المنجز','المستهدف'],rows:[['خطة توضيحية','١٢ صفحة','٢٠ صفحة']],caption:'جدول بديل للرسم؛ هذه القيم لا تخص أي طالب'}));
    a.append(section);
  }
  families.summary_compact = function ({size='short'}={}) {
    const a=article('الملخص المختصر','نظرة موجزة للحلقة');
    a.append(U.kpis([{label:'الطلاب في العينة',value:'٤٤'},{label:'الجلسات المنعقدة',value:'١٨'},{label:'الحضور المسجل',value:'٨٦٪'}]));
    addTable(a,'ملخص الطلاب',['الطالب','الحفظ / صفحة','المراجعة / صفحة','الحضور','النقاط'],rows(size,i=>[name(i),i===0?'١٢':'غير متاح',i===0?'٢٤':'غير متاح',i===0?'١٧ / ١٨':'غير متاح','غير متاح']),'أسماء اصطناعية؛ عدم توفر القيمة لا يعني صفرًا');return close(a);
  };
  families.summary_analytic = function ({size='short'}={}) {
    const a=article('الملخص التحليلي','مؤشرات واتجاهات وبيانات تفصيلية');
    a.append(U.kpis([{label:'الطلاب في العينة',value:'٤٤'},{label:'الجلسات المنعقدة',value:'١٨'},{label:'المقارنة السابقة',value:'غير متاح'}]));
    sampleTrend(a);
    addTable(a,'تفاصيل الحلقة',['الطالب','الحفظ / صفحة','الحضور','الجودة','النقاط'],rows(size,i=>[name(i),i===0?'١٢':'غير متاح',i===0?'١٧ / ١٨':'غير متاح','غير متاح','غير متاح']),'المقاييس غير المتاحة لا تقدر من الرسم');return close(a);
  };
  families.weekly = function ({size='short'}={}) {
    const a=article('المتابعة الأسبوعية','ملخص الجلسات المسجلة خلال أسبوع','حلقة الإمام نافع','١–٧ نوفمبر ٢٠٢٦');
    a.dataset.period='١–٧ نوفمبر ٢٠٢٦';a.append(U.kpis([{label:'الفترة',value:'أسبوع واحد'},{label:'الهدف',value:'غير متاح'},{label:'مقارنة الأسبوع السابق',value:'غير متاح'}]));
    addTable(a,'الجلسات الأسبوعية',['اليوم','الحالة','الهدف / صفحة','المنجز / صفحة'],[['١ نوفمبر','منعقدة','غير متاح','غير متاح'],['٣ نوفمبر','منعقدة','غير متاح','غير متاح'],['٥ نوفمبر','منعقدة','غير متاح','غير متاح']],'جلسات اصطناعية؛ لا تقدَّر الأهداف أو النتائج من حالة الجلسة');
    addTable(a,'مقتطف متابعة الطلاب',['الطالب','الجلسة','الهدف','المنجز'],rows(size,i=>[name(i),['١ نوفمبر','٣ نوفمبر','٥ نوفمبر'][i%3],'غير متاح','غير متاح']),'بيانات اصطناعية؛ القيم غير المتاحة لا تعني صفرًا');return close(a);
  };
    families.monthly = function ({size='short'}={}) {
    const a=article('التقرير الشهري','ملخص الفترة وتحليل أسابيعها');
    a.append(U.kpis([{label:'الطلاب في العينة',value:'٤٤'},{label:'الجلسات المنعقدة',value:'١٨'},{label:'الحضور المسجل',value:'٨٦٪'},{label:'الهدف الشهري',value:'غير متاح'}]));
    sampleTrend(a);
    addTable(a,'تفاصيل الشهر',['الطالب','الحفظ / صفحة','المراجعة / صفحة','الحضور'],rows(size,i=>[name(i),i===0?'١٢':'غير متاح',i===0?'٢٤':'غير متاح',i===0?'١٧ / ١٨':'غير متاح']),'أمثلة اصطناعية وليست نتائج حقيقية');return close(a);
  };
  families.plans = function ({size='short'}={}) {
    const a=article('متابعة الخطط','الأهداف والمراحل وموقفها خلال الفترة');
    a.append(U.kpis([{label:'هدف الفترة',value:'غير متاح'},{label:'المنجز',value:'غير متاح'},{label:'المتبقي',value:'غير متاح'}]));
    a.append(U.warning({title:'التوقع غير متاح',message:'لا تتوافر في هذه العينة بيانات خطة أو جدول جلسات كافٍ لحساب تقدير.'}));
    samplePlanBullet(a);
    addTable(a,'حالة الخطط',['الطالب','الحالة','الهدف / صفحة','المنجز / صفحة','المتبقي / صفحة'],rows(size,i=>[name(i),'غير متاح','غير متاح','غير متاح','غير متاح']),'لا يعني الهدف غير المتاح صفرًا، ولا تُختلق خطة للطالب');
    addTable(a,'سجل المراحل',['المرحلة','حالتها','الهدف','النتيجة'],[['المرحلة الحالية','غير متاح','غير متاح','غير متاح'],['مرحلة سابقة','غير متاح','غير متاح','غير متاح']],'التفاصيل هنا عناصر مكانية غير مستمدة من سجلات فعلية');return close(a);
  };
})();
