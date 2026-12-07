package com.mohammedsamir.halaqati.domain.report.v2.analytics

import com.mohammedsamir.halaqati.domain.report.v2.ReportDecimalRulesV2
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Valid metric states aligned strictly 1-to-1 with the P0 snapshot schema
 * (`known`, `estimated`, `not_applicable`, `unknown`).
 */
enum class MetricStateV2(val wireName: String) {
    KNOWN("known"),
    ESTIMATED("estimated"),
    NOT_APPLICABLE("not_applicable"),
    UNKNOWN("unknown");

    companion object {
        private val byWire = entries.associateBy { it.wireName }
        fun fromWire(value: String): MetricStateV2? = byWire[value]
    }
}

/**
 * Canonical V2 metric container enforcing zero-denominator protection,
 * JS/JSON safe-integer bounds (`0..2^53-1`), and `evaluatedCount <= sampleCount`
 * invariants at construction time.
 */
data class MetricValueV2(
    val state: MetricStateV2,
    val value: String?,
    val unit: String,
    val denominator: String? = null,
    val sampleCount: Long? = null,
    val evaluatedCount: Long? = null,
    val displayValue: String? = null,
    val reasonCode: String? = null,
) {
    init {
        require(unit.isNotEmpty()) { "Metric unit must be non-empty" }
        val isKnownOrEstimated = state == MetricStateV2.KNOWN || state == MetricStateV2.ESTIMATED
        if (isKnownOrEstimated) {
            require(value != null && ReportDecimalRulesV2.canonicalDecimalRegex.matches(value)) {
                "Known/estimated metric requires canonical decimal value, got '$value'"
            }
        } else {
            require(value == null) {
                "Non-known metric (${state.wireName}) must have null value, got '$value'"
            }
        }
        if (denominator != null) {
            require(ReportDecimalRulesV2.positiveCanonicalDecimalRegex.matches(denominator)) {
                "Denominator must be a positive canonical decimal (zero/negative rejected), got '$denominator'"
            }
        }
        if (sampleCount != null) {
            require(sampleCount in 0L..MAX_SAFE_INTEGER) {
                "sampleCount must be in 0..$MAX_SAFE_INTEGER, got $sampleCount"
            }
        }
        if (evaluatedCount != null) {
            require(evaluatedCount in 0L..MAX_SAFE_INTEGER) {
                "evaluatedCount must be in 0..$MAX_SAFE_INTEGER, got $evaluatedCount"
            }
        }
        if (sampleCount != null && evaluatedCount != null) {
            require(evaluatedCount <= sampleCount) {
                "evaluatedCount ($evaluatedCount) cannot exceed sampleCount ($sampleCount)"
            }
        }
    }

    /**
     * Converts this metric into the snapshot wire map format validated by `ReportSemanticValidatorV2`.
     */
    fun toSnapshotMap(): Map<String, Any?> = buildMap {
        put("state", state.wireName)
        put("value", value)
        put("unit", unit)
        if (denominator != null) put("denominator", denominator)
        if (sampleCount != null) put("sampleCount", sampleCount)
        if (evaluatedCount != null) put("evaluatedCount", evaluatedCount)
        if (reasonCode != null) put("reasonCode", reasonCode)
    }

    companion object {
        /** Maximum exact IEEE-754 / JSON safe integer (`2^53 - 1`). */
        const val MAX_SAFE_INTEGER: Long = 9_007_199_254_740_991L
    }
}

/**
 * Configurable provisional policy defaults corresponding to Open Decisions
 * `O1`–`O7`, `O13`, `O15`, and `O20` in `10-open-decisions-ar.md`.
 */
