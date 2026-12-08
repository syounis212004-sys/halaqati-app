// Synthetic integration of pinned P1, P3, P4/P5 and P7. Not production auth or export.
import {ReportDataBoundary} from "../data/boundary.mjs";
import {ReportStateSpike} from "../state/state.mjs";
import {projectSynthetic,documentModelHash} from "../layout/catalog-projection.mjs";
import {canonicalRequestKey} from "../node/contracts.mjs";
const nonblank=v=>typeof v==="string"&&v.trim().length>0;
const identity=(request,epoch)=>({requestKey:canonicalRequestKey(request),scopeDigest:request.scopeDigest,permissionEpoch:epoch,metricVersion:request.metricVersion,reportType:request.reportType});
const match=(a,b)=>a&&b&&a.accountId===b.accountId&&a.scopeDigest===b.scopeDigest&&a.permissionEpoch===b.permissionEpoch;
const usable=(a,now)=>a&&nonblank(a.accountId)&&nonblank(a.scopeDigest)&&nonblank(a.permissionEpoch)&&a.allowed===true&&a.frozen===false&&a.revoked===false&&a.deviceProtected===true&&Number.isSafeInteger(a.expiresAtMs)&&a.expiresAtMs>now;
export class SyntheticReportCoordinator{
 #sequence=0;#session;#state=new ReportStateSpike();#data;#port;#clock;#request;#draft;#receipt;
 constructor(port,clock=Date.now){this.#port=port;this.#clock=clock;this.#data=new ReportDataBoundary(port,clock);}
 #clear(){this.#sequence++;this.#data.cancel();this.#state.revoke();this.#draft=undefined;this.#receipt=undefined;this.#request=undefined;}
 switchSession(session){
  if(!session||!["accountId","scopeDigest","permissionEpoch"].every(k=>nonblank(session[k])))throw Error("INVALID_SESSION");
  if(!match(this.#session,session)){this.#clear();this.#session=Object.freeze({...session});}
 }
 revoke(){this.#clear();this.#session=undefined;}
 async prepare(request,{offline=false}={}){
  this.#data.cancel();const seq=++this.#sequence;this.#draft=undefined;this.#receipt=undefined;this.#request=undefined;
  const session=this.#session;
  if(!session||!request||request.scopeDigest!==session.scopeDigest){this.#clear();return "denied";}
  try{
   const req=structuredClone(request);this.#request=req;
   this.#state.select(identity(req,session.permissionEpoch));const ticket=this.#state.begin();
   const before=await this.#port.authorize(req,{offline});
   if(seq!==this.#sequence)return "superseded";
   if(!usable(before,this.#clock())||!match(session,before)){this.#clear();return "denied";}
   const result=await this.#data.prepare(req,{offline,expectedSession:session});
   if(seq!==this.#sequence)return "superseded";
   const after=await this.#port.authorize(req,{offline});
   if(seq!==this.#sequence)return "superseded";
   if(!usable(after,this.#clock())||!match(session,after)||!nonblank(before.engineVersion)||before.engineVersion!==after.engineVersion){this.#clear();return "denied";}
   if(result.kind==="fresh"&&!offline){
    if(result.snapshot.engineVersion!==after.engineVersion||Math.min(before.expiresAtMs,after.expiresAtMs,result.accessExpiresAtMs)<=this.#clock()||!this.#state.accept(ticket,result.snapshot)){this.#clear();return "denied";}
    this.#receipt={offline:false,expiresAtMs:Math.min(before.expiresAtMs,after.expiresAtMs,result.accessExpiresAtMs)};
    return "fresh";
   }
   if(result.kind==="draft"&&offline&&before.offlineAllowed===true&&after.offlineAllowed===true&&before.privileged===false&&after.privileged===false){
    // Separate draft preview lane. P3's ordinary accept continues rejecting cached snapshots.
    if(result.snapshot.engineVersion!==after.engineVersion||Math.min(before.expiresAtMs,after.expiresAtMs,result.accessExpiresAtMs)<=this.#clock()){this.#clear();return "denied";}
    this.#state.revoke();this.#draft={snapshot:result.snapshot,asOfMs:result.asOfMs};
    this.#receipt={offline:true,expiresAtMs:Math.min(before.expiresAtMs,after.expiresAtMs,result.accessExpiresAtMs)};
    return "draft";
   }
   this.#clear();return result.kind==="diagnostic"?"diagnostic":"denied";
  }catch{if(seq===this.#sequence)this.#clear();return "denied";}
 }
 async preview(){
  const seq=this.#sequence,session=this.#session,req=this.#request,receipt=this.#receipt;
  if(!session||!req||!receipt)return null;
  try{
   const current=await this.#port.authorize(req,{offline:receipt.offline});
   if(seq!==this.#sequence)return null;
   if(!usable(current,this.#clock())||!match(session,current)||receipt.expiresAtMs<=this.#clock()||
      (receipt.offline&&(current.offlineAllowed!==true||current.privileged!==false))){this.#clear();return null;}
   const snapshot=receipt.offline?this.#draft?.snapshot:this.#state.view.preview;
   if(!snapshot||current.engineVersion!==snapshot.engineVersion){this.#clear();return null;}
   const model=projectSynthetic(snapshot);
   if(receipt.offline){
    model.provenance.watermarkText="مسودة مخزنة — غير معتمدة";
    const notice=model.sections.find(s=>s.kind==="notice"&&s.severity==="draft_watermark");
    const context=model.sections.find(s=>s.kind==="identity"&&s.id==="context");
    if(!notice||!context){this.#clear();return null;}
    notice.message=model.provenance.watermarkText;
    context.fields.push({label:"وقت حفظ النسخة (UTC)",cell:{kind:"datetime",iso:new Date(this.#draft.asOfMs).toISOString(),display:new Date(this.#draft.asOfMs).toISOString(),timezone:"UTC"}});
   }
   return {model,documentModelHash:documentModelHash(model),official:false};
  }catch{if(seq===this.#sequence)this.#clear();return null;}
 }
}
