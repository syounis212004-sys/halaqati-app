package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class StudioGenerationRequest(
    val account: String, val scope: String, val name: String, val from: String, val to: String,
    val type: ReportTypeV2, val refresh: Int, val epoch: Long, val student: String?,
    val track: String, val session: String, val audience: Set<String> = emptySet(),
)

internal data class StudioSettings(
    val request: StudioGenerationRequest, val columns: MonthlyColumnsV2, val style: LivePremiumStyle,
    val compact: Boolean, val economic: Boolean, val paged: Boolean, val landscape: Boolean,
)

internal sealed interface Generation {
    data object Editing : Generation
    data object Loading : Generation
    data object Failed : Generation
    data class Ready(val draft: LiveReportDraft, val model: String,
                     val pdf: LivePremiumImageV2.PreviewPdf = LivePremiumImageV2.PreviewPdf(),
                     val verifiedModel:LivePremiumModelV2.Verified?=null) : Generation
}

/** One bounded entry for the signed-in shell, never an authorization decision or disk cache. Main thread only. */
internal class ReportReuseCache {
    private var entry: Pair<StudioSettings, Generation.Ready>? = null
    fun take(request: StudioGenerationRequest): Pair<StudioSettings, Generation.Ready>? =
        entry?.takeIf { it.first.request == request }.also { entry = null }
    fun discardIfDifferent(request: StudioGenerationRequest) {
        if (entry?.first?.request != request) clear()
    }
    fun store(settings: StudioSettings, ready: Generation.Ready) {
        // The existing model and evidence limits bound one entry; PDF bytes have a separate cap.
        val previous = entry
        entry = settings to ready
        if (previous != null && previous.second.pdf !== ready.pdf) {
            LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
        }
    }
    fun clear() {
        val hadEntry = entry != null
        entry = null
        if (hadEntry) LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
    }
}
internal val LocalReportReuseCache = compositionLocalOf<ReportReuseCache?> { null }

/** No Activity, WebView or draft in saved state. Reuse requires a fresh authorized comparison. */
internal class ReportGenerationViewModel : ViewModel() {
    private var active by mutableStateOf<StudioSettings?>(null)
    private var state by mutableStateOf<Generation>(Generation.Editing)
    // Separate from Generation.Loading so existing equality checks stay unchanged.
    private var progressLabel by mutableStateOf("")
    private var job: Job? = null
    private val localCache = ReportReuseCache()
    private var cache = localCache
    private var orphan: Job? = null
    // A cancelled blocking network call can still be unwinding when the user retries.
    private val singleFlight = Mutex()

    fun stateFor(settings: StudioSettings) = if (settings == active) state else Generation.Editing
    fun progressFor(settings: StudioSettings) =
        if (settings == active && state == Generation.Loading) progressLabel else ""

    fun attach(settings: StudioSettings, sharedCache: ReportReuseCache? = null) {
        orphan?.cancel()
        val next = sharedCache ?: localCache
        if (next !== cache) {
            clearUi()
            cache = next
        }
        if (active != null && active != settings) clearUi()
        cache.discardIfDifferent(settings.request)
    }

    fun detach(rotating: Boolean) {
        if (!rotating) {
            clearUi()
            LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
        } else orphan = viewModelScope.launch {
            delay(15_000) // the same lazy item may no longer be visible after rotation
            clearUi()
            LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
        }
    }

    fun fail(expected: Generation.Ready) {
        if (state === expected) {
            cache.clear()
            LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
            progressLabel = ""
            state = Generation.Failed
        }
    }

    fun edit() {
        if (state !is Generation.Ready) return
        progressLabel = ""
        state = Generation.Editing
        active = null
    }

    private fun clearUi() {
        job?.cancel()
        active = null
        progressLabel = ""
        state = Generation.Editing
    }

    fun reset() {
        cache.clear()
        clearUi()
        LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
    }

    override fun onCleared() {
        orphan?.cancel()
        job?.cancel()
        localCache.clear()
        LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
        super.onCleared()
    }

    fun generate(settings: StudioSettings, read: suspend () -> LiveReportDraft,
                 build: (LiveReportDraft) -> String, valid: () -> Boolean,
                 revalidate: ((LiveReportDraft) -> Boolean)? = null,
                 verifiedBuild:((LiveReportDraft)->LivePremiumModelV2.Verified)?=null) {
        if (active == settings && (state == Generation.Loading || state is Generation.Ready)) return
        val targetCache = cache
        val previous = targetCache.take(settings.request)?.takeIf { revalidate != null }
        clearUi()
        active = settings
        progressLabel = if (previous == null) "جارٍ جلب البيانات…" else "جارٍ التحقق من البيانات…"
        state = Generation.Loading
        job = viewModelScope.launch {
            try {
                singleFlight.withLock {
                    ensureActive()
                    check(valid())
                    val draft = withContext(Dispatchers.IO) {
                        if (previous == null) read() else previous.second.draft.also {
                            // Revalidation compares a fresh authorized proof or the legacy full read.
                            // Never fall back to a cached draft after a mismatch.
                            check(requireNotNull(revalidate)(it))
                        }
                    }
                    check(valid() && draft.mutationEpoch == settings.request.epoch)
                    val ready = if (previous != null && previous.first.columns == settings.columns)
                        previous.second
                    else {
                        progressLabel = "جارٍ تجهيز الصفحات…"
                        withContext(Dispatchers.Default) {
                            android.os.Trace.beginSection("ReportStudio.model")
                            try {
                                val verified=verifiedBuild?.invoke(draft)
                                Generation.Ready(draft,verified?.model ?: build(draft),verifiedModel=verified)
                            } finally { android.os.Trace.endSection() }
                        }
                    }
                    ensureActive()
                    check(valid() && cache === targetCache)
                    targetCache.store(settings, ready)
                    progressLabel = ""
                    state = ready
                }
            } catch (cancel: CancellationException) {
                if (isActive) reset()
                throw cancel
            } catch (_: Exception) {
                if (isActive) {
                    progressLabel = ""
                    state = Generation.Failed
                }
            }
        }
    }
}
