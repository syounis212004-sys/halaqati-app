package com.mohammedsamir.halaqati.data

/** Collect a complete cursor window without mutating Room. A failed page never advances the cursor. */
internal object MobileDeltaCursor {
    data class Page<T>(
        val cursor: String?,
        val snapshot: Boolean,
        val fallback: Boolean,
        val more: Boolean,
        val count: Int?,
        val upserts: List<VersionedRow<T>>,
        val deletes: Set<String>,
        val protocol: Int = 2,
        val commitAllowed: Boolean = !fallback,
        val status: String? = null,
        val coverage: String? = null,
        val ceiling: Int? = null,
        val preserveCache: Boolean = true,
        val preserveOutbox: Boolean = true,
        val cachedReadAllowed: Boolean = false,
        val requiresVerifiedBaseline: Boolean = false,
        val requiresScopeRevalidation: Boolean = false,
    )
    data class Result<T>(val cursor: String, val snapshot: Boolean, val rows: List<VersionedRow<T>>,
        val upserts: List<VersionedRow<T>>, val deletes: Set<String>)

    sealed class Outcome<out T> {
        data class Success<T>(val result: Result<T>) : Outcome<T>()
        data object RestartSnapshot : Outcome<Nothing>()
        data class OverflowPreserveCache(val ceiling: Int?, val preserveOutbox: Boolean = true) : Outcome<Nothing>()
        data object NotAuthorizedRevalidate : Outcome<Nothing>()
        data class InvalidPage(val reason: String, val preserveOutbox: Boolean = true) : Outcome<Nothing>()
    }

    fun <T> collect(start: String?, base: () -> List<VersionedRow<T>>, read: (String?) -> Page<T>): Result<T>? {
        val snapshot = start == null
        var cursor = start
        val seen = hashSetOf<String>()
        if (start != null) seen.add(start)
        val upserts = arrayListOf<VersionedRow<T>>()
        val deletes = linkedSetOf<String>()
        val ids = hashSetOf<String>()
        repeat(256) {
            val page = read(cursor)
            if (page.fallback) return null
            require(page.snapshot == snapshot)
            val next = requireNotNull(page.cursor).also { require(it.isNotBlank() && it.length <= 4096) }
            require(seen.add(next) || !page.more && it == 0 && page.upserts.isEmpty() && page.deletes.isEmpty()) {
                "Non-progressing delta cursor"
            }
            require(!snapshot || page.deletes.isEmpty())
            require(page.upserts.all { ids.add(it.id) } && page.deletes.all { ids.add(it) }) { "Duplicate delta row" }
            upserts.addAll(page.upserts)
            deletes.addAll(page.deletes)
            require(ids.size <= 120000) { "Delta exceeds bounded dataset" }
            if (!page.more) {
                val count = requireNotNull(page.count)
                require(count in 0..60000)
                val rows = MobileDeltaMerge.merge(if (snapshot) emptyList() else base(), upserts, deletes, count)
                return Result(next, snapshot, rows, upserts, deletes)
            }
            cursor = next
        }
        error("Delta pagination limit exceeded")
    }

    /** Strict Protocol-3 (B2) collector: never promotes overflow/incomplete pages or mutates cache on failure. */
    fun <T> collectV3(start: String?, base: () -> List<VersionedRow<T>>, read: (String?) -> Page<T>): Outcome<T> {
        val snapshot = start == null
        var cursor = start
        val seen = hashSetOf<String>()
        if (start != null) seen.add(start)
        val upserts = arrayListOf<VersionedRow<T>>()
        val deletes = linkedSetOf<String>()
        val ids = hashSetOf<String>()
        repeat(256) {
            val page = read(cursor)
            if (page.protocol != 3) return Outcome.InvalidPage("unexpected_protocol_${page.protocol}", page.preserveOutbox)
            when (page.status) {
                "not_authorized" -> return Outcome.NotAuthorizedRevalidate
                "overflow" -> return Outcome.OverflowPreserveCache(page.ceiling, page.preserveOutbox)
                "restart_snapshot" -> return Outcome.RestartSnapshot
            }
            if (page.fallback || !page.preserveOutbox) return Outcome.InvalidPage("unsafe_page")
            if (page.more) {
                if (page.commitAllowed || page.status != "more" || page.coverage != "incomplete" || !page.preserveCache)
                    return Outcome.InvalidPage("invalid_staging_page")
            } else {
                if (!page.commitAllowed || page.status != "ready") return Outcome.InvalidPage("commit_not_allowed")
                if (page.coverage !in setOf("dataset", "bounded_window")) return Outcome.InvalidPage("incomplete_coverage")
            }
            if (page.snapshot != snapshot) return Outcome.InvalidPage("snapshot_mismatch", page.preserveOutbox)
            if (snapshot && page.requiresVerifiedBaseline) return Outcome.InvalidPage("baseline_flag_mismatch", page.preserveOutbox)
            if (!snapshot && !page.requiresVerifiedBaseline) return Outcome.InvalidPage("missing_baseline_flag", page.preserveOutbox)
            val next = page.cursor?.takeIf { it.isNotBlank() && it.length <= 4096 }
                ?: return Outcome.InvalidPage("invalid_cursor", page.preserveOutbox)
            if (!(seen.add(next) || (!page.more && it == 0 && page.upserts.isEmpty() && page.deletes.isEmpty()))) {
                return Outcome.InvalidPage("non_progressing_cursor", page.preserveOutbox)
            }
            if (snapshot && page.deletes.isNotEmpty()) return Outcome.InvalidPage("snapshot_has_deletes", page.preserveOutbox)
            if (!(page.upserts.all { row -> ids.add(row.id) } && page.deletes.all { id -> ids.add(id) })) {
                return Outcome.InvalidPage("duplicate_delta_row", page.preserveOutbox)
            }
            upserts.addAll(page.upserts)
            deletes.addAll(page.deletes)
            if (ids.size > 120000) return Outcome.InvalidPage("bounded_dataset_exceeded", page.preserveOutbox)
            if (!page.more) {
                val count = page.count ?: return Outcome.InvalidPage("count_missing", page.preserveOutbox)
                if (count !in 0..60000) return Outcome.InvalidPage("count_out_of_range", page.preserveOutbox)
                val rows = try {
                    MobileDeltaMerge.merge(if (snapshot) emptyList() else base(), upserts, deletes, count)
                } catch (_: IllegalArgumentException) {
                    return Outcome.InvalidPage("count_or_merge_mismatch")
                }
                return Outcome.Success(Result(next, snapshot, rows, upserts, deletes))
            }
            cursor = next
        }
        return Outcome.InvalidPage("pagination_limit_exceeded")
    }
}
