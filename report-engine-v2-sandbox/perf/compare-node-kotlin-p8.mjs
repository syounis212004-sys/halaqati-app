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
const expectedScaleSet = new Set(scales);
const shaRe = /^[0-9a-f]{64}$/;

/**
 * Strictly requires BOTH `benchmark1_validateSnapshot` AND `benchmark2_hashSnapshot` arrays,
 * rejects duplicate or missing student scales, enforces `valid === true`, and verifies
 * internal + cross-runtime 64-char SHA-256 parity across all 5 scales [1, 3, 44, 121, 200].
 */
function extractScaleDigests(data, label) {
  if (!Array.isArray(data?.benchmark1_validateSnapshot)) {
    console.error(`FAIL (${label}): missing required array benchmark1_validateSnapshot`);
    process.exit(1);
  }
  if (!Array.isArray(data?.benchmark2_hashSnapshot)) {
    console.error(`FAIL (${label}): missing required array benchmark2_hashSnapshot`);
    process.exit(1);
  }

  const valByScale = new Map();
  for (const row of data.benchmark1_validateSnapshot) {
    if (!row || typeof row.students !== "number" || !Number.isSafeInteger(row.students)) {
      console.error(`FAIL (${label}): invalid entry in benchmark1_validateSnapshot`);
      process.exit(1);
    }
    if (valByScale.has(row.students)) {
      console.error(`FAIL (${label}): duplicate student scale=${row.students} in benchmark1_validateSnapshot`);
      process.exit(1);
    }
    if (!expectedScaleSet.has(row.students)) {
      console.error(`FAIL (${label}): unexpected student scale=${row.students} in benchmark1_validateSnapshot`);
      process.exit(1);
    }
    if (row.valid !== true) {
      console.error(`FAIL (${label}) scale=${row.students}: benchmark1_validateSnapshot.valid is not true`);
      process.exit(1);
    }
    if (!shaRe.test(row.contentHash || "")) {
      console.error(`FAIL (${label}) scale=${row.students}: invalid 64-char SHA-256 in benchmark1_validateSnapshot (${row.contentHash})`);
      process.exit(1);
    }
    valByScale.set(row.students, row.contentHash);
  }

  const hashByScale = new Map();
  for (const row of data.benchmark2_hashSnapshot) {
    if (!row || typeof row.students !== "number" || !Number.isSafeInteger(row.students)) {
      console.error(`FAIL (${label}): invalid entry in benchmark2_hashSnapshot`);
      process.exit(1);
    }
    if (hashByScale.has(row.students)) {
      console.error(`FAIL (${label}): duplicate student scale=${row.students} in benchmark2_hashSnapshot`);
      process.exit(1);
    }
    if (!expectedScaleSet.has(row.students)) {
      console.error(`FAIL (${label}): unexpected student scale=${row.students} in benchmark2_hashSnapshot`);
      process.exit(1);
    }
    if (!shaRe.test(row.contentHash || "")) {
      console.error(`FAIL (${label}) scale=${row.students}: invalid 64-char SHA-256 in benchmark2_hashSnapshot (${row.contentHash})`);
      process.exit(1);
    }
    hashByScale.set(row.students, row.contentHash);
  }

  const result = {};
  for (const n of scales) {
    if (!valByScale.has(n)) {
      console.error(`FAIL (${label}): missing student scale=${n} in benchmark1_validateSnapshot`);
      process.exit(1);
    }
    if (!hashByScale.has(n)) {
      console.error(`FAIL (${label}): missing student scale=${n} in benchmark2_hashSnapshot`);
      process.exit(1);
    }
    const v = valByScale.get(n);
    const h = hashByScale.get(n);
    if (v !== h) {
      console.error(
        `FAIL (${label}) scale=${n}: internal digest mismatch between benchmark1_validateSnapshot (${v}) and benchmark2_hashSnapshot (${h})`
      );
      process.exit(1);
    }
    result[String(n)] = h;
  }
  return result;
}

const nodeDigests = extractScaleDigests(nodeData, "node");
const kotlinDigests = extractScaleDigests(kotlinData, "kotlin");

const verifiedDigests = {};
for (const n of scales) {
  const key = String(n);
  const nHash = nodeDigests[key];
  const kHash = kotlinDigests[key];
  if (nHash !== kHash) {
    console.error(`FAIL scale=${n}: SHA-256 mismatch\n  node  =${nHash}\n  kotlin=${kHash}`);
    process.exit(1);
  }
  verifiedDigests[key] = nHash;
}

console.log(
  JSON.stringify(
    {
      status: "PASS",
      scalesVerified: scales,
      requiredArraysVerified: ["benchmark1_validateSnapshot", "benchmark2_hashSnapshot"],
      full64CharParity: true,
      digests: verifiedDigests,
    },
    null,
    2
  )
);
