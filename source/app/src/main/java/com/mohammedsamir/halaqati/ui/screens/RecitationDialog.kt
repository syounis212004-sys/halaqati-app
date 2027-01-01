@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.ui.theme.calmContentSize
import com.mohammedsamir.halaqati.ui.theme.motionEnter
import com.mohammedsamir.halaqati.ui.theme.motionExit
import com.mohammedsamir.halaqati.ui.scope.*
import com.mohammedsamir.halaqati.ui.components.HalaqaScopeBar
import com.mohammedsamir.halaqati.ui.components.WorkKindToggle
import com.mohammedsamir.halaqati.ui.components.rememberWorkKind
import com.mohammedsamir.halaqati.ui.components.MonthSectionHeader
import com.mohammedsamir.halaqati.ui.components.HalaqaOverviewCard
import com.mohammedsamir.halaqati.ui.components.PlanHistoryLine
import com.mohammedsamir.halaqati.plans.PlanHistoryRules
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import com.mohammedsamir.halaqati.ui.components.items
import com.mohammedsamir.halaqati.ui.components.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.PlanSnapshot
import com.mohammedsamir.halaqati.data.SafetyScoring
import com.mohammedsamir.halaqati.data.StudentGuardianRules
import com.mohammedsamir.halaqati.data.StudentEnrollmentRules
import com.mohammedsamir.halaqati.data.OfflineQueue
import com.mohammedsamir.halaqati.model.*
import com.mohammedsamir.halaqati.quran.QuranCore
import com.mohammedsamir.halaqati.quran.QuranLocation
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.quran.TilawahCategory
import com.mohammedsamir.halaqati.quran.TilawahMark
import com.mohammedsamir.halaqati.quran.TilawahMarks
import com.mohammedsamir.halaqati.quran.TilawahMarkJson
import com.mohammedsamir.halaqati.quran.TilawahDraftJson
import com.mohammedsamir.halaqati.quran.MushafMarkJson
import kotlinx.coroutines.sync.withLock
import com.mohammedsamir.halaqati.quran.QuranRangeRequest
import com.mohammedsamir.halaqati.quran.QuranRangeResult
import com.mohammedsamir.halaqati.quran.QuranSelection
import com.mohammedsamir.halaqati.quran.QuranSegment
import com.mohammedsamir.halaqati.quran.QuranTraversalDirection
import com.mohammedsamir.halaqati.quran.RecitationParityRules
import com.mohammedsamir.halaqati.plans.SmartPlanEngine
import com.mohammedsamir.halaqati.plans.SmartPlanUiRules
import com.mohammedsamir.halaqati.plans.SmartPlanHealthRules
import com.mohammedsamir.halaqati.plans.SmartPlanActivityRules
import com.mohammedsamir.halaqati.ui.components.*
import com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules
import com.mohammedsamir.halaqati.ui.sessions.SessionWorkflowRules
import com.mohammedsamir.halaqati.ui.sessions.EducationScoreRules
import com.mohammedsamir.halaqati.ui.sessions.SessionScheduleRules
import com.mohammedsamir.halaqati.ui.sessions.SmartPlanPremiumBanner
import com.mohammedsamir.halaqati.ui.sessions.StructuredQuranRangeBlock
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.Period
import java.time.YearMonth
import com.mohammedsamir.halaqati.data.hifzSpanEntryOf


