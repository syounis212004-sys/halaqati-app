// Isolated measured Chromium -> existing LayoutPlan -> diagnostic PDF.
// No production routes, no official export, no guardian authorization, no horizontal matrix support.
import fs from "node:fs";
import path from "node:path";
import {createHash} from "node:crypto";
import {createRequire} from "node:module";
import {execFileSync} from "node:child_process";
import assert from "node:assert/strict";
import {projectSynthetic} from "../layout/catalog-projection.mjs";
import {resolveSyntheticStyle,measurementIdentity} from "./premium-style-layout.mjs";
import {expectedFragments,bindCompleteVerticalPlan} from "./complete-vertical-plan.mjs";
const [golden,designRoot,out]=process.argv.slice(2);
const require=createRequire(path.resolve(process.env.PREMIUM_PLAYWRIGHT_PACKAGE));
const {chromium}=require("playwright");
const read=f=>fs.readFileSync(f);
const sha=b=>createHash("sha256").update(b).digest("hex");
const dir=path.join(designRoot,"system-v2");
const scriptNames=["style-config-schema.js","style-config.js","optional-order.js","components.js","document-model-adapter.js"];
const font=read(path.join(designRoot,"cairo.ttf")),pattern=read(path.join(designRoot,"premium/assets/pattern.png"));
assert.equal(sha(font),"667c987182391c91f4e57a2f455b1794fb5e3ee6ca4ef3383e86bb690fa9c964");
assert.equal(sha(pattern),"7cda6adb67d8c0e6a54e3d35a99ecfde6fcd2360cfa88dbb450e35009f09e368");
const schema=JSON.parse(read(path.join(dir,"handoff/style-config/style-config-v1.schema.json")));
const defaults=JSON.parse(read(path.join(dir,"handoff/style-config/style-config-v1.defaults.json")));
const data=(type,b)=>"data:"+type+";base64,"+b.toString("base64");
const tokens=read(path.join(dir,"tokens.css")).toString().replace("url('../cairo.ttf')","url('"+data("font/ttf",font)+"')");
const components=read(path.join(dir,"components.css")).toString().replaceAll("url('../premium/assets/pattern.png')","url('"+data("image/png",pattern)+"')").replaceAll("url('paper.svg')","none");
const css=`
*{box-sizing:border-box}html,body{margin:0;padding:0;background:white;print-color-adjust:exact;-webkit-print-color-adjust:exact}
#measure .rpt-document,.sheet .rpt-document{margin:0!important;padding:0!important;box-shadow:none!important;background:transparent!important;width:100%!important;position:relative;isolation:auto}
#measure .rpt-document:before,.sheet .rpt-document:before{display:none!important}
.fragment{display:flow-root;box-sizing:border-box;min-width:0;width:100%}
.fragment .rpt-table-wrap{overflow:visible!important;min-width:0!important;margin:0!important}
.fragment .rpt-table{min-width:0!important;width:100%;table-layout:fixed}
.fragment[data-part="row"] .rpt-table{border-radius:0}
.fragment[data-part="row"][data-stripe="yes"] .rpt-table tbody tr{background:var(--style-row);color:var(--style-row-ink)}
.fragment .rpt-table caption{overflow-wrap:anywhere}
.fragment .rpt-mast{display:grid;grid-template-columns:1fr;gap:2mm;min-height:0}
.fragment .rpt-mast__copy{position:static;grid-row:2;width:100%;max-width:100%;margin:0;overflow-wrap:anywhere}
.fragment .rpt-logo-text{position:static;grid-row:1;justify-self:start}
.fragment .rpt-footer{display:flex!important;margin:0!important;flex-wrap:wrap;min-width:0;overflow-wrap:anywhere}
.sheet{position:relative;break-after:page;page-break-after:always;overflow:visible;background:white}
.sheet:last-child{break-after:auto;page-break-after:auto}
.sheet .rpt-document{height:100%;background:transparent!important}
.placed{position:absolute;display:flow-root;box-sizing:border-box;overflow:visible}
.page-number{direction:ltr;unicode-bidi:isolate;display:block;text-align:center;font-size:10px}
.repeat-context{font-size:10px;line-height:1.35;border-bottom:1px solid var(--rpt-gold);padding:1mm 0 2mm;margin:0;overflow-wrap:anywhere}
.repeat-context .rpt-mast{min-height:0;display:flex;flex-direction:row;align-items:center;justify-content:space-between;gap:2mm;margin:0 0 1mm;padding:0 0 1mm;border-bottom:1px solid var(--rpt-line)}
.repeat-context .rpt-mast__copy{max-width:80%;width:auto;margin:0;text-align:start}
.repeat-context .rpt-mast__title{font-size:18px;line-height:1.3}
.repeat-context .rpt-mast__subtitle{font-size:9px;margin:0}
.repeat-context .rpt-logo-text{position:static;display:flex;flex-direction:row;font-size:10px;gap:1mm}
.repeat-context .rpt-logo-text svg{width:22px;height:22px}
.repeat-context .rpt-context{display:flex;gap:1mm 3mm;margin:1mm 0;padding:1mm 2mm;border-width:1px;font-size:10px}
.repeat-context .rpt-context__item{gap:1mm}
.repeat-context .rpt-warning{padding:1mm 2mm;margin:1mm 0;border-right-width:2px;font-size:10px}
.repeat-context .rpt-warning__title{font-weight:700}
.repeat-context .rpt-context dd{overflow-wrap:anywhere}
.fragment .rpt-context__item{min-width:0;flex-wrap:wrap}
.fragment .rpt-kpi{min-width:0;overflow-wrap:anywhere}
.fragment .rpt-kpis{grid-template-columns:repeat(auto-fit,minmax(26mm,1fr))}
.fragment .rpt-mast__copy{min-width:0}
/* Measurement host is removed before printing, not hidden during print-media measurement. */
`;
const browser=await chromium.launch({headless:true});
fs.mkdirSync(out,{recursive:true});
const env={designCommit:"a57dad372085454523a1f755c0026da2ac1bc03d",fontSha256:sha(font),patternSha256:sha(pattern),builtinLogoSha256:sha(read(path.join(dir,"components.js"))),rendererSha256:sha(JSON.stringify([browser.version(),sha(read(new URL(import.meta.url))),sha(tokens),sha(components),...scriptNames.map(f=>sha(read(path.join(dir,f))))]))};
const models=Object.fromEntries(Object.entries(JSON.parse(read(golden)).positiveSnapshots).map(([k,v])=>[k,projectSynthetic(v)]));
const results=[];
try{
 for(const test of [{name:"monthly-wide-ruled",family:"monthly",patch:{fontSize:"13",fontWeight:"600",margins:"wide",tableStyle:"ruled"}},{name:"analytic-default",family:"summary_analytic",patch:{}},{name:"monthly-economic",family:"monthly",patch:{economic:true,paper:"A5",orientation:"landscape",margins:"narrow",density:"compact"}}]){
  const model=models[test.family],style={...defaults,...test.patch},resolved=resolveSyntheticStyle(style,schema,env);
  const identity=measurementIdentity(model,resolved),expected=expectedFragments(model);
  const p=await browser.newPage({viewport:{width:1400,height:1000}});
  const errors=[];p.on("pageerror",e=>errors.push(e.message));await p.route("**/*",r=>{if(/^https?:/.test(r.request().url()))return r.abort();return r.continue()});
  await p.emulateMedia({media:"print"});
  await p.setContent('<html lang="ar" dir="rtl"><head><meta charset="utf-8"></head><body></body></html>');
  await p.addStyleTag({content:tokens+"\n"+components+"\n"+css});
  for(const f of scriptNames)await p.addScriptTag({content:read(path.join(dir,f)).toString()});
  const measurement=await p.evaluate(async({model,style,resolved,expected,identity})=>{
   const article=HalaqatiSyntheticDocumentAdapter.render(model,{syntheticOnly:true,style});
   const dims={A4:[210000,297000],A3:[297000,420000],A5:[148000,210000],Letter:[215900,279400]};
   let [width,height]=dims[style.paper];if(style.orientation==="landscape")[width,height]=[height,width];
   const available=width-resolved.margins.startUm-resolved.margins.endUm;
   const mm=x=>x/1000+"mm",um=x=>Math.ceil(x*25400/96)+100;
   const root=document.createElement("div");root.id="measure";root.style.width=mm(available);document.body.append(root);
   const shell=()=>{const x=article.cloneNode(false);x.style.width="100%";x.style.setProperty("--style-head",resolved.colors.header.background);x.style.setProperty("--style-head-ink",resolved.colors.header.foreground);x.style.setProperty("--style-row",resolved.colors.row.background);x.style.setProperty("--style-row-ink",resolved.colors.row.foreground);x.style.setProperty("--style-foot",resolved.colors.footer.background);x.style.setProperty("--style-foot-ink",resolved.colors.footer.foreground);x.style.setProperty("--rpt-heading",resolved.headingColor);return x};
   const meas=shell();root.append(meas);
   const wrap=(nodes)=>{const x=document.createElement("div");x.className="fragment";for(const n of nodes)x.append(n.cloneNode(true));return x};
   const bySection=id=>[...article.children].filter(x=>x.dataset.modelSectionId===id);
   const header=wrap([...article.children].filter(x=>!x.dataset.modelSectionId&&!x.matches(".rpt-footer")));header.classList.add("repeat-context");
   const footer=wrap([article.querySelector(".rpt-footer")]);const counter=document.createElement("span");counter.className="page-number";counter.textContent="9999 / 9999";footer.append(counter);
   const parts=new Map(),headers=new Map();
   function tablePart(source,row=null,stripe=false){const t=source.cloneNode(true);const table=t.querySelector("table");if(row){table.querySelector("thead")?.remove();table.querySelector("caption")?.remove();table.querySelector("tbody").replaceChildren(row.cloneNode(true));}else table.querySelector("tbody")?.remove();const f=wrap([t]);f.dataset.part=row?"row":"header";f.dataset.stripe=stripe&&style.tableStyle==="striped"?"yes":"no";return f}
   for(const e of expected){
    const nodes=bySection(e.sectionId);if(!nodes.length)throw Error("MISSING_SECTION:"+e.sectionId);
    if(e.role==="tableTitle"){
      const table=nodes.find(n=>n.classList.contains("rpt-table-wrap"));if(!table)throw Error("MISSING_TABLE");
      parts.set(e.id,wrap(nodes.filter(n=>n!==table)));headers.set(e.forTable,tablePart(table));
    }else if(e.rowId!==undefined){
      const table=nodes.find(n=>n.classList.contains("rpt-table-wrap"));const rows=[...table.querySelectorAll("tbody tr")],idx=rows.findIndex(r=>r.dataset.rowId===e.rowId);if(idx<0)throw Error("MISSING_ROW");
      parts.set(e.id,tablePart(table,rows[idx],idx%2===1));
    }else parts.set(e.id,wrap(nodes));
   }
   meas.append(header,footer,...parts.values(),...headers.values());
   await document.fonts.ready;await document.fonts.load(style.fontWeight+" "+style.fontSize+"px HalaqatiCairo","حلقاتي");await document.fonts.ready;
   if(!document.fonts.check(style.fontWeight+" "+style.fontSize+"px HalaqatiCairo","حلقاتي"))throw Error("FONT_NOT_READY");
   const heightOf=n=>{const h=n.getBoundingClientRect().height;if(h<=0||!Number.isFinite(h))throw Error("UNMEASURABLE_FRAGMENT");return um(h)};
   const result={...identity,headerHeightUm:heightOf(header),footerHeightUm:heightOf(footer),fragments:expected.map(e=>({...e,heightUm:heightOf(parts.get(e.id))})),tableHeaders:Object.fromEntries([...headers].map(([k,v])=>[k,heightOf(v)]))};
   window.__premiumProbe={root,shell,header,footer,parts,headers,width,height,style};
   return result;
  },{model,style,resolved,expected,identity});
  fs.writeFileSync(path.join(out,test.name+".measure.json"),JSON.stringify(measurement,null,2));
  console.log("MEASURE",test.name,JSON.stringify({header:measurement.headerHeightUm,footer:measurement.footerHeightUm,maxFragment:Math.max(...measurement.fragments.map(x=>x.heightUm)),paper:style.paper,orientation:style.orientation}));
  const bound=bindCompleteVerticalPlan(model,resolved,measurement),plan=bound.plan;
  const rendered=await p.evaluate(({plan,patternUrl})=>{
   const {root,shell,header,footer,parts,headers,width,height,style}=window.__premiumProbe;
   const mm=x=>x/1000+"mm",styleTag=document.createElement("style");styleTag.textContent="@page{size:"+mm(width)+" "+mm(height)+";margin:0;background:white;@bottom-left{content:none}@bottom-right{content:none}}";document.head.append(styleTag);
   root.remove();const checks=[],seen=[];
   for(const pg of plan.pages){
    const sheet=document.createElement("div");sheet.className="sheet";sheet.style.width=mm(width);sheet.style.height=mm(height-100);
    if(style.pattern&&!style.economic){const bg=document.createElement("div");bg.style.cssText="position:absolute;inset:0;pointer-events:none;opacity:.07;background-image:url("+patternUrl+");background-size:"+style.patternSize+"mm";sheet.append(bg)}
    const doc=shell();sheet.append(doc);document.body.append(sheet);
    for(const pl of pg.placements){
     const src=pl.kind==="header"?header:pl.kind==="footer"?footer:pl.kind==="tableHeader"?headers.get(pl.tableId):pl.kind==="fragment"?parts.get(pl.fragmentId):null;
     if(!src)throw Error("MISSING_PLACEMENT_SOURCE:"+pl.id);
     const box=document.createElement("div");box.className="placed";box.style.left=mm(pl.xUm);box.style.top=mm(pl.yUm);box.style.width=mm(pl.widthUm);box.style.height=mm(pl.heightUm);
     const copy=src.cloneNode(true);if(pl.kind==="footer")copy.querySelector(".page-number").textContent=pg.pageNumber+" / "+pg.pageCount;
     box.append(copy);doc.append(box);
     if(pl.kind==="fragment")seen.push(pl.fragmentId);
     const b=box.getBoundingClientRect(),c=copy.getBoundingClientRect();if(c.height>b.height+.5||copy.scrollWidth>box.clientWidth+2)checks.push({page:pg.pageNumber,id:pl.id,actual:c.height,expected:b.height});
    }
   }
   return {checks,seen,pages:document.querySelectorAll(".sheet").length};
  },{plan,patternUrl:data("image/png",pattern)});
  assert.deepEqual(rendered.checks,[],"actual DOM overflow");assert.deepEqual(rendered.seen,expected.map(x=>x.id));assert.equal(rendered.pages,plan.pages.length);
  assert.deepEqual(errors,[]);
  const pdf=path.join(out,test.name+".pdf");await p.pdf({path:pdf,preferCSSPageSize:true,printBackground:true});
  const info=execFileSync("pdfinfo",[pdf],{encoding:"utf8"}),fonts=execFileSync("pdffonts",[pdf],{encoding:"utf8"});
  assert.equal(Number(info.match(/^Pages:\s+(\d+)/m)?.[1]),plan.pages.length);
  const fontLines=fonts.split("\n").filter(l=>/Cairo/i.test(l));assert.ok(fontLines.length&&fontLines.every(l=>l.trim().split(/\s+/).at(-5)==="yes"),fonts);
  const text=execFileSync("pdftotext",["-layout",pdf,"-"],{encoding:"utf8"}),pages=text.split("\f").slice(0,plan.pages.length);
  for(const [i,t] of pages.entries()){assert.ok(t.trim());assert.match(t,new RegExp("\\b"+(i+1)+"\\s*/\\s*"+plan.pages.length+"\\b"),"footer mismatch");}
  fs.writeFileSync(path.join(out,test.name+".plan.json"),JSON.stringify(bound,null,2));fs.writeFileSync(path.join(out,test.name+".measure.json"),JSON.stringify(measurement,null,2));
  results.push({case:test.name,pages:plan.pages.length,fragments:expected.length,sha256:sha(read(pdf)),fontEmbedded:true,geometryChecked:true,official:false});
  await p.close();
 }
 fs.writeFileSync(path.join(out,"summary.json"),JSON.stringify({results,environment:env,official:false,limitations:"diagnostic vertical fragments, not full visual parity, not independent cell extraction, no horizontal grouping, Android or authorization"},null,2));
 console.log(JSON.stringify(results));
}finally{await browser.close()}
