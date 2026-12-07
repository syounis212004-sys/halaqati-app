package com.mohammedsamir.halaqati.domain.report.v2.analytics

import com.mohammedsamir.halaqati.domain.report.v2.ReportDecimalRulesV2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.math.BigDecimal

class ReportAnalyticsV2Test {

    private fun locateRepoFile(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            if (dir != null) {
                val candidate = File(dir, relativePath)
                if (candidate.isFile) return candidate
                dir = dir?.parentFile
            }
        }
        error("Could not locate $relativePath from ${System.getProperty("user.dir")}")
    }

    private fun loadRealQcf4Oracle(): Qcf4LayoutOracleV2 {
        val binFile = locateRepoFile("source/app/src/main/assets/quran/qcf4-layout-v2.bin")
        assertEquals("qcf4-layout-v2.bin must be 18,708 bytes", 18_708L, binFile.length())
        val oracle = Qcf4LayoutOracleV2.fromFile(binFile)
        assertEquals(Qcf4LayoutOracleV2.PINNED_ASSET_SHA256, oracle.sha256Hex())
        return oracle
    }

    private fun assertThrowsIllegalArgument(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException for $label")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun realQcf4AssetReverseCrossPageSpan114_6To111_1() {
        val oracle = loadRealQcf4Oracle()
        val result = oracle.measureSpan(
            start = AyahCoordinateV2(114, 6),
            end = AyahCoordinateV2(111, 1),
            route = QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS,
        )

        assertEquals(
            listOf(
                SurahSegmentV2(114, 6, 6),
                SurahSegmentV2(113, 1, 5),
                SurahSegmentV2(112, 1, 4),
                SurahSegmentV2(111, 1, 1),
            ),
            result.segments,
        )
        assertEquals(
            listOf("604:15", "604:7", "604:8", "604:9", "604:3", "604:4", "603:13"),
            result.uniqueLineKeys,
        )
        assertEquals(7L, result.uniqueLineCount)
        assertEquals(7L, result.rawSummedLineCount)
        assertEquals("0.466666666667", result.achievementPagesCanonical)
        assertEquals("0.47", result.achievementPagesDisplay)
        assertEquals("0", Qcf4LayoutOracleV2.legacyPageFormula(startPage = 604, endPage = 603))
    }

    @Test
    fun realQcf4AssetRepeatedSpan114_1To114_3SeparatesAchievementAndWorkload() {
        val oracle = loadRealQcf4Oracle()
        val entry = AyahSpanEntryV2(
            start = AyahCoordinateV2(114, 1),
            end = AyahCoordinateV2(114, 3),
        )
        val result = oracle.measureEntries(
            entries = listOf(entry, entry),
            route = QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS,
        )

        assertEquals(listOf("604:12", "604:13"), result.uniqueLineKeys)
        assertEquals(2L, result.uniqueLineCount)
        assertEquals("0.133333333333", result.achievementPagesCanonical)
        assertEquals("0.13", result.achievementPagesDisplay)

        assertEquals(4L, result.rawSummedLineCount)
        assertEquals("0.266666666667", result.workloadPagesCanonical)
        assertEquals("0.27", result.workloadPagesDisplay)
    }

    @Test
    fun realQcf4AssetReverseSpan114_1To111_5Equals12LinesExact0Point80Page() {
        val oracle = loadRealQcf4Oracle()
        val result = oracle.measureSpan(
            start = AyahCoordinateV2(114, 1),
            end = AyahCoordinateV2(111, 5),
            route = QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS,
        )

        assertEquals(12L, result.uniqueLineCount)
        assertEquals(12L, result.rawSummedLineCount)
        assertEquals("0.8", result.achievementPagesCanonical)
        assertEquals("0.80", result.achievementPagesDisplay)
    }

    @Test
    fun realQcf4AssetForwardSpanAndInvalidRouteGuard() {
        val oracle = loadRealQcf4Oracle()
        val fatiha = oracle.measureSpan(
            start = AyahCoordinateV2(1, 1),
            end = AyahCoordinateV2(1, 7),
            route = QuranRouteV2.FORWARD,
        )
        assertTrue("Al-Fatiha must produce positive lines", fatiha.uniqueLineCount > 0L)
        assertEquals(fatiha.uniqueLineCount, fatiha.rawSummedLineCount)

        assertThrowsIllegalArgument("reverse coordinates passed to FORWARD route") {
            oracle.measureSpan(
                start = AyahCoordinateV2(114, 6),
                end = AyahCoordinateV2(111, 1),
                route = QuranRouteV2.FORWARD,
            )
        }
        assertThrowsIllegalArgument("forward coordinates passed to REVERSE route") {
            oracle.measureSpan(
                start = AyahCoordinateV2(111, 1),
                end = AyahCoordinateV2(114, 6),
                route = QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS,
            )
        }
    }

    @Test
    fun syntheticMatrixFullOracleVerification() {
        // 1. Sard achievement (142 unique lines) vs workload (9.5 + 9.5 = 19) vs legacy ("0")
        val sardAchievementCanonical = ReportDecimalRulesV2.exactLinesToCanonicalPages(142L)
        assertEquals("9.466666666667", sardAchievementCanonical)
        assertEquals("9.47", ReportAnalyticsV2.formatDisplay(sardAchievementCanonical))
        assertEquals("0", Qcf4LayoutOracleV2.legacyPageFormula(startPage = 604, endPage = 594))

        val sardWorkload = ReportAnalyticsV2.sumWorkloadPages(listOf("9.5", "9.5"))
        assertEquals(MetricStateV2.KNOWN, sardWorkload.state)
        assertEquals("19", sardWorkload.value)

        // 2. Tathbit workload (2 + 1 + 5 = 8) & page-weighted quality excluding unevaluated R6 (5 pages, null)
        val tathbitWorkload = ReportAnalyticsV2.sumWorkloadPages(listOf("2", "1", "5"))
        assertEquals("8", tathbitWorkload.value)

        val tathbitQuality = ReportAnalyticsV2.computeWeightedQuality(
            listOf(
                QualityObservationV2(pagesWeight = "2", qualityScore = "90"),
                QualityObservationV2(pagesWeight = "1", qualityScore = "60"),
                QualityObservationV2(pagesWeight = "5", qualityScore = null),
            ),
        )
        assertEquals(MetricStateV2.KNOWN, tathbitQuality.state)
        assertEquals("80", tathbitQuality.value)
        assertEquals("80.00", tathbitQuality.displayValue)
        assertEquals("3", tathbitQuality.denominator)
        assertEquals(3L, tathbitQuality.sampleCount)
        assertEquals(2L, tathbitQuality.evaluatedCount)

        // 3. Attendance matrix: 3 students (2 active, 1 withdrawn historical), 3 held sessions on 2 days
        val students = listOf(
            AttendanceStudentInputV2("S1", active = true, expectedSessionKeys = setOf("M1", "M2", "M3")),
            AttendanceStudentInputV2("S2", active = false, expectedSessionKeys = setOf("M1", "M2", "M3")),
            AttendanceStudentInputV2("S3", active = true, expectedSessionKeys = setOf("M1", "M2", "M3")),
        )
        val sessions = listOf(
            AttendanceSessionInputV2("M1", date = "2025-01-01", held = true),
            AttendanceSessionInputV2("M2", date = "2025-01-01", held = true),
            AttendanceSessionInputV2("M3", date = "2025-01-02", held = true),
        )
        val attendance = listOf(
            AttendanceRecordInputV2("S1", "M1", RecordedAttendanceStatusV2.PRESENT),
            AttendanceRecordInputV2("S1", "M2", RecordedAttendanceStatusV2.ABSENT),
            AttendanceRecordInputV2("S2", "M1", RecordedAttendanceStatusV2.EXCUSED),
            AttendanceRecordInputV2("S3", "M1", RecordedAttendanceStatusV2.PRESENT),
            AttendanceRecordInputV2("S3", "M2", RecordedAttendanceStatusV2.PRESENT),
            AttendanceRecordInputV2("S3", "M3", RecordedAttendanceStatusV2.PRESENT),
        )
        val recitations = listOf(
            AttendanceRecitationLinkV2("R1", "S1", "M1"),
            AttendanceRecitationLinkV2("R2", "S1", "M1"),
            AttendanceRecitationLinkV2("R3", "S2", "M1"),
            AttendanceRecitationLinkV2("R4", "S3", "M1"),
            AttendanceRecitationLinkV2("R5", "S3", "M2"),
            AttendanceRecitationLinkV2("R6", "S3", "M2"),
        )

        val historical = AttendanceMetricsV2.compute(
            students = students,
            sessions = sessions,
            attendanceRecords = attendance,
            recitationLinks = recitations,
            rosterMode = RosterModeV2.HISTORICAL,
        )
        assertEquals(3, historical.rosterCount)
        assertEquals(2, historical.heldDaysCount)
        assertEquals(3, historical.heldSessionsCount)
        assertEquals(9, historical.expectedDenominator)
        assertEquals(6, historical.recordedCount)
        assertEquals(4, historical.presentCount)
        assertEquals(0, historical.lateCount)
        assertEquals(1, historical.absentCount)
        assertEquals(1, historical.excusedCount)
        assertEquals(3, historical.unrecordedCount)
        assertEquals(1, historical.inconsistentCount)
        assertEquals(listOf("S1:M3", "S2:M2", "S2:M3"), historical.unrecordedKeys)
        assertEquals(listOf("S2:M1"), historical.inconsistentKeys)
        assertEquals(mapOf("S1" to 3, "S2" to 3, "S3" to 3), historical.expectedByStudent)

        // S1: same-day multi-session independence (present in M1 + absent in M2 on 2025-01-01)
        val s1 = historical.byStudent.getValue("S1")
        assertTrue(s1.hasBothPresentAndAbsentSameDay)
        assertEquals(setOf("2025-01-01"), s1.sameDayPresentAndAbsentDates)
        assertEquals(1, s1.presentCount)
        assertEquals(1, s1.absentCount)
        assertEquals(1, s1.unrecordedCount)

        // S2:M1 conflict preserves BOTH excused attendance and recitation R3
        val s2m1 = historical.byStudent.getValue("S2").cells.first { it.sessionId == "M1" }
        assertTrue(s2m1.inconsistent)
        assertEquals(ResolvedAttendanceStateV2.EXCUSED, s2m1.state)
        assertEquals(listOf("R3"), s2m1.recitationIds)
        assertEquals(listOf(AttendanceConflictReasonV2.ABSENT_OR_EXCUSED_WITH_RECITATION), s2m1.conflictReasons)

        // S3:M3 present without recitation
        val s3m3 = historical.byStudent.getValue("S3").cells.first { it.sessionId == "M3" }
        assertTrue(s3m3.attendedWithoutRecitation)
        assertEquals(listOf("S3:M3"), historical.attendedWithoutRecitationKeys)

        // Active roster mode check
        val activeOnly = AttendanceMetricsV2.compute(
            students = students,
            sessions = sessions,
            attendanceRecords = attendance,
            recitationLinks = recitations,
            rosterMode = RosterModeV2.ACTIVE,
        )
        assertEquals(2, activeOnly.rosterCount)
        assertEquals(6, activeOnly.expectedDenominator)
    }

    @Test
    fun weightedQualityReturnsUnknownWhenZeroEvaluated() {
        val result = ReportAnalyticsV2.computeWeightedQuality(
            listOf(
                QualityObservationV2(pagesWeight = "3", qualityScore = null),
                QualityObservationV2(pagesWeight = "2", qualityScore = null),
            ),
        )
        assertEquals(MetricStateV2.UNKNOWN, result.state)
        assertNull(result.value)
        assertNull(result.denominator)
        assertEquals(2L, result.sampleCount)
        assertEquals(0L, result.evaluatedCount)
    }

    @Test
    fun forecastBoundariesFollowO20ThresholdsStrictly() {
        // 4 observations -> NOT_APPLICABLE
        val obs4 = ReportAnalyticsV2.computeHeuristicForecast(
            ForecastInputV2(
                observedAchievementPages = "4",
                eligibleObservedSessions = 4,
                remainingScheduledSessions = 2,
                targetPages = "10",
            ),
        )
        assertEquals(MetricStateV2.NOT_APPLICABLE, obs4.projectedAdditionalPages.state)
        assertNull(obs4.projectedAdditionalPages.value)
        assertEquals("INSUFFICIENT_OBSERVATIONS", obs4.reasonCode)

        // 5 observations + 2 remaining + positive target -> ESTIMATED
        val obs5 = ReportAnalyticsV2.computeHeuristicForecast(
            ForecastInputV2(
                observedAchievementPages = "5",
                eligibleObservedSessions = 5,
                remainingScheduledSessions = 2,
                targetPages = "10",
            ),
        )
        assertEquals(MetricStateV2.ESTIMATED, obs5.projectedAdditionalPages.state)
        assertEquals("2", obs5.projectedAdditionalPages.value)
        assertEquals("7", obs5.projectedTotalPages.value)
        assertEquals("1", obs5.observedRatePerSession.value)
        assertEquals("5", obs5.projectedTotalPages.denominator)
        assertTrue(obs5.isHeuristic)
        assertFalse(obs5.officialEligibilityAllowed)

        // 1 remaining scheduled session -> NOT_APPLICABLE
        val rem1 = ReportAnalyticsV2.computeHeuristicForecast(
            ForecastInputV2(
                observedAchievementPages = "5",
                eligibleObservedSessions = 5,
                remainingScheduledSessions = 1,
                targetPages = "10",
            ),
        )
        assertEquals(MetricStateV2.NOT_APPLICABLE, rem1.projectedTotalPages.state)
        assertNull(rem1.projectedTotalPages.value)
        assertEquals("INSUFFICIENT_REMAINING_SESSIONS", rem1.reasonCode)

        // Zero target -> NOT_APPLICABLE
        val zeroTarget = ReportAnalyticsV2.computeHeuristicForecast(
            ForecastInputV2(
                observedAchievementPages = "5",
                eligibleObservedSessions = 5,
                remainingScheduledSessions = 2,
                targetPages = "0",
            ),
        )
        assertEquals(MetricStateV2.NOT_APPLICABLE, zeroTarget.projectedTotalPages.state)
        assertNull(zeroTarget.projectedTotalPages.value)
        assertEquals("NON_POSITIVE_TARGET", zeroTarget.reasonCode)
    }

    @Test
    fun competitionRanking113AndTop3BoundaryIncludes4thTiedStudent() {
        // Standard 1, 1, 3 competition tie check
        val tie113 = ReportAnalyticsV2.rankCompetition(
            candidates = listOf(
                RankCandidateV2("S2", "10"),
                RankCandidateV2("S1", "10"),
                RankCandidateV2("S3", "8"),
            ),
        )
        assertEquals(
            listOf(
                RankedEntryV2("S1", "10", 1),
                RankedEntryV2("S2", "10", 1),
                RankedEntryV2("S3", "8", 3),
            ),
            tie113.allEntries,
        )

        // Top-3 boundary with tie at rank 3 -> includes 4th tied student (O6)
        val top3WithTie = ReportAnalyticsV2.rankCompetition(
            candidates = listOf(
                RankCandidateV2("A", "15"),
                RankCandidateV2("B", "12"),
                RankCandidateV2("D", "9"),
                RankCandidateV2("C", "9"),
                RankCandidateV2("E", "5"),
                RankCandidateV2("F", null),
            ),
            topN = 3,
        )
        assertTrue(top3WithTie.tieExpanded)
        assertEquals("competition_113", top3WithTie.tiePolicy)
        assertEquals(4, top3WithTie.topEntries.size)
        assertEquals(
            listOf(
                RankedEntryV2("A", "15", 1),
                RankedEntryV2("B", "12", 2),
                RankedEntryV2("C", "9", 3),
                RankedEntryV2("D", "9", 3),
            ),
            top3WithTie.topEntries,
        )
        assertEquals(5, top3WithTie.allEntries.first { it.id == "E" }.rank)
        assertNull(top3WithTie.allEntries.first { it.id == "F" }.rank)
    }

    @Test
    fun zeroDenominatorProtectionAndInvariantsEnforced() {
        assertThrowsIllegalArgument("divideCanonical zero denominator") {
            ReportAnalyticsV2.divideCanonical(BigDecimal.TEN, BigDecimal.ZERO)
        }
        assertThrowsIllegalArgument("divideCanonical negative denominator") {
            ReportAnalyticsV2.divideCanonical(BigDecimal.TEN, BigDecimal("-1"))
        }
        assertThrowsIllegalArgument("MetricValueV2 zero denominator") {
            MetricValueV2(state = MetricStateV2.KNOWN, value = "50", unit = "percent", denominator = "0")
        }
        assertThrowsIllegalArgument("MetricValueV2 evaluatedCount > sampleCount") {
            MetricValueV2(state = MetricStateV2.KNOWN, value = "50", unit = "percent", sampleCount = 2, evaluatedCount = 3)
        }

        val zeroTargetProgress = ReportAnalyticsV2.computeTargetProgress(
            achievementPages = "3.5",
            targetPages = "0",
        )
        assertEquals(MetricStateV2.NOT_APPLICABLE, zeroTargetProgress.achievementPercent.state)
        assertNull(zeroTargetProgress.achievementPercent.value)

        // Uncapped achievement percent check: 3.5 / 2.5 = 140%
        val uncapped = ReportAnalyticsV2.computeTargetProgress(
            achievementPages = "3.5",
            targetPages = "2.5",
        )
        assertEquals(MetricStateV2.KNOWN, uncapped.achievementPercent.state)
        assertEquals("140", uncapped.achievementPercent.value)
        assertEquals("0", uncapped.remainingPages.value)
        assertEquals("1", uncapped.surplusPages.value)

        // Zero held sessions -> attendance rate NOT_APPLICABLE
        val emptyAttendance = AttendanceMetricsV2.compute(
            students = listOf(AttendanceStudentInputV2("S1", active = true, expectedSessionKeys = setOf("M1"))),
            sessions = listOf(AttendanceSessionInputV2("M1", date = "2025-01-01", held = false)),
            attendanceRecords = emptyList(),
            recitationLinks = emptyList(),
        )
        assertEquals(0, emptyAttendance.expectedDenominator)
        assertEquals(1, emptyAttendance.notExpectedCount)
        assertEquals(MetricStateV2.NOT_APPLICABLE, emptyAttendance.expectedAttendanceRate.state)
        assertNull(emptyAttendance.expectedAttendanceRate.value)
    }
}
