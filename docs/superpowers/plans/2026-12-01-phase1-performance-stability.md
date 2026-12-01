# Phase 1 — performance and stability implementation checkpoint

User approved starting the consolidated phase 1 on 2026-12-01. Base 32ef27c72926ac6c92b25c1dbfa86e9c3f1f0b16 is the graph-only child of published v2.91.23 (6cf326e). Previous successful validation: run 46406557777 (18/18); promotion 46429152236 reused the verified signed APK. New branch fix/android-phase1-v29124, candidate 2.91.24/29125. Do not promote partial candidate. No database changes.

## Implemented candidate changes (runtime validation pending)
- P06/P07: single initial reload in Students, Plans, Sessions, one-shot open today preserved; N3 cancellation handling. P19/N5b count decoded UTF8 and parse error JSON once; unit test RequestStats.
- P01/N1: strict remote reads in full refresh; preserve ordinary cache fallback; update push only when rows acknowledged, pull only for critical success; retry error preserved; pass fresh base inputs only for successful critical steps. P02/P03 one coordinator sync entry and running/error state, latest metadata read.
- P04: refresh student indicators on sync/local mutation while retaining scope. P08 reuse base cached data after snapshot refresh. P10 share queue snapshot with previous limits, avoid startup repeated plan roster reads. Preserve queue scope and Room.
- N4 latest dashboard generation and account guards; P14/N5a read daily attendance once in local update. P17 opt-in benchmark and P18 explicit required journeys by role, startup unchanged. No physical metrics claimed.
- CI: retain all 18 jobs from last green validation and signer comparison against v2.91.23; same 4096 MiB, Gradle 8.13, Java 17, isolated :offline-db, SQL and device gates; new benchmark config check and phase-one source checks. Graphify queries and graph refresh retained. No historical workflow disabled.

## Still required before Phase 1 is complete
- P05/W05: deterministic concurrent local cache/remote fetch and undo tests before changing atomic storage; test partial flush/outbox state, account switches, long offline queues. No global network lock. W05 itself belongs to Phase 2 and must be coordinated.
- P12/P13: measure overlap and cached first useful content, then eliminate only proven repeated warmup; do not show guessed daily metrics during loading. P14: measure mutation coalescing need after one-pass attendance.
- P04/P06/P07/P08/P10 and P01/P02/P03/N4 need integration/interaction tests on fixture; verify latest-generation behavior, true full-pull retry and partial/blocked outcomes. P16 regression only (old path already replaced).
- P09/P11/P15 deferred by agreed report until measurements. Record baseline on actual published source/device before speed claims; no measured improvement yet.
- After all required checks and code review (Ponytail) and failing/passing targeted tests (Superpowers), refresh Graphify on final branch and verify all CI jobs. Do not publish until complete. Candidate and signed artifact are for validation, not user release.

## Limitations
The connector has no local clone/Graphify CLI/Android Gradle runtime (DNS unavailable). Source anchors were checked; unit test and static gate added, but red/green and physical measurement not executed locally. CI will evaluate build and graph; static assertions are wiring checks only. UI redesign and motion changes unnecessary for this phase; existing design job preserved. No database/RLS/schema, Mushaf scoring, or signing identity changes.
