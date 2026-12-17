// Synthetic compatibility preflight for pinned P4/P5 DocumentModel 0.1 and P6 091cfc52.
// This plans coverage; it never grants authorization or calls an exporter.
import {canonicalizeJcs,sha256Hex} from "../node/contracts.mjs";
const kinds=new Set(["identity","notice","kpis","table","chart","signature"]);
const fail=code=>{throw Error(code)};
function unique(ids,code){if(ids.some(x=>typeof x!=="string"||!x.trim())||new Set(ids).size!==ids.length)fail(code);}
function inventoryTable(t){
 if(!Array.isArray(t.columns)||!t.columns.length||!Array.isArray(t.rows))fail("INVALID_TABLE");
 const columns=t.columns.map(c=>c.id);
 unique(columns,"DUPLICATE_COLUMN");
 const all=[...t.rows,...(t.summaryRows??[])];
 unique(all.map(r=>r.id),"DUPLICATE_ROW");
 for(const r of all){
  if(!r.cells||Object.keys(r.cells).length!==columns.length||columns.some(k=>!Object.hasOwn(r.cells,k)))fail("CELL_COVERAGE_MISMATCH");
 }
 return {id:t.id,columns,rows:t.rows.map(r=>r.id),summaryRows:(t.summaryRows??[]).map(r=>r.id)};
}
export function inventoryDocument(model){
 if(model?.version!=="0.1"||!Array.isArray(model.sections)||!model.sections.length)fail("INVALID_DOCUMENT");
 unique(model.sections.map(s=>s.id),"DUPLICATE_SECTION");
 const inventory=model.sections.map(s=>{
  if(!kinds.has(s.kind))fail("UNSUPPORTED_SECTION");
  if(s.kind==="table")return {kind:s.kind,...inventoryTable(s)};
  if(s.kind==="chart"){
   if(!Array.isArray(s.categories)||!Array.isArray(s.series)||s.series.length<1||s.series.length>6)fail("INVALID_CHART");
   unique(s.series.map(x=>x.id),"DUPLICATE_SERIES");
   if(s.series.some(x=>!Array.isArray(x.values)||x.values.length!==s.categories.length))fail("CHART_POINT_COVERAGE");
   return {id:s.id,kind:s.kind,chartType:s.chartType,series:s.series.map(x=>({id:x.id,points:x.values.length})),categories:s.categories.length,fallback:inventoryTable(s.fallbackTable)};
  }
  if(s.kind==="signature"&&(s.decorativeOnly!==true||s.blankLines!==true))fail("UNSAFE_SIGNATURE");
  if(s.kind==="kpis"){unique(s.items.map(x=>x.id),"DUPLICATE_KPI");return {id:s.id,kind:s.kind,items:s.items.map(x=>x.id)};}
  return {id:s.id,kind:s.kind};
 });
 return {reportType:model.reportType,contentHash:model.contentHash,documentModelHash:sha256Hex(canonicalizeJcs(model)),sections:inventory};
}
export function planSyntheticExport(model,format){
 const inventory=inventoryDocument(model);
 // Full-document integration must not imply completeness from primary-row counts.
 // P6 091cfc52 writes additional XLSX worksheets. CSV is primary-table-only.
 // All formats still require independent artifact and whole-document metadata coverage.
 const blockers=["TYPED_ADAPTER_AND_ARTIFACT_READBACK_REQUIRED"];
 if(format==="csv")blockers.push("P6_FULL_DOCUMENT_SECTION_LOSS");
 if(format==="xlsx")blockers.push("P6_WHOLE_DOCUMENT_METADATA_NOT_VERIFIED");
 if(!["csv","xlsx","docx","text","html_print_bundle"].includes(format))blockers.push("UNSUPPORTED_FORMAT");
 if(model.provenance?.snapshotState!=="fresh"||model.provenance?.consistencyState!=="verified"||model.provenance?.pendingLocalEdits!==false)blockers.push("NON_FRESH_OR_UNVERIFIED");
 return {format,inventory,allowed:false,official:false,blockers};
}
