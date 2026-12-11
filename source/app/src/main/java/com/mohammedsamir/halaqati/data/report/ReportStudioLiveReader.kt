package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.data.AccountAccessPolicy
import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import java.time.LocalDate
import java.util.Collections
import java.util.concurrent.CancellationException

data class LiveAttendanceRow(val studentId: String, val studentName: String, val sessionDate: String, val status: String)

/** In-memory, recorded-attendance draft only. Not a complete roster, authorized snapshot or export receipt. */
class LiveAttendanceDraft internal constructor(
    val accountId: String,
    val halaqaId: String,
    val from: String,
    val to: String,
    val readAtMillis: Long,
    val rows: List<LiveAttendanceRow>,
    internal val binding: String,
    internal val role: UserRole,
    internal val mutationEpoch: Long,
)

internal interface LiveAttendancePort {
    fun binding(accountId: String): String
    fun profile(accountId: String): Profile
    fun scopeAllowed(accountId: String, halaqaId: String): Boolean
    fun pending(accountId: String): Int
    fun mutationEpoch(): Long
    fun attendance(accountId: String, halaqaId: String, from: String, to: String): List<LiveAttendanceRow>
}

internal object ReportStudioReadCount {
    const val REQUEST_LIMIT = 1000
    fun isComplete(contentRange: String?, size: Int): Boolean =
        size in 0 until REQUEST_LIMIT &&
            contentRange == if (size == 0) "*/0" else "0-${size - 1}/$size"
}

/** Blocking I/O; Android caller runs on Dispatchers.IO. Neither cache nor export is permitted. */
class ReportStudioLiveReader internal constructor(
    private val port: LiveAttendancePort,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(repo: HalaqatiRepository) : this(RepositoryAttendancePort(repo))

    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    private fun authorize(account: String, circle: String, expectedBinding: String, epoch: Long): UserRole {
        val profile = port.profile(account)
        check(profile.id == account && AccountAccessPolicy.allowsOperational(profile) &&
            profile.role in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)) { "Report access denied" }
        check(port.scopeAllowed(account, circle)) { "Report scope denied" }
        check(port.pending(account) == 0 && port.mutationEpoch() == epoch && port.binding(account) == expectedBinding) {
            "Report session or pending data changed"
        }
        return profile.role
    }

    fun readAttendance(accountId: String, halaqaId: String, from: String, to: String): LiveAttendanceDraft {
        require(uuid.matches(accountId) && uuid.matches(halaqaId)) { "Invalid report scope" }
        val first = LocalDate.parse(from)
        val last = LocalDate.parse(to)
        require(first.toString() == from && last.toString() == to && !last.isBefore(first)) { "Invalid report period" }
        val binding = port.binding(accountId)
        val epoch = port.mutationEpoch()
        val role = authorize(accountId, halaqaId, binding, epoch)
        val rows = Collections.unmodifiableList(port.attendance(accountId, halaqaId, from, to).toList())
        val at = clock()
        check(rows.size < ReportStudioReadCount.REQUEST_LIMIT)
        check(role == authorize(accountId, halaqaId, binding, epoch)) { "Report role changed" }
        return LiveAttendanceDraft(accountId, halaqaId, from, to, at, rows, binding, role, epoch)
    }

    /** No durable permission epoch exists yet; re-read instead of treating a prior draft as authorization. */
    fun revalidate(draft: LiveAttendanceDraft): Boolean = try {
        val latest = readAttendance(draft.accountId, draft.halaqaId, draft.from, draft.to)
        latest.binding == draft.binding && latest.role == draft.role &&
            latest.mutationEpoch == draft.mutationEpoch && latest.rows == draft.rows
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}

private class RepositoryAttendancePort(private val repo: HalaqatiRepository) : LiveAttendancePort {
    override fun binding(accountId: String) = repo.reportStudioSessionBinding(accountId)
    override fun profile(accountId: String) = repo.reportStudioProfile(accountId)
    override fun scopeAllowed(accountId: String, halaqaId: String) = repo.reportStudioScopeAllowed(accountId, halaqaId)
    override fun pending(accountId: String): Int {
        check(repo.currentUserId() == accountId)
        return repo.pendingQueueSize() + repo.blockedQueueSize() + repo.conflictQueueSize()
    }
    override fun mutationEpoch() = repo.localMutationEpoch.value
    override fun attendance(accountId: String, halaqaId: String, from: String, to: String) =
        repo.reportStudioAttendance(accountId, halaqaId, from, to)
}
