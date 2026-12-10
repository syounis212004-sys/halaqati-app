// Actual Chromium geometry + PDF probe; synthetic only. Reuses the P4/P5 planner.
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import {createHash} from "node:crypto";
import {execFileSync} from "node:child_process";
import {createServer} from "node:http";
import {chromium} from "playwright";
import {projectSynthetic} from "../layout/catalog-projection.mjs";
import {resolveSyntheticStyle,measurementIdentity,bindMeasuredPlan} from "./premium-style-layout.mjs";
const [golden,designDir,outDir]=process.argv.slice(2);
const root=path.resolve(designDir), sys=path.join(root,"system-v2");
const out=path.resolve(outDir);fs.mkdirSync(out,{recursive:true});
const read=f=>fs.readFileSync(path.join(sys,f));
const digest=b=>createHash("sha256").update(b).digest("hex");
const schema=JSON.parse(read("handoff/style-config/style-config-v1.schema.json")),defaults=JSON.parse(read("handoff/style-config/style-config-v1.defaults.json"));
const modules=["style-config-schema.js","style-config.js","components.js","document-model-adapter.js"];
const rendererFiles=[...modules,"tokens.css","components.css"];
const env={designCommit:"a57dad372085454523a1f755c0026da2ac1bc03d",fontSha256:digest(fs.readFileSync(path.join(root,"cairo.ttf"))),rendererSha256:digest(Buffer.from(JSON.stringify([...rendererFiles.map(name=>({name,sha256:digest(read(name))})),{name:"integration-probe",sha256:digest(fs.readFileSync(new URL(import.meta.url)))}]))),builtinLogoSha256:digest(read("components.js")),patternSha256:digest(fs.readFileSync(path.join(root,"premium/assets/pattern.png")))};
const bundle=JSON.parse(fs.readFileSync(golden,"utf8"));
const monthly=projectSynthetic(bundle.positiveSnapshots.monthly);
const analytic=projectSynthetic(bundle.positiveSnapshots.summary_analytic);
// A synthetic long model is a geometry stress fixture, not a P0 analytical claim.
const long=structuredClone(monthly);
const lt=long.sections.find(s=>s.kind==="table"&&s.rows.length);
lt.rows=Array.from({length:121},(_,i)=>({...structuredClone(lt.rows[i%lt.rows.length]),id:"stress-"+i}));
const cases=[{id:"monthly-wide",model:monthly,style:{...defaults,fontSize:"13",fontWeight:"600",margins:"wide",tableStyle:"ruled"}},
{id:"monthly-121",model:long,style:{...defaults,fontSize:"13",fontWeight:"600",margins:"wide",tableStyle:"ruled"}},
{id:"analytic",model:analytic,style:defaults}];
const server=createServer((req,res)=>{
 const name=new URL(req.url,"http://localhost").pathname;
 if(name==="/probe"){res.setHeader("Content-Type","text/html;charset=utf-8");res.end('<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8"><link rel="stylesheet" href="/system-v2/tokens.css"><link rel="stylesheet" href="/system-v2/components.css"></head><body></body></html>');return}
 const f=path.resolve(root,"."+name);
 if(!f.startsWith(root+path.sep)||!fs.existsSync(f)||!fs.statSync(f).isFile()){res.writeHead(404);res.end();return}
 const type={".css":"text/css",".js":"text/javascript",".ttf":"font/ttf",".png":"image/png"}[path.extname(f)]||"application/octet-stream";
 res.setHeader("Content-Type",type);res.end(fs.readFileSync(f));
});
await new Promise(r=>server.listen(0,"127.0.0.1",r));
const origin="http://127.0.0.1:"+server.address().port;
let browser;const results=[];
try{
 browser=await chromium.launch({headless:true});
 for(const c of cases){
  const p=await browser.newPage({viewport:{width:1400,height:1100}});
  await p.route("**/*",route=>route.request().url().startsWith(origin+"/")?route.continue():route.abort());
  await p.goto(origin+"/probe");await p.emulateMedia({media:"print"});
  for(const f of modules)await p.addScriptTag({url:origin+"/system-v2/"+f});
  const resolved=resolveSyntheticStyle(c.style,schema,env),identity=measurementIdentity(c.model,resolved);
  const measures=await p.evaluate(async({model,resolved})=>{
   const article=HalaqatiSyntheticDocumentAdapter.render(model,{syntheticOnly:true,style:resolved.style});
   const um=px=>Math.ceil(px*25400/96);
   const mm=v=>v/1000+"mm";
   const dims={A4:[210000,297000],A3:[297000,420000],A5:[148000,210000],Letter:[215900,279400]};
   const [w,h]=resolved.style.orientation==="portrait"?dims[resolved.style.paper]:dims[resolved.style.paper].slice().reverse();
   const m=resolved.margins,width=w-m.startUm-m.endUm;
   const css=document.createElement("style");
   css.textContent="@page{size:"+mm(w)+" "+mm(h)+";margin:0;@bottom-left{content:none}@bottom-right{content:none}}html,body{margin:0;padding:0;background:#fff}"+
    ".rpt-document.probe-root{width:"+mm(width)+"!important;max-width:none!important;margin:0!important;padding:0!important;box-shadow:none!important}"+
    ".probe-root:before{display:none!important}.probe-piece{display:flow-root;width:100%;margin:0;box-sizing:border-box}.probe-piece .rpt-table-wrap{overflow:visible!important}.probe-piece .rpt-table{min-width:0!important;width:100%;table-layout:fixed}"+
    ".probe-sheet{position:relative;width:"+mm(w)+";height:"+mm(h-100)+";break-after:page;box-sizing:border-box;print-color-adjust:exact;-webkit-print-color-adjust:exact}.probe-sheet:last-child{break-after:auto}"+
    ".probe-position{position:absolute;box-sizing:border-box}.probe-root[data-table-style=ruled] .rpt-table{border-collapse:collapse;border-radius:0;border:0}.probe-root[data-table-style=ruled] .rpt-table td,.probe-root[data-table-style=ruled] .rpt-table th{border:0;border-bottom:1px solid var(--rpt-line)}"+
    ".probe-piece .rpt-mast{position:static;display:grid;grid-template-columns:minmax(0,1fr);gap:3mm;width:100%;min-width:0;justify-items:center}.probe-piece .rpt-mast__copy{grid-row:2;max-width:100%;min-width:0;width:100%;overflow-wrap:anywhere}.probe-piece .rpt-logo-text{position:static;grid-row:1;justify-self:start;max-width:100%}.probe-piece .rpt-footer{display:flex!important;width:100%;min-width:0;flex-wrap:wrap;overflow-wrap:anywhere}.probe-piece .rpt-footer>*{min-width:0;max-width:100%}"+
    ".probe-marker{display:block;font:8px HalaqatiCairo,sans-serif;direction:ltr;text-align:left}.probe-table-part{margin:0!important}";
   document.head.append(css);
   article.classList.add("probe-root");
   for(const [name,key] of [["head","header"],["row","row"],["foot","footer"]]){
    article.style.setProperty("--style-"+name,resolved.colors[key].background);
    article.style.setProperty("--style-"+name+"-ink",resolved.colors[key].foreground);
   }
   document.body.append(article);
   const fonts=await Promise.all([document.fonts.load("400 13px HalaqatiCairo","القرآن"),document.fonts.load("600 13px HalaqatiCairo","القرآن")]);await document.fonts.ready;
   if(fonts.some(x=>!x.length||x.some(f=>f.status!=="loaded")))throw Error("FONT_NOT_LOADED");
   const inventory=()=>[...article.querySelectorAll(".rpt-table-wrap[data-section-id]")].map(t=>({tableId:t.dataset.sectionId,rows:[...t.querySelectorAll("tbody tr")].map(r=>({id:r.dataset.rowId,cells:[...r.cells].map(x=>({id:x.dataset.columnId,canonical:JSON.parse(x.dataset.canonicalCell)}))}))}));
   const expectedTables=model.sections.flatMap(s=>s.kind==="table"?[s]:s.kind==="chart"?[s.fallbackTable]:[]).map(t=>({tableId:t.id,rows:[...(t.summaryRows||[]),...t.rows].map(r=>({id:r.id,cells:t.columns.map(c=>({id:c.id,canonical:r.cells[c.id]}))}))}));
   if(JSON.stringify(inventory())!==JSON.stringify(expectedTables))throw Error("MODEL_TO_DOM_COVERAGE");
   const nodes=[...article.children], header=nodes.shift(), footer=nodes.pop();
   if(!header?.classList.contains("rpt-mast")||!footer?.classList.contains("rpt-footer"))throw Error("HEADER_FOOTER");
   // Split tables into independent measured pieces with identical fixed column widths.
   // Diagnostic markers are measured too. The final renderer uses exactly these nodes.
   const pieces=new Map(),fragments=[],tableHeaders={},headerNodes=new Map(),expected=[];
   const wrap=(...nodes)=>{const e=document.createElement("div");e.className="probe-piece";e.append(...nodes);return e};
   function measured(e){article.append(e);const rect=e.getBoundingClientRect();if(rect.width<=0||rect.height<=0||e.scrollWidth>e.clientWidth+1)throw Error("PIECE_OVERFLOW "+JSON.stringify({kind:[...e.children].map(n=>n.className),text:e.textContent.slice(0,80),width:rect.width,height:rect.height,scroll:e.scrollWidth,client:e.clientWidth,children:[...e.children].map(n=>({width:n.getBoundingClientRect().width,scroll:n.scrollWidth,client:n.clientWidth}))}));for(const x of e.querySelectorAll("td,th"))if(x.scrollWidth>x.clientWidth+1)throw Error("CELL_OVERFLOW");const height=um(rect.height)+100;e.remove();return height}
   function marker(id){const n=document.createElement("span");n.className="probe-marker";n.textContent=id;return n}
   let seq=0;
   function add(e,meta={}){const id="item-"+(++seq),token="PRB"+String(seq).padStart(5,"0");e.prepend(marker(token));pieces.set(id,e);expected.push(token);fragments.push({id,heightUm:measured(e),...meta});}
   function tablePart(source,rows,head){
    const outer=source.cloneNode(false);outer.classList.add("probe-table-part");
    const t=source.querySelector("table").cloneNode(false);
    const original=source.querySelector("table");
    const cols=original.querySelectorAll("thead tr:last-child th").length;
    if(!cols)throw Error("TABLE_COLUMNS");
    const group=document.createElement("colgroup");for(let i=0;i<cols;i++){const col=document.createElement("col");col.style.width=(100/cols)+"%";group.append(col)}t.append(group);
    if(head)t.append(original.tHead.cloneNode(true));
    if(rows.length){const b=document.createElement("tbody");for(const r of rows)b.append(r.cloneNode(true));t.append(b)}
    outer.append(t);return wrap(outer)
   }
   article.replaceChildren();
   const hnode=wrap(header),fnode=wrap(footer);
   const headerHeightUm=measured(hnode),footerHeightUm=measured(fnode)+4000;
   for(let i=0;i<nodes.length;i++){
    const node=nodes[i],next=nodes[i+1];
    if(node.classList.contains("rpt-section-title")&&next?.classList.contains("rpt-table-wrap")){
      const table=next,iid=table.dataset.sectionId; i++;
      const rows=[...table.querySelectorAll("tbody tr")];
      if(!iid||!rows.length)throw Error("UNSUPPORTED_EMPTY_TABLE");
      const caption=table.querySelector("caption"),title=wrap(node);
      if(caption){const cap=document.createElement("div");cap.textContent=caption.textContent;title.append(cap)}
      add(title,{role:"tableTitle",forTable:iid,sectionId:iid});
      const head=tablePart(table,[],true);headerNodes.set(iid,head);tableHeaders[iid]=measured(head);
      for(const row of rows)add(tablePart(table,[row],false),{sectionId:iid,tableId:iid,rowId:row.dataset.rowId});
    }else if(node.classList.contains("rpt-section-title")&&next&&node.dataset.modelSectionId===next.dataset.modelSectionId){
      add(wrap(node,next),{sectionId:node.dataset.modelSectionId});i++;
    }else add(wrap(node),node.dataset.modelSectionId?{sectionId:node.dataset.modelSectionId}:{});
   }
   window.__probe={article,header:hnode,footer:fnode,pieces,headerNodes,expected,expectedTables};
   return {headerHeightUm,footerHeightUm,fragments,tableHeaders,expected};
  },{model:c.model,resolved});
  const bound=bindMeasuredPlan(c.model,resolved,{...identity,headerHeightUm:measures.headerHeightUm,footerHeightUm:measures.footerHeightUm,fragments:measures.fragments,tableHeaders:measures.tableHeaders});
  const rendered=await p.evaluate(({plan,pattern,economic})=>{
   const z=window.__probe,mm=v=>v/1000+"mm",host=document.createElement("div");
   z.article.remove();document.body.append(host);
   const marks=[];
   for(const page of plan.pages){
    const sheet=z.article.cloneNode(false);sheet.classList.remove("probe-root");sheet.classList.add("probe-root","probe-sheet");sheet.style.setProperty("width",mm(plan.widthUm),"important");sheet.style.height=mm(plan.heightUm-100);
    sheet.style.setProperty("background",pattern&&!economic?"linear-gradient(#ffffffed,#ffffffed),url('/premium/assets/pattern.png') center/70mm #fff":"#fff","important");
    host.append(sheet);
    for(const q of page.placements){
     let source=q.kind==="header"?z.header:q.kind==="footer"?z.footer:q.kind==="tableHeader"?z.headerNodes.get(q.tableId):z.pieces.get(q.fragmentId);
     if(!source)throw Error("UNKNOWN_PLACEMENT");
     const pos=document.createElement("div");pos.className="probe-position";Object.assign(pos.style,{left:mm(q.xUm),top:mm(q.yUm),width:mm(q.widthUm)});
     pos.append(source.cloneNode(true));if(q.kind==="footer"){const count=document.createElement("div");count.className="probe-marker";count.textContent="PAGE "+page.pageNumber+" / "+page.pageCount;pos.append(count)}
     sheet.append(pos);
     if(pos.getBoundingClientRect().height>q.heightUm/25400*96+0.5)throw Error("SECOND_PASS_OVERFLOW "+q.id);
    }
    marks.push([...sheet.querySelectorAll(".probe-marker")].map(e=>e.textContent).filter(t=>/^PRB/.test(t)));
   }
   const actual=new Map();
   for(const t of host.querySelectorAll(".rpt-table-wrap[data-section-id]")){
     const id=t.dataset.sectionId;let rows=actual.get(id);if(!rows){rows=[];actual.set(id,rows)}
     for(const r of t.querySelectorAll("tbody tr"))rows.push({id:r.dataset.rowId,cells:[...r.cells].map(x=>({id:x.dataset.columnId,canonical:JSON.parse(x.dataset.canonicalCell)}))});
   }
   if(JSON.stringify([...actual].map(([tableId,rows])=>({tableId,rows})))!==JSON.stringify(z.expectedTables))throw Error("RENDERED_TABLE_COVERAGE");
   for(const page of plan.pages)for(const [i,q] of page.placements.entries())if(q.kind==="tableHeader"&&!page.placements.slice(i+1).some(r=>r.kind==="fragment"&&r.tableId===q.tableId))throw Error("ORPHAN_TABLE_HEADER");
   return marks;
  },{plan:bound.plan,pattern:c.style.pattern,economic:c.style.economic});
  assert.deepEqual(rendered.flat(),measures.expected);
  const pdf=path.join(out,c.id+".pdf");await p.pdf({path:pdf,preferCSSPageSize:true,printBackground:true});
  const run=(...args)=>execFileSync(args[0],args.slice(1),{encoding:"utf8"});
  assert.equal(Number(run("pdfinfo",pdf).match(/^Pages:\s+(\d+)/m)[1]),bound.plan.pages.length);
  for(let i=1;i<=rendered.length;i++){
   const t=run("pdftotext","-f",String(i),"-l",String(i),"-layout",pdf,"-");
   assert.deepEqual(t.match(/PRB\d{5}/g)||[],rendered[i-1]);
   assert.match(t,new RegExp("PAGE\\s+"+i+"\\s*/\\s*"+rendered.length));
  }
  assert.ok(run("pdffonts",pdf).split("\n").some(l=>/cairo/i.test(l)&&/\byes\s+yes\s+yes\b/.test(l)),"embedded Cairo");
  results.push({case:c.id,pages:rendered.length,fragments:measures.fragments.length,rows:measures.fragments.filter(x=>x.rowId).length,planHash:bound.planHash,pdfSha256:digest(fs.readFileSync(pdf)),official:false});
  fs.writeFileSync(path.join(out,c.id+".plan.json"),JSON.stringify(bound,null,2));
  await p.close();console.log("PASS actual Chromium PDF",c.id,rendered.length,"pages");
 }
 fs.writeFileSync(path.join(out,"verification.json"),JSON.stringify({environment:env,results,limitations:"synthetic marker coverage, not independent cell readback or Android; row-piece tables are diagnostic, not final visual layout; no official exports"},null,2));
}finally{if(browser)await browser.close();await new Promise(r=>server.close(r))}
