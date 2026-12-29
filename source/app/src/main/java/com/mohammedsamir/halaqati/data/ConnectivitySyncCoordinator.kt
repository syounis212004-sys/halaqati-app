package com.mohammedsamir.halaqati.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * RC8.6 connectivity bridge.
 *
 * WorkManager remains the durability fallback, but a 15 minute worker is not acceptable for the
 * foreground experience. This observer listens for a validated network and flushes the outbox as
 * soon as connectivity comes back. The epoch lets Compose/ViewModels refresh only after a completed
 * synchronization instead of requiring an app restart.
 */
class ConnectivitySyncCoordinator(
    context: Context,
    private val scope: CoroutineScope,
    private val syncAction: suspend () -> Unit,
) {
    private val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private val _syncEpoch = MutableStateFlow(0L)
    val syncEpoch: StateFlow<Long> = _syncEpoch.asStateFlow()

    private val syncing = AtomicBoolean(false)
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val foregroundReady = AtomicBoolean(false)
    private val lastAttemptAt = AtomicLong(0L)
    private var delayedJob: Job? = null
    private var retryJob: Job? = null
    private val retryAttempt = java.util.concurrent.atomic.AtomicInteger(0)

    private fun validated(): Boolean {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun updateAndMaybeSync(force: Boolean = false) {
        val nowOnline = validated()
        val wasOnline = _online.value
        _online.value = nowOnline
        if (!nowOnline || !foregroundReady.get()) return
        if (!force && wasOnline && System.currentTimeMillis() - lastAttemptAt.get() < 1_500L) return
        requestImmediateSync(immediate = force || !wasOnline)
    }

    fun requestImmediateSync(immediate: Boolean = false) {
        if (!validated()) {
            _online.value = false
            return
        }
        if (!syncing.compareAndSet(false, true)) return
        _running.value = true
        _error.value = null
        lastAttemptAt.set(System.currentTimeMillis())
        delayedJob?.cancel()
        delayedJob = scope.launch(Dispatchers.IO) {
            try {
                // Skip settle delay when Android already validated the transition from offline to online.
                if (!immediate) delay(180)
                syncAction()
                retryAttempt.set(0)
                retryJob?.cancel()
                _syncEpoch.value = _syncEpoch.value + 1L
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = "تعذر إكمال المزامنة الآن؛ ستتم إعادة المحاولة تلقائيًا"
                scheduleRetry()
            } finally {
                _online.value = validated()
                _running.value = false
                syncing.set(false)
            }
        }
    }

    /** One try after reconnect is not enough (DNS/token not ready yet): retry with backoff, then leave it to the periodic worker. */
    private fun scheduleRetry() {
        val delayMs = SyncRetryPolicy.delayMs(retryAttempt.getAndIncrement()) ?: return
        retryJob?.cancel()
        retryJob = scope.launch(Dispatchers.IO) {
            delay(delayMs)
            requestImmediateSync()
        }
    }

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = updateAndMaybeSync()
        override fun onLost(network: Network) { _online.value = validated() }
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val usable = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (usable) updateAndMaybeSync() else _online.value = validated()
        }
    }

    fun start() {
        _online.value = validated()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(callback)
            } else {
                cm.registerNetworkCallback(
                    NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
                    callback,
                )
            }
        }
        // Do not launch a full account sync from Application.onCreate(). Android recommends
        // keeping process startup light; the foreground Activity arms immediate synchronization.
    }

    private var accessMonitor: Job? = null

    fun onForegroundReady() {
        foregroundReady.set(true)
        accessMonitor?.cancel()
        accessMonitor = scope.launch(Dispatchers.IO) {
            while (foregroundReady.get()) {
                delay(60_000)
                if (foregroundReady.get() && validated() && AppGraph.repo.loggedIn()) {
                    runCatching { AppGraph.repo.profileStrictRefresh() }
                }
            }
        }
        updateAndMaybeSync(force = true)
    }

    fun onForegroundStopped() {
        foregroundReady.set(false)
        accessMonitor?.cancel()
    }

    fun stop() { runCatching { cm.unregisterNetworkCallback(callback) } }
}
