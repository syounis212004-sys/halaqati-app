import crypto from "node:crypto";

export const REPORT_TYPES = [
  "summary_compact",
  "summary_analytic",
  "recitation_matrix",
  "recitation_log",
  "weekly",
  "monthly",
  "plans",
  "individual",
  "guardian",
  "student_trend",
  "attendance",
  "behavior_individual",
  "behavior_group",
  "points",
  "leaders",
  "awards",
  "program",
  "course_completion",
  "competition",
];

export const REQUIRED_PAYLOAD_KEYS = {
  summary_compact: ["sessions"],
  summary_analytic: ["sessions", "intervals", "charts"],
  recitation_matrix: ["sessions", "matrixCells", "recitationLog"],
  recitation_log: ["sessions", "recitationLog"],
  weekly: ["intervals", "planPhases"],
  monthly: ["intervals", "planPhases"],
  plans: ["planPhases", "forecasts"],
  individual: ["sessions", "recitationLog", "planPhases", "behaviorEvaluations", "pointEvents"],
  guardian: ["sessions", "recitationLog", "planPhases", "behaviorEvaluations"],
  student_trend: ["intervals"],
  attendance: ["sessions", "matrixCells"],
  behavior_individual: ["behaviorEvaluations"],
  behavior_group: ["behaviorEvaluations"],
  points: ["pointEvents"],
  leaders: ["outcomes"],
  awards: ["outcomes"],
  program: ["sessions", "recitationLog", "outcomes", "assessments"],
  course_completion: ["outcomes", "sessions", "assessments"],
  competition: ["outcomes"],
};

const CANONICAL_DECIMAL_RE = /^(?:0|-?(?:[1-9][0-9]*(?:\.[0-9]*[1-9])?|0\.[0-9]*[1-9]))$/;
const POSITIVE_CANONICAL_DECIMAL_RE = /^(?:[1-9][0-9]*(?:\.[0-9]*[1-9])?|0\.[0-9]*[1-9])$/;
const SHA256_RE = /^[0-9a-f]{64}$/;
const ISO_DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

export function assertNoUnpairedSurrogates(str) {
  for (let i = 0; i < str.length; i++) {
    const code = str.charCodeAt(i);
    if (code >= 0xd800 && code <= 0xdbff) {
      if (i + 1 >= str.length) throw new Error("Unpaired high surrogate");
      const next = str.charCodeAt(i + 1);
      if (next < 0xdc00 || next > 0xdfff) throw new Error("Unpaired high surrogate");
      i++;
    } else if (code >= 0xdc00 && code <= 0xdfff) {
      throw new Error("Unpaired low surrogate");
    }
  }
}

export function normalizeDecimalString(raw) {
  if (typeof raw !== "string") throw new Error("Decimal input must be string");
  const trimmed = raw.trim();
  if (!/^-?[0-9]+(?:\.[0-9]+)?$/.test(trimmed)) {
    throw new Error(`Invalid decimal string: ${raw}`);
  }
  const negative = trimmed.startsWith("-");
  const unsigned = negative ? trimmed.slice(1) : trimmed;
  let [intPart, fracPart = ""] = unsigned.split(".");
  intPart = intPart.replace(/^0+/, "") || "0";
  fracPart = fracPart.replace(/0+$/, "");
  if (intPart === "0" && fracPart === "") return "0";
  const sign = negative ? "-" : "";
  return fracPart ? `${sign}${intPart}.${fracPart}` : `${sign}${intPart}`;
}

export function exactLinesToCanonicalPages(lines, linesPerPage = 15n) {
  const n = BigInt(lines);
  const d = BigInt(linesPerPage);
  if (d <= 0n) throw new Error("linesPerPage must be positive");
  const negative = n < 0n;
  const absN = negative ? -n : n;
  const scale = 10n ** 12n;
  const scaled = (absN * scale * 2n + d) / (2n * d);
  const intPart = scaled / scale;
  const fracRaw = (scaled % scale).toString().padStart(12, "0").replace(/0+$/, "");
  if (intPart === 0n && fracRaw === "") return "0";
  const sign = negative ? "-" : "";
  return fracRaw ? `${sign}${intPart.toString()}.${fracRaw}` : `${sign}${intPart.toString()}`;
}

