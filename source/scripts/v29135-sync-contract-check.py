"""Static wiring only; runtime cursor, codec and Room tests run in the existing Android gates."""
from pathlib import Path
base=Path("app/src/main/java/com/mohammedsamir/halaqati/data")
repo=(base/"HalaqatiRepository.kt").read_text()
cache=(base/"LocalCache.kt").read_text()
codec=(base/"PlanSnapshotCodec.kt").read_text()
cursor=(base/"MobileDeltaCursor.kt").read_text()
assert 'api.rpc("rc_mobile_delta_v2"' in repo and 'api.rpc("rc_mobile_delta_batch_v2"' in repo
assert 'cache.commitDeltaEntries(owner, dataset, v2.upserts' in repo
assert 'activeDeltaCursorMetadata(owner, it)' in repo and 'val v2Complete' in repo
assert 'db.runInTransaction' in cache and 'Incomplete cursor transaction' in cache
assert 'if (page.fallback) return null' in cursor and 'MobileDeltaMerge.merge' in cursor
assert 'PlanSnapshotCodec.inputHash' in repo and 'cache.commitPlanMemos' in repo
assert 'SHA-256' in codec and 'BuildConfig.VERSION_CODE' in codec
assert 'eventsFresh = results[FullRefreshPolicy.Step.PLAN_EVENTS] == true' in repo
assert 'queueSnapshot(1).isNotEmpty()' in repo and 'Local edits arrived during core refresh' in cache
assert 'rc_mobile_delta_v3' in repo and 'publishDeltaRead' in repo
print("v29135 Android cursor and memo wiring contracts passed")
