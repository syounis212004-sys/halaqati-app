package com.mohammedsamir.halaqati.data

// The database implementation lives in :offline-db; its API and package stay stable.
import com.mohammedsamir.halaqati.data.HalaqatiOfflineDatabase

import java.time.Duration
import java.time.Instant

/** Account-scoped Room cache. Authentication secrets are never stored here. */
class LocalCache(private val db: HalaqatiOfflineDatabase) {
    fun put(ownerUserId: String, key: String, json: String, savedAt: Instant = Instant.now()) {
        requireScope(ownerUserId, key)
        require(json.isNotBlank()) { "cache json must not be blank" }
        db.cache().put(CacheEntryEntity(ownerUserId.trim(), key.trim(), json, savedAt.toEpochMilli()))
    }

    fun get(ownerUserId: String, key: String, maxAge: Duration? = null, now: Instant = Instant.now()): String? {
        if (!isValidScope(ownerUserId, key) || (maxAge?.isNegative == true)) return null
        val row = entry(ownerUserId, key) ?: return null
        if (!isUsable(Instant.ofEpochMilli(row.savedAt), maxAge, now)) return null
        return row.jsonValue
    }

    internal fun entry(ownerUserId: String, key: String): CacheEntryEntity? =
        if (isValidScope(ownerUserId, key)) db.cache().get(ownerUserId.trim(), key.trim()) else null

    internal fun savedAt(ownerUserId: String, key: String): Long? =
        if (isValidScope(ownerUserId, key)) db.cache().savedAt(ownerUserId.trim(), key.trim()) else null

    /** Atomic local read/modify/write; callers perform no network I/O inside transform. */
    internal fun update(ownerUserId: String, key: String, transform: (String?) -> String?) {
        requireScope(ownerUserId, key)
        db.runInTransaction(Runnable {
            val old = get(ownerUserId, key)
            transform(old)?.let { put(ownerUserId, key, it) }
        })
    }

    internal data class RemoteToken(val owner: String, val key: String, val dedupePrefix: String, val entry: CacheEntryEntity?)

    /** A remote snapshot must not overwrite concurrent local writes or unresolved outbox rows. */
    internal fun remoteToken(owner: String, key: String, dedupePrefix: String): RemoteToken? {
        requireScope(owner, key)
        require(dedupePrefix.isNotBlank())
        return db.runInTransaction(java.util.concurrent.Callable {
            if (db.outbox().countDedupePrefix(owner, dedupePrefix) != 0) null
            else RemoteToken(owner, key, dedupePrefix, db.cache().get(owner, key))
        })
    }

    internal fun putRemoteIfUnchanged(token: RemoteToken?, json: String): Boolean {
        if (token == null) return false
        return db.runInTransaction(java.util.concurrent.Callable {
            if (db.cache().get(token.owner, token.key) != token.entry ||
                db.outbox().countDedupePrefix(token.owner, token.dedupePrefix) != 0) false
            else {
                put(token.owner, token.key, json)
                true
            }
        })
    }

    internal fun putIfChanged(owner: String, key: String, json: String): Boolean =
        db.runInTransaction(java.util.concurrent.Callable {
            val current = get(owner, key)
            if (current == json) {
                db.cache().touch(owner, key, System.currentTimeMillis())
                false
            } else {
                put(owner, key, json)
                true
            }
        })

    internal fun storeEvidenceWindow(owner: String, key: String, json: String, rangeKey: String, range: String): Boolean =
        db.runInTransaction(java.util.concurrent.Callable {
            val changed = putIfChanged(owner, key, json)
            val rangeChanged = putIfChanged(owner, rangeKey, range)
            changed || rangeChanged
        })

    /** Reuse the existing Room schema: one server row per cache key, not one giant JSON cell. */
    internal fun deltaEntries(owner: String, dataset: String): List<CacheEntryEntity> =
        db.runInTransaction(java.util.concurrent.Callable {
            val prefix = "mobile-delta:v1:$dataset:row:"
            db.cache().firstChunks(owner, prefix).map { first ->
                if (Character.codePointCount(first.jsonValue, 0, first.jsonValue.length) < 65536) first
                else checkNotNull(db.cache().getLarge(owner, first.cacheKey))
            }
        })

    internal fun commitDeltaEntries(owner: String, dataset: String, rows: List<VersionedRow<org.json.JSONObject>>, deletes: Set<String>) {
        val prefix = "mobile-delta:v1:$dataset:row:"
        db.runInTransaction(Runnable {
            deletes.forEach { db.cache().deleteExact(owner, prefix + it) }
            val now = System.currentTimeMillis()
            db.cache().putAll(rows.map {
                CacheEntryEntity(owner, prefix + it.id, org.json.JSONObject().put("id", it.id).put("version", it.version).put("row", it.value).toString(), now)
            })
        })
    }

    fun invalidate(ownerUserId: String, prefix: String) {
        if (isValidScope(ownerUserId, prefix)) db.cache().invalidate(ownerUserId.trim(), prefix.trim())
    }

    fun clearOwner(ownerUserId: String) { if (ownerUserId.isNotBlank()) db.cache().clearOwner(ownerUserId.trim()) }

    private fun requireScope(ownerUserId: String, key: String) = require(isValidScope(ownerUserId, key)) { "cache owner and key are required" }

    companion object {
        fun isValidScope(ownerUserId: String, key: String) = ownerUserId.isNotBlank() && key.isNotBlank()
        fun isUsable(savedAt: Instant, maxAge: Duration?, now: Instant = Instant.now()): Boolean {
            if (maxAge == null) return true
            if (maxAge.isNegative) return false
            if (savedAt.isAfter(now)) return true
            return Duration.between(savedAt, now) <= maxAge
        }
    }
}
