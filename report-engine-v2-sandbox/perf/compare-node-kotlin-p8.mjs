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

/**
 * Extracts a `{ [studentCount]: sha256Hex }` map from the standard P8 JSON schema
 * emitted by `run-p8-benchmarks.mjs --json` and `ReportPerformanceV2HostMain.kt --json`
 * (`benchmark2_hashSnapshot` + `benchmark1_validateSnapshot`), enforcing internal
 * consistency between both arrays and `valid === true` on validation entries.
 */
function extractScaleDigests(data, label) {
  const hashEntries = Array.isArray(data.benchmark2_hashSnapshot) ? data.benchmark2_hashSnapshot : null;
  const valEntries = Array.isArray(data.benchmark1_validateSnapshot) ? data.benchmark1_validateSnapshot : null;

  if (!hashEntries && !valEntries) {
    if (data.digests && typeof data.digests === "object") {
      return data.digests;
    }
    console.error(
      `FAIL (${label}): missing benchmark2_hashSnapshot / benchmark1_validateSnapshot arrays in JSON output`
    );
    process.exit(1);
  }

  const hashByScale = new Map();
  if (hashEntries) {
    for (const row of hashEntries) {
      if (row && typeof row.students === "number") {
        hashByScale.set(row.students, row.contentHash);
      }
    }
  }

  const valByScale = new Map();
  if (valEntries) {
    for (const row of valEntries) {
      if (row && typeof row.students === "number") {
        if (row.valid !== true) {
          console.error(`FAIL (${label}) scale=${row.students}: benchmark1_validateSnapshot.valid is not true`);
          process.exit(1);
        }
        valByScale.set(row.students, row.contentHash);
      }
    }
  }

  const result = {};
  for (const n of scales) {
    const h = hashByScale.get(n);
    const v = valByScale.get(n);
    if (h && v && h !== v) {
      console.error(
        `FAIL (${label}) scale=${n}: internal digest mismatch between benchmark1_validateSnapshot (${v}) and benchmark2_hashSnapshot (${h})`
      );
      process.exit(1);
    }
    result[String(n)] = h ?? v ?? null;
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
  if (!shaRe.test(nHash || "") || !shaRe.test(kHash || "")) {
    console.error(`FAIL scale=${n}: missing or non-64-char SHA-256 (node=${nHash}, kotlin=${kHash})`);
    process.exit(1);
  }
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
      full64CharParity: true,
      digests: verifiedDigests,
    },
    null,
    2
  )
);
