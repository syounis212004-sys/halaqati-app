package com.mohammedsamir.halaqati.domain.report.v2.analytics

import com.mohammedsamir.halaqati.domain.report.v2.ReportDecimalRulesV2
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Frozen record provenance state for a plan phase (`O2`).
 */
enum class FrozenRecordStatusV2(val wireName: String) {
    /** No frozen record exists for this phase; must recompute from raw evidence. */
    NONE("none"),

    /** Authoritative frozen value (including confirmed legitimate zero). */
    AUTHORITATIVE("authoritative"),

    /** Legacy suspect zero (consult recovery semantics); flagged, never silently accepted or overwritten. */
    SUSPECT_ZERO("suspect_zero"),
}

/**
 * Resolution strategy selected for frozen phase reuse (`O2`).
 */
enum class FrozenResolutionModeV2(val wireName: String) {
    EXACT_PHASE_FROZEN("exact_phase_frozen"),
    FULL_PARTITION_FROZEN("full_partition_frozen"),
    RECOMPUTE_REQUIRED("recompute_required"),
}

data class PlanPhaseWindowV2(
    val phaseId: String,
    val fromDate: String,
    val toDate: String,
    val frozenStatus: FrozenRecordStatusV2,
    val frozenAchievementPages: String? = null,
    val targetPages: String? = null,
) {
    init {
        require(phaseId.isNotBlank()) { "phaseId must be non-blank" }
        val from = PlanMetricsV2.parseIsoDate(fromDate, "fromDate")
        val to = PlanMetricsV2.parseIsoDate(toDate, "toDate")
        require(!from.isAfter(to)) { "Phase $phaseId has fromDate ($fromDate) > toDate ($toDate)" }

        when (frozenStatus) {
            FrozenRecordStatusV2.NONE -> require(frozenAchievementPages == null) {
                "Phase $phaseId with frozenStatus=NONE must have null frozenAchievementPages"
            }

            FrozenRecordStatusV2.AUTHORITATIVE -> {
                require(frozenAchievementPages != null) {
                    "Phase $phaseId with frozenStatus=AUTHORITATIVE requires frozenAchievementPages"
                }
                val parsed = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(frozenAchievementPages))
                require(parsed.compareTo(BigDecimal.ZERO) >= 0) {
                    "Phase $phaseId frozenAchievementPages cannot be negative: $frozenAchievementPages"
                }
            }

            FrozenRecordStatusV2.SUSPECT_ZERO -> {
                if (frozenAchievementPages != null) {
                    val normalized = ReportDecimalRulesV2.normalizeDecimalString(frozenAchievementPages)
                    require(normalized == "0") {
                        "Phase $phaseId with frozenStatus=SUSPECT_ZERO must have null or '0' value, got '$frozenAchievementPages'"
                    }
                }
            }
        }
        if (targetPages != null) {
            val parsedTarget = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(targetPages))
            require(parsedTarget.compareTo(BigDecimal.ZERO) >= 0) {
                "Phase $phaseId targetPages cannot be negative: $targetPages"
            }
        }
    }
}

data class FrozenPhaseResolutionV2(
    val mode: FrozenResolutionModeV2,
    val achievementPages: MetricValueV2,
    val usedPhaseIds: List<String>,
    val suspectZeroPhaseIds: List<String>,
    val warnings: List<String>,
)

data class SubperiodTargetEvaluationV2(
    val hasPlan: Boolean,
    val isSubperiod: Boolean,
    val periodTarget: MetricValueV2,
    val monthlyContextTarget: MetricValueV2,
    val progress: TargetProgressV2,
)

data class LooseRecitationPolicyResultV2(
    val workloadPages: MetricValueV2,
    val exactAchievementPages: MetricValueV2,
    val looseFallbackPages: MetricValueV2,
    val combinedAchievementPages: MetricValueV2,
    val hasLooseRecords: Boolean,
    val looseRecordCount: Long,
    val looseIncludedInAchievement: Boolean,
)

enum class ComparisonWindowPresetV2(val wireName: String) {
    CALENDAR_MONTH("calendar_month"),
    CUSTOM_EQUAL_DURATION("custom_equal_duration"),
}

