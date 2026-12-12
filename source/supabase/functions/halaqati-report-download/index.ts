// Edge entry point; intentionally not deployed. The worker performs explicit Auth
// verification and forwards the same user JWT to the authorization RPC.
import {createDownloadHandler} from "./worker.mjs";
const base=Deno.env.get("SUPABASE_URL");
const anon=Deno.env.get("SUPABASE_ANON_KEY");
const service=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
if(!base||!anon||!service)throw Error("Missing server configuration");
const api=new URL(base);
if(api.protocol!=="https:"&&!(api.protocol==="http:"&&["localhost","127.0.0.1","kong","supabase_kong"].includes(api.hostname)))throw Error("Invalid Supabase URL");
async function call(path,key,authorization,body?){
 return fetch(base.replace(/\/$/,"")+path,{method:body===undefined?"GET":"POST",headers:{apikey:key,Authorization:authorization,"Content-Type":"application/json","Cache-Control":"no-store"},body:body===undefined?undefined:JSON.stringify(body),redirect:"error",signal:AbortSignal.timeout(20000)});
}
const port={
 async authenticate(token){const r=await call("/auth/v1/user",anon,token);return r.ok&&typeof (await r.json()).id==="string";},
 async authorize(id,token){const r=await call("/rest/v1/rpc/report_v2_download_authorize",anon,token,{p_id:id});return r.ok?await r.json():null;},
 async get(name,count){const r=await call("/storage/v1/object/authenticated/halaqati-report-v2-private/"+name,service,"Bearer "+service);
  if(!r.ok||!r.body)throw Error("Storage unavailable");
  const reader=r.body.getReader();const bytes=new Uint8Array(count);let length=0;
  try{while(true){const x=await reader.read();if(x.done)break;if(length+x.value.length>count){await reader.cancel();throw Error("Object too large");}bytes.set(x.value,length);length+=x.value.length;}}
  finally{reader.releaseLock();}
  if(length!==count)throw Error("Object size mismatch");return bytes;}
};
Deno.serve(createDownloadHandler(port));
