package com.mohammedsamir.halaqati.domain.report.v2.analytics

import com.mohammedsamir.halaqati.domain.report.v2.ReportDecimalRulesV2
import java.math.BigDecimal

/**
 * Audience / report surface governing behavior note visibility (`R2-34/35/36`, `T28`).
 */
enum class BehaviorAudienceV2(val wireName: String) {
    /** Staff individual report: authorized internal notes and guardian notes visible. */
    STAFF_INDIVIDUAL("staff_individual"),

    /** Group behavior report (`behavior_group`): internal notes strictly redacted. */
    BEHAVIOR_GROUP("behavior_group"),

    /** Guardian report (`guardian`): internal notes strictly redacted; only guardian-visible notes allowed. */
    GUARDIAN("guardian"),
}

data class BehaviorEvaluationInputV2(
    val evaluationId: String,
    val studentId: String,
    val criterionId: String,
    val rubricVersion: String,
    /** 1..5 rubric score, or null when unevaluated. */
    val score: Int?,
    val internalNote: String? = null,
    val guardianVisibleNote: String? = null,
) {
    init {
        require(evaluationId.isNotBlank()) { "evaluationId must be non-blank" }
        require(studentId.isNotBlank()) { "studentId must be non-blank" }
        require(criterionId.isNotBlank()) { "criterionId must be non-blank" }
        require(rubricVersion.isNotBlank()) { "rubricVersion must be non-blank" }
        if (score != null) {
            require(score in BehaviorAndPointsAnalyticsV2.MIN_BEHAVIOR_SCORE..BehaviorAndPointsAnalyticsV2.MAX_BEHAVIOR_SCORE) {
                "Behavior score must be in 1..5, got $score"
            }
        }
    }
}

data class RedactedBehaviorNoteV2(
    val evaluationId: String,
    val studentId: String,
    val criterionId: String,
    val internalNote: String?,
    val guardianVisibleNote: String?,
    val internalNoteRedacted: Boolean,
)

data class BehaviorCriterionSummaryV2(
    val criterionId: String,
    val rubricVersion: String,
    val averageScore: MetricValueV2,
    val minScore: Int?,
    val maxScore: Int?,
)

data class BehaviorReportSummaryV2(
    val audience: BehaviorAudienceV2,
    val rubricVersions: Set<String>,
    val overallAverageScore: MetricValueV2,
    val byCriterion: Map<String, BehaviorCriterionSummaryV2>,
    val visibleNotes: List<RedactedBehaviorNoteV2>,
    val redactedInternalNoteCount: Int,
)

data class BehaviorTrendResultV2(
    val previousRubricVersion: String,
    val currentRubricVersion: String,
    val comparable: Boolean,
    val delta: MetricValueV2,
    val reasonCode: String? = null,
)

/**
 * Non-page program assessment rubric observation (`O5`).
 */
data class ProgramRubricObservationV2(
    val evaluationId: String,
    val scaleId: String,
    val scaleMin: String,
    val scaleMax: String,
    val score: String?,
) {
    val normalizedScaleMin: String = ReportDecimalRulesV2.normalizeDecimalString(scaleMin)
    val normalizedScaleMax: String = ReportDecimalRulesV2.normalizeDecimalString(scaleMax)

    init {
        require(evaluationId.isNotBlank()) { "evaluationId must be non-blank" }
        require(scaleId.isNotBlank()) { "scaleId must be non-blank" }
        val minVal = BigDecimal(normalizedScaleMin)
        val maxVal = BigDecimal(normalizedScaleMax)
        require(maxVal.compareTo(minVal) > 0) {
            "scaleMax ($scaleMax) must be strictly greater than scaleMin ($scaleMin)"
        }
        if (score != null) {
            val scoreVal = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(score))
            require(scoreVal.compareTo(minVal) >= 0 && scoreVal.compareTo(maxVal) <= 0) {
                "Program rubric score '$score' out of scale [$scaleMin, $scaleMax] for scaleId=$scaleId"
            }
        }
    }
}

enum class PointSourceKindV2(val wireName: String) {
    RECITATION("recitation"),
    BONUS("bonus"),
}

data class PointEventInputV2(
    val eventId: String,
    val studentId: String,
    val kind: PointSourceKindV2,
    val points: String,
    /** Explicit scope ID (e.g. halaqaId/programId). Null or blank denotes unattributed bonus points. */
    val scopeId: String? = null,
    val sourceLabel: String? = null,
) {
    init {
        require(eventId.isNotBlank()) { "eventId must be non-blank" }
        require(studentId.isNotBlank()) { "studentId must be non-blank" }
        ReportDecimalRulesV2.normalizeDecimalString(points)
    }
}

