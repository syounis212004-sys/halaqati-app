# Halaqati 2.91.35 — Android implementation and server integration contract

**Base:** verified candidate 41117b2; knowledge-index head d1019ea5. Version name/code remain 2.91.35 / 29136. One public release, no production SQL changes.

## Superpowers / Ponytail scope
- Reuse the existing account-scoped Room cache_entries, outbox, raw row projections, WorkManager, and plan engine. No new schema version or libraries; no Quran arithmetic, UI, signing, or Web changes.
- Preserve prior tests, add pure cursor, typed snapshot, Room transaction and source wiring checks. No public rollout until the unified SQL and device measurements pass.

## Android implementation
- rc_sync_head_v1 protocol 2: validate scope, all eleven dataset versions and date; skip the entire cycle if local projection and raw cursor metadata still match, otherwise refresh only changed datasets. Clear raw cursors and plan memo on scope change.
- rc_mobile_delta_v2: opaque per-account/dataset/window cursor, bounded paging, validate unique upserts/deletes and final count, then atomically apply rows and cursor. Bootstrap from empty instead of reading/uploading a manifest. Invalid or expired cursor retries bootstrap; missing RPC falls back to V1 then original REST. A legacy read clears the cursor; a head cannot be saved without all V2 cursors.
- rc_mobile_delta_batch_v2: batch the changed small halaqa/category/membership datasets in one request, lock their existing per-dataset guards in a fixed order. Existing fallback path retained.
- Protect strict core projections against an outbox edit arriving mid-cycle; keep existing optimistic student/recitation logic. Do not save a successful head after failed rollover/remote reads.
- Persistent per-student/plan memo: typed JSON, SHA-256 canonical input signature, owner/day/engine version binding, current student and phase/state rebind; update only changed computations. Existing memory fast path stays. Prune irrelevant memo keys and clear account cache on sign-out. No destructive Room migration.
- Reuse verified plan events from earlier full-refresh step and complete small supervision plan/halaqa projections; preserve supervision sessions query because it includes cancelled sessions. Remove unconditional list invalidation at the start of periodic full refresh.
- Retain existing compatibility aggregate JSON for screen readers; unchanged datasets do not recreate it on the worker. Changed datasets still materialize projections. Removing every duplicate projection requires migrating all readers and is intentionally not claimed here.

## Exact future SQL contract (not deployed)
1. rc_sync_head_v1() returns {protocol:2, scope_hash:string, versions:{all eleven dataset names:string}, fallback_required:boolean}. Head versions must change for every event affecting a dataset or its visibility, joined session changes, moving-window membership, permission change and reset. A safe boundary must advance when in-progress transactions complete; do not expose global private event IDs or rely on elapsed time. Scope includes verified current authorization and server epoch.
2. rc_mobile_delta_v2(p_dataset text, p_cursor text default null, p_from date default null, p_to date default null) returns {fallback_required:false, snapshot:boolean, cursor:string, has_more:boolean, count:int|null, upserts:[{id:string,version:32-hex,row:object}], deletes:[id]}. Fallback response only requires fallback_required:true. Cursor is opaque, bound to owner, dataset, scope, exact date window and epoch. Null cursor starts a complete snapshot. All pages in a window have one consistent target and snapshot flag, disjoint ids, no upsert/delete overlap, final count exact; non-final cursor must progress and no cursor reuse with changed rows. Deletes must be restricted to caller-visible/previously authorized IDs; if not provable, force bootstrap. No unknown deletes or unbounded windows. Preserve V1 dataset projections, caps, ordering, RLS and joined session fields, and reconcile replacement rows crossing top-N bounds. Maximum client pagination 256 pages, 60k final rows; other dataset limits match V1.
3. rc_mobile_delta_batch_v2(p_requests jsonb) returns {datasets:{requested_dataset: same V2 first-page response}} for the three small datasets only, with cursor per request. Remaining pages can use normal V2.
4. Reuse rc_internal log/trigger infrastructure; xid8 + safe xmin boundary, indexed composite cursor, old seq API compatibility, 30-day retention with safe prune watermark. Scope/RLS review required for all dependencies. No SQL applied here; use disposable PostgreSQL 17 role/concurrency tests before deployment. The old V1 remains optional, and the client works before installation.

## Verification and release blockers
- Prior 2.91.35 build 47045903352: all 25 jobs succeeded, including signing. New candidate must be built separately.
- Local cursor smoke test exercised missing implementation (compile red) and paged merge, fallback, stalled cursor, truncated snapshot, successful bootstrap (green); final CI covers added edge case. New Room/codec tests are added, not yet claimed passing.
- Unified production migration, server concurrency/retention/RLS tests, production performance comparison and real-device timing remain required. No public APK release or production data changes in this work.
