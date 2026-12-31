package com.mohammedsamir.halaqati.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Account-scoped in-memory snapshot cache with TTL staleness checks and optional JSON disk persistence.
 * Pure JVM safe: `AppGraph` is only touched by the default JSON reader/writer lambdas.
 */
object AccountSnapshotStore {
    const val DEFAULT_TTL_MS: Long = 5L * 60L * 1000L
    private const val DISK_KEY_PREFIX = "snapshot:"

    data class Entry<T>(
        val value: T,
        val savedAtMs: Long,
        val ttlMs: Long,
    )

    private val entries = ConcurrentHashMap<String, Entry<Any>>()

    private fun scopedKey(ownerId: String, key: String): String? {
        val cleanOwner = ownerId.trim()
        val cleanKey = key.trim()
        if (cleanOwner.isEmpty() || cleanKey.isEmpty()) return null
        return "$cleanOwner::$cleanKey"
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> get(ownerId: String, key: String): T? {
        val fullKey = scopedKey(ownerId, key) ?: return null
        val entry = entries[fullKey] ?: return null
        return entry.value as? T
    }

    fun <T : Any> put(
        ownerId: String,
        key: String,
        value: T,
        ttlMs: Long = DEFAULT_TTL_MS,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val fullKey = scopedKey(ownerId, key) ?: return
        entries[fullKey] = Entry(
            value = value,
            savedAtMs = nowMs,
            ttlMs = ttlMs,
        )
    }

    fun isStale(
        ownerId: String,
        key: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val fullKey = scopedKey(ownerId, key) ?: return true
        val entry = entries[fullKey] ?: return true
        if (entry.ttlMs <= 0L) return true
        return (nowMs - entry.savedAtMs) >= entry.ttlMs
    }

    fun clearOwner(ownerId: String) {
        val cleanOwner = ownerId.trim()
        if (cleanOwner.isEmpty()) return
        val prefix = "$cleanOwner::"
        val iterator = entries.keys.iterator()
        while (iterator.hasNext()) {
            val k = iterator.next()
            if (k.startsWith(prefix)) {
                entries.remove(k)
            }
        }
    }

    fun clearAll() {
        entries.clear()
    }

    fun getJson(
        ownerId: String,
        key: String,
        reader: (owner: String, cacheKey: String) -> String? = ::defaultJsonReader,
    ): String? {
        val cleanOwner = ownerId.trim()
        val cleanKey = key.trim()
        if (cleanOwner.isEmpty() || cleanKey.isEmpty()) return null
        return runCatching { reader(cleanOwner, DISK_KEY_PREFIX + cleanKey) }.getOrNull()
    }

    fun putJson(
        ownerId: String,
        key: String,
        json: String,
        writer: (owner: String, cacheKey: String, payload: String) -> Unit = ::defaultJsonWriter,
    ) {
        val cleanOwner = ownerId.trim()
        val cleanKey = key.trim()
        if (cleanOwner.isEmpty() || cleanKey.isEmpty() || json.isBlank()) return
        runCatching { writer(cleanOwner, DISK_KEY_PREFIX + cleanKey, json) }
    }

    private fun defaultJsonReader(owner: String, cacheKey: String): String? =
        runCatching { AppGraph.repo.cache.get(owner, cacheKey) }.getOrNull()

    private fun defaultJsonWriter(owner: String, cacheKey: String, payload: String) {
        runCatching { AppGraph.repo.cache.put(owner, cacheKey, payload) }
    }
}
