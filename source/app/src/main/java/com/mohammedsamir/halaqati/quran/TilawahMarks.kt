package com.mohammedsamir.halaqati.quran

import kotlin.math.floor

/** Independent tilawah ledger. Never uses memorization mistake/prompt tally. */
enum class TilawahCategory(val key: String, val label: String, val major: Boolean) {
    WORD("word", "كلمة", true), LETTER("letter", "حرف", true), HARAKAH("harakah", "حركة", true),
    MADD("madd", "المدود", false), GHUNNAH("ghunnah", "الغنة", false),
    IKHFA_IDGHAM("ikhfa_idgham", "الإخفاء والإدغام", false),
    QALQALAH("qalqalah", "القلقلة", false), MAKHARIJ("makharij", "المخارج والصفات", false),
    WAQF("waqf", "الوقف والابتداء", false), TAFKHIM("tafkhim", "التفخيم والترقيق", false),
}

/** Unified 3-category word-marking model for Tilawah inside the Mushaf. */
enum class TilawahMarkGroup(
    val label: String,
    val shortBadge: String,
    val weight: Double,
    val primaryCategory: TilawahCategory,
) {
    LAHN_JALI(
        label = "لحن جلي",
        shortBadge = "ج",
        weight = 1.0,
        primaryCategory = TilawahCategory.WORD,
    ),
    LAHN_KHAFI(
        label = "لحن خفي",
        shortBadge = "خ",
        weight = 0.5,
        primaryCategory = TilawahCategory.MAKHARIJ,
    ),
    GHUNNAH_MADD(
        label = "غُنّة/مد",
        shortBadge = "غ",
        weight = 0.25,
        primaryCategory = TilawahCategory.GHUNNAH,
    ),
}

data class TilawahWordCounts(
    val jali: Int,
    val khafi: Int,
    val ghunnahMadd: Int,
) {
    val totalDeduction: Double
        get() = jali * TilawahMarkGroup.LAHN_JALI.weight +
            khafi * TilawahMarkGroup.LAHN_KHAFI.weight +
            ghunnahMadd * TilawahMarkGroup.GHUNNAH_MADD.weight
}

data class TilawahLiveScore(
    val percent: Double,
    val gradeKey: String,
    val gradeLabel: String,
    val counts: TilawahWordCounts,
    val totalDeduction: Double,
)

data class TilawahMark(
    val wordId: String, val page: Int, val category: TilawahCategory,
    val occurrences: Int = 1, val corrected: Boolean = false,
    val note: String = "", val subtype: String = "", val previousMarkId: String? = null,
    val focus: MushafEngine.InkFocus? = null,
) {
    val markId: String
        get() = if (focus != null) "$wordId:${category.key}:${focus.index}" else "$wordId:${category.key}"
    init {
        require(MushafEngine.parseWordId(wordId) != null && page in 1..604)
        require(occurrences in 1..99 && note.length <= 500 && subtype.length <= 80)
    }
}

object TilawahMarks {
    const val MAX_MARKS = 512

    /** Penalty points per 1.0 weighted error unit per page (matches existing lahnJali * 8.0 convention). */
    const val PENALTY_PER_UNIT = 8.0

    /** Maps every current and legacy TilawahCategory into one of the 3 unified Mushaf word-mark groups. */
    fun groupOf(category: TilawahCategory): TilawahMarkGroup = when (category) {
        TilawahCategory.WORD,
        TilawahCategory.LETTER,
        TilawahCategory.HARAKAH -> TilawahMarkGroup.LAHN_JALI
        TilawahCategory.GHUNNAH,
        TilawahCategory.MADD -> TilawahMarkGroup.GHUNNAH_MADD
        TilawahCategory.IKHFA_IDGHAM,
        TilawahCategory.QALQALAH,
        TilawahCategory.MAKHARIJ,
        TilawahCategory.WAQF,
        TilawahCategory.TAFKHIM -> TilawahMarkGroup.LAHN_KHAFI
    }

    fun weightOf(category: TilawahCategory): Double = groupOf(category).weight

