# R2 mandatory gates
Every desired assertion below must be RED on baseline (where defect is present) and GREEN after patch; already-good controls must stay green. Static probes are not runtime tests. No production data.
| ID | Reproducer / desired invariant | Required layer |
|---|---|---|
| BUG-01/17 | reversed/explicit actual page membership; fractional endpoints; sparse pages; malformed duplicate keys; direction mutation; over_limit outside actual range; word/ayah matching and no grade drift | PG + Kotlin + Web |
| BUG-02/08/12 | certified Jun1–Dec31, create Dec6–Jan6 offline; unaffected old plans remain; new valid manual start works; backdated missing evidence affects only itself | Room + engine/UI |
| BUG-03/09 | 2:286 successful route boundary, no Fatiha generated; forward terminal, failure/retry, manual declaration, monthly completion not Quran completion, tathbit cyclic wrap | engine + PG |
| BUG-04/11 | no previous recitation + explicit 57:1 -> identical duty; prior history vs manual reset; future recitation excluded as-of; historical plan revision, closed snapshot vs reconstructed | engine/UI/web |
| BUG-05/06 | completed Nov hifz retained and phases intact; late historical new_hifz, review, edit across transition; role/scope and effective date | PG + Web |
| BUG-07/16 | actual INSERT ON CONFLICT with rev2/base rev1; lost response, repeat identical, canonical track transformation, stale base, delete then retry, zero-row PATCH | PG + HTTP/Outbox |
| BUG-10 | blocked 22023/PT409 recovery preview; no data loss, no unsafe rebasing, revision compare, explicit conflict resolution | Room + API |
| BUG-13 | calculate generation A then mutation generation B, stale publish rejected | concurrent Room/engine |
| BUG-14 | plan+phases+states+outbox all-or-none across crash/restart; server rejection and duplicate retry | Room/PG |
| BUG-15 | PreserveCache retains certified result or explicit state; real cancellation/account switch/frozen still blocks | coroutine/UI |
| BUG-18 | compare live signatures/MD5/ACL/trigger order; repository/staging parity; never blindly replay old migration | PG preflight |
Controls: frozen account A12, B1/B2 V2/V3 cursor and tombstones, competitions and prayer logs, monthly frozen awards/reports, historical session edits, quality gate, non-plan program sessions, account scope and guardian privacy, performance vs baseline, APK upgrade no uninstall. Include old persisted POST and new write paths. All remain required.