data class AnalyticsPolicyV2(
    /** O1: Unknown historical membership dates policy. */
    val membershipFallbackMode: String = "estimated_evidence_window_or_null",
    /** O2: Frozen phase reuse policy (exact phase or full non-overlapping partition). */
    val frozenPhaseMode: String = "exact_phase_or_full_partition_flag_suspect_zero",
    /** O3: Non-ayah loose recitation policy. */
    val looseRecitationMode: String = "workload_always_estimated_achievement_labeled",
    /** O4: Attendance denominator policy. */
    val attendanceDenominatorMode: String = "expected_held_sessions_separate_recorded_rate",
    /** O5: Quality aggregation policy. */
    val qualityWeightingMode: String = "positive_pages_weighted_evaluated_only",
    /** O6: Ranking tie policy (`competition_113` with Top-N tie inclusion). */
    val rankingTiePolicy: String = "competition_113",
    val includeTiesAtTopNBoundary: Boolean = true,
    /** O7: Canonical decimal and Mushaf line precision rules. */
    val linesPerPage: Long = Qcf4LayoutOracleV2.DEFAULT_LINES_PER_PAGE,
    val canonicalMaxFractionDigits: Int = 12,
    val displayDecimalPlaces: Int = 2,
    val displayRoundingMode: RoundingMode = RoundingMode.HALF_UP,
    /** O13: Period comparison baseline rule. */
    val comparisonWindowMode: String = "previous_full_calendar_month_or_equal_duration",
    /** O15: Subperiod target policy (no silent prorating). */
    val subperiodTargetMode: String = "no_prorating_not_applicable",
    /** O20: Heuristic forecast minimum eligibility thresholds. */
    val forecastMinObservations: Int = 5,
    val forecastMinRemainingScheduledSessions: Int = 2,
) {
    init {
        require(linesPerPage > 0L) { "linesPerPage must be positive" }
        require(canonicalMaxFractionDigits in 1..18) { "canonicalMaxFractionDigits out of range" }
        require(displayDecimalPlaces in 0..6) { "displayDecimalPlaces out of range" }
        require(forecastMinObservations >= 1) { "forecastMinObservations must be >= 1" }
        require(forecastMinRemainingScheduledSessions >= 1) { "forecastMinRemainingScheduledSessions must be >= 1" }
    }

    companion object {
        fun provisionalDefaults(): AnalyticsPolicyV2 = AnalyticsPolicyV2()
    }
}

data class QualityObservationV2(
    val pagesWeight: String,
    val qualityScore: String?,
)

enum class SortDirectionV2(val wireName: String) {
    DESCENDING("desc"),
    ASCENDING("asc"),
}

data class RankCandidateV2(
    val id: String,
    val score: String?,
) {
    init {
        require(id.isNotBlank()) { "Rank candidate id must be non-blank" }
    }
}

data class RankedEntryV2(
    val id: String,
    val score: String?,
    val rank: Int?,
)

data class TopNRankingResultV2(
    val allEntries: List<RankedEntryV2>,
    val topEntries: List<RankedEntryV2>,
    val requestedTopN: Int?,
    val tieExpanded: Boolean,
    val tiePolicy: String,
)

data class TargetProgressV2(
    val achievementPercent: MetricValueV2,
    val remainingPages: MetricValueV2,
    val surplusPages: MetricValueV2,
)

data class ForecastInputV2(
    val observedAchievementPages: String,
    val eligibleObservedSessions: Int,
    val remainingScheduledSessions: Int,
    val targetPages: String?,
    val uncertainMembership: Boolean = false,
    val incompleteSource: Boolean = false,
    val missingSchedule: Boolean = false,
)

data class ForecastResultV2(
    val projectedAdditionalPages: MetricValueV2,
    val projectedTotalPages: MetricValueV2,
    val observedRatePerSession: MetricValueV2,
    val isHeuristic: Boolean = true,
    val officialEligibilityAllowed: Boolean = false,
    val reasonCode: String? = null,
)

/**
 * Pure JVM P2 Analytics Engine for Report Engine V2 (`04-metrics-contract-ar.md`, `10-open-decisions-ar.md`).
 *
 * Implements:
 * - Exact integer-line workload aggregation (`sumExactLineWorkload`) vs explicitly-labeled loose decimal workload (`O3`/`O7`)
 * - Page-weighted quality excluding unevaluated rows with strict `0..100` score and non-negative weight guards (`O5`)
 * - Competition ranking (`1, 1, 3`) with duplicate/blank ID rejection and Top-N tie inclusion (`O6`)
 * - Heuristic forecast with strict minimum observation/schedule/target gates (`O20`)
 * - Target achievement / remaining / surplus with zero-denominator protection (`O15`)
 * - Exact canonical decimal formatting and HALF_UP display rounding (`O7`)
 */
