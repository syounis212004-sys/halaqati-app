# v2.91.35 unified Supabase candidate — do not apply until fixtures pass

- Includes v29134 V1 and V2 protocol, all eleven head versions, batch RPC and old RPC compatibility.
- Uses existing rc_internal.change_log, xid8 top-level transaction IDs, complete MVCC snapshots, and xmin for safe retention and incremental event selection. No five-second or ten-second window for V2.
- True row deltas for ordinary historical recitation edits/inserts; deletion, dependent scope changes and capped datasets use complete paginated reconciliation. This intentionally does not promise a true row delta for every dataset.
- Account-bound opaque versions/cursors. Conservative coarse log dependencies may invalidate other accounts' datasets; do not expose rc_internal through PostgREST. RLS-visible recitation log columns only, never seq or hidden/deleted IDs. No new public tables, no business row updates.
- Head scans compact change-log metadata, not domain rows. No claim of measured CPU reduction until production observation. 30-day prune uses safe xmin; cron scheduled only when absent.
- On administrative restore, RLS-policy DDL or disabled trigger/bulk replication, rotate private epoch and discard device cursors before serving requests. Normal app and web writes remain tracked.
- Review scope: fixture RLS is simplified, not complete production policy parity; production read-only policy inspection completed. Full integration and performance testing remain necessary. Do not deploy if fixture fails.
