package com.mohammedsamir.halaqati.domain.report.v2

import java.math.BigInteger

enum class ReportTypeV2(val wireName: String) {
    SUMMARY_COMPACT("summary_compact"),
    SUMMARY_ANALYTIC("summary_analytic"),
    RECITATION_MATRIX("recitation_matrix"),
    RECITATION_LOG("recitation_log"),
    WEEKLY("weekly"),
    MONTHLY("monthly"),
    PLANS("plans"),
    INDIVIDUAL("individual"),
    GUARDIAN("guardian"),
    STUDENT_TREND("student_trend"),
    ATTENDANCE("attendance"),
    BEHAVIOR_INDIVIDUAL("behavior_individual"),
    BEHAVIOR_GROUP("behavior_group"),
    POINTS("points"),
    LEADERS("leaders"),
    AWARDS("awards"),
    PROGRAM("program"),
    COURSE_COMPLETION("course_completion"),
    COMPETITION("competition");

    companion object {
        private val byWire = entries.associateBy { it.wireName }
        fun fromWire(value: String): ReportTypeV2? = byWire[value]
    }
}

data class ReportPeriodV2(
    val from: String,
    val to: String,
    val timezone: String,
)

data class ReportSortSpecV2(
    val metricId: String,
    val direction: String,
    val tiePolicy: String,
)

data class ReportRequestV2(
    val reportType: ReportTypeV2,
    val scopeDigest: String,
    val period: ReportPeriodV2,
    val rosterMode: String,
    val sortSpec: ReportSortSpecV2,
    val metricVersion: String,
    val filters: Map<String, Any?> = emptyMap(),
)

data class ReportSourceV2(
    val source: String,
    val required: Boolean,
    val state: String,
    val complete: Boolean,
    val knownEmpty: Boolean,
    val truncated: Boolean,
    val rowCount: Long?,
    val coverageDigest: String?,
    val reasonCode: String?,
    val savedAt: String? = null,
    val readAt: String? = null,
    val version: String? = null,
)

data class ReportWarningV2(
    val code: String,
    val severity: String,
    val source: String? = null,
    val hasSource: Boolean = false,
    val rowKey: String? = null,
    val hasRowKey: Boolean = false,
    val sessionKey: String? = null,
    val hasSessionKey: Boolean = false,
)

data class ReportConsistencyV2(
    val state: String,
    val method: String,
)

data class ReportSnapshotV2(
    val schemaVersion: Int,
    val contractRevision: Int,
    val reportType: String,
    val engineVersion: String,
    val metricVersion: String,
    val mushafVersion: String?,
    val permissionEpoch: String,
    val requestKey: String,
    val scopeDigest: String,
    val createdAt: String,
    val period: ReportPeriodV2,
    val rosterMode: String,
    val sortSpec: ReportSortSpecV2,
    val sources: List<ReportSourceV2>,
    val state: String,
    val pendingLocalEdits: Boolean,
    val warnings: List<ReportWarningV2>,
    val rows: List<Map<String, Any?>>,
    val metrics: Map<String, Any?>,
    val payload: Map<String, Any?>,
    val consistency: ReportConsistencyV2,
    val contentHash: String,
)

data class ValidationResultV2(
    val valid: Boolean,
    val errors: List<String>,
)

object ReportDecimalRulesV2 {
    private val rawDecimalRegex = Regex("^-?[0-9]+(?:\\.[0-9]+)?$")
    val canonicalDecimalRegex = Regex("^(?:0|-?(?:[1-9][0-9]*(?:\\.[0-9]*[1-9])?|0\\.[0-9]*[1-9]))$")
    val positiveCanonicalDecimalRegex = Regex("^(?:[1-9][0-9]*(?:\\.[0-9]*[1-9])?|0\\.[0-9]*[1-9])$")

    fun normalizeDecimalString(raw: String): String {
        val trimmed = raw.trim()
        require(rawDecimalRegex.matches(trimmed)) { "Invalid decimal string: $raw" }
        val negative = trimmed.startsWith("-")
        val unsigned = if (negative) trimmed.substring(1) else trimmed
        val parts = unsigned.split(".")
        val intPart = parts[0].trimStart('0').ifEmpty { "0" }
        val fracPart = if (parts.size > 1) parts[1].trimEnd('0') else ""
        if (intPart == "0" && fracPart.isEmpty()) return "0"
        val sign = if (negative) "-" else ""
        return if (fracPart.isEmpty()) "$sign$intPart" else "$sign$intPart.$fracPart"
    }

    fun exactLinesToCanonicalPages(lines: Long, linesPerPage: Long = 15L): String {
        require(linesPerPage > 0L) { "linesPerPage must be positive" }
        val n = BigInteger.valueOf(lines)
        val d = BigInteger.valueOf(linesPerPage)
        val negative = n.signum() < 0
        val absN = n.abs()
        val scale = BigInteger.TEN.pow(12)
        val two = BigInteger.valueOf(2L)
        val scaled = absN.multiply(scale).multiply(two).add(d).divide(two.multiply(d))
        val intPart = scaled.divide(scale)
        val fracPart = scaled.remainder(scale).toString().padStart(12, '0').trimEnd('0')
        if (intPart == BigInteger.ZERO && fracPart.isEmpty()) return "0"
        val sign = if (negative) "-" else ""
        return if (fracPart.isEmpty()) "$sign$intPart" else "$sign$intPart.$fracPart"
    }
}
