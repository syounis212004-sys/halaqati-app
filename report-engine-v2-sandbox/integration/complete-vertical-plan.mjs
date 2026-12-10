// Complete vertical measurement inventory for synthetic P4 DocumentModel.
// Separate from the low-level geometry probe. Never authorizes an artifact.
import {bindMeasuredPlan} from "./premium-style-layout.mjs";
const need=(v,m)=>{if(!v)throw Error(m)};
function tableRows(t){return [...(t.summaryRows??[]),...t.rows]}
export function expectedFragments(model){
 const expected=[];
 for(const s of model.sections){
  if(s.kind==="table"&&tableRows(s).length){
   expected.push({id:s.id+":title",sectionId:s.id,role:"tableTitle",forTable:s.id});
   for(const r of tableRows(s))expected.push({id:s.id+":row:"+r.id,sectionId:s.id,tableId:s.id,rowId:r.id});
  }else{
   // Chart (including fallback table), empty table, identity, KPI, notice and signature
   // are indivisible in this first vertical adapter. Oversized block fails explicitly.
   expected.push({id:s.id+":block",sectionId:s.id});
  }
 }
 need(new Set(expected.map(x=>x.id)).size===expected.length,"AMBIGUOUS_FRAGMENT_ID");
 return expected;
}
export function bindCompleteVerticalPlan(model,resolved,measured){
 const expected=expectedFragments(model),actual=measured.fragments;
 need(Array.isArray(actual)&&actual.length===expected.length,"FRAGMENT_COVERAGE");
 const keys=["id","sectionId","role","forTable","tableId","rowId"];
 expected.forEach((e,i)=>{
  const a=actual[i];
  need(a&&keys.every(k=>a[k]===e[k]),"FRAGMENT_IDENTITY");
  need(Object.keys(a).every(k=>keys.includes(k)||k==="heightUm"),"UNEXPECTED_MEASUREMENT_FIELD");
  need(Number.isSafeInteger(a.heightUm)&&a.heightUm>0,"INVALID_FRAGMENT_HEIGHT");
 });
 const tables=new Set(expected.filter(x=>x.tableId).map(x=>x.tableId));
 need(measured.tableHeaders&&Object.keys(measured.tableHeaders).length===tables.size&&[...tables].every(k=>Number.isSafeInteger(measured.tableHeaders[k])&&measured.tableHeaders[k]>0),"TABLE_HEADER_COVERAGE");
 const bound=bindMeasuredPlan(model,resolved,measured);
 const placed=bound.plan.pages.flatMap(p=>p.placements.filter(x=>x.kind==="fragment"));
 need(placed.length===expected.length&&placed.every((p,i)=>p.fragmentId===expected[i].id&&p.sectionId===expected[i].sectionId&&(expected[i].rowId===undefined||p.rowId===expected[i].rowId)),"PLACEMENT_COVERAGE");
 return bound;
}
