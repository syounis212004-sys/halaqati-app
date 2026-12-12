package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.domain.report.v2.analytics.*

internal data class RecordedCounts(val attended: Int, val conflicts: Int, val recorded: Int)

/** A sparse projection over observed closed sessions. No inferred roster, eligibility or rate. */
internal fun recordedCounts(rows: List<LiveReportRow>): RecordedCounts? {
    val bySession = rows.filter { it.closedAttendance != null }.groupBy { it.sessionId }
    if (bySession.isEmpty()) return null
    val links = rows.filter { it.sourceKind == "recitation" }.groupBy { it.sessionId }
    var attended = 0
    var conflicts = 0
    var recorded = 0
    for ((session, records) in bySession) {
        val date = records.first().sessionDate
        require(session.isNotBlank() && records.all { it.sessionDate == date && it.sourceKind == "attendance" })
        val ids = records.map { it.studentId }.toSet()
        val summary = AttendanceMetricsV2.compute(
            students = ids.map { AttendanceStudentInputV2(
                studentId = it, active = false, expectedSessionKeys = emptySet(),
                unknownExpectedSessionKeys = setOf(session),
            ) },
            sessions = listOf(AttendanceSessionInputV2(sessionId = session, date = date, held = true)),
            attendanceRecords = records.map { AttendanceRecordInputV2(
                studentId = it.studentId, sessionId = session,
                status = requireNotNull(RecordedAttendanceStatusV2.fromWire(requireNotNull(it.closedAttendance))),
            ) },
            recitationLinks = links[session].orEmpty().filter { it.studentId in ids }.map {
                require(it.sessionDate == date)
                AttendanceRecitationLinkV2(recitationId = it.recordId, studentId = it.studentId, sessionId = session)
            },
            rosterMode = RosterModeV2.HISTORICAL,
        )
        check(summary.unknownExpectedCount == ids.size && summary.expectedDenominator == 0)
        recorded += summary.recordedCount
        conflicts += summary.inconsistentCount
        attended += summary.byStudent.values.count { it.inconsistentCount == 0 && it.presentCount + it.lateCount == 1 }
    }
    return RecordedCounts(attended, conflicts, recorded)
}
