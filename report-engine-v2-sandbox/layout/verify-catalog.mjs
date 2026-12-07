import assert from "node:assert/strict";
import fs from "node:fs";
import {projectSynthetic,documentModelHash,CATALOG} from "./catalog-projection.mjs";
const b=JSON.parse(fs.readFileSync(process.argv[2],"utf8"));
const models={};
for(const [k,s] of Object.entries(b.positiveSnapshots)){
 const model=projectSynthetic(s);assert.equal(model.reportType,k);assert.equal(model.contentHash,s.contentHash);
 assert.equal(model.sections.at(-1).blankLines,true);assert.ok(model.provenance.watermarkText);
 assert.match(documentModelHash(model),/^[a-f0-9]{64}$/);
 assert.equal(documentModelHash(model),documentModelHash(JSON.parse(JSON.stringify(model))));
 models[k]=model;
}
assert.equal(Object.keys(CATALOG).length,19);assert.equal(Object.keys(models).length,19);
assert.ok(!JSON.stringify(models.guardian).includes('"rank"'));
fs.writeFileSync(process.argv[3],JSON.stringify(models,null,2));
console.log("PASS 19 synthetic catalog projections and document hashes");
