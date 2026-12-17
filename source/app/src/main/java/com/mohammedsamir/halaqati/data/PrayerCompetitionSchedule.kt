package com.mohammedsamir.halaqati.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Pure per-student projection of shared prayer facts through one contest's frozen rules. */
internal object PrayerCompetitionSchedule {
    enum class Prayer { FAJR, DHUHR, ASR, MAGHRIB, ISHA }
    enum class FactStatus { IN_MOSQUE, OUTSIDE_MOSQUE, NOT_PRAYED }
    enum class Override { EXCUSED, CONDITION_UNMET }
    enum class Status { QUALIFIED, OUTSIDE_MOSQUE, ADDITIONAL_CONDITION_UNMET, NOT_PRAYED, EXCUSED, UNRECORDED }
    data class Key(val date: LocalDate, val prayer: Prayer)
    data class Fact(val status: FactStatus, val mosque: String? = null) {
        init {
            require(if (status == FactStatus.IN_MOSQUE) !mosque.isNullOrBlank() else mosque == null)
        }
    }
    data class Rules(
        val startsOn: LocalDate, val endsOn: LocalDate, val prayers: List<Prayer>, val timezone: String,
        val approvedMosques: Set<String>?, val excludeExcuses: Boolean, val minRate: Int?, val minCoverage: Int?,
    ) {
        init {
            require(ChronoUnit.DAYS.between(startsOn, endsOn) in 0..364)
            require(prayers.isNotEmpty() && prayers.distinct().size == prayers.size)
            require(timezone in ZoneId.getAvailableZoneIds())
            require(approvedMosques == null || approvedMosques.isNotEmpty() && approvedMosques.none { it.isBlank() })
            require(minRate == null || minRate in 0..100)
            require(minCoverage == null || minCoverage in 0..100)
        }
    }
    data class Result(
        val through: LocalDate, val windowEnded: Boolean, val counts: PrayerCompetitionRules.Counts,
        val score: PrayerCompetitionRules.Score, val statuses: Map<Key, Status>, val longestStreak: Int,
    )

    private fun classify(rules: Rules, fact: Fact?, override: Override?): Status = when {
        override == Override.EXCUSED -> Status.EXCUSED
        fact == null -> Status.UNRECORDED
        fact.status == FactStatus.NOT_PRAYED -> Status.NOT_PRAYED
        fact.status == FactStatus.OUTSIDE_MOSQUE -> Status.OUTSIDE_MOSQUE
        override == Override.CONDITION_UNMET || rules.approvedMosques?.contains(fact.mosque) == false -> Status.ADDITIONAL_CONDITION_UNMET
        else -> Status.QUALIFIED
    }

    // serverNow must come from the server. A client's wall clock is not authority for dates or finalization.
    fun evaluate(
        rules: Rules, joined: LocalDate, lastDay: LocalDate?, serverNow: Instant,
        facts: Map<Key, Fact>, overrides: Map<Key, Override>, suspendedDays: Set<LocalDate>, suspendedPrayers: Set<Key>,
    ): Result {
        val days = rules.startsOn..rules.endsOn
        require(joined in days && (lastDay == null || lastDay in joined..rules.endsOn))
        val prayers = rules.prayers.toSet()
        require(prayers.isNotEmpty() && prayers.size == rules.prayers.size)
        require(suspendedDays.all { it in days })
        require(suspendedPrayers.all { it.date in days && it.prayer in prayers })
        require(overrides.keys.all { it.date in joined..(lastDay ?: rules.endsOn) && it.prayer in prayers })
        val today = serverNow.atZone(ZoneId.of(rules.timezone)).toLocalDate()
        val through = minOf(today, rules.endsOn)
        val statuses = linkedMapOf<Key, Status>()
        val streakDays = mutableListOf<PrayerCompetitionRules.Day>()
        var total = 0
        var suspended = 0
        var qualified = 0
        var excused = 0
        var unrecorded = 0
        var date = rules.startsOn
        while (date <= through) {
            val participating = date >= joined && (lastDay == null || date <= lastDay)
            var required = 0
            var points = 0
            for (prayer in prayers) {
                val key = Key(date, prayer)
                total++
                if (date in suspendedDays || key in suspendedPrayers) { suspended++; continue }
                if (!participating) continue
                val status = classify(rules, facts[key], overrides[key])
                statuses[key] = status
                if (status != Status.EXCUSED || !rules.excludeExcuses) required++
                when (status) {
                    Status.QUALIFIED -> { qualified++; points++ }
                    Status.EXCUSED -> excused++
                    Status.UNRECORDED -> unrecorded++
                    else -> Unit
                }
            }
            if (participating) streakDays.add(PrayerCompetitionRules.Day(required, points))
            date = date.plusDays(1)
        }
        val counts = PrayerCompetitionRules.Counts(total, suspended, statuses.size, qualified, excused, unrecorded)
        return Result(through, today > rules.endsOn, counts,
            PrayerCompetitionRules.score(counts, rules.excludeExcuses, rules.minRate, rules.minCoverage), statuses,
            PrayerCompetitionRules.longestStreak(streakDays))
    }
}
