// Synthetic design preview only. No direct Supabase access or production authorization.
export const runtime=(function createRuntime(){
  const types=['new_hifz','sard','tathbit'], labels=['حفظ','سرد','تثبيت'], short=['ح','س','ث'], colors=['#12845d','#507eab','#9270a5'];
  const titles={comprehensive:'التقرير الشامل',recitation:'تقرير التسميع',student:'تقرير الطالب',plans:'تقرير الخطط',attendance:'تقرير الحضور',education:'التقرير التربوي',achievements:'الإنجازات والبرامج'};
  const legacy={summary_compact:'comprehensive',summary_analytic:'comprehensive',weekly:'comprehensive',monthly:'comprehensive',recitation_matrix:'recitation',recitation_log:'recitation',individual:'student',guardian:'student',student_trend:'student',plans:'plans',attendance:'attendance',behavior_individual:'education',behavior_group:'education',points:'achievements',leaders:'achievements',awards:'achievements',program:'achievements',course_completion:'achievements',competition:'achievements'};
  const escape=v=>String(v??'—').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const num=v=>v==null?'—':`<bdi class="num">${escape(typeof v==='number'?Number(v.toFixed(2)):v)}</bdi>`;
  const chunks=(a,n)=>Array.from({length:Math.ceil(a.length/n)},(_,i)=>a.slice(i*n,i*n+n));
  const dateOf=d=>new Date(d+'T12:00:00Z'), dayNum=d=>String(dateOf(d).getUTCDate()).padStart(2,'0');
  const weekday=d=>['أحد','اثن','ثلا','أرب','خمي','جمع','سبت'][dateOf(d).getUTCDay()];
  const dates=(start,end)=>{const a=[];for(let d=dateOf(start);d<=dateOf(end);d.setUTCDate(d.getUTCDate()+1))a.push(d.toISOString().slice(0,10));return a;};
  const sum=(arr,fn)=>arr.reduce((s,x)=>s+(fn(x)??0),0);
  const knownSum=(arr,fn)=>arr.some(x=>fn(x)==null)?null:sum(arr,fn);
  const ratio=(a,b)=>a==null||b==null||b<=0?null:a/b*100;
  function active(snapshot){return snapshot.students.filter(s=>s.status==='active').sort((a,b)=>a.name.localeCompare(b.name,'ar')||a.id.localeCompare(b.id)).map((s,i)=>({...s,number:i+1}));}
  function recs(snap,s,date,type){return snap.recitations.filter(r=>r.studentId===s.id&&(!date||r.date===date)&&(!type||r.type===type)).sort((a,b)=>a.date.localeCompare(b.date)||a.order-b.order);}
  function range(rs){if(!rs.length)return '—';const a=rs[0],b=rs[rs.length-1];if(!a.start||!b.end)return '—';return a.start.surah===b.end.surah?`${a.start.surah} ${a.start.ayah}–${b.end.ayah}`:`${a.start.surah} ${a.start.ayah}–${b.end.surah} ${b.end.ayah}`;}
  function anchor(r,end=false){const p=r?.[end?'end':'start'];return p?`${p.surah} ${p.ayah}`:'—';}
  function attendance(snap,s,d){return snap.attendance.find(a=>a.studentId===s.id&&a.date===d)?.status??null;}
  function attendanceCounts(snap,s){const a=snap.attendance.filter(r=>r.studentId===s.id), count=k=>a.filter(r=>r.status===k).length;return {p:count('present'),a:count('absent'),l:count('late'),e:count('excused'),total:a.filter(r=>['present','absent','late','excused'].includes(r.status)).length};}
  function statusChip(status,shortMode=false){const [css,label]=({present:['P',shortMode?'حاضر':'حاضر'],absent:['A',shortMode?'غ':'غائب'],late:['L',shortMode?'تأ':'متأخر'],excused:['E',shortMode?'ع':'بعذر']})[status]??['X','—'];return `<span class="cellstatus state${css}">${label}</span>`;}
  function cell(snap,s,d){let a=attendance(snap,s,d),rs=recs(snap,s,d);const lines=types.flatMap((t,i)=>{const v=rs.filter(r=>r.type===t);return v.length?[`<span class="cellrange r${i}">${short[i]} ${escape(range(v))}</span>`]:[];});if(a!=='present'||!lines.length)lines.push(statusChip(a,true));return lines.join('');}
  function tileState(snap,s,d){const session=snap.sessions.find(x=>x.date===d), a=attendance(snap,s,d), rs=recs(snap,s,d), t=[...new Set(rs.map(r=>r.type))];if(!session)return 'closed';if(a==='absent')return 'absent';if(t.length>1)return 'mixed';if(t.length===1)return types.includes(t[0])?'day'+types.indexOf(t[0]):'mixed';return '';}
  const meter=v=>v==null?'—':`<div class="meter"><strong>${num(v)}%</strong><div class="bar"><i style="width:${Math.max(0,Math.min(100,v))}%"></i></div></div>`;
  const icon=`<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 6.5C9.4 4.7 5.8 4.4 3 5.5v13c3.4-1.2 6.5-.6 9 1 2.5-1.6 5.6-2.2 9-1v-13c-2.8-1.1-6.4-.8-9 1Zm0 0V19"/></svg>`;
  const motif=()=>{let p='<svg viewBox="0 0 320 320" xmlns="http://www.w3.org/2000/svg" fill="none">';for(const [r,c,w] of [[148,'#c2dfce',1.5],[135,'#8fbfa5',1],[119,'#b3d5c0',2.5],[94,'#a1ccb2',1.1],[66,'#77b194',1.3]]){let points=Array.from({length:16},(_,i)=>{const a=i*Math.PI/8-Math.PI/2,x=i%2?r*.765:r;return `${(160+x*Math.cos(a)).toFixed(2)},${(160+x*Math.sin(a)).toFixed(2)}`;}).join(' ');p+=`<polygon points="${points}" stroke="${c}" stroke-width="${w}"/>`;}for(const rot of [0,45])p+=`<rect x="110" y="110" width="100" height="100" transform="rotate(${rot} 160 160)" stroke="#83b89a" stroke-width="1.3"/>`;return p+'<circle cx="160" cy="160" r="25" stroke="#a4cbb1"/><circle cx="160" cy="160" r="10" stroke="#79b092"/></svg>';};
  const brand=()=>`<div class="brand">${icon} حلقاتي</div>`;
  function orgs(snap){return `<div class="orgs">${[[snap.center,snap.centerLogo],[snap.halaqa,snap.halaqaLogo]].map(([name,src])=>`<div class="org">${src&&/^data:image\/(?:png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/.test(src)?`<img alt="" src="${escape(src)}">`:'<span class="logo-placeholder">◇</span>'}<strong>${escape(name)}</strong></div>`).join('')}</div>`;}
  const footer=(snap,i,n)=>`<footer class="foot">${brand()}<span>${escape(snap.center)} · معاينة اصطناعية</span>${num(i)} / ${num(n)}</footer>`;
  const panel=(title,body,sub='')=>`<section class="panel"><div class="head"><h2>${escape(title)}</h2><span class="sub">${escape(sub)}</span></div>${body}</section>`;
  const kpis=items=>`<div class="kpis">${items.map(([label,v,hint],i)=>`<div class="kpi${i===0?' feature':''}"><div class="label">${escape(label)}<span class="ico">${icon}</span></div><div class="value">${num(v)}</div><div class="hint">${escape(hint)}</div></div>`).join('')}</div>`;
  const category=s=>{const [bg,fg]=({'فئة السنابل':['#e4f2d5','#416926'],'فئة الرواد':['#e0eefb','#315e88'],'فئة البراعم':['#faebd0','#926322']})[s.category]??['#e9eeeb','#5a6e65'];return `<span class="pill" style="background:${bg};color:${fg}">${escape(s.category??'غير محددة')}</span>`;};
  function table(headers,rows,widths){return `<table class="table"><colgroup>${headers.map((_,i)=>`<col style="width:${widths?.[i]??100/headers.length}%">`).join('')}</colgroup><thead><tr>${headers.map(h=>`<th>${escape(h)}</th>`).join('')}</tr></thead><tbody>${rows.map(row=>`<tr>${row.map((v,i)=>`<td${i===1?' class="name"':''}>${v}</td>`).join('')}</tr>`).join('')}</tbody></table>`;}
  const idRow=s=>[num(s.number),escape(s.name),category(s)];
  function barChart(items){const m=Math.max(1,...items.map(x=>x[1]??0));return `<div class="chart"><svg viewBox="0 0 520 ${items.length*35+10}" xmlns="http://www.w3.org/2000/svg" style="direction:ltr" font-family="Cairo" font-size="10">${items.map(([label,v,c],i)=>{const y=8+i*35,w=v==null?0:Math.max(0,v)/m*345;return `<text x="512" y="${y+13}" text-anchor="end" fill="#225d43">${escape(label)}</text><rect x="8" y="${y}" width="345" height="18" rx="5" fill="#dbe9df"/><rect x="${353-w}" y="${y}" width="${w}" height="18" rx="5" fill="${c}"/><text x="360" y="${y+13}" fill="#225d43">${escape(v)}</text>`;}).join('')}</svg></div>`;}
  function donut(items){const all=sum(items,x=>x[1]),circ=2*Math.PI*44;let off=0;const parts=items.map(([_,v,c])=>{const len=all?v/all*circ:0;const part=`<circle cx="80" cy="65" r="44" fill="none" stroke="${c}" stroke-width="16" stroke-dasharray="${len} ${circ-len}" stroke-dashoffset="${-off}" transform="rotate(-90 80 65)"/>`;off+=len;return part;});return `<div class="chart"><svg viewBox="0 0 160 130" xmlns="http://www.w3.org/2000/svg" style="direction:ltr"><circle cx="80" cy="65" r="44" fill="none" stroke="#dbe9df" stroke-width="16"/>${parts.join('')}<text x="80" y="70" text-anchor="middle" font-family="Cairo" font-size="17" fill="#07573e">${all}</text></svg><div class="legend">${items.map(([l,v,c])=>`<span><i style="background:${c}"></i>${escape(l)} ${num(v)}</span>`).join('')}</div></div>`;}
  const textnote=t=>`<div class="statusnote">${escape(t)}</div>`;
  function scope(snap,students){const ids=new Set(students.map(s=>s.id));return {...snap,recitations:snap.recitations.filter(r=>ids.has(r.studentId)),attendance:snap.attendance.filter(r=>ids.has(r.studentId)),plans:snap.plans.filter(r=>ids.has(r.studentId)),behavior:snap.behavior.filter(r=>ids.has(r.studentId)),awards:snap.awards.filter(r=>ids.has(r.studentId)),badges:snap.badges.filter(r=>ids.has(r.studentId))};}
  function overview(snap,ss){const a=ss.map(s=>attendanceCounts(snap,s)),p=sum(a,x=>x.p),ab=sum(a,x=>x.a),l=sum(a,x=>x.l),e=sum(a,x=>x.e);return kpis([['الطلاب النشطون',ss.length,'طلاب نطاق التقرير'],['الجلسات',snap.sessions.length,'جلسات مغلقة'],['الحضور',p+ab+l+e>0?ratio(p+l,p+ab+l+e).toFixed(1)+'%':null,'الحاضر والمتأخر / السجلات'],['التسميعات',snap.recitations.length,'سجلات محفوظة']]);}
  function summaryPage(snap,ss){const a=ss.map(s=>attendanceCounts(snap,s));const dist=[['حاضر',sum(a,x=>x.p),'#12845d'],['غائب',sum(a,x=>x.a),'#ab2d37'],['متأخر',sum(a,x=>x.l),'#d7a34e'],['بعذر',sum(a,x=>x.e),'#c5a66b']];const amounts=types.map((t,i)=>[labels[i],knownSum(snap.recitations.filter(r=>r.type===t),r=>r.pages),colors[i]]);return overview(snap,ss)+`<div class="chartrow">${panel('توزيع الحضور',donut(dist))}${panel('الصفحات حسب نوع التسميع',barChart(amounts))}</div>`;}
  function buildReport(snapshot,family,options={}){
    if(!titles[family])throw Error('Unknown family');
    let ss=active(snapshot);if(family==='student'){ss=ss.filter(s=>s.id===options.studentId);if(ss.length!==1)throw Error('Select exactly one active student');}
    const snap=scope(snapshot,ss),pages=[];const landscape=options.orientation==='landscape'||(options.orientation!=='portrait'&&['comprehensive','recitation','plans','attendance','education','achievements'].includes(family));
    const add=(title,sub,body,cls='')=>pages.push({title,sub,body,cls});
    const general=ss.filter(s=>s.track==='general_hifz'), fixed=ss.filter(s=>s.track==='tathbit'), unknown=ss.filter(s=>!['general_hifz','tathbit'].includes(s.track));
    const groups=[['مسار الحفظ العام',general],['مسار التثبيت',fixed],['المسار غير محدد',unknown]].filter(g=>g[1].length);
    const groupsPaged=(group,n=landscape?13:20)=>chunks(group,n);
    const noRec=ss.filter(s=>!recs(snap,s).length);
    add(titles[family],snap.period,overview(snap,ss));
    if(family==='comprehensive'){
      for(const [label,group] of groups){const ts=label==='مسار التثبيت'?['tathbit']:label==='مسار الحفظ العام'?['new_hifz','sard']:types;for(const part of groupsPaged(group)){const hdr=['رقم','اسم الطالب','الفئة','حضور','غياب',...ts.flatMap(t=>[labels[types.indexOf(t)]+' بداية',labels[types.indexOf(t)]+' نهاية','صفحات'])];const rows=part.map(s=>{const a=attendanceCounts(snap,s);return [...idRow(s),num(a.p),`<span class="red">${num(a.a)}</span>`,...ts.flatMap(t=>{const r=recs(snap,s,null,t);return [escape(anchor(r[0])),escape(anchor(r.at(-1),true)),num(knownSum(r,x=>x.pages))];})];});add(label,'أول بداية وآخر نهاية خلال الفترة',panel(label,table(hdr,rows)));}}
    }
    if(family==='recitation'||family==='attendance'){
      const matrix=family==='recitation', windows=chunks([...new Set(snap.sessions.map(s=>s.date))].sort(),7);
      if(!matrix){for(const part of groupsPaged(ss)){add('كشف الحضور','الطلاب النشطون فقط',panel('إجماليات الحضور',table(['رقم','اسم الطالب','الفئة','حاضر','غائب','متأخر','بعذر','النسبة'],part.map(s=>{const a=attendanceCounts(snap,s);return [...idRow(s),num(a.p),`<span class="red">${num(a.a)}</span>`,num(a.l),num(a.e),meter(ratio(a.p+a.l,a.total))];}),[5,27,16,10,10,10,10,12])));}}
      for(const [label,group] of groups)for(const [windowIndex,ds] of windows.entries())for(const part of groupsPaged(group,matrix?12:18)){
        const hdr=['رقم','اسم الطالب / الفئة',...ds.map(d=>`${weekday(d)} ${dayNum(d)}${snap.sessions.find(s=>s.date===d)?.kind==='lesson'?' · تربوية':''}`)];
        const rows=part.map(s=>[num(s.number),`${escape(s.name)}<small>${category(s)}</small>`,...ds.map(d=>matrix?cell(snap,s,d):statusChip(attendance(snap,s,d),true))]);
        add(label,`الفترة ${windowIndex+1} · ${ds[0]} — ${ds.at(-1)}`,panel(matrix?'نطاقات التسميع اليومية':'مصفوفة الحضور',table(hdr,rows,[4,20,...ds.map(()=>76/ds.length)])), 'matrix');
      }
    }
    if(family==='student'){
      const s=ss[0], ts=s.track==='tathbit'?['tathbit']:s.track==='general_hifz'?['new_hifz','sard']:types;
      const a=attendanceCounts(snap,s);
      add('بطاقة الطالب',s.name,panel('الملف الشخصي',`<div class="body"><b>${escape(s.name)}</b> · ${category(s)} · ${escape(s.track==='tathbit'?'مسار التثبيت':'مسار الحفظ العام')}</div>`)+kpis([['حاضر',a.p,'جلسات'],['غياب',a.a,'جلسات'],...ts.map(t=>[labels[types.indexOf(t)],knownSum(recs(snap,s,null,t),r=>r.pages),'صفحات'])])+panel('التقدم خلال الفترة',table(['رقم','النوع','البداية','النهاية','الصفحات'],ts.map((t,i)=>{const r=recs(snap,s,null,t);return [num(i+1),escape(labels[types.indexOf(t)]),escape(anchor(r[0])),escape(anchor(r.at(-1),true)),num(knownSum(r,x=>x.pages))];}))));
      const days=dates(snap.start,snap.end), pad=Array(dateOf(days[0]).getUTCDay()).fill(null), all=[...pad,...days];while(all.length%7)all.push(null);
      const weekHeaders=['الأحد','الاثنين','الثلاثاء','الأربعاء','الخميس','الجمعة','السبت'].map(l=>`<div class="weekday">${l}</div>`).join('');
      for(const part of chunks(all,landscape?21:35)){const tiles=part.map(d=>{if(!d)return '<div class="calday blank"></div>';const se=snap.sessions.find(x=>x.date===d),a=attendance(snap,s,d),rs=recs(snap,s,d);return `<div class="calday ${tileState(snap,s,d)}"><div class="calhead"><strong>${dayNum(d)}</strong><span class="state">${se?statusChip(a):'لا توجد جلسة'}</span></div>${se?.kind==='lesson'?'<span>جلسة تربوية</span>':''}${rs.map(r=>`<span class="range">${short[types.indexOf(r.type)]} ${escape(range([r]))}</span>`).join('')}</div>`;}).join('');
        add('تقويم الحضور والتسميع',s.name,panel('أيام الفترة',`<div class="calendar-grid">${weekHeaders}${tiles}</div>`));}
      const notes=recs(snap,s).filter(r=>r.note);add('ملاحظات المحفّظ','قسم مستقل',panel('الملاحظات المسجلة',`<div class="body">${notes.length?notes.map(r=>`<div class="callout">${escape(r.date)} · ${escape(r.note)}</div>`).join(''):textnote('لا توجد ملاحظات مسجلة')}</div>`));
    }
    if(family==='plans'){
      for(const [label,group] of groups){const ts=label==='مسار التثبيت'?['tathbit']:['new_hifz','sard'];for(const part of groupsPaged(group)){const h=['رقم','اسم الطالب','الفئة',...ts.flatMap(t=>[labels[types.indexOf(t)]+' مستهدف','منجز','نسبة'])];const rows=part.map(s=>[...idRow(s),...ts.flatMap(t=>{const p=snap.plans.find(p=>p.studentId===s.id&&p.type===t);return [num(p?.target),num(p?.done),meter(ratio(p?.done,p?.target))];})]);add(label,'المستهدف والمنجز من المصدر المعتمد',panel(label,table(h,rows))+textnote('— = لا يتوفر أرشيف أو قياس. تجاوز 100% يبقى ظاهراً؛ الشريط وحده محدود.'));}}
    }
    if(family==='education'){
      const states=['normal','good','excellent','needs_attention','warning'], names=['طبيعي','جيد','ممتاز','متابعة','تنبيه'], cs=['#75b49a','#358d73','#0b6e4a','#d7a34e','#b7464c'];
      const values=states.map((x,i)=>[names[i],snap.behavior.filter(b=>b.state===x).length,cs[i]]);
      add('مؤشرات التقييم','التقييمات المسجلة فقط',panel('توزيع الحالات',donut(values)));
      for(const part of groupsPaged(ss)){add('كشف التقييم التربوي','عدم التقييم لا يعني صفر أداء',panel('الحالات الوصفية',table(['رقم','اسم الطالب','الفئة',...names,'التقييمات'],part.map(s=>{const b=snap.behavior.filter(r=>r.studentId===s.id);return [...idRow(s),...states.map(x=>num(b.filter(r=>r.state===x).length)),num(b.length)];}))));}
    }
    if(family==='achievements'){
      add('الشارات والتكريم','حالة التكريم: '+snap.awardStatus,kpis([['الشارات',snap.badges.length,'شارات مسجلة'],['المؤهلون',snap.awards.filter(x=>x.eligible).length,'بحسب حالة الحساب'],['الشهادات',snap.certificates?.length??null,'حسب المصدر'],['النقاط',snap.points?.length??null,'حركات خلال الفترة']])+textnote(snap.awardStatus==='approved'?'التكريم معتمد':'نتائج غير معتمدة — لا تعرض فائزين أو ترتيبًا رسميًا.'));
      const badgeRows=snap.badges.map((b,i)=>{const s=ss.find(x=>x.id===b.studentId);return [num(i+1),escape(s.name),escape(b.title),escape(b.date??snap.period)];});
      add('الشارات المكتسبة','أحداث فعلية في نموذج البيانات',panel('الشارات',table(['رقم','اسم الطالب','الشارة','التاريخ'],badgeRows,[7,35,35,23])));
      for(const part of groupsPaged(ss)){add('متابعة أهلية التكريم','التقييم ليس ترتيبًا',panel('حالة الاستحقاق',table(['رقم','اسم الطالب','الفئة','الحالة','السبب'],part.map(s=>{const a=snap.awards.find(x=>x.studentId===s.id);return [...idRow(s),a?escape(a.eligible?'مؤهل':'غير مؤهل'):'—',escape(a?.reason)];}),[5,29,15,14,37])));}
      for(const [key,label] of [['points','النقاط'],['programs','البرامج'],['competitions','المسابقات'],['certificates','الشهادات']]){const a=snap[key];add(label,snap.period,panel(label,`<div class="body">${a==null?textnote('المصدر غير متوفر'):a.length?table(['رقم','البند','الحالة'],a.map((r,i)=>[num(i+1),escape(r.title),escape(r.status)])):textnote('لا توجد سجلات ضمن الفترة')}</div>`));}
    }
    if(['comprehensive','recitation'].includes(family)&&noRec.length)add('طلاب دون تسميع','الطلاب النشطون فقط',panel('متابعة',table(['رقم','اسم الطالب','الفئة'],noRec.map(idRow),[10,60,30])));
    add('ملخص ختامي',snap.period,summaryPage(snap,ss));
    const n=pages.length+(options.cover!==false?1:0), cls=landscape?'landscape':'';
    const cover=options.cover===false?'':`<main class="page cover ${cls}"><div class="inside-head">${brand()}<span class="edition">PREMIUM EMERALD LIQUID GLASS / V4.3</span></div><div class="cover-frame"><div class="medallion">${motif()}</div>${orgs(snap)}<div class="cover-title"><small>التقارير التعليمية</small><h1>${escape(titles[family])}</h1><h2>${escape(family==='student'?ss[0].name:snap.halaqa)}</h2></div><div class="cover-meta"><div><small>المركز</small><b>${escape(snap.center)}</b></div><div><small>الفترة</small><b>${escape(snap.period)}</b></div></div></div>${footer(snap,1,n)}</main>`;
    return cover+pages.map((p,i)=>`<main class="page ${cls} ${p.cls}"><header class="inside-head">${orgs(snap)}<span class="edition">EMERALD / V4.3</span><div class="small-orn">${motif()}</div></header><div class="hero"><div><h1>${escape(p.title)}</h1><p>${escape(p.sub)}</p></div>${escape(snap.period)}</div>${p.body}${footer(snap,i+1+(options.cover!==false?1:0),n)}</main>`).join('');
  }
  function fixture(){
    const start='2025-02-01',end='2025-02-28',ds=dates(start,end).filter((_,i)=>i%7!==6),students=Array.from({length:18},(_,i)=>({id:'demo-'+i,name:'طالب تجريبي '+String(i+1).padStart(2,'0'),category:['فئة الرواد','فئة السنابل','فئة البراعم'][i%3],track:i>=15?'tathbit':'general_hifz',status:i===17?'inactive':'active'}));
    const recitations=[],attendanceRows=[],behavior=[],plans=[],badges=[],awards=[];
    for(const [i,s] of students.entries()){for(const [j,d] of ds.entries()){const status=(i+j)%11===0?'absent':(i+j)%19===0?'late':'present';attendanceRows.push({studentId:s.id,date:d,status});if(status!=='absent'&&i!==4&&(j+i)%3!==0){const type=s.track==='tathbit'?'tathbit':j%3===0?'sard':'new_hifz';recitations.push({studentId:s.id,date:d,order:0,type,start:{surah:'الإسراء',ayah:1+j},end:{surah:'الإسراء',ayah:3+j},pages:(i%3+1)*0.5,note:i===0&&j===1?'ملاحظة تجريبية':null});}if(j%4===0)behavior.push({studentId:s.id,date:d,state:['normal','good','excellent','needs_attention'][i%4]});}
      if(i%5!==0)for(const t of s.track==='tathbit'?['tathbit']:['new_hifz','sard'])plans.push({studentId:s.id,type:t,target:20,done:i%4===0?25:12+i/2});
      if(i%3===0)badges.push({studentId:s.id,title:'استمرارية (تجريبي)'});
      awards.push({studentId:s.id,eligible:false,reason:'مثال غير معتمد'});
    }
    return {center:'مركز تجريبي',halaqa:'حلقة تجريبية',start,end,period:'فبراير 2025 · اصطناعي',students,sessions:ds.map((date,i)=>({date,kind:i%6===5?'lesson':'tasmee'})),recitations,attendance:attendanceRows,behavior,plans,badges,awards,awardStatus:'draft',points:[],programs:[],competitions:[],certificates:[]};
  }
  return {titles,legacy,active,recs,range,attendanceCounts,tileState,buildReport,fixture,chunks};
})();
if(typeof document!=='undefined'){
const el=id=>document.getElementById(id), data=runtime.fixture();
el('family').innerHTML=Object.entries(runtime.titles).map(([id,label])=>'<option value="'+id+'">'+label+'</option>').join('');
const draw=()=>{el('report').innerHTML=runtime.buildReport(data,el('family').value,{orientation:el('orientation').value,cover:el('cover').checked,studentId:'demo-0'});};
for(const id of ['family','orientation','cover'])el(id).addEventListener('change',draw);el('print').addEventListener('click',()=>window.print());draw();
}
