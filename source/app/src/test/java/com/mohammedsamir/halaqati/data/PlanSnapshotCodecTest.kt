package com.mohammedsamir.halaqati.data

import android.app.Application
import com.mohammedsamir.halaqati.model.*
import com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine
import com.mohammedsamir.halaqati.plans.SmartPlanEngine
import com.mohammedsamir.halaqati.plans.SmartPlanPhaseEngine
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
// The codec needs Android JSON, not production startup and AndroidKeyStore.
@Config(sdk = [35], application = Application::class)
class PlanSnapshotCodecTest {
    private val day = LocalDate.parse("2026-12-03")
    private val student = Student("student", "طالب", photoPath = "old")
    private val row = PlanRow(id = "plan", halaqaId = "group", scopeType = "student", studentId = student.id,
        categoryId = null, parentPlanId = null, type = "hifz", reviewTier = "near", target = 10.0,
        status = "active", startDate = "2026-12-01", endDate = "2026-12-31", title = "خطة",
        rangeStartPage = 580, rangeEndPage = 571, settings = PlanSettingsRow(pauseRanges = listOf("2026-12-10" to "2026-12-11")))
    private val phase = SmartPlanPhaseRow(id = "phase", planId = row.id, phaseOrder = 1, phaseType = "hifz",
        title = "حفظ", startDate = row.startDate, endDate = row.endDate, scheduleWeekdays = listOf(0, 1, 2),
        goalMode = "pages", goalUnit = "pages", targetUnits = 10.0, targetPages = 10.0, distributionMode = "equal",
        startMode = "plan", settings = JSONObject().put("a", 1).put("b", 2))
    private val state = SmartPlanPhaseStateRow(id = "state", phaseId = phase.id, studentId = student.id, status = "active")
    private val recitation = SmartPlanEngine.Recitation("rec", student.id, "new_hifz", day,
        startPage = 580, endPage = 579, startSurah = 114, startAyah = 1, endSurah = 114, endAyah = 6,
        pagesCount = 2.0, evaluation = "excellent", qcfLineKeys = listOf("604:1"), createdAt = "2026-12-03T10:00:00Z")
    private fun hash(owner: String = "owner", at: LocalDate = day, learner: Student = student,
        plan: PlanRow = row, p: SmartPlanPhaseRow = phase, s: SmartPlanPhaseStateRow = state,
        rec: SmartPlanEngine.Recitation = recitation) =
        PlanSnapshotCodec.inputHash(owner, at, learner, plan, listOf(p), listOf(s), listOf(rec), emptyList())

    @Test fun cacheSignatureTracksExactInputsAndScopeButNotDisplayPhoto() {
        val h = hash()
        assertEquals(h, hash(p = phase.copy(settings = JSONObject().put("b", 2).put("a", 1))))
        assertEquals(h, hash(learner = student.copy(photoPath = "new")))
        assertNotEquals(h, hash(owner = "other"))
        assertNotEquals(h, hash(at = day.plusDays(1)))
        assertNotEquals(h, hash(plan = row.copy(target = 20.0)))
        assertNotEquals(h, hash(s = state.copy(frozenCompletedPages = 1.0)))
        assertNotEquals(h, hash(rec = recitation.copy(endAyah = 5)))
        assertNotEquals(PlanSnapshotCodec.key("a:b", "c"), PlanSnapshotCodec.key("a", "b:c"))
    }

    @Test fun snapshotRoundTripsAndRebindsCurrentStudentAndPhase() {
        val plan = SmartPlanEngine.Plan(id = row.id, studentId = student.id, halaqaId = row.halaqaId,
            targetPages = 10.0, startDate = LocalDate.parse(row.startDate), endDate = LocalDate.parse(row.endDate),
            rangeStartPage = 580, rangeEndPage = 571)
        val progress = SmartPlanEngine.calculateProgress(plan, student.id, listOf(recitation), today = day)
        val core = SmartPlanCoreStateEngine.build(plan, progress, listOf(recitation), day)
        val phaseProgress = SmartPlanPhaseEngine.Progress(10.0, 2.0, 8.0, 20.0, 10, 2, 8, 1.0, 0.0, false, false)
        val duty = PlanNextDuty(day.plusDays(1), progress.assignment)
        val snapshot = PlanSnapshot(row, student, progress, phase, state, phaseProgress, recitation,
            PlanWeekRequirement(7.0, 580, 574), duty,
            listOf(PlanActivitySnapshot("hifz", "حفظ", true, recitation, progress.assignment, duty, extraAssignment = progress.assignment)),
            core, mapOf(phase.id to 2.0))
        val raw = PlanSnapshotCodec.write(hash(), snapshot)
        val latest = student.copy(photoPath = "new")
        val restored = PlanSnapshotCodec.read(raw, hash(), day, latest, row.id, listOf(phase), listOf(state))
        assertEquals(snapshot.copy(student = latest), restored)
        assertNull(PlanSnapshotCodec.read(raw, hash(owner = "other"), day, latest, row.id, listOf(phase), listOf(state)))
        assertNull(PlanSnapshotCodec.read(raw, hash(), day.plusDays(1), latest, row.id, listOf(phase), listOf(state)))
        assertNull(PlanSnapshotCodec.read(raw, hash(), day, latest, row.id, emptyList(), listOf(state)))
        assertNull(PlanSnapshotCodec.read("invalid", hash(), day, latest, row.id, listOf(phase), listOf(state)))
    }
}
