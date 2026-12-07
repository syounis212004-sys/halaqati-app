#!/usr/bin/env node
/**
 * Report Engine V2 — P8 Isolated Performance Benchmark Suite (Node.js)
 *
 * Follows R2 `08-verification-release-ar.md`:
 *   - 5 warmup runs + 20 timed runs per benchmark case
 *   - Reports p50, p95, max latency (ms) and RSS / HeapUsed delta (MiB)
 *   - Synthetic student scales: 1, 3, 44, 121, 200 students with realistic Arabic
 *     names, 12 monthly sessions, matrixCells, and recitationLog entries
 *
 * Scope boundary (R2 O10):
 *   Measures pure contract validation, RFC 8785 JCS canonicalization + SHA-256,
 *   canonicalRequestKey throughput, and all-19-family contract sweeps in Node.js.
 *   Android device, WebView HTML-to-PDF, and PdfRenderer benchmarks are deferred
 *   until integration per R2 O10.
 *
 * Usage:
 *   node report-engine-v2-sandbox/perf/run-p8-benchmarks.mjs [--json out.json]
 */

import fs from "node:fs";
import os from "node:os";
import { performance } from "node:perf_hooks";
import {
  REPORT_TYPES,
  REQUIRED_PAYLOAD_KEYS,
  sha256Hex,
  hashSnapshot,
  canonicalRequestKey,
  exactLinesToCanonicalPages,
  validateSnapshot,
} from "../node/contracts.mjs";

const WARMUP_RUNS = 5;
const TIMED_RUNS = 20;
const STUDENT_SCALES = [1, 3, 44, 121, 200];
const SESSIONS_PER_MONTH = 12;
const REQUEST_KEY_BATCH_SIZE = 1000;

const FIRST_NAMES = [
  "محمد", "أحمد", "عبدالله", "عبدالرحمن", "عمر", "خالد", "يوسف", "إبراهيم",
  "أنس", "حمزة", "بلال", "زيد", "طارق", "سلمان", "معاذ", "صهيب",
  "فاطمة", "عائشة", "مريم", "خديجة", "حفصة", "زينب", "آمنة", "سارة",
];

const FATHER_NAMES = [
  "سمير", "يوسف", "محمود", "حسن", "علي", "سعيد", "ناصر", "كريم",
  "وليد", "ماجد", "جمال", "فؤاد", "رشيد", "توفيق", "صالح", "منصور",
];

const FAMILY_NAMES = [
  "النجار", "الأغا", "الفرا", "أبو شمالة", "الأسطل", "شراب", "المصري", "العقاد",
  "القدرة", "أبو دقة", "البردويل", "الحاج", "الخطيب", "الشاعر", "الدالي", "أبو عاصي",
];

const SESSION_DATES = [
  "2026-11-01", "2026-11-03", "2026-11-05", "2026-11-08",
  "2026-11-10", "2026-11-12", "2026-11-15", "2026-11-17",
  "2026-11-19", "2026-11-22", "2026-11-24", "2026-11-26",
];

const SCOPE_HASH = sha256Hex("scope:p8-perf:circle:c-synth-01");
const COV_HASH = sha256Hex("cov:p8-perf:v2");

function arabicName(index) {
  const f = FIRST_NAMES[index % FIRST_NAMES.length];
  const m = FATHER_NAMES[Math.floor(index / FIRST_NAMES.length) % FATHER_NAMES.length];
  const l = FAMILY_NAMES[Math.floor(index / 7) % FAMILY_NAMES.length];
  return `${f} ${m} ${l} (${index + 1})`;
}

function buildSessions() {
  return SESSION_DATES.map((date, idx) => ({
    sessionKey: `M${String(idx + 1).padStart(2, "0")}`,
    date,
    type: idx % 4 === 3 ? "review" : "regular",
    held: true,
    label: `اللقاء رقم ${idx + 1}`,
    scopeKey: "C1",
  }));
}

