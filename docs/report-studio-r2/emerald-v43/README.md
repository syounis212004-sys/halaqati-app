# Emerald Liquid Glass V4.3 — approved visual handoff
**Approval: 2026-12-13.** Seven user-visible families, 19 existing type IDs retained. This branch is a visual implementation handoff, not a production cutover.

## Source of truth
- `design-contract.json`: approved design, family mapping, semantics and privacy requirements.
- `emerald.css`: shared vector-friendly print component styles.
- `preview.mjs` and `preview.html`: independent synthetic demonstration of the seven family layouts. No production student information or credentials.
- `INTEGRATION.md`: integration tasks, authoritative source mapping, acceptance gates.

The approved real-data PDF samples were reviewed in chat and must remain private. Do not publish them or their underlying HTML/SQL rows to this repository. Logos are resolved from authorized assets, font from the existing repository's Cairo asset (see parent report studio), and scope from the V2 snapshot. The preview is a reusable reimplementation of the approved samples, not a pixel-identical copy of the private PDFs. Its synthetic figures are not real.

## Run the standalone preview
From this directory serve static files locally (e.g. `python -m http.server 8080`); visit `preview.html`. Select one of seven families and print PDF. For production use measured page plans, not browser overflow clipping.

Do not modify or deploy database tables, relax RLS, bypass archive leases or change the 19 legacy contracts in this handoff. The existing V2 data and security layers remain the authority; only the presentation layer and user-facing catalog are being redesigned.