    /** Aggregates occurrences by the 3 unified groups, including any legacy category marks. */
    fun counts(current: List<TilawahMark>): TilawahWordCounts {
        var jali = 0
        var khafi = 0
        var ghunnahMadd = 0
        current.forEach { mark ->
            when (groupOf(mark.category)) {
                TilawahMarkGroup.LAHN_JALI -> jali += mark.occurrences
                TilawahMarkGroup.LAHN_KHAFI -> khafi += mark.occurrences
                TilawahMarkGroup.GHUNNAH_MADD -> ghunnahMadd += mark.occurrences
            }
        }
        return TilawahWordCounts(
            jali = jali,
            khafi = khafi,
            ghunnahMadd = ghunnahMadd,
        )
    }

    /**
     * Auto-computes the live Tilawah percentage and Arabic grade from word marks.
     * Weights: لحن جلي = 1.0, لحن خفي = 0.5, غُنّة/مد = 0.25.
     * Normalized against effectivePages = pages.coerceAtLeast(1.0).
     */
    fun computeScore(current: List<TilawahMark>, pages: Double = 1.0): TilawahLiveScore {
        val wordCounts = counts(current)
        val deduction = wordCounts.totalDeduction
        val effectivePages = if (pages.isFinite() && pages > 0.0) pages.coerceAtLeast(1.0) else 1.0
        val raw = (100.0 - (deduction * PENALTY_PER_UNIT) / effectivePages).coerceIn(0.0, 100.0)
        val percent = floor(raw * 10.0 + 0.5 + 1e-9) / 10.0
        val (gradeKey, gradeLabel) = when {
            percent >= 90.0 -> "excellent" to "ممتاز"
            percent >= 80.0 -> "very_good" to "جيد جدًا"
            percent >= 70.0 -> "good" to "جيد"
            else -> "repeat" to "إعادة"
        }
        return TilawahLiveScore(
            percent = percent,
            gradeKey = gradeKey,
            gradeLabel = gradeLabel,
            counts = wordCounts,
            totalDeduction = deduction,
        )
    }

    /** Highest-severity group among a word's marks (open marks take precedence over corrected ones). */
    fun dominantGroup(marks: List<TilawahMark>): TilawahMarkGroup? {
        if (marks.isEmpty()) return null
        val candidates = marks.filterNot { it.corrected }.ifEmpty { marks }
        return candidates
            .map { groupOf(it.category) }
            .maxByOrNull { it.weight }
    }

    /** Explicit repeat increments one category on each selected word, never overwrites another category. */
    fun add(current: List<TilawahMark>, ids: List<String>, page: Int, category: TilawahCategory,
            note: String = "", subtype: String = "", previousRefs: Map<String, String> = emptyMap(),
            focus: MushafEngine.InkFocus? = null): List<TilawahMark> {
        val next = current.associateBy { it.markId }.toMutableMap()
        ids.distinct().forEach { id ->
            val markKey = if (focus != null) "$id:${category.key}:${focus.index}" else "$id:${category.key}"
            val mark = TilawahMark(
                wordId = id,
                page = page,
                category = category,
                note = note.trim(),
                subtype = subtype.trim(),
                previousMarkId = previousRefs[markKey] ?: previousRefs["$id:${category.key}"],
                focus = focus,
            )
            val old = next[mark.markId]
            require(old == null || old.page == page) { "موضع العلامة غير متطابق" }
            require(old == null || old.occurrences < 99) { "تم بلوغ الحد الأقصى لتكرار هذه العلامة" }
            next[mark.markId] = old?.copy(
                occurrences = old.occurrences + 1, corrected = false,
                note = mark.note.ifBlank { old.note }, subtype = mark.subtype.ifBlank { old.subtype },
                previousMarkId = old.previousMarkId ?: mark.previousMarkId,
                focus = mark.focus ?: old.focus,
            ) ?: mark
        }
        require(next.size <= MAX_MARKS) { "تم بلوغ الحد الأقصى للعلامات في هذا التسميع" }
        return next.values.toList()
    }

