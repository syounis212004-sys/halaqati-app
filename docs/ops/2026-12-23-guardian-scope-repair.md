# Guardian registration: association mismatch (review only)

## Verified on the deployed database (read-only)
- The reported student's national ID and DOB match exactly one active student. No identifying values are retained here.
- `rc_complete_signup` delegates to `rc_create_link_request`; matching requires active student and exact association equality. The student and its circle are unscoped; the new pending guardian has an association, so SQL equality with NULL never matches.
- 67/68 students, 2/3 circles and 39 approved profiles have NULL association. There are no center records. The assigned teacher also has NULL association, so simply fixing the student would not restore the approval queue.
- The sole existing association is suspended. There are zero active eligible associations. Do not reassign legacy records to this association or activate it without platform-owner confirmation.
- `stamp_association` uses `my_association()` or `default_association()`; the latter picks the earliest association without status filtering. The existing circle/student association triggers propagate unscoped parent data. Historical cause of the NULL rows has not been established from logs.
- RLS is enabled on students, profiles and link requests. The internal link helper is restricted to postgres/service_role. The client correctly sends ID and normalized birth date and displays the RPC's error.
- Recent edge log aggregation showed 11 calls to completion; the matching account has a recorded failed link attempt. No identifying payloads are retained.
- Read-only query reproduced the match failure before scope alignment and a match after hypothetical alignment; wrong DOB, wrong ID and different association stayed rejected. The teacher's scope also matched in the hypothetical mapping.
- A synthetic SQL predicate check passed active/same, suspended, expired, different scope and missing scope cases. Current eligible-association check returned zero.
- These are predicate/data checks, NOT a staging end-to-end test or executed repair.

## Safe next step
1. Platform owner determines whether the suspended association is the real legacy tenant, or selects/creates a correct active association. Confirm exact circle, reviewer, guardian and affected pending-account ownership. Never infer ownership from the sole existing association.
2. In a staging database using synthetic fixtures, execute the review-only transaction with explicit mapping. Default ROLLBACK remains. Test correct/wrong credentials, inactive student, duplicate link, rate limit, cross-association denial, teacher queue, admin authorization, and approved guardian visibility. Verify protected existing accounts and offline sync behavior. The existing admin review RPC permits direct approval of pending requests; a strict mandatory teacher-first policy is a separate change and not modified here.
3. After explicit authorization, prepare an approved production migration from verified mapping and backup; do not apply this review script automatically. Recheck scope consistency, association writability, RLS and approval state.
4. Separately review signup association selection so suspended or arbitrary default scopes are not assigned to new accounts.

No client changes, role changes, policy changes, production DB writes, APK, or production deploy performed. Full Graphify bootstrap/refresh could not be executed because git clone authentication was unavailable, so this draft remains review-only.
