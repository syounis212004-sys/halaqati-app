# Halaqati Report Studio — visual design R1 (review candidate)

## Scope and governance
Owner-selected: modern analytical visual direction (B), fully customizable colors, Cairo, per-report logo, smart mixed report center, interactive plus real PDF preview. The remaining visual choices are delegated proposals and subject to visual review. No changes to production screens, main, Supabase, P0 canonical data, or Gemini branches. No production integration until gates and design approval.

Current app inspection: ReportsAndTools.kt ReportsScreen already embeds a ModalBottomSheet with ReportStudioControls.kt and a preview dialog. Evolve that experience into a standalone, adaptive report workspace; reuse HalaqatiTheme Cairo typography and existing role/work-mode navigation. Do not replace or remove legacy reporting until the new flow is verified.

## UX
1. Center: searchable catalog of all 19 types, grouping by intent, favorites/recent/archive, role and work-mode filtering. Small phones single or two-column responsive cards. Large windows list/detail and side inspector.
2. Setup: scope cascade authorized by server, dates and shortcuts, advanced filters collapsed by default. Explicit Prepare; changes to data selection mark preview stale and disable export. No silent query on every edit.
3. Preview: interactive data presentation and actual paginated PDF viewer with page counter/zoom. Distinct status for current, previous, cached, diagnostic and failed; keep warning visible. Local style edits do not re-fetch/recompute analytics.
4. Studio: basic presets and advanced editor. Color/contrast, per-report logo, header variants, density, paper/orientation, optional cover, semantic section order and optional visibility, column selection/order, chart choice, blank decorative signatures, print grayscale. Mobile inspector is a separate screen or modal with sticky action; tablet landscape side inspector. Every required context, required warning and required column remains non-removable.
5. Archive: account-scoped list/cards and filters, explicit revision creation, immutable official artifact, preview protected by live permission/lease. Template storage separate from archived data. No fake approval, no signature image or official claim.

## Visual defaults (proposed)
Cairo regular/medium/semibold/bold, 16-20sp headings and 14sp body in app, 12sp supporting text; touch target >=48dp; 4dp spacing unit, gaps 8/12/16/24dp, 12-16dp card radius. RTL layout; isolate numeric/date spans. Screen palette follows app light/dark; printed document always independent white background.
Default accent #2459A6, ink #172840, muted #65768B, surface #FFFFFF, background #F1F5F9, line #DCE5EF. Allow arbitrary validated colors, derive accessible foreground and neutral data/text ink; low-contrast accent cannot replace body text. Color status is accompanied by text/icon; no red/green-only semantics. Neutral/unknown not zero.
Print: A4 portrait default, wide matrix landscape/automatic horizontal groups; A3/A5/Letter options gated by measured layout. 10-12mm margins, Cairo 10-11pt body, compact floor 8.5pt; white header with accent rule or colored band, 4-6 KPIs, repeat table headings/context, compact page footer with actual page number/count. Cover only optional long reports. Charts with accessible value table. Economic monochrome preserves distinctions. No clipping or hidden content to fit pages.

## Family design map (all 19)
| Report type | Primary layout |
|---|---|
| summary_compact | Executive KPI strip and compact summary |
| summary_analytic | KPI + trend + period comparison + detailed rows |
| weekly | Held-session/weekly activity analysis |
| monthly | Month trend, plan progress, comparison and rows |
| recitation_matrix | Student/session heatmap with pinned student+total, both axes split |
| recitation_log | Chronological per-entry table |
| attendance | Held/expected vs recorded denominator and state distribution |
| individual | Student profile + paths + progress and timeline |
| guardian | Authorized child only, no peer rank/order/cohort metrics |
| student_trend | Student trend + observations and missing data labels |
| plans | Frozen target and achieved/remaining, separate estimated forecast |
| behavior_individual | Student rubric and evaluation history |
| behavior_group | Rubric criteria overview + authorized group table |
| points | Balance and scoped movement ledger |
| leaders | Competition-rank table, ties and eligibility |
| awards | Eligibility criteria and winners; no invented rank |
| competition | Event/scope, results, tie and visibility policies |
| program | Program progression and participant milestones |
| course_completion | Completion and assessment results |

## Design integration constraints
Render the same approved DocumentModel and validated LayoutPlan; never compute metrics in renderer. No arbitrary HTML injection or remote runtime resources. Local Cairo bundled; no new chart library until minSdk23, offline RTL, PDF export and APK delta evidence. Vico/ECharts/Paged.js are reference candidates, not commitments. Actual PDF from measured planner/renderer, not HTML pretending to be PDF. XLSX semantic cells and native DOCX flow preserve authorized data; no forced visual pixel parity. A12 freeze clears visible state, never wipes cache/Outbox; official export only with independently trusted fresh reauthorization. 
Style persistence: separate user/account + role + scope + report family + schema version; templates may be personal or authorized organizational, validate and migrate; current settings cannot cross account boundary. 
## R1 visual evidence and limits
A standalone, offline HTML design prototype was exercised in Chromium against all 19 report selections and controls, including 320/375/430 CSS pixel viewports, search/favorites (prototype), palette/density/chart toggles, session-only save/restore and stale preview suppression. It is delivered separately to the product owner for review, not embedded in this branch. Prototype uses synthetic values and local font fallback if Cairo is unavailable, not native Android and not the real pagination/PDF engine. No approval implied.
## Review gate
Product owner reviews visual direction first; next iteration should test 320dp actual Compose and tablet, long Arabic names, real Cairo, accessibility contrast, family-specific screenshots, measured pagination with 121 students/31 sessions and real PDF preview. Confirm shared schema and P6 before linking; retain previous legacy route. No production release.
