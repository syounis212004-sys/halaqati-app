import fs from "node:fs";
import path from "node:path";
import {
  REPORT_TYPES,
  REQUIRED_PAYLOAD_KEYS,
  canonicalizeJcs,
  sha256Hex,
  hashSnapshot,
  canonicalRequestKey,
  normalizeDecimalString,
  exactLinesToCanonicalPages,
  validateSnapshot,
} from "./contracts.mjs";

const ZERO_HASH = "0".repeat(64);
const SCOPE_HASH = sha256Hex("scope:circle:c-synth-01");
const COV_HASH = sha256Hex("cov:synth:v2");

function baseSources() {
  return [
    {
      source: "sessions",
      required: true,
      state: "fresh",
      complete: true,
      knownEmpty: false,
      truncated: false,
      rowCount: 2,
      coverageDigest: COV_HASH,
      reasonCode: null,
      savedAt: "2026-12-06T12:00:00Z",
      readAt: "2026-12-06T12:00:01Z",
      version: "v2-rev-1",
    },
    {
      source: "roster",
      required: true,
      state: "fresh",
      complete: true,
      knownEmpty: false,
      truncated: false,
      rowCount: 1,
      coverageDigest: COV_HASH,
      reasonCode: null,
      savedAt: "2026-12-06T12:00:00Z",
      readAt: "2026-12-06T12:00:01Z",
      version: "v2-rev-1",
    },
  ];
}

function fullPayloadFor(reportType) {
  const keys = REQUIRED_PAYLOAD_KEYS[reportType] || [];
  const p = {};
  if (keys.includes("sessions")) {
    p.sessions = [
      { sessionKey: "M1", date: "2026-11-01", type: "regular", held: true, label: "اللقاء الأول", scopeKey: "C1" },
      { sessionKey: "M2", date: "2026-11-03", type: "regular", held: true, label: "اللقاء الثاني", scopeKey: "C1" },
    ];
  }
  if (keys.includes("recitationLog")) {
    p.recitationLog = [
      {
        entryKey: "E1",
        rowKey: "S1",
        sessionKey: "M1",
        activity: "sard",
        start: { surah: 114, ayah: 6 },
        end: { surah: 111, ayah: 1 },
        route: "reverse_surahs_forward_ayahs",
        pages: { state: "known", unit: "pages", value: exactLinesToCanonicalPages(7) },
        quality: { state: "known", unit: "percent", value: "90", denominator: "7", sampleCount: 1, evaluatedCount: 1 },
        mistakes: 1,
        prompts: 0,
        points: { state: "known", unit: "points", value: "10" },
      },
    ];
  }
  if (keys.includes("matrixCells")) {
    p.matrixCells = [
      {
        rowKey: "S1",
        sessionKey: "M1",
        expected: "yes",
        attendance: "present",
        entryKeys: keys.includes("recitationLog") ? ["E1"] : [],
        flags: [],
      },
      {
        rowKey: "S1",
        sessionKey: "M2",
        expected: "yes",
        attendance: "unrecorded",
        entryKeys: [],
        flags: [],
      },
    ];
  }
  if (keys.includes("planPhases")) {
    p.planPhases = [
      {
        rowKey: "S1",
        phaseKey: "PH-2026-11",
        activity: "new_hifz",
        from: "2026-11-01",
        to: "2026-11-30",
        frozenState: "none",
        metrics: {
          achievement_rate: { state: "known", unit: "percent", value: "100", denominator: "10" },
        },
      },
    ];
  }
  if (keys.includes("behaviorEvaluations")) {
    p.behaviorEvaluations = [
      {
        rowKey: "S1",
        evaluationKey: "B1",
        date: "2026-11-01",
        criterion: "الالتزام والانضباط",
        score: 5,
        note: reportType === "guardian" ? null : "ملاحظة تربوية مصرح بها",
      },
    ];
  }
  if (keys.includes("charts")) {
    p.charts = [
      {
        chartKey: "attendance_trend",
        kind: "bar",
        unit: "percent",
        series: [
          {
            seriesKey: "present_rate",
            points: [{ label: "الأسبوع 1", metric: { state: "known", unit: "percent", value: "85", denominator: "20" } }],
          },
        ],
      },
    ];
  }
  if (keys.includes("intervals")) {
    p.intervals = [
      {
        from: "2026-11-01",
        to: "2026-11-07",
        rowKey: "S1",
        metrics: {
          workload_pages: { state: "known", unit: "pages", value: exactLinesToCanonicalPages(4) },
        },
      },
    ];
  }
  if (keys.includes("pointEvents")) {
    p.pointEvents = [
      {
        rowKey: "S1",
        eventKey: "PT1",
        kind: "recitation",
        points: { state: "known", unit: "points", value: "15" },
        attribution: "scoped",
      },
    ];
  }
  if (keys.includes("outcomes")) {
    p.outcomes = [
      {
        rowKey: "S1",
        resultKey: "OUT1",
        status: "approved",
        metrics: {
          total_score: { state: "known", unit: "percent", value: "95", denominator: "100" },
        },
        reasonCodes: [],
        rank: 1,
      },
    ];
  }
  if (keys.includes("forecasts")) {
    p.forecasts = [
      {
        rowKey: "S1",
        activity: "new_hifz",
        state: "estimated",
        sampleCount: 5,
        remainingScheduledSessions: 4,
        value: { state: "estimated", unit: "pages", value: "12.5" },
        reasonCode: null,
      },
    ];
  }
  if (keys.includes("assessments")) {
    p.assessments = [
      {
        assessmentKey: "ASM1",
        rowKey: "S1",
        sessionKey: "M1",
        kind: "tajweed_oral",
        rubricVersion: "rubric-v1",
        metrics: {
          score: { state: "known", unit: "score_5", value: "4.5", sampleCount: 1, evaluatedCount: 1 },
        },
      },
    ];
  }
  return p;
}

