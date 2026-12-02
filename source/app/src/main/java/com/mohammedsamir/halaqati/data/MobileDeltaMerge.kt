package com.mohammedsamir.halaqati.data

/** Merge a complete, RLS-scoped server delta. Failure must not replace the previous snapshot. */
internal data class VersionedRow<T>(val id: String, val version: String, val value: T)

internal object MobileDeltaMerge {
    private val versionPattern = Regex("[0-9a-f]{32}")
    fun <T> merge(base: List<VersionedRow<T>>, upserts: List<VersionedRow<T>>, deletes: Set<String>, count: Int): List<VersionedRow<T>> {
        require(count >= 0)
        require(base.map { it.id }.distinct().size == base.size)
        require(upserts.map { it.id }.distinct().size == upserts.size)
        require((base + upserts).all { it.id.isNotBlank() && it.version.matches(versionPattern) })
        val result = base.associateBy { it.id }.toMutableMap()
        require(deletes.all { it in result } && upserts.none { it.id in deletes })
        deletes.forEach { result.remove(it) }
        upserts.forEach { result[it.id] = it }
        require(result.size == count) { "Incomplete server delta" }
        return result.values.sortedBy { it.id }
    }
}