export function compareUtf16(a, b) {
  const len = Math.min(a.length, b.length);
  for (let i = 0; i < len; i++) {
    const diff = a.charCodeAt(i) - b.charCodeAt(i);
    if (diff !== 0) return diff;
  }
  return a.length - b.length;
}

export function canonicalizeJcs(value) {
  if (value === null) return "null";
  const t = typeof value;
  if (t === "boolean") return value ? "true" : "false";
  if (t === "number") {
    if (!Number.isInteger(value) || !Number.isSafeInteger(value)) {
      throw new Error(`Non-safe or non-integer number not permitted in canonical JSON: ${value}`);
    }
    return Object.is(value, -0) ? "0" : String(value);
  }
  if (t === "string") {
    assertNoUnpairedSurrogates(value);
    return JSON.stringify(value);
  }
  if (Array.isArray(value)) {
    return "[" + value.map((item) => canonicalizeJcs(item)).join(",") + "]";
  }
  if (t === "object") {
    const keys = Object.keys(value)
      .filter((k) => value[k] !== undefined)
      .sort(compareUtf16);
    return (
      "{" +
      keys
        .map((k) => {
          assertNoUnpairedSurrogates(k);
          return `${JSON.stringify(k)}:${canonicalizeJcs(value[k])}`;
        })
        .join(",") +
      "}"
    );
  }
  throw new Error(`Unsupported value type in JCS: ${t}`);
}

export function sha256Hex(utf8String) {
  return crypto.createHash("sha256").update(utf8String, "utf8").digest("hex");
}

function tupleCompare(fields) {
  return (a, b) => {
    for (const fn of fields) {
      const av = fn(a) ?? "";
      const bv = fn(b) ?? "";
      const c = compareUtf16(String(av), String(bv));
      if (c !== 0) return c;
    }
    return 0;
  };
}

function stripUndefined(obj) {
  if (Array.isArray(obj)) return obj.map(stripUndefined);
  if (obj && typeof obj === "object") {
    const out = {};
    for (const [k, v] of Object.entries(obj)) {
      if (v !== undefined) out[k] = stripUndefined(v);
    }
    return out;
  }
  return obj;
}

export function buildSemanticProjection(snapshot) {
  const sortedSources = [...snapshot.sources]
    .map((s) => ({
      source: s.source,
      required: s.required,
      complete: s.complete,
      knownEmpty: s.knownEmpty,
      truncated: s.truncated,
      rowCount: s.rowCount,
      coverageDigest: s.coverageDigest,
      reasonCode: s.reasonCode,
    }))
    .sort(tupleCompare([(s) => s.source]));

  const sortedWarnings = [...snapshot.warnings]
    .filter((w) => !w.code.startsWith("OP_"))
    .map((w) => stripUndefined({
      code: w.code,
      severity: w.severity,
      source: w.source,
      rowKey: w.rowKey,
      sessionKey: w.sessionKey,
    }))
    .sort(
      tupleCompare([
        (w) => w.code,
        (w) => w.severity,
        (w) => w.source ?? "",
        (w) => w.rowKey ?? "",
        (w) => w.sessionKey ?? "",
      ])
    );

  const payload = {};
  const p = snapshot.payload || {};
  if (p.sessions !== undefined) {
    payload.sessions = [...p.sessions]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.date, (x) => x.sessionKey]));
  }
  if (p.matrixCells !== undefined) {
    payload.matrixCells = [...p.matrixCells]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.rowKey, (x) => x.sessionKey]));
  }
  if (p.recitationLog !== undefined) {
    payload.recitationLog = [...p.recitationLog]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.sessionKey, (x) => x.rowKey, (x) => x.entryKey]));
  }
  if (p.planPhases !== undefined) {
    payload.planPhases = [...p.planPhases]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.rowKey, (x) => x.from, (x) => x.phaseKey]));
  }
  if (p.behaviorEvaluations !== undefined) {
    payload.behaviorEvaluations = [...p.behaviorEvaluations]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.rowKey, (x) => x.date, (x) => x.evaluationKey]));
  }
  if (p.charts !== undefined) {
    payload.charts = [...p.charts]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.chartKey]));
  }
  if (p.intervals !== undefined) {
    payload.intervals = [...p.intervals]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.from, (x) => x.to, (x) => x.rowKey ?? ""]));
  }
  if (p.pointEvents !== undefined) {
    payload.pointEvents = [...p.pointEvents]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.rowKey, (x) => x.eventKey]));
  }
  if (p.outcomes !== undefined) {
    payload.outcomes = [...p.outcomes]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.rowKey, (x) => x.resultKey]));
  }
  if (p.forecasts !== undefined) {
    payload.forecasts = [...p.forecasts]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.rowKey, (x) => x.activity]));
  }
  if (p.assessments !== undefined) {
    payload.assessments = [...p.assessments]
      .map(stripUndefined)
      .sort(tupleCompare([(x) => x.assessmentKey]));
  }

  return stripUndefined({
    schemaVersion: snapshot.schemaVersion,
    contractRevision: snapshot.contractRevision,
    reportType: snapshot.reportType,
    metricVersion: snapshot.metricVersion,
    mushafVersion: snapshot.mushafVersion,
    scopeDigest: snapshot.scopeDigest,
    period: snapshot.period,
    rosterMode: snapshot.rosterMode,
    sortSpec: snapshot.sortSpec,
    pendingLocalEdits: snapshot.pendingLocalEdits,
    consistency: { state: snapshot.consistency.state },
    sources: sortedSources,
    warnings: sortedWarnings,
    rows: snapshot.rows.map(stripUndefined),
    metrics: stripUndefined(snapshot.metrics),
    payload,
  });
}