object ReportAnalyticsV2 {

    private val ZERO = BigDecimal.ZERO
    private val HUNDRED = BigDecimal.valueOf(100L)

    /**
     * Strict zero/negative denominator guard.
     */
    fun requirePositiveDenominator(denominator: BigDecimal, label: String = "denominator"): BigDecimal {
        require(denominator.compareTo(ZERO) > 0) {
            "Zero or negative $label is not allowed: ${denominator.toPlainString()}"
        }
        return denominator
    }

    /**
     * Divides [numerator] by positive [denominator] and formats as a canonical decimal string (O7).
     * Throws [IllegalArgumentException] if [denominator] <= 0.
     */
    fun divideCanonical(
        numerator: BigDecimal,
        denominator: BigDecimal,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): String {
        requirePositiveDenominator(denominator)
        val quotient = numerator.divide(denominator, policy.canonicalMaxFractionDigits, RoundingMode.HALF_UP)
        return formatCanonical(quotient, policy)
    }

    /**
     * Formats a [BigDecimal] as a canonical decimal string matching `ReportDecimalRulesV2`.
     */
    fun formatCanonical(
        value: BigDecimal,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): String {
        val scaled = if (value.scale() > policy.canonicalMaxFractionDigits) {
            value.setScale(policy.canonicalMaxFractionDigits, RoundingMode.HALF_UP)
        } else {
            value
        }
        return ReportDecimalRulesV2.normalizeDecimalString(scaled.toPlainString())
    }

    /**
     * Formats a canonical decimal string for fixed-decimal display (default 2 decimal places, HALF_UP).
     */
    fun formatDisplay(
        canonicalDecimal: String,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): String {
        val normalized = ReportDecimalRulesV2.normalizeDecimalString(canonicalDecimal)
        return BigDecimal(normalized)
            .setScale(policy.displayDecimalPlaces, policy.displayRoundingMode)
            .toPlainString()
    }

    /**
     * Sums exact integer line counts across ayah-level recitation spans FIRST,
     * then divides by [AnalyticsPolicyV2.linesPerPage] (default 15) exactly ONCE (`O7`).
     *
     * Eliminates rounding drift from accumulating pre-rounded page strings (e.g. `1/15 + 1/15 + 1/15 == 0.2`).
     */
    fun sumExactLineWorkload(
        lineCounts: List<Long>,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): MetricValueV2 {
        var totalLines = 0L
        for (lines in lineCounts) {
            require(lines >= 0L) { "Exact line count cannot be negative: $lines" }
            totalLines = try {
                Math.addExact(totalLines, lines)
            } catch (e: ArithmeticException) {
                throw IllegalArgumentException("Exact line count sum overflow", e)
            }
        }
        val canonical = ReportDecimalRulesV2.exactLinesToCanonicalPages(totalLines, policy.linesPerPage)
        val count = lineCounts.size.toLong()
        return MetricValueV2(
            state = MetricStateV2.KNOWN,
            value = canonical,
            unit = "pages",
            sampleCount = count,
            evaluatedCount = count,
            displayValue = formatDisplay(canonical, policy),
        )
    }

    /**
     * Sums loose (non-ayah / decimal-string) workload page inputs without intermediate display rounding.
     *
     * Explicitly marks the result as [MetricStateV2.ESTIMATED] (`reasonCode = "LOOSE_DECIMAL_INPUT"`)
     * so pre-rounded or loose non-ayah decimals are never silently presented as exact line-level totals (`O3`/`O7`).
     * For ayah-level spans, callers MUST use [sumExactLineWorkload].
     */
    fun sumWorkloadPages(
        pageStrings: List<String>,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): MetricValueV2 {
        var total = ZERO
        for (raw in pageStrings) {
            val normalized = ReportDecimalRulesV2.normalizeDecimalString(raw)
            val parsed = BigDecimal(normalized)
            require(parsed.compareTo(ZERO) >= 0) { "Workload pages cannot be negative: $raw" }
            total = total.add(parsed)
        }
        val canonical = formatCanonical(total, policy)
        val count = pageStrings.size.toLong()
        return MetricValueV2(
            state = MetricStateV2.ESTIMATED,
            value = canonical,
            unit = "pages",
            sampleCount = count,
            evaluatedCount = count,
            displayValue = formatDisplay(canonical, policy),
            reasonCode = "LOOSE_DECIMAL_INPUT",
        )
    }

