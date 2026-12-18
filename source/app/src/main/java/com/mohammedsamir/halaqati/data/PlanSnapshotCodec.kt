package com.mohammedsamir.halaqati.data

import com.mohammedsamir.halaqati.quran.QuranLocation

import com.mohammedsamir.halaqati.BuildConfig
import com.mohammedsamir.halaqati.model.*
import com.mohammedsamir.halaqati.plans.SmartPlanEngine
import com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine
import com.mohammedsamir.halaqati.plans.SmartPlanPhaseEngine
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.security.MessageDigest

/** A local-only, versioned, typed cache. A malformed/old result is a cache miss, never a plan mutation. */
internal object PlanSnapshotCodec {
    const val PREFIX = "plan-memo:v1:"
    private val version = "plan-memo-v2:${BuildConfig.VERSION_CODE}"

    fun key(studentId: String, planId: String) = "$PREFIX${studentId.length}:$studentId:$planId"

    fun inputHash(owner: String, day: LocalDate, student: Student, row: PlanRow,
        phases: List<SmartPlanPhaseRow>, states: List<SmartPlanPhaseStateRow>,
        recitations: List<SmartPlanEngine.Recitation>, events: List<SmartPlanEngine.Event>): String {
        // The photo is display-only and is rebound from the current Student object on every read.
        val input = JSONObject().put("version", version).put("owner", owner).put("day", day.toString())
            .put("student", encodeStudent(student.copy(photoPath = null))).put("plan", encodePlanRow(row))
            .put("phases", array(phases, ::encodeSmartPlanPhaseRow)).put("states", array(states, ::encodeSmartPlanPhaseStateRow))
            .put("recitations", array(recitations, ::encodeRecitation)).put("events", array(events, ::encodeEvent))
        return MessageDigest.getInstance("SHA-256").digest(canonical(input).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun write(hash: String, snapshot: PlanSnapshot): String = JSONObject().put("version", version)
        .put("input_hash", hash).put("plan", encodePlanRow(snapshot.plan))
        .put("progress", encodeProgress(snapshot.progress))
        .put("phase_id", snapshot.phase?.id ?: JSONObject.NULL)
        .put("state_id", snapshot.phaseState?.id ?: JSONObject.NULL)
        .put("phase_progress", snapshot.phaseProgress?.let(::encodePhaseProgress) ?: JSONObject.NULL)
        .put("last_recitation", snapshot.lastRecitation?.let(::encodeRecitation) ?: JSONObject.NULL)
        .put("week", snapshot.weekRequirement?.let(::encodePlanWeekRequirement) ?: JSONObject.NULL)
        .put("next", snapshot.nextDuty?.let(::encodePlanNextDuty) ?: JSONObject.NULL)
        .put("activities", array(snapshot.activities, ::encodePlanActivitySnapshot))
        .put("core", encodeCoreState(snapshot.coreState))
        .put("recorded", JSONObject(snapshot.recordedPhasePages)).toString()

    fun read(raw: String?, hash: String, day: LocalDate, student: Student, planId: String,
        phases: List<SmartPlanPhaseRow>, states: List<SmartPlanPhaseStateRow>): PlanSnapshot? {
        if (raw == null) return null
        return runCatching {
            val o = JSONObject(raw)
            require(o.getString("version") == version && o.getString("input_hash") == hash)
            val plan = decodePlanRow(o.getJSONObject("plan"))
            val core = decodeCoreState(o.getJSONObject("core"))
            require(plan.id == planId && core.planId == planId && core.asOfDate == day)
            val phase = nullable(o, "phase_id") { phases.single { it.id == o.getString("phase_id") } }
            val state = nullable(o, "state_id") { states.single { it.id == o.getString("state_id") } }
            require(state == null || state.phaseId == phase?.id && state.studentId == student.id)
            val recorded = o.getJSONObject("recorded")
            PlanSnapshot(plan = plan, student = student, progress = decodeProgress(o.getJSONObject("progress")),
                phase = phase, phaseState = state,
                phaseProgress = nullable(o, "phase_progress") { decodePhaseProgress(o.getJSONObject("phase_progress")) },
                lastRecitation = nullable(o, "last_recitation") { decodeRecitation(o.getJSONObject("last_recitation")) },
                weekRequirement = nullable(o, "week") { decodePlanWeekRequirement(o.getJSONObject("week")) },
                nextDuty = nullable(o, "next") { decodePlanNextDuty(o.getJSONObject("next")) },
                activities = list(o.getJSONArray("activities")) { items, index -> decodePlanActivitySnapshot(items.getJSONObject(index)) },
                coreState = core, recordedPhasePages = recorded.keys().asSequence().associateWith { recorded.getDouble(it) })
        }.getOrNull()
    }

    private fun canonical(value: Any?): String = when {
        value == null || value === JSONObject.NULL -> "null"
        value is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canonical(value.get(it)) }
        value is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.get(it)) }
        value is String -> JSONObject.quote(value)
        value is Number -> JSONObject.numberToString(value)
        value is Boolean -> value.toString()
        else -> error("Unsupported plan memo value")
    }

    private fun <T> array(values: List<T>, encode: (T) -> Any): JSONArray =
        JSONArray().apply { values.forEach { put(encode(it)) } }

    private fun <T> list(values: JSONArray, decode: (JSONArray, Int) -> T): List<T> =
        (0 until values.length()).map { decode(values, it) }

    private fun <T> nullable(o: JSONObject, key: String, decode: () -> T): T? {
        require(o.has(key))
        return if (o.isNull(key)) null else decode()
    }

    private fun encodeStudent(v: Student) = JSONObject().apply {
        put("id", v.id)
        put("fullName", v.fullName)
        put("status", v.status)
        put("track", v.track)
        put("categoryId", v.categoryId?.let { value -> value } ?: JSONObject.NULL)
        put("halaqaId", v.halaqaId?.let { value -> value } ?: JSONObject.NULL)
        put("primaryTeacherId", v.primaryTeacherId?.let { value -> value } ?: JSONObject.NULL)
        put("guardianName", v.guardianName?.let { value -> value } ?: JSONObject.NULL)
        put("nationalId", v.nationalId?.let { value -> value } ?: JSONObject.NULL)
        put("phone", v.phone?.let { value -> value } ?: JSONObject.NULL)
        put("dateOfBirth", v.dateOfBirth?.let { value -> value } ?: JSONObject.NULL)
        put("schoolGrade", v.schoolGrade?.let { value -> value } ?: JSONObject.NULL)
        put("guardianPhone", v.guardianPhone?.let { value -> value } ?: JSONObject.NULL)
        put("guardianEmail", v.guardianEmail?.let { value -> value } ?: JSONObject.NULL)
        put("gender", v.gender?.let { value -> value } ?: JSONObject.NULL)
        put("enrollmentDate", v.enrollmentDate?.let { value -> value } ?: JSONObject.NULL)
        put("programName", v.programName?.let { value -> value } ?: JSONObject.NULL)
        put("address", v.address?.let { value -> value } ?: JSONObject.NULL)
        put("notes", v.notes?.let { value -> value } ?: JSONObject.NULL)
        put("photoPath", v.photoPath?.let { value -> value } ?: JSONObject.NULL)
        put("targetPagesWeekly", v.targetPagesWeekly?.let { value -> value } ?: JSONObject.NULL)
        put("targetReviewPagesWeekly", v.targetReviewPagesWeekly?.let { value -> value } ?: JSONObject.NULL)
        put("updatedAt", v.updatedAt?.let { value -> value } ?: JSONObject.NULL)
    }

    private fun encodePlanRow(v: PlanRow) = JSONObject().apply {
        put("id", v.id)
        put("halaqaId", v.halaqaId)
        put("scopeType", v.scopeType)
        put("studentId", v.studentId?.let { value -> value } ?: JSONObject.NULL)
        put("categoryId", v.categoryId?.let { value -> value } ?: JSONObject.NULL)
        put("parentPlanId", v.parentPlanId?.let { value -> value } ?: JSONObject.NULL)
        put("type", v.type)
        put("reviewTier", v.reviewTier)
        put("target", v.target)
        put("status", v.status)
        put("startDate", v.startDate)
        put("endDate", v.endDate)
        put("title", v.title)
        put("rangeStartPage", v.rangeStartPage?.let { value -> value } ?: JSONObject.NULL)
        put("rangeEndPage", v.rangeEndPage?.let { value -> value } ?: JSONObject.NULL)
        put("rangeStartSurah", v.rangeStartSurah?.let { value -> value } ?: JSONObject.NULL)
        put("rangeStartAyah", v.rangeStartAyah?.let { value -> value } ?: JSONObject.NULL)
        put("rangeEndSurah", v.rangeEndSurah?.let { value -> value } ?: JSONObject.NULL)
        put("rangeEndAyah", v.rangeEndAyah?.let { value -> value } ?: JSONObject.NULL)
        put("scheduleWeekdays", array(v.scheduleWeekdays) { item -> item })
        put("catchUpWeekday", v.catchUpWeekday?.let { value -> value } ?: JSONObject.NULL)
        put("maxDailyMultiplier", v.maxDailyMultiplier)
        put("autoExtend", v.autoExtend)
        put("qualityGateEnabled", v.qualityGateEnabled)
        put("minimumEvaluation", v.minimumEvaluation)
        put("nearRevisionPages", v.nearRevisionPages)
        put("farRevisionPages", v.farRevisionPages)
        put("milestoneMode", v.milestoneMode)
        put("milestoneRequiresApproval", v.milestoneRequiresApproval)
        put("delayAlertDays", v.delayAlertDays)
        put("homePrepPush", v.homePrepPush)
        put("note", v.note)
        put("createdAt", v.createdAt)
        put("updatedAt", v.updatedAt)
        put("settings", encodePlanSettingsRow(v.settings))
    }

    private fun decodePlanRow(o: JSONObject) = PlanRow(
        id = o.getString("id"),
        halaqaId = o.getString("halaqaId"),
        scopeType = o.getString("scopeType"),
        studentId = nullable(o, "studentId") { o.getString("studentId") },
        categoryId = nullable(o, "categoryId") { o.getString("categoryId") },
        parentPlanId = nullable(o, "parentPlanId") { o.getString("parentPlanId") },
        type = o.getString("type"),
        reviewTier = o.getString("reviewTier"),
        target = o.getDouble("target"),
        status = o.getString("status"),
        startDate = o.getString("startDate"),
        endDate = o.getString("endDate"),
        title = o.getString("title"),
        rangeStartPage = nullable(o, "rangeStartPage") { o.getInt("rangeStartPage") },
        rangeEndPage = nullable(o, "rangeEndPage") { o.getInt("rangeEndPage") },
        rangeStartSurah = nullable(o, "rangeStartSurah") { o.getInt("rangeStartSurah") },
        rangeStartAyah = nullable(o, "rangeStartAyah") { o.getInt("rangeStartAyah") },
        rangeEndSurah = nullable(o, "rangeEndSurah") { o.getInt("rangeEndSurah") },
        rangeEndAyah = nullable(o, "rangeEndAyah") { o.getInt("rangeEndAyah") },
        scheduleWeekdays = list(o.getJSONArray("scheduleWeekdays")) { items, index -> items.getInt(index) },
        catchUpWeekday = nullable(o, "catchUpWeekday") { o.getInt("catchUpWeekday") },
        maxDailyMultiplier = o.getDouble("maxDailyMultiplier"),
        autoExtend = o.getBoolean("autoExtend"),
        qualityGateEnabled = o.getBoolean("qualityGateEnabled"),
        minimumEvaluation = o.getString("minimumEvaluation"),
        nearRevisionPages = o.getDouble("nearRevisionPages"),
        farRevisionPages = o.getDouble("farRevisionPages"),
        milestoneMode = o.getString("milestoneMode"),
        milestoneRequiresApproval = o.getBoolean("milestoneRequiresApproval"),
        delayAlertDays = o.getInt("delayAlertDays"),
        homePrepPush = o.getBoolean("homePrepPush"),
        note = o.getString("note"),
        createdAt = o.getString("createdAt"),
        updatedAt = o.getString("updatedAt"),
        settings = decodePlanSettingsRow(o.getJSONObject("settings")),
    )

    private fun encodePlanSettingsRow(v: PlanSettingsRow) = JSONObject().apply {
        put("minimumDailyMode", v.minimumDailyMode)
        put("minimumDailyPages", v.minimumDailyPages)
        put("pauseRanges", array(v.pauseRanges) { item -> JSONArray().put(item.first).put(item.second) })
        put("intensiveWeekFrom", v.intensiveWeekFrom?.let { value -> value } ?: JSONObject.NULL)
        put("intensiveWeekTo", v.intensiveWeekTo?.let { value -> value } ?: JSONObject.NULL)
        put("intensiveWeekdays", array(v.intensiveWeekdays) { item -> item })
        put("memorizationLineKeys", array(v.memorizationLineKeys) { item -> item })
        put("routeDirection", v.routeDirection?.let { value -> value } ?: JSONObject.NULL)
        put("enabledActivities", array(v.enabledActivities) { item -> item })
        put("sardTargetPages", v.sardTargetPages)
        put("sardRouteDirection", v.sardRouteDirection?.let { value -> value } ?: JSONObject.NULL)
        put("monthlyHifzTargetPages", v.monthlyHifzTargetPages)
        put("tathbitContinuousCycle", v.tathbitContinuousCycle)
        put("continuationAnchorSurah", v.continuationAnchorSurah?.let { value -> value } ?: JSONObject.NULL)
        put("continuationAnchorAyah", v.continuationAnchorAyah?.let { value -> value } ?: JSONObject.NULL)
    }

    private fun decodePlanSettingsRow(o: JSONObject) = PlanSettingsRow(
        minimumDailyMode = o.getString("minimumDailyMode"),
        minimumDailyPages = o.getDouble("minimumDailyPages"),
        pauseRanges = list(o.getJSONArray("pauseRanges")) { items, index -> items.getJSONArray(index).let { require(it.length() == 2); it.getString(0) to it.getString(1) } },
        intensiveWeekFrom = nullable(o, "intensiveWeekFrom") { o.getString("intensiveWeekFrom") },
        intensiveWeekTo = nullable(o, "intensiveWeekTo") { o.getString("intensiveWeekTo") },
        intensiveWeekdays = list(o.getJSONArray("intensiveWeekdays")) { items, index -> items.getInt(index) },
        memorizationLineKeys = list(o.getJSONArray("memorizationLineKeys")) { items, index -> items.getString(index) },
        routeDirection = nullable(o, "routeDirection") { o.getString("routeDirection") },
        enabledActivities = list(o.getJSONArray("enabledActivities")) { items, index -> items.getString(index) },
        sardTargetPages = o.getDouble("sardTargetPages"),
        sardRouteDirection = nullable(o, "sardRouteDirection") { o.getString("sardRouteDirection") },
        monthlyHifzTargetPages = o.getDouble("monthlyHifzTargetPages"),
        tathbitContinuousCycle = o.getBoolean("tathbitContinuousCycle"),
        continuationAnchorSurah = nullable(o, "continuationAnchorSurah") { o.getInt("continuationAnchorSurah") },
        continuationAnchorAyah = nullable(o, "continuationAnchorAyah") { o.getInt("continuationAnchorAyah") },
    )

    private fun encodeSmartPlanPhaseRow(v: SmartPlanPhaseRow) = JSONObject().apply {
        put("id", v.id)
        put("planId", v.planId)
        put("phaseOrder", v.phaseOrder)
        put("phaseType", v.phaseType)
        put("title", v.title)
        put("startDate", v.startDate)
        put("endDate", v.endDate)
        put("scheduleWeekdays", array(v.scheduleWeekdays) { item -> item })
        put("goalMode", v.goalMode)
        put("goalUnit", v.goalUnit)
        put("targetUnits", v.targetUnits?.let { value -> value } ?: JSONObject.NULL)
        put("targetPages", v.targetPages?.let { value -> value } ?: JSONObject.NULL)
        put("distributionMode", v.distributionMode)
        put("startMode", v.startMode)
        put("rangeStartPage", v.rangeStartPage?.let { value -> value } ?: JSONObject.NULL)
        put("rangeEndPage", v.rangeEndPage?.let { value -> value } ?: JSONObject.NULL)
        put("rangeStartSurah", v.rangeStartSurah?.let { value -> value } ?: JSONObject.NULL)
        put("rangeStartAyah", v.rangeStartAyah?.let { value -> value } ?: JSONObject.NULL)
        put("rangeEndSurah", v.rangeEndSurah?.let { value -> value } ?: JSONObject.NULL)
        put("rangeEndAyah", v.rangeEndAyah?.let { value -> value } ?: JSONObject.NULL)
        put("allowSurplus", v.allowSurplus)
        put("status", v.status)
        put("completedAt", v.completedAt?.let { value -> value } ?: JSONObject.NULL)
        put("settings", v.settings)
        put("revision", v.revision)
        put("updatedAt", v.updatedAt)
    }

    private fun encodeSmartPlanPhaseStateRow(v: SmartPlanPhaseStateRow) = JSONObject().apply {
        put("id", v.id)
        put("phaseId", v.phaseId)
        put("studentId", v.studentId)
        put("status", v.status)
        put("targetPagesOverride", v.targetPagesOverride?.let { value -> value } ?: JSONObject.NULL)
        put("startDateOverride", v.startDateOverride?.let { value -> value } ?: JSONObject.NULL)
        put("endDateOverride", v.endDateOverride?.let { value -> value } ?: JSONObject.NULL)
        put("frozenCompletedPages", v.frozenCompletedPages?.let { value -> value } ?: JSONObject.NULL)
        put("frozenTargetPages", v.frozenTargetPages?.let { value -> value } ?: JSONObject.NULL)
        put("completionPercent", v.completionPercent?.let { value -> value } ?: JSONObject.NULL)
        put("carryShortfallPages", v.carryShortfallPages)
        put("completedAt", v.completedAt?.let { value -> value } ?: JSONObject.NULL)
        put("settings", v.settings)
    }

    private fun encodeRecitation(v: SmartPlanEngine.Recitation) = JSONObject().apply {
        put("id", v.id)
        put("studentId", v.studentId)
        put("activityType", v.activityType)
        put("date", v.date.toString())
        put("startPage", v.startPage?.let { value -> value } ?: JSONObject.NULL)
        put("endPage", v.endPage?.let { value -> value } ?: JSONObject.NULL)
        put("startSurah", v.startSurah?.let { value -> value } ?: JSONObject.NULL)
        put("startAyah", v.startAyah?.let { value -> value } ?: JSONObject.NULL)
        put("endSurah", v.endSurah?.let { value -> value } ?: JSONObject.NULL)
        put("endAyah", v.endAyah?.let { value -> value } ?: JSONObject.NULL)
        put("pagesCount", v.pagesCount)
        put("evaluation", v.evaluation?.let { value -> value } ?: JSONObject.NULL)
        put("mistakes", v.mistakes)
        put("prompts", v.prompts)
        put("taggedPlanId", v.taggedPlanId?.let { value -> value } ?: JSONObject.NULL)
        put("taggedPhaseId", v.taggedPhaseId?.let { value -> value } ?: JSONObject.NULL)
        put("qcfLineKeys", array(v.qcfLineKeys) { item -> item })
        put("createdAt", v.createdAt)
        put("inputMethod", v.inputMethod?.let { value -> value } ?: JSONObject.NULL)
        put("traversal", v.traversal?.let { value -> value } ?: JSONObject.NULL)
        put("quranSegments", array(v.quranSegments) { item -> item })
    }

    private fun decodeRecitation(o: JSONObject) = SmartPlanEngine.Recitation(
        id = o.getString("id"),
        studentId = o.getString("studentId"),
        activityType = o.getString("activityType"),
        date = LocalDate.parse(o.getString("date")),
        startPage = nullable(o, "startPage") { o.getInt("startPage") },
        endPage = nullable(o, "endPage") { o.getInt("endPage") },
        startSurah = nullable(o, "startSurah") { o.getInt("startSurah") },
        startAyah = nullable(o, "startAyah") { o.getInt("startAyah") },
        endSurah = nullable(o, "endSurah") { o.getInt("endSurah") },
        endAyah = nullable(o, "endAyah") { o.getInt("endAyah") },
        pagesCount = o.getDouble("pagesCount"),
        evaluation = nullable(o, "evaluation") { o.getString("evaluation") },
        mistakes = o.getInt("mistakes"),
        prompts = o.getInt("prompts"),
        taggedPlanId = nullable(o, "taggedPlanId") { o.getString("taggedPlanId") },
        taggedPhaseId = nullable(o, "taggedPhaseId") { o.getString("taggedPhaseId") },
        qcfLineKeys = list(o.getJSONArray("qcfLineKeys")) { items, index -> items.getString(index) },
        createdAt = o.getString("createdAt"),
        inputMethod = nullable(o, "inputMethod") { o.getString("inputMethod") },
        traversal = nullable(o, "traversal") { o.getString("traversal") },
        quranSegments = list(o.getJSONArray("quranSegments")) { items, index -> items.getString(index) },
    )

    private fun encodeEvent(v: SmartPlanEngine.Event) = JSONObject().apply {
        put("type", v.type)
        put("pages", v.pages)
        put("milestoneKey", v.milestoneKey?.let { value -> value } ?: JSONObject.NULL)
        put("date", v.date?.let { value -> value.toString() } ?: JSONObject.NULL)
    }

    private fun encodeProgress(v: SmartPlanEngine.Progress) = JSONObject().apply {
        put("completed", v.completed)
        put("completedToday", v.completedToday)
        put("remaining", v.remaining)
        put("percentage", v.percentage)
        put("originalDaily", v.originalDaily)
        put("plannedToday", v.plannedToday)
        put("dailyTarget", v.dailyTarget)
        put("recoveryShare", v.recoveryShare)
        put("dailyCap", v.dailyCap)
        put("plannedByToday", v.plannedByToday)
        put("deficit", v.deficit)
        put("aheadBy", v.aheadBy)
        put("behindBy", v.behindBy)
        put("minimumDaily", v.minimumDaily)
        put("dynamicDailyMinimum", v.dynamicDailyMinimum)
        put("consecutiveMissed", v.consecutiveMissed)
        put("suggestedEndDate", v.suggestedEndDate.toString())
        put("extensionNeeded", v.extensionNeeded)
        put("completedPages", array(v.completedPages) { item -> item })
        put("retryPages", array(v.retryPages) { item -> item })
        put("nextPage", v.nextPage?.let { value -> value } ?: JSONObject.NULL)
        put("health", v.health)
        put("healthLabel", v.healthLabel)
        put("pace", v.pace)
        put("paceLabel", v.paceLabel)
        put("weekly", encodeWeeklyProgress(v.weekly))
        put("assignment", encodeAssignment(v.assignment))
    }

    private fun decodeProgress(o: JSONObject) = SmartPlanEngine.Progress(
        completed = o.getDouble("completed"),
        completedToday = o.getDouble("completedToday"),
        remaining = o.getDouble("remaining"),
        percentage = o.getDouble("percentage"),
        originalDaily = o.getDouble("originalDaily"),
        plannedToday = o.getDouble("plannedToday"),
        dailyTarget = o.getDouble("dailyTarget"),
        recoveryShare = o.getDouble("recoveryShare"),
        dailyCap = o.getDouble("dailyCap"),
        plannedByToday = o.getDouble("plannedByToday"),
        deficit = o.getDouble("deficit"),
        aheadBy = o.getDouble("aheadBy"),
        behindBy = o.getDouble("behindBy"),
        minimumDaily = o.getDouble("minimumDaily"),
        dynamicDailyMinimum = o.getDouble("dynamicDailyMinimum"),
        consecutiveMissed = o.getInt("consecutiveMissed"),
        suggestedEndDate = LocalDate.parse(o.getString("suggestedEndDate")),
        extensionNeeded = o.getBoolean("extensionNeeded"),
        completedPages = list(o.getJSONArray("completedPages")) { items, index -> items.getInt(index) },
        retryPages = list(o.getJSONArray("retryPages")) { items, index -> items.getInt(index) },
        nextPage = nullable(o, "nextPage") { o.getInt("nextPage") },
        health = o.getString("health"),
        healthLabel = o.getString("healthLabel"),
        pace = o.getString("pace"),
        paceLabel = o.getString("paceLabel"),
        weekly = decodeWeeklyProgress(o.getJSONObject("weekly")),
        assignment = decodeAssignment(o.getJSONObject("assignment")),
    )

    private fun encodeAssignment(v: SmartPlanEngine.Assignment) = JSONObject().apply {
        put("kind", v.kind)
        put("pages", v.pages)
        put("startPage", v.startPage?.let { value -> value } ?: JSONObject.NULL)
        put("endPage", v.endPage?.let { value -> value } ?: JSONObject.NULL)
        put("isCatchUp", v.isCatchUp)
        put("blockedByRetry", v.blockedByRetry)
        put("retryRanges", array(v.retryRanges) { item -> encodePageRange(item) })
        put("milestone", v.milestone?.let { value -> encodeMilestone(value) } ?: JSONObject.NULL)
        put("lineKeys", array(v.lineKeys) { item -> item })
        put("exactRange", v.exactRange?.let { (a, b) -> JSONArray().put(a.surah).put(a.ayah).put(b.surah).put(b.ayah) } ?: JSONObject.NULL)
    }

    private fun decodeAssignment(o: JSONObject) = SmartPlanEngine.Assignment(
        kind = o.getString("kind"),
        pages = o.getDouble("pages"),
        startPage = nullable(o, "startPage") { o.getInt("startPage") },
        endPage = nullable(o, "endPage") { o.getInt("endPage") },
        isCatchUp = o.getBoolean("isCatchUp"),
        blockedByRetry = o.getBoolean("blockedByRetry"),
        retryRanges = list(o.getJSONArray("retryRanges")) { items, index -> decodePageRange(items.getJSONObject(index)) },
        milestone = nullable(o, "milestone") { decodeMilestone(o.getJSONObject("milestone")) },
        lineKeys = list(o.getJSONArray("lineKeys")) { items, index -> items.getString(index) },
        exactRange = o.optJSONArray("exactRange")?.let { QuranLocation(it.getInt(0), it.getInt(1)) to QuranLocation(it.getInt(2), it.getInt(3)) },
    )

    private fun encodeWeeklyProgress(v: SmartPlanEngine.WeeklyProgress) = JSONObject().apply {
        put("weekStart", v.weekStart.toString())
        put("weekEnd", v.weekEnd.toString())
        put("scheduledDays", v.scheduledDays)
        put("elapsedScheduledDays", v.elapsedScheduledDays)
        put("remainingScheduledDays", v.remainingScheduledDays)
        put("target", v.target)
        put("requiredByToday", v.requiredByToday)
        put("completed", v.completed)
        put("remaining", v.remaining)
        put("aheadBy", v.aheadBy)
        put("behindBy", v.behindBy)
    }

    private fun decodeWeeklyProgress(o: JSONObject) = SmartPlanEngine.WeeklyProgress(
        weekStart = LocalDate.parse(o.getString("weekStart")),
        weekEnd = LocalDate.parse(o.getString("weekEnd")),
        scheduledDays = o.getInt("scheduledDays"),
        elapsedScheduledDays = o.getInt("elapsedScheduledDays"),
        remainingScheduledDays = o.getInt("remainingScheduledDays"),
        target = o.getDouble("target"),
        requiredByToday = o.getDouble("requiredByToday"),
        completed = o.getDouble("completed"),
        remaining = o.getDouble("remaining"),
        aheadBy = o.getDouble("aheadBy"),
        behindBy = o.getDouble("behindBy"),
    )

    private fun encodePageRange(v: SmartPlanEngine.PageRange) = JSONObject().apply {
        put("start", v.start)
        put("end", v.end)
    }

    private fun decodePageRange(o: JSONObject) = SmartPlanEngine.PageRange(
        start = o.getInt("start"),
        end = o.getInt("end"),
    )

    private fun encodeMilestone(v: SmartPlanEngine.Milestone) = JSONObject().apply {
        put("key", v.key)
        put("label", v.label)
        put("startPage", v.startPage)
        put("endPage", v.endPage)
    }

    private fun decodeMilestone(o: JSONObject) = SmartPlanEngine.Milestone(
        key = o.getString("key"),
        label = o.getString("label"),
        startPage = o.getInt("startPage"),
        endPage = o.getInt("endPage"),
    )

    private fun encodePhaseProgress(v: SmartPlanPhaseEngine.Progress) = JSONObject().apply {
        put("targetPages", v.targetPages?.let { value -> value } ?: JSONObject.NULL)
        put("completedPages", v.completedPages)
        put("remainingPages", v.remainingPages?.let { value -> value } ?: JSONObject.NULL)
        put("percentage", v.percentage?.let { value -> value } ?: JSONObject.NULL)
        put("scheduledDays", v.scheduledDays)
        put("elapsedScheduledDays", v.elapsedScheduledDays)
        put("remainingScheduledDays", v.remainingScheduledDays)
        put("suggestedTodayPages", v.suggestedTodayPages?.let { value -> value } ?: JSONObject.NULL)
        put("surplusPages", v.surplusPages)
        put("completedEarly", v.completedEarly)
        put("goalComplete", v.goalComplete)
    }

    private fun decodePhaseProgress(o: JSONObject) = SmartPlanPhaseEngine.Progress(
        targetPages = nullable(o, "targetPages") { o.getDouble("targetPages") },
        completedPages = o.getDouble("completedPages"),
        remainingPages = nullable(o, "remainingPages") { o.getDouble("remainingPages") },
        percentage = nullable(o, "percentage") { o.getDouble("percentage") },
        scheduledDays = o.getInt("scheduledDays"),
        elapsedScheduledDays = o.getInt("elapsedScheduledDays"),
        remainingScheduledDays = o.getInt("remainingScheduledDays"),
        suggestedTodayPages = nullable(o, "suggestedTodayPages") { o.getDouble("suggestedTodayPages") },
        surplusPages = o.getDouble("surplusPages"),
        completedEarly = o.getBoolean("completedEarly"),
        goalComplete = o.getBoolean("goalComplete"),
    )

    private fun encodeCoreState(v: SmartPlanCoreStateEngine.State) = JSONObject().apply {
        put("planId", v.planId)
        put("asOfDate", v.asOfDate.toString())
        put("status", v.status.name)
        put("statusLabel", v.statusLabel)
        put("targetPages", v.targetPages)
        put("requiredByToday", v.requiredByToday)
        put("completedPages", v.completedPages)
        put("remainingPages", v.remainingPages)
        put("surplusPages", v.surplusPages)
        put("completedEarly", v.completedEarly)
        put("daysRemainingInPlan", v.daysRemainingInPlan)
        put("aheadBySchedule", v.aheadBySchedule)
        put("behindBySchedule", v.behindBySchedule)
        put("scheduleDebt", v.scheduleDebt)
        put("completionPercentage", v.completionPercentage)
        put("weekly", encodeWeeklyProgress(v.weekly))
        put("lastMemorizationAnchor", v.lastMemorizationAnchor?.let { value -> encodeMemorizationAnchor(value) } ?: JSONObject.NULL)
        put("nextAssignment", v.nextAssignment?.let { value -> encodeAssignment(value) } ?: JSONObject.NULL)
    }

    private fun decodeCoreState(o: JSONObject) = SmartPlanCoreStateEngine.State(
        planId = o.getString("planId"),
        asOfDate = LocalDate.parse(o.getString("asOfDate")),
        status = SmartPlanCoreStateEngine.StatusCode.valueOf(o.getString("status")),
        statusLabel = o.getString("statusLabel"),
        targetPages = o.getDouble("targetPages"),
        requiredByToday = o.getDouble("requiredByToday"),
        completedPages = o.getDouble("completedPages"),
        remainingPages = o.getDouble("remainingPages"),
        surplusPages = o.getDouble("surplusPages"),
        completedEarly = o.getBoolean("completedEarly"),
        daysRemainingInPlan = o.getInt("daysRemainingInPlan"),
        aheadBySchedule = o.getDouble("aheadBySchedule"),
        behindBySchedule = o.getDouble("behindBySchedule"),
        scheduleDebt = o.getDouble("scheduleDebt"),
        completionPercentage = o.getDouble("completionPercentage"),
        weekly = decodeWeeklyProgress(o.getJSONObject("weekly")),
        lastMemorizationAnchor = nullable(o, "lastMemorizationAnchor") { decodeMemorizationAnchor(o.getJSONObject("lastMemorizationAnchor")) },
        nextAssignment = nullable(o, "nextAssignment") { decodeAssignment(o.getJSONObject("nextAssignment")) },
    )

    private fun encodeMemorizationAnchor(v: SmartPlanCoreStateEngine.MemorizationAnchor) = JSONObject().apply {
        put("recitationId", v.recitationId)
        put("date", v.date.toString())
        put("surah", v.surah)
        put("ayah", v.ayah)
        put("page", v.page)
    }

    private fun decodeMemorizationAnchor(o: JSONObject) = SmartPlanCoreStateEngine.MemorizationAnchor(
        recitationId = o.getString("recitationId"),
        date = LocalDate.parse(o.getString("date")),
        surah = o.getInt("surah"),
        ayah = o.getInt("ayah"),
        page = o.getInt("page"),
    )

    private fun encodePlanWeekRequirement(v: PlanWeekRequirement) = JSONObject().apply {
        put("amount", v.amount)
        put("startPage", v.startPage?.let { value -> value } ?: JSONObject.NULL)
        put("endPage", v.endPage?.let { value -> value } ?: JSONObject.NULL)
    }

    private fun decodePlanWeekRequirement(o: JSONObject) = PlanWeekRequirement(
        amount = o.getDouble("amount"),
        startPage = nullable(o, "startPage") { o.getInt("startPage") },
        endPage = nullable(o, "endPage") { o.getInt("endPage") },
    )

    private fun encodePlanNextDuty(v: PlanNextDuty) = JSONObject().apply {
        put("date", v.date.toString())
        put("assignment", encodeAssignment(v.assignment))
    }

    private fun decodePlanNextDuty(o: JSONObject) = PlanNextDuty(
        date = LocalDate.parse(o.getString("date")),
        assignment = decodeAssignment(o.getJSONObject("assignment")),
    )

    private fun encodePlanActivitySnapshot(v: PlanActivitySnapshot) = JSONObject().apply {
        put("key", v.key)
        put("label", v.label)
        put("scheduledToday", v.scheduledToday)
        put("lastRecitation", v.lastRecitation?.let { value -> encodeRecitation(value) } ?: JSONObject.NULL)
        put("assignment", v.assignment?.let { value -> encodeAssignment(value) } ?: JSONObject.NULL)
        put("nextDuty", v.nextDuty?.let { value -> encodePlanNextDuty(value) } ?: JSONObject.NULL)
        put("needsStart", v.needsStart)
        put("targetPages", v.targetPages)
        put("routeDirection", v.routeDirection)
        put("extraAssignment", v.extraAssignment?.let { value -> encodeAssignment(value) } ?: JSONObject.NULL)
    }

    private fun decodePlanActivitySnapshot(o: JSONObject) = PlanActivitySnapshot(
        key = o.getString("key"),
        label = o.getString("label"),
        scheduledToday = o.getBoolean("scheduledToday"),
        lastRecitation = nullable(o, "lastRecitation") { decodeRecitation(o.getJSONObject("lastRecitation")) },
        assignment = nullable(o, "assignment") { decodeAssignment(o.getJSONObject("assignment")) },
        nextDuty = nullable(o, "nextDuty") { decodePlanNextDuty(o.getJSONObject("nextDuty")) },
        needsStart = o.getBoolean("needsStart"),
        targetPages = o.getDouble("targetPages"),
        routeDirection = o.getString("routeDirection"),
        extraAssignment = nullable(o, "extraAssignment") { decodeAssignment(o.getJSONObject("extraAssignment")) },
    )
}
