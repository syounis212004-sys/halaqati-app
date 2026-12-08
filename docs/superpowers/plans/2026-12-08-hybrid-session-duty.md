# Hybrid session duty implementation plan

> Approved by product owner: retain optional snapshots, restore 2.91.40 calculated fallback, preserve offline and sync fixes.

**Goal:** Closed sessions remain useful without a snapshot; never manufacture historical certainty.

**Architecture:** Per activity priority: server-confirmed observation > local observation > calculated session-date fallback. Current sessions retain existing smart plan flow and offline preview. Calculated historical values are display-only, not written to the observation table and not used to prefill new historical scoring. No data migration or destructive rollback.

**Tech stack:** Android Kotlin/Compose, existing Room cache and SmartPlanEngine.

## Tasks
- [ ] Test source precedence, including mixed activities and no evidence, then implement small pure rule.
- [ ] Restore historical plan loading in CoreScreens; preserve scope and independent program sessions. Display fallback range with explicit calculated label; don't show absent snapshot as an error when fallback exists.
- [ ] Reuse current plan engine, prefer local evidence for historical display, avoid invoking rollover for past-date views. Keep strict evidence and offline cutoff for normal reporting; never write a confirmed observation from a fallback.
- [ ] Repair reflection test call signature, retaining existing assertions.
- [ ] Run Kotlin, SQL, Android regression on isolated branch; keep PR 127 draft until device verification (offline today, historical with/without snapshots, mixed activity, reconnect, no cross-scope data).
- [ ] No backfill/SQL changes or release until verified. R1 remains unused admin-only evidence.

Review focus: no duplicate duty per activity; confirmed takes precedence even offline; no fabricated plan when evidence missing; no historical auto-prefill; preserve session creation and existing outbox changes.