    /**
     * Computes page-weighted quality (`sum(score * positivePages) / sum(positivePages)`)
     * strictly excluding unevaluated (`qualityScore == null`) and zero-weight rows (`O5`).
     *
     * Enforces:
     * - `pagesWeight >= 0` for every observation (negative weights rejected)
     * - `0 <= qualityScore <= 100` for every non-null observation (out-of-range scores rejected)
     * - `evaluatedCount <= sampleCount` and `MetricStateV2.UNKNOWN` when 0 rows are evaluated.
     */
    fun computeWeightedQuality(
        observations: List<QualityObservationV2>,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): MetricValueV2 {
        val sampleCount = observations.size.toLong()
        var weightedSum = ZERO
        var totalWeight = ZERO
        var evaluatedCount = 0L

        for (obs in observations) {
            val weight = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(obs.pagesWeight))
            require(weight.compareTo(ZERO) >= 0) {
                "pagesWeight cannot be negative: ${obs.pagesWeight}"
            }
            val scoreRaw = obs.qualityScore ?: continue
            val score = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(scoreRaw))
            require(score.compareTo(ZERO) >= 0 && score.compareTo(HUNDRED) <= 0) {
                "qualityScore must be in 0..100, got '$scoreRaw'"
            }
            if (weight.compareTo(ZERO) == 0) continue
            weightedSum = weightedSum.add(score.multiply(weight))
            totalWeight = totalWeight.add(weight)
            evaluatedCount++
        }

        if (evaluatedCount == 0L || totalWeight.compareTo(ZERO) <= 0) {
            return MetricValueV2(
                state = MetricStateV2.UNKNOWN,
                value = null,
                unit = "percent",
                denominator = null,
                sampleCount = sampleCount,
                evaluatedCount = 0L,
                reasonCode = "NO_EVALUATED_OBSERVATIONS",
            )
        }

        val canonicalQuality = divideCanonical(weightedSum, totalWeight, policy)
        val canonicalWeight = formatCanonical(totalWeight, policy)
        return MetricValueV2(
            state = MetricStateV2.KNOWN,
            value = canonicalQuality,
            unit = "percent",
            denominator = canonicalWeight,
            sampleCount = sampleCount,
            evaluatedCount = evaluatedCount,
            displayValue = formatDisplay(canonicalQuality, policy),
        )
    }

    /**
     * Computes uncapped `achievement_percent`, `remaining_pages`, and `surplus_pages` against [targetPages].
     * Protects against null, zero, or negative denominators by returning `NOT_APPLICABLE`.
     */
    fun computeTargetProgress(
        achievementPages: String,
        targetPages: String?,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): TargetProgressV2 {
        val achievement = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(achievementPages))
        require(achievement.compareTo(ZERO) >= 0) { "achievementPages cannot be negative: $achievementPages" }

        if (targetPages == null) {
            val naPercent = MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "percent", reasonCode = "NO_TARGET")
            val naPages = MetricValueV2(MetricStateV2.NOT_APPLICABLE, null, "pages", reasonCode = "NO_TARGET")
            return TargetProgressV2(naPercent, naPages, naPages)
        }

        val target = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(targetPages))
        if (target.compareTo(ZERO) <= 0) {
            val naPercent = MetricValueV2(
                state = MetricStateV2.NOT_APPLICABLE,
                value = null,
                unit = "percent",
                reasonCode = "ZERO_OR_NON_POSITIVE_TARGET",
            )
            val naPages = MetricValueV2(
                state = MetricStateV2.NOT_APPLICABLE,
                value = null,
                unit = "pages",
                reasonCode = "ZERO_OR_NON_POSITIVE_TARGET",
            )
            return TargetProgressV2(naPercent, naPages, naPages)
        }

        val pctCanonical = divideCanonical(achievement.multiply(HUNDRED), target, policy)
        val targetCanonical = formatCanonical(target, policy)
        val remaining = target.subtract(achievement).max(ZERO)
        val surplus = achievement.subtract(target).max(ZERO)
        val remainingCanonical = formatCanonical(remaining, policy)
        val surplusCanonical = formatCanonical(surplus, policy)

        return TargetProgressV2(
            achievementPercent = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = pctCanonical,
                unit = "percent",
                denominator = targetCanonical,
                displayValue = formatDisplay(pctCanonical, policy),
            ),
            remainingPages = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = remainingCanonical,
                unit = "pages",
                displayValue = formatDisplay(remainingCanonical, policy),
            ),
            surplusPages = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = surplusCanonical,
                unit = "pages",
                displayValue = formatDisplay(surplusCanonical, policy),
            ),
        )
    }

    /**
     * Standard competition ranking (`1, 1, 3`) with deterministic secondary ordering by `id`,
     * strict duplicate/blank stable-ID rejection, and Top-N tie inclusion (`O6`).
     */
    fun rankCompetition(
        candidates: List<RankCandidateV2>,
        direction: SortDirectionV2 = SortDirectionV2.DESCENDING,
        topN: Int? = null,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): TopNRankingResultV2 {
        if (topN != null) {
            require(topN >= 1) { "topN must be >= 1, got $topN" }
        }

        val seenIds = HashSet<String>(candidates.size)
        val scored = mutableListOf<Pair<RankCandidateV2, BigDecimal>>()
        val unscored = mutableListOf<RankCandidateV2>()

        for (candidate in candidates) {
            require(candidate.id.isNotBlank()) { "Rank candidate id must be non-blank" }
            require(seenIds.add(candidate.id)) {
                "Duplicate rank candidate id: ${candidate.id}"
            }
            if (candidate.score == null) {
                unscored.add(candidate)
            } else {
                val normalized = ReportDecimalRulesV2.normalizeDecimalString(candidate.score)
                scored.add(candidate.copy(score = normalized) to BigDecimal(normalized))
            }
        }

        val comparator = Comparator<Pair<RankCandidateV2, BigDecimal>> { a, b ->
            val cmp = when (direction) {
                SortDirectionV2.DESCENDING -> b.second.compareTo(a.second)
                SortDirectionV2.ASCENDING -> a.second.compareTo(b.second)
            }
            if (cmp != 0) cmp else a.first.id.compareTo(b.first.id)
        }
        scored.sortWith(comparator)
        unscored.sortBy { it.id }

        val ranked = mutableListOf<RankedEntryV2>()
        var previousScore: BigDecimal? = null
        var previousRank = 0

        for ((index, pair) in scored.withIndex()) {
            val (candidate, scoreValue) = pair
            val rank = if (previousScore != null && scoreValue.compareTo(previousScore) == 0) {
                previousRank
            } else {
                index + 1
            }
            ranked.add(RankedEntryV2(id = candidate.id, score = candidate.score, rank = rank))
            previousScore = scoreValue
            previousRank = rank
        }
        for (candidate in unscored) {
            ranked.add(RankedEntryV2(id = candidate.id, score = null, rank = null))
        }

        val topEntries = if (topN == null) {
            ranked.filter { it.rank != null }
        } else if (policy.includeTiesAtTopNBoundary) {
            ranked.filter { it.rank != null && it.rank <= topN }
        } else {
            ranked.filter { it.rank != null }.take(topN)
        }

        val tieExpanded = topN != null && topEntries.size > topN
        return TopNRankingResultV2(
            allEntries = ranked,
            topEntries = topEntries,
            requestedTopN = topN,
            tieExpanded = tieExpanded,
            tiePolicy = policy.rankingTiePolicy,
        )
    }

    /**
     * Heuristic pace forecast (`O20`).
     *
     * Requires:
     * - `eligibleObservedSessions >= policy.forecastMinObservations` (default 5)
     * - `remainingScheduledSessions >= policy.forecastMinRemainingScheduledSessions` (default 2)
     * - Positive known `targetPages > 0`
     * - No uncertain membership, incomplete source, or missing schedule
     *
     * Emits `MetricStateV2.ESTIMATED` when eligible, or `MetricStateV2.NOT_APPLICABLE` otherwise.
     */
    fun computeHeuristicForecast(
        input: ForecastInputV2,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): ForecastResultV2 {
        val observed = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(input.observedAchievementPages))
        require(observed.compareTo(ZERO) >= 0) { "observedAchievementPages cannot be negative" }
        require(input.eligibleObservedSessions >= 0) { "eligibleObservedSessions cannot be negative" }
        require(input.remainingScheduledSessions >= 0) { "remainingScheduledSessions cannot be negative" }

        val rejectionReason: String? = when {
            input.uncertainMembership -> "UNCERTAIN_MEMBERSHIP"
            input.incompleteSource -> "INCOMPLETE_SOURCE"
            input.missingSchedule -> "MISSING_SCHEDULE"
            input.eligibleObservedSessions < policy.forecastMinObservations -> "INSUFFICIENT_OBSERVATIONS"
            input.remainingScheduledSessions < policy.forecastMinRemainingScheduledSessions -> "INSUFFICIENT_REMAINING_SESSIONS"
            input.targetPages == null -> "MISSING_TARGET"
            BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(input.targetPages)).compareTo(ZERO) <= 0 -> "NON_POSITIVE_TARGET"
            else -> null
        }

        if (rejectionReason != null) {
            val sample = input.eligibleObservedSessions.toLong()
            val naPages = MetricValueV2(
                state = MetricStateV2.NOT_APPLICABLE,
                value = null,
                unit = "pages",
                sampleCount = sample,
                evaluatedCount = sample,
                reasonCode = rejectionReason,
            )
            val naRate = MetricValueV2(
                state = MetricStateV2.NOT_APPLICABLE,
                value = null,
                unit = "pages_per_session",
                sampleCount = sample,
                evaluatedCount = sample,
                reasonCode = rejectionReason,
            )
            return ForecastResultV2(
                projectedAdditionalPages = naPages,
                projectedTotalPages = naPages,
                observedRatePerSession = naRate,
                isHeuristic = true,
                officialEligibilityAllowed = false,
                reasonCode = rejectionReason,
            )
        }

        val obsDenom = BigDecimal.valueOf(input.eligibleObservedSessions.toLong())
        val remSessions = BigDecimal.valueOf(input.remainingScheduledSessions.toLong())
        val denomStr = input.eligibleObservedSessions.toString()
        val sample = input.eligibleObservedSessions.toLong()

        val rateCanonical = divideCanonical(observed, obsDenom, policy)
        val additionalCanonical = divideCanonical(observed.multiply(remSessions), obsDenom, policy)
        val totalProjected = observed.add(BigDecimal(additionalCanonical))
        val totalCanonical = formatCanonical(totalProjected, policy)

        return ForecastResultV2(
            projectedAdditionalPages = MetricValueV2(
                state = MetricStateV2.ESTIMATED,
                value = additionalCanonical,
                unit = "pages",
                denominator = denomStr,
                sampleCount = sample,
                evaluatedCount = sample,
                displayValue = formatDisplay(additionalCanonical, policy),
            ),
            projectedTotalPages = MetricValueV2(
                state = MetricStateV2.ESTIMATED,
                value = totalCanonical,
                unit = "pages",
                denominator = denomStr,
                sampleCount = sample,
                evaluatedCount = sample,
                displayValue = formatDisplay(totalCanonical, policy),
            ),
            observedRatePerSession = MetricValueV2(
                state = MetricStateV2.ESTIMATED,
                value = rateCanonical,
                unit = "pages_per_session",
                denominator = denomStr,
                sampleCount = sample,
                evaluatedCount = sample,
                displayValue = formatDisplay(rateCanonical, policy),
            ),
            isHeuristic = true,
            officialEligibilityAllowed = false,
            reasonCode = null,
        )
    }
}
