package com.mohammedsamir.halaqati.plans

import com.mohammedsamir.halaqati.quran.QuranMetadata
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * RC11.2 single source of truth for the Sard anchor.
 *
 * Only an actual `sard` recitation advances the Sard anchor. A generic `test`
 * must not silently move the anchor unless it is stored as a Sard recitation.
 * Ordering is historical: session_date first, parsed created_at Instant next,
 * and further-along position (respecting optional routeDirection) only breaks ties.
 */
object SardAnchorResolver {
    data class Anchor(
        val recitationId: String,
        val date: LocalDate,
        val surah: Int,
        val ayah: Int,
        val page: Int,
    )

    fun parseInstant(raw: String): Instant {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return Instant.EPOCH
        val iso = if (trimmed.length > 10 && trimmed[10] == ' ') trimmed.replaceFirst(' ', 'T') else trimmed
        return runCatching { Instant.parse(iso) }
            .recoverCatching { OffsetDateTime.parse(iso).toInstant() }
            .getOrDefault(Instant.EPOCH)
    }

    fun resolve(
        recitations: List<SmartPlanEngine.Recitation>,
        onOrBefore: LocalDate,
        routeDirection: String? = null,
    ): Anchor? {
        val isNasToBaqarah = routeDirection?.equals(SmartPlanPhaseEngine.ROUTE_FROM_NAS_TO_BAQARAH, ignoreCase = true) == true
        val row = recitations.asSequence()
            .filter { it.date <= onOrBefore }
            .filter { it.activityType.equals("sard", ignoreCase = true) }
            .filter { it.endSurah != null && it.endAyah != null }
            .maxWithOrNull(
                compareBy<SmartPlanEngine.Recitation> { it.date }
                    .thenBy { parseInstant(it.createdAt) }
                    .thenBy { rec ->
                        val s = rec.endSurah ?: 0
                        if (isNasToBaqarah) -s else s
                    }
                    .thenBy { it.endAyah ?: 0 }
                    .thenBy { it.createdAt },
            )
            ?: return null
        val surah = row.endSurah ?: return null
        val ayah = row.endAyah ?: return null
        if (surah !in 1..114 || ayah !in 1..QuranMetadata.maxAyah(surah)) return null
        return Anchor(
            recitationId = row.id,
            date = row.date,
            surah = surah,
            ayah = ayah,
            page = row.endPage?.takeIf { it in 1..604 } ?: QuranMetadata.pageFor(surah, ayah),
        )
    }
}
