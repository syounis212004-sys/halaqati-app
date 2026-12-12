import fs from "node:fs";
import assert from "node:assert/strict";
import {ReportDataBoundary} from "./boundary.mjs";
import {hashSnapshot} from "../node/contracts.mjs";
const b=JSON.parse(fs.readFileSync(process.argv[2],"utf8"));
const s=b.positiveSnapshots.recitation_matrix;
const req={reportType:s.reportType,scopeDigest:s.scopeDigest,period:s.period,rosterMode:s.rosterMode,sortSpec:s.sortSpec,metricVersion:s.metricVersion};
const now=10000;
const auth={accountId:"synthetic-A",scopeDigest:s.scopeDigest,permissionEpoch:s.permissionEpoch,allowed:true,frozen:false,revoked:false,deviceProtected:true,expiresAtMs:now+1000,requiredSources:s.sources.filter(x=>x.required).map(x=>x.source),engineVersion:s.engineVersion,offlineAllowed:true,privileged:false};
const fresh={...s,consistency:{state:"verified",method:"single_statement"}};
fresh.contentHash=hashSnapshot(fresh);
let cacheKey;let a=auth, read=0, cache=0, reply={proof:"single_statement",snapshot:fresh};
let entry={accountId:a.accountId,engineVersion:s.engineVersion,savedAtMs:now-10,snapshot:fresh};
const port={authorize:async()=>a,readSingleStatement:async()=>{read++;return reply;},readEncryptedCache:async key=>{cacheKey=key;cache++;return entry;}};
const engine=new ReportDataBoundary(port,()=>now);
assert.equal((await engine.prepare(req)).kind,"fresh");
assert.equal((await engine.prepare(req,{offline:true})).kind,"draft");
const draft=await engine.prepare(req,{offline:true});assert.equal(draft.official,false);assert.equal(draft.snapshot.state,"cached");assert.equal(draft.snapshot.contentHash,fresh.contentHash);assert.ok(draft.snapshot.sources.every(x=>x.state==="cached"));
a={...auth,frozen:true};let before=read;assert.equal((await engine.prepare(req)).kind,"denied");assert.equal(read,before);
a={...auth,expiresAtMs:now};before=cache;assert.equal((await engine.prepare(req,{offline:true})).kind,"denied");assert.equal(cache,before);
a={...auth,privileged:true};assert.equal((await engine.prepare(req,{offline:true})).reason,"OFFLINE_POLICY");
a=auth;entry={...entry,accountId:"synthetic-B"};assert.equal((await engine.prepare(req,{offline:true})).reason,"CACHE_UNVERIFIED");
entry={...entry,accountId:auth.accountId};reply={...reply,proof:"weak_timestamp"};assert.equal((await engine.prepare(req)).kind,"diagnostic");
reply={proof:"single_statement",snapshot:fresh};a={...auth,requiredSources:[...auth.requiredSources,"missing"]};assert.equal((await engine.prepare(req)).kind,"diagnostic");
a=auth;
const m=new ReportDataBoundary({...port,readSingleStatement:async()=>{a={...auth,permissionEpoch:"new"};return reply;}},()=>now);
assert.equal((await m.prepare(req)).reason,"AUTHORIZATION_CHANGED");
a=auth;let release;const pending=new Promise(r=>release=r);
const stale=new ReportDataBoundary({...port,readSingleStatement:async()=>pending},()=>now);
const task=stale.prepare(req);await Promise.resolve();stale.cancel();release(reply);assert.equal((await task).reason,"SUPERSEDED");
console.log("PASS P1 synthetic boundary: scope, required sources, consistency, lease, privilege, account isolation, revoke and cancellation");

a=auth;entry={...entry,accountId:auth.accountId};reply={proof:"single_statement",snapshot:fresh};
assert.equal((await engine.prepare(req,{offline:true})).kind,"draft");
assert.deepEqual(cacheKey,{accountId:auth.accountId,scopeDigest:auth.scopeDigest,permissionEpoch:auth.permissionEpoch,engineVersion:auth.engineVersion,requestKey:fresh.requestKey});
for(const patch of [{frozen:true},{revoked:true},{deviceProtected:false},{engineVersion:""}]){
 a={...auth,...patch};const count=cache;assert.equal((await engine.prepare(req,{offline:true})).kind,"denied");assert.equal(cache,count);
}
a=auth;entry={...entry,savedAtMs:now+1};assert.equal((await engine.prepare(req,{offline:true})).reason,"CACHE_UNVERIFIED");
entry={...entry,savedAtMs:now-1,engineVersion:"other"};assert.equal((await engine.prepare(req,{offline:true})).reason,"CACHE_UNVERIFIED");
for(const changes of [{rosterMode:"current_active"},{pendingLocalEdits:true},{sortSpec:{...fresh.sortSpec,direction:"asc"}}]){
 const bad={...fresh,...changes};bad.contentHash=hashSnapshot(bad);reply={proof:"single_statement",snapshot:bad};
 assert.equal((await engine.prepare(req)).kind,"diagnostic");
}
for(const change of [{complete:false},{truncated:true},{state:"failed"}]){
 const bad={...fresh,sources:fresh.sources.map((x,i)=>i?x:{...x,...change})};bad.contentHash=hashSnapshot(bad);reply={proof:"single_statement",snapshot:bad};
 assert.equal((await engine.prepare(req)).kind,"diagnostic");
}
const empty={...fresh,sources:fresh.sources.map((x,i)=>i?x:{...x,rowCount:0,knownEmpty:true})};empty.contentHash=hashSnapshot(empty);
reply={proof:"single_statement",snapshot:empty};assert.equal((await engine.prepare(req)).kind,"fresh");
console.log("PASS P1 review regression: full cache key, freeze/revoke, stale cache, roster, sort and source completeness");

a=auth;reply={proof:"single_statement",snapshot:fresh};
const expected={accountId:auth.accountId,scopeDigest:auth.scopeDigest,permissionEpoch:auth.permissionEpoch};
assert.equal((await engine.prepare(req,{expectedSession:expected})).accessExpiresAtMs,auth.expiresAtMs);
a={...auth,accountId:"B"};before=read;
assert.equal((await engine.prepare(req,{expectedSession:expected})).kind,"denied");assert.equal(read,before);
console.log("PASS P1 expected session binding blocks same-scope account mismatch");
