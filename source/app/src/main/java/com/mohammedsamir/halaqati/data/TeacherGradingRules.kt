package com.mohammedsamir.halaqati.data

import com.mohammedsamir.halaqati.exams.ExamRules
import org.json.JSONObject

/**
 * Per-teacher isolated grading rules covering recitation (hifz/sard/tathbit/review),
 * exams, and tilawah/tajweed. Pure Kotlin (no Android framework imports) so JVM tests run cleanly.
 */
data class TeacherGradingRules(
    val recitation: RecitationSection = RecitationSection.DEFAULT,
    val exams: ExamsSection = ExamsSection.DEFAULT,
    val tilawah: TilawahSection = TilawahSection.DEFAULT,
) {
    data class RecitationSection(
        val maxMistakesPerPage: Int = 1,
        val maxPromptsPerPage: Int = 2,
        val mistakePenalty: Double = 20.0,
        val promptPenalty: Double = 5.0,
        val passMark: Double = 70.0,
        val excellentMark: Double = 90.0,
        val veryGoodMark: Double = 80.0,
    ) {
        fun normalized(): RecitationSection {
            val safePass = passMark.finiteOr(DEFAULT.passMark).coerceIn(0.0, 100.0)
            val safeVeryGood = veryGoodMark.finiteOr(DEFAULT.veryGoodMark).coerceIn(safePass, 100.0)
            val safeExcellent = excellentMark.finiteOr(DEFAULT.excellentMark).coerceIn(safeVeryGood, 100.0)
            return RecitationSection(
                maxMistakesPerPage = maxMistakesPerPage.coerceIn(0, 15),
                maxPromptsPerPage = maxPromptsPerPage.coerceIn(0, 30),
                mistakePenalty = mistakePenalty.finiteOr(DEFAULT.mistakePenalty).coerceIn(0.0, 100.0),
                promptPenalty = promptPenalty.finiteOr(DEFAULT.promptPenalty).coerceIn(0.0, 100.0),
                passMark = safePass,
                excellentMark = safeExcellent,
                veryGoodMark = safeVeryGood,
            )
        }

        fun toJson(): JSONObject {
            val n = normalized()
            return JSONObject()
                .put("max_mistakes_per_page", n.maxMistakesPerPage)
                .put("max_prompts_per_page", n.maxPromptsPerPage)
                .put("mistake_penalty", n.mistakePenalty)
                .put("prompt_penalty", n.promptPenalty)
                .put("pass_mark", n.passMark)
                .put("excellent_mark", n.excellentMark)
                .put("very_good_mark", n.veryGoodMark)
        }

        companion object {
            val DEFAULT = RecitationSection()

            fun fromJson(json: JSONObject?): RecitationSection {
                if (json == null) return DEFAULT
                return RecitationSection(
                    maxMistakesPerPage = readInt(json, "max_mistakes_per_page", DEFAULT.maxMistakesPerPage),
                    maxPromptsPerPage = readInt(json, "max_prompts_per_page", DEFAULT.maxPromptsPerPage),
                    mistakePenalty = readDouble(json, "mistake_penalty", DEFAULT.mistakePenalty),
                    promptPenalty = readDouble(json, "prompt_penalty", DEFAULT.promptPenalty),
                    passMark = readDouble(json, "pass_mark", DEFAULT.passMark),
                    excellentMark = readDouble(json, "excellent_mark", DEFAULT.excellentMark),
                    veryGoodMark = readDouble(json, "very_good_mark", DEFAULT.veryGoodMark),
                ).normalized()
            }
        }
    }

    data class ExamsSection(
        val passMark: Double = 80.0,
        val excellentMark: Double = 95.0,
        val veryGoodMark: Double = 90.0,
        val goodMark: Double = 85.0,
        val mistakeWeight: Double = 2.0,
        val hesitationWeight: Double = 1.0,
        val promptWeight: Double = 0.5,
    ) {
        fun normalized(): ExamsSection {
            val safePass = passMark.finiteOr(DEFAULT.passMark).coerceIn(0.0, 100.0)
            val safeGood = goodMark.finiteOr(DEFAULT.goodMark).coerceIn(safePass, 100.0)
            val safeVeryGood = veryGoodMark.finiteOr(DEFAULT.veryGoodMark).coerceIn(safeGood, 100.0)
            val safeExcellent = excellentMark.finiteOr(DEFAULT.excellentMark).coerceIn(safeVeryGood, 100.0)
            return ExamsSection(
                passMark = safePass,
                excellentMark = safeExcellent,
                veryGoodMark = safeVeryGood,
                goodMark = safeGood,
                mistakeWeight = mistakeWeight.finiteOr(DEFAULT.mistakeWeight).coerceIn(0.0, 50.0),
                hesitationWeight = hesitationWeight.finiteOr(DEFAULT.hesitationWeight).coerceIn(0.0, 50.0),
                promptWeight = promptWeight.finiteOr(DEFAULT.promptWeight).coerceIn(0.0, 50.0),
            )
        }

        fun toExamSettings(): ExamRules.Settings {
            val n = normalized()
            return ExamRules.Settings(
                passMark = n.passMark,
                excellent = n.excellentMark,
                veryGood = n.veryGoodMark,
                good = n.goodMark,
                mistakeWeight = n.mistakeWeight,
                hesitationWeight = n.hesitationWeight,
                promptWeight = n.promptWeight,
            )
        }

        fun toJson(): JSONObject {
            val n = normalized()
            return JSONObject()
                .put("pass_mark", n.passMark)
                .put("excellent_mark", n.excellentMark)
                .put("very_good_mark", n.veryGoodMark)
                .put("good_mark", n.goodMark)
                .put("mistake_weight", n.mistakeWeight)
                .put("hesitation_weight", n.hesitationWeight)
                .put("prompt_weight", n.promptWeight)
        }

        companion object {
            val DEFAULT = ExamsSection()

            fun fromJson(json: JSONObject?): ExamsSection {
                if (json == null) return DEFAULT
                return ExamsSection(
                    passMark = readDouble(json, "pass_mark", DEFAULT.passMark),
                    excellentMark = readDouble(json, "excellent_mark", DEFAULT.excellentMark),
                    veryGoodMark = readDouble(json, "very_good_mark", DEFAULT.veryGoodMark),
                    goodMark = readDouble(json, "good_mark", DEFAULT.goodMark),
                    mistakeWeight = readDouble(json, "mistake_weight", DEFAULT.mistakeWeight),
                    hesitationWeight = readDouble(json, "hesitation_weight", DEFAULT.hesitationWeight),
                    promptWeight = readDouble(json, "prompt_weight", DEFAULT.promptWeight),
                ).normalized()
            }
        }
    }

    data class TilawahSection(
        val jaliPenalty: Double = 5.0,
        val khafiPenalty: Double = 2.5,
        val ghunnaMaddPenalty: Double = 1.0,
        val passMark: Double = 70.0,
    ) {
        fun normalized(): TilawahSection = TilawahSection(
            jaliPenalty = jaliPenalty.finiteOr(DEFAULT.jaliPenalty).coerceIn(0.0, 50.0),
            khafiPenalty = khafiPenalty.finiteOr(DEFAULT.khafiPenalty).coerceIn(0.0, 50.0),
            ghunnaMaddPenalty = ghunnaMaddPenalty.finiteOr(DEFAULT.ghunnaMaddPenalty).coerceIn(0.0, 50.0),
            passMark = passMark.finiteOr(DEFAULT.passMark).coerceIn(0.0, 100.0),
        )

        fun toJson(): JSONObject {
            val n = normalized()
            return JSONObject()
                .put("jali_penalty", n.jaliPenalty)
                .put("khafi_penalty", n.khafiPenalty)
                .put("ghunna_madd_penalty", n.ghunnaMaddPenalty)
                .put("pass_mark", n.passMark)
        }

        companion object {
            val DEFAULT = TilawahSection()

            fun fromJson(json: JSONObject?): TilawahSection {
                if (json == null) return DEFAULT
                return TilawahSection(
                    jaliPenalty = readDouble(json, "jali_penalty", DEFAULT.jaliPenalty),
                    khafiPenalty = readDouble(json, "khafi_penalty", DEFAULT.khafiPenalty),
                    ghunnaMaddPenalty = readDouble(json, "ghunna_madd_penalty", DEFAULT.ghunnaMaddPenalty),
                    passMark = readDouble(json, "pass_mark", DEFAULT.passMark),
                ).normalized()
            }
        }
    }

    fun normalized(): TeacherGradingRules = TeacherGradingRules(
        recitation = recitation.normalized(),
        exams = exams.normalized(),
        tilawah = tilawah.normalized(),
    )

    fun toJson(): JSONObject {
        val n = normalized()
        return JSONObject()
            .put("version", 1)
            .put("recitation", n.recitation.toJson())
            .put("exams", n.exams.toJson())
            .put("tilawah", n.tilawah.toJson())
    }

    fun toExamSettings(): ExamRules.Settings = exams.toExamSettings()

    companion object {
        val DEFAULT = TeacherGradingRules()

        fun fromJson(json: JSONObject?): TeacherGradingRules {
            if (json == null) return DEFAULT
            return TeacherGradingRules(
                recitation = RecitationSection.fromJson(json.optJSONObject("recitation")),
                exams = ExamsSection.fromJson(json.optJSONObject("exams")),
                tilawah = TilawahSection.fromJson(json.optJSONObject("tilawah")),
            ).normalized()
        }

        private fun Double.finiteOr(fallback: Double): Double =
            if (isNaN() || isInfinite()) fallback else this

        private fun readDouble(json: JSONObject, key: String, fallback: Double): Double {
            if (!json.has(key) || json.isNull(key)) return fallback
            val parsed = json.optDouble(key, fallback)
            return if (parsed.isNaN() || parsed.isInfinite()) fallback else parsed
        }

        private fun readInt(json: JSONObject, key: String, fallback: Int): Int {
            if (!json.has(key) || json.isNull(key)) return fallback
            val raw = json.opt(key)
            return when (raw) {
                is Number -> {
                    val d = raw.toDouble()
                    if (d.isNaN() || d.isInfinite()) fallback else d.toInt()
                }
                is String -> raw.trim().toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }?.toInt() ?: fallback
                else -> fallback
            }
        }
    }
}
