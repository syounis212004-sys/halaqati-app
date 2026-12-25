package com.mohammedsamir.halaqati.domain.report.v2

object ReportSemanticValidatorV2 {

    private val isoDateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val sha256Regex = Regex("^[0-9a-f]{64}$")
    private val validMetricStates = setOf("known", "estimated", "not_applicable", "unknown", "missing", "truncated")
    private val validConsistencyMethods = setOf("single_statement", "scoped_dependency_revision")

    val requiredPayloadKeys: Map<String, List<String>> = mapOf(
        "summary_compact" to listOf("sessions"),
        "summary_analytic" to listOf("sessions", "intervals", "charts"),
        "recitation_matrix" to listOf("sessions", "matrixCells", "recitationLog"),
        "recitation_log" to listOf("sessions", "recitationLog"),
        "weekly" to listOf("intervals", "planPhases"),
        "monthly" to listOf("intervals", "planPhases"),
        "plans" to listOf("planPhases", "forecasts"),
        "individual" to listOf("sessions", "recitationLog", "planPhases", "behaviorEvaluations", "pointEvents"),
        "guardian" to listOf("sessions", "recitationLog", "planPhases", "behaviorEvaluations"),
        "student_trend" to listOf("intervals"),
        "attendance" to listOf("sessions", "matrixCells"),
        "behavior_individual" to listOf("behaviorEvaluations"),
        "behavior_group" to listOf("behaviorEvaluations"),
        "points" to listOf("pointEvents"),
        "leaders" to listOf("outcomes"),
        "awards" to listOf("outcomes"),
        "program" to listOf("sessions", "recitationLog", "outcomes", "assessments"),
        "course_completion" to listOf("outcomes", "sessions", "assessments"),
        "competition" to listOf("outcomes"),
    )

