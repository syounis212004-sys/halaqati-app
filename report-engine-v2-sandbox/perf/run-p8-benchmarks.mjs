#!/usr/bin/env node
/**
 * Report Engine V2 — P8 Isolated Performance Benchmark Suite (Node.js)
 *
 * Follows R2 `08-verification-release-ar.md`:
 *   - 5 warmup runs + 20 timed runs per benchmark case
 *   - Reports p50, p95, max latency (ms) and explicit RSS / heapUsed sampling (MiB)
 *   - Synthetic student scales: 1, 3, 44, 121, 200 students with realistic Arabic
 *     names, 12 monthly sessions, matrixCells, and recitationLog entries using
 *     100% valid Hafs/Madinah Quran surah/ayah coordinates (verified against
 *     QuranMetadata.kt ayahCounts)
 *   - Emits FULL 64-character lowercase hex SHA-256 digests for bit-for-bit
 *     cross-runtime parity verification against Kotlin JVM
 *
 * Scope boundary (R2 O10):
 *   Measures pure contract validation, RFC 8785 JCS canonicalization + SHA-256,
 *   canonicalRequestKey throughput, and all-19-family contract validation sweeps
 *   in Node.js. Actual XLSX/DOCX/PDF export timing, low-memory Android device
 *   (minSdk 23 & Android 16) ART profiling, and throttled network (300 KB/s,
 *   200 ms RTT) benchmarks remain deferred until cross-track integration (O10).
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

/**
 * Strictly valid Hafs/Madinah surah ayah counts verified against
 * `source/app/src/main/java/com/mohammedsamir/halaqati/quran/QuranMetadata.kt`.
 * Every synthetic recitation range satisfies 1 <= start.ayah <= end.ayah <= maxAyah.
 * Note: `pages` values in this contract-level benchmark are synthetic canonical
 * decimals (not computed by a P2 Mushaf page-range oracle).
 */
const VALID_SURAH_POOL = [
  { surah: 2, maxAyah: 286 },   // البقرة
  { surah: 18, maxAyah: 110 },  // الكهف
  { surah: 36, maxAyah: 83 },   // يس
  { surah: 67, maxAyah: 30 },   // الملك
  { surah: 78, maxAyah: 40 },   // النبأ
  { surah: 79, maxAyah: 46 },   // النازعات
  { surah: 80, maxAyah: 42 },   // عبس
  { surah: 87, maxAyah: 19 },   // الأعلى
  { surah: 89, maxAyah: 30 },   // الفجر
  { surah: 96, maxAyah: 19 },   // العلق
  { surah: 112, maxAyah: 4 },   // الإخلاص
  { surah: 113, maxAyah: 5 },   // الفلق
  { surah: 114, maxAyah: 6 },   // الناس
];

const SINGLE_STUDENT_FAMILIES = new Set(["guardian", "individual"]);

// Pinned full 64-char SHA-256 digests verified bit-for-bit against Kotlin JVM ReportPerformanceV2BenchmarkTest
const EXPECTED_MATRIX_SHA256 = {
  1: "ae4f974ff993c5f4f11b198d21ebef176b6f9b9cf8aefba7dcd6f204c080033e",
  3: "9ead8c87f86cd7a1906548885f299cf8ed68db0c86f0124bc56650665bb1a9ed",
  44: "ec71051675ce449e512321c1e2cf8b3e72ac3e3869b6baf60f98aafd6719e449",
  121: "e1de474c5861fabc0056539e1f69d98d825c8d87f3fa534b87eb3601f17eaf9f",
  200: "4ed9f510d6b70be5bb978ff717204e4cd519126ac1d775b925c3d9023489e03c",
};

const SCOPE_HASH = sha256Hex("scope:p8-perf:circle:c-synth-01");
const COV_HASH = sha256Hex("cov:p8-perf:v2");

function arabicName(index) {
  const f = FIRST_NAMES[index % FIRST_NAMES.length];
  const m = FATHER_NAMES[Math.floor(index / FIRST_NAMES.length) % FATHER_NAMES.length];
  const l = FAMILY_NAMES[Math.floor(index / 7) % FAMILY_NAMES.length];
  return `${f} ${m} ${l} (${index + 1})`;
}

