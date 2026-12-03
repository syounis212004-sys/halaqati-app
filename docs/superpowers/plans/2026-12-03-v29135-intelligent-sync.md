# Halaqati 2.91.35 — Intelligent Local-First Sync

> **For agentic workers:** use Superpowers writing-plans, systematic-debugging, test-driven-development, verification-before-completion and Ponytail review. Keep one public release; this commit is a partial candidate, not release approval.

**Goal:** reduce remote queries and local repeated decoding without changing plan arithmetic or permissions.

**Base:** 4bd6c0cf51fca1f74cd6f4f922d1c123bc85db20 (versionName 2.91.34, versionCode 29135); candidate 2.91.35 / 29136.

## Implemented in this candidate
- Optional Android preflight for rc_sync_head_v1: expects scope_hash, versions for all eleven datasets, fallback_required; skip only when account-local cache metadata and day agree with prior successful complete pull. Missing RPC falls back to the existing path, not the legacy five-second sequence head.
- Strict worker remote reads for tables/dashboard/phases/events, so failed remote calls cannot silently mark a cached result verified. Retain optimistic outbox protection.
- Reuse canonical halaqa summary for short and active projections only when the ordered prefix covers the requested window. Preserve the supervision sessions and plans queries because cancellation/filter/order/window contracts differ.
- Parse stored delta rows directly, without allocating a temporary array and one-element list for each row.
- Unit tests for head coverage and safe prefix; existing CI checks retained, version metadata aligned.

## Remaining release blockers (not implemented by this candidate)
- SQL: inventory existing rc_internal.log_change/safe_head/events_since, RLS dependencies and pruning schedule; design scoped xid8/seq feed with snapshot xmin, atomic pagination and caller-safe deletes. Preserve legacy RPC behavior and avoid leaking hidden identifiers. Supply a single manual migration including v29134 fallback only after disposable PostgreSQL 17 role/concurrency tests.
- Android: integrate V2 row updates and atomic cursor persistence, batch small datasets, preserve exact filtered projections and protect outbox from concurrent refresh. The optional head client must not be enabled on a server until its full scoped contract is verified.
- Room: persist planMemo keyed by owner/student/plan/day/engine-version and exact input signature, with tested codecs for nested plan snapshots and account purge; do not change Quran calculation rules.
- Measure pg_stat_statements, phone loading latency, offline/rollback, scope changes, >30-day cursor expiry, and web/legacy parity. Do not publish a partial candidate.

## Verification
- MobileCoreHead pure Kotlin smoke checks were run separately (12 assertions); full Android CI and production performance measurements are pending.
- No production schema or data changes, no new library, no UI redesign. Existing workflow graph and signing validation remain.
