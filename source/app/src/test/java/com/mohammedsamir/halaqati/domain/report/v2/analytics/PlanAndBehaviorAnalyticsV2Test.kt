package com.mohammedsamir.halaqati.domain.report.v2.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PlanAndBehaviorAnalyticsV2Test {

    private fun assertThrowsIllegalArgument(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException for $label")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    // --- O2: Frozen Phases ---

    @Test
    fun frozenPhaseExactMatchAuthoritativeNonZeroAndAuthoritativeZero() {
        val nonZero = PlanMetricsV2.resolveFrozenPhases(
            reportFrom = "2025-01-01",
            reportTo = "2025-01-31",
            phases = listOf(
                PlanPhaseWindowV2("P1", "2025-01-01", "2025-01-31", FrozenRecordStatusV2.AUTHORITATIVE, "12.5"),
            ),
        )
        assertEquals(FrozenResolutionModeV2.EXACT_PHASE_FROZEN, nonZero.mode)
        assertEquals(MetricStateV2.KNOWN, nonZero.achievementPages.state)
        assertEquals("12.5", nonZero.achievementPages.value)
        assertEquals(listOf("P1"), nonZero.usedPhaseIds)
        assertTrue(nonZero.suspectZeroPhaseIds.isEmpty())

        // Authoritative zero is preserved as KNOWN("0") — never treated as null
        val authZero = PlanMetricsV2.resolveFrozenPhases(
            reportFrom = "2025-02-01",
            reportTo = "2025-02-28",
            phases = listOf(
                PlanPhaseWindowV2("P2", "2025-02-01", "2025-02-28", FrozenRecordStatusV2.AUTHORITATIVE, "0"),
            ),
        )
        assertEquals(FrozenResolutionModeV2.EXACT_PHASE_FROZEN, authZero.mode)
        assertEquals(MetricStateV2.KNOWN, authZero.achievementPages.state)
        assertEquals("0", authZero.achievementPages.value)
    }

    @Test
    fun frozenPhaseSuspectZeroAndNoneForceRecomputeWithoutOverwriting() {
        val suspect = PlanMetricsV2.resolveFrozenPhases(
            reportFrom = "2025-01-01",
            reportTo = "2025-01-31",
            phases = listOf(
                PlanPhaseWindowV2("P-SUS", "2025-01-01", "2025-01-31", FrozenRecordStatusV2.SUSPECT_ZERO, "0"),
            ),
        )
        assertEquals(FrozenResolutionModeV2.RECOMPUTE_REQUIRED, suspect.mode)
        assertEquals(MetricStateV2.UNKNOWN, suspect.achievementPages.state)
        assertNull(suspect.achievementPages.value)
        assertEquals("SUSPECT_FROZEN_ZERO", suspect.achievementPages.reasonCode)
        assertEquals(listOf("P-SUS"), suspect.suspectZeroPhaseIds)
        assertEquals(listOf("SUSPECT_FROZEN_ZERO:P-SUS"), suspect.warnings)

        val none = PlanMetricsV2.resolveFrozenPhases(
            reportFrom = "2025-01-01",
            reportTo = "2025-01-31",
            phases = listOf(
                PlanPhaseWindowV2("P-NONE", "2025-01-01", "2025-01-31", FrozenRecordStatusV2.NONE, null),
            ),
        )
        assertEquals(FrozenResolutionModeV2.RECOMPUTE_REQUIRED, none.mode)
        assertEquals(MetricStateV2.UNKNOWN, none.achievementPages.state)
        assertEquals("NO_FROZEN_RECORD", none.achievementPages.reasonCode)
    }

    @Test
    fun frozenPhaseFullNonOverlappingPartitionReusedAndOverlapOrSubperiodRejected() {
        // Contiguous non-overlapping partition covering Jan + Feb
        val partition = PlanMetricsV2.resolveFrozenPhases(
            reportFrom = "2025-01-01",
            reportTo = "2025-02-28",
            phases = listOf(
                PlanPhaseWindowV2("P1", "2025-01-01", "2025-01-31", FrozenRecordStatusV2.AUTHORITATIVE, "10"),
                PlanPhaseWindowV2("P2", "2025-02-01", "2025-02-28", FrozenRecordStatusV2.AUTHORITATIVE, "8.5"),
            ),
        )
        assertEquals(FrozenResolutionModeV2.FULL_PARTITION_FROZEN, partition.mode)
        assertEquals(MetricStateV2.KNOWN, partition.achievementPages.state)
        assertEquals("18.5", partition.achievementPages.value)
        assertEquals(listOf("P1", "P2"), partition.usedPhaseIds)

        // Overlapping phases -> rejected to prevent double count
        val overlap = PlanMetricsV2.resolveFrozenPhases(
            reportFrom = "2025-01-01",
            reportTo = "2025-02-28",
            phases = listOf(
                PlanPhaseWindowV2("P1", "2025-01-01", "2025-02-05", FrozenRecordStatusV2.AUTHORITATIVE, "10"),
                PlanPhaseWindowV2("P2", "2025-02-01", "2025-02-28", FrozenRecordStatusV2.AUTHORITATIVE, "8.5"),
            ),
        )
        assertEquals(FrozenResolutionModeV2.RECOMPUTE_REQUIRED, overlap.mode)
        assertEquals(MetricStateV2.UNKNOWN, overlap.achievementPages.state)
        assertEquals("OVERLAPPING_PHASES", overlap.achievementPages.reasonCode)

        // Subperiod (week 1 inside monthly phase) -> never reuses monthly frozen value
        val subperiod = PlanMetricsV2.resolveFrozenPhases(
            reportFrom = "2025-01-01",
            reportTo = "2025-01-07",
            phases = listOf(
                PlanPhaseWindowV2("P1", "2025-01-01", "2025-01-31", FrozenRecordStatusV2.AUTHORITATIVE, "10"),
            ),
        )
        assertEquals(FrozenResolutionModeV2.RECOMPUTE_REQUIRED, subperiod.mode)
        assertEquals(MetricStateV2.NOT_APPLICABLE, subperiod.achievementPages.state)
        assertNull(subperiod.achievementPages.value)
        assertEquals("PARTIAL_OR_SUBPERIOD_RECOMPUTE_REQUIRED", subperiod.achievementPages.reasonCode)
    }

    // --- O15: Subperiod Target Non-Prorating ---

    @Test
    fun subperiodTargetNeverSilentlyProratesAndExposesMonthlyContext() {
        val sub = PlanMetricsV2.evaluatePeriodTarget(
            achievementPages = "4",
            hasPlan = true,
            isSubperiod = true,
            approvedPeriodTargetPages = null,
            monthlyContextTargetPages = "20",
        )
        assertTrue(sub.hasPlan)
        assertTrue(sub.isSubperiod)
        assertEquals(MetricStateV2.NOT_APPLICABLE, sub.periodTarget.state)
        assertEquals("SUBPERIOD_NO_PRORATING", sub.periodTarget.reasonCode)
        assertEquals(MetricStateV2.NOT_APPLICABLE, sub.progress.achievementPercent.state)
        assertNull(sub.progress.achievementPercent.value)
        assertEquals(MetricStateV2.KNOWN, sub.monthlyContextTarget.state)
        assertEquals("20", sub.monthlyContextTarget.value)
        assertEquals("MONTHLY_TARGET_CONTEXT_ONLY", sub.monthlyContextTarget.reasonCode)

        val noPlan = PlanMetricsV2.evaluatePeriodTarget(
            achievementPages = "4",
            hasPlan = false,
            isSubperiod = false,
            approvedPeriodTargetPages = null,
        )
        assertEquals(MetricStateV2.NOT_APPLICABLE, noPlan.periodTarget.state)
        assertEquals("NO_PLAN", noPlan.periodTarget.reasonCode)
        assertEquals(MetricStateV2.NOT_APPLICABLE, noPlan.progress.achievementPercent.state)
    }

    // --- O3: Loose Non-Ayah Workload vs Estimated Achievement ---

    @Test
    fun looseNonAyahRecordsAlwaysEnterWorkloadAndTagEstimatedAchievement() {
        val mixed = PlanMetricsV2.computeWorkloadAndAchievementWithLoose(
            exactAchievementLines = 30L, // 2 pages
            exactWorkloadLineCounts = listOf(15L, 15L), // 2 pages
            loosePageStrings = listOf("1.5"),
            allowLooseInEstimatedAchievement = true,
        )
        assertTrue(mixed.hasLooseRecords)
        assertEquals(1L, mixed.looseRecordCount)
        assertEquals(MetricStateV2.ESTIMATED, mixed.workloadPages.state)
        assertEquals("3.5", mixed.workloadPages.value)
        assertEquals(MetricStateV2.KNOWN, mixed.exactAchievementPages.state)
        assertEquals("2", mixed.exactAchievementPages.value)
        assertEquals(MetricStateV2.ESTIMATED, mixed.combinedAchievementPages.state)
        assertEquals("3.5", mixed.combinedAchievementPages.value)
        assertTrue(mixed.looseIncludedInAchievement)

        // When policy excludes loose from achievement, workload still includes loose (ESTIMATED) while achievement stays exact KNOWN
        val excluded = PlanMetricsV2.computeWorkloadAndAchievementWithLoose(
            exactAchievementLines = 30L,
            exactWorkloadLineCounts = listOf(15L, 15L),
            loosePageStrings = listOf("1.5"),
            allowLooseInEstimatedAchievement = false,
        )
        assertEquals(MetricStateV2.ESTIMATED, excluded.workloadPages.state)
        assertEquals("3.5", excluded.workloadPages.value)
        assertEquals(MetricStateV2.KNOWN, excluded.combinedAchievementPages.state)
        assertEquals("2", excluded.combinedAchievementPages.value)
        assertFalse(excluded.looseIncludedInAchievement)
    }

    // --- O13: Calendar-Month vs Equal-Duration Comparisons ---

    @Test
    fun comparisonWindowCalendarMonthVsCustomEqualDurationAndDeltaDisclosures() {
        val marchWindow = PlanMetricsV2.resolveComparisonWindow(
            currentFrom = "2025-03-01",
            currentTo = "2025-03-31",
            preset = ComparisonWindowPresetV2.CALENDAR_MONTH,
        )
        assertEquals("2025-02-01", marchWindow.previousFrom)
        assertEquals("2025-02-28", marchWindow.previousTo)
        assertEquals(31L, marchWindow.currentDays)
        assertEquals(28L, marchWindow.previousDays)
        assertTrue(marchWindow.unequalDurationDisclosed)

        val delta = PlanMetricsV2.computePeriodComparisonDelta(
            window = marchWindow,
            currentMetric = MetricValueV2(MetricStateV2.KNOWN, "15", "pages"),
            previousMetric = MetricValueV2(MetricStateV2.KNOWN, "10", "pages"),
            currentSessionCount = 12,
            previousSessionCount = 10,
            currentRosterCount = 20,
            previousRosterCount = 18,
        )
        assertEquals(MetricStateV2.KNOWN, delta.absoluteDelta.state)
        assertEquals("5", delta.absoluteDelta.value)
        assertEquals(MetricStateV2.KNOWN, delta.percentChange.state)
        assertEquals("50", delta.percentChange.value)
        assertEquals(
            listOf("UNEQUAL_CALENDAR_DAYS:31_vs_28", "SESSION_COUNT_DIFF:12_vs_10", "ROSTER_COUNT_DIFF:20_vs_18"),
            delta.disclosures,
        )

        val customWindow = PlanMetricsV2.resolveComparisonWindow(
            currentFrom = "2025-03-11",
            currentTo = "2025-03-20",
            preset = ComparisonWindowPresetV2.CUSTOM_EQUAL_DURATION,
        )
        assertEquals("2025-03-01", customWindow.previousFrom)
        assertEquals("2025-03-10", customWindow.previousTo)
        assertEquals(10L, customWindow.currentDays)
        assertEquals(10L, customWindow.previousDays)
        assertFalse(customWindow.unequalDurationDisclosed)

        // Zero baseline protects against division by zero
        val zeroBaseDelta = PlanMetricsV2.computePeriodComparisonDelta(
            window = customWindow,
            currentMetric = MetricValueV2(MetricStateV2.KNOWN, "5", "pages"),
            previousMetric = MetricValueV2(MetricStateV2.KNOWN, "0", "pages"),
            currentSessionCount = 4,
            previousSessionCount = 4,
            currentRosterCount = 10,
            previousRosterCount = 10,
        )
        assertEquals("5", zeroBaseDelta.absoluteDelta.value)
        assertEquals(MetricStateV2.NOT_APPLICABLE, zeroBaseDelta.percentChange.state)
        assertEquals("ZERO_OR_NON_POSITIVE_BASELINE", zeroBaseDelta.percentChange.reasonCode)

        assertThrowsIllegalArgument("partial month passed to CALENDAR_MONTH preset") {
            PlanMetricsV2.resolveComparisonWindow("2025-03-01", "2025-03-15", ComparisonWindowPresetV2.CALENDAR_MONTH)
        }
    }

    // --- R2-34/35/36 & T28: Behavior Rubrics, Version Trend Gate, and Redaction ---

    @Test
    fun behaviorRubricsEnforce1To5BoundsRedactInternalNotesAndGateTrendByRubricVersion() {
        assertThrowsIllegalArgument("behavior score 0 rejected") {
            BehaviorEvaluationInputV2("E0", "S1", "discipline", "v1", 0)
        }
        assertThrowsIllegalArgument("behavior score 6 rejected") {
            BehaviorEvaluationInputV2("E6", "S1", "discipline", "v1", 6)
        }

        val evaluations = listOf(
            BehaviorEvaluationInputV2(
                evaluationId = "E1",
                studentId = "S1",
                criterionId = "discipline",
                rubricVersion = "v1",
                score = 5,
                internalNote = "Staff-only sensitive observation",
                guardianVisibleNote = "Great focus this week",
            ),
            BehaviorEvaluationInputV2(
                evaluationId = "E2",
                studentId = "S1",
                criterionId = "discipline",
                rubricVersion = "v1",
                score = 3,
                internalNote = "Follow up with supervisor",
                guardianVisibleNote = null,
            ),
            BehaviorEvaluationInputV2(
                evaluationId = "E3",
                studentId = "S1",
                criterionId = "discipline",
                rubricVersion = "v1",
                score = null,
            ),
        )

        val staffView = BehaviorAndPointsAnalyticsV2.summarizeBehavior(evaluations, BehaviorAudienceV2.STAFF_INDIVIDUAL)
        assertEquals(MetricStateV2.KNOWN, staffView.overallAverageScore.state)
        assertEquals("4", staffView.overallAverageScore.value)
        assertEquals(3L, staffView.overallAverageScore.sampleCount)
        assertEquals(2L, staffView.overallAverageScore.evaluatedCount)
        assertEquals(0, staffView.redactedInternalNoteCount)
        assertEquals("Staff-only sensitive observation", staffView.visibleNotes[0].internalNote)

        // Guardian & behavior_group MUST redact internal notes
        for (audience in listOf(BehaviorAudienceV2.GUARDIAN, BehaviorAudienceV2.BEHAVIOR_GROUP)) {
            val redacted = BehaviorAndPointsAnalyticsV2.summarizeBehavior(evaluations, audience)
            assertEquals(2, redacted.redactedInternalNoteCount)
            assertTrue(redacted.visibleNotes.all { it.internalNote == null })
            assertEquals("Great focus this week", redacted.visibleNotes[0].guardianVisibleNote)
        }

        // Rubric version trend gate
        val prevMetric = MetricValueV2(MetricStateV2.KNOWN, "3.5", "rubric_1_5")
        val currMetric = MetricValueV2(MetricStateV2.KNOWN, "4", "rubric_1_5")

        val sameVersionTrend = BehaviorAndPointsAnalyticsV2.computeBehaviorTrend("v1", prevMetric, "v1", currMetric)
        assertTrue(sameVersionTrend.comparable)
        assertEquals(MetricStateV2.KNOWN, sameVersionTrend.delta.state)
        assertEquals("0.5", sameVersionTrend.delta.value)

        val mismatchTrend = BehaviorAndPointsAnalyticsV2.computeBehaviorTrend("v1", prevMetric, "v2", currMetric)
        assertFalse(mismatchTrend.comparable)
        assertEquals(MetricStateV2.NOT_APPLICABLE, mismatchTrend.delta.state)
        assertNull(mismatchTrend.delta.value)
        assertEquals("RUBRIC_VERSION_MISMATCH", mismatchTrend.reasonCode)
    }

    // --- O5: Non-Page Program Rubric Scale Guard ---

    @Test
    fun programRubricEnforcesScaleBoundsAndNeverAveragesIncompatibleScales() {
        assertThrowsIllegalArgument("program score above scaleMax") {
            ProgramRubricObservationV2("P1", "tajweed_0_100", "0", "100", "105")
        }

        val uniform = BehaviorAndPointsAnalyticsV2.computeProgramRubricAverage(
            listOf(
                ProgramRubricObservationV2("P1", "tajweed_0_100", "0", "100", "80"),
                ProgramRubricObservationV2("P2", "tajweed_0_100", "0", "100", "90"),
                ProgramRubricObservationV2("P3", "tajweed_0_100", "0", "100", null),
            ),
        )
        assertEquals(MetricStateV2.KNOWN, uniform.state)
        assertEquals("85", uniform.value)
        assertEquals("tajweed_0_100", uniform.unit)
        assertEquals(3L, uniform.sampleCount)
        assertEquals(2L, uniform.evaluatedCount)

        val mixedScales = BehaviorAndPointsAnalyticsV2.computeProgramRubricAverage(
            listOf(
                ProgramRubricObservationV2("P1", "tajweed_0_100", "0", "100", "80"),
                ProgramRubricObservationV2("P2", "grade_1_5", "1", "5", "4"),
            ),
        )
        assertEquals(MetricStateV2.NOT_APPLICABLE, mixedScales.state)
        assertNull(mixedScales.value)
        assertEquals("INCOMPATIBLE_RUBRIC_SCALES", mixedScales.reasonCode)
    }

    // --- R2-37 & R1-15: Recitation vs Scoped/Unattributed Bonus Points ---

    @Test
    fun pointsSummarySeparatesRecitationScopedBonusAndUnattributedBonus() {
        val events = listOf(
            PointEventInputV2("PT1", "S1", PointSourceKindV2.RECITATION, "10", scopeId = "H1", sourceLabel = "recitation"),
            PointEventInputV2("PT2", "S1", PointSourceKindV2.BONUS, "5", scopeId = "H1", sourceLabel = "halaqa_bonus"),
            PointEventInputV2("PT3", "S1", PointSourceKindV2.BONUS, "20", scopeId = "H2", sourceLabel = "other_halaqa_bonus"),
            PointEventInputV2("PT4", "S1", PointSourceKindV2.BONUS, "7", scopeId = null, sourceLabel = "general_bonus"),
        )

        // Scoped to H1: includes recitation (10) + H1 bonus (5) = 15; excludes H2 bonus AND unattributed bonus (7)!
        val h1Summary = BehaviorAndPointsAnalyticsV2.computePointsSummary(
            events = events,
            targetScopeId = "H1",
            allowUnattributedInGeneralScope = true, // ignored for specific targetScopeId
        )
        assertEquals("10", h1Summary.recitationPoints.value)
        assertEquals("5", h1Summary.scopedBonusPoints.value)
        assertEquals("7", h1Summary.unattributedBonusPoints.value)
        assertEquals("UNATTRIBUTED_EXCLUDED_FROM_SCOPED_TOTAL", h1Summary.unattributedBonusPoints.reasonCode)
        assertFalse(h1Summary.unattributedIncludedInTotal)
        assertEquals(1, h1Summary.outOfScopeBonusCount)
        assertEquals("15", h1Summary.totalPoints.value)

        // General scope with allowUnattributedInGeneralScope=true: 10 + (5 + 20) + 7 = 42
        val generalSummary = BehaviorAndPointsAnalyticsV2.computePointsSummary(
            events = events,
            targetScopeId = null,
            allowUnattributedInGeneralScope = true,
        )
        assertEquals("10", generalSummary.recitationPoints.value)
        assertEquals("25", generalSummary.scopedBonusPoints.value)
        assertEquals("7", generalSummary.unattributedBonusPoints.value)
        assertTrue(generalSummary.unattributedIncludedInTotal)
        assertEquals("42", generalSummary.totalPoints.value)

        assertThrowsIllegalArgument("duplicate point eventId") {
            BehaviorAndPointsAnalyticsV2.computePointsSummary(
                listOf(
                    PointEventInputV2("DUP", "S1", PointSourceKindV2.RECITATION, "5"),
                    PointEventInputV2("DUP", "S1", PointSourceKindV2.BONUS, "3"),
                ),
            )
        }
    }
}
