// Server-only transport. No client-authored proof, path, payload or status.
const UUID=/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/;
const HASH=/^[a-f0-9]{64}$/;
const MIME={pdf:"application/pdf",xlsx:"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",docx:"application/vnd.openxmlformats-officedocument.wordprocessingml.document",png:"image/png",csv:"text/csv",text:"text/plain"};
const LIMIT=8388608;
const headers={"Cache-Control":"private, no-store","Pragma":"no-cache","X-Content-Type-Options":"nosniff"};
const fail=()=>new Response("Not available",{status:404,headers});
export async function digest(bytes){
 return Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",bytes)),x=>x.toString(16).padStart(2,"0")).join("");
}
function valid(m,id){
 return m&&UUID.test(id)&&m.artifactId===id&&HASH.test(m.sha256)&&m.objectName===id+"/"+m.sha256&&Object.hasOwn(MIME,m.format)
 &&Number.isSafeInteger(m.byteCount)&&m.byteCount>0&&m.byteCount<=LIMIT&&typeof m.scopeRevision==="string"&&/^[1-9][0-9]{0,18}$/.test(m.scopeRevision);
}
function validClaim(m,id){return valid(m,id)&&typeof m.sourceRevision==='string'&&/^[1-9][0-9]{0,18}$/.test(m.sourceRevision);}
function same(a,b){return ["artifactId","sha256","objectName","format","byteCount","scopeRevision"].every(k=>a[k]===b[k]);}
function hexBytes(h,n){
 if(typeof h!=="string"||h.length!==n*2||!/^[0-9a-f]+$/.test(h))throw Error("INVALID_BYTES");
 return Uint8Array.from(h.match(/../g),v=>parseInt(v,16));
}
async function verified(bytes,m){return bytes instanceof Uint8Array&&bytes.length===m.byteCount&&await digest(bytes)===m.sha256;}
// Trusted internal queue/worker only. NOT exposed as a user HTTP handler.
export async function publishReviewed(id,port){
 try{
  if(!UUID.test(id))return false;
  const m=structuredClone(await port.claim(id));if(!validClaim(m,id))return false;
  const bytes=hexBytes(m.bytesHex,m.byteCount);if(!await verified(bytes,m))return false;
  // A duplicate immutable path is only accepted if server re-read proves exact bytes.
  await port.putIfAbsent(m.objectName,bytes,MIME[m.format]);
  const stored=await port.get(m.objectName,m.byteCount);
  if(!await verified(stored,m))return false;
  const latest=structuredClone(await port.claim(id));if(!validClaim(latest,id)||!same(m,latest)||m.sourceRevision!==latest.sourceRevision)return false;
  const result=await port.commit(id,m.sha256,m.scopeRevision,m.sourceRevision);
  return result?.published===true&&result.artifactId===id;
 }catch{return false;}
}
// Real HTTP download gate. Authorization is checked before and after byte fetch.
export function createDownloadHandler(port){
 return async req=>{
  if(req.method!=="POST")return new Response("Method not allowed",{status:405,headers});
  try{
   const token=req.headers.get("Authorization");
   if(!token||!/^Bearer [A-Za-z0-9._-]+$/.test(token)||token.length>8192)return fail();
   if(req.body===null)return fail();
   const reader=req.body.getReader();let total=0;const chunks=[];
   try{while(true){const x=await reader.read();if(x.done)break;total+=x.value.length;if(total>256){await reader.cancel();return fail();}chunks.push(x.value);}}
   finally{reader.releaseLock();}
   const data=new Uint8Array(total);let offset=0;for(const chunk of chunks){data.set(chunk,offset);offset+=chunk.length;}
   const body=JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(data));
   if(!body||typeof body!=="object"||Object.keys(body).length!==1||typeof body.artifactId!=="string"||!UUID.test(body.artifactId))return fail();
   const id=body.artifactId;if(!await port.authenticate(token))return fail();
   const m=structuredClone(await port.authorize(id,token));if(!valid(m,id))return fail();
   const bytes=await port.get(m.objectName,m.byteCount);if(!await verified(bytes,m))return fail();
   if(!await port.authenticate(token))return fail();
   const latest=structuredClone(await port.authorize(id,token));if(!valid(latest,id)||!same(m,latest))return fail();
   return new Response(bytes,{status:200,headers:{...headers,"Content-Type":MIME[m.format],
     "Content-Disposition":'attachment; filename="report-'+id+'.'+m.format+'"',"Content-Length":String(m.byteCount)}});
  }catch{return fail();}
 };
}
