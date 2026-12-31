package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.data.ReportNetworkStats
import com.mohammedsamir.halaqati.data.AccountAccessPolicy
import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import java.time.LocalDate
import java.util.Collections
import java.util.concurrent.CancellationException

data class LiveAttendanceRow(val studentId: String, val studentName: String, val sessionDate: String, val status: String, val recordId: String = "", val sessionId: String = "", val sessionClosed: Boolean = false)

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
data class LiveReportRow(val studentId: String, val studentName: String, val sessionDate: String, val detail: String, val recordId: String = "", val sessionId: String = "", val sourceKind: String = "record", val closedAttendance: String? = null, val quranRange: RecordedQuranRangeV2? = null, val recordedAttendance:String?=null, val matrixEntries:List<LiveReportRow> = emptyList(), val recordedAt:String?=null, val teacherNote:String?=null, val behaviorState:String?=null, val behaviorScore:String?=null)

internal data class EmeraldBranding(val halaqaName:String,val halaqaLogo:String?,val centerName:String?,val centerLogo:String?)
internal data class EmeraldRosterStudent(val id:String,val name:String,val track:String,val category:String?, val categoryId:String? = null)
internal data class EmeraldPlanArchive(val studentId:String,val month:String,val planType:String,val title:String,val target:String?,val done:String?,val sardTarget:String?,val sardDone:String?)
internal data class EmeraldBadge(val studentId:String,val code:String,val title:String,val month:String)
internal data class EmeraldScopeEvidence(val students:List<EmeraldRosterStudent>,val closedDates:List<String>,val closedSessionIds:List<String>,val closedKinds:Map<String,String> = emptyMap())
internal val emeraldComprehensiveTypes=setOf(ReportTypeV2.SUMMARY_COMPACT,ReportTypeV2.SUMMARY_ANALYTIC,ReportTypeV2.WEEKLY,ReportTypeV2.MONTHLY)
internal val audienceTypes = emeraldComprehensiveTypes + setOf(ReportTypeV2.RECITATION_MATRIX, ReportTypeV2.BEHAVIOR_GROUP)
internal val emeraldScopedTypes=emeraldComprehensiveTypes+setOf(ReportTypeV2.RECITATION_MATRIX,ReportTypeV2.ATTENDANCE,ReportTypeV2.INDIVIDUAL,ReportTypeV2.BEHAVIOR_GROUP,ReportTypeV2.BEHAVIOR_INDIVIDUAL,ReportTypeV2.PLANS,ReportTypeV2.AWARDS)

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
    val studentId: String? = null,
    val track: String = "all",
    val sessionType: String = "all",
    /** Supporting recitation links for the attendance-only family; never displayed as attendance rows. */
    internal val attendanceSupport: List<LiveReportRow>? = null,
    internal val atomicFingerprint: String? = null,
    internal val atomicActivityMetrics: List<com.mohammedsamir.halaqati.domain.report.v2.analytics.AtomicActivityMetricV2>? = null,
    internal val emeraldScope: EmeraldScopeEvidence? = null,
    internal val emeraldPlans:List<EmeraldPlanArchive>? = null,
    internal val emeraldBadges:List<EmeraldBadge>? = null,
    internal val emeraldBranding:EmeraldBranding? = null,
    val audience: Set<String> = emptySet(),
    internal val coreRevision: String? = null,
)

internal data class CoreReportSnapshot(val revision:String,val role:UserRole,
    val atomic:AtomicSessionSourceV2.Evidence,
    val scope:EmeraldScopeEvidence,val branding:EmeraldBranding)

internal val studentEvidenceFamilies = setOf(
    ReportTypeV2.INDIVIDUAL, ReportTypeV2.STUDENT_TREND, ReportTypeV2.BEHAVIOR_INDIVIDUAL, ReportTypeV2.GUARDIAN,
)

internal val liveEvidenceFamilies = studentEvidenceFamilies + setOf(
    ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.SUMMARY_ANALYTIC, ReportTypeV2.WEEKLY, ReportTypeV2.MONTHLY,
    ReportTypeV2.ATTENDANCE, ReportTypeV2.RECITATION_LOG, ReportTypeV2.RECITATION_MATRIX,
    ReportTypeV2.BEHAVIOR_GROUP, ReportTypeV2.POINTS, ReportTypeV2.PLANS, ReportTypeV2.LEADERS,
    ReportTypeV2.COMPETITION, ReportTypeV2.AWARDS, ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION,
)

