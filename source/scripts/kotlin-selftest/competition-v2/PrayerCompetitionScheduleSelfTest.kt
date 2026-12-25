import com.mohammedsamir.halaqati.data.PrayerCompetitionSchedule as S
import java.time.Instant
import java.time.LocalDate

private fun day(n: Int) = LocalDate.of(2026, 12, n)
private fun key(n: Int, p: S.Prayer) = S.Key(day(n), p)
fun scheduleSelfTest() {
    val f = S.Prayer.FAJR; val i = S.Prayer.ISHA
    val rules = S.Rules(day(1), day(4), listOf(f,i), "Asia/Gaza", setOf("mosque-a"), true, 90, 75)
    val facts = mapOf(
        key(1,f) to S.Fact(S.FactStatus.IN_MOSQUE,"mosque-a"),
        key(1,i) to S.Fact(S.FactStatus.IN_MOSQUE,"mosque-b"),
        key(2,f) to S.Fact(S.FactStatus.OUTSIDE_MOSQUE),
        key(2,i) to S.Fact(S.FactStatus.NOT_PRAYED),
        key(3,f) to S.Fact(S.FactStatus.IN_MOSQUE,"mosque-a"),
        key(4,f) to S.Fact(S.FactStatus.IN_MOSQUE,"mosque-a"),
        key(4,i) to S.Fact(S.FactStatus.IN_MOSQUE,"mosque-a")
    )
    val through = Instant.parse("2026-12-04T12:00:00Z")
    val a = S.evaluate(rules,day(1),null,through,facts, mapOf(key(2,i) to S.Override.EXCUSED),setOf(day(2)),setOf(key(2,f),key(4,i)))
    check(a.counts.total == 8 && a.counts.suspended == 3 && a.counts.enrolled == 5) { "suspension overlap counted twice" }
    check(a.counts.qualified == 3 && a.counts.excused == 0 && a.counts.unrecorded == 1)
    check(a.statuses[key(1,i)] == S.Status.ADDITIONAL_CONDITION_UNMET)
    check(a.statuses[key(3,i)] == S.Status.UNRECORDED && !a.score.ready)
    check(a.statuses[key(2,i)] == null && a.statuses[key(4,i)] == null)
    check(a.longestStreak == 1)
    val b = S.evaluate(rules.copy(approvedMosques=null),day(1),null,through,facts,emptyMap(),emptySet(),emptySet())
    check(b.statuses[key(1,i)] == S.Status.QUALIFIED && b.statuses[key(2,i)] == S.Status.NOT_PRAYED)
    check(b.statuses[key(2,f)] == S.Status.OUTSIDE_MOSQUE)
    check(a.statuses[key(1,i)] != b.statuses[key(1,i)])
    val excused = S.evaluate(rules,day(3),day(3),through,facts,mapOf(key(3,i) to S.Override.EXCUSED),emptySet(),emptySet())
    check(excused.counts.enrolled == 2 && excused.counts.qualified == 1 && excused.counts.excused == 1 && excused.counts.unrecorded == 0)
    check(excused.score.counted == 1 && excused.score.complete && !excused.score.eligible)
    check(excused.statuses.keys == setOf(key(3,f),key(3,i)))
    val partial = S.evaluate(rules,day(1),null,Instant.parse("2026-12-01T22:30:00Z"),facts,emptyMap(),emptySet(),emptySet())
    check(partial.through == day(2) && partial.counts.total == 4 && !partial.windowEnded && partial.statuses.keys.none { it.date > day(2) })
    val before = S.evaluate(rules,day(1),null,Instant.parse("2026-11-30T12:00:00Z"),facts,emptyMap(),emptySet(),emptySet())
    check(before.counts.total == 0 && before.score.rate == null && !before.windowEnded)
    val override = S.evaluate(rules,day(1),null,through,facts,mapOf(key(1,f) to S.Override.CONDITION_UNMET,key(3,i) to S.Override.CONDITION_UNMET),emptySet(),emptySet())
    check(override.statuses[key(1,f)] == S.Status.ADDITIONAL_CONDITION_UNMET && override.statuses[key(3,i)] == S.Status.UNRECORDED)
    check(runCatching { rules.copy(prayers=listOf(f,f)) }.isFailure)
    check(runCatching { rules.copy(timezone="+02:00") }.isFailure)
    check(runCatching { rules.copy(endsOn=day(1).plusDays(365)) }.isFailure)
    check(runCatching { S.Fact(S.FactStatus.NOT_PRAYED,"mosque-a") }.isFailure)
    check(runCatching { S.Fact(S.FactStatus.IN_MOSQUE) }.isFailure)
    val ended = S.evaluate(rules,day(1),null,Instant.parse("2026-12-04T22:30:00Z"),facts,emptyMap(),emptySet(),emptySet())
    check(ended.windowEnded && ended.through == day(4))
    println("Prayer schedule: date/zone, unique suspension, shared facts, excuse, withdrawal, unknown and validation passed")
}