data class ComparisonWindowV2(
    val preset: ComparisonWindowPresetV2,
    val currentFrom: String,
    val currentTo: String,
    val currentDays: Long,
    val previousFrom: String,
    val previousTo: String,
    val previousDays: Long,
    val unequalDurationDisclosed: Boolean,
)

data class PeriodComparisonDeltaV2(
    val window: ComparisonWindowV2,
    val absoluteDelta: MetricValueV2,
    val percentChange: MetricValueV2,
    val currentSessionCount: Int,
    val previousSessionCount: Int,
    val currentRosterCount: Int,
    val previousRosterCount: Int,
    val disclosures: List<String>,
)

/**
 * Pure JVM P2 Plan, Loose-Recitation, Subperiod-Target, and Period-Comparison Analytics Engine
 * (`04-metrics-contract-ar.md`, `10-open-decisions-ar.md`: `O2`, `O3`, `O13`, `O15`).
 */
object PlanMetricsV2 {

    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val ZERO = BigDecimal.ZERO
    private val HUNDRED = BigDecimal.valueOf(100L)

    internal fun parseIsoDate(raw: String, label: String): LocalDate {
        require(ISO_DATE_REGEX.matches(raw)) { "$label must be ISO YYYY-MM-DD, got '$raw'" }
        return LocalDate.parse(raw)
    }

