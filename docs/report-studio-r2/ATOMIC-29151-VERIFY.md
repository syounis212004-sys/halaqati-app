# Atomic revision V2 on 2.91.51

## Live database check

PostgreSQL 17, read-only transactions, UTC, 15 s statement timeout. No schema, policy, data, or gate changes. All scoped comparisons used SET LOCAL ROLE authenticated and transaction-local subject claims, without a client JWT. The RPC and its gate were stable invoker functions. Authenticated had EXECUTE, anon and service_role did not. The production gate returned false. For positive tests we used only the deployed SQL SELECT from pg_get_functiondef with explicit parameters and a true gate literal inside the test query. This exercises current RLS but does not test a real enabled PostgREST request.

For the largest eligible teacher scope by closed session count, the 30 days ending at the latest closed session contained 24 sessions, 966 attendance and 515 recitation rows. With each of all/all, general_hifz/tasmee and tathbit/all, independent reads matching Android's filters and columns produced identical JSONB for circle, centers, active roster, categories and closed sessions. Atomic evidence equalled report_v2_atomic_session_candidate in each case (18/18 comparisons). An authorized teacher, supervisor and platform admin received snapshots. An unrelated teacher and a guardian received denied. A fresh proof returned match, a null snapshot and 156 bytes versus 586,163 for the full snapshot (99.97% fewer UTF-8 JSON bytes). No inactive/frozen account or association-only admin fixture was available in scope. Revocation during a request and the real JWT path still require staged tests. Keep global activation gated until those checks pass.

## Query cost

Before these tests, the main authenticated pg_stat_statements entry for the legacy atomic candidate had 52 calls averaging 828.28 ms, maximum 2655.55 ms, 704,628 shared hits, zero reads. This mixed workload cannot establish an improvement.

One EXPLAIN (ANALYZE, BUFFERS) on the underlying legacy SELECT took 3832.85 ms at the root during concurrent probes. Indexed attendance bitmap heap scans consumed 2625.19 ms over 24 loops (26,438 shared hits) and indexed recitation scans 988.85 ms (17,365 hits). Neither scan discarded rows by filter. The plan found the relevant rows efficiently. Separate probes over 100 already-visible attendance rows measured aggregate time less the supplying CTE scan. Extra calls to may_access_record took 129.05 ms, can_access_student 72.35 ms, current_role 1.93 ms and assoc_ok(assoc_of_student(...)) 1.90 ms. These are isolated additional costs. PostgreSQL may short-circuit conditions, so do not sum them as exact policy time. No evidence justifies adding indexes or weakening RLS.

The deployed V2 proof re-executes that RLS-heavy candidate. The existing log_change trigger covers inserts, updates, deletes and truncates for profiles, associations, memberships, circles, students, sessions, categories and recitations. It misses centers entirely and truncation of attendance and notes. A Room sync cursor alone cannot attest to this snapshot. A safe proof needs complete invalidation including old and new scopes on moves, permission and policy changes, and commit ordering. A sequence maximum alone can miss a late commit. Do not accept a local hit based on age or that cursor.

## Interleaved live database timings

Thirty rounds, each with three sequential EXPLAIN (ANALYZE, BUFFERS) calls on the same teacher scope and 30-day all/all filter, each in its own read-only transaction. Each query materialized the result once and measured its JSON text length. Execution time excludes planning, network, client, and Android memory. The scoped data were live, without a long-held snapshot. The hit count was constant per arm. A few diagnostic probes ran concurrently in early rounds.

| Query | n | Median ms | P95 ms (nearest rank) | Median vs old | Shared hits | Physical reads |
|---|---:|---:|---:|---:|---:|---:|
| Old atomic RPC alone | 30 | 2584.97 | 3508.99 | +0.00% | 47067 | 0 |
| V2 full SELECT | 30 | 2678.39 | 3508.03 | +3.61% | 47593 | 0 |
| V2 proof SELECT, mismatched digest | 30 | 2666.30 | 4081.98 | +3.15% | 47593 | 0 |

