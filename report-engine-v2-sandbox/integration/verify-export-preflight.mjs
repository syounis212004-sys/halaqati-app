import assert from "node:assert/strict";
import fs from "node:fs";
import {projectSynthetic} from "../layout/catalog-projection.mjs";
import {inventoryDocument,planSyntheticExport} from "./export-preflight.mjs";
const bundle=JSON.parse(fs.readFileSync(process.argv[2],"utf8"));
const models=Object.values(bundle.positiveSnapshots).map(projectSynthetic);
assert.equal(models.length,19);
let tables=0,charts=0;
for(const m of models){
 const inv=inventoryDocument(m);
 assert.equal(inv.sections.length,m.sections.length);
 assert.match(inv.documentModelHash,/^[0-9a-f]{64}$/);
 tables+=inv.sections.filter(s=>s.kind==="table").length;
 charts+=inv.sections.filter(s=>s.kind==="chart").length;
 for(const format of ["csv","xlsx","docx","text","html_print_bundle","pdf"]){
  const p=planSyntheticExport(m,format);
  assert.equal(p.allowed,false);assert.equal(p.official,false);
  assert.ok(p.blockers.includes("TYPED_ADAPTER_AND_ARTIFACT_READBACK_REQUIRED"));
  if(format==="csv")assert.ok(p.blockers.includes("P6_FULL_DOCUMENT_SECTION_LOSS"));
  if(format==="xlsx")assert.ok(p.blockers.includes("P6_WHOLE_DOCUMENT_METADATA_NOT_VERIFIED"));
  if(format==="pdf")assert.ok(p.blockers.includes("UNSUPPORTED_FORMAT"));
 }
}
const base=models.find(m=>m.sections.some(s=>s.kind==="table"&&s.rows.length));
assert.ok(base);
const mut=(fn)=>{const m=structuredClone(base);fn(m,m.sections.find(s=>s.kind==="table"&&s.rows.length));return m};
assert.throws(()=>inventoryDocument(mut((m,t)=>{t.rows.push(structuredClone(t.rows[0]))})),/DUPLICATE_ROW/);
assert.throws(()=>inventoryDocument(mut((m,t)=>{delete t.rows[0].cells[t.columns[0].id]})),/CELL_COVERAGE_MISMATCH/);
assert.throws(()=>inventoryDocument(mut((m,t)=>{t.rows[0].cells.unexpected={kind:"text",value:"unexpected"}})),/CELL_COVERAGE_MISMATCH/);
assert.throws(()=>inventoryDocument(mut(m=>m.sections.push(structuredClone(m.sections[0])))),/DUPLICATE_SECTION/);
const bad=mut(m=>{m.provenance.snapshotState="cached"});
assert.ok(planSyntheticExport(bad,"docx").blockers.includes("NON_FRESH_OR_UNVERIFIED"));
const chartModel=models.find(m=>m.sections.some(s=>s.kind==="chart"));
if(chartModel){const m=structuredClone(chartModel);m.sections.find(s=>s.kind==="chart").series[0].values.push({kind:"integer",value:1});assert.throws(()=>inventoryDocument(m),/CHART_POINT_COVERAGE/);}
console.log(JSON.stringify({status:"PASS",families:models.length,tables,charts,formatPreflightChecks:models.length*6,officialExportEnabled:false},null,2));
