import assert from "node:assert/strict";
import fs from "node:fs";
import {projectSynthetic,documentModelHash,CATALOG} from "./catalog-projection.mjs";
const b=JSON.parse(fs.readFileSync(process.argv[2],"utf8"));
const models={};
for(const [k,s] of Object.entries(b.positiveSnapshots)){
 const model=projectSynthetic(s);assert.equal(model.reportType,k);assert.equal(model.contentHash,s.contentHash);
 assert.equal(model.sections.at(-1).blankLines,true);assert.ok(model.provenance.watermarkText);
 assert.match(documentModelHash(model),/^[a-f0-9]{64}$/);
 assert.equal(documentModelHash(model),documentModelHash(JSON.parse(JSON.stringify(model))));
 models[k]=model;
}
assert.equal(Object.keys(CATALOG).length,19);assert.equal(Object.keys(models).length,19);
assert.ok(!JSON.stringify(models.guardian).includes('"rank"'));
fs.writeFileSync(process.argv[3],JSON.stringify(models,null,2));
console.log("PASS 19 synthetic catalog projections and document hashes");

const sections=Object.values(models).flatMap(m=>m.sections);
const charts=sections.filter(s=>s.kind==="chart");
assert.ok(charts.length>0);
for(const chart of charts){
 assert.ok(chart.fallbackTable.rows.length>0);
 assert.ok(chart.series.every(s=>s.values.length===chart.categories.length));
 for(const s of chart.series)for(const [i,v] of s.values.entries()){
  const r=chart.fallbackTable.rows.find(r=>r.cells.series.value===s.id&&r.cells.label.value===chart.categories[i]);
  if(r)assert.deepEqual(v,r.cells.value);
  else assert.equal(v.kind,"missing");
 }
}
assert.ok(sections.some(s=>s.kind==="table"&&s.rows.some(r=>Object.values(r.cells).some(c=>c.kind==="date"))));
assert.ok(sections.some(s=>s.kind==="identity"&&s.fields.some(f=>f.cell.kind==="datetime")&&s.fields.some(f=>f.cell.kind==="range")));
console.log("PASS specialized typed cells and chart/fallback parity");
