// Synthetic host-side logo asset boundary. No Android disk/Keystore, production auth or upload.
// The host authorization and bounded decoder ports MUST be trusted independently.
import {createHash,randomBytes,createCipheriv,createDecipheriv} from "node:crypto";
import {canonicalizeJcs,REPORT_TYPES} from "../node/contracts.mjs";
const need=(v,c)=>{if(!v)throw Error(c)};
const string=v=>typeof v==="string"&&v.trim().length>0&&v.length<=256;
const sessionKeys=["accountId","scopeDigest","role","reportType","permissionEpoch"];
const same=(a,b)=>a&&b&&sessionKeys.every(k=>a[k]===b[k]);
const digest=b=>"sha256:"+createHash("sha256").update(b).digest("hex");
const validId=id=>typeof id==="string"&&/^sha256:[a-f0-9]{64}$/.test(id);
const MAX_BYTES=400*1024;
function boundedBytes(input){
 need(input instanceof Uint8Array&&input.byteLength>0&&input.byteLength<=MAX_BYTES,"ASSET_SIZE");
 return Buffer.from(input);
}
function mimeOf(b){
 if(b.length>=8&&b.subarray(0,8).equals(Buffer.from([137,80,78,71,13,10,26,10])))return "image/png";
 if(b.length>=3&&b[0]===255&&b[1]===216&&b[2]===255)return "image/jpeg";
 if(b.length>=12&&b.subarray(0,4).toString("ascii")==="RIFF"&&b.subarray(8,12).toString("ascii")==="WEBP")return "image/webp";
 throw Error("ASSET_MIME");
}
function validateDecoded(decoded,mime){
 need(decoded&&decoded.mime===mime&&Number.isSafeInteger(decoded.width)&&Number.isSafeInteger(decoded.height)&&decoded.width>0&&decoded.height>0&&decoded.width<=4096&&decoded.height<=4096&&decoded.width*decoded.height<=12000000,"ASSET_DECODE");
 return {mime,width:decoded.width,height:decoded.height};
}
function owner(s){return Object.fromEntries(sessionKeys.filter(k=>k!=="permissionEpoch").map(k=>[k,s[k]]))}
function locator(s,id){return canonicalizeJcs({owner:owner(s),id})}
function aad(s,id,metadata){return Buffer.from(canonicalizeJcs({owner:owner(s),id,metadata}),"utf8")}
export class SyntheticLogoAssetBoundary{
 #session=null;#generation=0;#port;#decode;#clock;#entries=new Map();#key=randomBytes(32);
 constructor({authorize,decode},clock=Date.now){
  need(typeof authorize==="function"&&typeof decode==="function","TRUSTED_PORT_REQUIRED");
  this.#port=authorize;this.#decode=decode;this.#clock=clock;
 }
 switchSession(s){
  need(s&&sessionKeys.every(k=>string(s[k]))&&REPORT_TYPES.includes(s.reportType),"INVALID_SESSION");
  if(!same(s,this.#session)){this.#generation++;this.#session=Object.freeze(Object.fromEntries(sessionKeys.map(k=>[k,s[k]])))}
 }
 // Freeze/revoke clears live access, not stored assets. Re-authorize on every later access.
 revoke(){this.#generation++;this.#session=null}
 #work(){need(this.#session,"NO_SESSION");return {session:this.#session,generation:this.#generation}}
 #still(w){need(this.#generation===w.generation&&same(this.#session,w.session),"SUPERSEDED")}
 async #authorize(w,operation,offline){
  const a=await this.#port(w.session,{operation,offline});
  this.#still(w);
  need(same(a,w.session)&&a.allowed===true&&a.frozen===false&&a.revoked===false&&a.deviceProtected===true&&Number.isSafeInteger(a.expiresAtMs)&&a.expiresAtMs>this.#clock(),"ASSET_DENIED");
  need(!offline||(operation==="read"&&a.offlineAllowed===true&&a.privileged===false),"ASSET_OFFLINE_DENIED");
  return a.expiresAtMs;
 }
 #lease(w,before,after){this.#still(w);need(Math.min(before,after)>this.#clock(),"ASSET_LEASE_EXPIRED")}
 async register(input,declaredMime){
  const w=this.#work(),bytes=boundedBytes(input),mime=mimeOf(bytes);
  need(declaredMime===mime,"ASSET_MIME_MISMATCH");
  const before=await this.#authorize(w,"write",false);
  // Decoder must bound allocation before decoding. It receives a copy and cannot mutate stored bytes.
  const meta=validateDecoded(await this.#decode(Buffer.from(bytes),mime,{maxBytes:MAX_BYTES,maxDimension:4096,maxPixels:12000000}),mime);
  this.#still(w);
  const after=await this.#authorize(w,"write",false);this.#lease(w,before,after);
  const id=digest(bytes),key=locator(w.session,id);
  if(!this.#entries.has(key)){
   const iv=randomBytes(12),cipher=createCipheriv("aes-256-gcm",this.#key,iv);
   cipher.setAAD(aad(w.session,id,meta));
   const encrypted=Buffer.concat([cipher.update(bytes),cipher.final()]);
   this.#entries.set(key,{iv,encrypted,tag:cipher.getAuthTag(),meta:Object.freeze(meta)});
  }
  return {id,...meta,official:false};
 }
 async resolve(id,{offline=false}={}){
  need(validId(id),"INVALID_ASSET_ID");need(typeof offline==="boolean","INVALID_OFFLINE");
  const w=this.#work(),before=await this.#authorize(w,"read",offline);
  const entry=this.#entries.get(locator(w.session,id));need(entry,"ASSET_NOT_FOUND");
  const d=createDecipheriv("aes-256-gcm",this.#key,entry.iv);d.setAAD(aad(w.session,id,entry.meta));d.setAuthTag(entry.tag);
  const bytes=boundedBytes(Buffer.concat([d.update(entry.encrypted),d.final()]));
  need(digest(bytes)===id&&mimeOf(bytes)===entry.meta.mime,"ASSET_INTEGRITY");
  const after=await this.#authorize(w,"read",offline);this.#lease(w,before,after);
  return {id,bytes:Buffer.from(bytes),...entry.meta,official:false};
 }
 async remove(id){
  need(validId(id),"INVALID_ASSET_ID");const w=this.#work();
  const before=await this.#authorize(w,"delete",false),after=await this.#authorize(w,"delete",false);
  this.#lease(w,before,after);
  return this.#entries.delete(locator(w.session,id));
 }
}
