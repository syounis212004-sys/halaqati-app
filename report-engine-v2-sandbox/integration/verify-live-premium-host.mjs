// Browser regression of the exact main-source host/assets. Synthetic records, no DB or app tokens.
import fs from "node:fs";
import path from "node:path";
import assert from "node:assert/strict";
import {createRequire} from "node:module";
import {execFileSync} from "node:child_process";
const [out]=process.argv.slice(2);
const require=createRequire(path.resolve(process.env.PREMIUM_PLAYWRIGHT_PACKAGE));
const {chromium}=require("playwright");
const root="source/app/src/main/assets/documents/premium-live";
const font="docs/report-studio-r2/cairo.ttf";
const mime={html:"text/html",js:"text/javascript",css:"text/css",svg:"image/svg+xml",png:"image/png",ttf:"font/ttf"};
const types=["summary_compact","recitation_matrix","recitation_log","plans","attendance","behavior_group","points",
 "summary_analytic","weekly","monthly","individual","student_trend","behavior_individual",
 "leaders","awards","program","course_completion","competition","guardian"];
const payload='<img src="https://bad.invalid/pixel" onerror="window.BAD=true"><script>window.BAD=true</script>';
const text=value=>({kind:"text",value});
const column=(id,label)=>({id,label,kind:"text",unit:null,requiredContext:id==="name",repeatOnHorizontalSplit:id==="name"});
function model(type,n){
 const rows=Array.from({length:n},(_,i)=>({id:"r"+i,cells:{name:text(type==="guardian"||i===0?payload:"طالب اختبار "+i),date:text("2026-12-01"),detail:text("سجل تجريبي "+i)}}));
 return {version:"0.1",reportType:type,contentHash:"a".repeat(64),title:"معاينة "+type,locale:"ar",direction:"rtl",
  provenance:{period:{from:"2026-12-01",to:"2026-12-31",timezone:"Asia/Gaza"},scopeAlias:"حلقة اختبار",snapshotState:"partial",
  consistencyState:"unverified",pendingLocalEdits:false,warningCodes:type==="guardian"?["LIVE_DIAGNOSTIC_ONLY","SINGLE_CHILD_PREVIEW"]:["LIVE_DIAGNOSTIC_ONLY"],generatedAtUtc:"2026-12-12T00:00:00Z",
  displayTimezone:"Asia/Gaza",watermarkText:"مسودة سجلات مباشرة — غير معتمدة رسميًا",redactedFieldCodes:[]},
  sections:[{kind:"notice",id:"diagnostic",severity:"draft_watermark",code:"LIVE_DIAGNOSTIC_ONLY",message:"اختبار غير معتمد"},
    {kind:"kpis",id:"kpis",items:[{id:"count",label:"السجلات المرئية",cell:{kind:"integer",value:n}}]},
    {kind:"table",id:type==="guardian"?"recorded-guardian":"records",title:"سجلات الاختبار",columns:[column("name","الطالب"),column("date","التاريخ"),column("detail","التفاصيل")],rows}]};
}
fs.mkdirSync(out,{recursive:true});const browser=await chromium.launch({headless:true,executablePath:process.env.REPORT_CHROMIUM});
const results=[];
async function probe(type,n,paged,landscape,width,printPdf=true,emerald=false,provided=null,brandingCase=null,paper=null,wide=false){
 const m=provided||model(type,n);if(emerald)m.emeraldLayout='family-v43';
 if(wide){
   const table=m.sections.find(s=>s.kind==="table");
   for(let i=0;i<11;i++){
     const key="extra"+i;
     table.columns.push(column(key,key));
     for(const row of table.rows)row.cells[key]=text(row.id+"-"+key);
   }
 }
 if(brandingCase)m.emeraldBranding={halaqaName:"Synthetic scope",halaqaLogo:"data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAIAAACQkWg2AAAAGUlEQVR4nGOUrIhgIAUwkaR6VMOohiGlAQD7rQEJ/t8uIQAAAABJRU5ErkJggg==",centerName:"Synthetic linked center",centerLogo:"https://bad.invalid/logo.png"};
 const request={model:m,compact:true,economic:false,paged,landscape,organizationLogos:brandingCase!=="hidden"};
 if(paper)Object.assign(request,{style:{paper,tableStyle:"grid"},showHeader:false,showFooter:false});
 const p=await browser.newPage({viewport:{width,height:900}});
 // Count rows inside deep clones. This detects quadratic cloning independent of machine speed.
 await p.addInitScript(()=>{
  const original=Node.prototype.cloneNode;
  window.__reportCloneStats={maxRows:0,rows:0,calls:0};
  Node.prototype.cloneNode=function(deep){
   if(deep&&this.nodeType===1){
    const count=(this.matches('tbody tr')?1:0)+this.querySelectorAll('tbody tr').length;
    const s=window.__reportCloneStats;s.maxRows=Math.max(s.maxRows,count);s.rows+=count;s.calls++;
   }
   return original.call(this,deep);
  };
 });
 const started=performance.now();
 const external=[],errors=[],assets=[];
 p.on("pageerror",e=>errors.push(e.message));
 await p.route("**/*",async route=>{
  const u=new URL(route.request().url());if(u.origin!=="https://report-live.invalid"){external.push(u.origin);return route.abort();}
  const file=u.pathname.slice(1);assets.push(file);
  if(file==="system-v2/request.js")return route.fulfill({contentType:"text/javascript",body:"window.HALAQATI_LIVE_REQUEST="+JSON.stringify(request)+";"});
  const ext=path.extname(file).slice(1),local=file==="cairo.ttf"?font:path.join(root,file);
  if(!mime[ext]||!fs.existsSync(local))return route.fulfill({status:404,body:""});
  return route.fulfill({contentType:mime[ext],body:fs.readFileSync(local)});
 });
 try{
  await p.goto("https://report-live.invalid/system-v2/host.html");
  await p.waitForFunction(()=>["ready","failed"].includes(document.querySelector("#preview").dataset.state),{},{timeout:30000});
  const evidence=await p.evaluate(()=>{
   const root=document.querySelector("#preview"),rows=[...root.querySelectorAll("tbody tr[data-row-id]")];
   return {localized:!root.textContent.includes("LIVE_DIAGNOSTIC_ONLY")&&!root.textContent.includes("unverified"),state:root.dataset.state,mode:root.dataset.mode,pages:Number(root.dataset.pageCount||0),
     rows:rows.map(r=>r.dataset.rowId),emerald:root.dataset.emeraldFamily,compact:root.dataset.emeraldCompact,cover:!!root.querySelector('.em-cover'),logos:root.querySelectorAll('.em-org-logo').length,logoLoaded:[...root.querySelectorAll('.em-org-logo')].every(i=>i.complete&&i.naturalWidth>0),watermarkEveryPage:[...root.querySelectorAll('.sheet')].every(s=>s.textContent.includes('مسودة سجلات مباشرة — غير معتمدة رسميًا')),emptyStates:root.querySelectorAll("tr[data-empty-state=true]").length,literal:root.textContent.includes('<img src="https://bad.invalid/pixel"'),
     noExecutable:!window.BAD&&!root.querySelector("img[src*='bad.invalid']")&&!root.querySelector("script"),
     cloneStats:window.__reportCloneStats,requestCleared:window.HALAQATI_LIVE_REQUEST===undefined,diagnostic:!!root.querySelector("[data-diagnostic='true']")};
  });
  assert.equal(evidence.state,"ready",JSON.stringify(evidence));assert.equal(evidence.mode,paged?"paged":"continuous");
  if(paper){
    const layout=await p.evaluate(()=>[...document.querySelectorAll(".sheet")].map(s=>[
      s.style.width,!!s.querySelector(".em-head"),!!s.querySelector(".em-footer .em-brand"),!!s.querySelector(".page-number")]));
    assert.ok(layout.length>0);
    for(const row of layout)assert.deepEqual(row,[paper==="A3"?"420mm":"215.9mm",false,false,true]);
  }
  if(provided?.presentation){
    const presentation=await p.evaluate(()=>[
      document.querySelectorAll("#preview .em-kpi, #preview .em-chart").length,
      document.querySelector("#preview").textContent.split("اختبار غير معتمد").length-1
    ]);
    assert.deepEqual(presentation,[0,1],"hidden KPIs must stay hidden; show the diagnostic notice once");
  }
  if(wide){
    const table=m.sections.find(s=>s.kind==="table");
    const cells=await p.evaluate(()=>[...document.querySelectorAll(".em-table tbody tr")].flatMap(row=>
      [...row.cells].map(td=>[row.dataset.rowId,td.dataset.columnId,td.textContent])));
    // Seven slots per portrait window. One ID column repeats in each of three windows.
    const expected=table.rows.flatMap(row=>table.columns.flatMap(({id})=>
        Array.from({length:id==="name"?3:1},()=>[row.id,id,row.cells[id].value])));
    assert.deepEqual(cells.sort(),expected.sort());
  }else if(provided){
    assert.equal(evidence.compact,"true");assert.ok(evidence.pages<=8,JSON.stringify(evidence));assert.equal(evidence.rows.length,44);
    assert.equal(new Set(evidence.rows).size,44);assert.ok(evidence.rows.every(id=>id.startsWith("emerald-")));
  }else{
    assert.deepEqual(evidence.rows,Array.from({length:n},(_,i)=>"r"+i));assert.equal(evidence.literal,n>0);assert.equal(evidence.emptyStates,n===0?1:0);
  }
  if(emerald){assert.equal(evidence.emerald,type);assert.ok(evidence.cover&&evidence.watermarkEveryPage)}
  if(brandingCase){assert.ok(evidence.logoLoaded);if(brandingCase==="shown"&&type!=="guardian")assert.ok(evidence.logos>=evidence.pages);else assert.equal(evidence.logos,0);}
  assert.ok(evidence.localized);assert.ok(evidence.noExecutable&&evidence.requestCleared&&evidence.diagnostic);assert.deepEqual(external,[]);assert.deepEqual(errors,[]);
  // Same adapter must reject a fabricated official state, unscoped guardian model or missing watermark.
  const rejected=await p.evaluate(m=>{
    const test=x=>{try{HalaqatiLiveDocumentAdapter.render(x,{diagnosticOnly:true});return false}catch{return true}};
    return [test({...m,reportType:"guardian",provenance:{...m.provenance,warningCodes:["LIVE_DIAGNOSTIC_ONLY"]}}),test({...m,provenance:{...m.provenance,snapshotState:"fresh"}}),
      test({...m,provenance:{...m.provenance,watermarkText:null}})];
  },m);assert.ok(rejected.every(Boolean));
  if(paged){
   assert.ok(evidence.pages>1);
   assert.ok(evidence.cloneStats.maxRows<=1,JSON.stringify(evidence.cloneStats));
   assert.ok(evidence.cloneStats.rows<=4*n,JSON.stringify(evidence.cloneStats));
  }
  if(paged&&printPdf){
   const pdf=path.join(out,(emerald?"emerald-":"")+type+"-"+n+"-"+(landscape?"landscape":"portrait")+".pdf");
   await p.pdf({path:pdf,preferCSSPageSize:true,printBackground:true});
   if(emerald)assert.ok(!assets.includes("system-v2/paper.svg"),"Opaque Emerald sheets must not print the hidden legacy paper texture");
   const info=execFileSync("pdfinfo",[pdf],{encoding:"utf8"}),fonts=execFileSync("pdffonts",[pdf],{encoding:"utf8"});
   assert.equal(Number(info.match(/^Pages:\s+(\d+)/m)?.[1]),evidence.pages);
   const cairo=fonts.split("\n").filter(l=>/Cairo/i.test(l));
   assert.ok(cairo.length&&cairo.every(l=>l.trim().split(/\s+/).at(-5)==="yes"),fonts);
  }
  results.push({type,n,paged,landscape,width,emerald,pages:evidence.pages,rows:evidence.rows.length,cloneStats:evidence.cloneStats,elapsedMs:Math.round(performance.now()-started),official:false});
 }finally{await p.close()}
}

