import assert from "node:assert/strict";
import {execFileSync} from "node:child_process";
import {publishReviewed,createDownloadHandler,digest} from "./worker.mjs";
import {createSupabasePort} from "./supabase-port.mjs";
const {LOCAL_API:base,LOCAL_ANON:anon,LOCAL_SERVICE:service,AUTHOR_TOKEN:author,OTHER_TOKEN:other,GUARDIAN_TOKEN:guardian,ARTIFACT_ID:id,LOCAL_DB:db}=process.env;
assert.equal(new URL(base).hostname,"127.0.0.1"===new URL(base).hostname?"127.0.0.1":"localhost");
assert.ok(["localhost","127.0.0.1"].includes(new URL(db).hostname));
const port=createSupabasePort({base,anon,service});
const request=token=>new Request("https://example.invalid",{method:"POST",headers:{Authorization:"Bearer "+token},body:JSON.stringify({artifactId:id})});
const handler=createDownloadHandler(port);
function sql(q){execFileSync("psql",["-X","-v","ON_ERROR_STOP=1",db,"-c",q],{stdio:"ignore"});}
for(let i=0;i<30;i++){
 try{if(await port.claim(id))break;}catch{}
 await new Promise(resolve=>setTimeout(resolve,1000));
}
assert.equal((await handler(request(author))).status,404,"Unpublished file served");
assert.equal(await publishReviewed(id,port),true,"Real reviewed publication failed");
assert.equal(await publishReviewed(id,port),true,"Real publication retry failed");
const claim=await port.claim(id);
async function archive(token,circle="00000000-0000-0000-0000-000000000011"){
 const response=await fetch(base+"/rest/v1/rpc/report_v2_archive_list",{method:"POST",headers:{apikey:anon,Authorization:"Bearer "+token,"Content-Type":"application/json"},body:JSON.stringify({p_circle:circle})});
 assert.equal(response.status,200);
 return response.json();
}
const listing=await archive(author);
assert.equal(listing.length,1);assert.equal(listing[0].artifactId,id);assert.equal(listing[0].sha256,claim.sha256);
assert.deepEqual(Object.keys(listing[0]).sort(),["artifactId","byteCount","circleId","format","publishedAt","sha256"]);
assert.deepEqual(await archive(other),[]);assert.deepEqual(await archive(guardian),[]);
assert.deepEqual(await archive(author,"00000000-0000-0000-0000-000000000013"),[]);
const result=await handler(request(author));assert.equal(result.status,200,"Authorized author denied");assert.equal(await digest(new Uint8Array(await result.arrayBuffer())),claim.sha256);
assert.equal(result.headers.get("cache-control"),"private, no-store");
assert.equal((await handler(request(other))).status,404,"Other teacher gained access");
assert.equal((await handler(request(guardian))).status,404,"Guardian gained access");
const direct=await fetch(base+"/storage/v1/object/authenticated/halaqati-report-v2-private/"+claim.objectName,{headers:{apikey:anon,Authorization:"Bearer "+author}});
assert.ok(!direct.ok,"Direct object bypass");
// New assertion: source changes invalidate pending publication, not an existing
// historical archive. Scope revision remains a separate revocation gate.
sql("insert into public.recitation_entries values(1);");
assert.equal(await port.claim(id),null,"Old source proof claim accepted");
assert.equal(await publishReviewed(id,port),false,"Old source proof republished");
assert.equal((await handler(request(author))).status,200,"Historical archive lost after content update");
sql("update halaqati_report_v2_private.scope_revision set revision=revision+1;");
assert.equal((await handler(request(author))).status,404,"Old revision served");
assert.equal(await publishReviewed(id,port),false,"Old revision republished");
assert.deepEqual(await archive(author),[]);
console.log('PASS new archive index: requester-only, scoped, minimal metadata, revoked access');
console.log("PASS new live archive: actual reviewed stage-to-Storage publication, retry, requester-only delivery, direct object denial, stale source proof denial, historical archive preservation and scope revocation");
