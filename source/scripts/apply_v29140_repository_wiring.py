#!/usr/bin/env python3
"""Idempotently wire HalaqatiRepository.kt to MobileDeltaSyncCoordinator (v2.91.40 B1/B2)."""
from pathlib import Path
import sys

REPO_PATH = Path(__file__).resolve().parents[1] / "app/src/main/java/com/mohammedsamir/halaqati/data/HalaqatiRepository.kt"

REPLACEMENTS = [
    (
        "logout_reset",
        "        mobileDeltaMissingAt = 0L\n        mobileDeltaV2MissingAt = 0L\n        mobileBatchMissingAt = 0L",
        "        mobileDeltaMissingAt = 0L\n        mobileDeltaV2MissingAt = 0L\n        mobileDeltaCoordinator.reset()\n        mobileBatchMissingAt = 0L",
    ),
    (
        "coordinator_field_and_available",
        """    @Volatile private var mobileDeltaMissingAt = 0L
    @Volatile private var mobileDeltaV2MissingAt = 0L
    @Volatile private var mobileBatchMissingAt = 0L
    private val mobileDeltaLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    private fun mobileDeltaAvailable() = RpcAvailability.shouldTry(mobileDeltaMissingAt, System.currentTimeMillis()) ||
        RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis())""",
        """    @Volatile private var mobileDeltaMissingAt = 0L
    @Volatile private var mobileDeltaV2MissingAt = 0L
    @Volatile private var mobileBatchMissingAt = 0L
    private val mobileDeltaCoordinator = MobileDeltaSyncCoordinator()
    private val mobileDeltaLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    private fun mobileDeltaAvailable() = RpcAvailability.shouldTry(mobileDeltaMissingAt, System.currentTimeMillis()) ||
        RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis()) ||
        mobileDeltaCoordinator.shouldTryV3(System.currentTimeMillis())""",
    ),
    (
        "mobile_delta_rows_v3_and_generation",
        """    /** Raw rows are isolated from optimistic projections. A cursor is committed only with its entire verified dataset. */
    private fun mobileDeltaRows(dataset: String, from: String? = null, to: String? = null, v2FirstPage: JSONObject? = null, fallback: () -> JSONArray): JSONArray {
        val owner = currentUserId() ?: error("No active sync account")
        if (!mobileDeltaAvailable() && v2FirstPage == null) return fallback()
        val lock = mobileDeltaLocks.getOrPut(dataset) { Any() }
        return synchronized(lock) {
            check(currentUserId() == owner) { "Sync account changed" }
            val receipts = if (dataset == "plan_recitations") cache.planAckEntries(owner) else emptyList()
            val v2 = PerfLog.time("delta v2: $dataset") { readDeltaV2(owner, dataset, from, to, v2FirstPage) }
            val merged = if (v2 != null) {
                check(currentUserId() == owner) { "Sync account changed" }""",
        """    /** Raw rows are isolated from optimistic projections. A cursor is committed only with its entire verified dataset. */
    private fun mobileDeltaRows(dataset: String, from: String? = null, to: String? = null, v2FirstPage: JSONObject? = null, fallback: () -> JSONArray): JSONArray {
        val owner = currentUserId() ?: error("No active sync account")
        if (!mobileDeltaAvailable() && v2FirstPage == null) return fallback()
        val generation = mobileDeltaCoordinator.currentGeneration()
        val lock = mobileDeltaLocks.getOrPut(dataset) { Any() }
        return synchronized(lock) {
            check(currentUserId() == owner && mobileDeltaCoordinator.isCurrentGeneration(generation)) { "Sync account changed" }
            val receipts = if (dataset == "plan_recitations") cache.planAckEntries(owner) else emptyList()
            val v3Decision = if (v2FirstPage == null) {
                PerfLog.time("delta v3: $dataset") {
                    mobileDeltaCoordinator.runV3(
                        startV3Cursor = cache.deltaCursor(owner, dataset, from, to, protocol = 3),
                        generation = generation,
                        nowMs = { System.currentTimeMillis() },
                        isOwnerValid = { currentUserId() == owner },
                        base = { rawDeltaRows(owner, dataset) },
                        isMissingRpc = { e -> e is SupabaseException && RpcAvailability.isMissing(e.status, e.sqlState, e.message) },
                    ) { token ->
                        val response = rpcObject(withAuthRetry {
                            api.rpc("rc_mobile_delta_v3", JSONObject().put("p_dataset", dataset)
                                .put("p_cursor", token ?: JSONObject.NULL).put("p_from", from ?: JSONObject.NULL)
                                .put("p_to", to ?: JSONObject.NULL))
                        })
                        MobileDeltaJson.cursorPage(response)
                    }
                }
            } else MobileDeltaSyncCoordinator.Decision.FallbackToV2
            val (v2, deltaProtocol) = when (v3Decision) {
                is MobileDeltaSyncCoordinator.Decision.Commit -> v3Decision.result to v3Decision.protocol
                is MobileDeltaSyncCoordinator.Decision.StaleGeneration -> error("Sync account changed")
                is MobileDeltaSyncCoordinator.Decision.NotAuthorizedRevalidate -> {
                    // Revalidate own profile strictly so a newly frozen account transitions to
                    // AuthState.Frozen without wiping local cache or pending Outbox work.
                    if (!verifyOperationalSync(owner)) {
                        throw kotlinx.coroutines.CancellationException("Account access suspended or changed")
                    }
                    error("تعذّر التحقق من صلاحية الحساب للمزامنة")
                }
                is MobileDeltaSyncCoordinator.Decision.PreserveCache -> {
                    val preserved = rawDeltaRows(owner, dataset)
                    if (preserved.isNotEmpty()) {
                        val sortedPreserved = when (dataset) {
                            "students" -> preserved.sortedBy { it.value.optString("full_name") }
                            "halaqas_summary", "categories_summary" -> preserved.sortedBy { it.value.optString("name") }
                            "memberships" -> preserved.sortedBy { it.value.optString("created_at") }
                            "sessions" -> preserved.sortedByDescending { it.value.optString("session_date") }
                            "plans", "states" -> preserved.sortedByDescending { it.value.optString("updated_at") }
                            "phases" -> preserved.sortedWith(compareBy<VersionedRow<JSONObject>> { it.value.optString("plan_id") }.thenBy { it.value.optInt("phase_order") })
                            "plan_recitations", "events" -> preserved.sortedBy { it.value.optString("created_at") }
                            else -> preserved.sortedByDescending { it.value.optString("created_at") }
                        }
                        return@synchronized JSONArray().apply { sortedPreserved.forEach { put(it.value) } }
                    }
                    error("تجاوزت البيانات الحد المسموح؛ تم حفظ النسخة المحلية والعمليات المعلقة")
                }
                is MobileDeltaSyncCoordinator.Decision.FallbackToV2 ->
                    PerfLog.time("delta v2: $dataset") { readDeltaV2(owner, dataset, from, to, v2FirstPage) } to 2
            }
            val merged = if (v2 != null) {
                check(currentUserId() == owner && mobileDeltaCoordinator.isCurrentGeneration(generation)) { "Sync account changed" }""",
    ),
    (
        "commit_protocol_arg",
        "cache.commitDeltaEntries(owner, dataset, v2.upserts, v2.deletes, v2.cursor, from, to, v2.rows.size, v2.snapshot)",
        "cache.commitDeltaEntries(owner, dataset, v2.upserts, v2.deletes, v2.cursor, from, to, v2.rows.size, v2.snapshot, deltaProtocol)",
    ),
    (
        "known_core_active_cursor",
        "if (!completeCore || cache.deltaCursor(owner, dataset, null, null) == null) return null",
        "if (!completeCore || !cache.hasActiveDeltaCursor(owner, dataset, null, null)) return null",
    ),
    (
        "head_protocol_2_3",
        'if (!result.has("fallback_required") || result.optInt("protocol", 0) != 2) return null',
        'if (!result.has("fallback_required") || !MobileCoreHead.isSupportedProtocol(result.optInt("protocol", 0))) return null',
    ),
    (
        "core_local_stamp_active_cursor",
        "val cursors = MobileCoreHead.datasets.sorted().map { cache.deltaCursorMetadata(owner, it) ?: return null }",
        "val cursors = MobileCoreHead.datasets.sorted().map { cache.activeDeltaCursorMetadata(owner, it) ?: return null }",
    ),
    (
        "small_core_tables_v3_bypass_batch_v2",
        """        if (specs.size < 2 || !RpcAvailability.shouldTry(mobileBatchMissingAt, System.currentTimeMillis()) ||
            !RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis())) {
            individually()
            return
        }""",
        """        if (specs.size < 2 || mobileDeltaCoordinator.shouldTryV3(System.currentTimeMillis()) ||
            specs.any { cache.deltaCursor(owner, it.dataset, null, null, protocol = 3) != null } ||
            !RpcAvailability.shouldTry(mobileBatchMissingAt, System.currentTimeMillis()) ||
            !RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis())) {
            individually()
            return
        }""",
    ),
    (
        "core_complete_active_cursor",
        """            val v2Complete = head != null && MobileCoreHead.datasets.all { dataset ->
                if (dataset == "plan_recitations") evidenceBounds != null && evidenceBounds.size == 2 &&
                    cache.deltaCursor(owner, dataset, evidenceBounds[0], evidenceBounds[1]) != null
                else cache.deltaCursor(owner, dataset, null, null) != null
            }
            if (head != null && v2Complete && localStamp != null && LocalDate.now() == today && queueSnapshot(1).isEmpty() &&
                planDefinitionsAllowed && RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis())) {""",
        """            val v2Complete = head != null && MobileCoreHead.datasets.all { dataset ->
                if (dataset == "plan_recitations") evidenceBounds != null && evidenceBounds.size == 2 &&
                    cache.hasActiveDeltaCursor(owner, dataset, evidenceBounds[0], evidenceBounds[1])
                else cache.hasActiveDeltaCursor(owner, dataset, null, null)
            }
            if (head != null && v2Complete && localStamp != null && LocalDate.now() == today && queueSnapshot(1).isEmpty() &&
                planDefinitionsAllowed && (mobileDeltaCoordinator.shouldTryV3(System.currentTimeMillis()) ||
                    RpcAvailability.shouldTry(mobileDeltaV2MissingAt, System.currentTimeMillis()))) {""",
    ),
]

def main():
    target = Path(sys.argv[2]) if len(sys.argv) > 2 else REPO_PATH
    mode = sys.argv[1] if len(sys.argv) > 1 else "--check"
    text = target.read_text(encoding="utf-8")
    applied = 0
    already = 0
    for name, old, new in REPLACEMENTS:
        if new in text:
            already += 1
        elif old in text:
            text = text.replace(old, new, 1)
            applied += 1
        else:
            raise SystemExit(f"Anchor not found for {name} in {target}")
    if mode == "--apply":
        target.write_text(text, encoding="utf-8")
        print(f"OK: applied={applied}, already_applied={already} -> {target}")
    else:
        print(f"CHECK OK: pending={applied}, already_applied={already} -> {target}")

if __name__ == "__main__":
    main()