    /**
     * Resolves whether frozen phase values may be reused for `[reportFrom, reportTo]` (`O2`).
     *
     * Rules:
     * - Reuses frozen data ONLY on an exact phase window match OR a contiguous, non-overlapping full partition.
     * - Overlapping phases intersecting the report window are rejected to prevent double counting.
     * - Authoritative zero (`frozenStatus == AUTHORITATIVE`, value `"0"`) is preserved as `KNOWN("0")`.
     * - Legacy suspect zero (`SUSPECT_ZERO`) is explicitly flagged in [FrozenPhaseResolutionV2.suspectZeroPhaseIds]
     *   and forces `RECOMPUTE_REQUIRED` without overwriting or silently treating as valid zero.
     * - Subperiods or partial overlaps always force `RECOMPUTE_REQUIRED` (`NOT_APPLICABLE`).
     */
    fun resolveFrozenPhases(
        reportFrom: String,
        reportTo: String,
        phases: List<PlanPhaseWindowV2>,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): FrozenPhaseResolutionV2 {
        val from = parseIsoDate(reportFrom, "reportFrom")
        val to = parseIsoDate(reportTo, "reportTo")
        require(!from.isAfter(to)) { "reportFrom ($reportFrom) cannot be after reportTo ($reportTo)" }

        val seenIds = HashSet<String>(phases.size)
        for (phase in phases) {
            require(seenIds.add(phase.phaseId)) { "Duplicate phaseId: ${phase.phaseId}" }
        }

        val intersecting = phases.filter { p ->
            val pFrom = LocalDate.parse(p.fromDate)
            val pTo = LocalDate.parse(p.toDate)
            !pTo.isBefore(from) && !pFrom.isAfter(to)
        }.sortedWith(compareBy<PlanPhaseWindowV2> { it.fromDate }.thenBy { it.toDate }.thenBy { it.phaseId })

        if (intersecting.isEmpty()) {
            return FrozenPhaseResolutionV2(
                mode = FrozenResolutionModeV2.RECOMPUTE_REQUIRED,
                achievementPages = MetricValueV2(
                    state = MetricStateV2.NOT_APPLICABLE,
                    value = null,
                    unit = "pages",
                    reasonCode = "NO_MATCHING_PHASE",
                ),
                usedPhaseIds = emptyList(),
                suspectZeroPhaseIds = emptyList(),
                warnings = emptyList(),
            )
        }

        for (i in 0 until intersecting.size - 1) {
            val currentEnd = LocalDate.parse(intersecting[i].toDate)
            val nextStart = LocalDate.parse(intersecting[i + 1].fromDate)
            if (!nextStart.isAfter(currentEnd)) {
                return FrozenPhaseResolutionV2(
                    mode = FrozenResolutionModeV2.RECOMPUTE_REQUIRED,
                    achievementPages = MetricValueV2(
                        state = MetricStateV2.UNKNOWN,
                        value = null,
                        unit = "pages",
                        reasonCode = "OVERLAPPING_PHASES",
                    ),
                    usedPhaseIds = emptyList(),
                    suspectZeroPhaseIds = intersecting
                        .filter { it.frozenStatus == FrozenRecordStatusV2.SUSPECT_ZERO }
                        .map { it.phaseId },
                    warnings = listOf(
                        "OVERLAPPING_PHASES:${intersecting[i].phaseId}:${intersecting[i + 1].phaseId}",
                    ),
                )
            }
        }

        if (intersecting.size == 1 && intersecting[0].fromDate == reportFrom && intersecting[0].toDate == reportTo) {
            val phase = intersecting[0]
            return when (phase.frozenStatus) {
                FrozenRecordStatusV2.AUTHORITATIVE -> {
                    val canonical = ReportDecimalRulesV2.normalizeDecimalString(phase.frozenAchievementPages!!)
                    FrozenPhaseResolutionV2(
                        mode = FrozenResolutionModeV2.EXACT_PHASE_FROZEN,
                        achievementPages = MetricValueV2(
                            state = MetricStateV2.KNOWN,
                            value = canonical,
                            unit = "pages",
                            sampleCount = 1L,
                            evaluatedCount = 1L,
                            displayValue = ReportAnalyticsV2.formatDisplay(canonical, policy),
                        ),
                        usedPhaseIds = listOf(phase.phaseId),
                        suspectZeroPhaseIds = emptyList(),
                        warnings = emptyList(),
                    )
                }

                FrozenRecordStatusV2.SUSPECT_ZERO -> FrozenPhaseResolutionV2(
                    mode = FrozenResolutionModeV2.RECOMPUTE_REQUIRED,
                    achievementPages = MetricValueV2(
                        state = MetricStateV2.UNKNOWN,
                        value = null,
                        unit = "pages",
                        sampleCount = 1L,
                        evaluatedCount = 0L,
                        reasonCode = "SUSPECT_FROZEN_ZERO",
                    ),
                    usedPhaseIds = emptyList(),
                    suspectZeroPhaseIds = listOf(phase.phaseId),
                    warnings = listOf("SUSPECT_FROZEN_ZERO:${phase.phaseId}"),
                )

                FrozenRecordStatusV2.NONE -> FrozenPhaseResolutionV2(
                    mode = FrozenResolutionModeV2.RECOMPUTE_REQUIRED,
                    achievementPages = MetricValueV2(
                        state = MetricStateV2.UNKNOWN,
                        value = null,
                        unit = "pages",
                        sampleCount = 1L,
                        evaluatedCount = 0L,
                        reasonCode = "NO_FROZEN_RECORD",
                    ),
                    usedPhaseIds = emptyList(),
                    suspectZeroPhaseIds = emptyList(),
                    warnings = emptyList(),
                )
            }
        }

        val firstStartsAtReport = intersecting.first().fromDate == reportFrom
        val lastEndsAtReport = intersecting.last().toDate == reportTo
        var contiguous = firstStartsAtReport && lastEndsAtReport
        if (contiguous) {
            for (i in 0 until intersecting.size - 1) {
                val expectedNextStart = LocalDate.parse(intersecting[i].toDate).plusDays(1)
                val actualNextStart = LocalDate.parse(intersecting[i + 1].fromDate)
                if (expectedNextStart != actualNextStart) {
                    contiguous = false
                    break
                }
            }
        }

        if (!contiguous) {
            return FrozenPhaseResolutionV2(
                mode = FrozenResolutionModeV2.RECOMPUTE_REQUIRED,
                achievementPages = MetricValueV2(
                    state = MetricStateV2.NOT_APPLICABLE,
                    value = null,
                    unit = "pages",
                    reasonCode = "PARTIAL_OR_SUBPERIOD_RECOMPUTE_REQUIRED",
                ),
                usedPhaseIds = emptyList(),
                suspectZeroPhaseIds = intersecting
                    .filter { it.frozenStatus == FrozenRecordStatusV2.SUSPECT_ZERO }
                    .map { it.phaseId },
                warnings = listOf("PARTIAL_PHASE_OVERLAP_RECOMPUTE_REQUIRED"),
            )
        }

        val suspectIds = intersecting
            .filter { it.frozenStatus == FrozenRecordStatusV2.SUSPECT_ZERO }
            .map { it.phaseId }
        if (suspectIds.isNotEmpty()) {
            return FrozenPhaseResolutionV2(
                mode = FrozenResolutionModeV2.RECOMPUTE_REQUIRED,
                achievementPages = MetricValueV2(
                    state = MetricStateV2.UNKNOWN,
                    value = null,
                    unit = "pages",
                    sampleCount = intersecting.size.toLong(),
                    evaluatedCount = intersecting.count { it.frozenStatus == FrozenRecordStatusV2.AUTHORITATIVE }.toLong(),
                    reasonCode = "SUSPECT_FROZEN_ZERO_IN_PARTITION",
                ),
                usedPhaseIds = emptyList(),
                suspectZeroPhaseIds = suspectIds,
                warnings = suspectIds.map { "SUSPECT_FROZEN_ZERO:$it" },
            )
        }

        val missingIds = intersecting
            .filter { it.frozenStatus == FrozenRecordStatusV2.NONE }
            .map { it.phaseId }
        if (missingIds.isNotEmpty()) {
            return FrozenPhaseResolutionV2(
                mode = FrozenResolutionModeV2.RECOMPUTE_REQUIRED,
                achievementPages = MetricValueV2(
                    state = MetricStateV2.UNKNOWN,
                    value = null,
                    unit = "pages",
                    sampleCount = intersecting.size.toLong(),
                    evaluatedCount = intersecting.count { it.frozenStatus == FrozenRecordStatusV2.AUTHORITATIVE }.toLong(),
                    reasonCode = "INCOMPLETE_FROZEN_PARTITION",
                ),
                usedPhaseIds = emptyList(),
                suspectZeroPhaseIds = emptyList(),
                warnings = missingIds.map { "MISSING_FROZEN_RECORD:$it" },
            )
        }

        var sum = ZERO
        for (phase in intersecting) {
            sum = sum.add(BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(phase.frozenAchievementPages!!)))
        }
        val canonicalSum = ReportAnalyticsV2.formatCanonical(sum, policy)
        val count = intersecting.size.toLong()
        return FrozenPhaseResolutionV2(
            mode = FrozenResolutionModeV2.FULL_PARTITION_FROZEN,
            achievementPages = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = canonicalSum,
                unit = "pages",
                sampleCount = count,
                evaluatedCount = count,
                displayValue = ReportAnalyticsV2.formatDisplay(canonicalSum, policy),
            ),
            usedPhaseIds = intersecting.map { it.phaseId },
            suspectZeroPhaseIds = emptyList(),
            warnings = emptyList(),
        )
    }

    /**
     * Evaluates target progress honoring `O15` (no silent prorating for subperiods without
     * an approved subperiod target; monthly target is exposed strictly as context).
     */
    fun evaluatePeriodTarget(
        achievementPages: String,
        hasPlan: Boolean,
        isSubperiod: Boolean,
        approvedPeriodTargetPages: String?,
        monthlyContextTargetPages: String? = null,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): SubperiodTargetEvaluationV2 {
        val achievement = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(achievementPages))
        require(achievement.compareTo(ZERO) >= 0) { "achievementPages cannot be negative: $achievementPages" }

        if (!hasPlan) {
            val noPlanPages = MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "pages", reasonCode = "NO_PLAN")
            val noPlanPercent = MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "percent", reasonCode = "NO_PLAN")
            return SubperiodTargetEvaluationV2(
                hasPlan = false,
                isSubperiod = isSubperiod,
                periodTarget = noPlanPages,
                monthlyContextTarget = noPlanPages,
                progress = TargetProgressV2(noPlanPercent, noPlanPages, noPlanPages),
            )
        }

        val contextMetric = if (monthlyContextTargetPages != null) {
            val normalizedCtx = ReportDecimalRulesV2.normalizeDecimalString(monthlyContextTargetPages)
            val parsedCtx = BigDecimal(normalizedCtx)
            if (parsedCtx.compareTo(ZERO) > 0) {
                MetricValueV2(
                    state = MetricStateV2.KNOWN,
                    value = normalizedCtx,
                    unit = "pages",
                    displayValue = ReportAnalyticsV2.formatDisplay(normalizedCtx, policy),
                    reasonCode = "MONTHLY_TARGET_CONTEXT_ONLY",
                )
            } else {
                MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "pages", reasonCode = "NON_POSITIVE_MONTHLY_CONTEXT")
            }
        } else {
            MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "pages", reasonCode = "NO_MONTHLY_CONTEXT")
        }

        if (isSubperiod && approvedPeriodTargetPages == null) {
            val naPages = MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "pages", reasonCode = "SUBPERIOD_NO_PRORATING")
            val naPercent = MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "percent", reasonCode = "SUBPERIOD_NO_PRORATING")
            return SubperiodTargetEvaluationV2(
                hasPlan = true,
                isSubperiod = true,
                periodTarget = naPages,
                monthlyContextTarget = contextMetric,
                progress = TargetProgressV2(naPercent, naPages, naPages),
            )
        }

        val progress = ReportAnalyticsV2.computeTargetProgress(achievementPages, approvedPeriodTargetPages, policy)
        val periodTargetMetric = if (approvedPeriodTargetPages == null) {
            MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "pages", reasonCode = "NO_TARGET")
        } else {
            val normalizedTarget = ReportDecimalRulesV2.normalizeDecimalString(approvedPeriodTargetPages)
            if (BigDecimal(normalizedTarget).compareTo(ZERO) <= 0) {
                MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "pages", reasonCode = "ZERO_OR_NON_POSITIVE_TARGET")
            } else {
                MetricValueV2(
                    state = MetricStateV2.KNOWN,
                    value = normalizedTarget,
                    unit = "pages",
                    displayValue = ReportAnalyticsV2.formatDisplay(normalizedTarget, policy),
                )
            }
        }

        return SubperiodTargetEvaluationV2(
            hasPlan = true,
            isSubperiod = isSubperiod,
            periodTarget = periodTargetMetric,
            monthlyContextTarget = contextMetric,
            progress = progress,
        )
    }

    /**
     * Separates exact ayah-span line measurement from loose non-ayah fallback records (`O3`).
     *
     * - Loose records ALWAYS contribute to workload (and mark workload as `ESTIMATED` when present).
     * - Exact ayah-level achievement remains `KNOWN`.
     * - Combined achievement is tagged `ESTIMATED` whenever loose records are included (never silently `KNOWN`).
     */
    fun computeWorkloadAndAchievementWithLoose(
        exactAchievementLines: Long,
        exactWorkloadLineCounts: List<Long>,
        loosePageStrings: List<String>,
        allowLooseInEstimatedAchievement: Boolean = true,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): LooseRecitationPolicyResultV2 {
        require(exactAchievementLines >= 0L) { "exactAchievementLines cannot be negative: $exactAchievementLines" }

        val exactWorkloadMetric = ReportAnalyticsV2.sumExactLineWorkload(exactWorkloadLineCounts, policy)
        val exactAchievementCanonical = ReportDecimalRulesV2.exactLinesToCanonicalPages(
            exactAchievementLines,
            policy.linesPerPage,
        )
        val exactAchievementMetric = MetricValueV2(
            state = MetricStateV2.KNOWN,
            value = exactAchievementCanonical,
            unit = "pages",
            sampleCount = exactWorkloadLineCounts.size.toLong(),
            evaluatedCount = exactWorkloadLineCounts.size.toLong(),
            displayValue = ReportAnalyticsV2.formatDisplay(exactAchievementCanonical, policy),
        )

        var looseSum = ZERO
        for (raw in loosePageStrings) {
            val parsed = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(raw))
            require(parsed.compareTo(ZERO) >= 0) { "Loose pages cannot be negative: $raw" }
            looseSum = looseSum.add(parsed)
        }
        val looseCanonical = ReportAnalyticsV2.formatCanonical(looseSum, policy)
        val looseCount = loosePageStrings.size.toLong()
        val hasLoose = looseCount > 0L

        val looseFallbackMetric = MetricValueV2(
            state = if (hasLoose) MetricStateV2.ESTIMATED else MetricStateV2.KNOWN,
            value = looseCanonical,
            unit = "pages",
            sampleCount = looseCount,
            evaluatedCount = looseCount,
            displayValue = ReportAnalyticsV2.formatDisplay(looseCanonical, policy),
            reasonCode = if (hasLoose) "LOOSE_NON_AYAH_FALLBACK" else null,
        )

        val totalSample = exactWorkloadLineCounts.size.toLong() + looseCount
        val totalWorkloadDecimal = BigDecimal(exactWorkloadMetric.value!!).add(looseSum)
        val totalWorkloadCanonical = ReportAnalyticsV2.formatCanonical(totalWorkloadDecimal, policy)
        val workloadMetric = MetricValueV2(
            state = if (hasLoose) MetricStateV2.ESTIMATED else MetricStateV2.KNOWN,
            value = totalWorkloadCanonical,
            unit = "pages",
            sampleCount = totalSample,
            evaluatedCount = totalSample,
            displayValue = ReportAnalyticsV2.formatDisplay(totalWorkloadCanonical, policy),
            reasonCode = if (hasLoose) "INCLUDES_LOOSE_NON_AYAH_WORKLOAD" else null,
        )

        val includeLoose = hasLoose && allowLooseInEstimatedAchievement
        val combinedAchievementMetric = if (includeLoose) {
            val combined = BigDecimal(exactAchievementCanonical).add(looseSum)
            val combinedCanonical = ReportAnalyticsV2.formatCanonical(combined, policy)
            MetricValueV2(
                state = MetricStateV2.ESTIMATED,
                value = combinedCanonical,
                unit = "pages",
                sampleCount = totalSample,
                evaluatedCount = totalSample,
                displayValue = ReportAnalyticsV2.formatDisplay(combinedCanonical, policy),
                reasonCode = "ESTIMATED_WITH_LOOSE_NON_AYAH_RECORDS",
            )
        } else {
            exactAchievementMetric.copy(
                reasonCode = if (hasLoose) "LOOSE_RECORDS_EXCLUDED_FROM_ACHIEVEMENT" else null,
            )
        }

        return LooseRecitationPolicyResultV2(
            workloadPages = workloadMetric,
            exactAchievementPages = exactAchievementMetric,
            looseFallbackPages = looseFallbackMetric,
            combinedAchievementPages = combinedAchievementMetric,
            hasLooseRecords = hasLoose,
            looseRecordCount = looseCount,
            looseIncludedInAchievement = includeLoose,
        )
    }

    /**
     * Resolves the comparison baseline window (`O13`):
     * - [ComparisonWindowPresetV2.CALENDAR_MONTH]: previous complete calendar month (disclosing unequal day counts).
     * - [ComparisonWindowPresetV2.CUSTOM_EQUAL_DURATION]: immediately preceding equal-duration window.
     */
    fun resolveComparisonWindow(
        currentFrom: String,
        currentTo: String,
        preset: ComparisonWindowPresetV2,
    ): ComparisonWindowV2 {
        val from = parseIsoDate(currentFrom, "currentFrom")
        val to = parseIsoDate(currentTo, "currentTo")
        require(!from.isAfter(to)) { "currentFrom ($currentFrom) cannot be after currentTo ($currentTo)" }

        val currentDays = ChronoUnit.DAYS.between(from, to) + 1L
        return when (preset) {
            ComparisonWindowPresetV2.CALENDAR_MONTH -> {
                val ym = YearMonth.from(from)
                require(from == ym.atDay(1) && to == ym.atEndOfMonth()) {
                    "CALENDAR_MONTH preset requires full calendar month bounds, got $currentFrom..$currentTo"
                }
                val prevYm = ym.minusMonths(1)
                val prevFrom = prevYm.atDay(1)
                val prevTo = prevYm.atEndOfMonth()
                val prevDays = ChronoUnit.DAYS.between(prevFrom, prevTo) + 1L
                ComparisonWindowV2(
                    preset = preset,
                    currentFrom = currentFrom,
                    currentTo = currentTo,
                    currentDays = currentDays,
                    previousFrom = prevFrom.toString(),
                    previousTo = prevTo.toString(),
                    previousDays = prevDays,
                    unequalDurationDisclosed = currentDays != prevDays,
                )
            }

            ComparisonWindowPresetV2.CUSTOM_EQUAL_DURATION -> {
                val prevTo = from.minusDays(1)
                val prevFrom = prevTo.minusDays(currentDays - 1L)
                ComparisonWindowV2(
                    preset = preset,
                    currentFrom = currentFrom,
                    currentTo = currentTo,
                    currentDays = currentDays,
                    previousFrom = prevFrom.toString(),
                    previousTo = prevTo.toString(),
                    previousDays = currentDays,
                    unequalDurationDisclosed = false,
                )
            }
        }
    }

    /**
     * Computes absolute and relative deltas between current and previous metrics while disclosing
     * day, session, and roster count differences without fabricating normalized rates (`O13`).
     */
    fun computePeriodComparisonDelta(
        window: ComparisonWindowV2,
        currentMetric: MetricValueV2,
        previousMetric: MetricValueV2,
        currentSessionCount: Int,
        previousSessionCount: Int,
        currentRosterCount: Int,
        previousRosterCount: Int,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): PeriodComparisonDeltaV2 {
        require(currentSessionCount >= 0 && previousSessionCount >= 0) { "Session counts cannot be negative" }
        require(currentRosterCount >= 0 && previousRosterCount >= 0) { "Roster counts cannot be negative" }
        require(currentMetric.unit == previousMetric.unit) {
            "Cannot compare metrics with different units: ${currentMetric.unit} vs ${previousMetric.unit}"
        }

        val disclosures = buildList {
            if (window.unequalDurationDisclosed) {
                add("UNEQUAL_CALENDAR_DAYS:${window.currentDays}_vs_${window.previousDays}")
            }
            if (currentSessionCount != previousSessionCount) {
                add("SESSION_COUNT_DIFF:${currentSessionCount}_vs_${previousSessionCount}")
            }
            if (currentRosterCount != previousRosterCount) {
                add("ROSTER_COUNT_DIFF:${currentRosterCount}_vs_${previousRosterCount}")
            }
        }

        val currentUsable = currentMetric.state == MetricStateV2.KNOWN || currentMetric.state == MetricStateV2.ESTIMATED
        val previousUsable = previousMetric.state == MetricStateV2.KNOWN || previousMetric.state == MetricStateV2.ESTIMATED

        if (!currentUsable || !previousUsable) {
            return PeriodComparisonDeltaV2(
                window = window,
                absoluteDelta = MetricValueV2(
                    state = MetricStateV2.NOT_APPLICABLE,
                    value = null,
                    unit = currentMetric.unit,
                    reasonCode = "MISSING_COMPARISON_METRIC",
                ),
                percentChange = MetricValueV2(
                    state = MetricStateV2.NOT_APPLICABLE,
                    value = null,
                    unit = "percent",
                    reasonCode = "MISSING_COMPARISON_METRIC",
                ),
                currentSessionCount = currentSessionCount,
                previousSessionCount = previousSessionCount,
                currentRosterCount = currentRosterCount,
                previousRosterCount = previousRosterCount,
                disclosures = disclosures,
            )
        }

        val deltaState = if (currentMetric.state == MetricStateV2.ESTIMATED || previousMetric.state == MetricStateV2.ESTIMATED) {
            MetricStateV2.ESTIMATED
        } else {
            MetricStateV2.KNOWN
        }

        val curVal = BigDecimal(currentMetric.value!!)
        val prevVal = BigDecimal(previousMetric.value!!)
        val diff = curVal.subtract(prevVal)
        val diffCanonical = ReportAnalyticsV2.formatCanonical(diff, policy)

        val absDeltaMetric = MetricValueV2(
            state = deltaState,
            value = diffCanonical,
            unit = currentMetric.unit,
            displayValue = ReportAnalyticsV2.formatDisplay(diffCanonical, policy),
        )

        val pctMetric = if (prevVal.compareTo(ZERO) <= 0) {
            MetricValueV2(
                state = MetricStateV2.NOT_APPLICABLE,
                value = null,
                unit = "percent",
                reasonCode = "ZERO_OR_NON_POSITIVE_BASELINE",
            )
        } else {
            val pctCanonical = ReportAnalyticsV2.divideCanonical(diff.multiply(HUNDRED), prevVal, policy)
            MetricValueV2(
                state = deltaState,
                value = pctCanonical,
                unit = "percent",
                denominator = previousMetric.value,
                displayValue = ReportAnalyticsV2.formatDisplay(pctCanonical, policy),
            )
        }

        return PeriodComparisonDeltaV2(
            window = window,
            absoluteDelta = absDeltaMetric,
            percentChange = pctMetric,
            currentSessionCount = currentSessionCount,
            previousSessionCount = previousSessionCount,
            currentRosterCount = currentRosterCount,
            previousRosterCount = previousRosterCount,
            disclosures = disclosures,
        )
    }
}
