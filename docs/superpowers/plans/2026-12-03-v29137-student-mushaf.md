# Halaqati 2.91.37 — Student Mushaf implementation plan
Base d35ab50f50b4148f53b7dd427a568e3293f10af3, version 2.91.36 successful. Candidate 2.91.37 / 29138.
Use Superpowers planning and verification; Ponytail minimal changes; existing Graphify and Android gates.

- [x] Compact positional mark codec, baseline restore with undo/span reset, explicit empty marks, old manual count preservation and revision-aware Outbox coalescing.
- [x] Add manual SQL guard (legacy note allowed if authoritative range/counts unchanged; PT409 on conflicts) before V7 scoring. Add separate selection-only scoring trigger restricted to marked non-tilawah records; retain existing tilawah and scoring definitions. Isolated test uses live V7 function definition read from catalog.
- [x] V1/V2 affected session cache markers, stale-on-open/sync fallback, existing remoteToken/outbox guards.
- [x] Staff profile and guardian home read-only follow-up reader, latest/7/30-day selection, indexed navigation, per-word detail and occurrence count. Narrow RLS-respecting projection excludes teacher notes. Account-scoped cache, 10 windows per child and 15-minute offline lease; no Quran network downloads. Existing personal reader preference isolated.
- [x] Web protective candidate 9decd77c1ffa0260794c41217726126e2ef58d38 on fix/web-v29137-mushaf-protection: preserve marked siblings in batch writes, block legacy editor, revision-aware online note-only edit.
- [ ] CI results, production PostgREST projection and role parity, physical two-device tests, deployment.
Limitations: latest history shows one record; 7/30-day period limited to 100 latest records with explicit truncation notice. Read-only viewer focuses on memorization/recitation marks, not existing tilawah assessment. Repetition count is shown in word details, not overlaid directly on text. Offline authorization cannot detect server revocation until reconnect or lease expiry. No new table, no scoring arithmetic change, no production changes. Old counters cannot reconstruct positions. Web candidate not merged/deployed.

Final review: freeze the original mark revision in the edit form, catch permission/network errors when refreshing an open roster, serialize targeted refreshes, display unmatched asset-word warning and repetition count in the index, and add an actual Room stale-marker race regression. The follow-up is also reachable from the recitation editor. These are code-level changes pending full CI/device validation.
