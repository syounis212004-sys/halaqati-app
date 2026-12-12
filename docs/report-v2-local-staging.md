# Report V2: no paid staging path (review only)

The local CI stack is isolated, using Supabase CLI 2.75.0, PostgreSQL 17, real Auth JWTs and PostgREST with synthetic fixture records. It never links a hosted project or uses production credentials. It runs the expanded candidate SQL rehearsal and tests staff/foreign/guardian/anon/revoked access at the actual RPC transport. A pass is NOT equivalent to a complete production-schema migration replay: current fixtures still use selected audited helpers and synthetic domain RPCs.

Next production-equivalence gate: obtain a reviewed schema-only export (including auth/storage policies, roles, functions, extensions, triggers and migration inventory; no real users or secrets), replay on disposable local stack, seed synthetic tenants, verify all 19 report families and Android end-to-end. Do not automatically replay the historical production ledger or run remote db reset.

Historical semantics: keep recorded attendance, dated secondary memberships and future observed membership separately from effective-dated attendance obligations. Missing past membership is unknown; only independently evidenced historical events may be imported. Use non-overlapping valid-time ranges on PG17 (range + exclusion constraint), and immutable session-specific obligation snapshots, with audit/revision for corrections.

Archive: private storage, immutable unique object names and server-side hash verification. No permanent signed URLs; check current authorization before serving sensitive student reports. Do not use a client assertion or a passed diagnostic fixture as approval. The existing private byte stage is a rehearsal, not a published archive. Signed release remains blocked until trusted snapshot, full scope, approved metrics, approval audit and actual device acceptance are proven.

References:
- https://supabase.com/docs/guides/local-development
- https://supabase.com/docs/guides/local-development/cli-workflows
- https://supabase.com/docs/guides/deployment/managing-environments
- https://www.postgresql.org/docs/17/rangetypes.html
- https://supabase.com/docs/guides/storage/security/access-control
- https://supabase.com/docs/guides/storage/serving/downloads

## Private Storage rehearsal and cache policy

The local stack creates a unique private bucket and uses only its disposable server credential. It verifies SHA-256 after server download, duplicate upload rejection with x-upsert:false, anonymous/public URL denial, teacher/guardian direct access denial and teacher upload denial. It does not deploy a cloud bucket or implement official publication.

Supabase documents that cached authenticated downloads may outlive permission changes or logout. Official reports must use a trusted server endpoint, recheck current account/session/scope on each request, serve through server-only Storage, and send Cache-Control: private, no-store. Never give a client the server credential or a durable object URL. Already downloaded files cannot be remotely revoked. References: https://supabase.com/kb/troubleshooting/storage-private-bucket-files-still-accessible-after-remove-access-or-logout and https://supabase.com/docs/guides/storage/security/access-control.