/** Recorded cells only; no expected roster or atomic multi-source claim. */
internal fun buildRecordedMatrix(attendance: List<LiveAttendanceRow>, recitation: List<LiveReportRow>): List<LiveReportRow> {
    val events = attendance.map {
        check(it.sessionId.isNotBlank() && it.recordId.isNotBlank())
        LiveReportRow(it.studentId, it.studentName, it.sessionDate, "الحضور المسجل: ${ReportArabicV2.attendance(it.status)}", it.recordId, it.sessionId, sourceKind = "attendance", recordedAttendance = it.status)
    } + recitation
    return events.groupBy {
        check(it.sessionId.isNotBlank() && it.recordId.isNotBlank())
        it.studentId to it.sessionId
    }.values.map { group ->
        val first = group.first()
        check(group.all { it.studentName == first.studentName && it.sessionDate == first.sessionDate })
        first.copy(detail = group.joinToString(" · ") { it.detail }, recordId = group.joinToString(",") { it.recordId }, matrixEntries = group.map { it.copy(matrixEntries = emptyList()) })
    }.sortedWith(compareBy<LiveReportRow> { it.studentName }.thenBy { it.studentId }.thenBy { it.sessionDate }.thenBy { it.sessionId })
}

/** Role checked around this exact RPC. Never retained for the next read. */
internal data class AuthorizedSession(val role: UserRole, val evidence: AtomicSessionSourceV2.Evidence?)

internal interface LiveAttendancePort {
    fun authorizedStaffSession(accountId: String, request: AtomicSessionSourceV2.Request): AuthorizedSession? = null
    fun coreSnapshot(accountId:String,halaqaId:String,from:String,to:String,track:String,kind:String):CoreReportSnapshot? = null
    fun coreRevisionMatches(draft:LiveReportDraft):Boolean = false
    val readsEmeraldBranding:Boolean get()=false
    fun emeraldBranding(accountId:String,halaqaId:String):EmeraldBranding? = null
    fun emeraldScope(accountId:String,halaqaId:String,from:String,to:String,track:String,sessionType:String):EmeraldScopeEvidence? = null
    fun emeraldPlans(accountId:String,halaqaId:String,from:String,to:String):List<EmeraldPlanArchive>? = null
    fun emeraldBadges(accountId:String,halaqaId:String,from:String,to:String):List<EmeraldBadge>? = null
    fun atomicSpecial(accountId:String,request:AtomicSpecialRequestV2):AtomicSpecialEvidenceV2? = null
    /** null means explicitly disabled; any enabled-source failure must propagate. */
    fun atomic(accountId:String,request:AtomicSessionSourceV2.Request):AtomicSessionSourceV2.Evidence? = null
    fun studentRoster(accountId: String, halaqaId: String, track: String, activeOnly: Boolean): Map<String, String>
    fun guardianChoices(accountId: String, halaqaId: String): Map<String, String>
    fun guardian(accountId: String, halaqaId: String, from: String, to: String, studentId: String): List<LiveReportRow>
    fun binding(accountId: String): String
    fun profile(accountId: String): Profile
    fun scopeAllowed(accountId: String, halaqaId: String): Boolean
    fun pending(accountId: String): Int
    fun mutationEpoch(): Long
    fun attendance(accountId: String, halaqaId: String, from: String, to: String, track: String = "all", sessionType: String = "all", studentId: String? = null): List<LiveAttendanceRow>
    fun report(accountId: String, halaqaId: String, from: String, to: String, type: ReportTypeV2, track: String = "all", sessionType: String = "all", studentId: String? = null): List<LiveReportRow>
}

internal object ReportStudioReadCount {
    const val REQUEST_LIMIT = 1000
    fun isComplete(contentRange: String?, size: Int): Boolean =
        size in 0 until REQUEST_LIMIT &&
            contentRange == if (size == 0) "*/0" else "0-${size - 1}/$size"

    // Bound aggregate memory independently of the PostgREST page limit.
    const val MAX_REPORT_ROWS = 5000

