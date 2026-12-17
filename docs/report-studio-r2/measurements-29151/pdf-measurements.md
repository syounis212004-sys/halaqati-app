## Matched browser print tests

From the 2.91.51 checkout after applying the Emerald print fix, place bench.mjs, env.sh, summarize.py, and visual.py in the parent directory. Use Playwright for Node, Chromium, pdfinfo, pdffonts, PyMuPDF and NumPy already installed on the measurement host.

```bash
git show 4f463f684758c9a88a5c85c5cd0f503592dfe59c:source/app/src/main/assets/documents/premium-live/system-v2/emerald-family-pages.js > ../before.js
source ../env.sh
node ../bench.mjs ../paired 30 > ../paired.log
python ../summarize.py ../paired.log
python ../visual.py ../paired
node report-engine-v2-sandbox/integration/verify-live-premium-host.mjs ../green
```

Chromium 156.0.8078.79 on Debian 13, one browser with separate fresh page contexts. Tests alternated old-first and new-first pairs. One warmup per variant and scenario excluded, then 30 samples per variant. The host CPU was shared with concurrent checks. No external network or production records were used. The synthetic analytic fixture displays 200 rows. The compact fixture models 1694 source rows and displays 44 students. Both use the same existing host probe models across versions. Only the Emerald JS asset changes between variants.

readyMs measures from local request interception setup through DOM ready detection. printMs measures Playwright PDF generation, transfer and file write. Their sum excludes checks performed by the test between these stages. report-dom, report-assets and report-pages are nested browser marks in ms, including asset readiness and page composition. heap samples JavaScript heap bytes after printing, excluding renderer/native allocations. localCount and localBytes measure intercepted local resources including print assets. external counts are zero. Median averages the middle two values. P95 uses the 29th sorted value. Negative percentage change indicates reduction. The last pair of each scenario is checked for visual equivalence.

The Android WebView benchmark is separate. Its analytical workload uses 20 students over ten dates. MediaStore measurements exclude server authorization. No sharing recipient is launched.
