import fs from "node:fs";import path from "node:path";import assert from "node:assert/strict";
const [design,models,out,pdfs,golden]=process.argv.slice(2);
const root=path.resolve(out),sys=path.join(root,"system-v2");fs.mkdirSync(sys,{recursive:true});
function copy(relative){const dst=path.join(root,relative);fs.mkdirSync(path.dirname(dst),{recursive:true});fs.copyFileSync(path.join(design,relative),dst)}
for(const f of ["tokens.css","components.css","style-config-schema.js","style-config.js","optional-order.js","components.js","document-model-adapter.js","paper.svg"])copy("system-v2/"+f);
for(const f of ["cairo.ttf","premium/assets/pattern.png","premium/assets/MATERIAL-LICENSE.txt","premium/assets/PATTERN-LICENSE.txt","sprint/CAIRO-OFL.txt"])copy(f);
const input=JSON.parse(fs.readFileSync(models,"utf8"));assert.equal(Object.keys(input).length,19);delete input.guardian;
for(const m of Object.values(input))assert.ok(m.provenance.scopeAlias==="عينة اصطناعية"&&m.sections.some(s=>s.kind==="notice"&&s.code==="SYNTHETIC_ONLY"));
fs.writeFileSync(path.join(sys,"models.js"),"window.STUDIO_MODELS="+JSON.stringify(input).replaceAll("<","\\u003c")+";\n");
const snapshots=JSON.parse(fs.readFileSync(golden,"utf8")).positiveSnapshots;delete snapshots.guardian;
assert.deepEqual(Object.keys(input).sort(),Object.keys(snapshots).sort());
for(const [k,m] of Object.entries(input))assert.equal(m.contentHash,snapshots[k].contentHash);
fs.writeFileSync(path.join(root,"models.json"),JSON.stringify(input));
fs.writeFileSync(path.join(root,"snapshots.json"),JSON.stringify(snapshots));
fs.mkdirSync(path.join(root,"pdf"),{recursive:true});for(const f of ["monthly-wide.pdf","analytic.pdf"]){const src=path.join(pdfs,f);assert.ok(fs.readFileSync(src).subarray(0,5).toString()==="%PDF-");fs.copyFileSync(src,path.join(root,"pdf",f))}
console.log("Packaged 18 synthetic models, pinned Premium resources and two measured diagnostic PDFs");
