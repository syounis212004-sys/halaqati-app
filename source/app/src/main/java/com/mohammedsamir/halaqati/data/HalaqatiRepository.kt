package com.mohammedsamir.halaqati.data

// The database implementation lives in :offline-db; its API and package stay stable.
import com.mohammedsamir.halaqati.data.report.ReportArabicV2
import com.mohammedsamir.halaqati.data.HalaqatiOfflineDatabase

import com.mohammedsamir.halaqati.plans.SmartPlanEligibility
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.mohammedsamir.halaqati.BuildConfig
import com.mohammedsamir.halaqati.model.*
import com.mohammedsamir.halaqati.plans.PlanRangeRebaseRules
import com.mohammedsamir.halaqati.plans.SmartPlanEngine
import com.mohammedsamir.halaqati.plans.SmartPlanHealthRules
import com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine
import com.mohammedsamir.halaqati.plans.SmartPlanActivityRules
import com.mohammedsamir.halaqati.plans.SmartPlanPhaseEngine
import com.mohammedsamir.halaqati.plans.SardAnchorResolver
import com.mohammedsamir.halaqati.quran.QuranCore
import com.mohammedsamir.halaqati.quran.QuranLocation
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.quran.QuranRangeRequest
import com.mohammedsamir.halaqati.quran.QuranSelection
import com.mohammedsamir.halaqati.quran.QuranTraversalDirection
import com.mohammedsamir.halaqati.ui.sessions.SessionWorkflowRules
import com.mohammedsamir.halaqati.ui.sessions.SessionScheduleRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Duration
import java.time.LocalDate
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.data.report.ReportSessionScope
import com.mohammedsamir.halaqati.data.report.awardRows
import com.mohammedsamir.halaqati.data.report.competitionRows
import com.mohammedsamir.halaqati.data.report.recordedLeaders
import com.mohammedsamir.halaqati.data.report.reportText
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.min

data class PlanWeekRequirement(
    val amount: Double,
    val startPage: Int?,
    val endPage: Int?,
)

data class PlanNextDuty(
    val date: LocalDate,
    val assignment: SmartPlanEngine.Assignment,
)

data class PlanActivitySnapshot(
    val key: String,
    val label: String,
    val scheduledToday: Boolean = false,
    val lastRecitation: SmartPlanEngine.Recitation? = null,
    val assignment: SmartPlanEngine.Assignment? = null,
    val nextDuty: PlanNextDuty? = null,
    val needsStart: Boolean = false,
    val targetPages: Double = 0.0,
    val routeDirection: String = "forward_surahs_forward_ayahs",
    /** RC27.9: on a day the plan does not schedule, the duty the student could recite anyway (from where he stopped). */
    val extraAssignment: SmartPlanEngine.Assignment? = null,
)

enum class PlanEvidenceState { Complete, StaleComplete, LocalContinuation, Incomplete, Unavailable }

/** Only a monthly observation, never a daily assignment or a source of new scoring. */
data class PlanMonthlyLastKnown(
    val studentId: String, val studentName: String, val studentTrack: String,
    val planId: String, val planTitle: String, val halaqaId: String,
    val completed: Double, val target: Double, val observedOn: String,
)

private class PreservedDeltaCacheException(message: String) : kotlinx.coroutines.CancellationException(message)
internal class IncompletePlanEvidenceException : IllegalStateException("بيانات التسميع المحلية غير مكتملة؛ تعذر تحديد المقرر والإنجاز الحالي")

data class PlanDisplayBatch(val snapshots: List<PlanSnapshot>, val unavailableStudentIds: Set<String>)

data class PlanSnapshot(
    val plan: PlanRow,
    val student: Student,
    val progress: SmartPlanEngine.Progress,
    val phase: SmartPlanPhaseRow? = null,
    val phaseState: SmartPlanPhaseStateRow? = null,
    val phaseProgress: SmartPlanPhaseEngine.Progress? = null,
    val lastRecitation: SmartPlanEngine.Recitation? = null,
    val weekRequirement: PlanWeekRequirement? = null,
    val nextDuty: PlanNextDuty? = null,
    val activities: List<PlanActivitySnapshot> = emptyList(),
    val coreState: SmartPlanCoreStateEngine.State,
    val recordedPhasePages: Map<String, Double> = emptyMap(),
    val evidenceState: PlanEvidenceState = PlanEvidenceState.Complete,
    // Display-only canonical phase inputs, rebound even when a calculated snapshot is read from disk.
    val displayPhases: List<SmartPlanPhaseRow> = emptyList(),
    val displayPhaseStates: List<SmartPlanPhaseStateRow> = emptyList(),
)

data class PhaseTransitionRequest(
    val studentId: String,
    val completedPages: Double,
    val targetPages: Double?,
    val carryShortfallPages: Double = 0.0,
    val sardTargetPagesOverride: Double? = null,
)

/** RC11.3 one-row description for the halaqa-wide Hifz -> Sard cycle controller. */
data class BulkPlanCycleRequest(
    val planId: String,
    val studentId: String,
    val hifzCompletedPages: Double,
    val hifzTargetPages: Double?,
    val hifzStartDate: String,
    val hifzEndDate: String,
    val sardStartDate: String,
    val sardEndDate: String,
    val sardTargetPages: Double = SmartPlanPhaseEngine.DEFAULT_SARD_TARGET_PAGES,
    val sardRouteDirection: String = SmartPlanPhaseEngine.ROUTE_FROM_NAS_TO_BAQARAH,
    val sardWeekdays: List<Int> = listOf(0, 1, 2, 3, 4, 5),
    val carryShortfallPages: Double = 0.0,
)

private const val CORE_HALAQA_QUERY = "select=id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on&order=name.asc&limit=200"
private const val CORE_HALAQA_SHORT_QUERY = "select=id,name,active&order=name.asc&limit=200"
private const val CORE_HALAQA_ACTIVE_QUERY = "select=id,name&active=eq.true&order=name.asc&limit=100"
private const val CORE_CATEGORY_QUERY = "select=id,halaqa_id,name,active&order=name.asc&limit=500"
private const val CORE_MEMBERSHIP_QUERY = "select=*&order=created_at.asc&limit=2000"
private const val CACHE_CORE_HEAD = "mobile-delta:head:v1"
private const val PHOTO_STATE_KEY = "student-photos:state:v1"
private const val LAST_GOOD_PLAN_MONTH = "plans:last-good-month:v1"
private const val CACHE_STUDENTS = "students"
private const val CACHE_SESSIONS = "sessions"
private const val CACHE_PLANS = "plans"
private const val CACHE_DASHBOARD_RECITATIONS = "dashboard:recitations"
private const val CACHE_PLAN_RECITATIONS = "plans:recitations"
private const val CACHE_PLAN_RECITATIONS_RANGE = "plans:evidence-range:v1"
private const val CACHE_PLAN_EVIDENCE_REPAIRED = "plan-evidence:nov-dec-2026:v1"
private const val CACHE_SESSION_RECITATIONS_PREFIX = "session:recitations:"
private const val CACHE_SESSION_ATTENDANCE_PREFIX = "session:attendance:"
private const val CACHE_SESSION_NOTES_PREFIX = "session:notes:"
private const val CACHE_EDUCATION_PREFIX = "session:education:"
private const val CACHE_PRIMARY_HALAQA = "meta:primary_halaqa"
private const val CACHE_PROFILE = "profile:self"
private const val CACHE_PLAN_EVENTS = "plans:events"
private const val CACHE_PLAN_PHASES = "plans:phases"
private const val CACHE_PLAN_PHASE_STATES = "plans:phase-states"
private const val CACHE_PLAN_PHASE_TEMPLATES = "plans:phase-templates"
private const val CACHE_RANKING_PREFIX = "ranking:"
private const val CACHE_RANKING_SOURCE = "ranking:source"
private const val CACHE_RANKING_SOURCE_FROM = "ranking:source:from"
private const val CACHE_FULL_REFRESH_AT = "full-refresh:at"
private const val FULL_REFRESH_MIN_GAP_MS = 30 * 60_000L
private const val RANKING_CACHE_DAYS = 62L
private const val CACHE_GUARDIAN_CHILDREN = "guardian:children"
private const val CACHE_GUARDIAN_DASHBOARD_PREFIX = "guardian:dashboard:"
private const val CACHE_GUARDIAN_OVERVIEW_PREFIX = "guardian:overview:"
private const val CACHE_GUARDIAN_COMPETITION_PREFIX = "guardian:competition:"
private const val CACHE_REPORT_RECITATIONS_PREFIX = "reports:recitations:"
private const val CACHE_REPORT_SUMMARY_PREFIX = "reports:summary:"
/** RC27.18: tables whose rows are only meaningful together with their session. */
/** Row ceilings for list queries. SupabaseApi.select reads anything above one page in pages, so these are safety
 *  limits, not page sizes. They used to be 500 / 2000 / 10000 / 20000 and silently dropped rows past that. */
private const val PLAN_ROWS_CEILING = 50_000
private const val PLAN_RECITATION_CEILING = 60_000
private const val REPORT_STUDENT_CEILING = 50_000
private const val REPORT_ROW_CEILING = 200_000
private const val STUDENT_COLUMNS_NO_PHOTO = "id,full_name,user_id,halaqa_id,primary_teacher_id,date_of_birth,phone,guardian_phone,enrollment_date,status,notes,target_pages_weekly,target_review_pages_weekly,created_at,updated_at,guardian_email,gender,national_id,program_name,school_grade,address,category_id,track_code,withdrawn_at,withdrawn_by,donor_contact_allowed,association_id"
private val SESSION_DERIVED_TABLES = setOf("recitation_entries", "attendance_records", "student_daily_notes", "student_points", "sessions")
private const val CACHE_ACCOUNTS = "accounts:profiles"
private const val CACHE_GUARDIAN_ACCOUNTS = "accounts:guardians"
private const val CACHE_CERTIFICATES = "certificates:core"
private const val CACHE_CERTIFICATE_TEMPLATES = "certificates:templates"
private const val CACHE_CERTIFICATE_SERIES = "certificates:series"
private const val CACHE_CERTIFICATE_REVISIONS_PREFIX = "certificates:revisions:"
private const val CACHE_TEACHER_GRADING_RULES = "teacher:grading-rules:v1"
private const val STUDENT_PHOTOS_BUCKET = "student-photos"
private const val MAX_STUDENT_PHOTO_BYTES = 2 * 1024 * 1024
private val STUDENT_UUID_REGEX = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

class HalaqatiRepository(
    private val context: Context,
    val api: SupabaseApi,
    val store: SecureSessionStore,
    val queue: OfflineQueue,
    val cache: LocalCache,
    private val offlineDb: HalaqatiOfflineDatabase,
) {
    private val planSnapshotLoadGate = PlanSnapshotLoadGate()
    private val planSnapshotGeneration = java.util.concurrent.atomic.AtomicLong()
    private val localPlanCalculationLock = Any()
    private data class PlanMemoKey(
        val owner: String, val day: LocalDate, val student: Student, val row: PlanRow,
        val phases: List<String>, val states: List<String>, val recitations: List<SmartPlanEngine.Recitation>,
        val events: List<SmartPlanEngine.Event>,
    )
    private data class PlanMemoValue(val key: PlanMemoKey, val snapshot: PlanSnapshot)
    @Volatile private var planMemo: Map<Pair<String, String>, PlanMemoValue> = emptyMap()
    @Volatile private var planSnapshotMemoryOwner: String? = null
    @Volatile private var planSnapshotMemoryDate: LocalDate? = null
    @Volatile private var planSnapshotMemoryAt = 0L
    @Volatile private var planSnapshotMemoryGeneration = -1L
    @Volatile private var planSnapshotMemoryLocalContinuation = false
    @Volatile private var planSnapshotMemoryUncoveredStudentIds: Set<String> = emptySet()
    @Volatile private var planSnapshotMemoryStamp: String? = null
    @Volatile private var planRecDeltaAt = 0L
    @Volatile private var rankingTailAt = 0L
    private fun localPlanMemoryStamp(owner: String): String = listOf(
        offlineDb.outbox().count(owner, OutboxState.PENDING),
        offlineDb.outbox().count(owner, OutboxState.BLOCKED),
        offlineDb.outbox().count(owner, OutboxState.CONFLICT),
        offlineDb.outbox().oldestPendingAt(owner),
        cache.savedAt(owner, CACHE_SESSIONS),
        cache.savedAt(owner, CACHE_PLANS),
        cache.savedAt(owner, CACHE_PLAN_PHASES),
        cache.savedAt(owner, CACHE_PLAN_PHASE_STATES),
        cache.savedAt(owner, CACHE_PLAN_EVENTS),
        cache.savedAt(owner, CACHE_PLAN_RECITATIONS),
        cache.savedAt(owner, CACHE_PLAN_RECITATIONS_RANGE),
        cache.savedAt(owner, CACHE_PLAN_EVIDENCE_REPAIRED),
    ).joinToString("|")
    /** RC27.39: the in-memory plan result is reused for at most 60 s while online (always when offline). */
    private fun planMemoryValid(today: LocalDate, allowLocalContinuation: Boolean = false): Boolean {
        val owner = currentUserId() ?: return false
        return planSnapshotMemoryOwner == owner &&
            planSnapshotMemoryDate == today && planSnapshotMemoryGeneration == planSnapshotGeneration.get() && planSnapshotMemory.isNotEmpty() &&
            (!planSnapshotMemoryLocalContinuation || allowLocalContinuation) &&
            planSnapshotMemoryStamp == localPlanMemoryStamp(owner) &&
            (!online() || System.currentTimeMillis() - planSnapshotMemoryAt < 60_000L)
    }
    @Volatile private var planSnapshotMemory: List<PlanSnapshot> = emptyList()
    private val pushLock = Any()
    private val _inFlightSyncFlushes = java.util.concurrent.atomic.AtomicInteger(0)
    internal val inFlightSyncFlushCount: Int get() = _inFlightSyncFlushes.get()
    fun isSyncFlushInFlight(): Boolean = _inFlightSyncFlushes.get() > 0
    private val _localMutationEpoch = MutableStateFlow(0L)
    val localMutationEpoch = _localMutationEpoch.asStateFlow()
    private val _mushafSessionChanges = MutableStateFlow<Pair<Long, Set<String>>>(0L to emptySet())
    val mushafSessionChanges = _mushafSessionChanges.asStateFlow()

    private fun markSessionRecitationsStale(owner: String, ids: Set<String>) {
        if (ids.isEmpty() || currentUserId() != owner) return
        val cachedIds = ids.filter { id -> cache.savedAt(owner, CACHE_SESSION_RECITATIONS_PREFIX + id) != null }.toSet()
        cachedIds.forEach { id -> cache.put(owner, "mushaf:stale-session:$id", UUID.randomUUID().toString()) }
        if (cachedIds.isNotEmpty()) _mushafSessionChanges.value = (_mushafSessionChanges.value.first + 1) to cachedIds
    }

    private class TableMemo(val owner: String, val savedAt: Long, val rawJson: String)
    private val maxTableMemoTotalChars = 2_000_000
    private val maxTableMemoEntryChars = 512_000
    private val tableRawMemo = object : android.util.LruCache<String, TableMemo>(maxTableMemoTotalChars) {
        override fun sizeOf(key: String, value: TableMemo): Int = value.rawJson.length.coerceAtLeast(1)
    }
    private class StudentsMemo(val owner: String, val mutationEpoch: Long, val rows: List<Student>)
    @Volatile private var studentsMemo: StudentsMemo? = null

    private fun removeTableMemoPrefix(prefix: String) {
        tableRawMemo.snapshot().keys.forEach { key ->
            if (key.startsWith(prefix)) tableRawMemo.remove(key)
        }
    }

    private fun cachedRawEntry(owner: String, key: String, maxAge: Duration? = null): Pair<Long, String>? {
        val savedAt = cache.savedAt(owner, key) ?: return null
        if (maxAge != null && !LocalCache.isUsable(java.time.Instant.ofEpochMilli(savedAt), maxAge)) return null
        val memoKey = "$owner|$key"
        tableRawMemo.get(memoKey)?.takeIf { it.owner == owner && it.savedAt == savedAt }?.let { memo ->
            PerfLog.record("cache: memory-hit $key", 0L)
            return memo.savedAt to memo.rawJson
        }
        val entry = PerfLog.time("cache: disk-load $key") { cache.entry(owner, key) } ?: return null
        if (maxAge != null && !LocalCache.isUsable(java.time.Instant.ofEpochMilli(entry.savedAt), maxAge)) return null
        if (entry.jsonValue.length <= maxTableMemoEntryChars && currentUserId() == owner) {
            tableRawMemo.put(memoKey, TableMemo(owner, entry.savedAt, entry.jsonValue))
        }
        return entry.savedAt to entry.jsonValue
    }

    private fun localStudentsCached(owner: String): List<Student> {
        val epoch = _localMutationEpoch.value
        studentsMemo?.takeIf { it.owner == owner && it.mutationEpoch == epoch }?.let { return it.rows }
        val rows = projectStudentStatuses(owner, offlineDb.students().all(owner).map { Student.from(it.asJson()) })
        if (rows.isNotEmpty() && _localMutationEpoch.value == epoch && currentUserId() == owner) {
            studentsMemo = StudentsMemo(owner, epoch, rows)
        }
        return rows
    }

    private fun clearMemoryReadCaches(owner: String? = null) {
        if (owner == null || studentsMemo?.owner == owner) studentsMemo = null
        if (owner == null) tableRawMemo.evictAll()
        else removeTableMemoPrefix("$owner|")
    }

    private fun signalLocalMutation() {
        studentsMemo = null
        reportSummaryMemo.clear()
        _localMutationEpoch.value = _localMutationEpoch.value + 1L
    }

    /** RC27.10: the month summary is the heaviest read; computed once and shared by Students, profile and Reports for a minute. */
    private class SummaryMemo(val at: Long, val rows: JSONArray)
    private val reportSummaryMemo = java.util.concurrent.ConcurrentHashMap<String, SummaryMemo>()
    private val reportSummaryLock = Any()
    private val reportFetchPool = java.util.concurrent.Executors.newFixedThreadPool(3) { task -> Thread(task, "report-fetch").apply { isDaemon = true } }
    private val flushPool = java.util.concurrent.Executors.newFixedThreadPool(4) { task -> Thread(task, "outbox-flush").apply { isDaemon = true } }
    private val legacyQueueRepairedOwners = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    @Volatile private var lastScheduleSyncAt = 0L

    // Keep the last verified own-profile status account scoped. Serialize only in-memory/cache
    // state transitions (never network I/O) so an older response cannot overwrite a newly observed freeze.
    private val profileAccessLock = Any()
    private val profileStateRev = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile private var signingOut = false
    private val _observedProfile = MutableStateFlow<Profile?>(null)
    val observedProfile = _observedProfile.asStateFlow()
    private fun sessionAccountId(): String? = store.load()?.userId?.takeIf { it.isNotBlank() }
    fun isCurrentSession(owner: String): Boolean = sessionAccountId() == owner

    private fun rememberProfile(session: UserSession, json: JSONObject): Profile {
        if (!isCurrentSession(session.userId)) throw kotlinx.coroutines.CancellationException("Sync account changed")
        // Legacy fallback projections omit frozen/active state. They may not thaw
        // a previously blocked account; only an explicit server response may do that.
        val known = _observedProfile.value?.takeIf { it.id == session.userId }
        if (known != null && !AccountAccessPolicy.allowsOperational(known) &&
            (!json.has("frozen") || json.isNull("frozen"))) return known
        val profile = profileFromJson(json, session)
        check(profile.id == session.userId) { "Profile owner mismatch" }
        // Publish denial before touching disk, so a storage failure cannot leave the shell open.
        if (known == null || known.role != profile.role || AccountAccessPolicy.allowsOperational(known) != AccountAccessPolicy.allowsOperational(profile)) {
            mobileDeltaCoordinator.invalidateGeneration()
        }
        _observedProfile.value = profile
        profileStateRev.incrementAndGet()
        if ((known != null && known.role != profile.role) || !AccountAccessPolicy.allowsOperational(profile)) {
            synchronized(competitionSyncLock) { purgeContestV2Reads(session.userId) }
        }
        cache.put(session.userId, CACHE_PROFILE, json.toString())
        return profile
    }

    /** A cached active row is not authorization to mutate the Outbox on reconnect. */
    private fun verifyOperationalSync(owner: String): Boolean {
        if (!isCurrentSession(owner) || !online()) return false
        val profile = try { profileStrictRefresh() } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) { return false }
        return isCurrentSession(owner) && AccountAccessPolicy.allowsOperational(profile)
    }

    private fun requireVisibleOwner(owner: String?) {
        if (owner != null && currentUserId() != owner)
            throw kotlinx.coroutines.CancellationException("Account access suspended or changed")
    }

    private inline fun <T> withOperationalQueue(owner: String, action: () -> T): T = synchronized(profileAccessLock) {
        requireVisibleOwner(owner)
        check(_observedProfile.value?.let { it.id == owner && AccountAccessPolicy.allowsOperational(it) } == true) {
            "تعذر التحقق من صلاحية الحساب"
        }
        action()
    }

    fun loggedIn() = store.load() != null

    internal fun clearRevokedOwner(owner: String) = synchronized(profileAccessLock) {
        if (isCurrentSession(owner)) return@synchronized
        if (_observedProfile.value?.id == owner) {
            _observedProfile.value = null
            mobileDeltaCoordinator.reset()
            invalidatePlanSnapshotMemory()
            reportSummaryMemo.clear()
        }
        clearMemoryReadCaches(owner)
        runCatching { cache.clearOwner(owner) }
        runCatching { offlineDb.students().clearClean(owner) }
        runCatching { com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2.purgeAllDraftFiles(context) }
        if (!loggedIn()) {
            com.mohammedsamir.halaqati.reminders.ReminderScheduler.cancel(context)
        }
    }

    fun signOut() {
        synchronized(profileAccessLock) {
            signingOut = true
            mobileDeltaCoordinator.reset()
        }
        try {
        clearMemoryReadCaches()
        reportSummaryMemo.clear()
        // RC18 privacy: never keep role-specific in-memory plan snapshots across an account switch.
        invalidatePlanSnapshotMemory()
        planSnapshotMemoryOwner = null
        planMemo = emptyMap()
        lastCoreDeltaScheduledAt = 0L
        lastPhotoBackfillScheduledAt = 0L
        mobileDeltaMissingAt = 0L
        mobileDeltaV2MissingAt = 0L
        mobileBatchMissingAt = 0L
        mobileHeadMissingAt = 0L
        tathbitRollDate = null
        // Revoke the session on the server and drop this account's downloaded student data from the device.
        // Unsynced work (outbox rows and dirty students) is kept on purpose: it belongs to the same owner id
        // and is uploaded after that user signs in again.
        val owner = store.load()?.userId?.takeIf { it.isNotBlank() }
        runCatching { com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2.purgeAllDraftFiles(context) }
        api.logoutRemote()
        if (owner != null) {
            runCatching { cache.clearOwner(owner) }
            runCatching { offlineDb.students().clearClean(owner) }
            runCatching { context.getSharedPreferences("halaqati_native_report_cache", Context.MODE_PRIVATE).edit().clear().apply() }
        }
        synchronized(profileAccessLock) {
            store.clear()
            _observedProfile.value = null
        }
        // the reminder belongs to the signed-in person: nothing is shown on a signed-out device
        runCatching { com.mohammedsamir.halaqati.reminders.ReminderPrefs.setRole(context, null); com.mohammedsamir.halaqati.reminders.ReminderScheduler.cancel(context) }
        } finally {
            synchronized(profileAccessLock) { signingOut = false }
        }
    }

    fun authCallbackType(url: String): String = api.callbackType(url)

    fun updatePassword(newPassword: String) = api.updatePassword(newPassword)

    /** Bumped when the signed-in person's own profile changed locally (e.g. a new name) so the shell re-reads it. */
    val profileRevision = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun updateMyFullName(fullName: String) {
        val name = fullName.trim()
        require(name.length >= 3) { "الاسم الكامل قصير" }
        val userId = store.load()?.userId ?: error("لا توجد جلسة مستخدم")
        patch(
            "profiles",
            "id=eq.$userId",
            JSONObject().put("full_name", name),
            dedupe = "profile-name:$userId",
        )
        // RC62: the header and the greeting read the cached profile; update it right away instead of waiting for the next login.
        runCatching { synchronized(profileAccessLock) {
            val cachedJson = cache.get(userId, CACHE_PROFILE, maxAge = null)?.let { JSONObject(it) }
            if (cachedJson != null && isCurrentSession(userId))
                cache.put(userId, CACHE_PROFILE, cachedJson.put("full_name", name).toString())
        } }
        profileRevision.value = profileRevision.value + 1
    }

    /** RC90: anyone can set or remove their own photo (the server only lets a person change their own row). */
    fun updateMyAvatar(dataUrl: String?) {
        val userId = store.load()?.userId ?: error("لا توجد جلسة مستخدم")
        patchConfirmed("profiles", "id=eq.$userId", JSONObject().put("avatar_path", dataUrl ?: JSONObject.NULL))
        runCatching { synchronized(profileAccessLock) {
            val cachedJson = cache.get(userId, CACHE_PROFILE, maxAge = null)?.let { JSONObject(it) }
            if (cachedJson != null && isCurrentSession(userId))
                cache.put(userId, CACHE_PROFILE, cachedJson.put("avatar_path", dataUrl ?: JSONObject.NULL).toString())
        } }
        profileRevision.value = profileRevision.value + 1
    }

    fun online(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
            ConnectivitySyncCoordinator.isServerRecentlyReachable()
    }

    fun login(email: String, password: String) = api.signIn(email, password).also {
        runCatching { com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2.purgeAllDraftFiles(context) }
    }

    fun register(email: String, password: String, name: String, phone: String, role: String) =
        api.signUp(email, password, name, phone, role)

    fun googleOAuthUrl(): String = api.googleOAuthUrl()

    fun loginWithGoogleIdToken(idToken: String, rawNonce: String) = api.signInWithGoogleIdToken(idToken, rawNonce).also {
        runCatching { com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2.purgeAllDraftFiles(context) }
    }

    fun acceptOAuthCallback(url: String): UserSession? = api.acceptOAuthCallback(url).also {
        if (it != null) runCatching { com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2.purgeAllDraftFiles(context) }
    }

    fun requestPasswordReset(email: String) = api.requestPasswordReset(email)

    fun registerPushToken(token: String) {
        if (currentUserId().isNullOrBlank() || token.isBlank()) return
        if (!online()) return
        api.function(
            "halaqati-notify",
            JSONObject()
                .put("action", "register_device")
                .put("push_token", token)
                .put("platform", "android")
                .put("device_name", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                .put("app_version", BuildConfig.VERSION_NAME),
        )
        store.savePushToken(token)
    }

    /**
     * Disable the current device on the notification service while the old user session is
     * still valid. The local token is cleared even when the network call fails; the ViewModel
     * also asks Firebase to rotate/delete the FCM token so a later account cannot inherit it.
     */
    fun unregisterPushDevice() {
        val token = store.loadPushToken() ?: return
        try {
            if (loggedIn() && online()) {
                api.function(
                    "halaqati-notify",
                    JSONObject()
                        .put("action", "unregister_device")
                        .put("push_token", token),
                )
            }
        } finally {
            store.clearPushToken()
        }
    }

    fun testPush(): JSONObject = JSONObject(
        api.function(
            "halaqati-notify",
            JSONObject().put("action", "test_push"),
        ),
    )

    /**
     * RC27.49: notification center. One call to the edge function creates one row per recipient;
     * [dryRun] uses the separate manual_preview action, which only counts recipients (no rows, no push; an old deployed function just errors). Nothing here polls: lists load on open/refresh.
     */
    fun sendBroadcast(
        scope: String,
        targetId: String?,
        audience: String,
        title: String,
        body: String,
        label: String,
        sourceKey: String,
        dryRun: Boolean = false,
    ): JSONObject {
        // RC53: donors / supervisors are reached by a SQL function (administrator only), not by the edge function.
        if (audience == "donors" || audience == "supervisors") {
            val raw = withAuthRetry {
                api.rpc(
                    "rc53_broadcast_special",
                    JSONObject().put("p_audience", audience).put("p_title", title).put("p_body", body)
                        .put("p_source_key", sourceKey).put("p_label", label).put("p_dry", dryRun),
                )
            }
            return runCatching { JSONObject(raw) }.getOrElse { JSONObject().put("error", "رد غير متوقع من الخادم") }
        }
        val req = JSONObject()
            .put("action", if (dryRun) "manual_preview" else "manual")
            .put("scope", scope)
            .put("audience", audience)
            .put("title", title)
            .put("body", body)
            .put("source_key", sourceKey)
            .put("deep_link", "notifications")
            .put("data", JSONObject().put("label", label))
        if (!targetId.isNullOrBlank()) req.put("target_id", targetId)
        return JSONObject(withAuthRetry { api.function("halaqati-notify", req) })
    }

    // ---- RC53: staff monitoring, alerts, support details, freezing and photos (see RC53_server.sql) ----

    /** One-shot per-staff figures computed on the server. Returns null when the RC53 SQL is not applied or there is no connection. */
    fun staffOverview(from: String, to: String): List<JSONObject>? {
        if (!online()) return null
        return runCatching {
            val raw = withAuthRetry { api.rpc("rc53_staff_overview", JSONObject().put("p_from", from).put("p_to", to)) }
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }.getOrNull()
    }

    /** RC90: the staff overview kept on the device. Online it is read again; offline (or when the call fails) the last copy is shown. */
    fun staffOverviewStored(from: String, to: String): List<JSONObject>? {
        val owner = currentUserId() ?: return null
        val key = "staff-overview"
        staffOverview(from, to)?.let { fresh ->
            cache.put(owner, key, JSONArray(fresh).toString())
            return fresh
        }
        val arr = cache.get(owner, key, null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return null
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    /** A private alert from an administrator / supervisor to one teacher or supervisor. */
    fun alertStaff(recipientId: String, title: String, body: String, halaqaId: String?): JSONObject {
        requireConfirmedMutationConnection()
        val args = JSONObject().put("p_recipient", recipientId).put("p_title", title).put("p_body", body)
        if (!halaqaId.isNullOrBlank()) args.put("p_halaqa", halaqaId)
        val raw = withAuthRetry { api.rpc("rc53_alert_staff", args) }
        return runCatching { JSONObject(raw) }.getOrElse { JSONObject().put("ok", false).put("error", "رد غير متوقع من الخادم") }
    }

    /** Support details (phone, kind of destination). Null while the table does not exist yet. */
    fun supportInfo(): JSONObject? = runCatching { table("app_support_info", "select=*&limit=1").optJSONObject(0) }.getOrNull()

    fun saveSupportInfo(phone: String, entityType: String, entityName: String, note: String) {
        patchConfirmed(
            "app_support_info", "id=eq.1",
            JSONObject().put("phone", phone).put("entity_type", entityType).put("entity_name", entityName).put("note", note)
                .put("updated_at", java.time.Instant.now().toString()),
        )
    }

    fun setAccountFrozen(userId: String, frozen: Boolean, reason: String = "") {
        patchConfirmed(
            "profiles", "id=eq.$userId",
            JSONObject().put("frozen", frozen).put("frozen_reason", if (frozen && reason.isNotBlank()) reason else JSONObject.NULL),
        )
    }

    fun setAvatar(userId: String, dataUrl: String?) {
        patchConfirmed("profiles", "id=eq.$userId", JSONObject().put("avatar_path", dataUrl ?: JSONObject.NULL))
    }

    /** Aggregated per-broadcast counts, computed on the server (<= 30 small rows). */
    fun broadcastStats(): List<JSONObject> {
        val raw = withAuthRetry { api.rpc("rc_broadcast_stats", JSONObject().put("p_limit", 30)) }
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    /** Who read / did not read one broadcast. Requested only when the sender opens it. */
    fun broadcastDetail(sourceKey: String): JSONObject {
        val raw = withAuthRetry { api.rpc("rc_broadcast_detail", JSONObject().put("p_source_key", sourceKey)) }
        return runCatching { JSONObject(raw) }.getOrElse { JSONObject().put("ok", false).put("error", "رد غير متوقع من الخادم") }
    }

    fun sendStudentEvent(
        studentId: String,
        sourceKey: String,
        title: String,
        body: String,
        data: JSONObject = JSONObject(),
    ): JSONObject = JSONObject(
        api.function(
            "halaqati-notify",
            JSONObject()
                .put("action", "event_student")
                .put("kind", "system")
                .put("student_id", studentId)
                .put("source_key", sourceKey)
                .put("title", title)
                .put("body", body)
                .put("deep_link", "student:$studentId")
                .put("data", data),
        ),
    )

    private val planHealthStore = object : PlanHealthMemo.Store {
        private val prefs get() = context.applicationContext.getSharedPreferences("halaqati_plan_health_memo", Context.MODE_PRIVATE)
        override fun read(owner: String): String? = prefs.getString(owner, null)
        override fun write(owner: String, text: String) { prefs.edit().putString(owner, text).apply() }
    }

    private fun planHealthInputs(snapshot: PlanSnapshot, today: LocalDate): PlanHealthMemo.Inputs {
        val weekday = SmartPlanEngine.weekday(today)
        // RC19 guardian follow-up is intentionally a Hifz-delay signal. Sard can still
        // show its own health in the UI, but it must never create a "two Hifz days"
        // warning after the monthly phase switches on day 23.
        val activePhase = snapshot.phase
        val hifzWindow = activePhase?.phaseType == "hifz" ||
            (activePhase == null && snapshot.plan.type == "hifz" && today.dayOfMonth <= 22)
        val effectiveWeekdays = activePhase?.scheduleWeekdays?.takeIf { it.isNotEmpty() } ?: snapshot.plan.scheduleWeekdays
        val scheduled = hifzWindow && weekday in effectiveWeekdays && weekday != snapshot.plan.catchUpWeekday
        val ratio = if (snapshot.progress.plannedByToday <= .001) 1.0 else snapshot.progress.completed / snapshot.progress.plannedByToday
        return PlanHealthMemo.Inputs(
            scheduled = scheduled, health = snapshot.progress.health, ratio = ratio,
            expected = snapshot.progress.plannedByToday, completed = snapshot.progress.completed, behind = snapshot.progress.behindBy,
        )
    }

    private fun recordPlanHealthSnapshot(snapshot: PlanSnapshot, today: LocalDate, inputs: PlanHealthMemo.Inputs): JSONObject =
        JSONObject(withAuthRetry {
            api.rpc(
                "rc19_record_plan_health",
                JSONObject()
                    .put("p_plan_id", snapshot.plan.id)
                    .put("p_student_id", snapshot.student.id)
                    .put("p_day", today.toString())
                    .put("p_scheduled", inputs.scheduled)
                    .put("p_health", inputs.health)
                    .put("p_ratio", inputs.ratio)
                    .put("p_expected_pages", inputs.expected)
                    .put("p_completed_pages", inputs.completed)
                    .put("p_behind_pages", inputs.behind),
            )
        })

    private fun markPlanHealthNotification(snapshot: PlanSnapshot, today: LocalDate) {
        withAuthRetry {
            api.rpc(
                "rc19_mark_plan_health_notified",
                JSONObject()
                    .put("p_plan_id", snapshot.plan.id)
                    .put("p_student_id", snapshot.student.id)
                    .put("p_day", today.toString()),
            )
        }
    }

    /**
     * Native equivalent of the legacy checkSmartPlanAlerts() loop.
     * Server source_key de-duplication makes the periodic worker safe to run more than once.
     */
    fun runSmartPlanAlerts(now: ZonedDateTime = ZonedDateTime.now(ZoneId.of("Asia/Gaza"))): Int {
        if (!loggedIn() || !online()) return 0
        val owner = sessionAccountId() ?: return 0
        if (!verifyOperationalSync(owner)) return 0
        val profile = _observedProfile.value ?: return 0
        if (profile.id != owner || profile.role !in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)) return 0

        val today = now.toLocalDate()
        var delivered = 0
        val todaySnapshots = planSnapshots(today).filter { it.evidenceState != PlanEvidenceState.LocalContinuation }
        // RC51: stop at the first authentication / rate-limit failure instead of firing one doomed request per student.
        var authStopped = false
        todaySnapshots.forEach { snapshot ->
            if (authStopped) return@forEach
            val progress = snapshot.progress
            // The same plan/student/day with the same numbers was already recorded cleanly on this device: skip the request.
            val inputs = planHealthInputs(snapshot, today)
            val memoOwner = currentUserId()
            val signature = PlanHealthMemo.signature(today.toString(), inputs)
            if (memoOwner != null && PlanHealthMemo.unchanged(planHealthStore, memoOwner, today.toString(), snapshot.plan.id, snapshot.student.id, signature)) return@forEach
            val remember = { if (memoOwner != null) PlanHealthMemo.remember(planHealthStore, memoOwner, today.toString(), snapshot.plan.id, snapshot.student.id, signature) }
            runCatching { recordPlanHealthSnapshot(snapshot, today, inputs) }.onFailure { failure ->
                if (failure is SupabaseException && (failure.status == 401 || failure.status == 403 || failure.status == 429)) authStopped = true
            }.onSuccess { healthState ->
                // A live session is not a final health day. A later close or retry can
                // change alert eligibility without changing the counters/signature.
                if (!healthState.optBoolean("should_notify", false) &&
                    !healthState.optBoolean("retry_when_session_closed", false)) remember()
                if (healthState.optBoolean("should_notify", false)) {
                    runCatching {
                        val lagPercent = healthState.optDouble("lag_percent", 0.0)
                        sendStudentEvent(
                            studentId = snapshot.student.id,
                            sourceKey = "smart-plan-health:${snapshot.plan.id}:${snapshot.student.id}:${healthState.optString("episode_key", today.toString())}",
                            title = "يحتاج متابعة · ${snapshot.student.fullName}",
                            body = "استمر التأخر عن الخطة ليومي حفظ متتاليين. المنجز ${SmartPlanEngine.round(progress.completed)} ص، والمطلوب حتى اليوم ${SmartPlanEngine.round(progress.plannedByToday)} ص، والتأخر ${SmartPlanEngine.round(progress.behindBy)} ص${if (lagPercent > 0.0) " (${SmartPlanEngine.round(lagPercent, 1)}%)" else ""}.",
                            data = JSONObject()
                                .put("smart_plan_id", snapshot.plan.id)
                                .put("health", progress.health)
                                .put("red_streak", healthState.optInt("red_streak", 0))
                                .put("behind_pages", progress.behindBy),
                        )
                        markPlanHealthNotification(snapshot, today)
                    }.onSuccess { delivered++; remember() }
                }
            }
        }

        // RC11 phase notifications. All source keys are deterministic; the server's
        // source_key de-duplication makes this safe across worker reruns and sync retries.
        val phaseRows = planPhases()
        val phaseById = phaseRows.associateBy { it.id }
        planPhaseStates().forEach { state ->
            val phase = phaseById[state.phaseId] ?: return@forEach
            val planId = phase.planId
            when {
                phase.phaseType == "hifz" && state.status == "completed" -> runCatching {
                    val completed = state.frozenCompletedPages ?: 0.0
                    val target = state.frozenTargetPages
                    val percent = state.completionPercent ?: target?.takeIf { it > .001 }?.let { SmartPlanEngine.round(completed / it * 100.0, 1) }
                    sendStudentEvent(
                        studentId = state.studentId,
                        sourceKey = "smart-plan-phase-completed:$planId:${phase.id}:${state.studentId}",
                        title = "تم إنهاء مرحلة الحفظ",
                        body = buildString {
                            append("أُغلقت مرحلة الحفظ بإنجاز ${SmartPlanEngine.round(completed)} صفحة")
                            target?.let { append(" من ${SmartPlanEngine.round(it)}") }
                            percent?.let { append(" بنسبة ${SmartPlanEngine.round(it, 1)}%") }
                            append(".")
                        },
                        data = JSONObject().put("smart_plan_id", planId).put("phase_id", phase.id).put("phase_type", "hifz"),
                    )
                }.onSuccess { delivered++ }

                phase.phaseType == "sard" && state.status == "active" &&
                    !today.isBefore(runCatching { LocalDate.parse(state.startDateOverride ?: phase.startDate) }.getOrDefault(today.plusDays(1))) -> runCatching {
                    val effectiveTarget = state.targetPagesOverride ?: phase.targetPages
                    val goalText = when (phase.goalMode) {
                        "juz" -> "الهدف: ${phase.targetUnits ?: ((effectiveTarget ?: 0.0) / 20.0)} جزء."
                        "open" -> "الهدف: سرد مفتوح خلال الفترة."
                        else -> effectiveTarget?.let { "الهدف: ${SmartPlanEngine.round(it)} صفحة." } ?: ""
                    }
                    sendStudentEvent(
                        studentId = state.studentId,
                        sourceKey = "smart-plan-phase-started:$planId:${phase.id}:${state.studentId}",
                        title = "بدأت مرحلة السرد",
                        body = "مرحلة السرد من ${phase.startDate} إلى ${phase.endDate}. $goalText",
                        data = JSONObject().put("smart_plan_id", planId).put("phase_id", phase.id).put("phase_type", "sard"),
                    )
                }.onSuccess { delivered++ }

                phase.phaseType == "sard" && state.status == "completed" -> runCatching {
                    val percent = state.completionPercent
                    sendStudentEvent(
                        studentId = state.studentId,
                        sourceKey = "smart-plan-phase-completed:$planId:${phase.id}:${state.studentId}",
                        title = "اكتملت مرحلة السرد",
                        body = if (percent != null) "أُغلقت مرحلة السرد بنسبة ${SmartPlanEngine.round(percent, 1)}%." else "أُغلقت مرحلة السرد بنجاح.",
                        data = JSONObject().put("smart_plan_id", planId).put("phase_id", phase.id).put("phase_type", "sard"),
                    )
                }.onSuccess { delivered++ }
            }
        }
        todaySnapshots.forEach { snapshot ->
            val phase = snapshot.phase ?: return@forEach
            val last = snapshot.lastRecitation ?: return@forEach
            if (phase.phaseType != "sard" || last.date != today) return@forEach
            runCatching {
                val total = snapshot.phaseProgress?.completedPages ?: snapshot.progress.completed
                sendStudentEvent(
                    studentId = snapshot.student.id,
                    sourceKey = "smart-plan-sard-daily:${phase.id}:${last.id}",
                    title = "إنجاز السرد اليوم · ${snapshot.student.fullName}",
                    body = "سرد اليوم ${SmartPlanEngine.round(last.pagesCount)} صفحة. إجمالي المرحلة ${SmartPlanEngine.round(total)} صفحة.",
                    data = JSONObject().put("smart_plan_id", snapshot.plan.id).put("phase_id", phase.id).put("recitation_id", last.id),
                )
            }.onSuccess { delivered++ }
        }

        if (now.hour >= 17) {
            val tomorrow = today.plusDays(1)
            planSnapshots(tomorrow)
                .groupBy { it.student.id }
                .values
                .forEach { candidates ->
                    val student = candidates.firstOrNull()?.student ?: return@forEach
                    val preferred = SmartPlanAlertRules.preferredPlanType(student.track)
                    val next = candidates.firstOrNull { it.plan.type == preferred } ?: candidates.firstOrNull() ?: return@forEach
                    // RC27.50: tomorrow's duty must come from the same anchor-based activity the session card shows
                    // (continues from the student's last recitation). The engine's raw page-order assignment is NOT
                    // used: once the month target is reached it points at an old page (e.g. surah already memorised).
                    val dutyKey = if (preferred == "tathbit") "tathbit" else "hifz"
                    val dutyActivity = next.activities.firstOrNull { it.key == dutyKey }
                    val assignment = dutyActivity?.assignment ?: dutyActivity?.extraAssignment ?: return@forEach
                    if (!SmartPlanAlertRules.shouldSendHomePrep(now.hour, next.plan.homePrepPush, assignment.startPage)) {
                        return@forEach
                    }
                    val exact = assignment.exactRange ?: assignment.lineKeys.takeIf { it.isNotEmpty() }
                        ?.let { keys -> runCatching { QuranCore.engine().endpointsForLineKeys(keys) }.getOrNull() }
                    runCatching {
                        sendStudentEvent(
                            studentId = student.id,
                            sourceKey = "smart-plan-prep:${next.plan.id}:${student.id}:$tomorrow",
                            title = "تحضير الغد · ${student.fullName}",
                            body = "مطلوب غداً ${SmartPlanAlertRules.assignmentLabel(assignment.kind, assignment.startPage, assignment.endPage, exact?.first, exact?.second)}.",
                            data = JSONObject()
                                .put("smart_plan_id", next.plan.id)
                                .put("plan_date", tomorrow.toString())
                                .put("start_page", assignment.startPage)
                                .put("end_page", assignment.endPage),
                        )
                    }.onSuccess { delivered++ }
                }
        }
        return delivered
    }

    private fun profileFromJson(json: JSONObject, session: UserSession): Profile = Profile(
        id = json.optString("id").ifBlank { session.userId },
        fullName = json.optString("full_name").ifBlank { session.email },
        role = UserRole.from(json.optString("role")),
        approvalStatus = json.optString("approval_status", "pending"),
        email = json.optString("email", session.email),
        active = json.optBoolean("active", true),
        requestedRole = UserRole.from(json.optString("requested_role")),
        rejectionReason = json.optString("rejection_reason"),
        onboarded = json.optBoolean("onboarded", true),
        frozen = json.optBoolean("frozen", false),
        avatarPath = json.optString("avatar_path").takeIf { it != "null" }.orEmpty(),
    )

    /** RC27.42: reads the own profile; before the approval-hierarchy SQL is applied the `onboarded` column does not exist. */
    private fun selectOwnProfileRow(userId: String): JSONObject? {
        val base = "id,full_name,role,requested_role,approval_status,active,email,rejection_reason"
        return try {
            api.select("profiles", "select=$base,onboarded,frozen,avatar_path&id=eq.$userId&limit=1").optJSONObject(0)
        } catch (e: SupabaseException) {
            if (e.status != 400) throw e
            // RC53 columns missing (SQL not applied yet): fall back to the RC27.42 shape, then to the bare shape.
            try {
                api.select("profiles", "select=$base,onboarded&id=eq.$userId&limit=1").optJSONObject(0)
            } catch (e2: SupabaseException) {
                if (e2.status == 400) api.select("profiles", "select=$base&id=eq.$userId&limit=1").optJSONObject(0) else throw e2
            }
        }
    }

    // ---- RC27.42: multi-level account approval (see migration/20261020_v2642_rc27_42_approval_hierarchy.sql) ----

    private fun rpcObject(name: String, args: JSONObject): JSONObject {
        val allowRestricted = name == "rc_complete_signup" ||
            (!signingOut && AccountAccessPolicy.allowsPendingGuardianLinkRpc(name, sessionAccountId(), _observedProfile.value))
        val raw = withAuthRetry(allowRestricted = allowRestricted) { api.rpc(name, args) }
        return runCatching { JSONObject(raw) }.getOrElse { JSONObject().put("ok", false).put("error", "رد غير متوقع من الخادم") }
    }

    private fun friendlyRpcError(e: Exception): String {
        val raw = e.message.orEmpty()
        return when {
            raw.contains("Could not find the function", true) || raw.contains("PGRST202", true) ->
                "لم يُطبَّق تحديث قاعدة البيانات الخاص بالاعتماد بعد. تواصل مع مسؤول النظام."
            else -> raw.ifBlank { "تعذر تنفيذ العملية" }
        }
    }

    /** Returns null on success, otherwise a message for the user. */
    fun completeSignup(name: String, phone: String, role: String, nationalId: String, birthDate: String): String? {
        require(online()) { "إكمال الحساب يحتاج اتصالًا بالإنترنت" }
        val needsStudentId = role == "guardian" || role == "student"
        val cleanBirth = birthDate.trim().takeIf { it.isNotBlank() }
        return try {
            val res = rpcObject(
                "rc_complete_signup",
                JSONObject().put("p_name", name).put("p_phone", phone).put("p_role", role)
                    .put("p_national_id", if (needsStudentId) nationalId else JSONObject.NULL)
                    .put("p_birth_date", if (needsStudentId && cleanBirth != null) cleanBirth else JSONObject.NULL),
            )
            if (res.optBoolean("ok", false)) null else res.optString("error").ifBlank { "تعذر إكمال الحساب" }
        } catch (e: SupabaseException) { friendlyRpcError(e) }
    }

    /** A pending or approved guardian links instantly by student national ID (max 3 failed attempts/hour). */
    fun requestGuardianLink(nationalId: String, birthDate: String = ""): String? {
        require(online()) { "الربط يحتاج اتصالًا بالإنترنت" }
        val owner = sessionAccountId() ?: error("الجلسة غير صالحة")
        val args = JSONObject().put("p_national_id", nationalId)
        birthDate.trim().takeIf { it.isNotBlank() }?.let { args.put("p_birth_date", it) }
        return try {
            val res = api.withExpectedAccount(owner) {
                check(!signingOut && isCurrentSession(owner)) { "تغير حساب المستخدم" }
                rpcObject("rc_request_guardian_link", args)
            }
            if (res.optBoolean("ok", false)) null else res.optString("error").ifBlank { "تعذر ربط الطالب" }
        } catch (e: SupabaseException) { friendlyRpcError(e) }
    }

    /** A pending or approved student links instantly by national ID (max 3 failed attempts/hour). */
    fun requestStudentLink(nationalId: String): String? {
        require(online()) { "الربط يحتاج اتصالًا بالإنترنت" }
        val owner = sessionAccountId() ?: error("الجلسة غير صالحة")
        return try {
            val res = api.withExpectedAccount(owner) {
                check(!signingOut && isCurrentSession(owner)) { "تغير حساب المستخدم" }
                rpcObject("rc_request_student_link", JSONObject().put("p_national_id", nationalId))
            }
            if (res.optBoolean("ok", false)) null else res.optString("error").ifBlank { "تعذر ربط الحساب" }
        } catch (e: SupabaseException) { friendlyRpcError(e) }
    }

    /** What a waiting account sees: a short Arabic status line, or null when the server has no such function yet. */
    fun mySignupStatusText(): String? = runCatching {
        val raw = withAuthRetry(allowRestricted = true) { api.rpc("rc_my_signup_status", JSONObject()) }
        JSONObject(raw).optString("text").takeIf { it.isNotBlank() }
    }.getOrNull()

    fun pendingApprovalRequests(): List<ApprovalRequest> {
        val raw = withAuthRetry { api.rpc("rc_pending_requests", JSONObject()) }
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { o ->
            ApprovalRequest(
                kind = o.optString("kind"),
                id = o.optString("id"),
                name = o.optString("name"),
                email = o.optString("email").takeUnless { it == "null" }.orEmpty(),
                phone = o.optString("phone").takeUnless { it == "null" }.orEmpty(),
                role = o.optString("role"),
                student = o.optString("student").takeUnless { it == "null" }.orEmpty(),
                halaqa = o.optString("halaqa").takeUnless { it == "null" }.orEmpty(),
                stage = o.optString("stage"),
                teacherName = o.optString("teacher_name").takeUnless { it == "null" }.orEmpty(),
                createdAt = o.optString("created_at"),
            )
        }
    }

    /** Returns null on success, otherwise a message. */
    fun reviewApprovalRequest(kind: String, id: String, approve: Boolean, reason: String = ""): String? {
        require(online()) { "المراجعة تحتاج اتصالًا مباشرًا بالخادم" }
        return try {
            val res = rpcObject(
                "rc_review_request",
                JSONObject().put("p_kind", kind).put("p_id", id).put("p_action", if (approve) "approve" else "reject")
                    .put("p_reason", reason.trim().ifBlank { JSONObject.NULL }),
            )
            if (res.optBoolean("ok", false)) { invalidateAccountsCache(); pushApprovalEvents(); null } else res.optString("error").ifBlank { "تعذر تنفيذ العملية" }
        } catch (e: SupabaseException) { friendlyRpcError(e) }
    }

    /** RC27.46: best effort. Asks the notify function to push the approval notifications just created; never blocks the review. */
    private fun pushApprovalEvents() {
        runCatching { api.function("halaqati-notify", JSONObject().put("action", "push_approval_events")) }
    }

    private fun invalidateAccountsCache() { currentUserId()?.let { cache.invalidate(it, CACHE_ACCOUNTS) } }

    fun cachedProfile(): Profile? = synchronized(profileAccessLock) {
        val session = store.load() ?: return@synchronized null
        val cached = cache.get(session.userId, CACHE_PROFILE, maxAge = null)
            ?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@synchronized null
        val profile = profileFromJson(cached, session)
        val known = _observedProfile.value?.takeIf { it.id == session.userId }
        if (known != null && !AccountAccessPolicy.allowsOperational(known) &&
            AccountAccessPolicy.allowsOperational(profile)) return@synchronized known
        if (isCurrentSession(session.userId)) {
            if (known == null || known.role != profile.role || AccountAccessPolicy.allowsOperational(known) != AccountAccessPolicy.allowsOperational(profile)) {
                mobileDeltaCoordinator.invalidateGeneration()
            }
            _observedProfile.value = profile
        }
        profile
    }

    fun profile(): Profile {
        data class ProfileReadState(val session: UserSession, val cached: JSONObject?, val online: Boolean, val rev: Long)
        val state = synchronized(profileAccessLock) {
            val s = store.load() ?: error("not signed in")
            val c = cache.get(s.userId, CACHE_PROFILE, maxAge = null)
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ProfileReadState(s, c, online(), profileStateRev.get())
        }
        if (!state.online && state.cached != null) return cachedProfile() ?: error("Cached profile unavailable")

        val json = runCatching {
            selectOwnProfileRow(state.session.userId)
        }.getOrElse { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            if (state.cached != null) return cachedProfile() ?: throw error
            throw error
        } ?: if (state.cached != null) return cachedProfile() ?: error("Cached profile unavailable") else JSONObject()
            .put("id", state.session.userId)
            .put("full_name", state.session.email)
            .put("role", "guardian")
            .put("requested_role", "guardian")
            .put("approval_status", "pending")
            .put("active", true)

        return synchronized(profileAccessLock) {
            if (profileStateRev.get() != state.rev) {
                val latest = _observedProfile.value?.takeIf { it.id == state.session.userId }
                if (latest != null) return@synchronized latest
            }
            rememberProfile(state.session, json)
        }
    }

    fun profileWithRefresh(): Profile = try {
        profile()
    } catch (e: SupabaseException) {
        if (e.status != 401) throw e
        api.refresh() ?: throw e
        profile()
    }

    /**
     * RC14 approval refresh: when a pending user explicitly asks for the latest approval state,
     * never hide a network/RLS failure behind the old cached `pending` row.  This fixes the case
     * where an administrator approved a guardian but the client kept showing "بانتظار الاعتماد"
     * until an unrelated profile edit invalidated the cache.
     */
    fun profileStrictRefresh(): Profile {
        val session = synchronized(profileAccessLock) {
            store.load() ?: error("not signed in")
        }
        require(online()) { "تحديث حالة الاعتماد يحتاج اتصالًا بالخادم" }
        val json = withAuthRetry(allowRestricted = true) { selectOwnProfileRow(session.userId) }
            ?: error("لم يعثر الخادم على ملف الحساب")
        require(listOf("frozen", "active", "approval_status").all { json.has(it) && !json.isNull(it) }) {
            "تعذر التحقق من صلاحية الحساب"
        }
        return synchronized(profileAccessLock) {
            rememberProfile(session, json)
        }
    }

    private val readCacheFreshness: Duration = Duration.ofMinutes(5)

    private fun pendingStudentStatuses(owner: String): Map<String, String> =
        offlineDb.outbox().snapshotByDedupePrefix(owner, StudentLifecycleRules.PREFIX)
            .filter { it.state == OutboxState.PENDING && it.path == StudentLifecycleRules.PATH }
            .mapNotNull { item -> item.entityId?.let { id ->
                item.body?.let { runCatching { JSONObject(it).getString("p_status") }.getOrNull() }?.let { id to it }
            } }.toMap()

    private fun projectStudentStatuses(owner: String, rows: List<Student>): List<Student> {
        val pending = pendingStudentStatuses(owner)
        return if (pending.isEmpty()) rows else rows.map { student ->
            student.copy(status = StudentLifecycleRules.projectStatus(student.status, pending[student.id]))
        }
    }

    fun studentStatusRequestState(studentId: String): String? = currentUserId()?.let { owner ->
        offlineDb.outbox().byDedupe(owner, StudentLifecycleRules.PREFIX + studentId)?.state
    }

    fun students(forceRefresh: Boolean = false): List<Student> {
        val owner = currentUserId() ?: return emptyList()
        if (forceRefresh && online()) return refreshStudents()
        val epoch = _localMutationEpoch.value
        val local = localStudentsCached(owner)
        if (local.isNotEmpty()) {
            if (online()) { scheduleSync(); scheduleMobileCoreRefresh(); scheduleStudentPhotoBackfill() }
            return local
        }
        cachedStudents(owner, null)?.let { cached ->
            cached.forEach { student -> upsertStudentLocal(owner, studentToJson(student), dirty = false) }
            if (!online()) {
                val projected = projectStudentStatuses(owner, cached)
                if (_localMutationEpoch.value == epoch && currentUserId() == owner) {
                    studentsMemo = StudentsMemo(owner, epoch, projected)
                }
                return projected
            }
        }
        return if (online()) refreshStudents() else emptyList()
    }

    /**
     * RC18 authoritative guardian child list. Guardian screens must never derive children from
     * the broad students() master-data endpoint. The server RPC checks student_guardians against
     * auth.uid(); the cache is owner-scoped and is the only offline fallback.
     */
    fun guardianChildren(forceRefresh: Boolean = false, requireFresh: Boolean = false): List<Student> {
        require(!requireFresh || forceRefresh)
        val owner = currentUserId() ?: return emptyList()
        val cached = cache.get(owner, CACHE_GUARDIAN_CHILDREN, null)
            ?.let { runCatching { studentsFromJson(it) }.getOrNull() }
        if (!forceRefresh && cached != null) {
            if (online()) scheduleSync()
            return cached
        }
        if (!online()) {
            check(!requireFresh) { "تحديث قائمة الأبناء يحتاج اتصالًا بالإنترنت" }
            return cached.orEmpty()
        }
        val fresh = runCatching {
            val arr = runCatching {
                JSONArray(withAuthRetry { api.rpc("guardian_children", JSONObject()) })
            }.getOrElse { error ->
                if (requireFresh || error !is SupabaseException || !missingProjection(error)) throw error
                // Upgrade-safe fallback before the RC18 migration is applied: query only rows
                // explicitly linked to auth.uid(), never the broad students endpoint.
                val links = withAuthRetry {
                    api.select("student_guardians", "select=student_id&guardian_id=eq.$owner&limit=100")
                }
                val ids = (0 until links.length()).mapNotNull { links.optJSONObject(it)?.optString("student_id") }
                    .filter(String::isNotBlank).distinct()
                if (ids.isEmpty()) JSONArray() else withAuthRetry {
                    api.select("students", "select=*&id=in.(${ids.joinToString(",")})&status=eq.active&order=full_name.asc&limit=100")
                }
            }
            val freshChildren = studentsFromJson(arr.toString())
            check(currentUserId() == owner)
            val allowedIds = freshChildren.filter { it.status == "active" }.map { it.id }.toSet()
            cached.orEmpty().filter { it.id !in allowedIds }.forEach { purgeGuardianChildCaches(owner, it.id) }
            cache.put(owner, CACHE_GUARDIAN_CHILDREN, arr.toString())
            freshChildren
        }.getOrElse { error ->
            if (AccountAccessPolicy.guardianReadAccessDenied(error) && currentUserId() == owner) {
                cached.orEmpty().forEach { purgeGuardianChildCaches(owner, it.id) }
                cache.invalidate(owner, CACHE_GUARDIAN_CHILDREN)
            }
            if (requireFresh || !AccountAccessPolicy.temporaryGuardianReadFailure(error) || currentUserId() != owner) throw error
            cached.orEmpty()
        }
        return fresh.filter { it.status == "active" }.sortedBy { it.fullName }
    }

    private fun guardianOwnsCachedChild(studentId: String): Boolean =
        studentId.isNotBlank() && guardianChildren(forceRefresh = false).any { it.id == studentId }

    private fun purgeGuardianChildCaches(owner: String, studentId: String) {
        listOf(
            "mushaf:followup:$studentId:",
            "$CACHE_GUARDIAN_DASHBOARD_PREFIX$studentId:",
            "$CACHE_GUARDIAN_OVERVIEW_PREFIX$studentId",
            "$CACHE_GUARDIAN_COMPETITION_PREFIX$studentId:",
            "guardian:activities:$studentId",
            "guardian-photo:$studentId",
            "guardian:plan-history:$studentId",
            "guardian:badges:$studentId:",
        ).forEach { cache.invalidate(owner, it) }
    }

    /** On a connected request failure, only a temporary failure plus a fresh approved link may use old bytes. */
    private fun requireFreshGuardianFallback(owner: String?, studentId: String, error: Throwable) {
        if (owner != null && currentUserId() == owner && AccountAccessPolicy.guardianReadAccessDenied(error)) {
            purgeGuardianChildCaches(owner, studentId)
            cache.invalidate(owner, CACHE_GUARDIAN_CHILDREN)
        }
        if (!AccountAccessPolicy.temporaryGuardianReadFailure(error) || owner == null || currentUserId() != owner) {
            throw error
        }
        require(guardianChildren(forceRefresh = true, requireFresh = true).any { it.id == studentId }) {
            "الطالب غير مرتبط بهذا الحساب"
        }
        check(currentUserId() == owner)
    }

    /** Old cached versions of the competition endpoint included peers, so never display those rows. */
    private fun ownGuardianCompetitionRows(studentId: String, rows: JSONArray): JSONArray = JSONArray().apply {
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            if (row.optString("student_id") == studentId && row.optBoolean("is_my_child")) put(row)
        }
    }

    /** Lightweight category metadata used by RC13 certificate grouping/filtering. */
    fun studentCategories(forceRefresh: Boolean = false): JSONArray =
        table(
            "student_categories",
            "select=id,halaqa_id,name,active&active=eq.true&order=name.asc&limit=500",
            forceRefresh = forceRefresh,
        )

    /** RC21: a student keeps one primary halaqa and may participate in additional courses/programs. */
    fun studentHalaqaMemberships(
        studentId: String? = null,
        halaqaId: String? = null,
        forceRefresh: Boolean = false,
    ): JSONArray {
        val filters = buildList {
            studentId?.takeIf { it.isNotBlank() }?.let { add("student_id=eq.$it") }
            halaqaId?.takeIf { it.isNotBlank() }?.let { add("halaqa_id=eq.$it") }
        }
        val query = buildString {
            append("select=*&order=created_at.asc&limit=2000")
            filters.forEach { append('&').append(it) }
        }
        return table("student_halaqa_memberships", query, forceRefresh = forceRefresh)
    }

    fun activeSecondaryHalaqaIds(studentId: String, forceRefresh: Boolean = false): Set<String> {
        val rows = studentHalaqaMemberships(studentId = studentId, forceRefresh = forceRefresh)
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
            .filter { it.optString("status", "active") == "active" }
            .mapNotNull { it.optString("halaqa_id").takeIf(String::isNotBlank) }
            .toSet()
    }

    fun studentsForHalaqa(halaqaId: String, forceRefresh: Boolean = false, includeInactive: Boolean = false): List<Student> {
        if (halaqaId.isBlank()) return emptyList()
        val base = students(forceRefresh = forceRefresh)
        val memberships = studentHalaqaMemberships(halaqaId = halaqaId, forceRefresh = forceRefresh)
        val memberIds = (0 until memberships.length()).mapNotNull { memberships.optJSONObject(it) }
            .filter { it.optString("status", "active") == "active" }
            .mapNotNull { it.optString("student_id").takeIf(String::isNotBlank) }
            .toSet()
        val primary = base.filter { it.halaqaId == halaqaId }
        val fromBase = base.filter { it.id in memberIds }
        val missingIds = memberIds - base.mapTo(hashSetOf()) { it.id }
        val fetched = if (missingIds.isNotEmpty() && online()) {
            val arr = runCatching {
                withAuthRetry {
                    api.select(
                        "students",
                        "select=*&id=in.(${missingIds.joinToString(",")})" +
                             (if (includeInactive) "" else "&status=eq.active") + "&order=full_name.asc&limit=1000",
                    )
                }
            }.getOrDefault(JSONArray())
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(Student::from) }
        } else emptyList()
        return (primary + fromBase + fetched).distinctBy { it.id }
            .filter { includeInactive || it.status == "active" }.sortedBy { it.fullName }
    }

    fun setStudentHalaqaMembership(studentId: String, halaqaId: String, active: Boolean) {
        require(studentId.isNotBlank() && halaqaId.isNotBlank())
        val now = java.time.Instant.now().toString()
        val today = LocalDate.now().toString()
        if (active) {
            val payload = JSONObject()
                .put("student_id", studentId)
                .put("halaqa_id", halaqaId)
                .put("membership_type", "participant")
                .put("status", "active")
                .put("joined_at", today)
                .put("ended_at", JSONObject.NULL)
                .put("updated_at", now)
            if (online()) writeConfirmed("student_halaqa_memberships", payload, onConflict = "student_id,halaqa_id")
            else write("student_halaqa_memberships", payload, onConflict = "student_id,halaqa_id", dedupe = "student-membership:$studentId:$halaqaId")
        } else {
            val patch = JSONObject().put("status", "withdrawn").put("ended_at", today).put("updated_at", now)
            val filter = "student_id=eq.$studentId&halaqa_id=eq.$halaqaId"
            if (online()) patchConfirmed("student_halaqa_memberships", filter, patch)
            else patch("student_halaqa_memberships", filter, patch, dedupe = "student-membership-end:$studentId:$halaqaId")
        }
        invalidateTableCache("student_halaqa_memberships")
    }


    /** New online enrollment is acknowledged as one transaction, not a chain of optimistic writes. */
    fun registerStudentConfirmed(payload: JSONObject, additionalProgramIds: Set<String>) {
        requireConfirmedMutationConnection()
        val owner = currentUserId() ?: error("الجلسة غير صالحة")
        val studentId = payload.optString("id")
        val scopeId = payload.optString("halaqa_id")
        require(studentId.isNotBlank() && scopeId.isNotBlank())
        val args = JSONObject().put("p_student_id", studentId).put("p_halaqa_id", scopeId)
            .put("p_student", StudentSchemaContract.sanitize(payload))
            .put("p_program_ids", JSONArray(additionalProgramIds.toList()))
        val result = rpcObject("rc_enroll_student_v12", args)
        check(result.optBoolean("ok")) { result.optString("error").ifBlank { "تعذر تسجيل الطالب" } }
        val row = result.optJSONObject("student") ?: error("لم يؤكد الخادم حفظ الطالب")
        check(row.optString("id") == studentId) { "استجابة التسجيل غير متطابقة" }
        upsertStudentLocal(owner, row, dirty = false)
        cache.put(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
        invalidateTableCache("students")
        invalidateTableCache("student_halaqa_memberships")
    }

    /** Existing record enrollment never overwrites personal data or other memberships. */
    fun enrollExistingStudent(studentId: String, halaqaId: String) {
        require(studentId.isNotBlank() && halaqaId.isNotBlank())
        val args = JSONObject().put("p_student_id", studentId).put("p_halaqa_id", halaqaId)
        if (online()) {
            val result = rpcObject("rc_enroll_student_v12", args)
            check(result.optBoolean("ok")) { result.optString("error").ifBlank { "تعذر التسجيل في البرنامج" } }
            invalidateTableCache("student_halaqa_memberships")
        } else {
            queued("POST", "/rest/v1/rpc/rc_enroll_student_v12", args, "enroll-existing:$studentId:$halaqaId")
        }
    }

    fun saveStudentSecondaryMemberships(
        studentId: String,
        addedHalaqaIds: Set<String>,
        removedHalaqaIds: Set<String>,
        confirmed: Boolean = true,
    ) {
        require(studentId.isNotBlank())
        if (addedHalaqaIds.isEmpty() && removedHalaqaIds.isEmpty()) return
        val existing = studentHalaqaMemberships(studentId = studentId, forceRefresh = online())
        val byHalaqa = (0 until existing.length()).mapNotNull { existing.optJSONObject(it) }
            .associateBy { it.optString("halaqa_id") }
        val today = LocalDate.now().toString()
        addedHalaqaIds.filter(String::isNotBlank).forEach { hid ->
            if (byHalaqa[hid]?.optString("status") == "active") return@forEach
            val payload = JSONObject()
                .put("student_id", studentId)
                .put("halaqa_id", hid)
                .put("membership_type", "participant")
                .put("status", "active")
                .put("joined_at", byHalaqa[hid]?.optString("joined_at")?.takeIf { it.isNotBlank() } ?: today)
                .put("ended_at", JSONObject.NULL)
                .put("updated_at", java.time.Instant.now().toString())
            if (confirmed && online()) writeConfirmed("student_halaqa_memberships", payload, onConflict = "student_id,halaqa_id")
            else write("student_halaqa_memberships", payload, onConflict = "student_id,halaqa_id", dedupe = "student-membership:$studentId:$hid")
        }
        removedHalaqaIds.filter(String::isNotBlank).forEach { hid ->
            if (byHalaqa[hid]?.optString("status") != "active") return@forEach
            val patch = JSONObject()
                .put("status", "withdrawn")
                .put("ended_at", today)
                .put("updated_at", java.time.Instant.now().toString())
            val filter = "student_id=eq.$studentId&halaqa_id=eq.$hid"
            if (confirmed && online()) patchConfirmed("student_halaqa_memberships", filter, patch)
            else patch("student_halaqa_memberships", filter, patch, dedupe = "student-membership-end:$studentId:$hid")
        }
        invalidateTableCache("student_halaqa_memberships")
    }


    fun cachedStudents(ownerId: String, maxAge: Duration? = null): List<Student>? =
        cache.get(ownerId, CACHE_STUDENTS, maxAge)?.let(::studentsFromJson)

    /**
     * PostgREST caps one response at 1000 rows, so a single `limit=1000` silently drops students beyond that. Pages of 500 are
     * read until a short page comes back. shortcut: stops at 40 pages (20,000 rows), raise it if a program ever grows past that.
     */
    private fun selectAllPages(name: String, query: String): JSONArray {
        val out = JSONArray()
        var offset = 0
        repeat(40) {
            val page = api.select(name, "$query&limit=500&offset=$offset")
            for (i in 0 until page.length()) out.put(page.get(i))
            if (page.length() < 500) return out
            offset += 500
        }
        // A capped result is not an authoritative snapshot: never evict missing clean students.
        error("تعذر تأكيد اكتمال قائمة الطلاب")
    }

    @Volatile private var mobileDeltaMissingAt = 0L
    @Volatile private var mobileDeltaV2MissingAt = 0L
    @Volatile private var mobileBatchMissingAt = 0L
    private val mobileDeltaCoordinator = MobileDeltaSyncCoordinator()
    private val mobileDeltaLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    // The installed B2 contract is restricted to operational admin/supervisor/teacher accounts.
    private fun v3Eligible(owner: String?) = owner != null && _observedProfile.value?.let {
        it.id == owner && AccountAccessPolicy.allowsOperational(it) &&
            it.role in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)
    } == true

    private fun mobileDeltaAvailable() = RpcAvailability.shouldTry(mobileDeltaMissingAt, System.currentTimeMillis()) ||
        RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis()) ||
        (v3Eligible(currentUserId()) && mobileDeltaCoordinator.shouldTryV3(System.currentTimeMillis()))

    private inline fun <T> withDeltaCommit(owner: String, generation: Long, action: () -> T): T = synchronized(profileAccessLock) {
        if (currentUserId() != owner || !mobileDeltaCoordinator.isCurrentGeneration(generation))
            throw kotlinx.coroutines.CancellationException("Sync account or scope changed")
        action()
    }

    private data class DeltaRead(val owner: String, val dataset: String,
        val stamp: MobileDeltaSyncCoordinator.ReadStamp, val rows: JSONArray)

    private inline fun <T> publishDeltaRead(read: DeltaRead, action: (JSONArray) -> T): T =
        synchronized(mobileDeltaLocks.getOrPut(read.dataset) { Any() }) {
            withDeltaCommit(read.owner, read.stamp.generation) {
                if (!mobileDeltaCoordinator.isCurrentRead(read.dataset, read.stamp))
                    throw kotlinx.coroutines.CancellationException("Newer dataset already synchronized")
                action(read.rows)
            }
        }

    private fun rawDeltaRows(owner: String, dataset: String) =
        cache.deltaEntries(owner, dataset).map { MobileDeltaJson.row(JSONObject(it.jsonValue)) }

    private fun readDeltaV2(owner: String, dataset: String, from: String?, to: String?, first: JSONObject?): MobileDeltaCursor.Result<JSONObject>? {
        if (first == null && !RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis())) return null
        val start = cache.deltaCursor(owner, dataset, from, to)
        fun collect(cursor: String?, supplied: JSONObject?): MobileDeltaCursor.Result<JSONObject>? {
            var initial = supplied
            return MobileDeltaCursor.collect(cursor, { rawDeltaRows(owner, dataset) }) { token ->
                check(currentUserId() == owner) { "Sync account changed" }
                val response = initial ?: rpcObject(withAuthRetry {
                    api.rpc("rc_mobile_delta_v2", JSONObject().put("p_dataset", dataset)
                        .put("p_cursor", token ?: JSONObject.NULL).put("p_from", from ?: JSONObject.NULL)
                        .put("p_to", to ?: JSONObject.NULL))
                })
                initial = null
                MobileDeltaJson.cursorPage(response)
            }
        }
        return try {
            val result = collect(start, first)
            if (result == null && start != null) collect(null, null) else result
        } catch (e: SupabaseException) {
            if (!RpcAvailability.isMissing(e.status, e.sqlState, e.message)) throw e
            mobileDeltaV2MissingAt = System.currentTimeMillis()
            null
        }
    }

    /** Raw rows are isolated from optimistic projections. A cursor is committed only with its entire verified dataset. */
    private fun mobileDeltaRows(dataset: String, from: String? = null, to: String? = null, v2FirstPage: JSONObject? = null,
        expectedGeneration: Long? = null, fallback: () -> JSONArray): DeltaRead {
        val owner = currentUserId() ?: throw kotlinx.coroutines.CancellationException("No active sync account")
        val generation = expectedGeneration ?: mobileDeltaCoordinator.currentGeneration()
        val lock = mobileDeltaLocks.getOrPut(dataset) { Any() }
        return synchronized(lock) {
            fun finish(rows: JSONArray): DeltaRead = withDeltaCommit(owner, generation) {
                DeltaRead(owner, dataset, mobileDeltaCoordinator.stamp(dataset, generation), rows)
            }
            withDeltaCommit(owner, generation) { Unit }
            if (!mobileDeltaAvailable() && v2FirstPage == null) {
                if (cache.deltaCursorMetadata(owner, dataset, 3) != null)
                    throw kotlinx.coroutines.CancellationException("Verified V3 dataset cannot use an unverified legacy fallback")
                return@synchronized finish(fallback())
            }
            val receipts = if (dataset == "plan_recitations") cache.planAckEntries(owner) else emptyList()
            val v3Decision = if (v2FirstPage == null && v3Eligible(owner)) {
                PerfLog.time("delta v3: $dataset") {
                    mobileDeltaCoordinator.runV3(
                        startV3Cursor = cache.deltaCursor(owner, dataset, from, to, protocol = 3),
                        generation = generation,
                        nowMs = { System.currentTimeMillis() },
                        isOwnerValid = { currentUserId() == owner },
                        base = { rawDeltaRows(owner, dataset) },
                        isMissingRpc = { e -> e is SupabaseException && e.sqlState == "PGRST202" },
                    ) { token ->
                        val response = rpcObject(withAuthRetry {
                            api.rpc("rc_mobile_delta_v3", JSONObject().put("p_dataset", dataset)
                                .put("p_cursor", token ?: JSONObject.NULL).put("p_from", from ?: JSONObject.NULL)
                                .put("p_to", to ?: JSONObject.NULL))
                        })
                        MobileDeltaJson.cursorPage(response, expectedDataset = dataset)
                    }
                }
            } else MobileDeltaSyncCoordinator.Decision.FallbackToV2
            val (v2, deltaProtocol) = when (v3Decision) {
                is MobileDeltaSyncCoordinator.Decision.Commit -> v3Decision.result to v3Decision.protocol
                is MobileDeltaSyncCoordinator.Decision.StaleGeneration -> throw kotlinx.coroutines.CancellationException("Sync account changed")
                is MobileDeltaSyncCoordinator.Decision.NotAuthorizedRevalidate -> {
                    // Revalidate own profile strictly so a newly frozen account transitions to
                    // AuthState.Frozen without wiping local cache or pending Outbox work.
                    if (!verifyOperationalSync(owner)) {
                        throw kotlinx.coroutines.CancellationException("Account access suspended or changed")
                    }
                    throw kotlinx.coroutines.CancellationException("تعذّر التحقق من صلاحية الحساب للمزامنة")
                }
                is MobileDeltaSyncCoordinator.Decision.PreserveCache -> {
                    // B2 never authorizes a cache read on a failed chain. Keep the durable
                    // cache and Outbox unchanged; do not pass old raw rows as a new snapshot.
                    throw PreservedDeltaCacheException("V3 synchronization incomplete: ${v3Decision.reason}")
                }
                is MobileDeltaSyncCoordinator.Decision.FallbackToV2 ->
                    PerfLog.time("delta v2: $dataset") { readDeltaV2(owner, dataset, from, to, v2FirstPage) } to 2
            }
            val merged = if (v2 != null) {
                withDeltaCommit(owner, generation) { Unit }
                val ceiling = when (dataset) {
                    "students" -> 20000
                    "sessions" -> 300
                    "halaqas_summary" -> 200
                    "categories_summary" -> 500
                    "memberships" -> 2000
                    "plans", "phases" -> PLAN_ROWS_CEILING
                    "states" -> 5000
                    "dashboard_recitations" -> 1200
                    else -> PLAN_RECITATION_CEILING
                }
                require(v2.rows.size <= ceiling) { "V2 dataset exceeds verified window" }
                val affectedSessions = if (dataset == "plan_recitations" && (v2.snapshot || v2.deletes.isNotEmpty() || v2.upserts.isNotEmpty())) {
                    if (!v2.snapshot && v2.deletes.isEmpty()) v2.upserts.mapNotNull { it.value.optString("session_id").takeIf(String::isNotBlank) }.toSet()
                    else {
                        val oldById = rawDeltaRows(owner, dataset).associateBy { it.id }
                        val changed = v2.upserts.filter { oldById[it.id]?.version != it.version }
                        val removed = if (v2.snapshot) oldById.keys - v2.rows.map { it.id }.toSet() else v2.deletes
                        (changed.map { it.value } + changed.mapNotNull { oldById[it.id]?.value } +
                            removed.mapNotNull { oldById[it]?.value }).mapNotNull { it.optString("session_id").takeIf(String::isNotBlank) }.toSet()
                    }
                } else emptySet()
                withDeltaCommit(owner, generation) {
                    offlineDb.runInTransaction(Runnable {
                        cache.commitDeltaEntries(owner, dataset, v2.upserts, v2.deletes, v2.cursor, from, to, v2.rows.size, v2.snapshot, deltaProtocol)
                        if (dataset == "plan_recitations" && from != null && to != null) {
                            publishAcknowledgedEvidence(owner, from, to, v2.rows, receipts, v2.snapshot,
                                v2.upserts.map { it.id }.toSet() + v2.deletes)
                        }
                    })
                }
                markSessionRecitationsStale(owner, affectedSessions)
                v2.rows
            } else {
                // A V3 baseline may only downgrade to a complete V2 snapshot, not V1 or raw REST.
                if (cache.deltaCursorMetadata(owner, dataset, 3) != null)
                    throw kotlinx.coroutines.CancellationException("V2 could not establish a verified replacement for V3")
                // A legacy read cannot advance or retain a V2 cursor for the same raw rows.
                withDeltaCommit(owner, generation) { cache.clearDeltaCursor(owner, dataset) }
                if (!RpcAvailability.shouldTry(mobileDeltaMissingAt, System.currentTimeMillis())) return@synchronized finish(fallback())
                val base = rawDeltaRows(owner, dataset)
                val response = try {
                    PerfLog.time("delta network: $dataset") {
                        JSONObject(withAuthRetry {
                            api.rpc("rc_mobile_delta_v1", JSONObject().put("p_dataset", dataset)
                                .put("p_known", MobileDeltaJson.manifest(base))
                                .put("p_from", from ?: JSONObject.NULL).put("p_to", to ?: JSONObject.NULL))
                        })
                    }
                } catch (e: SupabaseException) {
                    if (!RpcAvailability.isMissing(e.status, e.sqlState, e.message)) throw e
                    mobileDeltaMissingAt = System.currentTimeMillis()
                    return@synchronized finish(fallback())
                }
                withDeltaCommit(owner, generation) { Unit }
                val rows = MobileDeltaJson.apply(base, response)
                val changed = MobileDeltaJson.rows(response.getJSONArray("upserts"))
                val deleted = response.getJSONArray("deletes")
                val removed = (0 until deleted.length()).map { deleted.getString(it) }.toSet()
                if (changed.isNotEmpty() || removed.isNotEmpty() || dataset == "plan_recitations") {
                    withDeltaCommit(owner, generation) {
                        offlineDb.runInTransaction(Runnable {
                            cache.commitDeltaEntries(owner, dataset, changed, removed)
                            if (dataset == "plan_recitations" && from != null && to != null) {
                                publishAcknowledgedEvidence(owner, from, to, rows, receipts, false,
                                    changed.map { it.id }.toSet() + removed)
                            }
                        })
                    }
                    if (dataset == "plan_recitations") {
                        val affectedIds = changed.map { it.id }.toSet() + removed
                        markSessionRecitationsStale(owner, (changed + base.filter { it.id in affectedIds })
                            .mapNotNull { it.value.optString("session_id").takeIf(String::isNotBlank) }.toSet())
                    }
                }
                rows
            }
            val sorted = when (dataset) {
                "students" -> merged.sortedBy { it.value.optString("full_name") }
                "halaqas_summary", "categories_summary" -> merged.sortedBy { it.value.optString("name") }
                "memberships" -> merged.sortedBy { it.value.optString("created_at") }
                "sessions" -> merged.sortedByDescending { it.value.optString("session_date") }
                "plans", "states" -> merged.sortedByDescending { it.value.optString("updated_at") }
                "phases" -> merged.sortedWith(compareBy<VersionedRow<JSONObject>> { it.value.optString("plan_id") }.thenBy { it.value.optInt("phase_order") })
                "plan_recitations", "events" -> merged.sortedBy { it.value.optString("created_at") }
                else -> merged.sortedByDescending { it.value.optString("created_at") }
            }
            finish(JSONArray().apply { sorted.forEach { put(it.value) } })
        }
    }

    /**
     * The raw rows, verified range and receipt retirement share the same transaction.
     * A receipt read before the request is never removed by an older/in-flight response.
     */
    private fun publishAcknowledgedEvidence(owner: String, from: String, to: String,
        rows: List<VersionedRow<JSONObject>>, receipts: List<CacheEntryEntity>, snapshot: Boolean, changedIds: Set<String>) {
        check(currentUserId() == owner) { "Sync account changed" }
        val projection = JSONArray().apply { rows.sortedBy { it.value.optString("created_at") }.forEach { put(it.value) } }
        if (cache.storeEvidenceWindow(owner, CACHE_PLAN_RECITATIONS, projection.toString(), CACHE_PLAN_RECITATIONS_RANGE, "$from|$to")) invalidatePlanSnapshotMemory()
        val byId = rows.associateBy { it.id }
        for (entry in receipts) {
            val ack = JSONObject(entry.jsonValue)
            val id = ack.optString("id")
            val date = ack.optString("date")
            if (date.isBlank() || date !in from..to) continue
            // A post-ack snapshot or changed row is authoritative. An unchanged cursor
            // may still predate a successful local write, so do not discard that receipt.
            if (snapshot || id in changedIds || (ack.optBoolean("deleted") && id !in byId)) cache.retirePlanAck(entry)
        }
    }

    fun refreshStudents(): List<Student> = refreshStudents(requireRemote = false)

    private fun refreshStudents(requireRemote: Boolean): List<Student> {
        val owner = currentUserId() ?: if (requireRemote) error("No active sync account") else return emptyList()
        val localFallback = { projectStudentStatuses(owner, offlineDb.students().all(owner).map { Student.from(it.asJson()) }) }
        if (!online()) {
            check(!requireRemote) { "Remote student refresh requires connectivity" }
            return localFallback()
        }
        // RC79: the bulk list no longer carries photo_path (about 15 KB per student). Photos are fetched once, then only for
        // students whose row changed on the server, and are kept in the local database in between.
        val read = runCatching { mobileDeltaRows("students") { withAuthRetry {
            selectAllPages("students", "select=$STUDENT_COLUMNS_NO_PHOTO&order=full_name.asc,id.asc")
        } } }.getOrElse {
            if (requireRemote || it is kotlinx.coroutines.CancellationException) throw it
            return localFallback().ifEmpty { projectStudentStatuses(owner, cachedStudents(owner, null).orEmpty()) }
        }
        // The metadata snapshot and photo state are committed together. Never wait for
        // image payloads on the core/foreground refresh path.
        publishDeltaRead(read) { arr ->
        offlineDb.runInTransaction(Runnable {
            check(currentUserId() == owner) { "Sync account changed" }
            val oldStudents = offlineDb.students().all(owner).associateBy { it.id }
            val dirtyIds = offlineDb.students().dirty(owner).mapTo(hashSetOf()) { it.id }
            val previous = photoStates(owner)
            val next = JSONObject()
            val fresh = ArrayList<StudentLocalEntity>(arr.length())
            for (index in 0 until arr.length()) {
                val row = JSONObject(arr.getJSONObject(index).toString())
                val id = row.optString("id")
                if (id.isBlank()) continue
                if (id in dirtyIds) {
                    previous.optJSONObject(id)?.let { next.put(id, it) }
                    continue
                }
                val hashMode = row.has("photo_hash")
                val expected = if (hashMode) row.optString("photo_hash").takeUnless { row.isNull("photo_hash") || it.isBlank() }
                    else row.optString("updated_at").takeIf { it.isNotBlank() }
                var photo = oldStudents[id]?.photoPath
                val oldState = previous.optJSONObject(id)
                val same = oldState != null && oldState.optBoolean("hash") == hashMode &&
                    oldState.optString("expected", "") == expected.orEmpty()
                val kind = when {
                    hashMode && expected == null -> { photo = null; "CONFIRMED_ABSENT" }
                    photo != null && hashMode && (same && oldState?.optString("kind") == "PRESENT" ||
                        photoDigest(photo) == expected) -> "PRESENT"
                    same && photo != null && oldState?.optString("kind") == "PRESENT" -> "PRESENT"
                    same && photo == null && oldState?.optString("kind") == "CONFIRMED_ABSENT" -> "CONFIRMED_ABSENT"
                    else -> "MISSING_RETRY"
                }
                next.put(id, JSONObject().put("kind", kind).put("hash", hashMode).put("expected", expected.orEmpty()))
                // Derived sync metadata is NOT a students table column. Never send it in a mutation.
                row.remove("photo_hash")
                row.put("photo_path", photo ?: JSONObject.NULL)
                fresh += StudentLocalEntity.fromJson(owner, row, dirty = false)
            }
            offlineDb.students().replaceClean(owner, fresh)
            cache.put(owner, PHOTO_STATE_KEY, next.toString())
            if (cache.putIfChanged(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())) invalidatePlanSnapshotMemory()
        })
        }
        scheduleStudentPhotoBackfill()
        return localFallback()
    }

    fun studentRaw(studentId: String): JSONObject? {
        val owner = currentUserId() ?: return null
        return offlineDb.students().byId(owner, studentId)?.takeUnless { it.deleted }?.asJson()?.apply {
            put("status", StudentLifecycleRules.projectStatus(optString("status"), pendingStudentStatuses(owner)[studentId]))
        }
    }

    private fun photoStates(owner: String): JSONObject =
        cache.get(owner, PHOTO_STATE_KEY)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()

    private fun photoDigest(value: String): String = java.security.MessageDigest.getInstance("MD5")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private val photoBackfillRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lastPhotoBackfillScheduledAt = 0L

    private fun scheduleStudentPhotoBackfill() {
        if (!online()) return
        val now = System.currentTimeMillis()
        if (now - lastPhotoBackfillScheduledAt < 30_000L) return
        lastPhotoBackfillScheduledAt = now
        WorkManager.getInstance(context).enqueueUniqueWork(
            "halaqati-student-photo-backfill", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<StudentPhotoBackfillWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        )
    }

    /** Retry the missing image payloads independently of the core head/cursor fast path. */
    fun backfillStudentPhotos(): Boolean {
        val owner = sessionAccountId() ?: return true
        if (!online()) return false
        if (!verifyOperationalSync(owner)) return true
        if (_observedProfile.value?.role !in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)) return true
        if (!photoBackfillRunning.compareAndSet(false, true)) return true
        try {
            val state = photoStates(owner)
            val pending = offlineDb.students().all(owner).filter { student ->
                val entry = state.optJSONObject(student.id)
                !student.dirty && !student.deleted && (entry?.optString("kind") == "MISSING_RETRY" ||
                    entry?.optString("kind") == "PRESENT" && student.photoPath.isNullOrBlank())
            }
            var retry = false
            var changed = false
            for (batch in pending.chunked(12)) {
                check(currentUserId() == owner) { "Sync account changed" }
                val ids = batch.map { it.id }
                val response = try {
                    withAuthRetry { api.select("students", "select=id,photo_path,updated_at&id=in.(${ids.joinToString(",")})") }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    retry = true
                    continue
                }
                val returned = (0 until response.length()).map { response.getJSONObject(it) }.associateBy { it.optString("id") }
                offlineDb.runInTransaction(Runnable {
                    check(currentUserId() == owner) { "Sync account changed" }
                    val latest = photoStates(owner)
                    for (student in batch) {
                        val wanted = state.optJSONObject(student.id) ?: continue
                        val active = latest.optJSONObject(student.id)
                        val current = offlineDb.students().byId(owner, student.id)
                        val row = returned[student.id]
                        if (current == null || current.dirty || current.deleted ||
                            current.remoteUpdatedAt != student.remoteUpdatedAt || active?.toString() != wanted.toString()) continue
                        if (row == null || !row.has("photo_path")) { retry = true; continue }
                        val photo = row.optString("photo_path").takeUnless { row.isNull("photo_path") || it.isBlank() }
                        val actual = if (wanted.optBoolean("hash")) photo?.let(::photoDigest).orEmpty()
                            else row.optString("updated_at")
                        if (actual != wanted.optString("expected")) { retry = true; continue }
                        val json = current.asJson().put("photo_path", photo ?: JSONObject.NULL)
                        offlineDb.students().upsert(StudentLocalEntity.fromJson(owner, json, dirty = false))
                        latest.put(student.id, JSONObject(wanted.toString()).put("kind", if (photo == null) "CONFIRMED_ABSENT" else "PRESENT"))
                        changed = true
                    }
                    cache.putIfChanged(owner, PHOTO_STATE_KEY, latest.toString())
                    if (changed) cache.putIfChanged(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
                })
            }
            if (changed && currentUserId() == owner) {
                invalidatePlanSnapshotMemory()
                signalLocalMutation()
                _remoteCoreEpoch.value += 1L
            }
            return !retry
        } finally {
            photoBackfillRunning.set(false)
        }
    }

    private fun upsertStudentLocal(owner: String, row: JSONObject, dirty: Boolean) {
        if (row.optString("id").isBlank()) return
        offlineDb.students().upsert(StudentLocalEntity.fromJson(owner, row, dirty))
        if (studentsMemo?.owner == owner) studentsMemo = null
    }

    private fun localStudentsJson(owner: String): JSONArray = JSONArray().apply {
        offlineDb.students().all(owner).forEach { put(it.asJson()) }
    }

    private fun studentToJson(student: Student): JSONObject = JSONObject()
        .put("id", student.id).put("full_name", student.fullName).put("status", student.status)
        .put("track_code", student.track).put("category_id", student.categoryId ?: JSONObject.NULL)
        .put("halaqa_id", student.halaqaId ?: JSONObject.NULL).put("primary_teacher_id", student.primaryTeacherId ?: JSONObject.NULL)
        .put("national_id", student.nationalId ?: JSONObject.NULL)
        .put("phone", student.phone ?: JSONObject.NULL).put("date_of_birth", student.dateOfBirth ?: JSONObject.NULL)
        .put("school_grade", student.schoolGrade ?: JSONObject.NULL).put("guardian_phone", student.guardianPhone ?: JSONObject.NULL)
        .put("guardian_email", student.guardianEmail ?: JSONObject.NULL).put("gender", student.gender ?: JSONObject.NULL)
        .put("enrollment_date", student.enrollmentDate ?: JSONObject.NULL).put("program_name", student.programName ?: JSONObject.NULL)
        .put("address", student.address ?: JSONObject.NULL).put("notes", student.notes ?: JSONObject.NULL)
        .put("photo_path", student.photoPath ?: JSONObject.NULL).also { json ->
            student.targetPagesWeekly?.let { json.put("target_pages_weekly", it) }
            student.targetReviewPagesWeekly?.let { json.put("target_review_pages_weekly", it) }
            student.updatedAt?.let { json.put("updated_at", it) }
        }

    fun sessions(forceRefresh: Boolean = false, includeArchived: Boolean = false): List<SessionRow> {
        val owner = currentUserId() ?: return emptyList()
        if (!forceRefresh) cachedSessions(owner, maxAge = null, includeArchived = includeArchived)?.let { cached ->
            if (cached.isNotEmpty()) { if (online()) scheduleSync(); return cached }
        }
        if (!online()) return cachedSessions(owner, maxAge = null, includeArchived = includeArchived).orEmpty()
        return refreshSessions(includeArchived = includeArchived)
    }

    fun cachedSessions(ownerId: String, maxAge: Duration? = null, includeArchived: Boolean = false): List<SessionRow>? =
        cache.get(ownerId, CACHE_SESSIONS, maxAge)?.let { sessionsFromJson(it, includeArchived) }

    fun refreshSessions(includeArchived: Boolean = false): List<SessionRow> = refreshSessions(includeArchived, requireRemote = false)

    private fun refreshSessions(includeArchived: Boolean, requireRemote: Boolean): List<SessionRow> {
        val owner = currentUserId() ?: if (requireRemote) error("No active sync account") else return emptyList()
        val stale = cachedSessions(owner, maxAge = null, includeArchived = includeArchived).orEmpty()
        if (!online()) {
            check(!requireRemote) { "Remote refresh requires connectivity" }
            return stale
        }
        val read = runCatching { mobileDeltaRows("sessions") { withAuthRetry { api.select("sessions", "select=*&status=neq.cancelled&order=session_date.desc&limit=300") } } }
            .getOrElse { if (requireRemote || it is kotlinx.coroutines.CancellationException) throw it; return stale }
        return publishDeltaRead(read) { arr ->
            val merged = withPendingSessions(owner, arr)
            if (cache.putCoreProjection(owner, CACHE_SESSIONS, merged.toString(), requireRemote && coreDeltaRunning.get(), dataset = "sessions")) invalidatePlanSnapshotMemory()
            sessionsFromJson(merged.toString(), includeArchived)
        }
    }

    /** Keep confirmed server rows visible until a queued delete is acknowledged. */
    private fun withPendingSessions(owner: String, server: JSONArray): JSONArray {
        val pending = runCatching { queue.snapshot(owner, 1_000) }.getOrDefault(emptyList())
            .filter { it.entityTable == "sessions" || it.path.contains("/rest/v1/sessions") }
        if (pending.isEmpty()) return server
        val serverIds = (0 until server.length()).mapNotNull { server.optJSONObject(it)?.optString("id")?.takeIf(String::isNotBlank) }.toSet()
        val upserts = pending.filter { it.method == "POST" && it.entityTable == "sessions" }
            .mapNotNull { item -> item.body?.let { runCatching { JSONObject(it) }.getOrNull() }?.takeIf { it.optString("id").isNotBlank() } }
        val deletes = pending.filter { it.method == "DELETE" }.mapNotNull { SessionDeleteGuard.sessionIdFromPath(it.path) }
        val plan = SessionPendingMerge.plan(serverIds, upserts.map { it.optString("id") }, deletes)
        if (plan.addIds.isEmpty() && plan.hideIds.isEmpty()) return server
        val out = JSONArray()
        for (i in 0 until server.length()) {
            val row = server.optJSONObject(i) ?: continue
            if (row.optString("id") !in plan.hideIds) out.put(row)
        }
        val seen = HashSet<String>()
        upserts.forEach { row -> val id = row.optString("id"); if (id in plan.addIds && seen.add(id)) out.put(row) }
        return out
    }

    fun plans(forceRefresh: Boolean = false): List<PlanRow> {
        val owner = currentUserId() ?: return emptyList()
        if (!forceRefresh) cachedPlans(owner, maxAge = null)?.let { cached ->
            if (online()) scheduleSync()
            return cached
        }
        if (!online()) return cachedPlans(owner, maxAge = null).orEmpty()
        return refreshPlans()
    }

    fun cachedPlans(ownerId: String, maxAge: Duration? = null): List<PlanRow>? =
        cachedRawEntry(ownerId, CACHE_PLANS, maxAge)?.second?.let(::plansFromJson)

    fun refreshPlans(): List<PlanRow> = refreshPlans(requireRemote = false)

    private fun refreshPlans(requireRemote: Boolean): List<PlanRow> {
        val owner = currentUserId() ?: if (requireRemote) error("No active sync account") else return emptyList()
        val stale = cachedPlans(owner, maxAge = null).orEmpty()
        if (!online()) {
            check(!requireRemote) { "Remote refresh requires connectivity" }
            return stale
        }
        if (cache.hasBlockingCoreWrites(owner, "plans")) {
            check(!requireRemote) { "Local edits awaiting plan sync" }
            return stale
        }
        val read = runCatching { mobileDeltaRows("plans") { withAuthRetry { api.select("smart_plans", "select=*&order=updated_at.desc&limit=$PLAN_ROWS_CEILING") } } }
            .getOrElse { if (requireRemote || it is kotlinx.coroutines.CancellationException) throw it; return stale }
        return publishDeltaRead(read) { arr ->
            if (cache.putCoreProjection(owner, CACHE_PLANS, arr.toString(), true, dataset = "plans")) invalidatePlanSnapshotMemory()
            plansFromJson(arr.toString())
        }
    }

    private fun studentsFromJson(raw: String): List<Student> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(Student::from) }
    }

    private fun sessionsFromJson(raw: String, includeArchived: Boolean = false): List<SessionRow> {
        val arr = JSONArray(raw)
        val rows = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(SessionRow::from) }
        return if (includeArchived) rows else rows.filterNot { it.archived }
    }

    private fun plansFromJson(raw: String): List<PlanRow> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(PlanRow::from) }
    }


    private fun phasesFromJson(raw: String): List<SmartPlanPhaseRow> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(SmartPlanPhaseRow::from) }
    }

    private fun phaseStatesFromJson(raw: String): List<SmartPlanPhaseStateRow> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(SmartPlanPhaseStateRow::from) }
    }

    private fun phaseTemplatesFromJson(raw: String): List<SmartPlanPhaseTemplateRow> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(SmartPlanPhaseTemplateRow::from) }
    }

    private fun certificatesFromJson(raw: String): List<CertificateRecord> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(CertificateRecord::from) }
    }

    private fun certificateTemplatesFromJson(raw: String): List<CertificateTemplateRow> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(CertificateTemplateRow::from) }
    }

    private fun certificateSeriesFromJson(raw: String): List<CertificateSeriesRow> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(CertificateSeriesRow::from) }
    }

    private fun certificateRevisionsFromJson(raw: String): List<CertificateRevisionRow> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(CertificateRevisionRow::from) }
    }

    private fun rpcObject(raw: String): JSONObject = raw.trim().let { text ->
        when {
            text.startsWith("[") -> JSONArray(text).optJSONObject(0) ?: JSONObject()
            text.isNotBlank() -> JSONObject(text)
            else -> JSONObject()
        }
    }

    /** RC12.1 server-backed certificate archive. Local PDF rendering stays available offline. */
    fun certificates(studentId: String? = null, forceRefresh: Boolean = false): List<CertificateRecord> {
        val owner = currentUserId() ?: return emptyList()
        val cached = cache.get(owner, CACHE_CERTIFICATES, maxAge = null)?.let(::certificatesFromJson).orEmpty()
        val all = if (!forceRefresh && cached.isNotEmpty()) cached else if (!online()) cached else {
            runCatching {
                val arr = withAuthRetry { api.select("certificates", "select=*&order=created_at.desc&limit=1500") }
                cache.put(owner, CACHE_CERTIFICATES, arr.toString())
                certificatesFromJson(arr.toString())
            }.getOrElse { cached }
        }
        return studentId?.takeIf { it.isNotBlank() }?.let { sid -> all.filter { it.studentId == sid } } ?: all
    }

    fun certificateTemplates(halaqaId: String? = null, forceRefresh: Boolean = false): List<CertificateTemplateRow> {
        val owner = currentUserId() ?: return emptyList()
        val cached = cache.get(owner, CACHE_CERTIFICATE_TEMPLATES, maxAge = null)?.let(::certificateTemplatesFromJson).orEmpty()
        val all = if (!forceRefresh && cached.isNotEmpty()) cached else if (!online()) cached else {
            runCatching {
                val arr = withAuthRetry { api.select("certificate_templates", "select=*&active=eq.true&order=name.asc&limit=300") }
                cache.put(owner, CACHE_CERTIFICATE_TEMPLATES, arr.toString())
                certificateTemplatesFromJson(arr.toString())
            }.getOrElse { cached }
        }
        return halaqaId?.takeIf { it.isNotBlank() }?.let { hid -> all.filter { it.halaqaId == null || it.halaqaId == hid } } ?: all
    }

    /** Offline-capable Draft. Final issuance/number allocation intentionally requires a live server. */
    fun saveCertificateDraft(draft: CertificateCoreDraft): CertificateRecord {
        require(draft.studentId.isNotBlank()) { "الطالب مطلوب للشهادة" }
        require(draft.certificateType in setOf("hifz", "sard", "achievement")) { "نوع الشهادة غير معتمد" }
        val id = draft.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val obj = JSONObject()
            .put("id", id)
            .put("student_id", draft.studentId)
            .put("certificate_type", draft.certificateType)
            .put("title", draft.title.trim())
            .put("status", "draft")
            .put("snapshot", JSONObject(draft.snapshot.toString()))
        draft.seriesKey?.takeIf { it.isNotBlank() }?.let { obj.put("series_key", it) }
        draft.halaqaId?.takeIf { it.isNotBlank() }?.let { obj.put("halaqa_id", it) }
        draft.issueDate?.takeIf { it.isNotBlank() }?.let { obj.put("issue_date", it) }
        draft.sourcePlanId?.takeIf { it.isNotBlank() }?.let { obj.put("source_plan_id", it) }
        draft.sourcePhaseId?.takeIf { it.isNotBlank() }?.let { obj.put("source_phase_id", it) }
        draft.templateId?.takeIf { it.isNotBlank() }?.let { obj.put("template_id", it) }
        draft.startSurah?.let { obj.put("start_surah", it) }
        draft.startAyah?.let { obj.put("start_ayah", it) }
        draft.endSurah?.let { obj.put("end_surah", it) }
        draft.endAyah?.let { obj.put("end_ayah", it) }
        draft.startPage?.let { obj.put("start_page", it) }
        draft.endPage?.let { obj.put("end_page", it) }
        draft.pagesCount?.let { obj.put("pages_count", it) }
        draft.juzCount?.let { obj.put("juz_count", it) }
        store.load()?.userId?.let { obj.put("created_by", it) }
        write("certificates", obj, onConflict = "id", dedupe = "certificate:$id")
        signalLocalMutation()
        return CertificateRecord.from(obj)
    }

    fun issueCertificate(certificateId: String, issueDate: String = LocalDate.now().toString()): CertificateRecord {
        require(certificateId.isNotBlank()) { "معرّف الشهادة غير صالح" }
        require(online()) { "اعتماد الشهادة يحتاج اتصالًا بالخادم لضمان رقم فريد" }
        LocalDate.parse(issueDate)
        val raw = synchronized(pushLock) {
            withAuthRetry {
                api.rpc(
                    "rc121_issue_certificate",
                    JSONObject().put("p_certificate_id", certificateId).put("p_issue_date", issueDate),
                )
            }
        }
        val obj = rpcObject(raw)
        if (obj.optString("id").isBlank()) error("لم يُرجع الخادم شهادة معتمدة")
        currentUserId()?.let { owner -> upsertJsonArrayCache(owner, CACHE_CERTIFICATES, obj) }
        signalLocalMutation()
        return CertificateRecord.from(obj)
    }

    /** RC24 numbering-series configuration. */
    fun certificateSeries(forceRefresh: Boolean = false): List<CertificateSeriesRow> {
        val owner = currentUserId() ?: return emptyList()
        val cached = cache.get(owner, CACHE_CERTIFICATE_SERIES, maxAge = null)?.let(::certificateSeriesFromJson).orEmpty()
        if (!forceRefresh && cached.isNotEmpty()) return cached
        if (!online()) return cached
        return runCatching {
            val arr = withAuthRetry { api.select("certificate_series", "select=*&order=series_key.asc") }
            cache.put(owner, CACHE_CERTIFICATE_SERIES, arr.toString())
            certificateSeriesFromJson(arr.toString())
        }.getOrElse { cached }
    }

    fun certificateRevisions(certificateId: String, forceRefresh: Boolean = false): List<CertificateRevisionRow> {
        require(certificateId.isNotBlank()) { "معرّف الشهادة مطلوب" }
        val owner = currentUserId() ?: return emptyList()
        val key = CACHE_CERTIFICATE_REVISIONS_PREFIX + certificateId
        val cached = cache.get(owner, key, maxAge = null)?.let(::certificateRevisionsFromJson).orEmpty()
        if (!forceRefresh && cached.isNotEmpty()) return cached
        if (!online()) return cached
        return runCatching {
            val arr = withAuthRetry { api.select("certificate_revisions", "select=*&certificate_id=eq.$certificateId&order=revision_no.desc") }
            cache.put(owner, key, arr.toString())
            certificateRevisionsFromJson(arr.toString())
        }.getOrElse { cached }
    }

    fun issueCertificateRc24(
        certificateId: String,
        seriesKey: String,
        issueDate: String,
        snapshot: CertificateRenderSnapshot,
    ): CertificateRecord {
        require(certificateId.isNotBlank()) { "معرّف الشهادة غير صالح" }
        require(seriesKey.isNotBlank()) { "سلسلة الشهادة مطلوبة" }
        require(online()) { "اعتماد الشهادة يحتاج اتصالًا بالخادم لضمان رقم فريد" }
        LocalDate.parse(issueDate)
        val errors = CertificateRules.validateRequiredSnapshot(snapshot, requireOfficialNumber = false)
        require(errors.isEmpty()) { "بيانات الشهادة ناقصة: " + errors.joinToString("، ") { it.arabicLabel } }
        val raw = synchronized(pushLock) {
            withAuthRetry {
                api.rpc(
                    "rc24_issue_certificate",
                    JSONObject()
                        .put("p_certificate_id", certificateId)
                        .put("p_series_key", seriesKey)
                        .put("p_issue_date", issueDate)
                        .put("p_render_snapshot", snapshot.toJson()),
                )
            }
        }
        val obj = rpcObject(raw)
        if (obj.optString("id").isBlank()) error("لم يُرجع الخادم شهادة RC24 معتمدة")
        currentUserId()?.let { owner ->
            upsertJsonArrayCache(owner, CACHE_CERTIFICATES, obj)
            cache.invalidate(owner, CACHE_CERTIFICATE_REVISIONS_PREFIX + certificateId)
        }
        signalLocalMutation()
        return CertificateRecord.from(obj)
    }

    fun createCertificateRevision(
        certificateId: String,
        snapshot: CertificateRenderSnapshot,
        note: String? = null,
    ): CertificateRevisionRow {
        require(online()) { "إنشاء نسخة مصححة يحتاج اتصالًا بالخادم" }
        val errors = CertificateRules.validateRequiredSnapshot(snapshot, requireOfficialNumber = true)
        require(errors.isEmpty()) { "بيانات الشهادة ناقصة: " + errors.joinToString("، ") { it.arabicLabel } }
        val raw = synchronized(pushLock) {
            withAuthRetry {
                api.rpc(
                    "rc24_create_certificate_revision",
                    JSONObject()
                        .put("p_certificate_id", certificateId)
                        .put("p_render_snapshot", snapshot.toJson())
                        .put("p_note", note ?: JSONObject.NULL),
                )
            }
        }
        val row = CertificateRevisionRow.from(rpcObject(raw))
        if (row.id.isBlank()) error("لم يُرجع الخادم نسخة شهادة")
        currentUserId()?.let { owner -> cache.invalidate(owner, CACHE_CERTIFICATE_REVISIONS_PREFIX + certificateId) }
        signalLocalMutation()
        return row
    }

    fun voidCertificate(certificateId: String, reason: String): CertificateRecord {
        require(online()) { "إلغاء الشهادة يحتاج اتصالًا بالخادم" }
        val obj = rpcObject(synchronized(pushLock) {
            withAuthRetry { api.rpc("rc24_void_certificate", JSONObject().put("p_certificate_id", certificateId).put("p_reason", reason.trim())) }
        })
        if (obj.optString("id").isBlank()) error("تعذر إلغاء الشهادة")
        currentUserId()?.let { owner -> upsertJsonArrayCache(owner, CACHE_CERTIFICATES, obj) }
        signalLocalMutation()
        return CertificateRecord.from(obj)
    }

    /**
     * RC24.1: permanently removes one certificate record (its revisions cascade).
     * Needs a live connection; the UI only offers it to administrators. Existing RLS
     * (certificates_manage_access) already scopes who may delete, so no migration is required.
     * The official counter is intentionally NOT rewound: a deleted number is never re-issued.
     */
    fun deleteCertificate(certificateId: String) {
        require(Regex("^[0-9a-fA-F-]{36}$").matches(certificateId)) { "معرّف الشهادة غير صالح" }
        val removed = deleteConfirmed("certificates", "id=eq.$certificateId")
        if (removed.length() == 0) error("لم يُحذف أي سجل؛ الشهادة غير موجودة أو لا تملك صلاحية حذفها")
        currentUserId()?.let { owner ->
            removeJsonArrayCacheRow(owner, CACHE_CERTIFICATES, certificateId)
            cache.invalidate(owner, CACHE_CERTIFICATE_REVISIONS_PREFIX + certificateId)
        }
        signalLocalMutation()
    }

    fun importLegacyCertificate(
        studentId: String,
        halaqaId: String?,
        certificateType: String,
        seriesKey: String,
        issueDate: String,
        historicalNumber: String,
        snapshot: CertificateRenderSnapshot? = null,
    ): CertificateRecord {
        require(online()) { "إضافة سجل أرشيف رسمي يحتاج اتصالًا بالخادم" }
        LocalDate.parse(issueDate)
        val args = JSONObject()
            .put("p_student_id", studentId)
            .put("p_halaqa_id", halaqaId ?: JSONObject.NULL)
            .put("p_certificate_type", certificateType)
            .put("p_series_key", seriesKey)
            .put("p_issue_date", issueDate)
            .put("p_historical_number", historicalNumber.trim())
            .put("p_render_snapshot", snapshot?.toJson() ?: JSONObject.NULL)
        val obj = rpcObject(synchronized(pushLock) { withAuthRetry { api.rpc("rc24_import_legacy_certificate", args) } })
        if (obj.optString("id").isBlank()) error("تعذر إضافة السجل التاريخي")
        currentUserId()?.let { owner -> upsertJsonArrayCache(owner, CACHE_CERTIFICATES, obj) }
        signalLocalMutation()
        return CertificateRecord.from(obj)
    }

    fun planPhases(planId: String? = null, forceRefresh: Boolean = false, requireRemote: Boolean = false): List<SmartPlanPhaseRow> {
        check(!requireRemote || online()) { "Remote plan refresh requires connectivity" }
        val owner = currentUserId() ?: return emptyList()
        val rawCached = cache.get(owner, CACHE_PLAN_PHASES, maxAge = null)
        val cached = rawCached?.let(::phasesFromJson).orEmpty()
        val blocked = cache.hasBlockingCoreWrites(owner, "phases")
        check(!requireRemote || !blocked) { "Local edits awaiting plan sync" }
        val all = if (blocked || !forceRefresh && rawCached != null) {
            if (online()) scheduleSync()
            cached
        } else if (!online()) cached else {
            runCatching {
                val read = mobileDeltaRows("phases") { withAuthRetry { api.select("smart_plan_phases", "select=*&order=plan_id.asc,phase_order.asc&limit=$PLAN_ROWS_CEILING") } }
                publishDeltaRead(read) { arr ->
                    if (cache.putCoreProjection(owner, CACHE_PLAN_PHASES, arr.toString(), true, dataset = "phases")) invalidatePlanSnapshotMemory()
                    phasesFromJson(arr.toString())
                }
            }.getOrElse { if (requireRemote || it is kotlinx.coroutines.CancellationException) throw it; cached }
        }
        return if (planId.isNullOrBlank()) all else all.filter { it.planId == planId }
    }

    fun planPhaseStates(studentId: String? = null, forceRefresh: Boolean = false, requireRemote: Boolean = false): List<SmartPlanPhaseStateRow> {
        check(!requireRemote || online()) { "Remote plan refresh requires connectivity" }
        val owner = currentUserId() ?: return emptyList()
        val rawCached = cache.get(owner, CACHE_PLAN_PHASE_STATES, maxAge = null)
        val cached = rawCached?.let(::phaseStatesFromJson).orEmpty()
        val blocked = cache.hasBlockingCoreWrites(owner, "states")
        check(!requireRemote || !blocked) { "Local edits awaiting plan sync" }
        val all = if (blocked || !forceRefresh && rawCached != null) {
            if (online()) scheduleSync()
            cached
        } else if (!online()) cached else {
            runCatching {
                val read = mobileDeltaRows("states") { withAuthRetry { api.select("smart_plan_phase_states", "select=*&order=updated_at.desc&limit=5000") } }
                publishDeltaRead(read) { arr ->
                    if (cache.putCoreProjection(owner, CACHE_PLAN_PHASE_STATES, arr.toString(), true, dataset = "states")) invalidatePlanSnapshotMemory()
                    phaseStatesFromJson(arr.toString())
                }
            }.getOrElse { if (requireRemote || it is kotlinx.coroutines.CancellationException) throw it; cached }
        }
        return if (studentId.isNullOrBlank()) all else all.filter { it.studentId == studentId }
    }

    /** RC11.1: expose the independent historical Sard anchor to the phase editor. */
    fun latestSardRecitation(
        studentId: String,
        today: LocalDate = LocalDate.now(),
        forceRefresh: Boolean = false,
    ): SmartPlanEngine.Recitation? {
        if (studentId.isBlank()) return null
        val recitations = planRecitations(today.minusMonths(18).toString(), today.toString(), forceRefresh)
            .filter { it.studentId == studentId && it.date <= today }
        val anchor = SardAnchorResolver.resolve(recitations, today) ?: return null
        return recitations.firstOrNull { it.id == anchor.recitationId }
    }

    /** RC17.1 BF3: one resolver for the latest accepted anchor used by editors and runtime.
     * If a plan is supplied, the same quality gate as SmartPlanEngine is applied. */
    fun latestAcceptedActivityRecitation(
        studentId: String,
        activity: String,
        planId: String? = null,
        today: LocalDate = LocalDate.now(),
        forceRefresh: Boolean = false,
    ): SmartPlanEngine.Recitation? {
        if (studentId.isBlank()) return null

        // BF3 fast path: one tiny RPC instead of pulling the 10k-row Smart Plan history merely
        // to open an editor. The local-history fallback keeps offline/old-schema behaviour intact.
        if (online()) {
            val remote = runCatching {
                val raw = withAuthRetry {
                    api.rpc(
                        "rc171_latest_activity_anchor",
                        JSONObject()
                            .put("p_student_id", studentId)
                            .put("p_activity", activity)
                            .put("p_as_of", today.toString())
                            .put("p_plan_id", planId?.takeIf { it.isNotBlank() } ?: JSONObject.NULL),
                    )
                }.trim()
                val obj = when {
                    raw.isBlank() || raw == "null" -> null
                    raw.startsWith("[") -> JSONArray(raw).optJSONObject(0)
                    else -> JSONObject(raw)
                } ?: return@runCatching null
                val date = runCatching { LocalDate.parse(obj.optString("session_date")) }.getOrNull() ?: return@runCatching null
                SmartPlanEngine.Recitation(
                    id = obj.optString("id"),
                    studentId = studentId,
                    activityType = obj.optString("activity_type"),
                    date = date,
                    startPage = nullablePage(obj, "start_page"),
                    endPage = nullablePage(obj, "end_page"),
                    startSurah = if (!obj.has("start_surah") || obj.isNull("start_surah")) null else obj.optInt("start_surah").takeIf { it in 1..114 },
                    startAyah = if (!obj.has("start_ayah") || obj.isNull("start_ayah")) null else obj.optInt("start_ayah").takeIf { it > 0 },
                    endSurah = if (!obj.has("end_surah") || obj.isNull("end_surah")) null else obj.optInt("end_surah").takeIf { it in 1..114 },
                    endAyah = if (!obj.has("end_ayah") || obj.isNull("end_ayah")) null else obj.optInt("end_ayah").takeIf { it > 0 },
                    pagesCount = obj.optDouble("pages_count", 0.0),
                    evaluation = obj.optString("evaluation").ifBlank { null },
                    mistakes = obj.optInt("mistakes", 0),
                    prompts = obj.optInt("prompts", 0),
                    createdAt = obj.optString("created_at"),
                )
            }.getOrNull()
            if (remote != null) return remote
        }

        val all = planRecitations(today.minusMonths(18).toString(), today.toString(), forceRefresh)
            .filter { it.studentId == studentId && it.date <= today }
        val enginePlan = planId?.takeIf { it.isNotBlank() }
            ?.let { wanted -> plans().firstOrNull { it.id == wanted }?.toEnginePlan() }
        val eligible = if (enginePlan == null) {
            all.filterNot { it.evaluation.orEmpty().lowercase() in setOf("repeat", "weak", "إعادة", "ضعيف") }
        } else {
            all.filter { SmartPlanEngine.isPassing(it, enginePlan) }
        }
        return SmartPlanActivityRules.latestAnchor(eligible, activity)
    }

    /**
     * Detect the RC11 schema-cache failure before the UI creates more queued writes.
     * Offline use is still allowed; only the explicit PostgREST missing-table error is returned.
     */
    fun smartPlanPhaseSchemaIssue(): String? {
        if (!online()) return null
        return try {
            withAuthRetry { api.select("smart_plan_phases", "select=id&limit=1") }
            withAuthRetry { api.select("smart_plan_phase_states", "select=id&limit=1") }
            withAuthRetry { api.select("smart_plan_phase_templates", "select=id&limit=1") }
            // RC11.2 has mutation RPCs in addition to the RC11 tables. A lightweight
            // capability probe prevents the UI from queueing writes against a half-migrated backend.
            withAuthRetry { api.rpc("rc112_capabilities", JSONObject()) }
            withAuthRetry { api.rpc("rc113_capabilities", JSONObject()) }
            null
        } catch (e: Exception) {
            val raw = e.message.orEmpty()
            if (raw.contains("schema cache", ignoreCase = true) ||
                raw.contains("Could not find the table", ignoreCase = true) ||
                raw.contains("Could not find the function", ignoreCase = true) ||
                raw.contains("PGRST205", ignoreCase = true) || raw.contains("PGRST202", ignoreCase = true)) {
                "قاعدة Supabase الحالية غير مكتملة لـRC11.3. طبّق migrations الخاصة بـRC11 وRC11.2 إن لم تكن مطبقة، ثم migration/20260927_v2463_rc11_3_bulk_cycle_stability.sql وأعد المزامنة."
            } else null
        }
    }

    /** RC11.2: freeze ended phases even when the teacher did not press End. */
    fun reconcilePlanPhaseLifecycle(planId: String, asOf: LocalDate = LocalDate.now()) {
        if (planId.isBlank() || !online()) return
        rpcWrite(
            "rc112_reconcile_plan_phase_states",
            JSONObject().put("p_plan_id", planId).put("p_as_of", asOf.toString()),
            dedupe = "phase-reconcile:$planId:$asOf",
        )
        invalidatePlanSnapshotMemory()
    }

    fun previousSardShortfalls(
        studentIds: Set<String>,
        beforeDate: LocalDate,
        forceRefresh: Boolean = false,
    ): Map<String, Double> {
        if (studentIds.isEmpty()) return emptyMap()
        val phases = planPhases(forceRefresh = forceRefresh)
            .filter { it.phaseType == "sard" && it.status != "archived" }
            .mapNotNull { phase ->
                val end = runCatching { LocalDate.parse(phase.endDate) }.getOrNull() ?: return@mapNotNull null
                if (end >= beforeDate) null else phase to end
            }
            .sortedByDescending { it.second }
        if (phases.isEmpty()) return emptyMap()
        val states = planPhaseStates(forceRefresh = forceRefresh)
            .filter { it.studentId in studentIds }
            .associateBy { it.phaseId to it.studentId }
        val result = linkedMapOf<String, Double>()
        studentIds.forEach { studentId ->
            for ((phase, _) in phases) {
                val state = states[phase.id to studentId] ?: continue
                val target = state.frozenTargetPages ?: state.targetPagesOverride ?: phase.targetPages
                    ?: if (phase.goalMode == "juz") phase.targetUnits?.times(20.0) else null
                val completed = state.frozenCompletedPages ?: continue
                if (target != null) {
                    result[studentId] = SmartPlanEngine.round((target - completed).coerceAtLeast(0.0))
                    break
                }
            }
        }
        return result
    }

    fun planPhaseTemplates(halaqaId: String? = null, forceRefresh: Boolean = false): List<SmartPlanPhaseTemplateRow> {
        val owner = currentUserId() ?: return emptyList()
        val cached = cache.get(owner, CACHE_PLAN_PHASE_TEMPLATES, maxAge = null)?.let(::phaseTemplatesFromJson).orEmpty()
        val all = if (!forceRefresh && cached.isNotEmpty()) cached else if (!online()) cached else {
            runCatching {
                val arr = withAuthRetry { api.select("smart_plan_phase_templates", "select=*&active=eq.true&order=updated_at.desc&limit=500") }
                cache.put(owner, CACHE_PLAN_PHASE_TEMPLATES, arr.toString())
                phaseTemplatesFromJson(arr.toString())
            }.getOrElse { cached }
        }
        return if (halaqaId.isNullOrBlank()) all else all.filter { it.halaqaId == halaqaId }
    }

    fun cachedDashboardRecitations(ownerId: String, maxAge: Duration? = null): JSONArray? =
        cache.get(ownerId, CACHE_DASHBOARD_RECITATIONS, maxAge)?.let(::JSONArray)

    fun refreshDashboardRecitations(): JSONArray = refreshDashboardRecitations(requireRemote = false)

    private fun refreshDashboardRecitations(requireRemote: Boolean): JSONArray {
        check(!requireRemote || online()) { "Remote dashboard refresh requires connectivity" }
        val owner = currentUserId()
        val cached = owner?.let { cachedDashboardRecitations(it, maxAge = null) } ?: JSONArray()
        val read = if (owner != null && online()) runCatching {
            mobileDeltaRows("dashboard_recitations") { withAuthRetry {
                api.select(
                    "recitation_entries",
                    "select=id,session_id,student_id,activity_type,pages_count,mistakes,prompts,evaluation,safety_percentage,created_at,sessions!inner(session_date)" +
                        "&order=created_at.desc&limit=1200",
                )
            } }
        }.getOrElse { if (requireRemote || it is kotlinx.coroutines.CancellationException) throw it; null } else null
        fun merged(remote: JSONArray): JSONArray {
        val byId = linkedMapOf<String, JSONObject>()
        for (i in 0 until remote.length()) {
            val row = remote.optJSONObject(i) ?: continue
            val id = row.optString("id")
            if (id.isNotBlank()) byId[id] = row
        }

        // Include optimistic offline writes. Their authoritative day is the session day, never
        // created_at (which can be hours/days later when the queue finally syncs).
        val sessionsById = owner?.let { cachedSessions(it, maxAge = null) }.orEmpty().associateBy { it.id }
        queueSnapshot(1500).forEach { item ->
            if (!item.dedupe.orEmpty().startsWith("recitation:")) return@forEach
            val body = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
            val id = body.optString("id")
            if (id.isBlank()) return@forEach
            val date = sessionsById[body.optString("session_id")]?.date
            if (!date.isNullOrBlank()) body.put("session_date", date)
            byId[id] = body
        }
        val arr = JSONArray()
        byId.values
            .sortedByDescending { it.optString("created_at") }
            .forEach(arr::put)
        return arr
        }
        // Offline/failed reads may be displayed under the existing offline policy,
        // but never refresh a verified projection timestamp or replace a newer read.
        if (read == null) return merged(cached)
        return publishDeltaRead(read) { remote ->
            val arr = merged(remote)
            if (cache.putCoreProjection(read.owner, CACHE_DASHBOARD_RECITATIONS, arr.toString(), requireRemote && coreDeltaRunning.get(), dataset = "dashboard_recitations")) invalidatePlanSnapshotMemory()
            arr
        }
    }

    fun attendanceForSession(sessionId: String, allowNetwork: Boolean = true): Map<String, AttendanceRow> =
        attendanceForSession(sessionId, allowNetwork, null)

    internal fun attendanceForSession(sessionId: String, allowNetwork: Boolean, prefetchedQueue: List<OfflineQueue.SnapshotItem>?): Map<String, AttendanceRow> {
        val owner = currentUserId()
        val key = CACHE_SESSION_ATTENDANCE_PREFIX + sessionId
        var source = owner?.let { cache.get(it, key, maxAge = null) }?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (source == null && allowNetwork && online()) {
            val token = owner?.let { cache.remoteToken(it, key, "attendance:$sessionId:") }
            source = runCatching {
                withAuthRetry {
                    api.select(
                        "attendance_records",
                        "select=id,session_id,student_id,status,excuse_reason,arrival_minutes_late" +
                            "&session_id=eq.$sessionId&limit=2000",
                    )
                }
            }.getOrNull() ?: source
            if (source != null && owner != null && !cache.putRemoteIfUnchanged(token, source.toString())) {
                source = cache.get(owner, key)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: source
            }
        }
        if (source == null && owner != null) source = cache.get(owner, key, maxAge = null)?.let { runCatching { JSONArray(it) }.getOrNull() }
        val rows = linkedMapOf<String, AttendanceRow>()
        val arr = source ?: JSONArray()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let(AttendanceRow::from)?.let { rows[it.studentId] = it }
        (prefetchedQueue ?: sessionQueueSnapshot(sessionId)).forEach { item ->
            if (!item.dedupe.orEmpty().startsWith("attendance:$sessionId:")) return@forEach
            val body = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
            val row = AttendanceRow.from(body)
            if (row.studentId.isNotBlank()) rows[row.studentId] = row
        }
        return rows
    }

    fun notesForSession(sessionId: String, allowNetwork: Boolean = true): Map<String, DailyNoteRow> =
        notesForSession(sessionId, allowNetwork, null)

    internal fun notesForSession(sessionId: String, allowNetwork: Boolean, prefetchedQueue: List<OfflineQueue.SnapshotItem>?): Map<String, DailyNoteRow> {
        val owner = currentUserId()
        val key = CACHE_SESSION_NOTES_PREFIX + sessionId
        var source = owner?.let { cache.get(it, key, maxAge = null) }?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (source == null && allowNetwork && online()) {
            val token = owner?.let { cache.remoteToken(it, key, "note:$sessionId:") }
            source = runCatching {
                withAuthRetry {
                    api.select(
                        "student_daily_notes",
                        "select=id,session_id,student_id,behavior,behavior_score,teacher_comment,homework,parent_visible,participation" +
                            "&session_id=eq.$sessionId&limit=2000",
                    )
                }
            }.getOrNull() ?: source
            if (source != null && owner != null && !cache.putRemoteIfUnchanged(token, source.toString())) {
                source = cache.get(owner, key)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: source
            }
        }
        if (source == null && owner != null) source = cache.get(owner, key, maxAge = null)?.let { runCatching { JSONArray(it) }.getOrNull() }
        val rows = linkedMapOf<String, DailyNoteRow>()
        val arr = source ?: JSONArray()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let(DailyNoteRow::from)?.let { rows[it.studentId] = it }
        (prefetchedQueue ?: sessionQueueSnapshot(sessionId)).forEach { item ->
            if (!item.dedupe.orEmpty().startsWith("note:$sessionId:")) return@forEach
            val body = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
            val row = DailyNoteRow.from(body)
            if (row.studentId.isNotBlank()) rows[row.studentId] = row
        }
        return rows
    }

    fun recitationsForSession(sessionId: String, allowNetwork: Boolean = true): Map<String, List<RecitationRow>> =
        recitationsForSession(sessionId, allowNetwork, null)

    internal fun recitationsForSession(sessionId: String, allowNetwork: Boolean, prefetchedQueue: List<OfflineQueue.SnapshotItem>?): Map<String, List<RecitationRow>> {
        val owner = currentUserId()
        val cacheKey = CACHE_SESSION_RECITATIONS_PREFIX + sessionId
        var source: JSONArray? = null

        // Cache-first just like v2.44: opening a session never needs a network round-trip merely
        // to show recitations that were already synced on this device.
        if (owner != null) {
            source = cache.get(owner, cacheKey, maxAge = null)
                ?.let { runCatching { JSONArray(it) }.getOrNull() }
        }
        val staleKey = "mushaf:stale-session:$sessionId"
        val staleMarker = owner?.takeIf { allowNetwork }?.let { cache.get(it, staleKey) }
        val stale = allowNetwork && owner != null && (staleMarker != null ||
            (cache.savedAt(owner, cacheKey)?.let { System.currentTimeMillis() - it >= 300_000L } ?: true))
        if ((source == null || stale) && allowNetwork && online()) {
            val token = owner?.let { cache.remoteToken(it, cacheKey, "recitation:$sessionId:") }
            val fresh = runCatching {
                withAuthRetry {
                    api.select(
                        "recitation_entries",
                        "select=id,session_id,student_id,activity_type,input_method,start_surah,start_ayah,end_surah,end_ayah,start_page,end_page,pages_count,ayahs_count,surahs_count,mistakes,prompts,evaluation,safety_percentage,points,teacher_note,selected_surahs,selection_data,created_at" +
                            "&session_id=eq.$sessionId&order=created_at.asc&limit=2000",
                    )
                }
            }.getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                if (it is SupabaseException && it.status in setOf(401,403)) {
                    if (owner != null) cache.invalidate(owner, cacheKey)
                    throw it
                }
                null
            }
            check(currentUserId() == owner) { "Sync account changed" }
            if (fresh != null && owner != null && cache.putRemoteIfUnchanged(token, fresh.toString())) {
                source = fresh
                cache.clearMarkerIfUnchanged(owner, staleKey, staleMarker)
            } else if (owner != null) source = cache.get(owner, cacheKey)?.let { JSONArray(it) } ?: source
        }
        if (source == null && owner != null) {
            source = cache.get(owner, cacheKey, maxAge = null)
                ?.let { runCatching { JSONArray(it) }.getOrNull() }
        }

        val byId = linkedMapOf<String, RecitationRow>()
        val remoteOrCached = source ?: JSONArray()
        for (index in 0 until remoteOrCached.length()) {
            remoteOrCached.optJSONObject(index)?.let(RecitationRow::from)?.let { row ->
                if (row.id.isNotBlank()) byId[row.id] = row
            }
        }

        // Optimistic/local-first overlay. The exact object that will be uploaded is rendered now,
        // so "حفظ" immediately changes the roster even with no internet.
        (prefetchedQueue ?: sessionQueueSnapshot(sessionId)).forEach { item ->
            val dedupe = item.dedupe.orEmpty()
            if (!dedupe.startsWith("recitation:$sessionId:")) return@forEach
            val body = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
            val row = RecitationRow.from(body)
            if (row.id.isNotBlank()) byId[row.id] = row
        }
        return byId.values
            .sortedBy { it.createdAt }
            .groupBy { it.studentId }
    }

    private fun activityAssignmentFromAnchor(
        row: PlanRow,
        plan: SmartPlanEngine.Plan,
        recitations: List<SmartPlanEngine.Recitation>,
        activity: String,
        requestedPages: Double,
        anchorOverride: QuranLocation? = null,
        startOverride: QuranLocation? = null,
    ): SmartPlanEngine.Assignment? {
        if (requestedPages <= 0.0) return null
        val route = SmartPlanActivityRules.routeFor(
            activity = activity,
            primaryPlanType = row.type,
            hifzRoute = row.settings.routeDirection,
            sardRoute = row.settings.sardRouteDirection,
        )
        val start = startOverride ?: run {
            val anchor = anchorOverride ?: SmartPlanActivityRules.latestAnchor(recitations, activity)?.let { last ->
                val surah = last.endSurah ?: return@let null
                val ayah = last.endAyah ?: return@let null
                QuranLocation(surah, ayah)
            } ?: return null
            (if (activity == "tathbit") SmartPlanActivityRules.nextTathbitLocation(anchor, route, row.settings.tathbitContinuousCycle)
                else SmartPlanActivityRules.nextFiniteActivityLocation(anchor, activity, route)) ?: return null
        }
        val reverse = route == "reverse_surahs_forward_ayahs"
        // Both Hifz and Sard in the general-hifz reverse route are defined as Nas -> Baqarah.
        val globalTerminalSurah = SmartPlanActivityRules.terminalSurah(activity, route)
        if (reverse && start.surah < globalTerminalSurah) return null
        // RC17.1 BF3: every activity respects the configured terminal; previously only Sard did.
        val configuredTerminal = when {
            row.rangeEndSurah != null && row.rangeEndAyah != null -> QuranLocation(row.rangeEndSurah, row.rangeEndAyah)
            row.rangeEndPage != null -> QuranMetadata.pageEnd(row.rangeEndPage)
            else -> null
        }
        val globalTerminal = QuranLocation(globalTerminalSurah, QuranMetadata.maxAyah(globalTerminalSurah))
        val terminal = if (activity == "tathbit" && row.settings.tathbitContinuousCycle) globalTerminal else configuredTerminal ?: globalTerminal
        val direction = planTraversalDirection(route)
        val track = if (activity == "tathbit") "tathbit" else "general_hifz"
        val activityType = SmartPlanActivityRules.activityTypeFor(activity)
        fun linesUpTo(end: QuranLocation): List<String> = runCatching {
            QuranCore.engine().calculate(
                QuranRangeRequest(
                    track = track,
                    activityType = activityType,
                    selection = QuranSelection.Ayahs(start, end),
                    direction = direction,
                ),
            ).qcfLineKeys
        }.getOrNull().orEmpty()
        val wantedLines = ceil(requestedPages * 15.0).toInt().coerceAtLeast(1)
        var effectiveTerminal = terminal
        var available = linesUpTo(effectiveTerminal)
        // RC25: a plan carried into a new month keeps last month's absolute range end. A student who
        // already passed that end (while the month's page target is still open) used to get NO daily
        // hifz at all. Hifz continues along its route past the stale end; review and sard (other routes than the hifz
        // range) are likewise no longer cut off by the hifz range end. Only ever fills an empty result.
        if (available.isEmpty() && activity in setOf("hifz", "review", "sard") && configuredTerminal != null) {
            effectiveTerminal = globalTerminal
            available = linesUpTo(effectiveTerminal)
        }
        val keys = available.take(wantedLines)
        if (keys.isEmpty()) return null
        val endpoints = QuranCore.engine().endpointsForLineKeys(keys, start, effectiveTerminal, reverse) ?: return null
        return SmartPlanEngine.Assignment(
            kind = activity,
            pages = keys.size / 15.0,
            startPage = keys.first().substringBefore(':').toIntOrNull(),
            endPage = keys.last().substringBefore(':').toIntOrNull(),
            isCatchUp = false,
            blockedByRetry = false,
            lineKeys = keys,
            exactRange = start to endpoints.second,
        )
    }

    private fun projectedNextActivityDuty(
        row: PlanRow,
        plan: SmartPlanEngine.Plan,
        recitations: List<SmartPlanEngine.Recitation>,
        activity: String,
        todayAssignment: SmartPlanEngine.Assignment?,
        nextDate: LocalDate?,
        requestedPages: Double,
    ): PlanNextDuty? {
        val date = nextDate ?: return null
        val projectedAnchor = todayAssignment?.exactRange?.second ?: todayAssignment?.lineKeys?.takeIf { it.isNotEmpty() }
            ?.let { QuranCore.engine().endpointsForLineKeys(it)?.second }
        val assignment = activityAssignmentFromAnchor(
            row = row,
            plan = plan,
            recitations = recitations,
            activity = activity,
            requestedPages = requestedPages,
            anchorOverride = projectedAnchor,
        ) ?: return null
        return PlanNextDuty(date, assignment)
    }

    private fun activitySnapshotsForPlan(
        row: PlanRow,
        plan: SmartPlanEngine.Plan,
        student: Student,
        recitations: List<SmartPlanEngine.Recitation>,
        primaryProgress: SmartPlanEngine.Progress,
        today: LocalDate,
        activePhase: SmartPlanPhaseRow? = null,
        activePhaseState: SmartPlanPhaseStateRow? = null,
        phaseProgress: SmartPlanPhaseEngine.Progress? = null,
    ): List<PlanActivitySnapshot> {
        val enabled = SmartPlanActivityRules.enabledActivities(row.type, row.settings.enabledActivities)
        val passingRecitations = recitations.filter { it.date <= today && SmartPlanEngine.isPassing(it, plan) }
        val schedule = SmartPlanEngine.planDates(plan)
        val nextDate = schedule.firstOrNull { it > today }
        val activeToday = today in schedule || primaryProgress.assignment.isCatchUp || primaryProgress.assignment.blockedByRetry
        return enabled.map { activity ->
            val globalLast = SmartPlanActivityRules.latestAnchor(passingRecitations.filter { it.date <= today }, activity)
            val currentPhaseRecitations = if (activity == "sard" && activePhase?.phaseType == "sard") {
                passingRecitations.filter { rec ->
                    rec.date <= today && (
                        rec.taggedPhaseId == activePhase.id ||
                            (rec.taggedPhaseId == null && rec.date >= plan.startDate && rec.date <= plan.endDate)
                    )
                }
            } else passingRecitations.filter { it.date <= today }
            val phaseLast = SmartPlanActivityRules.latestAnchor(currentPhaseRecitations, activity)
            val assignmentAnchorRecitations = when {
                activity == "tathbit" && !row.settings.tathbitContinuousCycle -> passingRecitations.filter { it.date in plan.startDate..plan.endDate && (it.taggedPlanId == null || it.taggedPlanId == plan.id) }
                activity != "sard" -> passingRecitations
                activePhase?.phaseType != "sard" -> passingRecitations
                activePhase.startMode in setOf(SmartPlanPhaseEngine.START_LAST_SARD, SmartPlanPhaseEngine.START_LAST_ACTIVITY) -> passingRecitations
                else -> currentPhaseRecitations
            }
            val assignmentLast = SmartPlanActivityRules.latestAnchor(assignmentAnchorRecitations.filter { it.date <= today }, activity)
            val explicitPhaseStart = if (activity == "sard" && activePhase?.phaseType == "sard" && assignmentLast == null) {
                when {
                    activePhase.startMode in setOf(SmartPlanPhaseEngine.START_MANUAL, SmartPlanPhaseEngine.START_RANGE) -> when {
                        activePhase.rangeStartSurah != null && activePhase.rangeStartAyah != null -> QuranLocation(activePhase.rangeStartSurah, activePhase.rangeStartAyah)
                        activePhase.rangeStartPage != null -> QuranMetadata.pageStart(activePhase.rangeStartPage)
                        else -> null
                    }
                    activePhase.startMode in setOf(SmartPlanPhaseEngine.START_LAST_SARD, SmartPlanPhaseEngine.START_LAST_ACTIVITY) && globalLast == null -> when {
                        activePhase.rangeStartSurah != null && activePhase.rangeStartAyah != null -> QuranLocation(activePhase.rangeStartSurah, activePhase.rangeStartAyah)
                        activePhase.rangeStartPage != null -> QuranMetadata.pageStart(activePhase.rangeStartPage)
                        else -> null
                    }
                    else -> null
                }
            } else null
            val tathbitStart = if (activity == "tathbit" && assignmentLast == null) {
                if (row.rangeStartSurah != null && row.rangeStartAyah != null) QuranLocation(row.rangeStartSurah, row.rangeStartAyah)
                else row.rangeStartPage?.let(QuranMetadata::pageStart)
            } else null
            // For a student's first hifz, the plan's explicit range is authoritative.
            // Never reset a learner with an accepted activity anchor; retry remains higher priority.
            val hifzStart = if (activity == "hifz" && assignmentLast == null) {
                if (row.rangeStartSurah != null && row.rangeStartAyah != null) QuranLocation(row.rangeStartSurah, row.rangeStartAyah)
                else row.rangeStartPage?.let(QuranMetadata::pageStart)
            } else null
            val activityStart = explicitPhaseStart ?: tathbitStart ?: hifzStart
            val target = when {
                activity == "sard" && activePhase?.phaseType == "sard" -> phaseProgress?.targetPages ?: 0.0
                activity == "sard" -> row.settings.sardTargetPages.takeIf { it > 0.0 } ?: 0.0
                else -> row.target
            }
            val scheduledDays = schedule.size.coerceAtLeast(1)
            val plannedDaily = if (target > 0.0) target / scheduledDays else 0.0
            val weeklyDaily = when (activity) {
                "hifz" -> student.targetPagesWeekly?.takeIf { it > 0.0 }?.div(plan.scheduleWeekdays.size.coerceAtLeast(1)) ?: 0.0
                "review" -> student.targetReviewPagesWeekly?.takeIf { it > 0.0 }?.div(plan.scheduleWeekdays.size.coerceAtLeast(1)) ?: 0.0
                else -> 0.0
            }
            val continueSurplus = activity == "sard" && activePhaseState?.settings?.optBoolean("continue_surplus", false) == true
            val dailyComputed = when {
                activity == "tathbit" -> primaryProgress.assignment.pages.coerceIn(0.0, primaryProgress.remaining)
                activity == "sard" && activePhase?.phaseType == "sard" && phaseProgress?.targetPages == null -> 0.0
                activity == "sard" && activePhase?.phaseType == "sard" && phaseProgress?.goalComplete == true && continueSurplus -> plannedDaily
                activity == "sard" && activePhase?.phaseType == "sard" -> phaseProgress?.suggestedTodayPages ?: 0.0
                else -> SmartPlanActivityRules.effectiveDailyPages(
                    activity = activity,
                    engineDaily = primaryProgress.dailyTarget,
                    originalDaily = primaryProgress.originalDaily,
                    minimumDaily = primaryProgress.minimumDaily,
                    plannedDaily = plannedDaily,
                    weeklyDaily = weeklyDaily,
                    assignmentPages = primaryProgress.assignment.pages,
                    assignmentKind = primaryProgress.assignment.kind,
                )
            }
            // RC27.5: the plan's range / month target is a minimum, not a ceiling. When the engine reports
            // nothing left to do for hifz (range or month target already reached) the student still
            // gets the planned daily amount, continuing along the route from where he stopped.
            val daily = if (activity == "hifz" && dailyComputed <= 0.001 && plannedDaily > 0.001) plannedDaily else dailyComputed
            val assignment = when {
                !activeToday -> null
                activity == "hifz" && (primaryProgress.assignment.kind != "hifz" || primaryProgress.assignment.blockedByRetry) -> primaryProgress.assignment
                activity == "hifz" && assignmentLast == null && hifzStart != null && primaryProgress.assignment.kind == "hifz" && primaryProgress.assignment.lineKeys.isNotEmpty() -> primaryProgress.assignment
                activity == "sard" && phaseProgress?.goalComplete == true && !continueSurplus -> null
                activity == "sard" && assignmentLast == null && explicitPhaseStart == null -> null
                daily <= 0.001 -> null
                else -> activityAssignmentFromAnchor(
                    row = row,
                    plan = plan,
                    recitations = assignmentAnchorRecitations,
                    activity = activity,
                    requestedPages = daily,
                    startOverride = activityStart,
                )
            }
            // RC27.9: students may recite on days the plan does not schedule: offer the usual daily amount from
            // where they stopped. Nothing is counted as late, and the engine counts it normally.
            val extraAssignment = if (activeToday || assignment != null) null else when {
                activity == "sard" && assignmentLast == null && explicitPhaseStart == null -> null
                activity == "sard" && phaseProgress?.goalComplete == true && !continueSurplus -> null
                else -> {
                    val pages = if (activity == "tathbit") minOf(primaryProgress.remaining, plannedDaily) else if (daily > 0.001) daily else plannedDaily
                    if (pages <= 0.001) null else runCatching {
                        activityAssignmentFromAnchor(
                            row = row,
                            plan = plan,
                            recitations = assignmentAnchorRecitations,
                            activity = activity,
                            requestedPages = pages,
                            startOverride = activityStart,
                        )
                    }.getOrNull()
                }
            }
            val next = projectedNextActivityDuty(
                row = row,
                plan = plan,
                recitations = assignmentAnchorRecitations,
                activity = activity,
                todayAssignment = assignment,
                nextDate = nextDate.takeUnless { activity == "tathbit" && primaryProgress.remaining <= 0.001 },
                requestedPages = if (activity == "tathbit") minOf(primaryProgress.remaining, plannedDaily) else daily.coerceAtLeast(1.0 / 15.0),
            )
            PlanActivitySnapshot(
                key = activity,
                label = when (activity) { "sard" -> "السرد"; "review" -> "المراجعة"; "tathbit" -> "التثبيت"; else -> "الحفظ" },
                scheduledToday = activeToday,
                lastRecitation = when (activity) {
                    "sard" -> phaseLast ?: globalLast
                    "tathbit" -> SmartPlanActivityRules.latestAnchor(recitations.filter { it.date <= today }, "tathbit")
                    else -> globalLast
                },
                assignment = assignment,
                nextDuty = next,
                needsStart = activity == "sard" && assignmentLast == null && explicitPhaseStart == null,
                targetPages = target,
                routeDirection = SmartPlanActivityRules.routeFor(activity, row.type, row.settings.routeDirection, row.settings.sardRouteDirection),
                extraAssignment = extraAssignment,
            )
        }
    }

    @Volatile private var tathbitRollDate: LocalDate? = null

    /**
     * RC15.2: freezes finished tathbit months and opens the current month's plan. pg_cron runs the
     * same idempotent function daily; this is a best-effort catch-up and never blocks the UI.
     * Returns true only when the server actually created or froze a plan (plans cache refresh).
     */
    private fun rollTathbitMonthsOncePerDay(today: LocalDate, requireRemote: Boolean = false): Boolean {
        if (tathbitRollDate == today) return false
        if (!online()) {
            check(!requireRemote) { "Rollover requires connectivity" }
            return false
        }
        return runCatching {
            val json = rpcObject(withAuthRetry { api.rpc("rc152_roll_tathbit_months", JSONObject()) })
            tathbitRollDate = today
            json.optInt("created") + json.optInt("frozen") > 0
        }.getOrElse { if (requireRemote || it is kotlinx.coroutines.CancellationException) throw it; false }
    }

    /**
     * @param baseInputsFresh RC17: the caller has just refreshed students + plans in this pass, so
     * they are read from cache instead of being fetched a second time (the dashboard used to fetch
     * them twice). Phases/states/recitations still follow [forceRefresh].
     */
    @Volatile private var ineligibleHalaqas: Set<String> = emptySet()

    /** RC27.8: halaqas that are NOT regular halaqat (courses/programs): their students get no smart plan. */
    fun smartPlanIneligibleHalaqaIds(): Set<String> {
        runCatching {
            val arr = table("halaqas", "select=id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on&order=name.asc&limit=200")
            com.mohammedsamir.halaqati.plans.SmartPlanEligibility.ineligibleHalaqaIds(
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { it.optString("id") to it.optString("halaqa_type").takeIf { t -> t.isNotBlank() && t != "null" } },
            )
        }.onSuccess { ineligibleHalaqas = it }
        return ineligibleHalaqas
    }

    fun isSmartPlanEligible(halaqaId: String?): Boolean =
        com.mohammedsamir.halaqati.plans.SmartPlanEligibility.isEligible(halaqaId, ineligibleHalaqas)

    private data class LocalPlanInputs(
        val students: List<Student>, val plans: List<PlanRow>, val phases: List<SmartPlanPhaseRow>,
        val states: List<SmartPlanPhaseStateRow>, val recitations: JSONArray, val events: JSONArray, val ineligible: Set<String>,
        val uncoveredStudentPlans: Set<Pair<String, String>> = emptySet(),
        val localContinuation: Boolean = false,
    )

    private fun evidenceCovers(owner: String, from: String, to: String): Boolean {
        val bounds = cache.get(owner, CACHE_PLAN_RECITATIONS_RANGE)?.split('|') ?: return false
        return bounds.size == 2 && bounds[0] <= from && bounds[1] >= to
    }

    // Phase dates (including student overrides) can precede the parent plan's window.
    private fun planEvidenceStart(today: LocalDate, plans: List<SmartPlanEngine.Plan>,
        phases: List<SmartPlanPhaseRow>, states: List<SmartPlanPhaseStateRow>): String {
        val planTypes = plans.associate { it.id to it.planType }
        val relevant = phases.filter { phase -> phase.status != "archived" && planTypes[phase.planId]?.let {
            (it == "tathbit") == (phase.phaseType == "tathbit")
        } == true }
        val phaseIds = relevant.map { it.id }.toSet()
        val dates = plans.map { it.startDate } + relevant.mapNotNull { runCatching { LocalDate.parse(it.startDate) }.getOrNull() } +
            states.filter { it.phaseId in phaseIds }.mapNotNull { state ->
                state.startDateOverride?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            }
        return (dates.minOrNull()?.let { minOf(today, it.minusMonths(6)) } ?: today).toString()
    }

    private fun localPlanInputs(owner: String, today: LocalDate): LocalPlanInputs? =
        localPlanInputsForDisplay(owner, today, allowLocalContinuation = !online())

    private fun localPlanInputsForDisplay(owner: String, today: LocalDate, allowLocalContinuation: Boolean): LocalPlanInputs? {
        if (cache.get(owner, CACHE_PLAN_EVIDENCE_REPAIRED) != "verified") return null
        if (cache.savedAt(owner, CACHE_STUDENTS) == null) return null
        val students = localStudentsCached(owner).filter { it.status == "active" }
        val plans = cachedPlans(owner) ?: return null
        val enginePlans = plans.mapNotNull { it.toEnginePlan() }
        val bounds = cache.get(owner, CACHE_PLAN_RECITATIONS_RANGE)?.split('|') ?: return null
        if (bounds.size != 2) return null
        val (verifiedFrom, verifiedThrough) = runCatching {
            LocalDate.parse(bounds[0]) to LocalDate.parse(bounds[1])
        }.getOrNull() ?: return null
        if (verifiedFrom > verifiedThrough || verifiedFrom > today) return null
        // A verified, intact local projection remains usable after its last synchronization.
        // Compute for the requested day with durable recitation receipts and pending writes;
        // never extend the server coverage watermark or claim that continuation is server-verified.
        val localContinuation = verifiedThrough < today
        if (localContinuation && !allowLocalContinuation) return null
        val phases = cachedRawEntry(owner, CACHE_PLAN_PHASES)?.second?.let(::phasesFromJson) ?: return null
        val states = cachedRawEntry(owner, CACHE_PLAN_PHASE_STATES)?.second?.let(::phaseStatesFromJson) ?: return null
        val evidence = cachedRawEntry(owner, CACHE_PLAN_RECITATIONS)?.second?.let { runCatching { JSONArray(it) }.getOrNull() }
            ?: cache.restorePlanEvidence(owner, CACHE_PLAN_RECITATIONS, CACHE_PLAN_RECITATIONS_RANGE, CACHE_CORE_HEAD,
                bounds[0], bounds[1]) ?: return null
        val events = cachedPlanEvents(owner) ?: return null
        val exactHalaqas = cachedRawEntry(owner, "table:halaqas:${CORE_HALAQA_QUERY.hashCode()}")?.second
            ?.let { runCatching { JSONArray(it) }.getOrNull() }
        val halaqas = if (exactHalaqas != null && exactHalaqas.length() > 0) {
            exactHalaqas
        } else {
            cachedHalaqasFallback(owner, CORE_HALAQA_QUERY).takeIf { it.length() > 0 } ?: exactHalaqas ?: return null
        }
        val ineligible = com.mohammedsamir.halaqati.plans.SmartPlanEligibility.ineligibleHalaqaIds(
            (0 until halaqas.length()).mapNotNull { halaqas.optJSONObject(it) }.map { it.optString("id") to it.optString("halaqa_type").takeIf { t -> t.isNotBlank() && t != "null" } }
        )
        val eligiblePlans = enginePlans.filter { it.halaqaId !in ineligible }
        val phasesByPlan = phases.groupBy { it.planId }
        val statesByStudent = states.groupBy { it.studentId }
        val uncovered = buildSet {
            students.filter { it.halaqaId !in ineligible }.forEach { student ->
                val engineStudent = SmartPlanEngine.Student(student.id, student.halaqaId.orEmpty(), student.categoryId, student.track)
                SmartPlanEngine.effectivePlans(eligiblePlans, engineStudent, today).forEach { plan ->
                    val planPhases = phasesByPlan[plan.id].orEmpty()
                    val planStates = statesByStudent[student.id].orEmpty()
                    if (bounds[0] > planEvidenceStart(today, listOf(plan), planPhases, planStates))
                        add(student.id to plan.id)
                }
            }
        }
        if (currentUserId() != owner) return null
        return LocalPlanInputs(students, plans, phases, states, evidence, events, ineligible, uncovered, localContinuation)
    }

    /** Scope-bound last-known-good contains no daily duty, health judgement or editable snapshot. */
    fun lastKnownPlanProgress(today: LocalDate = LocalDate.now()): List<PlanMonthlyLastKnown> {
        val owner = currentUserId() ?: return emptyList()
        if (cachedProfile()?.role !in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)) return emptyList()
        return offlineDb.runInTransaction(java.util.concurrent.Callable {
            val scope = cache.get(owner, CACHE_CORE_HEAD)?.let { runCatching { JSONObject(it).optString("scope") }.getOrNull() }
                ?.takeIf { it.isNotBlank() } ?: return@Callable emptyList()
            val saved = cache.get(owner, LAST_GOOD_PLAN_MONTH)?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?: return@Callable emptyList()
            if (saved.optString("scope") != scope || saved.optString("month") != today.withDayOfMonth(1).toString()) return@Callable emptyList()
            val plans = cachedPlans(owner)?.associateBy { it.id } ?: return@Callable emptyList()
            val students = offlineDb.students().all(owner).associateBy { it.id }
            val items = saved.optJSONArray("items") ?: return@Callable emptyList()
            val result = (0 until items.length()).mapNotNull { index ->
                val row = items.optJSONObject(index) ?: return@mapNotNull null
                val plan = plans[row.optString("plan")] ?: return@mapNotNull null
                val student = students[row.optString("student")] ?: return@mapNotNull null
                if (plan.status !in setOf("active", "paused") || plan.updatedAt != row.optString("plan_revision") ||
                    plan.startDate != row.optString("start") || plan.endDate != row.optString("end") ||
                    plan.halaqaId != row.optString("halaqa") || (plan.studentId != null && plan.studentId != student.id) ||
                    student.halaqaId.orEmpty() != row.optString("student_halaqa") ||
                    student.categoryId.orEmpty() != row.optString("category") ||
                    student.track != row.optString("track")) return@mapNotNull null
                val done = row.optDouble("completed")
                val target = row.optDouble("target")
                if (!done.isFinite() || !target.isFinite() || done < 0.0 || target < 0.0) return@mapNotNull null
                PlanMonthlyLastKnown(student.id, student.fullName, student.track, plan.id, plan.title,
                    plan.halaqaId, done, target, saved.optString("day"))
            }
            if (currentUserId() == owner) result else emptyList()
        })
    }

    private fun saveLastKnownPlanProgress(owner: String, today: LocalDate, snapshots: List<PlanSnapshot>) {
        val scope = cache.get(owner, CACHE_CORE_HEAD)?.let { runCatching { JSONObject(it).optString("scope") }.getOrNull() }
            ?.takeIf { it.isNotBlank() } ?: return
        if (cache.get(owner, CACHE_PLAN_EVIDENCE_REPAIRED) != "verified") return
        val items = JSONArray()
        for (snapshot in snapshots) {
            val plan = snapshot.plan
            if (today.toString() !in plan.startDate..plan.endDate) continue
            val phase = snapshot.phaseProgress?.takeIf { snapshot.phase?.phaseType == "sard" }
            items.put(JSONObject().put("student", snapshot.student.id).put("plan", plan.id)
                .put("plan_revision", plan.updatedAt).put("start", plan.startDate).put("end", plan.endDate)
                .put("halaqa", plan.halaqaId).put("student_halaqa", snapshot.student.halaqaId.orEmpty())
                .put("category", snapshot.student.categoryId.orEmpty()).put("track", snapshot.student.track)
                .put("completed", phase?.completedPages ?: snapshot.progress.completed)
                .put("target", phase?.targetPages ?: plan.target))
        }
        cache.put(owner, LAST_GOOD_PLAN_MONTH, JSONObject().put("scope", scope)
            .put("month", today.withDayOfMonth(1).toString()).put("day", today.toString()).put("items", items).toString())
    }

    /** No network and no rollover RPC. Offline continuation is local only, not a verified server projection. */
    fun cachedPlanSnapshots(today: LocalDate = LocalDate.now()): List<PlanSnapshot>? = synchronized(localPlanCalculationLock) {
        val owner = currentUserId() ?: return@synchronized null
        if (planMemoryValid(today, allowLocalContinuation = !online()) && planSnapshotMemoryUncoveredStudentIds.isEmpty()) {
            val state = if (planSnapshotMemoryLocalContinuation) PlanEvidenceState.LocalContinuation else PlanEvidenceState.StaleComplete
            PerfLog.record("plans: memory-hit", 0L)
            return@synchronized planSnapshotMemory.map { it.copy(evidenceState = state) }
        }
        val generation = planSnapshotGeneration.get()
        val inputs = PerfLog.time("plans: local-inputs") { localPlanInputs(owner, today) } ?: return@synchronized null
        if (inputs.uncoveredStudentPlans.isNotEmpty()) return@synchronized null
        if (planSnapshotGeneration.get() != generation) return@synchronized null
        planSnapshotsImpl(today, false, false, inputs, generation)
            .takeIf { currentUserId() == owner && planSnapshotGeneration.get() == generation }
    }

    /** UI only: never publish incomplete or locally continued results as verified projections. */
    fun planSnapshotsForDisplay(today: LocalDate = LocalDate.now(), forceRefresh: Boolean = false): PlanDisplayBatch {
        if (online()) {
            try { return PlanDisplayBatch(planSnapshots(today, forceRefresh), emptySet()) }
            catch (e: Exception) {
                // Only certified local display fallback; other failures and cancellations propagate.
                if (e !is PreservedDeltaCacheException && e !is IncompletePlanEvidenceException) throw e
            }
        }
        return synchronized(localPlanCalculationLock) {
            val owner = currentUserId() ?: throw IncompletePlanEvidenceException()
            if (planMemoryValid(today, allowLocalContinuation = true)) {
                PerfLog.record("plans: display-memory-hit", 0L)
                return@synchronized PlanDisplayBatch(planSnapshotMemory, planSnapshotMemoryUncoveredStudentIds)
            }
            val generation = planSnapshotGeneration.get()
            val inputs = PerfLog.time("plans: local-inputs") {
                localPlanInputsForDisplay(owner, today, allowLocalContinuation = true)
            } ?: throw IncompletePlanEvidenceException()
            val missing = inputs.uncoveredStudentPlans.map { it.first }.toSet()
            // Evaluate selection before filtering: an uncovered individual override must not
            // accidentally fall back to its lower-priority category/group plan.
            val result = planSnapshotsImpl(today, false, false, inputs, generation)
            if (currentUserId() != owner || planSnapshotGeneration.get() != generation) throw IncompletePlanEvidenceException()
            PlanDisplayBatch(result, missing)
        }
    }

    fun planSnapshots(today: LocalDate = LocalDate.now(), forceRefresh: Boolean = false, baseInputsFresh: Boolean = false,
        eventsFresh: Boolean = false): List<PlanSnapshot> {
        val owner = currentUserId() ?: return emptyList()
        if (!forceRefresh) cachedPlanSnapshots(today)?.let {
            if (online()) { scheduleSync(); scheduleMobileCoreRefresh() }
            return it
        }
        if (!online() || listOf("plans", "phases", "states", "events").any { cache.hasBlockingCoreWrites(owner, it) })
            return cachedPlanSnapshots(today) ?: throw IncompletePlanEvidenceException()
        val requestedAt = System.nanoTime()
        return planSnapshotLoadGate.load(owner, today, forceRefresh, { planMemoryValid(today) && currentUserId() == owner }) { refresh ->
            PerfLog.record("plans: shared-load wait", (System.nanoTime() - requestedAt) / 1_000_000L)
            if (currentUserId() != owner) emptyList()
            else PerfLog.time(if (!refresh && planMemoryValid(today)) "planSnapshots (memory)" else "planSnapshots (compute)") {
                planSnapshotsImpl(today, refresh, baseInputsFresh, eventsFresh = eventsFresh)
            }
        }
    }

    private fun planSnapshotsImpl(today: LocalDate, forceRefresh: Boolean, baseInputsFresh: Boolean, local: LocalPlanInputs? = null,
        localGeneration: Long? = null, eventsFresh: Boolean = false): List<PlanSnapshot> {
        val ineligible = local?.ineligible ?: smartPlanIneligibleHalaqaIds()
        val owner = currentUserId()
        val mutationAtStart = localMutationEpoch.value
        val planGenerationAtStart = localGeneration ?: planSnapshotGeneration.get()
        // A server-side repair can change historical associations without changing created_at.
        // The durable verification marker is authoritative; invalidation must re-arm
        // the full repair even when the current account has not changed.
        val refreshEvidence = local == null && online() && owner != null &&
            cache.get(owner, CACHE_PLAN_EVIDENCE_REPAIRED) != "verified"
        val evidenceRefreshStarted = if (refreshEvidence) System.currentTimeMillis() else 0L
        val isLocalContinuation = local?.localContinuation == true
        val uncoveredNow = local?.uncoveredStudentPlans.orEmpty()
        if (!forceRefresh && !refreshEvidence &&
            planMemoryValid(today, allowLocalContinuation = isLocalContinuation) &&
            planSnapshotMemoryLocalContinuation == isLocalContinuation &&
            uncoveredNow.isEmpty() && planSnapshotMemoryUncoveredStudentIds.isEmpty()) {
            if (local == null && online()) scheduleSync()
            val targetState = when {
                isLocalContinuation -> PlanEvidenceState.LocalContinuation
                local != null -> PlanEvidenceState.StaleComplete
                else -> null
            }
            return planSnapshotMemory.filter { it.student.halaqaId !in ineligible && it.plan.halaqaId !in ineligible }
                .map { if (targetState != null) it.copy(evidenceState = targetState) else it }
        }
        val rolled = local == null && today == LocalDate.now(ZoneId.of("Asia/Gaza")) && rollTathbitMonthsOncePerDay(today)
        val students = (local?.students ?: students(forceRefresh = forceRefresh && !baseInputsFresh))
            .filter { it.status == "active" && it.halaqaId !in ineligible }
        val planRows = PerfLog.time("plans: base rows") {
            local?.plans ?: if (refreshEvidence || (forceRefresh && !baseInputsFresh) || rolled) refreshPlans(requireRemote = true) else plans()
        }.filter { it.halaqaId !in ineligible }
            .map { row ->
                // Older servers copied the previous month's range at a Quran boundary. Normalize the
                // read model until the guarded database repair is deployed; never change stored recitations.
                val settings = row.settings
                val anchor = if (settings.continuationAnchorSurah != null && settings.continuationAnchorAyah != null)
                    QuranLocation(settings.continuationAnchorSurah, settings.continuationAnchorAyah) else null
                val route = settings.routeDirection ?: defaultPlanRouteDirection(row.type)
                if (row.type == "tathbit" && settings.tathbitContinuousCycle && anchor != null &&
                    SmartPlanActivityRules.nextLocation(anchor, route) == null) {
                    val next = SmartPlanActivityRules.nextTathbitLocation(anchor, route, true)
                    if (next != null) row.copy(rangeStartSurah = next.surah, rangeStartAyah = next.ayah,
                        rangeStartPage = null, rangeEndPage = null, rangeEndSurah = null, rangeEndAyah = null,
                        settings = settings.copy(memorizationLineKeys = emptyList())) else row
                } else row
            }
        if (local == null && owner != null && listOf(CACHE_STUDENTS, CACHE_PLANS).any { cache.savedAt(owner, it) == null })
            throw IncompletePlanEvidenceException()
        if (students.isEmpty() || planRows.isEmpty()) return emptyList()
        val phaseRows = PerfLog.time("plans: phases") { local?.phases ?: planPhases(forceRefresh = forceRefresh || refreshEvidence, requireRemote = forceRefresh || refreshEvidence) }
        val phaseStates = PerfLog.time("plans: states") { local?.states ?: planPhaseStates(forceRefresh = forceRefresh || refreshEvidence, requireRemote = forceRefresh || refreshEvidence) }
        if (local == null && owner != null && listOf(CACHE_PLAN_PHASES, CACHE_PLAN_PHASE_STATES).any { cache.savedAt(owner, it) == null })
            throw IncompletePlanEvidenceException()
        val phasesByPlan = phaseRows.groupBy { it.planId }
        val phaseStatesByStudent = phaseStates.groupBy { it.studentId }

        val enginePlansById = planRows.mapNotNull { row -> row.toEnginePlan()?.let { row.id to it } }.toMap()
        if (enginePlansById.isEmpty()) return emptyList()

        // RC11 needs the previous Sard anchor even when it belongs to the prior monthly plan.
        // Pull a bounded six-month history, then strictly scope progress to the active plan/phase below.
        val start = planEvidenceStart(today, enginePlansById.values.toList(), phaseRows, phaseStates)
        val end = today.toString()
        val recitations = PerfLog.time("plans: recitation evidence") {
            planRecitations(start, end, forceRefresh || refreshEvidence, evidenceRefreshStarted = evidenceRefreshStarted, cachedOnlyRows = local?.recitations, requireCompleteEvidence = true)
        }
        // v2.30 Performance Core parity: filter once, then every plan works on the student's
        // short recitation list instead of rescanning thousands of rows per card.
        val recitationsByStudent = recitations.groupBy { it.studentId }
        val events = PerfLog.time("plans: events") { planEvents(forceRefresh && !eventsFresh || refreshEvidence, local?.events, requireRemote = local == null && (forceRefresh && !eventsFresh || refreshEvidence)) }
        if (local == null && owner != null && cache.savedAt(owner, CACHE_PLAN_EVENTS) == null)
            throw IncompletePlanEvidenceException()
        val rowsById = planRows.associateBy { it.id }
        val generationAtCompute = planSnapshotGeneration.get()
        val previousMemo = planMemo
        val evidenceState = when {
            local?.localContinuation == true -> PlanEvidenceState.LocalContinuation
            local == null && online() -> PlanEvidenceState.Complete
            else -> PlanEvidenceState.StaleComplete
        }
        val nextMemo = linkedMapOf<Pair<String, String>, PlanMemoValue>()
        val diskMemoKeys = linkedSetOf<String>()
        val diskMemoWrites = linkedMapOf<String, String>()

        val result = PerfLog.time("plans: engine only") { buildList {
            students.forEach { student ->
                val engineStudent = SmartPlanEngine.Student(
                    id = student.id,
                    halaqaId = student.halaqaId.orEmpty(),
                    categoryId = student.categoryId,
                    track = student.track,
                )
                val studentRecitations = recitationsByStudent[student.id].orEmpty().filter { it.date <= today }
                SmartPlanEngine.effectivePlans(enginePlansById.values.toList(), engineStudent, today)
                    .forEach planLoop@ { enginePlan ->
                        if ((student.id to enginePlan.id) in local?.uncoveredStudentPlans.orEmpty()) return@planLoop
                        val row = rowsById[enginePlan.id] ?: return@planLoop
                        val candidatePhaseRows = phasesByPlan[enginePlan.id].orEmpty().filter { ph ->
                            // RC15.1: a tathbit plan never runs hifz/sard phases (legacy rows from a track switch).
                            if (row.type == "tathbit") ph.phaseType == "tathbit" else ph.phaseType != "tathbit"
                        }
                        val candidatePhases = candidatePhaseRows.mapNotNull { it.toEnginePhase() }
                        val studentPhaseStates = phaseStatesByStudent[student.id].orEmpty()
                            .filter { state -> candidatePhaseRows.any { it.id == state.phaseId } }
                        val planEvents = events[enginePlan.id].orEmpty().filter { it.date == null || it.date <= today }
                        val memoId = student.id to enginePlan.id
                        val memoKey = PlanMemoKey(owner.orEmpty(), today, student, row,
                            candidatePhaseRows.map { it.toString() }, studentPhaseStates.map { it.toString() },
                            studentRecitations, planEvents)
                        val diskKey = PlanSnapshotCodec.key(student.id, enginePlan.id)
                        diskMemoKeys.add(diskKey)
                        val existing = previousMemo[memoId]
                        if (existing != null && existing.key == memoKey) {
                            val qualified = existing.snapshot.copy(evidenceState = evidenceState,
                                displayPhases = candidatePhaseRows, displayPhaseStates = studentPhaseStates)
                            add(qualified)
                            nextMemo[memoId] = PlanMemoValue(memoKey, qualified)
                            return@planLoop
                        }
                        val inputHash = owner?.let { account -> runCatching {
                            PlanSnapshotCodec.inputHash(account, today, student, row, candidatePhaseRows, studentPhaseStates, studentRecitations, planEvents)
                        }.getOrNull() }
                        val disk = if (owner != null && inputHash != null) runCatching {
                            PlanSnapshotCodec.read(cache.get(owner, diskKey), inputHash, today, student, enginePlan.id, candidatePhaseRows, studentPhaseStates)
                        }.getOrNull() else null
                        if (disk != null) {
                            val qualified = disk.copy(evidenceState = evidenceState,
                                displayPhases = candidatePhaseRows, displayPhaseStates = studentPhaseStates)
                            add(qualified)
                            nextMemo[memoId] = PlanMemoValue(memoKey, qualified)
                            return@planLoop
                        }
                        val enginePhaseStates = studentPhaseStates.map { state ->
                            SmartPlanPhaseEngine.StudentState(
                                phaseId = state.phaseId,
                                studentId = state.studentId,
                                status = state.status,
                                targetPagesOverride = state.targetPagesOverride,
                                startDateOverride = state.startDateOverride?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                                endDateOverride = state.endDateOverride?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                                frozenCompletedPages = state.frozenCompletedPages,
                                frozenTargetPages = state.frozenTargetPages,
                                carriedShortfallPages = state.carryShortfallPages,
                                completionPercent = state.completionPercent,
                            )
                        }
                        val activePhaseEngine = SmartPlanPhaseEngine.effectiveActivePhase(candidatePhases, enginePhaseStates, student.id, today)
                        // RC19: only a genuinely active phase may drive the current card/assignment.
                        // contextPhase is useful for history, but using a future Sard phase as the
                        // current phase made October show “مرحلة السرد” before 23 October whenever
                        // a stale Hifz state was marked completed. Keep the parent plan visible instead.
                        val activePhase = activePhaseEngine?.let { active -> candidatePhaseRows.firstOrNull { it.id == active.id } }
                        val activePhaseState = activePhase?.let { phase -> studentPhaseStates.firstOrNull { it.phaseId == phase.id } }
                        val (phaseRowForUi, phaseAwareEnginePlan) = phaseAwarePlan(
                            row, enginePlan, activePhase, activePhaseState, activePhaseEngine,
                            studentRecitations = studentRecitations,
                        )
                        val normalizedRow = phaseRowForUi.copy(
                            settings = phaseRowForUi.settings.copy(
                                memorizationLineKeys = phaseAwareEnginePlan.settings.memorizationLineKeys,
                                routeDirection = phaseAwareEnginePlan.settings.routeDirection,
                            ),
                        )
                        val progressRecitations = studentRecitations.filter { rec ->
                            val inEffectiveDates = rec.date >= (phaseAwareEnginePlan.evidenceStartDate ?: phaseAwareEnginePlan.startDate) &&
                                rec.date <= (phaseAwareEnginePlan.evidenceEndDate ?: phaseAwareEnginePlan.endDate) && rec.date <= today
                            val activityMatches = recitationMatchesPlanType(phaseAwareEnginePlan.planType, rec.activityType)
                            inEffectiveDates && activityMatches &&
                                (activePhase == null || rec.taggedPhaseId == null || rec.taggedPhaseId == activePhase.id)
                        }.map { rec ->
                            // RC12.1: a matching phase_id is authoritative. Legacy/imported JSON may
                            // carry a null/stale smart_plan_id; do not let that shadow the real phase FK.
                            if (activePhase != null && rec.taggedPhaseId == activePhase.id) rec.copy(taggedPlanId = phaseAwareEnginePlan.id) else rec
                        }
                        val rawProgress = SmartPlanEngine.calculateProgress(
                            plan = phaseAwareEnginePlan,
                            studentId = student.id,
                            recitations = progressRecitations,
                            events = planEvents,
                            today = today,
                        )
                        val phaseProgress = activePhaseEngine?.let { phase ->
                            val state = enginePhaseStates.firstOrNull { it.phaseId == phase.id }
                            SmartPlanPhaseEngine.progress(phase, rawProgress.completed, today, state)
                        }
                        // Activity anchors intentionally see bounded history so Sard can resume from the
                        // previous monthly Sard anchor without counting that history toward this phase.
                        // RC11 phaseProgress is passed into Sard assignment generation so the actual ward,
                        // not only the UI hint, follows equal/flexible rebalancing.
                        val activities = activitySnapshotsForPlan(
                            normalizedRow,
                            phaseAwareEnginePlan,
                            student,
                            studentRecitations,
                            rawProgress,
                            today,
                            activePhase,
                            activePhaseState,
                            phaseProgress,
                        )
                        val hifzActivity = activities.firstOrNull { it.key == "hifz" }
                        val sardActivity = activities.firstOrNull { it.key == "sard" }
                        val tathbitActivity = activities.firstOrNull { it.key == "tathbit" }
                        val progress = when {
                            phaseAwareEnginePlan.planType == "hifz" && rawProgress.assignment.kind == "hifz" && hifzActivity?.assignment != null -> rawProgress.copy(assignment = hifzActivity.assignment)
                            phaseAwareEnginePlan.planType == "sard" && sardActivity?.assignment != null -> rawProgress.copy(assignment = sardActivity.assignment)
                            phaseAwareEnginePlan.planType == "tathbit" && !rawProgress.assignment.blockedByRetry -> {
                                val duty = tathbitActivity?.assignment
                                if (duty != null) rawProgress.copy(assignment = duty, nextPage = duty.startPage)
                                else rawProgress.copy(assignment = rawProgress.assignment.copy(pages = 0.0, startPage = null, endPage = null, lineKeys = emptyList(), exactRange = null), nextPage = null)
                            }
                            else -> rawProgress
                        }.let { p ->
                            // Do not let a stale raw plan manufacture another hifz duty after a
                            // passing terminal anchor. This is route completion, not khatm approval.
                            val last = hifzActivity?.lastRecitation
                            val anchor = if (last?.endSurah != null && last.endAyah != null)
                                QuranLocation(last.endSurah, last.endAyah) else null
                            val route = SmartPlanActivityRules.routeFor("hifz", normalizedRow.type,
                                normalizedRow.settings.routeDirection, normalizedRow.settings.sardRouteDirection)
                            if (phaseAwareEnginePlan.planType == "hifz" && p.assignment.kind == "hifz" &&
                                !p.assignment.blockedByRetry && anchor != null &&
                                SmartPlanActivityRules.reachedActivityEnd(anchor, "hifz", route)) {
                                p.copy(assignment = p.assignment.copy(pages = 0.0, startPage = null, endPage = null, lineKeys = emptyList(), exactRange = null), nextPage = null)
                            } else p
                        }.let { p ->
                            // RC52: today's ward must never start at or before the last passing recitation's end
                            // (Rabah recited 21:90-99 yet the ward read 21:91-101).
                            guardAssignmentAfterLastRecitation(normalizedRow, phaseAwareEnginePlan, studentRecitations, p, today)
                        }
                        val last = when (phaseAwareEnginePlan.planType) {
                            "hifz" -> hifzActivity?.lastRecitation
                            "sard" -> sardActivity?.lastRecitation
                            "tathbit" -> tathbitActivity?.lastRecitation
                            else -> progressRecitations
                                .asSequence()
                                .filter { recitationMatchesPlanType(phaseAwareEnginePlan.planType, it.activityType) }
                                .filter { it.date <= today }
                                .maxWithOrNull(compareBy<SmartPlanEngine.Recitation> { it.date }.thenBy { SardAnchorResolver.parseInstant(it.createdAt) }.thenBy { it.createdAt })
                        }
                        val week = smartPlanWeekRequirement(phaseAwareEnginePlan, progress, today)
                        val next = when (phaseAwareEnginePlan.planType) {
                            "hifz" -> hifzActivity?.nextDuty
                            "sard" -> sardActivity?.nextDuty
                            "tathbit" -> tathbitActivity?.nextDuty
                            else -> smartPlanNextDuty(phaseAwareEnginePlan, student.id, studentRecitations, planEvents, today)
                        }
                        val weeklyTargetOverride = when (phaseAwareEnginePlan.planType) {
                            // RC44: the weekly tile of a hifz plan comes from the plan itself, not from the student weekly target.
                            "hifz" -> null
                            "review", "tathbit" -> student.targetReviewPagesWeekly
                            else -> null
                        }
                        val coreState = SmartPlanCoreStateEngine.build(
                            plan = phaseAwareEnginePlan,
                            progress = progress,
                            recitations = progressRecitations,
                            today = today,
                            weeklyTargetOverride = weeklyTargetOverride,
                        )
                        val snapshot = PlanSnapshot(
                            plan = normalizedRow,
                            student = student,
                            progress = progress,
                            phase = activePhase,
                            phaseState = activePhaseState,
                            phaseProgress = phaseProgress,
                            lastRecitation = last,
                            weekRequirement = week,
                            nextDuty = next,
                            activities = activities,
                            coreState = coreState,
                            recordedPhasePages = candidatePhaseRows.filter { it.status != "archived" }.associate { phase ->
                                val state = studentPhaseStates.firstOrNull { it.phaseId == phase.id }
                                val (_, evidencePlan) = phaseAwarePlan(row, enginePlan, phase, state, studentRecitations = studentRecitations)
                                val records = studentRecitations.filter { it.date <= today &&
                                    recitationMatchesPlanType(phase.phaseType, it.activityType) &&
                                    (it.taggedPhaseId == phase.id || it.taggedPhaseId == null && (it.taggedPlanId == null || it.taggedPlanId == enginePlan.id))
                                }.map { if (it.taggedPhaseId == phase.id) it.copy(taggedPlanId = enginePlan.id) else it }
                                phase.id to SmartPlanEngine.recordedPages(evidencePlan, student.id, records)
                            },
                        )
                        val qualified = snapshot.copy(evidenceState = evidenceState,
                                displayPhases = candidatePhaseRows, displayPhaseStates = studentPhaseStates)
                        add(qualified)
                        nextMemo[memoId] = PlanMemoValue(memoKey, qualified)
                        if (inputHash != null) runCatching { PlanSnapshotCodec.write(inputHash, snapshot) }
                            .onSuccess { diskMemoWrites[diskKey] = it }
                    }
            }
        }.sortedWith(
            compareBy<PlanSnapshot> { healthPriority(it.progress.health) }
                .thenByDescending { it.progress.behindBy }
                .thenBy { it.student.fullName },
        )
        }
        if (currentUserId() != owner) return emptyList()
        if (localMutationEpoch.value == mutationAtStart && planSnapshotGeneration.get() == generationAtCompute &&
            (local == null || generationAtCompute == planGenerationAtStart)) {
            val uncoveredStudents = local?.uncoveredStudentPlans.orEmpty().map { it.first }.toSet()
            planSnapshotMemoryOwner = owner
            planSnapshotMemoryAt = System.currentTimeMillis()
            planMemo = nextMemo
            planSnapshotMemory = result
            planSnapshotMemoryGeneration = generationAtCompute
            planSnapshotMemoryDate = today
            planSnapshotMemoryLocalContinuation = local?.localContinuation == true
            planSnapshotMemoryUncoveredStudentIds = uncoveredStudents
            planSnapshotMemoryStamp = owner?.let(::localPlanMemoryStamp)
            if (owner != null && currentUserId() == owner && planSnapshotGeneration.get() == generationAtCompute) runCatching {
                if (uncoveredStudents.isEmpty()) {
                    cache.commitPlanMemos(owner, PlanSnapshotCodec.PREFIX, diskMemoKeys, diskMemoWrites)
                }
                // Independent of the day/hash-bound PlanSnapshotCodec. Never save a daily duty or LocalContinuation here.
                if (local?.localContinuation != true && uncoveredStudents.isEmpty() &&
                    (local != null || listOf(CACHE_STUDENTS, CACHE_PLANS, CACHE_PLAN_PHASES, CACHE_PLAN_PHASE_STATES,
                        CACHE_PLAN_EVENTS, CACHE_PLAN_RECITATIONS, CACHE_PLAN_RECITATIONS_RANGE).all { cache.savedAt(owner, it) != null })) {
                    saveLastKnownPlanProgress(owner, today, result)
                }
            }
        }
        if (currentUserId() != owner || planSnapshotGeneration.get() != generationAtCompute || localMutationEpoch.value != mutationAtStart ||
            (local != null && planGenerationAtStart != generationAtCompute)) throw IncompletePlanEvidenceException()
        return result
    }

    /**
     * RC52: a hifz ward that begins at or before the end of the student's latest passing hifz recitation is stale
     * (engine line coverage vs. real recitation ranges can disagree). Re-anchor it right after that recitation.
     */
    private fun guardAssignmentAfterLastRecitation(
        row: PlanRow,
        plan: SmartPlanEngine.Plan,
        recitations: List<SmartPlanEngine.Recitation>,
        progress: SmartPlanEngine.Progress,
        today: LocalDate,
    ): SmartPlanEngine.Progress {
        val a = progress.assignment
        if (plan.planType != "hifz" || a.kind != "hifz" || a.blockedByRetry || a.lineKeys.isEmpty() || a.pages <= 0.0) return progress
        return runCatching {
            val passing = recitations.filter { it.date <= today && SmartPlanEngine.isPassing(it, plan) }
            val last = SmartPlanActivityRules.latestAnchor(passing, "hifz") ?: return@runCatching progress
            val lastEnd = QuranLocation(last.endSurah ?: return@runCatching progress, last.endAyah ?: return@runCatching progress)
            val (start, _) = a.exactRange ?: QuranCore.engine().endpointsForLineKeys(a.lineKeys) ?: return@runCatching progress
            val route = SmartPlanActivityRules.routeFor("hifz", row.type, row.settings.routeDirection, row.settings.sardRouteDirection)
            val reverse = route == "reverse_surahs_forward_ayahs"
            fun key(l: QuranLocation): Long = (if (reverse) (200 - l.surah) else l.surah).toLong() * 1000L + l.ayah
            if (key(start) > key(lastEnd)) return@runCatching progress
            val fixed = activityAssignmentFromAnchor(
                row = row, plan = plan, recitations = passing, activity = "hifz", requestedPages = a.pages,
            ) ?: return@runCatching progress
            progress.copy(assignment = fixed)
        }.getOrDefault(progress)
    }

    private fun recitationMatchesPlanType(planType: String, activityType: String): Boolean = when (planType) {
        "hifz" -> activityType in setOf("new_hifz", "hifz")
        "review" -> activityType in setOf("review", "review_near", "review_far")
        "sard" -> activityType == "sard"
        "tathbit" -> activityType in setOf("tathbit", "review_far")
        else -> false
    }

    private fun smartPlanWeekRequirement(
        plan: SmartPlanEngine.Plan,
        progress: SmartPlanEngine.Progress,
        today: LocalDate,
    ): PlanWeekRequirement {
        val weekEnd = today.plusDays(6)
        val weekDays = SmartPlanEngine.planDates(plan, today, weekEnd).size
        val futureDays = SmartPlanEngine.planDates(plan, today, plan.endDate).size
        var amount = min(
            progress.remaining,
            weekDays * progress.originalDaily + if (futureDays > 0) progress.deficit * weekDays / futureDays else 0.0,
        )
        if (plan.rangeStartPage != null && amount > 0.0) amount = min(progress.remaining, ceil(amount))
        val startPage = if (progress.assignment.blockedByRetry || progress.assignment.milestone != null) {
            progress.assignment.startPage
        } else progress.nextPage
        val endPage = if (startPage != null && amount > 0.0) {
            val steps = maxOf(1, ceil(amount).toInt()) - 1
            val descendingPages = plan.rangeStartPage != null && plan.rangeEndPage != null && plan.rangeStartPage > plan.rangeEndPage
            if (descendingPages) maxOf(plan.rangeEndPage ?: 1, startPage - steps)
            else min(plan.rangeEndPage ?: 604, startPage + steps)
        } else null
        return PlanWeekRequirement(SmartPlanEngine.round(amount), startPage, endPage)
    }

    private fun smartPlanNextDuty(
        plan: SmartPlanEngine.Plan,
        studentId: String,
        recitations: List<SmartPlanEngine.Recitation>,
        events: List<SmartPlanEngine.Event>,
        today: LocalDate,
    ): PlanNextDuty? {
        val candidates = SmartPlanEngine.planDates(plan, today.plusDays(1), plan.endDate).take(4)
        for (date in candidates) {
            val progress = SmartPlanEngine.calculateProgress(plan, studentId, recitations, events, date)
            val assignment = progress.assignment
            val milestone = assignment.milestone
            if (milestone != null) {
                // RC8.3: the milestone/test remains visible as its own requirement, while
                // "next duty" must tell the teacher what Quran range follows after approval.
                val afterApproval = SmartPlanEngine.calculateProgress(
                    plan = plan,
                    studentId = studentId,
                    recitations = recitations,
                    events = events + SmartPlanEngine.Event(type = "milestone_approved", milestoneKey = milestone.key),
                    today = date,
                ).assignment
                if (afterApproval.pages > 0.001 || afterApproval.blockedByRetry || afterApproval.lineKeys.isNotEmpty()) {
                    return PlanNextDuty(date, afterApproval)
                }
                continue
            }
            if (progress.dailyTarget > 0.001 || assignment.pages > 0.001 || assignment.blockedByRetry || assignment.lineKeys.isNotEmpty()) {
                return PlanNextDuty(date, assignment)
            }
        }
        return null
    }

    private fun planRecitations(from: String, to: String, forceRefresh: Boolean = false, evidenceRefreshStarted: Long = 0L, cachedOnlyRows: JSONArray? = null, requireCompleteEvidence: Boolean = false): List<SmartPlanEngine.Recitation> {
        val owner = currentUserId()
        var arr: JSONArray? = cachedOnlyRows
        if (cachedOnlyRows == null && !forceRefresh && owner != null && evidenceCovers(owner, from, to)) {
            arr = PerfLog.time("recitations: disk and JSON") {
                cache.get(owner, CACHE_PLAN_RECITATIONS, maxAge = null)?.let { runCatching { JSONArray(it) }.getOrNull() }
                    ?: cache.restorePlanEvidence(owner, CACHE_PLAN_RECITATIONS, CACHE_PLAN_RECITATIONS_RANGE, CACHE_CORE_HEAD, from, to)
            }
        }
        val planRecCols = "select=id,session_id,student_id,phase_id,plan_id,activity_type,input_method,start_surah,start_ayah,end_surah,end_ayah,start_page,end_page,pages_count,evaluation,mistakes,prompts," +
            "selection_data,created_at,sessions!inner(session_date,status)"
        // RC27.39: the cached history never expired, so recitations saved by another teacher/device (or already pushed from
        // this phone) did not show on the Smart Plan until the next full refresh. Pull only the last 3 days and merge by id.
        if (cachedOnlyRows == null && !forceRefresh && owner != null && arr != null && online() && System.currentTimeMillis() - planRecDeltaAt > 30_000L) {
            val since = java.time.Instant.now().minus(java.time.Duration.ofDays(3)).toString()
            val merged = PerfLog.time("recitations: network delta") {
                runCatching {
                    mobileDeltaRows("plan_recitations", from, to) {
                        // Legacy server compatibility only; the new RPC also detects updates and removals.
                        val delta = withAuthRetry {
                            api.select("recitation_entries",
                                "$planRecCols&created_at=gte.$since&sessions.session_date=gte.$from&sessions.session_date=lte.$to&order=created_at.asc&limit=3000")
                        }
                        val byRowId = linkedMapOf<String, JSONObject>()
                        val base = arr ?: JSONArray()
                        for (i in 0 until base.length()) base.optJSONObject(i)?.let { byRowId[it.optString("id")] = it }
                        for (i in 0 until delta.length()) delta.optJSONObject(i)?.let { byRowId[it.optString("id")] = it }
                        JSONArray().apply { byRowId.values.forEach { put(it) } }
                    }
                }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; null }
            }
            if (merged != null) publishDeltaRead(merged) { rows ->
                planRecDeltaAt = System.currentTimeMillis()
                arr = rows
                if (cache.storeEvidenceWindow(owner, CACHE_PLAN_RECITATIONS, rows.toString(), CACHE_PLAN_RECITATIONS_RANGE, "$from|$to")) invalidatePlanSnapshotMemory()
            }
        }
        if (arr == null && owner != null && online()) {
            val read = PerfLog.time("recitations: network full") {
                runCatching {
                    val query = "$planRecCols&sessions.session_date=gte.$from&sessions.session_date=lte.$to&order=created_at.desc&limit=$PLAN_RECITATION_CEILING"
                    mobileDeltaRows("plan_recitations", from, to) { QueryWindowRules.oldestFirst(withAuthRetry { api.select("recitation_entries", query) }) }
                }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; null }
            }
            if (read != null) publishDeltaRead(read) { rows ->
                arr = rows
                if (cache.storeEvidenceWindow(owner, CACHE_PLAN_RECITATIONS, rows.toString(), CACHE_PLAN_RECITATIONS_RANGE, "$from|$to")) invalidatePlanSnapshotMemory()
                planRecDeltaAt = System.currentTimeMillis()
                // The one-time repair is complete only after all input caches were refreshed in this pass.
                if (evidenceRefreshStarted > 0 && currentUserId() == owner &&
                    listOf(CACHE_PLANS, CACHE_PLAN_PHASES, CACHE_PLAN_PHASE_STATES).all {
                        (cache.savedAt(owner, it) ?: 0L) >= evidenceRefreshStarted
                    }) {
                    cache.put(owner, CACHE_PLAN_EVIDENCE_REPAIRED, "verified")
                }
            }
        }
        if (arr == null && owner != null && (!requireCompleteEvidence || evidenceCovers(owner, from, to))) {
            arr = cache.get(owner, CACHE_PLAN_RECITATIONS, maxAge = null)?.let { runCatching { JSONArray(it) }.getOrNull() }
        }
        // Never compute/persist a zero-progress plan from unavailable evidence.
        // Other historical callers retain their existing best-effort behavior.
        if (requireCompleteEvidence && arr == null) {
            throw IncompletePlanEvidenceException()
        }
        return PerfLog.time("recitations: decode and local overlay") {
        val sessionsById = owner?.let { cachedSessions(it, maxAge = null) }.orEmpty().associateBy { it.id }
        val byId = linkedMapOf<String, SmartPlanEngine.Recitation>()
        fun toEngine(row: JSONObject, fallbackDate: String? = null): SmartPlanEngine.Recitation? {
            if (row.optJSONObject("sessions")?.optString("status") == "cancelled") return null
            val dateText = row.optJSONObject("sessions")?.optString("session_date")
                ?.takeIf { it.isNotBlank() }
                ?: fallbackDate
                ?: row.optString("smart_plan_date").takeIf { it.isNotBlank() }
                ?: return null
            val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: return null
            val selection = row.optJSONObject("selection_data") ?: JSONObject()
            val lines = selection.optJSONArray("qcf_line_keys")?.let { a ->
                (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) }
            }.orEmpty()
            return SmartPlanEngine.Recitation(
                id = row.optString("id"),
                studentId = row.optString("student_id"),
                activityType = row.optString("activity_type"),
                date = date,
                startPage = nullablePage(row, "start_page"),
                endPage = nullablePage(row, "end_page"),
                startSurah = if (!row.has("start_surah") || row.isNull("start_surah")) null else row.optInt("start_surah").takeIf { it in 1..114 },
                startAyah = if (!row.has("start_ayah") || row.isNull("start_ayah")) null else row.optInt("start_ayah").takeIf { it > 0 },
                endSurah = if (!row.has("end_surah") || row.isNull("end_surah")) null else row.optInt("end_surah").takeIf { it in 1..114 },
                endAyah = if (!row.has("end_ayah") || row.isNull("end_ayah")) null else row.optInt("end_ayah").takeIf { it > 0 },
                pagesCount = com.mohammedsamir.halaqati.quran.RecitationParityRules.effectivePages(row.optDouble("pages_count", 0.0), lines),
                evaluation = row.optString("evaluation").ifBlank { null },
                mistakes = row.optInt("mistakes", 0),
                prompts = row.optInt("prompts", 0),
                taggedPlanId = row.optNullableString("plan_id")
                    ?: selection.optNullableString("smart_plan_id")
                    ?: selection.optNullableString("plan_id"),
                taggedPhaseId = row.optNullableString("phase_id")
                    ?: selection.optNullableString("smart_plan_phase_id"),
                qcfLineKeys = lines,
                createdAt = row.optString("created_at"),
                inputMethod = row.optString("input_method").ifBlank { selection.optString("input_method") },
                traversal = selection.optNullableString("quran_traversal_direction"),
                quranSegments = selection.optJSONArray("quran_segments")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
            )
        }
        // Take the latest projection, receipts and pending mutations from one Room
        // snapshot, so a concurrent pull cannot retire an ack between our reads.
        val overlays = owner?.let { account ->
            offlineDb.runInTransaction(java.util.concurrent.Callable {
                val durable = if (evidenceCovers(account, from, to))
                    cache.get(account, CACHE_PLAN_RECITATIONS)?.let { runCatching { JSONArray(it) }.getOrNull() } else null
                Triple(durable, cache.planAckEntries(account), queue.snapshot(account, 1501))
            })
        }
        if (requireCompleteEvidence && (overlays?.third?.size ?: 0) > 1500)
            error("توجد عمليات محلية كثيرة لم تكتمل؛ تعذر التحقق من الإنجاز")
        val source = overlays?.first ?: arr ?: JSONArray()
        for (index in 0 until source.length()) {
            val row = source.optJSONObject(index) ?: continue
            val rec = toEngine(row) ?: continue
            if (rec.id.isNotBlank() && rec.date.toString() >= from && rec.date.toString() <= to) byId[rec.id] = rec
        }
        // A confirmed upload remains a durable local receipt until a later verified
        // delta acknowledges that exact row (or replaces it with newer server evidence).
        overlays?.second?.forEach { entry ->
                val ack = JSONObject(entry.jsonValue)
                val id = ack.optString("id")
                if (ack.optBoolean("deleted")) byId.remove(id)
                else {
                    val row = ack.optJSONObject("row") ?: return@forEach
                    val rec = toEngine(row, ack.optString("date").takeIf { it.isNotBlank() })
                        ?: return@forEach
                    if (rec.date.toString() in from..to) byId[rec.id] = rec
                    else byId.remove(id)
                }
        }
        // Pending/conflicting local edits take precedence over the acknowledged base.
        (overlays?.third ?: emptyList()).forEach { item ->
            val dedupe = item.dedupe.orEmpty()
            if (dedupe.startsWith("recitation-delete:")) {
                val recitationId = dedupe.substringAfterLast(':')
                if (recitationId.isNotBlank()) byId.remove(recitationId)
                return@forEach
            }
            if (!dedupe.startsWith("recitation:")) return@forEach
            val body = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
            val sessionDate = sessionsById[body.optString("session_id")]?.date
            val rec = toEngine(body, sessionDate) ?: return@forEach
            if (rec.date.toString() < from || rec.date.toString() > to) return@forEach
            if (rec.id.isNotBlank()) byId[rec.id] = rec
        }
        byId.values.sortedWith(compareBy<SmartPlanEngine.Recitation> { it.date }.thenBy { SardAnchorResolver.parseInstant(it.createdAt) }.thenBy { it.createdAt })
        }
    }

    private fun cachedPlanEvents(owner: String): JSONArray? =
        cachedRawEntry(owner, CACHE_PLAN_EVENTS)?.second?.let { runCatching { JSONArray(it) }.getOrNull() }

    private fun planEvents(forceRefresh: Boolean = false, cachedOnlyRows: JSONArray? = null, requireRemote: Boolean = false): Map<String, List<SmartPlanEngine.Event>> {
        check(!requireRemote || online()) { "Remote plan refresh requires connectivity" }
        val owner = currentUserId()
        val cached = cachedOnlyRows ?: owner?.let(::cachedPlanEvents)
        var arr = cached ?: JSONArray()
        val blocked = owner != null && cache.hasBlockingCoreWrites(owner, "events")
        check(!requireRemote || !blocked) { "Local edits awaiting plan sync" }
        if (!blocked && cachedOnlyRows == null && (forceRefresh || cached == null) && online()) {
            runCatching {
                mobileDeltaRows("events") { withAuthRetry {
                    api.select(
                        "smart_plan_events",
                        "select=client_event_id,plan_id,phase_id,student_id,event_type,payload,event_date,created_at&order=created_at.desc&limit=$PLAN_RECITATION_CEILING",
                    ).let(QueryWindowRules::oldestFirst)
                } }
            }.onSuccess { read ->
                publishDeltaRead(read) { remote ->
                    arr = remote
                    if (cache.putCoreProjection(read.owner, CACHE_PLAN_EVENTS, remote.toString(), true, dataset = "events")) invalidatePlanSnapshotMemory()
                }
            }.onFailure { if (requireRemote || it is kotlinx.coroutines.CancellationException) throw it }
        }

        val rowsByIdentity = linkedMapOf<String, JSONObject>()
        fun addRow(row: JSONObject) {
            val planId = row.optString("plan_id")
            if (planId.isBlank()) return
            val payload = row.optJSONObject("payload") ?: JSONObject()
            val milestone = payload.optString("milestone_key").ifBlank { payload.optString("key") }
            val identity = row.optString("client_event_id").ifBlank {
                listOf(planId, row.optString("student_id"), row.optString("event_type"), milestone, row.optString("event_date")).joinToString("|")
            }
            rowsByIdentity[identity] = row
        }
        for (index in 0 until arr.length()) arr.optJSONObject(index)?.let(::addRow)
        queueSnapshot(2000).forEach { item ->
            if (!item.dedupe.orEmpty().startsWith("plan-event:")) return@forEach
            item.body?.let { runCatching { JSONObject(it) }.getOrNull() }?.let(::addRow)
        }

        val output = linkedMapOf<String, MutableList<SmartPlanEngine.Event>>()
        rowsByIdentity.values.forEach { row ->
            val planId = row.optString("plan_id")
            val payload = row.optJSONObject("payload") ?: JSONObject()
            val pages = when {
                payload.has("pages") -> payload.optDouble("pages", 0.0)
                payload.has("delta_pages") -> payload.optDouble("delta_pages", 0.0)
                payload.has("value") -> payload.optDouble("value", 0.0)
                else -> 0.0
            }
            val milestone = payload.optString("milestone_key").ifBlank { payload.optString("key") }.ifBlank { null }
            output.getOrPut(planId) { mutableListOf() } += SmartPlanEngine.Event(
                type = row.optString("event_type"),
                pages = pages,
                milestoneKey = milestone,
                date = row.optString("event_date").takeIf { it.isNotBlank() }?.let { raw -> runCatching { LocalDate.parse(raw) }.getOrNull() },
            )
        }
        return output
    }

    private fun defaultPlanRouteDirection(planType: String): String = when (planType) {
        "hifz" -> "reverse_surahs_forward_ayahs" // الناس إلى البقرة
        "tathbit", "review" -> "forward_surahs_forward_ayahs" // البقرة إلى الناس
        else -> "forward_surahs_forward_ayahs"
    }

    private fun planTraversalDirection(routeDirection: String?): QuranTraversalDirection = when (routeDirection) {
        "reverse_surahs_forward_ayahs" -> QuranTraversalDirection.REVERSE_SURAH_ORDER
        "forward_surahs_forward_ayahs" -> QuranTraversalDirection.FORWARD_QURAN
        else -> QuranTraversalDirection.AUTO_BY_ACTIVITY
    }

    private fun canonicalPlanLineKeys(row: PlanRow): List<String> {
        val stored = row.settings.memorizationLineKeys
        // RC43: a tathbit plan rolled into a new month by the server has a start location but no range end or line list.
        // Derive the exact lines from that start along the plan's route for the plan's page target (in memory only).
        if (stored.isEmpty() && row.type == "tathbit" && row.rangeStartSurah != null && row.rangeStartAyah != null &&
            row.rangeEndSurah == null && row.target > 0.0
        ) {
            val route0 = row.settings.routeDirection ?: defaultPlanRouteDirection(row.type)
            return runCatching {
                QuranCore.engine().previewPagesFrom(
                    QuranLocation(row.rangeStartSurah, row.rangeStartAyah), row.target, "tathbit", "tathbit", planTraversalDirection(route0),
                ).qcfLineKeys
            }.getOrElse { stored }
        }
        val startSurah = row.rangeStartSurah ?: return stored
        val startAyah = row.rangeStartAyah ?: return stored
        val endSurah = row.rangeEndSurah ?: return stored
        val endAyah = row.rangeEndAyah ?: return stored
        val route = row.settings.routeDirection ?: defaultPlanRouteDirection(row.type)
        val track = if (row.type == "hifz") "general_hifz" else "tathbit"
        val activity = when (row.type) {
            "hifz" -> "new_hifz"
            "sard" -> "sard"
            "tathbit" -> "tathbit"
            else -> "review_near"
        }
        return runCatching {
            QuranCore.engine().calculate(
                QuranRangeRequest(
                    track = track,
                    activityType = activity,
                    selection = QuranSelection.Ayahs(
                        QuranLocation(startSurah, startAyah),
                        QuranLocation(endSurah, endAyah),
                    ),
                    direction = planTraversalDirection(route),
                ),
            ).qcfLineKeys
        }.getOrElse { stored }
    }

    private fun PlanRow.toEnginePlan(): SmartPlanEngine.Plan? {
        val start = runCatching { LocalDate.parse(startDate) }.getOrNull() ?: return null
        val end = runCatching { LocalDate.parse(endDate) }.getOrNull() ?: return null
        if (id.isBlank() || halaqaId.isBlank() || target <= 0.0 || end < start) return null
        val pauses = settings.pauseRanges.mapNotNull { (fromRaw, toRaw) ->
            val from = runCatching { LocalDate.parse(fromRaw) }.getOrNull() ?: return@mapNotNull null
            val to = runCatching { LocalDate.parse(toRaw) }.getOrNull() ?: return@mapNotNull null
            if (to < from) null else SmartPlanEngine.PauseRange(from, to)
        }
        val weekdays = scheduleWeekdays.filter { it in 0..6 }.toSet().ifEmpty { setOf(0, 1, 2, 3, 4) }
        val effectiveRouteDirection = settings.routeDirection ?: defaultPlanRouteDirection(type)
        val canonicalLineKeys = canonicalPlanLineKeys(this)
        return SmartPlanEngine.Plan(
            id = id,
            scopeType = scopeType,
            halaqaId = halaqaId,
            studentId = studentId,
            categoryId = categoryId,
            parentPlanId = parentPlanId,
            planType = type,
            targetPages = target,
            startDate = start,
            endDate = end,
            scheduleWeekdays = weekdays,
            catchUpWeekday = catchUpWeekday,
            maxDailyMultiplier = maxDailyMultiplier.coerceIn(1.0, 3.0),
            autoExtend = autoExtend,
            qualityGateEnabled = qualityGateEnabled,
            minimumEvaluation = minimumEvaluation,
            rangeStartPage = rangeStartPage,
            rangeEndPage = rangeEndPage,
            milestoneMode = milestoneMode,
            milestoneRequiresApproval = milestoneRequiresApproval,
            delayAlertDays = delayAlertDays,
            status = status,
            updatedAt = updatedAt,
            createdAt = createdAt,
            settings = SmartPlanEngine.Settings(
                minimumDailyMode = settings.minimumDailyMode,
                minimumDailyPages = settings.minimumDailyPages,
                pauseRanges = pauses,
                intensiveWeekFrom = settings.intensiveWeekFrom?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                intensiveWeekTo = settings.intensiveWeekTo?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                intensiveWeekdays = settings.intensiveWeekdays.filter { it in 0..6 }.toSet(),
                memorizationLineKeys = canonicalLineKeys,
                routeDirection = effectiveRouteDirection,
                tathbitContinuousCycle = settings.tathbitContinuousCycle,
            ),
        )
    }


    private fun SmartPlanPhaseRow.toEnginePhase(): SmartPlanPhaseEngine.Phase? {
        val start = runCatching { LocalDate.parse(startDate) }.getOrNull() ?: return null
        val end = runCatching { LocalDate.parse(endDate) }.getOrNull() ?: return null
        if (id.isBlank() || planId.isBlank() || end < start) return null
        return SmartPlanPhaseEngine.Phase(
            id = id,
            planId = planId,
            order = phaseOrder,
            type = phaseType,
            startDate = start,
            endDate = end,
            scheduleWeekdays = scheduleWeekdays.filter { it in 0..6 }.toSet().ifEmpty { setOf(0,1,2,3,4) },
            goalMode = goalMode,
            targetPages = targetPages,
            targetUnits = targetUnits,
            goalUnit = goalUnit,
            distributionMode = distributionMode,
            startMode = startMode,
            rangeStartPage = rangeStartPage,
            rangeEndPage = rangeEndPage,
            rangeStartSurah = rangeStartSurah,
            rangeStartAyah = rangeStartAyah,
            rangeEndSurah = rangeEndSurah,
            rangeEndAyah = rangeEndAyah,
            allowSurplus = allowSurplus,
            status = status,
        )
    }

    private fun phaseAwarePlan(
        baseRow: PlanRow,
        basePlan: SmartPlanEngine.Plan,
        phaseRow: SmartPlanPhaseRow?,
        phaseState: SmartPlanPhaseStateRow?,
        phaseEngineOverride: SmartPlanPhaseEngine.Phase? = null,
        studentRecitations: List<SmartPlanEngine.Recitation> = emptyList(),
    ): Pair<PlanRow, SmartPlanEngine.Plan> {
        val phase = phaseEngineOverride ?: phaseRow?.toEnginePhase() ?: return baseRow to basePlan
        val state = phaseState?.let {
            SmartPlanPhaseEngine.StudentState(
                phaseId = it.phaseId,
                studentId = it.studentId,
                status = it.status,
                targetPagesOverride = it.targetPagesOverride,
                startDateOverride = it.startDateOverride?.let { raw -> runCatching { LocalDate.parse(raw) }.getOrNull() },
                endDateOverride = it.endDateOverride?.let { raw -> runCatching { LocalDate.parse(raw) }.getOrNull() },
                frozenCompletedPages = it.frozenCompletedPages,
                frozenTargetPages = it.frozenTargetPages,
                carriedShortfallPages = it.carryShortfallPages,
                completionPercent = it.completionPercent,
            )
        }
        val resolvedTarget = SmartPlanPhaseEngine.resolvedTargetPages(phase, state)
        val effectiveTarget = ((resolvedTarget ?: 0.0) + (phaseState?.carryShortfallPages ?: 0.0)).coerceAtLeast(0.0)
        val phaseRoute = if (phase.type == "sard") {
            phaseRow?.settings?.optString("route_direction")?.takeIf { it in setOf(
                SmartPlanPhaseEngine.ROUTE_FROM_NAS_TO_BAQARAH,
                SmartPlanPhaseEngine.ROUTE_FROM_BAQARAH_TO_NAS,
            ) } ?: baseRow.settings.sardRouteDirection
                ?: if (baseRow.type == "hifz") SmartPlanPhaseEngine.ROUTE_FROM_NAS_TO_BAQARAH else SmartPlanPhaseEngine.ROUTE_FROM_BAQARAH_TO_NAS
        } else basePlan.settings.routeDirection ?: defaultPlanRouteDirection(if (phase.type == "tathbit") "tathbit" else "hifz")

        fun configuredStart(): QuranLocation? = when {
            phase.rangeStartSurah != null && phase.rangeStartAyah != null -> QuranLocation(phase.rangeStartSurah, phase.rangeStartAyah)
            phase.rangeStartPage != null -> QuranMetadata.pageStart(phase.rangeStartPage)
            baseRow.rangeStartSurah != null && baseRow.rangeStartAyah != null -> QuranLocation(baseRow.rangeStartSurah, baseRow.rangeStartAyah)
            baseRow.rangeStartPage != null -> QuranMetadata.pageStart(baseRow.rangeStartPage)
            else -> null
        }
        fun phaseExplicitEnd(): QuranLocation? = when {
            phase.rangeEndSurah != null && phase.rangeEndAyah != null -> QuranLocation(phase.rangeEndSurah, phase.rangeEndAyah)
            phase.rangeEndPage != null -> QuranMetadata.pageEnd(phase.rangeEndPage)
            else -> null
        }
        fun parentTerminal(): QuranLocation? = when {
            baseRow.rangeEndSurah != null && baseRow.rangeEndAyah != null -> QuranLocation(baseRow.rangeEndSurah, baseRow.rangeEndAyah)
            baseRow.rangeEndPage != null -> QuranMetadata.pageEnd(baseRow.rangeEndPage)
            else -> null
        }

        // A phase that starts from "last activity" resolves the anchor from accepted history
        // BEFORE the phase starts, so the start does not drift forward on every refresh.
        val historicalStart = if (SmartPlanPhaseEngine.usesHistoricalActivityAnchor(phase)) {
            val activity = when (phase.type) {
                "sard" -> "sard"
                "tathbit" -> "tathbit"
                else -> "hifz"
            }
            val accepted = studentRecitations
                .asSequence()
                .filter { it.date < phase.startDate }
                .filter { SmartPlanEngine.isPassing(it, basePlan) }
                .toList()
            SmartPlanActivityRules.latestAnchor(accepted, activity)?.let { last ->
                val surah = last.endSurah
                val ayah = last.endAyah
                if (surah != null && ayah != null) SmartPlanActivityRules.nextLocation(QuranLocation(surah, ayah), phaseRoute) else null
            }
        } else null
        // RC34: a Sard phase that starts "from the last activity" but has no earlier Sard to continue from (first Sard, or the
        // only earlier one was saved without a range) and no range of its own must not fall back to the parent's Hifz range.
        // That fallback made every Sard the student actually recited look "outside the plan" and count 0 pages.
        val sardWithoutRange = phase.type == "sard" && historicalStart == null &&
            phase.startMode in setOf(SmartPlanPhaseEngine.START_LAST_SARD, SmartPlanPhaseEngine.START_LAST_ACTIVITY) &&
            phase.rangeStartSurah == null && phase.rangeStartAyah == null && phase.rangeStartPage == null &&
            phase.rangeEndSurah == null && phase.rangeEndAyah == null && phase.rangeEndPage == null
        val resolvedStart = if (sardWithoutRange) null else historicalStart ?: configuredStart()
        val explicitEnd = phaseExplicitEnd()
        val hardTerminal = if (sardWithoutRange) null else explicitEnd ?: parentTerminal()
        val activityType = SmartPlanActivityRules.activityTypeFor(when (phase.type) {
            "sard" -> "sard"
            "tathbit" -> "tathbit"
            else -> "hifz"
        })
        val track = if (phase.type == "tathbit") "tathbit" else "general_hifz"
        val traversal = planTraversalDirection(phaseRoute)

        fun reachableTerminal(start: QuranLocation, terminal: QuranLocation): Boolean = when (traversal) {
            QuranTraversalDirection.FORWARD_QURAN -> QuranMetadata.globalAyah(start.surah, start.ayah) <= QuranMetadata.globalAyah(terminal.surah, terminal.ayah)
            QuranTraversalDirection.REVERSE_SURAH_ORDER -> start.surah > terminal.surah || (start.surah == terminal.surah && start.ayah <= terminal.ayah)
            QuranTraversalDirection.AUTO_BY_ACTIVITY -> true
        }
        fun passesTerminal(candidate: QuranLocation, terminal: QuranLocation): Boolean = when (traversal) {
            QuranTraversalDirection.FORWARD_QURAN -> QuranMetadata.globalAyah(candidate.surah, candidate.ayah) > QuranMetadata.globalAyah(terminal.surah, terminal.ayah)
            QuranTraversalDirection.REVERSE_SURAH_ORDER -> candidate.surah < terminal.surah || (candidate.surah == terminal.surah && candidate.ayah > terminal.ayah)
            QuranTraversalDirection.AUTO_BY_ACTIVITY -> false
        }
        fun exactRange(start: QuranLocation, end: QuranLocation) = QuranCore.engine().calculate(
            QuranRangeRequest(
                track = track,
                activityType = activityType,
                selection = QuranSelection.Ayahs(start, end),
                direction = traversal,
            )
        )

        val generatedRange = when {
            phase.type != "hifz" || resolvedStart == null -> null
            phase.goalMode == "quran_range" && explicitEnd != null -> runCatching { exactRange(resolvedStart, explicitEnd) }.getOrNull()
            effectiveTarget > 0.001 -> runCatching {
                val preview = QuranCore.engine().previewPagesFrom(resolvedStart, effectiveTarget, track, activityType, traversal)
                // RC56: a pages goal is not cut short by the PARENT plan's old range end. Only an explicit end on the phase itself
                // clamps it; otherwise a student whose anchor sat near last month's terminal got a 3-page range for a 30-page goal.
                val terminal = explicitEnd
                val previewEnd = preview.end
                if (terminal != null && previewEnd != null && reachableTerminal(resolvedStart, terminal) && passesTerminal(previewEnd, terminal)) {
                    exactRange(resolvedStart, terminal)
                } else preview
            }.getOrNull()
            else -> null
        }
        // RC17.1 BF3: an explicit/continuity Hifz phase owns its line keys. It no longer
        // silently keeps the parent plan's old memorization_line_keys.
        val phaseLineKeys = when {
            phase.type != "hifz" -> emptyList()
            generatedRange != null -> generatedRange.qcfLineKeys
            phase.startMode == SmartPlanPhaseEngine.START_PLAN && phase.rangeStartPage == null && phase.rangeStartSurah == null -> basePlan.settings.memorizationLineKeys
            else -> emptyList()
        }
        val resolvedStartPage = resolvedStart?.let { QuranMetadata.pageFor(it.surah, it.ayah) }
        val fallbackEnd = if (phase.type == "hifz") explicitEnd else hardTerminal
        val resolvedEndPage = generatedRange?.endPage ?: fallbackEnd?.let { QuranMetadata.pageFor(it.surah, it.ayah) }
        val effectiveRangeStartPage = generatedRange?.startPage ?: resolvedStartPage ?: phase.rangeStartPage ?: if (phase.type == "hifz") baseRow.rangeStartPage else null
        val effectiveRangeEndPage = resolvedEndPage ?: phase.rangeEndPage ?: if (phase.type == "hifz" && phase.goalMode == "quran_range") baseRow.rangeEndPage else null
        val effectiveRangeStartSurah = generatedRange?.start?.surah ?: resolvedStart?.surah ?: phase.rangeStartSurah ?: if (phase.type == "hifz") baseRow.rangeStartSurah else null
        val effectiveRangeStartAyah = generatedRange?.start?.ayah ?: resolvedStart?.ayah ?: phase.rangeStartAyah ?: if (phase.type == "hifz") baseRow.rangeStartAyah else null
        val effectiveRangeEndSurah = generatedRange?.end?.surah ?: fallbackEnd?.surah ?: phase.rangeEndSurah ?: if (phase.type == "hifz" && phase.goalMode == "quran_range") baseRow.rangeEndSurah else null
        val effectiveRangeEndAyah = generatedRange?.end?.ayah ?: fallbackEnd?.ayah ?: phase.rangeEndAyah ?: if (phase.type == "hifz" && phase.goalMode == "quran_range") baseRow.rangeEndAyah else null

        val phaseRowForUi = baseRow.copy(
            type = phase.type,
            target = effectiveTarget,
            startDate = phase.startDate.toString(),
            endDate = phase.endDate.toString(),
            title = phaseRow?.title?.takeIf { it.isNotBlank() } ?: baseRow.title,
            rangeStartPage = effectiveRangeStartPage,
            rangeEndPage = effectiveRangeEndPage,
            rangeStartSurah = effectiveRangeStartSurah,
            rangeStartAyah = effectiveRangeStartAyah,
            rangeEndSurah = effectiveRangeEndSurah,
            rangeEndAyah = effectiveRangeEndAyah,
            scheduleWeekdays = phase.scheduleWeekdays.toList(),
            settings = baseRow.settings.copy(
                memorizationLineKeys = phaseLineKeys,
                routeDirection = phaseRoute,
                sardRouteDirection = if (phase.type == "sard") phaseRoute else baseRow.settings.sardRouteDirection,
                enabledActivities = listOf(when (phase.type) { "sard" -> "sard"; "tathbit" -> "tathbit"; else -> "hifz" }),
                sardTargetPages = if (phase.type == "sard") effectiveTarget else baseRow.settings.sardTargetPages,
            ),
        )
        // Monthly evidence includes accepted activity on every day of its month; pacing still uses phase dates.
        val wholeMonth = basePlan.scopeType == "student" && basePlan.planType == "hifz" &&
            basePlan.startDate.dayOfMonth == 1 && basePlan.endDate == basePlan.startDate.plusMonths(1).minusDays(1) &&
            phase.type in setOf("hifz", "sard")
        val engine = basePlan.copy(
            evidenceStartDate = basePlan.startDate.takeIf { wholeMonth },
            evidenceEndDate = basePlan.endDate.takeIf { wholeMonth },
            planType = phase.type,
            targetPages = effectiveTarget,
            startDate = phase.startDate,
            endDate = phase.endDate,
            scheduleWeekdays = phase.scheduleWeekdays,
            catchUpWeekday = null,
            rangeStartPage = phaseRowForUi.rangeStartPage,
            rangeEndPage = phaseRowForUi.rangeEndPage,
            milestoneMode = if (phase.type == "hifz") basePlan.milestoneMode else "none",
            milestoneRequiresApproval = phase.type == "hifz" && basePlan.milestoneRequiresApproval,
            settings = basePlan.settings.copy(
                memorizationLineKeys = phaseLineKeys,
                routeDirection = phaseRoute,
            ),
        )
        return phaseRowForUi to engine
    }

    private fun nullablePage(row: JSONObject, name: String): Int? =
        if (!row.has(name) || row.isNull(name)) null else row.optInt(name).takeIf { it in 1..604 }

    private fun healthPriority(value: String): Int = when (value) {
        SmartPlanHealthRules.RED -> 0
        SmartPlanHealthRules.YELLOW -> 1
        SmartPlanHealthRules.GREEN -> 2
        SmartPlanHealthRules.BLUE -> 3
        else -> 4
    }

    /**
     * Stale-while-revalidate table reader. Ordinary screen opens are local-first;
     * only an explicit refresh waits for the server. The background sync worker
     * refreshes these snapshots after connectivity returns.
     */
    /**
     * `table()` for lists that can pass PostgREST's 1000-row response cap (insight screens read thousands of attendance and
     * recitation rows). Uses each table's stable sort key. The caller must omit limit/order. Bounded to 20 pages.
     */
    fun tablePaged(name: String, query: String, forceRefresh: Boolean = false): JSONArray {
        val out = JSONArray()
        var offset = 0
        val order = BackupRules.orderFor(name)
        repeat(20) {
            val page = table(name, "$query&order=$order.asc&limit=1000&offset=$offset", forceRefresh = forceRefresh)
            for (i in 0 until page.length()) out.put(page.get(i))
            if (page.length() < 1000) return out
            offset += 1000
        }
        return out
    }

    fun table(
        table: String,
        query: String = "select=*&order=created_at.desc&limit=250",
        forceRefresh: Boolean = false,
        preferCache: Boolean = false,
        requireKnownResult: Boolean = false,
    ): JSONArray {
        val owner = currentUserId() ?: if (requireKnownResult) error("لا يوجد حساب نشط") else return JSONArray()
        if (sessionCachesDirty && online()) {
            sessionCachesDirty = false
            val dropEvidence = planEvidenceInvalidationPending
            planEvidenceInvalidationPending = false
            invalidateSessionDerivedCaches(dropPlanRecitations = false)
            if (dropEvidence) scheduleMobileCoreRefresh()
        }
        if (table == "students") {
            Regex("(?:^|&)id=eq\\.([^&]+)").find(query)?.groupValues?.getOrNull(1)?.let { id ->
                studentRaw(id)?.let { return JSONArray().put(it) }
            }
        }
        val key = "table:$table:${query.hashCode()}"
        val memoKey = "$owner|$key"
        val coreDataset = when {
            table == "halaqas" && query == CORE_HALAQA_QUERY -> "halaqas_summary"
            table == "student_categories" && query == CORE_CATEGORY_QUERY -> "categories_summary"
            table == "student_halaqa_memberships" && query == CORE_MEMBERSHIP_QUERY -> "memberships"
            else -> null
        }
        // Read savedAt (single Long PK lookup) first to reuse byte-weighted LRU raw JSON without chunked SQLite reads.
        val cachedPair = PerfLog.time("table cache: $table") { cachedRawEntry(owner, key) }
        val savedAt = cachedPair?.first
        val cached = cachedPair?.second?.let { runCatching { JSONArray(it) }.getOrNull() }
        val maxAge = if (online()) {
            if (table in SESSION_DERIVED_TABLES) java.time.Duration.ofSeconds(90)
            else java.time.Duration.ofMinutes(30)
        } else null
        val fresh = if (savedAt != null && LocalCache.isUsable(java.time.Instant.ofEpochMilli(savedAt), maxAge)) cached else null
        if (!forceRefresh && coreDataset != null && cached != null &&
            cachedProfile()?.role in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER) &&
            mobileDeltaAvailable()) {
            if (online()) { scheduleSync(); scheduleMobileCoreRefresh() }
            return cached
        }
        if (!forceRefresh && fresh != null) {
            if (online()) scheduleSync()
            return fresh
        }
        // RC79: callers that follow the once-per-cycle gate (student profile) accept the stored copy even past the 90 s window.
        if (!forceRefresh && preferCache && cached != null) return cached
        if (!online()) {
            check(!forceRefresh || !requireKnownResult) { "Remote table refresh requires connectivity" }
            return cached ?: if (requireKnownResult) error("لا توجد نسخة محلية لهذه البيانات") else JSONArray()
        }
        if (coreDataset == null) return runCatching { withAuthRetry { api.select(table, query) } }
            .onSuccess {
                tableRawMemo.remove(memoKey)
                cache.putCoreProjection(owner, key, it.toString(), false, dataset = null)
            }
            .getOrElse { if (it is kotlinx.coroutines.CancellationException || forceRefresh && requireKnownResult) throw it; cached ?: if (requireKnownResult) throw it else JSONArray() }
        return runCatching { mobileDeltaRows(coreDataset) { withAuthRetry { api.select(table, query) } } }
            .map { read -> publishDeltaRead(read) { rows ->
                tableRawMemo.remove(memoKey)
                if (cache.putCoreProjection(owner, key, rows.toString(), forceRefresh && requireKnownResult && coreDeltaRunning.get(), dataset = coreDataset)) invalidatePlanSnapshotMemory()
                rows
            } }
            .getOrElse { if (it is kotlinx.coroutines.CancellationException || forceRefresh && requireKnownResult) throw it; cached ?: if (requireKnownResult) throw it else JSONArray() }
    }

    private fun cachedHalaqasFallback(owner: String, preferredQuery: String): JSONArray {
        val candidates = listOf(
            preferredQuery,
            CORE_HALAQA_QUERY,
            "select=*&order=created_at.asc&limit=200",
            "select=id,name,active,halaqa_type,starts_on,ends_on,allow_secondary_members&order=name.asc&limit=200",
            CORE_HALAQA_SHORT_QUERY,
            CORE_HALAQA_ACTIVE_QUERY,
        ).distinct()
        for (q in candidates) {
            val arr = cachedRawEntry(owner, "table:halaqas:${q.hashCode()}")?.second
                ?.let { runCatching { JSONArray(it) }.getOrNull() }
            if (arr != null && arr.length() > 0) return arr
        }
        return cache.keysByPrefix(owner, "table:halaqas:")
            .mapNotNull { key ->
                cachedRawEntry(owner, key)?.second
                    ?.let { runCatching { JSONArray(it) }.getOrNull() }
                    ?.takeIf { it.length() > 0 }
            }
            .maxWithOrNull(
                compareBy<JSONArray> { it.length() }
                    .thenBy { if (it.optJSONObject(0)?.has("halaqa_type") == true) 1 else 0 },
            ) ?: JSONArray()
    }

    fun halaqasCached(
        query: String = CORE_HALAQA_QUERY,
        forceRefresh: Boolean = false,
    ): JSONArray {
        val owner = currentUserId() ?: return JSONArray()
        if (forceRefresh && online()) {
            return try {
                table("halaqas", query, forceRefresh = true, requireKnownResult = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                cachedHalaqasFallback(owner, query)
            }
        }
        val direct = try {
            table("halaqas", query, forceRefresh = false)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            JSONArray()
        }
        if (direct.length() > 0) return direct
        return cachedHalaqasFallback(owner, query)
    }

    /**
     * Management mutations that must be acknowledged by Supabase before the UI reports success.
     *
     * The ordinary write/patch/delete methods intentionally use the durable offline Outbox. That is
     * ideal for high-volume day-to-day work, but management screens used to close their dialogs and
     * immediately reload a stale table snapshot before the queued mutation had reached the server.
     * These confirmed variants keep administrative create/edit/delete actions honest: when online
     * they wait for PostgREST, surface RLS/validation failures to the dialog, and invalidate every
     * cached projection of the affected table.
     */
    private fun requireConfirmedMutationConnection() {
        require(online()) { "هذه العملية الإدارية تحتاج اتصالاً بالإنترنت حتى يتم تأكيد حفظها" }
    }

    private fun invalidateTableCache(table: String) {
        currentUserId()?.let { owner ->
            removeTableMemoPrefix("$owner|table:$table:")
            cache.invalidate(owner, "table:$table:")
        }
        if (table in setOf("halaqas", "students", "smart_plans", "smart_plan_phases", "smart_plan_phase_states", "student_halaqa_memberships")) invalidatePlanSnapshotMemory()
        signalLocalMutation()
    }

    /**
     * RC27.18: every read model that is built from sessions, attendance and recitations. Deleting, cancelling,
     * archiving or editing a session must drop ALL of them; before this, rankings and reports kept counting
     * a deleted session's attendance, grades and points from a cached copy that never expired.
     */
    @Volatile private var sessionCachesDirty = false
    @Volatile private var planEvidenceInvalidationPending = false

    private fun invalidateSessionDerivedCaches(dropPlanRecitations: Boolean = true, owner: String? = currentUserId()) {
        // RC27.23: offline, the cached copy is the ONLY copy. Dropping it (RC27.18 did, on every queued write) left the
        // sessions, recitations, plans and reports empty until the network came back. Offline we keep the cache and
        // remember to drop it once we are online again.
        if (!online()) {
            sessionCachesDirty = true
            if (dropPlanRecitations) planEvidenceInvalidationPending = true
            invalidatePlanSnapshotMemory()
            signalLocalMutation()
            return
        }
        owner?.let { owner ->
            SESSION_DERIVED_TABLES.forEach { table ->
                removeTableMemoPrefix("$owner|table:$table:")
                cache.invalidate(owner, "table:$table:")
            }
            // RC27.23: the plan recitation cache also holds rows saved on this phone that the server has not received yet;
            // it is only dropped when a session was deleted/cancelled/archived/restored/edited, never on an ordinary save.
            if (dropPlanRecitations) {
                tableRawMemo.remove("$owner|$CACHE_PLAN_RECITATIONS")
                // A missing projection must never retain a certificate of complete coverage.
                offlineDb.runInTransaction(Runnable {
                    cache.invalidate(owner, CACHE_PLAN_RECITATIONS)
                    cache.invalidate(owner, CACHE_PLAN_RECITATIONS_RANGE)
                    cache.invalidate(owner, CACHE_PLAN_EVIDENCE_REPAIRED)
                    cache.clearDeltaCursor(owner, "plan_recitations")
                })
            }
            cache.invalidate(owner, "guardian:plan-history:")
            cache.invalidate(owner, "guardian:badges:")
            cache.invalidate(owner, CACHE_GUARDIAN_OVERVIEW_PREFIX)
            cache.invalidate(owner, CACHE_GUARDIAN_DASHBOARD_PREFIX)
            cache.invalidate(owner, CACHE_GUARDIAN_COMPETITION_PREFIX)
            cache.invalidate(owner, CACHE_REPORT_RECITATIONS_PREFIX)
            cache.invalidate(owner, CACHE_REPORT_SUMMARY_PREFIX)
        }
        invalidatePlanSnapshotMemory()
        signalLocalMutation()
    }

    fun writeConfirmed(table: String, obj: JSONObject, onConflict: String? = null): JSONArray {
        requireConfirmedMutationConnection()
        val result = withAuthRetry {
            if (onConflict.isNullOrBlank()) api.insert(table, obj) else api.upsert(table, obj, onConflict)
        }
        invalidateTableCache(table)
        return result
    }

    fun patchConfirmed(table: String, filter: String, obj: JSONObject): JSONArray {
        require(table != "students" || !obj.has("status")) { "استخدم إدارة حالة الطالب" }
        requireConfirmedMutationConnection()
        val result = withAuthRetry { api.patch(table, filter, obj) }
        val owner = currentUserId()
        if (table == "students" && owner != null) {
            val id = studentIdFromFilter(filter)
            val row = result.optJSONObject(0) ?: id?.let { runCatching { fetchServerStudent(it) }.getOrNull() }
            if (row != null) {
                upsertStudentLocal(owner, row, dirty = false)
                cache.put(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
            }
        }
        invalidateTableCache(table)
        return result
    }

    /** Administrative retirement is confirmed online, never queued or implemented as a raw DELETE. */
    fun retireAssociationConfirmed(associationId: String, expectedOwner: String) {
        requireConfirmedMutationConnection()
        require(currentUserId() == expectedOwner && expectedOwner.isNotBlank()) { "تغيّر الحساب النشط" }
        require(runCatching { UUID.fromString(associationId) }.isSuccess) { "الجمعية غير صالحة" }
        synchronized(pushLock) {
            require(currentUserId() == expectedOwner) { "تغيّر الحساب النشط" }
            require(queue.size(expectedOwner) == 0) { "زامن عملياتك المعلقة أولًا ثم أعد المحاولة" }
            val result = try {
                JSONObject(withAuthRetry { api.rpc("rc_retire_association_v1", JSONObject().put("p_association", associationId)) })
            } catch (e: SupabaseException) {
                if (e.status == 404) error("حذف الجمعية الآمن يحتاج تفعيل مسار الخادم المعتمد أولًا")
                throw e
            }
            require(result.optBoolean("ok", false)) { "لم يؤكد الخادم حذف الجمعية" }
            listOf("associations", "centers", "halaqas", "profiles", "students").forEach { cache.invalidate(expectedOwner, "table:$it:") }
            cache.invalidate(expectedOwner, CACHE_ACCOUNTS)
            cache.invalidate(expectedOwner, CACHE_FULL_REFRESH_AT)
            if (currentUserId() == expectedOwner) {
                invalidatePlanSnapshotMemory()
                signalLocalMutation()
            }
        }
    }

    fun deleteConfirmed(table: String, filter: String): JSONArray {
        requireConfirmedMutationConnection()
        val result = withAuthRetry { api.delete(table, filter) }
        invalidateTableCache(table)
        return result
    }

    fun accountProfiles(forceRefresh: Boolean = false): JSONArray {
        val owner = currentUserId() ?: return JSONArray()
        val cached = cache.get(owner, CACHE_ACCOUNTS, null)?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (!forceRefresh && cached != null) {
            if (online()) scheduleSync()
            return cached
        }
        if (!online()) return cached ?: JSONArray()
        return runCatching {
            withAuthRetry {
                val base = "select=id,full_name,email,phone,role,requested_role,approval_status,active,approved_at,rejection_reason,created_at"
                try {
                    // RC53: frozen / avatar_path exist only after the RC53 SQL; fall back to the old column list before that.
                    api.select("profiles", "$base,frozen,avatar_path&order=created_at.desc&limit=1000")
                } catch (e: SupabaseException) {
                    if (e.status == 400) api.select("profiles", "$base&order=created_at.desc&limit=1000") else throw e
                }
            }
        }.onSuccess { cache.put(owner, CACHE_ACCOUNTS, it.toString()) }
            .getOrElse { cached ?: JSONArray() }
    }

    private fun requireDirectAccountConnection() {
        require(online()) { "تعديل الحسابات يحتاج اتصالاً مباشراً بالخادم" }
    }

    /** Isolated per-teacher grading rules; returns cached rules immediately unless forceRefresh is true. */
    fun myGradingRules(forceRefresh: Boolean = false): TeacherGradingRules {
        val owner = currentUserId() ?: return TeacherGradingRules.DEFAULT
        val cached = cache.get(owner, CACHE_TEACHER_GRADING_RULES, maxAge = null)?.let { raw ->
            runCatching { TeacherGradingRules.fromJson(JSONObject(raw)) }.getOrNull()
        }
        if (!forceRefresh || !online()) return cached ?: TeacherGradingRules.DEFAULT
        return runCatching {
            val raw = withAuthRetry { api.rpc("get_my_grading_rules", JSONObject()) }.trim()
            val parsed = if (raw.startsWith("{")) TeacherGradingRules.fromJson(JSONObject(raw)) else TeacherGradingRules.DEFAULT
            cache.put(owner, CACHE_TEACHER_GRADING_RULES, parsed.toJson().toString())
            parsed
        }.getOrElse { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
            cached ?: TeacherGradingRules.DEFAULT
        }
    }

    /** Validates and persists the current teacher's isolated grading rules to Supabase and local cache. */
    fun saveMyGradingRules(rules: TeacherGradingRules): TeacherGradingRules {
        val clean = rules.normalized()
        val owner = currentUserId() ?: error("الجلسة غير صالحة")
        require(online()) { "يتطلب حفظ معايير التقييم اتصالاً بالإنترنت للمزامنة مع حسابك." }
        val payload = JSONObject().put("p_settings", clean.toJson())
        val raw = withAuthRetry { api.rpc("save_my_grading_rules", payload) }.trim()
        val saved = if (raw.startsWith("{")) {
            runCatching { TeacherGradingRules.fromJson(JSONObject(raw)) }.getOrDefault(clean)
        } else {
            clean
        }
        cache.put(owner, CACHE_TEACHER_GRADING_RULES, saved.toJson().toString())
        return saved
    }

    /** Permanently deletes the current non-admin user's login while preserving historical educational records. */
    fun selfDeleteAccount() {
        requireDirectAccountConnection()
        val raw = withAuthRetry { api.rpc("self_delete_account", JSONObject()) }.trim()
        if (raw.isEmpty() || raw.equals("null", ignoreCase = true) || raw.equals("false", ignoreCase = true)) {
            error("تعذر حذف الحساب حالياً. يرجى المحاولة لاحقاً.")
        }
    }

    /**
     * Uploads (or removes when null/blank) a student photo in the `student-photos` bucket under `$studentId/`
     * and persists the path via `public.update_student_photo_self(p_student_id, p_photo_path)`.
     * Returns the saved storage path, or null if the photo was removed.
     */
    fun updateStudentPhotoSelf(studentId: String, photoDataUrlOrEmpty: String?): String? {
        val cleanStudentId = studentId.trim()
        require(STUDENT_UUID_REGEX.matches(cleanStudentId)) { "معرّف الطالب غير صالح" }
        require(online()) { "تعديل صورة الطالب يحتاج اتصالاً بالإنترنت" }
        val owner = currentUserId() ?: error("الجلسة غير صالحة")
        val trimmed = photoDataUrlOrEmpty?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

        val targetPath: String? = when {
            trimmed == null -> null
            trimmed.startsWith("data:image/", ignoreCase = true) -> {
                val commaIdx = trimmed.indexOf(',')
                require(commaIdx > 0) { "صيغة صورة الطالب غير صالحة" }
                val header = trimmed.substring(5, commaIdx).lowercase()
                val mimeType = header.substringBefore(';').trim()
                val ext = when (mimeType) {
                    "image/jpeg", "image/jpg" -> "jpg"
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    else -> throw IllegalArgumentException("نوع الصورة غير مدعوم. اختر JPEG أو PNG أو WEBP.")
                }
                val bytes = runCatching {
                    android.util.Base64.decode(trimmed.substring(commaIdx + 1), android.util.Base64.DEFAULT)
                }.getOrElse { throw IllegalArgumentException("تعذر قراءة بيانات الصورة") }
                require(bytes.isNotEmpty() && bytes.size <= MAX_STUDENT_PHOTO_BYTES) {
                    "حجم الصورة يجب أن يكون أقل من 2 ميجابايت"
                }
                val normalizedMime = if (mimeType == "image/jpg") "image/jpeg" else mimeType
                val objectPath = "$cleanStudentId/${UUID.randomUUID()}.$ext"
                uploadStudentPhotoObject(owner, objectPath, bytes, normalizedMime)
                objectPath
            }
            trimmed.startsWith("$cleanStudentId/") && !trimmed.contains("..") && !trimmed.contains("://") -> trimmed
            else -> throw IllegalArgumentException("صيغة صورة الطالب غير صالحة")
        }

        val rpcArgs = JSONObject()
            .put("p_student_id", cleanStudentId)
            .put("p_photo_path", targetPath ?: JSONObject.NULL)
        val raw = withAuthRetry { api.rpc("update_student_photo_self", rpcArgs) }.trim()
        if (raw.equals("false", ignoreCase = true)) {
            error("تعذر تحديث صورة الطالب")
        }
        updateLocalStudentPhotoCache(owner, cleanStudentId, targetPath)
        return targetPath
    }

    private fun uploadStudentPhotoObject(
        expectedOwner: String,
        objectPath: String,
        bytes: ByteArray,
        mimeType: String,
    ) {
        api.withExpectedAccount(expectedOwner) {
            val accessToken = api.currentAccessToken()
                ?.takeIf { it.isNotBlank() }
                ?: error("انتهت الجلسة. يرجى تسجيل الدخول مجدداً.")
            val endpoint = "${BuildConfig.SUPABASE_URL}/storage/v1/object/$STUDENT_PHOTOS_BUCKET/$objectPath"
            val conn = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "PUT"
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = 12_000
                readTimeout = 25_000
                doOutput = true
                setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Content-Type", mimeType)
                setRequestProperty("x-upsert", "true")
            }
            try {
                conn.outputStream.use { it.write(bytes) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw SupabaseException("تعذر رفع صورة الطالب", status = code)
                }
                if (currentUserId() != expectedOwner) {
                    error("AUTH_REQUIRED")
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun updateLocalStudentPhotoCache(owner: String, studentId: String, photoPath: String?) {
        runCatching {
            offlineDb.runInTransaction(Runnable {
                val current = offlineDb.students().byId(owner, studentId)
                if (current != null) {
                    val json = current.asJson().put("photo_path", photoPath ?: JSONObject.NULL)
                    offlineDb.students().upsert(StudentLocalEntity.fromJson(owner, json, dirty = current.dirty))
                    val states = photoStates(owner)
                    val prev = states.optJSONObject(studentId)
                    val hashMode = prev?.optBoolean("hash", false) ?: false
                    val nextState = JSONObject()
                        .put("kind", if (photoPath == null) "CONFIRMED_ABSENT" else "PRESENT")
                        .put("hash", hashMode)
                        .put("expected", if (hashMode) photoPath?.let(::photoDigest).orEmpty() else prev?.optString("expected").orEmpty())
                    states.put(studentId, nextState)
                    cache.putIfChanged(owner, PHOTO_STATE_KEY, states.toString())
                    cache.putIfChanged(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
                }
            })
        }
        if (studentsMemo?.owner == owner) studentsMemo = null
        cache.invalidate(owner, CACHE_GUARDIAN_CHILDREN)
        cache.invalidate(owner, CACHE_GUARDIAN_OVERVIEW_PREFIX)
        cache.invalidate(owner, CACHE_GUARDIAN_DASHBOARD_PREFIX)
        invalidatePlanSnapshotMemory()
        signalLocalMutation()
        _remoteCoreEpoch.value += 1L
    }

    fun approveAccount(userId: String, role: String) {
        requireDirectAccountConnection()
        require(role in setOf("teacher", "supervisor", "observer")) { "اعتماد ولي الأمر من شاشة طلبات الاعتماد" }
        val uid = store.load()?.userId ?: error("الجلسة غير صالحة")
        withAuthRetry {
            api.patch(
                "profiles",
                "id=eq.$userId",
                JSONObject()
                    .put("role", role)
                    .put("requested_role", role)
                    .put("approval_status", "approved")
                    .put("active", true)
                    .put("approved_at", java.time.Instant.now().toString())
                    .put("approved_by", uid)
                    .put("rejection_reason", JSONObject.NULL),
            )
        }
    }

    // RC32: observer role. All data comes from dedicated read-only RPCs (see migration 20261027_v2680).
    fun observerOverview(from: String, to: String): JSONObject {
        require(online()) { "المراقب يحتاج اتصالاً بالخادم" }
        val raw = withAuthRetry { api.rpc("rc32_observer_overview", JSONObject().put("p_from", from).put("p_to", to)) }
        return JSONObject(raw)
    }

    // ---- RC46: monthly honour awards (computed on the server, approved by the admin, shown to the donor). ----
    private fun jsonRpc(name: String, args: JSONObject): String = withAuthRetry { api.rpc(name, args) }

    // v2 preview is opt-in; a missing endpoint must not silently switch to the rc46 engine.
    private fun awardV2Read(name: String, args: JSONObject): String {
        val owner = currentUserId() ?: error("لا يوجد حساب نشط")
        val key = "award-v2:$name:" + args.toString()
        if (!online()) {
            val saved = cache.get(owner, key, null) ?: error("لا توجد نتيجة محفوظة لهذا النطاق")
            require(currentUserId() == owner) { "تغيّر الحساب النشط" }
            return saved
        }
        val raw = try {
            jsonRpc(name, args)
        } catch (e: SupabaseException) {
            if (e.status in setOf(401, 403, 404) || e.sqlState == "42501") cache.invalidate(owner, "award-v2:")
            throw e
        }
        require(currentUserId() == owner) { "تغيّر الحساب النشط" }
        cache.put(owner, key, raw)
        return raw
    }

    private fun awardV2Write(name: String, args: JSONObject): JSONObject {
        require(online()) { "يلزم اتصال بالإنترنت" }
        val owner = currentUserId() ?: error("لا يوجد حساب نشط")
        val raw = jsonRpc(name, args)
        cache.invalidate(owner, "award-v2:")
        require(currentUserId() == owner) { "تغيّر الحساب النشط" }
        return JSONObject(raw)
    }

    fun awardV2Context(): JSONArray = JSONArray(awardV2Read("rc_awards_v2_context", JSONObject()))

    private fun awardV2Scope(month: String, halaqa: String, track: String) =
        JSONObject().put("p_month", month).put("p_halaqa", halaqa).put("p_track", track)

    fun awardV2Snapshot(month: String, halaqa: String, track: String): JSONObject =
        JSONObject(awardV2Read("rc_awards_v2_snapshot", awardV2Scope(month, halaqa, track)))

    fun awardV2Policy(halaqa: String?, track: String): JSONObject =
        JSONObject(awardV2Read("rc_award_policy_v2", JSONObject().put("p_halaqa", halaqa ?: JSONObject.NULL).put("p_track", track)))

    fun saveAwardV2Policy(halaqa: String?, track: String, policy: JSONObject, expected: Long?): JSONObject =
        awardV2Write("rc_save_award_policy_v2", JSONObject().put("p_halaqa", halaqa ?: JSONObject.NULL)
            .put("p_track", track).put("p_policy", policy).put("p_expected", expected ?: JSONObject.NULL))

    fun computeAwardV2(month: String, halaqa: String, track: String, expected: Long?, reason: String? = null): JSONObject =
        awardV2Write("rc_awards_v2_compute", awardV2Scope(month, halaqa, track)
            .put("p_expected", expected ?: JSONObject.NULL).put("p_reopen_reason", reason ?: JSONObject.NULL))

    fun reviewAwardV2(month: String, halaqa: String, track: String, expected: Long, action: String, student: String?, reason: String): JSONObject =
        awardV2Write("rc_awards_v2_review", awardV2Scope(month, halaqa, track)
            .put("p_expected", expected).put("p_action", action).put("p_student", student ?: JSONObject.NULL).put("p_reason", reason))

    // Contact details must never enter the offline awards cache.
    private fun awardV2Online(name: String, args: JSONObject): String {
        require(online()) { "يلزم اتصال بالإنترنت" }
        val owner = currentUserId() ?: error("لا يوجد حساب نشط")
        val raw = jsonRpc(name, args)
        require(currentUserId() == owner) { "تغيّر الحساب النشط" }
        return raw
    }

    fun awardV2MonthReview(month: String, expected: List<Long>? = null, reason: String? = null): JSONObject =
        JSONObject(awardV2Online("rc_awards_v2_month_review", JSONObject().put("p_month", month)
            .put("p_expected", expected?.let { JSONArray(it) } ?: JSONObject.NULL).put("p_reason", reason ?: JSONObject.NULL)))

    fun awardV2NotificationOptions(halaqa: String, guardians: Boolean? = null, teachers: Boolean? = null): JSONObject =
        JSONObject(awardV2Online("rc_awards_v2_notifications", JSONObject().put("p_halaqa", halaqa)
            .put("p_guardians", guardians ?: JSONObject.NULL).put("p_teachers", teachers ?: JSONObject.NULL)))

    fun awardV2Inbox(month: String, halaqa: String, track: String): JSONArray =
        JSONArray(awardV2Online("rc_awards_v2_inbox", awardV2Scope(month, halaqa, track)))

    fun awardV2ContactOptions(student: String, halaqa: String): JSONArray =
        JSONArray(awardV2Online("rc_awards_v2_contact_options", JSONObject().put("p_student", student).put("p_halaqa", halaqa)))

    fun setAwardV2Contact(student: String, halaqa: String, donor: String, allowed: Boolean): JSONObject =
        JSONObject(awardV2Online("rc_awards_v2_contact_consent", JSONObject().put("p_student", student).put("p_halaqa", halaqa)
            .put("p_donor", donor).put("p_allowed", allowed)))

    fun awardV2ContactRead(student: String, halaqa: String, month: String, track: String): JSONArray =
        JSONArray(awardV2Online("rc_awards_v2_contact_read", awardV2Scope(month, halaqa, track).put("p_student", student)))

    fun awardV2CategoryMaps(halaqa: String): JSONArray =
        JSONArray(awardV2Online("rc_awards_v2_category_maps", JSONObject().put("p_halaqa", halaqa)))

    fun mapAwardV2Category(category: String, key: String): JSONObject =
        JSONObject(awardV2Online("rc_awards_v2_map_category", JSONObject().put("p_category", category).put("p_key", key)))

    fun awardV2Global(month: String, track: String, expected: Long? = null, action: String = "read", reason: String? = null): JSONObject {
        val args = JSONObject().put("p_month", month).put("p_track", track).put("p_expected", expected ?: JSONObject.NULL).put("p_action", action).put("p_reason", reason ?: JSONObject.NULL)
        return if (action == "read") JSONObject(awardV2Read("rc_awards_v2_global", args)) else awardV2Write("rc_awards_v2_global", args)
    }

    fun awardV2Scheduler(enabled: Boolean? = null, firstMonth: String? = null): JSONObject =
        JSONObject(awardV2Online("rc_awards_v2_scheduler", JSONObject().put("p_enabled", enabled ?: JSONObject.NULL)
            .put("p_first_month", firstMonth ?: JSONObject.NULL)))

    fun issueAwardV2Certificate(run: Long, student: String): JSONObject =
        JSONObject(awardV2Online("rc_awards_v2_issue_certificate", JSONObject().put("p_run", run).put("p_student", student)))

    fun awardMonths(): List<JSONObject> {
        require(online()) { "يلزم اتصال بالإنترنت" }
        val arr = JSONArray(jsonRpc("rc46_award_months", JSONObject()))
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    fun adminAwards(month: String, scope: String): JSONObject {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return JSONObject(jsonRpc("rc46_admin_awards", JSONObject().put("p_month", month).put("p_scope", scope)))
    }

    fun donorAwards(month: String, scope: String): JSONObject {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return JSONObject(jsonRpc("rc46_donor_awards", JSONObject().put("p_month", month).put("p_scope", scope)))
    }

    fun computeAwards(month: String): JSONObject {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return JSONObject(jsonRpc("rc46_compute_awards", JSONObject().put("p_month", month)))
    }

    fun approveAwards(month: String): Boolean {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return jsonRpc("rc46_approve_awards", JSONObject().put("p_month", month)).trim() == "true"
    }

    fun excludeAward(month: String, studentId: String, reason: String): JSONObject {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return JSONObject(jsonRpc("rc46_exclude_award", JSONObject().put("p_month", month).put("p_student", studentId).put("p_reason", reason)))
    }

    fun setDonorContact(studentId: String, allowed: Boolean): Boolean {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return jsonRpc("rc46_set_donor_contact", JSONObject().put("p_student", studentId).put("p_allowed", allowed)).trim() == "true"
    }

    // ---- RC48: donor halaqa scope and support cards (pledges are tracked here; money moves outside the app). ----
    /**
     * RC86: support / donor lists are read once and kept on the device. Online they are fetched again only when asked
     * (pull-to-refresh, after an edit) or once per RefreshGate cycle; offline the stored copy is shown. Only a first-ever open
     * without internet has nothing to show.
     */
    private fun storedRpcText(name: String, args: JSONObject, force: Boolean): String {
        val owner = currentUserId()
        val key = "rpc:$name:${args.toString().hashCode()}"
        val cached = owner?.let { cache.get(it, key, null) }
        val due = cached == null || force || RefreshGate.due(key)
        if (due && online()) {
            val fresh = runCatching { jsonRpc(name, args) }
            fresh.getOrNull()?.let { raw ->
                if (owner != null) cache.put(owner, key, raw)
                RefreshGate.mark(key)
                return raw
            }
            if (cached == null) throw fresh.exceptionOrNull() ?: IllegalStateException("تعذر التحميل")
        }
        return cached ?: throw IllegalStateException("لا توجد بيانات محفوظة بعد. افتح هذه الصفحة مرة واحدة وأنت متصل بالإنترنت.")
    }

    private fun storedRpcList(name: String, force: Boolean, args: JSONObject = JSONObject()): List<JSONObject> {
        val arr = JSONArray(storedRpcText(name, args, force))
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    fun donors(force: Boolean = false): List<JSONObject> = storedRpcList("rc48_donors", force)

    fun setDonorHalaqas(donorId: String, halaqaIds: List<String>): Boolean {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return jsonRpc("rc48_set_donor_halaqas", JSONObject().put("p_donor", donorId).put("p_halaqas", JSONArray(halaqaIds))).trim() == "true"
    }

    // ---- Donor contests (migration 20261125_v2920): lists are read through the stored-RPC cache so they open offline. ----

    // V2 uses the existing account-scoped Room tables; V1 announcements remain independent.
    private val competitionSyncLock = Any()
    private val competitionMutationEpoch = MutableStateFlow(0L)
    val contestV2MutationEpoch = competitionMutationEpoch.asStateFlow()

    private fun contestV2Owner(): String = currentUserId() ?: error("يلزم تسجيل الدخول")
    private fun requireContestOwner(owner: String) {
        if (currentUserId() != owner) throw kotlinx.coroutines.CancellationException("Sync account changed")
    }

    private fun purgeContestV2Day(owner: String, dataset: String) {
        cache.commitDeltaEntries(owner, dataset, emptyList(), emptySet(), replaceAll = true)
        offlineDb.cache().deletePrefixExact(owner, "contest-v2-ack:$dataset:")
    }

    private fun purgeContestV2Reads(owner: String) {
        offlineDb.runInTransaction(Runnable {
            offlineDb.cache().deletePrefixExact(owner, "mobile-delta:v1:contest-v2:")
            offlineDb.cache().deletePrefixExact(owner, "mobile-delta:v2:contest-v2:")
            offlineDb.cache().deletePrefixExact(owner, "contest-v2-ack:")
            offlineDb.cache().deletePrefixExact(owner, "contest-v2-overview:")
            offlineDb.cache().deleteExact(owner, "contest-v2:list")
            offlineDb.cache().deleteExact(owner, "contest-v2:enabled")
        })
    }

    /** Called under the competition lock and in a Room transaction. Writes/outbox are not read caches. */
    private fun purgeContestV2Scope(owner: String, contest: String, removeFromList: Boolean = true) {
        offlineDb.cache().deletePrefixExact(owner, "mobile-delta:v1:contest-v2:$contest:")
        offlineDb.cache().deletePrefixExact(owner, "mobile-delta:v2:contest-v2:$contest:")
        offlineDb.cache().deletePrefixExact(owner, "contest-v2-ack:contest-v2:$contest:")
        offlineDb.cache().deletePrefixExact(owner, "contest-v2-overview:$contest:")
        if (removeFromList) {
            val key = "contest-v2:list"
            val previous = cache.get(owner, key)?.let(::JSONArray) ?: return
            val retained = (0 until previous.length()).map { previous.getJSONObject(it) }
                .filterNot { it.optString("id") == contest }
            cache.put(owner, key, JSONArray(retained).toString())
        }
    }

    fun contestV2Available(): Boolean {
        val owner = currentUserId() ?: return false
        if (!online()) return cache.get(owner, "contest-v2:enabled") == "true"
        return api.withExpectedAccount(owner) {
            synchronized(competitionSyncLock) {
                requireContestOwner(owner)
                val enabled = try {
                    val response = rpcObject(withAuthRetry { api.rpc("contest_v2_capabilities") })
                    check(response.has("version") && response.has("enabled")) { "رد صلاحيات المسابقات غير مكتمل" }
                    response.optInt("version") == 1 && response.optBoolean("enabled")
                } catch (e: SupabaseException) {
                    if (!contestV2RevokesCachedReads(e)) throw e
                    false
                }
                requireContestOwner(owner)
                if (enabled) cache.put(owner, "contest-v2:enabled", "true")
                else purgeContestV2Reads(owner)
                enabled
            }
        }
    }

    fun contestV2ListCached(): List<JSONObject> = contestV2ListCached(contestV2Owner())

    private fun contestV2ListCached(owner: String): List<JSONObject> = synchronized(competitionSyncLock) {
        requireContestOwner(owner)
        val raw = if (cache.get(owner, "contest-v2:enabled") == "true")
            cache.get(owner, "contest-v2:list") else null
        val list = JSONArray(raw ?: "[]")
        requireContestOwner(owner)
        (0 until list.length()).map { list.getJSONObject(it) }
    }

    fun contestV2List(): List<JSONObject> {
        val owner = contestV2Owner()
        if (!online()) return contestV2ListCached(owner)
        val key = "contest-v2:list"
        return api.withExpectedAccount(owner) {
            synchronized(competitionSyncLock) {
                requireContestOwner(owner)
                val response = try {
                    withAuthRetry { api.rpc("contest_v2_list") }
                } catch (e: SupabaseException) {
                    requireContestOwner(owner)
                    if (contestV2RevokesCachedReads(e)) purgeContestV2Reads(owner)
                    throw e
                }
                val fresh = JSONArray(response)
                val list = (0 until fresh.length()).map { fresh.getJSONObject(it) }
                val ids = list.map { UUID.fromString(it.getString("id")).toString() }.toSet()
                check(ids.size == list.size) { "قائمة المسابقات غير مكتملة" }
                requireContestOwner(owner)
                offlineDb.runInTransaction(Runnable {
                    val previous = cache.get(owner, key)?.let(::JSONArray) ?: JSONArray()
                    (0 until previous.length()).map { previous.getJSONObject(it).getString("id") }
                        .filterNot { it in ids }.forEach { purgeContestV2Scope(owner, it, removeFromList = false) }
                    cache.put(owner, key, response)
                })
                list
            }
        }
    }

    private fun contestV2OnlineRpc(name: String, args: JSONObject = JSONObject(), owner: String = contestV2Owner()): JSONObject {
        requireContestOwner(owner)
        require(online()) { "هذه العملية تحتاج اتصالًا بالإنترنت" }
        return api.withExpectedAccount(owner) {
            val result = rpcObject(withAuthRetry { api.rpc(name, args) })
            requireContestOwner(owner)
            check(!result.has("error")) { result.optString("error", "رد غير متوقع") }
            result
        }
    }

    fun contestV2Setup(kind: String? = null, ids: List<String> = emptyList()): JSONObject =
        contestV2OnlineRpc("contest_v2_setup", if (kind == null) JSONObject() else
            JSONObject().put("p_scope_kind", kind).put("p_scope_ids", JSONArray(ids)))

    fun contestV2Draft(): JSONObject? {
        val owner = contestV2Owner()
        val draft = cache.get(owner, "contest-v2:draft")?.let(::JSONObject)
        requireContestOwner(owner)
        return draft
    }

    fun contestV2SaveDraft(draft: JSONObject) {
        val owner = contestV2Owner()
        val key = "contest-v2:draft"
        offlineDb.runInTransaction(Runnable {
            requireContestOwner(owner)
            val prior = cache.get(owner, key)?.let(::JSONObject)
            if (prior?.optBoolean("_submitted") == true) {
                check(prior.getString("p_op_id") == draft.getString("p_op_id")) { "تحقق من الطلب المرسل أولًا" }
                return@Runnable // Do not overwrite an unconfirmed submission, even with the same operation ID.
            }
            check(!draft.optBoolean("_submitted")) { "الطلب المرسل غير محفوظ" }
            cache.put(owner, key, draft.toString())
        })
    }

    fun contestV2Create(draft: JSONObject): JSONObject {
        val owner = contestV2Owner()
        val key = "contest-v2:draft"
        val op = draft.getString("p_op_id")
        require(UUID.fromString(op).toString() == op)
        val saved = offlineDb.runInTransaction(java.util.concurrent.Callable {
            requireContestOwner(owner)
            val prior = cache.get(owner, key)?.let(::JSONObject)
            check(prior == null || prior.optString("p_op_id") == op) { "تغيّرت المسودة" }
            // A retry reuses the persisted payload, never whatever the UI currently holds.
            if (prior?.optBoolean("_submitted") == true) {
                prior.apply { remove("_submitted") }
            } else {
                val request = JSONObject(draft.toString()).apply { remove("_submitted") }
                cache.put(owner, key, JSONObject(request.toString()).put("_submitted", true).toString())
                request
            }
        })
        val response = contestV2OnlineRpc("contest_v2_create", saved, owner)
        check(response.optString("approval_status") == "pending" && response.optString("id").isNotBlank())
        offlineDb.runInTransaction(Runnable {
            requireContestOwner(owner)
            val current = cache.get(owner, key)?.let(::JSONObject)
            if (current?.optString("p_op_id") == op && current.optBoolean("_submitted")) {
                offlineDb.cache().deleteExact(owner, key)
            }
        })
        return response
    }

    fun contestV2Certificate(contest: String, student: String, kind: String): JSONObject =
        contestV2OnlineRpc("contest_v2_certificate", JSONObject().put("p_contest", contest)
            .put("p_student", student).put("p_kind", kind))

    fun contestV2IssueCertificate(contest: String, student: String, version: Int, kind: String): JSONObject =
        contestV2OnlineRpc("contest_v2_issue_certificate", JSONObject().put("p_contest", contest)
            .put("p_student", student).put("p_version", version).put("p_kind", kind))

    fun contestV2Get(contest: String): JSONObject {
        require(UUID.fromString(contest).toString() == contest)
        val owner = contestV2Owner()
        if (!online()) return contestV2ListCached(owner).firstOrNull { it.optString("id") == contest } ?: JSONObject()
        return synchronized(competitionSyncLock) {
            requireContestOwner(owner)
            val response = try {
                contestV2OnlineRpc("contest_v2_get", JSONObject().put("p_contest", contest), owner)
            } catch (e: SupabaseException) {
                requireContestOwner(owner)
                if (contestV2RevokesCachedReads(e)) {
                    offlineDb.runInTransaction(Runnable { purgeContestV2Scope(owner, contest) })
                }
                throw e
            }
            requireContestOwner(owner)
            if (response.length() == 0) {
                offlineDb.runInTransaction(Runnable { purgeContestV2Scope(owner, contest) })
            } else check(response.optString("id") == contest) { "رد المسابقة غير مطابق" }
            response
        }
    }

    fun contestV2OverviewCached(contest: String, offset: Int): JSONObject =
        contestV2OverviewCached(contest, offset, contestV2Owner())

    private fun contestV2OverviewCached(contest: String, offset: Int, owner: String): JSONObject =
        synchronized(competitionSyncLock) {
            require(UUID.fromString(contest).toString() == contest && offset in 0..10000)
            requireContestOwner(owner)
            val result = if (cache.get(owner, "contest-v2:enabled") == "true")
                cache.get(owner, "contest-v2-overview:$contest:$offset")?.let(::JSONObject) else null
            requireContestOwner(owner)
            (result ?: JSONObject().put("available", false)).put("offline_snapshot", true)
        }

    fun contestV2Overview(contest: String, offset: Int = 0): JSONObject {
        require(UUID.fromString(contest).toString() == contest && offset in 0..10000)
        val owner = contestV2Owner()
        if (!online()) return contestV2OverviewCached(contest, offset, owner)
        return refreshContestV2Overview(contest, offset, owner) {
            contestV2OnlineRpc("contest_v2_overview", JSONObject().put("p_contest", contest)
                .put("p_offset", offset).put("p_limit", 100), owner)
        }
    }

    internal fun refreshContestV2Overview(contest: String, offset: Int, owner: String, fetch: () -> JSONObject): JSONObject =
        synchronized(competitionSyncLock) {
            require(UUID.fromString(contest).toString() == contest && offset in 0..10000)
            requireContestOwner(owner)
            val response = try {
                fetch()
            } catch (e: Exception) {
                requireContestOwner(owner)
                if (e is SupabaseException && contestV2RevokesCachedReads(e)) {
                    offlineDb.runInTransaction(Runnable { purgeContestV2Scope(owner, contest) })
                } else if (contestV2AllowsStaleRead(e)) {
                    val cached = contestV2OverviewCached(contest, offset, owner)
                    if (cached.optBoolean("available")) return@synchronized cached
                }
                throw e
            }
            requireContestOwner(owner)
            // Replace only after validating a complete authorized reply. A new first page
            // invalidates older pages atomically, since their ordering/visibility may differ.
            val available = response.getBoolean("available")
            if (available) {
                response.getJSONArray("rows")
                check(response.optInt("offset", offset) == offset) { "صفحة المسابقة غير مطابقة" }
            }
            offlineDb.runInTransaction(Runnable {
                requireContestOwner(owner)
                if (!available || offset == 0) {
                    offlineDb.cache().deletePrefixExact(owner, "contest-v2-overview:$contest:")
                }
                if (available) cache.put(owner, "contest-v2-overview:$contest:$offset", response.toString())
            })
            response.put("offline_snapshot", false)
        }

    fun contestV2CopyRejected(contest: String): JSONObject {
        val owner = contestV2Owner()
        val response = contestV2OnlineRpc("contest_v2_rejected_draft", JSONObject().put("p_contest", contest), owner)
        check(response.optBoolean("available")) { "لا يمكن إعادة تقديم هذا الطلب" }
        val draft = JSONObject(response.getJSONObject("draft").toString())
            .put("p_op_id", UUID.randomUUID().toString())
        requireContestOwner(owner)
        offlineDb.runInTransaction(Runnable {
            requireContestOwner(owner)
            check(cache.get(owner, "contest-v2:draft") == null) { "لديك مسودة محفوظة؛ أكملها أو احذفها أولًا" }
            cache.put(owner, "contest-v2:draft", draft.toString())
        })
        return response
    }

    fun contestV2EditSubmittedDraft(op: String): JSONObject {
        val owner = contestV2Owner()
        require(UUID.fromString(op).toString() == op)
        val before = cache.get(owner, "contest-v2:draft")?.let { JSONObject(it) } ?: error("لا توجد مسودة")
        check(before.optBoolean("_submitted") && before.optString("p_op_id") == op)
        val response = contestV2OnlineRpc("contest_v2_abandon_create", JSONObject().put("p_op", op), owner)
        requireContestOwner(owner)
        offlineDb.runInTransaction(Runnable {
            requireContestOwner(owner)
            val current = cache.get(owner, "contest-v2:draft")?.let { JSONObject(it) }
            check(current?.optString("p_op_id") == op) { "تغيّرت المسودة" }
            when (response.optString("status")) {
                "abandoned" -> {
                    before.remove("_submitted")
                    before.put("p_op_id", UUID.randomUUID().toString())
                    cache.put(owner, "contest-v2:draft", before.toString())
                }
                "submitted" -> offlineDb.cache().deleteExact(owner, "contest-v2:draft")
                else -> error("لم يؤكد الخادم حالة الطلب")
            }
        })
        return response
    }

    fun contestV2DiscardUnsentDraft(op: String) {
        val owner = contestV2Owner()
        offlineDb.runInTransaction(Runnable {
            requireContestOwner(owner)
            val current = cache.get(owner, "contest-v2:draft")?.let { JSONObject(it) } ?: return@Runnable
            check(!current.optBoolean("_submitted") && current.optString("p_op_id") == op) { "تحقق من الطلب المرسل أولًا" }
            offlineDb.cache().deleteExact(owner, "contest-v2:draft")
        })
    }

    fun contestV2Manage(contest: String): JSONObject =
        contestV2OnlineRpc("contest_v2_manage", JSONObject().put("p_contest", contest))

    // A conflict is retained until the server explicitly confirms its terminal decision.
    private fun settleContestCorrections(owner: String, contest: String) {
        val receipts = offlineDb.outbox().snapshotByDedupePrefix(owner, "contest-v2-op:$contest:")
            .filter { it.state == OutboxState.CONFLICT }
            .mapNotNull { row -> row.serverJson?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?.takeIf { it.optString("status") == "correction_requested" }
                ?.optString("correction_id")?.takeIf { id -> id.isNotBlank() && id != "null" }?.let { id -> id to row } }
        for (page in receipts.chunked(100)) {
            val response = JSONArray(withAuthRetry {
                api.rpc("contest_v2_correction_receipts", JSONObject().put("p_ids", JSONArray(page.map { it.first })))
            })
            val states = (0 until response.length()).associate { i ->
                val row = response.getJSONObject(i)
                row.getString("id") to row.getString("state")
            }
            requireContestOwner(owner)
            offlineDb.runInTransaction(Runnable {
                requireContestOwner(owner)
                for ((id, row) in page) {
                    val state = states[id]
                    if (state in setOf("approved", "rejected") && offlineDb.outbox().byId(owner, row.id) == row) {
                        cache.put(owner, "contest-v2-correction-receipt:$id", JSONObject().put("id", id).put("state", state).toString())
                        queue.done(row.id, owner)
                    }
                }
            })
        }
    }

    fun contestV2Corrections(contest: String, after: String? = null): JSONObject =
        contestV2OnlineRpc("contest_v2_corrections", JSONObject().put("p_contest", contest)
            .put("p_after", after ?: JSONObject.NULL).put("p_limit", 100))

    fun contestV2DecideCorrection(id: String, op: String, approve: Boolean, revision: Int): JSONObject =
        contestV2OnlineRpc("contest_v2_review_correction", JSONObject().put("p_op", op)
            .put("p_correction", id).put("p_approve", approve).put("p_expected", revision))

    fun contestV2Assign(contest: String, op: String, actor: String, halaqa: String,
        prayers: List<String>, from: String, until: String, active: Boolean,
        mosqueIds: List<String>? = null): JSONObject {
        val body = JSONObject().put("p_op", op)
            .put("p_contest", contest).put("p_actor", actor).put("p_halaqa", halaqa)
            .put("p_prayers", JSONArray(prayers)).put("p_from", from).put("p_until", until).put("p_active", active)
        if (mosqueIds != null) body.put("p_mosque_ids", JSONArray(mosqueIds))
        return contestV2OnlineRpc("contest_v2_assign_recorder", body)
    }

    /** Account-scoped cached list of approved mosques for fast offline prayer recording. */
    fun mosquesListCached(): List<JSONObject> {
        val owner = currentUserId() ?: return emptyList()
        val raw = cachedRawEntry(owner, "mosques:list")?.second ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    /** Fetches visible mosques from server when online, falling back to account-scoped local cache. */
    fun mosquesList(forceRefresh: Boolean = true): List<JSONObject> {
        val owner = currentUserId() ?: return emptyList()
        val cached = mosquesListCached()
        if (!forceRefresh && cached.isNotEmpty()) return cached
        if (!online()) return cached
        return runCatching {
            val raw = withAuthRetry { api.rpc("rc_mosques_list", JSONObject()) }
            val arr = JSONArray(raw)
            if (currentUserId() == owner) {
                cache.put(owner, "mosques:list", arr.toString())
                removeTableMemoPrefix("$owner|mosques:list")
            }
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }.getOrElse { cached }
    }

    /** Adds or updates a mosque in the caller's association (admin/supervisor/teacher). */
    fun mosqueUpsert(name: String, centerId: String? = null, id: String? = null, active: Boolean = true): JSONObject {
        val owner = currentUserId() ?: error("يجب تسجيل الدخول أولًا")
        val trimmed = name.trim()
        require(trimmed.length in 2..120) { "اسم المسجد يجب أن يكون بين حرفين و120 حرفًا" }
        require(online()) { "إضافة المسجد أو تعديله تحتاج اتصالًا بالإنترنت" }
        val payload = JSONObject()
            .put("p_id", id ?: JSONObject.NULL)
            .put("p_name", trimmed)
            .put("p_center_id", centerId ?: JSONObject.NULL)
            .put("p_active", active)
        val raw = withAuthRetry { api.rpc("rc_mosque_upsert", payload) }
        val row = JSONObject(raw)
        val existing = mosquesListCached().filterNot { it.optString("id") == row.optString("id") }.toMutableList()
        if (row.optBoolean("active", true)) existing.add(0, row)
        if (currentUserId() == owner) {
            cache.put(owner, "mosques:list", JSONArray(existing).toString())
            removeTableMemoPrefix("$owner|mosques:list")
        }
        return row
    }

    fun contestV2Participation(contest: String, op: String, students: List<String>, action: String, reason: String): JSONObject =
        contestV2OnlineRpc("contest_v2_participation", JSONObject().put("p_op", op)
            .put("p_contest", contest).put("p_students", JSONArray(students))
            .put("p_action", action).put("p_reason", reason))

    fun contestV2Suspend(contest: String, op: String, day: String, prayers: List<String>, active: Boolean, reason: String): JSONObject =
        contestV2OnlineRpc("contest_v2_suspend", JSONObject().put("p_op", op)
            .put("p_contest", contest).put("p_day", day).put("p_prayers", JSONArray(prayers))
            .put("p_active", active).put("p_reason", reason))

    fun contestV2Results(contest: String): List<JSONObject> {
        val owner = contestV2Owner()
        require(UUID.fromString(contest).toString() == contest)
        require(online()) { "عرض النتائج المعتمدة يحتاج اتصالًا بالإنترنت" }
        return api.withExpectedAccount(owner) {
            val result = mutableListOf<JSONObject>()
            val seen = hashSetOf<String>()
            var after: String? = null
            var version: Int? = null
            repeat(100) {
                val response = rpcObject(withAuthRetry { api.rpc("contest_v2_results", JSONObject()
                    .put("p_contest", contest).put("p_after_student", after ?: JSONObject.NULL).put("p_limit", 200)) })
                requireContestOwner(owner)
                val rows = response.getJSONArray("rows")
                val pageVersion = if (response.isNull("result_version")) null else response.getInt("result_version")
                if (it == 0) version = pageVersion else check(pageVersion == version) { "تغيّرت نسخة النتائج، حدّث الصفحة" }
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    check(seen.add(row.getString("student_key"))) { "نتائج مكررة" }
                    result.add(row)
                }
                val next = response.optString("next_after").takeUnless { token -> token.isBlank() || token == "null" }
                if (next == null) return@withExpectedAccount result
                check(next != after)
                after = next
            }
            error("تجاوزت النتائج حد القراءة")
        }
    }

    fun contestV2Action(contest: String, op: String, action: String, reason: String, review: Int): JSONObject {
        val owner = contestV2Owner()
        require(UUID.fromString(contest).toString() == contest && UUID.fromString(op).toString() == op)
        require(online()) { "القرار يحتاج اتصالًا بالإنترنت" }
        val args = JSONObject().put("p_op", op).put("p_contest", contest)
        val rpc = when (action) {
            "approve", "reject" -> {
                if (action == "reject") require(reason.trim().length in 3..500)
                args.remove("p_op")
                args.remove("p_contest")
                args.put("p_op_id", op).put("p_contest_id", contest).put("p_decision", action)
                    .put("p_reason", reason.trim().takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                "contest_v2_decide"
            }
            "signoff", "finalize" -> {
                require(review > 0)
                api.withExpectedAccount(owner) { settleContestCorrections(owner, contest) }
                check(offlineDb.outbox().countDedupePrefix(owner, "contest-v2-op:$contest:") == 0) {
                    "أكمل مزامنة جميع عمليات رصد هذه المسابقة ومراجعة تعارضاتها أولًا"
                }
                args.put("p_review", review)
                "contest_v2_$action"
            }
            "begin_review", "reopen" -> {
                require(reason.trim().length in 3..500)
                args.put("p_reason", reason.trim())
                "contest_v2_$action"
            }
            "pause", "resume", "archive", "cancel" -> {
                require(reason.trim().length in 3..500)
                args.put("p_action", action).put("p_reason", reason.trim())
                "contest_v2_transition"
            }
            else -> error("قرار غير مدعوم")
        }
        return api.withExpectedAccount(owner) {
            val response = rpcObject(withAuthRetry { api.rpc(rpc, args) })
            requireContestOwner(owner)
            check(response.length() > 0 && !response.has("error")) { "لم يؤكد الخادم القرار" }
            response
        }
    }

    fun contestV2Progress(contest: String, student: String): JSONObject {
        val owner = contestV2Owner()
        require(UUID.fromString(contest).toString() == contest && UUID.fromString(student).toString() == student)
        require(online()) { "عرض تقدم الطالب يحتاج اتصالًا بالإنترنت" }
        return api.withExpectedAccount(owner) {
            val response = rpcObject(withAuthRetry { api.rpc("contest_v2_progress",
                JSONObject().put("p_contest", contest).put("p_student", student)) })
            requireContestOwner(owner)
            response
        }
    }

    /** Raw authoritative rows and local outbox proposals are deliberately separate. */
    fun contestV2Daily(contest: String, day: String, refresh: Boolean = true): List<JSONObject> {
        val owner = contestV2Owner()
        val dataset = PrayerCompetitionSync.dataset(contest, day)
        return api.withExpectedAccount(owner) {
            synchronized(competitionSyncLock) {
                requireContestOwner(owner)
                if (refresh && online()) {
                    fun collect(start: String?): MobileDeltaCursor.Result<JSONObject>? =
                        MobileDeltaCursor.collect(start, { rawDeltaRows(owner, dataset) }) { token ->
                            requireContestOwner(owner)
                            val response = rpcObject(withAuthRetry {
                                api.rpc("contest_v2_delta", JSONObject().put("p_contest", contest)
                                    .put("p_day", day).put("p_cursor", token ?: JSONObject.NULL).put("p_limit", 100))
                            })
                            if (response.optBoolean("fallback_required")) {
                                requireContestOwner(owner)
                                offlineDb.runInTransaction(Runnable { purgeContestV2Day(owner, dataset) })
                            }
                            MobileDeltaJson.cursorPage(response)
                        }
                    val result = try {
                        settleContestCorrections(owner, contest)
                        val start = cache.deltaCursor(owner, dataset, day, day)
                        collect(start) ?: if (start != null) collect(null) else null
                    } catch (e: SupabaseException) {
                        if (contestV2RevokesCachedReads(e)) {
                            requireContestOwner(owner)
                            offlineDb.runInTransaction(Runnable { purgeContestV2Scope(owner, contest) })
                        }
                        throw e
                    }
                    requireContestOwner(owner)
                    if (result != null) {
                        require(result.rows.size <= 10000)
                        offlineDb.runInTransaction(Runnable {
                            cache.commitDeltaEntries(owner, dataset, result.upserts, result.deletes, result.cursor, day, day, result.rows.size, result.snapshot)
                            offlineDb.cache().deletePrefixExact(owner, "contest-v2-ack:$dataset:")
                        })
                    } else return@synchronized emptyList()
                }
                if (cache.deltaCursor(owner, dataset, day, day) == null) return@synchronized emptyList()
                val proposals = offlineDb.outbox().snapshotByDedupePrefix(owner, "contest-v2-op:$contest:$day:")
                    .filter { it.path == PrayerCompetitionSync.RECORD_PATH }
                    .mapNotNull { item -> item.body?.let { raw ->
                        runCatching { JSONObject(raw) }.getOrNull()?.takeIf {
                            it.optString("p_contest") == contest && it.optString("p_day") == day
                        }?.apply { put("local_state", if (item.state != OutboxState.PENDING) "review" else "pending") }
                    } }
                    .groupBy { it.optString("p_student") + ":" + it.optString("p_prayer") }
                val acknowledgements = offlineDb.cache().firstChunks(owner, "contest-v2-ack:$dataset:")
                    .associate { it.cacheKey to it.jsonValue }
                val output = rawDeltaRows(owner, dataset).flatMap { entry ->
                    val rows = entry.value.getJSONArray("rows")
                    (0 until rows.length()).map { i ->
                        val row = JSONObject(rows.getJSONObject(i).toString())
                        val cell = row.getString("student_id") + ":" + row.getString("prayer")
                        if (row.has("fact_revision")) {
                            val pending = proposals[cell].orEmpty()
                            val ack = acknowledgements["contest-v2-ack:$dataset:$cell"]
                            if (pending.isNotEmpty()) row.put("local_proposals", JSONArray(pending))
                            else if (ack != null) row.put("local_ack", JSONObject(ack))
                        }
                        row
                    }
                }
                requireContestOwner(owner)
                output
            }
        }
    }

    /** One durable operation per cell/kind until acknowledged; no last-write-wins replacement. */
    fun contestV2QueueRecord(contest: String, day: String, student: String, prayer: String,
        kind: String, status: String, mosque: String?, expected: Int): String {
        val owner = contestV2Owner()
        val op = enqueueContestV2Record(owner, contest, day, student, prayer, kind, status, mosque, expected)
        competitionMutationEpoch.value += 1
        return op
    }

    fun contestV2QueueBatch(contest: String, day: String, cells: List<JSONObject>,
        kind: String, status: String, mosque: String?): Int {
        require(cells.size in 1..100)
        require(cells.map { it.getString("student_id") + ":" + it.getString("prayer") }.distinct().size == cells.size)
        val owner = contestV2Owner()
        offlineDb.runInTransaction(Runnable {
            cells.forEach { cell ->
                enqueueContestV2Record(owner, contest, day, cell.getString("student_id"), cell.getString("prayer"),
                    kind, status, mosque, cell.getInt(if (kind == "fact") "fact_revision" else "override_revision"))
            }
        })
        competitionMutationEpoch.value += 1
        return cells.size
    }

    private fun enqueueContestV2Record(owner: String, contest: String, day: String, student: String, prayer: String,
        kind: String, status: String, mosque: String?, expected: Int): String {
        val dataset = PrayerCompetitionSync.dataset(contest, day)
        require(UUID.fromString(student).toString() == student)
        require(prayer in setOf("fajr", "dhuhr", "asr", "maghrib", "isha"))
        require(expected >= 0 && kind in setOf("fact", "override"))
        require(if (kind == "fact") status in setOf("in_mosque", "outside_mosque", "not_prayed")
            else status in setOf("excused", "condition_unmet", "none"))
        require(if (status == "in_mosque") !mosque.isNullOrBlank() && mosque.trim().length <= 120 else mosque == null)
        val op = UUID.randomUUID().toString()
        val dedupe = "contest-v2-op:$contest:$day:$student:$prayer:$kind:"
        offlineDb.runInTransaction(Runnable {
            requireContestOwner(owner)
            check(cache.get(owner, "contest-v2:enabled") == "true") { "ميزة المسابقات غير مفعّلة" }
            check(cache.deltaCursor(owner, dataset, day, day) != null) { "حدّث كشف اليوم أولًا" }
            val row = cache.get(owner, "mobile-delta:v1:$dataset:row:$student")
                ?.let { MobileDeltaJson.row(JSONObject(it)).value }?.getJSONArray("rows")
                ?.let { rows -> (0 until rows.length()).map { rows.getJSONObject(it) }.firstOrNull { it.optString("prayer") == prayer } }
                ?: error("السجل خارج النطاق المحفوظ")
            check(row.has(if (kind == "fact") "fact_revision" else "override_revision") && row.optString("status") != "suspended") { "الرصد غير متاح" }
            check(kind != "override" || row.optBoolean("can_override")) { "ليس لديك صلاحية اعتماد الأعذار" }
            check(row.getInt(if (kind == "fact") "fact_revision" else "override_revision") == expected) { "تغيّر السجل، حدّث الكشف" }
            check(offlineDb.outbox().countDedupePrefix(owner, dedupe) == 0) { "يوجد تعديل محفوظ لهذه الصلاة، زامن أولًا" }
            check(cache.get(owner, "contest-v2-ack:$dataset:$student:$prayer") == null) { "حدّث الكشف بعد الحفظ السابق" }
            val body = JSONObject().put("p_op", op).put("p_contest", contest).put("p_student", student)
                .put("p_day", day).put("p_prayer", prayer).put("p_kind", kind).put("p_status", status)
                .put("p_mosque", mosque?.trim() ?: JSONObject.NULL).put("p_expected", expected)
            queue.add(owner, "POST", PrayerCompetitionSync.RECORD_PATH, body.toString(),
                dedupe = dedupe + op, entityTable = PrayerCompetitionSync.ENTITY, entityId = op, preserveExisting = true)
        })
        return op
    }

    private fun flushContestV2Records(owner: String, items: List<OfflineQueue.Item>): Int {
        require(items.size in 1..100)
        val bodies = items.map { JSONObject(requireNotNull(it.body)) }
        val contest = bodies.first().getString("p_contest")
        check(bodies.all { it.getString("p_contest") == contest })
        val results = if (items.size == 1) {
            try {
                listOf(rpcObject(withAuthRetry { api.rpc("contest_v2_record", bodies.single()) }))
            } catch (e: SupabaseException) {
                if (e.status == 403 || e.sqlState == "42501") {
                    synchronized(competitionSyncLock) {
                        requireContestOwner(owner)
                        offlineDb.runInTransaction(Runnable {
                            purgeContestV2Day(owner, PrayerCompetitionSync.dataset(contest, bodies.single().getString("p_day")))
                        })
                    }
                }
                throw e
            }
        } else {
            val payload = JSONArray()
            bodies.forEach { body ->
                payload.put(JSONObject().put("op_id", body.getString("p_op"))
                    .put("student_id", body.getString("p_student")).put("day", body.getString("p_day"))
                    .put("prayer", body.getString("p_prayer")).put("kind", body.getString("p_kind"))
                    .put("status", body.getString("p_status")).put("mosque", body.get("p_mosque"))
                    .put("expected_revision", body.getInt("p_expected")))
            }
            val response = try {
                JSONArray(withAuthRetry { api.rpc("contest_v2_record_batch", JSONObject()
                    .put("p_contest", contest).put("p_items", payload)) })
            } catch (e: SupabaseException) {
                if (e.status == 403 || e.sqlState == "42501") synchronized(competitionSyncLock) {
                    requireContestOwner(owner)
                    offlineDb.runInTransaction(Runnable {
                        bodies.map { PrayerCompetitionSync.dataset(contest, it.getString("p_day")) }.distinct()
                            .forEach { purgeContestV2Day(owner, it) }
                    })
                }
                throw e
            }
            check(response.length() == items.size) { "لم يؤكد الخادم جميع عناصر الدفعة" }
            (0 until response.length()).map { response.getJSONObject(it) }
        }
        requireContestOwner(owner)
        var saved = 0
        synchronized(competitionSyncLock) {
            withOperationalQueue(owner) {
            offlineDb.runInTransaction(Runnable {
                requireContestOwner(owner)
                results.forEachIndexed { index, ack ->
                    val item = items[index]
                    val body = bodies[index]
                    val dataset = PrayerCompetitionSync.dataset(contest, body.getString("p_day"))
                    val revision = (ack.opt("revision") as? Number)?.toInt()
                    val correctionId = ack.optString("correction_id").takeUnless { it.isBlank() || it == "null" }
                    val outcome = PrayerCompetitionSync.ack(ack.optString("status"), revision, correctionId, body.getInt("p_expected"))
                    when (outcome) {
                        PrayerCompetitionSync.Ack.SAVED -> {
                            val cell = body.getString("p_student") + ":" + body.getString("p_prayer")
                            cache.put(owner, "contest-v2-ack:$dataset:$cell", ack.toString())
                            queue.done(item.id, owner)
                            saved++
                        }
                        PrayerCompetitionSync.Ack.REVIEW -> queue.markConflict(item.id, owner,
                            "أرسل طلب التصحيح للخادم؛ ينتظر المراجعة", ack.toString())
                        PrayerCompetitionSync.Ack.RETRY -> {
                            val code = ack.optString("code")
                            if (ack.optString("status") == "error" && code in setOf("42501", "22023", "22P02", "22007", "22008", "22003")) {
                                if (code == "42501") purgeContestV2Day(owner, dataset)
                                queue.markBlocked(item.id, owner, "رفض الخادم عنصر الرصد [$code]؛ بقي محفوظًا للمراجعة")
                            } else {
                                queue.fail(item.id, owner, "لم يؤكد الخادم حفظ عنصر الرصد")
                                if (item.attempts >= 6) queue.markBlocked(item.id, owner, "تكرر رد غير مكتمل من الخادم")
                            }
                        }
                    }
                }
            })
            }
        }
        competitionMutationEpoch.value += 1
        return saved
    }

    fun contestsMine(force: Boolean = false): List<Contest> = storedRpcList("contest_my", force).map(Contest::fromJson)
    fun contestsAdmin(force: Boolean = false): List<Contest> = storedRpcList("contest_admin_list", force).map(Contest::fromJson)
    fun contestsVisible(force: Boolean = false): List<Contest> = storedRpcList("contest_visible", force).map(Contest::fromJson)
    /** Halaqat the caller may attach a contest to: the donor's linked halaqat, or every active halaqa for the admin. */
    fun contestHalaqas(force: Boolean = false): List<JSONObject> = storedRpcList("contest_donor_halaqas", force)

    fun contestSubmit(draft: ContestDraft, halaqaId: String?): String {
        require(online()) { "إرسال المسابقة يحتاج اتصالاً بالإنترنت" }
        val errors = ContestRules.validate(draft)
        require(errors.isEmpty()) { errors.values.first() }
        val args = JSONObject().put("p_name", draft.name.trim()).put("p_title", draft.title.trim())
            .put("p_conditions", draft.conditions.trim()).put("p_reward", draft.reward.trim())
            .put("p_halaqa", halaqaId ?: JSONObject.NULL)
            .put("p_starts_on", draft.startsOn?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("p_ends_on", draft.endsOn?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        return jsonRpc("contest_submit", args).trim().trim('"')
    }

    /** Admin decision. Returns false when the contest was already decided by someone else. */
    fun contestDecide(contest: Contest, approve: Boolean, reason: String, halaqaId: String?, linkDonor: Boolean): Boolean {
        require(online()) { "القرار يحتاج اتصالاً بالإنترنت" }
        val to = if (approve) ContestStatus.APPROVED else ContestStatus.REJECTED
        val err = ContestRules.decisionError(contest.status, to, reason, halaqaId)
        require(err == null) { when (err) { "reason" -> "اكتب سبب الرفض (3 أحرف على الأقل)"; "halaqa" -> "اختر الحلقة قبل الاعتماد"; else -> "تم البت في المسابقة سابقًا" } }
        val args = JSONObject().put("p_id", contest.id).put("p_status", to.wire)
            .put("p_reason", reason.trim().ifBlank { JSONObject.NULL })
            .put("p_halaqa", halaqaId ?: JSONObject.NULL).put("p_link_donor", linkDonor)
        return jsonRpc("contest_decide", args).trim() == "true"
    }

    fun supportCards(force: Boolean = false): List<JSONObject> = storedRpcList("rc49_support_cards", force)

    fun supportSaveCard(card: JSONObject): String {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return JSONObject(jsonRpc("rc49_support_save_card", JSONObject().put("p", card))).optString("id")
    }

    fun supportPledge(cardId: String, periods: List<String>, anonymous: Boolean): Int {
        require(online()) { "يلزم اتصال بالإنترنت" }
        val args = JSONObject().put("p_card", cardId).put("p_periods", JSONArray(periods)).put("p_anonymous", anonymous)
        return JSONObject(jsonRpc("rc48_support_pledge", args)).optInt("created")
    }

    fun supportCancel(pledgeId: String): Boolean {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return jsonRpc("rc48_support_cancel", JSONObject().put("p_pledge", pledgeId)).trim() == "true"
    }

    fun supportConfirm(pledgeId: String): Boolean {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return jsonRpc("rc48_support_confirm", JSONObject().put("p_pledge", pledgeId)).trim() == "true"
    }

    fun supportDeliver(pledgeId: String, text: String, imageDataUrl: String?, thanks: String = ""): Boolean {
        require(online()) { "يلزم اتصال بالإنترنت" }
        val args = JSONObject().put("p_pledge", pledgeId).put("p_text", text).put("p_image", imageDataUrl ?: JSONObject.NULL)
            .put("p_thanks", thanks.ifBlank { null } ?: JSONObject.NULL)
        return jsonRpc("rc49_support_deliver", args).trim() == "true"
    }

    fun myPledges(force: Boolean = false): List<JSONObject> = storedRpcList("rc49_my_pledges", force)

    fun supportDefaults(force: Boolean = false): JSONObject =
        JSONObject(storedRpcText("rc49_support_defaults", JSONObject(), force))

    fun setSupportDefaults(p: JSONObject): Boolean {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return jsonRpc("rc49_support_set_defaults", JSONObject().put("p", p)).trim() == "true"
    }

    fun submitTransfer(pledgeId: String, ref: String, imageDataUrl: String?): Boolean {
        require(online()) { "يلزم اتصال بالإنترنت" }
        val args = JSONObject().put("p_pledge", pledgeId).put("p_ref", ref).put("p_image", imageDataUrl ?: JSONObject.NULL)
        return jsonRpc("rc49_support_submit_transfer", args).trim() == "true"
    }

    fun donorImpact(): JSONObject {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return JSONObject(jsonRpc("rc49_donor_impact", JSONObject()))
    }

    fun donorReport(month: String): JSONObject {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return JSONObject(jsonRpc("rc49_donor_report", JSONObject().put("p_month", month)))
    }

    /**
     * RC83: a month's donor report kept on the device. Finished months older than last month never change, so they are read once.
     * This month and last month are read again at most once per cycle (RefreshGate), then served from the stored copy.
     */
    fun donorReportStored(month: String, volatile: Boolean): JSONObject? {
        val owner = currentUserId() ?: return null
        val key = "donor-report:$month"
        val cached = cache.get(owner, key, maxAge = null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        val due = cached == null || (volatile && RefreshGate.due(key))
        if (!due || !online()) return cached
        val fresh = runCatching { donorReport("$month-01") }.getOrNull() ?: return cached
        cache.put(owner, key, fresh.toString())
        if (volatile) RefreshGate.mark(key)
        return fresh
    }

    /** RC83: photos of a month's winners (student id → photo). Empty when the owner turned the setting off. Stored on the device per month. */
    fun donorAwardPhotos(month: String): Map<String, String> {
        val owner = currentUserId() ?: return emptyMap()
        val m = month.take(7)
        val key = "award-photos:$m"
        val cached = cache.get(owner, key, maxAge = null)
        val raw = if ((cached == null || RefreshGate.due(key)) && online()) {
            runCatching { jsonRpc("rc83_donor_award_photos", JSONObject().put("p_month", "$m-01")) }.getOrNull()
                ?.also { cache.put(owner, key, it); RefreshGate.mark(key) } ?: cached
        } else cached
        val obj = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return emptyMap()
        return obj.keys().asSequence().mapNotNull { k -> obj.optString(k).takeIf { it.startsWith("data:image/") }?.let { k to it } }.toMap()
    }

    /** RC83: whether donors may see winners' photos (set by the system administrator; on by default). */
    fun donorPhotosSetting(): Boolean =
        table("app_settings", "select=id,donor_show_photos&limit=1", forceRefresh = online()).optJSONObject(0)?.optBoolean("donor_show_photos", true) ?: true

    fun setDonorPhotosSetting(on: Boolean) {
        patchConfirmed("app_settings", "id=eq.1", JSONObject().put("donor_show_photos", on))
        RefreshGate.invalidate()
    }

    fun donorNews(force: Boolean = false): List<JSONObject> = storedRpcList("rc49_news_list", force)

    fun saveNews(p: JSONObject): String {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return JSONObject(jsonRpc("rc49_news_save", JSONObject().put("p", p))).optString("id")
    }

    fun donorSuggest(text: String): Boolean {
        require(online()) { "يلزم اتصال بالإنترنت" }
        return jsonRpc("rc49_donor_suggest", JSONObject().put("p_text", text)).trim() == "true"
    }

    fun donorSuggestions(force: Boolean = false): List<JSONObject> = storedRpcList("rc49_suggestions", force)

    /** The delivery proof photo as a data URL, or null. Fetched on demand because it is large. */
    fun supportProof(pledgeId: String, kind: String = "delivery"): String? {
        require(online()) { "يلزم اتصال بالإنترنت" }
        val raw = jsonRpc("rc49_support_proof", JSONObject().put("p_pledge", pledgeId).put("p_kind", kind)).trim()
        if (raw.isEmpty() || raw == "null") return null
        val value = if (raw.startsWith("\"")) org.json.JSONTokener(raw).nextValue() as? String else raw
        return value?.takeIf { it.startsWith("data:image/") }
    }

    /** RC40: hifz / review / sard / tathbit pages per student and halaqa (sard = span). Falls back to empty if the RPC is missing. */
    fun observerBreakdown(from: String, to: String): JSONObject {
        require(online()) { "المراقب يحتاج اتصالاً بالخادم" }
        val raw = withAuthRetry { api.rpc("rc40_observer_breakdown", JSONObject().put("p_from", from).put("p_to", to)) }
        return JSONObject(raw)
    }

    /** RC42: one student's recitations and attendance counts for the observer (read-only RPC). */
    fun observerStudentDetail(studentId: String, from: String, to: String): JSONObject {
        require(online()) { "المراقب يحتاج اتصالاً بالخادم" }
        val raw = withAuthRetry { api.rpc("rc42_observer_student_detail", JSONObject().put("p_student", studentId).put("p_from", from).put("p_to", to)) }
        return JSONObject(raw)
    }

    fun observerRequests(): org.json.JSONArray {
        require(online()) { "هذه الصفحة تحتاج اتصالاً بالخادم" }
        return org.json.JSONArray(withAuthRetry { api.rpc("rc32_observer_requests", JSONObject()) })
    }

    fun observerSubmitRequest(studentId: String, kind: String, note: String) {
        require(online()) { "إرسال الطلب يحتاج اتصالاً بالخادم" }
        require(note.trim().length >= 3) { "اكتب سبب الطلب" }
        withAuthRetry { api.rpc("rc32_observer_submit_request", JSONObject().put("p_student", studentId).put("p_kind", kind).put("p_note", note.trim())) }
    }

    // ---- RC52: reward requests, catalog, settings and per-request message threads ----
    fun rewardSettings(force: Boolean = false): JSONObject = JSONObject(storedRpcText("rc52_settings", JSONObject(), force))
    fun setRewardSettings(json: JSONObject) { require(online()) { "يلزم اتصال بالإنترنت" }; jsonRpc("rc52_set_settings", JSONObject().put("p", json)) }
    fun rewardOptions(force: Boolean = false): List<JSONObject> = storedRpcList("rc52_reward_options", force)
    fun rewardOptionSave(json: JSONObject) { require(online()) { "يلزم اتصال بالإنترنت" }; jsonRpc("rc52_reward_option_save", JSONObject().put("p", json)) }
    fun rewardOptionDelete(id: String) { require(online()) { "يلزم اتصال بالإنترنت" }; jsonRpc("rc52_reward_option_delete", JSONObject().put("p_id", id)) }

    fun rewardRequest(studentId: String, month: String, kind: String, optionId: String?, amount: Double?, currency: String?, note: String, anonymous: Boolean): JSONObject {
        require(online()) { "إرسال الطلب يحتاج اتصالاً بالخادم" }
        return JSONObject(jsonRpc("rc52_reward_request", JSONObject()
            .put("p_student", studentId).put("p_month", month).put("p_kind", kind)
            .put("p_option", optionId ?: JSONObject.NULL).put("p_amount", amount ?: JSONObject.NULL)
            .put("p_currency", currency ?: JSONObject.NULL).put("p_note", note.trim()).put("p_anonymous", anonymous)))
    }

    fun myRewards(force: Boolean = false): List<JSONObject> = storedRpcList("rc52_my_rewards", force)
    fun adminRewards(force: Boolean = false): List<JSONObject> = storedRpcList("rc52_admin_rewards", force)

    private fun rc52Bool(name: String, args: JSONObject, failure: String) {
        require(online()) { "يلزم اتصال بالإنترنت" }
        if (!jsonRpc(name, args).trim().equals("true", true)) error(failure)
    }
    fun rewardDecide(id: String, approve: Boolean, note: String) =
        rc52Bool("rc52_reward_decide", JSONObject().put("p_id", id).put("p_approve", approve).put("p_note", note.trim().ifBlank { JSONObject.NULL }), "تمت معالجة الطلب سابقًا")
    fun rewardSubmitTransfer(id: String, ref: String, image: String?) =
        rc52Bool("rc52_reward_submit_transfer", JSONObject().put("p_id", id).put("p_ref", ref).put("p_image", image ?: JSONObject.NULL), "تعذّر إرسال الإثبات؛ الطلب ليس بانتظار تحويل")
    fun rewardConfirm(id: String) = rc52Bool("rc52_reward_confirm", JSONObject().put("p_id", id), "تعذّر تأكيد الاستلام")
    fun rewardDeliver(id: String, text: String, image: String?, thanks: String) =
        rc52Bool("rc52_reward_deliver", JSONObject().put("p_id", id).put("p_text", text).put("p_image", image ?: JSONObject.NULL).put("p_thanks", thanks.ifBlank { JSONObject.NULL }), "أكّد الاستلام أولًا")
    fun rewardCancel(id: String) = rc52Bool("rc52_reward_cancel", JSONObject().put("p_id", id), "لا يمكن إلغاء الطلب في هذه المرحلة")
    fun rewardProof(id: String, kind: String): String? {
        require(online()) { "يلزم اتصال بالإنترنت" }
        val raw = jsonRpc("rc52_reward_proof", JSONObject().put("p_id", id).put("p_kind", kind)).trim()
        if (raw.isEmpty() || raw == "null") return null
        val value = if (raw.startsWith("\"")) org.json.JSONTokener(raw).nextValue() as? String else raw
        return value?.takeIf { it.startsWith("data:image/") }
    }
    fun threadGet(kind: String, refId: String): List<JSONObject> {
        require(online()) { "المحادثة تحتاج اتصالاً بالخادم" }
        val arr = JSONObject(jsonRpc("rc52_thread_get", JSONObject().put("p_kind", kind).put("p_ref", refId))).optJSONArray("messages") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    fun threadPost(kind: String, refId: String, body: String) =
        rc52Bool("rc52_thread_post", JSONObject().put("p_kind", kind).put("p_ref", refId).put("p_body", body.trim()), "تعذّر إرسال الرسالة")

    // RC60: donor chats — admin conversation list, direct (general) chat, read/send by thread id.
    fun chatOverview(): JSONObject {
        require(online()) { "المحادثات تحتاج اتصالاً بالخادم" }
        return JSONObject(jsonRpc("rc54_chat_overview", JSONObject()))
    }
    fun chatOpenDirect(donorId: String): String {
        require(online()) { "المحادثة تحتاج اتصالاً بالخادم" }
        return jsonRpc("rc54_thread_open", JSONObject().put("p_donor", donorId)).trim().trim('"')
    }
    fun chatThreadById(threadId: String): List<JSONObject> {
        require(online()) { "المحادثة تحتاج اتصالاً بالخادم" }
        val arr = JSONObject(jsonRpc("rc54_thread_get_by_id", JSONObject().put("p_tid", threadId))).optJSONArray("messages") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    fun chatPostById(threadId: String, body: String) =
        rc52Bool("rc54_thread_post_by_id", JSONObject().put("p_tid", threadId).put("p_body", body.trim()), "تعذّر إرسال الرسالة")
    /** RC66: this association's subscription state (null when offline or the RC66 SQL is not applied yet). */
    fun mySubscription(): JSONObject? {
        if (!online()) return null
        return runCatching { JSONObject(jsonRpc("rc66_my_subscription", JSONObject())) }.getOrNull()
    }

    /** RC65: students the signed-in person may examine (server list, which also covers independent examiners; offline: the cached students). */
    fun examStudents(): List<JSONObject> {
        if (online()) {
            val rows = runCatching { JSONArray(jsonRpc("rc65_exam_students", JSONObject())) }.getOrNull()
            if (rows != null) return (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
        }
        return students().filter { it.status == "active" }.map {
            JSONObject().put("id", it.id).put("full_name", it.fullName).put("halaqa_id", it.halaqaId ?: JSONObject.NULL).put("halaqa_name", "")
        }
    }

    /** Best effort: sends the push for the message just written (the edge function may not be deployed on every project). */
    fun chatPush() { runCatching { withAuthRetry { api.function("halaqati-chat-push", JSONObject()) } } }

    fun observerResolve(requestId: String, approved: Boolean, note: String) {
        require(online()) { "الرد على الطلب يحتاج اتصالاً بالخادم" }
        val raw = withAuthRetry {
            api.rpc("rc32_observer_resolve", JSONObject().put("p_id", requestId).put("p_status", if (approved) "approved" else "declined").put("p_note", note.trim().ifBlank { JSONObject.NULL }))
        }.trim()
        if (!raw.equals("true", true)) error("الطلب غير موجود أو تم الرد عليه سابقًا")
    }

    fun observerDeleteRequest(requestId: String) {
        require(online()) { "حذف الطلب يحتاج اتصالاً بالخادم" }
        runCatching {
            withAuthRetry { api.rpc("rc_observer_delete_request", JSONObject().put("p_id", requestId)) }
        }.onFailure { err ->
            val msg = err.message.orEmpty()
            if (msg.contains("PGRST202", true) || msg.contains("Could not find the function", true)) {
                error("دالة حذف الطلبات لم تُفعَّل على الخادم بعد. طبّق ترحيل 20261227_observer_delete_request.sql أولًا.")
            }
            throw err
        }
    }

    fun rejectAccount(userId: String, reason: String) {
        requireDirectAccountConnection()
        withAuthRetry {
            api.patch(
                "profiles",
                "id=eq.$userId",
                JSONObject()
                    .put("approval_status", "rejected")
                    .put("active", false)
                    .put("rejection_reason", reason.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL),
            )
        }
    }

    fun setAccountActive(userId: String, active: Boolean) {
        requireDirectAccountConnection()
        withAuthRetry { api.patch("profiles", "id=eq.$userId", JSONObject().put("active", active)) }
    }

    fun changeAccountRole(userId: String, role: String) {
        requireDirectAccountConnection()
        require(role in setOf("guardian", "teacher", "supervisor", "observer", "admin")) { "الصلاحية المطلوبة غير صالحة" }
        withAuthRetry {
            api.patch(
                "profiles",
                "id=eq.$userId&role=neq.admin",
                JSONObject().put("role", role).put("requested_role", role),
            )
        }
    }

    fun deleteAccountPermanently(userId: String) {
        requireDirectAccountConnection()
        val raw = withAuthRetry { api.rpc("admin_delete_account", JSONObject().put("target_user", userId)) }.trim()
        if (raw.equals("false", true) || raw.isBlank()) error("تعذر حذف الحساب نهائياً")
    }

    fun guardianAccounts(forceRefresh: Boolean = false): JSONArray {
        val owner = currentUserId() ?: return JSONArray()
        val cached = cache.get(owner, CACHE_GUARDIAN_ACCOUNTS, null)?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (!forceRefresh && cached != null) return cached
        if (!online()) return cached ?: JSONArray()
        return runCatching {
            val raw = withAuthRetry { api.rpc("list_guardian_accounts") }
            JSONArray(raw)
        }.onSuccess { cache.put(owner, CACHE_GUARDIAN_ACCOUNTS, it.toString()) }
            .getOrElse { cached ?: JSONArray() }
    }


    /** Relationship rows, not email or legacy primary display pointers, are the authority. */
    fun guardianLinks(studentId: String, forceRefresh: Boolean = false): List<StudentGuardianRules.GuardianOption> {
        require(studentId.isNotBlank()) { "الطالب غير صالح" }
        val query = "select=guardian_id&student_id=eq.$studentId&order=guardian_id.asc"
        val owner = currentUserId() ?: error("الجلسة غير صالحة")
        val rows = if (forceRefresh && online()) {
            withAuthRetry { api.select("student_guardians", query) }.also {
                cache.put(owner, "table:student_guardians:${query.hashCode()}", it.toString())
            }
        } else table("student_guardians", query)
        val accounts = guardianAccounts(forceRefresh)
        val options = (0 until accounts.length()).mapNotNull { i -> accounts.optJSONObject(i) }.map { row ->
            StudentGuardianRules.GuardianOption(
                id = row.optString("id"),
                fullName = row.optString("full_name").ifBlank { "ولي أمر مرتبط" },
                email = row.optString("email").takeIf { it.isNotBlank() && it != "null" },
                phone = row.optString("phone").takeIf { it.isNotBlank() && it != "null" },
            )
        }
        val ids = (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.optString("guardian_id") }
        return StudentGuardianRules.linkedOptions(ids, options)
    }

    /** Administrative removal needs server confirmation; it must never enter the legacy outbox. */
    fun unlinkGuardian(studentId: String, guardianId: String, reason: String) {
        requireConfirmedMutationConnection()
        require(studentId.isNotBlank() && guardianId.isNotBlank() && reason.isNotBlank())
        val result = rpcObject("rc_unlink_guardian", JSONObject()
            .put("p_student_id", studentId).put("p_guardian_id", guardianId).put("p_reason", reason.trim()))
        check(result.optBoolean("ok", false)) { result.optString("error").ifBlank { "تعذر إزالة الارتباط" } }
        invalidateTableCache("student_guardians")
        currentUserId()?.let { cache.invalidate(it, CACHE_GUARDIAN_ACCOUNTS) }
    }

    /** Administrative addition of an additional equal guardian link; requires server confirmation. */
    fun adminLinkGuardian(studentId: String, guardianId: String, reason: String = "") {
        requireConfirmedMutationConnection()
        require(studentId.isNotBlank() && guardianId.isNotBlank()) { "بيانات الطالب أو ولي الأمر غير صالحة" }
        val args = JSONObject()
            .put("p_student_id", studentId)
            .put("p_guardian_id", guardianId)
            .put("p_reason", reason.trim().ifBlank { "ربط مباشر من مسؤول النظام" })
        val result = rpcObject("rc_admin_link_guardian", args)
        check(result.optBoolean("ok", false)) { result.optString("error").ifBlank { "تعذر ربط ولي الأمر" } }
        invalidateTableCache("student_guardians")
        currentUserId()?.let { cache.invalidate(it, CACHE_GUARDIAN_ACCOUNTS) }
    }

    private fun pendingPrimaryGuardianId(studentId: String): Pair<Boolean, String?> {
        val pending = queueSnapshot(2_000)
            .asSequence()
            .filter { it.path == "/rest/v1/rpc/set_student_primary_guardian" }
            .mapNotNull { item ->
                val body = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@mapNotNull null
                if (body.optString("p_student_id") != studentId) return@mapNotNull null
                item.created to if (!body.has("p_guardian_id") || body.isNull("p_guardian_id")) null
                else body.optString("p_guardian_id").takeIf { it.isNotBlank() }
            }
            .maxByOrNull { it.first }
        return if (pending == null) false to null else true to pending.second
    }

    fun primaryGuardianId(studentId: String, forceRefresh: Boolean = false): String? {
        if (studentId.isBlank()) return null
        pendingPrimaryGuardianId(studentId).let { pending -> if (pending.first) return pending.second }
        val rows = table(
            "student_guardians",
            "select=guardian_id,is_primary&student_id=eq.$studentId&is_primary=eq.true&limit=1",
            forceRefresh = forceRefresh,
        )
        return rows.optJSONObject(0)?.optString("guardian_id")?.takeIf { it.isNotBlank() }
    }

    fun linkPrimaryGuardian(studentId: String, guardianId: String?) {
        require(studentId.isNotBlank()) { "الطالب غير صالح" }
        val args = JSONObject().put("p_student_id", studentId)
        if (guardianId.isNullOrBlank()) args.put("p_guardian_id", JSONObject.NULL) else args.put("p_guardian_id", guardianId)
        // Always use the same durable outbox as the student write. For a new student this guarantees
        // that the student INSERT is uploaded before the guardian FK/RPC, while existing students still
        // update optimistically through pendingPrimaryGuardianId().
        queued(
            "POST",
            "/rest/v1/rpc/set_student_primary_guardian",
            args,
            dedupe = "student-guardian:$studentId",
        )
        currentUserId()?.let { owner ->
            cache.invalidate(owner, "table:student_guardians:")
            cache.invalidate(owner, CACHE_GUARDIAN_ACCOUNTS)
        }
    }


    // Report Studio live draft: no legacy table cache, fallback, cross-account reads or broad scope.
    internal fun reportStudioSessionBinding(owner: String): String = api.withExpectedAccount(owner) {
        check(currentUserId() == owner && online()) { "Report access requires current online account" }
        val token = checkNotNull(api.currentAccessToken())
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    internal fun reportStudioProfile(owner: String): Profile = api.withExpectedAccount(owner) {
        check(currentUserId() == owner && online())
        profileStrictRefresh()
    }

    private fun reportStudioSelect(owner: String, table: String, query: String): JSONArray =
        api.withExpectedAccount(owner) {
            check(currentUserId() == owner && online())
            withAuthRetry { api.selectReportStudioComplete(table, query) }
        }

    internal fun reportStudioScopeAllowed(owner: String, halaqa: String): Boolean {
        // Validate again at the API boundary, not only at the UI.
        com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqa, setOf(halaqa))
        val rows = reportStudioSelect(owner, "halaqas", "select=id&active=is.true&id=eq.$halaqa&limit=2")
        return rows.length() == 1 && rows.getJSONObject(0).getString("id") == halaqa
    }

    // Only a negative capability result is cached; never a data or permission proof.
    private data class RevisionUnavailable(val owner:String,val binding:String,val until:Long)
    @Volatile private var revisionUnavailable:RevisionUnavailable?=null

    /** Only the supported core family uses this RPC. Null means an explicitly unavailable capability. */
    private fun reportStudioCoreRevisionCall(owner:String,halaqa:String,from:String,to:String,track:String,kind:String,revision:String?):JSONObject? =
        api.withExpectedAccount(owner) {
            val binding=reportStudioSessionBinding(owner)
            val epoch=localMutationEpoch.value
            fun checkCurrent() {
                check(currentUserId()==owner && localMutationEpoch.value==epoch && reportStudioSessionBinding(owner)==binding)
                check(!isSyncFlushInFlight() && pendingQueueSize()+blockedQueueSize()+conflictQueueSize()==0)
            }
            checkCurrent()
            if(revision==null && revisionUnavailable?.let {
                it.owner==owner && it.binding==binding && android.os.SystemClock.elapsedRealtime()<it.until
            }==true) return@withExpectedAccount null
            fun markUnavailable() {
                if(revision==null) revisionUnavailable=RevisionUnavailable(owner,binding,android.os.SystemClock.elapsedRealtime()+60_000L)
            }
            val raw=try { withAuthRetry { api.rpc("report_v2_atomic_revision",JSONObject()
                .put("p_halaqa",halaqa).put("p_from",from).put("p_to",to)
                .put("p_track",track).put("p_kind",kind).put("p_revision",revision?:JSONObject.NULL)) } }
            catch(e:SupabaseException) {
                if(e.status==404 && e.sqlState=="PGRST202" && revision==null) {
                    checkCurrent()
                    markUnavailable()
                    return@withExpectedAccount null
                }
                throw e
            }
            checkCurrent()
            val obj=JSONObject(raw)
            check(obj.get("schemaVersion")==2)
            if(obj.getString("status")=="unsupported") {
                check(obj.keys().asSequence().toSet()==setOf("schemaVersion","status"))
                markUnavailable()
                return@withExpectedAccount null
            }
            revisionUnavailable=null
            check(obj.keys().asSequence().toSet()==setOf("schemaVersion","status","role","revision","snapshot"))
            check(obj.getString("revision").matches(Regex("[0-9a-f]{64}")))
            check(UserRole.from(obj.getString("role")) in setOf(UserRole.ADMIN,UserRole.SUPERVISOR,UserRole.TEACHER))
            obj
        }

    internal fun reportStudioCoreSnapshot(owner:String,halaqa:String,from:String,to:String,track:String,kind:String):com.mohammedsamir.halaqati.data.report.CoreReportSnapshot? {
        val response=reportStudioCoreRevisionCall(owner,halaqa,from,to,track,kind,null) ?: return null
        check(response.getString("status")=="snapshot")
        val snapshot=response.getJSONObject("snapshot")
        check(snapshot.keys().asSequence().toSet()==setOf("atomic","circle","centers","roster","categories","sessions"))
        val request=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Request(halaqa,from,to,track,kind,null,"session")
        val atomic=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.decode(snapshot.getJSONObject("atomic").toString(),request)
        return com.mohammedsamir.halaqati.data.report.CoreReportSnapshot(
            response.getString("revision"), UserRole.from(response.getString("role")),
            atomic,
            reportStudioEmeraldScope(owner,halaqa,from,to,track,kind,snapshot),
            reportStudioEmeraldBranding(owner,halaqa,snapshot),
        )
    }

    internal fun reportStudioCoreRevisionMatches(draft:com.mohammedsamir.halaqati.data.report.LiveReportDraft):Boolean {
        val revision=checkNotNull(draft.coreRevision)
        val response=reportStudioCoreRevisionCall(draft.accountId,draft.halaqaId,draft.from,draft.to,draft.track,draft.sessionType,revision) ?: return false
        return response.getString("status")=="match" && response.getString("revision")==revision &&
            UserRole.from(response.getString("role"))==draft.role && response.isNull("snapshot")
    }

    /** Staging-only RPC adapter. Do not use as an official snapshot or legacy fallback.
     * The candidate endpoint must be separately reviewed and deployed to staging first. */
    internal fun readReportV2SessionEvidenceCandidate(
        owner: String, halaqa: String, from: String, to: String,
    ): com.mohammedsamir.halaqati.domain.report.v2.SessionEvidenceResultV2 = api.withExpectedAccount(owner) {
        val binding = reportStudioSessionBinding(owner)
        val epoch = localMutationEpoch.value
        fun ensureCurrent() {
            check(currentUserId() == owner && online() && localMutationEpoch.value == epoch)
            check(!isSyncFlushInFlight() && pendingQueueSize() + blockedQueueSize() + conflictQueueSize() == 0)
            check(reportStudioSessionBinding(owner) == binding)
        }
        ensureCurrent()
        val profile = reportStudioProfile(owner)
        check(profile.id == owner && AccountAccessPolicy.allowsOperational(profile) &&
            profile.role in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER))
        check(reportStudioScopeAllowed(owner,halaqa))
        val raw = withAuthRetry {
            api.rpc("report_v2_session_evidence_candidate", JSONObject()
                .put("p_halaqa",halaqa).put("p_from",from).put("p_to",to))
        }
        val result = com.mohammedsamir.halaqati.domain.report.v2.SessionEvidenceDecoderV2.decode(raw,halaqa,from,to)
        val after = reportStudioProfile(owner)
        check(after.id == owner && AccountAccessPolicy.allowsOperational(after) && after.role == profile.role)
        check(reportStudioScopeAllowed(owner,halaqa))
        ensureCurrent()
        result
    }

    /** Production rollout is controlled by the server ACL, not a client trust claim.
     * Missing capability RPC on an old server preserves the existing recorded-data preview.
     * Once enabled, errors from the actual source fail closed, never silently fall back. */
    private fun reportV2AtomicAvailable(owner:String):Boolean = api.withExpectedAccount(owner) {
        if (BuildConfig.DEBUG && BuildConfig.REPORT_V2_ATOMIC_SESSION_ENABLED &&
            !BuildConfig.SUPABASE_URL.contains("xlxzwucqdtggkfwwqibk",ignoreCase=true)) return@withExpectedAccount true
        check(currentUserId()==owner && online())
        val binding=reportStudioSessionBinding(owner)
        val raw=try { withAuthRetry { api.rpc("report_v2_source_capabilities") } }
        catch(e:SupabaseException) {
            if(e.sqlState=="PGRST202" && e.status==404) return@withExpectedAccount false
            throw e
        }
        val obj=JSONObject(raw)
        check(obj.keys().asSequence().toSet()==setOf("schemaVersion","atomicSourcesEnabled","official"))
        check(obj.get("schemaVersion")==1 && obj.get("official")==false && obj.get("atomicSourcesEnabled") is Boolean)
        check(currentUserId()==owner && reportStudioSessionBinding(owner)==binding)
        obj.getBoolean("atomicSourcesEnabled")
    }

    internal fun readAtomicSessionCandidate(owner:String,
        request:com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Request):
        com.mohammedsamir.halaqati.data.report.AuthorizedSession {
        val enabled = reportV2AtomicAvailable(owner)
        return api.withExpectedAccount(owner) {
            val binding=reportStudioSessionBinding(owner)
            val epoch=localMutationEpoch.value
            fun verify():UserRole {
                check(currentUserId()==owner&&online()&&localMutationEpoch.value==epoch)
                check(!isSyncFlushInFlight()&&pendingQueueSize()+blockedQueueSize()+conflictQueueSize()==0&&reportStudioSessionBinding(owner)==binding)
                val profile=reportStudioProfile(owner)
                check(profile.id==owner&&AccountAccessPolicy.allowsOperational(profile))
                if(request.family=="guardian") {
                    check(profile.role==UserRole.GUARDIAN&&request.student!=null&&reportStudioGuardianChoices(owner,request.circle).containsKey(request.student))
                } else {
                    check(profile.role in setOf(UserRole.ADMIN,UserRole.SUPERVISOR,UserRole.TEACHER))
                    check(reportStudioScopeAllowed(owner,request.circle))
                }
                return profile.role
            }
            val before=verify()
            if (!enabled) return@withExpectedAccount com.mohammedsamir.halaqati.data.report.AuthorizedSession(before, null)
            val raw=withAuthRetry {api.rpc("report_v2_atomic_session_candidate",JSONObject()
                .put("p_halaqa",request.circle).put("p_from",request.from).put("p_to",request.to)
                .put("p_track",request.track).put("p_kind",request.kind).put("p_student",request.student?:JSONObject.NULL).put("p_family",request.family))}
            val result=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.decode(raw,request)
            check(verify()==before)
            com.mohammedsamir.halaqati.data.report.AuthorizedSession(before, result)
        }
    }

    internal fun readAtomicSpecialCandidate(owner:String,request:com.mohammedsamir.halaqati.data.report.AtomicSpecialRequestV2):
        com.mohammedsamir.halaqati.data.report.AtomicSpecialEvidenceV2? {
        if(!reportV2AtomicAvailable(owner))return null
        return api.withExpectedAccount(owner) {
            val binding=reportStudioSessionBinding(owner);val epoch=localMutationEpoch.value
            fun verify():UserRole {
                check(currentUserId()==owner&&online()&&localMutationEpoch.value==epoch)
                check(!isSyncFlushInFlight()&&pendingQueueSize()+blockedQueueSize()+conflictQueueSize()==0&&reportStudioSessionBinding(owner)==binding)
                val profile=reportStudioProfile(owner)
                check(profile.id==owner&&AccountAccessPolicy.allowsOperational(profile)&&profile.role in setOf(UserRole.ADMIN,UserRole.SUPERVISOR,UserRole.TEACHER))
                check(reportStudioScopeAllowed(owner,request.circle))
                return profile.role
            }
            val before=verify()
            val raw=withAuthRetry {api.rpc("report_v2_atomic_special_candidate",JSONObject().put("p_halaqa",request.circle)
                .put("p_from",request.from).put("p_to",request.to).put("p_track",request.track)
                .put("p_kind",request.kind).put("p_family",request.type.wireName))}
            val result=com.mohammedsamir.halaqati.data.report.decodeAtomicSpecialV2(raw,request)
            check(verify()==before)
            result
        }
    }

    /** Accept only bounded raster data already visible through the report account's RLS scope.
     * Never resolve arbitrary paths, remote URLs, SVG or a different circle's logo. */
    internal fun reportStudioEmeraldBranding(owner:String,halaqa:String,snapshot:JSONObject?=null):com.mohammedsamir.halaqati.data.report.EmeraldBranding {
        com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqa,setOf(halaqa))
        fun logo(raw:String?):String? {
            if(raw.isNullOrBlank()||raw.length>300_000)return null
            val mime=when{
                raw.startsWith("data:image/jpeg;base64,")->"image/jpeg"
                raw.startsWith("data:image/png;base64,")->"image/png"
                else->return null
            }
            val data=raw.substringAfter(',')
            if(data.isEmpty()||data.length%4!=0||data.any{it !in 'A'..'Z'&&it !in 'a'..'z'&&it !in '0'..'9'&&it!='+'&&it!='/'&&it!='='})return null
            return try {
                val bytes=android.util.Base64.decode(data,android.util.Base64.NO_WRAP)
                val options=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
                android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
                if(options.outMimeType!=mime||options.outWidth !in 1..2048||options.outHeight !in 1..2048||options.outWidth.toLong()*options.outHeight>2_000_000L)null
                else "data:"+mime+";base64,"+android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP)
            }catch(_:IllegalArgumentException){null}
        }
        fun name(row:JSONObject)=row.getString("name").also{require(it.isNotBlank()&&it.length<=300)}
        val rows=snapshot?.getJSONArray("circle") ?: reportStudioSelect(owner,"halaqas","select=id,name,logo_path,center_id&active=is.true&id=eq.$halaqa&limit=2")
        check(rows.length()==1)
        val circle=rows.getJSONObject(0);check(circle.getString("id")==halaqa)
        val centerId=circle.optString("center_id").takeUnless{it.isBlank()||it=="null"}
        val center=if(centerId!=null){
            require(java.util.UUID.fromString(centerId).toString()==centerId)
            val visible=snapshot?.getJSONArray("centers") ?: reportStudioSelect(owner,"centers","select=id,name,logo_path&id=eq.$centerId&limit=2")
            check(visible.length()<=1)
            if(visible.length()==1)visible.getJSONObject(0).also{check(it.getString("id")==centerId)}else null
        }else null
        return com.mohammedsamir.halaqati.data.report.EmeraldBranding(
            name(circle),logo(circle.optString("logo_path")),center?.let(::name),center?.let{logo(it.optString("logo_path"))})
    }

    /** Picker metadata only. Historical trend/behavior may include inactive students. */
    internal fun reportStudioStudentChoices(
        owner: String, halaqa: String, track: String, activeOnly: Boolean,
    ): Map<String, String> {
        com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqa, setOf(halaqa))
        val filters = ReportSessionScope(track, "all")
        val trackFilter = if (track == "all") "" else "&" + StudentTrackRules.postgrestFilter("track_code", track)
        val statusFilter = if (activeOnly) "&status=eq.active" else ""
        val rows = reportStudioSelect(owner, "students",
            "select=id,full_name,halaqa_id,status,track_code&halaqa_id=eq.$halaqa$statusFilter$trackFilter&order=id.asc&limit=1000")
        return buildMap {
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                check(row.getString("halaqa_id") == halaqa && (!activeOnly || row.getString("status") == "active"))
                filters.checkRow(row.getString("track_code"), null)
                val id = row.reportText("id")
                check(java.util.UUID.fromString(id).toString() == id)
                check(put(id, row.reportText("full_name")) == null)
            }
        }
    }

    /** Student/category metadata only. The caller authorizes the scope before and after this read. */
    internal fun reportStudioEmeraldRoster(owner: String, halaqa: String, track: String, snapshot:JSONObject?=null):
        List<com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent> {
        val filters = ReportSessionScope(track, "all")
        com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqa, setOf(halaqa))
        val trackFilter=if(track=="all") "" else "&"+StudentTrackRules.postgrestFilter("track_code",track)
        val roster=snapshot?.getJSONArray("roster") ?: reportStudioSelect(owner,"students",
            "select=id,full_name,track_code,category_id,halaqa_id,status&halaqa_id=eq.$halaqa&status=eq.active$trackFilter&order=id.asc&limit=1000")
        val categoryIds=(0 until roster.length()).mapNotNull { i ->
            roster.getJSONObject(i).optString("category_id").takeUnless { it.isBlank()||it=="null" }
        }.distinct()
        val categories=mutableMapOf<String,String>()
        for(ids in categoryIds.chunked(100)) {
            require(ids.all { java.util.UUID.fromString(it).toString()==it })
            val data=if(snapshot==null) reportStudioSelect(owner,"student_categories",
                "select=id,name&id=in.(${ids.joinToString(",")})&order=id.asc&limit=1000")
            else snapshot.getJSONArray("categories").let { all ->
                JSONArray((0 until all.length()).map { all.getJSONObject(it) }.filter { it.getString("id") in ids })
            }
            for(i in 0 until data.length()) {
                val row=data.getJSONObject(i); val id=row.getString("id")
                check(id in ids && categories.put(id,row.getString("name"))==null)
            }
        }
        return List(roster.length()) { i ->
            val row=roster.getJSONObject(i)
            check(row.getString("halaqa_id")==halaqa && row.getString("status")=="active")
            val stored=row.getString("track_code")
            filters.checkRow(stored, null)
            com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent(
                row.getString("id"),row.getString("full_name"),if(stored=="sard")"general_hifz" else stored,
                categories[row.optString("category_id")], row.optString("category_id").takeIf { it in categories })
        }
    }

    /** Current roster and held dates only; not a reconstructed historical roster. */
    internal fun reportStudioEmeraldScope(owner:String,halaqa:String,from:String,to:String,track:String,sessionType:String,snapshot:JSONObject?=null):
        com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence {
        ReportSessionScope(track,sessionType)
        com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqa,setOf(halaqa))
        val start=java.time.LocalDate.parse(from)
        val end=java.time.LocalDate.parse(to)
        require(!end.isBefore(start))
        val students = reportStudioEmeraldRoster(owner, halaqa, track, snapshot)
        val kind=if(sessionType=="all") "" else "&session_type=eq.$sessionType"
        val sessions=snapshot?.getJSONArray("sessions") ?: reportStudioSelect(owner,"sessions",
            "select=id,session_date,halaqa_id,status,session_type&halaqa_id=eq.$halaqa&status=eq.closed&session_date=gte.$from&session_date=lte.$to$kind&order=id.asc&limit=1000")
        val dates=List(sessions.length()) { i ->
            val row=sessions.getJSONObject(i); val day=java.time.LocalDate.parse(row.getString("session_date"))
            check(row.getString("halaqa_id")==halaqa&&row.getString("status")=="closed"&&!day.isBefore(start)&&!day.isAfter(end))
            check(sessionType=="all"||row.getString("session_type")==sessionType)
            day.toString()
        }.sorted()
        val sessionIds=List(sessions.length()){sessions.getJSONObject(it).getString("id")}
        val kinds=(0 until sessions.length()).map{sessions.getJSONObject(it)}.groupBy{it.getString("session_date")}.mapValues{(_,rows)->rows.map{it.getString("session_type")}.distinct().sorted().joinToString(",")}
        return com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence(students,dates,sessionIds,kinds)
    }

    internal fun reportStudioEmeraldPlans(owner:String,halaqa:String,from:String,to:String):List<com.mohammedsamir.halaqati.data.report.EmeraldPlanArchive> {
        val first=java.time.YearMonth.from(java.time.LocalDate.parse(from)).atDay(1)
        val last=java.time.YearMonth.from(java.time.LocalDate.parse(to)).atDay(1)
        require(!last.isBefore(first))
        val rows=reportStudioSelect(owner,"smart_plan_month_archives",
            "select=id,student_id,halaqa_id,period_month,plan_type,plan_title,target_pages,done_pages,sard_target_pages,sard_done_pages&halaqa_id=eq.$halaqa&period_month=gte.$first&period_month=lte.$last&order=id.asc&limit=1000")
        return List(rows.length()){i->
            val r=rows.getJSONObject(i);val month=java.time.LocalDate.parse(r.getString("period_month"))
            check(r.getString("halaqa_id")==halaqa&&month in first..last&&month.dayOfMonth==1)
            fun value(key:String)=if(r.isNull(key))null else r.get(key).toString().also{require(it.toBigDecimalOrNull()?.let{n->n.signum()>=0}==true)}
            com.mohammedsamir.halaqati.data.report.EmeraldPlanArchive(r.getString("student_id"),month.toString(),r.getString("plan_type"),r.optString("plan_title"),value("target_pages"),value("done_pages"),value("sard_target_pages"),value("sard_done_pages"))
        }
    }

    internal fun reportStudioEmeraldBadges(owner:String,halaqa:String,from:String,to:String):List<com.mohammedsamir.halaqati.data.report.EmeraldBadge> {
        val first=java.time.YearMonth.from(java.time.LocalDate.parse(from)).atDay(1)
        val last=java.time.YearMonth.from(java.time.LocalDate.parse(to)).atDay(1)
        require(!last.isBefore(first))
        val rows=reportStudioSelect(owner,"student_badge_awards",
            "select=id,student_id,badge_code,period_month,students!inner(halaqa_id,status),achievement_badge_definitions(title)&students.halaqa_id=eq.$halaqa&students.status=eq.active&period_month=gte.$first&period_month=lte.$last&order=id.asc&limit=1000")
        return List(rows.length()){i->
            val r=rows.getJSONObject(i);val student=r.getJSONObject("students");val month=java.time.LocalDate.parse(r.getString("period_month"))
            check(student.getString("halaqa_id")==halaqa&&student.getString("status")=="active"&&month in first..last)
            val code=r.getString("badge_code")
            com.mohammedsamir.halaqati.data.report.EmeraldBadge(r.getString("student_id"),code,r.optJSONObject("achievement_badge_definitions")?.optString("title")?.takeIf{it.isNotBlank()}?:code,month.toString())
        }
    }

    internal fun reportStudioAttendance(
        owner: String, halaqa: String, from: String, to: String,
        track: String = "all", sessionType: String = "all", studentId: String? = null,
    ): List<com.mohammedsamir.halaqati.data.report.LiveAttendanceRow> {
        check(!isSyncFlushInFlight()) { "Sync flush in progress" }
        val filters = ReportSessionScope(track, sessionType, studentId)
        val scope = com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqa, setOf(halaqa))
        val start = java.time.LocalDate.parse(from)
        val end = java.time.LocalDate.parse(to)
        require(start.toString() == from && end.toString() == to && !end.isBefore(start))
        val rows = reportStudioSelect(owner, "attendance_records",
            "select=id,student_id,session_id,status,students!inner(full_name,track_code),sessions!inner(session_date,halaqa_id,status,session_type)" +
                "&sessions.session_date=gte.$from&sessions.session_date=lte.$to&sessions.status=neq.cancelled" +
                "$scope${filters.query}&order=id.asc&limit=1000")
        val ids = mutableSetOf<String>()
        return List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            val s = row.getJSONObject("sessions")
            filters.checkRow(row.getJSONObject("students").optString("track_code"),
                row.getJSONObject("sessions").optString("session_type"), row.reportText("student_id"))
            val date = java.time.LocalDate.parse(s.getString("session_date"))
            val status = row.getString("status")
            check(ids.add(row.getString("id")) && s.getString("halaqa_id") == halaqa &&
                !date.isBefore(start) && !date.isAfter(end) && s.getString("status") != "cancelled" &&
                status in setOf("present", "absent", "excused", "late")) { "Invalid report source row" }
            com.mohammedsamir.halaqati.data.report.LiveAttendanceRow(
                studentId = (row.get("student_id") as? String).orEmpty().also { check(it.isNotBlank()) },
                studentName = (row.getJSONObject("students").get("full_name") as? String).orEmpty().also { check(it.isNotBlank()) },
                sessionDate = date.toString(), status = status,
                recordId = row.getString("id"), sessionId = row.getString("session_id"),
                sessionClosed = s.getString("status") == "closed",
            )
        }
    }

    // Source evidence only; no inference of missing plans, rubric scores or official attendance.
    internal fun reportStudioEvidence(
        owner: String, halaqa: String, from: String, to: String,
        type: ReportTypeV2,
        track: String = "all", sessionType: String = "all", studentId: String? = null,
        includeTeacherNotes: Boolean = false,
    ): List<LiveReportRow> {
        check(!isSyncFlushInFlight()) { "Sync flush in progress" }
        val filters = ReportSessionScope(track, sessionType, studentId)
        val scope = com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqa, setOf(halaqa))
        val start = java.time.LocalDate.parse(from)
        val end = java.time.LocalDate.parse(to)
        require(start.toString() == from && end.toString() == to && !end.isBefore(start))
        if (type == ReportTypeV2.COMPETITION) {
            require(filters.query.isEmpty())
            val roster = reportStudioSelect(owner, "students",
                "select=id,halaqa_id,status&halaqa_id=eq.$halaqa&order=id.asc&limit=1000")
            return api.withExpectedAccount(owner) {
                val contests = JSONArray(withAuthRetry { api.rpc("contest_v2_list") })
                competitionRows(halaqa, start, end, roster, contests, ::contestV2Results)
            }
        }
        val program = type in setOf(ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION)
        if (type == ReportTypeV2.AWARDS || program) {
            val circle = reportStudioSelect(owner, "halaqas",
                "select=id,halaqa_type&active=is.true&id=eq.$halaqa&limit=2")
            check(circle.length() == 1 && circle.getJSONObject(0).reportText("id") == halaqa)
            val isProgram = com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(
                circle.getJSONObject(0).reportText("halaqa_type"))
            if (type == ReportTypeV2.AWARDS) {
                require(sessionType == "all" && studentId == null && (!isProgram || track == "all"))
                val tracks = when {
                    isProgram -> listOf("program")
                    track == "all" -> StudentTrackRules.allowed.toList()
                    else -> listOf(track)
                }
                return api.withExpectedAccount(owner) {
                    awardRows(halaqa, start, end, tracks) { date, category ->
                        JSONObject(awardV2Online("rc_awards_v2_snapshot", awardV2Scope(date, halaqa, category)))
                    }
                }
            }
            check(isProgram)
        }
        if (type == ReportTypeV2.PLANS) {
            require(filters.query.isEmpty())
            // Current persisted plan definitions only, never a reconstructed historical duty.
            val rows = reportStudioSelect(owner, "smart_plans",
                "select=id,title,scope_type,halaqa_id,student_id,start_date,end_date,plan_type,target_pages,status,students(full_name)" +
                    "&halaqa_id=eq.$halaqa&start_date=lte.$to&end_date=gte.$from&order=id.asc&limit=1000")
            val ids = mutableSetOf<String>()
            return List(rows.length()) { i ->
                val row = rows.getJSONObject(i)
                val id = row.getString("id")
                val planStart = java.time.LocalDate.parse(row.getString("start_date"))
                val planEnd = java.time.LocalDate.parse(row.getString("end_date"))
                check(id.isNotBlank() && ids.add(id) && row.getString("halaqa_id") == halaqa &&
                    !planEnd.isBefore(planStart) && !planStart.isAfter(end) && !planEnd.isBefore(start))
                val studentId = if (row.isNull("student_id")) "" else row.getString("student_id")
                val subject = when (row.getString("scope_type")) {
                    "student" -> {
                        check(studentId.isNotBlank())
                        row.getJSONObject("students").getString("full_name").also { check(it.isNotBlank()) }
                    }
                    "category" -> "نطاق الفئة".also { check(studentId.isEmpty()) }
                    "halaqa" -> "نطاق الحلقة".also { check(studentId.isEmpty()) }
                    else -> error("Unsupported plan scope")
                }
                LiveReportRow(studentId, subject, planStart.toString(),
                    "تعريف الخطة الحالي: ${row.getString("title")} · النوع: ${ReportArabicV2.activity(row.getString("plan_type"))} · إلى: $planEnd · الهدف المسجل: ${ReportArabicV2.number(row.getString("target_pages"))} ص · الحالة: ${ReportArabicV2.planStatus(row.getString("status"))} · ليس مقررًا يوميًا ولا إنجازًا", id)
            }
        }
        val (table, fields) = when (type) {
            ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION ->
                "recitation_entries" to "activity_type,points,selection_data"
            ReportTypeV2.LEADERS, ReportTypeV2.POINTS ->
                "recitation_entries" to "points,activity_type"
            ReportTypeV2.RECITATION_LOG ->
                "recitation_entries" to "activity_type,start_surah,start_ayah,end_surah,end_ayah,start_page,end_page,pages_count,mistakes,prompts,safety_percentage,points,evaluation,scoring_version,created_at"+(if(includeTeacherNotes)",teacher_note" else "")
            ReportTypeV2.BEHAVIOR_GROUP ->
                "student_daily_notes" to ("behavior,behavior_score"+(if(includeTeacherNotes)",teacher_comment" else ""))
            else -> error("Unsupported evidence family")
        }
        val rows = reportStudioSelect(owner, table,
            "select=id,student_id,session_id,$fields,students!inner(full_name,track_code),sessions!inner(session_date,halaqa_id,status,session_type)" +
                "&sessions.session_date=gte.$from&sessions.session_date=lte.$to&sessions.status=neq.cancelled" +
                "$scope${filters.query}&order=id.asc&limit=1000")
        val ids = mutableSetOf<String>()
        val records = List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            val session = row.getJSONObject("sessions")
            filters.checkRow(row.getJSONObject("students").optString("track_code"),
                row.getJSONObject("sessions").optString("session_type"), row.reportText("student_id"))
            val date = java.time.LocalDate.parse(session.getString("session_date"))
            val id = row.getString("id")
            check(id.isNotBlank() && ids.add(id) && session.getString("halaqa_id") == halaqa &&
                !date.isBefore(start) && !date.isAfter(end) && session.getString("status") != "cancelled")
            fun value(key:String):String? = if(row.isNull(key))null else row.get(key).toString()
            val range = if(type==ReportTypeV2.RECITATION_LOG) {
                    fun endpoint(key:String):Int?=value(key)?.toIntOrNull()
                    com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2(
                        row.getString("activity_type"),endpoint("start_surah"),endpoint("start_ayah"),
                        endpoint("end_surah"),endpoint("end_ayah"),value("pages_count"),value("mistakes"),value("prompts"),
                        value("points"),value("safety_percentage"),value("evaluation"),value("scoring_version"))
                } else null
            val detail = when (type) {
                ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION -> {
                    val score = row.optJSONObject("selection_data")?.optJSONObject("tilawah_assessment")
                        ?.opt("overall_score") as? Number
                    ReportArabicV2.program(row.getString("activity_type"),score?.toString(),value("points"))
                }
                ReportTypeV2.LEADERS, ReportTypeV2.POINTS ->
                    ReportArabicV2.points(row.getString("activity_type"),value("points"))
                ReportTypeV2.RECITATION_LOG ->
                    ReportArabicV2.recitation(requireNotNull(range),value("start_page"),value("end_page"))
                ReportTypeV2.BEHAVIOR_GROUP ->
                    ReportArabicV2.behavior(value("behavior"),value("behavior_score"))
                else -> error("Unsupported evidence family")
            }
            LiveReportRow(
                studentId = (row.get("student_id") as? String).orEmpty().also { check(it.isNotBlank()) },
                studentName = (row.getJSONObject("students").get("full_name") as? String).orEmpty().also { check(it.isNotBlank()) },
                sessionDate = date.toString(),
                detail = detail,
                recordId = id, sessionId = row.getString("session_id"),
                quranRange = range,
                recordedAt = if (type == ReportTypeV2.RECITATION_LOG && !row.isNull("created_at")) {
                    runCatching { java.time.OffsetDateTime.parse(row.getString("created_at")).toInstant().toString() }.getOrNull()
                } else null,
                teacherNote = if(includeTeacherNotes) {
                    val key=if(type==ReportTypeV2.BEHAVIOR_GROUP)"teacher_comment" else "teacher_note"
                    if(row.isNull(key))null else row.getString(key).trim().takeUnless{it.isBlank()||it=="null"}
                } else null,
                behaviorState = if(type==ReportTypeV2.BEHAVIOR_GROUP&&!row.isNull("behavior"))row.getString("behavior") else null,
                behaviorScore = if(type==ReportTypeV2.BEHAVIOR_GROUP&&!row.isNull("behavior_score"))row.get("behavior_score").toString() else null,
            )
        }
        if (type == ReportTypeV2.LEADERS) {
            return recordedLeaders(records.mapIndexed { index, record ->
                record to (rows.getJSONObject(index).get("points") as Number).toString().toBigDecimal()
            })
        }
        if (!program) return records
        val attendance = reportStudioAttendance(owner, halaqa, from, to, track, sessionType, studentId)
        return records.map { it.copy(sourceKind = type.wireName) } + attendance.map {
            LiveReportRow(studentId = it.studentId, studentName = it.studentName, sessionDate = it.sessionDate,
                detail = "الحضور المسجل ${ReportArabicV2.attendance(it.status)} · لا يثبت إتمام الدورة", recordId = "attendance:${it.recordId}",
                sessionId = it.sessionId, sourceKind = type.wireName)
        }
    }

    internal fun reportStudioGuardianChoices(owner: String, halaqa: String): Map<String, String> {
        val binding = reportStudioSessionBinding(owner)
        val profile = reportStudioProfile(owner)
        check(profile.id == owner && profile.role == UserRole.GUARDIAN && AccountAccessPolicy.allowsOperational(profile))
        val children = api.withExpectedAccount(owner) { JSONArray(withAuthRetry { api.rpc("guardian_children") }) }
        val choices = buildMap {
            for (index in 0 until children.length()) {
                val child = children.getJSONObject(index)
                if (child.optString("halaqa_id") != halaqa || child.reportText("status") != "active") continue
                check(put(child.reportText("id"), child.reportText("full_name")) == null)
            }
        }
        check(binding == reportStudioSessionBinding(owner))
        return choices
    }

    internal fun reportStudioGuardian(
        owner: String, halaqa: String, from: String, to: String, studentId: String,
    ): List<LiveReportRow> {
        val binding = reportStudioSessionBinding(owner)
        val name = reportStudioGuardianChoices(owner, halaqa).getValue(studentId)
        val attendance = reportStudioAttendance(owner, halaqa, from, to, studentId = studentId)
        val activities = reportStudioEvidence(owner, halaqa, from, to, ReportTypeV2.RECITATION_LOG, studentId = studentId)
        val rows = activities + attendance.map {
            LiveReportRow(studentId = it.studentId, studentName = it.studentName, sessionDate = it.sessionDate,
                detail = "الحضور المسجل ${ReportArabicV2.attendance(it.status)}", recordId = "attendance:${it.recordId}", sessionId = it.sessionId)
        }
        check(rows.all { it.studentId == studentId && it.studentName == name })
        check(reportStudioGuardianChoices(owner, halaqa)[studentId] == name && binding == reportStudioSessionBinding(owner))
        return rows.map { it.copy(sourceKind = ReportTypeV2.GUARDIAN.wireName) }
    }

    fun reportRecitations(
        from: String,
        to: String,
        track: String = "all",
        halaqaId: String = "all",
        sessionType: String = "all",
        forceRefresh: Boolean = false,
        scopedHalaqaIds: Set<String>? = null,
    ): JSONArray {
        require(track in setOf("all", "general_hifz", "tathbit")) { "المسار غير صالح" }
        require(sessionType in setOf("all", "tasmee", "sard", "review", "test", "tajweed", "tilawah", "lesson", "other")) { "نوع اللقاء غير صالح" }
        val trackFilter = if (track == "all") "" else "&${StudentTrackRules.postgrestFilter("students.track_code", track)}"
        val halaqaFilter = com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqaId, scopedHalaqaIds)
        val typeFilter = sessionTypeQuery(sessionType)
        val query = "select=student_id,activity_type,input_method,start_surah,start_ayah,end_surah,end_ayah,start_page,end_page,selected_surahs,selection_data,pages_count,mistakes,prompts,evaluation,safety_percentage,points,teacher_note,created_at," +
            "students!inner(full_name,track_code,halaqa_id,category_id,date_of_birth),sessions!inner(session_date,halaqa_id,session_type,status)" +
            "&sessions.session_date=gte.$from&sessions.session_date=lte.$to&sessions.status=neq.cancelled" +
            "$trackFilter$halaqaFilter$typeFilter&order=created_at.asc&limit=10000"
        return table("recitation_entries", query, forceRefresh = forceRefresh)
    }

    fun reportNotes(
        from: String,
        to: String,
        track: String = "all",
        halaqaId: String = "all",
        sessionType: String = "all",
        forceRefresh: Boolean = false,
        scopedHalaqaIds: Set<String>? = null,
    ): JSONArray {
        require(track in setOf("all", "general_hifz", "tathbit")) { "المسار غير صالح" }
        require(sessionType in setOf("all", "tasmee", "sard", "review", "test", "tajweed", "tilawah", "lesson", "other")) { "نوع اللقاء غير صالح" }
        val trackFilter = if (track == "all") "" else "&${StudentTrackRules.postgrestFilter("students.track_code", track)}"
        val halaqaFilter = com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqaId, scopedHalaqaIds)
        val typeFilter = sessionTypeQuery(sessionType)
        val query = "select=student_id,behavior,behavior_score,teacher_comment,homework,participation,created_at," +
            "students!inner(full_name,track_code,halaqa_id),sessions!inner(session_date,halaqa_id,session_type,status)" +
            "&sessions.session_date=gte.$from&sessions.session_date=lte.$to&sessions.status=neq.cancelled" +
            "$trackFilter$halaqaFilter$typeFilter&order=created_at.asc&limit=10000"
        return table("student_daily_notes", query, forceRefresh = forceRefresh)
    }

    /** RC43: days a student was absent / excused in the period (marks "غ" / "ع" in the recitation grid and the parent report). */
    fun reportAbsences(
        from: String,
        to: String,
        track: String = "all",
        halaqaId: String = "all",
        sessionType: String = "all",
        scopedHalaqaIds: Set<String>? = null,
    ): JSONArray {
        require(track in setOf("all", "general_hifz", "tathbit")) { "المسار غير صالح" }
        val trackFilter = if (track == "all") "" else "&${StudentTrackRules.postgrestFilter("students.track_code", track)}"
        val halaqaFilter = com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqaId, scopedHalaqaIds)
        val typeFilter = sessionTypeQuery(sessionType)
        val query = "select=student_id,status,students!inner(full_name,track_code,halaqa_id),sessions!inner(session_date,halaqa_id,session_type,status)" +
            "&status=in.(absent,excused)&sessions.session_date=gte.$from&sessions.session_date=lte.$to&sessions.status=neq.cancelled" +
            "$trackFilter$halaqaFilter$typeFilter&limit=10000"
        return table("attendance_records", query)
    }

    /** Native parity with the legacy reportStatsRows engine.
     * Keeps all active RLS-visible students in the selected track, including zero-activity rows.
     */
    fun reportSummary(
        from: String,
        to: String,
        track: String = "all",
        halaqaId: String = "all",
        sessionType: String = "all",
        forceRefresh: Boolean = false,
        scopedHalaqaIds: Set<String>? = null,
        reuseWarmedBase: Boolean = false,
    ): JSONArray {
        val owner = currentUserId() ?: return JSONArray()
        val memoKey = "$owner|$from|$to|$track|$halaqaId|$sessionType|${com.mohammedsamir.halaqati.plans.ReportScopeRules.cachePart(scopedHalaqaIds)}"
        return synchronized(reportSummaryLock) {
            check(currentUserId() == owner) { "Report account changed" }
            val now = System.currentTimeMillis()
            if (!forceRefresh) reportSummaryMemo[memoKey]?.takeIf { now - it.at < 60_000L }?.let { return@synchronized it.rows }
            val epoch = localMutationEpoch.value
            PerfLog.time("reportSummary (total)") { reportSummaryCompute(from, to, track, halaqaId, sessionType, forceRefresh, scopedHalaqaIds, owner, memoKey, epoch, reuseWarmedBase) }.also {
                check(currentUserId() == owner) { "Report account changed" }
                if (localMutationEpoch.value == epoch) {
                    if (reportSummaryMemo.size >= 32) reportSummaryMemo.clear()
                    reportSummaryMemo[memoKey] = SummaryMemo(System.currentTimeMillis(), it)
                }
            }
        }
    }

    private fun reportSummaryCompute(
        from: String,
        to: String,
        track: String,
        halaqaId: String,
        sessionType: String,
        forceRefresh: Boolean,
        scopedHalaqaIds: Set<String>?,
        owner: String, memoKey: String, epoch: Long, reuseWarmedBase: Boolean,
    ): JSONArray {
        val start = runCatching { LocalDate.parse(from) }.getOrElse { error("تاريخ البداية غير صالح") }
        val end = runCatching { LocalDate.parse(to) }.getOrElse { error("تاريخ النهاية غير صالح") }
        require(end >= start) { "الفترة غير صالحة" }
        require(track in setOf("all", "general_hifz", "tathbit")) { "المسار غير صالح" }
        require(sessionType in setOf("all", "tasmee", "sard", "review", "test", "tajweed", "tilawah", "lesson", "other")) { "نوع اللقاء غير صالح" }

        val inputs = PerfLog.time("reportSummary (fetch)") {
        val studentTrack = if (track == "all") "" else "&${StudentTrackRules.postgrestFilter("track_code", track)}"
        // RC27.19: a report of one halaqa / program also covers the students who participate in it from another halaqa.
        check(currentUserId() == owner) { "Report account changed" }
        val coreStaff = cachedProfile()?.role in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)
        val verifiedHead = if ((!forceRefresh || reuseWarmedBase) && coreStaff && !coreDeltaRunning.get())
            cache.get(owner, CACHE_CORE_HEAD)?.let { runCatching { JSONObject(it) }.getOrNull() } else null
        val verifiedLocal = verifiedHead?.optString("local")?.takeIf { it.isNotBlank() }
        val completeCore = verifiedLocal != null && verifiedLocal == coreLocalStamp(owner)
        fun knownCore(key: String, ceiling: Int, dataset: String): JSONArray? {
            if (!completeCore || !cache.hasActiveDeltaCursor(owner, dataset, null, null)) return null
            return cache.get(owner, key)?.let { runCatching { JSONArray(it) }.getOrNull() }
                ?.takeIf { it.length() < ceiling }
        }
        val canonicalMemberships = knownCore("table:student_halaqa_memberships:${CORE_MEMBERSHIP_QUERY.hashCode()}", 2000, "memberships")
        val memberIds = if (halaqaId == "all") emptyList() else runCatching {
            val m = canonicalMemberships ?: studentHalaqaMemberships(halaqaId = halaqaId, forceRefresh = forceRefresh)
            (0 until m.length()).mapNotNull { m.optJSONObject(it) }
                .filter { it.optString("status", "active") == "active" && it.optString("halaqa_id") == halaqaId }
                .mapNotNull { it.optString("student_id").takeIf(String::isNotBlank) }
                .distinct()
        }.getOrDefault(emptyList())
        val studentHalaqa = when {
            halaqaId == "all" -> ""
            memberIds.isEmpty() -> "&halaqa_id=eq.$halaqaId"
            else -> "&or=(halaqa_id.eq.$halaqaId,id.in.(${memberIds.joinToString(",")}))"
        }
        val knownStudents = knownCore(CACHE_STUDENTS, 20_000, "students")?.takeIf { rows ->
            (0 until rows.length()).all { i -> rows.optJSONObject(i)?.let { it.has("id") && it.has("status") && it.has("track_code") && it.has("halaqa_id") } == true }
        }
        val students = knownStudents?.let { rows ->
            JSONArray().apply {
                val members = memberIds.toSet()
                (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
                    .filter { row ->
                        (track == "all" || track == "general_hifz" && row.optString("track_code") in setOf("general_hifz", "sard") || track == "tathbit" && row.optString("track_code") == "tathbit") &&
                        (halaqaId == "all" || row.optString("halaqa_id") == halaqaId || row.optString("id") in members) }
                    .sortedBy { it.optString("full_name") }
                    .forEach { put(it) }
            }
        } ?: table(
            "students",
            "select=id,full_name,track_code,category_id,halaqa_id,status$studentTrack$studentHalaqa&order=full_name.asc&limit=$REPORT_STUDENT_CEILING",
            forceRefresh = forceRefresh,
        )
        val categories = knownCore("table:student_categories:${CORE_CATEGORY_QUERY.hashCode()}", 500, "categories_summary")
            ?: table("student_categories", "select=id,name&limit=1000", forceRefresh = forceRefresh)
        val sessionHalaqa = com.mohammedsamir.halaqati.plans.ReportScopeRules.sessionFilter(halaqaId, scopedHalaqaIds)
        val sessionTypeFilter = sessionTypeQuery(sessionType)
        val sessionFilters = "&sessions.session_date=gte.$from&sessions.session_date=lte.$to&sessions.status=neq.cancelled$sessionHalaqa$sessionTypeFilter"
        // Three independent sources, bounded across all report calls. No additional requests.
        val tasks: List<() -> JSONArray> = listOf(
            { table(
            "recitation_entries",
            "select=student_id,phase_id,plan_id,activity_type,start_surah,start_ayah,end_surah,end_ayah,pages_count,mistakes,prompts,points,evaluation,safety_percentage," +
                "sessions!inner(session_date,halaqa_id,session_type,status)$sessionFilters&limit=$REPORT_ROW_CEILING",
            forceRefresh = forceRefresh,
        ) },
            { table(
            "attendance_records",
            "select=student_id,status,sessions!inner(session_date,halaqa_id,session_type,status)$sessionFilters&limit=$REPORT_ROW_CEILING",
            forceRefresh = forceRefresh,
        ) },
            { if (scopedHalaqaIds != null) JSONArray() else table(
            "student_points",
            "select=student_id,points&awarded_at=gte.$from&awarded_at=lte.$to&limit=10000",
            forceRefresh = forceRefresh,
        ) },
        )
        val fetched = reportFetchPool.invokeAll(tasks.map { task -> java.util.concurrent.Callable {
            check(currentUserId() == owner) { "Report account changed" }
            task().also { check(currentUserId() == owner) { "Report account changed" } }
        } }).map { future ->
            try { future.get() } catch (e: java.util.concurrent.ExecutionException) { throw (e.cause ?: e) }
        }
        val recitations = fetched[0]
        val attendance = fetched[1]
        val extraPoints = fetched[2]
        val scopedMemberIds = scopedHalaqaIds?.let { ids ->
            val memberships = canonicalMemberships ?: studentHalaqaMemberships(forceRefresh = forceRefresh)
            (0 until memberships.length()).mapNotNull { memberships.optJSONObject(it) }
                .filter { it.optString("status") == "active" && it.optString("halaqa_id") in ids }
                .map { it.optString("student_id") }.toSet()
        }

        val reportPlans = plans(forceRefresh = forceRefresh && !reuseWarmedBase).filter { plan ->
            plan.status != "archived" && plan.startDate <= to && plan.endDate >= from &&
                (halaqaId == "all" || plan.halaqaId == halaqaId) &&
                (scopedHalaqaIds == null || plan.halaqaId in scopedHalaqaIds)
        }
        val reportPhases = planPhases(forceRefresh = forceRefresh && !reuseWarmedBase).filter { phase ->
            phase.status != "archived" && phase.startDate <= to && phase.endDate >= from
        }
        val reportPhaseStates = planPhaseStates(forceRefresh = forceRefresh && !reuseWarmedBase).associateBy { it.phaseId to it.studentId }

            ReportInputs(students, categories, recitations, attendance, extraPoints, scopedMemberIds, reportPlans, reportPhases, reportPhaseStates)
        }
        check(currentUserId() == owner) { "Report account changed" }
        val diskKey = "reports:engine:v1:" + ReportInputFingerprint.digest(sequenceOf(memoKey))
        val signature = PerfLog.time("reportSummary (fingerprint)") {
            ReportInputFingerprint.digest(sequence {
                yield(BuildConfig.VERSION_CODE.toString())
                yield(inputs.students.toString()); yield(inputs.categories.toString())
                yield(inputs.recitations.toString()); yield(inputs.attendance.toString()); yield(inputs.extraPoints.toString())
                yield(inputs.scopedMemberIds?.sorted()?.joinToString(",") ?: "unscoped")
                inputs.reportPlans.forEach { yield(it.toString()) }
                inputs.reportPhases.forEach { yield(it.toString()) }
                inputs.reportPhaseStates.values.forEach { yield(it.toString()) }
            })
        }
        val restored = PerfLog.time("reportSummary (Room)") {
            cache.get(owner, diskKey)?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?.takeIf { it.optString("input_hash") == signature }?.optJSONArray("rows")
        }
        if (restored != null && localMutationEpoch.value == epoch && currentUserId() == owner) return restored
        val computed = PerfLog.time("reportSummary (compute)") { computeReportInputs(inputs, scopedHalaqaIds) }
        if (currentUserId() == owner && localMutationEpoch.value == epoch) {
            runCatching {
                cache.putBoundedReport(owner, "reports:engine:v1:", diskKey,
                    JSONObject().put("input_hash", signature).put("rows", computed).toString())
            }
        }
        return computed
    }

    // Preview cache is account/scope bound, separate from verified computation reuse.
    fun readReportPreview(key: String): String? {
        val owner = currentUserId() ?: return null
        if (!key.startsWith("$owner|")) return null
        val scope = reportPreviewScope(owner)
        val raw = cache.get(owner, "reports:preview:v2:" + ReportInputFingerprint.digest(sequenceOf(key))) ?: return null
        val envelope = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (envelope.optString("scope") != scope || currentUserId() != owner) return null
        return envelope.optString("payload").takeIf { it.isNotBlank() }
    }

    fun writeReportPreview(key: String, raw: String) {
        val owner = currentUserId() ?: return
        if (!key.startsWith("$owner|")) return
        val scope = reportPreviewScope(owner)
        val diskKey = "reports:preview:v2:" + ReportInputFingerprint.digest(sequenceOf(key))
        if (currentUserId() == owner) cache.putBoundedReport(owner, "reports:preview:v2:", diskKey,
            JSONObject().put("scope", scope).put("payload", raw).toString())
    }

    private fun reportPreviewScope(owner: String): String {
        val head = cache.get(owner, CACHE_CORE_HEAD)?.let { runCatching { JSONObject(it) }.getOrNull() }
        return (cachedProfile()?.role?.name ?: "UNKNOWN") + ":" + (head?.optString("scope") ?: "")
    }

    private data class ReportInputs(
        val students: JSONArray, val categories: JSONArray, val recitations: JSONArray,
        val attendance: JSONArray, val extraPoints: JSONArray, val scopedMemberIds: Set<String>?,
        val reportPlans: List<PlanRow>, val reportPhases: List<SmartPlanPhaseRow>,
        val reportPhaseStates: Map<Pair<String, String>, SmartPlanPhaseStateRow>,
    )

    private fun computeReportInputs(inputs: ReportInputs, scopedHalaqaIds: Set<String>?): JSONArray {
        val (students, categories, recitations, attendance, extraPoints, scopedMemberIds, reportPlans, reportPhases, reportPhaseStates) = inputs
        val categoryNames = buildMap<String, String> {
            for (i in 0 until categories.length()) {
                categories.optJSONObject(i)?.let { row ->
                    row.optString("id").takeIf { it.isNotBlank() }?.let { put(it, row.optString("name")) }
                }
            }
        }


        val evidence = ReportEvidenceIndex(
            (0 until recitations.length()).mapNotNull { recitations.optJSONObject(it) },
            { it.optString("student_id") }, { it.optString("activity_type") },
            { if (it.isNull("phase_id")) "" else it.optString("phase_id") },
            { if (it.isNull("plan_id")) "" else it.optString("plan_id") },
            { it.optJSONObject("sessions")?.optString("session_date") },
        )
        data class Aggregate(
            val student: JSONObject,
            var hifz: Double = 0.0,
            var tathbit: Double = 0.0,
            var review: Double = 0.0,
            var sard: Double = 0.0,
            var tilawah: Double = 0.0,
            var tajweed: Double = 0.0,
            var testPages: Double = 0.0,
            var mistakes: Int = 0,
            var prompts: Int = 0,
            var recitationPoints: Double = 0.0,
            var bonusPoints: Double = 0.0,
            var safetySum: Double = 0.0,
            var safetyCount: Int = 0,
            var present: Int = 0,
            var absent: Int = 0,
            var excused: Int = 0,
            var late: Int = 0,
        )

        // The selected period's recorded evidence, not current student status, controls
        // historical inclusion. Do not invent absent/zero rows for unrelated inactive students.
        val historicalIds = buildSet {
            listOf(recitations, attendance, extraPoints).forEach { rows ->
                for (i in 0 until rows.length()) rows.optJSONObject(i)?.optString("student_id")
                    ?.takeIf(String::isNotBlank)?.let { add(it) }
            }
        }
        val byStudent = linkedMapOf<String, Aggregate>()
        for (i in 0 until students.length()) {
            val student = students.optJSONObject(i) ?: continue
            val id = student.optString("id")
            if (id.isNotBlank() && StudentLifecycleRules.reportVisible(student.optString("status"), id in historicalIds) &&
                (scopedHalaqaIds == null || student.optString("halaqa_id") in scopedHalaqaIds || id in scopedMemberIds.orEmpty())) byStudent[id] = Aggregate(student)
        }
        for (i in 0 until attendance.length()) {
            val row = attendance.optJSONObject(i) ?: continue
            val aggregate = byStudent[row.optString("student_id")] ?: continue
            when (row.optString("status")) {
                "present" -> aggregate.present++
                "absent" -> aggregate.absent++
                "excused" -> aggregate.excused++
                "late" -> aggregate.late++
            }
        }
        val hifzSpanEntries = hashMapOf<String, MutableList<com.mohammedsamir.halaqati.plans.HifzSpanRules.Entry>>()
        // RC37: Sard is measured like Hifz: one stretch from the first ayah to the last ayah reached, repeats count once.
        val sardSpanEntries = hashMapOf<String, MutableList<com.mohammedsamir.halaqati.plans.HifzSpanRules.Entry>>()
        for (i in 0 until recitations.length()) {
            val row = recitations.optJSONObject(i) ?: continue
            val aggregate = byStudent[row.optString("student_id")] ?: continue
            val pages = row.optDouble("pages_count", 0.0).coerceAtLeast(0.0)
            val reportActivity = com.mohammedsamir.halaqati.plans.ReportScopeRules.reportActivity(row.optString("activity_type"), row.optJSONObject("sessions")?.optString("session_type"))
            if (row.optString("activity_type") == "new_hifz" &&
                !TrackActivityPolicy.isTathbit(aggregate.student.optString("track_code"))
            ) hifzSpanEntries.getOrPut(row.optString("student_id")) { mutableListOf() }.add(hifzSpanEntryOf(row))
            if (row.optString("activity_type") == "sard" &&
                !TrackActivityPolicy.isTathbit(aggregate.student.optString("track_code"))
            ) sardSpanEntries.getOrPut(row.optString("student_id")) { mutableListOf() }.add(hifzSpanEntryOf(row))
            when {
                reportActivity == "tilawah" -> aggregate.tilawah += pages
                reportActivity == "tajweed" -> aggregate.tajweed += pages
                reportActivity == "test" -> aggregate.testPages += pages
                row.optString("activity_type") == "tathbit" -> aggregate.tathbit += pages
                // RC15.1: every non-test recitation of a tathbit student (incl. legacy review_far/new_hifz/sard) is tathbit.
                TrackActivityPolicy.isTathbit(aggregate.student.optString("track_code")) && row.optString("activity_type") != "test" -> aggregate.tathbit += pages
                row.optString("activity_type") == "new_hifz" -> aggregate.hifz += pages
                row.optString("activity_type").contains("review") -> aggregate.review += pages
                row.optString("activity_type") == "sard" -> aggregate.sard += pages
                else -> Unit
            }
            aggregate.mistakes += row.optInt("mistakes", 0).coerceAtLeast(0)
            aggregate.prompts += row.optInt("prompts", 0).coerceAtLeast(0)
            aggregate.recitationPoints += row.optDouble("points", 0.0)
            if (row.has("safety_percentage") && !row.isNull("safety_percentage") &&
                !com.mohammedsamir.halaqati.plans.RecitationQualityRules.isPlaceholder(row.optString("evaluation"), row.optDouble("safety_percentage"), pages)
            ) {
                aggregate.safetySum += row.optDouble("safety_percentage", 0.0).coerceIn(0.0, 100.0)
                aggregate.safetyCount++
            }
        }
        // RC27.8: hifz pages = first ayah -> last ayah of the period (same definition as the plan screen).
        hifzSpanEntries.forEach { (sid, list) -> byStudent[sid]?.hifz = com.mohammedsamir.halaqati.plans.HifzSpanRules.pages(list) }
        sardSpanEntries.forEach { (sid, list) -> byStudent[sid]?.sard = com.mohammedsamir.halaqati.plans.HifzSpanRules.pages(list) }
        for (i in 0 until extraPoints.length()) {
            val row = extraPoints.optJSONObject(i) ?: continue
            byStudent[row.optString("student_id")]?.let { it.bonusPoints += row.optDouble("points", 0.0) }
        }

        // RC11: enrich monthly rows with separate Hifz/Sard phase targets. This keeps
        // Sard achievement out of the Hifz total while preserving the existing activity totals.
        val reportPhasesByPlan = reportPhases.groupBy { it.planId }
        val reportPlansByHalaqa = reportPlans.groupBy { it.halaqaId }
        fun phasesForStudent(student: JSONObject): List<SmartPlanPhaseRow> {
            val sid = student.optString("id")
            val hid = student.optString("halaqa_id")
            val cid = student.optString("category_id")
            val tathbitStudent = TrackActivityPolicy.isTathbit(student.optString("track_code").ifBlank { student.optString("track") })
            val matches = reportPlansByHalaqa[hid].orEmpty().filter { plan ->
                // RC15.1: tathbit students are never measured against general hifz/sard phases.
                (if (tathbitStudent) plan.type == "tathbit" else plan.type != "tathbit") &&
                plan.halaqaId == hid && when (plan.scopeType) {
                    "student" -> plan.studentId == sid
                    "category" -> !plan.categoryId.isNullOrBlank() && plan.categoryId == cid
                    else -> true
                } && reportPhasesByPlan[plan.id].orEmpty().isNotEmpty()
            }
            val priority = mapOf("halaqa" to 1, "category" to 2, "student" to 3)
            val selected = matches.maxByOrNull { priority[it.scopeType] ?: 0 } ?: return emptyList()
            return reportPhasesByPlan[selected.id].orEmpty().filter { if (selected.type == "tathbit") it.phaseType == "tathbit" else it.phaseType != "tathbit" }
        }

        val ordered = byStudent.values.sortedWith(
            compareByDescending<Aggregate> { it.recitationPoints + it.bonusPoints }
                .thenByDescending { it.hifz + it.tathbit + it.review + it.sard + it.tilawah + it.tajweed + it.testPages }
                .thenBy { it.student.optString("full_name") },
        )
        return JSONArray().apply {
            ordered.forEach { a ->
                val categoryId = a.student.optString("category_id")
                val studentId = a.student.optString("id")
                val studentPhases = phasesForStudent(a.student)
                val hifzPhase = studentPhases.firstOrNull { it.phaseType == "hifz" }
                val sardPhase = studentPhases.firstOrNull { it.phaseType == "sard" }
                fun targetFor(phase: SmartPlanPhaseRow?): Double? {
                    phase ?: return null
                    val state = reportPhaseStates[phase.id to studentId]
                    state?.frozenTargetPages?.let { return it }
                    val base = state?.targetPagesOverride ?: phase.targetPages
                        ?: if (phase.goalMode == "juz") phase.targetUnits?.times(20.0) else null
                    return base?.plus(state?.carryShortfallPages ?: 0.0)
                }
                fun completedFor(phase: SmartPlanPhaseRow?, fallback: Double): Double {
                    phase ?: return fallback
                    val state = reportPhaseStates[phase.id to studentId]
                    val frozen = state?.frozenCompletedPages
                    if (frozen != null && frozen > 0.0) return frozen
                    val pStart = runCatching { LocalDate.parse(state?.startDateOverride ?: phase.startDate) }.getOrNull() ?: return frozen ?: fallback
                    val pEnd = runCatching { LocalDate.parse(state?.endDateOverride ?: phase.endDate) }.getOrNull() ?: return frozen ?: fallback
                    val tagged = evidence.matching(studentId, phase.id, phase.planId, phase.phaseType == "sard", pStart, pEnd, tagged = true)
                    SmartPlanPhaseEngine.recoverFrozenZero(frozen, tagged.sumOf { it.optDouble("pages_count", 0.0).coerceAtLeast(0.0) })?.let { return it }
                    if (tagged.isNotEmpty()) {
                        return if (phase.phaseType == "hifz" || phase.phaseType == "sard") com.mohammedsamir.halaqati.plans.HifzSpanRules.pages(tagged.map(::hifzSpanEntryOf))
                        else tagged.sumOf { it.optDouble("pages_count", 0.0).coerceAtLeast(0.0) }
                    }
                    val untagged = evidence.matching(studentId, phase.id, phase.planId, phase.phaseType == "sard", pStart, pEnd, tagged = false)
                    return if (phase.phaseType == "hifz" || phase.phaseType == "sard") com.mohammedsamir.halaqati.plans.HifzSpanRules.pages(untagged.map(::hifzSpanEntryOf))
                    else untagged.sumOf { it.optDouble("pages_count", 0.0).coerceAtLeast(0.0) }
                }
                val hifzTarget = targetFor(hifzPhase)
                val sardTarget = targetFor(sardPhase)
                val hifzCompleted = completedFor(hifzPhase, a.hifz)
                val sardCompleted = completedFor(sardPhase, a.sard)
                // Keep the overall total consistent with the same phase-aware values shown
                // in Hifz/Sard columns instead of mixing legacy aggregates with frozen phases.
                val totalPages = hifzCompleted + a.tathbit + a.review + sardCompleted + a.tilawah + a.tajweed + a.testPages
                val qualityPercent = if (a.safetyCount > 0) a.safetySum / a.safetyCount else 0.0
                val qualityLabel = when {
                    a.safetyCount == 0 -> "—"
                    qualityPercent >= 90.0 -> "ممتاز"
                    qualityPercent >= 80.0 -> "جيد جدًا"
                    qualityPercent >= 70.0 -> "جيد"
                    else -> "يحتاج متابعة"
                }
                put(
                    JSONObject()
                        .put("student_id", a.student.optString("id"))
                        .put("student_name", a.student.optString("full_name", "طالب"))
                        .put("track_code", StudentTrackRules.canonicalStored(a.student.optString("track_code", "general_hifz")))
                        .put("category_name", categoryNames[categoryId].orEmpty())
                        .put("hifz_pages", kotlin.math.round(hifzCompleted * 100.0) / 100.0)
                        .put("tathbit_pages", kotlin.math.round(a.tathbit * 100.0) / 100.0)
                        .put("review_pages", kotlin.math.round(a.review * 100.0) / 100.0)
                        .put("sard_pages", kotlin.math.round(sardCompleted * 100.0) / 100.0)
                        .put("tilawah_pages", kotlin.math.round(a.tilawah * 100.0) / 100.0)
                        .put("tajweed_pages", kotlin.math.round(a.tajweed * 100.0) / 100.0)
                        .put("test_pages", kotlin.math.round(a.testPages * 100.0) / 100.0)
                        .put("total_pages", kotlin.math.round(totalPages * 100.0) / 100.0)
                        .put("hifz_target_pages", hifzTarget ?: JSONObject.NULL)
                        .put("sard_target_pages", sardTarget ?: JSONObject.NULL)
                        .put("hifz_phase_percent", hifzTarget?.takeIf { it > .001 }?.let { kotlin.math.round(hifzCompleted / it * 1000.0) / 10.0 } ?: JSONObject.NULL)
                        .put("sard_phase_percent", sardTarget?.takeIf { it > .001 }?.let { kotlin.math.round(sardCompleted / it * 1000.0) / 10.0 } ?: JSONObject.NULL)
                        .put("quality_percent", kotlin.math.round(qualityPercent * 10.0) / 10.0)
                        .put("quality_label", qualityLabel)
                        .put("mistakes", a.mistakes)
                        .put("prompts", a.prompts)
                        .put("present", a.present)
                        .put("absent", a.absent)
                        .put("excused", a.excused)
                        .put("late", a.late)
                        .put("sessions", a.present + a.absent + a.excused + a.late)
                        .put("recitation_points", kotlin.math.round(a.recitationPoints * 100.0) / 100.0)
                        .put("bonus_points", kotlin.math.round(a.bonusPoints * 100.0) / 100.0)
                        .put("points", kotlin.math.round((a.recitationPoints + a.bonusPoints) * 100.0) / 100.0),
                )
            }
        }
    }

    fun rankingRange(
        from: String,
        to: String,
        programTrack: String = "general_hifz",
        rankingTrack: String = "hifz",
    ): JSONArray {
        val canonicalProgram = com.mohammedsamir.halaqati.quran.RecitationParityRules.canonicalProgramTrack(programTrack)
        require(rankingTrack in setOf("hifz", "review", "sard")) { "مسار الترتيب غير صالح" }
        val query = "select=student_id,pages_count,mistakes,prompts,points,activity_type,selection_data,start_surah,start_ayah,end_surah,end_ayah," +
            "students!inner(full_name,category_id,track_code),sessions!inner(session_date)" +
            "&sessions.session_date=gte.$from&sessions.session_date=lte.$to&sessions.status=neq.cancelled&limit=$REPORT_ROW_CEILING"
        val owner = currentUserId()
        val rankingCacheKey = "$CACHE_RANKING_PREFIX$from:$to:$canonicalProgram:$rankingTrack"
        // The cached copy only covers the recent window: use it only when the requested range lies inside it.
        val cachedFrom = owner?.let { cache.get(it, CACHE_RANKING_SOURCE_FROM, maxAge = null) }
        var source = if (cachedFrom != null && from >= cachedFrom) {
            owner?.let { cache.get(it, CACHE_RANKING_SOURCE, maxAge = null) }
                ?.let { runCatching { JSONArray(it) }.getOrNull() }
                ?: JSONArray()
        } else JSONArray()
        val usedRankingCache = source.length() > 0
        if (!usedRankingCache) source = table("recitation_entries", query)
        // RC27.39: the cached 62-day copy never expired, so rankings missed everything saved after the last full refresh.
        // Re-read only the last 3 days (at most every 30 s), swap them into the cached copy and keep it for offline use.
        val tailStart = LocalDate.now().minusDays(3).toString()
        if (usedRankingCache && owner != null && online() && to >= tailStart && System.currentTimeMillis() - rankingTailAt > 30_000L) {
            val tail = runCatching {
                withAuthRetry {
                    api.select(
                        "recitation_entries",
                        "select=student_id,pages_count,mistakes,prompts,points,activity_type,selection_data,start_surah,start_ayah,end_surah,end_ayah," +
                            "students!inner(full_name,category_id,track_code),sessions!inner(session_date)&sessions.session_date=gte.$tailStart&sessions.status=neq.cancelled&limit=5000",
                    )
                }
            }.getOrNull()
            if (tail != null) {
                rankingTailAt = System.currentTimeMillis()
                val merged = JSONArray()
                for (i in 0 until source.length()) {
                    val row = source.optJSONObject(i) ?: continue
                    val d = row.optJSONObject("sessions")?.optString("session_date").orEmpty()
                    if (d.isBlank() || d < tailStart) merged.put(row)
                }
                for (i in 0 until tail.length()) tail.optJSONObject(i)?.let { merged.put(it) }
                source = merged
                cache.put(owner, CACHE_RANKING_SOURCE, merged.toString())
            }
        }
        data class Aggregate(
            val student: JSONObject,
            var points: Double = 0.0,
            var pages: Double = 0.0,
            var mistakes: Int = 0,
            var prompts: Int = 0,
        )
        val byStudent = linkedMapOf<String, Aggregate>()
        val spanEntries = hashMapOf<String, MutableList<com.mohammedsamir.halaqati.plans.HifzSpanRules.Entry>>()
        for (index in 0 until source.length()) {
            val row = source.optJSONObject(index) ?: continue
            val sessionDate = row.optJSONObject("sessions")?.optString("session_date").orEmpty()
            if (sessionDate.isNotBlank() && (sessionDate < from || sessionDate > to)) continue
            val student = row.optJSONObject("students") ?: JSONObject()
            val studentTrack = com.mohammedsamir.halaqati.quran.RecitationParityRules.canonicalProgramTrack(student.optString("track_code"))
            if (studentTrack != canonicalProgram) continue
            if (!com.mohammedsamir.halaqati.quran.RecitationParityRules.activityMatchesRanking(row.optString("activity_type"), rankingTrack)) continue
            val id = row.optString("student_id")
            if (id.isBlank()) continue
            val selection = row.optJSONObject("selection_data") ?: JSONObject()
            // the ranking source RPC returns only the distinct line count (qcf_line_count); the REST rows still carry the keys
            val lineCount = selection.optInt("qcf_line_count", -1)
            val effectivePages = if (lineCount >= 0) {
                com.mohammedsamir.halaqati.quran.RecitationParityRules.effectivePagesFromCount(row.optDouble("pages_count", 0.0), lineCount)
            } else {
                val lines = selection.optJSONArray("qcf_line_keys")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) }
                }.orEmpty()
                com.mohammedsamir.halaqati.quran.RecitationParityRules.effectivePages(row.optDouble("pages_count", 0.0), lines)
            }
            val aggregate = byStudent.getOrPut(id) { Aggregate(student) }
            aggregate.points += row.optDouble("points", 0.0)
            if (((rankingTrack == "hifz" && row.optString("activity_type") == "new_hifz") || (rankingTrack == "sard" && row.optString("activity_type") == "sard")) && canonicalProgram == "general_hifz") {
                spanEntries.getOrPut(id) { mutableListOf() }.add(hifzSpanEntryOf(row))
            } else {
                aggregate.pages += effectivePages
            }
            aggregate.mistakes += row.optInt("mistakes", 0)
            aggregate.prompts += row.optInt("prompts", 0)
        }
        // RC27.8: hifz ranking pages = first ayah -> last ayah of the period, identical to the plan screen.
        spanEntries.forEach { (sid, list) -> byStudent[sid]?.let { it.pages += com.mohammedsamir.halaqati.plans.HifzSpanRules.pages(list) } }
        val ordered = byStudent.entries.sortedWith(
            compareByDescending<Map.Entry<String, Aggregate>> { it.value.points }
                .thenByDescending { it.value.pages }
                .thenBy { (it.value.mistakes + it.value.prompts * 0.25) / it.value.pages.coerceAtLeast(0.0001) },
        )
        val result = JSONArray().apply {
            ordered.forEach { (id, aggregate) ->
                put(
                    JSONObject()
                        .put("student_id", id)
                        .put("students", aggregate.student)
                        .put("student_name", aggregate.student.optString("full_name", "طالب"))
                        .put("points", kotlin.math.round(aggregate.points * 100.0) / 100.0)
                        .put("pages", kotlin.math.round(aggregate.pages * 100.0) / 100.0)
                        .put("mistakes", aggregate.mistakes)
                        .put("prompts", aggregate.prompts)
                        .put("track", rankingTrack)
                        .put("program_track", canonicalProgram),
                )
            }
        }
        if (result.length() > 0) owner?.let { cache.put(it, rankingCacheKey, result.toString()) }
        if (result.length() == 0) {
            owner?.let { cache.get(it, rankingCacheKey, maxAge = null) }?.let { raw ->
                runCatching { JSONArray(raw) }.getOrNull()?.let { return it }
            }
        }
        return result
    }

    /**
     * RC27.10: program ranking. Programs are ranked by their tilawah / tajweed performance, never by hifz amounts:
     * average tilawah_assessment.overall_score, then attendance, then number of recitations, then points.
     * Includes every student who belongs to one of [programHalaqaIds] (primary or active member), even with no activity yet.
     */
    fun programRankingRange(from: String, to: String, programHalaqaIds: Set<String>): JSONArray {
        if (programHalaqaIds.isEmpty()) return JSONArray()
        val filters = "&sessions.session_date=gte.$from&sessions.session_date=lte.$to&sessions.status=neq.cancelled"
        val recs = table(
            "recitation_entries",
            "select=student_id,activity_type,points,selection_data,sessions!inner(session_date,halaqa_id,status)$filters&limit=10000",
        )
        val att = table(
            "attendance_records",
            "select=student_id,status,sessions!inner(session_date,halaqa_id,status)$filters&limit=20000",
        )
        val everyone = students(forceRefresh = false)
        val names = everyone.associate { it.id to it.fullName }
        val memberOf = studentHalaqaMemberships(forceRefresh = false).let { arr ->
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .filter { it.optString("status", "active") == "active" && it.optString("halaqa_id") in programHalaqaIds }
                .map { it.optString("student_id") }.toSet()
        }
        val belongs = everyone.filter { it.status == "active" && (it.halaqaId in programHalaqaIds || it.id in memberOf) }.map { it.id }.toMutableSet()
        class Acc { val scores = mutableListOf<Double>(); var present = 0; var recitations = 0; var points = 0 }
        val acc = linkedMapOf<String, Acc>()
        belongs.forEach { acc[it] = Acc() }
        for (i in 0 until recs.length()) {
            val row = recs.optJSONObject(i) ?: continue
            if (row.optJSONObject("sessions")?.optString("halaqa_id") !in programHalaqaIds) continue
            val id = row.optString("student_id")
            val a = acc.getOrPut(id) { Acc() }
            a.recitations++
            a.points += row.optDouble("points", 0.0).toInt()
            row.optJSONObject("selection_data")?.optJSONObject("tilawah_assessment")?.let { t ->
                if (t.has("overall_score") && !t.isNull("overall_score")) a.scores += t.optDouble("overall_score")
            }
        }
        for (i in 0 until att.length()) {
            val row = att.optJSONObject(i) ?: continue
            if (row.optJSONObject("sessions")?.optString("halaqa_id") !in programHalaqaIds) continue
            if (row.optString("status") != "present" && row.optString("status") != "late") continue
            acc.getOrPut(row.optString("student_id")) { Acc() }.present++
        }
        val ranked = com.mohammedsamir.halaqati.plans.WorkModeRules.rankProgram(
            acc.map { (id, a) -> com.mohammedsamir.halaqati.plans.WorkModeRules.ProgramRankInput(id, a.scores, a.present, a.recitations, a.points) },
        )
        return JSONArray().apply {
            ranked.forEach { r ->
                put(
                    JSONObject()
                        .put("student_id", r.studentId)
                        .put("student_name", names[r.studentId] ?: "طالب")
                        .put("score", r.score?.let { kotlin.math.round(it * 10.0) / 10.0 } ?: JSONObject.NULL)
                        .put("present", r.presentDays)
                        .put("recitations", r.recitations)
                        .put("points", r.points)
                        .put("track", "program"),
                )
            }
        }
    }

    fun firstHalaqaId(): String? {
        val owner = currentUserId() ?: return null
        val cached = cache.get(owner, CACHE_PRIMARY_HALAQA, maxAge = null)
            ?.let { runCatching { JSONObject(it).optString("id") }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
        val localStudentHalaqa = offlineDb.students().all(owner).firstOrNull { !it.halaqaId.isNullOrBlank() }?.halaqaId
        val fallback = cached ?: localStudentHalaqa
        if (!online()) return fallback
        return runCatching {
            withAuthRetry {
                api.select("halaqas", "select=id&active=eq.true&order=created_at.asc&limit=1")
            }.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
        }.getOrNull()?.also { id -> cache.put(owner, CACHE_PRIMARY_HALAQA, JSONObject().put("id", id).toString()) }
            ?: fallback
    }

    private fun queueOwnerId(): String = currentUserId()
        ?: error("لا يمكن حفظ عملية محلية دون جلسة مستخدم صالحة")

    private fun queued(
        method: String,
        path: String,
        obj: JSONObject?,
        dedupe: String,
        baseUpdatedAt: String? = null,
        entityTable: String? = null,
        entityId: String? = null,
        preserveExisting: Boolean = false,
    ) {
        queue.add(queueOwnerId(), method, path, obj?.toString(), dedupe, baseUpdatedAt, entityTable, entityId, preserveExisting)
        if (entityTable in setOf("smart_plans", "smart_plan_events", "smart_plan_phases", "smart_plan_phase_states", "recitation_entries", "sessions")) {
            invalidatePlanSnapshotMemory()
        }
        // RC27.23: only a queued DELETE drops the derived caches. Inserts/updates are merged into the caches by their own
        // writers; dropping them here wiped the counters and the plan progress right after every save (the rows were still
        // only in the outbox), until a manual refresh.
        if (method.equals("DELETE", ignoreCase = true) && entityTable != "sessions" &&
            path.substringAfter("/rest/v1/").substringBefore('?') in SESSION_DERIVED_TABLES
        ) invalidateSessionDerivedCaches(dropPlanRecitations = false)
        signalLocalMutation()
        // WorkManager is the durable fallback. While the app is open and Android has already
        // validated the network, also kick the lightweight Outbox flusher immediately instead of
        // waiting for WorkManager scheduling latency.
        scheduleSync()
        if (online()) runCatching { AppGraph.connectivity.requestImmediateSync() }
    }

    private fun shouldQueue(error: Exception): Boolean = when (error) {
        is IOException -> true
        is SupabaseException -> error.status == 0 || error.status == 408 || error.status == 429 || error.status >= 500
        else -> false
    }

    private inline fun <T> withAuthRetry(allowRestricted: Boolean = false, block: () -> T): T {
        val account = sessionAccountId()
        if (!allowRestricted) requireVisibleOwner(account)
        val staleToken = api.currentAccessToken()
        val result = try {
            block()
        } catch (e: SupabaseException) {
            if (sessionAccountId() != account) throw kotlinx.coroutines.CancellationException("Sync account changed")
            if (!allowRestricted) requireVisibleOwner(account)
            if (e.status != 401) throw e
            val refreshed = api.refresh(staleToken) ?: throw e
            if (refreshed.userId != account || sessionAccountId() != account)
                throw kotlinx.coroutines.CancellationException("Sync account changed")
            if (!allowRestricted) requireVisibleOwner(account)
            block()
        }
        if (sessionAccountId() != account) throw kotlinx.coroutines.CancellationException("Sync account changed")
        if (!allowRestricted) requireVisibleOwner(account)
        return result
    }

    private fun studentIdFromFilter(filter: String): String? =
        Regex("(?:^|&)id=eq\\.([^&]+)").find(filter)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

    private fun upsertPlanCache(owner: String, id: String, patch: JSONObject) {
        val current = cache.get(owner, CACHE_PLANS, maxAge = null)
            ?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()
        val output = JSONArray()
        var matched = false
        for (index in 0 until current.length()) {
            val row = current.optJSONObject(index) ?: continue
            if (row.optString("id") == id) {
                val merged = JSONObject(row.toString())
                patch.keys().forEach { key -> merged.put(key, patch.opt(key)) }
                merged.put("id", id)
                output.put(merged)
                matched = true
            } else output.put(row)
        }
        if (!matched) {
            val created = JSONObject(patch.toString()).put("id", id)
            output.put(created)
        }
        cache.put(owner, CACHE_PLANS, output.toString())
        invalidatePlanSnapshotMemory()
    }

    private fun queuePlanWrite(owner: String, method: String, path: String, body: JSONObject, dedupe: String, id: String) {
        // The visible plan and its durable outbound edit must survive or roll back together.
        synchronized(pushLock) {
            offlineDb.runInTransaction(Runnable {
                requireVisibleOwner(owner)
                queue.add(owner, method, path, body.toString(), dedupe, entityTable = "smart_plans", entityId = id)
                upsertPlanCache(owner, id, body)
                requireVisibleOwner(owner)
            })
        }
        signalLocalMutation()
        scheduleSync()
        if (online()) runCatching { AppGraph.connectivity.requestImmediateSync() }
    }

    private fun mergeStudentPatch(owner: String, id: String, patch: JSONObject): String? {
        check(offlineDb.outbox().byDedupe(owner, StudentLifecycleRules.PREFIX + id) == null) {
            "تغيير حالة الطالب بانتظار المزامنة أو المراجعة؛ لا تعدل بياناته الآن"
        }
        val existing = offlineDb.students().byId(owner, id) ?: return null
        require(!patch.has("status") || patch.optString("status") == existing.status) {
            "غيّر الحالة من إدارة حالة الطالب مع اختيار الخطة بوضوح"
        }
        val base = existing.remoteUpdatedAt
        val merged = existing.asJson()
        patch.keys().forEach { key -> merged.put(key, patch.opt(key)) }
        merged.put("id", id)
        upsertStudentLocal(owner, merged, dirty = true)
        cache.put(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
        return base
    }

    /**
     * The durable request is the sole optimistic record; never overwrite the authoritative
     * student row or plan to model a hypothetical resume on an offline device.
     */
    fun requestStudentStatusChange(studentId: String, newStatus: String, resume: PlanRow?) {
        val owner = queueOwnerId()
        require(newStatus == "active" || newStatus in StudentLifecycleRules.nonActiveStatuses)
        synchronized(pushLock) {
            withOperationalQueue(owner) {
                offlineDb.runInTransaction(Runnable {
                    val row = offlineDb.students().byId(owner, studentId)?.takeUnless { it.deleted }
                        ?: error("سجل الطالب غير محفوظ على الجهاز")
                    val revision = row.remoteUpdatedAt?.takeIf { it.isNotBlank() }
                        ?: error("زامن سجل الطالب أولاً قبل تغيير الحالة")
                    check(!row.dirty && offlineDb.outbox().byDedupe(owner, "student:$studentId") == null) {
                        "زامن تعديلات الطالب السابقة أولاً"
                    }
                    val key = StudentLifecycleRules.PREFIX + studentId
                    check(offlineDb.outbox().byDedupe(owner, key) == null) {
                        "يوجد طلب لتغيير الحالة بانتظار المزامنة أو المراجعة"
                    }
                    if (resume != null) {
                        require(newStatus == "active" && resume.updatedAt.isNotBlank() &&
                            StudentLifecycleRules.canResume(resume.status, resume.studentStatusPausedAt,
                                resume.endDate, resume.type, row.track, resume.studentId == studentId &&
                                    resume.halaqaId == row.halaqaId && resume.scopeType == "student",
                                resume.legacy, resume.frozenAt != null, LocalDate.now(ZoneId.of("Asia/Gaza")))) {
                            "الخطة غير مؤهلة للاستئناف"
                        }
                    }
                    val body = JSONObject().put("p_request_id", UUID.randomUUID().toString())
                        .put("p_student_id", studentId).put("p_expected_updated_at", revision)
                        .put("p_status", newStatus).put("p_resume_plan_id", resume?.id ?: JSONObject.NULL)
                        .put("p_expected_plan_updated_at", resume?.updatedAt ?: JSONObject.NULL)
                    queue.add(owner, "POST", StudentLifecycleRules.PATH, body.toString(), key,
                        entityTable = "student_status", entityId = studentId, preserveExisting = true)
                })
            }
        }
        invalidatePlanSnapshotMemory()
        signalLocalMutation()
        scheduleSync()
        if (online()) runCatching { AppGraph.connectivity.requestImmediateSync() }
    }

    /** RC7 writes are optimistic/local-first: Room commits before any network attempt. */
    fun write(
        table: String,
        obj: JSONObject,
        onConflict: String? = null,
        dedupe: String = "${table}:${obj.optString("id", UUID.randomUUID().toString())}",
    ): JSONArray {
        val owner = queueOwnerId()
        if (table in SESSION_DERIVED_TABLES) RefreshGate.invalidate()
        val existingImportEntityId = if (table == "students" && dedupe.startsWith("import-student:")) {
            offlineDb.outbox().byDedupe(owner, dedupe)?.entityId?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val id = existingImportEntityId?.also { obj.put("id", it) }
            ?: obj.optString("id").ifBlank { UUID.randomUUID().toString().also { obj.put("id", it) } }
        val base = if (table == "students") offlineDb.students().byId(owner, id)?.remoteUpdatedAt else null
        if (table == "students") {
            check(offlineDb.outbox().byDedupe(owner, StudentLifecycleRules.PREFIX + id) == null) {
                "تغيير حالة الطالب بانتظار المزامنة أو المراجعة"
            }
            val current = offlineDb.students().byId(owner, id)?.asJson() ?: JSONObject()
            obj.keys().forEach { key -> current.put(key, obj.opt(key)) }
            current.put("id", id)
            upsertStudentLocal(owner, current, dirty = true)
            cache.put(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
        }
        if (table == "smart_plan_phases") upsertJsonArrayCache(owner, CACHE_PLAN_PHASES, obj)
        if (table == "smart_plan_phase_states") upsertJsonArrayCache(owner, CACHE_PLAN_PHASE_STATES, obj)
        if (table == "smart_plan_phase_templates") upsertJsonArrayCache(owner, CACHE_PLAN_PHASE_TEMPLATES, obj)
        if (table == "certificates") upsertJsonArrayCache(owner, CACHE_CERTIFICATES, obj)
        if (table == "certificate_templates") upsertJsonArrayCache(owner, CACHE_CERTIFICATE_TEMPLATES, obj)
        val queuedBody = if (table == "students") StudentSchemaContract.sanitize(offlineDb.students().byId(owner, id)?.asJson() ?: obj) else obj
        val path = if (table == "students") "/rest/v1/students?on_conflict=id"
        else "/rest/v1/$table${onConflict?.let { "?on_conflict=$it" }.orEmpty()}"
        val effectiveDedupe = if (table == "students") {
            if (dedupe.startsWith("import-student:")) dedupe else "student:$id"
        } else {
            dedupe
        }
        if (table == "smart_plans") queuePlanWrite(owner, "POST", path, queuedBody, dedupe, id)
        else queued("POST", path, queuedBody, effectiveDedupe, base, table, id)
        return JSONArray().put(queuedBody)
    }

    fun patch(
        table: String,
        filter: String,
        obj: JSONObject,
        dedupe: String = "$table:$filter",
    ): JSONArray {
        val owner = queueOwnerId()
        val id = if (table == "students") studentIdFromFilter(filter) else null
        val base = if (id != null) mergeStudentPatch(owner, id, obj) else null
        if (table == "students" && id != null) {
            val full = StudentSchemaContract.sanitize(offlineDb.students().byId(owner, id)?.asJson() ?: obj)
            queued("POST", "/rest/v1/students?on_conflict=id", full, "student:$id", base, table, id)
            return JSONArray().put(full)
        }
        val genericId = studentIdFromFilter(filter)
        if (table == "smart_plans" && genericId != null) {
            queuePlanWrite(owner, "PATCH", "/rest/v1/$table?$filter", obj, dedupe, genericId)
            return JSONArray().put(obj)
        }
        if (!genericId.isNullOrBlank()) {
            val cachedPatch = JSONObject(obj.toString()).put("id", genericId)
            when (table) {
                "smart_plan_phases" -> upsertJsonArrayCache(owner, CACHE_PLAN_PHASES, cachedPatch)
                "smart_plan_phase_states" -> upsertJsonArrayCache(owner, CACHE_PLAN_PHASE_STATES, cachedPatch)
                "smart_plan_phase_templates" -> upsertJsonArrayCache(owner, CACHE_PLAN_PHASE_TEMPLATES, cachedPatch)
                "certificates" -> upsertJsonArrayCache(owner, CACHE_CERTIFICATES, cachedPatch)
                "certificate_templates" -> upsertJsonArrayCache(owner, CACHE_CERTIFICATE_TEMPLATES, cachedPatch)
            }
        }
        // Generic PATCH rows also need their real entity id in the Outbox. Previously only
        // students populated entityId, so smart-plan failures could not be repaired/gated by id.
        queued("PATCH", "/rest/v1/$table?$filter", obj, dedupe, base, table, genericId ?: id)
        return JSONArray().put(obj)
    }

    fun delete(
        table: String,
        filter: String,
        dedupe: String = "$table:$filter:delete",
    ): JSONArray {
        val owner = queueOwnerId()
        val id = if (table == "students") studentIdFromFilter(filter) else null
        val base = id?.let { offlineDb.students().byId(owner, it)?.remoteUpdatedAt }
        if (id != null) {
            offlineDb.students().tombstone(owner, id)
            cache.put(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
        }
        queued("DELETE", "/rest/v1/$table?$filter", null, if (table == "students" && id != null) "student:$id" else dedupe, base, table, id)
        return JSONArray()
    }

    /** Queue-safe mutation RPC. RPC calls that represent state changes use the same
     * durable offline queue as REST writes instead of failing when connectivity drops. */
    fun rpcWrite(
        name: String,
        args: JSONObject = JSONObject(),
        dedupe: String = "rpc:$name:${UUID.randomUUID()}",
    ): String {
        val path = "/rest/v1/rpc/$name"
        val owner = queueOwnerId()
        if (!online()) {
            queued("POST", path, args, dedupe)
            return ""
        }
        // RC11.3: RPC mutations and Outbox flushing share one serialization lock.
        // This prevents ConnectivitySync/WorkManager/manual actions from sending the same
        // phase transition concurrently and exhausting PostgREST's connection pool.
        return synchronized(pushLock) {
            // Older writes still waiting in the Outbox may be what this RPC depends on (a session, a plan, a phase).
            // Send them first; if some remain, this call takes its place behind them instead of jumping the queue
            // and being rejected by the server for a parent that has not arrived yet.
            if (queue.size(owner) > 0) {
                runCatching { flushQueue() }
                if (queue.size(owner) > 0) {
                    queued("POST", path, args, dedupe)
                    return@synchronized ""
                }
            }
            try {
                val result = withAuthRetry { api.rpc(name, args) }
                // A previous timeout may have left the exact same deterministic mutation
                // in the Outbox. Once the server confirms success, remove that stale retry.
                withOperationalQueue(owner) { queue.discardDedupe(owner, dedupe) }
                invalidatePlanSnapshotMemory()
                signalLocalMutation()
                result
            } catch (e: Exception) {
                if (!shouldQueue(e)) throw e
                queued("POST", path, args, dedupe)
                ""
            }
        }
    }

    private fun upsertPlanEventCache(owner: String, obj: JSONObject) {
        val current = cachedPlanEvents(owner) ?: JSONArray()
        val clientId = obj.optString("client_event_id")
        val output = JSONArray()
        var replaced = false
        for (index in 0 until current.length()) {
            val row = current.optJSONObject(index) ?: continue
            if (clientId.isNotBlank() && row.optString("client_event_id") == clientId) {
                output.put(JSONObject(obj.toString()))
                replaced = true
            } else output.put(row)
        }
        if (!replaced) output.put(JSONObject(obj.toString()))
        cache.put(owner, CACHE_PLAN_EVENTS, output.toString())
    }


    private fun removeJsonArrayCacheRow(owner: String, key: String, id: String, idField: String = "id") {
        val current = cache.get(owner, key, maxAge = null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return
        val output = JSONArray()
        for (index in 0 until current.length()) {
            val row = current.optJSONObject(index) ?: continue
            if (row.optString(idField) != id) output.put(row)
        }
        cache.put(owner, key, output.toString())
    }

    private fun upsertJsonArrayCache(owner: String, key: String, obj: JSONObject, idField: String = "id") {
        val current = cache.get(owner, key, maxAge = null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()
        val id = obj.optString(idField)
        val output = JSONArray()
        var replaced = false
        for (index in 0 until current.length()) {
            val row = current.optJSONObject(index) ?: continue
            if (id.isNotBlank() && row.optString(idField) == id) {
                val merged = JSONObject(row.toString())
                obj.keys().forEach { keyName -> merged.put(keyName, obj.opt(keyName)) }
                output.put(merged)
                replaced = true
            } else output.put(row)
        }
        if (!replaced) output.put(JSONObject(obj.toString()))
        cache.put(owner, key, output.toString())
    }

    fun recordPlanEvent(
        planId: String,
        studentId: String,
        eventType: String,
        payload: JSONObject = JSONObject(),
    ) {
        require(eventType in setOf(
            "milestone_approved", "auto_extension", "manual_credit", "manual_debit",
            "pause", "resume", "notification_sent", "retry_required", "catch_up",
            "phase_started", "phase_completed", "phase_reopened", "phase_shortfall_carried",
        )) { "نوع حدث الخطة غير صالح" }
        val milestoneKey = payload.optString("milestone_key").ifBlank { payload.optString("key") }
        val phaseIdForEvent = payload.optString("phase_id")
        val clientEventId = when {
            eventType == "milestone_approved" && milestoneKey.isNotBlank() -> RuntimeStabilityRules.milestoneEventKey(planId, studentId, milestoneKey)
            eventType in setOf("phase_started", "phase_completed", "phase_shortfall_carried") && phaseIdForEvent.isNotBlank() ->
                UUID.nameUUIDFromBytes("phase-event:$planId:$studentId:$eventType:$phaseIdForEvent".toByteArray()).toString()
            else -> UUID.randomUUID().toString()
        }
        val obj = JSONObject()
            .put("id", clientEventId)
            .put("client_event_id", clientEventId)
            .put("plan_id", planId)
            .put("student_id", studentId)
            .put("event_type", eventType)
            .put("event_date", LocalDate.now().toString())
            .put("payload", payload)
        payload.optString("phase_id").takeIf { it.isNotBlank() }?.let { obj.put("phase_id", it) }
        val owner = store.load()?.userId
        owner?.let { obj.put("created_by", it) }
        if (!owner.isNullOrBlank()) upsertPlanEventCache(owner, obj)
        write(
            "smart_plan_events",
            obj,
            onConflict = "client_event_id",
            dedupe = "plan-event:$clientEventId",
        )
        invalidatePlanSnapshotMemory()
    }


    fun savePlanPhase(draft: SmartPlanPhaseDraft): String {
        require(draft.planId.isNotBlank()) { "الخطة الأم غير صالحة" }
        require(draft.phaseOrder > 0) { "ترتيب المرحلة غير صالح" }
        require(draft.phaseType in setOf("hifz", "sard", "tathbit")) { "نوع المرحلة غير صالح" }
        run {
            // RC15: tathbit plans own tathbit phases only; general plans never get a tathbit phase.
            val parent = plans().firstOrNull { it.id == draft.planId }
            if (parent != null) {
                val tathbitPlan = parent.type == "tathbit" ||
                    (parent.scopeType == "student" && TrackActivityPolicy.isTathbit(studentTrackOf(parent.studentId)))
                if (tathbitPlan) require(draft.phaseType == "tathbit") { "خطة التثبيت تقبل مرحلة تثبيت فقط" }
                else require(draft.phaseType != "tathbit") { "مرحلة التثبيت لخطط مسار التثبيت فقط" }
            }
        }
        require(draft.goalMode in setOf("pages", "juz", "quran_range", "open")) { "نوع هدف المرحلة غير صالح" }
        require(draft.distributionMode in setOf("equal", "flexible")) { "طريقة توزيع الهدف غير صالحة" }
        require(draft.startMode in setOf("last_sard", "last_activity", "manual", "range_start", "plan_start")) { "بداية المرحلة غير صالحة" }
        require(draft.status in setOf("draft", "active", "completed", "archived")) { "حالة المرحلة غير صالحة" }
        val start = runCatching { LocalDate.parse(draft.startDate) }.getOrElse { error("تاريخ بداية المرحلة غير صالح") }
        val end = runCatching { LocalDate.parse(draft.endDate) }.getOrElse { error("تاريخ نهاية المرحلة غير صالح") }
        require(end >= start) { "تاريخ نهاية المرحلة يسبق البداية" }
        val weekdays = draft.scheduleWeekdays.distinct().filter { it in 0..6 }
        require(weekdays.isNotEmpty()) { "اختر يوم مرحلة واحدًا على الأقل" }
        // RC11.2: goal/start mode owns its fields. Hidden values from a previous mode must
        // never affect a later Sard assignment.
        val keepExplicitStart = draft.startMode in setOf("manual", "range_start") || draft.goalMode == "quran_range"
        // A page/juz/open goal owns only a start cursor. Its terminal is derived from the
        // requested amount at runtime. Keeping a stale end from a previous range edit can
        // silently turn a 30-page phase into "continue until the old end".
        val keepExplicitEnd = draft.goalMode == "quran_range"
        val normalizedRangeStartPage = draft.rangeStartPage.takeIf { keepExplicitStart }
        val normalizedRangeStartSurah = draft.rangeStartSurah.takeIf { keepExplicitStart }
        val normalizedRangeStartAyah = draft.rangeStartAyah.takeIf { keepExplicitStart }
        val normalizedRangeEndPage = draft.rangeEndPage.takeIf { keepExplicitEnd }
        val normalizedRangeEndSurah = draft.rangeEndSurah.takeIf { keepExplicitEnd }
        val normalizedRangeEndAyah = draft.rangeEndAyah.takeIf { keepExplicitEnd }
        if (draft.goalMode != "open") require((draft.targetPages ?: draft.targetUnits ?: 0.0) > 0.0) { "حدد هدف المرحلة" }
        if (draft.startMode in setOf("manual", "range_start")) {
            require((normalizedRangeStartSurah != null && normalizedRangeStartAyah != null) || normalizedRangeStartPage != null) {
                if (draft.phaseType == "sard") "حدد نقطة بداية السرد" else "حدد نقطة بداية المرحلة"
            }
        }
        if (draft.goalMode == "quran_range") {
            require((normalizedRangeStartSurah != null && normalizedRangeStartAyah != null) || normalizedRangeStartPage != null) { "حدد بداية النطاق القرآني" }
            require((normalizedRangeEndSurah != null && normalizedRangeEndAyah != null) || normalizedRangeEndPage != null) { "حدد نهاية النطاق القرآني" }
        }

        val parent = plans().firstOrNull { it.id == draft.planId } ?: error("لم يتم العثور على الخطة الأم")
        val currentPhases = planPhases(draft.planId).filter { it.status != "archived" }
        val existing = draft.id?.let { id -> currentPhases.firstOrNull { it.id == id } }
        if (existing != null) {
            require(existing.phaseType == draft.phaseType) { "لا يمكن تغيير نوع مرحلة بدأ استخدامها؛ أنشئ مرحلة جديدة بدلًا من ذلك" }
        } else {
            require(currentPhases.none { it.phaseType == draft.phaseType }) {
                if (draft.phaseType == "hifz") "RC11.2 يدعم مرحلة حفظ واحدة فقط" else "RC11.2 يدعم مرحلة سرد واحدة فقط"
            }
        }

        val id = draft.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val normalizedSettings = JSONObject(draft.settings.toString())
        if (draft.phaseType == "sard" && normalizedSettings.optString("route_direction").isBlank()) {
            val fallback = parent.settings.sardRouteDirection
                ?: if (parent.type == "hifz") SmartPlanPhaseEngine.ROUTE_FROM_NAS_TO_BAQARAH else SmartPlanPhaseEngine.ROUTE_FROM_BAQARAH_TO_NAS
            normalizedSettings.put("route_direction", fallback)
        }
        val proposedEngine = SmartPlanPhaseEngine.Phase(
            id = id, planId = draft.planId, order = draft.phaseOrder, type = draft.phaseType,
            startDate = start, endDate = end, scheduleWeekdays = weekdays.toSet(), goalMode = draft.goalMode,
            targetPages = draft.targetPages, targetUnits = draft.targetUnits, goalUnit = draft.goalUnit,
            distributionMode = draft.distributionMode, startMode = draft.startMode,
            rangeStartPage = normalizedRangeStartPage, rangeEndPage = normalizedRangeEndPage,
            rangeStartSurah = normalizedRangeStartSurah, rangeStartAyah = normalizedRangeStartAyah,
            rangeEndSurah = normalizedRangeEndSurah, rangeEndAyah = normalizedRangeEndAyah,
            allowSurplus = draft.allowSurplus, status = draft.status,
        )
        val timeline = (currentPhases.filter { it.id != id }.mapNotNull { it.toEnginePhase() } + proposedEngine)
        val blockingIssues = SmartPlanPhaseEngine.validateTimeline(timeline).filter { it.blocking }
        require(blockingIssues.isEmpty()) { blockingIssues.joinToString("؛ ") { it.message } }

        val now = java.time.Instant.now().toString()
        val expectedRevision = draft.expectedRevision ?: existing?.revision ?: 1
        val nextRevision = if (existing == null) 1 else expectedRevision + 1
        val obj = JSONObject()
            .put("id", id)
            .put("plan_id", draft.planId)
            .put("phase_order", draft.phaseOrder)
            .put("phase_type", draft.phaseType)
            .put("title", draft.title.ifBlank { when (draft.phaseType) { "sard" -> "مرحلة السرد"; "tathbit" -> "مرحلة التثبيت"; else -> "مرحلة الحفظ" } })
            .put("start_date", draft.startDate)
            .put("end_date", draft.endDate)
            .put("schedule_weekdays", JSONArray(weekdays))
            .put("goal_mode", draft.goalMode)
            .put("goal_unit", draft.goalUnit)
            .put("target_units", draft.targetUnits ?: JSONObject.NULL)
            .put("target_pages", draft.targetPages ?: JSONObject.NULL)
            .put("distribution_mode", draft.distributionMode)
            .put("start_mode", draft.startMode)
            .put("range_start_page", normalizedRangeStartPage ?: JSONObject.NULL)
            .put("range_end_page", normalizedRangeEndPage ?: JSONObject.NULL)
            .put("range_start_surah", normalizedRangeStartSurah ?: JSONObject.NULL)
            .put("range_start_ayah", normalizedRangeStartAyah ?: JSONObject.NULL)
            .put("range_end_surah", normalizedRangeEndSurah ?: JSONObject.NULL)
            .put("range_end_ayah", normalizedRangeEndAyah ?: JSONObject.NULL)
            .put("allow_surplus", draft.allowSurplus)
            .put("status", draft.status)
            .put("settings", normalizedSettings)
            .put("revision", nextRevision)
            .put("updated_at", now)
        store.load()?.userId?.let { obj.put("created_by", it) }
        if (existing == null) {
            write("smart_plan_phases", obj, onConflict = "id", dedupe = "plan-phase:$id")
        } else {
            obj.remove("created_by")
            obj.remove("id")
            obj.remove("plan_id")
            // RC11.2: update through a conditional RPC so a stale device gets an explicit
            // conflict instead of a successful 0-row PATCH. Offline replay uses the same RPC.
            rpcWrite(
                "rc112_update_plan_phase",
                JSONObject()
                    .put("p_phase_id", id)
                    .put("p_expected_revision", expectedRevision)
                    .put("p_patch", obj),
                dedupe = "plan-phase-update:$id:r$expectedRevision",
            )
            currentUserId()?.let { owner ->
                upsertJsonArrayCache(owner, CACHE_PLAN_PHASES, JSONObject(obj.toString()).put("id", id).put("plan_id", draft.planId))
            }
        }
        syncParentPlanFromPhases(draft.planId)
        invalidatePlanSnapshotMemory()
        return id
    }

    /** smart_plans is a compatibility container once RC11 phases exist. Keep its bounds and
     * legacy Hifz fields synchronized so older screens cannot become a second source of truth. */
    private fun syncParentPlanFromPhases(planId: String) {
        val phaseRows = planPhases(planId).filter { it.status != "archived" }
        if (phaseRows.isEmpty()) return
        val start = phaseRows.minOf { it.startDate }
        val end = phaseRows.maxOf { it.endDate }
        val hifz = phaseRows.firstOrNull { it.phaseType == "hifz" }
        val obj = JSONObject().put("start_date", start).put("end_date", end).put("updated_at", java.time.Instant.now().toString())
        if (hifz != null) {
            hifz.targetPages?.let { obj.put("target_pages", it).put("target_units", it) }
            obj.put("schedule_weekdays", JSONArray(hifz.scheduleWeekdays))
                .put("range_start_page", PlanRangeRebaseRules.normalizePages(hifz.rangeStartPage, hifz.rangeEndPage).first ?: JSONObject.NULL)
                .put("range_end_page", PlanRangeRebaseRules.normalizePages(hifz.rangeStartPage, hifz.rangeEndPage).second ?: JSONObject.NULL)
                .put("range_start_surah", hifz.rangeStartSurah ?: JSONObject.NULL)
                .put("range_start_ayah", hifz.rangeStartAyah ?: JSONObject.NULL)
                .put("range_end_surah", hifz.rangeEndSurah ?: JSONObject.NULL)
                .put("range_end_ayah", hifz.rangeEndAyah ?: JSONObject.NULL)
        }
        patch("smart_plans", "id=eq.$planId", obj, dedupe = "plan-container-sync:$planId")
    }

    fun upsertPlanPhaseState(
        phaseId: String,
        studentId: String,
        status: String,
        targetPagesOverride: Double? = null,
        startDateOverride: String? = null,
        endDateOverride: String? = null,
        frozenCompletedPages: Double? = null,
        frozenTargetPages: Double? = null,
        completionPercent: Double? = null,
        carryShortfallPages: Double? = null,
        settings: JSONObject? = null,
    ): String {
        require(status in setOf("not_started", "active", "completed", "skipped")) { "حالة الطالب داخل المرحلة غير صالحة" }
        require(carryShortfallPages == null || carryShortfallPages >= 0.0) { "العجز المرحل غير صالح" }
        val existing = planPhaseStates(studentId).firstOrNull { it.phaseId == phaseId }
        val id = existing?.id?.takeIf { it.isNotBlank() }
            ?: UUID.nameUUIDFromBytes("phase-state:$phaseId:$studentId".toByteArray()).toString()
        val now = java.time.Instant.now().toString()
        val mergedSettings = settings ?: existing?.settings ?: JSONObject()
        val obj = JSONObject()
            .put("id", id)
            .put("phase_id", phaseId)
            .put("student_id", studentId)
            .put("status", status)
            .put("target_pages_override", targetPagesOverride ?: existing?.targetPagesOverride ?: JSONObject.NULL)
            .put("start_date_override", startDateOverride ?: existing?.startDateOverride ?: JSONObject.NULL)
            .put("end_date_override", endDateOverride ?: existing?.endDateOverride ?: JSONObject.NULL)
            .put("frozen_completed_pages", frozenCompletedPages ?: existing?.frozenCompletedPages ?: JSONObject.NULL)
            .put("frozen_target_pages", frozenTargetPages ?: existing?.frozenTargetPages ?: JSONObject.NULL)
            .put("completion_percent", completionPercent ?: existing?.completionPercent ?: JSONObject.NULL)
            .put("carry_shortfall_pages", carryShortfallPages ?: existing?.carryShortfallPages ?: 0.0)
            .put("settings", mergedSettings)
            .put("updated_at", now)
        if (status == "completed") obj.put("completed_at", existing?.completedAt ?: now)
        else if (existing?.completedAt != null) obj.put("completed_at", existing.completedAt)
        store.load()?.userId?.let { obj.put("updated_by", it) }
        write("smart_plan_phase_states", obj, onConflict = "phase_id,student_id", dedupe = "phase-state:$phaseId:$studentId")
        return id
    }

    fun transitionPlanStudentPhase(
        planId: String,
        studentId: String,
        fromPhaseId: String,
        toPhaseId: String,
        completedPages: Double,
        targetPages: Double?,
        carryShortfallPages: Double = 0.0,
        toTargetPagesOverride: Double? = null,
    ) {
        transitionPlanStudentsBulk(
            planId = planId,
            fromPhaseId = fromPhaseId,
            toPhaseId = toPhaseId,
            rows = listOf(PhaseTransitionRequest(studentId, completedPages, targetPages, carryShortfallPages, toTargetPagesOverride)),
        )
    }

    /** RC11.2 atomic bulk transition. One queued RPC replaces four writes per student. */
    fun transitionPlanStudentsBulk(
        planId: String,
        fromPhaseId: String,
        toPhaseId: String,
        rows: List<PhaseTransitionRequest>,
    ) {
        require(rows.isNotEmpty()) { "لا يوجد طلاب للانتقال" }
        val payload = JSONArray()
        rows.distinctBy { it.studentId }.forEach { row ->
            val percent = row.targetPages?.takeIf { it > .001 }?.let { SmartPlanEngine.round(row.completedPages / it * 100.0, 1) }
            payload.put(
                JSONObject()
                    .put("student_id", row.studentId)
                    .put("completed_pages", row.completedPages.coerceAtLeast(0.0))
                    .put("target_pages", row.targetPages ?: JSONObject.NULL)
                    .put("completion_percent", percent ?: JSONObject.NULL)
                    .put("carry_shortfall_pages", row.carryShortfallPages.coerceAtLeast(0.0))
                    .put("sard_target_pages_override", row.sardTargetPagesOverride ?: JSONObject.NULL)
            )
        }
        val batchKey = UUID.nameUUIDFromBytes(
            "rc112-transition:$planId:$fromPhaseId:$toPhaseId:${rows.map { it.studentId }.sorted().joinToString(",")}".toByteArray()
        ).toString()
        rpcWrite(
            "rc112_transition_plan_students",
            JSONObject()
                .put("p_plan_id", planId)
                .put("p_from_phase_id", fromPhaseId)
                .put("p_to_phase_id", toPhaseId)
                .put("p_rows", payload),
            dedupe = "phase-transition-batch:$batchKey",
        )
        val destinationStartsNow = runCatching {
            val phase = planPhases(planId).firstOrNull { it.id == toPhaseId }
            phase == null || !LocalDate.parse(phase.startDate).isAfter(LocalDate.now())
        }.getOrDefault(true)
        val destinationStatus = if (destinationStartsNow) "active" else "not_started"
        // Optimistic cache only; do NOT enqueue duplicate REST writes beside the atomic RPC.
        currentUserId()?.let { owner ->
            rows.forEach { row ->
                val percent = row.targetPages?.takeIf { it > .001 }?.let { SmartPlanEngine.round(row.completedPages / it * 100.0, 1) }
                val fromId = UUID.nameUUIDFromBytes("phase-state:$fromPhaseId:${row.studentId}".toByteArray()).toString()
                val toId = UUID.nameUUIDFromBytes("phase-state:$toPhaseId:${row.studentId}".toByteArray()).toString()
                upsertJsonArrayCache(owner, CACHE_PLAN_PHASE_STATES, JSONObject()
                    .put("id", fromId).put("phase_id", fromPhaseId).put("student_id", row.studentId).put("status", "completed")
                    .put("frozen_completed_pages", row.completedPages).put("frozen_target_pages", row.targetPages ?: JSONObject.NULL)
                    .put("completion_percent", percent ?: JSONObject.NULL).put("completed_at", java.time.Instant.now().toString())
                    .put("carry_shortfall_pages", 0.0).put("settings", JSONObject()))
                upsertJsonArrayCache(owner, CACHE_PLAN_PHASE_STATES, JSONObject()
                    .put("id", toId).put("phase_id", toPhaseId).put("student_id", row.studentId).put("status", destinationStatus)
                    .put("target_pages_override", row.sardTargetPagesOverride ?: JSONObject.NULL)
                    .put("carry_shortfall_pages", row.carryShortfallPages).put("settings", JSONObject()))
            }
        }
        invalidatePlanSnapshotMemory()
    }

    /**
     * RC11.3 halaqa-wide cycle controller. A single durable RPC can prepare missing
     * phases, close each student's Hifz result, schedule/start Sard, apply individual
     * dates/targets/direction, and backfill unambiguous legacy recitations.
     */
    fun bulkConfigurePlanCycles(rows: List<BulkPlanCycleRequest>) {
        require(rows.isNotEmpty()) { "لا يوجد طلاب لتحديث دورة الحفظ والسرد" }
        val payload = JSONArray()
        rows.distinctBy { it.planId to it.studentId }.forEach { row ->
            val hifzStart = LocalDate.parse(row.hifzStartDate)
            val hifzEnd = LocalDate.parse(row.hifzEndDate)
            val sardStart = LocalDate.parse(row.sardStartDate)
            val sardEnd = LocalDate.parse(row.sardEndDate)
            require(hifzEnd >= hifzStart) { "نهاية الحفظ يجب ألا تسبق بدايته" }
            require(sardStart > hifzEnd) { "بداية السرد يجب أن تكون بعد نهاية الحفظ للطالب" }
            require(sardEnd >= sardStart) { "نهاية السرد يجب ألا تسبق بدايته" }
            require(row.sardTargetPages > 0.0) { "هدف السرد يجب أن يكون أكبر من صفر" }
            require(row.sardRouteDirection in setOf(
                SmartPlanPhaseEngine.ROUTE_FROM_NAS_TO_BAQARAH,
                SmartPlanPhaseEngine.ROUTE_FROM_BAQARAH_TO_NAS,
            )) { "اتجاه السرد غير صالح" }
            val pct = row.hifzTargetPages?.takeIf { it > .001 }
                ?.let { SmartPlanEngine.round(row.hifzCompletedPages.coerceAtLeast(0.0) / it * 100.0, 1) }
            payload.put(JSONObject()
                .put("plan_id", row.planId)
                .put("student_id", row.studentId)
                .put("hifz_completed_pages", row.hifzCompletedPages.coerceAtLeast(0.0))
                .put("hifz_target_pages", row.hifzTargetPages ?: JSONObject.NULL)
                .put("hifz_completion_percent", pct ?: JSONObject.NULL)
                .put("hifz_start_date", hifzStart.toString())
                .put("hifz_end_date", hifzEnd.toString())
                .put("sard_start_date", sardStart.toString())
                .put("sard_end_date", sardEnd.toString())
                .put("sard_target_pages", row.sardTargetPages)
                .put("sard_route_direction", row.sardRouteDirection)
                .put("sard_weekdays", JSONArray(row.sardWeekdays.distinct().filter { it in 0..6 }))
                .put("carry_shortfall_pages", row.carryShortfallPages.coerceAtLeast(0.0)))
        }
        val batchKey = UUID.nameUUIDFromBytes(
            ("rc113-cycle:" + rows.sortedBy { it.planId }.joinToString("|") {
                "${it.planId}:${it.studentId}:${it.hifzStartDate}:${it.hifzEndDate}:${it.sardStartDate}:${it.sardEndDate}:${it.sardTargetPages}:${it.sardRouteDirection}"
            }).toByteArray(),
        ).toString()
        rpcWrite(
            "rc113_bulk_configure_plan_cycles",
            JSONObject().put("p_rows", payload),
            dedupe = "rc113-cycle:$batchKey",
        )
        invalidatePlanSnapshotMemory()
    }

    fun completePlanPhaseForStudent(
        planId: String,
        phaseId: String,
        studentId: String,
        completedPages: Double,
        targetPages: Double?,
    ) {
        val percent = targetPages?.takeIf { it > .001 }?.let { SmartPlanEngine.round(completedPages / it * 100.0, 1) }
        upsertPlanPhaseState(
            phaseId = phaseId,
            studentId = studentId,
            status = "completed",
            frozenCompletedPages = completedPages,
            frozenTargetPages = targetPages,
            completionPercent = percent,
        )
        recordPlanEvent(
            planId = planId,
            studentId = studentId,
            eventType = "phase_completed",
            payload = JSONObject()
                .put("phase_id", phaseId)
                .put("completed_pages", completedPages)
                .put("target_pages", targetPages ?: JSONObject.NULL)
                .put("completion_percent", percent ?: JSONObject.NULL),
        )
    }

    fun setPlanPhaseStatus(phaseId: String, status: String) {
        require(status in setOf("draft", "active", "completed", "archived")) { "حالة المرحلة غير صالحة" }
        patch(
            "smart_plan_phases",
            "id=eq.$phaseId",
            JSONObject().put("status", status).put("updated_at", java.time.Instant.now().toString()),
            dedupe = "phase-status:$phaseId",
        )
    }

    fun savePlanPhaseTemplate(
        halaqaId: String,
        name: String,
        mode: String,
        definition: JSONObject,
        id: String? = null,
    ): String {
        require(mode in setOf("dates", "weeks", "manual")) { "نوع قالب المراحل غير صالح" }
        val templateId = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val obj = JSONObject()
            .put("id", templateId)
            .put("halaqa_id", halaqaId)
            .put("name", name.trim().ifBlank { "خطة الحفظ الشهرية" })
            .put("template_mode", mode)
            .put("definition", definition)
            .put("active", true)
            .put("updated_at", java.time.Instant.now().toString())
        store.load()?.userId?.let { obj.put("created_by", it) }
        write("smart_plan_phase_templates", obj, onConflict = "id", dedupe = "phase-template:$templateId")
        return templateId
    }

    fun applyPlanPhaseTemplate(plan: PlanRow, template: SmartPlanPhaseTemplateRow): List<String> {
        require(template.halaqaId == plan.halaqaId) { "القالب لا يخص هذه الحلقة" }
        require(template.templateMode in setOf("dates", "weeks", "manual")) { "نوع قالب المراحل غير صالح" }
        require(planPhases(plan.id).none { it.status != "archived" }) { "الخطة تحتوي مراحل بالفعل" }
        val planStart = LocalDate.parse(plan.startDate)
        val planEnd = LocalDate.parse(plan.endDate)
        val month = YearMonth.from(planStart)
        val definitions = mutableListOf<SmartPlanPhaseDraft>()

        fun clamp(date: LocalDate): LocalDate = when {
            date < planStart -> planStart
            date > planEnd -> planEnd
            else -> date
        }
        fun monthDay(day: Int, fallback: LocalDate): LocalDate {
            if (day <= 0) return clamp(month.atEndOfMonth())
            return clamp(month.atDay(day.coerceIn(1, month.lengthOfMonth())))
        }
        fun addDefaultPair(hifzStart: LocalDate, hifzEnd: LocalDate, sardStart: LocalDate, sardEnd: LocalDate, source: JSONObject = template.definition) {
            val safeHifzStart = clamp(hifzStart)
            val safeHifzEnd = clamp(maxOf(safeHifzStart, hifzEnd))
            val safeSardStart = clamp(maxOf(safeHifzEnd.plusDays(1), sardStart))
            val safeSardEnd = clamp(maxOf(safeSardStart, sardEnd))
            definitions += SmartPlanPhaseDraft(
                planId = plan.id, phaseOrder = 1, phaseType = "hifz", title = "مرحلة الحفظ",
                startDate = safeHifzStart.toString(), endDate = safeHifzEnd.toString(),
                scheduleWeekdays = plan.scheduleWeekdays.ifEmpty { listOf(0, 1, 2, 3, 4) },
                goalMode = "pages", goalUnit = "pages", targetPages = plan.target,
                distributionMode = source.optString("hifz_distribution", "flexible"), startMode = "plan_start",
                rangeStartPage = plan.rangeStartPage, rangeEndPage = plan.rangeEndPage,
                rangeStartSurah = plan.rangeStartSurah, rangeStartAyah = plan.rangeStartAyah,
                rangeEndSurah = plan.rangeEndSurah, rangeEndAyah = plan.rangeEndAyah,
            )
            val sardMode = source.optString("sard_goal_mode", "pages").takeIf { it in setOf("pages", "juz", "quran_range", "open") } ?: "pages"
            val sardUnits = if (sardMode == "open") null else source.optDouble("sard_target_units", if (sardMode == "juz") 1.0 else SmartPlanPhaseEngine.DEFAULT_SARD_TARGET_PAGES).takeIf { it > 0.0 }
            val sardPages = when (sardMode) {
                "open" -> null
                "juz" -> sardUnits?.times(20.0)
                else -> source.optDouble("sard_target_pages", sardUnits ?: SmartPlanPhaseEngine.DEFAULT_SARD_TARGET_PAGES).takeIf { it > 0.0 }
            }
            definitions += SmartPlanPhaseDraft(
                planId = plan.id, phaseOrder = 2, phaseType = "sard", title = "مرحلة السرد",
                startDate = safeSardStart.toString(), endDate = safeSardEnd.toString(),
                scheduleWeekdays = listOf(0, 1, 2, 3, 4, 5),
                goalMode = sardMode, goalUnit = when (sardMode) { "juz" -> "juz"; "quran_range" -> "range"; "open" -> "open"; else -> "pages" },
                targetUnits = sardUnits, targetPages = sardPages,
                distributionMode = source.optString("sard_distribution", "flexible"),
                startMode = source.optString("sard_start_mode", "last_sard"),
                settings = JSONObject().put(
                    "route_direction",
                    source.optString("sard_route_direction").takeIf { it in setOf(
                        SmartPlanPhaseEngine.ROUTE_FROM_NAS_TO_BAQARAH, SmartPlanPhaseEngine.ROUTE_FROM_BAQARAH_TO_NAS
                    ) } ?: if (plan.type == "hifz") SmartPlanPhaseEngine.ROUTE_FROM_NAS_TO_BAQARAH else SmartPlanPhaseEngine.ROUTE_FROM_BAQARAH_TO_NAS
                ),
            )
        }

        when (template.templateMode) {
            "dates" -> {
                fun offsetOrNull(name: String): Long? = if (template.definition.has(name) && !template.definition.isNull(name)) template.definition.optLong(name) else null
                val hifzStart = offsetOrNull("hifz_start_offset_days")?.let { clamp(planStart.plusDays(it)) }
                    ?: monthDay(template.definition.optInt("hifz_start_day", 1), planStart)
                val hifzEnd = offsetOrNull("hifz_end_offset_days")?.let { clamp(planStart.plusDays(it)) }
                    ?: monthDay(template.definition.optInt("hifz_end_day", 24), planStart.plusDays(23))
                val sardStart = offsetOrNull("sard_start_offset_days")?.let { clamp(planStart.plusDays(it)) }
                    ?: monthDay(template.definition.optInt("sard_start_day", hifzEnd.dayOfMonth + 1), hifzEnd.plusDays(1))
                val sardEnd = offsetOrNull("sard_end_offset_days")?.let { clamp(planStart.plusDays(it)) }
                    ?: template.definition.optInt("sard_end_day", 0).let { if (it <= 0) planEnd else monthDay(it, planEnd) }
                addDefaultPair(hifzStart, hifzEnd, sardStart, sardEnd)
            }
            "weeks" -> {
                val hifzWeeks = template.definition.optInt("hifz_weeks", 3).coerceAtLeast(1)
                val sardWeeks = template.definition.optInt("sard_weeks", 1).coerceAtLeast(1)
                val cycleDays = java.time.temporal.ChronoUnit.DAYS.between(planStart, planEnd) + 1L
                require(cycleDays >= (hifzWeeks + sardWeeks) * 7L) {
                    "مدة الخطة أقصر من قالب ${hifzWeeks} أسابيع حفظ + ${sardWeeks} أسبوع سرد"
                }
                // Extra days belong to Hifz; Sard remains the requested final N weeks.
                val sardStart = planEnd.minusDays(sardWeeks * 7L - 1L)
                val minimumHifzEnd = planStart.plusDays(hifzWeeks * 7L - 1L)
                require(sardStart.minusDays(1) >= minimumHifzEnd) { "قالب الأسابيع يسبب تداخلًا بين الحفظ والسرد" }
                addDefaultPair(planStart, sardStart.minusDays(1), sardStart, planEnd)
            }
            else -> {
                val array = template.definition.optJSONArray("phases") ?: JSONArray()
                for (i in 0 until array.length()) {
                    val row = array.optJSONObject(i) ?: continue
                    val order = row.optInt("phase_order", i + 1).coerceAtLeast(1)
                    val type = row.optString("phase_type", if (order == 1) "hifz" else "sard")
                    val startOffset = row.optLong("start_offset_days", Long.MIN_VALUE)
                    val endOffset = row.optLong("end_offset_days", Long.MIN_VALUE)
                    val start = if (startOffset != Long.MIN_VALUE) clamp(planStart.plusDays(startOffset)) else clamp(runCatching { LocalDate.parse(row.optString("start_date")) }.getOrDefault(planStart))
                    val end = if (endOffset != Long.MIN_VALUE) clamp(planStart.plusDays(endOffset)) else clamp(runCatching { LocalDate.parse(row.optString("end_date")) }.getOrDefault(planEnd))
                    val mode = row.optString("goal_mode", "pages")
                    val units = if (row.has("target_units") && !row.isNull("target_units")) row.optDouble("target_units") else null
                    val pages = if (row.has("target_pages") && !row.isNull("target_pages")) row.optDouble("target_pages")
                        else if (type == "hifz") plan.target
                        else if (type == "sard" && mode == "pages") SmartPlanPhaseEngine.DEFAULT_SARD_TARGET_PAGES
                        else null
                    val weekdays = row.optJSONArray("schedule_weekdays")?.let { a -> (0 until a.length()).map { a.optInt(it) }.filter { it in 0..6 } }
                        ?: if (type == "sard") listOf(0, 1, 2, 3, 4, 5) else plan.scheduleWeekdays
                    definitions += SmartPlanPhaseDraft(
                        planId = plan.id, phaseOrder = order, phaseType = type, title = row.optString("title", if (type == "sard") "مرحلة السرد" else "مرحلة الحفظ"),
                        startDate = start.toString(), endDate = maxOf(start, end).toString(), scheduleWeekdays = weekdays,
                        goalMode = mode, goalUnit = row.optString("goal_unit", when (mode) { "juz" -> "juz"; "quran_range" -> "range"; "open" -> "open"; else -> "pages" }),
                        targetUnits = units, targetPages = pages,
                        distributionMode = row.optString("distribution_mode", "flexible"), startMode = row.optString("start_mode", if (type == "sard") "last_sard" else "plan_start"),
                        rangeStartPage = row.optInt("range_start_page").takeIf { row.has("range_start_page") && !row.isNull("range_start_page") && it in 1..604 },
                        rangeEndPage = row.optInt("range_end_page").takeIf { row.has("range_end_page") && !row.isNull("range_end_page") && it in 1..604 },
                        rangeStartSurah = row.optInt("range_start_surah").takeIf { row.has("range_start_surah") && !row.isNull("range_start_surah") && it in 1..114 },
                        rangeStartAyah = row.optInt("range_start_ayah").takeIf { row.has("range_start_ayah") && !row.isNull("range_start_ayah") && it > 0 },
                        rangeEndSurah = row.optInt("range_end_surah").takeIf { row.has("range_end_surah") && !row.isNull("range_end_surah") && it in 1..114 },
                        rangeEndAyah = row.optInt("range_end_ayah").takeIf { row.has("range_end_ayah") && !row.isNull("range_end_ayah") && it > 0 },
                        allowSurplus = row.optBoolean("allow_surplus", true),
                        settings = row.optJSONObject("settings") ?: JSONObject().also { settings ->
                            if (type == "sard") settings.put("route_direction", if (plan.type == "hifz") SmartPlanPhaseEngine.ROUTE_FROM_NAS_TO_BAQARAH else SmartPlanPhaseEngine.ROUTE_FROM_BAQARAH_TO_NAS)
                        },
                    )
                }
                require(definitions.isNotEmpty()) { "القالب اليدوي لا يحتوي مراحل" }
            }
        }
        return definitions.sortedBy { it.phaseOrder }.map(::savePlanPhase)
    }

    fun setPlanStatus(planId: String, status: String) {
        require(status in setOf("draft", "active", "paused", "completed", "archived")) { "حالة الخطة غير صالحة" }
        patch(
            "smart_plans",
            "id=eq.$planId",
            JSONObject()
                .put("status", status)
                .put("updated_at", java.time.Instant.now().toString()),
            dedupe = "plan-status:$planId",
        )
    }

    fun saveSmartPlan(draft: SmartPlanDraft): String {
        require(draft.scopeType in setOf("student", "category", "halaqa")) { "نطاق الخطة غير صالح" }
        require(draft.type in setOf("hifz", "review", "sard", "tathbit")) { "نوع الخطة غير صالح" }
        require(draft.reviewTier in setOf("none", "near", "far", "both")) { "مسار المراجعة غير صالح" }
        require(draft.minimumEvaluation in setOf("excellent", "very_good", "good", "repeat")) { "أقل تقييم غير صالح" }
        // RC23: smart-plan milestone exams were removed from the plan lifecycle.
        require(draft.status in setOf("draft", "active", "paused", "completed", "archived")) { "حالة الخطة غير صالحة" }
        require(draft.halaqaId.isNotBlank()) { "اختر الحلقة" }
        when (draft.scopeType) {
            "student" -> require(!draft.studentId.isNullOrBlank()) { "اختر الطالب" }
            "category" -> require(!draft.categoryId.isNullOrBlank()) { "اختر الفئة" }
        }
        val start = runCatching { LocalDate.parse(draft.startDate) }.getOrElse { error("تاريخ البداية غير صالح") }
        val end = runCatching { LocalDate.parse(draft.endDate) }.getOrElse { error("تاريخ النهاية غير صالح") }
        require(end >= start) { "تاريخ النهاية يجب ألا يسبق البداية" }
        require(draft.targetPages > 0.0 && draft.targetPages <= 604.0) { "هدف الخطة يجب أن يكون بين 0 و604 صفحة" }
        val weekdays = draft.scheduleWeekdays.distinct().filter { it in 0..6 }
        require(weekdays.isNotEmpty()) { "اختر يوم دوام واحداً على الأقل" }
        require(draft.catchUpWeekday == null || draft.catchUpWeekday in 0..6) { "يوم الاستدراك غير صالح" }
        require(draft.maxDailyMultiplier in 1.0..3.0) { "أقصى زيادة يومية غير صالحة" }
        require(draft.delayAlertDays in 1..30) { "عدد أيام تنبيه التأخر غير صالح" }
        require(draft.nearRevisionPages in 0.0..30.0) { "المراجعة القريبة غير صالحة" }
        require(draft.farRevisionPages in 0.0..604.0) { "المراجعة البعيدة غير صالحة" }
        require(draft.rangeStartPage == null || draft.rangeStartPage in 1..604)
        require(draft.rangeEndPage == null || draft.rangeEndPage in 1..604)

        // RC15: scope target normalization mirrors smart_plans_scope_target_check exactly.
        val scopedStudentId = draft.studentId?.takeIf { draft.scopeType == "student" && it.isNotBlank() }
        val scopedCategoryId = draft.categoryId?.takeIf { draft.scopeType == "category" && it.isNotBlank() }
        val effectiveType = if (draft.scopeType == "student") TrackActivityPolicy.planTypeFor(studentTrackOf(scopedStudentId), draft.type) else draft.type
        // RC27.6: a start with an undersized range (e.g. a stale one-line end) gets its end computed from the target.
        @Suppress("NAME_SHADOWING")
        val draft = withAutoFilledRange(draft, effectiveType)
        val now = java.time.Instant.now().toString()
        val planId = draft.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val existingRaw = draft.id?.takeIf { it.isNotBlank() }?.let { id ->
            val owner = queueOwnerId()
            val saved = cache.get(owner, CACHE_PLANS)
            if (saved == null) plans()
            val rows = cache.get(owner, CACHE_PLANS)?.let(::JSONArray)
                ?: error("تعذر التحقق من إعدادات الخطة")
            (0 until rows.length()).firstNotNullOfOrNull { index ->
                rows.optJSONObject(index)?.takeIf { it.optString("id") == id }
            } ?: error("الخطة غير موجودة في النسخة المحفوظة")
        }
        val settings = (existingRaw?.optJSONObject("settings")?.let { JSONObject(it.toString()) } ?: JSONObject())
            .put("minimum_daily_mode", draft.minimumDailyMode.ifBlank { "dynamic" })
            .put("minimum_daily_pages", draft.minimumDailyPages.coerceAtLeast(0.0))
            .put("intensive_weekdays", JSONArray(draft.intensiveWeekdays.distinct().filter { it in 0..6 }))
            .put("memorization_line_keys", JSONArray(draft.memorizationLineKeys.filter { it.isNotBlank() }))
            .put("enabled_activities", JSONArray(SmartPlanActivityRules.enabledActivities(effectiveType, draft.enabledActivities)))
            .put("sard_target_pages", draft.sardTargetPages.coerceIn(0.0, 604.0))
        listOf("intensive_week_from", "intensive_week_to", "route_direction", "sard_route_direction").forEach { settings.remove(it) }
        draft.intensiveWeekFrom?.takeIf { it.isNotBlank() }?.let { settings.put("intensive_week_from", it) }
        draft.intensiveWeekTo?.takeIf { it.isNotBlank() }?.let { settings.put("intensive_week_to", it) }
        draft.routeDirection?.takeIf { it.isNotBlank() }?.let { settings.put("route_direction", it) }
        draft.sardRouteDirection?.takeIf { it.isNotBlank() }?.let { settings.put("sard_route_direction", it) }

        val obj = JSONObject()
            .put("id", planId)
            .put("scope_type", draft.scopeType)
            .put("halaqa_id", draft.halaqaId)
            .put("student_id", scopedStudentId ?: JSONObject.NULL)
            .put("category_id", scopedCategoryId ?: JSONObject.NULL)
            .put("parent_plan_id", draft.parentPlanId?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("plan_type", effectiveType)
            .put("review_tier", if (effectiveType == "review") draft.reviewTier else "none")
            .put("title", draft.title.trim().ifBlank { "${draft.type.uppercase()} ${draft.startDate}" })
            .put("goal_unit", "pages")
            .put("target_units", draft.targetPages)
            .put("target_pages", draft.targetPages)
            .put("start_date", draft.startDate)
            .put("end_date", draft.endDate)
            .put("schedule_weekdays", JSONArray(weekdays))
            .put("catch_up_weekday", draft.catchUpWeekday ?: JSONObject.NULL)
            .put("max_daily_multiplier", draft.maxDailyMultiplier)
            .put("auto_extend", false)
            .put("quality_gate_enabled", draft.qualityGateEnabled)
            .put("minimum_evaluation", draft.minimumEvaluation)
            .put("range_start_page", PlanRangeRebaseRules.normalizePages(draft.rangeStartPage, draft.rangeEndPage).first ?: JSONObject.NULL)
            .put("range_end_page", PlanRangeRebaseRules.normalizePages(draft.rangeStartPage, draft.rangeEndPage).second ?: JSONObject.NULL)
            .put("range_start_surah", draft.rangeStartSurah ?: JSONObject.NULL)
            .put("range_start_ayah", draft.rangeStartAyah ?: JSONObject.NULL)
            .put("range_end_surah", draft.rangeEndSurah ?: JSONObject.NULL)
            .put("range_end_ayah", draft.rangeEndAyah ?: JSONObject.NULL)
            .put("near_revision_pages", draft.nearRevisionPages)
            .put("far_revision_pages", draft.farRevisionPages)
            .put("milestone_mode", "none")
            .put("milestone_requires_approval", false)
            .put("delay_alert_days", draft.delayAlertDays)
            .put("home_prep_push", draft.homePrepPush)
            .put("status", draft.status)
            .put("note", draft.note.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("settings", settings)
            .put("updated_at", now)

        // RC11.2 single-source rule: after phase adoption, smart_plans is a compatibility
        // container. Legacy editor changes must not overwrite phase-owned dates/goal/range.
        if (!draft.id.isNullOrBlank()) {
            val phaseRows = planPhases(planId).filter { it.status != "archived" }
            if (phaseRows.isNotEmpty()) {
                val existingPlan = plans().firstOrNull { it.id == planId } ?: error("الخطة غير موجودة")
                require(draft.halaqaId == existingPlan.halaqaId && draft.scopeType == existingPlan.scopeType &&
                    scopedStudentId == existingPlan.studentId?.takeIf { it.isNotBlank() } &&
                    scopedCategoryId == existingPlan.categoryId?.takeIf { it.isNotBlank() }) {
                    "لا يمكن تغيير نطاق خطة تحتوي مراحل؛ أنشئ خطة جديدة أو عدّل المراحل"
                }
                val hifz = phaseRows.firstOrNull { it.phaseType == "hifz" }
                obj.put("plan_type", existingPlan.type)
                    .put("start_date", phaseRows.minOf { it.startDate })
                    .put("end_date", phaseRows.maxOf { it.endDate })
                hifz?.let { phase ->
                    val target = phase.targetPages ?: if (phase.goalMode == "juz") phase.targetUnits?.times(20.0) else null
                    target?.let { obj.put("target_units", it).put("target_pages", it) }
                    obj.put("schedule_weekdays", JSONArray(phase.scheduleWeekdays))
                        .put("range_start_page", PlanRangeRebaseRules.normalizePages(phase.rangeStartPage, phase.rangeEndPage).first ?: JSONObject.NULL)
                        .put("range_end_page", PlanRangeRebaseRules.normalizePages(phase.rangeStartPage, phase.rangeEndPage).second ?: JSONObject.NULL)
                        .put("range_start_surah", phase.rangeStartSurah ?: JSONObject.NULL)
                        .put("range_start_ayah", phase.rangeStartAyah ?: JSONObject.NULL)
                        .put("range_end_surah", phase.rangeEndSurah ?: JSONObject.NULL)
                        .put("range_end_ayah", phase.rangeEndAyah ?: JSONObject.NULL)
                }
            }
        }
        if (existingRaw == null ||
            existingRaw.optString("start_date") != obj.optString("start_date") ||
            existingRaw.optString("end_date") != obj.optString("end_date")
        ) settings.put("plan_calendar_mode", "fixed_duration")
        store.load()?.userId?.let { obj.put("created_by", it) }

        if (draft.id.isNullOrBlank()) {
            write("smart_plans", obj, onConflict = "id", dedupe = "smart-plan:$planId")
        } else {
            obj.remove("created_by")
            obj.remove("id")
            patch("smart_plans", "id=eq.$planId", obj, dedupe = "smart-plan-update:$planId")
        }
        return planId
    }

    fun guardianDashboard(studentId: String, from: String, to: String): JSONObject {
        require(studentId.isNotBlank()) { "معرّف الطالب غير صالح" }
        require(guardianOwnsCachedChild(studentId)) { "هذا الطالب غير مرتبط بحساب ولي الأمر" }
        val start = runCatching { LocalDate.parse(from) }.getOrElse { error("تاريخ البداية غير صالح") }
        val end = runCatching { LocalDate.parse(to) }.getOrElse { error("تاريخ النهاية غير صالح") }
        require(end >= start) { "الفترة غير صالحة" }
        val owner = currentUserId()
        val key = "$CACHE_GUARDIAN_DASHBOARD_PREFIX$studentId:$from:$to"
        val cached = owner?.let { cache.get(it, key, maxAge = null) }?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (!online()) return cached ?: JSONObject()
        val result = runCatching {
            val raw = withAuthRetry {
                api.rpc(
                    "guardian_student_dashboard_range",
                    JSONObject()
                        .put("p_student_id", studentId)
                        .put("p_from", start.toString())
                        .put("p_to", end.toString()),
                )
            }
            JSONObject(raw)
        }.getOrElse { error ->
            requireFreshGuardianFallback(owner, studentId, error)
            cached ?: JSONObject()
        }
        if (result.length() > 0) owner?.let { cache.put(it, key, result.toString()) }
        return result
    }

    /** Guardian membership lists and overviews are cached by child and activity, not pooled across memberships. */
    fun guardianActivities(studentId: String): JSONArray {
        require(guardianOwnsCachedChild(studentId)) { "الطالب غير مرتبط بهذا الحساب" }
        val owner = currentUserId() ?: return JSONArray()
        val key = "guardian:activities:$studentId"
        if (!online()) return cache.get(owner,key,null)?.let { JSONArray(it) } ?: JSONArray()
        val result = withAuthRetry { api.rpc("rc_guardian_activities_v12", JSONObject().put("p_student_id",studentId)) }
        val rows = JSONArray(result)
        cache.put(owner,key,rows.toString())
        return rows
    }

    /** Single learner and activity, minimal projection, never teacher_note or all-student roster.
     * Offline authorization lease is deliberately short; online failures never silently fall back.
     */
    data class MushafHistory(val rows: JSONArray, val expiresAt: Long, val cached: Boolean)
    fun studentMushafHistory(studentId: String, halaqaId: String, days: Int, entryId: String? = null): MushafHistory {
        require(java.util.UUID.fromString(studentId).toString().equals(studentId, true))
        require(java.util.UUID.fromString(halaqaId).toString().equals(halaqaId, true))
        require(days in setOf(0, 7, 30))
        val owner = currentUserId() ?: error("يرجى تسجيل الدخول")
        val prefix = "mushaf:followup:$studentId:"
        val today = LocalDate.now(java.time.ZoneId.of("Asia/Gaza"))
        val target = entryId?.takeIf { days == 0 }?.let { UUID.fromString(it).toString() }
        val key = "$prefix$halaqaId:$days:$today" + (target?.let { ":$it" } ?: "")
        try {
            val profile = cachedProfile() ?: error("تعذر التحقق من الحساب")
            require(profile.active && !profile.frozen && profile.approvalStatus == "approved") { "الحساب غير مصرح له" }
            require(profile.role in setOf(UserRole.GUARDIAN, UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)) { "لا توجد صلاحية متابعة المصحف" }
            if (!online()) {
                if (profile.role == UserRole.GUARDIAN) require(guardianOwnsCachedChild(studentId)) { "الطالب غير مرتبط بهذا الحساب" }
                val entry = cache.entry(owner, key) ?: error("اتصل بالإنترنت للتحقق من صلاحية عرض مصحف الطالب")
                val now = System.currentTimeMillis()
                require(entry.savedAt <= now && now - entry.savedAt < 900_000L) { "انتهت صلاحية العرض المحفوظ؛ اتصل بالإنترنت" }
                check(currentUserId() == owner)
                return MushafHistory(JSONArray(entry.jsonValue), entry.savedAt + 900_000L, true)
            }
            if (profile.role == UserRole.GUARDIAN) {
                require(guardianChildren(forceRefresh = true, requireFresh = true).any { it.id == studentId }) { "الطالب غير مرتبط بهذا الحساب" }
            }
            check(currentUserId() == owner)
            val range = if (days == 0) "&sessions.session_date=lte.$today" + (target?.let { "&id=eq.$it" } ?: "")
                else "&sessions.session_date=gte.${today.minusDays(days.toLong()-1)}&sessions.session_date=lte.$today"
            val limit = if (days == 0) 1 else 100
            val rows = PerfLog.time("mushafFollowup (fetch)") {
                withAuthRetry {
                    api.select("recitation_entries",
                        "select=id,student_id,activity_type,start_page,end_page,mistakes,prompts,created_at,mushaf_marks:selection_data->mushaf_marks_v1,sessions!inner(session_date,halaqa_id,status)" +
                            "&student_id=eq.$studentId&sessions.halaqa_id=eq.$halaqaId&sessions.status=in.(open,closed)&pages_count=gt.0" +
                            "&activity_type=neq.tilawah$range&order=sessions(session_date).desc,created_at.desc,id.desc&limit=$limit")
                }
            }
            check(currentUserId() == owner)
            require((0 until rows.length()).all { rows.getJSONObject(it).optString("student_id") == studentId &&
                (target == null || rows.getJSONObject(it).optString("id") == target) &&
                rows.getJSONObject(it).optJSONObject("sessions")?.optString("halaqa_id") == halaqaId }) { "نطاق المتابعة غير مطابق" }
            if (rows.length() == 0) cache.invalidate(owner, prefix)
            cache.putBoundedReport(owner, prefix, key, rows.toString(), maxEntries = 10)
            return MushafHistory(rows, System.currentTimeMillis() + 900_000L, false)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            if (currentUserId() == owner) cache.invalidate(owner, prefix)
            throw e
        }
    }

    fun cachedGuardianActivityOverview(studentId: String, halaqaId: String): JSONObject? {
        val owner = currentUserId() ?: return null
        if (!guardianOwnsCachedChild(studentId)) return null
        return cache.get(owner, "${CACHE_GUARDIAN_OVERVIEW_PREFIX}$studentId:$halaqaId", null)?.let { JSONObject(it) }
    }

    private fun missingProjection(e: SupabaseException): Boolean = e.sqlState in setOf("PGRST202", "42883")

    fun linkedStaffDisplay(halaqaIds: Collection<String>): JSONArray {
        val owner = currentUserId() ?: return JSONArray()
        val result = JSONArray()
        halaqaIds.distinct().sorted().chunked(80).forEach { ids ->
            val key = "linked-staff-v2:" + ids.joinToString(",")
            val rows = if (!online()) cache.get(owner,key,null)?.let { JSONArray(it) } ?: JSONArray()
            else try {
                JSONArray(withAuthRetry { api.rpc("rc_linked_staff_display_v2", JSONObject().put("p_halaqa_ids",JSONArray(ids))) })
                    .also { cache.put(owner,key,it.toString()) }
            } catch (e: SupabaseException) {
                if (missingProjection(e)) JSONArray() else throw e
            }
            for (i in 0 until rows.length()) rows.optJSONObject(i)?.let { row ->
                if (row.optString("halaqa_id") in ids) result.put(row)
            }
        }
        return result
    }

    /** One batch per roster; account-scoped known-empty results are distinct from missing data. */
    fun previousTilawahBatch(sessionId: String, studentIds: Collection<String>, forceRefresh: Boolean = false): Map<String, JSONObject> {
        val owner = currentUserId() ?: return emptyMap()
        val connected = online()
        val result = mutableMapOf<String, JSONObject>()
        val pending = mutableListOf<String>()
        studentIds.distinct().sorted().forEach { id ->
            val key = "tilawah-history-v2:$sessionId:$id:"
            val stored = if (forceRefresh && connected) null else cache.get(owner,key,if (connected) Duration.ofMinutes(5) else null)
            if (stored == null) pending += id else result[id] = JSONObject(stored)
        }
        if (!connected) return result
        pending.chunked(80).forEach { batch ->
            val rows = try {
                JSONArray(withAuthRetry { api.rpc("rc_tilawah_previous_v2", JSONObject()
                    .put("p_session_id",sessionId).put("p_student_ids",JSONArray(batch))) })
            } catch (e: SupabaseException) {
                if (missingProjection(e)) return result else throw e
            }
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optString("student_id")
                if (id in batch) {
                    result[id] = row
                    cache.put(owner,"tilawah-history-v2:$sessionId:$id:",row.toString())
                }
            }
        }
        return result
    }

    fun guardianActivityOverview(studentId: String, halaqaId: String): JSONObject? {
        require(guardianOwnsCachedChild(studentId)) { "الطالب غير مرتبط بهذا الحساب" }
        if (!online()) return cachedGuardianActivityOverview(studentId,halaqaId)
        val owner = currentUserId() ?: return null
        val args = JSONObject().put("p_student_id",studentId).put("p_halaqa_id",halaqaId)
        val result = try {
            JSONObject(withAuthRetry { api.rpc("rc_guardian_activity_overview_v14",args) })
        } catch (missing: SupabaseException) {
            if (!missingProjection(missing)) throw missing
            try {
                JSONObject(withAuthRetry { api.rpc("rc_guardian_activity_overview_v13",args) })
            } catch (e: SupabaseException) {
                if (!missingProjection(e)) throw e
                JSONObject(withAuthRetry { api.rpc("rc_guardian_activity_overview_v12",args) })
            }
        }
        require(result.optJSONObject("student")?.optString("id") == studentId && result.optJSONObject("student")?.optString("halaqa_id") == halaqaId) { "نطاق البيانات غير مطابق" }
        localizeGuardianOverview(studentId,result)
        cache.put(owner, "${CACHE_GUARDIAN_OVERVIEW_PREFIX}$studentId:$halaqaId", result.toString())
        return result
    }

    /** RC17: cache-only read, instant (no network). Null when nothing was cached yet. */
    fun cachedGuardianChildOverview(studentId: String): JSONObject? {
        val owner = currentUserId() ?: return null
        if (!guardianOwnsCachedChild(studentId)) return null
        return cache.get(owner, CACHE_GUARDIAN_OVERVIEW_PREFIX + studentId, maxAge = null)
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
    }

    /** RC17: one RPC for the guardian home; stale cache is returned when offline or on failure. */
    fun guardianChildOverview(studentId: String): JSONObject? {
        require(studentId.isNotBlank()) { "معرّف الطالب غير صالح" }
        require(guardianOwnsCachedChild(studentId)) { "هذا الطالب غير مرتبط بحساب ولي الأمر" }
        val cached = cachedGuardianChildOverview(studentId)
        if (!online()) return cached?.also { localizeGuardianOverview(studentId, it) }
        val owner = currentUserId() ?: return null
        val fresh = runCatching {
            JSONObject(withAuthRetry { api.rpc("guardian_child_overview", JSONObject().put("p_student_id", studentId)) })
        }.getOrElse { error ->
            requireFreshGuardianFallback(owner, studentId, error)
            return cached?.also { localizeGuardianOverview(studentId, it) }
        }
        if (fresh.length() > 0) {
            localizeGuardianOverview(studentId, fresh)
            // RLS restricts grades to the linked child; never include private teacher notes.
            val education = runCatching {
                withAuthRetry { api.select("educational_assessments",
                    "select=session_id,student_id,metric,score,sessions!inner(session_date,title,halaqa_id,halaqas(name))&student_id=eq.$studentId&sessions.session_date=gte.${LocalDate.now().minusDays(62)}&order=updated_at.desc&limit=300") }
            }.getOrNull()
            if (education != null) fresh.put("educational_assessments", education)
            cache.put(owner, CACHE_GUARDIAN_OVERVIEW_PREFIX + studentId, fresh.toString())
            return fresh
        }
        return null
    }

    /**
     * RC38: the guardian's month figures are computed ON THE DEVICE from the child's own recitations, with the same rules the
     * teacher screens use (Hifz and Sard as one first-ayah..last-ayah stretch, repeats counted once; empty placeholder rows
     * ignored in the quality average). The server's totals simply add up pages, so they are overwritten here. Anything the
     * device cannot read (or when nothing was fetched yet) leaves the server's figures untouched.
     */
    /** RC44: the guardian sees the SAME plan figures as the teacher: month facts first, then the plan engine's phase numbers on top. */
    private fun localizeGuardianOverview(studentId: String, json: JSONObject) {
        localizeGuardianMonth(studentId, json)
        val halaqaType = json.optJSONObject("student")?.optString("halaqa_type")
        if (SmartPlanEligibility.isHalaqaType(halaqaType)) {
            unifyGuardianWithPlan(studentId, json)
            attachGuardianWard(studentId, json)
        }
        attachGuardianPhoto(studentId, json)
    }

    /**
     * RC82: the child's photo for the guardian home. Downloaded once (small RPC that checks the guardian-student link),
     * kept on the device, and read again from the server only once per refresh cycle (see RefreshGate).
     */
    private fun attachGuardianPhoto(studentId: String, json: JSONObject) {
        val owner = currentUserId() ?: return
        val key = "guardian-photo:$studentId"
        var photo = cache.get(owner, key, maxAge = null)
        if ((photo == null || RefreshGate.due(key)) && online()) {
            val raw = runCatching { withAuthRetry { api.rpc("guardian_child_photo", JSONObject().put("p_student_id", studentId)) } }.getOrNull()
            if (raw != null) {
                val value = runCatching { org.json.JSONTokener(raw.trim()).nextValue() }.getOrNull()
                photo = (value as? String)?.takeIf { it.startsWith("data:image/") } ?: "-"
                cache.put(owner, key, photo)
                RefreshGate.mark(key)
            }
        }
        if (photo != null && photo.startsWith("data:image/")) json.optJSONObject("student")?.put("photo_path", photo)
    }

    /** RC52: today's ward (from the same plan snapshot the teacher sees) for the guardian home "today" card. */
    private fun attachGuardianWard(studentId: String, json: JSONObject) {
        runCatching {
            val snaps = planSnapshots(forceRefresh = false).filter { it.student.id == studentId }
            val snap = snaps.firstOrNull { it.plan.type == "hifz" } ?: snaps.firstOrNull() ?: return@runCatching
            val a = snap.progress.assignment
            if (a.pages <= 0.0 && a.lineKeys.isEmpty()) { json.put("ward", JSONObject().put("text", JSONObject.NULL)); return@runCatching }
            val kind = when (a.kind) { "hifz" -> "حفظ"; "review" -> "مراجعة"; "sard" -> "سرد"; "tathbit" -> "تثبيت"; else -> "مقرر" }
            val exact = a.exactRange ?: a.lineKeys.takeIf { it.isNotEmpty() }?.let { runCatching { QuranCore.engine().endpointsForLineKeys(it) }.getOrNull() }
            val range = exact?.let { (x, y) ->
                com.mohammedsamir.halaqati.quran.RecitationParityRules.quranRangeLabel(x.surah, x.ayah, y.surah, y.ayah, a.startPage, a.endPage)
            }
            val text = range?.let { "$kind: $it" }
            json.put("ward", JSONObject().put("text", text ?: JSONObject.NULL).put("pages", a.pages))
        }
    }

    /**
     * Target and done of the CURRENT phase (hifz or sard) come from the plan engine (the same numbers as the plans page:
     * quality-gated, inside the phase dates); the other phase keeps the month facts. Nothing is replaced when no snapshot exists.
     */
    private fun unifyGuardianWithPlan(studentId: String, json: JSONObject) {
        runCatching {
            val snap = planSnapshots(forceRefresh = false)
                .firstOrNull { it.student.id == studentId && (it.plan.type == "hifz" || it.plan.type == "sard") && it.phaseProgress != null }
                ?: return@runCatching
            val pp = snap.phaseProgress ?: return@runCatching
            val target = pp.targetPages ?: return@runCatching
            val key = snap.phase?.phaseType?.takeIf { it == "hifz" || it == "sard" } ?: return@runCatching
            val plan = json.optJSONObject("plan") ?: return@runCatching
            val month = json.optJSONObject("month") ?: JSONObject().also { json.put("month", it) }
            if (key == "hifz") plan.put("target_pages", target) else plan.put("sard_target_pages", target)
            month.put(key, pp.completedPages)
            val acts = plan.optJSONArray("activities")
            if (acts != null) {
                for (i in 0 until acts.length()) {
                    val a = acts.optJSONObject(i) ?: continue
                    if (a.optString("key") == key) { a.put("target_pages", target); a.put("done_pages", pp.completedPages) }
                }
            }
        }
    }

    private fun localizeGuardianMonth(studentId: String, json: JSONObject) {
        runCatching {
            val monthStart = LocalDate.now().withDayOfMonth(1).toString()
            val student = json.optJSONObject("student") ?: return@runCatching
            val halaqaId = student.optString("halaqa_id").takeUnless { it.isBlank() || it == "null" }
                ?: guardianChildren().firstOrNull { it.id == studentId }?.halaqaId
                ?: return@runCatching
            val activityFilter = if (SmartPlanEligibility.isHalaqaType(student.optString("halaqa_type"))) ""
                else "&activity_type=in.(tilawah,test)"
            val rows = table(
                "recitation_entries",
                "select=activity_type,start_surah,start_ayah,end_surah,end_ayah,pages_count,evaluation,safety_percentage,mistakes,prompts," +
                    "sessions!inner(session_date,status,halaqa_id)&student_id=eq.$studentId&sessions.halaqa_id=eq.$halaqaId" +
                    "&sessions.session_date=gte.$monthStart&sessions.status=neq.cancelled$activityFilter&limit=3000",
            )
            val list = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
            if (list.isEmpty()) return@runCatching
            val month = json.optJSONObject("month") ?: JSONObject().also { json.put("month", it) }
            val track = json.optJSONObject("student")?.optString("track").orEmpty()
            fun entriesOf(type: String) = list.filter { it.optString("activity_type") == type }.map(::hifzSpanEntryOf)
            if (track != "tathbit") {
                if (list.any { it.optString("activity_type") == "new_hifz" }) month.put("hifz", com.mohammedsamir.halaqati.plans.HifzSpanRules.pages(entriesOf("new_hifz")))
                if (list.any { it.optString("activity_type") == "sard" }) month.put("sard", com.mohammedsamir.halaqati.plans.HifzSpanRules.pages(entriesOf("sard")))
            }
            val safeties = list.filter { it.has("safety_percentage") && !it.isNull("safety_percentage") }.filterNot {
                com.mohammedsamir.halaqati.plans.RecitationQualityRules.isPlaceholder(it.optString("evaluation"), it.optDouble("safety_percentage"), it.optDouble("pages_count", 0.0))
            }.map { it.optDouble("safety_percentage") }
            if (safeties.isNotEmpty()) month.put("quality", Math.round(safeties.average() * 10.0) / 10.0)
            // RC52: latest recitation day (today when he recited today): mistakes, prompts and quality of that same day.
            runCatching {
                val real = list.filterNot {
                    com.mohammedsamir.halaqati.plans.RecitationQualityRules.isPlaceholder(it.optString("evaluation"), it.optDouble("safety_percentage"), it.optDouble("pages_count", 0.0))
                }.filter { it.optString("activity_type") != "test" }
                val byDay = real.groupBy { it.optJSONObject("sessions")?.optString("session_date").orEmpty() }.filterKeys { it.isNotBlank() }
                val day = byDay.keys.maxOrNull()
                if (day != null) {
                    val rows = byDay.getValue(day)
                    val q = rows.filter { it.has("safety_percentage") && !it.isNull("safety_percentage") }.map { it.optDouble("safety_percentage") }
                    json.put("last_day", JSONObject()
                        .put("date", day)
                        .put("is_today", day == LocalDate.now().toString())
                        .put("mistakes", rows.sumOf { it.optInt("mistakes", 0) })
                        .put("prompts", rows.sumOf { it.optInt("prompts", 0) })
                        .put("quality", if (q.isEmpty()) JSONObject.NULL else Math.round(q.average() * 10.0) / 10.0))
                }
            }
            json.optJSONObject("plan")?.optJSONArray("activities")?.let { acts ->
                for (i in 0 until acts.length()) {
                    val a = acts.optJSONObject(i) ?: continue
                    when (a.optString("key")) {
                        "hifz" -> if (month.has("hifz")) a.put("done_pages", month.optDouble("hifz"))
                        "sard" -> if (month.has("sard")) a.put("done_pages", month.optDouble("sard"))
                    }
                }
            }
        }
    }

    fun guardianCompetition(
        studentId: String,
        track: String,
        scope: String,
        from: String,
        to: String,
    ): JSONArray {
        require(studentId.isNotBlank()) { "معرّف الطالب غير صالح" }
        require(guardianOwnsCachedChild(studentId)) { "هذا الطالب غير مرتبط بحساب ولي الأمر" }
        require(track in setOf("hifz", "review", "sard", "tathbit")) { "نوع الترتيب غير صالح" }
        require(scope in setOf("center", "category", "halaqa")) { "نطاق الترتيب غير صالح" }
        val start = runCatching { LocalDate.parse(from) }.getOrElse { error("تاريخ البداية غير صالح") }
        val end = runCatching { LocalDate.parse(to) }.getOrElse { error("تاريخ النهاية غير صالح") }
        require(end >= start) { "الفترة غير صالحة" }
        val owner = currentUserId()
        val key = "$CACHE_GUARDIAN_COMPETITION_PREFIX$studentId:$track:$scope:$from:$to"
        val cached = owner?.let { cache.get(it, key, maxAge = null) }?.let { runCatching { JSONArray(it) }.getOrNull() }
            ?.let { ownGuardianCompetitionRows(studentId, it) }
        if (!online()) return cached ?: JSONArray()
        val result = runCatching {
            val raw = withAuthRetry {
                api.rpc(
                    "guardian_competition_board_range",
                    JSONObject()
                        .put("p_student_id", studentId)
                        .put("p_track", track)
                        .put("p_scope", scope)
                        .put("p_from", start.toString())
                        .put("p_to", end.toString()),
                )
            }
            ownGuardianCompetitionRows(studentId, JSONArray(raw))
        }.getOrElse { error ->
            requireFreshGuardianFallback(owner, studentId, error)
            cached ?: JSONArray()
        }
        owner?.let { cache.put(it, key, result.toString()) }
        return result
    }

    /** RC18: immutable month archive visible only through server-side student access checks. */
    /**
     * RC27: once a day, mark very old unread notifications read and delete old read ones (own only).
     * Needs migration RC27; before it is applied the RPC fails quietly and nothing is marked as done.
     */
    fun cleanupNotificationsIfDue(): Boolean {
        val owner = currentUserId() ?: return false
        if (!online()) return false
        if (cache.get(owner, "rc27:notification-cleanup", Duration.ofHours(24)) != null) return false
        val ok = runCatching {
            withAuthRetry { api.rpc("rc27_cleanup_notifications", JSONObject().put("p_days", 30).put("p_all", false)) }
        }.isSuccess
        if (ok) cache.put(owner, "rc27:notification-cleanup", "{}")
        return ok
    }

    data class BackupSummary(val tables: Int, val rows: Int, val failed: List<String>, val skipped: List<String>)

    /**
     * RC27: full read-only export of the important tables into a zip (one JSON per table + MANIFEST.json).
     * Requires being online. What is exported is exactly what the signed-in account may read (admin: everything).
     */
    fun exportBackup(out: java.io.OutputStream, onProgress: (String) -> Unit = {}): BackupSummary {
        check(online()) { "النسخة الاحتياطية تحتاج اتصالًا بالإنترنت" }
        val zip = java.util.zip.ZipOutputStream(out.buffered())
        val manifest = JSONObject().put("created_at", java.time.Instant.now().toString()).put("app_version", com.mohammedsamir.halaqati.BuildConfig.VERSION_NAME)
        val tablesJson = JSONObject()
        val failed = ArrayList<String>()
        val skipped = ArrayList<String>()
        var totalRows = 0
        var done = 0
        for (table in BackupRules.TABLES) {
            onProgress("$table (${done + 1}/${BackupRules.TABLES.size})")
            val rows = JSONArray()
            var offset = 0
            var ok = true
            while (true) {
                val page = try {
                    withAuthRetry { api.select(table, BackupRules.pageQuery(table, offset)) }
                } catch (e: SupabaseException) {
                    // A table missing on an older schema is skipped; anything else is a real failure.
                    if (e.status == 404 || e.sqlState == "42P01") skipped += table else failed += "$table: ${e.message}"
                    ok = false
                    break
                } catch (e: Exception) {
                    failed += "$table: ${e.message}"
                    ok = false
                    break
                }
                for (i in 0 until page.length()) rows.put(page.get(i))
                if (BackupRules.isLastPage(page.length())) break
                offset += BackupRules.PAGE
            }
            done++
            if (!ok) continue
            zip.putNextEntry(java.util.zip.ZipEntry("$table.json"))
            zip.write(rows.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            tablesJson.put(table, rows.length())
            totalRows += rows.length()
        }
        manifest.put("tables", tablesJson).put("failed", JSONArray(failed)).put("skipped", JSONArray(skipped))
        zip.putNextEntry(java.util.zip.ZipEntry("MANIFEST.json"))
        zip.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        zip.finish()
        zip.flush()
        return BackupSummary(tablesJson.length(), totalRows, failed, skipped)
    }

    data class PlanMonthHistoryResult(
        val rows: JSONArray?,
        val fresh: Boolean,
        val verifiedAt: String? = null,
        val notice: String? = null,
    )

    fun studentPlanMonthHistoryResult(studentId: String): PlanMonthHistoryResult {
        require(studentId.isNotBlank()) { "معرّف الطالب غير صالح" }
        val owner = currentUserId() ?: return PlanMonthHistoryResult(null, false, notice = "يلزم تسجيل الدخول لعرض الأرشيف")
        val guardian = cachedProfile()?.role == UserRole.GUARDIAN
        if (guardian && !guardianOwnsCachedChild(studentId)) return PlanMonthHistoryResult(null, false, notice = "الطالب غير مرتبط بهذا الحساب")
        val key = "guardian:plan-history:$studentId"
        val cached = cache.get(owner, key, null)?.let { runCatching { JSONArray(it) }.getOrNull() }
        val verifiedAt = cache.get(owner, "$key:verified-at", null)
        fun unavailable(notice: String, allowCache: Boolean): PlanMonthHistoryResult {
            val rows = cached.takeIf { allowCache && currentUserId() == owner }
            return PlanMonthHistoryResult(rows, false, verifiedAt.takeIf { rows != null }, notice)
        }
        if (!online()) return unavailable(
            if (cached == null) "الأرشيف غير متاح دون اتصال" else "عرض نسخة محفوظة محليًا؛ لم يتم التحقق من الخادم",
            true,
        )
        return try {
            val rows = JSONArray(withAuthRetry { api.rpc("student_plan_month_history", JSONObject().put("p_student_id", studentId)) })
            if (currentUserId() != owner) return PlanMonthHistoryResult(null, false, notice = "تغيّر الحساب النشط")
            val now = ZonedDateTime.now(ZoneId.of("Asia/Gaza")).toString()
            cache.put(owner, key, rows.toString())
            cache.put(owner, "$key:verified-at", now)
            PlanMonthHistoryResult(rows, true, now)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val temporary = when (e) {
                is SupabaseException -> e.status in 500..599 || e.status == 408 || e.status == 429
                is IOException -> true
                else -> false
            }
            val safeFallback = if (guardian && temporary) {
                try {
                    requireFreshGuardianFallback(owner, studentId, e)
                    true
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (_: Exception) { false }
            } else temporary
            unavailable(
                if (safeFallback && cached != null) "تعذرت المزامنة؛ تُعرض آخر نسخة محفوظة محليًا" else "تعذر التحقق من أرشيف الخطط. أعد المحاولة.",
                safeFallback,
            )
        }
    }

    // Preserve the existing caller contract; screens that display sync state use the typed result.
    fun studentPlanMonthHistory(studentId: String): JSONArray =
        studentPlanMonthHistoryResult(studentId).rows ?: JSONArray()

    /** RC18 evidence-backed badges. The RPC recomputes current eligibility idempotently. */
    fun studentAchievementBadges(studentId: String, month: LocalDate = LocalDate.now().withDayOfMonth(1)): JSONArray {
        require(studentId.isNotBlank()) { "معرّف الطالب غير صالح" }
        val owner = currentUserId() ?: return JSONArray()
        val guardian = cachedProfile()?.role == UserRole.GUARDIAN
        if (guardian) require(guardianOwnsCachedChild(studentId)) { "الطالب غير مرتبط بهذا الحساب" }
        val key = "guardian:badges:$studentId:${month.withDayOfMonth(1)}"
        val cached = cache.get(owner, key, null)?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (!online()) return cached ?: JSONArray()
        return runCatching {
            JSONArray(withAuthRetry {
                api.rpc(
                    "rc182_refresh_student_badges_exact",
                    JSONObject().put("p_student_id", studentId).put("p_month", month.withDayOfMonth(1).toString()),
                )
            })
        }.onSuccess { cache.put(owner, key, it.toString()) }
            .getOrElse { error ->
                if (guardian) requireFreshGuardianFallback(owner, studentId, error)
                else if (error is kotlinx.coroutines.CancellationException) throw error
                cached ?: JSONArray()
            }
    }

    /** RC19: verified monthly create/repair. Hifz stays individualized; Sard is fixed at 25 pages. */
    fun rollMonthlySmartPlans(month: LocalDate = LocalDate.now().withDayOfMonth(1)): JSONObject {
        require(online()) { "يلزم اتصال بالإنترنت لبدء دورة شهر جديدة" }
        val result = JSONObject(withAuthRetry {
            api.rpc("rc19_start_month", JSONObject().put("p_month_start", month.withDayOfMonth(1).toString()))
        })
        currentUserId()?.let { owner ->
            cache.invalidate(owner, CACHE_PLANS)
            cache.invalidate(owner, CACHE_PLAN_PHASES)
            cache.invalidate(owner, CACHE_PLAN_PHASE_STATES)
            // A rollover changes the plan definitions, not previously recorded Quran evidence.
            // Coverage is checked again against the new plan window.
            cache.invalidate(owner, CACHE_PLAN_EVIDENCE_REPAIRED)
            cache.invalidate(owner, "guardian:plan-history:")
            cache.invalidate(owner, "guardian:badges:")
            cache.invalidate(owner, CACHE_GUARDIAN_OVERVIEW_PREFIX)
            cache.invalidate(owner, CACHE_GUARDIAN_DASHBOARD_PREFIX)
            cache.invalidate(owner, CACHE_REPORT_SUMMARY_PREFIX)
        }
        invalidatePlanSnapshotMemory()
        // RC27.5: the plan range is the manager's own minimum target. The app never rewrites it on its own,
        // and a student who passes its end simply keeps getting the daily duty (see activitySnapshotsForPlan).
        return result
    }

    /**
     * RC26: monthly hifz plans whose carried-over Quran range no longer matches where the student is.
     * Read-only; nothing changes until [applyPlanRangeRebase] is called with the chosen previews.
     */
    fun planRangeRebasePreviews(halaqaId: String? = null): List<PlanRebasePreview> {
        require(online()) { "يلزم اتصال بالإنترنت لفحص نطاق الخطط" }
        val today = LocalDate.now()
        val plans = plans(forceRefresh = true).filter { row ->
            row.type == "hifz" && row.status == "active" && row.scopeType == "student" &&
                !row.studentId.isNullOrBlank() && (halaqaId.isNullOrBlank() || row.halaqaId == halaqaId) &&
                runCatching { LocalDate.parse(row.startDate) <= today && LocalDate.parse(row.endDate) >= today }.getOrDefault(false)
        }
        if (plans.isEmpty()) return emptyList()
        val names = students().associate { it.id to it.fullName }
        val since = today.minusDays(120).toString()
        val byStudent = HashMap<String, MutableList<SmartPlanEngine.Recitation>>()
        plans.mapNotNull { it.studentId }.distinct().chunked(40).forEach { chunk ->
            val query = "select=student_id,activity_type,start_surah,start_ayah,end_surah,end_ayah,evaluation,created_at,sessions!inner(session_date)" +
                "&activity_type=eq.new_hifz&student_id=in.(${chunk.joinToString(",")})" +
                "&sessions.session_date=gte.$since&order=created_at.asc&limit=5000"
            val rows = withAuthRetry { api.select("recitation_entries", query) }
            for (i in 0 until rows.length()) {
                val r = rows.optJSONObject(i) ?: continue
                val date = runCatching { LocalDate.parse(r.optJSONObject("sessions")?.optString("session_date").orEmpty()) }.getOrNull() ?: continue
                fun int(key: String): Int? = if (!r.has(key) || r.isNull(key)) null else r.optInt(key).takeIf { it > 0 }
                byStudent.getOrPut(r.optString("student_id")) { mutableListOf() }.add(
                    SmartPlanEngine.Recitation(
                        id = "${r.optString("student_id")}-$i",
                        studentId = r.optString("student_id"),
                        activityType = r.optString("activity_type"),
                        date = date,
                        startSurah = int("start_surah"), startAyah = int("start_ayah"),
                        endSurah = int("end_surah"), endAyah = int("end_ayah"),
                        evaluation = r.optString("evaluation").ifBlank { null },
                        createdAt = r.optString("created_at"),
                    ),
                )
            }
        }
        fun label(s: Int?, a: Int?, e: Int?, b: Int?): String =
            if (s != null && a != null && e != null && b != null)
                "من ${QuranMetadata.surahName(s)}:$a إلى ${QuranMetadata.surahName(e)}:$b"
            else "غير محدد"
        return plans.mapNotNull { row ->
            val sid = row.studentId ?: return@mapNotNull null
            val recs = byStudent[sid].orEmpty()
            val route = row.settings.routeDirection ?: defaultPlanRouteDirection(row.type)
            val rangeStart = if (row.rangeStartSurah != null && row.rangeStartAyah != null) QuranLocation(row.rangeStartSurah, row.rangeStartAyah) else null
            val rangeEnd = if (row.rangeEndSurah != null && row.rangeEndAyah != null) QuranLocation(row.rangeEndSurah, row.rangeEndAyah) else null
            val terminalSurah = SmartPlanActivityRules.terminalSurah("hifz", route)
            val routeTerminal = QuranLocation(terminalSurah, QuranMetadata.maxAyah(terminalSurah))
            val diagnosis = PlanRangeRebaseRules.diagnose(recs, LocalDate.parse(row.startDate), route, rangeStart, rangeEnd, routeTerminal)
            if (diagnosis.status == PlanRangeRebaseRules.Status.OK) return@mapNotNull null
            val expected = diagnosis.expectedStart
            val computed = if (diagnosis.status == PlanRangeRebaseRules.Status.ROUTE_COMPLETE) null
                else expected?.let { rebasedRange(row, it, route, coverThrough = diagnosis.latestEnd) }
            val patch: JSONObject? = if (expected != null && computed != null) {
                val lines = computed.first
                val end = computed.second
                val pages = PlanRangeRebaseRules.normalizePages(
                    lines.first().substringBefore(':').toIntOrNull(),
                    lines.last().substringBefore(':').toIntOrNull(),
                )
                JSONObject()
                    .put("range_start_surah", expected.surah).put("range_start_ayah", expected.ayah)
                    .put("range_end_surah", end.surah).put("range_end_ayah", end.ayah)
                    .put("range_start_page", pages.first ?: JSONObject.NULL)
                    .put("range_end_page", pages.second ?: JSONObject.NULL)
            } else null
            val newEnd = computed?.second
            PlanRebasePreview(
                planId = row.id,
                studentId = sid,
                studentName = names[sid].orEmpty().ifBlank { "طالب" },
                halaqaId = row.halaqaId,
                status = diagnosis.status,
                oldLabel = label(row.rangeStartSurah, row.rangeStartAyah, row.rangeEndSurah, row.rangeEndAyah),
                newLabel = if (expected != null && newEnd != null) label(expected.surah, expected.ayah, newEnd.surah, newEnd.ayah) else "غير متاح",
                latestLabel = diagnosis.latestEnd?.let { "${QuranMetadata.surahName(it.surah)}:${it.ayah}" } ?: "لا يوجد",
                patch = patch,
            )
        }
    }

    private fun withAutoFilledRange(draft: SmartPlanDraft, effectiveType: String): SmartPlanDraft {
        val startSurah = draft.rangeStartSurah ?: return draft
        val startAyah = draft.rangeStartAyah ?: return draft
        if (draft.scopeType != "student" || effectiveType !in setOf("hifz", "tathbit")) return draft
        val sp = draft.rangeStartPage
        val ep = draft.rangeEndPage
        val lineCount = draft.memorizationLineKeys.size.takeIf { it > 0 }
            ?: if (sp != null && ep != null) (kotlin.math.abs(ep - sp) + 1) * 15 else null
        if (!PlanRangeRebaseRules.isUndersized(lineCount, draft.targetPages)) return draft
        return runCatching {
            val tathbit = effectiveType == "tathbit"
            val route = draft.routeDirection ?: defaultPlanRouteDirection(effectiveType)
            val preview = QuranCore.engine().previewPagesFrom(
                QuranLocation(startSurah, startAyah), draft.targetPages,
                if (tathbit) "tathbit" else "general_hifz", if (tathbit) "tathbit" else "new_hifz", planTraversalDirection(route),
            )
            val end = preview.end
            if (end == null || preview.qcfLineKeys.isEmpty()) draft
            else draft.copy(
                rangeEndSurah = end.surah, rangeEndAyah = end.ayah,
                rangeStartPage = preview.startPage, rangeEndPage = preview.endPage,
                memorizationLineKeys = preview.qcfLineKeys,
            )
        }.getOrDefault(draft)
    }

    @Volatile private var rangeHealDate: LocalDate? = null

    /**
     * RC27.6: a student's hifz/tathbit plan that has a start but a range far smaller than its own target
     * (typically a start-only pick that kept a stale end) gets its end recomputed from the target, so the
     * daily duty is never zero. Never shrinks or moves a range, skips phase-managed plans, once a day.
     * Returns the number of plans fixed.
     */
    fun healUndersizedPlanRanges(force: Boolean = false): Int {
        val today = LocalDate.now()
        if (!online() || (!force && rangeHealDate == today)) return 0
        rangeHealDate = today
        val candidates = plans(forceRefresh = false).filter { row ->
            row.type in setOf("hifz", "tathbit") && row.status == "active" && row.scopeType == "student" &&
                !row.studentId.isNullOrBlank() && row.rangeStartSurah != null && row.rangeStartAyah != null &&
                runCatching { LocalDate.parse(row.startDate) <= today && LocalDate.parse(row.endDate) >= today }.getOrDefault(false) &&
                PlanRangeRebaseRules.isUndersized(
                    row.settings.memorizationLineKeys.size.takeIf { it > 0 }
                        ?: if (row.rangeStartPage != null && row.rangeEndPage != null)
                            (kotlin.math.abs(row.rangeEndPage - row.rangeStartPage) + 1) * 15 else null,
                    row.target,
                )
        }
        if (candidates.isEmpty()) return 0
        val ids = candidates.joinToString(",") { it.id }
        val phased = runCatching {
            val rows = withAuthRetry { api.select("smart_plan_phases", "select=plan_id&status=neq.archived&plan_id=in.($ids)&limit=500") }
            (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.optString("plan_id") }.toSet()
        }.getOrDefault(candidates.map { it.id }.toSet())
        val rawSettings = runCatching {
            val rows = withAuthRetry { api.select("smart_plans", "select=id,settings&id=in.($ids)&limit=500") }
            (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.associate { it.optString("id") to (it.optJSONObject("settings") ?: JSONObject()) }
        }.getOrNull() ?: return 0
        var fixed = 0
        candidates.filter { it.id !in phased }.forEach { row ->
            runCatching {
                val start = QuranLocation(row.rangeStartSurah!!, row.rangeStartAyah!!)
                val route = row.settings.routeDirection ?: defaultPlanRouteDirection(row.type)
                val tathbit = row.type == "tathbit"
                val preview = QuranCore.engine().previewPagesFrom(
                    start, row.target, if (tathbit) "tathbit" else "general_hifz",
                    if (tathbit) "tathbit" else "new_hifz", planTraversalDirection(route),
                )
                val end = preview.end ?: return@runCatching
                if (preview.qcfLineKeys.isEmpty()) return@runCatching
                val pages = PlanRangeRebaseRules.normalizePages(preview.startPage, preview.endPage)
                val settings = JSONObject((rawSettings[row.id] ?: JSONObject()).toString())
                    .put("memorization_line_keys", JSONArray(preview.qcfLineKeys))
                val body = JSONObject()
                    .put("range_end_surah", end.surah).put("range_end_ayah", end.ayah)
                    .put("range_start_page", pages.first ?: JSONObject.NULL)
                    .put("range_end_page", pages.second ?: JSONObject.NULL)
                    .put("settings", settings)
                    .put("updated_at", java.time.Instant.now().toString())
                val result = patchConfirmed("smart_plans", "id=eq.${row.id}", body)
                if (result.length() > 0) fixed += 1
            }
        }
        if (fixed > 0) {
            currentUserId()?.let { owner -> cache.invalidate(owner, CACHE_PLANS) }
            invalidatePlanSnapshotMemory()
        }
        return fixed
    }

    /** Lines and end location for [row].target pages starting at [start] along the plan route. */
    private fun rebasedRange(row: PlanRow, start: QuranLocation, route: String, coverThrough: QuranLocation? = null): Pair<List<String>, QuranLocation>? {
        if (row.target <= 0.0) return null
        val terminalSurah = SmartPlanActivityRules.terminalSurah("hifz", route)
        val terminal = QuranLocation(terminalSurah, QuranMetadata.maxAyah(terminalSurah))
        val direction = planTraversalDirection(route)
        fun linesBetween(from: QuranLocation, to: QuranLocation): List<String> = runCatching {
            QuranCore.engine().calculate(
                QuranRangeRequest(
                    track = "general_hifz",
                    activityType = "new_hifz",
                    selection = QuranSelection.Ayahs(from, to),
                    direction = direction,
                ),
            ).qcfLineKeys
        }.getOrNull().orEmpty()
        val wanted = ceil(row.target * 15.0).toInt().coerceAtLeast(1)
        // RC27.3: when the student is already ahead inside this month, the range must reach past where he
        // is now. Otherwise the rebase restored "start .. start + target" and he was beyond the end again.
        val covered = if (coverThrough != null &&
            PlanRangeRebaseRules.position(coverThrough, route) >= PlanRangeRebaseRules.position(start, route)
        ) linesBetween(start, coverThrough).size else 0
        val lines = linesBetween(start, terminal).take(PlanRangeRebaseRules.rebasedLineCount(wanted, covered))
        if (lines.isEmpty()) return null
        val end = QuranCore.engine().endpointsForLineKeys(lines)?.second ?: return null
        return lines to end
    }

    /** RC26: applies the chosen corrections. Each PATCH is audited server-side by rc18_audit_smart_plans. */
    fun applyPlanRangeRebase(previews: List<PlanRebasePreview>): Int {
        var applied = 0
        val failures = ArrayList<String>()
        previews.filter { it.canApply }.forEach { preview ->
            val body = JSONObject(preview.patch.toString()).put("updated_at", java.time.Instant.now().toString())
            // RC27.3: confirmed write (waits for the server) so success is real; an empty answer means RLS/no row.
            val result = runCatching { patchConfirmed("smart_plans", "id=eq.${preview.planId}", body) }
            when {
                result.isFailure -> failures += "${preview.studentName}: ${result.exceptionOrNull()?.message.orEmpty()}"
                result.getOrNull()?.length() == 0 -> failures += "${preview.studentName}: لم يُعدَّل أي صف (صلاحيات)"
                else -> applied += 1
            }
        }
        if (applied > 0) {
            currentUserId()?.let { owner -> cache.invalidate(owner, CACHE_PLANS) }
            invalidatePlanSnapshotMemory()
        }
        if (failures.isNotEmpty() && applied == 0) throw IllegalStateException(failures.joinToString("؛ "))
        return applied
    }

    fun openOrCreateTodaySession(halaqaId: String, date: String, assignmentKind: String): Result<SessionRow> =
        runCatching { ensureTodaySession(halaqaId, date, assignmentKind) }

    private fun cachedDailySession(owner: String, halaqaId: String, date: String, sessionType: String): SessionRow? =
        cachedSessions(owner)?.firstOrNull {
            it.halaqaId == halaqaId && it.date == date && it.type == sessionType &&
                SessionWorkflowRules.isReusableDailySessionStatus(it.status)
        }

    private fun serverGetOrCreateDailySession(
        halaqaId: String,
        date: String,
        sessionType: String,
        title: String,
        proposedId: String,
    ): SessionRow {
        val raw = withAuthRetry {
            api.rpc(
                "rc23_get_or_create_session",
                JSONObject()
                    .put("p_halaqa_id", halaqaId)
                    .put("p_session_date", date)
                    .put("p_session_type", sessionType)
                    .put("p_title", title.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                    .put("p_proposed_id", proposedId),
            )
        }
        val row = JSONArray(raw).optJSONObject(0) ?: error("تعذر إنشاء أو فتح جلسة اليوم")
        return SessionRow.from(row).also(::cacheSession)
    }

    fun ensureTodaySession(halaqaId: String, date: String, assignmentKind: String): SessionRow {
        require(halaqaId.isNotBlank()) { "معرّف الحلقة غير صالح" }
        val sessionDate = LocalDate.parse(date)
        val owner = currentUserId() ?: error("لا توجد جلسة مستخدم صالحة")
        val sessionType = SessionWorkflowRules.sessionTypeForAssignment(assignmentKind)

        cachedDailySession(owner, halaqaId, date, sessionType)?.let { return it }

        if (online()) {
            val existing = runCatching {
                withAuthRetry {
                    api.select(
                        "sessions",
                        "select=*&halaqa_id=eq.$halaqaId&session_date=eq.$date&session_type=eq.$sessionType" +
                            "&status=neq.cancelled&order=created_at.asc&limit=1",
                    )
                }.optJSONObject(0)
            }.getOrNull()
            if (existing != null) return SessionRow.from(existing).also(::cacheSession)
        }

        // Existing exceptional sessions were returned above. Schedule is independent of smart-plan days.
        val group = table("halaqas", "select=*&id=eq.$halaqaId&limit=1", forceRefresh = online()).optJSONObject(0)
            ?: if (!online()) {
                val rows = table("halaqas", "select=*&order=created_at.asc&limit=200")
                (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.firstOrNull { it.optString("id") == halaqaId }
            } else null
        requireNotNull(group) { "تعذر التحقق من جدول النشاط. أنشئ جلسة يدويًا بعد اختيار النشاط." }
        require(group.optBoolean("active", false)) { "النشاط غير مفعل" }
        val program = com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(group.optString("halaqa_type"))
        val configuredDays = group.optJSONArray("session_weekdays")?.let { a ->
            (0 until a.length()).map { a.optInt(it, -1) }.toSet()
        }
        val configuredAuto = if (group.has("auto_session_enabled") && !group.isNull("auto_session_enabled"))
            group.optBoolean("auto_session_enabled") else null
        check(SessionScheduleRules.allowsAutomatic(sessionDate, program, configuredDays, configuredAuto)) {
            "لا توجد جلسة تلقائية حسب جدول النشاط. يمكنك إنشاء جلسة مخصصة يدويًا."
        }

        val title = when (sessionType) {
            "sard" -> "جلسة السرد"
            "review" -> "جلسة المراجعة والتثبيت"
            "test" -> "جلسة اختبار مستقلة"
            "tilawah" -> "جلسة التلاوة"
            else -> "جلسة تسميع اليوم"
        }
        val deterministicId = UUID.nameUUIDFromBytes(
            "daily-session:${SessionWorkflowRules.dailySessionKey(halaqaId, date, sessionType)}".toByteArray(),
        ).toString()
        if (online()) {
            return serverGetOrCreateDailySession(halaqaId, date, sessionType, title, deterministicId)
        }
        val id = createSession(halaqaId, date, sessionType, title, deterministicId)
        return SessionRow(id, halaqaId, date, sessionType, title, "open")
    }

    fun createSession(
        halaqaId: String,
        date: String,
        type: String,
        title: String,
        id: String? = null,
    ): String {
        require(type in SessionWorkflowRules.manualSessionTypes) { "نوع الجلسة غير صالح" }
        LocalDate.parse(date)
        val owner = currentUserId() ?: error("لا توجد جلسة مستخدم صالحة")
        cachedDailySession(owner, halaqaId, date, type)?.let { return it.id }

        val existingCancelled = cachedSessions(owner)?.any {
            it.halaqaId == halaqaId && it.date == date && it.type == type && it.status == "cancelled"
        } == true
        val canonicalId = id ?: if (existingCancelled) UUID.randomUUID().toString() else UUID.nameUUIDFromBytes(
            "daily-session:${SessionWorkflowRules.dailySessionKey(halaqaId, date, type)}".toByteArray(),
        ).toString()

        if (online()) {
            return serverGetOrCreateDailySession(halaqaId, date, type, title, canonicalId).id
        }

        val obj = JSONObject()
            .put("id", canonicalId)
            .put("halaqa_id", halaqaId)
            .put("session_date", date)
            .put("session_type", type)
            .put("title", title.takeIf { it.isNotBlank() })
            .put("status", "open")
        store.load()?.userId?.let { obj.put("created_by", it) }

        // Offline taps for the same halaqa/day/type collapse into one Outbox mutation.
        queued(
            method = "POST",
            path = "/rest/v1/sessions?on_conflict=id",
            obj = obj,
            dedupe = "session-day:${SessionWorkflowRules.dailySessionKey(halaqaId, date, type)}",
            entityTable = "sessions",
            entityId = canonicalId,
        )
        cacheSession(SessionRow(canonicalId, halaqaId, date, type, title, "open"))
        return canonicalId
    }

    /** Merge an optimistic local mutation into a session-scoped JSONArray cache immediately. */
    private fun upsertSessionScopedCache(prefix: String, sessionId: String, row: JSONObject, owner: String? = currentUserId()) {
        if (owner == null) return
        cache.update(owner, prefix + sessionId) { raw ->
            val current = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()
            val id = row.optString("id")
            val merged = JSONArray()
            var replaced = false
            for (index in 0 until current.length()) {
                val existing = current.optJSONObject(index) ?: continue
                if (id.isNotBlank() && existing.optString("id") == id) {
                    merged.put(JSONObject(row.toString()))
                    replaced = true
                } else merged.put(existing)
            }
            if (!replaced) merged.put(JSONObject(row.toString()))
            merged.toString()
        }
    }

    private fun removeSessionScopedCacheRow(prefix: String, sessionId: String, rowId: String) {
        val owner = currentUserId() ?: return
        if (rowId.isBlank()) return
        cache.update(owner, prefix + sessionId) { raw ->
            val current = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return@update null
            val remaining = JSONArray()
            for (index in 0 until current.length()) {
                val existing = current.optJSONObject(index) ?: continue
                if (existing.optString("id") != rowId) remaining.put(existing)
            }
            remaining.toString()
        }
    }

    private fun upsertPlanRecitationCacheRow(row: JSONObject, sessionId: String) {
        val owner = currentUserId() ?: return
        val id = row.optString("id")
        if (id.isBlank()) return
        val enriched = JSONObject(row.toString())
        if (enriched.optJSONObject("sessions") == null) {
            cachedSessions(owner, maxAge = null).orEmpty().firstOrNull { it.id == sessionId }?.date?.let { date ->
                enriched.put("sessions", JSONObject().put("session_date", date))
            }
        }
        cache.update(owner, CACHE_PLAN_RECITATIONS) { raw ->
            // The outbox holds new evidence even when there is no complete local window.
            // Never create a partial projection that inherits an old coverage marker.
            val current = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return@update null
            val merged = JSONArray()
            var replaced = false
            for (index in 0 until current.length()) {
                val existing = current.optJSONObject(index) ?: continue
                if (existing.optString("id") == id) {
                    merged.put(enriched)
                    replaced = true
                } else merged.put(existing)
            }
            if (!replaced) merged.put(enriched)
            merged.toString()
        }
    }

    private fun removePlanRecitationCacheRow(recitationId: String) {
        val owner = currentUserId() ?: return
        if (recitationId.isBlank()) return
        cache.update(owner, CACHE_PLAN_RECITATIONS) { raw ->
            val current = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return@update null
            val remaining = JSONArray()
            for (index in 0 until current.length()) {
                val existing = current.optJSONObject(index) ?: continue
                if (existing.optString("id") != recitationId) remaining.put(existing)
            }
            remaining.toString()
        }
    }

    private fun invalidatePlanSnapshotMemory() {
        planSnapshotGeneration.incrementAndGet()
        planSnapshotMemoryDate = null
        planSnapshotMemory = emptyList()
        planSnapshotMemoryLocalContinuation = false
        planSnapshotMemoryUncoveredStudentIds = emptySet()
        planSnapshotMemoryStamp = null
    }

    /** Scoped invalidation: drops only affected student(s) from planMemo while keeping other students warm. */
    private fun invalidatePlanSnapshotsForStudents(studentIds: Set<String>) {
        if (studentIds.isEmpty()) return
        planMemo = planMemo.filterKeys { (studentId, _) -> studentId !in studentIds }
        invalidatePlanSnapshotMemory()
    }

    private fun cacheSession(row: SessionRow) {
        val owner = currentUserId() ?: return
        val current = cachedSessions(owner, maxAge = null, includeArchived = true).orEmpty().filterNot { it.id == row.id }
        val merged = (listOf(row) + current).sortedByDescending { it.date }
        val json = JSONArray()
        merged.forEach { session ->
            json.put(
                JSONObject()
                    .put("id", session.id)
                    .put("halaqa_id", session.halaqaId)
                    .put("session_date", session.date)
                    .put("session_type", session.type)
                    .put("title", session.title)
                    .put("status", session.status)
                    .put("notes", session.notes.takeIf { it.isNotBlank() })
                    .put("activity_data", runCatching { JSONObject(session.activityDataJson) }.getOrElse { JSONObject() }.put("archived", session.archived)),
            )
        }
        cache.put(owner, CACHE_SESSIONS, json.toString())
    }


    private fun removeSessionFromLocalCache(sessionId: String, owner: String? = currentUserId()) {
        if (owner == null) return
        val remaining = cachedSessions(owner, maxAge = null, includeArchived = true).orEmpty().filterNot { it.id == sessionId }
        val arr = JSONArray()
        remaining.forEach { session ->
            arr.put(
                JSONObject()
                    .put("id", session.id)
                    .put("halaqa_id", session.halaqaId)
                    .put("session_date", session.date)
                    .put("session_type", session.type)
                    .put("title", session.title)
                    .put("status", session.status)
                    .put("notes", session.notes.takeIf { it.isNotBlank() })
                    .put("activity_data", runCatching { JSONObject(session.activityDataJson) }.getOrElse { JSONObject() }.put("archived", session.archived)),
            )
        }
        cache.put(owner, CACHE_SESSIONS, arr.toString())
        cache.invalidate(owner, CACHE_SESSION_RECITATIONS_PREFIX + sessionId)
        cache.invalidate(owner, CACHE_SESSION_ATTENDANCE_PREFIX + sessionId)
        cache.invalidate(owner, CACHE_SESSION_NOTES_PREFIX + sessionId)
    }

    /** RC18.2: edit session metadata transactionally so date changes rebind recitations to the correct monthly plan/phase. */
    fun updateSessionDetails(
        session: SessionRow,
        halaqaId: String,
        date: String,
        type: String,
        title: String,
        notes: String,
    ): SessionRow {
        require(session.id.isNotBlank()) { "معرّف الجلسة غير صالح" }
        require(halaqaId.isNotBlank()) { "اختر الحلقة" }
        require(type in SessionWorkflowRules.manualSessionTypes) { "نوع الجلسة غير صالح" }
        LocalDate.parse(date)
        require(online()) { "تعديل بيانات الجلسة يحتاج اتصالًا بالإنترنت حتى تبقى الخطط الشهرية والتقارير متسقة" }
        val body = JSONObject()
            .put("p_session_id", session.id)
            .put("p_halaqa_id", halaqaId)
            .put("p_session_date", date)
            .put("p_session_type", type)
            .put("p_title", title.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("p_notes", notes.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
        val raw = withAuthRetry { api.rpc("rc182_update_session_details", body) }
        val obj = when {
            raw.isBlank() || raw == "null" -> error("لم يرجع الخادم بيانات الجلسة بعد التعديل")
            raw.startsWith("[") -> JSONArray(raw).optJSONObject(0)
            else -> JSONObject(raw)
        } ?: error("تعذر قراءة الجلسة المعدلة")
        val updated = SessionRow.from(obj)
        cacheSession(updated)
        // A description-only edit must not discard the evidence window.
        invalidateSessionDerivedCaches(dropPlanRecitations = updated.date != session.date || updated.halaqaId != session.halaqaId || updated.type != session.type)
        scheduleMobileCoreRefresh()
        return updated
    }

    /** RC18.2: archive/restore without replacing the rest of activity_data JSON. */
    fun setSessionArchived(session: SessionRow, archived: Boolean): SessionRow {
        require(session.id.isNotBlank()) { "معرّف الجلسة غير صالح" }
        if (online()) {
            val raw = withAuthRetry {
                api.rpc(
                    "rc182_set_session_archived",
                    JSONObject().put("p_session_id", session.id).put("p_archived", archived),
                )
            }
            val obj = when {
                raw.isBlank() || raw == "null" -> null
                raw.startsWith("[") -> JSONArray(raw).optJSONObject(0)
                else -> JSONObject(raw)
            } ?: error("تعذر قراءة حالة الجلسة")
            val updated = SessionRow.from(obj)
            cacheSession(updated)
            invalidateSessionDerivedCaches(dropPlanRecitations = false)
            scheduleMobileCoreRefresh()
            return updated
        }
        val activity = runCatching { JSONObject(session.activityDataJson) }.getOrElse { JSONObject() }
        val status = if (archived) {
            if (!activity.has("pre_archive_status")) activity.put("pre_archive_status", session.status)
            activity.put("archived", true)
            "closed"
        } else {
            val restored = activity.optString("pre_archive_status").takeIf { it in setOf("open", "planned", "closed") } ?: "closed"
            activity.remove("pre_archive_status")
            activity.put("archived", false)
            restored
        }
        patch(
            "sessions",
            "id=eq.${session.id}",
            JSONObject().put("status", status).put("activity_data", activity),
            dedupe = "session-archive:${session.id}",
        )
        invalidateSessionDerivedCaches(dropPlanRecitations = false)
        return session.copy(status = status, archived = archived, activityDataJson = activity.toString()).also(::cacheSession)
    }

    fun restoreSession(session: SessionRow): SessionRow = setSessionArchived(session, false)

    fun cancelSession(sessionId: String) {
        require(sessionId.isNotBlank()) { "معرّف الجلسة غير صالح" }
        patch("sessions", "id=eq.$sessionId", JSONObject().put("status", "cancelled"), dedupe = "session-cancel:$sessionId")
        removeSessionFromLocalCache(sessionId)
        invalidateSessionDerivedCaches()
    }

    /** Explicit closing atomically settles attendance on the server; opening remains status-only. */
    fun transitionSession(session: SessionRow, to: String): SessionRow {
        requireConfirmedMutationConnection()
        require(!session.archived && SessionWorkflowRules.canTransition(session.status, to)) { "انتقال حالة الجلسة غير صالح" }
        val owner = currentUserId() ?: error("الجلسة غير صالحة")
        return synchronized(pushLock) {
            val pending = queue.snapshot(owner, 2000)
            check(pending.size < 2000 && pending.none { item ->
                val body = item.body?.let { runCatching { JSONObject(it) }.getOrNull() }
                SessionScheduleRules.pendingFor(session.id, item.dedupe, item.path, body?.optString("session_id"))
                    || item.entityTable == "sessions" && item.entityId == session.id
            }) { "توجد عمليات معلقة لهذه الجلسة. أتمم المزامنة وعالج الأخطاء أولًا." }
            val result = if (to == "closed") {
                rpcObject("rc_finish_session_v13", JSONObject().put("p_session_id", session.id).put("p_expected_status", session.status))
            } else rpcObject("rc_transition_session_v12", JSONObject()
                .put("p_session_id", session.id).put("p_expected_status", session.status).put("p_status", to))
            check(result.optBoolean("ok")) { result.optString("error").ifBlank { "لم يؤكد الخادم تغيير حالة الجلسة" } }
            val row = result.optJSONObject("session") ?: error("لم يرجع الخادم بيانات الجلسة")
            val updated = SessionRow.from(row)
            check(updated.id == session.id && updated.status == to) { "حالة الجلسة غير متطابقة" }
            cacheSession(updated)
            // Open/close changes attendance and status, not the historical Quran evidence.
            // Keep the durable projection; a later delta may update it without an offline gap.
            invalidateSessionDerivedCaches(dropPlanRecitations = false)
            scheduleMobileCoreRefresh()
            updated
        }
    }

    fun archiveSession(sessionId: String) {
        require(sessionId.isNotBlank()) { "معرّف الجلسة غير صالح" }
        val owner = currentUserId() ?: error("لا توجد جلسة مستخدم صالحة")
        val session = cachedSessions(owner, maxAge = null, includeArchived = true).orEmpty().firstOrNull { it.id == sessionId }
            ?: SessionRow(sessionId, "", LocalDate.now().toString(), "tasmee", "", "closed")
        setSessionArchived(session, true)
    }

    fun deleteSession(sessionId: String) {
        require(sessionId.isNotBlank()) { "معرّف الجلسة غير صالح" }
        // Supabase schema has ON DELETE CASCADE from attendance_records, recitation_entries,
        // student_daily_notes and notifications to sessions. Queue one mutation instead of four;
        // this is materially faster on weak/VPN mobile links and remains atomic on the server.
        delete("sessions", "id=eq.$sessionId", dedupe = "session-delete:$sessionId")
    }

    /** RC8.6: one reconnect refresh warms recent rosters in three batched requests instead of
     * forcing every opened session to perform its own attendance/notes/recitations round-trips. */
    private fun warmRecentSessionDetails(owner: String, sessionIds: List<String>) {
        val ids = sessionIds.filter { it.isNotBlank() }.distinct().take(24)
        if (ids.isEmpty() || !online()) return
        val filter = ids.joinToString(",")
        fun tokens(keyPrefix: String, dedupe: String) = ids.associateWith { id ->
            cache.remoteToken(owner, keyPrefix + id, "$dedupe:$id:")
        }
        fun distribute(rows: JSONArray, tokens: Map<String, LocalCache.RemoteToken?>) {
            val grouped = linkedMapOf<String, JSONArray>()
            ids.forEach { grouped[it] = JSONArray() }
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                grouped[row.optString("session_id")]?.put(row)
            }
            if (currentUserId() != owner) return
            grouped.forEach { (sessionId, arr) -> cache.putRemoteIfUnchanged(tokens[sessionId], arr.toString()) }
        }
        runCatching {
            val before = tokens(CACHE_SESSION_ATTENDANCE_PREFIX, "attendance")
            distribute(
                withAuthRetry {
                    api.select(
                        "attendance_records",
                        "select=id,session_id,student_id,status,excuse_reason,arrival_minutes_late&session_id=in.($filter)&limit=10000",
                    )
                },
                before,
            )
        }
        runCatching {
            val before = tokens(CACHE_SESSION_NOTES_PREFIX, "note")
            distribute(
                withAuthRetry {
                    api.select(
                        "student_daily_notes",
                        "select=id,session_id,student_id,behavior,behavior_score,teacher_comment,homework,parent_visible,participation&session_id=in.($filter)&limit=10000",
                    )
                },
                before,
            )
        }
        runCatching {
            val before = tokens(CACHE_SESSION_RECITATIONS_PREFIX, "recitation")
            distribute(
                withAuthRetry {
                    api.select(
                        "recitation_entries",
                        "select=id,session_id,student_id,activity_type,input_method,start_surah,start_ayah,end_surah,end_ayah,start_page,end_page,pages_count,ayahs_count,surahs_count,mistakes,prompts,evaluation,safety_percentage,points,teacher_note,selected_surahs,selection_data,created_at&session_id=in.($filter)&order=created_at.asc&limit=10000",
                    )
                },
                before,
            )
        }
    }

    private val sessionMushafRefreshLock = Any()
    fun refreshMushafSession(sessionId: String) {
        synchronized(sessionMushafRefreshLock) {
            recitationsForSession(sessionId, allowNetwork = true)
        }
    }

    fun refreshSessionDetails(sessionId: String) {
        val owner = currentUserId() ?: return
        if (!online() || sessionId.isBlank()) return
        warmRecentSessionDetails(owner, listOf(sessionId))
    }

    fun saveAttendance(
        sessionId: String,
        studentId: String,
        status: String,
        excuseReason: String = "",
        arrivalMinutesLate: Int = 0,
    ) = saveAttendanceLocalFirst(sessionId, studentId, status, excuseReason, arrivalMinutesLate)

    fun saveAttendanceLocalFirst(
        sessionId: String,
        studentId: String,
        status: String,
        excuseReason: String = "",
        arrivalMinutesLate: Int = 0,
    ) {
        require(status in setOf("present", "absent", "excused", "late")) { "حالة حضور غير صالحة" }
        require(arrivalMinutesLate >= 0) { "دقائق التأخر غير صالحة" }
        val id = UUID.nameUUIDFromBytes("$sessionId:$studentId".toByteArray()).toString()
        val obj = JSONObject()
            .put("id", id)
            .put("session_id", sessionId)
            .put("student_id", studentId)
            .put("status", status)
            .put("arrival_minutes_late", if (status == "late") arrivalMinutesLate else 0)
        if (status == "excused" && excuseReason.isNotBlank()) obj.put("excuse_reason", excuseReason.trim())
        store.load()?.userId?.let { obj.put("recorded_by", it) }
        queued(
            "POST",
            "/rest/v1/attendance_records?on_conflict=session_id,student_id",
            obj,
            "attendance:$sessionId:$studentId",
        )
        // Persist the optimistic value in the same cache read by the roster. The Outbox is then
        // durability/sync metadata, not the only place where the UI can rediscover this write.
        upsertSessionScopedCache(CACHE_SESSION_ATTENDANCE_PREFIX, sessionId, obj)
    }

    /** Independent educational grades; pending writes remain account-scoped. */
    fun educationScores(sessionId: String, refresh: Boolean = false): Map<String, Map<String, Int>> {
        val owner = currentUserId() ?: return emptyMap()
        val key = CACHE_EDUCATION_PREFIX + sessionId
        var rows = cache.get(owner, key, null)?.let { JSONArray(it) } ?: JSONArray()
        if (refresh && online()) {
            rows = withAuthRetry { api.select("educational_assessments", "select=session_id,student_id,metric,score&session_id=eq.$sessionId&order=student_id.asc,metric.asc&limit=1000") }
            for (i in 0 until rows.length()) rows.optJSONObject(i)?.let { row ->
                row.put("id", "${row.optString("student_id")}:${row.optString("metric")}")
            }
            cache.put(owner, key, rows.toString())
        }
        val result = linkedMapOf<String, MutableMap<String, Int>>()
        fun put(student: String, metric: String, score: Int) {
            if (student.isNotBlank() && com.mohammedsamir.halaqati.ui.sessions.EducationScoreRules.valid(metric, score)) {
                result.getOrPut(student) { linkedMapOf() }[metric] = score
            }
        }
        for (i in 0 until rows.length()) rows.optJSONObject(i)?.let { put(it.optString("student_id"), it.optString("metric"), it.optInt("score")) }
        queueSnapshot(2000).filter { it.dedupe.orEmpty().startsWith("education:$sessionId:") }.forEach { item ->
            val obj = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
            val student = obj.optString("p_student_id")
            val metric = obj.optString("p_metric")
            if (!obj.optBoolean("p_only_unrated") || result[student]?.containsKey(metric) != true)
                put(student, metric, obj.optInt("p_score"))
        }
        return result
    }

    fun saveEducationScore(sessionId: String, studentId: String, metric: String, score: Int, onlyUnrated: Boolean = false) {
        require(com.mohammedsamir.halaqati.ui.sessions.EducationScoreRules.valid(metric, score)) { "درجة التقييم غير صالحة" }
        require(sessionId.isNotBlank() && studentId.isNotBlank())
        val args = JSONObject().put("p_session_id", sessionId).put("p_student_id", studentId)
            .put("p_metric", metric).put("p_score", score).put("p_only_unrated", onlyUnrated)
        queued("POST", "/rest/v1/rpc/rc_save_education_score_v12", args, "education:$sessionId:$studentId:$metric",
            preserveExisting = onlyUnrated)
    }

    fun saveDailyNote(
        sessionId: String,
        studentId: String,
        behavior: String = "normal",
        behaviorScore: Int? = null,
        teacherComment: String = "",
        homework: String = "",
        parentVisible: Boolean = true,
        participation: String = "",
    ) = saveDailyNoteLocalFirst(
        sessionId, studentId, behavior, behaviorScore, teacherComment, homework, parentVisible, participation,
    )

    fun saveDailyNoteLocalFirst(
        sessionId: String,
        studentId: String,
        behavior: String = "normal",
        behaviorScore: Int? = null,
        teacherComment: String = "",
        homework: String = "",
        parentVisible: Boolean = true,
        participation: String = "",
    ) {
        require(behavior in setOf("excellent", "good", "normal", "needs_attention", "warning")) { "تقييم السلوك غير صالح" }
        require(behaviorScore == null || behaviorScore in 1..5) { "درجة السلوك يجب أن تكون من 1 إلى 5" }
        val id = UUID.nameUUIDFromBytes("note:$sessionId:$studentId".toByteArray()).toString()
        val obj = JSONObject()
            .put("id", id)
            .put("session_id", sessionId)
            .put("student_id", studentId)
            .put("behavior", behavior)
            .put("teacher_comment", teacherComment.trim().takeIf { it.isNotBlank() })
            .put("homework", homework.trim().takeIf { it.isNotBlank() })
            .put("parent_visible", parentVisible)
        behaviorScore?.let { obj.put("behavior_score", it) }
        participation.trim().takeIf { it.isNotBlank() }?.let { obj.put("participation", it) }
        store.load()?.userId?.let { obj.put("created_by", it) }
        queued(
            "POST",
            "/rest/v1/student_daily_notes?on_conflict=session_id,student_id",
            obj,
            "note:$sessionId:$studentId",
        )
        upsertSessionScopedCache(CACHE_SESSION_NOTES_PREFIX, sessionId, obj)
    }

    internal fun saveMushafNote(owner: String, sessionId: String, studentId: String, id: String, note: String) {
        require(UUID.fromString(id).toString() == id)
        requireVisibleOwner(owner)
        synchronized(pushLock) {
            offlineDb.runInTransaction(Runnable {
                check(currentUserId() == owner)
                val dedupe = "recitation:$sessionId:$studentId:$id"
                check(offlineDb.outbox().byDedupe(owner,dedupe) == null) { "زامن التعديل السابق قبل تغيير الملاحظة" }
                queued("PATCH", "/rest/v1/recitation_entries?id=eq.$id", JSONObject().put("teacher_note",note),
                    dedupe, entityTable = "recitation_entries", entityId = id)
                cache.update(owner,CACHE_SESSION_RECITATIONS_PREFIX + sessionId) { raw ->
                    raw?.let {
                        val rows = JSONArray(it)
                        for (i in 0 until rows.length()) {
                            val row = rows.getJSONObject(i)
                            if (row.optString("id") == id) row.put("teacher_note",note)
                        }
                        rows.toString()
                    }
                }
                check(currentUserId() == owner)
            })
        }
    }

    fun saveRecitation(draft: RecitationDraft) = saveRecitationLocalFirst(draft)

    /** RC15: local track lookup used by the tathbit/general activity policy. */
    private fun studentTrackOf(studentId: String?): String? {
        if (studentId.isNullOrBlank()) return null
        return runCatching { offlineDb.students().byId(queueOwnerId(), studentId)?.asJson()?.optString("track_code") }.getOrNull()
    }

    fun saveRecitationLocalFirst(draft: RecitationDraft): String = saveRecitationNormalized(prepareRecitation(draft))

    /** New same-day recitations may create attendance, but never overwrite an explicit status.
     * The conditional write is local-first and uses ignore-duplicates at the cloud boundary. */
    internal fun saveRecitationForSession(draft: RecitationDraft, session: SessionRow, isNew: Boolean): String {
        if (!isNew || session.archived || session.status != "open" ||
            session.date != LocalDate.now(java.time.ZoneId.of("Asia/Gaza")).toString()) return saveRecitation(draft)
        require(session.id == draft.sessionId)
        val owner = queueOwnerId()
        requireVisibleOwner(owner)
        val normalized = prepareRecitation(draft)
        val planId = resolveRecitationPlanId(normalized)
        return synchronized(pushLock) {
            offlineDb.runInTransaction(java.util.concurrent.Callable {
                check(currentUserId() == owner) { "تغير الحساب أثناء الحفظ" }
                val id = saveRecitationNormalized(normalized, planId)
                val dedupe = "attendance:${session.id}:${draft.studentId}"
                val cached = attendanceForSession(session.id, allowNetwork = false)[draft.studentId]
                if (cached == null && offlineDb.outbox().byDedupe(owner, dedupe) == null) {
                    val row = JSONObject()
                        .put("id", UUID.nameUUIDFromBytes("${session.id}:${draft.studentId}".toByteArray()).toString())
                        .put("session_id", session.id).put("student_id", draft.studentId)
                        .put("status", "present").put("arrival_minutes_late", 0).put("recorded_by", owner)
                    queued("POST_IF_ABSENT", "/rest/v1/attendance_records?on_conflict=session_id,student_id",
                        row, dedupe, preserveExisting = true)
                }
                check(currentUserId() == owner) { "تغير الحساب أثناء الحفظ" }
                id
            })
        }
    }

    private fun prepareRecitation(draft: RecitationDraft): RecitationDraft {
        val localSession = currentUserId()?.let { cachedSessions(it, null, true) }?.firstOrNull { it.id == draft.sessionId }
        val program = localSession?.let { session ->
            session.type in setOf("tajweed", "tilawah") || run {
                smartPlanIneligibleHalaqaIds()
                !isSmartPlanEligible(session.halaqaId)
            }
        } == true
        val activity = draft.activityType.trim().lowercase()
        if (program) require(activity in setOf("tilawah", "test")) { "جلسات البرامج تقبل التلاوة والاختبار فقط" }
        val normalized = if (program || activity == "tilawah") {
            draft.copy(activityType = activity, smartPlanId = null, smartPlanPhaseId = null, smartPlanType = null, smartPlanDate = null)
        } else {
            val previous = draft.clientId?.let { id -> recitationsForSession(draft.sessionId, allowNetwork = false)[draft.studentId].orEmpty().firstOrNull { it.id == id } }
            // Existing rows retain their recorded activity and plan linkage across track transitions.
            if (previous != null && previous.activityType == activity)
                draft.copy(activityType = activity, smartPlanId = previous.smartPlanId,
                    smartPlanPhaseId = previous.smartPlanPhaseId,
                    smartPlanType = previous.smartPlanType, smartPlanDate = previous.smartPlanDate)
            else draft.copy(activityType = TrackActivityPolicy.recitationActivityFor(studentTrackOf(draft.studentId), activity))
        }
        return normalized
    }

    private fun resolveRecitationPlanId(draft: RecitationDraft): String? =
        draft.smartPlanId?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }
            ?: draft.smartPlanPhaseId?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }?.let { phaseId ->
                planPhases(forceRefresh = false).firstOrNull { it.id == phaseId }?.planId
            }

    private fun saveRecitationNormalized(draft: RecitationDraft, resolvedSmartPlanId: String? = resolveRecitationPlanId(draft)): String {
        require(draft.activityType in setOf("new_hifz", "review_near", "review_far", "sard", "tilawah", "test", "tathbit")) {
            "نوع التسميع غير صالح"
        }
        require(draft.pages >= 0) { "عدد الصفحات غير صالح" }
        require(draft.mistakes >= 0 && draft.prompts >= 0) { "عدد الأخطاء أو التلقين غير صالح" }
        require(draft.evaluation in setOf("not_rated", "excellent", "very_good", "good", "repeat")) {
            "التقييم غير صالح"
        }
        require(draft.inputMethod in setOf("pages", "ayahs", "surahs", "juz", "import")) { "طريقة الإدخال غير صالحة" }
        require(draft.ayahsCount >= 0 && draft.surahsCount >= 0) { "إحصاءات النطاق غير صالحة" }
        draft.startSurah?.let { require(it in 1..114) { "سورة البداية غير صالحة" } }
        draft.endSurah?.let { require(it in 1..114) { "سورة النهاية غير صالحة" } }
        draft.startAyah?.let { require(it > 0) { "آية البداية غير صالحة" } }
        draft.endAyah?.let { require(it > 0) { "آية النهاية غير صالحة" } }
        draft.startPage?.let { require(it in 1..604) { "صفحة البداية غير صالحة" } }
        draft.endPage?.let { require(it in 1..604) { "صفحة النهاية غير صالحة" } }
        draft.selectedSurahs.forEach { require(it in 1..114) { "رقم سورة مختارة غير صالح" } }
        draft.selectedJuz.forEach { require(it in 1..30) { "رقم جزء مختار غير صالح" } }
        draft.traversalDirection?.let {
            require(it in setOf("FORWARD_QURAN", "REVERSE_SURAH_ORDER", "REVERSE_WITHIN_SURAH", "PAGE_ORDER_FORWARD", "PAGE_ORDER_REVERSE", "EXPLICIT_SEGMENTS")) {
                "اتجاه النطاق غير صالح"
            }
        }

        val normalizedQcfLines = draft.qcfLineKeys.distinct().also { keys ->
            keys.forEach { key ->
                val parts = key.split(':')
                val page = parts.getOrNull(0)?.toIntOrNull()
                val line = parts.getOrNull(1)?.toIntOrNull()
                require(parts.size == 2 && page in 1..604 && line in 1..15 && key == "$page:$line") { "مفتاح QCF4 غير صالح: $key" }
            }
        }
        // QCF4 line keys are the authoritative unit for partial-page selections.
        // Never round here: 1 line = 1/15 page. Display rounding belongs to the UI only.
        val actualPages = if (normalizedQcfLines.isNotEmpty()) {
            normalizedQcfLines.distinct().size.toDouble() / 15.0
        } else draft.pages
        require(actualPages in 0.0..80.0) { "عدد الصفحات خارج النطاق المعتمد" }

        val id = draft.clientId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val isExistingRecitation = draft.clientId?.takeIf { it.isNotBlank() }?.let { cid ->
            recitationsForSession(draft.sessionId, allowNetwork = false)[draft.studentId].orEmpty().any { it.id == cid }
        } == true
        val teacherRules = if (isExistingRecitation) TeacherGradingRules.DEFAULT else myGradingRules(forceRefresh = false)
        val tilawahScore = draft.tilawahAssessment
            ?.takeIf { draft.activityType == "tilawah" }
            ?.optDouble("overall_score", Double.NaN)
            ?.takeIf { !it.isNaN() }
            ?.coerceIn(0.0, 100.0)
        val safety = tilawahScore ?: SafetyScoring.calculateWithRules(
            pages = actualPages,
            mistakes = draft.mistakes,
            prompts = draft.prompts,
            overLimitPage = draft.overLimitPages.isNotEmpty(),
            rules = teacherRules.recitation,
        )
        val evaluation = if (draft.activityType == "tilawah" && tilawahScore != null) {
            val recRules = teacherRules.recitation.normalized()
            val tilawahPass = teacherRules.tilawah.normalized().passMark
            when {
                tilawahScore + 1e-9 >= recRules.excellentMark -> "excellent"
                tilawahScore + 1e-9 >= recRules.veryGoodMark -> "very_good"
                tilawahScore + 1e-9 >= tilawahPass -> "good"
                else -> "repeat"
            }
        } else SafetyScoring.inferredEvaluationWithRules(safety, actualPages > 0.0, teacherRules.recitation)
        val points = if (draft.activityType == "tilawah" && tilawahScore != null) {
            kotlin.math.round((actualPages * (tilawahScore / 100.0)) * 100.0) / 100.0
        } else SafetyScoring.points(actualPages, draft.mistakes, draft.prompts)
        val penaltyUnits = if (draft.activityType == "tilawah") draft.mistakes.toDouble() else SafetyScoring.penaltyUnits(draft.mistakes, draft.prompts)
        val penaltyPerPage = if (actualPages > 0.0) penaltyUnits / actualPages else 0.0
        val resolvedSmartPlanPhaseId = draft.smartPlanPhaseId?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }

        val selectionData = JSONObject()
            .put("native", true)
            .put("quran_engine", "rc8.2")
            .put("line_model", 15)
            .put("mode", draft.inputMethod)
            .put("input_method", draft.inputMethod)
        if (draft.inputMethod == "import") selectionData.put("imported", true)
        if (draft.startSurah != null && draft.startAyah != null) {
            selectionData.put("start_global", runCatching { com.mohammedsamir.halaqati.quran.QuranMetadata.globalAyah(draft.startSurah, draft.startAyah) }.getOrNull())
        }
        if (draft.endSurah != null && draft.endAyah != null) {
            selectionData.put("end_global", runCatching { com.mohammedsamir.halaqati.quran.QuranMetadata.globalAyah(draft.endSurah, draft.endAyah) }.getOrNull())
        }
        resolvedSmartPlanId?.let { selectionData.put("smart_plan_id", it) }
        resolvedSmartPlanPhaseId?.let { selectionData.put("smart_plan_phase_id", it) }
        draft.smartPlanType?.takeIf { it.isNotBlank() }?.let { selectionData.put("smart_plan_type", it) }
        draft.smartPlanDate?.takeIf { it.isNotBlank() }?.let { selectionData.put("smart_plan_date", it) }
        if (normalizedQcfLines.isNotEmpty()) selectionData.put("qcf_line_keys", JSONArray(normalizedQcfLines))
        draft.traversalDirection?.takeIf { it.isNotBlank() }?.let { selectionData.put("quran_traversal_direction", it) }
        if (draft.quranSegments.isNotEmpty()) selectionData.put("quran_segments", JSONArray(draft.quranSegments))
        // pages that went over the per-page limit on the mushaf: kept so the server (V7) grades the same way and an edit does not lose them
        if (draft.overLimitPages.isNotEmpty() || draft.mushafMarks != null) selectionData.put("over_limit_pages", JSONArray(draft.overLimitPages.distinct().sorted()))
        draft.mushafMarks?.let {
            require(draft.activityType != "tilawah" && com.mohammedsamir.halaqati.quran.MushafMarkJson.decode(it) != null) { "علامات المصحف غير صالحة" }
            selectionData.put("mushaf_marks_v1", JSONObject(it.toString()))
        }
        if (draft.selectedSurahs.isNotEmpty()) selectionData.put("selected_surahs", JSONArray(draft.selectedSurahs))
        if (draft.selectedJuz.isNotEmpty()) selectionData.put("selected_juz", JSONArray(draft.selectedJuz))
        draft.tilawahAssessment?.takeIf { draft.activityType == "tilawah" }?.let {
            selectionData.put("tilawah_assessment", JSONObject(it.toString()))
        }

        val obj = JSONObject()
            .put("id", id)
            .put("student_id", draft.studentId)
            .put("session_id", draft.sessionId)
            .put("activity_type", draft.activityType)
            .put("input_method", draft.inputMethod)
            .put("pages_count", actualPages)
            .put("ayahs_count", draft.ayahsCount)
            .put("surahs_count", draft.surahsCount)
            .put("mistakes", draft.mistakes)
            .put("prompts", draft.prompts)
            .put("evaluation", evaluation)
            // RC39: a recitation with no content has no safety (it used to be stored as 0 and dragged averages down).
            .put("safety_percentage", if (actualPages <= 0.0 && evaluation == "not_rated") JSONObject.NULL else safety)
            .put("penalty_units", penaltyUnits)
            .put("penalty_per_page", penaltyPerPage)
            .put("points", points)
            .put("scoring_version", if (draft.activityType == "tilawah") {
                if (draft.tilawahAssessment?.optInt("version") == 2) "TILAWAH_V2" else "TILAWAH_V1"
            } else "V7")
            .put("selection_data", selectionData)
        // RC15.2: tathbit recitations belong to the monthly plan, never to a phase. The server
        // trigger resolves plan_id from the session date, so no schema-dependent column is sent.
        if (draft.activityType != TrackActivityPolicy.TATHBIT) resolvedSmartPlanPhaseId?.let { obj.put("phase_id", it) }
        if (draft.notes.isNotBlank() || draft.tilawahAssessment?.optInt("version") == 2) obj.put("teacher_note", draft.notes)
        draft.startSurah?.let { obj.put("start_surah", it) }
        draft.startAyah?.let { obj.put("start_ayah", it) }
        draft.endSurah?.let { obj.put("end_surah", it) }
        draft.endAyah?.let { obj.put("end_ayah", it) }
        draft.startPage?.let { obj.put("start_page", it) }
        draft.endPage?.let { obj.put("end_page", it) }
        if (draft.selectedSurahs.isNotEmpty()) obj.put("selected_surahs", JSONArray(draft.selectedSurahs))
        store.load()?.userId?.let { obj.put("created_by", it) }

        val recitationDedupe = "recitation:${draft.sessionId}:${draft.studentId}:$id"
        // If this exact entry has an unsent earlier edit, preserve its server base rather than
        // replacing it with the optimistic local revision. A racing upload is rejected safely.
        val assessment = obj.optJSONObject("selection_data")?.optJSONObject("tilawah_assessment")
        if (assessment?.optInt("version") == 2) {
            val pending = queueSnapshot(2000).firstOrNull { it.dedupe == recitationDedupe }
            if (pending != null) {
                require(!pending.conflict && !pending.blocked) { "يوجد تعديل متعارض محفوظ؛ راجع مركز المزامنة أولًا" }
                val prior = pending.body?.let { JSONObject(it) }?.optJSONObject("selection_data")?.optJSONObject("tilawah_assessment")
                if (prior != null && prior.optString("revision") == assessment.optString("base_revision"))
                    assessment.put("base_revision", prior.opt("base_revision") ?: JSONObject.NULL)
            }
        }
        val mushaf = selectionData.optJSONObject("mushaf_marks_v1")
        if (mushaf != null) {
            val pending = queueSnapshot(2000).firstOrNull { it.dedupe == recitationDedupe }
            if (pending != null) {
                require(!pending.conflict && !pending.blocked) { "يوجد تعديل متعارض محفوظ؛ راجع مركز المزامنة أولًا" }
                val prior = pending.body?.let { JSONObject(it) }?.optJSONObject("selection_data")?.optJSONObject("mushaf_marks_v1")
                if (prior != null && prior.optString("revision") == mushaf.optString("base_revision"))
                    mushaf.put("base_revision", prior.opt("base_revision") ?: JSONObject.NULL)
            }
        }
        queued("POST", "/rest/v1/recitation_entries?on_conflict=id", obj, recitationDedupe,
            entityTable = "recitation_entries", entityId = id)
        val cachedRow = JSONObject(obj.toString()).put("created_at", draft.createdAt?.takeIf { it.isNotBlank() } ?: java.time.Instant.now().toString())
        upsertSessionScopedCache(CACHE_SESSION_RECITATIONS_PREFIX, draft.sessionId, cachedRow)
        upsertPlanRecitationCacheRow(cachedRow, draft.sessionId)
        invalidatePlanSnapshotMemory()
        return id
    }

    internal data class QuickSaveReceipt(
        val owner: String,
        val sessionId: String,
        val studentId: String,
        val recitationId: String?,
        val previousAttendance: String,
        val writes: List<OutboxEntity>,
        val previousWrites: List<OutboxEntity>,
    )

    /** Keep both optimistic rows and their durable outbox entries in one local transaction. */
    internal fun saveQuickMemorization(sessionId: String, studentId: String, status: String, draft: RecitationDraft?): QuickSaveReceipt {
        val owner = queueOwnerId()
        require((status == "present") == (draft != null))
        require(draft == null || (draft.sessionId == sessionId && draft.studentId == studentId &&
            !draft.clientId.isNullOrBlank() && !draft.smartPlanId.isNullOrBlank()))
        // Preparation can consult cached/network activity policy; never do it in a Room transaction.
        val normalized = draft?.let(::prepareRecitation)
        val planId = normalized?.let(::resolveRecitationPlanId)
        val attendanceKey = "attendance:$sessionId:$studentId"
        return synchronized(pushLock) {
            offlineDb.runInTransaction(java.util.concurrent.Callable {
                check(currentUserId() == owner) { "تغير الحساب أثناء الحفظ" }
                val outbox = offlineDb.outbox()
                val prior = outbox.byDedupe(owner, attendanceKey)
                check(prior == null || (prior.state == OutboxState.PENDING && prior.attempts == 0)) {
                    "توجد عملية حضور تحتاج مراجعة في مركز المزامنة"
                }
                val current = cache.get(owner, CACHE_SESSION_ATTENDANCE_PREFIX + sessionId)?.let(::JSONArray) ?: JSONArray()
                val previousAttendance = JSONArray()
                for (i in 0 until current.length()) {
                    current.optJSONObject(i)?.takeIf { it.optString("student_id") == studentId }?.let { previousAttendance.put(it) }
                }
                val recitationKey = normalized?.clientId?.let { "recitation:$sessionId:$studentId:$it" }
                check(recitationKey == null || outbox.byDedupe(owner, recitationKey) == null) { "سبق تسجيل هذه العملية" }
                if (normalized != null) {
                    val existing = recitationsForSession(sessionId, allowNetwork = false)[studentId].orEmpty()
                    val sameDuty = existing.any { row ->
                        row.smartPlanId == planId && row.smartPlanDate == normalized.smartPlanDate &&
                            row.activityType == normalized.activityType &&
                            if (normalized.qcfLineKeys.isNotEmpty()) row.qcfLineKeys.toSet() == normalized.qcfLineKeys.toSet()
                            else row.startPage == normalized.startPage && row.endPage == normalized.endPage &&
                                kotlin.math.abs(row.pages - normalized.pages) < .001
                    }
                    check(!sameDuty) { "هذا الورد مسجل بالفعل؛ استخدم نموذج التسميع الكامل للإضافة أو التعديل" }
                }
                saveAttendanceLocalFirst(sessionId, studentId, status, if (status == "excused") "غياب بعذر" else "")
                check(currentUserId() == owner) { "تغير الحساب أثناء الحفظ" }
                val recitationId = normalized?.let { saveRecitationNormalized(it, planId) }
                check(currentUserId() == owner) { "تغير الحساب أثناء الحفظ" }
                val writes = listOfNotNull(attendanceKey, recitationKey).map { key ->
                    checkNotNull(outbox.byDedupe(owner, key)) { "تعذر تثبيت عملية الحفظ محليًا" }
                }
                QuickSaveReceipt(owner, sessionId, studentId, recitationId, previousAttendance.toString(), writes, listOfNotNull(prior))
            })
        }
    }

    /** Never remove another edit or a write whose upload may have started. */
    internal fun undoPendingQuickSave(receipt: QuickSaveReceipt): Boolean {
        val owner = currentUserId() ?: return false
        if (receipt.owner != owner) return false
        return synchronized(pushLock) {
            val restored = offlineDb.runInTransaction(java.util.concurrent.Callable {
                if (currentUserId() != owner || !offlineDb.outbox().restoreQuickSave(owner, receipt.writes, receipt.previousWrites)) {
                    return@Callable false
                }
                val key = CACHE_SESSION_ATTENDANCE_PREFIX + receipt.sessionId
                cache.update(owner, key) { raw ->
                    val current = raw?.let(::JSONArray) ?: JSONArray()
                    val previous = JSONArray(receipt.previousAttendance)
                    val merged = JSONArray()
                    for (i in 0 until current.length()) {
                        current.optJSONObject(i)?.takeUnless { it.optString("student_id") == receipt.studentId }?.let { merged.put(it) }
                    }
                    for (i in 0 until previous.length()) merged.put(previous.getJSONObject(i))
                    merged.toString()
                }
                receipt.recitationId?.let {
                    removeSessionScopedCacheRow(CACHE_SESSION_RECITATIONS_PREFIX, receipt.sessionId, it)
                    removePlanRecitationCacheRow(it)
                }
                check(currentUserId() == owner) { "تغير الحساب أثناء التراجع" }
                true
            })
            if (restored) {
                invalidatePlanSnapshotMemory()
                signalLocalMutation()
            }
            restored
        }
    }

    /** RC9.3 historical recitation delete. The mutation is idempotent, removes the local
     * session cache row immediately after commit, and invalidates the derived Smart Plan state
     * so anchors/month/week totals are rebuilt from the remaining authoritative history. */
    fun deleteRecitation(sessionId: String, studentId: String, recitationId: String) {
        require(sessionId.isNotBlank()) { "معرّف الجلسة غير صالح" }
        require(studentId.isNotBlank()) { "معرّف الطالب غير صالح" }
        require(recitationId.isNotBlank()) { "معرّف التسميع غير صالح" }
        val owner = queueOwnerId()
        val discardedPendingPost = queue.discardPendingDedupesIfComplete(
            owner,
            listOf("recitation:$sessionId:$studentId:$recitationId"),
        )
        if (!discardedPendingPost) {
            queued(
                method = "DELETE",
                path = "/rest/v1/recitation_entries?id=eq.$recitationId",
                obj = null,
                dedupe = "recitation-delete:$sessionId:$studentId:$recitationId",
                entityTable = "recitation_entries",
                entityId = recitationId,
            )
        }
        removeSessionScopedCacheRow(CACHE_SESSION_RECITATIONS_PREFIX, sessionId, recitationId)
        removePlanRecitationCacheRow(recitationId)
        invalidatePlanSnapshotMemory()
    }

    private fun sardJuzCacheKey(studentId: String): String = "sard:juz:approvals:$studentId"

    /** Reads approved full-Juz Sard certifications for one student (cache-first with pending outbox overlay). */
    fun sardJuzApprovals(studentId: String, allowNetwork: Boolean = true): List<SardJuzApproval> {
        if (studentId.isBlank()) return emptyList()
        val owner = currentUserId()
        val key = sardJuzCacheKey(studentId)
        var arr = owner?.let { cache.get(it, key, maxAge = null) }?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (allowNetwork && online()) {
            val fresh = runCatching {
                withAuthRetry {
                    api.select(
                        "sard_juz_approvals",
                        "select=id,student_id,halaqa_id,juz,approved_on,note,approved_by" +
                            "&student_id=eq.$studentId&order=juz.asc&limit=30",
                    )
                }
            }.getOrNull()
            if (fresh != null) {
                arr = fresh
                if (owner != null) cache.put(owner, key, fresh.toString())
            }
        }
        val byJuz = linkedMapOf<Int, SardJuzApproval>()
        val source = arr ?: JSONArray()
        for (i in 0 until source.length()) {
            source.optJSONObject(i)?.let { SardJuzApproval.from(it) }?.let { byJuz[it.juz] = it }
        }
        if (owner != null) {
            queue.snapshot(owner, 400).forEach { item ->
                val d = item.dedupe.orEmpty()
                when {
                    d.startsWith("sard-juz-approve:$studentId:") -> {
                        val body = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
                        SardJuzApproval.from(body, pending = true)?.let { byJuz[it.juz] = it }
                    }
                    d.startsWith("sard-juz-revoke:$studentId:") -> {
                        val juz = d.substringAfterLast(':').toIntOrNull() ?: return@forEach
                        byJuz.remove(juz)
                    }
                }
            }
        }
        return byJuz.values.sortedBy { it.juz }
    }

    /** Approves a full Juz as completed in Sard (1-tap idempotent upsert, offline-safe). */
    fun approveSardJuz(
        studentId: String,
        halaqaId: String?,
        juz: Int,
        approvedOn: String,
        note: String? = null,
    ) {
        require(studentId.isNotBlank()) { "معرّف الطالب غير صالح" }
        require(juz in 1..30) { "رقم الجزء غير صالح" }
        val owner = queueOwnerId()
        queue.discardPendingDedupesIfComplete(owner, listOf("sard-juz-revoke:$studentId:$juz"))
        val cleanNote = note?.trim()?.takeIf { it.isNotBlank() }
        val payload = JSONObject()
            .put("student_id", studentId)
            .put("juz", juz)
            .put("approved_on", approvedOn)
            .put("approved_by", owner)
        if (!halaqaId.isNullOrBlank()) payload.put("halaqa_id", halaqaId)
        if (cleanNote != null) payload.put("note", cleanNote) else payload.put("note", JSONObject.NULL)
        queued(
            method = "POST",
            path = "/rest/v1/sard_juz_approvals?on_conflict=student_id,juz",
            obj = payload,
            dedupe = "sard-juz-approve:$studentId:$juz",
            entityTable = "sard_juz_approvals",
            entityId = "$studentId:$juz",
        )
        val key = sardJuzCacheKey(studentId)
        cache.update(owner, key) { raw ->
            val current = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()
            val next = JSONArray()
            for (i in 0 until current.length()) {
                val obj = current.optJSONObject(i) ?: continue
                if (obj.optInt("juz", 0) != juz) next.put(obj)
            }
            next.put(payload)
            next.toString()
        }
    }

    /** Revokes a previously approved full-Juz Sard certification (offline-safe). */
    fun revokeSardJuz(studentId: String, juz: Int) {
        require(studentId.isNotBlank()) { "معرّف الطالب غير صالح" }
        require(juz in 1..30) { "رقم الجزء غير صالح" }
        val owner = queueOwnerId()
        val cancelledPending = queue.discardPendingDedupesIfComplete(
            owner,
            listOf("sard-juz-approve:$studentId:$juz"),
        )
        if (!cancelledPending) {
            queued(
                method = "DELETE",
                path = "/rest/v1/sard_juz_approvals?student_id=eq.$studentId&juz=eq.$juz",
                obj = null,
                dedupe = "sard-juz-revoke:$studentId:$juz",
                entityTable = "sard_juz_approvals",
                entityId = "$studentId:$juz",
            )
        }
        val key = sardJuzCacheKey(studentId)
        cache.update(owner, key) { raw ->
            val current = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return@update null
            val next = JSONArray()
            for (i in 0 until current.length()) {
                val obj = current.optJSONObject(i) ?: continue
                if (obj.optInt("juz", 0) != juz) next.put(obj)
            }
            next.toString()
        }
    }

    /** RC9.2 roster Undo for a newly-created recitation. Synced historical entries are edited,
     * never destructively recreated. */
    fun undoPendingRecitation(sessionId: String, studentId: String, recitationId: String): Boolean {
        val owner = currentUserId() ?: return false
        if (recitationId.isBlank()) return false
        val dedupe = "recitation:$sessionId:$studentId:$recitationId"
        val discarded = queue.discardPendingDedupesIfComplete(owner, listOf(dedupe))
        if (discarded) {
            removeSessionScopedCacheRow(CACHE_SESSION_RECITATIONS_PREFIX, sessionId, recitationId)
            removePlanRecitationCacheRow(recitationId)
            invalidatePlanSnapshotMemory()
        }
        return discarded
    }

    fun currentUserId(): String? = if (signingOut) null else AccountAccessPolicy.visibleOwner(sessionAccountId(), _observedProfile.value)

    fun pendingQueueSize(): Int = currentUserId()?.let { queue.size(it) } ?: 0
    fun blockedQueueSize(): Int = currentUserId()?.let { queue.blockedSize(it) } ?: 0
    fun conflictQueueSize(): Int = currentUserId()?.let { queue.conflictSize(it) } ?: 0

    /** RC31: minutes the oldest unsent change has been waiting (0 when nothing waits). Reads Room: call off the main thread. */
    fun oldestPendingMinutes(): Int =
        currentUserId()?.let { queue.oldestPendingAt(it) }
            ?.let { ((System.currentTimeMillis() - it) / 60_000L).toInt().coerceAtLeast(0) } ?: 0

    /** RC15: read-only tathbit consistency report (server view). Empty when offline or not migrated. */
    fun tathbitConsistencyIssues(): List<String> {
        if (!online()) return emptyList()
        val arr = runCatching { withAuthRetry { api.select("rc15_tathbit_consistency_issues", "select=issue,record_id,value&limit=200") } }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val row = arr.optJSONObject(i) ?: return@mapNotNull null
            val label = when (row.optString("issue")) {
                "tathbit_student_non_tathbit_plan" -> "طالب تثبيت لديه خطة ${row.optString("value")}"
                "tathbit_plan_non_tathbit_phase" -> "خطة تثبيت فيها مرحلة ${row.optString("value")}"
                "general_student_tathbit_plan" -> "طالب حفظ عام لديه خطة تثبيت"
                else -> row.optString("issue")
            }
            "$label · ${row.optString("record_id").take(8)}"
        }
    }

    /** RC15: atomic plan + phases + states through one server transaction (RLS still enforced). */
    fun createSmartPlanBundle(plan: JSONObject, phases: JSONArray, states: JSONArray = JSONArray()): String {
        val clean = SyncErrorRules.sanitizeSmartPlan(plan) { studentTrackOf(it) }
        val planId = clean.optString("id").ifBlank { UUID.randomUUID().toString().also { clean.put("id", it) } }
        val owner = queueOwnerId()
        val normalizedPhases = JSONArray()
        val phaseIds = mutableSetOf<String>()
        for (index in 0 until phases.length()) {
            val phase = JSONObject(phases.getJSONObject(index).toString()).put("plan_id", planId)
            val id = phase.optString("id")
            require(id.isNotBlank() && phaseIds.add(id)) { "معرف مرحلة الخطة مفقود أو مكرر" }
            normalizedPhases.put(phase)
        }
        val normalizedStates = JSONArray()
        val stateKeys = mutableSetOf<Pair<String, String>>()
        for (index in 0 until states.length()) {
            val state = JSONObject(states.getJSONObject(index).toString())
            val phaseId = state.optString("phase_id")
            val studentId = state.optString("student_id")
            require(phaseId in phaseIds && studentId.isNotBlank() && stateKeys.add(phaseId to studentId)) { "حالة مرحلة غير صالحة" }
            normalizedStates.put(state)
        }
        val args = JSONObject().put("p_plan", clean).put("p_phases", normalizedPhases).put("p_states", normalizedStates)
        // Preserve the same durable server RPC. No network I/O under a Room transaction.
        // If a projection was never fetched, leave it missing rather than claiming complete evidence.
        synchronized(pushLock) {
            offlineDb.runInTransaction(Runnable {
                check(currentUserId() == owner) { "تغير حساب المستخدم" }
                val dedupe = "smart-plan-bundle:$planId"
                val existing = queue.snapshot(owner, 1501)
                check(existing.size <= 1500) { "توجد عمليات محلية كثيرة لم تكتمل" }
                val pending = existing.firstOrNull { it.dedupe == dedupe }
                if (pending != null) {
                    check(!pending.blocked && !pending.conflict && pending.body == args.toString()) { "توجد عملية خطة محفوظة تتطلب المراجعة" }
                } else queue.add(owner, "POST", "/rest/v1/rpc/rc15_create_smart_plan_bundle", args.toString(), dedupe)
                if (cache.get(owner, CACHE_PLANS) != null) upsertPlanCache(owner, planId, clean)
                if (cache.get(owner, CACHE_PLAN_PHASES) != null) {
                    for (index in 0 until normalizedPhases.length()) upsertJsonArrayCache(owner, CACHE_PLAN_PHASES, normalizedPhases.getJSONObject(index))
                }
                if (cache.get(owner, CACHE_PLAN_PHASE_STATES) != null) {
                    cache.update(owner, CACHE_PLAN_PHASE_STATES) { raw ->
                        val merged = linkedMapOf<Pair<String, String>, JSONObject>()
                        val current = JSONArray(requireNotNull(raw))
                        for (index in 0 until current.length()) {
                            val row = current.getJSONObject(index)
                            merged[row.optString("phase_id") to row.optString("student_id")] = row
                        }
                        for (index in 0 until normalizedStates.length()) {
                            val state = normalizedStates.getJSONObject(index)
                            val key = state.optString("phase_id") to state.optString("student_id")
                            if (key !in merged) merged[key] = state
                        }
                        JSONArray().apply { merged.values.forEach { put(it) } }.toString()
                    }
                }
                check(currentUserId() == owner) { "تغير حساب المستخدم" }
            })
        }
        invalidatePlanSnapshotMemory()
        signalLocalMutation()
        scheduleSync()
        if (online()) runCatching { AppGraph.connectivity.requestImmediateSync() }
        return planId
    }

    /** Fail closed until the server explicitly advertises the exact approval contract.
     * Keep the last successful check account-bound for offline use, not a permanent client flag. */
    fun khatmApprovalAvailable(): Boolean {
        val owner = currentUserId() ?: return false
        if (cachedProfile()?.role !in setOf(UserRole.ADMIN, UserRole.TEACHER, UserRole.SUPERVISOR)) return false
        val key = "stability:khatm:v1:enabled"
        if (!online()) return cache.get(owner, key, maxAge = Duration.ofHours(24)) == "true"
        return api.withExpectedAccount(owner) {
            val response = try {
                rpcObject(withAuthRetry { api.rpc("rc_stability_khatm_capabilities") })
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { JSONObject() }
            val enabled = response.optInt("version") == 1 && response.optBoolean("enabled")
            requireVisibleOwner(owner)
            cache.put(owner, key, enabled.toString())
            cache.put(owner, "stability:khatm:v1:transition-only", (enabled && response.optBoolean("transition_only")).toString())
            enabled
        }
    }

    /** New optional path, advertised independently so existing v1 servers keep working. */
    fun khatmTransitionOnlyAvailable(): Boolean {
        val owner = currentUserId() ?: return false
        if (!khatmApprovalAvailable()) return false
        requireVisibleOwner(owner)
        return cache.get(owner, "stability:khatm:v1:transition-only", maxAge = Duration.ofHours(24)) == "true"
    }

    /** Approve the track transition without inventing a plan or applying optimistic track changes. */
    fun requestKhatmTransition(studentId: String, requestId: String, reason: String) {
        val owner = queueOwnerId()
        require(khatmTransitionOnlyAvailable()) { "تأجيل إعداد خطة التثبيت غير مفعّل على الخادم بعد" }
        require(cachedProfile()?.role in setOf(UserRole.ADMIN, UserRole.TEACHER, UserRole.SUPERVISOR)) { "صلاحية اعتماد الختم غير متاحة" }
        require(studentTrackOf(studentId) == "general_hifz") { "تغير مسار الطالب؛ حدّث البيانات" }
        require(UUID.fromString(requestId).toString() == requestId && UUID.fromString(studentId).toString() == studentId)
        require(reason.isNotBlank() && reason.length <= 1000)
        val args = JSONObject().put("p_student_id", studentId).put("p_request_id", requestId).put("p_reason", reason.trim())
        synchronized(pushLock) {
            withOperationalQueue(owner) {
                val dedupe = "khatm:$studentId"
                val existing = offlineDb.outbox().byDedupe(owner, dedupe)
                check(existing == null || existing.body == args.toString()) { "يوجد طلب ختم محفوظ؛ راجعه في مركز المزامنة" }
                if (existing == null) queue.add(owner, "POST", "/rest/v1/rpc/rc_stability_approve_khatm_transition", args.toString(), dedupe, preserveExisting = true)
            }
        }
        signalLocalMutation()
        scheduleSync()
        if (online()) runCatching { AppGraph.connectivity.requestImmediateSync() }
    }

    /** Never change the local track before the server's idempotent approval is acknowledged. */
    fun requestKhatmApproval(studentId: String, requestId: String, expectedTrack: String,
        surah: Int, ayah: Int, route: String, pages: Double, continuous: Boolean,
        reason: String, weekdays: Set<Int>) {
        val owner = queueOwnerId()
        require(khatmApprovalAvailable()) { "اعتماد الختم غير مفعّل على الخادم بعد" }
        require(cachedProfile()?.role in setOf(UserRole.ADMIN, UserRole.TEACHER, UserRole.SUPERVISOR)) { "صلاحية اعتماد الختم غير متاحة" }
        require(expectedTrack in setOf("general_hifz", "tathbit") && studentTrackOf(studentId) == expectedTrack) { "تغير مسار الطالب؛ حدّث البيانات" }
        require(UUID.fromString(requestId).toString() == requestId && UUID.fromString(studentId).toString() == studentId)
        QuranMetadata.globalAyah(surah, ayah)
        require(route in setOf("forward_surahs_forward_ayahs","reverse_surahs_forward_ayahs") && pages.isFinite() && pages > 0 && pages <= 604)
        require(reason.isNotBlank() && reason.length <= 1000 && weekdays.isNotEmpty() && weekdays.all { it in 0..6 })
        val args = JSONObject().put("p_student_id",studentId).put("p_request_id",requestId)
            .put("p_expected_track",expectedTrack).put("p_start_surah",surah).put("p_start_ayah",ayah)
            .put("p_route",route).put("p_target_pages",pages).put("p_continuous",continuous)
            .put("p_reason",reason.trim()).put("p_schedule",JSONArray(weekdays.sorted()))
        synchronized(pushLock) {
            withOperationalQueue(owner) {
                val dedupe = "khatm:$studentId"
                val existing = offlineDb.outbox().byDedupe(owner,dedupe)
                check(existing == null || existing.body == args.toString()) { "يوجد طلب ختم محفوظ؛ راجعه في مركز المزامنة" }
                if (existing == null) queue.add(owner,"POST","/rest/v1/rpc/rc_stability_approve_khatm",args.toString(),dedupe,preserveExisting=true)
            }
        }
        signalLocalMutation()
        scheduleSync()
        if (online()) runCatching { AppGraph.connectivity.requestImmediateSync() }
    }

    fun queueSnapshot(limit: Int = 200): List<OfflineQueue.SnapshotItem> =
        currentUserId()?.let { queue.snapshot(it, limit) } ?: emptyList()

    fun sessionQueueSnapshot(sessionId: String): List<OfflineQueue.SnapshotItem> =
        PerfLog.time("session: outbox-query") {
            currentUserId()?.let { queue.sessionSnapshot(it, sessionId) } ?: emptyList()
        }

    internal data class BlockedRecitationPreview(
        val sessionId: String, val studentId: String, val sessionLabel: String?, val studentName: String?,
        val localRevision: String?, val baseRevision: String?, val serverRevision: String?, val reason: String,
    )

    /** Read-only review for the exact account and durable item; never rebase or discard it. */
    internal fun blockedRecitationPreview(id: Long): BlockedRecitationPreview? {
        val owner = currentUserId() ?: return null
        val item = queue.item(id, owner) ?: return null
        if (item.state != OutboxState.BLOCKED || item.entityTable != "recitation_entries" ||
            !MushafRetryRules.requiresIndividualReview(item.body, item.lastError)) return null
        val payload = runCatching { JSONObject(item.body.orEmpty()) }.getOrNull() ?: return null
        val rid = payload.optString("id").ifBlank { item.entityId.orEmpty() }
        val sessionId = payload.optString("session_id")
        val studentId = payload.optString("student_id")
        val session = cachedSessions(owner, includeArchived = true)?.firstOrNull { it.id == sessionId }
        val studentName = offlineDb.students().all(owner).firstOrNull { it.id == studentId }?.fullName
        val localSelection = payload.optJSONObject("selection_data")
        val local = localSelection?.optJSONObject("mushaf_marks_v1") ?: localSelection?.optJSONObject("tilawah_assessment")
        val server = if (online() && runCatching { UUID.fromString(rid) }.isSuccess && verifyOperationalSync(owner)) {
            try {
                api.withExpectedAccount(owner) {
                    withAuthRetry { api.select("recitation_entries", "select=id,student_id,session_id,activity_type,selection_data&id=eq.$rid&limit=1").optJSONObject(0) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { null }
        } else null
        if (currentUserId() != owner || queue.item(id, owner) != item) return null
        val sameScope = server?.optString("student_id") == studentId && server?.optString("session_id") == sessionId
        val remoteSelection = server?.takeIf { sameScope }?.optJSONObject("selection_data")
        val remote = remoteSelection?.optJSONObject("mushaf_marks_v1") ?: remoteSelection?.optJSONObject("tilawah_assessment")
        fun rev(value: JSONObject?, key: String) = value?.optString(key)?.takeIf { it.isNotBlank() && it != "null" }
        val reason = when {
            !sameScope -> "تعذر التحقق من نفس السجل في الخادم؛ لا يمكن استبداله أو إعادة إنشائه بأمان."
            MushafRetryRules.hasMarks(item.body) -> MushafRetryRules.refusal(payload, server, item.method)
                ?: "تطابق أساس المراجعة؛ إعادة المحاولة اليدوية سترسل نفس البيانات دون تغيير. إذا رفض الخادم المحتوى فستبقى محفوظة."
            else -> "يحتاج التقييم إلى مراجعة يدوية؛ لن يُعاد رفعه تلقائيًا."
        }
        val errorReason = when {
            item.lastError.orEmpty().contains("22023") -> "رفض الخادم محتوى التسميع (22023). "
            item.lastError.orEmpty().contains("PT409") -> "تعارض نسخة التسميع (PT409). "
            else -> ""
        }
        return BlockedRecitationPreview(sessionId, studentId, session?.let { "${it.date} · ${it.title.ifBlank { it.type }}" },
            studentName, rev(local, "revision"), rev(local, "base_revision"), rev(remote, "revision"), errorReason + reason)
    }

    /** Marked recitations must retry the identical revision, never synthesize a new base. */
    fun retryBlockedQueueItem(id: Long): String? {
        val owner = currentUserId() ?: return "الجلسة غير صالحة"
        return synchronized(pushLock) {
            val item = queue.item(id, owner) ?: return@synchronized "العملية لم تعد موجودة"
            if (item.state != OutboxState.BLOCKED) return@synchronized "لم تعد العملية متوقفة؛ راجع حالتها الحالية"
            if (item.entityTable == "recitation_entries" && MushafRetryRules.requiresIndividualReview(item.body, item.lastError)) {
                if (!MushafRetryRules.hasMarks(item.body))
                    return@synchronized "تحتاج نسخة التسميع أو التقييم إلى مراجعة يدوية؛ بقيت العملية الأصلية محفوظة"
                if (!verifyOperationalSync(owner)) return@synchronized "تعذر التحقق من الحساب والاتصال؛ بقي التسميع محفوظًا"
                val payload = runCatching { JSONObject(item.body.orEmpty()) }.getOrNull()
                    ?: return@synchronized "بيانات التسميع غير قابلة للقراءة؛ بقيت محفوظة"
                val rid = payload.optString("id").ifBlank { item.entityId.orEmpty() }
                if (!runCatching { UUID.fromString(rid) }.isSuccess) return@synchronized "معرّف التسميع غير صالح؛ بقي محفوظًا"
                val server = try {
                    api.withExpectedAccount(owner) {
                        withAuthRetry { api.select("recitation_entries", "select=id,student_id,session_id,activity_type,selection_data&id=eq.$rid&limit=1").optJSONObject(0) }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { return@synchronized "تعذر قراءة نسخة الخادم؛ بقي التسميع محفوظًا" }
                val refusal = MushafRetryRules.refusal(payload, server, item.method)
                if (refusal != null) return@synchronized refusal
                if (queue.item(id, owner) != item) return@synchronized "تغيرت العملية المحلية؛ راجعها مجددًا"
            }
            withOperationalQueue(owner) {
                if (item.path == StudentLifecycleRules.PATH) invalidatePlanSnapshotMemory()
                queue.retryBlocked(id, owner); signalLocalMutation()
            }
            null
        }
    }
    fun discardQueueItem(id: Long) { currentUserId()?.let { owner -> withOperationalQueue(owner) {
        if (queue.item(id, owner)?.path == StudentLifecycleRules.PATH) invalidatePlanSnapshotMemory()
        queue.discard(id, owner); signalLocalMutation()
    } } }

    fun retryAllBlockedQueueItems() {
        val owner = currentUserId() ?: return
        withOperationalQueue(owner) {
            queue.snapshot(owner, 1000).filter { it.blocked && !it.conflict && !(it.entityTable == "recitation_entries" && MushafRetryRules.requiresIndividualReview(it.body, it.lastError)) }.forEach { queue.retryBlocked(it.id, owner) }
        }
        invalidatePlanSnapshotMemory()
        signalLocalMutation()
        scheduleSync()
    }

    fun resolveConflictUseLocal(id: Long) {
        val owner = currentUserId() ?: return
        withOperationalQueue(owner) {
            // A stale status/plan revision must be reselected, not forced against a new server state.
            if (queue.item(id, owner)?.path == StudentLifecycleRules.PATH) return
            queue.forceLocal(id, owner)
        }
        signalLocalMutation()
        scheduleSync()
    }

    fun resolveConflictUseServer(id: Long) {
        val owner = currentUserId() ?: return
        withOperationalQueue(owner) {
        val item = queue.item(id, owner) ?: return
        val server = item.serverJson?.let { runCatching { JSONObject(it) }.getOrNull() }
        val entityId = item.entityId
        if (item.entityTable == "students" && !entityId.isNullOrBlank()) {
            if (server != null) upsertStudentLocal(owner, server, dirty = false)
            else offlineDb.students().deleteAny(owner, entityId)
            cache.put(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
        }
        if (item.path == StudentLifecycleRules.PATH) invalidatePlanSnapshotMemory()
        queue.discard(id, owner)
        signalLocalMutation()
        }
    }

    private fun fetchServerStudent(id: String): JSONObject? = withAuthRetry {
        api.select("students", "select=*&id=eq.$id&limit=1")
    }.optJSONObject(0)

    private fun detectConflict(owner: String, item: OfflineQueue.Item): Boolean {
        if (item.method !in setOf("PATCH", "PUT", "DELETE") || item.forceLocal || item.entityTable != "students" || item.entityId.isNullOrBlank() || item.baseUpdatedAt.isNullOrBlank()) return false
        val server = fetchServerStudent(item.entityId)
        val serverUpdated = server?.optString("updated_at")?.ifBlank { null }
        if (!ConflictRules.changedSinceBase(item.baseUpdatedAt, serverUpdated)) return false
        withOperationalQueue(owner) {
            queue.markConflict(
                item.id, owner,
                "تعارض: نسخة الخادم تغيّرت بعد بدء تعديلك. اختر اعتماد تعديلي أو اعتماد نسخة الخادم.",
                server?.toString(),
            )
        }
        return true
    }

    /**
     * RC8.6 V3 migration: older builds queued four mutations for one session deletion.
     * The live database uses ON DELETE CASCADE, so if the parent session delete is pending,
     * the three child deletes are redundant. Compact them before upload so existing devices
     * immediately benefit from the one-request path after upgrading.
     */
    private fun serverSessionHasData(sessionId: String): Boolean =
        listOf("recitation_entries", "attendance_records", "student_daily_notes").any { table ->
            api.select(table, "select=id&session_id=eq.$sessionId&limit=1").length() > 0
        }

    private fun compactLegacySessionDeletes(
        owner: String,
        snapshot: List<OfflineQueue.SnapshotItem> = queue.snapshot(owner, 2_000),
    ): Boolean {
        if (snapshot.none { it.dedupe?.startsWith("session-delete:") == true }) return false
        val parentIds = snapshot.asSequence()
            .mapNotNull { item -> item.dedupe?.takeIf { it.startsWith("session-delete:") }?.substringAfter("session-delete:") }
            .filter(String::isNotBlank)
            .toSet()
        if (parentIds.isEmpty()) return false
        val obsoletePrefixes = listOf("session-recitation-delete:", "session-attendance-delete:", "session-notes-delete:")
        var discarded = false
        snapshot.forEach { item ->
            val dedupe = item.dedupe.orEmpty()
            val obsolete = obsoletePrefixes.any { prefix ->
                dedupe.startsWith(prefix) && dedupe.substringAfter(prefix) in parentIds
            }
            if (obsolete && !item.blocked) {
                queue.discard(item.id, owner)
                discarded = true
            }
        }
        return discarded
    }

    private fun backgroundRefreshDue(owner: String, minimumAgeMs: Long = 120_000L): Boolean {
        val last = offlineDb.syncMeta().get(owner)?.lastPullAt ?: return true
        return System.currentTimeMillis() - last >= minimumAgeMs
    }

    private fun repairLegacyStudentSchemaQueue(
        owner: String,
        snapshot: List<OfflineQueue.SnapshotItem> = queue.snapshot(owner, 2_000),
    ): Boolean {
        var changed = false
        snapshot.forEach { item ->
            if (!item.path.contains("/rest/v1/students")) return@forEach
            val raw = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
            if (!StudentSchemaContract.containsUnsupported(raw)) return@forEach
            val clean = StudentSchemaContract.sanitize(raw)
            val entityId = item.entityId ?: clean.optString("id").takeIf { it.isNotBlank() }
            queue.add(
                ownerUserId = owner,
                method = item.method,
                path = item.path,
                body = clean.toString(),
                dedupe = item.dedupe,
                baseUpdatedAt = item.baseUpdatedAt,
                entityTable = "students",
                entityId = entityId,
            )
            changed = true
        }
        return changed
    }

    /**
     * RC17.1 BUILD FIX 2 migration for devices that already queued/blocked a smart-plan edit
     * containing parent_plan_id/student_id/category_id as the literal string "null".
     * Replacing the same dedupe atomically resets the row to pending with a sanitized JSON null,
     * so the user does not need to delete the operation or recreate the plan.
     */
    private fun repairLegacySmartPlanUuidQueue(
        owner: String,
        snapshot: List<OfflineQueue.SnapshotItem> = queue.snapshot(owner, 2_000),
    ): Boolean {
        var changed = false
        snapshot.forEach { item ->
            if (item.entityTable != "smart_plans" && !item.path.contains("/rest/v1/smart_plans")) return@forEach
            if (item.method == "DELETE") return@forEach
            val raw = item.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@forEach
            val clean = SyncErrorRules.sanitizeSmartPlan(raw) { studentTrackOf(it) }
            val pathId = Regex("""(?:\?|&)id=eq\.([^&]+)""").find(item.path)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            val entityId = item.entityId ?: pathId ?: clean.optString("id").takeIf { it.isNotBlank() }
            val bodyChanged = clean.toString() != raw.toString()
            val metadataChanged = entityId != item.entityId
            if (!bodyChanged && !metadataChanged) return@forEach
            queue.add(
                ownerUserId = owner,
                method = item.method,
                path = item.path,
                body = clean.toString(),
                dedupe = item.dedupe,
                baseUpdatedAt = item.baseUpdatedAt,
                entityTable = "smart_plans",
                entityId = entityId,
            )
            changed = true
        }
        return changed
    }

    /** RC25 (admin): sessions removed from the server that can still be restored from their snapshot. */
    fun deletedSessionSnapshots(): List<JSONObject> {
        val rows = withAuthRetry {
            api.select(
                "deleted_session_snapshots",
                "select=id,session_id,deleted_at,restored_at,session_row,recitation_entries,attendance_records,student_daily_notes" +
                    "&order=deleted_at.desc&limit=100",
            )
        }
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
    }

    /** RC25 (admin): one-tap restore through the security-definer RPC rc25_restore_deleted_session. */
    fun restoreDeletedSession(snapshotId: String): String {
        val raw = withAuthRetry { api.rpc("rc25_restore_deleted_session", JSONObject().put("p_snapshot_id", snapshotId)) }
        runCatching { refreshSessions(includeArchived = true) }
        invalidateSessionDerivedCaches()
        return raw
    }

    private val sessionChildTables = listOf("recitation_entries", "attendance_records", "student_daily_notes")

    private fun executeIndependentChildWrite(
        owner: String,
        item: OfflineQueue.Item,
        parsed: JSONObject?,
        emitLocalSignals: Boolean,
        sessionDateLookup: ((String) -> String?)? = null,
        httpCounter: java.util.concurrent.atomic.AtomicInteger? = null,
    ): Pair<Boolean, Boolean> {
        // Returns (pushed, recitationAcked)
        var recitationAck: JSONObject? = null
        val body = item.body
        if (item.method == "POST_IF_ABSENT" && item.path == "/rest/v1/attendance_records?on_conflict=session_id,student_id" && parsed != null) {
            val sid = parsed.optString("session_id")
            val student = parsed.optString("student_id")
            httpCounter?.incrementAndGet()
            withAuthRetry { api.raw(item.method, item.path, body) }
            httpCounter?.incrementAndGet()
            val actual = withAuthRetry {
                api.select("attendance_records", "select=id,session_id,student_id,status,excuse_reason,arrival_minutes_late&session_id=eq.$sid&student_id=eq.$student&limit=1")
            }.optJSONObject(0) ?: throw SupabaseException("لم يؤكد الخادم حالة الحضور", status = 403, sqlState = "42501")
            withOperationalQueue(owner) {
                offlineDb.runInTransaction(Runnable {
                    val key = "attendance:$sid:$student"
                    if (currentUserId() == owner && offlineDb.outbox().byDedupe(owner, key)?.id == item.id) {
                        cache.update(owner, CACHE_SESSION_ATTENDANCE_PREFIX + sid) { raw ->
                            val previous = raw?.let(::JSONArray) ?: JSONArray()
                            val merged = JSONArray()
                            for (i in 0 until previous.length()) {
                                previous.optJSONObject(i)?.takeUnless { it.optString("student_id") == student }?.let { merged.put(it) }
                            }
                            merged.put(actual).toString()
                        }
                    }
                    queue.done(item.id, owner)
                })
            }
        } else if (item.path == "/rest/v1/rpc/rc_save_education_score_v12" && parsed != null) {
            httpCounter?.incrementAndGet()
            val ack = rpcObject(withAuthRetry { api.raw(item.method, item.path, body) })
            val actual = ack.optInt("score")
            check(ack.optBoolean("ok") && actual in 1..5) { "لم يؤكد الخادم حفظ التقييم" }
            val sid = parsed.optString("p_session_id")
            val student = parsed.optString("p_student_id")
            val metric = parsed.optString("p_metric")
            withOperationalQueue(owner) {
                offlineDb.runInTransaction(Runnable {
                    requireVisibleOwner(owner)
                    upsertSessionScopedCache(CACHE_EDUCATION_PREFIX, sid, JSONObject()
                        .put("id", "$student:$metric").put("session_id", sid).put("student_id", student)
                        .put("metric", metric).put("score", actual), owner = owner)
                    queue.done(item.id, owner)
                })
            }
        } else {
            val isRecitation = item.entityTable == "recitation_entries" &&
                item.path.substringBefore('?') == "/rest/v1/recitation_entries"
            val recitationId = if (isRecitation) parsed?.optString("id")?.takeIf { it.isNotBlank() }
                ?: Regex("(?:[?&])id=eq\\.([^&]+)").find(item.path)?.groupValues?.getOrNull(1) else null
            val expectedId = recitationId ?: MutationAcknowledgementRules.expectedPatchId(item.method, item.path)
            val writePath = if (recitationId != null && item.method != "DELETE") item.path +
                (if ('?' in item.path) "&" else "?") + "select=id,session_id,student_id,phase_id,plan_id,activity_type,input_method,start_surah,start_ayah,end_surah,end_ayah,start_page,end_page,pages_count,evaluation,mistakes,prompts,selection_data,created_at"
                else item.path
            httpCounter?.incrementAndGet()
            val response = withAuthRetry { api.raw(item.method, writePath, body, confirmRow = expectedId != null) }
            if (expectedId != null && !MutationAcknowledgementRules.confirmed(expectedId, response)) {
                throw SupabaseException("لم يؤكد الخادم تعديل السجل؛ بقيت العملية محفوظة للمراجعة", status = 403, sqlState = "42501")
            }
            if (recitationId != null) {
                val row = JSONArray(response).getJSONObject(0)
                val prior = cache.get(owner, "mobile-delta:v1:plan_recitations:row:$recitationId")
                    ?.let { runCatching { MobileDeltaJson.row(JSONObject(it)).value }.getOrNull() }
                val sid = row.optString("session_id").takeIf { it.isNotBlank() } ?: prior?.optString("session_id")
                    ?: parsed?.optString("session_id").orEmpty()
                val date = (if (sessionDateLookup != null) sessionDateLookup(sid)
                    else cachedSessions(owner, maxAge = null, includeArchived = true).orEmpty().firstOrNull { it.id == sid }?.date)
                    ?: prior?.optJSONObject("sessions")?.optString("session_date").orEmpty()
                recitationAck = JSONObject().put("id", recitationId).put("deleted", item.method == "DELETE")
                    .put("date", date).put("session_id", sid).put("row", row)
            }
            requireVisibleOwner(owner)
            withOperationalQueue(owner) {
                offlineDb.runInTransaction(Runnable {
                    requireVisibleOwner(owner)
                    recitationAck?.let { ack -> cache.storePlanAck(owner, ack.getString("id"), ack) }
                    queue.done(item.id, owner)
                })
            }
        }
        if (emitLocalSignals) {
            if (recitationAck != null) invalidatePlanSnapshotMemory()
            signalLocalMutation()
        }
        return true to (recitationAck != null)
    }


    fun flushQueue(): Int {
        if (!online()) return 0
        val owner = sessionAccountId() ?: return 0
        if (!verifyOperationalSync(owner)) return 0
        return synchronized(pushLock) {
            api.withExpectedAccount(owner) { flushQueueForOwner(owner) }
        }
    }

    private fun flushQueueForOwner(owner: String): Int {
        val flushStartedAt = System.nanoTime()
        val httpMark = RequestStats.global.mark()
        val dispatchedHttpRequests = java.util.concurrent.atomic.AtomicInteger(0)
        var parallelItemCount = 0
        var sequentialItemCount = 0
        // Gate legacy migration scans to once per owner per app session and reuse a single snapshot
        // for both compaction and RC15 parent/child blocking checks (re-reading only if mutated).
        val blockedSnapshot = withOperationalQueue(owner) {
            val preFlushSnapshot = queue.snapshot(owner, 2_000)
            val snapshotMutated = if (owner !in legacyQueueRepairedOwners) {
                val studentRepaired = repairLegacyStudentSchemaQueue(owner, preFlushSnapshot)
                val planRepaired = repairLegacySmartPlanUuidQueue(owner, preFlushSnapshot)
                val deleteCompacted = compactLegacySessionDeletes(owner, preFlushSnapshot)
                if (preFlushSnapshot.size < 2_000) legacyQueueRepairedOwners.add(owner)
                studentRepaired || planRepaired || deleteCompacted
            } else {
                compactLegacySessionDeletes(owner, preFlushSnapshot)
            }
            (if (snapshotMutated) queue.snapshot(owner, 2_000) else preFlushSnapshot).filter { it.blocked }
        }
        var pushed = 0
        var flushMutated = false
        var flushRecitationAcked = false
        val sessionsDateMemo = java.util.concurrent.atomic.AtomicReference<Map<String, String>?>(null)
        val sessionsDateLock = Any()
        fun sessionDateFor(sessionId: String): String? {
            if (sessionId.isBlank()) return null
            val cached = sessionsDateMemo.get() ?: synchronized(sessionsDateLock) {
                sessionsDateMemo.get() ?: cachedSessions(owner, maxAge = null, includeArchived = true)
                    .orEmpty()
                    .associate { it.id to it.date }
                    .also { sessionsDateMemo.set(it) }
            }
            return cached[sessionId]
        }
        // RC15 parent/child gating: a phase is never sent when its plan failed, and a phase
        // state is never sent when its phase failed. Blocked parents from earlier runs count too.
        val failedPlanIds = blockedSnapshot.filter { it.entityTable == "smart_plans" }.mapNotNull { it.entityId }.toMutableSet()
        val failedPhaseIds = blockedSnapshot.filter { it.entityTable == "smart_plan_phases" }.mapNotNull { it.entityId }.toMutableSet()
        val failedSessionIds = blockedSnapshot.filter { it.entityTable == "sessions" && it.method == "POST" }.mapNotNull { it.entityId }.toMutableSet()
        val queuePage = queue.all(owner)
        val pendingSessionCreates = queuePage.filter { it.entityTable == "sessions" && it.method == "POST" }.mapNotNull { it.entityId }.toMutableSet()
        val processedCompetition = hashSetOf<Long>()
        var queueIndex = 0
        return runSyncFlushEnvelope(
            inFlightCounter = _inFlightSyncFlushes,
            hasWork = queuePage.isNotEmpty(),
            bumpStartEpoch = { _localMutationEpoch.value = _localMutationEpoch.value + 1L },
            onFinallyBeforeRelease = {
                // Emit once per flush wave (even on mid-flush failure/exception) BEFORE releasing
                // _inFlightSyncFlushes so no report can ever observe post-flush empty queue with stale memos/epoch.
                if (flushRecitationAcked || pushed > 0) invalidatePlanSnapshotMemory()
                if (flushMutated) signalLocalMutation()
                val flushMs = (System.nanoTime() - flushStartedAt) / 1_000_000L
                val httpCount = RequestStats.global.requestsSince(httpMark).takeIf { it > 0 } ?: dispatchedHttpRequests.get()
                PerfLog.record("sync: flush pushed=$pushed seq=$sequentialItemCount par=$parallelItemCount http=$httpCount", flushMs)
            },
        ) {
            while (queueIndex < queuePage.size) {
                val item = queuePage[queueIndex++]
                if (item.id in processedCompetition) continue
                if (currentUserId() != owner) throw kotlinx.coroutines.CancellationException("Sync account changed")
                val parsed = item.body?.let { runCatching { JSONObject(it) }.getOrNull() }
                val firstKey = if (isParallelizableChild(item, parsed, failedSessionIds, pendingSessionCreates)) {
                    parallelConflictKey(item, parsed)
                } else null
                if (firstKey != null) {
                    val batch = mutableListOf(item to parsed)
                    val batchKeys = hashSetOf(firstKey)
                    while (queueIndex < queuePage.size) {
                        val next = queuePage[queueIndex]
                        if (next.id in processedCompetition) { queueIndex++; continue }
                        val nextParsed = next.body?.let { runCatching { JSONObject(it) }.getOrNull() }
                        if (!isParallelizableChild(next, nextParsed, failedSessionIds, pendingSessionCreates)) break
                        val nextKey = parallelConflictKey(next, nextParsed) ?: break
                        if (!batchKeys.add(nextKey)) break
                        batch.add(next to nextParsed)
                        queueIndex++
                    }
                    if (batch.size >= 2) {
                        parallelItemCount += batch.size
                        val batchPushed = java.util.concurrent.atomic.AtomicInteger(0)
                        val anyMutated = java.util.concurrent.atomic.AtomicBoolean(false)
                        val anyRecitationAck = java.util.concurrent.atomic.AtomicBoolean(false)
                        val permissionRevoked = java.util.concurrent.atomic.AtomicBoolean(false)
                        val fatalError = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
                        flushPool.invokeAll(batch.map { (childItem, childParsed) ->
                            java.util.concurrent.Callable<Unit> {
                                if (fatalError.get() != null || permissionRevoked.get()) return@Callable
                                try {
                                    // AccountRequestScope uses ThreadLocal, so bind owner on each worker thread.
                                    api.withExpectedAccount(owner) {
                                        if (currentUserId() != owner) throw kotlinx.coroutines.CancellationException("Sync account changed")
                                        val (didPush, recAcked) = executeIndependentChildWrite(
                                            owner = owner,
                                            item = childItem,
                                            parsed = childParsed,
                                            emitLocalSignals = false,
                                            sessionDateLookup = ::sessionDateFor,
                                            httpCounter = dispatchedHttpRequests,
                                        )
                                        if (didPush) {
                                            batchPushed.incrementAndGet()
                                            anyMutated.set(true)
                                        }
                                        if (recAcked) anyRecitationAck.set(true)
                                    }
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    fatalError.compareAndSet(null, e)
                                } catch (e: Exception) {
                                    try {
                                        requireVisibleOwner(owner)
                                        val status = (e as? SupabaseException)?.status ?: 0
                                        val sqlState = (e as? SupabaseException)?.sqlState
                                        val kind = if (e is SupabaseException) SyncErrorRules.classify(status, sqlState) else SyncErrorRules.Kind.TRANSIENT
                                        if (kind == SyncErrorRules.Kind.PERMISSION && !verifyOperationalSync(owner)) {
                                            permissionRevoked.set(true)
                                            return@Callable
                                        }
                                        if (sqlState == "PT409" && childItem.entityTable == "recitation_entries") {
                                            withOperationalQueue(owner) { queue.markBlocked(childItem.id, owner, "[PT409] تعارض تقييم التلاوة أو نسخة قديمة. بقي التعديل محفوظًا محليًا؛ لا يُستبدل سجل الخادم تلقائيًا. راجع السجل ومركز المزامنة.") }
                                            anyMutated.set(true)
                                            return@Callable
                                        }
                                        if (sqlState == "23503" && childItem.entityTable in sessionChildTables) {
                                            withOperationalQueue(owner) { queue.markBlocked(childItem.id, owner, "تعذر العثور على جلسة السجل في الخادم. راجع الجلسة قبل إعادة المحاولة؛ بياناتك ما زالت محفوظة على الجهاز.") }
                                            anyMutated.set(true)
                                            return@Callable
                                        }
                                        val message = SyncErrorRules.label(kind, sqlState, e.message ?: e::class.java.simpleName)
                                        anyMutated.set(true)
                                        when (kind) {
                                            SyncErrorRules.Kind.INVALID_PAYLOAD, SyncErrorRules.Kind.PERMISSION, SyncErrorRules.Kind.OTHER -> {
                                                withOperationalQueue(owner) { queue.markBlocked(childItem.id, owner, message) }
                                            }
                                            SyncErrorRules.Kind.SESSION, SyncErrorRules.Kind.TRANSIENT, SyncErrorRules.Kind.PARENT_MISSING -> {
                                                val localFailure = e !is SupabaseException && e !is IOException
                                                if (kind == SyncErrorRules.Kind.TRANSIENT && (status in 500..599 || status == 408 || localFailure) && childItem.attempts >= 6) {
                                                    withOperationalQueue(owner) { queue.markBlocked(childItem.id, owner, message) }
                                                    return@Callable
                                                }
                                                withOperationalQueue(owner) { queue.fail(childItem.id, owner, message) }
                                                if (kind == SyncErrorRules.Kind.TRANSIENT && (status in 500..599 || status == 408 || localFailure)) return@Callable
                                                fatalError.compareAndSet(null, e)
                                            }
                                        }
                                    } catch (outer: Throwable) {
                                        fatalError.compareAndSet(null, outer)
                                    }
                                }
                                Unit
                            }
                        })
                        pushed += batchPushed.get()
                        if (anyRecitationAck.get()) flushRecitationAcked = true
                        if (anyMutated.get()) flushMutated = true
                        if (permissionRevoked.get()) return pushed
                        fatalError.get()?.let { throw it }
                        continue
                    }
                }
                sequentialItemCount++
                dispatchedHttpRequests.incrementAndGet()
                val skipConflictCheck = item.method.equals("POST", ignoreCase = true) ||
                    item.method.equals("POST_IF_ABSENT", ignoreCase = true)
                val conflicted = if (skipConflictCheck) false else try {
                    detectConflict(owner, item)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Offline / expired session: stop and retry later. Anything else: let the server judge the write itself.
                    requireVisibleOwner(owner)
                    if (shouldQueue(e) || (e as? SupabaseException)?.status == 401) throw e
                    false
                }
                if (conflicted) continue
                val parentSession = parsed?.optString("session_id")?.takeIf { it.isNotBlank() }
                    ?: parsed?.optString("p_session_id")?.takeIf { it.isNotBlank() }
                if (parentSession != null && (parentSession in failedSessionIds || parentSession in pendingSessionCreates)) {
                    // Do not attach an offline child to an unconfirmed or conflicting session ID.
                    // Keep it durable and retry once its parent is resolved.
                    continue
                }
                val parentPlan = parsed?.optString("plan_id")?.takeIf { it.isNotBlank() }
                val parentPhase = parsed?.optString("phase_id")?.takeIf { it.isNotBlank() }
                val orphan = (item.entityTable == "smart_plan_phases" && parentPlan != null && parentPlan in failedPlanIds) ||
                    (item.entityTable == "smart_plan_phase_states" && parentPhase != null && parentPhase in failedPhaseIds)
                if (orphan) {
                    withOperationalQueue(owner) { queue.markBlocked(item.id, owner, SyncErrorRules.label(SyncErrorRules.Kind.PARENT_MISSING, null, "أصلح الخطة/المرحلة الأم أولًا ثم أعد المحاولة.")) }
                    if (item.entityTable == "smart_plan_phases") item.entityId?.let { failedPhaseIds += it }
                    flushMutated = true
                    continue
                }
                val body = if (item.entityTable == "smart_plans" && parsed != null && item.method != "DELETE") {
                    SyncErrorRules.sanitizeSmartPlan(parsed) { studentTrackOf(it) }.toString()
                } else item.body
                try {
                    if (item.path == PrayerCompetitionSync.RECORD_PATH) {
                        val contest = requireNotNull(parsed).getString("p_contest")
                        val batch = queuePage.filter { candidate ->
                            candidate.id !in processedCompetition && candidate.path == PrayerCompetitionSync.RECORD_PATH &&
                                candidate.body?.let { runCatching { JSONObject(it).optString("p_contest") }.getOrNull() } == contest
                        }.take(100)
                        processedCompetition.addAll(batch.map { it.id })
                        pushed += flushContestV2Records(owner, batch)
                        continue
                    }
                    var recitationAck: JSONObject? = null
                    // RC24.4: a queued session DELETE must never wipe recitation/attendance that another
                    // device already uploaded. Daily session ids are deterministic, so two phones share one id.
                    val sessionDeleteId = if (item.method == "DELETE" && item.entityTable == "sessions")
                        SessionDeleteGuard.sessionIdFromPath(item.path) else null
                    if (sessionDeleteId != null) {
                        if (withAuthRetry { serverSessionHasData(sessionDeleteId) }) {
                            // Preserve the session and the reason in the sync centre.
                            withOperationalQueue(owner) { queue.markBlocked(item.id, owner, "لم تُحذف الجلسة من الخادم لأن فيها تسميعًا أو حضورًا أو ملاحظات محفوظة. أرشف الجلسة بدل حذفها، ثم تجاهل هذا العنصر.") }
                            flushMutated = true
                            continue
                        }
                    }
                    if (item.entityTable == "sessions" && item.method == "POST" &&
                        item.path.substringBefore('?') == "/rest/v1/sessions" && parsed != null) {
                        // The idempotent creation RPC returns the existing server session without
                        // overwriting its closed status (unlike a raw upsert).
                        val proposed = parsed.getString("id")
                        val actual = serverGetOrCreateDailySession(parsed.getString("halaqa_id"),
                            parsed.getString("session_date"), parsed.getString("session_type"),
                            parsed.optString("title").takeUnless { it == "null" }.orEmpty(), proposed)
                        if (actual.id != proposed || actual.archived || actual.status == "cancelled") {
                            failedSessionIds.add(proposed)
                            withOperationalQueue(owner) {
                                queue.markBlocked(item.id, owner,
                                    "تعارض جلسة اليوم مع سجل موجود على الخادم؛ بقيت الجلسة وعمليات الطلاب محليًا للمراجعة.")
                            }
                            flushMutated = true
                            continue
                        }
                        pendingSessionCreates.remove(proposed)
                        sessionsDateMemo.set(null)
                    } else if (sessionDeleteId != null) {
                        val removed = withAuthRetry { api.delete("sessions", "id=eq.$sessionDeleteId&select=id") }
                        if (removed.optJSONObject(0)?.optString("id") != sessionDeleteId) {
                            throw SupabaseException("لم يؤكد الخادم حذف الجلسة", status = 403, sqlState = "42501")
                        }
                        removeSessionFromLocalCache(sessionDeleteId, owner)
                        sessionsDateMemo.set(null)
                        if (currentUserId() == owner) invalidateSessionDerivedCaches(owner = owner)
                    } else if (item.method == "POST_IF_ABSENT" && item.path == "/rest/v1/attendance_records?on_conflict=session_id,student_id" && parsed != null) {
                        // An explicit attendance from another device wins. Read its actual row before
                        // acknowledging the conditional outbox item; a lost response remains retryable.
                        val sid = parsed.optString("session_id")
                        val student = parsed.optString("student_id")
                        withAuthRetry { api.raw(item.method, item.path, body) }
                        val actual = withAuthRetry {
                            api.select("attendance_records", "select=id,session_id,student_id,status,excuse_reason,arrival_minutes_late&session_id=eq.$sid&student_id=eq.$student&limit=1")
                        }.optJSONObject(0) ?: throw SupabaseException("لم يؤكد الخادم حالة الحضور", status = 403, sqlState = "42501")
                        offlineDb.runInTransaction(Runnable {
                            val key = "attendance:$sid:$student"
                            if (currentUserId() == owner && offlineDb.outbox().byDedupe(owner, key)?.id == item.id) {
                                cache.update(owner, CACHE_SESSION_ATTENDANCE_PREFIX + sid) { raw ->
                                    val previous = raw?.let(::JSONArray) ?: JSONArray()
                                    val merged = JSONArray()
                                    for (i in 0 until previous.length()) {
                                        previous.optJSONObject(i)?.takeUnless { it.optString("student_id") == student }?.let { merged.put(it) }
                                    }
                                    merged.put(actual).toString()
                                }
                            }
                        })
                    } else if (item.path == StudentLifecycleRules.PATH && parsed != null) {
                        val ack = rpcObject(withAuthRetry { api.raw(item.method, item.path, body) })
                        val studentId = parsed.getString("p_student_id")
                        val conflict = ack.optBoolean("conflict")
                        if (!conflict) {
                            check(ack.optBoolean("ok") && ack.optString("request_id") == parsed.getString("p_request_id") &&
                                ack.optString("student_id") == studentId && ack.optString("status") == parsed.getString("p_status") &&
                                ack.optString("resume_plan_id") == parsed.optString("p_resume_plan_id")) {
                                "لم يؤكد الخادم تغيير حالة الطالب"
                            }
                        }
                        val actual = fetchServerStudent(studentId) ?: error("تعذر استلام حالة الطالب")
                        val actualPlans = withAuthRetry {
                            api.select("smart_plans", "select=*&student_id=eq.$studentId&scope_type=eq.student&order=updated_at.desc&limit=$PLAN_ROWS_CEILING")
                        }
                        check(actualPlans.length() < PLAN_ROWS_CEILING) { "تعذر تأكيد اكتمال خطط الطالب" }
                        withOperationalQueue(owner) {
                            offlineDb.runInTransaction(Runnable {
                                // Reject any in-flight projection read that predates this acknowledged mutation.
                                val generation = mobileDeltaCoordinator.currentGeneration()
                                mobileDeltaCoordinator.stamp("students", generation)
                                mobileDeltaCoordinator.stamp("plans", generation)
                                upsertStudentLocal(owner, actual, dirty = false)
                                if (studentsMemo?.owner == owner) studentsMemo = null
                                cache.put(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
                                if (cache.get(owner, CACHE_PLANS) != null) {
                                    val pending = queue.snapshot(owner, 1501)
                                    check(pending.size <= 1500) { "تعذر تأكيد التغييرات المحلية المعلقة" }
                                    for (index in 0 until actualPlans.length()) {
                                        val plan = actualPlans.getJSONObject(index)
                                        val id = plan.getString("id")
                                        if (pending.none { it.entityTable == "smart_plans" && it.entityId == id ||
                                                it.dedupe == "smart-plan-bundle:$id" }) upsertPlanCache(owner, id, plan)
                                    }
                                }
                                if (conflict) queue.markConflict(item.id, owner,
                                    ack.optString("error").ifBlank { "تغيرت الحالة؛ راجع السجل واختر من جديد" }, actual.toString())
                                else queue.done(item.id, owner)
                            })
                        }
                        flushRecitationAcked = true
                        flushMutated = true
                        if (!conflict) pushed += 1
                        continue
                    } else if ((item.path == "/rest/v1/rpc/rc_stability_approve_khatm" ||
                                item.path == "/rest/v1/rpc/rc_stability_approve_khatm_transition") && parsed != null) {
                        val transitionOnly = item.path.endsWith("_transition")
                        val ack = rpcObject(withAuthRetry { api.raw(item.method,item.path,body) })
                        val request = parsed.getString("p_request_id")
                        check(ack.optBoolean("ok") && ack.optString("request_id") == request &&
                            (if (transitionOnly) ack.optBoolean("awaiting_configuration") && ack.has("plan_id") && ack.isNull("plan_id")
                             else ack.optString("plan_id") == request)) { "لم يؤكد الخادم اعتماد الختم" }
                        val sid = parsed.getString("p_student_id")
                        val actual = fetchServerStudent(sid) ?: error("تعذر استلام مسار الطالب المعتمد")
                        val actualPlans = withAuthRetry { api.select("smart_plans","select=*&student_id=eq.$sid&scope_type=eq.student&order=updated_at.desc&limit=$PLAN_ROWS_CEILING") }
                        check(actualPlans.length() < PLAN_ROWS_CEILING) { "تعذر تأكيد اكتمال خطط الطالب" }
                        check(actual.optString("track_code") == "tathbit") { "تعذر تأكيد مسار التثبيت" }
                        val returned = (0 until actualPlans.length()).mapNotNull { actualPlans.optJSONObject(it) }
                        if (transitionOnly) {
                            check(returned.none { it.optString("plan_type") != "tathbit" &&
                                it.optString("status") in setOf("active", "draft") }) { "لم يؤكد الخادم إيقاف خطط الحفظ السابقة" }
                        } else {
                            val plan = returned.firstOrNull { it.optString("id") == request }
                                ?: error("تعذر استلام خطة التثبيت المعتمدة")
                            check(plan.optString("student_id") == sid && plan.optString("plan_type") == "tathbit")
                        }
                        withOperationalQueue(owner) {
                            offlineDb.runInTransaction(Runnable {
                                requireVisibleOwner(owner)
                                upsertStudentLocal(owner,actual,dirty=false)
                                if (studentsMemo?.owner == owner) studentsMemo = null
                                cache.put(owner,CACHE_STUDENTS,localStudentsJson(owner).toString())
                                // Retain other students' certified projection. Merge only this student's
                                // returned plans, and do not overwrite newer unsent local plan edits.
                                if (cache.get(owner,CACHE_PLANS) != null) {
                                    val pendingPlans = queue.snapshot(owner,1501)
                                    check(pendingPlans.size <= 1500) { "تعذر تأكيد التغييرات المحلية المعلقة" }
                                    for (index in 0 until actualPlans.length()) {
                                        val p = actualPlans.getJSONObject(index)
                                        val planId = p.getString("id")
                                        val pending = pendingPlans.any { op ->
                                            op.entityTable=="smart_plans" && op.entityId==planId ||
                                                op.dedupe=="smart-plan-bundle:$planId"
                                        }
                                        if (!pending) upsertPlanCache(owner,planId,p)
                                    }
                                }
                                queue.done(item.id,owner)
                            })
                        }
                        flushRecitationAcked = true
                        flushMutated = true
                        pushed += 1
                        continue
                    } else if (item.path == "/rest/v1/rpc/rc_save_education_score_v12" && parsed != null) {
                        val ack = rpcObject(withAuthRetry { api.raw(item.method, item.path, body) })
                        val actual = ack.optInt("score")
                        check(ack.optBoolean("ok") && actual in 1..5) { "لم يؤكد الخادم حفظ التقييم" }
                        val sid = parsed.optString("p_session_id")
                        val student = parsed.optString("p_student_id")
                        val metric = parsed.optString("p_metric")
                        upsertSessionScopedCache(CACHE_EDUCATION_PREFIX, sid, JSONObject()
                            .put("id", "$student:$metric").put("session_id", sid).put("student_id", student)
                            .put("metric", metric).put("score", actual), owner = owner)
                    } else {
                        val isRecitation = item.entityTable == "recitation_entries" &&
                            item.path.substringBefore('?') == "/rest/v1/recitation_entries"
                        val recitationId = if (isRecitation) parsed?.optString("id")?.takeIf { it.isNotBlank() }
                            ?: Regex("(?:[?&])id=eq\\.([^&]+)").find(item.path)?.groupValues?.getOrNull(1) else null
                        val expectedId = recitationId ?: MutationAcknowledgementRules.expectedPatchId(item.method,item.path)
                        // Return only one authoritative recitation, never a full history pull.
                        val writePath = if (recitationId != null && item.method != "DELETE") item.path +
                            (if ('?' in item.path) "&" else "?") + "select=id,session_id,student_id,phase_id,plan_id,activity_type,input_method,start_surah,start_ayah,end_surah,end_ayah,start_page,end_page,pages_count,evaluation,mistakes,prompts,selection_data,created_at"
                            else item.path
                        val response = withAuthRetry { api.raw(item.method, writePath, body, confirmRow = expectedId != null) }
                        if (expectedId != null && !MutationAcknowledgementRules.confirmed(expectedId,response)) {
                            throw SupabaseException("لم يؤكد الخادم تعديل السجل؛ بقيت العملية محفوظة للمراجعة", status = 403, sqlState = "42501")
                        }
                        if (recitationId != null) {
                            val row = JSONArray(response).getJSONObject(0)
                            val prior = cache.get(owner, "mobile-delta:v1:plan_recitations:row:$recitationId")
                                ?.let { runCatching { MobileDeltaJson.row(JSONObject(it)).value }.getOrNull() }
                            val sid = row.optString("session_id").takeIf { it.isNotBlank() } ?: prior?.optString("session_id")
                                ?: parsed?.optString("session_id").orEmpty()
                            val date = sessionDateFor(sid)
                                ?: prior?.optJSONObject("sessions")?.optString("session_date").orEmpty()
                            recitationAck = JSONObject().put("id", recitationId).put("deleted", item.method == "DELETE")
                                .put("date", date).put("session_id", sid).put("row", row)
                        }
                    }
                    requireVisibleOwner(owner)
                    if (item.entityTable == "students" && !item.entityId.isNullOrBlank()) {
                        val server = try { fetchServerStudent(item.entityId) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
                        if (currentUserId() != owner) throw kotlinx.coroutines.CancellationException("Sync account changed")
                        if (server != null) {
                            upsertStudentLocal(owner, server, dirty = false)
                            if (studentsMemo?.owner == owner) studentsMemo = null
                        } else if (item.method == "DELETE") {
                            offlineDb.students().deleteClean(owner, item.entityId)
                            if (studentsMemo?.owner == owner) studentsMemo = null
                        }
                        cache.put(owner, CACHE_STUDENTS, localStudentsJson(owner).toString())
                    }
                    // Commit the acknowledgement and outbox retirement in a single Room transaction.
                    withOperationalQueue(owner) {
                        offlineDb.runInTransaction(Runnable {
                            requireVisibleOwner(owner)
                            recitationAck?.let { ack -> cache.storePlanAck(owner, ack.getString("id"), ack) }
                            queue.done(item.id, owner)
                        })
                    }
                    if (item.entityTable == "sessions") sessionsDateMemo.set(null)
                    if (recitationAck != null) flushRecitationAcked = true
                    flushMutated = true
                    pushed += 1
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    requireVisibleOwner(owner)
                    if (item.path == StudentLifecycleRules.PATH) flushRecitationAcked = true
                    val status = (e as? SupabaseException)?.status ?: 0
                    val sqlState = (e as? SupabaseException)?.sqlState
                    val kind = if (e is SupabaseException) SyncErrorRules.classify(status, sqlState) else SyncErrorRules.Kind.TRANSIENT
                    // RLS denial can be an account freeze, not a bad write. Re-check own status
                    // before classifying or retiring any queued item; preserve it on uncertainty.
                    if (kind == SyncErrorRules.Kind.PERMISSION && !verifyOperationalSync(owner)) return pushed
                    if (sqlState == "PT409" && item.entityTable == "recitation_entries") {
                        withOperationalQueue(owner) { queue.markBlocked(item.id, owner, "[PT409] تعارض تقييم التلاوة أو نسخة قديمة. بقي التعديل محفوظًا محليًا؛ لا يُستبدل سجل الخادم تلقائيًا. راجع السجل ومركز المزامنة.") }
                        flushMutated = true
                        continue
                    }
                    if (sqlState == "23503" && item.entityTable in sessionChildTables) {
                        withOperationalQueue(owner) { queue.markBlocked(item.id, owner, "تعذر العثور على جلسة السجل في الخادم. راجع الجلسة قبل إعادة المحاولة؛ بياناتك ما زالت محفوظة على الجهاز.") }
                        flushMutated = true
                        continue
                    }
                    val message = SyncErrorRules.label(kind, sqlState, e.message ?: e::class.java.simpleName)
                    if (item.entityTable == "sessions" && item.method == "POST") item.entityId?.let { failedSessionIds.add(it) }
                    flushMutated = true
                    when (kind) {
                        SyncErrorRules.Kind.INVALID_PAYLOAD, SyncErrorRules.Kind.PERMISSION, SyncErrorRules.Kind.OTHER -> {
                            // Deterministic failure: block once, do not replay the same body again and again.
                            withOperationalQueue(owner) { queue.markBlocked(item.id, owner, message) }
                            if (item.entityTable == "smart_plans") item.entityId?.let { failedPlanIds += it }
                            if (item.entityTable == "smart_plan_phases") item.entityId?.let { failedPhaseIds += it }
                            continue
                        }
                        SyncErrorRules.Kind.SESSION, SyncErrorRules.Kind.TRANSIENT, SyncErrorRules.Kind.PARENT_MISSING -> {
                            // RC27.43: a request that keeps failing on the server itself (HTTP 5xx / timeout, not "offline")
                            // must not freeze every later change. After 6 failed tries park it as blocked and go on.
                            val localFailure = e !is SupabaseException && e !is IOException
                            if (kind == SyncErrorRules.Kind.TRANSIENT && (status in 500..599 || status == 408 || localFailure) && item.attempts >= 6) {
                                withOperationalQueue(owner) { queue.markBlocked(item.id, owner, message) }
                                continue
                            }
                            withOperationalQueue(owner) { queue.fail(item.id, owner, message) }
                            // RC31: only a lost connection or an expired session stops the whole flush. A server error on ONE
                            // request (HTTP 5xx / timeout) is retried later, while everything queued after it still goes up now.
                            if (kind == SyncErrorRules.Kind.TRANSIENT && (status in 500..599 || status == 408 || localFailure)) continue
                            throw e
                        }
                    }
                }
            }
            if (pushed > 0) markPushed(owner)
            pushed
        }
    }

    /**
     * Foreground sync path: upload durable local mutations only and return quickly.
     * Expensive pulls are scheduled separately so a tap on "مزامنة" never waits for reports,
     * rankings, supervision and every historical session to download again.
     */
    fun syncNow() {
        if (!online()) return
        val owner = sessionAccountId() ?: return
        if (!verifyOperationalSync(owner)) return
        synchronized(pushLock) { api.withExpectedAccount(owner) { flushQueueForOwner(owner) } }
        if (currentUserId() != owner) return
        scheduleStudentPhotoBackfill()
        // Foreground/manual sync is an Outbox flush. A full account reconciliation is opportunistic
        // and throttled, never part of the user's spinner path.
        // RC27.34: pushes keep local caches up to date themselves; a full pull is scheduled at most every 30 minutes.
        scheduleMobileCoreRefresh()
        if (backgroundRefreshDue(owner, FULL_REFRESH_MIN_GAP_MS)) scheduleBackgroundRefresh()
    }

    /** Periodic/background reconciliation. Never used as the blocking foreground sync path. */
    @Volatile private var rankingRpcMissingAt = 0L

    /**
     * The 62-day ranking source. With the server RPC `rc_ranking_source` each row carries only the number of distinct Quran line keys
     * (selection_data was 64% of the bytes: 827,699 of 1,288,212 for 1,105 rows); without it (RPC not deployed) the previous REST select is used.
     */
    private fun rankingSourceRows(windowStart: String): JSONArray {
        if (RpcAvailability.shouldTry(rankingRpcMissingAt, System.currentTimeMillis())) {
            try {
                val text = withAuthRetry { api.rpc("rc_ranking_source", JSONObject().put("p_from", windowStart).put("p_limit", REPORT_ROW_CEILING)) }
                return JSONArray(text.ifBlank { "[]" })
            } catch (e: SupabaseException) {
                if (!RpcAvailability.isMissing(e.status, e.sqlState, e.message)) throw e
                rankingRpcMissingAt = System.currentTimeMillis()
            }
        }
        return withAuthRetry {
            api.select(
                "recitation_entries",
                "select=student_id,pages_count,mistakes,prompts,points,activity_type,selection_data,start_surah,start_ayah,end_surah,end_ayah," +
                    "students!inner(full_name,category_id,track_code),sessions!inner(session_date)&sessions.session_date=gte.$windowStart&sessions.status=neq.cancelled&limit=$REPORT_ROW_CEILING",
            )
        }
    }

    private val coreDeltaRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lastCoreDeltaScheduledAt = 0L
    private val _remoteCoreEpoch = MutableStateFlow(0L)
    val remoteCoreEpoch = _remoteCoreEpoch.asStateFlow()

    private fun scheduleMobileCoreRefresh() {
        if (!online() || !mobileDeltaAvailable()) return
        val now = System.currentTimeMillis()
        if (now - lastCoreDeltaScheduledAt < 60_000L) return
        lastCoreDeltaScheduledAt = now
        WorkManager.getInstance(context).enqueueUniqueWork(
            "halaqati-mobile-core-delta",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<MobileCoreDeltaWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
                .build(),
        )
    }

    @Volatile private var mobileHeadMissingAt = 0L

    /** This optional endpoint is never substituted with the unsafe legacy sequence head. */
    private data class CoreHead(val scope: String, val day: String, val versions: Map<String, String>, val token: String)

    private fun readMobileCoreHead(day: LocalDate): CoreHead? {
        if (!RpcAvailability.shouldTry(mobileHeadMissingAt, System.currentTimeMillis())) return null
        val result = try {
            rpcObject(withAuthRetry { api.rpc("rc_sync_head_v1", JSONObject()) })
        } catch (e: SupabaseException) {
            if (!RpcAvailability.isMissing(e.status, e.sqlState, e.message)) throw e
            mobileHeadMissingAt = System.currentTimeMillis()
            return null
        }
        val versions = result.optJSONObject("versions") ?: return null
        if (!result.has("fallback_required") || !MobileCoreHead.isSupportedProtocol(result.optInt("protocol", 0))) return null
        val values = versions.keys().asSequence().associateWith { key -> versions.optString(key, "") }
        val scope = result.optString("scope_hash")
        val token = MobileCoreHead.token(scope, values, result.optBoolean("fallback_required", true), day.toString()) ?: return null
        return CoreHead(scope, day.toString(), values, token)
    }

    /** Small metadata reads only; any missing projection requires normal reconciliation. */
    private fun coreLocalStamp(owner: String): String? {
        val keys = listOf(CACHE_STUDENTS, CACHE_SESSIONS, CACHE_PLANS, CACHE_PLAN_PHASES, CACHE_PLAN_PHASE_STATES,
            CACHE_PLAN_EVENTS, CACHE_DASHBOARD_RECITATIONS, CACHE_PLAN_RECITATIONS, CACHE_PLAN_RECITATIONS_RANGE,
            CACHE_PLAN_EVIDENCE_REPAIRED, "table:halaqas:${CORE_HALAQA_QUERY.hashCode()}",
            "table:student_categories:${CORE_CATEGORY_QUERY.hashCode()}",
            "table:student_halaqa_memberships:${CORE_MEMBERSHIP_QUERY.hashCode()}")
        val projectionStamps = keys.map { (cache.savedAt(owner, it) ?: return null).toString() }
        // A cleared or replaced raw cursor also invalidates the fast path, without reading any raw rows.
        val cursors = MobileCoreHead.datasets.sorted().map { cache.activeDeltaCursorMetadata(owner, it) ?: return null }
        val stamps = projectionStamps + cursors
        return stamps.joinToString("") { "${it.length}:$it" }
    }

    private fun cacheTableProjection(owner: String, tableName: String, query: String, rows: List<JSONObject>, fields: List<String>) {
        check(currentUserId() == owner) { "Sync account changed" }
        val projected = JSONArray()
        rows.forEach { row ->
            projected.put(JSONObject().apply { fields.forEach { key -> if (row.has(key)) put(key, row.get(key)) } })
        }
        cache.putIfChanged(owner, "table:$tableName:${query.hashCode()}", projected.toString())
    }

    private data class CoreTable(val dataset: String, val table: String, val query: String)

    private fun refreshSmallCoreTables(owner: String, selected: Set<String>) {
        val specs = listOf(CoreTable("halaqas_summary", "halaqas", CORE_HALAQA_QUERY),
            CoreTable("categories_summary", "student_categories", CORE_CATEGORY_QUERY),
            CoreTable("memberships", "student_halaqa_memberships", CORE_MEMBERSHIP_QUERY)).filter { it.dataset in selected }
        if (specs.isEmpty()) return
        fun individually() = specs.forEach { table(it.table, it.query, forceRefresh = true, requireKnownResult = true) }
        if (specs.size < 2 || mobileDeltaCoordinator.shouldTryV3(System.currentTimeMillis()) ||
            specs.any { cache.deltaCursor(owner, it.dataset, null, null, protocol = 3) != null } ||
            !RpcAvailability.shouldTry(mobileBatchMissingAt, System.currentTimeMillis()) ||
            !RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis())) {
            individually()
            return
        }
        // The same per-dataset locks are used by explicit screen refreshes. Always acquire them in fixed order.
        fun locked(index: Int, action: () -> Unit) {
            if (index == specs.size) action()
            else synchronized(mobileDeltaLocks.getOrPut(specs[index].dataset) { Any() }) { locked(index + 1, action) }
        }
        val batchGeneration = mobileDeltaCoordinator.currentGeneration()
        locked(0) {
            withDeltaCommit(owner, batchGeneration) { Unit }
            check(queueSnapshot(1).isEmpty()) { "Local edits arrived during core refresh" }
            val requests = JSONObject()
            specs.forEach { spec ->
                requests.put(spec.dataset, JSONObject().put("cursor", cache.deltaCursor(owner, spec.dataset, null, null) ?: JSONObject.NULL))
            }
            val response = try {
                rpcObject(withAuthRetry { api.rpc("rc_mobile_delta_batch_v2", JSONObject().put("p_requests", requests)) })
            } catch (e: SupabaseException) {
                if (!RpcAvailability.isMissing(e.status, e.sqlState, e.message)) throw e
                mobileBatchMissingAt = System.currentTimeMillis()
                individually()
                return@locked
            }
            val pages = response.getJSONObject("datasets")
            require(pages.keys().asSequence().toSet() == specs.map { it.dataset }.toSet())
            specs.forEach { spec ->
                val read = mobileDeltaRows(spec.dataset, v2FirstPage = pages.getJSONObject(spec.dataset), expectedGeneration = batchGeneration) {
                    withAuthRetry { api.select(spec.table, spec.query) }
                }
                publishDeltaRead(read) { rows ->
                    if (cache.putCoreProjection(owner, "table:${spec.table}:${spec.query.hashCode()}", rows.toString(), true, dataset = spec.dataset)) invalidatePlanSnapshotMemory()
                }
            }
        }
    }

    fun refreshMobileCoreNow() {
        val owner = sessionAccountId() ?: return
        if (!online() || !mobileDeltaAvailable() || !verifyOperationalSync(owner)) return
        if (_observedProfile.value?.role !in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)) return
        synchronized(fullRefreshLock) {
            if (fullRefreshRunning || !coreDeltaRunning.compareAndSet(false, true)) return
        }
        val generation = planSnapshotGeneration.get()
        try {
            // Push and pull are independent. Only the affected projection is guarded.
            if (queueSnapshot(1).isNotEmpty()) scheduleSync()
            val before = cache.savedAt(owner, "mobile-delta:core-verified-at") ?: 0L
            if (System.currentTimeMillis() - before < 60_000L) return
            val today = LocalDate.now()
            val head = readMobileCoreHead(today)
            check(currentUserId() == owner) { "Sync account changed" }
            val savedHead = cache.get(owner, CACHE_CORE_HEAD)?.let { runCatching { JSONObject(it) }.getOrNull() }
            val localBefore = coreLocalStamp(owner)
            val scopeChanged = head != null && savedHead != null && head.scope != savedHead.optString("scope")
            if (scopeChanged) {
                synchronized(profileAccessLock) { mobileDeltaCoordinator.invalidateGeneration() }
                MobileCoreHead.datasets.forEach { dataset ->
                    synchronized(mobileDeltaLocks.getOrPut(dataset) { Any() }) { cache.clearDeltaCursor(owner, dataset) }
                }
                cache.invalidate(owner, PlanSnapshotCodec.PREFIX)
                cache.invalidate(owner, LAST_GOOD_PLAN_MONTH)
                cache.invalidate(owner, LocalCache.PLAN_ACK_PREFIX)
                cache.invalidate(owner, CACHE_PLAN_RECITATIONS)
                cache.invalidate(owner, CACHE_PLAN_RECITATIONS_RANGE)
                cache.invalidate(owner, CACHE_PLAN_EVIDENCE_REPAIRED)
                cache.invalidate(owner, "mushaf:followup:")
                cache.invalidate(owner, CACHE_SESSION_RECITATIONS_PREFIX)
                _mushafSessionChanges.value = (_mushafSessionChanges.value.first + 1) to setOf("*")
                cache.invalidate(owner, "reports:engine:v1:")
                cache.invalidate(owner, "reports:preview:v2:")
                reportSummaryMemo.clear()
                invalidatePlanSnapshotMemory()
            }
            val coreAccessGeneration = mobileDeltaCoordinator.currentGeneration()
            val v3UpgradePending = v3Eligible(owner) && mobileDeltaCoordinator.shouldTryV3(System.currentTimeMillis()) &&
                MobileCoreHead.datasets.any { cache.deltaCursorMetadata(owner, it, 3) == null && cache.deltaCursorMetadata(owner, it, 2) != null }
            if (!scopeChanged && !v3UpgradePending && cache.savedAt(owner, PHOTO_STATE_KEY) != null &&
                MobileCoreHead.canSkip(head?.token, savedHead?.optString("head"), localBefore, savedHead?.optString("local")) &&
                queueSnapshot(1).isEmpty()) {
                scheduleStudentPhotoBackfill()
                withDeltaCommit(owner, coreAccessGeneration) { cache.put(owner, "mobile-delta:core-verified-at", "verified") }
                return
            }
            val previousVersions = savedHead?.optJSONObject("versions")
            val canReuse = !scopeChanged && head != null && savedHead != null && previousVersions != null && localBefore != null &&
                localBefore == savedHead.optString("local") && head.scope == savedHead.optString("scope") &&
                head.day == savedHead.optString("day")
            fun needs(dataset: String) = !canReuse || previousVersions?.optString(dataset) != head?.versions?.get(dataset) ||
                (v3Eligible(owner) && mobileDeltaCoordinator.shouldTryV3(System.currentTimeMillis()) &&
                    cache.deltaCursorMetadata(owner, dataset, 3) == null)
            fun allowed(dataset: String) = !cache.hasBlockingCoreWrites(owner, dataset)
            if (needs("students") || cache.savedAt(owner, PHOTO_STATE_KEY) == null) refreshStudents(requireRemote = true)
            scheduleStudentPhotoBackfill()
            // No one-minute full REST loop on old servers.
            if (!mobileDeltaAvailable()) return
            check(currentUserId() == owner)
            if (needs("sessions") && allowed("sessions")) refreshSessions(includeArchived = false, requireRemote = true)
            refreshSmallCoreTables(owner, setOf("halaqas_summary", "categories_summary", "memberships").filter { needs(it) && allowed(it) }.toSet())
            val planDefinitionsAllowed = listOf("plans", "phases", "states", "events").all(::allowed)
            val rolled = planDefinitionsAllowed && rollTathbitMonthsOncePerDay(today, requireRemote = head != null)
            val plans = if ((rolled || needs("plans")) && allowed("plans")) refreshPlans(requireRemote = true)
                else cachedPlans(owner).orEmpty()
            val phases = if ((rolled || needs("phases")) && allowed("phases")) planPhases(forceRefresh = true, requireRemote = true)
                else cache.get(owner, CACHE_PLAN_PHASES)?.let(::phasesFromJson).orEmpty()
            val states = if ((rolled || needs("states")) && allowed("states")) planPhaseStates(forceRefresh = true, requireRemote = true)
                else cache.get(owner, CACHE_PLAN_PHASE_STATES)?.let(::phaseStatesFromJson).orEmpty()
            if ((rolled || needs("events")) && allowed("events")) planEvents(forceRefresh = true, requireRemote = true)
            val enginePlans = plans.mapNotNull { it.toEnginePlan() }
            if (enginePlans.isNotEmpty()) {
                val from = planEvidenceStart(today, enginePlans, phases, states)
                val to = today.toString()
                if (rolled || needs("plan_recitations") || needs("plans") || !evidenceCovers(owner, from, to)) {
                    // Raw and projected evidence are published atomically inside the delta lock;
                    // pending recitations and acknowledged writes are overlaid at read time.
                    val read = mobileDeltaRows("plan_recitations", from, to) { error("Delta endpoint unavailable") }
                    publishDeltaRead(read) { _ ->
                    if (planDefinitionsAllowed && listOf(CACHE_PLANS, CACHE_PLAN_PHASES, CACHE_PLAN_PHASE_STATES, CACHE_PLAN_EVENTS)
                            .all { cache.savedAt(owner, it) != null }) {
                        cache.put(owner, CACHE_PLAN_EVIDENCE_REPAIRED, "verified")
                    }
                    planRecDeltaAt = System.currentTimeMillis()
                    }
                }
            }
            if (needs("dashboard_recitations") && allowed("dashboard_recitations")) refreshDashboardRecitations(requireRemote = true)
            check(currentUserId() == owner) { "Sync account changed" }
            withDeltaCommit(owner, coreAccessGeneration) {
            val localStamp = coreLocalStamp(owner)
            val evidenceBounds = cache.get(owner, CACHE_PLAN_RECITATIONS_RANGE)?.split('|')
            val v2Complete = head != null && MobileCoreHead.datasets.all { dataset ->
                if (dataset == "plan_recitations") evidenceBounds != null && evidenceBounds.size == 2 &&
                    cache.hasActiveDeltaCursor(owner, dataset, evidenceBounds[0], evidenceBounds[1])
                else cache.hasActiveDeltaCursor(owner, dataset, null, null)
            }
            if (head != null && v2Complete && localStamp != null && LocalDate.now() == today && queueSnapshot(1).isEmpty() &&
                planDefinitionsAllowed && (mobileDeltaCoordinator.shouldTryV3(System.currentTimeMillis()) ||
                    RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis()))) {
                cache.put(owner, CACHE_CORE_HEAD, JSONObject().put("head", head.token).put("local", localStamp)
                    .put("scope", head.scope).put("day", head.day).put("versions", JSONObject(head.versions)).toString())
            } else if (scopeChanged || savedHead == null) {
                cache.invalidate(owner, CACHE_CORE_HEAD)
            }
            cache.put(owner, "mobile-delta:core-verified-at", "verified")
            }
        } finally {
            if (currentUserId() == owner && planSnapshotGeneration.get() != generation) {
                signalLocalMutation()
                _remoteCoreEpoch.value += 1L
            }
            coreDeltaRunning.set(false)
        }
    }

    private val fullRefreshLock = Any()
    @Volatile private var fullRefreshRunning = false

    fun fullRefreshNow() {
        if (!online()) return
        val owner = sessionAccountId() ?: return
        if (!verifyOperationalSync(owner)) return
        synchronized(pushLock) { api.withExpectedAccount(owner) { flushQueueForOwner(owner) } }
        if (currentUserId() != owner) return
        // RC27.34 (data usage): a full account pull downloads thousands of rows. Do it at most every 30 minutes;
        // screens still refresh their own data when opened (90 s cache), so this only warms the offline copy.
        val lastFull = cache.get(owner, CACHE_FULL_REFRESH_AT, maxAge = null)?.toLongOrNull() ?: 0L
        if (System.currentTimeMillis() - lastFull < FULL_REFRESH_MIN_GAP_MS) {
            check(offlineDb.syncMeta().get(owner)?.lastError?.startsWith("refresh failed:") != true) { "Full refresh retry window" }
            return
        }
        // Two callers (foreground sync and the worker) must not run the pull twice; the "done" stamp is written AFTER the pull.
        synchronized(fullRefreshLock) { if (fullRefreshRunning || coreDeltaRunning.get()) return; fullRefreshRunning = true }
        try {
            val role = cachedProfile()?.role ?: UserRole.UNKNOWN
            val wanted = FullRefreshPolicy.stepsFor(role)
            val results = linkedMapOf<FullRefreshPolicy.Step, Boolean>()
            fun step(step: FullRefreshPolicy.Step, block: () -> Unit) {
                if (step !in wanted) return
                requireVisibleOwner(owner)
                results[step] = runCatching(block).onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.isSuccess
            }
            val today = LocalDate.now()
            val monthStart = YearMonth.from(today).atDay(1).toString()
            step(FullRefreshPolicy.Step.STUDENTS) { refreshStudents(requireRemote = true) }
            step(FullRefreshPolicy.Step.SESSIONS) { refreshSessions(includeArchived = false, requireRemote = true) }
            step(FullRefreshPolicy.Step.SESSION_DETAILS) { warmRecentSessionDetails(owner, cachedSessions(owner, maxAge = null).orEmpty().map { it.id }) }
            step(FullRefreshPolicy.Step.PLANS) { refreshPlans(requireRemote = true) }
            step(FullRefreshPolicy.Step.ACCOUNTS) { accountProfiles(forceRefresh = true) }
            step(FullRefreshPolicy.Step.GUARDIAN_ACCOUNTS) { guardianAccounts(forceRefresh = true) }
            var warmedHalaqas: List<JSONObject>? = null
            step(FullRefreshPolicy.Step.HALAQAS) {
                val canonical = table("halaqas", CORE_HALAQA_QUERY, forceRefresh = true, requireKnownResult = true)
                val rows = (0 until canonical.length()).map { canonical.getJSONObject(it) }
                check(rows.all { it.has("id") && it.has("name") && it.has("active") })
                cacheTableProjection(owner, "halaqas", CORE_HALAQA_SHORT_QUERY, rows, listOf("id", "name", "active"))
                warmedHalaqas = rows
            }
            step(FullRefreshPolicy.Step.CATEGORIES) { table("student_categories", "select=id,halaqa_id,name,active&order=name.asc&limit=500", forceRefresh = true) }
            step(FullRefreshPolicy.Step.RANKING) {
                // RC27.34: only the last ~2 months are kept offline for rankings (was every recitation ever, up to 10000 rows, every pull).
                val windowStart = LocalDate.now().minusDays(RANKING_CACHE_DAYS).toString()
                val rankingSource = rankingSourceRows(windowStart)
                cache.put(owner, CACHE_RANKING_SOURCE, rankingSource.toString())
                cache.put(owner, CACHE_RANKING_SOURCE_FROM, windowStart)
            }
            step(FullRefreshPolicy.Step.PLAN_EVENTS) { planEvents(forceRefresh = true, requireRemote = true) }
            // Warm the screens that must remain useful after connectivity/DNS disappears.
            step(FullRefreshPolicy.Step.PLAN_SNAPSHOTS) {
                planSnapshots(today, forceRefresh = true,
                    baseInputsFresh = results[FullRefreshPolicy.Step.STUDENTS] == true && results[FullRefreshPolicy.Step.PLANS] == true,
                    eventsFresh = results[FullRefreshPolicy.Step.PLAN_EVENTS] == true)
            }
            step(FullRefreshPolicy.Step.REPORTS) {
                reportRecitations(monthStart, today.toString(), "all", forceRefresh = true)
                reportSummary(monthStart, today.toString(), "all", "all", "all", forceRefresh = true,
                    reuseWarmedBase = results[FullRefreshPolicy.Step.PLANS] == true &&
                        results[FullRefreshPolicy.Step.PLAN_SNAPSHOTS] == true &&
                        cache.savedAt(owner, CACHE_PLAN_PHASES) != null && cache.savedAt(owner, CACHE_PLAN_PHASE_STATES) != null)
            }
            step(FullRefreshPolicy.Step.SUPERVISOR_VISITS) { table("supervisor_visits", "select=*&order=visit_date.desc&limit=300", forceRefresh = true) }
            step(FullRefreshPolicy.Step.GOALS) { table("student_goals", "select=*&period_start=lte.$today&period_end=gte.$today&limit=1000", forceRefresh = true) }
            // Supervision dashboard uses these exact projections; warm them so it can reopen fully offline.
            step(FullRefreshPolicy.Step.SUPERVISION) {
                val supervisionSessions = table("sessions", "select=*&order=session_date.desc&limit=300", forceRefresh = true)
                val supervisionPlanQuery = "select=id,scope_type,halaqa_id,student_id,category_id,plan_type,start_date,end_date,status,settings&status=neq.archived&limit=1000"
                val allPlans = if (results[FullRefreshPolicy.Step.PLANS] == true) cache.get(owner, CACHE_PLANS)?.let(::JSONArray) else null
                val activePlans = allPlans?.let { rows -> (0 until rows.length()).map { rows.getJSONObject(it) }
                    .filter { !it.isNull("status") && it.optString("status") != "archived" } }
                // The old unordered limit is safe to derive only when the complete source fits in it.
                if (allPlans != null && allPlans.length() < PLAN_ROWS_CEILING && activePlans != null && activePlans.size <= 1000) {
                    cacheTableProjection(owner, "smart_plans", supervisionPlanQuery, activePlans,
                        listOf("id", "scope_type", "halaqa_id", "student_id", "category_id", "plan_type", "start_date", "end_date", "status", "settings"))
                } else {
                    table("smart_plans", supervisionPlanQuery, forceRefresh = true)
                }
                val allHalaqas = warmedHalaqas
                val activeHalaqas = allHalaqas?.filter { it.optBoolean("active", false) }.orEmpty()
                if (allHalaqas != null && MobileCoreHead.activePrefixCovered(allHalaqas.size, activeHalaqas.size)) {
                    cacheTableProjection(owner, "halaqas", CORE_HALAQA_ACTIVE_QUERY, activeHalaqas.take(100), listOf("id", "name"))
                } else {
                    table("halaqas", CORE_HALAQA_ACTIVE_QUERY, forceRefresh = true)
                }
                val todaySessionIds = (0 until supervisionSessions.length()).mapNotNull { index ->
                    supervisionSessions.optJSONObject(index)?.takeIf {
                        it.optString("session_date") == today.toString() && it.optString("status") != "cancelled"
                    }?.optString("id")?.takeIf(String::isNotBlank)
                }
                if (todaySessionIds.isNotEmpty()) {
                    table(
                        "attendance_records",
                        "select=student_id,status&session_id=in.(${todaySessionIds.joinToString(",")})&limit=3000",
                        forceRefresh = true,
                    )
                }
            }
            step(FullRefreshPolicy.Step.ANNOUNCEMENTS) { table("announcements", "select=*&order=pinned.desc&order=publish_at.desc&limit=200", forceRefresh = true) }
            step(FullRefreshPolicy.Step.FORUM) {
                table("forum_posts", "select=*&order=pinned.desc&order=created_at.desc&limit=200", forceRefresh = true)
                table("forum_comments", "select=*&order=created_at.asc&limit=1000", forceRefresh = true)
            }
            val now = System.currentTimeMillis()
            val success = FullRefreshPolicy.isSuccess(results)
            cache.put(owner, CACHE_FULL_REFRESH_AT, FullRefreshPolicy.lastStampToStore(now, success, FULL_REFRESH_MIN_GAP_MS).toString())
            val meta = offlineDb.syncMeta().get(owner) ?: SyncMetaEntity(owner)
            offlineDb.syncMeta().put(
                if (success) meta.copy(lastPullAt = now, lastError = FullRefreshPolicy.errorText(results)?.let { "partial:$it" })
                else meta.copy(lastError = "refresh failed:" + (FullRefreshPolicy.errorText(results) ?: "no result")),
            )
            check(success) { "Critical remote refresh failed" }
        } finally {
            fullRefreshRunning = false
        }
    }

    fun scheduleBackgroundRefresh() {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "halaqati-background-refresh",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<FullSyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(5, java.util.concurrent.TimeUnit.SECONDS)
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
                .build(),
        )
    }

    fun lastSyncInstant(): String? {
        val owner = currentUserId() ?: return null
        val meta = offlineDb.syncMeta().get(owner) ?: return null
        val millis = listOfNotNull(meta.lastPushAt, meta.lastPullAt).maxOrNull() ?: return null
        return java.time.Instant.ofEpochMilli(millis).toString()
    }

    private fun markPushed(owner: String) {
        val old = offlineDb.syncMeta().get(owner) ?: SyncMetaEntity(owner)
        offlineDb.syncMeta().put(old.copy(lastPushAt = System.currentTimeMillis()))
    }

    fun scheduleSync() {
        val now = System.currentTimeMillis()
        if (now - lastScheduleSyncAt < 4_000L) return
        lastScheduleSyncAt = now
        WorkManager.getInstance(context).enqueueUniqueWork(
            "halaqati-sync-now",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
                .build(),
        )
    }

    companion object {
        internal val parallelChildTables = setOf(
            "attendance_records",
            "student_daily_notes",
            "educational_assessments",
            "recitation_entries",
            "sard_juz_approvals",
        )

        private fun isParallelSafeMethod(method: String): Boolean =
            method.equals("POST", ignoreCase = true) || method.equals("POST_IF_ABSENT", ignoreCase = true)

        internal fun isParallelizableChild(
            item: OfflineQueue.Item,
            parsed: JSONObject?,
            failedSessionIds: Set<String>,
            pendingSessionCreates: Set<String>,
        ): Boolean {
            if (!isParallelSafeMethod(item.method) || parsed == null) return false
            val isEducationRpc = item.path == "/rest/v1/rpc/rc_save_education_score_v12"
            val isChildTable = item.entityTable in parallelChildTables &&
                item.path.substringBefore('?') == "/rest/v1/${item.entityTable}"
            if (!isEducationRpc && !isChildTable) return false
            val parentSession = parsed.optString("session_id").takeIf { it.isNotBlank() }
                ?: parsed.optString("p_session_id").takeIf { it.isNotBlank() }
            return parentSession == null || (parentSession !in failedSessionIds && parentSession !in pendingSessionCreates)
        }

        /**
         * Returns a canonical logical conflict key ONLY when [item] is a parallel-safe POST/POST_IF_ABSENT
         * whose logical record identity is 100% confirmed. Returns `null` for PATCH/DELETE, null/invalid body,
         * or missing/ambiguous key fields so the batcher forces sequential execution (preserving `detectConflict`
         * and preventing ID-vs-natural-key races).
         */
        internal fun parallelConflictKey(item: OfflineQueue.Item, parsed: JSONObject?): String? {
            if (!isParallelSafeMethod(item.method) || parsed == null) return null
            if (item.path == "/rest/v1/rpc/rc_save_education_score_v12") {
                val pSession = parsed.optString("p_session_id").trim()
                val pStudent = parsed.optString("p_student_id").trim()
                val pMetric = parsed.optString("p_metric").trim()
                return if (pSession.isNotEmpty() && pStudent.isNotEmpty() && pMetric.isNotEmpty()) {
                    "edu:$pSession:$pStudent:$pMetric"
                } else null
            }
            val table = item.entityTable ?: return null
            if (table !in parallelChildTables || item.path.substringBefore('?') != "/rest/v1/$table") return null
            val sid = parsed.optString("session_id").trim()
            val student = parsed.optString("student_id").trim()
            return when (table) {
                "attendance_records" -> if (sid.isNotEmpty() && student.isNotEmpty()) "att:$sid:$student" else null
                "student_daily_notes" -> if (sid.isNotEmpty() && student.isNotEmpty()) "note:$sid:$student" else null
                "educational_assessments" -> {
                    val metric = parsed.optString("metric").trim()
                    if (sid.isNotEmpty() && student.isNotEmpty() && metric.isNotEmpty()) "edu:$sid:$student:$metric" else null
                }
                "recitation_entries" -> {
                    val bodyId = parsed.optString("id").trim()
                    val entityId = item.entityId?.trim().orEmpty()
                    val canonicalId = when {
                        bodyId.isNotEmpty() && entityId.isNotEmpty() && bodyId != entityId -> ""
                        bodyId.isNotEmpty() -> bodyId
                        else -> entityId
                    }
                    if (sid.isNotEmpty() && canonicalId.isNotEmpty()) "rec:$canonicalId" else null
                }
                "sard_juz_approvals" -> {
                    val juz = if (parsed.has("juz") && !parsed.isNull("juz")) parsed.optInt("juz", -1) else -1
                    if (student.isNotEmpty() && juz in 1..30) "sard:$student:$juz" else null
                }
                else -> null
            }
        }

        internal inline fun runSyncFlushEnvelope(
            inFlightCounter: java.util.concurrent.atomic.AtomicInteger,
            hasWork: Boolean,
            bumpStartEpoch: () -> Unit,
            onFinallyBeforeRelease: () -> Unit,
            block: () -> Int,
        ): Int {
            inFlightCounter.incrementAndGet()
            return try {
                if (hasWork) bumpStartEpoch()
                block()
            } finally {
                try {
                    onFinallyBeforeRelease()
                } finally {
                    inFlightCounter.decrementAndGet()
                }
            }
        }

        internal fun isReportFresh(
            capturedEpoch: Long,
            currentEpoch: Long,
            inFlightSyncFlushes: Int,
            pendingCount: Int,
        ): Boolean = inFlightSyncFlushes == 0 && pendingCount == 0 && capturedEpoch == currentEpoch
    }

}


/** RC27.8: builds a [HifzSpanRules.Entry] from a recitation_entries JSON row (ayah fields may be missing/null). */
internal fun hifzSpanEntryOf(row: JSONObject): com.mohammedsamir.halaqati.plans.HifzSpanRules.Entry {
    fun i(k: String): Int? = if (row.has(k) && !row.isNull(k)) row.optInt(k, -1).takeIf { it > 0 } else null
    return com.mohammedsamir.halaqati.plans.HifzSpanRules.Entry(
        i("start_surah"), i("start_ayah"), i("end_surah"), i("end_ayah"),
        row.optDouble("pages_count", 0.0).coerceAtLeast(0.0),
    )
}

/** RC27.8: "التلاوة والتجويد" is one program: filtering by either session type matches both. */
internal fun sessionTypeQuery(sessionType: String): String = when (sessionType) {
    "all" -> ""
    "tajweed", "tilawah" -> "&sessions.session_type=in.(tajweed,tilawah)"
    else -> "&sessions.session_type=eq.$sessionType"
}