function buildValidSnapshot(reportType) {
  const period = { from: "2026-11-01", to: "2026-11-30", timezone: "Asia/Gaza" };
  const sortSpec = { metricId: "achievement_rate", direction: "desc", tiePolicy: "competition" };
  const requestKey = canonicalRequestKey({
    reportType,
    scopeDigest: SCOPE_HASH,
    period,
    rosterMode: "historical",
    sortSpec,
    metricVersion: "v2.0",
  });
  const snap = {
    schemaVersion: 2,
    contractRevision: 2,
    reportType,
    engineVersion: "2.0.0-p0",
    metricVersion: "v2.0",
    mushafVersion: "qcf4-v2",
    permissionEpoch: "perm-epoch-1",
    requestKey,
    scopeDigest: SCOPE_HASH,
    createdAt: "2026-12-06T14:00:00Z",
    period,
    rosterMode: "historical",
    sortSpec,
    sources: baseSources(),
    state: "fresh",
    pendingLocalEdits: false,
    warnings: [],
    rows: [
      {
        rowKey: "S1",
        identity: {
          kind: "student",
          label: "طالب اختبار ١",
          category: "فتيان",
          track: "حفظ",
          membershipState: "active",
          historyKnown: true,
        },
        metrics: {
          attendance_rate: {
            state: "known",
            unit: "percent",
            value: "50",
            denominator: "2",
            sampleCount: 2,
            evaluatedCount: 1,
          },
        },
        rank: reportType === "guardian" ? null : 1,
      },
    ],
    metrics: {
      roster_count: { state: "known", unit: "count", value: "1" },
    },
    payload: fullPayloadFor(reportType),
    consistency: {
      state: "verified",
      method: "single_statement",
    },
    contentHash: ZERO_HASH,
  };
  snap.contentHash = hashSnapshot(snap);
  return snap;
}

function clone(x) {
  return JSON.parse(JSON.stringify(x));
}

function buildNegativeCases() {
  const base = buildValidSnapshot("recitation_matrix");
  const cases = [];

  {
    const s = clone(base);
    s.rows[0].metrics.attendance_rate.denominator = "0";
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-zero-denominator", expectedLayer: "both", snapshot: s });
  }
  {
    const s = clone(base);
    s.rows[0].rank = 0;
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-rank-zero", expectedLayer: "both", snapshot: s });
  }
  {
    const s = clone(base);
    s.sources[0].state = "partial";
    s.sources[0].complete = false;
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-partial-required-source-in-fresh", expectedLayer: "both", snapshot: s });
  }
  {
    const s = clone(base);
    s.consistency = { state: "unverified", method: "none" };
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-unverified-consistency-in-fresh", expectedLayer: "both", snapshot: s });
  }
  {
    const s = clone(base);
    delete s.payload.matrixCells;
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-missing-family-payload", expectedLayer: "both", snapshot: s });
  }
  {
    const s = clone(base);
    s.rows.push(clone(s.rows[0]));
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-duplicate-row-key", expectedLayer: "semantic", snapshot: s });
  }
  {
    const s = clone(base);
    s.payload.matrixCells[0].entryKeys = ["E_MISSING"];
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-broken-entry-fk", expectedLayer: "semantic", snapshot: s });
  }
  {
    const s = buildValidSnapshot("guardian");
    s.rows[0].rank = 1;
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-guardian-rank-leak", expectedLayer: "semantic", snapshot: s });
  }
  {
    const s = clone(base);
    s.period.from = "2026-12-01";
    s.period.to = "2026-11-01";
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-invalid-period-order", expectedLayer: "semantic", snapshot: s });
  }
  {
    const s = clone(base);
    s.rows[0].metrics.attendance_rate.sampleCount = 1;
    s.rows[0].metrics.attendance_rate.evaluatedCount = 3;
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-evaluated-gt-sample", expectedLayer: "semantic", snapshot: s });
  }
  {
    const s = clone(base);
    s.metrics.roster_count.value = "19.0";
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-non-canonical-decimal", expectedLayer: "both", snapshot: s });
  }
  {
    const s = clone(base);
    s.sources[0].knownEmpty = true;
    s.contentHash = hashSnapshot(s);
    cases.push({ id: "neg-known-empty-nonzero-rows", expectedLayer: "both", snapshot: s });
  }

  return cases;
}

