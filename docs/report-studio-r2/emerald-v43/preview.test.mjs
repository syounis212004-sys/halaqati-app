import assert from 'node:assert/strict';
import {runtime as r} from './preview.mjs';
const f=r.fixture();
assert.equal(Object.keys(r.legacy).length,19);
assert.equal(Object.keys(r.titles).length,7);
assert.equal(r.active(f).length,17);
assert.deepEqual(r.chunks(Array(27),7).map(a=>a.length),[7,7,7,6]);
assert.equal(r.range([{start:{surah:'الإسراء',ayah:1},end:{surah:'الإسراء',ayah:50}},{start:{surah:'طه',ayah:1},end:{surah:'طه',ayah:20}}]),'الإسراء 1–طه 20');
assert.equal(r.range([]),'—');
for(const family of Object.keys(r.titles)){
 for(const orientation of ['portrait','landscape']){
  const h=r.buildReport(f,family,{orientation,studentId:'demo-0'});
  assert.ok(h.includes('ملخص ختامي'),family);
  assert.ok(h.includes('حلقاتي'),family);
  assert.ok(!h.includes('طالب تجريبي 18'),family);
  assert.ok(!h.includes('undefined%'),family);
 }
}
const general=r.buildReport(f,'student',{studentId:'demo-0'});
assert.ok(general.includes('لا توجد جلسة'));
assert.ok(general.includes('calday absent'));
assert.ok(!general.includes('calday day2'));
const tathbit=r.buildReport(f,'student',{studentId:'demo-15'});
assert.ok(tathbit.includes('calday day2'));
assert.ok(!tathbit.includes('calday day0'));
assert.ok(!tathbit.includes('calday day1'));
assert.throws(()=>r.buildReport(f,'student',{studentId:'demo-17'}));
const empty={...f,attendance:[],recitations:[]};
assert.ok(!r.buildReport(empty,'comprehensive').includes('undefined%'));
console.log('PASS — synthetic family/roster/window/range/calendar checks');
