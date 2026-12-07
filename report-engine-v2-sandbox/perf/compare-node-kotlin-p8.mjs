import fs from "node:fs";

const nodePath = process.argv[2];
const kotlinPath = process.argv[3];
if (!nodePath || !kotlinPath) {
  console.error("Usage: node compare-node-kotlin-p8.mjs <node-results.json> <kotlin-results.json>");
  process.exit(2);
}

const nodeData = JSON.parse(fs.readFileSync(nodePath, "utf8"));
const kotlinData = JSON.parse(fs.readFileSync(kotlinPath, "utf8"));

const scales = [1, 3, 44, 121, 200];
const shaRe = /^[0-9a-f]{64}$/;
for (const n of scales) {
  const nHash = nodeData.digests?.[String(n)];
  const kHash = kotlinData.digests?.[String(n)];
  if (!shaRe.test(nHash || "") || !shaRe.test(kHash || "")) {
    console.error(`FAIL scale=${n}: missing or non-64-char SHA-256 (node=${nHash}, kotlin=${kHash})`);
    process.exit(1);
  }
  if (nHash !== kHash) {
    console.error(`FAIL scale=${n}: SHA-256 mismatch\n  node  =${nHash}\n  kotlin=${kHash}`);
    process.exit(1);
  }
}

console.log(JSON.stringify({ status: "PASS", scalesVerified: scales, full64CharParity: true }, null, 2));
