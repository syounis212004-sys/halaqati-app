package com.mohammedsamir.halaqati.domain.report.v2

import java.time.LocalDate
import java.util.Collections

/** Atomic visible session evidence, deliberately NOT a ReportSnapshotV2 or authorization receipt.
 * Historical roster and permission-revision proofs are still missing. */
internal sealed interface SessionEvidenceResultV2 {
    data class Unavailable(val reason: String) : SessionEvidenceResultV2
    data class Diagnostic(
        val scopeId: String,
        val from: String,
        val to: String,
        val sessions: List<Session>,
        val attendance: List<Attendance>,
        val recitationLinks: List<Link>,
        val blockers: Set<String>,
        val secondaryMemberships: List<SecondaryMembership>? = null,
    ) : SessionEvidenceResultV2
    data class Session(val sessionId: String, val date: String, val kind: String, val status: String)
    data class Attendance(val recordId: String, val sessionId: String, val studentId: String, val status: String)
    data class Link(val recordId: String, val sessionId: String, val studentId: String)
    /** Null means older envelope without coverage; empty means no visible matching records. */
    data class SecondaryMembership(val membershipId: String,val studentId: String,val joinedAt: String,
        val endedAt: String?,val currentStatus: String,val membershipType: String)
}

internal object SessionEvidenceDecoderV2 {
    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    private val blockers = setOf("HISTORICAL_ROSTER_UNPROVEN", "PERMISSION_EPOCH_UNPROVEN", "NOT_FULL_REPORT_SNAPSHOT")
    private val unavailable = setOf("denied", "invalid_request", "limit_exceeded")
    private fun obj(v: Any?): Map<*, *> = v as? Map<*, *> ?: error("EXPECTED_OBJECT")
    private fun str(m: Map<*, *>, k: String) = (m[k] as? String)?.takeIf { it.isNotBlank() && it.length <= 160 && it.none(Char::isISOControl) } ?: error("INVALID_FIELD")
    private fun id(m: Map<*, *>, k: String) = str(m,k).also { check(uuid.matches(it)) }
    private fun date(s: String) = LocalDate.parse(s).also { check(it.toString() == s) }
    private fun rows(m: Map<*, *>, k: String): List<Map<*, *>> {
        val items = m[k] as? List<*> ?: error("EXPECTED_ARRAY")
        check(items.size <= 10000)
        return items.map(::obj)
    }
    private fun keys(m: Map<*, *>, vararg expected: String) = check(m.keys == expected.toSet()) { "UNKNOWN_OR_MISSING_FIELDS" }
    private fun <T> freeze(values: List<T>): List<T> = Collections.unmodifiableList(values.toList())

    fun decode(raw: String, scopeId: String, from: String, to: String): SessionEvidenceResultV2 {
        require(uuid.matches(scopeId))
        val first = date(from); val last = date(to)
        require(!last.isBefore(first) && java.time.temporal.ChronoUnit.DAYS.between(first,last) <= 366)
        require(raw.length <= 8_000_000) { "RESPONSE_TOO_LARGE" }
        val m = obj(MinimalJsonParser(raw).parse())
        check(m["official"] == false) { "OFFICIAL_CLAIM_REJECTED" }
        val status = str(m,"status")
        if (status in unavailable) {
            keys(m,"status","official")
            return SessionEvidenceResultV2.Unavailable(status)
        }
        check(status == "diagnostic")
        val baseKeys=setOf("status","official","readMethod","scopeId","from","to","sessions","attendance","recitationLinks","blockers")
        check(m.keys==baseKeys || m.keys==baseKeys+"secondaryMemberships")
        check(m["readMethod"] == "single_statement" && m["scopeId"] == scopeId && m["from"] == from && m["to"] == to) { "REQUEST_MISMATCH" }
        val reasons = m["blockers"] as? List<*> ?: error("EXPECTED_BLOCKERS")
        check(reasons.size == blockers.size && reasons.toSet() == blockers)
        val sessions = rows(m,"sessions").map { row ->
            keys(row,"sessionId","date","kind","status")
            val day = str(row,"date"); check(date(day) in first..last)
            SessionEvidenceResultV2.Session(id(row,"sessionId"),day,str(row,"kind"),str(row,"status"))
        }
        val sessionIds = sessions.map { it.sessionId }.toSet()
        check(sessionIds.size == sessions.size)
        val attendance = rows(m,"attendance").map { row ->
            keys(row,"recordId","sessionId","studentId","status")
            val session = id(row,"sessionId"); check(session in sessionIds)
            val value = str(row,"status"); check(value in setOf("present","absent","excused","late"))
            SessionEvidenceResultV2.Attendance(id(row,"recordId"),session,id(row,"studentId"),value)
        }
        check(attendance.map { it.recordId }.toSet().size == attendance.size)
        val links = rows(m,"recitationLinks").map { row ->
            keys(row,"recordId","sessionId","studentId")
            val session = id(row,"sessionId"); check(session in sessionIds)
            SessionEvidenceResultV2.Link(id(row,"recordId"),session,id(row,"studentId"))
        }
        check(links.map { it.recordId }.toSet().size == links.size)
        val secondary=if(m.containsKey("secondaryMemberships")) rows(m,"secondaryMemberships").map { row ->
            keys(row,"membershipId","studentId","joinedAt","endedAt","currentStatus","membershipType")
            val joined=str(row,"joinedAt");val joinedDate=date(joined)
            val ended=row["endedAt"]?.let { str(row,"endedAt") }
            check(joinedDate<=last)
            if(ended!=null)check(date(ended)>=joinedDate&&date(ended)>=first)
            val current=str(row,"currentStatus")
            check(current in setOf("candidate","active","completed","withdrawn","suspended"))
            val type=str(row,"membershipType");check(type in setOf("participant","candidate","assistant"))
            SessionEvidenceResultV2.SecondaryMembership(id(row,"membershipId"),id(row,"studentId"),joined,ended,current,type)
        }.also { values -> check(values.map{it.membershipId}.distinct().size==values.size) }.let(::freeze) else null
        return SessionEvidenceResultV2.Diagnostic(scopeId,from,to,freeze(sessions),freeze(attendance),freeze(links),Collections.unmodifiableSet(blockers.toSet()),secondary)
    }
}