@Composable
internal fun RecitationDialog(
    student: Student,
    session: SessionRow,
    close: () -> Unit,
    onSaved: (String) -> Unit,
    existing: RecitationRow? = null,
    prefillStartPage: Int? = null,
    prefillEndPage: Int? = null,
    prefillPages: Double? = null,
    smartPlanId: String? = null,
    smartPlanPhaseId: String? = null,
    smartPlanType: String? = null,
    smartPlanDate: String? = null,
    qcfLineKeys: List<String> = emptyList(),
    activityTypeOverride: String? = null,
    prefillExactRange: Pair<QuranLocation, QuranLocation>? = null,
    openMushafImmediately: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val recordKey = existing?.id
    var start by remember(recordKey, prefillStartPage) { mutableStateOf((existing?.startPage ?: prefillStartPage)?.toString().orEmpty()) }
    var end by remember(recordKey, prefillEndPage) { mutableStateOf((existing?.endPage ?: prefillEndPage)?.toString().orEmpty()) }
    var pages by remember(recordKey, prefillPages) { mutableStateOf((existing?.pages ?: prefillPages)?.let(::plainNumber) ?: "0") }
    var mistakes by remember(recordKey) { mutableStateOf((existing?.mistakes ?: 0).toString()) }
    var prompts by remember(recordKey) { mutableStateOf((existing?.prompts ?: 0).toString()) }
    var note by remember(recordKey) { mutableStateOf(existing?.teacherNote.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showQuranPicker by remember { mutableStateOf(false) }
    // interactive mushaf: the marks live here while the form is open; a new range starts a fresh session (as on the web)
    var showMushaf by remember(recordKey, openMushafImmediately) { mutableStateOf(openMushafImmediately && existing == null) }
    var mushafEpoch by remember { mutableIntStateOf(0) }
    var retainHistoricalOverLimit by remember(recordKey) { mutableStateOf(true) }
    var pendingRangeChange by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var mushafTick by remember { mutableIntStateOf(0) }
    var mushafStartPage by remember(recordKey, prefillStartPage) { mutableIntStateOf((existing?.startPage ?: prefillStartPage ?: 1).coerceIn(1, 604)) }
    // Freeze the server revision at form open; a background refresh must not adopt a newer base for older edits.
    val originalMushafPayload = remember(student.id, session.id, recordKey) { existing?.mushafMarks?.let { JSONObject(it.toString()) } }
    val initialOverLimitPages = remember(student.id, session.id, recordKey) { existing?.overLimitPages.orEmpty() }
    var showStudentFollowup by remember(student.id, session.id, recordKey) { mutableStateOf(false) }
    var decodedMushaf by remember(student.id, session.id, recordKey) {
        mutableStateOf<List<com.mohammedsamir.halaqati.quran.MushafEngine.Mark>?>(null)
    }
    var decodedMushafLoaded by remember(student.id, session.id, recordKey) {
        mutableStateOf(originalMushafPayload == null)
    }
    val unsupportedMushaf = originalMushafPayload != null && decodedMushafLoaded && decodedMushaf == null
    val initialMarks = decodedMushaf.orEmpty()
    var marksTouched by remember(student.id, session.id, recordKey) { mutableStateOf(false) }
    val mushafSession = remember(student.id, session.id, recordKey, mushafEpoch) {
        com.mohammedsamir.halaqati.quran.MushafEngine.Session(mushafStartPage).apply {
            if (mushafEpoch == 0 && decodedMushafLoaded) restore(initialMarks)
        }
    }
    LaunchedEffect(student.id, session.id, recordKey) {
        if (originalMushafPayload == null) {
            decodedMushafLoaded = true
            return@LaunchedEffect
        }
        val parsed = withContext(Dispatchers.Default) {
            com.mohammedsamir.halaqati.quran.MushafMarkJson.decode(originalMushafPayload)
        }
        decodedMushaf = parsed
        decodedMushafLoaded = true
        if (parsed != null && mushafEpoch == 0 && !marksTouched && mushafSession.isEmpty) {
            mushafSession.restore(parsed)
            mushafTick++
        }
    }
    var selectedQuranRange by remember(student.id, session.id, recordKey) {
        mutableStateOf(initialRecitationRange(existing, student))
    }
    var effectiveQcfLineKeys by remember(recordKey, qcfLineKeys) { mutableStateOf(existing?.qcfLineKeys?.takeIf { it.isNotEmpty() } ?: qcfLineKeys) }
    var resolvedActivityType by remember(student.id, session.id, activityTypeOverride, recordKey) {
        mutableStateOf(initialRecitationActivity(existing, student, session, activityTypeOverride))
    }

    val existingTilawah = existing?.tilawahAssessment
    val baseTilawahRevision = existingTilawah?.optString("revision")?.takeIf { it.isNotBlank() && it != "null" }
    // Do not silently convert old assessments to the new scoring contract during an edit.
    val legacyTilawah = existing != null && (existingTilawah?.optInt("version", 1) ?: 1) < 2
    var tilawahMarkOriginal by remember(student.id, session.id, recordKey) { mutableStateOf(existingTilawah?.optJSONArray("marks")) }
    val initialTilawahMarks = remember(student.id, session.id, recordKey) { TilawahMarkJson.decode(tilawahMarkOriginal) }
    var tilawahMarks by remember(student.id, session.id, recordKey) { mutableStateOf(initialTilawahMarks) }
    val draftOwner = remember(student.id, session.id, recordKey) { AppGraph.repo.currentUserId() }
    var tilawahClientId by remember(student.id, session.id, recordKey) { mutableStateOf(existing?.id ?: java.util.UUID.randomUUID().toString()) }
    fun initialManual(key: String, category: TilawahCategory): Int {
        val assessment = existingTilawah ?: return 0
        return assessment.optInt("manual_$key", (assessment.optInt(key, 0) - TilawahMarks.count(tilawahMarks, category)).coerceAtLeast(0)).coerceAtLeast(0)
    }
    val jaliWordsState = remember(student.id, session.id, recordKey) { mutableIntStateOf(initialManual("jali_words", TilawahCategory.WORD)) }
    var jaliWords by jaliWordsState
    val jaliLettersState = remember(student.id, session.id, recordKey) { mutableIntStateOf(initialManual("jali_letters", TilawahCategory.LETTER)) }
    var jaliLetters by jaliLettersState
    val jaliHarakatState = remember(student.id, session.id, recordKey) { mutableIntStateOf(initialManual("jali_harakat", TilawahCategory.HARAKAH)) }
    var jaliHarakat by jaliHarakatState
    val totalJaliWords = TilawahMarks.total(jaliWords, tilawahMarks, TilawahCategory.WORD)
    val totalJaliLetters = TilawahMarks.total(jaliLetters, tilawahMarks, TilawahCategory.LETTER)
    val totalJaliHarakat = TilawahMarks.total(jaliHarakat, tilawahMarks, TilawahCategory.HARAKAH)
    val markedMinorCount = tilawahMarks.filterNot { it.category.major }.sumOf { it.occurrences }
    val wardReviewedState = remember(recordKey) { mutableStateOf(existingTilawah?.takeIf { it.has("ward_reviewed") && !it.isNull("ward_reviewed") }?.optBoolean("ward_reviewed")) }
    var wardReviewed by wardReviewedState
    val homeworkDoneState = remember(recordKey) { mutableStateOf(existingTilawah?.takeIf { it.has("homework_done") && !it.isNull("homework_done") }?.optBoolean("homework_done")) }
    var homeworkDone by homeworkDoneState
    val correctionAdherenceState = remember(recordKey) { mutableStateOf(existingTilawah?.takeIf { it.has("correction_adherence") && !it.isNull("correction_adherence") }?.optInt("correction_adherence")?.coerceIn(0, 5)) }
    var correctionAdherence by correctionAdherenceState
    val issueOptions = TilawahCategory.entries.map { it.key to it.label }
    var previousIssues by remember(student.id, session.id, recordKey) {
        val arr = existingTilawah?.optJSONArray("previous_issue_keys")
        mutableStateOf(if (arr == null) emptySet<String>() else (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.toSet())
    }
    var previousLoading by remember(student.id, session.id, recordKey) { mutableStateOf(false) }
    var previousUnavailable by remember(student.id, session.id, recordKey) { mutableStateOf(existingTilawah?.optString("previous_lookup_status") == "unavailable") }
    val previousAcknowledgedState = remember(student.id, session.id, recordKey) { mutableStateOf(existing != null) }
    var previousAcknowledged by previousAcknowledgedState
    val previousRetryState = remember(student.id, session.id, recordKey) { mutableIntStateOf(0) }
    var previousRetry by previousRetryState
    var previousRecordId by remember(student.id, session.id, recordKey) { mutableStateOf(existingTilawah?.optString("previous_record_id")?.takeIf { it.isNotBlank() && it != "null" }) }
    var previousMarks by remember(student.id, session.id, recordKey) { mutableStateOf(TilawahMarkJson.decode(existingTilawah?.optJSONArray("previous_marks"))) }
    val followedRefsState = remember(student.id, session.id, recordKey) { mutableStateOf(TilawahDraftJson.strings(existingTilawah?.optJSONArray("followed_refs")).toSet()) }
    var followedRefs by followedRefsState
    val previousRefs = previousRecordId?.let { TilawahMarks.previousRefs(it, previousMarks) }.orEmpty()
    val majorErrors = if (legacyTilawah) 0 else (totalJaliWords.toLong() + totalJaliLetters + totalJaliHarakat).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    val tilawahRiwayahState = remember(recordKey) { mutableStateOf(existingTilawah?.optString("riwayah", "hafs")?.takeIf { it.isNotBlank() } ?: "hafs") }
    var tilawahRiwayah by tilawahRiwayahState
    val lahnJaliState = remember(recordKey) { mutableStateOf(existingTilawah?.optInt("lahn_jali", 0)?.coerceAtLeast(0) ?: 0) }
    var lahnJali by lahnJaliState
    val lahnKhafiState = remember(recordKey) { mutableStateOf(existingTilawah?.optInt("lahn_khafi", 0)?.coerceAtLeast(0) ?: 0) }
    var lahnKhafi by lahnKhafiState
    val makharijRatingState = remember(recordKey) { mutableStateOf(initialTilawahRating(existingTilawah, "makharij")) }
    var makharijRating by makharijRatingState
    val tajweedRatingState = remember(recordKey) { mutableStateOf(initialTilawahRating(existingTilawah, "tajweed")) }
    var tajweedRating by tajweedRatingState
    val waqfRatingState = remember(recordKey) { mutableStateOf(initialTilawahRating(existingTilawah, "waqf_ibtida")) }
    var waqfRating by waqfRatingState
    val fluencyRatingState = remember(recordKey) { mutableStateOf(initialTilawahRating(existingTilawah, "fluency")) }
    var fluencyRating by fluencyRatingState
    val tilawahIssuesState = remember(recordKey) {
        val arr = existingTilawah?.optJSONArray("manual_issue_keys") ?: existingTilawah?.optJSONArray("issue_keys")
        mutableStateOf(
            if (arr == null) emptySet() else (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.toSet()
        )
    }
    var tilawahIssues by tilawahIssuesState

    val manualPageRange = remember(start, end, resolvedActivityType, student.track, effectiveQcfLineKeys) {
        if (effectiveQcfLineKeys.isNotEmpty()) null else runCatching {
            val a = start.toIntOrNull() ?: return@runCatching null
            val b = end.toIntOrNull() ?: return@runCatching null
            QuranCore.engine().calculate(
                QuranRangeRequest(student.track, resolvedActivityType, QuranSelection.Pages(a, b)),
            )
        }.getOrNull()
    }
    val pageValue = when {
        effectiveQcfLineKeys.isNotEmpty() -> effectiveQcfLineKeys.distinct().size.toDouble() / 15.0
        selectedQuranRange != null -> selectedQuranRange?.exactPages ?: 0.0
        manualPageRange != null -> manualPageRange?.exactPages ?: 0.0
        else -> 0.0
    }
    val mistakeValue = mistakes.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val promptValue = prompts.toIntOrNull()?.coerceAtLeast(0) ?: 0
    // a page the marks put over the per-page limit makes the whole recitation "repeat"; without a mushaf session an old entry keeps its own flag
    val overLimitPages = remember(mushafTick, mushafSession, recordKey, retainHistoricalOverLimit) {
        if (decodedMushaf != null || marksTouched || !mushafSession.isEmpty)
            mushafSession.overLimitPages().map { it.page }
        else if (retainHistoricalOverLimit) initialOverLimitPages else emptyList()
    }
    val safety = SafetyScoring.calculate(pageValue, mistakeValue, promptValue, overLimitPage = overLimitPages.isNotEmpty())
    val evaluation = SafetyScoring.inferredEvaluation(safety, pageValue > 0.0)
    val isTilawah = resolvedActivityType == "tilawah"
    val tilawahBaseScore = ((makharijRating + tajweedRating + waqfRating + fluencyRating) / 20.0) * 100.0
    val tilawahScore = if (legacyTilawah) (tilawahBaseScore - (lahnJali * 8.0) - (lahnKhafi * 3.0)).coerceIn(0.0, 100.0)
        else com.mohammedsamir.halaqati.plans.TilawahScoreV2.score(makharijRating, tajweedRating, waqfRating,
            correctionAdherence.takeIf { previousIssues.isNotEmpty() }, wardReviewed == true, majorErrors)
    val effectiveSafety = if (isTilawah) tilawahScore else safety
    val effectiveEvaluation = if (isTilawah) when {
        tilawahScore >= 90.0 -> "excellent"
        tilawahScore >= 80.0 -> "very_good"
        tilawahScore >= 70.0 -> "good"
        else -> "repeat"
    } else evaluation
    val exactPrefillEndpoints = remember(recordKey, effectiveQcfLineKeys, prefillExactRange, qcfLineKeys) {
        prefillExactRange?.takeIf { existing == null && effectiveQcfLineKeys == qcfLineKeys }
    }
    var asyncEndpoints by remember(recordKey, effectiveQcfLineKeys) {
        mutableStateOf<Pair<QuranLocation, QuranLocation>?>(null)
    }
    LaunchedEffect(exactPrefillEndpoints, effectiveQcfLineKeys) {
        if (exactPrefillEndpoints != null || effectiveQcfLineKeys.isEmpty()) {
            asyncEndpoints = null
            return@LaunchedEffect
        }
        val keys = effectiveQcfLineKeys
        asyncEndpoints = withContext(Dispatchers.Default) {
            runCatching { QuranCore.engine().endpointsForLineKeys(keys) }.getOrNull()
        }
    }
    val prefillEndpoints = exactPrefillEndpoints ?: asyncEndpoints
    val mushafRangeStartPage = selectedQuranRange?.startPage
        ?: prefillEndpoints?.first?.let { runCatching { QuranMetadata.pageFor(it.surah, it.ayah) }.getOrNull() }
        ?: manualPageRange?.startPage ?: start.toIntOrNull()?.takeIf { it in 1..604 }
    val prewarmCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(mushafRangeStartPage) {
        val pg = mushafRangeStartPage ?: return@LaunchedEffect
        if (pg in 1..604) {
            withContext(Dispatchers.IO) {
                try {
                    if (com.mohammedsamir.halaqati.quran.dk.DkPack.supports(prewarmCtx, pg)) {
                        val data = com.mohammedsamir.halaqati.quran.dk.DkPack.data(prewarmCtx)
                        data.loadPage(pg)
                        com.mohammedsamir.halaqati.quran.dk.DkPack.idsOf(prewarmCtx, pg)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }
    val visibleRangeLabel = selectedQuranRange?.displayLabel ?: prefillEndpoints?.let { (a, b) ->
        RecitationParityRules.quranRangeLabel(a.surah, a.ayah, b.surah, b.ayah, start.toIntOrNull(), end.toIntOrNull())
    } ?: manualPageRange?.displayLabel

    // One durable form per account/session/student/record. The exact range lives in the same payload.
    val markRange = selectedQuranRange ?: manualPageRange
    val markKeys = remember(markRange, effectiveQcfLineKeys) { (markRange?.qcfLineKeys ?: effectiveQcfLineKeys).toSet() }
    val storedSegments = remember(existing?.quranSegments) { existing?.quranSegments.orEmpty().mapNotNull { QuranSegment.parseCompact(it) } }
    val markSegments = markRange?.orderedSegments ?: storedSegments.takeIf {
        existing?.qcfLineKeys == effectiveQcfLineKeys && storedSegments.size == existing?.quranSegments.orEmpty().size
    }.orEmpty()
    fun insideMushafRange(s: Int, a: Int, pg: Int): Boolean = runCatching {
        QuranCore.engine().containsMarkedAyah(s, a, pg, markKeys, markSegments)
    }.getOrDefault(false)
    fun insideMarkedWord(id: String, pg: Int): Boolean = runCatching {
        QuranCore.engine().containsMarkedWord(id, pg, markKeys, markSegments)
    }.getOrDefault(false)
    val retainingOriginalScope = existing != null && mushafEpoch == 0 && resolvedActivityType == existing.activityType &&
        start == existing.startPage?.toString().orEmpty() && end == existing.endPage?.toString().orEmpty() &&
        effectiveQcfLineKeys == existing.qcfLineKeys
    val markStart = markRange?.start ?: prefillEndpoints?.first
    val markEnd = markRange?.end ?: prefillEndpoints?.second
    val tilawahDraftKey = if (isTilawah && !legacyTilawah)
        "tilawah-form-v2:${session.halaqaId}:${session.id}:${student.id}:${existing?.id ?: "new"}:" else null
    var loadedDraftKey by remember(student.id, session.id, recordKey) { mutableStateOf<String?>(null) }
    var draftReadError by remember(student.id, session.id, recordKey) { mutableStateOf<String?>(null) }
    var draftWriteError by remember(student.id, session.id, recordKey) { mutableStateOf<String?>(null) }
    var draftRetry by remember(student.id, session.id, recordKey) { mutableIntStateOf(0) }
    var restoredDraft by remember(student.id, session.id, recordKey) { mutableStateOf(false) }
    var restoredHistory by remember(student.id, session.id, recordKey) { mutableStateOf(false) }
    val draftMutex = remember(student.id, session.id, recordKey) { kotlinx.coroutines.sync.Mutex() }
    val formReady = tilawahDraftKey != null && tilawahDraftKey == loadedDraftKey && draftReadError == null
    val draftReady = formReady && pageValue > 0.0 && markStart != null && markEnd != null

    fun formPayload(marks: List<TilawahMark> = tilawahMarks): JSONObject = JSONObject()
        .put("client_id", tilawahClientId).put("base_revision", baseTilawahRevision ?: JSONObject.NULL)
        .put("start", start).put("end", end)
        .put("range", markRange?.let(TilawahDraftJson::encodeRange) ?: JSONObject.NULL)
        .put("lines", org.json.JSONArray(effectiveQcfLineKeys))
        .put("marks", TilawahMarkJson.encode(marks, tilawahMarkOriginal))
        .put("words", jaliWords).put("letters", jaliLetters).put("harakat", jaliHarakat)
        .put("makharij", makharijRating).put("tajweed", tajweedRating).put("waqf", waqfRating)
        .put("ward", wardReviewed ?: JSONObject.NULL).put("homework_done", homeworkDone ?: JSONObject.NULL).put("adherence", correctionAdherence ?: JSONObject.NULL)
        .put("note", note).put("issues", org.json.JSONArray(tilawahIssues.sorted()))
        .put("history_ready", !previousLoading && (restoredHistory || previousAcknowledged || existing != null))
        .put("history_unavailable", previousUnavailable).put("history_ack", previousAcknowledged)
        .put("previous_record_id", previousRecordId ?: JSONObject.NULL)
        .put("previous_issues", org.json.JSONArray(previousIssues.sorted()))
        .put("previous_marks", TilawahMarkJson.encode(previousMarks))
        .put("followed_refs", org.json.JSONArray(followedRefs.sorted()))

    suspend fun persistForm(payload: String) {
        val owner = requireNotNull(draftOwner)
        val key = requireNotNull(tilawahDraftKey)
        draftMutex.withLock {
            withContext(Dispatchers.IO) {
                check(AppGraph.repo.currentUserId() == owner) { "تغير الحساب" }
                AppGraph.cache.put(owner, key, payload)
            }
        }
    }

    LaunchedEffect(tilawahDraftKey, draftOwner, draftRetry) {
        val key = tilawahDraftKey ?: return@LaunchedEffect
        loadedDraftKey = null
        draftReadError = null
        restoredDraft = false
        restoredHistory = false
        try {
            val owner = requireNotNull(draftOwner) { "لا يوجد حساب نشط" }
            val cached = withContext(Dispatchers.IO) {
                check(AppGraph.repo.currentUserId() == owner) { "تغير الحساب" }
                AppGraph.cache.get(owner, key)?.let { JSONObject(it) }
            }
            if (cached != null) {
                val rows = cached.getJSONArray("marks")
                val restoredId = java.util.UUID.fromString(cached.getString("client_id")).toString()
                require(existing == null || restoredId == existing.id) { "معرف المسودة غير مطابق" }
                require(cached.optString("base_revision").takeIf { it.isNotBlank() && it != "null" } == baseTilawahRevision) {
                    "تغير تقييم الخادم منذ إنشاء المسودة. المسودة محفوظة؛ راجع مركز المزامنة قبل الاستبدال."
                }
                val range = cached.optJSONObject("range")?.let(TilawahDraftJson::decodeRange)
                start = cached.optString("start"); end = cached.optString("end")
                selectedQuranRange = range
                effectiveQcfLineKeys = range?.qcfLineKeys ?: TilawahDraftJson.strings(cached.optJSONArray("lines"))
                tilawahMarkOriginal = rows
                tilawahMarks = TilawahMarkJson.decode(rows)
                tilawahClientId = restoredId
                jaliWords = cached.optInt("words").coerceAtLeast(0)
                jaliLetters = cached.optInt("letters").coerceAtLeast(0)
                jaliHarakat = cached.optInt("harakat").coerceAtLeast(0)
                makharijRating = cached.optInt("makharij", 5).coerceIn(1,5)
                tajweedRating = cached.optInt("tajweed", 5).coerceIn(1,5)
                waqfRating = cached.optInt("waqf", 5).coerceIn(1,5)
                wardReviewed = cached.takeUnless { it.isNull("ward") }?.optBoolean("ward")
                homeworkDone = cached.takeUnless { !it.has("homework_done") || it.isNull("homework_done") }?.optBoolean("homework_done")
                correctionAdherence = cached.takeUnless { it.isNull("adherence") }?.optInt("adherence")?.coerceIn(0,5)
                note = cached.optString("note")
                tilawahIssues = TilawahDraftJson.strings(cached.optJSONArray("issues")).toSet()
                previousRecordId = cached.optString("previous_record_id").takeIf { it.isNotBlank() && it != "null" }
                previousIssues = TilawahDraftJson.strings(cached.optJSONArray("previous_issues")).toSet()
                previousMarks = TilawahMarkJson.decode(cached.optJSONArray("previous_marks"))
                followedRefs = TilawahDraftJson.strings(cached.optJSONArray("followed_refs")).toSet()
                previousUnavailable = cached.optBoolean("history_unavailable")
                previousAcknowledged = cached.optBoolean("history_ack")
                restoredHistory = cached.optBoolean("history_ready")
                restoredDraft = true
            }
            loadedDraftKey = key
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { draftReadError = e.message ?: "تعذر استعادة المسودة" }
    }

    LaunchedEffect(formReady, previousRetry, resolvedActivityType) {
        if (!formReady || existing != null || !isTilawah || (restoredHistory && previousRetry == 0)) return@LaunchedEffect
        previousLoading = true
        previousUnavailable = false
        previousAcknowledged = false
        try {
            val validIds = listOf(student.id, session.halaqaId).all { id ->
                runCatching { java.util.UUID.fromString(id).toString().equals(id, ignoreCase = true) }.getOrDefault(false)
            }
            LocalDate.parse(session.date)
            require(validIds)
            val scoped = withContext(Dispatchers.IO) {
                AppGraph.repo.previousTilawahBatch(session.id, listOf(student.id), forceRefresh = previousRetry > 0)[student.id]
            }
            requireNotNull(scoped) { "تعذر التحقق من التصحيحات السابقة" }
            val id = scoped.optString("record_id").takeIf { it.isNotBlank() && it != "null" }
            val assessment = scoped.optJSONObject("assessment")
            val marks = TilawahMarkJson.decode(assessment?.optJSONArray("marks"))
            val issues = TilawahDraftJson.strings(assessment?.optJSONArray("issue_keys")).toSet() + marks.filterNot { it.corrected }.map { it.category.key }
            if (previousRecordId != id || previousIssues != issues) {
                correctionAdherence = null
                followedRefs = emptySet()
            }
            previousRecordId = id
            previousIssues = issues
            previousMarks = marks
            restoredHistory = true
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { previousUnavailable = true }
        finally { previousLoading = false }
    }

    val localPayload = if (formReady) formPayload().toString() else null
    LaunchedEffect(localPayload, saving) {
        if (localPayload == null || saving) return@LaunchedEffect
        try {
            persistForm(localPayload)
            draftWriteError = null
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { draftWriteError = e.message ?: "تعذر حفظ المسودة محليًا" }
    }
    val memoryKey = if (isTilawah) null else MushafMarkJson.draftKey(session.id, student.id, resolvedActivityType, recordKey)
    var memoryReady by remember(draftOwner, memoryKey) { mutableStateOf(memoryKey == null) }
    var memoryConflict by remember(memoryKey) { mutableStateOf(false) }
    var memoryClient by remember(memoryKey) { mutableStateOf(recordKey ?: java.util.UUID.randomUUID().toString()) }
    var memoryRevision by remember(memoryKey) { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var memoryClosed by remember(memoryKey) { mutableStateOf(false) }
    var memoryRestored by remember(memoryKey) { mutableStateOf(false) }
    LaunchedEffect(draftOwner, memoryKey) {
        val key = memoryKey ?: return@LaunchedEffect
        try {
            val owner = requireNotNull(draftOwner)
            val saved = draftMutex.withLock { withContext(Dispatchers.IO) {
                check(AppGraph.repo.currentUserId() == owner)
                AppGraph.cache.get(owner, key)?.let { JSONObject(it) }
            } }
            if (saved != null) {
                val payload = saved.getJSONObject("payload")
                val base = payload.optString("base_revision").takeUnless { it == "null" || it.isBlank() }
                require(base == originalMushafPayload?.optString("revision")) { "تغيّرت نسخة التسميع؛ المسودة محفوظة للمراجعة قبل الاستبدال" }
                val marks = requireNotNull(MushafMarkJson.decode(payload))
                val range = saved.optJSONObject("range")?.let(TilawahDraftJson::decodeRange)
                val client = java.util.UUID.fromString(saved.getString("client")).toString()
                require(recordKey == null || recordKey == client)
                memoryClient = client
                memoryRevision = java.util.UUID.fromString(payload.getString("revision")).toString()
                selectedQuranRange = range
                effectiveQcfLineKeys = TilawahDraftJson.strings(saved.optJSONArray("lines"))
                start = saved.getString("start"); end = saved.getString("end"); pages = saved.getString("pages")
                mistakes = saved.getString("mistakes"); prompts = saved.getString("prompts"); note = saved.getString("note")
                mushafSession.restore(marks)
                marksTouched = marks != initialMarks
                memoryRestored = true
                mushafTick++
            }
            memoryReady = true
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { memoryConflict = true; error = e.message ?: "تعذّر فتح مسودة المصحف" }
    }
    fun writeMemoryDraft(discard: Boolean = false, exit: Boolean = false) {
        val key = memoryKey ?: return
        val owner = draftOwner ?: return
        if ((!memoryReady && !discard) || memoryClosed) return
        val marks = mushafSession.marksSnapshot()
        val revision = memoryRevision
        val body = JSONObject().put("client",memoryClient).put("start",start).put("end",end).put("pages",pages)
            .put("lines",org.json.JSONArray(effectiveQcfLineKeys)).put("range",selectedQuranRange?.let(TilawahDraftJson::encodeRange))
            .put("mistakes",mistakes).put("prompts",prompts).put("note",note)
        if (exit) saving = true
        scope.launch(NonCancellable, start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            try {
                draftMutex.withLock {
                    if (!memoryClosed) withContext(Dispatchers.IO) {
                        check(AppGraph.repo.currentUserId() == owner)
                        if (discard) AppGraph.cache.invalidate(owner,key)
                        else AppGraph.cache.put(owner,key,body.put("payload",MushafMarkJson.encode(marks,originalMushafPayload,revision)).toString())
                    }
                    if (exit) memoryClosed = true
                }
                if (exit) close()
            } catch (e: Exception) { error = "تعذّر حفظ مسودة المصحف على الجهاز" }
            finally { if (exit) saving = false }
        }
    }
    fun formSignature(): List<Any?> = listOf(start, end, pages, mistakes, prompts, note,
        resolvedActivityType, effectiveQcfLineKeys, selectedQuranRange, tilawahRiwayah,
        lahnJali, lahnKhafi, makharijRating, tajweedRating, waqfRating, fluencyRating, tilawahIssues)
    val initialForm = remember(student.id, session.id, recordKey) { formSignature() }
    val formDirty = initialForm != formSignature() || mushafSession.marksSnapshot() != initialMarks ||
        (!isTilawah && overLimitPages != initialOverLimitPages)
    val onlyNote = existing != null && !isTilawah && mushafSession.marksSnapshot() == initialMarks &&
        initialForm.filterIndexed { index, _ -> index != 5 } == formSignature().filterIndexed { index, _ -> index != 5 }
    fun resetRangeMarks(clearManual: Boolean) {
        val tally = mushafSession.totals()
        mistakes = (if (clearManual) 0 else (mistakeValue - tally.mistakes).coerceAtLeast(0)).toString()
        prompts = (if (clearManual) 0 else (promptValue - tally.prompts).coerceAtLeast(0)).toString()
        retainHistoricalOverLimit = false
        marksTouched = true
        mushafEpoch++
        mushafTick++
    }
    fun changeRange(action: () -> Unit) {
        if (!isTilawah && (!mushafSession.isEmpty || overLimitPages.isNotEmpty() || mistakeValue > 0 || promptValue > 0)) {
            pendingRangeChange = action
        } else action()
    }
    fun closeKeepingDraft() {
        if (saving) return
        if (!isTilawah || legacyTilawah) {
            if (formDirty) confirmDiscard = true else close()
            return
        }
        if (!formReady) { close(); return }
        saving = true
        scope.launch {
            try {
                persistForm(formPayload().toString())
                close()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { draftWriteError = e.message ?: "تعذر حفظ المسودة محليًا" }
            finally { saving = false }
        }
    }

    var rawStep by rememberSaveable(student.id, session.id, recordKey) { mutableIntStateOf(0) }
    val currentStep = rawStep.coerceIn(0, 1)
    val formScroll = rememberScrollState()
    LaunchedEffect(currentStep) { formScroll.scrollTo(0) }
    val formattedSessionDate = remember(session.date) {
        SessionDisplayRules.formatArabicSessionDate(session.date, includeWeekday = true)
    }
    val structuredRange = remember(selectedQuranRange, prefillEndpoints) {
        val startLoc = selectedQuranRange?.start ?: prefillEndpoints?.first
        val endLoc = selectedQuranRange?.end ?: prefillEndpoints?.second
        SessionDisplayRules.structuredQuranRange(
            startSurah = startLoc?.surah,
            startAyah = startLoc?.ayah,
            endSurah = endLoc?.surah,
            endAyah = endLoc?.ayah,
            surahName = { QuranMetadata.surahName(it) },
        )
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (!saving && currentStep > 0) rawStep = currentStep - 1 else closeKeepingDraft() },
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false, dismissOnClickOutside = false,
        ),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().imePadding()) {
            // Emerald Islamic patterned header matching the Student Session screen
            HalaqatiEmeraldHeaderSurface(style = HalaqatiHeaderStyle.Session) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .border(1.5.dp, HalaqatiDesignColors.AntiqueGold, CircleShape)
                                .padding(2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            StudentAvatar(
                                photoPath = student.photoPath,
                                name = student.fullName,
                                size = 38.dp,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = if (existing == null) "تسميع ${student.fullName}" else "تعديل تسميع ${student.fullName}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CalendarToday,
                                    contentDescription = null,
                                    tint = HalaqatiDesignColors.AntiqueGold,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "$formattedSessionDate · ${sessionTypeAr(session.type)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HalaqatiDesignColors.GoldSoft,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(
                            onClick = { closeKeepingDraft() },
                            enabled = !saving,
                            modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                        }
                    }

                    // 2-step progress indicator inside the header
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (currentStep > 0) {
                                    Surface(
                                        onClick = { rawStep = 0 },
                                        enabled = !saving,
                                        shape = RoundedCornerShape(999.dp),
                                        color = Color.White.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                    ) {
                                        Text(
                                            text = "السابق",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = if (currentStep == 0) "المقرر" else "التقييم والاعتماد",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                            ) {
                                Text(
                                    text = "${currentStep + 1}/2",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                                )
                            }
                        }
                        val reduced = com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion.current
                        val progress by androidx.compose.animation.core.animateFloatAsState(
                            (currentStep + 1) / 2f,
                            animationSpec = if (reduced) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(),
                            label = "recitation step progress",
                        )
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)),
                            color = HalaqatiDesignColors.AntiqueGold,
                            trackColor = Color.White.copy(alpha = 0.22f),
                        )
                    }
                }
            }

            // Scrollable body with clear separation below the curved emerald header
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(formScroll)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                error?.let { StateNotice(it, kind = "error") }
                if (memoryConflict) TextButton(onClick = { confirmDiscard = true }) { Text("تجاهل المسودة المحلية المتعارضة") }
                draftWriteError?.let { StateNotice(it, kind = "error") }
                draftReadError?.let { StateNotice(it, kind = "error"); TextButton(onClick = { draftRetry++ }) { Text("إعادة محاولة استعادة المسودة") } }
                if (restoredDraft) Text("تمت استعادة نموذج التقييم المحلي ونطاق القراءة.", style = MaterialTheme.typography.bodySmall)

                if (currentStep == 0) {
                    // Section A: Recitation type inside a clearly bordered surface card
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = "نوع التسميع",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            val recitationTypes = if (existing != null) listOf(Triple(existing.activityType, recordedActivityLabel(existing.activityType), Icons.Default.MenuBook)) else (if (com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(student.track)) listOf(
                                Triple("tathbit", "تثبيت", Icons.Default.Replay), Triple("tilawah", "تلاوة", Icons.Default.AutoStories),
                            ) else listOf(
                                Triple("new_hifz", "حفظ", Icons.Default.MenuBook), Triple("review_near", "مراجعة", Icons.Default.Replay),
                                Triple("sard", "سرد", Icons.Default.RecordVoiceOver), Triple("tilawah", "تلاوة", Icons.Default.AutoStories),
                            )).plus(Triple("test", "اختبار", Icons.Default.CheckCircle)).filter { option ->
                                option.first == resolvedActivityType || SessionWorkflowRules.matchesStudentRecitation(session.type, option.first, com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(student.track))
                            }
                            ResponsiveChipGrid(items = recitationTypes, minItemWidth = 105.dp, maxColumns = 4) { option, itemModifier ->
                                val (value, label, icon) = option
                                ProFilterChip(
                                    selected = resolvedActivityType == value,
                                    onClick = {
                                        if (value != resolvedActivityType && tilawahMarks.isEmpty() && !isTilawah) {
                                            val action: () -> Unit = {
                                                resetRangeMarks(clearManual = true)
                                                resolvedActivityType = value
                                                selectedQuranRange = null
                                                effectiveQcfLineKeys = emptyList()
                                                start = ""; end = ""; pages = "0"
                                            }
                                            if (formDirty || pageValue > 0.0 || note.isNotBlank()) pendingRangeChange = action else action()
                                        }
                                    },
                                    label = label,
                                    modifier = itemModifier.fillMaxWidth(),
                                    showCheckIcon = false,
                                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp)) },
                                )
                            }
                        }
                    }

                    // Section B: Two-tone Quran Range card matching "مقرر السرد اليوم"
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            SmartPlanPremiumBanner(title = "المقرر القرآني")
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (structuredRange != null) {
                                    StructuredQuranRangeBlock(range = structuredRange)
                                } else {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(Icons.Default.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Text(
                                                text = visibleRangeLabel ?: "لم يتم اختيار نطاق بعد",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                            )
                                        }
                                    }
                                }

                                if (pageValue > 0.0001) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        StatusPill("${plainNumber(pageValue)} صفحة", kind = "info")
                                        selectedQuranRange?.let {
                                            StatusPill("${it.ayahCount} آية", kind = "info")
                                        }
                                    }
                                }

                                Button(
                                    onClick = { showQuranPicker = true },
                                    enabled = tilawahMarks.isEmpty() && !saving && (!isTilawah || legacyTilawah || formReady),
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                ) {
                                    Icon(Icons.Default.AutoStories, contentDescription = "اختيار النطاق من المصحف", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (visibleRangeLabel == null) "اختيار المقرر من المصحف" else "تعديل المقرر", fontWeight = FontWeight.Bold, maxLines = 1)
                                }

                                if (isTilawah && !legacyTilawah && pageValue > 0.0001) {
                                    if (restoredDraft) Text("العلامات المستعادة: ${tilawahMarks.size}", style = MaterialTheme.typography.bodySmall)
                                    draftReadError?.let { msg ->
                                        Text(msg, color = MaterialTheme.colorScheme.error)
                                        TextButton(onClick = { draftRetry++ }) { Text("إعادة محاولة استعادة المسودة") }
                                    }
                                    if (tilawahMarks.isNotEmpty()) Text("امحُ العلامات أولاً إذا أردت تغيير نطاق القراءة.", style = MaterialTheme.typography.bodySmall)
                                    OutlinedButton(
                                        onClick = { mushafStartPage = mushafRangeStartPage ?: 1; mushafEpoch++; showMushaf = true },
                                        enabled = draftReady && !saving,
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("تعليم أخطاء التلاوة والتصحيحات", maxLines = 1)
                                    }
                                } else if (!isTilawah && pageValue > 0.0001) {
                                    if (unsupportedMushaf) Text("صيغة علامات المصحف أحدث أو غير صالحة؛ حدّث التطبيق قبل التعديل.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = { mushafStartPage = mushafRangeStartPage ?: 1; mushafSession.setPage(mushafStartPage); showMushaf = true },
                                            enabled = memoryReady && !saving && !unsupportedMushaf,
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        ) {
                                            Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("تعليم على المصحف", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall)
                                        }
                                        OutlinedButton(
                                            onClick = { showStudentFollowup = true },
                                            enabled = !saving,
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        ) {
                                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("الأخطاء السابقة", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (currentStep == 1) {
                    // Compact bordered summary strip so counters + note fit comfortably without scrolling
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.MenuBook,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = visibleRangeLabel ?: "لم يتم اختيار نطاق بعد",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${recordedActivityLabel(resolvedActivityType)} · ${if (pageValue > 0.0001) "${plainNumber(pageValue)} صفحة" else "بدون صفحات"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { showQuranPicker = true },
                                    enabled = tilawahMarks.isEmpty() && !saving && (!isTilawah || legacyTilawah || formReady),
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("تعديل", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                            }
                            if (pageValue > 0.0001) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (isTilawah && !legacyTilawah) {
                                        OutlinedButton(
                                            onClick = { mushafStartPage = mushafRangeStartPage ?: 1; mushafEpoch++; showMushaf = true },
                                            enabled = draftReady && !saving,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("المصحف", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                                        }
                                    } else if (!isTilawah) {
                                        OutlinedButton(
                                            onClick = { mushafStartPage = mushafRangeStartPage ?: 1; mushafSession.setPage(mushafStartPage); showMushaf = true },
                                            enabled = memoryReady && !saving && !unsupportedMushaf,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        ) {
                                            Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("المصحف", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                                        }
                                        OutlinedButton(
                                            onClick = { showStudentFollowup = true },
                                            enabled = !saving,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        ) {
                                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("أخطاء سابقة", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (isTilawah) {
                        TilawahAssessmentCard(
                            legacyTilawah = legacyTilawah,
                            tilawahMarks = tilawahMarks,
                            markedMinorCount = markedMinorCount,
                            totalJaliWords = totalJaliWords,
                            totalJaliLetters = totalJaliLetters,
                            totalJaliHarakat = totalJaliHarakat,
                            previousLoading = previousLoading,
                            previousUnavailable = previousUnavailable,
                            existing = existing,
                            previousIssues = previousIssues,
                            issueOptions = issueOptions,
                            previousMarks = previousMarks,
                            previousRefs = previousRefs,
                            tilawahRiwayahState = tilawahRiwayahState,
                            lahnJaliState = lahnJaliState,
                            lahnKhafiState = lahnKhafiState,
                            makharijRatingState = makharijRatingState,
                            tajweedRatingState = tajweedRatingState,
                            waqfRatingState = waqfRatingState,
                            fluencyRatingState = fluencyRatingState,
                            jaliWordsState = jaliWordsState,
                            jaliLettersState = jaliLettersState,
                            jaliHarakatState = jaliHarakatState,
                            previousRetryState = previousRetryState,
                            previousAcknowledgedState = previousAcknowledgedState,
                            followedRefsState = followedRefsState,
                            correctionAdherenceState = correctionAdherenceState,
                            wardReviewedState = wardReviewedState,
                            homeworkDoneState = homeworkDoneState,
                            tilawahIssuesState = tilawahIssuesState,
                        )
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) {
                                RecitationCounter("الأخطاء", mistakeValue, { mistakes = (mistakeValue - 1).coerceAtLeast(mushafSession.totals().mistakes).toString() }, { mistakes = (mistakeValue + 1).toString() }, canDecrease = mistakeValue > mushafSession.totals().mistakes)
                            }
                            Box(Modifier.weight(1f)) {
                                RecitationCounter("التلقين", promptValue, { prompts = (promptValue - 1).coerceAtLeast(mushafSession.totals().prompts).toString() }, { prompts = (promptValue + 1).toString() }, canDecrease = promptValue > mushafSession.totals().prompts)
                            }
                        }
                        if (promptValue > 0) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Default.RecordVoiceOver, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    Text(
                                        "كل تلقين بربع خطأ · مجموع الخصم بالأخطاء ${digits(SafetyScoring.penaltyUnits(mistakeValue, promptValue))}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    )
                                }
                            }
                        }
                    }

                    // Merged teacher note field inside Step 2
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text("ملاحظة المحفظ (اختياري)") },
                            leadingIcon = { Icon(Icons.Default.EditNote, contentDescription = null) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                            minLines = 1,
                            maxLines = 3,
                        )
                    }
                }
            }

            // Fixed bottom dock: pinned auto-evaluation strip (Step 2) + action buttons (zero clipping / shift)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (currentStep == 1) {
                        val isRepeat = effectiveEvaluation == "repeat"
                        Surface(
                            color = if (isRepeat) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isRepeat) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        imageVector = if (isRepeat) Icons.Default.WarningAmber else Icons.Default.Verified,
                                        contentDescription = null,
                                        tint = if (isRepeat) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column {
                                        Text(
                                            text = if (isTilawah) "التقييم العام للتلاوة" else "تقييم تلقائي",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        com.mohammedsamir.halaqati.ui.components.SpatialScoreText(recitationEvaluationAr(effectiveEvaluation))
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (isTilawah) "النتيجة" else "السلامة",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    com.mohammedsamir.halaqati.ui.components.SpatialScoreText("${plainNumber(effectiveSafety)}%")
                                }
                            }
                        }
                    }

                    if (memoryRestored) {
                        Text(
                            text = "استُعيدت مسودة المصحف من هذا الجهاز",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { closeKeepingDraft() },
                            enabled = !saving,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.weight(if (isTilawah && !legacyTilawah) 1f else 0.85f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) { Text(if (isTilawah && !legacyTilawah) "حفظ مسودة" else "إلغاء", maxLines = 1, softWrap = false) }
                        if (currentStep < 1) Button(
                            onClick = { rawStep = 1 },
                            enabled = !saving,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1.4f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                        ) { Text("التالي", fontWeight = FontWeight.Bold) } else Button(
                            enabled = memoryReady && !saving && !unsupportedMushaf && pageValue > 0.0 && (!isTilawah || legacyTilawah || (wardReviewed != null && !previousLoading && (!previousUnavailable || previousAcknowledged) && (previousIssues.isEmpty() || correctionAdherence != null) && draftReady)),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1.4f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                            onClick = {
                        saving = true
                        error = null
                        scope.launch {
                            try {
                                if (onlyNote && existing != null) {
                                    draftMutex.withLock {
                                        withContext(Dispatchers.IO) {
                                            val owner = requireNotNull(draftOwner)
                                            if (note != existing.teacherNote.orEmpty())
                                                AppGraph.repo.saveMushafNote(owner,session.id,student.id,existing.id,note.trim())
                                            memoryKey?.let { AppGraph.cache.invalidate(owner,it) }
                                        }
                                        memoryClosed = true
                                    }
                                    onSaved(existing.id)
                                    return@launch
                                }
                                require(!unsupportedMushaf) { "حدّث التطبيق لقراءة صيغة علامات المصحف الجديدة" }
                                if (!isTilawah) {
                                    val tally = mushafSession.totals()
                                    require(mistakeValue >= tally.mistakes && promptValue >= tally.prompts) { "العدادات أقل من العلامات المحفوظة" }
                                }
                                if (existing == null && SessionWorkflowRules.usesRecitationTools(session.type))
                                    require(SessionWorkflowRules.matchesStudentRecitation(session.type, resolvedActivityType, com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(student.track))) { "نوع التسميع لا يطابق نوع الجلسة" }
                                val startPage = start.toIntOrNull()
                                val endPage = end.toIntOrNull()
                                if (startPage != null && startPage !in 1..604) error("صفحة البداية يجب أن تكون بين 1 و604")
                                if (endPage != null && endPage !in 1..604) error("صفحة النهاية يجب أن تكون بين 1 و604")
                                val authoritativeQuranRange = selectedQuranRange ?: manualPageRange ?: runCatching {
                                    if (effectiveQcfLineKeys.isEmpty() && startPage != null && endPage != null) {
                                        QuranCore.engine().calculate(
                                            QuranRangeRequest(
                                                track = student.track,
                                                activityType = resolvedActivityType,
                                                selection = QuranSelection.Pages(startPage, endPage),
                                            ),
                                        )
                                    } else null
                                }.getOrElse { throw it }
                                val authoritativeQcfLineKeys = authoritativeQuranRange?.qcfLineKeys ?: effectiveQcfLineKeys
                                val preservingOriginal = existing != null && authoritativeQuranRange == null && existing.qcfLineKeys == authoritativeQcfLineKeys
                                if (!isTilawah && (marksTouched || mushafSession.marksSnapshot() != initialMarks || existing == null)) {
                                    require(mushafSession.marksSnapshot().all { mark ->
                                        (retainingOriginalScope && mark in initialMarks) || insideMarkedWord(mark.id, mark.page)
                                    }) { "توجد علامات خارج المقرر؛ راجع العلامات دون حذف التسميع" }
                                }
                                val authoritativePages = if (authoritativeQcfLineKeys.isNotEmpty()) authoritativeQcfLineKeys.distinct().size.toDouble() / 15.0 else pageValue
                                val savedId = draftMutex.withLock { withContext(Dispatchers.IO) {
                                    if (isTilawah && !legacyTilawah) {
                                        check(draftReady && AppGraph.repo.currentUserId() == draftOwner) { "تعذر تأكيد الحساب أو المسودة" }
                                        require(tilawahMarks.all { mark -> (retainingOriginalScope && mark in initialTilawahMarks) || insideMarkedWord(mark.wordId, mark.page) }) { "توجد علامات خارج المقرر" }
                                    }
                                    check(draftOwner != null && AppGraph.repo.currentUserId() == draftOwner) { "تغيّر الحساب" }
                                    val id = AppGraph.repo.saveRecitationForSession(
                                        RecitationDraft(
                                            studentId = student.id,
                                            sessionId = session.id,
                                            activityType = resolvedActivityType,
                                            startPage = authoritativeQuranRange?.startPage ?: startPage,
                                            endPage = authoritativeQuranRange?.endPage ?: endPage,
                                            pages = authoritativePages,
                                            mistakes = if (isTilawah) (if (legacyTilawah) lahnJali + lahnKhafi else majorErrors) else mistakeValue,
                                            prompts = if (isTilawah) 0 else promptValue,
                                            evaluation = effectiveEvaluation,
                                            notes = note.trim(),
                                            smartPlanId = smartPlanId,
                                            smartPlanPhaseId = smartPlanPhaseId,
                                            smartPlanType = smartPlanType,
                                            smartPlanDate = smartPlanDate,
                                            qcfLineKeys = authoritativeQuranRange?.qcfLineKeys ?: effectiveQcfLineKeys,
                                            inputMethod = authoritativeQuranRange?.inputMethod ?: existing?.inputMethod ?: "pages",
                                            clientId = if (isTilawah && !legacyTilawah) tilawahClientId else if (!isTilawah) memoryClient else existing?.id,
                                            startSurah = authoritativeQuranRange?.start?.surah ?: existing?.startSurah?.takeIf { preservingOriginal } ?: prefillEndpoints?.first?.surah,
                                            startAyah = authoritativeQuranRange?.start?.ayah ?: existing?.startAyah?.takeIf { preservingOriginal } ?: prefillEndpoints?.first?.ayah,
                                            endSurah = authoritativeQuranRange?.end?.surah ?: existing?.endSurah?.takeIf { preservingOriginal } ?: prefillEndpoints?.second?.surah,
                                            endAyah = authoritativeQuranRange?.end?.ayah ?: existing?.endAyah?.takeIf { preservingOriginal } ?: prefillEndpoints?.second?.ayah,
                                            ayahsCount = authoritativeQuranRange?.ayahCount ?: existing?.ayahsCount?.takeIf { preservingOriginal } ?: 0,
                                            surahsCount = authoritativeQuranRange?.surahCount ?: existing?.surahsCount?.takeIf { preservingOriginal } ?: 0,
                                            selectedSurahs = authoritativeQuranRange?.selectedSurahs ?: existing?.selectedSurahs?.takeIf { preservingOriginal }.orEmpty(),
                                            selectedJuz = authoritativeQuranRange?.selectedJuz ?: existing?.selectedJuz?.takeIf { preservingOriginal }.orEmpty(),
                                            traversalDirection = authoritativeQuranRange?.resolvedTraversal?.name ?: if (preservingOriginal) existing?.traversalDirection else "EXPLICIT_SEGMENTS".takeIf { authoritativeQcfLineKeys.isNotEmpty() },
                                            quranSegments = authoritativeQuranRange?.orderedSegments?.map { it.compactKey() } ?: existing?.quranSegments?.takeIf { preservingOriginal }.orEmpty(),
                                            tilawahAssessment = if (isTilawah && legacyTilawah) JSONObject(existingTilawah?.toString() ?: "{}")
                                                .put("version", 1)
                                                .put("riwayah", tilawahRiwayah)
                                                .put("lahn_jali", lahnJali)
                                                .put("lahn_khafi", lahnKhafi)
                                                .put("makharij", makharijRating)
                                                .put("tajweed", tajweedRating)
                                                .put("waqf_ibtida", waqfRating)
                                                .put("fluency", fluencyRating)
                                                .put("issue_keys", org.json.JSONArray(tilawahIssues.sorted()))
                                                .put("overall_score", kotlin.math.round(tilawahScore * 10.0) / 10.0)
                                                .put("manual_teacher_assessment", true)
                                            else if (isTilawah) JSONObject(existingTilawah?.toString() ?: "{}")
                                                .put("version", 2)
                                                .put("revision", java.util.UUID.randomUUID().toString())
                                                .put("base_revision", baseTilawahRevision ?: JSONObject.NULL)
                                                .put("riwayah", "hafs")
                                                .put("lahn_jali", majorErrors)
                                                .put("lahn_khafi", markedMinorCount)
                                                .put("jali_words", totalJaliWords)
                                                .put("jali_letters", totalJaliLetters)
                                                .put("jali_harakat", totalJaliHarakat)
                                                .put("manual_jali_words", jaliWords)
                                                .put("manual_jali_letters", jaliLetters)
                                                .put("manual_jali_harakat", jaliHarakat)
                                                .put("marks", TilawahMarkJson.encode(tilawahMarks, tilawahMarkOriginal))
                                                .put("makharij", makharijRating)
                                                .put("tajweed", tajweedRating)
                                                .put("waqf_ibtida", waqfRating)
                                                .put("ward_reviewed", wardReviewed == true)
                                                .put("homework_done", homeworkDone ?: JSONObject.NULL)
                                                .put("correction_adherence", correctionAdherence.takeIf { previousIssues.isNotEmpty() } ?: JSONObject.NULL)
                                                .put("previous_lookup_status", if (previousUnavailable) "unavailable" else "available")
                                                .put("previous_issue_keys", org.json.JSONArray(previousIssues.sorted()))
                                                .put("previous_record_id", previousRecordId ?: JSONObject.NULL)
                                                .put("previous_marks", TilawahMarkJson.encode(previousMarks))
                                                .put("followed_refs", org.json.JSONArray(followedRefs.sorted()))
                                                .put("manual_issue_keys", org.json.JSONArray(tilawahIssues.sorted()))
                                                .put("issue_keys", org.json.JSONArray((tilawahIssues + tilawahMarks.filterNot { it.corrected }.map { it.category.key }).sorted()))
                                                .put("overall_score", kotlin.math.round(tilawahScore * 10.0) / 10.0)
                                                .put("manual_teacher_assessment", true)
                                            else null,
                                            overLimitPages = if (isTilawah) emptyList() else overLimitPages,
                                            createdAt = existing?.createdAt,
                                            mushafMarks = if (!isTilawah && (originalMushafPayload != null || marksTouched || !mushafSession.isEmpty))
                                                com.mohammedsamir.halaqati.quran.MushafMarkJson.encode(mushafSession.marksSnapshot(), originalMushafPayload, memoryRevision)
                                            else null,
                                        ),
                                        session = session,
                                        isNew = existing == null,
                                    )
                                    if (memoryKey != null) {
                                        memoryClosed = true
                                        AppGraph.cache.invalidate(draftOwner,memoryKey)
                                    }
                                    // The durable existing outbox owns the complete record now. Clearing a
                                    // local draft is best effort; the stable client id makes retry idempotent.
                                    if (isTilawah && !legacyTilawah && draftOwner != null && tilawahDraftKey != null)
                                        runCatching { AppGraph.cache.invalidate(draftOwner, tilawahDraftKey) }
                                    id
                                } }
                                onSaved(savedId)
                            } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
                                error = e.message ?: "تعذر حفظ التسميع"
                            } finally { saving = false }
                        }
                    },
                ) {
                    Icon(Icons.Default.Save, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (saving) "جارٍ الحفظ…" else if (existing == null) "حفظ التسميع" else "حفظ التعديل")
                }
            }
                }
            }
        }
    }
    }

    if (showQuranPicker) {
        QuranRangePickerDialog(
            initialStartPage = start.toIntOrNull(),
            initialEndPage = end.toIntOrNull(),
            initialStartSurah = selectedQuranRange?.start?.surah ?: prefillEndpoints?.first?.surah,
            initialStartAyah = selectedQuranRange?.start?.ayah ?: prefillEndpoints?.first?.ayah,
            initialEndSurah = selectedQuranRange?.end?.surah ?: prefillEndpoints?.second?.surah,
            initialEndAyah = selectedQuranRange?.end?.ayah ?: prefillEndpoints?.second?.ayah,
            track = student.track,
            activityType = resolvedActivityType,
            onDismiss = { showQuranPicker = false },
            onConfirm = { selected ->

                val currentRange = selectedQuranRange ?: manualPageRange
                val same = currentRange != null &&
                    currentRange.orderedSegments == selected.orderedSegments &&
                    currentRange.qcfLineKeys == selected.qcfLineKeys &&
                    currentRange.startPage == selected.startPage && currentRange.endPage == selected.endPage
                showQuranPicker = false
                val apply: () -> Unit = {
                    if (!same) {
                        if (isTilawah) { mushafEpoch++; mushafTick++ }
                        else resetRangeMarks(clearManual = false)
                    }
                    selectedQuranRange = selected
                    effectiveQcfLineKeys = selected.qcfLineKeys
                    start = selected.startPage?.toString().orEmpty()
                    end = selected.endPage?.toString().orEmpty()
                    pages = plainNumber(selected.exactPages)
                    if (!same && !isTilawah) writeMemoryDraft(discard = true)
                }
                if (!same) changeRange(apply) else apply()
            },
        )
    }
    pendingRangeChange?.let { apply ->
        HalaqatiAlertDialog(
            onDismissRequest = { pendingRangeChange = null },
            title = { Text("تغيير نوع التسميع أو المقرر؟") },
            text = { Text("ستُزال علامات المقرر السابق وتُضبط العدادات المرتبطة بها. يمكنك متابعة الرصد دون تغيير.") },
            confirmButton = { TextButton(onClick = { pendingRangeChange = null; apply() }) { Text("تأكيد التغيير") } },
            dismissButton = { TextButton(onClick = { pendingRangeChange = null }) { Text("إلغاء") } },
        )
    }
    if (confirmDiscard) {
        HalaqatiAlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("تجاهل التعديلات غير المحفوظة؟") },
            text = { Text("ستفقد المدخلات التي لم تُحفظ بعد.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; if (memoryKey != null && (memoryReady || memoryConflict)) writeMemoryDraft(discard = true, exit = true) else close() }) { Text("خروج دون حفظ") } },
            dismissButton = { Row {
                if (memoryReady && memoryKey != null) TextButton(onClick = { confirmDiscard = false; writeMemoryDraft(exit=true) }) { Text("حفظ مسودة") }
                TextButton(onClick = { confirmDiscard = false }) { Text("متابعة الرصد") } } },
        )
    }
    if (showStudentFollowup) StudentMushafFollowup(student.id, session.halaqaId) { showStudentFollowup = false }
    if (showMushaf) {
        com.mohammedsamir.halaqati.ui.screens.MushafMarkingDialog(
            session = mushafSession,
            rangeStartPage = mushafRangeStartPage,
            rangeEndPage = selectedQuranRange?.endPage ?: end.toIntOrNull(),
            counters = { if (isTilawah) majorErrors to markedMinorCount else mistakeValue to promptValue },
            score = { MushafScore(effectiveSafety, recitationEvaluationAr(effectiveEvaluation), pageValue) },
            wordAllowed = ::insideMarkedWord,
            inRange = { s, a, pg ->
                insideMushafRange(s, a, pg)
            },
            onMark = { dm, dp ->
                mistakes = ((mistakes.toIntOrNull() ?: 0) + dm).coerceAtLeast(0).toString()
                prompts = ((prompts.toIntOrNull() ?: 0) + dp).coerceAtLeast(0).toString()
                mushafTick++
                if (!isTilawah) {
                    marksTouched = true
                    memoryRevision = java.util.UUID.randomUUID().toString()
                    writeMemoryDraft()
                }
            },
            onDismiss = {
                if (!isTilawah && mushafSession.marksSnapshot() != initialMarks) marksTouched = true
                showMushaf = false; mushafTick++
            },
            tilawahMarks = tilawahMarks.takeIf { isTilawah && !legacyTilawah },
            previousTilawahRefs = previousRefs,
            onTilawahMarksChange = { next ->
                check(draftReady)
                val rows = TilawahMarkJson.encode(next, tilawahMarkOriginal)
                persistForm(formPayload(next).toString())
                tilawahMarkOriginal = rows
                tilawahMarks = next
            },
        )
    }
}

