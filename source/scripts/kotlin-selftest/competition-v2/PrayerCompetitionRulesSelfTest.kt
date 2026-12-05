import com.mohammedsamir.halaqati.data.PrayerCompetitionRules as Rules
import java.io.File

fun main(args: Array<String>) {
    val rows = File(args.single()).readLines().drop(1)
    rows.forEach { row ->
        val f = row.split('\t')
        check(f.size == 14) { "Bad fixture: $row" }
        val (id, total, suspended, enrolled, qualified) = f
        val input = Rules.Counts(total.toInt(), suspended.toInt(), enrolled.toInt(), qualified.toInt(), f[5].toInt(), f[6].toInt())
        val result = Rules.score(input, f[7] == "exclude", f[8].toIntOrNull(), f[9].toIntOrNull())
        check(result.points == input.qualified) { "$id points" }
        check(result.counted == f[10].toInt()) { "$id counted opportunities" }
        check(result.eligible == f[11].toBooleanStrict()) { "$id arithmetic eligibility" }
        check(result.complete == f[12].toBooleanStrict()) { "$id recording completeness" }
        check(result.ready == f[13].toBooleanStrict()) { "$id ready for award calculation" }
        check(result.effective == input.total - input.suspended) { "$id effective opportunities" }
        check(result.recorded == input.enrolled - input.unrecorded) { "$id recorded count" }
        check(result.completeness?.denominator == input.enrolled.takeIf { it > 0 }) { "$id completeness denominator" }
        if (id == "F11") check(result.completeness == Rules.Fraction(195, 200))
        check(result.rate?.denominator == result.counted.takeIf { it > 0 }) { "$id rate denominator" }
        check(result.coverage?.denominator == result.effective.takeIf { it > 0 }) { "$id coverage denominator" }
    }
    fun day(required: Int, points: Int) = Rules.Day(required, points)
    check(Rules.longestStreak(listOf(day(2,2),day(0,0),day(1,1),day(2,1),day(1,1))) == 2)
    check(Rules.longestStreak(listOf(day(0,0),day(0,0))) == 0)
    check(runCatching { Rules.longestStreak(listOf(day(1,2))) }.isFailure)
    fun participant(id: String, points: Int, counted: Int = 40, streak: Int = 1, ready: Boolean = true) =
        Rules.Participant(id, points, counted, streak, ready)
    val tied = listOf(40,39,38,38,38,38,37).mapIndexed { i, points -> participant("p$i", points) }
    val ranked = Rules.rank(tied, Rules.Tie.SHARED, 3)
    check(ranked.map { it.rank } == listOf(1,2,3,3,3,3,7)) { "F13 competition ranks" }
    check(ranked.count { it.winner } == 6) { "F13 tied winners" }
    val exact = Rules.rank(listOf(participant("a", 2, 4), participant("b", 2, 3), participant("c", 2, 3), participant("x", 40, ready=false)), Rules.Tie.RATE, 1)
    check(exact.map { it.id } == listOf("b", "c", "a"))
    check(exact.map { it.rank } == listOf(1,1,3))
    check(exact.count { it.winner } == 2)
    val streak = Rules.rank(listOf(participant("a", 3, streak=2), participant("b", 3, streak=4)), Rules.Tie.STREAK, 1)
    check(streak.map { it.id } == listOf("b", "a"))
    check(runCatching { Rules.rank(listOf(participant("a", 1), participant("a", 1)), Rules.Tie.SHARED, 1) }.isFailure)
    check(runCatching { Rules.score(Rules.Counts(40,0,40,40,1,0), true, 90,75) }.isFailure)
    check(runCatching { Rules.score(Rules.Counts(40,41,0,0,0,0), true,90,75) }.isFailure)
    check(runCatching { Rules.score(Rules.Counts(40,0,41,0,0,0), true,90,75) }.isFailure)
    check(runCatching { Rules.score(Rules.Counts(40,0,40,0,0,0), true,101,75) }.isFailure)
    scheduleSelfTest()
    println("Prayer competition fixtures: ${rows.size} score cases + F13 ranks + streak, exact ties and invalid-input cases passed")
}
