package com.mohammedsamir.halaqati.ui.plans

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.data.IncompletePlanEvidenceException
import com.mohammedsamir.halaqati.data.PerfLog
import com.mohammedsamir.halaqati.data.PlanMonthlyLastKnown
import com.mohammedsamir.halaqati.data.PlanSnapshot
import com.mohammedsamir.halaqati.plans.PlanHistoryRules
import com.mohammedsamir.halaqati.model.PlanRow
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.Student
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate

data class PlansUiState(
    val ownerId: String? = null,
    val rows: List<PlanSnapshot> = emptyList(),
    val lastGood: List<PlanMonthlyLastKnown> = emptyList(),
    val allPlans: List<PlanRow> = emptyList(),
    val students: List<Student> = emptyList(),
    val halaqas: List<JSONObject> = emptyList(),
    val categories: List<JSONObject> = emptyList(),
    val monthArchives: List<PlanHistoryRules.ArchiveInput> = emptyList(),
    val online: Boolean = true,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val message: String? = null,
    val messageKind: String = "info",
    val lastUpdatedAt: Long = 0L,
)

/**
 * Account-scoped StateFlow holder for Smart Plans with Single-Flight refresh coalescing.
 * Preserves valid projections across screen navigation and transient errors while keeping
 * LocalContinuation / Incomplete evidence states explicit.
 */