    /** Ordered, exact-count diagnostic reads. Not a database snapshot. Any inconsistency fails closed. */
    fun <T> readOrderedPages(id: (T) -> String, read: (Int) -> Pair<String?, List<T>>): List<T> {
        val all = ArrayList<T>()
        var total: Int? = null
        var previous: String? = null
        while (true) {
            val offset = all.size
            val (range, page) = read(offset)
            if (offset == 0 && range == "*/0" && page.isEmpty()) return emptyList()
            val m = Regex("([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(range.orEmpty())
                ?: error("Report source count unavailable")
            val first = m.groupValues[1].toIntOrNull()
            val last = m.groupValues[2].toIntOrNull()
            val count = m.groupValues[3].toIntOrNull() ?: error("Report count invalid")
            check(count in 1..MAX_REPORT_ROWS && (total == null || total == count)) { "Report source count changed or exceeds safe limit" }
            total = count
            check(offset < count && first == offset && page.size == minOf(REQUEST_LIMIT, count-offset) &&
                last == offset+page.size-1) { "Report source page incomplete" }
            for (row in page) {
                val key = id(row)
                check(key.isNotBlank() && (previous?.let { key > it } ?: true)) { "Report source order or identity changed" }
                previous = key
                all.add(row)
            }
            if (all.size == count) return all
        }
    }
}

private fun recordedAttendanceRow(it:LiveAttendanceRow):LiveReportRow {
            val label = ReportArabicV2.attendance(it.status)
            return LiveReportRow(studentId = it.studentId, studentName = it.studentName, sessionDate = it.sessionDate,
                detail = label, recordId = it.recordId, sessionId = it.sessionId, sourceKind = "attendance",
                closedAttendance = if (it.sessionClosed) it.status else null, recordedAttendance=it.status)
}

/** Blocking I/O; Android caller runs on Dispatchers.IO. Neither cache nor export is permitted. */
class ReportStudioLiveReader internal constructor(
    private val port: LiveAttendancePort,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(repo: HalaqatiRepository) : this(RepositoryAttendancePort(repo))

    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    private fun authorize(account: String, circle: String, expectedBinding: String, epoch: Long, guardianReport: Boolean = false): UserRole {
        val profile = port.profile(account)
        check(profile.id == account && AccountAccessPolicy.allowsOperational(profile)) { "Report access denied" }
        if (profile.role == UserRole.GUARDIAN) {
            // Only the dedicated linked-child repository calls may follow this branch.
            check(guardianReport) { "Guardian cannot read circle records" }
        } else {
            check(profile.role in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER))
            check(port.scopeAllowed(account, circle)) { "Report scope denied" }
        }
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
        check(rows.size <= ReportStudioReadCount.MAX_REPORT_ROWS)
        check(role == authorize(accountId, halaqaId, binding, epoch)) { "Report role changed" }
        return LiveAttendanceDraft(accountId, halaqaId, from, to, at, rows, binding, role, epoch)
    }

    /** Guardians select linked children. Staff select students with records visible for this request. */
    fun studentChoices(
        accountId: String, halaqaId: String, from: String, to: String, type: ReportTypeV2,
        track: String = "all", sessionType: String = "all",
    ): Map<String, String> = ReportNetworkStats.measure(ReportNetworkStats.Stage.PICKER) {
        require(type in studentEvidenceFamilies)
        val guardianReport = type == ReportTypeV2.GUARDIAN
        if (guardianReport) require(track == "all" && sessionType == "all")
        validateScope(accountId, halaqaId, from, to)
        val binding = port.binding(accountId)
        val epoch = port.mutationEpoch()
        val role = authorize(accountId, halaqaId, binding, epoch, guardianReport)
        fun recheck() = check(role == authorize(accountId, halaqaId, binding, epoch, guardianReport))
        val choices = if (role == UserRole.GUARDIAN) {
            port.guardianChoices(accountId, halaqaId).toMap()
        } else {
            // Selecting a student must never materialize a report. Period and session
            // eligibility are verified against the evidence on explicit generation.
            ReportSessionScope(track, sessionType)
            // Staff may request records of an inactive student using the same authorized circle picker.
            port.studentRoster(accountId, halaqaId, track, activeOnly = false).toMap()
        }
        recheck()
        choices
    }

