package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.data.AccountAccessPolicy
import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import java.time.LocalDate
import java.util.Collections
import java.util.concurrent.CancellationException

data class LiveAttendanceRow(val studentId: String, val studentName: String, val sessionDate: String, val status: String, val recordId: String = "", val sessionId: String = "")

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

/** A recorded source row, not an official metric or a complete roster. */
data class LiveReportRow(val studentId: String, val studentName: String, val sessionDate: String, val detail: String, val recordId: String = "", val sessionId: String = "", val sourceKind: String = "record")

class LiveReportDraft internal constructor(
    val accountId: String,
    val halaqaId: String,
    val from: String,
    val to: String,
    val type: ReportTypeV2,
    val readAtMillis: Long,
    val rows: List<LiveReportRow>,
    internal val binding: String,
    internal val role: UserRole,
    internal val mutationEpoch: Long,
)

internal val liveEvidenceFamilies = setOf(ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.ATTENDANCE, ReportTypeV2.RECITATION_LOG, ReportTypeV2.RECITATION_MATRIX, ReportTypeV2.BEHAVIOR_GROUP, ReportTypeV2.POINTS, ReportTypeV2.PLANS)

/** Recorded cells only; no expected roster or atomic multi-source claim. */
internal fun buildRecordedMatrix(attendance: List<LiveAttendanceRow>, recitation: List<LiveReportRow>): List<LiveReportRow> {
    val events = attendance.map {
        check(it.sessionId.isNotBlank() && it.recordId.isNotBlank())
        LiveReportRow(it.studentId, it.studentName, it.sessionDate, "الحضور المسجل: ${it.status}", it.recordId, it.sessionId)
    } + recitation
    return events.groupBy {
        check(it.sessionId.isNotBlank() && it.recordId.isNotBlank())
        it.studentId to it.sessionId
    }.values.map { group ->
        val first = group.first()
        check(group.all { it.studentName == first.studentName && it.sessionDate == first.sessionDate })
        first.copy(detail = group.joinToString(" · ") { it.detail }, recordId = group.joinToString(",") { it.recordId })
    }.sortedWith(compareBy<LiveReportRow> { it.studentName }.thenBy { it.studentId }.thenBy { it.sessionDate }.thenBy { it.sessionId })
}

internal interface LiveAttendancePort {
    fun binding(accountId: String): String
    fun profile(accountId: String): Profile
    fun scopeAllowed(accountId: String, halaqaId: String): Boolean
    fun pending(accountId: String): Int
    fun mutationEpoch(): Long
    fun attendance(accountId: String, halaqaId: String, from: String, to: String): List<LiveAttendanceRow>
    fun report(accountId: String, halaqaId: String, from: String, to: String, type: ReportTypeV2): List<LiveReportRow>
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

    private fun validateScope(accountId: String, halaqaId: String, from: String, to: String) {
        require(uuid.matches(accountId) && uuid.matches(halaqaId)) { "Invalid report scope" }
        val first = LocalDate.parse(from)
        val last = LocalDate.parse(to)
        require(first.toString() == from && last.toString() == to && !last.isBefore(first)) { "Invalid report period" }
    }

    internal fun <T> checkedRead(account: String, circles: Set<String>, from: String, to: String, read: () -> T): T {
        require(circles.isNotEmpty())
        val binding = port.binding(account)
        val epoch = port.mutationEpoch()
        val roles = circles.associateWith {
            validateScope(account, it, from, to)
            authorize(account, it, binding, epoch)
        }
        val result = read()
        roles.forEach { (id, role) -> check(authorize(account, id, binding, epoch) == role) }
        return result
    }

    fun readAttendance(accountId: String, halaqaId: String, from: String, to: String): LiveAttendanceDraft {
        validateScope(accountId, halaqaId, from, to)
        val binding = port.binding(accountId)
        val epoch = port.mutationEpoch()
        val role = authorize(accountId, halaqaId, binding, epoch)
        val rows = Collections.unmodifiableList(port.attendance(accountId, halaqaId, from, to).toList())
        val at = clock()
        check(rows.size < ReportStudioReadCount.REQUEST_LIMIT)
        check(role == authorize(accountId, halaqaId, binding, epoch)) { "Report role changed" }
        return LiveAttendanceDraft(accountId, halaqaId, from, to, at, rows, binding, role, epoch)
    }

    fun readReport(accountId: String, halaqaId: String, from: String, to: String, type: ReportTypeV2): LiveReportDraft {
        require(type in liveEvidenceFamilies) { "Report family not wired" }
        validateScope(accountId, halaqaId, from, to)
        val binding = port.binding(accountId)
        val epoch = port.mutationEpoch()
        val role = authorize(accountId, halaqaId, binding, epoch)
        val source = when (type) {
            ReportTypeV2.SUMMARY_COMPACT -> {
                // Explicit recorded evidence only. Separate requests do not prove a single DB snapshot.
                val attendance = port.attendance(accountId, halaqaId, from, to).map {
                    val label = when (it.status) {
                        "present" -> "حاضر"
                        "absent" -> "غائب"
                        "late" -> "متأخر"
                        "excused" -> "بعذر"
                        else -> error("Invalid attendance status")
                    }
                    LiveReportRow(it.studentId,it.studentName,it.sessionDate,label,it.recordId,it.sessionId,"attendance")
                }
                val recitations = port.report(accountId,halaqaId,from,to,ReportTypeV2.RECITATION_LOG)
                    .map { it.copy(sourceKind = "recitation") }
                attendance + recitations
            }
            ReportTypeV2.ATTENDANCE -> {
            port.attendance(accountId, halaqaId, from, to).map {
                LiveReportRow(it.studentId, it.studentName, it.sessionDate, when (it.status) {
                    "present" -> "حاضر"
                    "absent" -> "غائب"
                    "late" -> "متأخر"
                    "excused" -> "بعذر"
                    else -> error("Invalid attendance status")
                }, it.recordId, it.sessionId)
            }
        }
            ReportTypeV2.RECITATION_MATRIX -> {
                val attendance = port.attendance(accountId, halaqaId, from, to)
                val recitation = port.report(accountId, halaqaId, from, to, ReportTypeV2.RECITATION_LOG)
                buildRecordedMatrix(attendance, recitation)
            }
            else -> port.report(accountId, halaqaId, from, to, type)
        }
        val rows = Collections.unmodifiableList(source.toList())
        val at = clock()
        check(rows.size < ReportStudioReadCount.REQUEST_LIMIT)
        check(role == authorize(accountId, halaqaId, binding, epoch)) { "Report role changed" }
        return LiveReportDraft(accountId, halaqaId, from, to, type, at, rows, binding, role, epoch)
    }

    fun revalidate(draft: LiveReportDraft): Boolean = try {
        val latest = readReport(draft.accountId, draft.halaqaId, draft.from, draft.to, draft.type)
        latest.binding == draft.binding && latest.role == draft.role &&
            latest.mutationEpoch == draft.mutationEpoch && latest.rows == draft.rows
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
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
    override fun report(accountId: String, halaqaId: String, from: String, to: String, type: ReportTypeV2) =
        repo.reportStudioEvidence(accountId, halaqaId, from, to, type)
}
