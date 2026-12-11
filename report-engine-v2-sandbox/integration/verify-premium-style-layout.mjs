import assert from "node:assert/strict";
import fs from "node:fs";
import {projectSynthetic} from "../layout/catalog-projection.mjs";
import {resolveSyntheticStyle,measurementIdentity,bindMeasuredPlan,contrast} from "./premium-style-layout.mjs";
const [golden,styleDir]=process.argv.slice(2);
const schema=JSON.parse(fs.readFileSync(styleDir+"/style-config-v1.schema.json","utf8"));
const defaults=JSON.parse(fs.readFileSync(styleDir+"/style-config-v1.defaults.json","utf8"));
const models=Object.values(JSON.parse(fs.readFileSync(golden,"utf8")).positiveSnapshots).map(projectSynthetic);
const m=models.find(x=>x.reportType==="monthly");
const env={designCommit:"a57dad372085454523a1f755c0026da2ac1bc03d",fontSha256:"1".repeat(64),rendererSha256:"2".repeat(64),builtinLogoSha256:"3".repeat(64),patternSha256:"4".repeat(64)};
const style={...defaults,fontSize:"13",fontWeight:"600",margins:"wide",tableStyle:"ruled",header:"#777777"};
const r=resolveSyntheticStyle(style,schema,env);
assert.equal(r.fontSizeMilliPt,9750);
assert.ok(contrast(r.colors.header.background,r.colors.header.foreground)>=4.5);
assert.deepEqual(r.margins,{topUm:20000,bottomUm:20000,startUm:20000,endUm:20000});
assert.equal(r.resolvedStyleHash,resolveSyntheticStyle({...style},schema,env).resolvedStyleHash);
for(const patch of [{fontSize:"14"},{fontSizeUnit:"pt"},{unknown:true},{logo:"both"},{cover:true},{orders:[{kind:"section",family:"monthly",group:"g",keys:["a","b"]}]}])assert.throws(()=>resolveSyntheticStyle({...style,...patch},schema,env));
assert.throws(()=>resolveSyntheticStyle(style,schema,{...env,fontSha256:"bad"}),/UNPINNED/);
assert.throws(()=>measurementIdentity(models.find(x=>x.reportType==="guardian"),r),/GUARDIAN/);
const id=measurementIdentity(m,r);
const table=m.sections.find(x=>x.kind==="table"&&x.rows.length>0);
assert.ok(table);
const measurement={...id,headerHeightUm:20000,footerHeightUm:10000,tableHeaders:{[table.id]:10000},fragments:[
{id:"previous",sectionId:"context",heightUm:200000},
{id:"title",sectionId:table.id,heightUm:10000,role:"tableTitle",forTable:table.id},
{id:"row",sectionId:table.id,tableId:table.id,rowId:table.rows[0].id,heightUm:12000}
]};
const bound=bindMeasuredPlan(m,r,measurement);
assert.equal(bound.plan.pages.length,2);
assert.equal(bound.plan.pages[0].placements.some(p=>p.fragmentId==="title"||p.kind==="tableHeader"),false);
assert.deepEqual(bound.plan.pages[1].placements.filter(p=>p.kind!=="header"&&p.kind!=="footer").map(p=>p.kind),["fragment","tableHeader","fragment"]);
assert.equal(bound.official,false);assert.equal(bound.rendererVerified,false);
for(const patch of [{fontSize:"12"},{paper:"A3"},{orientation:"landscape"},{accent:"#000000"},{pattern:false}]){
 const other=resolveSyntheticStyle({...style,...patch},schema,env);
 assert.notEqual(other.resolvedStyleHash,r.resolvedStyleHash);
 assert.throws(()=>bindMeasuredPlan(m,other,measurement),/STALE_MEASUREMENT/);
}
const changed=resolveSyntheticStyle(style,schema,{...env,fontSha256:"5".repeat(64)});
assert.throws(()=>bindMeasuredPlan(m,changed,measurement),/STALE_MEASUREMENT/);
assert.throws(()=>bindMeasuredPlan({...m,title:"changed"},r,measurement),/STALE_MEASUREMENT/);
assert.throws(()=>bindMeasuredPlan(m,{...r,fontSizeMilliPt:1},measurement),/RESOLVED_STYLE_TAMPERED/);
assert.throws(()=>bindMeasuredPlan(m,r,{...measurement,fragments:measurement.fragments.filter(x=>x.id!=="title")}),/TABLE_TITLE_REQUIRED/);
assert.throws(()=>bindMeasuredPlan(m,r,{...measurement,fragments:measurement.fragments.slice(0,2)}),/ORPHAN_TITLE/);
assert.throws(()=>bindMeasuredPlan(m,r,{...measurement,fragments:measurement.fragments.map(x=>x.id==="row"?{...x,heightUm:300000}:x)}),/UNBREAKABLE_OVERSIZE/);
const long={...measurement,fragments:[...measurement.fragments.slice(0,2),...Array.from({length:121},(_,i)=>({id:"r"+i,rowId:"r"+i,sectionId:table.id,tableId:table.id,heightUm:12000}))]};
const multi=bindMeasuredPlan(m,r,long).plan;
assert.equal(multi.pages.flatMap(p=>p.placements).filter(x=>x.rowId).length,121);
assert.ok(multi.pages.filter(p=>p.placements.some(x=>x.rowId)).every(p=>p.placements.some(x=>x.kind==="tableHeader")));
console.log(JSON.stringify({status:"PASS",pinnedDesign:env.designCommit,styleHash:r.styleHash,resolvedStyleHash:r.resolvedStyleHash,orphanGeometryPages:2,syntheticLongRows:121,official:false,rendererVerified:false,limits:"simulated dimensions; actual DOM/PDF, full coverage, auth and Kotlin parity pending"},null,2));

if(process.argv[4]){
 const vectors=[defaults,style,{...defaults,economic:true,logo:"none",paper:"Letter",orientation:"landscape"},r,changed];
 const {canonicalizeJcs,sha256Hex}=await import("../node/contracts.mjs");
 fs.writeFileSync(process.argv[4],JSON.stringify(vectors.map(value=>({value,canonical:canonicalizeJcs(value),sha256:sha256Hex(canonicalizeJcs(value))}))));
}
