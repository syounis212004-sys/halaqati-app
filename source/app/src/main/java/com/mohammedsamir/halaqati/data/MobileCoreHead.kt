package com.mohammedsamir.halaqati.data

/** A head is usable only when every core dataset is covered by the server contract. */
internal object MobileCoreHead {
    val datasets = setOf("students", "sessions", "halaqas_summary", "categories_summary", "memberships",
        "plans", "phases", "states", "events", "plan_recitations", "dashboard_recitations")

    fun isSupportedProtocol(protocol: Int): Boolean = protocol == 2 || protocol == 3

    fun token(scope: String, versions: Map<String, String>, fallbackRequired: Boolean, day: String): String? {
        if (fallbackRequired || scope.isBlank() || day.isBlank() || versions.keys != datasets || versions.values.any { it.isBlank() }) return null
        val fields = listOf(scope, day) + versions.toSortedMap().flatMap { listOf(it.key, it.value) }
        return fields.joinToString("") { "${it.length}:$it" }
    }

    fun canSkip(head: String?, previous: String?, local: String?, previousLocal: String?): Boolean =
        head != null && head == previous && local != null && local == previousLocal

    /** An ordered prefix covers the active query only when it is complete or already contains its full limit. */
    fun activePrefixCovered(size: Int, activeCount: Int): Boolean = size < 200 || activeCount >= 100
}
