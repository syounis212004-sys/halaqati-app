package com.mohammedsamir.halaqati.domain.report.v2.analytics

import com.mohammedsamir.halaqati.domain.report.v2.ReportDecimalRulesV2
import com.mohammedsamir.halaqati.quran.PackedQcf4LineLayout
import com.mohammedsamir.halaqati.quran.QuranLocation
import com.mohammedsamir.halaqati.quran.QuranRangeEngine
import com.mohammedsamir.halaqati.quran.QuranRangeRequest
import com.mohammedsamir.halaqati.quran.QuranSelection
import com.mohammedsamir.halaqati.quran.QuranTraversalDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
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

    private fun loadRealQcf4Bytes(): ByteArray {
        val binFile = locateRepoFile("source/app/src/main/assets/quran/qcf4-layout-v2.bin")
        assertEquals("qcf4-layout-v2.bin must be 18,708 bytes", 18_708L, binFile.length())
        return binFile.readBytes()
    }

    private fun loadRealQcf4Oracle(): Qcf4LayoutOracleV2 {
        val binFile = locateRepoFile("source/app/src/main/assets/quran/qcf4-layout-v2.bin")
        val oracle = Qcf4LayoutOracleV2.fromFile(binFile)
        assertTrue(oracle.isPinnedAssetVerified)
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
    fun metricStateStrictlyMatchesP0SchemaAndEnforcesSafeIntegerBounds() {
        assertEquals(
            setOf("known", "estimated", "not_applicable", "unknown"),
            MetricStateV2.entries.map { it.wireName }.toSet(),
        )
        assertEquals(4, MetricStateV2.entries.size)

        // Exact 0 and 2^53 - 1 boundaries succeed
        val maxSafe = MetricValueV2.MAX_SAFE_INTEGER
        assertEquals(9_007_199_254_740_991L, maxSafe)
        val atBoundary = MetricValueV2(
            state = MetricStateV2.KNOWN,
            value = "10",
            unit = "pages",
            sampleCount = maxSafe,
            evaluatedCount = maxSafe,
        )
        assertEquals(maxSafe, atBoundary.sampleCount)
        assertEquals(maxSafe, atBoundary.evaluatedCount)

        val atZero = MetricValueV2(
            state = MetricStateV2.UNKNOWN,
            value = null,
            unit = "pages",
            sampleCount = 0L,
            evaluatedCount = 0L,
        )
        assertEquals(0L, atZero.sampleCount)

        // Negative and > 2^53 - 1 counts rejected
        assertThrowsIllegalArgument("negative sampleCount") {
            MetricValueV2(MetricStateV2.KNOWN, "1", "pages", sampleCount = -1L)
        }
        assertThrowsIllegalArgument("sampleCount > 2^53-1") {
            MetricValueV2(MetricStateV2.KNOWN, "1", "pages", sampleCount = maxSafe + 1L)
        }
        assertThrowsIllegalArgument("negative evaluatedCount") {
            MetricValueV2(MetricStateV2.KNOWN, "1", "pages", evaluatedCount = -1L)
        }
        assertThrowsIllegalArgument("evaluatedCount > 2^53-1") {
            MetricValueV2(MetricStateV2.KNOWN, "1", "pages", evaluatedCount = maxSafe + 1L)
        }
    }

    @Test
    fun exactLineWorkloadAvoidsRoundingDriftAndLooseWorkloadIsEstimated() {
        // Three 1-line spans: exact-line sum = 3 lines -> 3/15 = 0.2 (exact!), no 0.200000000001 drift
        val exact = ReportAnalyticsV2.sumExactLineWorkload(listOf(1L, 1L, 1L))
        assertEquals(MetricStateV2.KNOWN, exact.state)
        assertEquals("0.2", exact.value)
        assertEquals("0.20", exact.displayValue)
        assertEquals(3L, exact.sampleCount)
        assertEquals(3L, exact.evaluatedCount)

        assertThrowsIllegalArgument("negative exact line count") {
            ReportAnalyticsV2.sumExactLineWorkload(listOf(2L, -1L))
        }

        // Loose decimal input is explicitly labeled ESTIMATED
        val loose = ReportAnalyticsV2.sumWorkloadPages(listOf("0.066666666667", "0.066666666667", "0.066666666667"))
        assertEquals(MetricStateV2.ESTIMATED, loose.state)
        assertEquals("0.200000000001", loose.value)
        assertEquals("LOOSE_DECIMAL_INPUT", loose.reasonCode)

        assertThrowsIllegalArgument("negative loose workload") {
            ReportAnalyticsV2.sumWorkloadPages(listOf("1", "-0.5"))
        }
    }

    @Test
    fun weightedQualityEnforcesScoreRange0To100AndNonNegativeWeights() {
        // Boundary scores 0 and 100 are valid
        val boundary = ReportAnalyticsV2.computeWeightedQuality(
            listOf(
                QualityObservationV2(pagesWeight = "1", qualityScore = "0"),
                QualityObservationV2(pagesWeight = "1", qualityScore = "100"),
                QualityObservationV2(pagesWeight = "0", qualityScore = "50"),
            ),
        )
        assertEquals(MetricStateV2.KNOWN, boundary.state)
        assertEquals("50", boundary.value)
        assertEquals(3L, boundary.sampleCount)
        assertEquals(2L, boundary.evaluatedCount)

        assertThrowsIllegalArgument("quality score < 0") {
            ReportAnalyticsV2.computeWeightedQuality(listOf(QualityObservationV2("2", "-0.01")))
        }
        assertThrowsIllegalArgument("quality score > 100") {
            ReportAnalyticsV2.computeWeightedQuality(listOf(QualityObservationV2("2", "100.01")))
        }
        assertThrowsIllegalArgument("quality score > 100 even when weight is 0") {
            ReportAnalyticsV2.computeWeightedQuality(listOf(QualityObservationV2("0", "150")))
        }
        assertThrowsIllegalArgument("negative pagesWeight with score") {
            ReportAnalyticsV2.computeWeightedQuality(listOf(QualityObservationV2("-1", "90")))
        }
        assertThrowsIllegalArgument("negative pagesWeight even when score is null") {
            ReportAnalyticsV2.computeWeightedQuality(listOf(QualityObservationV2("-0.5", null)))
        }
    }

    @Test
    fun rankCompetitionRejectsDuplicateAndBlankStableIds() {
        assertThrowsIllegalArgument("duplicate scored IDs") {
            ReportAnalyticsV2.rankCompetition(
                listOf(
                    RankCandidateV2("S1", "10"),
                    RankCandidateV2("S1", "8"),
                ),
            )
        }
        assertThrowsIllegalArgument("duplicate ID across scored and unscored") {
            ReportAnalyticsV2.rankCompetition(
                listOf(
                    RankCandidateV2("S1", "10"),
                    RankCandidateV2("S1", null),
                ),
            )
        }
        assertThrowsIllegalArgument("empty rank candidate ID") {
            RankCandidateV2("", "10")
        }
        assertThrowsIllegalArgument("blank rank candidate ID") {
            RankCandidateV2("   ", "10")
        }
    }

    @Test
    fun qcf4OracleEnforcesPinnedSha256InProductionAndSupportsTestingFactory() {
        val realBytes = loadRealQcf4Bytes()

        // Production factories succeed on pinned asset
        val fromBytes = Qcf4LayoutOracleV2.fromBytes(realBytes)
        val fromStream = Qcf4LayoutOracleV2.fromStream(ByteArrayInputStream(realBytes))
        assertTrue(fromBytes.isPinnedAssetVerified)
        assertTrue(fromStream.isPinnedAssetVerified)

        // Tamper 1 byte while keeping page/line structurally valid
        val tampered = realBytes.copyOf()
        val originalLineByte = tampered[2].toInt() and 0xFF
        val startLine = (originalLineByte ushr 4) and 0x0F
        val endLine = originalLineByte and 0x0F
        val newEnd = if (endLine < 15) endLine + 1 else startLine
        tampered[2] = (((startLine and 0x0F) shl 4) or (newEnd and 0x0F)).toByte()
        assertTrue(tampered[2] != realBytes[2])

        assertThrowsIllegalArgument("fromBytes rejects tampered asset") {
            Qcf4LayoutOracleV2.fromBytes(tampered)
        }
        assertThrowsIllegalArgument("fromStream rejects tampered asset") {
            Qcf4LayoutOracleV2.fromStream(ByteArrayInputStream(tampered))
        }
        val tmpFile = File.createTempFile("tampered-qcf4-", ".bin")
        try {
            tmpFile.writeBytes(tampered)
            assertThrowsIllegalArgument("fromFile rejects tampered asset") {
                Qcf4LayoutOracleV2.fromFile(tmpFile)
            }
        } finally {
            tmpFile.delete()
        }

        // Test-only factory accepts structurally valid synthetic bytes and flags unverified
        val testOracle = Qcf4LayoutOracleV2.fromUnverifiedBytesForTesting(tampered)
        assertFalse(testOracle.isPinnedAssetVerified)

        // Test-only factory still enforces structural integrity
        assertThrowsIllegalArgument("wrong byte length") {
            Qcf4LayoutOracleV2.fromUnverifiedBytesForTesting(ByteArray(100))
        }
        val invalidPage = realBytes.copyOf()
        invalidPage[0] = 0
        invalidPage[1] = 0
        assertThrowsIllegalArgument("page 0 rejected") {
            Qcf4LayoutOracleV2.fromUnverifiedBytesForTesting(invalidPage)
        }
    }

    @Test
    fun directParityWithProductionQuranRangeEngineOnRealQcf4Asset() {
        val bytes = loadRealQcf4Bytes()
        val prodEngine = QuranRangeEngine(PackedQcf4LineLayout(bytes))
        val oracle = Qcf4LayoutOracleV2.fromBytes(bytes)

        data class ParityCase(
            val label: String,
            val start: AyahCoordinateV2,
            val end: AyahCoordinateV2,
            val route: QuranRouteV2,
            val prodDirection: QuranTraversalDirection,
        )

        val cases = listOf(
            ParityCase(
                "reverse_cross_page_114_6_to_111_1",
                AyahCoordinateV2(114, 6),
                AyahCoordinateV2(111, 1),
                QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS,
                QuranTraversalDirection.REVERSE_SURAH_ORDER,
            ),
            ParityCase(
                "reverse_114_1_to_111_5",
                AyahCoordinateV2(114, 1),
                AyahCoordinateV2(111, 5),
                QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS,
                QuranTraversalDirection.REVERSE_SURAH_ORDER,
            ),
            ParityCase(
                "reverse_single_surah_114_1_to_114_3",
                AyahCoordinateV2(114, 1),
                AyahCoordinateV2(114, 3),
                QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS,
                QuranTraversalDirection.REVERSE_SURAH_ORDER,
            ),
            ParityCase(
                "forward_fatiha_1_1_to_1_7",
                AyahCoordinateV2(1, 1),
                AyahCoordinateV2(1, 7),
                QuranRouteV2.FORWARD,
                QuranTraversalDirection.FORWARD_QURAN,
            ),
            ParityCase(
                "forward_cross_surah_2_280_to_3_10",
                AyahCoordinateV2(2, 280),
                AyahCoordinateV2(3, 10),
                QuranRouteV2.FORWARD,
                QuranTraversalDirection.FORWARD_QURAN,
            ),
        )

        for (c in cases) {
            val prodResult = prodEngine.calculate(
                QuranRangeRequest(
                    track = "general_hifz",
                    activityType = "new_hifz",
                    selection = QuranSelection.Ayahs(
                        QuranLocation(c.start.surah, c.start.ayah),
                        QuranLocation(c.end.surah, c.end.ayah),
                    ),
                    direction = c.prodDirection,
                ),
            )
            val oracleResult = oracle.measureSpan(c.start, c.end, c.route)

            assertEquals("${c.label}: lineKeys mismatch", prodResult.qcfLineKeys, oracleResult.uniqueLineKeys)
            assertEquals("${c.label}: lineCount mismatch", prodResult.qcfLineKeys.size.toLong(), oracleResult.uniqueLineCount)
            assertEquals("${c.label}: segment count mismatch", prodResult.orderedSegments.size, oracleResult.segments.size)

            val oracleExactDouble = oracleResult.achievementPagesCanonical.toDouble()
            assertEquals("${c.label}: exactPages mismatch", prodResult.exactPages, oracleExactDouble, 1e-11)
        }

        // Continuous stretch parity (matching HifzSpanRules): 114:1..114:3 + 112:1..112:4 spans through 113
        val continuousOracle = oracle.measureEntries(
            entries = listOf(
                AyahSpanEntryV2(AyahCoordinateV2(114, 1), AyahCoordinateV2(114, 3)),
                AyahSpanEntryV2(AyahCoordinateV2(112, 1), AyahCoordinateV2(112, 4)),
            ),
            route = QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS,
            continuousAchievement = true,
        )
        val prodContinuous = prodEngine.calculate(
            QuranRangeRequest(
                track = "general_hifz",
                activityType = "new_hifz",
                selection = QuranSelection.Ayahs(QuranLocation(114, 1), QuranLocation(112, 4)),
                direction = QuranTraversalDirection.REVERSE_SURAH_ORDER,
            ),
        )
        assertEquals(prodContinuous.qcfLineKeys, continuousOracle.uniqueLineKeys)
        assertEquals(prodContinuous.qcfLineKeys.size.toLong(), continuousOracle.uniqueLineCount)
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
        // 1. Sard achievement (142 unique lines) vs loose workload (9.5 + 9.5 = 19, ESTIMATED) vs legacy ("0")
        val sardAchievementCanonical = ReportDecimalRulesV2.exactLinesToCanonicalPages(142L)
        assertEquals("9.466666666667", sardAchievementCanonical)
        assertEquals("9.47", ReportAnalyticsV2.formatDisplay(sardAchievementCanonical))
        assertEquals("0", Qcf4LayoutOracleV2.legacyPageFormula(startPage = 604, endPage = 594))

        val sardWorkload = ReportAnalyticsV2.sumWorkloadPages(listOf("9.5", "9.5"))
        assertEquals(MetricStateV2.ESTIMATED, sardWorkload.state)
        assertEquals("19", sardWorkload.value)

        // 2. Tathbit workload (exact lines: 30 + 15 + 75 = 120 lines = 8 pages, KNOWN)
        val tathbitWorkloadExact = ReportAnalyticsV2.sumExactLineWorkload(listOf(30L, 15L, 75L))
        assertEquals(MetricStateV2.KNOWN, tathbitWorkloadExact.state)
        assertEquals("8", tathbitWorkloadExact.value)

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

        val uncapped = ReportAnalyticsV2.computeTargetProgress(
            achievementPages = "3.5",
            targetPages = "2.5",
        )
        assertEquals(MetricStateV2.KNOWN, uncapped.achievementPercent.state)
        assertEquals("140", uncapped.achievementPercent.value)
        assertEquals("0", uncapped.remainingPages.value)
        assertEquals("1", uncapped.surplusPages.value)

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