The old JSON was 532,938 bytes in the parity check, excluding metadata fetched separately by Android. The timed proof used a valid-form all-zero digest to exercise the full comparison path without returning records. The 156-byte successful match above was verified separately. Neither timing measures the entire save path. A smaller response did not reduce median database time.

## Changes and gates

The staff reader now consumes the role already checked before and after the repository RPC. It keeps the original binding, mutation epoch, local queues and subsequent authorization boundaries. On each enabled legacy staff read this removes two profile and two circle lookups by construction. On V2 the source is one snapshot, reopen one proof and prepared PDF publication two proofs, plus one for sharing. These are call-site counts excluding transport retries. They are not production device measurements.

The special RPC migration was tested in isolated PostgreSQL 17.5 against the prior production body. Only presentation expressions changed. The installed body hash is 4fc6db692c890fd774e6bda9deeb8cb7. Authenticated invoker, denial and original row metadata checks passed.

The teacher canary fixture covers signed-in cohort selection, denied circles, inactive, frozen, pending, guardian, admin and supervisor profiles. The scoped counter fixture is separate and is not deployed. With 900 added synthetic recitations, 30 interleaved hash and scoped proof calls on PostgreSQL 17.5 measured 122.378/196.036 and 2.166/16.217 ms median/P95 under shared CPU load. Production changes require historical and hidden-row RLS dependency proof, contention and WAL verification. Do not enable this new endpoint by changing the V2 gate.

[Browser measurements](measurements-29151/pdf-measurements.md) cover print, readiness, component timings, resource sizes, heap and image comparison. The raw [SQL trials](measurements-29151/production-sql.txt) columns are iteration, variant, execution milliseconds, shared hits and physical reads.

## Android and staged rollout

[API 35 job](https://github.com/syounis212004-sys/halaqati-app/actions/runs/49571252873/job/152642497559) passed the 8 live PDF and 2 archive tests, including PDF extraction for the 19 families. [Timings](measurements-29151/android-api35.csv) are from 30 measured runs after warmup, using a synthetic analytical report with 20 students and 10 dates. Fresh staging took 575.672 ms median and 745.398 ms P95. In-memory lookup of the same staged PDF took 0.031 and 0.039 ms. The latter excludes first-page rendering, file storage and authorization. Android measurements are post-change only.

The model through first rasterized page took 738.63 ms median and 906.82 ms P95. A style reprint took 567.86 and 614.85 ms. Publishing the existing 637311-byte PDF to MediaStore with two synthetic verifiers and readback took 21.01 and 24.56 ms. These exclude network I/O and the share chooser. Java heap was sampled after the workload, not at peak. WebView layout includes loading assets. Keep Android printing at 600 dpi, retain the bounded preview and existing raster/logo validation. No reductions to Arabic type quality were needed.

After the read-only measurements above, the tested teacher canary gate was installed on production. Only authenticated teachers whose UUID digest begins with c are eligible. This targets approximately 1/16 of teachers, not an exact user count. A live RLS-scoped invocation returned 586163 bytes and matched a 156-byte proof with null snapshot. Global rollout remains off. Disable by restoring the previous constant-false function in the canary fixture. The client refuses to release an existing proof-bearing file on an unsupported response.

[30 live successful matches](measurements-29151/production-match.txt) after activation, same authenticated role and original 30-day scope, using EXPLAIN ANALYZE BUFFERS. All 30 returned a matching digest without a snapshot. Median 2659.30 ms, P95 2899.15 ms. These were collected after the original interleaved series. Two serial checks still preclude the requested 0.5–1.5 second save in that scope. Do not infer a user-perceived improvement percentage from the browser and database measurements. Physical-device tap-to-file, mobile network, actual chooser and peak memory measurements are outstanding.
