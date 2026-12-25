package com.mohammedsamir.halaqati.ui.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.data.PerfLog
import com.mohammedsamir.halaqati.model.SessionRow
import com.mohammedsamir.halaqati.model.Student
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

data class SessionsUiState(
    val ownerId: String? = null,
    val showArchived: Boolean = false,
    val rows: List<SessionRow> = emptyList(),
    val students: List<Student> = emptyList(),
    val halaqas: List<JSONObject> = emptyList(),
    val membershipsByHalaqa: Map<String, Set<String>> = emptyMap(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val message: String? = null,
    val lastUpdatedAt: Long = 0L,
)

/**
 * Account-scoped StateFlow holder for SessionsScreen.
 * Publishes Room sessions first (TTFD), then loads students, halaqas, and memberships in parallel.
 */
class SessionsViewModel(
    private val repository: HalaqatiRepository = AppGraph.repo,
) : ViewModel() {
    private val _state = MutableStateFlow(SessionsUiState())
    val state: StateFlow<SessionsUiState> = _state.asStateFlow()

    private var boundOwner: String? = null
    private var loadJob: Job? = null
    private var loadGeneration = 0L
    private var inFlightForce = false

    fun bind(ownerId: String?, showArchived: Boolean) {
        val ownerChanged = boundOwner != ownerId
        val archiveChanged = _state.value.showArchived != showArchived
        if (ownerChanged) {
            boundOwner = ownerId
            loadJob?.cancel()
            loadGeneration++
            inFlightForce = false
            _state.value = SessionsUiState(ownerId = ownerId, showArchived = showArchived, loading = true)
        } else if (archiveChanged) {
            _state.value = _state.value.copy(showArchived = showArchived)
        }
        if (ownerChanged || archiveChanged || _state.value.lastUpdatedAt == 0L) {
            reload(showArchived = showArchived, force = false)
        }
    }

    fun reload(showArchived: Boolean = _state.value.showArchived, force: Boolean = false) {
        val owner = repository.currentUserId()
        if (boundOwner != owner) {
            boundOwner = owner
            _state.value = SessionsUiState(ownerId = owner, showArchived = showArchived, loading = true)
        }
        val active = loadJob?.isActive == true
        if (active && (!force || inFlightForce)) return
        if (active && force) loadJob?.cancel()
        inFlightForce = force
        val generation = ++loadGeneration
        val startedNs = System.nanoTime()

        loadJob = viewModelScope.launch {
            val current = _state.value
            _state.value = current.copy(
                showArchived = showArchived,
                loading = current.rows.isEmpty(),
                refreshing = force && current.rows.isNotEmpty(),
            )
            try {
                // Stage 1: publish sessions list immediately from Room / cache before supporting datasets.
                val sessionRows = withContext(Dispatchers.IO) {
                    repository.sessions(forceRefresh = force, includeArchived = showArchived)
                }
                if (boundOwner != owner || generation != loadGeneration) return@launch
                val filteredRows = if (showArchived) sessionRows.filter { it.archived } else sessionRows.filterNot { it.archived }
                _state.value = _state.value.copy(
                    ownerId = owner,
                    showArchived = showArchived,
                    rows = filteredRows,
                    loading = false,
                    message = null,
                    lastUpdatedAt = System.currentTimeMillis(),
                )
                PerfLog.record("sessions: list-ttfd", (System.nanoTime() - startedNs) / 1_000_000L)

                // Stage 2: load students, halaqas, and memberships in parallel without blocking the list.
                val supporting = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val studentsDeferred = async { repository.students(forceRefresh = force) }
                        val halaqasDeferred = async {
                            val h = repository.table(
                                "halaqas",
                                "select=id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on&order=name.asc&limit=200",
                                forceRefresh = force,
                            )
                            (0 until h.length()).mapNotNull { h.optJSONObject(it) }
                        }
                        val membershipsDeferred = async {
                            val m = repository.studentHalaqaMemberships(forceRefresh = force)
                            (0 until m.length()).mapNotNull { m.optJSONObject(it) }
                                .filter { it.optString("status", "active") == "active" }
                                .groupBy { it.optString("halaqa_id") }
                                .mapValues { (_, list) ->
                                    list.mapNotNull { it.optString("student_id").takeIf(String::isNotBlank) }.toSet()
                                }
                        }
                        SupportingSessionData(
                            students = studentsDeferred.await(),
                            halaqas = halaqasDeferred.await(),
                            memberships = membershipsDeferred.await(),
                        )
                    }
                }
                if (boundOwner != owner || generation != loadGeneration) return@launch
                _state.value = _state.value.copy(
                    students = supporting.students,
                    halaqas = supporting.halaqas,
                    membershipsByHalaqa = supporting.memberships,
                    message = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (boundOwner != owner || generation != loadGeneration) return@launch
                _state.value = _state.value.copy(
                    message = e.message ?: "تعذر تحميل الجلسات",
                )
            } finally {
                if (generation == loadGeneration) {
                    inFlightForce = false
                    _state.value = _state.value.copy(loading = false, refreshing = false)
                }
            }
        }
    }

    fun upsertSessionRows(updated: List<SessionRow>) {
        if (updated.isEmpty()) return
        val ids = updated.map { it.id }.toSet()
        val merged = (updated + _state.value.rows.filterNot { it.id in ids || it.archived })
            .sortedByDescending { it.date }
        _state.value = _state.value.copy(showArchived = false, rows = merged, message = null)
    }

    fun replaceSessionRow(updated: SessionRow, showArchived: Boolean) {
        val next = _state.value.rows.map { if (it.id == updated.id) updated else it }
            .filter { if (showArchived) it.archived else !it.archived }
            .sortedByDescending { it.date }
        _state.value = _state.value.copy(rows = next)
    }

    private data class SupportingSessionData(
        val students: List<Student>,
        val halaqas: List<JSONObject>,
        val memberships: Map<String, Set<String>>,
    )
}
