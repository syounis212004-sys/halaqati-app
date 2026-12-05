// Competition-only dispatcher. Existing halaqati-notify is untouched.
// Gateway JWT check is disabled for this endpoint; an atomic, one-use DB ticket
// is the authorization. The caller receives counts only, never device tokens.
type Outcome = 'sent' | 'retry' | 'invalid' | 'permanent';
type Prepared = { token: string; token_hash: string; notification_id: string; title: string; body: string; deep_link: string };
type Rpc = (name: string, args: Record<string, unknown>) => Promise<any>;
type Deps = { rpc: Rpc; send: (p: Prepared) => Promise<Outcome>; probe?: () => Promise<boolean> };
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const reply = (body: unknown, status=200) => new Response(JSON.stringify(body), {status,headers:{'Content-Type':'application/json','Cache-Control':'no-store'}});

export function createHandler(deps: Deps) {
 return async (req: Request): Promise<Response> => {
  if (req.method!=='POST') return reply({error:'Method not allowed'},405);
  let body: any;
  try { const raw=await req.text(); if(raw.length>256)return reply({error:'Invalid request'},400); body=JSON.parse(raw); } catch {return reply({error:'Invalid request'},400);}
  if(!body || typeof body!=='object' || Object.keys(body).length!==1 || typeof body.ticket!=='string' || !uuid.test(body.ticket))return reply({error:'Invalid ticket'},401);
  try {
   const c=await deps.rpc('competition_push_claim',{p_ticket:body.ticket});
   if(c?.accepted!==true)return reply({error:'Unauthorized'},401);
   if(c.probe===true){
    let ok=false;try{ok=(await deps.probe?.())===true;}catch{ok=false;}
    const recorded=await deps.rpc('competition_push_probe_complete',{p_ticket:body.ticket,p_ok:ok,p_worker_version:'29139-push-v1'});
    return reply({ok:recorded===true&&ok,probe:true},recorded===true&&ok?200:503);
   }
   if(!Array.isArray(c.rows)||c.rows.length>12||c.rows.some((r:any)=>!uuid.test(r.id)||!uuid.test(r.lease)))throw Error('Invalid claim');
   let sent=0,skipped=0,failed=0;
   for(let i=0;i<c.rows.length;i+=4)await Promise.all(c.rows.slice(i,i+4).map(async(r:any)=>{
    try {
     const p:Prepared|null=await deps.rpc('competition_push_prepare',{p_id:r.id,p_lease:r.lease});
     if(!p){skipped++;return;}
     if(typeof p.token!=='string'||!/^[a-f0-9]{64}$/.test(p.token_hash)||!uuid.test(p.notification_id)||!/^contest:[0-9a-f-]{36}$/i.test(p.deep_link)||typeof p.title!=='string'||typeof p.body!=='string')throw Error('Invalid preparation');
     let result:Outcome;
     try{result=await deps.send(p);}catch{result='retry';}
     const ack=await deps.rpc('competition_push_ack',{p_id:r.id,p_lease:r.lease,p_outcome:result,p_token_hash:p.token_hash});
     if(ack!==true){failed++;return;}
     if(result==='sent')sent++;else if(result==='invalid')skipped++;else failed++;
    }catch{failed++;}
   }));
   return reply({ok:true,claimed:c.rows.length,sent,skipped,failed});
  }catch{return reply({error:'Dispatch unavailable'},503);}
 };
}

async function rpc(name:string,args:Record<string,unknown>){
 if(!['competition_push_claim','competition_push_prepare','competition_push_ack','competition_push_probe_complete'].includes(name))throw Error('Invalid RPC');
 const url=Deno.env.get('SUPABASE_URL'),key=Deno.env.get('SUPABASE_SERVICE_ROLE_KEY');
 if(!url||!key)throw Error('Service unavailable');
 const response=await fetch(url+'/rest/v1/rpc/'+name,{method:'POST',headers:{apikey:key,Authorization:'Bearer '+key,'Content-Type':'application/json'},body:JSON.stringify(args),signal:AbortSignal.timeout(10000)});
 if(!response.ok)throw Error('RPC unavailable');
 return await response.json();
}

let cachedGoogleToken = '';
let cachedGoogleTokenExp = 0;

function base64Url(input: Uint8Array | string) {
  const bytes = typeof input === 'string' ? new TextEncoder().encode(input) : input;
  let s = '';
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

function pemPkcs8ToBytes(pem: string) {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----/g, '')
    .replace(/-----END PRIVATE KEY-----/g, '')
    .replace(/\s+/g, '');
  const raw = atob(body);
  return Uint8Array.from(raw, c => c.charCodeAt(0));
}

