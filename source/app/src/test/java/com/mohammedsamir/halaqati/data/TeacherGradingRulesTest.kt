package com.mohammedsamir.halaqati.data

import android.app.Application
import com.mohammedsamir.halaqati.exams.ExamRules
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TeacherGradingRulesTest {

    @Test
    fun defaultsMatchV7AndExamRules() {
        val d = TeacherGradingRules.DEFAULT

        assertEquals(1, d.recitation.maxMistakesPerPage)
        assertEquals(2, d.recitation.maxPromptsPerPage)
        assertEquals(20.0, d.recitation.mistakePenalty, 1e-6)
        assertEquals(5.0, d.recitation.promptPenalty, 1e-6)
        assertEquals(70.0, d.recitation.passMark, 1e-6)
        assertEquals(90.0, d.recitation.excellentMark, 1e-6)
        assertEquals(80.0, d.recitation.veryGoodMark, 1e-6)

        assertEquals(80.0, d.exams.passMark, 1e-6)
        assertEquals(95.0, d.exams.excellentMark, 1e-6)
        assertEquals(90.0, d.exams.veryGoodMark, 1e-6)
        assertEquals(85.0, d.exams.goodMark, 1e-6)
        assertEquals(2.0, d.exams.mistakeWeight, 1e-6)
        assertEquals(1.0, d.exams.hesitationWeight, 1e-6)
        assertEquals(0.5, d.exams.promptWeight, 1e-6)

        assertEquals(5.0, d.tilawah.jaliPenalty, 1e-6)
        assertEquals(2.5, d.tilawah.khafiPenalty, 1e-6)
        assertEquals(1.0, d.tilawah.ghunnaMaddPenalty, 1e-6)
        assertEquals(70.0, d.tilawah.passMark, 1e-6)
    }

    @Test
    fun fromJsonNullOrEmptyReturnsDefault() {
        assertEquals(TeacherGradingRules.DEFAULT, TeacherGradingRules.fromJson(null))
        assertEquals(TeacherGradingRules.DEFAULT, TeacherGradingRules.fromJson(JSONObject()))
    }

    @Test
    fun jsonRoundTripPreservesCustomValues() {
        val custom = TeacherGradingRules(
            recitation = TeacherGradingRules.RecitationSection(
                maxMistakesPerPage = 3,
                maxPromptsPerPage = 4,
                mistakePenalty = 10.0,
                promptPenalty = 2.5,
                passMark = 65.0,
                excellentMark = 92.0,
                veryGoodMark = 82.0,
            ),
            exams = TeacherGradingRules.ExamsSection(
                passMark = 75.0,
                excellentMark = 96.0,
                veryGoodMark = 88.0,
                goodMark = 80.0,
                mistakeWeight = 3.0,
                hesitationWeight = 1.5,
                promptWeight = 0.75,
            ),
            tilawah = TeacherGradingRules.TilawahSection(
                jaliPenalty = 6.0,
                khafiPenalty = 3.0,
                ghunnaMaddPenalty = 1.5,
                passMark = 72.0,
            ),
        )

        val serialized = custom.toJson()
        val restored = TeacherGradingRules.fromJson(JSONObject(serialized.toString()))
        assertEquals(custom, restored)
    }

    @Test
    fun normalizationClampsOutOfRangeAndOrdersThresholds() {
        val messy = TeacherGradingRules(
            recitation = TeacherGradingRules.RecitationSection(
                maxMistakesPerPage = 99,
                maxPromptsPerPage = -5,
                mistakePenalty = 150.0,
                promptPenalty = Double.NaN,
                passMark = 85.0,
                veryGoodMark = 70.0,
                excellentMark = 60.0,
            ),
            exams = TeacherGradingRules.ExamsSection(
                passMark = 90.0,
                goodMark = 80.0,
                veryGoodMark = 70.0,
                excellentMark = 60.0,
                mistakeWeight = -2.0,
                hesitationWeight = Double.POSITIVE_INFINITY,
                promptWeight = 80.0,
            ),
            tilawah = TeacherGradingRules.TilawahSection(
                jaliPenalty = -1.0,
                khafiPenalty = 99.0,
                ghunnaMaddPenalty = Double.NaN,
                passMark = 120.0,
            ),
        ).normalized()

        assertEquals(15, messy.recitation.maxMistakesPerPage)
        assertEquals(0, messy.recitation.maxPromptsPerPage)
        assertEquals(100.0, messy.recitation.mistakePenalty, 1e-6)
        assertEquals(5.0, messy.recitation.promptPenalty, 1e-6)
        assertEquals(85.0, messy.recitation.passMark, 1e-6)
        assertEquals(85.0, messy.recitation.veryGoodMark, 1e-6)
        assertEquals(85.0, messy.recitation.excellentMark, 1e-6)

        assertEquals(90.0, messy.exams.passMark, 1e-6)
        assertEquals(90.0, messy.exams.goodMark, 1e-6)
        assertEquals(90.0, messy.exams.veryGoodMark, 1e-6)
        assertEquals(90.0, messy.exams.excellentMark, 1e-6)
        assertEquals(0.0, messy.exams.mistakeWeight, 1e-6)
        assertEquals(1.0, messy.exams.hesitationWeight, 1e-6)
        assertEquals(50.0, messy.exams.promptWeight, 1e-6)

        assertEquals(0.0, messy.tilawah.jaliPenalty, 1e-6)
        assertEquals(50.0, messy.tilawah.khafiPenalty, 1e-6)
        assertEquals(1.0, messy.tilawah.ghunnaMaddPenalty, 1e-6)
        assertEquals(100.0, messy.tilawah.passMark, 1e-6)
    }

    @Test
    fun safetyScoringDefaultMatchesCalculateWithRules() {
        val cases = listOf(
            Triple(1.0, 0, 0),
            Triple(1.0, 1, 2),
            Triple(1.0, 2, 0),
            Triple(2.0, 2, 4),
            Triple(0.5, 0, 3),
        )
        for ((pages, mistakes, prompts) in cases) {
            val legacy = SafetyScoring.calculate(pages, mistakes, prompts)
            val custom = SafetyScoring.calculateWithRules(pages, mistakes, prompts)
            assertEquals("Mismatch for $pages/$mistakes/$prompts", legacy, custom, 1e-6)
        }
    }

    @Test
    fun safetyScoringRespectsCustomLimitsPenaltiesAndPassCap() {
        val relaxed = TeacherGradingRules.RecitationSection(
            maxMistakesPerPage = 2,
            maxPromptsPerPage = 3,
            mistakePenalty = 10.0,
            promptPenalty = 2.0,
            passMark = 75.0,
            veryGoodMark = 85.0,
            excellentMark = 95.0,
        )

        // 2 mistakes + 1 prompt on 1 page is allowed under relaxed rule -> 100 - (20 + 2) = 78.0
        val withinLimit = SafetyScoring.calculateWithRules(
            pages = 1.0,
            mistakes = 2,
            prompts = 1,
            rules = relaxed,
        )
        assertEquals(78.0, withinLimit, 1e-6)
        assertEquals("good", SafetyScoring.inferredEvaluationWithRules(withinLimit, true, relaxed))

        // 3 mistakes exceeds maxMistakesPerPage=2 -> raw = 70, capped at passMark - 0.1 = 74.9 -> min(70, 74.9) = 70.0
        val overMistakes = SafetyScoring.calculateWithRules(
            pages = 1.0,
            mistakes = 3,
            prompts = 0,
            rules = relaxed,
        )
        assertEquals(70.0, overMistakes, 1e-6)
        assertEquals("repeat", SafetyScoring.inferredEvaluationWithRules(overMistakes, true, relaxed))

        // 4 prompts exceeds maxPromptsPerPage=3 -> raw = 92, capped at passMark - 0.1 = 74.9
        val overPrompts = SafetyScoring.calculateWithRules(
            pages = 1.0,
            mistakes = 0,
            prompts = 4,
            rules = relaxed,
        )
        assertEquals(74.9, overPrompts, 1e-6)
        assertEquals("repeat", SafetyScoring.inferredEvaluationWithRules(overPrompts, true, relaxed))

        assertEquals("not_rated", SafetyScoring.inferredEvaluationWithRules(100.0, hasContent = false, rules = relaxed))
        assertEquals("very_good", SafetyScoring.inferredEvaluationWithRules(86.0, hasContent = true, rules = relaxed))
        assertEquals("excellent", SafetyScoring.inferredEvaluationWithRules(95.0, hasContent = true, rules = relaxed))
    }

    @Test
    fun examRulesSettingsWithTeacherRulesOverridesAllFields() {
        val base = ExamRules.Settings(passMark = 80.0, excellent = 95.0, veryGood = 90.0, good = 85.0, mistakeWeight = 2.0, hesitationWeight = 1.0, promptWeight = 0.5)
        val teacherExams = TeacherGradingRules.ExamsSection(
            passMark = 70.0,
            excellentMark = 92.0,
            veryGoodMark = 84.0,
            goodMark = 76.0,
            mistakeWeight = 4.0,
            hesitationWeight = 1.5,
            promptWeight = 1.0,
        )

        val merged = ExamRules.settingsWithTeacherRules(base, teacherExams)
        assertEquals(70.0, merged.passMark, 1e-6)
        assertEquals(92.0, merged.excellent, 1e-6)
        assertEquals(84.0, merged.veryGood, 1e-6)
        assertEquals(76.0, merged.good, 1e-6)
        assertEquals(4.0, merged.mistakeWeight, 1e-6)
        assertEquals(1.5, merged.hesitationWeight, 1e-6)
        assertEquals(1.0, merged.promptWeight, 1e-6)

        val score = ExamRules.deductionScore(mistakes = 2, hesitations = 2, prompts = 3, s = merged)
        assertEquals(86.0, score, 1e-6)
        assertTrue(ExamRules.passed(score, merged))
        assertEquals("جيد جدًا", ExamRules.gradeAr(score, merged))
        assertFalse(ExamRules.passed(69.5, merged))
    }
}
