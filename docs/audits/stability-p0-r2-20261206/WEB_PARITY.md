# Web compatibility — preliminary code inventory (not acceptance)
Pinned https://github.com/syounis212004-sys/halaqati-web/tree/36e5317bc38bfc23cfec7af09da018b9ee74a519
- web-src/src/features/plans/runtime.js L113–123 (range/anchor normalization), L198 (recitations read limit 10000; completeness must be proven), L255–258 direction and exact ranges, L391 manual/auto start source, L400 session plan selection.
- web-src/src/features/native/students.js L420 direct track_code/status patch, L579 student editing; must not mutate historical plans or bypass transition authorization. Verify both old/new UI paths.
- web-src/src/features/sessions/runtime.js L66/87 roster recitations; L115 daily; L133 delete. Full write method and version handling must be traced, including offline queued edits; not yet proven.
- web-src/src/features/native/plans.js L42 track vs plan type, L359 excludes tathbit from list; shared duty and historical track tests required.
- Gates: old Android POST/new client save/Web write compatibility, previous-month edits after transition, as-of/snapshot, manual start, no false zero, scopes incl. guardian, frozen accounts, competitions, closed sessions and reports. No web changes in P0; end-to-end test required before P1 approval.
