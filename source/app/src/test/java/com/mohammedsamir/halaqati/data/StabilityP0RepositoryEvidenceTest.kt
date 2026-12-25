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
import com.mohammedsamir.halaqati.quran.QuranLocation
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.quran.QuranRangeRequest
import com.mohammedsamir.halaqati.quran.QuranSelection
import com.mohammedsamir.halaqati.quran.QuranTraversalDirection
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
    @Test fun offlineStartDateEditReplacesOnlyTheAffectedAssignment() = withRepo { repo,cache,queue,db ->
        QuranCore.init(RuntimeEnvironment.getApplication())
        val initial = JSONArray().put(plan("plan-1","student-1","2027-03-01"))
            .put(plan("plan-2","student-2","2027-03-01"))
        seed(cache,db,initial)
        val before = repo.planSnapshotsForDisplay(day).snapshots.associateBy { it.student.id }
        assertEquals(setOf("student-1","student-2"), before.keys)
        repo.patch("smart_plans", "id=eq.plan-1", JSONObject().put("start_date","2026-12-20"),
            dedupe="smart-plan-update:plan-1")
        val after = repo.planSnapshotsForDisplay(day).snapshots.associateBy { it.student.id }
        assertEquals(setOf("student-2"), after.keys)
        assertEquals(before.getValue("student-2").progress, after.getValue("student-2").progress)
        assertEquals("2026-12-20", repo.cachedPlans(owner)?.single { it.id == "plan-1" }?.startDate)
        assertEquals("plan-1", queue.all(owner).single().entityId)
        call(repo,"invalidatePlanSnapshotMemory")
        val january = repo.planSnapshotsForDisplay(LocalDate.parse("2027-01-01")).snapshots.single { it.student.id == "student-1" }
        assertEquals("2027-03-01", january.plan.endDate)
        assertEquals(PlanEvidenceState.LocalContinuation, january.evidenceState)
        assertEquals("2026-06-01|2026-12-31", cache.get(owner,"plans:evidence-range:v1"))
        assertEquals(1, queue.all(owner).size)
    }
    @Test fun verifiedHistoryKeepsCurrentPlansUsableAfterWeeksOffline() = withRepo { repo,cache,_,db ->
        QuranCore.init(RuntimeEnvironment.getApplication())
        val plan = plan("plan-1","student-1","2027-02-28").put("range_start_surah",57)
            .put("range_start_ayah",1).put("range_end_surah",57).put("range_end_ayah",29)
            .put("range_start_page",QuranMetadata.pageFor(57,1)).put("range_end_page",QuranMetadata.pageFor(57,29))
        seed(cache,db,JSONArray().put(plan))
        cache.put(owner,"plans:evidence-range:v1","2026-06-01|2026-12-06")
        val offlineToday = LocalDate.parse("2027-01-20")
        val batch = repo.planSnapshotsForDisplay(offlineToday)
        assertEquals(emptySet<String>(),batch.unavailableStudentIds)
        val snap = batch.snapshots.single()
        assertEquals("plan-1",snap.plan.id)
        assertEquals(PlanEvidenceState.LocalContinuation,snap.evidenceState)
        assertNotNull(snap.activities.first { it.key == "hifz" }.assignment)
        assertEquals("plan-1",repo.planSnapshots(offlineToday).single().plan.id)
        // Local calculation does not extend the server's verified watermark.
        assertEquals("2026-06-01|2026-12-06",cache.get(owner,"plans:evidence-range:v1"))
        assertTrue(repo.planSnapshotsForDisplay(LocalDate.parse("2027-03-01")).snapshots.isEmpty())
    }
    @Test fun offlineContinuationUsesPendingRecitationRatherThanStoredHistoricalAssignment() = withRepo { repo,cache,queue,db ->
        QuranCore.init(RuntimeEnvironment.getApplication())
        val plan = plan("plan-1","student-1").put("range_start_surah",57)
            .put("range_start_ayah",1).put("range_end_surah",57).put("range_end_ayah",29)
            .put("range_start_page",QuranMetadata.pageFor(57,1)).put("range_end_page",QuranMetadata.pageFor(57,29))
        seed(cache,db,JSONArray().put(plan))
        cache.put(owner,"plans:evidence-range:v1","2026-06-01|2026-12-06")
        val offlineToday = day.plusDays(3)
        val earlier = repo.planSnapshotsForDisplay(offlineToday).snapshots.single()
        cache.put(owner,"sessions","[{\"id\":\"fixture-session\",\"session_date\":\"2026-12-07\",\"status\":\"closed\",\"halaqa_id\":\"fixture-halaqa\"}]")
        val exact = QuranCore.engine().calculate(QuranRangeRequest(
            track = "general_hifz", activityType = "new_hifz",
            selection = QuranSelection.Ayahs(QuranLocation(57,1), QuranLocation(57,9)),
            direction = QuranTraversalDirection.REVERSE_SURAH_ORDER,
        )).qcfLineKeys
        assertTrue("Fixture must represent actual Quran lines", exact.isNotEmpty())
        val body = JSONObject().put("id","local-recitation").put("student_id","student-1")
            .put("session_id","fixture-session").put("plan_id","plan-1").put("activity_type","new_hifz")
            .put("start_surah",57).put("start_ayah",1).put("end_surah",57).put("end_ayah",9)
            .put("start_page",QuranMetadata.pageFor(57,1)).put("end_page",QuranMetadata.pageFor(57,9))
            .put("pages_count",exact.size / 15.0).put("evaluation","excellent")
            .put("selection_data",JSONObject().put("qcf_line_keys",JSONArray(exact)))
        queue.add(owner,"POST","/rest/v1/recitation_entries?on_conflict=id",body.toString(),
            "recitation:fixture-session:student-1:local-recitation",entityTable="recitation_entries",entityId="local-recitation")
        val later = repo.planSnapshotsForDisplay(offlineToday).snapshots.single()
        assertEquals(PlanEvidenceState.LocalContinuation,later.evidenceState)
        assertEquals("local-recitation",later.lastRecitation?.id)
        assertTrue(later.progress.completed > earlier.progress.completed)
        assertEquals(1,queue.all(owner).size)
        assertEquals("2026-06-01|2026-12-06",cache.get(owner,"plans:evidence-range:v1"))
    }
    @Test fun offlineContinuationStillRejectsMissingOrMalformedEvidence() = withRepo { repo,cache,_,db ->
        seed(cache,db,JSONArray().put(plan("plan-1","student-1")))
        cache.put(owner,"plans:evidence-range:v1","2026-06-01|broken")
        assertNull(repo.cachedPlanSnapshots(day.plusDays(1)))
        cache.put(owner,"plans:evidence-range:v1","2026-06-01|2026-12-06")
        cache.invalidate(owner,"plan-evidence:nov-dec-2026:v1")
        assertNull(repo.cachedPlanSnapshots(day.plusDays(1)))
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
            .put("range_start_page",QuranMetadata.pageFor(57,1)).put("range_end_page",QuranMetadata.pageFor(57,29))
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
    @Test fun actualWardPreservesNextAyahWhenQcfLineIsShared() = withRepo { repo, _, _, _ ->
        QuranCore.init(RuntimeEnvironment.getApplication())
        val raw = plan("shared-line-plan", "student-1")
            .put("settings", JSONObject().put("route_direction", "forward_surahs_forward_ayahs"))
        val row = PlanRow.from(raw)
        val engine = call(repo, "toEnginePlan", row) as SmartPlanEngine.Plan
        for ((surah, previousAyah, sharedLine) in listOf(Triple(12, 110, "248:13"), Triple(8, 53, "184:2"))) {
            val previous = QuranLocation(surah, previousAyah)
            val next = QuranLocation(surah, previousAyah + 1)
            val duty = call(repo, "activityAssignmentFromAnchor", row, engine,
                emptyList<SmartPlanEngine.Recitation>(), "hifz", .19, previous, null) as SmartPlanEngine.Assignment
            assertEquals(sharedLine, duty.lineKeys.first())
            assertEquals(previous, QuranCore.engine().endpointsForLineKeys(duty.lineKeys)?.first)
            assertEquals(next to next, duty.exactRange)
            assertEquals(.2, duty.pages, .0001)
            val codec = PlanSnapshotCodec
            val encode = codec.javaClass.getDeclaredMethod("encodeAssignment", SmartPlanEngine.Assignment::class.java)
                .apply { isAccessible = true }
            val decode = codec.javaClass.getDeclaredMethod("decodeAssignment", JSONObject::class.java)
                .apply { isAccessible = true }
            val json = JSONObject(encode.invoke(codec, duty).toString())
            assertEquals(duty, decode.invoke(codec, json))
            json.remove("exactRange")
            val legacy = decode.invoke(codec, json) as SmartPlanEngine.Assignment
            assertNull(legacy.exactRange)
            assertEquals(duty.lineKeys, legacy.lineKeys)
        }
    }
}