data class PointsSummaryV2(
    val targetScopeId: String?,
    val recitationPoints: MetricValueV2,
    val scopedBonusPoints: MetricValueV2,
    val unattributedBonusPoints: MetricValueV2,
    val unattributedIncludedInTotal: Boolean,
    val outOfScopeBonusCount: Int,
    val totalPoints: MetricValueV2,
    val bySourceBreakdown: Map<String, MetricValueV2>,
)

/**
 * Pure JVM P2 Analytics Engine for Behavior Rubrics (`R2-34/35/36`, `T28`),
 * Non-Page Program Rubric Scale Guards (`O5`), and Recitation vs Scoped/Unattributed Points (`R2-37`, `R1-15`).
 */
object BehaviorAndPointsAnalyticsV2 {

    const val MIN_BEHAVIOR_SCORE: Int = 1
    const val MAX_BEHAVIOR_SCORE: Int = 5

    private val ZERO = BigDecimal.ZERO

    /**
     * Aggregates 1–5 behavior rubric evaluations with strict `rubricVersion` consistency checks
     * and mandatory internal-note redaction for `GUARDIAN` and `BEHAVIOR_GROUP` audiences (`R2-34/35/36`, `T28`).
     */
    fun summarizeBehavior(
        evaluations: List<BehaviorEvaluationInputV2>,
        audience: BehaviorAudienceV2,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): BehaviorReportSummaryV2 {
        val seenIds = HashSet<String>(evaluations.size)
        for (eval in evaluations) {
            require(seenIds.add(eval.evaluationId)) { "Duplicate behavior evaluationId: ${eval.evaluationId}" }
        }

        val rubricVersions = evaluations.map { it.rubricVersion }.toCollection(LinkedHashSet())
        val redactInternal = audience == BehaviorAudienceV2.GUARDIAN || audience == BehaviorAudienceV2.BEHAVIOR_GROUP

        var redactedCount = 0
        val notes = mutableListOf<RedactedBehaviorNoteV2>()
        for (eval in evaluations) {
            val hasInternal = !eval.internalNote.isNullOrBlank()
            val hasGuardian = !eval.guardianVisibleNote.isNullOrBlank()
            if (hasInternal && redactInternal) {
                redactedCount++
            }
            val exposedInternal = if (redactInternal) null else eval.internalNote?.takeIf { it.isNotBlank() }
            val exposedGuardian = eval.guardianVisibleNote?.takeIf { it.isNotBlank() }
            if (exposedInternal != null || exposedGuardian != null || (hasInternal && redactInternal)) {
                notes.add(
                    RedactedBehaviorNoteV2(
                        evaluationId = eval.evaluationId,
                        studentId = eval.studentId,
                        criterionId = eval.criterionId,
                        internalNote = exposedInternal,
                        guardianVisibleNote = exposedGuardian,
                        internalNoteRedacted = hasInternal && redactInternal,
                    ),
                )
            }
        }

        val byCriterion = LinkedHashMap<String, BehaviorCriterionSummaryV2>()
        val groupedByCriterion = evaluations.groupBy { it.criterionId }
        for ((criterionId, group) in groupedByCriterion) {
            val versions = group.map { it.rubricVersion }.toSet()
            val sampleCount = group.size.toLong()
            val scored = group.mapNotNull { it.score }
            val evaluatedCount = scored.size.toLong()

            val avgMetric = when {
                versions.size > 1 -> MetricValueV2(
                    state = MetricStateV2.NOT_APPLICABLE,
                    value = null,
                    unit = "rubric_1_5",
                    sampleCount = sampleCount,
                    evaluatedCount = evaluatedCount,
                    reasonCode = "INCOMPATIBLE_RUBRIC_VERSIONS",
                )

                scored.isEmpty() -> MetricValueV2(
                    state = MetricStateV2.UNKNOWN,
                    value = null,
                    unit = "rubric_1_5",
                    sampleCount = sampleCount,
                    evaluatedCount = 0L,
                    reasonCode = "NO_EVALUATED_OBSERVATIONS",
                )

                else -> {
                    val sum = BigDecimal.valueOf(scored.sumOf { it.toLong() })
                    val denom = BigDecimal.valueOf(evaluatedCount)
                    val avg = ReportAnalyticsV2.divideCanonical(sum, denom, policy)
                    MetricValueV2(
                        state = MetricStateV2.KNOWN,
                        value = avg,
                        unit = "rubric_1_5",
                        denominator = evaluatedCount.toString(),
                        sampleCount = sampleCount,
                        evaluatedCount = evaluatedCount,
                        displayValue = ReportAnalyticsV2.formatDisplay(avg, policy),
                    )
                }
            }

            byCriterion[criterionId] = BehaviorCriterionSummaryV2(
                criterionId = criterionId,
                rubricVersion = if (versions.size == 1) versions.first() else "mixed",
                averageScore = avgMetric,
                minScore = if (versions.size == 1) scored.minOrNull() else null,
                maxScore = if (versions.size == 1) scored.maxOrNull() else null,
            )
        }

        val totalSample = evaluations.size.toLong()
        val allScored = evaluations.mapNotNull { it.score }
        val totalEvaluated = allScored.size.toLong()

        val overallMetric = when {
            rubricVersions.size > 1 -> MetricValueV2(
                state = MetricStateV2.NOT_APPLICABLE,
                value = null,
                unit = "rubric_1_5",
                sampleCount = totalSample,
                evaluatedCount = totalEvaluated,
                reasonCode = "INCOMPATIBLE_RUBRIC_VERSIONS",
            )

            allScored.isEmpty() -> MetricValueV2(
                state = MetricStateV2.UNKNOWN,
                value = null,
                unit = "rubric_1_5",
                sampleCount = totalSample,
                evaluatedCount = 0L,
                reasonCode = "NO_EVALUATED_OBSERVATIONS",
            )

            else -> {
                val sum = BigDecimal.valueOf(allScored.sumOf { it.toLong() })
                val denom = BigDecimal.valueOf(totalEvaluated)
                val avg = ReportAnalyticsV2.divideCanonical(sum, denom, policy)
                MetricValueV2(
                    state = MetricStateV2.KNOWN,
                    value = avg,
                    unit = "rubric_1_5",
                    denominator = totalEvaluated.toString(),
                    sampleCount = totalSample,
                    evaluatedCount = totalEvaluated,
                    displayValue = ReportAnalyticsV2.formatDisplay(avg, policy),
                )
            }
        }

        return BehaviorReportSummaryV2(
            audience = audience,
            rubricVersions = rubricVersions,
            overallAverageScore = overallMetric,
            byCriterion = byCriterion,
            visibleNotes = notes,
            redactedInternalNoteCount = redactedCount,
        )
    }

