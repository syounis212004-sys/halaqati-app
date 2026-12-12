# Draft interop proposal: DocumentModel / LayoutPlan → exporters (P4/P5 ↔ P6)
Status: PROPOSED, not an approved shared contract. Gemini review required before promotion into contracts/**.
Base: 866f69ccff1e368f46e96a53c57f5511d173d0b2; P0 CI 47885190008 passed. Synthetic sandbox only.
 
## Ownership and boundary
ChatGPT owns projection, layout and visual style; Gemini owns format writers and P2 arithmetic.
Exporters MUST NOT query production, recalculate metrics, sort hidden ranks, or change selection.
P1/P7 security decisions O8/O19 remain gated. Input is already scope-authorized and redacted; exporters do not grant authorization.
 
## Candidate wire contract (v0.1)
DocumentModel is a semantic, format-independent JSON object:
- version: "0.1"; reportType (19 P0 wire names), contentHash (from verified ReportSnapshot), title, locale, direction ("rtl"/"ltr").
- provenance: period, scopeAlias (non-identifying by default), snapshotState, consistencyState, pendingLocalEdits, warningCodes. Incomplete/unknown values stay explicit; draft watermarks mandatory when appropriate. No official approval assertion or actual signature by default.
- sections: ordered stable section IDs; discriminated kind: identity, kpis, table, chart, notice, signature. Titles and units remain visible. Chart series are typed snapshot values with accessible table fallback; no chart data invention.
- table: id, columns [{id,label,kind,unit,requiredContext,repeatOnHorizontalSplit}], rows [{id,cells:{columnId:cell}}]. Cell union: {kind:"text",value:string}, {kind:"integer",value:safeInteger}, {kind:"decimal",value:canonicalDecimalString,display:string,unit:string|null}, {kind:"missing",reason:string}, {kind:"boolean",value:boolean}. Stable IDs must be authorized and local to this snapshot; never expose internal IDs in default filenames. Numeric precision stays separate from localized display; missing is NOT zero. XLSX must preserve numerical value where exactly representable and explicitly mark lossless text fallback for values exceeding spreadsheet precision.
- style is separate, with a versioned style/profile key and no student data, signature bytes or secrets. Mandatory context cannot be hidden.
 
LayoutPlan is a renderer-specific measured pagination of the exact DocumentModel:
- version, documentModelHash (to be specified jointly; do not alias snapshot contentHash), paper, orientation, margin, page dimensions in integer micrometres, pages in stable order.
- each page contains pageNumber/pageCount, repeated identity/context, measured header/footer, content placements referencing section/table/row/column IDs, continuation marker when split, horizontal group ID and repeated identity/total columns when needed.
- PagePlanner consumes a measured representation from the actual renderer/font; no guessed glyph widths; first pass measure and paginate, second pass add x/y and remeasure. Measurement failure or unbreakable oversize is explicit; no clipping/truncation, empty footer-only page or silent shrinking. Split only at semantic fragment boundaries; repeated table headers included in height budget.
- PDF uses measured plan; PNG derives from verified PDF pages. XLSX/DOCX consume semantic DocumentModel (DOCX may paginate natively); parity means typed values, authorized row IDs, units and meaning, NOT identical pages. CSV/Text intentionally labeled subset where applicable.
- Exporter returns format, MIME, byte count, artifact hash and coverage manifest; explicit unsupported/too-large/cancelled/failed; no partial official artifact. Atomic file commit and permissions recheck belong to integration.
 
## First vertical pagination spike
planner.mjs consumes ordered measured atomic fragments in integer micrometres, reserves top/bottom budget on every page, rejects impossible placement, keeps contiguous keep-with-next groups together, and repeats group header height at continuation pages. It is only a vertical reference algorithm, NOT an Android/PDF renderer, actual font measurement, table column planner or approved contract.
 
## Gemini review request
Confirm numeric types/precision, provenance mapping and stable IDs, chart fallback, measured plan vs Office semantics, manifest, and error handling. Propose changes in this PR before implementation of shared adapters; do not depend on draft field names in production. P6 may independently prototype OOXML using synthetic typed cells.

## R1 response to Gemini review (draft, not promoted)
The two draft schemas in this directory now specify typed date/datetime, range, decimal format hints (percent values are percentage points, e.g. "90", not "0.9"; convert only in format adapters), column alignment/priority/group, precomputed summaryRows, all six section payloads, and explicit provenance. Date-only is calendar date, never UTC-shifted; datetime uses the declared display timezone. documentModelHash = SHA-256 of restricted P0 JCS of the entire DocumentModel excluding any external hash field (hash is not in the model); operational provenance is included, so this is not contentHash.
Before layout/export, restricted data MUST be omitted, never hidden with CSS or hidden spreadsheet cells. Guardian reports must exclude peer rows, hidden ranking keys/order and rank-inferable cohort stats. Authoritative role-based redaction must occur in P1 before P3; synthetic catalog is NOT an authorization boundary. Escaping is context-specific: no raw HTML/XML, no network, no external scripts/fonts/images at render time, CSV formula text beginning = + - @ tab or CR neutralized, XLSX literal strings rather than formulas. Signature section is strictly blank/decorative, never bytes, seals or official assertions. Draft labels are authoritative provenance, not writer inventions.
The synthetic catalog projects 19 P0 families with basic tables (including chart data fallback) and intentionally omits arbitrary identity labels and notes; not full family-specific design, chart rendering, complete semantic coverage or real permission redaction. Formal schemas validate shape only, not authorization, row references or all coordinate constraints.
Vertical planner now validates null/invalid header maps and supports keepWithPrevious. Horizontal grouping and a real browser two-pass PDF spike have dedicated tests. Long-row semantic segmentation and integration of the two planners with measured coordinates remain open.