function buildRows(studentCount, reportType) {
  const rows = [];
  for (let i = 0; i < studentCount; i++) {
    const rowKey = `S${String(i + 1).padStart(3, "0")}`;
    const attendancePct = String(75 + (i % 26));
    const lines = 15 + ((i * 7) % 90);
    const row = {
      rowKey,
      identity: {
        kind: "student",
        label: arabicName(i),
        category: i % 2 === 0 ? "فتيان" : "أشبال",
        track: i % 5 === 0 ? "تلاوة" : "حفظ",
        membershipState: i % 19 === 18 ? "former" : "active",
        historyKnown: true,
      },
      metrics: {
        attendance_rate: {
          state: "known",
          unit: "percent",
          value: attendancePct,
          denominator: String(SESSIONS_PER_MONTH),
          sampleCount: SESSIONS_PER_MONTH,
          evaluatedCount: SESSIONS_PER_MONTH,
        },
        hifz_pages: {
          state: "known",
          unit: "pages",
          value: exactLinesToCanonicalPages(lines),
        },
        quality_avg: {
          state: "known",
          unit: "percent",
          value: String(82 + (i % 18)),
          denominator: String(lines),
          sampleCount: 10,
          evaluatedCount: 10,
        },
      },
    };
    if (reportType !== "guardian") {
      row.rank = i + 1;
    }
    rows.push(row);
  }
  return rows;
}

