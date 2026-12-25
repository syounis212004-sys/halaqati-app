import assert from "node:assert/strict";
import {planMeasured} from "./measured-plan.mjs";
const base={paper:"A4",orientation:"portrait",direction:"rtl",documentModelHash:"0".repeat(64),
 margins:{topUm:10000,bottomUm:12000,startUm:13000,endUm:17000},headerHeightUm:18000,footerHeightUm:8000,
 fragments:[{id:"long",sectionId:"table",rowId:"row1",tableId:"table",segments:[{heightUm:170000},{heightUm:120000,continuationHeightUm:6000},{heightUm:80000,continuationHeightUm:6000}]}],tableHeaders:{table:8000}};
const p=planMeasured(base);assert.equal(p.pages.length,2);
assert.equal(p.pages.flatMap(x=>x.placements).filter(x=>x.kind==="fragment").length,3);
assert.equal(p.pages.flatMap(x=>x.placements).filter(x=>x.kind==="continuation").length,1);
for(const page of p.pages){
 let y=0;
 for(const q of page.placements){
  assert.equal(q.xUm,17000);assert.ok(q.xUm+q.widthUm<=210000-13000);assert.ok(q.yUm>=y);y=q.yUm+q.heightUm;assert.ok(y<=297000-12000);
 }
 assert.equal(page.placements[0].kind,"header");assert.equal(page.placements.at(-1).kind,"footer");
}
assert.equal(planMeasured({...base,direction:"ltr"}).pages[0].placements[0].xUm,13000);
assert.throws(()=>planMeasured({...base,fragments:[{id:"x",segments:[{heightUm:10000},{heightUm:10000}]}]}),/INVALID_SEGMENT/);
assert.throws(()=>planMeasured({...base,fragments:[{id:"x",heightUm:300000}]}),/UNBREAKABLE_OVERSIZE/);
console.log("PASS measured 2D layout: mirrored margins, semantic segments, continuation and page bounds");

const samePage=planMeasured({...base,fragments:[{id:"split",segments:[{heightUm:10000},{heightUm:10000,continuationHeightUm:6000}]}]});
assert.equal(samePage.pages.length,1);assert.equal(samePage.pages[0].placements.filter(x=>x.kind==="continuation").length,0);

import {planMatrix} from "./matrix-plan.mjs";
import fs from "node:fs";
const matrix=planMatrix({layout:base,columns:[{id:"student",widthUm:40000,repeat:true},...Array.from({length:31},(_,i)=>({id:"s"+i,widthUm:18000})),{id:"total",widthUm:20000,repeat:true}],measureGroup:()=>({fragments:Array.from({length:121},(_,i)=>({id:"row"+i,rowId:"r"+i,tableId:"table",heightUm:12000})),tableHeaders:{table:8000}})});
const groups=new Set(matrix.pages.map(x=>x.groupNumber));assert.ok(groups.size>1);
for(const g of groups){
 const pp=matrix.pages.filter(x=>x.groupNumber===g);assert.ok(pp.length>1);
 const rows=pp.flatMap(x=>x.placements.filter(q=>q.kind==="fragment"));assert.equal(rows.length,121);
 assert.ok(rows.every(q=>q.columnIds.includes("student")&&q.columnIds.includes("total")));
}
assert.ok(matrix.pages.every((p,i)=>p.pageNumber===i+1&&p.pageCount===matrix.pages.length&&p.groupCount===groups.size));
fs.mkdirSync("out/layout-models",{recursive:true});fs.writeFileSync("out/layout-models/measured-plans.json",JSON.stringify([p,samePage,matrix]));
console.log("PASS combined 121-row 31-session matrix pagination");
