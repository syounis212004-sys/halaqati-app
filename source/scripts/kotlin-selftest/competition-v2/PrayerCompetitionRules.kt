package com.mohammedsamir.halaqati.data

/** Standalone candidate. Callers must deduplicate and classify actual opportunities before aggregation. */
internal object PrayerCompetitionRules {
    data class Counts(val total: Int, val suspended: Int, val enrolled: Int, val qualified: Int, val excused: Int, val unrecorded: Int)
    data class Fraction(val numerator: Int, val denominator: Int)
    data class Score(
        val points: Int, val counted: Int, val effective: Int, val recorded: Int,
        val rate: Fraction?, val coverage: Fraction?, val completeness: Fraction?,
        val eligible: Boolean, val complete: Boolean, val ready: Boolean,
    )
    data class Day(val required: Int, val points: Int)
    data class Participant(val id: String, val points: Int, val counted: Int, val streak: Int, val ready: Boolean)
    enum class Tie { SHARED, STREAK, RATE }
    data class Ranked(val id: String, val rank: Int, val winner: Boolean)

    private fun ratio(numerator: Int, denominator: Int): Fraction? =
        if (denominator == 0) null else Fraction(numerator, denominator)

    private fun meets(numerator: Int, denominator: Int, threshold: Int?): Boolean =
        threshold == null || denominator > 0 && numerator.toLong() * 100 >= threshold.toLong() * denominator

    fun score(c: Counts, exclude: Boolean, minRate: Int?, minCoverage: Int?): Score {
        require(c.total >= 0 && c.suspended in 0..c.total)
        val effective = c.total - c.suspended
        require(c.enrolled in 0..effective)
        require(c.qualified >= 0 && c.excused >= 0 && c.unrecorded >= 0)
        require(c.qualified.toLong() + c.excused + c.unrecorded <= c.enrolled)
        require(minRate == null || minRate in 0..100)
        require(minCoverage == null || minCoverage in 0..100)
        val counted = c.enrolled - if (exclude) c.excused else 0
        val recorded = c.enrolled - c.unrecorded
        val eligible = counted > 0 && meets(c.qualified, counted, minRate) && meets(counted, effective, minCoverage)
        val complete = c.unrecorded == 0
        // Readiness here is only a student's score/recording check, not administrative finalization.
        return Score(c.qualified, counted, effective, recorded, ratio(c.qualified, counted), ratio(counted, effective),
            ratio(recorded, c.enrolled), eligible, complete, eligible && complete)
    }

    fun longestStreak(days: List<Day>): Int {
        var current = 0
        var longest = 0
        for (day in days) {
            require(day.required in 0..5 && day.points in 0..day.required)
            if (day.required == 0) continue
            current = if (day.points == day.required) current + 1 else 0
            longest = maxOf(longest, current)
        }
        return longest
    }

    fun rank(participants: List<Participant>, tie: Tie, winners: Int): List<Ranked> {
        require(winners > 0)
        require(participants.map { it.id }.toSet().size == participants.size)
        require(participants.all { it.id.isNotBlank() && it.counted >= 0 && it.points in 0..it.counted && it.streak >= 0 && (!it.ready || it.counted > 0) })
        val merit = Comparator<Participant> { a, b ->
            val points = b.points.compareTo(a.points)
            if (points != 0) points else when (tie) {
                Tie.SHARED -> 0
                Tie.STREAK -> b.streak.compareTo(a.streak)
                Tie.RATE -> (b.points.toLong() * a.counted).compareTo(a.points.toLong() * b.counted)
            }
        }
        val ordered = participants.filter { it.ready }.sortedWith(merit.thenBy { it.id })
        var rank = 0
        return ordered.mapIndexed { i, participant ->
            if (i == 0 || merit.compare(ordered[i - 1], participant) != 0) rank = i + 1
            Ranked(participant.id, rank, rank <= winners)
        }
    }
}
