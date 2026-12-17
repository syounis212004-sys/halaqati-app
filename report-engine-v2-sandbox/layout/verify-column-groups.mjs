import assert from "node:assert/strict";
import {groupColumns} from "./column-groups.mjs";
const c=(id,widthUm,repeat=false)=>({id,widthUm,repeat});
const cols=[c("student",40000,true),...Array.from({length:31},(_,i)=>c("session"+i,20000)),c("total",20000,true)];
for(const budget of [100000,190000,277000]){
 const gs=groupColumns({availableWidthUm:budget,columns:cols});
 assert.deepEqual(gs.flatMap(g=>g.columnIds.filter(id=>id.startsWith("session"))),cols.filter(x=>!x.repeat).map(x=>x.id));
 gs.forEach((g,i)=>{assert.equal(g.groupNumber,i+1);assert.equal(g.groupCount,gs.length);assert.equal(g.columnIds[0],"student");assert.equal(g.columnIds.at(-1),"total");assert.ok(g.widthUm<=budget);assert.equal(g.widthUm,g.columnIds.reduce((a,id)=>a+cols.find(c=>c.id===id).widthUm,0));});
}
assert.equal(groupColumns({availableWidthUm:60,columns:[c("a",40,true),c("b",20,true)]}).length,1);
assert.equal(groupColumns({availableWidthUm:60,columns:[c("a",40),c("b",20)]}).length,1);
assert.throws(()=>groupColumns({availableWidthUm:60,columns:[c("a",40,true),c("b",21)]}),/COLUMN_OVERSIZE/);
assert.throws(()=>groupColumns({availableWidthUm:60,columns:[c("a",61,true)]}),/REPEATED_COLUMNS_OVERSIZE/);
assert.throws(()=>groupColumns({availableWidthUm:60,columns:[c("a",60,true),c("b",1)]}),/NO_VARIABLE_COLUMN_ROOM/);
assert.throws(()=>groupColumns({availableWidthUm:60,columns:[c("a",20),c("a",20)]}),/INVALID_COLUMN/);
assert.throws(()=>groupColumns({availableWidthUm:60,columns:[c("a",0)]}),/INVALID_COLUMN/);
console.log("PASS horizontal grouping: 31 sessions, 3 widths, repeated context, coverage, exact fit and rejection");
