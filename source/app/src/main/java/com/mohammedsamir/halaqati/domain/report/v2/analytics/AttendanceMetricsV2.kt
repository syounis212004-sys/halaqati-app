package com.mohammedsamir.halaqati.domain.report.v2.analytics

import java.math.BigDecimal

/**
 * Recorded attendance states in the V2 analytics contract.
 */
enum class RecordedAttendanceStatusV2(val wireName: String) {
    PRESENT("present"),
    LATE("late"),
    ABSENT("absent"),
    EXCUSED("excused");

    val isAttended: Boolean
        get() = this == PRESENT || this == LATE

    val isAbsenceCategory: Boolean
        get() = this == ABSENT || this == EXCUSED

    companion object {
        private val byWire = entries.associateBy { it.wireName }
        fun fromWire(value: String): RecordedAttendanceStatusV2? = byWire[value]
    }
}

/**
 * Resolved cell-level attendance state for a `(studentId, sessionId)` pair.
 */
enum class ResolvedAttendanceStateV2(val wireName: String) {
    PRESENT("present"),
    LATE("late"),
    ABSENT("absent"),
    EXCUSED("excused"),
    UNRECORDED("unrecorded"),
    NOT_EXPECTED("not_expected"),
    UNKNOWN("unknown"),
}

enum class AttendanceConflictReasonV2(val wireName: String) {
    ABSENT_OR_EXCUSED_WITH_RECITATION("absent_or_excused_with_recitation"),
    CONFLICTING_DUPLICATE_ATTENDANCE("conflicting_duplicate_attendance"),
}

enum class RosterModeV2(val wireName: String) {
    HISTORICAL("historical"),
    ACTIVE("active"),
}

data class AttendanceStudentInputV2(
    val studentId: String,
    val active: Boolean,
    val expectedSessionKeys: Set<String>,
    /** Held sessions for which membership/obligation cannot be established. */
    val unknownExpectedSessionKeys: Set<String> = emptySet(),
) {
    init { require(expectedSessionKeys.intersect(unknownExpectedSessionKeys).isEmpty()) { "Overlapping expected and unknown sessions" } }
}

data class AttendanceSessionInputV2(
    val sessionId: String,
    val date: String,
    val held: Boolean,
)

data class AttendanceRecordInputV2(
    val studentId: String,
    val sessionId: String,
    val status: RecordedAttendanceStatusV2,
)

data class AttendanceRecitationLinkV2(
    val recitationId: String,
    val studentId: String,
    val sessionId: String,
)

data class AttendanceCellV2(
    val studentId: String,
    val sessionId: String,
    val date: String,
    val expected: Boolean,
    val state: ResolvedAttendanceStateV2,
    val recordedStatuses: List<RecordedAttendanceStatusV2>,
    val recitationIds: List<String>,
    val inconsistent: Boolean,
    val conflictReasons: List<AttendanceConflictReasonV2>,
    val attendedWithoutRecitation: Boolean,
    val expectedKnown: Boolean = true,
) {
    val expectationWireName: String get() = if (!expectedKnown) "unknown" else if (expected) "yes" else "no"
    val cellKey: String get() = "$studentId:$sessionId"
}

data class StudentAttendanceSummaryV2(
    val studentId: String,
    val active: Boolean,
    val expectedHeldSessions: Int,
    val recordedCount: Int,
    val presentCount: Int,
    val lateCount: Int,
    val absentCount: Int,
    val excusedCount: Int,
    val unrecordedCount: Int,
    val notExpectedCount: Int,
    val inconsistentCount: Int,
    val attendedWithoutRecitationCount: Int,
    val hasBothPresentAndAbsentSameDay: Boolean,
    val sameDayPresentAndAbsentDates: Set<String>,
    val unrecordedKeys: List<String>,
    val inconsistentKeys: List<String>,
    val attendedWithoutRecitationKeys: List<String>,
    val expectedAttendanceRate: MetricValueV2,
    val recordedAttendanceRate: MetricValueV2,
    val cells: List<AttendanceCellV2>,
    val unknownExpectedCount: Int = 0,
)

data class AttendanceAggregateSummaryV2(
    val rosterMode: RosterModeV2,
    val rosterCount: Int,
    val heldSessionsCount: Int,
    val heldDaysCount: Int,
    val expectedDenominator: Int,
    val recordedCount: Int,
    val presentCount: Int,
    val lateCount: Int,
    val absentCount: Int,
    val excusedCount: Int,
    val unrecordedCount: Int,
    val notExpectedCount: Int,
    val inconsistentCount: Int,
    val attendedWithoutRecitationCount: Int,
    val unrecordedKeys: List<String>,
    val inconsistentKeys: List<String>,
    val attendedWithoutRecitationKeys: List<String>,
    val expectedByStudent: Map<String, Int>,
    val expectedAttendanceRate: MetricValueV2,
    val recordedAttendanceRate: MetricValueV2,
    val byStudent: Map<String, StudentAttendanceSummaryV2>,
    val unknownExpectedCount: Int = 0,
)

