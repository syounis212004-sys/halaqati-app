package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2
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
    data class Ready(val draft: LiveReportDraft, val model: String) : Generation
}

/** One in-memory result per mounted scope. No Activity, WebView or draft in saved state. */
internal class ReportGenerationViewModel : ViewModel() {
    private var active by mutableStateOf<StudioSettings?>(null)
    private var state by mutableStateOf<Generation>(Generation.Editing)
    private var job: Job? = null
    // One draft retained only while editing this mounted request. Never shared across scopes.
    private var editing: Pair<StudioSettings, Generation.Ready>? = null
    private var orphan: Job? = null
    // A cancelled blocking network call can still be unwinding when the user retries.
    private val singleFlight = Mutex()

    fun stateFor(settings: StudioSettings) = if (settings == active) state else Generation.Editing

    fun attach(settings: StudioSettings) {
        orphan?.cancel()
        if (editing?.first?.request != settings.request) editing = null
        if (active != null && active != settings) reset()
    }

    fun detach(rotating: Boolean) {
        if (!rotating) reset()
        else orphan = viewModelScope.launch {
            delay(15_000) // the same lazy item may no longer be visible after rotation
            reset()
        }
    }

    fun fail(expected: Generation.Ready) {
        if (state === expected) state = Generation.Failed
    }

    fun edit() {
        val finished = state as? Generation.Ready ?: return
        editing = checkNotNull(active) to finished
        state = Generation.Editing
        active = null
    }

    fun reset() {
        editing = null
        job?.cancel()
        active = null
        state = Generation.Editing
    }

    fun generate(settings: StudioSettings, read: suspend () -> LiveReportDraft,
                 build: (LiveReportDraft) -> String, valid: () -> Boolean,
                 revalidate: ((LiveReportDraft) -> Boolean)? = null) {
        if (active == settings && (state == Generation.Loading || state is Generation.Ready)) return
        val previous = editing?.takeIf { it.first.request == settings.request && revalidate != null }
        reset()
        active = settings
        state = Generation.Loading
        job = viewModelScope.launch {
            try {
                singleFlight.withLock {
                    ensureActive()
                    check(valid())
                    val draft = withContext(Dispatchers.IO) {
                        if (previous == null) read() else previous.second.draft.also {
                            // Revalidation performs one fresh, fully authorized read and compares
                            // the source. Never fall back to a cached draft after a mismatch.
                            check(requireNotNull(revalidate)(it))
                        }
                    }
                    check(valid() && draft.mutationEpoch == settings.request.epoch)
                    val model = if (previous != null && previous.first.columns == settings.columns)
                        previous.second.model
                    else withContext(Dispatchers.Default) {
                        android.os.Trace.beginSection("ReportStudio.model")
                        try { build(draft) } finally { android.os.Trace.endSection() }
                    }
                    ensureActive()
                    check(valid())
                    state = Generation.Ready(draft, model)
                }
            } catch (cancel: CancellationException) {
                if (isActive) reset()
                throw cancel
            } catch (_: Exception) {
                if (isActive) state = Generation.Failed
            }
        }
    }
}
