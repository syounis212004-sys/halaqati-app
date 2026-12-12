// Measured 2D reference adapter. Input semantic segments must already have been measured
// by the renderer. No arbitrary text slicing or assumption of glyph width.
import {paginate} from "./planner.mjs";
const safe=(x,min=0)=>Number.isSafeInteger(x)&&x>=min;
const paperDims={A4:[210000,297000],A3:[297000,420000],A5:[148000,210000],Letter:[215900,279400]};
export function planMeasured({paper,orientation,direction,documentModelHash,margins,headerHeightUm,footerHeightUm,fragments,tableHeaders={},groupNumber=1}){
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
