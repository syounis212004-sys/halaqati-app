import com.mohammedsamir.halaqati.plans.PlanRangeRebaseRules
import com.mohammedsamir.halaqati.plans.SmartPlanActivityRules
import com.mohammedsamir.halaqati.plans.SmartPlanEngine
import com.mohammedsamir.halaqati.quran.QuranLocation
import java.time.LocalDate

fun main() {
    val reverse = "reverse_surahs_forward_ayahs"
    val terminal = QuranLocation(2, 286)
    val day = LocalDate.parse("2026-12-06")
    val prior = SmartPlanEngine.Recitation("fixture-hifz", "fixture-student", "new_hifz", day.minusDays(11), endSurah=2, endAyah=286, evaluation="excellent", createdAt="2026-11-25T10:00:00Z")
    check(SmartPlanActivityRules.terminalSurah("hifz", reverse) == 2)
    check(PlanRangeRebaseRules.expectedStart(listOf(prior), day, reverse) == QuranLocation(1,1))
    check(PlanRangeRebaseRules.diagnose(listOf(prior),day,reverse,QuranLocation(1,1),QuranLocation(1,7),terminal).status == PlanRangeRebaseRules.Status.ROUTE_COMPLETE)
    println("OBSERVED_RUNTIME_RED BUG-03/09 actual expectedStart returns Fatiha while diagnose says ROUTE_COMPLETE")
    check(SmartPlanActivityRules.nextTathbitLocation(terminal, reverse, true) == QuranLocation(1,1))
    check(SmartPlanActivityRules.nextTathbitLocation(QuranLocation(1,7), reverse, true) == QuranLocation(114,1))
    check(SmartPlanActivityRules.nextTathbitLocation(QuranLocation(1,7), reverse, false) == null)
    println("OBSERVED_RUNTIME_CONTROL Tathbit reverse wrap and finite end")
    val future = SmartPlanEngine.Recitation("fixture-future","fixture-student","new_hifz",day.plusDays(1),endSurah=57,endAyah=15,evaluation="excellent",createdAt="2026-12-07T10:00:00Z")
    check(SmartPlanActivityRules.latestAnchor(listOf(prior,future),"hifz")?.id == "fixture-future")
    check(SmartPlanActivityRules.latestAnchor(listOf(prior,future).filter{it.date<=day},"hifz")?.id == "fixture-hifz")
    println("OBSERVED_RUNTIME_CONTROL BUG-11 helper needs as-of-filtered input; repository integration remains open")
}