@Composable
private fun TilawahAssessmentCard(
    legacyTilawah: Boolean,
    tilawahMarks: List<TilawahMark>,
    markedMinorCount: Int,
    totalJaliWords: Int,
    totalJaliLetters: Int,
    totalJaliHarakat: Int,
    previousLoading: Boolean,
    previousUnavailable: Boolean,
    existing: RecitationRow?,
    previousIssues: Set<String>,
    issueOptions: List<Pair<String, String>>,
    previousMarks: List<TilawahMark>,
    previousRefs: Map<String, String>,
    tilawahRiwayahState: MutableState<String>,
    lahnJaliState: MutableState<Int>,
    lahnKhafiState: MutableState<Int>,
    makharijRatingState: MutableState<Int>,
    tajweedRatingState: MutableState<Int>,
    waqfRatingState: MutableState<Int>,
    fluencyRatingState: MutableState<Int>,
    jaliWordsState: MutableState<Int>,
    jaliLettersState: MutableState<Int>,
    jaliHarakatState: MutableState<Int>,
    previousRetryState: MutableState<Int>,
    previousAcknowledgedState: MutableState<Boolean>,
    followedRefsState: MutableState<Set<String>>,
    correctionAdherenceState: MutableState<Int?>,
    wardReviewedState: MutableState<Boolean?>,
    homeworkDoneState: MutableState<Boolean?>,
    tilawahIssuesState: MutableState<Set<String>>,
) {
    var tilawahRiwayah by tilawahRiwayahState
    var lahnJali by lahnJaliState
    var lahnKhafi by lahnKhafiState
    var makharijRating by makharijRatingState
    var tajweedRating by tajweedRatingState
    var waqfRating by waqfRatingState
    var fluencyRating by fluencyRatingState
    var jaliWords by jaliWordsState
    var jaliLetters by jaliLettersState
    var jaliHarakat by jaliHarakatState
    var previousRetry by previousRetryState
    var previousAcknowledged by previousAcknowledgedState
    var followedRefs by followedRefsState
    var correctionAdherence by correctionAdherenceState
    var wardReviewed by wardReviewedState
    var homeworkDone by homeworkDoneState
    var tilawahIssues by tilawahIssuesState
    val cs = MaterialTheme.colorScheme
    val dark = cs.background.red * 0.299f + cs.background.green * 0.587f + cs.background.blue * 0.114f < 0.5f
    val totalJali = totalJaliWords + totalJaliLetters + totalJaliHarakat
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = cs.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(width = 1.dp, color = HalaqatiDesignColors.AntiqueGold),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HalaqatiDecoratedSheetHeader(
                title = "تقييم التلاوة",
                subtitle = "تقييم يدوي من المحفّظ؛ لا يعتمد على كشف آلي للتجويد",
                iconVector = Icons.Default.AutoStories,
                badgeText = if (legacyTilawah) {
                    "جلي: ${digits(lahnJali)} · خفي: ${digits(lahnKhafi)}"
                } else {
                    "اللحن الجلي: ${digits(totalJali)}"
                },
            )
            if (legacyTilawah) {
                Text("الرواية / القراءة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                ResponsiveChipGrid(
                    items = listOf("hafs" to "حفص عن عاصم", "warsh" to "ورش عن نافع", "qalun" to "قالون عن نافع"),
                    minItemWidth = 118.dp,
                    maxColumns = 2,
                ) { pair, itemModifier ->
                    ProFilterChip(
                        selected = tilawahRiwayah == pair.first,
                        onClick = { tilawahRiwayah = pair.first },
                        label = pair.second,
                        modifier = itemModifier.fillMaxWidth(),
                        showCheckIcon = false,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        RecitationCounter("لحن جلي", lahnJali, { lahnJali = (lahnJali - 1).coerceAtLeast(0) }, { lahnJali += 1 })
                    }
                    Box(Modifier.weight(1f)) {
                        RecitationCounter("لحن خفي", lahnKhafi, { lahnKhafi = (lahnKhafi - 1).coerceAtLeast(0) }, { lahnKhafi += 1 })
                    }
                }
                TilawahRatingRow("المخارج والصفات", makharijRating) { makharijRating = it }
                TilawahRatingRow("أحكام التجويد", tajweedRating) { tajweedRating = it }
                TilawahRatingRow("الوقف والابتداء", waqfRating) { waqfRating = it }
                TilawahRatingRow("الطلاقة والترتيل", fluencyRating) { fluencyRating = it }
            } else {
                Text(
                    text = "أخطاء اللحن الجلي (علامات المصحف + الإضافات اليدوية)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                )
                if (tilawahMarks.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(width = 1.dp, color = cs.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = cs.secondaryContainer,
                                ) {
                                    Text(
                                        text = "علامات المصحف: ${digits(tilawahMarks.size)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSecondaryContainer,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = HalaqatiDesignColors.GoldSoft,
                                ) {
                                    Text(
                                        text = "اللحن الخفي: ${digits(markedMinorCount)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = HalaqatiDesignColors.GoldCtaInk,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            Text(
                                text = "العدادات أدناه تضيف أخطاء غير معلّمة على المصحف فقط.",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(color = tilawahCategoryColor(TilawahCategory.WORD, dark), shape = CircleShape),
                        )
                        CompactTilawahCounter("الكلمات", totalJaliWords, jaliWords > 0, { jaliWords = (jaliWords - 1).coerceAtLeast(0) }, { if (jaliWords < Int.MAX_VALUE) jaliWords++ })
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(color = tilawahCategoryColor(TilawahCategory.LETTER, dark), shape = CircleShape),
                        )
                        CompactTilawahCounter("الحروف", totalJaliLetters, jaliLetters > 0, { jaliLetters = (jaliLetters - 1).coerceAtLeast(0) }, { if (jaliLetters < Int.MAX_VALUE) jaliLetters++ })
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(color = tilawahCategoryColor(TilawahCategory.HARAKAH, dark), shape = CircleShape),
                        )
                        CompactTilawahCounter("الحركات", totalJaliHarakat, jaliHarakat > 0, { jaliHarakat = (jaliHarakat - 1).coerceAtLeast(0) }, { if (jaliHarakat < Int.MAX_VALUE) jaliHarakat++ })
                    }
                }
                TilawahRatingRow("المخارج والصفات", makharijRating) { makharijRating = it }
                TilawahRatingRow("أحكام التجويد", tajweedRating) { tajweedRating = it }
                TilawahRatingRow("الوقف والابتداء", waqfRating) { waqfRating = it }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(width = 1.dp, color = cs.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "التصحيحات السابقة",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                            )
                        }
                        when {
                            previousLoading -> Text("جارٍ تحميل التصحيحات السابقة…", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            previousUnavailable -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = cs.error,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text("تعذر التحقق من التصحيحات السابقة. لا يعني ذلك عدم وجود تصحيحات.", color = cs.error, style = MaterialTheme.typography.bodySmall)
                                }
                                if (existing == null) {
                                    TextButton(onClick = { previousRetry++ }, modifier = Modifier.heightIn(min = 48.dp)) { Text("إعادة المحاولة") }
                                    ProFilterChip(previousAcknowledged, { previousAcknowledged = !previousAcknowledged }, "متابعة دون التحقق", Modifier.fillMaxWidth(), showCheckIcon = true)
                                }
                            }
                            previousIssues.isEmpty() -> Text("لم تتوفر تصحيحات سابقة في البيانات المتاحة · لا يدخل المعيار في النسبة", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            else -> {
                                Text(previousIssues.map { key -> issueOptions.firstOrNull { it.first == key }?.second ?: key }.joinToString("، "), style = MaterialTheme.typography.bodyMedium)
                                previousMarks.filterNot { it.corrected }.forEach { mark ->
                                    val ref = previousRefs[mark.markId]
                                    if (ref != null) {
                                        ProFilterChip(ref in followedRefs, { followedRefs = if (ref in followedRefs) followedRefs - ref else followedRefs + ref },
                                            "صُحح: ${mark.category.label} · ص ${mark.page} · ${mark.wordId}", Modifier.fillMaxWidth(), showCheckIcon = true)
                                    }
                                }
                                Text("مدى الالتزام بتصحيحات الشيخ السابقة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                if (correctionAdherence == null) TextButton(onClick = { correctionAdherence = 5 }, modifier = Modifier.heightIn(min = 48.dp)) { Text("بدء تقييم الالتزام") }
                                correctionAdherence?.let { rating ->
                                    TilawahRatingRow("الالتزام", rating, minValue = 0) { correctionAdherence = it }
                                }
                            }
                        }
                    }
                }
                Text("هل راجع الطالب الورد؟", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProFilterChip(wardReviewed == true, { wardReviewed = true }, "نعم", Modifier.weight(1f), showCheckIcon = true)
                    ProFilterChip(wardReviewed == false, { wardReviewed = false }, "لا", Modifier.weight(1f), showCheckIcon = true)
                }
                Text("هل حل الطالب الواجب المنوط به؟ (توثيق فقط)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProFilterChip(homeworkDone == true, { homeworkDone = true }, "نعم", Modifier.weight(1f), showCheckIcon = true)
                    ProFilterChip(homeworkDone == false, { homeworkDone = false }, "لا", Modifier.weight(1f), showCheckIcon = true)
                }
            }
            Text("مواضع تحتاج متابعة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            val tilawahIssueOptions = listOf(
                "madd" to "المدود",
                "ghunnah" to "الغنة",
                "ikhfa_idgham" to "الإخفاء والإدغام",
                "qalqalah" to "القلقلة",
                "makharij" to "المخارج",
                "waqf" to "الوقف والابتداء",
            )
            ResponsiveChipGrid(items = tilawahIssueOptions, minItemWidth = 126.dp, maxColumns = 2) { pair, itemModifier ->
                ProFilterChip(
                    selected = pair.first in tilawahIssues,
                    onClick = { tilawahIssues = if (pair.first in tilawahIssues) tilawahIssues - pair.first else tilawahIssues + pair.first },
                    label = pair.second,
                    modifier = itemModifier.fillMaxWidth(),
                    showCheckIcon = false,
                )
            }
        }
    }
}

