import assert from "node:assert/strict";
import fs from "node:fs";
import {DraftArchiveSpike} from "./archive.mjs";
const s=JSON.parse(fs.readFileSync(process.argv[2],"utf8")).positiveSnapshots.recitation_matrix;
let auth={online:true,allowed:true,frozen:false,revoked:false,deviceProtected:true,accountId:"A",scopeDigest:s.scopeDigest,permissionEpoch:s.permissionEpoch,expiresAtMs:110};
const a=new DraftArchiveSpike(()=>auth,()=>100);
const bytes=new Uint8Array([1,2,3]);
const input={snapshot:s,accountId:"A",artifacts:[{format:"pdf",mime:"application/pdf",bytes}]};
const first=a.create({},input);assert.ok(first);bytes[0]=9;
let r=a.read({},first.id,"pdf");assert.deepEqual([...r.bytes],[1,2,3]);r.bytes[0]=4;r.meta.status="approved";
r=a.read({},first.id,"pdf");assert.equal(r.meta.status,"draft");assert.deepEqual([...r.bytes],[1,2,3]);
const rev=a.create({}, {...input,revisionOf:first.id});assert.ok(rev);assert.notEqual(rev.id,first.id);
assert.equal(a.create({}, {...input,revisionOf:"unknown"}),null);
assert.equal(a.create({}, {...input,artifacts:[{format:"pdf",mime:"text/plain",bytes}]}),null);
assert.equal(a.create({}, {...input,artifacts:[...input.artifacts,...input.artifacts]}),null);
const orig=auth;auth={...orig,accountId:"B"};assert.equal(a.read({},first.id,"pdf"),null);assert.equal(a.create({},input),null);
auth={...orig,permissionEpoch:"new"};assert.equal(a.read({},first.id,"pdf"),null);
auth={...orig,online:false};assert.equal(a.read({},first.id,"pdf"),null);
auth={...orig,expiresAtMs:100};assert.equal(a.read({},first.id,"pdf"),null);
auth={...orig,revoked:true};assert.equal(a.read({},first.id,"pdf"),null);
assert.ok(a.auditForTest().every(e=>Object.keys(e).every(k=>["action","id","result","atMs"].includes(k))));
console.log("PASS P7 synthetic draft archive: immutable copies, revision, hash, cross-account, revoke, lease and offline denial");

auth=orig;r=a.read({},first.id,"pdf");
const hashes=[r.meta.snapshotHash,r.manifest[0].hash,r.envelopeHash];
assert.ok(hashes.every(h=>/^[a-f0-9]{64}$/.test(h)));assert.equal(new Set(hashes).size,3);
for(const patch of [{frozen:true},{deviceProtected:false},{scopeDigest:"other"},{accountId:""}]){
 auth={...orig,...patch};assert.equal(a.read({},first.id,"pdf"),null);
}
auth={...orig,accountId:" "};assert.equal(a.create({}, {...input,accountId:" "}),null);
auth=orig;
const other={...s,scopeDigest:"a".repeat(64)};auth={...orig,scopeDigest:other.scopeDigest};
assert.equal(a.create({}, {...input,snapshot:other,revisionOf:first.id}),null);
console.log("PASS P7 review regression: hash separation, frozen/device/scope denial and blank identity");