async function firebaseAccessToken() {
  const raw = Deno.env.get('FIREBASE_SERVICE_ACCOUNT_JSON') || '';
  if (!raw) return null;
  if (cachedGoogleToken && Date.now() < cachedGoogleTokenExp - 60_000) return cachedGoogleToken;
  const svc = JSON.parse(raw);
  if (!svc.client_email || !svc.private_key || !svc.project_id) throw new Error('FIREBASE_SERVICE_ACCOUNT_JSON is incomplete');
  const now = Math.floor(Date.now() / 1000);
  const header = base64Url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claims = base64Url(JSON.stringify({
    iss: svc.client_email,
    scope: 'https://www.googleapis.com/auth/firebase.messaging',
    aud: 'https://oauth2.googleapis.com/token',
    iat: now,
    exp: now + 3600,
  }));
  const signingInput = `${header}.${claims}`;
  const key = await crypto.subtle.importKey(
    'pkcs8', pemPkcs8ToBytes(String(svc.private_key).replace(/\\n/g, '\n')),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign'],
  );
  const signature = new Uint8Array(await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(signingInput)));
  const assertion = `${signingInput}.${base64Url(signature)}`;
  const resp = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    signal: AbortSignal.timeout(8000),
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }),
  });
  const data = await resp.json();
  if (!resp.ok || !data.access_token) throw new Error('Firebase OAuth failed');
  cachedGoogleToken = data.access_token;
  cachedGoogleTokenExp = Date.now() + Number(data.expires_in || 3600) * 1000;
  return cachedGoogleToken;
}


export function classifyFcm(status:number,code:string):Outcome{
 if(status>=200&&status<300)return 'sent';
 // Only explicit UNREGISTERED means a token is invalid. INVALID_ARGUMENT
 // may refer to the message itself and must never disable a registration.
 if(code==='UNREGISTERED')return 'invalid';
 if([401,403,408,429].includes(status)||status>=500||['UNAVAILABLE','INTERNAL','RESOURCE_EXHAUSTED'].includes(code))return 'retry';
 return 'permanent';
}

let pendingAccess:Promise<string|null>|null=null;
async function getAccess(){
 if(!pendingAccess)pendingAccess=firebaseAccessToken().finally(()=>{pendingAccess=null;});
 return await pendingAccess;
}
async function send(p:Prepared):Promise<Outcome>{
 const raw=Deno.env.get('FIREBASE_SERVICE_ACCOUNT_JSON')||'';
 if(!raw)return 'retry';
 const svc=JSON.parse(raw);
 const access=await getAccess();if(!access||!svc.project_id)return 'retry';
 const response=await fetch('https://fcm.googleapis.com/v1/projects/'+encodeURIComponent(svc.project_id)+'/messages:send',{
  method:'POST',headers:{Authorization:'Bearer '+access,'Content-Type':'application/json'},signal:AbortSignal.timeout(8000),
  body:JSON.stringify({message:{token:p.token,notification:{title:p.title,body:p.body},
   data:{notification_id:p.notification_id,kind:'system',deep_link:p.deep_link},
   android:{priority:'high',notification:{channel_id:'halaqati_general',sound:'default',tag:'competition:'+p.notification_id}}}})
 });
 const result=await response.json().catch(()=>({}));
 const code=result?.error?.details?.find?.((x:any)=>x?.errorCode)?.errorCode||result?.error?.status||'';
 return classifyFcm(response.status,code);
}
async function probe():Promise<boolean>{
 const raw=Deno.env.get('FIREBASE_SERVICE_ACCOUNT_JSON')||'';
 if(!raw)return false;
 const svc=JSON.parse(raw);
 const access=await getAccess();if(!access||!svc.project_id)return false;
 const response=await fetch('https://fcm.googleapis.com/v1/projects/'+encodeURIComponent(svc.project_id)+'/messages:send',{
  method:'POST',headers:{Authorization:'Bearer '+access,'Content-Type':'application/json'},signal:AbortSignal.timeout(8000),
  body:JSON.stringify({validate_only:true,message:{topic:'halaqati_competition_readiness_probe',data:{probe:'true'}}})
 });
 return response.ok;
}
if(import.meta.main) Deno.serve(createHandler({rpc,send,probe}));
