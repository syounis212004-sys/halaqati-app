# Report Studio production-candidate checkpoint (2026-12-11)

Base: PR #122, 5f54840f; run 48571319975 succeeded in all six jobs, including debug assembly. It did not run device instrumentation.

Development only. No production database change or APK publication.

- The 19-family searchable catalog is available to staff in debug builds; only the explicit-circle recorded attendance draft is enabled for live reading. Other families and official actions stay disabled.
- Live reader uses authenticated RLS reads without legacy report cache, exact bounded counts, account/session and scope checks before/after, pending-write rejection and a repeat read before display. Recorded rows are not a complete roster or an atomic official snapshot. No persisted draft/cached fallback.
- P6 writer files are relocated byte-for-byte from the pinned debug copies to the main application source; official export is not enabled.
- Android Keystore AES/GCM draft archive infrastructure is not connected to UI; requires a trustworthy permission lease before activation.
- Candidate CI adds focused JVM tests and an API35 emulator gate reusing same-run private APKs; strict instrumentation result checks reject missing/skipped/crashed tests.
- Remaining: actual staged RLS/A12 and snapshot proof; all other live families; native Premium V2 live renderer/layout; authorized export and archive wiring; device/compile results, release regression and signing. Existing production release remains unchanged.

## Integrated release candidate 2.91.45 (29146)
Base: signed candidate 2.91.44 (99126137; 28/28 jobs). The report catalog now enables four guarded live source previews: attendance, recitation log, recorded recitation matrix and group educational notes. Premium V2 styles are bundled in main assets with a native isolated WebView. The other families and official export/archive remain disabled pending authoritative multi-source contracts and verified server authorization.

Offline plan fix: verified persisted plan evidence may be continued locally past the last synchronized date; cached receipts and outbox are used, without extending the server evidence watermark or restoring historical duty. New regression coverage for extended outage and pending recitation. Full signed release gate remains required; no publication of a partial candidate.

## Next isolated increment (not yet an approved release)
Adds scoped recorded recitation points and persisted overlapping plan definitions, for six live source preview families. Points exclude unscoped bonuses; plans show definitions only. Awards remains closed because direct SELECT is not established for the authenticated staff scope. Adds a review-only SQL proposal and synthetic fixture for actor-bound recorded attendance evidence; no production migration or official authorization.
