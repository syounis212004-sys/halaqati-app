# Emerald V4.3 — canonical page cutover

Base: release/emerald-v29150-performance (a63560355216f3201eb777aad0e1d4e6ca85b08a).
Do not release merely because the old renderer or CSS passes.

## Implementation
- Native diagnostic model is marked family-v43, with a dedicated page compositor and separate stylesheet in the real local-only WebView host. Same renderer for preview and private PDF. Keep Cairo, hash binding, draft watermark on every page, no network/scripts from data, account revalidation and existing Office bridge.
- Seven navigation families / all 19 report IDs retained. Cover, compact header, KPI cards, full page tables, horizontal identity repeats, measured maximum fitting rows and summary. A4 portrait/landscape and existing style choices. Cover and detailed appendix options passed identically to preview/PDF.
- Comprehensive: typed overview, current active roster/category, held sessions, observed status rate, Hifz/Sard/Tathbit track tables, chronological recorded endpoints when known, weekly and category charts, students with no recorded recitation, final summary. Raw source tables remain in canonical model for Office; omitted from compact PDF unless requested.
- Recitation/attendance matrix: held dates in seven-date groups, repeated number/name/category, separate tracks, unknown vs absence, educational session label, all visible active students. Staff student profile/calendar and separately recorded notes. Selected child checks unchanged; guardian remains isolated and never receives staff notes.
- Plans: RLS-scoped monthly archive targets/done (including Sard fields) and missing archive distinctly shown; current definitions kept as separate optional appendix. Archive month may overlap a requested partial month; no daily duty or plan progress inference.
- Education: structured recorded behavior counts, separately recorded public-to-staff teacher comments, no inferred score or missing-as-zero performance.
- Achievements: recorded visible badges plus existing approved award outcome RPC; other IDs retain their established evidence and permissions. Draft ranking/eligibility and full certificate/program source linkage are not newly exposed.
- Scope/archives/badges included in native revalidation. No production SQL or policy changes. Retain row limits and optimized measured renderer. The new page compositor does not deep-clone entire tables; fit search is bounded per page.

## Verified preliminary evidence (not final candidate)
Run 49240106076 / job 151484298926, commit 18593120a7163dddb13ff516019fbb01a35c1084: browser route passed all 19 synthetic IDs; synthetic comprehensive with 1694 raw rows and 44 display rows printed 8 pages, 683780 bytes. Browser elapsed 415 ms including route/layout/PDF/readback in that test. This is not real November data or physical Android performance. Artifact 16729710229 / live-host/emerald-summary_compact-1694-landscape.pdf. Visual review found half-filled table pages; subsequent commits changed the fit algorithm and row rhythm to address that. Full preliminary run superseded; final CI must rerun.
- Latest tests include 44-student native compact Android PDF, 5–8 page bound, all student identifiers present, no raw-recitation log in default PDF; canonical source/Office preservation; 19 family PDF and browser routes; matrix/archives/behavior/badge projections.
- All real-data samples remain private. Never commit student names, raw DB rows, or private sample PDFs to GitHub.

## Remaining release blockers
- Inspect actual output of latest native Android tests and compare all seven family PDFs against approved private references. Preliminary synthetic renderer is not pixel parity and lacks real organization logos. The user's circle has logo_path but center_id is null; no verified center relationship. Use an authorized logo resolver (bounded content, verified scope/hash) rather than hardcoded org logos; retain app branding. No fake logo.
- Full historical roster and same-day recitation chronology from atomic source (timestamp absent) remain unproven; use explicit unknown. Current active/closed scope is deliberate.
- Real-data November extract through final native build and physical device/network timings; prove no clipping and all rows and columns. Confirm plan archive RLS and badges RLS for actual authorized account. Check all per-family custom column presets, calendar exact parity, draft eligibility, certificate/program/competition completeness and multi-halaqa selections. Current branch is not final production or release-ready.