export function hashSnapshot(snapshot) {
  const projection = buildSemanticProjection(snapshot);
  return sha256Hex(canonicalizeJcs(projection));
}

export function canonicalRequestKey(request) {
  const normalized = stripUndefined({
    reportType: request.reportType,
    scopeDigest: request.scopeDigest,
    period: request.period,
    rosterMode: request.rosterMode,
    sortSpec: request.sortSpec,
    filters: request.filters || {},
    metricVersion: request.metricVersion,
  });
  return sha256Hex(canonicalizeJcs(normalized));
}

function validateMetric(metric, path, errors) {
  if (!metric || typeof metric !== "object") {
    errors.push(`${path}: metric must be object`);
    return;
  }
  const validStates = new Set(["known", "estimated", "not_applicable", "unknown", "missing", "truncated"]);
  if (!validStates.has(metric.state)) {
    errors.push(`${path}: invalid metric state ${metric.state}`);
  }
  if (!metric.unit || typeof metric.unit !== "string") {
    errors.push(`${path}: unit required`);
  }
  const isKnownOrEst = metric.state === "known" || metric.state === "estimated";
  if (isKnownOrEst) {
    if (typeof metric.value !== "string" || !CANONICAL_DECIMAL_RE.test(metric.value)) {
      errors.push(`${path}: known/estimated metric requires canonical decimal value`);
    }
  } else if (metric.value !== null) {
    errors.push(`${path}: non-known metric must have null value`);
  }
  if (metric.denominator !== undefined) {
    if (isKnownOrEst) {
      if (typeof metric.denominator !== "string" || !POSITIVE_CANONICAL_DECIMAL_RE.test(metric.denominator)) {
        errors.push(`${path}: known/estimated denominator must be positive canonical decimal`);
      }
    } else if (metric.denominator !== null && !POSITIVE_CANONICAL_DECIMAL_RE.test(metric.denominator)) {
      errors.push(`${path}: invalid denominator format`);
    }
  }
  if (metric.evaluatedCount !== undefined && metric.sampleCount !== undefined) {
    if (metric.evaluatedCount > metric.sampleCount) {
      errors.push(`${path}: evaluatedCount (${metric.evaluatedCount}) exceeds sampleCount (${metric.sampleCount})`);
    }
  }
}