    @Suppress("UNCHECKED_CAST")
    private fun validateMetricMap(raw: Any?, path: String, errors: MutableList<String>) {
        val m = raw as? Map<String, Any?>
        if (m == null) {
            errors.add("$path: metric must be object")
            return
        }
        val state = m["state"] as? String
        if (state == null || state !in validMetricStates) {
            errors.add("$path: invalid metric state $state")
        }
        val unit = m["unit"] as? String
        if (unit.isNullOrEmpty()) {
            errors.add("$path: unit required")
        }
        val isKnownOrEst = state == "known" || state == "estimated"
        val value = m["value"]
        if (isKnownOrEst) {
            if (value !is String || !ReportDecimalRulesV2.canonicalDecimalRegex.matches(value)) {
                errors.add("$path: known/estimated metric requires canonical decimal value")
            }
        } else if (value != null) {
            errors.add("$path: non-known metric must have null value")
        }
        if (m.containsKey("denominator")) {
            val denom = m["denominator"]
            if (isKnownOrEst) {
                if (denom !is String || !ReportDecimalRulesV2.positiveCanonicalDecimalRegex.matches(denom)) {
                    errors.add("$path: known/estimated denominator must be positive canonical decimal")
                }
            } else if (denom != null && (denom !is String || !ReportDecimalRulesV2.positiveCanonicalDecimalRegex.matches(denom))) {
                errors.add("$path: invalid denominator format")
            }
        }
        val sampleCount = (m["sampleCount"] as? Number)?.toLong()
        val evaluatedCount = (m["evaluatedCount"] as? Number)?.toLong()
        if (sampleCount != null && evaluatedCount != null && evaluatedCount > sampleCount) {
            errors.add("$path: evaluatedCount ($evaluatedCount) exceeds sampleCount ($sampleCount)")
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun validateSnapshot(snapshot: ReportSnapshotV2): ValidationResultV2 {
        val errors = mutableListOf<String>()

        if (snapshot.schemaVersion != 2 || snapshot.contractRevision != 2) {
            errors.add("schemaVersion and contractRevision must be 2")
        }
        if (ReportTypeV2.fromWire(snapshot.reportType) == null) {
            errors.add("unknown reportType: ${snapshot.reportType}")
        }
        if (!isoDateRegex.matches(snapshot.period.from) || !isoDateRegex.matches(snapshot.period.to)) {
            errors.add("invalid period date format")
        } else if (snapshot.period.from > snapshot.period.to) {
            errors.add("period.from (${snapshot.period.from}) > period.to (${snapshot.period.to})")
        }

        val isFreshOrCached = snapshot.state == "fresh" || snapshot.state == "cached"
        if (isFreshOrCached) {
            if (snapshot.consistency.state != "verified") {
                errors.add("fresh/cached snapshot requires consistency.state == verified")
            }
            if (snapshot.consistency.method !in validConsistencyMethods) {
                errors.add("fresh/cached snapshot requires proven consistency.method")
            }
        }

        val seenSources = mutableSetOf<String>()
        for (s in snapshot.sources) {
            if (!seenSources.add(s.source)) errors.add("duplicate source: ${s.source}")
            if (s.knownEmpty && (!s.complete || s.rowCount != 0L || s.truncated)) {
                errors.add("source ${s.source}: knownEmpty requires complete=true, rowCount=0, truncated=false")
            }
            if (s.complete && s.rowCount == 0L && !s.knownEmpty) {
                errors.add("source ${s.source}: complete with rowCount=0 must set knownEmpty=true")
            }
            if (isFreshOrCached && s.required && !s.complete) {
                errors.add("source ${s.source}: required source incomplete in ${snapshot.state} snapshot")
            }
        }
        if (snapshot.state == "fresh" && snapshot.sources.any { it.required && it.state != "fresh" }) {
            errors.add("fresh snapshot cannot have non-fresh required source")
        }

        if (isFreshOrCached) {
            requiredPayloadKeys[snapshot.reportType]?.forEach { key ->
                if (snapshot.payload[key] !is List<*>) {
                    errors.add("reportType ${snapshot.reportType} requires payload.$key")
                }
            }
        }

        for ((k, m) in snapshot.metrics) {
            validateMetricMap(m, "metrics.$k", errors)
        }

        val rowKeys = mutableSetOf<String>()
        for (row in snapshot.rows) {
            val rowKey = row["rowKey"] as? String ?: ""
            if (!rowKeys.add(rowKey)) errors.add("duplicate rowKey: $rowKey")
            val rank = (row["rank"] as? Number)?.toLong()
            if (rank != null) {
                if (rank < 1L) errors.add("row $rowKey: rank must be >= 1 or null")
                if (snapshot.reportType == "guardian") {
                    errors.add("guardian report must not expose rank on row $rowKey")
                }
            }
            val rowMetrics = row["metrics"] as? Map<String, Any?> ?: emptyMap()
            for ((k, m) in rowMetrics) {
                validateMetricMap(m, "rows[$rowKey].metrics.$k", errors)
            }
        }

        val p = snapshot.payload
        val sessionKeys = mutableSetOf<String>()
        val sessions = (p["sessions"] as? List<Map<String, Any?>>).orEmpty()
        for (sess in sessions) {
            val sk = sess["sessionKey"] as? String ?: ""
            if (!sessionKeys.add(sk)) errors.add("duplicate sessionKey: $sk")
            val d = sess["date"] as? String ?: ""
            if (d.isNotEmpty() && (d < snapshot.period.from || d > snapshot.period.to)) {
                errors.add("session $sk date $d outside period")
            }
        }

        val entryMap = mutableMapOf<String, Map<String, Any?>>()
        val recitations = (p["recitationLog"] as? List<Map<String, Any?>>).orEmpty()
        for (rec in recitations) {
            val ek = rec["entryKey"] as? String ?: ""
            val rk = rec["rowKey"] as? String ?: ""
            val sk = rec["sessionKey"] as? String ?: ""
            if (entryMap.put(ek, rec) != null) errors.add("duplicate entryKey: $ek")
            if (rk !in rowKeys) errors.add("recitation $ek references unknown rowKey $rk")
            if (sessionKeys.isNotEmpty() && sk !in sessionKeys) {
                errors.add("recitation $ek references unknown sessionKey $sk")
            }
            validateMetricMap(rec["pages"], "recitation[$ek].pages", errors)
            if (rec.containsKey("quality")) validateMetricMap(rec["quality"], "recitation[$ek].quality", errors)
            if (rec.containsKey("points")) validateMetricMap(rec["points"], "recitation[$ek].points", errors)
        }

        val cells = (p["matrixCells"] as? List<Map<String, Any?>>).orEmpty()
        for (cell in cells) {
            val rk = cell["rowKey"] as? String ?: ""
            val sk = cell["sessionKey"] as? String ?: ""
            if (rk !in rowKeys) errors.add("cell references unknown rowKey $rk")
            if (sessionKeys.isNotEmpty() && sk !in sessionKeys) {
                errors.add("cell references unknown sessionKey $sk")
            }
            if (cell["expected"] == "no" && cell["attendance"] == "unrecorded") {
                errors.add("cell $rk:$sk cannot be expected=no and attendance=unrecorded")
            }
            val entryKeys = (cell["entryKeys"] as? List<String>).orEmpty()
            for (ek in entryKeys) {
                val rec = entryMap[ek]
                if (rec == null) {
                    errors.add("cell $rk:$sk references unknown entryKey $ek")
                } else if (rec["rowKey"] != rk || rec["sessionKey"] != sk) {
                    errors.add("cell $rk:$sk entryKey $ek belongs to ${rec["rowKey"]}:${rec["sessionKey"]}")
                }
            }
        }

        val phases = (p["planPhases"] as? List<Map<String, Any?>>).orEmpty()
        for (ph in phases) {
            val pk = ph["phaseKey"] as? String ?: ""
            val rk = ph["rowKey"] as? String ?: ""
            if (rk !in rowKeys) errors.add("phase $pk references unknown rowKey $rk")
            val from = ph["from"] as? String ?: ""
            val to = ph["to"] as? String ?: ""
            if (from > to) errors.add("phase $pk from > to")
            val pm = ph["metrics"] as? Map<String, Any?> ?: emptyMap()
            for ((k, m) in pm) validateMetricMap(m, "phase[$pk].metrics.$k", errors)
        }

        val assessmentKeys = mutableSetOf<String>()
        val assessments = (p["assessments"] as? List<Map<String, Any?>>).orEmpty()
        for (a in assessments) {
            val ak = a["assessmentKey"] as? String ?: ""
            val rk = a["rowKey"] as? String ?: ""
            val sk = a["sessionKey"] as? String
            if (!assessmentKeys.add(ak)) errors.add("duplicate assessmentKey: $ak")
            if (rk !in rowKeys) errors.add("assessment $ak references unknown rowKey $rk")
            if (sk != null && sessionKeys.isNotEmpty() && sk !in sessionKeys) {
                errors.add("assessment $ak references unknown sessionKey $sk")
            }
            val am = a["metrics"] as? Map<String, Any?> ?: emptyMap()
            for ((k, m) in am) validateMetricMap(m, "assessment[$ak].metrics.$k", errors)
        }

        val outcomes = (p["outcomes"] as? List<Map<String, Any?>>).orEmpty()
        for (o in outcomes) {
            val ok = o["resultKey"] as? String ?: ""
            val rk = o["rowKey"] as? String ?: ""
            if (rk !in rowKeys) errors.add("outcome $ok references unknown rowKey $rk")
            val rank = (o["rank"] as? Number)?.toLong()
            if (rank != null && rank < 1L) errors.add("outcome $ok: rank must be >= 1 or null")
            val om = o["metrics"] as? Map<String, Any?> ?: emptyMap()
            for ((k, m) in om) validateMetricMap(m, "outcome[$ok].metrics.$k", errors)
        }

        val forecasts = (p["forecasts"] as? List<Map<String, Any?>>).orEmpty()
        for (f in forecasts) {
            val rk = f["rowKey"] as? String ?: ""
            if (rk !in rowKeys) errors.add("forecast references unknown rowKey $rk")
            validateMetricMap(f["value"], "forecast[$rk].value", errors)
        }

        if (!sha256Regex.matches(snapshot.contentHash)) {
            errors.add("contentHash must be 64-char lowercase hex")
        } else {
            try {
                val expected = ReportCanonicalHasherV2.hashSnapshot(snapshot)
                if (snapshot.contentHash != expected) {
                    errors.add("contentHash mismatch: got ${snapshot.contentHash}, expected $expected")
                }
            } catch (e: Exception) {
                errors.add("canonical hash failed: ${e.message}")
            }
        }

        return ValidationResultV2(valid = errors.isEmpty(), errors = errors)
    }
}