    /** Direct touch matches the memorization viewer: one category per position toggles, never repeats. */
    fun toggleWord(current: List<TilawahMark>, id: String, page: Int, category: TilawahCategory,
                   previousRefs: Map<String, String> = emptyMap()): List<TilawahMark> {
        val existing = current.firstOrNull { it.wordId == id && it.category == category }
        if (existing == null) return add(current, listOf(id), page, category, previousRefs = previousRefs)
        require(existing.page == page) { "موضع العلامة غير متطابق" }
        return remove(current, existing.markId)
    }

    /** Replaces any existing mark(s) on a word with a single mark for the chosen TilawahMarkGroup. */
    fun setWordGroup(
        current: List<TilawahMark>,
        wordId: String,
        page: Int,
        group: TilawahMarkGroup,
        previousRefs: Map<String, String> = emptyMap(),
    ): List<TilawahMark> {
        val existingForWord = current.filter { it.wordId == wordId }
        require(existingForWord.all { it.page == page }) { "موضع العلامة غير متطابق" }
        val withoutWord = current.filterNot { it.wordId == wordId }
        return add(
            current = withoutWord,
            ids = listOf(wordId),
            page = page,
            category = group.primaryCategory,
            previousRefs = previousRefs,
        )
    }

    /** As in the memorization viewer, selecting an existing span again is a no-op. */
    fun markSpan(current: List<TilawahMark>, ids: List<String>, page: Int, category: TilawahCategory,
                 previousRefs: Map<String, String> = emptyMap()): List<TilawahMark> {
        val byId = current.associateBy { it.markId }
        val missing = ids.distinct().filter { id ->
            val old = byId["$id:${category.key}"]
            require(old == null || old.page == page) { "موضع العلامة غير متطابق" }
            old == null
        }
        return if (missing.isEmpty()) current else add(current, missing, page, category, previousRefs = previousRefs)
    }

    /** Marks every word in a dragged span that does not already carry a mark in the target group. */
    fun markSpanGroup(
        current: List<TilawahMark>,
        ids: List<String>,
        page: Int,
        group: TilawahMarkGroup,
        previousRefs: Map<String, String> = emptyMap(),
    ): List<TilawahMark> {
        val byWord = current.groupBy { it.wordId }
        val missing = ids.distinct().filter { id ->
            val existing = byWord[id].orEmpty()
            require(existing.all { it.page == page }) { "موضع العلامة غير متطابق" }
            existing.none { groupOf(it.category) == group }
        }
        return if (missing.isEmpty()) {
            current
        } else {
            add(
                current = current,
                ids = missing,
                page = page,
                category = group.primaryCategory,
                previousRefs = previousRefs,
            )
        }
    }

    /** Deliberate count repair, retaining note, correction status and prior-record reference. */
    fun setOccurrences(current: List<TilawahMark>, id: String, count: Int): List<TilawahMark> {
        require(count in 1..99)
        return current.map { if (it.markId == id) it.copy(occurrences = count) else it }
    }

    /** Follow-up success without inventing an error in the new session. Stored separately from current marks. */
    fun previousRefs(recordId: String, previous: List<TilawahMark>): Map<String, String> =
        previous.filterNot { it.corrected }.associate { it.markId to "$recordId:${it.markId}" }

    fun remove(current: List<TilawahMark>, id: String): List<TilawahMark> =
        current.filterNot { it.markId == id }

    fun eraseWords(current: List<TilawahMark>, ids: List<String>): List<TilawahMark> =
        current.filterNot { it.wordId in ids }

    fun correct(current: List<TilawahMark>, id: String): List<TilawahMark> =
        current.map { if (it.markId == id) it.copy(corrected = !it.corrected) else it }

    /** A correction changes status, not the historical number of errors. */
    fun count(current: List<TilawahMark>, category: TilawahCategory): Int =
        current.filter { it.category == category }.sumOf { it.occurrences }

    fun total(manual: Int, current: List<TilawahMark>, category: TilawahCategory): Int =
        (manual.coerceAtLeast(0).toLong() + count(current, category)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
