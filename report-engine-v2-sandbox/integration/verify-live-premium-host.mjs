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
fs.mkdirSync(out,{recursive:true});const browser=await chromium.launch({headless:true});
const results=[];
async function probe(type,n,paged,landscape,width,printPdf=true){
 const m=model(type,n),request={model:m,compact:true,economic:false,paged,landscape};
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
 const external=[],errors=[];
 p.on("pageerror",e=>errors.push(e.message));
 await p.route("**/*",async route=>{
  const u=new URL(route.request().url());if(u.origin!=="https://report-live.invalid"){external.push(u.origin);return route.abort();}
  const file=u.pathname.slice(1);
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
     rows:rows.map(r=>r.dataset.rowId),emptyStates:root.querySelectorAll("tr[data-empty-state=true]").length,literal:root.textContent.includes('<img src="https://bad.invalid/pixel"'),
     noExecutable:!window.BAD&&!root.querySelector("img[src*='bad.invalid']")&&!root.querySelector("script"),
     cloneStats:window.__reportCloneStats,requestCleared:window.HALAQATI_LIVE_REQUEST===undefined,diagnostic:!!root.querySelector("[data-diagnostic='true']")};
  });
  assert.equal(evidence.state,"ready",JSON.stringify(evidence));assert.equal(evidence.mode,paged?"paged":"continuous");
  assert.deepEqual(evidence.rows,Array.from({length:n},(_,i)=>"r"+i));assert.equal(evidence.literal,n>0);assert.equal(evidence.emptyStates,n===0?1:0);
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
   const pdf=path.join(out,type+"-"+n+"-"+(landscape?"landscape":"portrait")+".pdf");
   await p.pdf({path:pdf,preferCSSPageSize:true,printBackground:true});
   const info=execFileSync("pdfinfo",[pdf],{encoding:"utf8"}),fonts=execFileSync("pdffonts",[pdf],{encoding:"utf8"});
   assert.equal(Number(info.match(/^Pages:\s+(\d+)/m)?.[1]),evidence.pages);
   const cairo=fonts.split("\n").filter(l=>/Cairo/i.test(l));
   assert.ok(cairo.length&&cairo.every(l=>l.trim().split(/\s+/).at(-5)==="yes"),fonts);
  }
  results.push({type,n,paged,landscape,width,pages:evidence.pages,rows:evidence.rows.length,cloneStats:evidence.cloneStats,elapsedMs:Math.round(performance.now()-started),official:false});
 }finally{await p.close()}
}
try{
 for(const type of types)await probe(type,3,false,false,393);
 await probe("guardian",75,true,false,393);
 await probe("attendance",0,false,false,320);
 await probe("summary_compact",121,true,false,393);
 await probe("recitation_log",200,true,true,430);
 await probe("summary_compact",900,true,false,393,false);
 await probe("summary_compact",1694,true,false,393,false);
 fs.writeFileSync(path.join(out,"live-host-summary.json"),JSON.stringify(results,null,2));
 console.log("PASS live host: "+JSON.stringify(results));
}finally{await browser.close()}