function buildPayloadFor(reportType, studentCount, sessions) {
  const keys = REQUIRED_PAYLOAD_KEYS[reportType] || [];
  const payload = {};

  if (keys.includes("sessions")) {
    payload.sessions = sessions;
  }

  const needRecitations = keys.includes("recitationLog");
  const needMatrix = keys.includes("matrixCells");

  const recitationLog = [];
  const matrixCells = [];

  if (needRecitations || needMatrix) {
    let entryCounter = 0;
    for (let sIdx = 0; sIdx < studentCount; sIdx++) {
      const rowKey = `S${String(sIdx + 1).padStart(3, "0")}`;
      for (let mIdx = 0; mIdx < sessions.length; mIdx++) {
        const sessionKey = sessions[mIdx].sessionKey;
        const absent = (sIdx + mIdx) % 11 === 0;
        const entryKeys = [];

        if (!absent && needRecitations) {
          // 1 recitation per attended session, plus a second review recitation every 3rd session
          // (~13.7 recitations per student/month => ~600 recitations at 44 students, matching R2 08 spec)
          const entriesThisSession = mIdx % 3 === 0 ? 2 : 1;
          for (let k = 0; k < entriesThisSession; k++) {
            entryCounter++;
            const entryKey = `E${String(entryCounter).padStart(5, "0")}`;
            entryKeys.push(entryKey);
            const lines = 5 + ((sIdx + mIdx + k) % 15);
            const surah = 114 - ((sIdx + mIdx + k) % 37);
            recitationLog.push({
              entryKey,
              rowKey,
              sessionKey,
              activity: k === 0 ? "new_hifz" : "review",
              start: { surah, ayah: 1 },
              end: { surah, ayah: 5 + (k % 3) },
              route: "forward_surahs_forward_ayahs",
              pages: {
                state: "known",
                unit: "pages",
                value: exactLinesToCanonicalPages(lines),
              },
              quality: {
                state: "known",
                unit: "percent",
                value: String(85 + ((sIdx + mIdx) % 16)),
                denominator: String(lines),
                sampleCount: 1,
                evaluatedCount: 1,
              },
              mistakes: (sIdx + mIdx) % 3,
              prompts: (sIdx + k) % 2,
              points: {
                state: "known",
                unit: "points",
                value: String(10 + ((sIdx + mIdx) % 6)),
              },
            });
          }
        }

        if (needMatrix) {
          matrixCells.push({
            rowKey,
            sessionKey,
            expected: "yes",
            attendance: absent ? "absent" : "present",
            entryKeys: needRecitations ? entryKeys : [],
            flags: absent ? ["excused"] : [],
          });
        }
      }
    }
  }

  if (needRecitations) payload.recitationLog = recitationLog;
  if (needMatrix) payload.matrixCells = matrixCells;

  if (keys.includes("planPhases")) {
    payload.planPhases = Array.from({ length: studentCount }, (_, i) => ({
      rowKey: `S${String(i + 1).padStart(3, "0")}`,
      phaseKey: `PH-2026-11-${String(i + 1).padStart(3, "0")}`,
      activity: "new_hifz",
      from: "2026-11-01",
      to: "2026-11-30",
      frozenState: "none",
      metrics: {
        achievement_rate: {
          state: "known",
          unit: "percent",
          value: String(80 + (i % 21)),
          denominator: "15",
        },
      },
    }));
  }

  if (keys.includes("behaviorEvaluations")) {
    payload.behaviorEvaluations = Array.from({ length: studentCount }, (_, i) => ({
      rowKey: `S${String(i + 1).padStart(3, "0")}`,
      evaluationKey: `B${String(i + 1).padStart(4, "0")}`,
      date: SESSION_DATES[i % SESSION_DATES.length],
      criterion: "الالتزام والانضباط",
      score: 4 + (i % 2),
      note: reportType === "guardian" ? null : "ملاحظة تربوية مصرح بها",
    }));
  }

  if (keys.includes("charts")) {
    payload.charts = [
      {
        chartKey: "attendance_trend",
        kind: "bar",
        unit: "percent",
        series: [
          {
            seriesKey: "present_rate",
            points: [
              { label: "الأسبوع 1", metric: { state: "known", unit: "percent", value: "88", denominator: String(studentCount) } },
              { label: "الأسبوع 2", metric: { state: "known", unit: "percent", value: "91", denominator: String(studentCount) } },
              { label: "الأسبوع 3", metric: { state: "known", unit: "percent", value: "89", denominator: String(studentCount) } },
              { label: "الأسبوع 4", metric: { state: "known", unit: "percent", value: "93", denominator: String(studentCount) } },
            ],
          },
        ],
      },
    ];
  }

  if (keys.includes("intervals")) {
    payload.intervals = Array.from({ length: studentCount }, (_, i) => ({
      from: "2026-11-01",
      to: "2026-11-07",
      rowKey: `S${String(i + 1).padStart(3, "0")}`,
      metrics: {
        workload_pages: {
          state: "known",
          unit: "pages",
          value: exactLinesToCanonicalPages(6 + (i % 10)),
        },
      },
    }));
  }

  if (keys.includes("pointEvents")) {
    payload.pointEvents = Array.from({ length: studentCount }, (_, i) => ({
      rowKey: `S${String(i + 1).padStart(3, "0")}`,
      eventKey: `PT${String(i + 1).padStart(4, "0")}`,
      kind: "recitation",
      points: { state: "known", unit: "points", value: String(15 + (i % 10)) },
      attribution: "scoped",
    }));
  }

  if (keys.includes("outcomes")) {
    payload.outcomes = Array.from({ length: studentCount }, (_, i) => ({
      rowKey: `S${String(i + 1).padStart(3, "0")}`,
      resultKey: `OUT${String(i + 1).padStart(4, "0")}`,
      status: "approved",
      metrics: {
        total_score: { state: "known", unit: "percent", value: String(85 + (i % 16)), denominator: "100" },
      },
      reasonCodes: [],
      rank: i + 1,
    }));
  }

  if (keys.includes("forecasts")) {
    payload.forecasts = Array.from({ length: studentCount }, (_, i) => ({
      rowKey: `S${String(i + 1).padStart(3, "0")}`,
      activity: "new_hifz",
      state: "estimated",
      sampleCount: 5,
      remainingScheduledSessions: 4,
      value: { state: "estimated", unit: "pages", value: "12.5" },
      reasonCode: null,
    }));
  }

  if (keys.includes("assessments")) {
    payload.assessments = Array.from({ length: studentCount }, (_, i) => ({
      assessmentKey: `ASM${String(i + 1).padStart(4, "0")}`,
      rowKey: `S${String(i + 1).padStart(3, "0")}`,
      sessionKey: sessions[i % sessions.length].sessionKey,
      kind: "tajweed_oral",
      rubricVersion: "rubric-v1",
      metrics: {
        score: { state: "known", unit: "score_5", value: "4.5", sampleCount: 1, evaluatedCount: 1 },
      },
    }));
  }

  return payload;
}

