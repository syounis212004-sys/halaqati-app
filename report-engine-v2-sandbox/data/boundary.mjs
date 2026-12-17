// Isolated reference boundary. Only an independently trusted A12/server port may be injected.
// Not an implementation of authentication, RLS, encryption or a SQL transaction.
import {canonicalRequestKey,validateSnapshot} from "../node/contracts.mjs";
const denied=reason=>Object.freeze({kind:"denied",reason});
const freeze=x=>{if(x&&typeof x==="object"){Object.values(x).forEach(freeze);Object.freeze(x);}return x;};
const clone=x=>freeze(structuredClone(x));
const valid=(a,now)=>a&&typeof a.accountId==="string"&&a.accountId.trim().length>0&&
 typeof a.scopeDigest==="string"&&a.scopeDigest.trim().length>0&&typeof a.permissionEpoch==="string"&&a.permissionEpoch.trim().length>0&&
 typeof a.engineVersion==="string"&&a.engineVersion.trim().length>0&&
 a.allowed===true&&a.frozen===false&&a.revoked===false&&a.deviceProtected===true&&
 Number.isSafeInteger(a.expiresAtMs)&&a.expiresAtMs>now&&Array.isArray(a.requiredSources)&&
 a.requiredSources.length>0&&a.requiredSources.every(x=>typeof x==="string"&&x.length>0)&&
 new Set(a.requiredSources).size===a.requiredSources.length;
const same=(a,b)=>a.accountId===b.accountId&&a.scopeDigest===b.scopeDigest&&a.permissionEpoch===b.permissionEpoch&&a.engineVersion===b.engineVersion&&
 a.requiredSources.length===b.requiredSources.length&&a.requiredSources.every(k=>b.requiredSources.includes(k));
const identityMatches=(s,req,a)=>s.requestKey===canonicalRequestKey(req)&&s.scopeDigest===a.scopeDigest&&
 s.permissionEpoch===a.permissionEpoch&&s.reportType===req.reportType&&s.metricVersion===req.metricVersion&&s.rosterMode===req.rosterMode&&
 s.sortSpec.metricId===req.sortSpec.metricId&&s.sortSpec.direction===req.sortSpec.direction&&s.sortSpec.tiePolicy===req.sortSpec.tiePolicy&&
 s.period.from===req.period.from&&s.period.to===req.period.to&&s.period.timezone===req.period.timezone;
function complete(s,a){
 return validateSnapshot(s).valid&&s.consistency.state==="verified"&&
 !s.pendingLocalEdits&&s.sources.every(x=>x.complete&&!x.truncated&&["fresh","cached"].includes(x.state))&&
 a.requiredSources.every(k=>s.sources.some(x=>x.source===k&&x.required&&x.complete));
}
export class ReportDataBoundary {
 #sequence=0;
 constructor(port,clock=Date.now){this.port=port;this.clock=clock;}
 cancel(){this.#sequence++;}
 async prepare(request,{offline=false,expectedSession=null}={}){
  const seq=++this.#sequence;
  try{
   const req=clone(request);
   const expected=expectedSession===null?null:clone(expectedSession);
   const sessionMatches=a=>expected===null||(a.accountId===expected.accountId&&a.scopeDigest===expected.scopeDigest&&a.permissionEpoch===expected.permissionEpoch);
   const a=clone(await this.port.authorize(req,{offline}));
   if(seq!==this.#sequence)return denied("SUPERSEDED");
   if(!valid(a,this.clock())||!sessionMatches(a)||req.scopeDigest!==a.scopeDigest)return denied("AUTHORIZATION");
   if(offline){
    if(a.offlineAllowed!==true||a.privileged!==false)return denied("OFFLINE_POLICY");
    const entry=clone(await this.port.readEncryptedCache(Object.freeze({accountId:a.accountId,scopeDigest:a.scopeDigest,permissionEpoch:a.permissionEpoch,engineVersion:a.engineVersion,requestKey:canonicalRequestKey(req)})));
    if(seq!==this.#sequence)return denied("SUPERSEDED");
    const b=clone(await this.port.authorize(req,{offline:true}));
    if(seq!==this.#sequence)return denied("SUPERSEDED");
    if(!valid(b,this.clock())||!sessionMatches(b)||!same(a,b)||b.offlineAllowed!==true||b.privileged!==false)return denied("AUTHORIZATION_CHANGED");
    if(!entry||entry.accountId!==b.accountId||entry.engineVersion!==b.engineVersion||
       !Number.isSafeInteger(entry.savedAtMs)||entry.savedAtMs<0||entry.savedAtMs>this.clock()||
       !entry.snapshot||entry.snapshot.engineVersion!==b.engineVersion||
       !["fresh","cached"].includes(entry.snapshot.state)||!identityMatches(entry.snapshot,req,b)||!complete(entry.snapshot,b))
      return denied("CACHE_UNVERIFIED");
    // Preserve semantic hash while explicitly demoting operational freshness for downstream gates.
    const cached={...entry.snapshot,state:"cached",sources:entry.snapshot.sources.map(s=>({...s,state:"cached"}))};
    if(!validateSnapshot(cached).valid)return denied("CACHE_UNVERIFIED");
    return clone({kind:"draft",asOfMs:entry.savedAtMs,official:false,snapshot:cached,accessExpiresAtMs:Math.min(a.expiresAtMs,b.expiresAtMs)});
   }
   const response=clone(await this.port.readSingleStatement(req,a));
   if(seq!==this.#sequence)return denied("SUPERSEDED");
   const b=clone(await this.port.authorize(req,{offline:false}));
   if(seq!==this.#sequence)return denied("SUPERSEDED");
   if(!valid(b,this.clock())||!sessionMatches(b)||!same(a,b)||req.scopeDigest!==b.scopeDigest)return denied("AUTHORIZATION_CHANGED");
   const s=response?.snapshot;
   if(!s||response.proof!=="single_statement"||s.consistency.method!=="single_statement"||
     s.state!=="fresh"||s.engineVersion!==b.engineVersion||!identityMatches(s,req,b)||!complete(s,b)||
     s.sources.some(x=>x.state!=="fresh"))
     return Object.freeze({kind:"diagnostic",reason:"INCOMPLETE_OR_UNVERIFIED",official:false});
   return clone({kind:"fresh",snapshot:s,official:false,mayRequestOnlineApproval:true,accessExpiresAtMs:Math.min(a.expiresAtMs,b.expiresAtMs)});
  }catch{return denied("READ_OR_VALIDATION_FAILURE");}
 }
}