    fun readReport(
        accountId: String, halaqaId: String, from: String, to: String, type: ReportTypeV2,
        studentId: String? = null, track: String = "all", sessionType: String = "all",
        audience: Set<String> = emptySet(),
    ): LiveReportDraft = ReportNetworkStats.measure(ReportNetworkStats.Stage.READ) {
        val selectedIds = Collections.unmodifiableSet(audience.toSet())
        require(selectedIds.isEmpty() || (type in audienceTypes && selectedIds.all { uuid.matches(it) }))
        require(type in liveEvidenceFamilies) { "Report family not wired" }
        require(if (type in studentEvidenceFamilies) studentId != null && uuid.matches(studentId) else studentId == null)
        validateScope(accountId, halaqaId, from, to)
        val binding = port.binding(accountId)
        val epoch = port.mutationEpoch()
        val guardianReport = type == ReportTypeV2.GUARDIAN
        if (guardianReport) require(track == "all" && sessionType == "all")
        // All source evidence, scope and branding are covered by the same server proof.
        // Filtered group reports use the very same atomic projection as the legacy route.
        val coreEligible=type in (emeraldComprehensiveTypes + setOf(ReportTypeV2.ATTENDANCE,ReportTypeV2.RECITATION_MATRIX)) &&
            studentId==null && java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(from),LocalDate.parse(to)) in 0L..366L
        fun current()=port.pending(accountId)==0 && port.mutationEpoch()==epoch && port.binding(accountId)==binding
        val core=if(coreEligible) {
            check(current())
            port.coreSnapshot(accountId,halaqaId,from,to,track,sessionType).also {
                check(current())
                if(it!=null) {
                    check(it.role in setOf(UserRole.ADMIN,UserRole.SUPERVISOR,UserRole.TEACHER))
                    check(it.revision.matches(Regex("[0-9a-f]{64}")))
                }
            }
        } else null
        // The repository already checks profile and circle around its atomic RPC.
        // Consume those checks once, bracketed by the original local session/queue guards.
        val staff = if (core == null && type in atomicSessionFamilies && !guardianReport) {
            check(current())
            port.authorizedStaffSession(accountId, AtomicSessionSourceV2.Request(
                halaqaId, from, to, track, sessionType, studentId, atomicFamily(type)
            )).also {
                check(current())
                if (it != null) check(it.role in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER))
            }
        } else null
        val role = core?.role ?: staff?.role ?: authorize(accountId, halaqaId, binding, epoch, guardianReport)
        fun recheck() {
            if(core!=null) check(current()) else check(role == authorize(accountId, halaqaId, binding, epoch, guardianReport))
        }
        // Recheck immediately after each actual source attempt (even when disabled).
        // An inapplicable branch performs no I/O and needs no extra remote profile/scope read.
        val isLearnerRole = role == UserRole.GUARDIAN || role == UserRole.STUDENT
        val atomic=core?.atomic ?: if (staff != null) staff.evidence else if(type in atomicSessionFamilies)
            port.atomic(accountId,AtomicSessionSourceV2.Request(halaqaId,from,to,track,sessionType,studentId,atomicFamily(type,isLearnerRole))).also { recheck() } else null
        val special=if(type in atomicSpecialFamilies)
            port.atomicSpecial(accountId,AtomicSpecialRequestV2(halaqaId,from,to,track,sessionType,type)).also { recheck() } else null
        // Group atomic projections use only the returned evidence. Place the roster
        // read directly after the post-RPC authorization so it also guards the roster.
        // Never reuse this boundary across fallback I/O or individual validation.
        val atomicGroup = atomic != null && (type in audienceTypes || type == ReportTypeV2.ATTENDANCE)
        val atomicRoster = if (atomicGroup) {
            core?.scope ?: port.emeraldScope(accountId, halaqaId, from, to, track, sessionType)
        } else null
        val selected = if (special!=null) special.rows else if (atomic!=null) atomic.project(type,isLearnerRole) else if (isLearnerRole) {
            port.guardian(accountId, halaqaId, from, to, requireNotNull(studentId)).toList().also { rows ->
                check(rows.size <= ReportStudioReadCount.MAX_REPORT_ROWS && rows.all { it.sourceKind == "guardian" })
            }
        } else {
            val source = evidence(accountId, halaqaId, from, to, type, track, sessionType, studentId, ::recheck)
            source.toList()
        }
        if (studentId != null) {
            check((selected.isNotEmpty() || type==ReportTypeV2.INDIVIDUAL) && selected.all {
                it.studentId == studentId && it.studentName == selected.first().studentName
            })
        }
        // Closed attendance counts require the recitation source too. Do not count a
        // recitation as an attendance row or imply zero conflicts if the source failed.
        val support = if (type == ReportTypeV2.ATTENDANCE && selected.any { it.closedAttendance != null }) {
            val keys = selected.filter { it.closedAttendance != null }.groupBy { it.studentId to it.sessionId }
            check(keys.keys.all { it.first.isNotBlank() && it.second.isNotBlank() })
            val links = atomic?.recitationRows() ?: run {
                recheck()
                port.report(accountId, halaqaId, from, to, ReportTypeV2.RECITATION_LOG, track, sessionType, studentId)
            }
            check(links.size <= ReportStudioReadCount.MAX_REPORT_ROWS)
            val matched = links.filter { (it.studentId to it.sessionId) in keys }.map { link ->
                check(link.recordId.isNotBlank() && keys.getValue(link.studentId to link.sessionId)
                    .all { it.sessionDate == link.sessionDate })
                // Only IDs, date and source kind needed by P2; do not carry private note text.
                link.copy(studentName = "", detail = "", sourceKind = "recitation")
            }
            check(matched.map { it.recordId }.distinct().size == matched.size)
            Collections.unmodifiableList(matched)
        } else null
        val scopeEvidence=if(type in emeraldScopedTypes && !isLearnerRole) {
            val roster = if (atomicGroup) atomicRoster else {
                recheck()
                port.emeraldScope(accountId, halaqaId, from, to, track, sessionType)
            }
            roster?.let {
                check(it.students.map { student -> student.id }.distinct().size==it.students.size)
                val students = when {
                    selectedIds.isNotEmpty() -> it.students.filter { student -> student.id in selectedIds }
                        .also { matched -> check(matched.size == selectedIds.size) }
                    studentId != null -> it.students.filter { student -> student.id == studentId }
                        .also { matched -> check(matched.size == 1 || matched.isEmpty() &&
                            selected.any { row -> row.studentId == studentId }) }
                    else -> it.students
                }
                EmeraldScopeEvidence(Collections.unmodifiableList(students.toList()),Collections.unmodifiableList(it.closedDates.toList()),Collections.unmodifiableList(it.closedSessionIds.toList()),Collections.unmodifiableMap(it.closedKinds.toMap()))
            }
        } else null
        check(selectedIds.isEmpty() || scopeEvidence != null)
        if(studentId!=null&&selected.isEmpty())check(scopeEvidence?.students?.singleOrNull()?.id==studentId)
        val activeIds=scopeEvidence?.students?.map { it.id }?.toSet()
        val heldIds=scopeEvidence?.closedSessionIds?.toSet()
        val scopedRows=when {
            activeIds==null->selected
            type==ReportTypeV2.PLANS->selected
            type==ReportTypeV2.AWARDS->selected // official award RPC remains authoritative; don't reinterpret its historical roster.
            // An explicit audience remains a hard boundary. Otherwise retain already-authorized
            // recorded rows of nonactive students in held sessions; current roster is not a historical tombstone.
            selectedIds.isNotEmpty()->selected.filter{it.studentId in activeIds && it.sessionId in requireNotNull(heldIds)}
            studentId!=null->selected.filter{it.studentId==studentId && it.sessionId in requireNotNull(heldIds)}
            else->selected.filter{it.sessionId in requireNotNull(heldIds)}
        }
        val archive=if(type==ReportTypeV2.PLANS&&activeIds!=null){
            recheck()
            port.emeraldPlans(accountId,halaqaId,from,to)?.filter{it.studentId in activeIds}?.let{Collections.unmodifiableList(it)}
        }else null
        val badges=if(type==ReportTypeV2.AWARDS&&activeIds!=null){
            recheck()
            port.emeraldBadges(accountId,halaqaId,from,to)?.filter{it.studentId in activeIds}?.let{Collections.unmodifiableList(it)}
        }else null
        val branding=if(type!=ReportTypeV2.GUARDIAN&&!isLearnerRole&&port.readsEmeraldBranding){
            recheck()
            core?.branding ?: port.emeraldBranding(accountId,halaqaId)
        }else core?.branding
        val at = clock()
        recheck()
        LiveReportDraft(
            accountId = accountId, halaqaId = halaqaId, from = from, to = to, type = type,
            readAtMillis = at, rows = Collections.unmodifiableList(scopedRows), binding = binding,
            role = role, mutationEpoch = epoch, studentId = studentId, track = track, sessionType = sessionType,
            audience = selectedIds, coreRevision=core?.revision,
            attendanceSupport = support, atomicFingerprint = atomic?.fingerprint?:special?.fingerprint,
            emeraldScope = scopeEvidence, emeraldPlans = archive, emeraldBadges = badges, emeraldBranding = branding,
            atomicActivityMetrics = atomic?.takeIf { type in setOf(ReportTypeV2.SUMMARY_COMPACT,ReportTypeV2.SUMMARY_ANALYTIC,ReportTypeV2.WEEKLY,ReportTypeV2.MONTHLY,ReportTypeV2.STUDENT_TREND,ReportTypeV2.RECITATION_LOG,ReportTypeV2.RECITATION_MATRIX,ReportTypeV2.INDIVIDUAL) }?.let {
                val evidence=if(activeIds==null)it else it.copy(attendance=it.attendance.filter{a->a.student in activeIds&&a.session.id in requireNotNull(heldIds)},recitations=it.recitations.filter{r->r.student in activeIds&&r.session.id in requireNotNull(heldIds)},sessions=it.sessions.filter{s->s.id in requireNotNull(heldIds)},behavior=it.behavior.filter{b->b.student in activeIds&&b.session.id in requireNotNull(heldIds)})
                com.mohammedsamir.halaqati.domain.report.v2.analytics.AtomicActivityMetricsV2.compute(evidence)
            },
        )
    }

    private fun evidence(
        account: String, circle: String, from: String, to: String, type: ReportTypeV2,
        track: String, sessionType: String, studentId: String?, recheck: () -> Unit,
    ): List<LiveReportRow> {
        fun attendance() = port.attendance(account, circle, from, to, track, sessionType, studentId)
        fun records(family: ReportTypeV2) = port.report(account, circle, from, to, family, track, sessionType, studentId)
        fun attendanceRows() = attendance().map(::recordedAttendanceRow)
        // Each request is RLS-scoped. Multiple requests cannot establish an atomic snapshot.
        val source = when (type) {
            ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.SUMMARY_ANALYTIC, ReportTypeV2.WEEKLY,
            ReportTypeV2.MONTHLY, ReportTypeV2.STUDENT_TREND, ReportTypeV2.INDIVIDUAL, ReportTypeV2.GUARDIAN -> buildList {
                addAll(attendanceRows())
                recheck()
                addAll(records(ReportTypeV2.RECITATION_LOG).map { it.copy(sourceKind = "recitation") })
                if (type == ReportTypeV2.INDIVIDUAL || type == ReportTypeV2.GUARDIAN) {
                    recheck()
                    addAll(records(ReportTypeV2.BEHAVIOR_GROUP).map { it.copy(sourceKind = "behavior") })
                }
                if (type == ReportTypeV2.INDIVIDUAL) {
                    recheck()
                    addAll(records(ReportTypeV2.POINTS).map { it.copy(sourceKind = "points") })
                }
            }
            ReportTypeV2.BEHAVIOR_INDIVIDUAL -> records(ReportTypeV2.BEHAVIOR_GROUP).map { it.copy(sourceKind = "behavior") }
            ReportTypeV2.ATTENDANCE -> attendanceRows()
            ReportTypeV2.RECITATION_MATRIX -> {
                val rows = attendance()
                recheck()
                buildRecordedMatrix(rows, records(ReportTypeV2.RECITATION_LOG))
            }
            else -> records(type)
        }
        check(source.size <= ReportStudioReadCount.MAX_REPORT_ROWS)
        return source
    }

    private fun checkCurrentBinding(account: String, binding: String, epoch: Long) {
        // Local mismatch is a denial, never a substitute for fresh authorized server evidence.
        check(port.mutationEpoch() == epoch && port.pending(account) == 0 && port.binding(account) == binding) {
            "Report session or pending data changed"
        }
    }

    fun revalidate(draft: LiveReportDraft): Boolean = try {
        if(draft.coreRevision!=null) {
            fun current()=port.pending(draft.accountId)==0 && port.mutationEpoch()==draft.mutationEpoch &&
                port.binding(draft.accountId)==draft.binding
            ReportNetworkStats.measure(ReportNetworkStats.Stage.REVISION) {
                current() && port.coreRevisionMatches(draft) && current()
            }
        } else {
            checkCurrentBinding(draft.accountId, draft.binding, draft.mutationEpoch)
            val latest = readReport(draft.accountId, draft.halaqaId, draft.from, draft.to, draft.type,
                draft.studentId, draft.track, draft.sessionType, audience = draft.audience)
            latest.binding == draft.binding && latest.role == draft.role &&
                latest.mutationEpoch == draft.mutationEpoch && latest.rows == draft.rows && latest.attendanceSupport == draft.attendanceSupport && latest.atomicFingerprint == draft.atomicFingerprint && latest.atomicActivityMetrics == draft.atomicActivityMetrics && latest.emeraldScope == draft.emeraldScope && latest.emeraldPlans == draft.emeraldPlans && latest.emeraldBadges == draft.emeraldBadges && latest.emeraldBranding == draft.emeraldBranding
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /** No durable permission epoch exists yet; re-read instead of treating a prior draft as authorization. */
    fun revalidate(draft: LiveAttendanceDraft): Boolean = try {
        checkCurrentBinding(draft.accountId, draft.binding, draft.mutationEpoch)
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
    override fun coreSnapshot(accountId:String,halaqaId:String,from:String,to:String,track:String,kind:String)=repo.reportStudioCoreSnapshot(accountId,halaqaId,from,to,track,kind)
    override fun coreRevisionMatches(draft:LiveReportDraft)=repo.reportStudioCoreRevisionMatches(draft)
    override val readsEmeraldBranding=true
    override fun emeraldBranding(accountId:String,halaqaId:String)=repo.reportStudioEmeraldBranding(accountId,halaqaId)
    override fun emeraldScope(accountId:String,halaqaId:String,from:String,to:String,track:String,sessionType:String)=repo.reportStudioEmeraldScope(accountId,halaqaId,from,to,track,sessionType)
    override fun emeraldPlans(accountId:String,halaqaId:String,from:String,to:String)=repo.reportStudioEmeraldPlans(accountId,halaqaId,from,to)
    override fun emeraldBadges(accountId:String,halaqaId:String,from:String,to:String)=repo.reportStudioEmeraldBadges(accountId,halaqaId,from,to)
    override fun atomicSpecial(accountId:String,request:AtomicSpecialRequestV2)=repo.readAtomicSpecialCandidate(accountId,request)
    override fun authorizedStaffSession(accountId: String, request: AtomicSessionSourceV2.Request) =
        repo.readAtomicSessionCandidate(accountId, request)
    override fun atomic(accountId:String,request:AtomicSessionSourceV2.Request)=repo.readAtomicSessionCandidate(accountId,request).evidence
    override fun studentRoster(accountId: String, halaqaId: String, track: String, activeOnly: Boolean) =
        repo.reportStudioStudentChoices(accountId, halaqaId, track, activeOnly)
    override fun guardianChoices(accountId: String, halaqaId: String) =
        repo.reportStudioGuardianChoices(accountId, halaqaId)
    override fun guardian(accountId: String, halaqaId: String, from: String, to: String, studentId: String) =
        repo.reportStudioGuardian(accountId, halaqaId, from, to, studentId)
    override fun binding(accountId: String) = repo.reportStudioSessionBinding(accountId)
    override fun profile(accountId: String) = repo.reportStudioProfile(accountId)
    override fun scopeAllowed(accountId: String, halaqaId: String) = repo.reportStudioScopeAllowed(accountId, halaqaId)
    override fun pending(accountId: String): Int {
        check(repo.currentUserId() == accountId)
        return repo.pendingQueueSize() + repo.blockedQueueSize() + repo.conflictQueueSize()
    }
    override fun mutationEpoch() = repo.localMutationEpoch.value
    override fun attendance(accountId: String, halaqaId: String, from: String, to: String, track: String, sessionType: String, studentId: String?) =
        repo.reportStudioAttendance(accountId, halaqaId, from, to, track, sessionType, studentId)
    override fun report(accountId: String, halaqaId: String, from: String, to: String, type: ReportTypeV2, track: String, sessionType: String, studentId: String?) =
        repo.reportStudioEvidence(accountId, halaqaId, from, to, type, track, sessionType, studentId, includeTeacherNotes = type in setOf(ReportTypeV2.RECITATION_LOG,ReportTypeV2.BEHAVIOR_GROUP))
}
