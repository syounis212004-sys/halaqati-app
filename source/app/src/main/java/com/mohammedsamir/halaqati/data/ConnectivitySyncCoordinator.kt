package com.mohammedsamir.halaqati.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import com.mohammedsamir.halaqati.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * RC8.6 connectivity bridge.
 *
 * WorkManager remains the durability fallback, but a 15 minute worker is not acceptable for the
 * foreground experience. This observer listens for a validated network (or an unvalidated network
 * with recent real Supabase reachability) and flushes the outbox as soon as connectivity comes back.
 * The epoch lets Compose/ViewModels refresh only after a completed synchronization instead of
 * requiring an app restart.
 */
class ConnectivitySyncCoordinator(
    context: Context,
    private val scope: CoroutineScope,
    private val syncAction: suspend () -> Unit,
) {
    companion object {
        const val REACHABILITY_TTL_MS = 90_000L
        const val PROBE_THROTTLE_MS = 5_000L
        private const val ON_LOST_DEBOUNCE_MS = 350L
        private const val FOREGROUND_RECHECK_MS = 1_500L
        private val lastServerReachableAtMs = AtomicLong(0L)
        @Volatile private var activeInstance: ConnectivitySyncCoordinator? = null

        fun markServerReachable(nowMs: Long = System.currentTimeMillis()) {
            lastServerReachableAtMs.set(nowMs)
            activeInstance?.onReachabilityConfirmed()
        }

        fun isServerRecentlyReachable(nowMs: Long = System.currentTimeMillis()): Boolean {
            val last = lastServerReachableAtMs.get()
            return last > 0L && (nowMs - last) in 0L..REACHABILITY_TTL_MS
        }
    }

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
    private val probing = AtomicBoolean(false)
    private val lastProbeAtMs = AtomicLong(0L)
    private var delayedJob: Job? = null
    private var retryJob: Job? = null
    private var onLostJob: Job? = null
    private var foregroundRecheckJob: Job? = null
    private val retryAttempt = java.util.concurrent.atomic.AtomicInteger(0)

    private fun hasInternetTransport(): Boolean {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun validated(): Boolean {
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun isEffectivelyOnline(): Boolean {
        if (validated()) return true
        return hasInternetTransport() && isServerRecentlyReachable()
    }

    private fun onReachabilityConfirmed() {
        if (!hasInternetTransport()) return
        onLostJob?.cancel()
        val wasOnline = _online.value
        _online.value = true
        if (!wasOnline && foregroundReady.get()) {
            requestImmediateSync(immediate = true)
        }
    }

    fun probeReachabilityIfNeeded(force: Boolean = false) {
        if (!hasInternetTransport()) return
        if (!force && validated()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastProbeAtMs.get() < PROBE_THROTTLE_MS) return
        if (!probing.compareAndSet(false, true)) return
        lastProbeAtMs.set(now)
        scope.launch(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
                if (baseUrl.isBlank()) return@launch
                conn = (URL(baseUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 3_000
                    readTimeout = 3_000
                    instanceFollowRedirects = false
                    useCaches = false
                }
                val code = conn.responseCode
                if (code in 200..499) {
                    markServerReachable()
                }
            } catch (_: Exception) {
                // Probe is best-effort; keep existing state when transport is still unvalidated.
            } finally {
                conn?.disconnect()
                probing.set(false)
            }
        }
    }

    private fun updateAndMaybeSync(force: Boolean = false) {
        onLostJob?.cancel()
        val nowOnline = isEffectivelyOnline()
        val wasOnline = _online.value
        _online.value = nowOnline
        if (!nowOnline && hasInternetTransport()) {
            probeReachabilityIfNeeded(force = force)
            return
        }
        if (!nowOnline || !foregroundReady.get()) return
        if (!force && wasOnline && System.currentTimeMillis() - lastAttemptAt.get() < 1_500L) return
        requestImmediateSync(immediate = force || !wasOnline)
    }

    fun requestImmediateSync(immediate: Boolean = false, forceProbe: Boolean = false) {
        if (!isEffectivelyOnline()) {
            if (hasInternetTransport()) {
                probeReachabilityIfNeeded(force = forceProbe)
                if (!forceProbe) return
            } else {
                _online.value = false
                return
            }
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
                _online.value = isEffectivelyOnline()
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
        override fun onAvailable(network: Network) {
            onLostJob?.cancel()
            updateAndMaybeSync()
        }

        override fun onLost(network: Network) {
            onLostJob?.cancel()
            onLostJob = scope.launch(Dispatchers.IO) {
                delay(ON_LOST_DEBOUNCE_MS)
                when {
                    validated() -> updateAndMaybeSync()
                    !hasInternetTransport() -> _online.value = false
                    isServerRecentlyReachable() -> _online.value = true
                    else -> {
                        _online.value = false
                        probeReachabilityIfNeeded()
                    }
                }
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isValidated = hasInternet && networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            when {
                isValidated -> updateAndMaybeSync()
                hasInternet && isServerRecentlyReachable() -> {
                    onLostJob?.cancel()
                    _online.value = true
                }
                hasInternet -> {
                    _online.value = isEffectivelyOnline()
                    probeReachabilityIfNeeded()
                }
                else -> _online.value = false
            }
        }
    }

    fun start() {
        activeInstance = this
        _online.value = isEffectivelyOnline()
        if (!_online.value && hasInternetTransport()) {
            probeReachabilityIfNeeded()
        }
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
                if (foregroundReady.get() && isEffectivelyOnline() && AppGraph.repo.loggedIn()) {
                    runCatching { AppGraph.repo.profileStrictRefresh() }
                }
            }
        }
        updateAndMaybeSync(force = true)
        foregroundRecheckJob?.cancel()
        foregroundRecheckJob = scope.launch(Dispatchers.IO) {
            delay(FOREGROUND_RECHECK_MS)
            if (foregroundReady.get() && !_online.value && hasInternetTransport()) {
                probeReachabilityIfNeeded(force = true)
            }
        }
    }

    fun onForegroundStopped() {
        foregroundReady.set(false)
        accessMonitor?.cancel()
        foregroundRecheckJob?.cancel()
    }

    fun stop() {
        onLostJob?.cancel()
        foregroundRecheckJob?.cancel()
        if (activeInstance === this) activeInstance = null
        runCatching { cm.unregisterNetworkCallback(callback) }
    }
}