function buildSyntheticSnapshot(reportType, studentCount) {
  const period = { from: "2026-11-01", to: "2026-11-30", timezone: "Asia/Gaza" };
  const sortSpec = { metricId: "achievement_rate", direction: "desc", tiePolicy: "competition" };
  const sessions = buildSessions();
  const rows = buildRows(studentCount, reportType);
  const payload = buildPayloadFor(reportType, studentCount, sessions);

  const requestKey = canonicalRequestKey({
    reportType,
    scopeDigest: SCOPE_HASH,
    period,
    rosterMode: "historical",
    sortSpec,
    metricVersion: "v2.0",
  });

  const snapshot = {
    schemaVersion: 2,
    contractRevision: 2,
    reportType,
    engineVersion: "2.0.0-p8",
    metricVersion: "v2.0",
    mushafVersion: "qcf4-v2",
    permissionEpoch: "perm-epoch-p8",
    requestKey,
    scopeDigest: SCOPE_HASH,
    createdAt: "2026-12-07T18:00:00Z",
    period,
    rosterMode: "historical",
    sortSpec,
    sources: [
      {
        source: "sessions",
        required: true,
        state: "fresh",
        complete: true,
        knownEmpty: false,
        truncated: false,
        rowCount: sessions.length,
        coverageDigest: COV_HASH,
        reasonCode: null,
        savedAt: "2026-12-07T17:59:00Z",
        readAt: "2026-12-07T17:59:01Z",
        version: "v2-rev-p8",
      },
      {
        source: "roster",
        required: true,
        state: "fresh",
        complete: true,
        knownEmpty: false,
        truncated: false,
        rowCount: studentCount,
        coverageDigest: COV_HASH,
        reasonCode: null,
        savedAt: "2026-12-07T17:59:00Z",
        readAt: "2026-12-07T17:59:01Z",
        version: "v2-rev-p8",
      },
      {
        source: "recitations",
        required: true,
        state: "fresh",
        complete: true,
        knownEmpty: (payload.recitationLog?.length ?? 0) === 0,
        truncated: false,
        rowCount: payload.recitationLog?.length ?? 0,
        coverageDigest: COV_HASH,
        reasonCode: null,
        savedAt: "2026-12-07T17:59:00Z",
        readAt: "2026-12-07T17:59:01Z",
        version: "v2-rev-p8",
      },
    ],
    state: "fresh",
    pendingLocalEdits: false,
    warnings: [],
    rows,
    metrics: {
      student_count: { state: "known", unit: "count", value: String(studentCount) },
      held_sessions: { state: "known", unit: "count", value: String(sessions.length) },
      attendance_rate: {
        state: "known",
        unit: "percent",
        value: "90.9",
        denominator: String(studentCount * sessions.length),
        sampleCount: studentCount * sessions.length,
        evaluatedCount: studentCount * sessions.length,
      },
    },
    payload,
    consistency: { state: "verified", method: "single_statement" },
    contentHash: "0".repeat(64),
  };

  snapshot.contentHash = hashSnapshot(snapshot);
  const check = validateSnapshot(snapshot);
  if (!check.valid) {
    throw new Error(
      `Synthetic snapshot invalid (${reportType}, n=${studentCount}): ${check.errors.slice(0, 5).join("; ")}`
    );
  }
  return snapshot;
}

