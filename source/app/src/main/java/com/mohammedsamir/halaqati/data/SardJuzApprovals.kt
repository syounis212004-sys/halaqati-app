package com.mohammedsamir.halaqati.data

import com.mohammedsamir.halaqati.model.RecitationRow
import org.json.JSONObject

/** Approved full-Juz Sard certification record stored in public.sard_juz_approvals. */
data class SardJuzApproval(
    val id: String,
    val studentId: String,
    val halaqaId: String?,
    val juz: Int,
    val approvedOn: String,
    val note: String?,
    val approvedBy: String?,
    val pending: Boolean = false,
) {
    companion object {
        fun from(obj: JSONObject, pending: Boolean = false): SardJuzApproval? {
            val studentId = obj.optString("student_id").trim()
            val juz = obj.optInt("juz", 0)
            if (studentId.isBlank() || juz !in 1..30) return null
            val noteRaw = obj.optString("note", "").trim()
            val halaqaRaw = obj.optString("halaqa_id", "").trim()
            val approvedByRaw = obj.optString("approved_by", "").trim()
            return SardJuzApproval(
                id = obj.optString("id").ifBlank { "$studentId:$juz" },
                studentId = studentId,
                halaqaId = halaqaRaw.takeIf { it.isNotBlank() && it != "null" },
                juz = juz,
                approvedOn = obj.optString("approved_on").takeIf { it.isNotBlank() && it != "null" } ?: "",
                note = noteRaw.takeIf { it.isNotBlank() && it != "null" },
                approvedBy = approvedByRaw.takeIf { it.isNotBlank() && it != "null" },
                pending = pending,
            )
        }
    }
}

/** Standard Madani 604-page Mushaf Juz page boundaries and Sard completion detection. */
object SardJuzRules {
    private val JUZ_PAGE_RANGES: Map<Int, IntRange> = buildMap {
        put(1, 1..21)
        for (juz in 2..29) {
            val start = 22 + (juz - 2) * 20
            put(juz, start..(start + 19))
        }
        put(30, 582..604)
    }

    fun pageRangeOf(juz: Int): IntRange? = JUZ_PAGE_RANGES[juz]

    /** Returns the set of individual Mushaf pages covered by the student's Sard recitations. */
    fun coveredSardPages(recitations: Collection<RecitationRow>): Set<Int> {
        val pages = mutableSetOf<Int>()
        for (row in recitations) {
            if (row.activityType != "sard") continue
            val s = row.startPage ?: continue
            val e = row.endPage ?: s
            val low = minOf(s, e).coerceIn(1, 604)
            val high = maxOf(s, e).coerceIn(1, 604)
            for (p in low..high) pages += p
        }
        return pages
    }

    /** Juz numbers whose full page span is covered by Sard recitations and not yet approved. */
    fun readyForApproval(
        coveredPages: Set<Int>,
        approvedJuzs: Set<Int>,
    ): List<Int> = (1..30).filter { juz ->
        if (juz in approvedJuzs) return@filter false
        val range = JUZ_PAGE_RANGES[juz] ?: return@filter false
        range.all { it in coveredPages }
    }

    /** Convenience overload computing covered pages directly from recitation rows. */
    fun readyForApproval(
        recitations: Collection<RecitationRow>,
        approvedJuzs: Set<Int>,
    ): List<Int> = readyForApproval(coveredSardPages(recitations), approvedJuzs)
}
