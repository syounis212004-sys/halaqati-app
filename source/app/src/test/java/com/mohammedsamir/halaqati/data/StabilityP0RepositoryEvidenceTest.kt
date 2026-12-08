package com.mohammedsamir.halaqati.data

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import androidx.room.Room
import com.mohammedsamir.halaqati.model.PlanRow
import com.mohammedsamir.halaqati.model.Student
import com.mohammedsamir.halaqati.model.UserSession
import com.mohammedsamir.halaqati.plans.SmartPlanEngine
import com.mohammedsamir.halaqati.quran.QuranCore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** Regression assertions for the bounded Android candidate. Real Room and repository; synthetic session only.
 * Unsafe is confined to this JVM test to bypass AndroidKeyStore, which is not the subject.
 * No production API access, WorkManager or production identifiers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StabilityP0RepositoryEvidenceTest {
    private val owner = "fixture-owner"
    private val day = LocalDate.parse("2026-12-06")
    private fun field(target: Any, name: String) = target.javaClass.getDeclaredField(name).apply { isAccessible = true }
    private fun call(repo: HalaqatiRepository, name: String, vararg args: Any?): Any? {
        val method = repo.javaClass.declaredMethods.single { it.name == name && it.parameterCount == args.size }
        method.isAccessible = true
        return method.invoke(repo, *args)
    }
    private fun withRepo(block: (HalaqatiRepository, LocalCache, OfflineQueue, HalaqatiOfflineDatabase) -> Unit) {
        val ctx = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(ctx, HalaqatiOfflineDatabase::class.java).allowMainThreadQueries().build()
        try {
            // Android's compilation bootclasspath omits the JDK-only class. Resolve it
            // reflectively at test runtime instead; no reference in shipped app code.
            val allocatorClass = Class.forName("sun.misc.Unsafe")
            val allocator = allocatorClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            val store = allocatorClass.getMethod("allocateInstance", Class::class.java)
                .invoke(allocator, SecureSessionStore::class.java) as SecureSessionStore
            field(store, "prefs").set(store, ctx.getSharedPreferences("p0-fixture-"+UUID.randomUUID(), Context.MODE_PRIVATE))
            store.save(UserSession(accessToken="fixture",refreshToken="fixture",userId=owner,email="fixture@example.invalid"))
            val cache = LocalCache(db)
            val queue = OfflineQueue(db)
            val repo = HalaqatiRepository(ctx,SupabaseApi(store),store,queue,cache,db)
            shadowOf(ctx.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
            assertEquals(owner,repo.currentUserId())
            assertFalse("Fixture must be offline before any mutation",repo.online())
            // Prevent unrelated WorkManager startup; the durable queue is still exercised.
            field(repo,"lastScheduleSyncAt").setLong(repo,System.currentTimeMillis())
            block(repo,cache,queue,db)
        } finally { db.close() }
    }
    private fun plan(id: String, student: String, end: String = "2026-12-31") = JSONObject()
        .put("id",id).put("student_id",student).put("halaqa_id","fixture-halaqa")
        .put("scope_type","student").put("plan_type","hifz").put("status","active")
        .put("start_date","2026-12-01").put("end_date",end).put("target_pages",20)
        .put("schedule_weekdays",JSONArray(listOf(0,1,2,3,4,5,6)))
    private fun seed(cache: LocalCache, db: HalaqatiOfflineDatabase, plans: JSONArray) {
        for (i in 1..4) db.students().upsert(StudentLocalEntity(owner,"student-$i","Fixture $i",halaqaId="fixture-halaqa",rawJson="{}"))
        cache.put(owner,"students","[]")
        cache.put(owner,"plans",plans.toString())
        cache.put(owner,"plans:phases","[]")
        cache.put(owner,"plans:phase-states","[]")
        cache.put(owner,"plans:events","[]")
        cache.put(owner,"plans:recitations","[]")
        cache.put(owner,"plans:evidence-range:v1","2026-06-01|2026-12-31")
        cache.put(owner,"plan-evidence:nov-dec-2026:v1","verified")
        val query = "select=id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on&order=name.asc&limit=200"
        cache.put(owner,"table:halaqas:${query.hashCode()}","[{\"id\":\"fixture-halaqa\",\"halaqa_type\":\"regular\"}]")
    }
    @Test fun actualLocalPlanInputsDisappearForAllWhenOnePlanExtendsIntoFuture() = withRepo { repo,cache,_,db ->
        val initial=JSONArray()
        for(i in 1..3) initial.put(plan("plan-$i","student-$i"))
        seed(cache,db,initial)
        assertNotNull("Positive control: initial certified local inputs",call(repo,"localPlanInputs",owner,day))
        call(repo,"upsertPlanCache",owner,"plan-4",plan("plan-4","student-4","2027-01-06").put("start_date","2026-12-06"))
        assertEquals(4,JSONArray(cache.get(owner,"plans")).length())
        assertNotNull("Future plan end must not require evidence from the future",call(repo,"localPlanInputs",owner,day))
        assertEquals(3, (0 until 3).count { initial.getJSONObject(it).optString("end_date")=="2026-12-31" })
        println("REGRESSION_PASS BUG-02/12 future plan preserves local evidence inputs")
    }
    @Test fun historicalDisplayDoesNotReplaceCurrentPlanCache() = withRepo { repo,cache,_,db ->
        QuranCore.init(RuntimeEnvironment.getApplication())
        seed(cache, db, JSONArray().put(plan("plan-1", "student-1")))
        cache.put(owner, "profile:self", JSONObject().put("id", owner).put("role", "teacher")
            .put("approval_status", "approved").put("active", true).toString())
        assertNotNull(repo.cachedProfile())
        cache.put(owner, "mobile-delta:head:v1", JSONObject().put("scope", "fixture-scope").toString())
        cache.put(owner, "sessions", JSONArray().put(JSONObject().put("id", "history-fixture")
            .put("halaqa_id", "fixture-halaqa").put("session_date", day.minusDays(1).toString())
            .put("session_type", "tasmee").put("status", "closed")).toString())
        val session = requireNotNull(repo.cachedSessions(owner)).single()
        assertEquals(setOf("student-1"), repo.planSnapshotsForDisplay(day).snapshots.map { it.student.id }.toSet())
        assertEquals(day, field(repo, "planSnapshotMemoryDate").get(repo))
        val lastKnown = cache.get(owner, "plans:last-good-month:v1")
        assertNotNull(lastKnown)
        val historical = repo.calculatedHistoricalDutyForDisplay(session)
        assertEquals(setOf("student-1"), historical.snapshots.map { it.student.id }.toSet())
        assertTrue(historical.snapshots.all { it.evidenceState == PlanEvidenceState.Incomplete })
        assertEquals(day, field(repo, "planSnapshotMemoryDate").get(repo))
        assertEquals(lastKnown, cache.get(owner, "plans:last-good-month:v1"))
        assertNotNull(repo.cachedPlanSnapshots(day))
    }
    @Test fun historicalFallbackUsesAvailableHistoryWithoutCertification() = withRepo { repo,cache,_,db ->
        QuranCore.init(RuntimeEnvironment.getApplication())
        val configured = plan("plan-1", "student-1").put("range_start_surah",57).put("range_start_ayah",1)
            .put("range_end_surah",57).put("range_end_ayah",29)
            .put("range_start_page",523).put("range_end_page",528)
        seed(cache, db, JSONArray().put(configured))
        cache.put(owner, "profile:self", JSONObject().put("id", owner).put("role", "teacher")
            .put("approval_status", "approved").put("active", true).toString())
        assertNotNull(repo.cachedProfile())
        cache.put(owner, "sessions", JSONArray().put(JSONObject().put("id","history-fixture")
            .put("halaqa_id","fixture-halaqa").put("session_date",day.toString())
            .put("session_type","tasmee").put("status","closed")).toString())
        val session = requireNotNull(repo.cachedSessions(owner)).single()
        cache.invalidate(owner, "plan-evidence:nov-dec-2026:v1")
        cache.put(owner, "plans:evidence-range:v1", "2026-12-01|2026-12-05")
        cache.put(owner, "plans:recitations", JSONArray().put(JSONObject()
            .put("id","previous").put("student_id","student-1").put("activity_type","new_hifz")
            .put("end_surah",57).put("end_ayah",9).put("pages_count",1)
            .put("evaluation","excellent").put("sessions",JSONObject().put("session_date","2026-12-05").put("status","closed"))).toString())
        assertNull("Strict operational cache must still reject uncertified evidence",repo.cachedPlanSnapshots(day))
        val batch = repo.calculatedHistoricalDutyForDisplay(session)
        val snapshot = batch.snapshots.single()
        assertEquals("student-1",snapshot.student.id)
        assertEquals(PlanEvidenceState.Incomplete,snapshot.evidenceState)
        assertTrue("Available history must produce a visible calculated duty",snapshot.activities.any { it.key == "hifz" && it.assignment != null })
        assertNull(repo.cachedPlanSnapshots(day))
        assertNull(cache.get(owner,"plan-evidence:nov-dec-2026:v1"))
        cache.invalidate(owner,"plans:recitations")
        try {
            repo.calculatedHistoricalDutyForDisplay(session)
            fail("Missing history must not be invented as zero progress")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("بيانات التسميع المحلية غير مكتملة"))
        }
    }
    @Test fun backdatedPlanDoesNotHideCertifiedOtherStudent() = withRepo { repo,cache,_,db ->
        QuranCore.init(RuntimeEnvironment.getApplication())
        seed(cache,db,JSONArray().put(plan("plan-1","student-1")).put(plan("plan-2","student-2").put("start_date","2026-11-01")))
        val batch = repo.planSnapshotsForDisplay(day)
        assertEquals(setOf("student-2"),batch.unavailableStudentIds)
        assertEquals(setOf("student-1"),batch.snapshots.map { it.student.id }.toSet())
        assertNull("Partial display must never become full-result cache",repo.cachedPlanSnapshots(day))
    }
    @Test fun backdatedStudentPhaseOverrideDoesNotHideOtherSharedPlanStudents() = withRepo { repo,cache,_,db ->
        QuranCore.init(RuntimeEnvironment.getApplication())
        val shared = plan("shared", "student-1").put("scope_type", "halaqa").put("student_id", JSONObject.NULL)
        seed(cache, db, JSONArray().put(shared))
        cache.put(owner, "plans:phases", JSONArray().put(JSONObject().put("id", "phase-1")
            .put("plan_id", "shared").put("phase_type", "hifz").put("start_date", "2026-12-01")
            .put("end_date", "2026-12-31").put("status", "active").put("target_pages", 20)).toString())
        cache.put(owner, "plans:phase-states", JSONArray().put(JSONObject().put("phase_id", "phase-1")
            .put("student_id", "student-2").put("start_date_override", "2026-11-01")).toString())
        val batch = repo.planSnapshotsForDisplay(day)
        assertEquals(setOf("student-2"), batch.unavailableStudentIds)
        assertEquals(setOf("student-1", "student-3", "student-4"), batch.snapshots.map { it.student.id }.toSet())
        assertNull(repo.cachedPlanSnapshots(day))
    }
    @Test fun offlineBlockedRecitationPreviewDoesNotChangeDurableItem() = withRepo { repo,cache,queue,db ->
        seed(cache, db, JSONArray())
        cache.put(owner, "sessions", "[{\"id\":\"fixture-session\",\"session_date\":\"2026-12-06\",\"title\":\"Fixture Session\"}]")
        val mark = com.mohammedsamir.halaqati.quran.MushafMarkJson.encode(emptyList(), null)
        val payload = JSONObject().put("id", UUID.randomUUID().toString()).put("session_id", "fixture-session")
            .put("student_id", "student-1").put("selection_data", JSONObject().put("mushaf_marks_v1", mark))
        queue.add(owner, "POST", "/rest/v1/recitation_entries?on_conflict=id", payload.toString(), "fixture-recitation",
            entityTable = "recitation_entries", entityId = payload.getString("id"))
        val id = queue.all(owner).single().id
        queue.markBlocked(id, owner, "[22023] invalid marks")
        val before = queue.item(id, owner)
        val preview = requireNotNull(repo.blockedRecitationPreview(id))
        assertEquals("fixture-session", preview.sessionId)
        assertEquals("student-1", preview.studentId)
        assertEquals(mark.getString("revision"), preview.localRevision)
        assertNull(preview.serverRevision)
        assertEquals(before, queue.item(id, owner))
    }
    @Test fun actualPlanCacheMutationDoesNotAdvanceSnapshotGeneration() = withRepo { repo,cache,_,db ->
        seed(cache,db,JSONArray().put(plan("plan-1","student-1")))
        val generation=field(repo,"planSnapshotGeneration").get(repo) as AtomicLong
        val before=generation.get()
        call(repo,"upsertPlanCache",owner,"plan-1",JSONObject().put("target_pages",30))
        assertEquals(30,JSONArray(cache.get(owner,"plans")).getJSONObject(0).getInt("target_pages"))
        assertTrue("Plan mutation advances snapshot generation",generation.get()>before)
        call(repo,"invalidatePlanSnapshotMemory")
        assertTrue(generation.get()>before)
        println("REGRESSION_PASS BUG-13 mutation advances generation; concurrent publication still untested")
    }
    @Test fun actualOfflineBundleQueuesAllButCachesOnlyParent() = withRepo { repo,cache,queue,db ->
        seed(cache,db,JSONArray())
        val phases=JSONArray().put(JSONObject().put("id","phase-1").put("plan_id","plan-1").put("phase_type","hifz"))
        val states=JSONArray().put(JSONObject().put("phase_id","phase-1").put("student_id","student-1"))
        assertEquals("plan-1",repo.createSmartPlanBundle(plan("plan-1","student-1"),phases,states))
        val op=queue.all(owner).single()
        assertTrue(op.path.contains("rc15_create_smart_plan_bundle"))
        val body=JSONObject(op.body)
        assertEquals(1,body.getJSONArray("p_phases").length())
        assertEquals(1,body.getJSONArray("p_states").length())
        assertEquals(1,JSONArray(cache.get(owner,"plans")).length())
        assertEquals(1,JSONArray(cache.get(owner,"plans:phases")).length())
        assertEquals(1,JSONArray(cache.get(owner,"plans:phase-states")).length())
        println("REGRESSION_PASS BUG-14 offline bundle caches phases and states with outbox")
    }
    @Suppress("UNCHECKED_CAST")
    @Test fun actualActivitySnapshotIgnoresManualStartAndUsesFutureAnchor() = withRepo { repo,_,_,_ ->
        QuranCore.init(RuntimeEnvironment.getApplication())
        val json=plan("plan-1","student-1").put("range_start_surah",57).put("range_start_ayah",1)
            .put("range_end_surah",57).put("range_end_ayah",29)
            .put("range_start_page",523).put("range_end_page",528)
            .put("settings",JSONObject().put("route_direction","reverse_surahs_forward_ayahs"))
        val row=PlanRow.from(json)
        val engine=call(repo,"toEnginePlan",row) as SmartPlanEngine.Plan
        val student=Student("student-1","Fixture",halaqaId="fixture-halaqa")
        val progress=SmartPlanEngine.calculateProgress(engine,student.id,today=day)
        assertEquals("hifz",progress.assignment.kind)
        assertTrue("Plan engine has a real manual-start duty",progress.assignment.lineKeys.isNotEmpty())
        fun activity(records: List<SmartPlanEngine.Recitation>): PlanActivitySnapshot =
            (call(repo,"activitySnapshotsForPlan",row,engine,student,records,progress,day,null,null,null) as List<PlanActivitySnapshot>).single{it.key=="hifz"}
        assertEquals(progress.assignment.lineKeys,activity(emptyList()).assignment?.lineKeys)
        println("REGRESSION_PASS BUG-04 first duty matches plan")
        val past=SmartPlanEngine.Recitation("past",student.id,"new_hifz",day.minusDays(1),endSurah=57,endAyah=9,pagesCount=1.0,evaluation="excellent")
        val future=SmartPlanEngine.Recitation("future",student.id,"new_hifz",day.plusDays(1),endSurah=57,endAyah=15,pagesCount=1.0,evaluation="excellent")
        val before=activity(listOf(past))
        val after=activity(listOf(past,future))
        assertNotNull(before.assignment)
        assertNotNull(after.assignment)
        assertEquals("past",after.lastRecitation?.id)
        assertEquals(before.assignment?.lineKeys,after.assignment?.lineKeys)
        println("REGRESSION_PASS BUG-11 future recitation does not shift session duty")
    }
}