const positiveSnapshots = {};
for (const rt of REPORT_TYPES) {
  const snap = buildValidSnapshot(rt);
  const res = validateSnapshot(snap);
  if (!res.valid) {
    console.error(`FAIL positive ${rt}:`, res.errors);
    process.exit(1);
  }
  positiveSnapshots[rt] = snap;
}

const invBase = clone(positiveSnapshots.recitation_matrix);
const invMut = clone(invBase);
invMut.createdAt = "2026-12-07T09:00:00Z";
invMut.engineVersion = "2.9.9-experimental";
invMut.state = "cached";
invMut.permissionEpoch = "perm-epoch-99";
invMut.consistency.method = "scoped_dependency_revision";
invMut.sources[0].state = "cached";
invMut.sources[0].savedAt = "2026-12-07T08:00:00Z";
invMut.sources[0].readAt = "2026-12-07T08:05:00Z";
invMut.sources[0].version = "v2-rev-999";
invMut.warnings.push({ code: "OP_CACHE_AGE", severity: "info", source: "sessions", rowKey: null, sessionKey: null });

const invBaseHash = hashSnapshot(invBase);
const invMutHash = hashSnapshot(invMut);
if (invBaseHash !== invMutHash) {
  console.error("FAIL invariance: operational metadata changed contentHash");
  process.exit(1);
}

const semMut = clone(invBase);
semMut.consistency.state = "conflict";
if (hashSnapshot(semMut) === invBaseHash) {
  console.error("FAIL sensitivity: consistency.state change did not alter contentHash");
  process.exit(1);
}

const decimalVectors = [
  { raw: "19.0", expected: "19" },
  { raw: "0.500", expected: "0.5" },
  { raw: "-0", expected: "0" },
  { raw: "-0.000", expected: "0" },
  { raw: "0007.2500", expected: "7.25" },
  { raw: "-12.340", expected: "-12.34" },
];
for (const dv of decimalVectors) {
  const got = normalizeDecimalString(dv.raw);
  if (got !== dv.expected) {
    console.error(`FAIL decimal ${dv.raw}: got ${got}, expected ${dv.expected}`);
    process.exit(1);
  }
}

const lineVectors = [
  { lines: 7, expected: "0.466666666667" },
  { lines: 2, expected: "0.133333333333" },
  { lines: 4, expected: "0.266666666667" },
  { lines: 12, expected: "0.8" },
  { lines: 15, expected: "1" },
  { lines: 142, expected: "9.466666666667" },
];
for (const lv of lineVectors) {
  const got = exactLinesToCanonicalPages(lv.lines);
  if (got !== lv.expected) {
    console.error(`FAIL lines ${lv.lines}: got ${got}, expected ${lv.expected}`);
    process.exit(1);
  }
}

const jcsRefObj = {
  "ب": "سطر ١\n\"مقتبس\"",
  "أ": "حلقاتي",
  "z": 1,
  "A": 2,
  "nested": { "b": true, "a": null },
};
const jcsRefCanonical = canonicalizeJcs(jcsRefObj);
const jcsRefSha256 = sha256Hex(jcsRefCanonical);

const negativeCases = buildNegativeCases();
for (const nc of negativeCases) {
  const res = validateSnapshot(nc.snapshot);
  if (res.valid) {
    console.error(`FAIL negative case ${nc.id} unexpectedly passed semantic validation`);
    process.exit(1);
  }
}

const outPath = process.argv[2] || path.resolve("out/p0-sandbox/p0-golden-vectors.json");
fs.mkdirSync(path.dirname(outPath), { recursive: true });
const bundle = {
  version: "p0-r2-golden-v1",
  generatedBy: "report-engine-v2-sandbox/node/verify-p0.mjs",
  reportFamilyCount: REPORT_TYPES.length,
  jcsReference: {
    canonicalJson: jcsRefCanonical,
    sha256: jcsRefSha256,
  },
  decimalVectors,
  lineVectors,
  invarianceCheck: {
    baseHash: invBaseHash,
    mutatedOperationalHash: invMutHash,
    semanticMutatedHash: hashSnapshot(semMut),
  },
  positiveSnapshots,
  negativeCases,
};

fs.writeFileSync(outPath, JSON.stringify(bundle, null, 2) + "\n", "utf8");
console.log(
  JSON.stringify(
    {
      status: "PASS",
      positiveFamiliesVerified: REPORT_TYPES.length,
      negativeCasesRejected: negativeCases.length,
      jcsRefSha256,
      invarianceMatched: invBaseHash === invMutHash,
      outPath,
    },
    null,
    2
  )
);
