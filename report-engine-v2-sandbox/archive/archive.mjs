// Synthetic-only immutable local draft archive reference. No disk, upload or official signing.
import {createHash,randomUUID} from "node:crypto";
import {canonicalizeJcs,sha256Hex,validateSnapshot} from "../node/contracts.mjs";
const digest=b=>createHash("sha256").update(b).digest("hex");
const copy=x=>structuredClone(x);
const freeze=x=>{if(x&&typeof x==="object"){Object.values(x).forEach(freeze);Object.freeze(x);}return x;};
const nonblank=x=>typeof x==="string"&&x.trim().length>0;
const MIME=Object.freeze({pdf:"application/pdf",xlsx:"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",docx:"application/vnd.openxmlformats-officedocument.wordprocessingml.document",csv:"text/csv",text:"text/plain",png:"image/png"});
const maxBytes=32*1024*1024;
export class DraftArchiveSpike{
 #records=new Map();#audit=[];
 constructor(authorize,clock=Date.now){this.authorize=authorize;this.clock=clock;}
 #event(action,id,result){this.#audit.push({action,id,result,atMs:this.clock()});}
 #check(context,meta){
  if(![meta.accountId,meta.scopeDigest,meta.permissionEpoch].every(nonblank))return false;
  const p=this.authorize(context,copy(meta));
  return p?.online===true&&p.allowed===true&&p.frozen===false&&p.revoked===false&&
   p.deviceProtected===true&&p.accountId===meta.accountId&&p.scopeDigest===meta.scopeDigest&&
   p.permissionEpoch===meta.permissionEpoch&&Number.isSafeInteger(p.expiresAtMs)&&p.expiresAtMs>this.clock();
 }
 create(context,{snapshot,accountId,artifacts,revisionOf=null}){
  const id=randomUUID();
  try{
   const s=copy(snapshot);
   if(s.state!=="fresh"||s.consistency.state!=="verified"||s.pendingLocalEdits||
     !validateSnapshot(s).valid||s.sources.some(x=>!x.complete||x.truncated||x.state!=="fresh"))throw Error("INVALID_SNAPSHOT");
   const meta={id,accountId,scopeDigest:s.scopeDigest,permissionEpoch:s.permissionEpoch,requestKey:s.requestKey,
     snapshotHash:s.contentHash,metricVersion:s.metricVersion,revisionOf,status:"draft",createdAtMs:this.clock()};
   if(!this.#check(context,meta))throw Error("DENIED");
   if(revisionOf!==null){
    const parent=this.#records.get(revisionOf);
    if(!parent||parent.meta.accountId!==accountId||parent.meta.scopeDigest!==s.scopeDigest||
      parent.meta.requestKey!==s.requestKey||!this.#check(context,parent.meta))throw Error("INVALID_REVISION");
   }
   if(!Array.isArray(artifacts)||!artifacts.length)throw Error("NO_ARTIFACTS");
   let total=0;const formats=new Set();
   const files=artifacts.map(a=>{
    if(!Object.hasOwn(MIME,a.format)||formats.has(a.format)||a.mime!==MIME[a.format]||
       !(a.bytes instanceof Uint8Array)||!a.bytes.length||a.bytes.length>maxBytes-total)throw Error("INVALID_ARTIFACT");
    formats.add(a.format);total+=a.bytes.length;
    const bytes=Buffer.from(a.bytes);return {format:a.format,mime:a.mime,bytes,hash:digest(bytes)};
   });
   const manifest=files.map(f=>({format:f.format,mime:f.mime,hash:f.hash,byteCount:f.bytes.length})).sort((a,b)=>a.format<b.format?-1:a.format>b.format?1:0);
   const envelopeHash=sha256Hex(canonicalizeJcs({meta,manifest}));
   if(!this.#check(context,meta))throw Error("DENIED");
   this.#records.set(id,Object.freeze({meta:freeze(meta),manifest:freeze(manifest),envelopeHash,files:Object.freeze(files.map(f=>Object.freeze(f)))}));
   this.#event("create",id,"ok");return {id,envelopeHash};
  }catch{this.#event("create",id,"denied");return null;}
 }
 read(context,id,format){
  const r=this.#records.get(id);
  if(!r||!this.#check(context,r.meta)){this.#event("read",id,"denied");return null;}
  const f=r.files.find(x=>x.format===format);
  if(!f||digest(f.bytes)!==f.hash||sha256Hex(canonicalizeJcs({meta:r.meta,manifest:r.manifest}))!==r.envelopeHash){
   this.#event("read",id,"denied");return null;
  }
  this.#event("read",id,"ok");
  return {meta:copy(r.meta),manifest:copy(r.manifest),envelopeHash:r.envelopeHash,bytes:Uint8Array.from(f.bytes)};
 }
 // No official approval or share action exists. Audit view is synthetic administrative test output only.
 auditForTest(){return copy(this.#audit);}
}
