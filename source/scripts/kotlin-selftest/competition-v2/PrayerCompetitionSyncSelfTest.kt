package com.mohammedsamir.halaqati.data

fun main() {
    val correction = "40000000-0000-0000-0000-000000000001"
    check(PrayerCompetitionSync.ack("saved", 3, null, 2) == PrayerCompetitionSync.Ack.SAVED)
    check(PrayerCompetitionSync.ack("saved", 2, null, 2) == PrayerCompetitionSync.Ack.RETRY)
    check(PrayerCompetitionSync.ack("saved", null, null, 2) == PrayerCompetitionSync.Ack.RETRY)
    check(PrayerCompetitionSync.ack("correction_requested", 5, correction, 2) == PrayerCompetitionSync.Ack.REVIEW)
    check(PrayerCompetitionSync.ack("correction_requested", 0, null, 2) == PrayerCompetitionSync.Ack.RETRY)
    check(PrayerCompetitionSync.ack("error", 3, null, 2) == PrayerCompetitionSync.Ack.RETRY)
    val valid = "40000000-0000-0000-0000-000000000002"
    val dataset = PrayerCompetitionSync.dataset(valid, "2026-12-05")
    check(dataset != PrayerCompetitionSync.dataset(valid, "2026-12-06"))
    check(runCatching { PrayerCompetitionSync.dataset("%", "2026-12-05") }.isFailure)
    check(runCatching { PrayerCompetitionSync.dataset(valid, "2026-02-30") }.isFailure)
    println("competition sync acknowledgement and scoped cache keys passed")
}
