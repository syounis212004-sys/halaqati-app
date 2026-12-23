# Guardian registration for independent circles — SQL-only fix

## Product decision, confirmed by owner
Association membership is optional. A NULL scope on a student, circle, teacher or guardian can be legitimate. Do not transfer independent records to the retired association or reactivate it. The earlier mass-backfill proposal is superseded.

## Verified cause
- The case had one exact active national-ID/date-of-birth match; student and circle were independent.
- The pending guardian was automatically stamped with the retired suspended association by stamp_association -> default_association.
- rc_create_link_request rejected NULL scopes and compared scope with ordinary equality; rc_pending_requests and rc_review_request also excluded an independent teacher.
- Android sends the correct parameters and renders the RPC response. No new APK necessary for this defect.
- Database snapshot includes one scoped active student; leave it unchanged (owner may review its mapping separately). Do not infer ownership or migrate students.

## Migration
`source/migration/20261223_independent_guardian_registration.sql` replaces four functions while preserving signatures and ACLs.
- Stamp an explicit association or the trusted actor's association; no arbitrary default fallback (trigger is attached to profiles, centers, circles, students).
- Require exact NULL-safe scope equality including independent-to-independent; reject cross-scope and ambiguous matching, preserve active status and rate limit. Serialize same-account attempts by locking the profile. No direct student data exposure.
- Independent teacher can list/review only a linked student's request; non-owner independent admin is not granted access to all standalone students. Guardian/student scope equality is required (including for the platform owner); existing review stages are unchanged.
- Notifications to assigned teachers require approved active teacher with matching scope.
- Narrow repair for pending, unonboarded, unlinked guardian accounts stamped to the explicitly retired suspended association (two eligible at read-only preflight). No students, circles, approved profiles, role or approval changes. No RLS policy changes, no association activation/deletion.
- Scoped new accounts need explicit trusted assignment; do not use student national ID or user-editable metadata to choose a tenant.

## Read-only test results
`source/scripts/independent-guardian-scope-regression.sql`: 12/12 predicate cases passed in production PostgreSQL without writes: same NULL scope, invalid ID/date, inactive student, nonassigned teacher, standalone non-owner admin, owner, same association, other-scope reviewer, cross-scope guardians. Exact reported case: old lookup 0, projected lookup 1, eligible independent assigned teacher exists. No PII committed.

## Staging and release gates
The migration has not run; no end-to-end RPC/notification or Android device test yet. Run the full migration on an isolated staging schema/database, then test signup with synthetic independent guardian and student, teacher queue/action, admin confirmation, already linked/duplicate/wrong data, rate limit, scoped existing same-association flow and cross-association attempts. Verify ACL and RLS unchanged; confirm no unrelated scope/role changes. Verify all four trigger tables for independent and scoped insertions. Only deploy after explicit approval. Preserve original function definitions and snapshot affected profile scopes as rollback material. Graphify bootstrap/refresh could not run due to unavailable git clone authentication; refresh before merging. No merge, production SQL write, APK, or deployment.