function compactFixture(){
 const m=model("summary_compact",1694),I=value=>({kind:"integer",value}),D=value=>({kind:"decimal",value:String(value),display:String(value),unit:null}),k=(id,label,cell)=>({id,label,cell});
 const details=m.sections[2];details.id="recorded-attendance";m.sections.splice(1,1);
 m.sections.push({kind:"kpis",id:"emerald-overview",items:[k("emerald-active","الطلاب النشطون",I(44)),k("emerald-sessions","الجلسات المغلقة",I(27)),k("emerald-rate","الحضور المسجل %",D(78.6)),k("emerald-pages","إجمالي الصفحات المسجلة",D(1445.84)),k("emerald-hifz","صفحات الحفظ",D(698.18)),k("emerald-sard","صفحات السرد",D(613.25)),k("emerald-tathbit","صفحات التثبيت",D(134.41)),k("emerald-absence","الغياب المسجل",I(236))]});
 for(const [id,title,start,end,keys] of [
  ["emerald-general_hifz","طلاب الحفظ والسرد",1,41,["hifz_start","hifz_end","hifz_pages","sard_start","sard_end","sard_pages","mistakes"]],
  ["emerald-tathbit","طلاب مسار التثبيت",42,44,["tathbit_start","tathbit_end","tathbit_pages","mistakes"]]
 ]){
   const ids=["number","name","category","rate","absent",...keys],labels={number:"رقم",name:"اسم الطالب",category:"الفئة",rate:"الحضور %",absent:"غياب",hifz_start:"بداية الحفظ",hifz_end:"نهاية الحفظ",hifz_pages:"حفظ / ص",sard_start:"بداية السرد",sard_end:"نهاية السرد",sard_pages:"سرد / ص",tathbit_start:"بداية التثبيت",tathbit_end:"نهاية التثبيت",tathbit_pages:"تثبيت / ص",mistakes:"أخطاء"};
   m.sections.push({kind:"table",id,title,columns:ids.map(id=>({...column(id,labels[id]),requiredContext:["number","name","category"].includes(id),repeatOnHorizontalSplit:["number","name","category"].includes(id)})),rows:Array.from({length:end-start+1},(_,i)=>({id:id+"-"+(i+start),cells:Object.fromEntries(ids.map(c=>[c,c==="number"?I(i+start):c==="name"?text("طالب اختبار "+(i+start)):c==="category"?text(["الرواد","السنابل","البراعم"][i%3]):c==="rate"?D(92):c==="absent"?I(2):c.endsWith("_start")?text("الحديد 1"):c.endsWith("_end")?text("الحديد 20"):D(12.25)]))}))});
 }
 m.sections.push({kind:"kpis",id:"emerald-final",items:[k("emerald-final-present","حاضر",I(867)),k("emerald-final-absent","غائب",I(236)),k("emerald-final-late","متأخر",I(2)),k("emerald-final-excused","بعذر",I(1))]});
 return m;
}

