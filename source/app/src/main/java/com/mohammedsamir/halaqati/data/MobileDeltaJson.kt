package com.mohammedsamir.halaqati.data

import org.json.JSONArray
import org.json.JSONObject

internal object MobileDeltaJson {
    fun rows(array: JSONArray): List<VersionedRow<JSONObject>> = (0 until array.length()).map { i -> row(array.getJSONObject(i)) }

    fun row(item: JSONObject): VersionedRow<JSONObject> {
        val id = item.getString("id")
        val row = item.getJSONObject("row")
        require(id == row.getString("id"))
        return VersionedRow(id, item.getString("version"), row)
    }

    fun manifest(rows: List<VersionedRow<JSONObject>>) = JSONObject().apply {
        rows.forEach { put(it.id, it.version) }
    }

    fun encode(rows: List<VersionedRow<JSONObject>>) = JSONArray().apply {
        rows.forEach { put(JSONObject().put("id", it.id).put("version", it.version).put("row", it.value)) }
    }

    fun cursorPage(response: JSONObject, expectedDataset: String? = null): MobileDeltaCursor.Page<JSONObject> {
        val protocol = response.optInt("protocol", 2)
        val fallback = response.getBoolean("fallback_required")
        if (protocol == 3) {
            require(expectedDataset == null || response.optString("dataset") == expectedDataset) { "Wrong V3 dataset" }
            require(response.opt("commit_allowed") is Boolean && response.opt("fallback_required") is Boolean)
            if (!fallback) {
                require(listOf("snapshot", "has_more", "preserve_cache", "preserve_outbox", "cached_read_allowed",
                    "requires_verified_baseline", "requires_scope_revalidation").all { response.opt(it) is Boolean })
                require(response.getBoolean("preserve_outbox") && !response.getBoolean("cached_read_allowed") &&
                    response.getBoolean("requires_scope_revalidation")) { "Unsafe V3 flags" }
                if (!response.getBoolean("has_more") && expectedDataset != null) {
                    val expectedWindow = when (expectedDataset) {
                        "sessions" -> "recent_300_non_cancelled_sessions"
                        "dashboard_recitations" -> "recent_1200_recitations"
                        "plan_recitations" -> "explicit_session_date_range"
                        else -> null
                    }
                    require(if (expectedWindow == null) response.optString("coverage") == "dataset"
                        else response.optString("coverage") == "bounded_window" && response.optString("window") == expectedWindow) {
                        "Wrong V3 coverage/window"
                    }
                }
            }
        }
        val commitAllowed = if (protocol >= 3) response.optBoolean("commit_allowed", false) else !fallback
        val status = response.optString("status").takeIf { it.isNotBlank() }
        val coverage = response.optString("coverage").takeIf { it.isNotBlank() }
        val ceiling = if (response.has("ceiling") && !response.isNull("ceiling")) response.optInt("ceiling") else null
        val preserveCache = response.optBoolean("preserve_cache", true)
        val preserveOutbox = response.optBoolean("preserve_outbox", true)
        val cachedReadAllowed = response.optBoolean("cached_read_allowed", false)
        val requiresVerifiedBaseline = response.optBoolean("requires_verified_baseline", false)
        val requiresScopeRevalidation = response.optBoolean("requires_scope_revalidation", false)
        // B2 intermediate pages are valid staging pages, not permission to commit.
        if (fallback) {
            return MobileDeltaCursor.Page(
                cursor = null,
                snapshot = false,
                fallback = true,
                more = false,
                count = null,
                upserts = emptyList(),
                deletes = emptySet(),
                protocol = protocol,
                commitAllowed = false,
                status = status,
                coverage = coverage,
                ceiling = ceiling,
                preserveCache = preserveCache,
                preserveOutbox = preserveOutbox,
                cachedReadAllowed = cachedReadAllowed,
                requiresVerifiedBaseline = requiresVerifiedBaseline,
                requiresScopeRevalidation = requiresScopeRevalidation,
            )
        }
        val deleted = response.getJSONArray("deletes")
        val ids = (0 until deleted.length()).map { deleted.getString(it) }
        require(ids.distinct().size == ids.size)
        return MobileDeltaCursor.Page(
            cursor = response.getString("cursor"),
            snapshot = response.getBoolean("snapshot"),
            fallback = false,
            more = response.getBoolean("has_more"),
            count = if (response.has("count") && !response.isNull("count")) response.getInt("count") else null,
            upserts = rows(response.getJSONArray("upserts")),
            deletes = ids.toSet(),
            protocol = protocol,
            commitAllowed = commitAllowed,
            status = status,
            coverage = coverage,
            ceiling = ceiling,
            preserveCache = preserveCache,
            preserveOutbox = preserveOutbox,
            cachedReadAllowed = cachedReadAllowed,
            requiresVerifiedBaseline = requiresVerifiedBaseline,
            requiresScopeRevalidation = requiresScopeRevalidation,
        )
    }

    fun apply(base: List<VersionedRow<JSONObject>>, response: JSONObject): List<VersionedRow<JSONObject>> {
        val deleted = response.getJSONArray("deletes")
        val ids = (0 until deleted.length()).map { deleted.getString(it) }
        require(ids.distinct().size == ids.size)
        return MobileDeltaMerge.merge(base, rows(response.getJSONArray("upserts")), ids.toSet(), response.getInt("count"))
    }
}
