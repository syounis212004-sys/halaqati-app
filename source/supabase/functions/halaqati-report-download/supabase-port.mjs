// Shared server-only adapter. Caller JWT is never replaced by a service credential
// in authorization. The service credential is only for the private object and worker RPCs.
export function createSupabasePort({base,anon,service,fetcher=fetch}){
 const api=new URL(base);
 if(api.protocol!=="https:"&&!(api.protocol==="http:"&&["localhost","127.0.0.1","kong","supabase_kong"].includes(api.hostname)))throw Error("Invalid Supabase URL");
 if(api.username||api.password||api.search||api.hash||!anon||!service)throw Error("Invalid server configuration");
 base=base.replace(/\/$/,"");
 const opts={redirect:"error",cache:"no-store"};
 const serviceToken="Bearer "+service;
 async function call(path,key,token,body){
  return fetcher(base+path,{...opts,method:body===undefined?"GET":"POST",headers:{apikey:key,Authorization:token,"Content-Type":"application/json","Cache-Control":"no-store"},body:body===undefined?undefined:JSON.stringify(body),signal:AbortSignal.timeout(20000)});
 }
 async function serviceRpc(name,body){const r=await call("/rest/v1/rpc/"+name,service,serviceToken,body);if(!r.ok)throw Error("Private RPC rejected: "+r.status);return r.json();}
 function objectPath(name){
  if(!/^[a-f0-9-]{36}\/[a-f0-9]{64}$/.test(name))throw Error("Invalid object");
  return "halaqati-report-v2-private/"+name;
 }
 return {
  async authenticate(token){const r=await call("/auth/v1/user",anon,token);return r.ok&&typeof(await r.json()).id==="string";},
  async authorize(id,token){const r=await call("/rest/v1/rpc/report_v2_download_authorize",anon,token,{p_id:id});return r.ok?await r.json():null;},
  async claim(id){return serviceRpc("report_v2_publication_claim",{p_id:id});},
  async commit(id,hash,revision,sourceRevision){return serviceRpc("report_v2_publication_commit",{p_id:id,p_hash:hash,p_revision:revision,p_source_revision:sourceRevision});},
  async putIfAbsent(name,bytes,mime){
   const r=await fetcher(base+"/storage/v1/object/"+objectPath(name),{...opts,method:"POST",headers:{apikey:service,Authorization:serviceToken,"Content-Type":mime,"x-upsert":"false","Cache-Control":"no-store"},body:bytes,signal:AbortSignal.timeout(20000)});
   // Even on a duplicate, worker verifies actual persisted bytes before commit.
   if(!r.ok&&![400,409].includes(r.status))throw Error("Storage upload rejected: "+r.status);
  },
  async get(name,count){
   if(!Number.isSafeInteger(count)||count<1||count>8388608)throw Error("Invalid length");
   const r=await call("/storage/v1/object/authenticated/"+objectPath(name),service,serviceToken);
   if(!r.ok||!r.body)throw Error("Storage unavailable: "+r.status);
   const reader=r.body.getReader();const bytes=new Uint8Array(count);let length=0;
   try{while(true){const x=await reader.read();if(x.done)break;if(length+x.value.length>count){await reader.cancel();throw Error("Object too large");}bytes.set(x.value,length);length+=x.value.length;}}
   finally{reader.releaseLock();}
   if(length!==count)throw Error("Object size mismatch");return bytes;
  }
 };
}
