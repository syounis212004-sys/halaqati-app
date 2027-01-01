package com.mohammedsamir.halaqati.data

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * V7: the circle's rule, the same on web, Android and the server (compute_recitation_scoring).
 * A mistake is a phrase (counted once however long); a prompt is one word, only legacy vowel pairs retain their historical weighting.
 * The most allowed on one page is ONE mistake and TWO prompts (a started page has the full allowance, more pages allow
 * proportionally more). safety = 100 - (20 * mistakes + 5 * prompts) / pages. Going over the allowance is always "repeat":
 * the percentage is then capped at 69.9 so it never contradicts the grade. A single page marked over its own limit
 * (mushaf marking: more than one mistake or more than two prompts on that page) is also "repeat" (overLimitPage).
 */
object SafetyScoring {
    private fun isOver(
        mistakes: Int,
        prompts: Int,
        lines: Double,
        rules: TeacherGradingRules.RecitationSection,
    ): Boolean {
        val allowance = max(1.0, ceil(lines / 15.0 - 1e-9))
        return mistakes.coerceAtLeast(0) > rules.maxMistakesPerPage * allowance ||
            prompts.coerceAtLeast(0) > rules.maxPromptsPerPage * allowance
    }

    /** 15 lines are assumed per full Mushaf page when no QCF line selection is present. */
    fun calculate(pages: Double, mistakes: Int, prompts: Int, heardLines: Double? = null, overLimitPage: Boolean = false): Double =
        calculateWithRules(
            pages = pages,
            mistakes = mistakes,
            prompts = prompts,
            heardLines = heardLines,
            overLimitPage = overLimitPage,
            rules = TeacherGradingRules.RecitationSection.DEFAULT,
        )

    /** Rule-aware scoring for NEW recitations using the teacher's isolated grading rules. */
    fun calculateWithRules(
        pages: Double,
        mistakes: Int,
        prompts: Int,
        heardLines: Double? = null,
        overLimitPage: Boolean = false,
        rules: TeacherGradingRules.RecitationSection = TeacherGradingRules.RecitationSection.DEFAULT,
    ): Double {
        val r = rules.normalized()
        val p = pages.coerceAtLeast(0.0)
        val lines = heardLines?.coerceAtLeast(0.0) ?: (p * 15.0)
        if (p <= 0.0 || lines <= 0.0) return 0.0
        val raw = 100.0 - 15.0 * (r.mistakePenalty * mistakes.coerceAtLeast(0) + r.promptPenalty * prompts.coerceAtLeast(0)) / lines
        val failCap = (r.passMark - 0.1).coerceAtLeast(0.0)
        val capped = if (overLimitPage || isOver(mistakes, prompts, lines, r)) minOf(raw, failCap) else raw
        return floor(capped.coerceIn(0.0, 100.0) * 10.0 + 0.5 + 1e-9) / 10.0
    }

    fun inferredEvaluation(safety: Double, hasContent: Boolean = true): String =
        inferredEvaluationWithRules(
            safety = safety,
            hasContent = hasContent,
            rules = TeacherGradingRules.RecitationSection.DEFAULT,
        )

    fun inferredEvaluationWithRules(
        safety: Double,
        hasContent: Boolean = true,
        rules: TeacherGradingRules.RecitationSection = TeacherGradingRules.RecitationSection.DEFAULT,
    ): String {
        if (!hasContent) return "not_rated"
        val r = rules.normalized()
        return when {
            safety + 1e-9 >= r.excellentMark -> "excellent"
            safety + 1e-9 >= r.veryGoodMark -> "very_good"
            safety + 1e-9 >= r.passMark -> "good"
            else -> "repeat"
        }
    }

    /** A penalty unit is one mistake or four prompts. */
    fun penaltyUnits(mistakes: Int, prompts: Int): Double =
        mistakes.coerceAtLeast(0) + prompts.coerceAtLeast(0) * 0.25

    fun points(pages: Double, mistakes: Int, prompts: Int): Double {
        val p = pages.coerceAtLeast(0.0)
        if (p <= 0.0) return 0.0
        val value = (p - penaltyUnits(mistakes, prompts) * 0.25).coerceAtLeast(0.0)
        return floor(value * 100.0 + 0.5 + 1e-9) / 100.0
    }
}
