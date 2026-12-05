import {createHandler,classifyFcm} from './worker.ts';
function assert(ok:unknown,msg='assertion failed'):void {if(!ok)throw Error(msg);}
const ticket='12345678-0000-0000-0000-000000000001', id='12345678-0000-0000-0000-000000000002', lease='12345678-0000-0000-0000-000000000003';
const req=()=>new Request('https://example.invalid',{method:'POST',body:JSON.stringify({ticket})});
Deno.test('malformed and rejected ticket never send',async()=>{
 let calls=0;const h=createHandler({rpc:async()=>{calls++;return {accepted:false};},send:async()=>{throw Error('must not send');}});
 assert((await h(new Request('https://example.invalid',{method:'POST',body:'{}'}))).status===401);
 assert(calls===0); assert((await h(req())).status===401);assert(calls===1);
});
Deno.test('prepared delivery sends once, acknowledges and leaks no token',async()=>{
 let sends=0;const calls:string[]=[];
 const h=createHandler({rpc:async(name,args)=>{calls.push(name);if(name.endsWith('claim'))return {accepted:true,rows:[{id,lease}]};
 if(name.endsWith('prepare'))return {token:'secret-synthetic-token',token_hash:'a'.repeat(64),notification_id:id,title:'Notice',body:'Open app',deep_link:'contest:'+id};
 assert(args.p_outcome==='sent'&&args.p_lease===lease);return true;},send:async(p)=>{sends++;assert(p.token==='secret-synthetic-token');return 'sent';}});
 const r=await h(req()); const body=await r.text();assert(r.status===200&&JSON.parse(body).sent===1&&sends===1);assert(!body.includes('secret-synthetic-token'));assert(calls.length===3);
});
Deno.test('revoked preparation is skipped, provider failure is retried',async()=>{
 let sends=0;const h=createHandler({rpc:async(name,args)=>name.endsWith('claim')?{accepted:true,rows:[{id,lease}]}:name.endsWith('prepare')?null:(()=>{throw Error('unexpected ack');})(),send:async()=>{sends++;return 'sent';}});
 assert((await (await h(req())).json()).skipped===1&&sends===0);
 const h2=createHandler({rpc:async(name,args)=>{if(name.endsWith('claim'))return {accepted:true,rows:[{id,lease}]};if(name.endsWith('prepare'))return {token:'t',token_hash:'b'.repeat(64),notification_id:id,title:'Notice',body:'Open app',deep_link:'contest:'+id};assert(args.p_outcome==='retry');return true;},send:async()=>{throw Error('provider offline');}});
 assert((await (await h2(req())).json()).failed===1);
});
Deno.test('only UNREGISTERED disables the token',()=>{
 assert(classifyFcm(404,'UNREGISTERED')==='invalid');
 assert(classifyFcm(400,'INVALID_ARGUMENT')==='permanent');
 assert(classifyFcm(429,'RESOURCE_EXHAUSTED')==='retry');
 assert(classifyFcm(503,'UNAVAILABLE')==='retry');
 assert(classifyFcm(200,'')==='sent');
});

Deno.test('dormant readiness probe validates without dispatching and records the exact worker version',async()=>{
 let probes=0;let sends=0;let completed=0;
 const h=createHandler({rpc:async(name,args)=>{
  if(name.endsWith('claim'))return {accepted:true,probe:true,rows:[]};
  assert(name==='competition_push_probe_complete'&&args.p_worker_version==='29139-push-v1'&&args.p_ok===true&&args.p_ticket===ticket);
  completed++;return true;
 },probe:async()=>{probes++;return true;},send:async()=>{sends++;return 'sent';}});
 const r=await h(req());assert(r.status===200&&probes===1&&completed===1&&sends===0);
});
