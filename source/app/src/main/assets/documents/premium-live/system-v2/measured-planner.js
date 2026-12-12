/* Derived without algorithm changes from pinned P4/P5 planner.mjs and measured-plan.mjs. */
(()=>{'use strict';
// Vertical pagination reference spike; all dimensions are integer micrometres.
// No renderer, font measurement, horizontal splitting or production integration.
function paginate({pageHeightUm, topUm, bottomUm, fragments, tableHeaders = {}}) {
  const valid = (x, min = 0) => Number.isSafeInteger(x) && x >= min;
  if (!valid(pageHeightUm,1) || !valid(topUm) || !valid(bottomUm) ||
      topUm >= pageHeightUm || bottomUm >= pageHeightUm - topUm)
    throw new Error("INVALID_PAGE_BUDGET");
  if (!Array.isArray(fragments) || !fragments.length) throw new Error("EMPTY_CONTENT");
  if (!tableHeaders || typeof tableHeaders !== "object" || Array.isArray(tableHeaders)) throw new Error("INVALID_TABLE_HEADER");
  const capacity = pageHeightUm - topUm - bottomUm;
  const seen = new Set();
  for (const f of fragments) {
    if (!f || typeof f.id !== "string" || !f.id || seen.has(f.id) || !valid(f.heightUm,1))
      throw new Error("INVALID_FRAGMENT");
    if (f.keepWithNext !== undefined && typeof f.keepWithNext !== "boolean")
      throw new Error("INVALID_KEEP_FLAG");
    if (f.keepWithPrevious !== undefined && typeof f.keepWithPrevious !== "boolean") throw new Error("INVALID_KEEP_FLAG");
    if (f === fragments[0] && f.keepWithPrevious) throw new Error("DANGLING_KEEP_WITH_PREVIOUS");
    if(f.continuationHeightUm!==undefined && !valid(f.continuationHeightUm,0)) throw Error("INVALID_CONTINUATION");
    seen.add(f.id);
    if (f.tableId !== undefined && (typeof f.tableId !== "string" || !f.tableId ||
        !Object.hasOwn(tableHeaders,f.tableId) || !valid(tableHeaders[f.tableId],1)))
      throw new Error("INVALID_TABLE_HEADER");
  }
  if (fragments.at(-1).keepWithNext) throw new Error("DANGLING_KEEP_WITH_NEXT");
  const pages = [];
  let page = {placements:[],usedUm:0}, previousTable;
  function placeGroup(group, startTable, startUsed, output) {
    let table = startTable, used = startUsed;
    const beginsPage = startUsed===0;
    for (const [index,f] of group.entries()) {
      if (f.tableId !== undefined && f.tableId !== table) {
        const heightUm = tableHeaders[f.tableId];
        if (heightUm > capacity - used) return null;
        output.push({kind:"tableHeader",tableId:f.tableId,yUm:topUm+used,heightUm});
        used += heightUm;
      }
      const marker=beginsPage&&index===0?(f.continuationHeightUm??0):0;
      if (marker > capacity-used || f.heightUm > capacity-used-marker) return null;
      output.push({kind:"fragment",id:f.id,yUm:topUm+used,heightUm:f.heightUm+marker,...(marker?{continuationHeightUm:marker}:{})});
      used += f.heightUm+marker;
      table = f.tableId;
    }
    return {used,table};
  }
  for (let i=0;i<fragments.length;) {
    const start=i;
    while (++i < fragments.length && (fragments[i-1].keepWithNext || fragments[i].keepWithPrevious)) { /* contiguous atomic group */ }
    const group=fragments.slice(start,i);
    let placements=[];
    let result=placeGroup(group,previousTable,page.usedUm,placements);
    if (!result) {
      if (page.placements.length) pages.push(page);
      page={placements:[],usedUm:0}; previousTable=undefined; placements=[];
      result=placeGroup(group,undefined,0,placements);
      if (!result) throw new Error("UNBREAKABLE_OVERSIZE:"+group[0].id);
    }
    page.placements.push(...placements); page.usedUm=result.used; previousTable=result.table;
  }
  if (page.placements.length) pages.push(page);
  return pages.map((p,i)=>({...p,pageNumber:i+1,pageCount:pages.length}));
}

// Measured 2D reference adapter. Input semantic segments must already have been measured
// by the renderer. No arbitrary text slicing or assumption of glyph width.

const safe=(x,min=0)=>Number.isSafeInteger(x)&&x>=min;
const paperDims={A4:[210000,297000],A3:[297000,420000],A5:[148000,210000],Letter:[215900,279400]};
function planMeasured({paper,orientation,direction,documentModelHash,margins,headerHeightUm,footerHeightUm,fragments,tableHeaders={},groupNumber=1}){
 if(!Object.hasOwn(paperDims,paper)||!["portrait","landscape"].includes(orientation)||
    !["rtl","ltr"].includes(direction)||!(/^[0-9a-f]{64}$/).test(documentModelHash)||
    !safe(headerHeightUm,1)||!safe(footerHeightUm,1)||!safe(groupNumber,1)||
    !margins||!["topUm","bottomUm","startUm","endUm"].every(k=>safe(margins[k])))throw Error("INVALID_LAYOUT");
 const [w,h]=orientation==="portrait"?paperDims[paper]:[...paperDims[paper]].reverse();
 const {topUm,bottomUm,startUm,endUm}=margins;
 if(startUm>=w||endUm>=w-startUm||topUm>=h||headerHeightUm>=h-topUm||
    bottomUm>=h-topUm-headerHeightUm||footerHeightUm>=h-topUm-headerHeightUm-bottomUm)throw Error("INVALID_LAYOUT_BUDGET");
 const x=direction==="rtl"?endUm:startUm,width=w-startUm-endUm;
 const expanded=[],meta=new Map(),ids=new Set();
 if(!Array.isArray(fragments)||!fragments.length)throw Error("EMPTY_CONTENT");
 for(const f of fragments){
   if(!f||typeof f.id!=="string"||!f.id||ids.has(f.id))throw Error("INVALID_FRAGMENT");
   ids.add(f.id);
   const parts=f.segments??[{heightUm:f.heightUm}];
   if(!Array.isArray(parts)||!parts.length)throw Error("INVALID_SEGMENTS");
   for(const [i,p] of parts.entries()){
     if(!p||!safe(p.heightUm,1)||i>0&&!safe(p.continuationHeightUm,1))throw Error("INVALID_SEGMENT");
     const id="fragment:"+expanded.length;
     const marker=i>0?p.continuationHeightUm:0;
     if(!Number.isSafeInteger(p.heightUm+marker))throw Error("INVALID_SEGMENT");
     expanded.push({id,heightUm:p.heightUm,continuationHeightUm:marker,...(f.tableId!==undefined?{tableId:f.tableId}:{}),
       keepWithNext:i===parts.length-1&&f.keepWithNext===true,keepWithPrevious:i===0&&f.keepWithPrevious===true});
     meta.set(id,{f,i,marker,height:p.heightUm});
   }
 }
 const pages=paginate({pageHeightUm:h,topUm:topUm+headerHeightUm,bottomUm:bottomUm+footerHeightUm,fragments:expanded,tableHeaders});
 const box=(kind,id,yUm,heightUm,extra={})=>({kind,id,xUm:x,yUm,widthUm:width,heightUm,...extra});
 return {version:"0.1",documentModelHash,paper,orientation,direction,widthUm:w,heightUm:h,margins,
 pages:pages.map((p,i)=>{
   const placements=[box("header","header:"+i,topUm,headerHeightUm)];
   for(const [j,slot] of p.placements.entries()){
     if(slot.kind==="tableHeader"){placements.push(box("tableHeader","th:"+i+":"+j,slot.yUm,slot.heightUm,{tableId:slot.tableId}));continue;}
     const {f,height}=meta.get(slot.id);
     const marker=slot.continuationHeightUm??0;
     const refs={...(f.sectionId?{sectionId:f.sectionId}:{}),...(f.rowId?{rowId:f.rowId}:{}),...(f.tableId?{tableId:f.tableId}:{}),fragmentId:f.id};
     if(marker)placements.push(box("continuation",slot.id+":continuation",slot.yUm,marker,refs));
     placements.push(box("fragment",slot.id,slot.yUm+marker,height,refs));
   }
   placements.push(box("footer","footer:"+i,h-bottomUm-footerHeightUm,footerHeightUm));
   return {pageNumber:i+1,pageCount:pages.length,groupNumber,placements};
 })};
}

window.HalaqatiMeasuredPlanner=Object.freeze({planMeasured});})();