/**
 * Nearest-rank percentile on ascending sorted array.
 */
function percentile(sorted, p) {
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.ceil(p * sorted.length) - 1));
  return sorted[idx];
}

function round3(n) {
  return Math.round(n * 1000) / 1000;
}

function toMiB(bytes) {
  return round3(bytes / (1024 * 1024));
}

function measureBenchmark(name, fn) {
  for (let i = 0; i < WARMUP_RUNS; i++) {
    fn();
  }

  const memBefore = process.memoryUsage();
  let peakRss = memBefore.rss;
  let peakHeapUsed = memBefore.heapUsed;
  const durations = [];

  for (let i = 0; i < TIMED_RUNS; i++) {
    const t0 = performance.now();
    fn();
    const dt = performance.now() - t0;
    durations.push(dt);
    const cur = process.memoryUsage();
    if (cur.rss > peakRss) peakRss = cur.rss;
    if (cur.heapUsed > peakHeapUsed) peakHeapUsed = cur.heapUsed;
  }

  const memAfter = process.memoryUsage();
  const sorted = [...durations].sort((a, b) => a - b);
  const mean = durations.reduce((a, b) => a + b, 0) / durations.length;

  return {
    name,
    warmupRuns: WARMUP_RUNS,
    timedRuns: TIMED_RUNS,
    p50Ms: round3(percentile(sorted, 0.5)),
    p95Ms: round3(percentile(sorted, 0.95)),
    maxMs: round3(sorted[sorted.length - 1]),
    minMs: round3(sorted[0]),
    meanMs: round3(mean),
    rssDeltaMiB: toMiB(memAfter.rss - memBefore.rss),
    peakRssDeltaMiB: toMiB(peakRss - memBefore.rss),
    heapUsedDeltaMiB: toMiB(memAfter.heapUsed - memBefore.heapUsed),
    peakHeapUsedDeltaMiB: toMiB(peakHeapUsed - memBefore.heapUsed),
  };
}