class PlansViewModel(
    private val repository: HalaqatiRepository = AppGraph.repo,
) : ViewModel() {
    private val _state = MutableStateFlow(PlansUiState())
    val state: StateFlow<PlansUiState> = _state.asStateFlow()

    private var boundOwner: String? = null
    private var loadJob: Job? = null
    private var loadGeneration = 0L
    private var lastHandledEpochs: Triple<String, Long, Long>? = null
    private var inFlightForce = false

    fun bind(profile: Profile, syncEpoch: Long, remoteCoreEpoch: Long) {
        val ownerChanged = boundOwner != profile.id
        if (ownerChanged) {
            boundOwner = profile.id
            loadJob?.cancel()
            loadGeneration++
            inFlightForce = false
            lastHandledEpochs = null
            _state.value = PlansUiState(ownerId = profile.id, loading = true)
        }
        val key = Triple(profile.id, syncEpoch, remoteCoreEpoch)
        if (!ownerChanged && lastHandledEpochs == key && _state.value.lastUpdatedAt > 0L) return
        lastHandledEpochs = key
        reload(profile = profile, force = false)
    }

    fun refresh(profile: Profile, force: Boolean = true, triggerGlobalSync: (() -> Unit)? = null) {
        reload(profile = profile, force = force, triggerGlobalSync = triggerGlobalSync)
    }

    fun reload(profile: Profile, force: Boolean = false, triggerGlobalSync: (() -> Unit)? = null) {
        if (boundOwner != profile.id) {
            boundOwner = profile.id
            _state.value = PlansUiState(ownerId = profile.id, loading = true)
        }
        val active = loadJob?.isActive == true
        if (active && (!force || inFlightForce)) return
        if (active && force) loadJob?.cancel()
        inFlightForce = force
        val generation = ++loadGeneration
        val canManage = profile.role in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)
        val startedNs = System.nanoTime()

        loadJob = viewModelScope.launch {
            val current = _state.value
            _state.value = current.copy(
                loading = current.rows.isEmpty(),
                refreshing = force && current.rows.isNotEmpty(),
            )
            val isLinkedRole = profile.role == UserRole.GUARDIAN || profile.role == UserRole.STUDENT
            try {
                val today = LocalDate.now()
                val isOnline = withContext(Dispatchers.IO) { repository.online() }

                // Emit cached Room snapshots immediately on frame 1 even when online,
                // then refresh from the network silently in the background.
                if (current.rows.isEmpty()) {
                    val cachedSnapshots = withContext(Dispatchers.IO) {
                        runCatchingCancellable { repository.cachedPlanSnapshots(today) }.getOrNull()
                    }
                    if (boundOwner != profile.id || generation != loadGeneration) return@launch
                    if (cachedSnapshots != null) {
                        val cachedVisibleRows = if (isLinkedRole) {
                            val allowed = withContext(Dispatchers.IO) {
                                runCatchingCancellable {
                                    repository.guardianChildren(forceRefresh = false, requireFresh = false)
                                        .map { it.id }.toSet()
                                }.getOrDefault(emptySet())
                            }
                            cachedSnapshots.filter { it.student.id in allowed }
                        } else cachedSnapshots
                        if (boundOwner != profile.id || generation != loadGeneration) return@launch
                        _state.value = _state.value.copy(
                            ownerId = profile.id,
                            rows = cachedVisibleRows,
                            online = isOnline,
                            loading = false,
                            refreshing = isOnline || force,
                            lastUpdatedAt = System.currentTimeMillis(),
                        )
                        PerfLog.record("plans: screen-cached-ttfd", (System.nanoTime() - startedNs) / 1_000_000L)
                    }
                }

                val batch = withContext(Dispatchers.IO) { repository.planSnapshotsForDisplay(today, forceRefresh = force) }
                if (boundOwner != profile.id || generation != loadGeneration) return@launch

                val loadedSnapshots = batch.snapshots
                val visibleRows = if (isLinkedRole) {
                    val allowed = withContext(Dispatchers.IO) {
                        repository.guardianChildren(forceRefresh = isOnline || force, requireFresh = isOnline)
                            .map { it.id }.toSet()
                    }
                    loadedSnapshots.filter { it.student.id in allowed }
                } else loadedSnapshots

                val missing = batch.unavailableStudentIds
                val noticeMsg = if (missing.isNotEmpty()) "بيانات بعض الخطط غير مكتملة؛ المعروض هو الخطط المؤكدة فقط." else null
                val noticeKind = if (missing.isNotEmpty()) "error" else "info"

                // Publish primary plan cards immediately before loading secondary management metadata.
                _state.value = _state.value.copy(
                    ownerId = profile.id,
                    rows = visibleRows,
                    online = isOnline,
                    loading = false,
                    message = noticeMsg,
                    messageKind = noticeKind,
                    lastUpdatedAt = System.currentTimeMillis(),
                )
                PerfLog.record("plans: screen-ttfd", (System.nanoTime() - startedNs) / 1_000_000L)

                if (canManage) {
                    val secondary = withContext(Dispatchers.IO) {
                        coroutineScope {
                            val lastGoodDeferred = async {
                                if (missing.isNotEmpty()) {
                                    repository.lastKnownPlanProgress().filter { p ->
                                        p.studentId in missing && visibleRows.none { it.student.id == p.studentId && it.plan.id == p.planId }
                                    }
                                } else emptyList()
                            }
                            val allPlansDeferred = async { repository.cachedPlans(profile.id) ?: repository.plans() }
                            val studentsDeferred = async { repository.students() }
                            val halaqasDeferred = async {
                                val arr = repository.table("halaqas", "select=id,name,active&order=name.asc&limit=200")
                                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                            }
                            val categoriesDeferred = async {
                                val arr = repository.table("student_categories", "select=id,halaqa_id,name,active&order=name.asc&limit=500")
                                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                            }
                            val archivesDeferred = async {
                                runCatching {
                                    val arr = repository.table(
                                        "smart_plan_month_archives",
                                        "select=id,source_plan_id,student_id,halaqa_id,period_month,plan_title,target_pages,done_pages&order=period_month.desc&limit=2000",
                                        forceRefresh = force,
                                    )
                                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { o ->
                                        PlanHistoryRules.ArchiveInput(
                                            id = o.optString("id"),
                                            sourcePlanId = o.optString("source_plan_id").takeIf { it.isNotBlank() && it != "null" },
                                            studentId = o.optString("student_id"),
                                            halaqaId = o.optString("halaqa_id").takeIf { it.isNotBlank() && it != "null" },
                                            periodMonth = o.optString("period_month").takeIf { it.isNotBlank() && it != "null" },
                                            title = o.optString("plan_title").let { if (it == "null") "" else it },
                                            target = o.optDouble("target_pages", 0.0),
                                            done = o.optDouble("done_pages", 0.0),
                                        )
                                    }
                                }.getOrDefault(_state.value.monthArchives)
                            }
                            SecondaryPlansData(
                                lastGood = lastGoodDeferred.await(),
                                allPlans = allPlansDeferred.await(),
                                students = studentsDeferred.await(),
                                halaqas = halaqasDeferred.await(),
                                categories = categoriesDeferred.await(),
                                monthArchives = archivesDeferred.await(),
                            )
                        }
                    }
                    if (boundOwner != profile.id || generation != loadGeneration) return@launch
                    _state.value = _state.value.copy(
                        lastGood = secondary.lastGood,
                        allPlans = secondary.allPlans,
                        students = secondary.students,
                        halaqas = secondary.halaqas,
                        categories = secondary.categories,
                        monthArchives = secondary.monthArchives,
                    )
                }
                if (force && isOnline) {
                    triggerGlobalSync?.invoke()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (boundOwner != profile.id || generation != loadGeneration) return@launch
                val keepPreviousRows = _state.value.rows.isNotEmpty()
                val fallbackLastGood = if (!keepPreviousRows && canManage) {
                    runCatchingCancellable { withContext(Dispatchers.IO) { repository.lastKnownPlanProgress() } }
                        .getOrDefault(emptyList())
                } else _state.value.lastGood
                val isIncomplete = e is IncompletePlanEvidenceException
                _state.value = _state.value.copy(
                    rows = if (keepPreviousRows) _state.value.rows else emptyList(),
                    lastGood = fallbackLastGood,
                    message = when {
                        isIncomplete -> "بيانات آخر مزامنة — المقرر غير مؤكد بدون اتصال"
                        keepPreviousRows -> "تعذر تحديث الخطط الآن؛ المعروض آخر نسخة محلية صالحة."
                        else -> "بيانات الخطط غير مكتملة؛ المقرر الحالي غير مؤكد. حدّث عند توفر الاتصال."
                    },
                    messageKind = if (isIncomplete) "warning" else "error",
                )
            } finally {
                if (generation == loadGeneration) {
                    inFlightForce = false
                    _state.value = _state.value.copy(loading = false, refreshing = false)
                }
            }
        }
    }

    private data class SecondaryPlansData(
        val lastGood: List<PlanMonthlyLastKnown>,
        val allPlans: List<PlanRow>,
        val students: List<Student>,
        val halaqas: List<JSONObject>,
        val categories: List<JSONObject>,
        val monthArchives: List<PlanHistoryRules.ArchiveInput>,
    )
}
