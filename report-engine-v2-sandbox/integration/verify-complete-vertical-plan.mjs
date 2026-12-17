import assert from "node:assert/strict";
import fs from "node:fs";
import {projectSynthetic} from "../layout/catalog-projection.mjs";
import {resolveSyntheticStyle,measurementIdentity} from "./premium-style-layout.mjs";
import {expectedFragments,bindCompleteVerticalPlan} from "./complete-vertical-plan.mjs";
const [golden,styleDir]=process.argv.slice(2);
const schema=JSON.parse(fs.readFileSync(styleDir+"/style-config-v1.schema.json")),defaults=JSON.parse(fs.readFileSync(styleDir+"/style-config-v1.defaults.json"));
const env={designCommit:"a57dad372085454523a1f755c0026da2ac1bc03d",fontSha256:"1".repeat(64),rendererSha256:"2".repeat(64),builtinLogoSha256:"3".repeat(64),patternSha256:"4".repeat(64)};
const style=resolveSyntheticStyle(defaults,schema,env);
let rows=0,blocks=0,families=0;
for(const snapshot of Object.values(JSON.parse(fs.readFileSync(golden)).positiveSnapshots)){
 const m=projectSynthetic(snapshot);
 if(m.reportType==="guardian"){assert.throws(()=>measurementIdentity(m,style),/GUARDIAN/);continue;}
 const fragments=expectedFragments(m).map(x=>({...x,heightUm:12000})),tableHeaders=Object.fromEntries(fragments.filter(x=>x.tableId).map(x=>[x.tableId,9000]));
 const measure={...measurementIdentity(m,style),fragments,tableHeaders,headerHeightUm:30000,footerHeightUm:12000};
 const plan=bindCompleteVerticalPlan(m,style,measure);
 families++;rows+=fragments.filter(x=>x.rowId).length;blocks+=fragments.length;
 assert.equal(plan.official,false);
 assert.throws(()=>bindCompleteVerticalPlan(m,style,{...measure,fragments:fragments.slice(1)}),/FRAGMENT_COVERAGE/);
 if(fragments.length>1)assert.throws(()=>bindCompleteVerticalPlan(m,style,{...measure,fragments:[fragments[1],fragments[0],...fragments.slice(2)]}),/FRAGMENT_IDENTITY/);
 const idx=fragments.findIndex(f=>f.rowId);if(idx>=0){const f=structuredClone(fragments);f[idx].rowId="wrong";assert.throws(()=>bindCompleteVerticalPlan(m,style,{...measure,fragments:f}),/FRAGMENT_IDENTITY/);}
}
assert.equal(families,18);
console.log(JSON.stringify({status:"PASS",families,guardian:"blocked",rows,blocks,simulatedGeometry:true,official:false}));
