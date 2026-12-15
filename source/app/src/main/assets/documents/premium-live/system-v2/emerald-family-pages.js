/* Canonical Emerald page compositor. No network, raw HTML, or authority changes. */
(()=>{'use strict';
const need=(x,m)=>{if(!x)throw Error(m)};
const el=(tag,cls,txt)=>{const n=document.createElement(tag);if(cls)n.className=cls;if(txt!==undefined)n.textContent=String(txt);return n};
const ns='http://www.w3.org/2000/svg';
function svg(tag,attrs={}){const n=document.createElementNS(ns,tag);for(const [k,v] of Object.entries(attrs))n.setAttribute(k,String(v));return n}
const family={
 summary_compact:'التقرير الشامل',summary_analytic:'التقرير التحليلي',weekly:'التقرير الأسبوعي',monthly:'التقرير الشهري',
 recitation_matrix:'تقرير التسميع',recitation_log:'سجل التسميع',individual:'تقرير الطالب',student_trend:'اتجاه الطالب',guardian:'متابعة الطالب',
 plans:'تقرير الخطط',attendance:'تقرير الحضور',behavior_group:'التقرير التربوي',behavior_individual:'التقرير التربوي للطالب',
 points:'النقاط',leaders:'المتصدرون',awards:'التكريم',program:'البرامج',course_completion:'إتمام الدورة',competition:'المسابقات'};
const comprehensive=new Set(['summary_compact','summary_analytic','weekly','monthly']);
const fmt=c=>{if(c.kind==='missing')return '—';if(c.kind==='decimal')return c.display+(c.unit?' '+c.unit:'');if(c.kind==='integer')return String(c.value);if(c.kind==='boolean')return c.value?'نعم':'لا';return c.display??c.value??'—'};
const numeric=c=>c&&['decimal','integer'].includes(c.kind)&&Number.isFinite(Number(c.value))?Number(c.value):null;
function ornament(){const n=svg('svg',{viewBox:'0 0 160 160','aria-hidden':'true'});n.classList.add('em-orn');for(const [r,c] of [[73,'#b1d5be'],[63,'#91c4a7'],[50,'#bbdcca'],[39,'#9bc9af'],[24,'#b1d5be']]){const points=Array.from({length:16},(_,i)=>{const a=i*Math.PI/8-Math.PI/2,d=i%2?r*.765:r;return (80+d*Math.cos(a)).toFixed(1)+','+(80+d*Math.sin(a)).toFixed(1)}).join(' ');n.append(svg('polygon',{points,fill:'none',stroke:c,'stroke-width':1.25}))}return n}
function icon(){const n=svg('svg',{viewBox:'0 0 24 24','aria-hidden':'true'});n.append(svg('path',{d:'M12 6C9 4 5 4 3 5v14c3-1 6-1 9 1 3-2 6-2 9-1V5c-2-1-6-1-9 1zm0 0v14',fill:'none'}));return n}
function cards(s){const grid=el('div','em-kpis');for(const item of s.items){const card=el('div','em-kpi'),label=el('div','em-kpi-label',item.label),v=el('div','em-kpi-value',fmt(item.cell));label.append(icon());card.append(label,v);card.dataset.kpiId=item.id;v.dataset.canonicalCell=JSON.stringify(item.cell);if(item.delta)card.append(el('small','em-note','التغير: '+fmt(item.delta)));grid.append(card)}return grid}
function chart(title,items,ring){
 const p=el('section','em-panel em-chart');p.append(el('h3','',title));
 const c=el('div','em-chart-content'),legend=el('div','em-legend'),n=svg('svg',{viewBox:ring?'0 0 180 140':'0 0 280 140','aria-hidden':'true'});
 const colors=['#11825d','#507eab','#9270a5','#bd414a','#d4ad64'];
 const valid=items.filter(x=>x.value!==null&&x.value>=0),total=valid.reduce((a,b)=>a+b.value,0);
 if(ring){n.append(svg('circle',{cx:90,cy:70,r:45,fill:'none',stroke:'#d5e5db','stroke-width':18}));let off=0;const circ=2*Math.PI*45;
  if(total>0)items.forEach((x,i)=>{if(x.value===null||x.value<=0)return;const len=x.value/total*circ;n.append(svg('circle',{cx:90,cy:70,r:45,fill:'none',stroke:x.color||colors[i%colors.length],'stroke-width':18,'stroke-dasharray':len+' '+(circ-len),'stroke-dashoffset':-off,transform:'rotate(-90 90 70)'}));off+=len});
  const t=svg('text',{x:90,y:75,'text-anchor':'middle',fill:'#07573e','font-size':15,'font-weight':700});t.textContent=valid.length?String(Math.round(total*100)/100):'—';n.append(t);
 }else{const max=Math.max(1,...valid.map(x=>x.value));items.forEach((x,i)=>{const y=7+i*130/Math.max(1,items.length),w=x.value===null?0:x.value/max*245;n.append(svg('rect',{x:5,y,width:245,height:Math.min(19,100/items.length),rx:4,fill:'#dce9df'}));if(w>0)n.append(svg('rect',{x:250-w,y,width:w,height:Math.min(19,100/items.length),rx:4,fill:x.color||colors[i%colors.length]}))})}
 items.forEach((x,i)=>{const row=el('div'),l=el('span'),key=el('i');key.style.background=x.color||colors[i%colors.length];l.append(key,document.createTextNode(x.label));row.append(l,el('strong','',x.value===null?'—':String(x.value)));legend.append(row)});
 c.append(n,legend);p.append(c);return p;
}
function charts(overview,final){const g=el('div','em-chart-grid');const read=(s,id)=>numeric(s?.items.find(x=>x.id===id)?.cell);g.append(chart('توزيع الحضور المسجل',[
 {label:'حاضر',value:read(final,'emerald-final-present'),color:'#11825d'},{label:'غائب',value:read(final,'emerald-final-absent'),color:'#b94049'},{label:'متأخر',value:read(final,'emerald-final-late'),color:'#d4ad64'},{label:'بعذر',value:read(final,'emerald-final-excused'),color:'#9aaea1'}],true),
 chart('الصفحات المسجلة حسب النشاط',[
 {label:'الحفظ',value:read(overview,'emerald-hifz')},{label:'السرد',value:read(overview,'emerald-sard')},{label:'التثبيت',value:read(overview,'emerald-tathbit')}],false));return g}
function weeklyChart(section,line=false){
 const panel=el('section','em-panel em-chart');panel.append(el('h3','',line?'اتجاه الإنجاز الأسبوعي':'الإنجاز المسجل حسب الأسبوع'));
 const content=el('div','em-chart-content'),n=svg('svg',{viewBox:'0 0 320 140','aria-label':'الإنجاز الأسبوعي المسجل'});
 const rows=section?.rows||[],keys=['hifz','sard','tathbit'],colors=['#11825d','#507eab','#9270a5'];
 const values=rows.map(r=>keys.map(k=>numeric(r.cells[k]))),totals=values.map(v=>v.some(x=>x===null)?null:v.reduce((a,b)=>a+b,0)),max=Math.max(1,...totals.filter(v=>v!==null));
 for(const f of [0,.25,.5,.75,1])n.append(svg('line',{x1:14,y1:111-92*f,x2:306,y2:111-92*f,stroke:'#c9dfd1','stroke-width':.8}));
 const gap=292/Math.max(1,rows.length),points=[];
 rows.forEach((r,i)=>{const x=20+gap*(i+.5),v=totals[i];
   if(v!==null){
    if(line){const y=111-92*v/max;points.push([x,y]);n.append(svg('circle',{cx:x,cy:y,r:2.6,fill:'#11825d'}))}
    else{let y=111;values[i].forEach((a,k)=>{const h=92*a/max;y-=h;if(h>0)n.append(svg('rect',{x:x-Math.min(13,gap*.35),y,width:Math.min(26,gap*.7),height:h,fill:colors[k]}))})}
    const label=svg('text',{x,y:Math.max(11,105-92*v/max),'text-anchor':'middle','font-size':8,fill:'#225d43'});label.textContent=String(Math.round(v*100)/100);n.append(label);
   }else points.push(null);
   const label=svg('text',{x,y:128,'text-anchor':'middle','font-size':8,fill:'#527564'});label.textContent=fmt(r.cells.week).slice(8,10)+'–'+fmt(r.cells.week).slice(-2);n.append(label);
 });
 if(line){for(let i=1;i<points.length;i++)if(points[i-1]&&points[i])n.append(svg('line',{x1:points[i-1][0],y1:points[i-1][1],x2:points[i][0],y2:points[i][1],stroke:'#11825d','stroke-width':1.8}))}
 const legend=el('div','em-legend');keys.forEach((k,i)=>{const span=el('div'),l=el('span'),swatch=el('i');swatch.style.background=colors[i];l.append(swatch,document.createTextNode(['حفظ','سرد','تثبيت'][i]));span.append(l);legend.append(span)});
 if(!rows.length)legend.append(el('span','','لا توجد سجلات مرئية'));content.append(n,legend);panel.append(content);return panel;
}
function finalCharts(overview,weekly,categories){
 const g=el('div','em-chart-grid'),read=id=>numeric(overview.items.find(x=>x.id===id)?.cell);
 g.append(chart('توزيع صفحات التسميع',[{label:'الحفظ',value:read('emerald-hifz')},{label:'السرد',value:read('emerald-sard')},{label:'التثبيت',value:read('emerald-tathbit')}],true),weeklyChart(weekly,true));
 const category=chart('الفئات الطلابية الحالية',(categories?.rows||[]).map(r=>({label:fmt(r.cells.category),value:numeric(r.cells.count)})),false);
 return [g,category];
}
function tableWindows(s,landscape){
 const cap=landscape?12:7,cols=s.columns.map((_,i)=>i);if(cols.length<=cap)return [cols];
 const fixed=cols.filter(i=>s.columns[i].requiredContext||s.columns[i].repeatOnHorizontalSplit);
 const rest=cols.filter(i=>!fixed.includes(i)),room=cap-fixed.length;need(room>0,'TOO_MANY_REQUIRED_COLUMNS');
 const out=[];for(let i=0;i<rest.length;i+=room)out.push([...fixed,...rest.slice(i,i+room)]);return out;
}
function tablePanel(s,source,indices,from,count,windowNo,windowCount){
 const panel=el('section','em-panel'),title=el('div','em-panel-title',s.title||'البيانات');
 title.append(el('small','',s.rows.length?(from+1)+'–'+(from+count)+' من '+s.rows.length+(windowCount>1?' · الأعمدة '+(windowNo+1)+' / '+windowCount:''):'لا توجد سجلات'));
 panel.append(title);const t=el('table','em-table'),cg=el('colgroup');
 const weights=indices.map(i=>{const id=s.columns[i].id;return id==='number'?4:id==='name'?23:id==='category'?10:id==='detail'?48:id==='rate'?12:10});
 const total=weights.reduce((a,b)=>a+b,0);weights.forEach(w=>{const col=el('col');col.style.width=w/total*100+'%';cg.append(col)});t.append(cg);
 const head=el('thead'),hr=el('tr');indices.forEach(i=>{const th=el('th','',s.columns[i].label);th.dataset.columnId=s.columns[i].id;hr.append(th)});head.append(hr);t.append(head);
 const tb=el('tbody');if(!s.rows.length){const tr=el('tr'),td=el('td','','لا توجد سجلات مرئية في هذا القسم');td.colSpan=indices.length;tr.dataset.emptyState='true';tr.append(td);tb.append(tr)}
 for(let r=from;r<from+count;r++){
  const original=source[r],row=el('tr');need(original,'MISSING_VALIDATED_ROW');row.dataset.rowId=original.dataset.rowId;
  indices.forEach(i=>{const td=original.cells[i].cloneNode(true),col=s.columns[i].id,cell=s.rows[r].cells[col];
   if(cell.kind==='missing')td.textContent='—';
   if(col==='category'){const tag=el('span','',td.textContent);let v=td.textContent;tag.dataset.category=v.includes('سنابل')?'0':v.includes('رواد')?'1':v.includes('براعم')?'2':'3';td.replaceChildren(tag)}
   if((col==='rate'||col==='sard_rate')&&numeric(cell)!==null){const v=numeric(cell),m=el('div','em-meter');m.dataset.low=String(v<60);const track=el('i'),fill=el('b');fill.style.width=Math.min(100,Math.max(0,v))+'%';track.append(fill);m.append(el('span','',fmt(cell)+'%'),track);td.replaceChildren(m)}
   row.append(td)
  });tb.append(row)
 }
 t.append(tb);panel.append(t);if(s.id.startsWith('student-calendar-'))panel.classList.add('em-calendar');return panel;
}
async function render(root,model,style,request){
 need(model.emeraldLayout==='family-v43'&&family[model.reportType],'INVALID_EMERALD_LAYOUT');
 const compact=comprehensive.has(model.reportType)&&model.sections.some(x=>x.id==='emerald-overview'||x.id==='emerald-basis');
 const overview=model.sections.find(s=>s.id==='emerald-overview'),final=model.sections.find(s=>s.id==='emerald-final');
 // No display-time recalculation of student metrics; native model owns the typed cells.
 const detailIds=new Set(['recorded-attendance','recorded-recitation']);
 const scopedStudent=model.reportType==='individual'&&model.sections.some(s=>s.id==='emerald-student-profile');
 const plans=model.reportType==='plans'&&model.sections.some(s=>s.id==='emerald-plan-kpis');
 const education=['behavior_group','behavior_individual'].includes(model.reportType)&&model.sections.some(s=>s.id==='emerald-education-kpis');
 const awards=model.reportType==='awards'&&model.sections.some(s=>s.id==='emerald-award-kpis');
 let chosen=compact?model.sections.filter(s=>s.id==='diagnostic'||s.id.startsWith('emerald-')||(request.includeDetails===true&&detailIds.has(s.id))):model.sections.filter(s=>request.includeDetails===true||(!s.id.startsWith('emerald-appendix-')&&!(scopedStudent&&detailIds.has(s.id))));
 if(plans||education||awards){
   const emerald=chosen.filter(s=>s.id.startsWith('emerald-'));
   const other=chosen.filter(s=>!s.id.startsWith('emerald-')&&(request.includeDetails===true||awards||s.kind!=='table'));
   chosen=[...other.filter(s=>s.kind==='notice'),...emerald,...other.filter(s=>s.kind!=='notice')];
 }
 // The hashed native projection supersedes legacy request flags. Never narrow the guardian contract.
 if(model.presentation && model.reportType!=='guardian'){
   const byId=new Map(model.sections.map(s=>[s.id,s]));
   chosen=model.presentation.visible.map(id=>byId.get(id));
   need(chosen.every(Boolean)&&chosen.some(s=>s.id==='diagnostic'),'INVALID_PRESENTATION');
 }
 const hiddenCharts=new Set(model.presentation?.hiddenCharts||[]);
 const showPages=!hiddenCharts.has('chart-pages')&&['emerald-hifz','emerald-sard','emerald-tathbit'].every(id=>overview?.items.some(i=>i.id===id));
 // Canonical adapter checks all selected cell contracts, and the guardian projection remains strict.
 performance.mark("report-dom-start");
 const validated=HalaqatiLiveDocumentAdapter.render({...model,sections:chosen},{diagnosticOnly:true,style});
 const nodes=new Map();for(const n of validated.children){const id=n.dataset.modelSectionId;if(id){if(!nodes.has(id))nodes.set(id,[]);nodes.get(id).push(n)}}
 performance.measure("report-dom","report-dom-start");
 performance.mark("report-assets-start");
 const landscape=style.orientation==='landscape';
 const [short,long]={A4:[210,297],A3:[297,420],Letter:[215.9,279.4]}[style.paper];
 const w=landscape?long:short,h=landscape?short:long;
 const pad={narrow:8,balanced:9,wide:14}[style.margins];need(pad,'INVALID_MARGIN');
 await document.fonts.load(style.fontWeight+' '+style.fontSize+'px HalaqatiCairo','حلقاتي');await document.fonts.ready;
 need(document.fonts.check(style.fontWeight+' '+style.fontSize+'px HalaqatiCairo','حلقاتي'),'FONT_NOT_READY');
 root.replaceChildren();root.dataset.mode=request.paged?'paged':'continuous';root.style.overflowX='auto';
 // The opaque sheet covers the legacy @page paper.svg. Avoid rasterizing it once per printed page.
 const print=document.createElement('style');print.textContent='@page{size:'+w+'mm '+h+'mm;margin:0;background-image:none} @media print{html,body,#preview{padding:0!important;margin:0!important;overflow:visible!important}}';document.head.append(print);
 const pages=[],period=model.provenance.period.from+' — '+model.provenance.period.to,scope=model.provenance.scopeAlias,title=family[model.reportType];
 const brand=()=>{const b=el('span','em-brand');b.append(icon(),document.createTextNode('حلقاتي'));return b};
 // Only raster data URIs in the native, hashed model; no arbitrary URLs or markup.
 const branding=model.reportType==='guardian'?null:model.emeraldBranding;
 const safeLogo=v=>typeof v==='string'&&v.length<=300000&&/^data:image\/(jpeg|png);base64,[A-Za-z0-9+/]+={0,2}$/.test(v);
 const logos=[];
 if(branding&&request.organizationLogos!==false&&style.logo!=='none'){
  for(const [name,url] of [[branding.halaqaName,branding.halaqaLogo],[branding.centerName,branding.centerLogo]]){
   if(typeof name==='string'&&name.length<=300&&safeLogo(url)){
    const image=new Image();image.src=url;
    try{await image.decode();if(image.naturalWidth>0&&image.naturalHeight>0&&image.naturalWidth<=2048&&image.naturalHeight<=2048&&image.naturalWidth*image.naturalHeight<=2000000)logos.push({name,url})}catch(_){}
   }
  }
 }
 performance.measure("report-assets","report-assets-start");
 performance.mark("report-pages-start");
 const organization=(cover=false)=>{
  const box=el('div','em-organization'+(cover?' em-organization--cover':''));
  const names=el('div','em-org-names');
  names.append(el('strong','',branding?.halaqaName||scope));
  if(branding?.centerName)names.append(el('small','',branding.centerName));
  if(!cover)names.append(el('small','',title));
  box.append(names);
  for(const item of logos){const img=el('img','em-org-logo');img.src=item.url;img.alt=item.name;img.decoding='sync';box.append(img)}
  return box;
 };
 function page(name,sub='',cover=false){
  const sheet=el('div','sheet em-sheet '+(landscape?'em-landscape':'em-portrait'));sheet.style.width=w+'mm';sheet.style.height=(h-.1)+'mm';
  const a=el('article','rpt-document emerald-doc');a.dir='rtl';a.dataset.diagnostic='true';a.dataset.contentHash=model.contentHash;a.dataset.modelVersion=model.version;a.dataset.reportType=model.reportType;HalaqatiStyleConfig.apply(a,style);a.style.setProperty('--em-pad',pad+'mm');a.style.setProperty('--em-table-size',Math.max(10,Number(style.fontSize)-.5)+'px');
  const header=el('header','em-head'),org=organization();
  const edition=el('div','em-edition','EMERALD LIQUID GLASS / V4.3');if(style.pattern&&!style.economic)edition.prepend(ornament());header.append(org,edition);if(request.showHeader!==false)a.append(header);
  const body=el('div','em-body');
  if(!cover){const hero=el('div','em-hero'),copy=el('div');copy.append(el('h1','',name));if(sub)copy.append(el('p','',sub));hero.append(copy,el('span','em-period',period));a.append(hero)}
  a.append(body);const footer=el('footer','em-footer'),counter=el('span','page-number','999 / 999');if(request.showFooter!==false)footer.append(brand());footer.append(el('span','',model.provenance.watermarkText),counter);a.append(footer);sheet.append(a);root.append(sheet);const p={sheet,a,body,counter};pages.push(p);need(pages.length<=300,'PAGE_LIMIT');return p
 }
 function fits(p){return p.body.scrollHeight<=p.body.clientHeight+2&&p.body.scrollWidth<=p.body.clientWidth+2}
 function check(p){need(fits(p),'EMERALD_PAGE_OVERFLOW');need(p.a.scrollHeight<=p.a.clientHeight+2,'EMERALD_SHEET_OVERFLOW')}
 if(request.cover!==false){const p=page(title,'',true),frame=el('section','em-cover');if(style.pattern&&!style.economic)frame.append(ornament());const top=el('div','em-cover-top');top.append(organization(true),brand());const t=el('div','em-cover-title');t.append(el('small','','التقارير التعليمية'),el('h1','',model.title),el('h2','',scope));const meta=el('div','em-cover-meta');for(const [k,v] of [['النطاق',scope],['الفترة',period],['حالة التقرير','مسودة · غير معتمدة'],['الإصدار','Emerald V4.3']]){const m=el('div');m.append(el('small','',k),el('strong','',v));meta.append(m)}frame.append(top,t,meta);p.body.append(frame);check(p)}
 const basis=[...new Set(chosen.filter(s=>s.kind==='notice').map(s=>s.message))];
 const note=()=>el('p','em-note',basis.join(' · '));
 let current=null,fragments=0;
 const weekly=chosen.find(s=>s.id==='emerald-weekly'),categories=chosen.find(s=>s.id==='emerald-categories');
 const tableSections=chosen.filter(s=>s.kind==='table'&&!(compact&&['emerald-weekly','emerald-categories'].includes(s.id)));
 // Overview deliberately contains no detailed log tables.
 const kpis=compact?[overview].filter(Boolean):chosen.filter(s=>s.kind==='kpis');
 if(kpis.length||scopedStudent||compact){const p=page(scopedStudent?'بطاقة الطالب':'نظرة عامة','المؤشرات المستندة إلى البيانات المسجلة');if(scopedStudent){const profile=el('section','em-panel em-block');for(const n of nodes.get('emerald-student-profile')||[])profile.append(n.cloneNode(true));p.body.append(profile);check(p)}for(const s of kpis){const block=cards(s);p.body.append(block);if(!fits(p)){block.remove();const q=page('المؤشرات · تابع');q.body.append(block);check(q)}fragments++}
  if(compact){
   const c=charts(overview,final);
   if(weekly)c.replaceChild(weeklyChart(weekly),c.lastChild);else c.lastChild.remove();
   if(!final||hiddenCharts.has('chart-attendance'))c.firstChild.remove();
   if(c.childElementCount){p.body.append(c);if(!fits(p)){c.remove();const q=page('تحليل المؤشرات');q.body.append(c);check(q)}}
  }
  const n=note();p.body.append(n);if(!fits(p)){n.remove();const q=page('نطاق البيانات وملاحظات التقرير');q.body.append(n);check(q)}check(p)
 }
 let actualCells=0,expectedCells=0;
 for(const s0 of tableSections){
  const s={...s0,rows:[...(s0.summaryRows||[]),...s0.rows]};
  const table=nodes.get(s.id)?.find(n=>n.classList.contains('rpt-table-wrap'))?.querySelector('table');need(table,'MISSING_VALIDATED_TABLE');
  const source=[...table.querySelectorAll('tbody tr[data-row-id]')];need(source.length===s.rows.length&&source.every((row,i)=>row.dataset.rowId===s.rows[i].id),'VALIDATED_ROW_COVERAGE');
  const windows=tableWindows(s,landscape);
  for(let wi=0;wi<windows.length;wi++){
   const indices=windows[wi];expectedCells+=s.rows.length*indices.length;
   let from=0,empty=!s.rows.length;
   while(from<s.rows.length||empty){
    if(!current)current=page(s.title||title,wi?'تابع الأعمدة':'كشف السجلات / الطلاب');
    const remaining=s.rows.length-from;
    let count=empty?0:Math.min(remaining,s.id.startsWith('student-calendar-')?6:landscape?19:25);
    let panel=tablePanel(s,source,indices,from,count,wi,windows.length);current.body.append(panel);
    if(!fits(current)&&current.body.children.length>1){panel.remove();current=page(s.title||title,'تابع');current.body.append(panel)}
    if(!fits(current)&&count>1){
     // Find the largest fitting row group, not half-full pages after a one-row overflow.
     panel.remove();let lo=1,hi=count-1,best=0;
     while(lo<=hi){
      const mid=Math.floor((lo+hi)/2),candidate=tablePanel(s,source,indices,from,mid,wi,windows.length);
      current.body.append(candidate);const ok=fits(current);candidate.remove();
      if(ok){best=mid;lo=mid+1}else hi=mid-1;
     }
     count=Math.max(1,best);panel=tablePanel(s,source,indices,from,count,wi,windows.length);current.body.append(panel);
    }
    check(current);actualCells+=count*indices.length;fragments+=Math.max(1,count);from+=count;empty=false;
    if(from<s.rows.length)current=null;
   }
   if(wi<windows.length-1)current=null;
  }
 }
 need(actualCells===expectedCells,'EMERALD_CELL_COVERAGE');
 for(const s of chosen.filter(s=>['identity','chart','signature'].includes(s.kind)&&s.id!=='emerald-student-profile')){const p=page(s.title||'تفاصيل إضافية');const block=el('section','em-panel em-block');for(const n of nodes.get(s.id)||[])block.append(n.cloneNode(true));p.body.append(block);check(p);fragments++}
 if(compact){
   const blocks=final?[cards(final)]:[];
   const [grid,category]=finalCharts(overview||{items:[]},weekly,categories);
   if(!weekly)grid.lastChild.remove();
   if(!showPages)grid.firstChild.remove();
   if(grid.childElementCount)blocks.push(grid);
   if(categories)blocks.push(category);
   let p;
   for(const block of blocks){
     if(!p)p=page('ملخص ختامي','الحضور وحجم العمل المسجل');
     p.body.append(block);
     if(!fits(p)){block.remove();p=page('ملخص ختامي · تابع');p.body.append(block)}
     check(p);fragments++;
   }
 }
 else if(kpis.length&&(education||plans||awards||scopedStudent||model.sections.some(s=>s.id==='emerald-matrix-kpis'))){
   const p=page('ملخص ختامي','المؤشرات والبيانات المثبتة');
   const preferred=kpis.filter(s=>s.id.startsWith('emerald-'));
   const group=preferred.length?preferred:kpis;
   for(const s of group){const block=cards(s);p.body.append(block);if(!fits(p)){block.remove();const q=page('ملخص ختامي · تابع');q.body.append(block);check(q)}}
   if(education){
    const k=chosen.find(s=>s.id==='emerald-education-kpis');
    if(k&&k.items.length===5&&!hiddenCharts.has('chart-behavior')){const block=chart('توزيع الحالات التربوية المسجلة',k.items.map((x,i)=>({label:x.label,value:numeric(x.cell),color:['#75b49a','#358d73','#0b6e4a','#d7a34e','#b7464c'][i]})),true);p.body.append(block);if(!fits(p)){block.remove();const q=page('توزيع الحالات');q.body.append(block);check(q)}}
   }
   check(p);fragments++;
 }
 else if(!kpis.length&&!scopedStudent&&basis.length){const p=page('ملاحظات التقرير');p.body.append(note());check(p);fragments++}
 if(!pages.length){const p=page(title);p.body.append(el('p','em-note','لا توجد سجلات مرئية'));check(p)}
 pages.forEach((p,i)=>{p.sheet.dataset.page=String(i+1);p.counter.textContent=String(i+1).padStart(2,'0')+' / '+String(pages.length).padStart(2,'0');check(p)});
 performance.measure("report-pages","report-pages-start");
 root.dataset.pageCount=String(pages.length);root.dataset.fragmentCount=String(Math.max(1,fragments));root.dataset.emeraldFamily=model.reportType;root.dataset.emeraldCells=String(actualCells);root.dataset.emeraldCompact=String(compact);
}
window.HalaqatiEmeraldFamilyPages=Object.freeze({render});
})();