    /**
     * Computes behavior trend delta between two periods gated strictly on matching `rubricVersion` (`T28`).
     * Mismatched rubric versions return `NOT_APPLICABLE` (`RUBRIC_VERSION_MISMATCH`).
     */
    fun computeBehaviorTrend(
        previousRubricVersion: String,
        previousAverage: MetricValueV2,
        currentRubricVersion: String,
        currentAverage: MetricValueV2,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): BehaviorTrendResultV2 {
        require(previousRubricVersion.isNotBlank()) { "previousRubricVersion must be non-blank" }
        require(currentRubricVersion.isNotBlank()) { "currentRubricVersion must be non-blank" }

        if (previousRubricVersion != currentRubricVersion) {
            return BehaviorTrendResultV2(
                previousRubricVersion = previousRubricVersion,
                currentRubricVersion = currentRubricVersion,
                comparable = false,
                delta = MetricValueV2(
                    state = MetricStateV2.NOT_APPLICABLE,
                    value = null,
                    unit = "rubric_1_5",
                    reasonCode = "RUBRIC_VERSION_MISMATCH",
                ),
                reasonCode = "RUBRIC_VERSION_MISMATCH",
            )
        }

        if (previousAverage.state != MetricStateV2.KNOWN || currentAverage.state != MetricStateV2.KNOWN) {
            return BehaviorTrendResultV2(
                previousRubricVersion = previousRubricVersion,
                currentRubricVersion = currentRubricVersion,
                comparable = true,
                delta = MetricValueV2(
                    state = MetricStateV2.UNKNOWN,
                    value = null,
                    unit = "rubric_1_5",
                    reasonCode = "MISSING_BEHAVIOR_BASELINE_OR_CURRENT",
                ),
                reasonCode = "MISSING_BEHAVIOR_BASELINE_OR_CURRENT",
            )
        }

        val diff = BigDecimal(currentAverage.value!!).subtract(BigDecimal(previousAverage.value!!))
        val diffCanonical = ReportAnalyticsV2.formatCanonical(diff, policy)
        return BehaviorTrendResultV2(
            previousRubricVersion = previousRubricVersion,
            currentRubricVersion = currentRubricVersion,
            comparable = true,
            delta = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = diffCanonical,
                unit = "rubric_1_5",
                displayValue = ReportAnalyticsV2.formatDisplay(diffCanonical, policy),
            ),
            reasonCode = null,
        )
    }

    /**
     * Computes equal-weight average for non-page program rubric assessments with strict scale guard (`O5`).
     *
     * Never averages observations with incompatible `(scaleId, scaleMin, scaleMax)` definitions:
     * returns `NOT_APPLICABLE` (`INCOMPATIBLE_RUBRIC_SCALES`) when mixed scales are encountered.
     */
    fun computeProgramRubricAverage(
        observations: List<ProgramRubricObservationV2>,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): MetricValueV2 {
        val seenIds = HashSet<String>(observations.size)
        for (obs in observations) {
            require(seenIds.add(obs.evaluationId)) { "Duplicate program evaluationId: ${obs.evaluationId}" }
        }

        val sampleCount = observations.size.toLong()
        if (observations.isEmpty()) {
            return MetricValueV2(
                state = MetricStateV2.UNKNOWN,
                value = null,
                unit = "rubric_score",
                sampleCount = 0L,
                evaluatedCount = 0L,
                reasonCode = "NO_EVALUATED_OBSERVATIONS",
            )
        }

        val distinctScales = observations.map { Triple(it.scaleId, it.normalizedScaleMin, it.normalizedScaleMax) }.toSet()
        val evaluated = observations.mapNotNull { it.score?.let { s -> BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(s)) } }
        val evaluatedCount = evaluated.size.toLong()

        if (distinctScales.size > 1) {
            return MetricValueV2(
                state = MetricStateV2.NOT_APPLICABLE,
                value = null,
                unit = "rubric_score",
                sampleCount = sampleCount,
                evaluatedCount = evaluatedCount,
                reasonCode = "INCOMPATIBLE_RUBRIC_SCALES",
            )
        }

        val scaleId = distinctScales.first().first
        if (evaluated.isEmpty()) {
            return MetricValueV2(
                state = MetricStateV2.UNKNOWN,
                value = null,
                unit = scaleId,
                sampleCount = sampleCount,
                evaluatedCount = 0L,
                reasonCode = "NO_EVALUATED_OBSERVATIONS",
            )
        }

        var sum = ZERO
        for (score in evaluated) {
            sum = sum.add(score)
        }
        val avg = ReportAnalyticsV2.divideCanonical(sum, BigDecimal.valueOf(evaluatedCount), policy)
        return MetricValueV2(
            state = MetricStateV2.KNOWN,
            value = avg,
            unit = scaleId,
            denominator = evaluatedCount.toString(),
            sampleCount = sampleCount,
            evaluatedCount = evaluatedCount,
            displayValue = ReportAnalyticsV2.formatDisplay(avg, policy),
        )
    }

    /**
     * Computes separated recitation points vs explicitly scoped bonus points vs unattributed bonus points
     * (`R2-37`, `R1-15`).
     *
     * Unattributed bonus points (`scopeId == null || scopeId.isBlank()`) are NEVER distributed into a
     * specific [targetScopeId] total; they are tracked separately and only included in [PointsSummaryV2.totalPoints]
     * when `targetScopeId == null && allowUnattributedInGeneralScope`.
     */
    fun computePointsSummary(
        events: List<PointEventInputV2>,
        targetScopeId: String? = null,
        allowUnattributedInGeneralScope: Boolean = false,
        policy: AnalyticsPolicyV2 = AnalyticsPolicyV2.provisionalDefaults(),
    ): PointsSummaryV2 {
        val seenIds = HashSet<String>(events.size)
        for (event in events) {
            require(seenIds.add(event.eventId)) { "Duplicate point eventId: ${event.eventId}" }
        }

        var recitationSum = ZERO
        var recitationCount = 0L
        var scopedBonusSum = ZERO
        var scopedBonusCount = 0L
        var unattributedBonusSum = ZERO
        var unattributedBonusCount = 0L
        var outOfScopeBonusCount = 0

        val sourceSums = LinkedHashMap<String, Pair<BigDecimal, Long>>()

        fun recordSource(label: String, amount: BigDecimal) {
            val prev = sourceSums[label] ?: (ZERO to 0L)
            sourceSums[label] = prev.first.add(amount) to (prev.second + 1L)
        }

        for (event in events) {
            val amount = BigDecimal(ReportDecimalRulesV2.normalizeDecimalString(event.points))
            val normalizedScope = event.scopeId?.trim()?.takeIf { it.isNotEmpty() }
            val sourceKey = event.sourceLabel?.trim()?.takeIf { it.isNotEmpty() } ?: event.kind.wireName

            when (event.kind) {
                PointSourceKindV2.RECITATION -> {
                    if (targetScopeId == null || normalizedScope == null || normalizedScope == targetScopeId) {
                        recitationSum = recitationSum.add(amount)
                        recitationCount++
                        recordSource(sourceKey, amount)
                    }
                }

                PointSourceKindV2.BONUS -> {
                    when {
                        normalizedScope == null -> {
                            unattributedBonusSum = unattributedBonusSum.add(amount)
                            unattributedBonusCount++
                            if (targetScopeId == null && allowUnattributedInGeneralScope) {
                                recordSource(sourceKey, amount)
                            }
                        }

                        targetScopeId == null || normalizedScope == targetScopeId -> {
                            scopedBonusSum = scopedBonusSum.add(amount)
                            scopedBonusCount++
                            recordSource(sourceKey, amount)
                        }

                        else -> {
                            outOfScopeBonusCount++
                        }
                    }
                }
            }
        }

        val includeUnattributed = targetScopeId == null && allowUnattributedInGeneralScope
        val totalSum = recitationSum
            .add(scopedBonusSum)
            .let { if (includeUnattributed) it.add(unattributedBonusSum) else it }

        val recitationCanonical = ReportAnalyticsV2.formatCanonical(recitationSum, policy)
        val scopedBonusCanonical = ReportAnalyticsV2.formatCanonical(scopedBonusSum, policy)
        val unattributedCanonical = ReportAnalyticsV2.formatCanonical(unattributedBonusSum, policy)
        val totalCanonical = ReportAnalyticsV2.formatCanonical(totalSum, policy)

        val totalCount = recitationCount + scopedBonusCount + if (includeUnattributed) unattributedBonusCount else 0L

        val breakdown = LinkedHashMap<String, MetricValueV2>(sourceSums.size)
        for ((label, pair) in sourceSums) {
            val canonical = ReportAnalyticsV2.formatCanonical(pair.first, policy)
            breakdown[label] = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = canonical,
                unit = "points",
                sampleCount = pair.second,
                evaluatedCount = pair.second,
                displayValue = ReportAnalyticsV2.formatDisplay(canonical, policy),
            )
        }

        return PointsSummaryV2(
            targetScopeId = targetScopeId,
            recitationPoints = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = recitationCanonical,
                unit = "points",
                sampleCount = recitationCount,
                evaluatedCount = recitationCount,
                displayValue = ReportAnalyticsV2.formatDisplay(recitationCanonical, policy),
            ),
            scopedBonusPoints = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = scopedBonusCanonical,
                unit = "points",
                sampleCount = scopedBonusCount,
                evaluatedCount = scopedBonusCount,
                displayValue = ReportAnalyticsV2.formatDisplay(scopedBonusCanonical, policy),
            ),
            unattributedBonusPoints = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = unattributedCanonical,
                unit = "points",
                sampleCount = unattributedBonusCount,
                evaluatedCount = unattributedBonusCount,
                displayValue = ReportAnalyticsV2.formatDisplay(unattributedCanonical, policy),
                reasonCode = if (unattributedBonusCount > 0L && !includeUnattributed) {
                    "UNATTRIBUTED_EXCLUDED_FROM_SCOPED_TOTAL"
                } else {
                    null
                },
            ),
            unattributedIncludedInTotal = includeUnattributed,
            outOfScopeBonusCount = outOfScopeBonusCount,
            totalPoints = MetricValueV2(
                state = MetricStateV2.KNOWN,
                value = totalCanonical,
                unit = "points",
                sampleCount = totalCount,
                evaluatedCount = totalCount,
                displayValue = ReportAnalyticsV2.formatDisplay(totalCanonical, policy),
            ),
            bySourceBreakdown = breakdown,
        )
    }
}