try{
 await probe("recitation_log",44,true,false,393,false,true,null,null,null,true);
 const hidden=compactFixture();
 hidden.sections=hidden.sections.filter(s=>s.kind!=="kpis");
 hidden.sections.push({kind:"notice",id:"emerald-basis",severity:"info",code:"MONTHLY_RECORDED_RANGE",message:"حدود تجريبية"});
 hidden.presentation={visible:hidden.sections.filter(s=>s.id!=="recorded-attendance").map(s=>s.id),hiddenCharts:["chart-pages","chart-attendance"]};
 await probe("summary_compact",1694,true,true,430,false,true,hidden);
 await probe("recitation_log",3,true,true,430,true,true,null,null,"A3");
 await probe("attendance",3,true,false,393,true,true,null,null,"Letter");
 for(const type of types)await probe(type,3,false,false,393);
 await probe("guardian",75,true,false,393);
 await probe("attendance",0,false,false,320);
 await probe("summary_compact",121,true,false,393);
 await probe("recitation_log",200,true,true,430);
 await probe("summary_compact",900,true,false,393,false);
 await probe("summary_compact",1694,true,false,393,false);
 for(const type of types)await probe(type,3,true,false,393,false,true);
 await probe("summary_compact",1694,true,true,430,true,true,compactFixture());
 await probe("recitation_log",3,true,false,393,false,true,null,"shown");
 await probe("recitation_log",3,true,false,393,false,true,null,"hidden");
 await probe("guardian",3,true,false,393,false,true,null,"shown");
 fs.writeFileSync(path.join(out,"live-host-summary.json"),JSON.stringify(results,null,2));
 console.log("PASS live host: "+JSON.stringify(results));
}finally{await browser.close()}
