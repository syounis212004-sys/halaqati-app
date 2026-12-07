import assert from "node:assert/strict";
import {paginate} from "./planner.mjs";
const base={pageHeightUm:297000,topUm:20000,bottomUm:17000};
const cap=260000;
const f=(id,heightUm,extra={})=>({id,heightUm,...extra});
const ids=pages=>pages.flatMap(p=>p.placements.filter(x=>x.kind==="fragment").map(x=>x.id));
function check(pages, fragments){
  assert.deepEqual(ids(pages),fragments.map(f=>f.id));
  pages.forEach((p,i)=>{
    assert.equal(p.pageNumber,i+1);assert.equal(p.pageCount,pages.length);
    assert.ok(p.placements.some(x=>x.kind==="fragment"));
    assert.ok(p.usedUm<=cap);
    let y=base.topUm;
    for(const x of p.placements){assert.equal(x.yUm,y);y+=x.heightUm;}
    assert.equal(y,base.topUm+p.usedUm);
  });
}
for(const count of [1,3,44,121,200]){
  const fragments=Array.from({length:count},(_,i)=>f("row"+i,17000,{tableId:"students"}));
  const pages=paginate({...base,fragments,tableHeaders:{students:10000}});
  check(pages,fragments);for(const p of pages)assert.equal(p.placements[0].kind,"tableHeader");
}
const exact=[f("one",cap)];
check(paginate({...base,fragments:exact}),exact);
const grouped=[f("large",240000),f("title",12000,{keepWithNext:true}),f("body",18000)];
const gp=paginate({...base,fragments:grouped});check(gp,grouped);
assert.deepEqual(ids([gp[1]]),["title","body"]);
assert.throws(()=>paginate({...base,fragments:[f("big",cap+1)]}),/UNBREAKABLE_OVERSIZE/);
assert.throws(()=>paginate({...base,fragments:[f("row",cap,{tableId:"t"})],tableHeaders:{t:1}}),/UNBREAKABLE_OVERSIZE/);
assert.throws(()=>paginate({...base,fragments:[f("last",1,{keepWithNext:true})]}),/DANGLING/);
assert.throws(()=>paginate({...base,fragments:[]}),/EMPTY_CONTENT/);
assert.throws(()=>paginate({...base,fragments:[f("a",1),f("a",2)]}),/INVALID_FRAGMENT/);
assert.throws(()=>paginate({...base,fragments:[f("a",1,{tableId:"toString"})]}),/INVALID_TABLE_HEADER/);
console.log("PASS vertical pagination spike: 5 roster sizes, exact fit, keep group, oversize and invalid inputs");

await import("./verify-column-groups.mjs");
