// P3 synthetic state machine spike. No IO, no cache read, no actual export/authorization.
import {canonicalizeJcs,sha256Hex,validateSnapshot} from "../node/contracts.mjs";
const fields=["requestKey","scopeDigest","permissionEpoch","metricVersion","reportType"];
const same=(a,b)=>!!a&&!!b&&fields.every(k=>a[k]===b[k]);
const sameAuth=(a,b)=>!!a&&!!b&&a.scopeDigest===b.scopeDigest&&a.permissionEpoch===b.permissionEpoch;
const freeze=x=>{if(x&&typeof x==="object"){Object.values(x).forEach(freeze);Object.freeze(x);}return x;};
const copy=x=>freeze(structuredClone(x));
function identity(x){
  if(!x||fields.some(k=>typeof x[k]!=="string"||!x[k].trim()))throw Error("INVALID_IDENTITY");
  return Object.freeze(Object.fromEntries(fields.map(k=>[k,x[k]])));
}
export class ReportStateSpike{
  #selection;#preview;#phase="draft";#prepare;#export;#style=Object.freeze({});#generation=0;
  get view(){return Object.freeze({phase:this.#phase,selection:this.#selection,preview:this.#preview,
    previous:!!this.#preview&&(!same(this.#preview,this.#selection)||this.#phase!=="ready"),
    canRequestOfficialCheck:this.#candidate()});}
  select(next){
    const target=identity(next);
    if(same(target,this.#selection))return;
    if(!sameAuth(target,this.#selection)){this.#preview=undefined;this.#style=Object.freeze({});}
    this.#selection=target;this.#invalidate();this.#phase="draft";
  }
  #invalidate(){this.#generation++;this.#prepare=undefined;this.#export=undefined;}
  revoke(){this.#invalidate();this.#selection=undefined;this.#preview=undefined;this.#style=Object.freeze({});this.#phase="revoked";}
  begin(){
    if(!this.#selection)throw Error("NO_AUTHORIZED_SELECTION");
    this.#invalidate();this.#phase="preparing";
    return this.#prepare=Object.freeze({generation:this.#generation,...this.#selection});
  }
  accept(ticket,snapshot){
    if(!ticket||ticket!==this.#prepare)return false;
    this.#prepare=undefined;
    if(!same(ticket,snapshot)){this.#phase="failed";return false;}
    try{
      const immutable=copy(snapshot);
      if(!validateSnapshot(immutable).valid){this.#phase="failed";return false;}
      // Until O8 approved, never retain/display a cached snapshot here.
      if(immutable.state==="cached"){this.#preview=undefined;this.#phase="cached_blocked";return false;}
      if(immutable.state==="failed"){this.#phase="failed";return false;}
      this.#preview=immutable;
      this.#phase=immutable.state==="partial"?"partial":"ready";
      return true;
    }catch{this.#phase="failed";return false;}
  }
  fail(ticket){
    if(!ticket||ticket!==this.#prepare)return false;
    this.#prepare=undefined;this.#phase="failed";return true;
  }
  cancelPreparation(ticket){
    if(!ticket||ticket!==this.#prepare)return false;
    this.#invalidate();this.#phase="draft";return true;
  }
  cancelCandidate(ticket){
    if(!ticket||ticket!==this.#export)return false;
    this.#export=undefined;return true;
  }
  style(next){
    const style=copy(next);
    if(canonicalizeJcs(style)===canonicalizeJcs(this.#style))return;
    this.#style=style;this.#export=undefined;
  }
  #candidate(){
    const p=this.#preview;
    return this.#phase==="ready"&&same(p,this.#selection)&&p.state==="fresh"&&
      p.consistency.state==="verified"&&!p.pendingLocalEdits&&p.sources.every(s=>s.complete&&!s.truncated&&s.state==="fresh");
  }
  #proof(proof){
    return !!proof&&proof.online===true&&proof.authorized===true&&same(proof,this.#selection)&&proof.contentHash===this.#preview?.contentHash;
  }
  // A candidate ticket is NOT an authorization grant. Live proof acquisition, expiry,
  // coroutine cancellation, cleanup and atomic destination commit belong to P1/P7 integration.
  beginCandidate(proof){
    if(!this.#candidate()||!this.#proof(proof))return null;
    return this.#export=Object.freeze({generation:this.#generation,snapshot:this.#preview,style:this.#style,
      styleHash:sha256Hex(canonicalizeJcs(this.#style))});
  }
  finishCandidate(ticket,liveProof){
    if(!ticket||ticket!==this.#export)return false;
    this.#export=undefined;
    return this.#candidate()&&this.#proof(liveProof);
  }
}