/**
 * Pure JVM Attendance Analytics Engine for Report Engine V2 (contract `04-metrics-contract-ar.md`, ADR `O4`).
 *
 * Guarantees:
 * - Held-session denominator driven strictly by `expectedSessionKeys` intersected with `held == true` sessions.
 * - Distinct tracking of `present`, `late`, `absent`, `excused`, `unrecorded`, and `not_expected`.
 * - Same-day multi-session independence: multiple sessions on the same ISO date never overwrite each other.
 * - Same-session conflict detection: flags `inconsistent` when `absent`/`excused` co-occurs with recitation
 *   in the same `(studentId, sessionId)` (or duplicate conflicting attendance statuses), while preserving BOTH records.
 * - Unknown historic membership never becomes not_expected or unrecorded. Observed records remain visible;
 *   expected attendance rate is unknown, while recorded-only rate retains its own denominator.
 * - Zero-denominator protection: returns `not_applicable` (`value = null`) when denominator is 0.
 */
object AttendanceMetricsV2 {

    fun compute(
        students: List<AttendanceStudentInputV2>,
        sessions: List<AttendanceSessionInputV2>,
        attendanceRecords: List<AttendanceRecordInputV2>,
        recitationLinks: List<AttendanceRecitationLinkV2>,
        rosterMode: RosterModeV2 = RosterModeV2.HISTORICAL,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): AttendanceAggregateSummaryV2 {
        val eligibleStudents = when (rosterMode) {
            RosterModeV2.HISTORICAL -> students
            RosterModeV2.ACTIVE -> students.filter { it.active }
        }

        val sessionById = LinkedHashMap<String, AttendanceSessionInputV2>(sessions.size)
        for (session in sessions) {
            require(!sessionById.containsKey(session.sessionId)) {
                "Duplicate sessionId: ${session.sessionId}"
            }
            sessionById[session.sessionId] = session
        }

        val heldSessions = sessions.filter { it.held }
        val heldSessionIds = heldSessions.map { it.sessionId }.toSet()
        val heldDaysCount = heldSessions.map { it.date }.toSet().size

        val attendanceByKey = attendanceRecords.groupBy { it.studentId to it.sessionId }
        val recitationsByKey = recitationLinks.groupBy { it.studentId to it.sessionId }

        val studentSummaries = LinkedHashMap<String, StudentAttendanceSummaryV2>(eligibleStudents.size)
        val expectedByStudent = LinkedHashMap<String, Int>(eligibleStudents.size)

        var totalExpected = 0
        var totalUnknownExpected = 0
        var totalRecorded = 0
        var totalPresent = 0
        var totalLate = 0
        var totalAbsent = 0
        var totalExcused = 0
        var totalUnrecorded = 0
        var totalNotExpected = 0
        var totalInconsistent = 0
        var totalAttendedNoRecitation = 0

        val allUnrecordedKeys = mutableListOf<String>()
        val allInconsistentKeys = mutableListOf<String>()
        val allAttendedNoRecitationKeys = mutableListOf<String>()

        for (student in eligibleStudents) {
            require(!studentSummaries.containsKey(student.studentId)) {
                "Duplicate studentId: ${student.studentId}"
            }

            var sExpected = 0
            var sUnknownExpected = 0
            var sRecorded = 0
            var sPresent = 0
            var sLate = 0
            var sAbsent = 0
            var sExcused = 0
            var sUnrecorded = 0
            var sNotExpected = 0
            var sInconsistent = 0
            var sAttendedNoRecitation = 0

            val sUnrecordedKeys = mutableListOf<String>()
            val sInconsistentKeys = mutableListOf<String>()
            val sAttendedNoRecitationKeys = mutableListOf<String>()
            val sCells = mutableListOf<AttendanceCellV2>()

            val presentDates = mutableSetOf<String>()
            val absentDates = mutableSetOf<String>()

            for (session in sessions) {
                val key = student.studentId to session.sessionId
                val records = attendanceByKey[key].orEmpty()
                val recIds = recitationsByKey[key].orEmpty().map { it.recitationId }
                val statuses = records.map { it.status }
                val distinctStatuses = statuses.distinct()

                val isHeld = session.sessionId in heldSessionIds
                val isExpected = isHeld && (session.sessionId in student.expectedSessionKeys)
                val isUnknownExpected = isHeld && (session.sessionId in student.unknownExpectedSessionKeys)
                if (isExpected) sExpected++
                if (isUnknownExpected) sUnknownExpected++

                val conflictReasons = mutableListOf<AttendanceConflictReasonV2>()
                if (distinctStatuses.size > 1) {
                    conflictReasons.add(AttendanceConflictReasonV2.CONFLICTING_DUPLICATE_ATTENDANCE)
                }

                val resolvedState: ResolvedAttendanceStateV2 = when {
                    !isExpected && !isUnknownExpected -> {
                        sNotExpected++
                        ResolvedAttendanceStateV2.NOT_EXPECTED
                    }

                    statuses.isEmpty() && isUnknownExpected -> ResolvedAttendanceStateV2.UNKNOWN

                    statuses.isEmpty() -> {
                        sUnrecorded++
                        sUnrecordedKeys.add("${student.studentId}:${session.sessionId}")
                        ResolvedAttendanceStateV2.UNRECORDED
                    }

                    else -> {
                        sRecorded++
                        // Preserve first recorded status; any conflicting duplicate is flagged in conflictReasons.
                        val primaryStatus = statuses.first()
                        when (primaryStatus) {
                            RecordedAttendanceStatusV2.PRESENT -> {
                                sPresent++
                                presentDates.add(session.date)
                                ResolvedAttendanceStateV2.PRESENT
                            }

                            RecordedAttendanceStatusV2.LATE -> {
                                sLate++
                                presentDates.add(session.date)
                                ResolvedAttendanceStateV2.LATE
                            }

                            RecordedAttendanceStatusV2.ABSENT -> {
                                sAbsent++
                                absentDates.add(session.date)
                                ResolvedAttendanceStateV2.ABSENT
                            }

                            RecordedAttendanceStatusV2.EXCUSED -> {
                                sExcused++
                                ResolvedAttendanceStateV2.EXCUSED
                            }
                        }
                    }
                }

                // Conflict check: absent or excused combined with recitation in the same session.
                // Both attendance status and recitation IDs are preserved in the cell.
                val hasAbsenceOrExcuse = statuses.any { it.isAbsenceCategory }
                if (hasAbsenceOrExcuse && recIds.isNotEmpty()) {
                    conflictReasons.add(AttendanceConflictReasonV2.ABSENT_OR_EXCUSED_WITH_RECITATION)
                }

                val inconsistent = conflictReasons.isNotEmpty()
                if (inconsistent) {
                    sInconsistent++
                    sInconsistentKeys.add("${student.studentId}:${session.sessionId}")
                }

                val attendedWithoutRecitation = (isExpected || isUnknownExpected) &&
                    (resolvedState == ResolvedAttendanceStateV2.PRESENT || resolvedState == ResolvedAttendanceStateV2.LATE) &&
                    recIds.isEmpty()
                if (attendedWithoutRecitation) {
                    sAttendedNoRecitation++
                    sAttendedNoRecitationKeys.add("${student.studentId}:${session.sessionId}")
                }

                sCells.add(
                    AttendanceCellV2(
                        studentId = student.studentId,
                        sessionId = session.sessionId,
                        date = session.date,
                        expected = isExpected,
                        state = resolvedState,
                        recordedStatuses = statuses,
                        recitationIds = recIds,
                        inconsistent = inconsistent,
                        conflictReasons = conflictReasons,
                        attendedWithoutRecitation = attendedWithoutRecitation,
                        expectedKnown = !isUnknownExpected,
                    ),
                )
            }

            val sameDayOverlap = presentDates.intersect(absentDates)
            val effectivePresent = sPresent + sLate

            val sSummary = StudentAttendanceSummaryV2(
                studentId = student.studentId,
                active = student.active,
                expectedHeldSessions = sExpected,
                recordedCount = sRecorded,
                presentCount = sPresent,
                lateCount = sLate,
                absentCount = sAbsent,
                excusedCount = sExcused,
                unrecordedCount = sUnrecorded,
                notExpectedCount = sNotExpected,
                inconsistentCount = sInconsistent,
                attendedWithoutRecitationCount = sAttendedNoRecitation,
                hasBothPresentAndAbsentSameDay = sameDayOverlap.isNotEmpty(),
                sameDayPresentAndAbsentDates = sameDayOverlap,
                unrecordedKeys = sUnrecordedKeys,
                inconsistentKeys = sInconsistentKeys,
                attendedWithoutRecitationKeys = sAttendedNoRecitationKeys,
                expectedAttendanceRate = if (sUnknownExpected > 0) unknownExpectedRate(sExpected, sUnknownExpected, sRecorded) else buildRateMetric(
                    numerator = effectivePresent,
                    denominator = sExpected,
                    sampleCount = sExpected.toLong(),
                    evaluatedCount = sRecorded.toLong(),
                    policy = policy,
                    zeroReason = "ZERO_EXPECTED_SESSIONS",
                ),
                recordedAttendanceRate = buildRateMetric(
                    numerator = effectivePresent,
                    denominator = sRecorded,
                    sampleCount = (sExpected.toLong() + sUnknownExpected),
                    evaluatedCount = sRecorded.toLong(),
                    policy = policy,
                    zeroReason = "ZERO_RECORDED_ATTENDANCE",
                ),
                cells = sCells,
                unknownExpectedCount = sUnknownExpected,
            )

            studentSummaries[student.studentId] = sSummary
            expectedByStudent[student.studentId] = sExpected

            totalExpected += sExpected
            totalUnknownExpected += sUnknownExpected
            totalRecorded += sRecorded
            totalPresent += sPresent
            totalLate += sLate
            totalAbsent += sAbsent
            totalExcused += sExcused
            totalUnrecorded += sUnrecorded
            totalNotExpected += sNotExpected
            totalInconsistent += sInconsistent
            totalAttendedNoRecitation += sAttendedNoRecitation

            allUnrecordedKeys.addAll(sUnrecordedKeys)
            allInconsistentKeys.addAll(sInconsistentKeys)
            allAttendedNoRecitationKeys.addAll(sAttendedNoRecitationKeys)
        }

        val totalEffectivePresent = totalPresent + totalLate

        return AttendanceAggregateSummaryV2(
            rosterMode = rosterMode,
            rosterCount = eligibleStudents.size,
            heldSessionsCount = heldSessions.size,
            heldDaysCount = heldDaysCount,
            expectedDenominator = totalExpected,
            recordedCount = totalRecorded,
            presentCount = totalPresent,
            lateCount = totalLate,
            absentCount = totalAbsent,
            excusedCount = totalExcused,
            unrecordedCount = totalUnrecorded,
            notExpectedCount = totalNotExpected,
            inconsistentCount = totalInconsistent,
            attendedWithoutRecitationCount = totalAttendedNoRecitation,
            unrecordedKeys = allUnrecordedKeys,
            inconsistentKeys = allInconsistentKeys,
            attendedWithoutRecitationKeys = allAttendedNoRecitationKeys,
            expectedByStudent = expectedByStudent,
            expectedAttendanceRate = if (totalUnknownExpected > 0) unknownExpectedRate(totalExpected, totalUnknownExpected, totalRecorded) else buildRateMetric(
                numerator = totalEffectivePresent,
                denominator = totalExpected,
                sampleCount = totalExpected.toLong(),
                evaluatedCount = totalRecorded.toLong(),
                policy = policy,
                zeroReason = "ZERO_EXPECTED_SESSIONS",
            ),
            recordedAttendanceRate = buildRateMetric(
                numerator = totalEffectivePresent,
                denominator = totalRecorded,
                sampleCount = totalExpected.toLong() + totalUnknownExpected,
                evaluatedCount = totalRecorded.toLong(),
                policy = policy,
                zeroReason = "ZERO_RECORDED_ATTENDANCE",
            ),
            byStudent = studentSummaries,
            unknownExpectedCount = totalUnknownExpected,
        )
    }