function buildValidQuranRange(sIdx, mIdx, k) {
  const spec = VALID_SURAH_POOL[(sIdx + mIdx + k) % VALID_SURAH_POOL.length];
  const span = Math.min(4 + (k % 3), spec.maxAyah);
  const maxStart = spec.maxAyah - span + 1;
  const startAyah = 1 + ((sIdx * 3 + mIdx) % maxStart);
  const endAyah = startAyah + span - 1;
  if (startAyah < 1 || endAyah < startAyah || endAyah > spec.maxAyah) {
    throw new Error(`Invalid Quran range generated: ${spec.surah}:${startAyah}-${endAyah} (max=${spec.maxAyah})`);
  }
  return { surah: spec.surah, startAyah, endAyah };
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
          // (~14.5 recitations per student/month => 640 recitations at 44 students, matching R2 08 spec)
          const entriesThisSession = mIdx % 3 === 0 ? 2 : 1;
          for (let k = 0; k < entriesThisSession; k++) {
            entryCounter++;
            const entryKey = `E${String(entryCounter).padStart(5, "0")}`;
            entryKeys.push(entryKey);
            const lines = 5 + ((sIdx + mIdx + k) % 15);
            const quranRange = buildValidQuranRange(sIdx, mIdx, k);
            recitationLog.push({
              entryKey,
              rowKey,
              sessionKey,
              activity: k === 0 ? "new_hifz" : "review",
              start: { surah: quranRange.surah, ayah: quranRange.startAyah },
              end: { surah: quranRange.surah, ayah: quranRange.endAyah },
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
  // Guardian and individual families are strictly single-student scoped without cohort metrics.
  const isSingleStudent = SINGLE_STUDENT_FAMILIES.has(reportType);
  const effectiveStudentCount = isSingleStudent ? 1 : studentCount;

  const period = { from: "2026-11-01", to: "2026-11-30", timezone: "Asia/Gaza" };
  const sortSpec = { metricId: "achievement_rate", direction: "desc", tiePolicy: "competition" };
  const sessions = buildSessions();
  const rows = buildRows(effectiveStudentCount, reportType);
  const payload = buildPayloadFor(reportType, effectiveStudentCount, sessions);

  const requestKey = canonicalRequestKey({
    reportType,
    scopeDigest: SCOPE_HASH,
    period,
    rosterMode: "historical",
    sortSpec,
    metricVersion: "v2.0",
  });

  const snapshotMetrics = isSingleStudent
    ? {
        held_sessions: { state: "known", unit: "count", value: String(sessions.length) },
        attendance_rate: {
          state: "known",
          unit: "percent",
          value: "91.67",
          denominator: String(sessions.length),
          sampleCount: sessions.length,
          evaluatedCount: sessions.length,
        },
      }
    : {
        student_count: { state: "known", unit: "count", value: String(effectiveStudentCount) },
        held_sessions: { state: "known", unit: "count", value: String(sessions.length) },
        attendance_rate: {
          state: "known",
          unit: "percent",
          value: "90.9",
          denominator: String(effectiveStudentCount * sessions.length),
          sampleCount: effectiveStudentCount * sessions.length,
          evaluatedCount: effectiveStudentCount * sessions.length,
        },
      };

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
        rowCount: effectiveStudentCount,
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
    metrics: snapshotMetrics,
    payload,
    consistency: { state: "verified", method: "single_statement" },
    contentHash: "0".repeat(64),
  };

  snapshot.contentHash = hashSnapshot(snapshot);
  const check = validateSnapshot(snapshot);
  if (!check.valid) {
    throw new Error(
      `Synthetic snapshot invalid (${reportType}, n=${effectiveStudentCount}): ${check.errors.slice(0, 5).join("; ")}`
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

/**
 * Measures latency and explicit Node.js RSS + V8 heapUsed high-water marks
 * sampled before and after every timed iteration.
 * Note: V8 GC may reclaim transient allocations mid-iteration, so peakRssMiB and
 * peakHeapUsedMiB represent observed Node.js process/heap high-water marks (not
 * Android PSS/RSS).
 */
function measureBenchmark(name, fn) {
  for (let i = 0; i < WARMUP_RUNS; i++) {
    fn();
  }

  const memBefore = process.memoryUsage();
  let peakRss = memBefore.rss;
  let peakHeapUsed = memBefore.heapUsed;
  const durations = [];

  for (let i = 0; i < TIMED_RUNS; i++) {
    const pre = process.memoryUsage();
    if (pre.rss > peakRss) peakRss = pre.rss;
    if (pre.heapUsed > peakHeapUsed) peakHeapUsed = pre.heapUsed;

    const t0 = performance.now();
    fn();
    const dt = performance.now() - t0;
    durations.push(dt);

    const post = process.memoryUsage();
    if (post.rss > peakRss) peakRss = post.rss;
    if (post.heapUsed > peakHeapUsed) peakHeapUsed = post.heapUsed;
  }

  const memAfter = process.memoryUsage();
  if (memAfter.rss > peakRss) peakRss = memAfter.rss;
  if (memAfter.heapUsed > peakHeapUsed) peakHeapUsed = memAfter.heapUsed;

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
    rawDurationsMs: durations.map(round3),
    rssBeforeMiB: toMiB(memBefore.rss),
    rssAfterMiB: toMiB(memAfter.rss),
    peakRssMiB: toMiB(peakRss),
    heapUsedBeforeMiB: toMiB(memBefore.heapUsed),
    heapUsedAfterMiB: toMiB(memAfter.heapUsed),
    peakHeapUsedMiB: toMiB(peakHeapUsed),
    peakHeapAboveStartMiB: toMiB(Math.max(0, peakHeapUsed - memBefore.heapUsed)),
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
      quranCoordinatePolicy: "100% valid Hafs/Madinah surah/ayah ranges verified against QuranMetadata.kt; pages values are synthetic canonical decimals (P2 page-range oracle not measured here).",
      memoryMethodology: "Explicit process.memoryUsage() rss + heapUsed sampling before and after each timed iteration (desktop V8 high-water marks; distinct from Android ART PSS/RSS budget <= 64 MiB).",
      deferredScope: "Actual XLSX/DOCX/PDF export timing, low-memory Android device (minSdk 23 & Android 16) ART profiling, throttled network (300 KB/s, 200 ms RTT), WebView HTML-to-PDF, PdfRenderer, and 10k-row bounded reject integration tests remain deferred until cross-track integration per R2 O10.",
    },
    benchmark1_validateSnapshot: [],
    benchmark2_hashSnapshot: [],
    benchmark3_canonicalRequestKey: null,
    benchmark4_all19FamiliesValidateSweep: [],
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

  // Benchmark 1: ReportSnapshot semantic validation (validateSnapshot — includes internal hashSnapshot)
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
      contentHash: entry.snap.contentHash,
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
      const pinned = EXPECTED_MATRIX_SHA256[n];
      if (lastHash.length !== 64 || lastHash !== entry.snap.contentHash || (pinned && lastHash !== pinned)) {
        throw new Error(`Full 64-char SHA-256 parity drift at n=${n}: got ${lastHash}, expected ${pinned ?? entry.snap.contentHash}`);
      }
    });
    results.benchmark2_hashSnapshot.push({
      students: n,
      sessions: entry.sessionCount,
      matrixCells: entry.matrixCellCount,
      recitations: entry.recitationCount,
      jsonBytes: entry.payloadBytes,
      contentHash: lastHash,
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
    sampleRequestKey: lastReqKey,
    ...reqStats,
  };

  // Benchmark 4: All-19-family full contract validation sweep (validateSnapshot includes internal hashSnapshot;
  // guardian and individual use single-student authorized fixtures with no cohort metrics)
  for (const n of STUDENT_SCALES) {
    const familySnapshots = REPORT_TYPES.map((rt) => buildSyntheticSnapshot(rt, n));
    const totalJsonBytes = familySnapshots.reduce(
      (acc, s) => acc + Buffer.byteLength(JSON.stringify(s), "utf8"),
      0
    );
    const familyHashes = Object.fromEntries(familySnapshots.map((s) => [s.reportType, s.contentHash]));
    const stats = measureBenchmark(`all19ValidateSweep(n=${n})`, () => {
      for (const snap of familySnapshots) {
        const v = validateSnapshot(snap);
        if (!v.valid) throw new Error(`Sweep validation failed on ${snap.reportType}: ${v.errors[0]}`);
      }
    });
    results.benchmark4_all19FamiliesValidateSweep.push({
      students: n,
      families: familySnapshots.length,
      singleStudentScopedFamilies: [...SINGLE_STUDENT_FAMILIES],
      totalJsonBytes,
      familyHashes,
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

  console.log("--- Benchmark 1: ReportSnapshot Semantic Validation (validateSnapshot, includes internal hashSnapshot) ---");
  console.table(
    results.benchmark1_validateSnapshot.map((r) => ({
      students: r.students,
      recitations: r.recitations,
      matrixCells: r.matrixCells,
      jsonKiB: round3(r.jsonBytes / 1024),
      p50_ms: r.p50Ms,
      p95_ms: r.p95Ms,
      max_ms: r.maxMs,
      peakRss_MiB: r.peakRssMiB,
      peakHeap_MiB: r.peakHeapUsedMiB,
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
      peakRss_MiB: r.peakRssMiB,
      peakHeap_MiB: r.peakHeapUsedMiB,
    }))
  );

  console.log("--- Full 64-char SHA-256 Digests (recitation_matrix) ---");
  for (const r of results.benchmark2_hashSnapshot) {
    console.log(`P8_NODE_SHA256 | students=${r.students} | sha256=${r.contentHash}`);
  }
  console.log("");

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
      peakRss_MiB: results.benchmark3_canonicalRequestKey.peakRssMiB,
      peakHeap_MiB: results.benchmark3_canonicalRequestKey.peakHeapUsedMiB,
    },
  ]);

  console.log("--- Benchmark 4: All-19-Family Contract Validation Sweep (validateSnapshot; guardian & individual single-student scoped) ---");
  console.table(
    results.benchmark4_all19FamiliesValidateSweep.map((r) => ({
      students: r.students,
      families: r.families,
      totalJsonKiB: round3(r.totalJsonBytes / 1024),
      p50_ms: r.p50Ms,
      p95_ms: r.p95Ms,
      max_ms: r.maxMs,
      peakRss_MiB: r.peakRssMiB,
      peakHeap_MiB: r.peakHeapUsedMiB,
    }))
  );
}

main();