function main() {
  const args = process.argv.slice(2);
  let jsonOutPath = null;
  for (let i = 0; i < args.length; i++) {
    if (args[i] === "--json" && args[i + 1]) {
      jsonOutPath = args[i + 1];
      i++;
    }
  }

  const results = {
    meta: {
      suite: "Report Engine V2 — P8 Isolated Performance Benchmark Suite (Node.js)",
      timestampUtc: new Date().toISOString(),
      nodeVersion: process.version,
      platform: `${os.platform()} ${os.arch()}`,
      cpuModel: os.cpus()[0]?.model ?? "unknown",
      cpuCores: os.cpus().length,
      totalMemGiB: round3(os.totalmem() / (1024 ** 3)),
      warmupRuns: WARMUP_RUNS,
      timedRuns: TIMED_RUNS,
      studentScales: STUDENT_SCALES,
      sessionsPerMonth: SESSIONS_PER_MONTH,
      deferredScope: "Android device, WebView HTML-to-PDF, and PdfRenderer benchmarks deferred until integration per R2 O10.",
    },
    benchmark1_validateSnapshot: [],
    benchmark2_hashSnapshot: [],
    benchmark3_canonicalRequestKey: null,
    benchmark4_all19FamiliesSweep: [],
  };

  // Pre-build recitation_matrix snapshots for Benchmarks 1 & 2
  const matrixSnapshots = new Map();
  for (const n of STUDENT_SCALES) {
    const snap = buildSyntheticSnapshot("recitation_matrix", n);
    const payloadBytes = Buffer.byteLength(JSON.stringify(snap), "utf8");
    matrixSnapshots.set(n, {
      snap,
      payloadBytes,
      sessionCount: snap.payload.sessions.length,
      matrixCellCount: snap.payload.matrixCells.length,
      recitationCount: snap.payload.recitationLog.length,
    });
  }

  // Benchmark 1: ReportSnapshot semantic validation (validateSnapshot)
  for (const n of STUDENT_SCALES) {
    const entry = matrixSnapshots.get(n);
    let lastValid = false;
    const stats = measureBenchmark(`validateSnapshot(n=${n})`, () => {
      const r = validateSnapshot(entry.snap);
      if (!r.valid) throw new Error(`Validation failed during benchmark: ${r.errors[0]}`);
      lastValid = r.valid;
    });
    results.benchmark1_validateSnapshot.push({
      students: n,
      sessions: entry.sessionCount,
      matrixCells: entry.matrixCellCount,
      recitations: entry.recitationCount,
      jsonBytes: entry.payloadBytes,
      valid: lastValid,
      ...stats,
    });
  }

  // Benchmark 2: RFC 8785 JCS canonicalization + SHA-256 (hashSnapshot)
  for (const n of STUDENT_SCALES) {
    const entry = matrixSnapshots.get(n);
    let lastHash = "";
    const stats = measureBenchmark(`hashSnapshot(n=${n})`, () => {
      lastHash = hashSnapshot(entry.snap);
      if (lastHash !== entry.snap.contentHash) {
        throw new Error(`Hash drift detected at n=${n}`);
      }
    });
    results.benchmark2_hashSnapshot.push({
      students: n,
      sessions: entry.sessionCount,
      matrixCells: entry.matrixCellCount,
      recitations: entry.recitationCount,
      jsonBytes: entry.payloadBytes,
      contentHashPrefix: lastHash.slice(0, 12),
      ...stats,
    });
  }

  // Benchmark 3: canonicalRequestKey throughput
  const requestTemplates = REPORT_TYPES.map((reportType, idx) => ({
    reportType,
    scopeDigest: SCOPE_HASH,
    period: { from: "2026-11-01", to: "2026-11-30", timezone: "Asia/Gaza" },
    rosterMode: idx % 2 === 0 ? "historical" : "active",
    sortSpec: { metricId: "achievement_rate", direction: "desc", tiePolicy: "competition" },
    metricVersion: "v2.0",
    filters: {
      track: idx % 3 === 0 ? "حفظ" : "تلاوة",
      category: "فتيان",
      circleLabel: `حلقة النور ${idx + 1}`,
      nested: { includeArchived: false, minSessions: 2 },
    },
  }));

  let lastReqKey = "";
  const reqStats = measureBenchmark(`canonicalRequestKey(${REQUEST_KEY_BATCH_SIZE} ops/run)`, () => {
    for (let i = 0; i < REQUEST_KEY_BATCH_SIZE; i++) {
      lastReqKey = canonicalRequestKey(requestTemplates[i % requestTemplates.length]);
    }
  });
  results.benchmark3_canonicalRequestKey = {
    opsPerRun: REQUEST_KEY_BATCH_SIZE,
    p50OpsPerSec: Math.round((REQUEST_KEY_BATCH_SIZE / reqStats.p50Ms) * 1000),
    p95OpsPerSec: Math.round((REQUEST_KEY_BATCH_SIZE / reqStats.p95Ms) * 1000),
    p50UsPerOp: round3((reqStats.p50Ms * 1000) / REQUEST_KEY_BATCH_SIZE),
    p95UsPerOp: round3((reqStats.p95Ms * 1000) / REQUEST_KEY_BATCH_SIZE),
    sampleKeyPrefix: lastReqKey.slice(0, 12),
    ...reqStats,
  };

  // Benchmark 4: All-19-family full contract validation + hashing sweep
  for (const n of STUDENT_SCALES) {
    const familySnapshots = REPORT_TYPES.map((rt) => buildSyntheticSnapshot(rt, n));
    const totalJsonBytes = familySnapshots.reduce(
      (acc, s) => acc + Buffer.byteLength(JSON.stringify(s), "utf8"),
      0
    );
    const stats = measureBenchmark(`all19Sweep(n=${n})`, () => {
      for (const snap of familySnapshots) {
        const h = hashSnapshot(snap);
        if (h !== snap.contentHash) throw new Error(`Sweep hash mismatch on ${snap.reportType}`);
        const v = validateSnapshot(snap);
        if (!v.valid) throw new Error(`Sweep validation failed on ${snap.reportType}: ${v.errors[0]}`);
      }
    });
    results.benchmark4_all19FamiliesSweep.push({
      students: n,
      families: familySnapshots.length,
      totalJsonBytes,
      ...stats,
    });
  }

  if (jsonOutPath) {
    fs.writeFileSync(jsonOutPath, JSON.stringify(results, null, 2) + "\n", "utf8");
  }

  // Print human-readable summary tables
  console.log("=== Report Engine V2 — P8 Isolated Performance Benchmarks (Node.js) ===");
  console.log(
    `Runtime: Node ${results.meta.nodeVersion} | ${results.meta.platform} | ${results.meta.cpuModel} (${results.meta.cpuCores} cores)`
  );
  console.log(`Protocol: ${WARMUP_RUNS} warmup + ${TIMED_RUNS} timed runs (nearest-rank p50/p95)`);
  console.log("");

  console.log("--- Benchmark 1: ReportSnapshot Semantic Validation (validateSnapshot) ---");
  console.table(
    results.benchmark1_validateSnapshot.map((r) => ({
      students: r.students,
      recitations: r.recitations,
      matrixCells: r.matrixCells,
      jsonKiB: round3(r.jsonBytes / 1024),
      p50_ms: r.p50Ms,
      p95_ms: r.p95Ms,
      max_ms: r.maxMs,
      rssDelta_MiB: r.rssDeltaMiB,
      peakHeapDelta_MiB: r.peakHeapUsedDeltaMiB,
    }))
  );

  console.log("--- Benchmark 2: RFC 8785 JCS Canonicalization + SHA-256 (hashSnapshot) ---");
  console.table(
    results.benchmark2_hashSnapshot.map((r) => ({
      students: r.students,
      recitations: r.recitations,
      jsonKiB: round3(r.jsonBytes / 1024),
      p50_ms: r.p50Ms,
      p95_ms: r.p95Ms,
      max_ms: r.maxMs,
      rssDelta_MiB: r.rssDeltaMiB,
      peakHeapDelta_MiB: r.peakHeapUsedDeltaMiB,
    }))
  );

  console.log("--- Benchmark 3: canonicalRequestKey Throughput (1,000 ops/run) ---");
  console.table([
    {
      opsPerRun: results.benchmark3_canonicalRequestKey.opsPerRun,
      p50_ms: results.benchmark3_canonicalRequestKey.p50Ms,
      p95_ms: results.benchmark3_canonicalRequestKey.p95Ms,
      max_ms: results.benchmark3_canonicalRequestKey.maxMs,
      p50_ops_sec: results.benchmark3_canonicalRequestKey.p50OpsPerSec,
      p95_ops_sec: results.benchmark3_canonicalRequestKey.p95OpsPerSec,
      p50_us_op: results.benchmark3_canonicalRequestKey.p50UsPerOp,
      rssDelta_MiB: results.benchmark3_canonicalRequestKey.rssDeltaMiB,
      peakHeapDelta_MiB: results.benchmark3_canonicalRequestKey.peakHeapUsedDeltaMiB,
    },
  ]);

  console.log("--- Benchmark 4: All-19-Family Full Contract Validation + Hashing Sweep ---");
  console.table(
    results.benchmark4_all19FamiliesSweep.map((r) => ({
      students: r.students,
      families: r.families,
      totalJsonKiB: round3(r.totalJsonBytes / 1024),
      p50_ms: r.p50Ms,
      p95_ms: r.p95Ms,
      max_ms: r.maxMs,
      rssDelta_MiB: r.rssDeltaMiB,
      peakHeapDelta_MiB: r.peakHeapUsedDeltaMiB,
    }))
  );
}

main();