    private fun unknownExpectedRate(expected: Int, unknown: Int, recorded: Int) = MetricValueV2(
        state = MetricStateV2.UNKNOWN, value = null, unit = "percent",
        sampleCount = expected.toLong() + unknown, evaluatedCount = recorded.toLong(),
        reasonCode = "EXPECTED_MEMBERSHIP_UNKNOWN",
    )

    private fun buildRateMetric(
        numerator: Int,
        denominator: Int,
        sampleCount: Long,
        evaluatedCount: Long,
        policy: AnalyticsPolicyV2,
        zeroReason: String,
    ): MetricValueV2 {
        if (denominator <= 0) {
            return MetricValueV2(
                state = MetricStateV2.NOT_APPLICABLE,
                value = null,
                unit = "percent",
                denominator = null,
                sampleCount = sampleCount,
                evaluatedCount = evaluatedCount,
                reasonCode = zeroReason,
            )
        }
        val pct = ReportAnalyticsV2.divideCanonical(
            numerator = BigDecimal.valueOf(numerator.toLong()).multiply(BigDecimal.valueOf(100L)),
            denominator = BigDecimal.valueOf(denominator.toLong()),
            policy = policy,
        )
        return MetricValueV2(
            state = MetricStateV2.KNOWN,
            value = pct,
            unit = "percent",
            denominator = denominator.toString(),
            sampleCount = sampleCount,
            evaluatedCount = evaluatedCount,
            displayValue = ReportAnalyticsV2.formatDisplay(pct, policy),
        )
    }
}
