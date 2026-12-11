package com.mohammedsamir.halaqati.domain.report.v2

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

object ReportCanonicalHasherV2 {

    private const val MAX_SAFE_INT = 9007199254740991L
    private const val MIN_SAFE_INT = -9007199254740991L

    fun assertNoUnpairedSurrogates(str: String) {
        var i = 0
        while (i < str.length) {
            val ch = str[i]
            if (ch.isHighSurrogate()) {
                if (i + 1 >= str.length || !str[i + 1].isLowSurrogate()) {
                    throw IllegalArgumentException("Unpaired high surrogate at index $i")
                }
                i += 2
            } else if (ch.isLowSurrogate()) {
                throw IllegalArgumentException("Unpaired low surrogate at index $i")
            } else {
                i++
            }
        }
    }

    fun compareUtf16(a: String, b: String): Int {
        val len = minOf(a.length, b.length)
        for (i in 0 until len) {
            val diff = a[i].code - b[i].code
            if (diff != 0) return diff
        }
        return a.length - b.length
    }

    private fun escapeJsonString(str: String): String {
        assertNoUnpairedSurrogates(str)
        val sb = StringBuilder(str.length + 2)
        sb.append('"')
        for (ch in str) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    val code = ch.code
                    if (code < 0x20) {
                        sb.append("\\u")
                        sb.append(code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun canonicalizeJcs(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> if (value) "true" else "false"
        is Int -> value.toString()
        is Long -> {
            require(value in MIN_SAFE_INT..MAX_SAFE_INT) { "Integer out of safe range: $value" }
            value.toString()
        }
        is String -> escapeJsonString(value)
        is List<*> -> value.joinToString(prefix = "[", postfix = "]", separator = ",") { canonicalizeJcs(it) }
        is Map<*, *> -> {
            val sortedEntries = value.entries
                .map { (k, v) ->
                    require(k is String) { "JSON object keys must be strings" }
                    k to v
                }
                .sortedWith { a, b -> compareUtf16(a.first, b.first) }
            sortedEntries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
                "${escapeJsonString(k)}:${canonicalizeJcs(v)}"
            }
        }
        else -> throw IllegalArgumentException("Unsupported JCS value type: ${value::class.java.name}")
    }

    fun sha256Hex(utf8String: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(utf8String.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { b -> "%02x".format(b.toInt() and 0xff) }
    }

    fun canonicalRequestKey(request: ReportRequestV2): String {
        val map = linkedMapOf<String, Any?>(
            "reportType" to request.reportType.wireName,
            "scopeDigest" to request.scopeDigest,
            "period" to linkedMapOf(
                "from" to request.period.from,
                "to" to request.period.to,
                "timezone" to request.period.timezone,
            ),
            "rosterMode" to request.rosterMode,
            "sortSpec" to linkedMapOf(
                "metricId" to request.sortSpec.metricId,
                "direction" to request.sortSpec.direction,
                "tiePolicy" to request.sortSpec.tiePolicy,
            ),
            "filters" to request.filters,
            "metricVersion" to request.metricVersion,
        )
        return sha256Hex(canonicalizeJcs(map))
    }

    private fun tupleComparator(extractors: List<(Map<String, Any?>) -> String>): Comparator<Map<String, Any?>> =
        Comparator { a, b ->
            for (ex in extractors) {
                val c = compareUtf16(ex(a), ex(b))
                if (c != 0) return@Comparator c
            }
            0
        }

    @Suppress("UNCHECKED_CAST")
    private fun sortMapList(
        raw: Any?,
        extractors: List<(Map<String, Any?>) -> String>,
    ): List<Map<String, Any?>> {
        val list = (raw as? List<Map<String, Any?>>).orEmpty()
        return list.sortedWith(tupleComparator(extractors))
    }

    private fun strField(map: Map<String, Any?>, key: String): String =
        (map[key] as? String).orEmpty()

    fun buildSemanticProjection(snapshot: ReportSnapshotV2): Map<String, Any?> {
        val sortedSources = snapshot.sources
            .map { s ->
                linkedMapOf<String, Any?>(
                    "source" to s.source,
                    "required" to s.required,
                    "complete" to s.complete,
                    "knownEmpty" to s.knownEmpty,
                    "truncated" to s.truncated,
                    "rowCount" to s.rowCount,
                    "coverageDigest" to s.coverageDigest,
                    "reasonCode" to s.reasonCode,
                )
            }
            .sortedWith { a, b -> compareUtf16(a["source"] as String, b["source"] as String) }

        val sortedWarnings = snapshot.warnings
            .filter { !it.code.startsWith("OP_") }
            .map { w ->
                linkedMapOf<String, Any?>().apply {
                    put("code", w.code)
                    put("severity", w.severity)
                    if (w.hasSource) put("source", w.source)
                    if (w.hasRowKey) put("rowKey", w.rowKey)
                    if (w.hasSessionKey) put("sessionKey", w.sessionKey)
                }
            }
            .sortedWith(
                tupleComparator(
                    listOf(
                        { strField(it, "code") },
                        { strField(it, "severity") },
                        { strField(it, "source") },
                        { strField(it, "rowKey") },
                        { strField(it, "sessionKey") },
                    )
                )
            )

        val p = snapshot.payload
        val payload = linkedMapOf<String, Any?>()
        if (p.containsKey("sessions")) {
            payload["sessions"] = sortMapList(p["sessions"], listOf({ strField(it, "date") }, { strField(it, "sessionKey") }))
        }
        if (p.containsKey("matrixCells")) {
            payload["matrixCells"] = sortMapList(p["matrixCells"], listOf({ strField(it, "rowKey") }, { strField(it, "sessionKey") }))
        }
        if (p.containsKey("recitationLog")) {
            payload["recitationLog"] = sortMapList(
                p["recitationLog"],
                listOf({ strField(it, "sessionKey") }, { strField(it, "rowKey") }, { strField(it, "entryKey") })
            )
        }
        if (p.containsKey("planPhases")) {
            payload["planPhases"] = sortMapList(
                p["planPhases"],
                listOf({ strField(it, "rowKey") }, { strField(it, "from") }, { strField(it, "phaseKey") })
            )
        }
        if (p.containsKey("behaviorEvaluations")) {
            payload["behaviorEvaluations"] = sortMapList(
                p["behaviorEvaluations"],
                listOf({ strField(it, "rowKey") }, { strField(it, "date") }, { strField(it, "evaluationKey") })
            )
        }
        if (p.containsKey("charts")) {
            payload["charts"] = sortMapList(p["charts"], listOf { strField(it, "chartKey") })
        }
        if (p.containsKey("intervals")) {
            payload["intervals"] = sortMapList(
                p["intervals"],
                listOf({ strField(it, "from") }, { strField(it, "to") }, { strField(it, "rowKey") })
            )
        }
        if (p.containsKey("pointEvents")) {
            payload["pointEvents"] = sortMapList(
                p["pointEvents"],
                listOf({ strField(it, "rowKey") }, { strField(it, "eventKey") })
            )
        }
        if (p.containsKey("outcomes")) {
            payload["outcomes"] = sortMapList(
                p["outcomes"],
                listOf({ strField(it, "rowKey") }, { strField(it, "resultKey") })
            )
        }
        if (p.containsKey("forecasts")) {
            payload["forecasts"] = sortMapList(
                p["forecasts"],
                listOf({ strField(it, "rowKey") }, { strField(it, "activity") })
            )
        }
        if (p.containsKey("assessments")) {
            payload["assessments"] = sortMapList(p["assessments"], listOf { strField(it, "assessmentKey") })
        }

        return linkedMapOf(
            "schemaVersion" to snapshot.schemaVersion,
            "contractRevision" to snapshot.contractRevision,
            "reportType" to snapshot.reportType,
            "metricVersion" to snapshot.metricVersion,
            "mushafVersion" to snapshot.mushafVersion,
            "scopeDigest" to snapshot.scopeDigest,
            "period" to linkedMapOf(
                "from" to snapshot.period.from,
                "to" to snapshot.period.to,
                "timezone" to snapshot.period.timezone,
            ),
            "rosterMode" to snapshot.rosterMode,
            "sortSpec" to linkedMapOf(
                "metricId" to snapshot.sortSpec.metricId,
                "direction" to snapshot.sortSpec.direction,
                "tiePolicy" to snapshot.sortSpec.tiePolicy,
            ),
            "pendingLocalEdits" to snapshot.pendingLocalEdits,
            "consistency" to linkedMapOf("state" to snapshot.consistency.state),
            "sources" to sortedSources,
            "warnings" to sortedWarnings,
            "rows" to snapshot.rows,
            "metrics" to snapshot.metrics,
            "payload" to payload,
        )
    }

    fun hashSnapshot(snapshot: ReportSnapshotV2): String =
        sha256Hex(canonicalizeJcs(buildSemanticProjection(snapshot)))
}

internal class MinimalJsonParser(private val input: String) {
    private var pos = 0

    fun parse(): Any? {
        skipWs()
        val v = parseValue()
        skipWs()
        require(pos == input.length) { "Trailing JSON characters at $pos" }
        return v
    }

    private fun skipWs() {
        while (pos < input.length && input[pos] in charArrayOf(' ', '\t', '\r', '\n')) pos++
    }

    private fun parseValue(): Any? {
        skipWs()
        require(pos < input.length) { "Unexpected EOF" }
        return when (input[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> { expect("true"); true }
            'f' -> { expect("false"); false }
            'n' -> { expect("null"); null }
            else -> parseInteger()
        }
    }

    private fun expect(lit: String) {
        require(input.startsWith(lit, pos)) { "Expected $lit at $pos" }
        pos += lit.length
    }

    private fun parseObject(): Map<String, Any?> {
        pos++
        skipWs()
        val map = linkedMapOf<String, Any?>()
        if (pos < input.length && input[pos] == '}') {
            pos++
            return map
        }
        while (true) {
            skipWs()
            val key = parseString()
            skipWs()
            require(pos < input.length && input[pos] == ':') { "Expected ':' at $pos" }
            pos++
            val value = parseValue()
            map[key] = value
            skipWs()
            require(pos < input.length) { "Unterminated object" }
            when (input[pos]) {
                ',' -> pos++
                '}' -> { pos++; return map }
                else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        pos++
        skipWs()
        val list = mutableListOf<Any?>()
        if (pos < input.length && input[pos] == ']') {
            pos++
            return list
        }
        while (true) {
            list.add(parseValue())
            skipWs()
            require(pos < input.length) { "Unterminated array" }
            when (input[pos]) {
                ',' -> pos++
                ']' -> { pos++; return list }
                else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
            }
        }
    }

    private fun parseString(): String {
        require(input[pos] == '"') { "Expected '\"' at $pos" }
        pos++
        val sb = StringBuilder()
        while (pos < input.length) {
            val ch = input[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    require(pos < input.length) { "Unterminated escape" }
                    when (val esc = input[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = input.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape \\$esc")
                    }
                }
                else -> sb.append(ch)
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }

    private fun parseInteger(): Long {
        val start = pos
        if (input[pos] == '-') pos++
        while (pos < input.length && input[pos] in '0'..'9') pos++
        require(pos > start) { "Invalid number at $start" }
        return input.substring(start, pos).toLong()
    }
}