export function validateSnapshot(snapshot) {
  const errors = [];
  if (!snapshot || typeof snapshot !== "object") {
    return { valid: false, errors: ["snapshot must be an object"] };
  }
  if (snapshot.schemaVersion !== 2 || snapshot.contractRevision !== 2) {
    errors.push("schemaVersion and contractRevision must be 2");
  }
  if (!REPORT_TYPES.includes(snapshot.reportType)) {
    errors.push(`unknown reportType: ${snapshot.reportType}`);
  }
  if (!snapshot.period || !ISO_DATE_RE.test(snapshot.period.from) || !ISO_DATE_RE.test(snapshot.period.to)) {
    errors.push("invalid period date format");
  } else if (snapshot.period.from > snapshot.period.to) {
    errors.push(`period.from (${snapshot.period.from}) > period.to (${snapshot.period.to})`);
  }

  const isFreshOrCached = snapshot.state === "fresh" || snapshot.state === "cached";
  if (isFreshOrCached) {
    if (!snapshot.consistency || snapshot.consistency.state !== "verified") {
      errors.push("fresh/cached snapshot requires consistency.state == verified");
    }
    if (!snapshot.consistency || !["single_statement", "scoped_dependency_revision"].includes(snapshot.consistency.method)) {
      errors.push("fresh/cached snapshot requires proven consistency.method");
    }
  }

  const seenSources = new Set();
  for (const s of snapshot.sources || []) {
    if (seenSources.has(s.source)) errors.push(`duplicate source: ${s.source}`);
    seenSources.add(s.source);
    if (s.knownEmpty && (!s.complete || s.rowCount !== 0 || s.truncated)) {
      errors.push(`source ${s.source}: knownEmpty requires complete=true, rowCount=0, truncated=false`);
    }
    if (s.complete && s.rowCount === 0 && !s.knownEmpty) {
      errors.push(`source ${s.source}: complete with rowCount=0 must set knownEmpty=true`);
    }
    if (isFreshOrCached && s.required && !s.complete) {
      errors.push(`source ${s.source}: required source incomplete in ${snapshot.state} snapshot`);
    }
  }
  if (snapshot.state === "fresh") {
    const anyNonFreshRequired = (snapshot.sources || []).some((s) => s.required && s.state !== "fresh");
    if (anyNonFreshRequired) errors.push("fresh snapshot cannot have non-fresh required source");
  }

  if (isFreshOrCached && REQUIRED_PAYLOAD_KEYS[snapshot.reportType]) {
    for (const key of REQUIRED_PAYLOAD_KEYS[snapshot.reportType]) {
      if (!snapshot.payload || !Array.isArray(snapshot.payload[key])) {
        errors.push(`reportType ${snapshot.reportType} requires payload.${key}`);
      }
    }
  }

  for (const [k, m] of Object.entries(snapshot.metrics || {})) {
    validateMetric(m, `metrics.${k}`, errors);
  }

  const rowKeys = new Set();
  for (const row of snapshot.rows || []) {
    if (rowKeys.has(row.rowKey)) errors.push(`duplicate rowKey: ${row.rowKey}`);
    rowKeys.add(row.rowKey);
    if (row.rank !== undefined && row.rank !== null) {
      if (!Number.isInteger(row.rank) || row.rank < 1) {
        errors.push(`row ${row.rowKey}: rank must be >= 1 or null`);
      }
      if (snapshot.reportType === "guardian") {
        errors.push(`guardian report must not expose rank on row ${row.rowKey}`);
      }
    }
    for (const [k, m] of Object.entries(row.metrics || {})) {
      validateMetric(m, `rows[${row.rowKey}].metrics.${k}`, errors);
    }
  }

  const p = snapshot.payload || {};
  const sessionKeys = new Set();
  for (const sess of p.sessions || []) {
    if (sessionKeys.has(sess.sessionKey)) errors.push(`duplicate sessionKey: ${sess.sessionKey}`);
    sessionKeys.add(sess.sessionKey);
    if (snapshot.period && (sess.date < snapshot.period.from || sess.date > snapshot.period.to)) {
      errors.push(`session ${sess.sessionKey} date ${sess.date} outside period`);
    }
  }

  const entryMap = new Map();
  for (const rec of p.recitationLog || []) {
    if (entryMap.has(rec.entryKey)) errors.push(`duplicate entryKey: ${rec.entryKey}`);
    entryMap.set(rec.entryKey, rec);
    if (!rowKeys.has(rec.rowKey)) errors.push(`recitation ${rec.entryKey} references unknown rowKey ${rec.rowKey}`);
    if (sessionKeys.size > 0 && !sessionKeys.has(rec.sessionKey)) {
      errors.push(`recitation ${rec.entryKey} references unknown sessionKey ${rec.sessionKey}`);
    }
    validateMetric(rec.pages, `recitation[${rec.entryKey}].pages`, errors);
    if (rec.quality) validateMetric(rec.quality, `recitation[${rec.entryKey}].quality`, errors);
    if (rec.points) validateMetric(rec.points, `recitation[${rec.entryKey}].points`, errors);
  }

  for (const cell of p.matrixCells || []) {
    if (!rowKeys.has(cell.rowKey)) errors.push(`cell references unknown rowKey ${cell.rowKey}`);
    if (sessionKeys.size > 0 && !sessionKeys.has(cell.sessionKey)) {
      errors.push(`cell references unknown sessionKey ${cell.sessionKey}`);
    }
    if (cell.expected === "no" && cell.attendance === "unrecorded") {
      errors.push(`cell ${cell.rowKey}:${cell.sessionKey} cannot be expected=no and attendance=unrecorded`);
    }
    for (const ek of cell.entryKeys || []) {
      const rec = entryMap.get(ek);
      if (!rec) {
        errors.push(`cell ${cell.rowKey}:${cell.sessionKey} references unknown entryKey ${ek}`);
      } else if (rec.rowKey !== cell.rowKey || rec.sessionKey !== cell.sessionKey) {
        errors.push(`cell ${cell.rowKey}:${cell.sessionKey} entryKey ${ek} belongs to ${rec.rowKey}:${rec.sessionKey}`);
      }
    }
  }

  for (const ph of p.planPhases || []) {
    if (!rowKeys.has(ph.rowKey)) errors.push(`phase ${ph.phaseKey} references unknown rowKey ${ph.rowKey}`);
    if (ph.from > ph.to) errors.push(`phase ${ph.phaseKey} from > to`);
    for (const [k, m] of Object.entries(ph.metrics || {})) {
      validateMetric(m, `phase[${ph.phaseKey}].metrics.${k}`, errors);
    }
  }

  const assessmentKeys = new Set();
  for (const a of p.assessments || []) {
    if (assessmentKeys.has(a.assessmentKey)) errors.push(`duplicate assessmentKey: ${a.assessmentKey}`);
    assessmentKeys.add(a.assessmentKey);
    if (!rowKeys.has(a.rowKey)) errors.push(`assessment ${a.assessmentKey} references unknown rowKey ${a.rowKey}`);
    if (a.sessionKey && sessionKeys.size > 0 && !sessionKeys.has(a.sessionKey)) {
      errors.push(`assessment ${a.assessmentKey} references unknown sessionKey ${a.sessionKey}`);
    }
    for (const [k, m] of Object.entries(a.metrics || {})) {
      validateMetric(m, `assessment[${a.assessmentKey}].metrics.${k}`, errors);
    }
  }

  for (const o of p.outcomes || []) {
    if (!rowKeys.has(o.rowKey)) errors.push(`outcome ${o.resultKey} references unknown rowKey ${o.rowKey}`);
    if (o.rank !== undefined && o.rank !== null && (!Number.isInteger(o.rank) || o.rank < 1)) {
      errors.push(`outcome ${o.resultKey}: rank must be >= 1 or null`);
    }
    for (const [k, m] of Object.entries(o.metrics || {})) {
      validateMetric(m, `outcome[${o.resultKey}].metrics.${k}`, errors);
    }
  }

  for (const f of p.forecasts || []) {
    if (!rowKeys.has(f.rowKey)) errors.push(`forecast references unknown rowKey ${f.rowKey}`);
    validateMetric(f.value, `forecast[${f.rowKey}].value`, errors);
  }

  if (!SHA256_RE.test(snapshot.contentHash || "")) {
    errors.push("contentHash must be 64-char lowercase hex");
  } else {
    try {
      const expected = hashSnapshot(snapshot);
      if (snapshot.contentHash !== expected) {
        errors.push(`contentHash mismatch: got ${snapshot.contentHash}, expected ${expected}`);
      }
    } catch (e) {
      errors.push(`canonical hash failed: ${e.message}`);
    }
  }

  return { valid: errors.length === 0, errors };
}
