package com.mohammedsamir.halaqati.data

/** Collect a complete cursor window without mutating Room. A failed page never advances the cursor. */
internal object MobileDeltaCursor {
    data class Page<T>(val cursor: String?, val snapshot: Boolean, val fallback: Boolean, val more: Boolean,
        val count: Int?, val upserts: List<VersionedRow<T>>, val deletes: Set<String>)
    data class Result<T>(val cursor: String, val snapshot: Boolean, val rows: List<VersionedRow<T>>,
        val upserts: List<VersionedRow<T>>, val deletes: Set<String>)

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
}
