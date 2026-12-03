# Halaqati 2.91.37 — Student Mushaf implementation plan

> Superpowers writing-plans and Ponytail: smallest complete change, preserve report engine, plan arithmetic, old workflows and Outbox.
Base d35ab50f50b4148f53b7dd427a568e3293f10af3, successful 2.91.36. Version 2.91.37 / 29138.

- [x] Compact marks codec, restored session, explicit empty markers, revision base, local counters and read-only safety guards.
- [ ] SQL guard and scoring fixture.
- [ ] Session cache refresh and delta invalidation, student and guardian read-only entry points.
- [ ] Web legacy protection, full build, live role / device tests.
Do not deploy or apply production SQL until validated; old counts cannot recover historical word positions.