private fun initialRecitationRange(existing: RecitationRow?, student: Student): QuranRangeResult? =
    existing?.let { row ->
    if (row.qcfLineKeys.isNotEmpty() || row.startSurah == null || row.startAyah == null || row.endSurah == null || row.endAyah == null) null
    else runCatching {
        QuranCore.engine().calculate(
            QuranRangeRequest(
                track = student.track,
                activityType = row.activityType,
                selection = QuranSelection.Ayahs(
                    com.mohammedsamir.halaqati.quran.QuranLocation(row.startSurah, row.startAyah),
                    com.mohammedsamir.halaqati.quran.QuranLocation(row.endSurah, row.endAyah),
                ),
            ),
        )
    }.getOrNull()
}

private fun initialRecitationActivity(existing: RecitationRow?, student: Student, session: SessionRow, activityTypeOverride: String?): String =
    existing?.activityType
    ?: activityTypeOverride?.let { runCatching { com.mohammedsamir.halaqati.data.TrackActivityPolicy.recitationActivityFor(student.track, it) }.getOrNull() }
    ?: when (session.type) {
    "sard" -> if (com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(student.track)) "tathbit" else "sard"
    "review" -> if (com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(student.track)) "tathbit" else "review_near"
    "test" -> "test"
    "tajweed", "tilawah" -> "tilawah"
    else -> if (com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(student.track)) "tathbit" else "new_hifz"
}

private fun initialTilawahRating(assessment: JSONObject?, key: String): Int =
    assessment?.optInt(key, 5)?.coerceIn(1, 5) ?: 5

@Composable
internal fun CompactTilawahCounter(label: String, value: Int, canDecrease: Boolean, decrement: () -> Unit, increment: () -> Unit) {
    com.mohammedsamir.halaqati.ui.components.SpatialCounter(label, value, canDecrease, decrement, increment)
}

private fun recordedActivityLabel(value: String): String = when (value) {
    "tathbit" -> "تثبيت"
    "new_hifz" -> "حفظ جديد"
    "review_near" -> "مراجعة قريبة"
    "review_far" -> "مراجعة بعيدة"
    "sard" -> "سرد"
    "tilawah" -> "تلاوة"
    "test" -> "اختبار"
    else -> value
}
