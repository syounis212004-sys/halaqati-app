/* Run with a local HTTP server rooted at system-v2, then:
   R2_BASE_URL=http://127.0.0.1:4200 node docs/report-studio-r2/system-v2/tools/mobile-table-check.cjs
   Requires Playwright and Chromium. Output is a raw, machine-readable JSON audit. */
const { chromium } = require('playwright');
const fs = require('fs');
const base = (process.env.R2_BASE_URL || 'http://127.0.0.1:4200').replace(/\/$/, '');
const output = process.env.R2_AUDIT_PATH || 'docs/report-studio-r2/system-v2/tools/mobile-table-result.json';
(async () => {
  const executablePath = process.env.CHROMIUM_PATH || '/usr/bin/chromium';
  const browser = await chromium.launch({ executablePath, args: ['--no-sandbox'] });
  const page = await browser.newPage({ viewport: { width: 320, height: 850 } });
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  try {
    await page.goto(`${base}/index.html?family=guardian`, { waitUntil: 'networkidle' });
    const narrow = await page.evaluate(() => {
      const wrap = window.HalaqatiReportUI.table({ columns: ['البند', 'القيمة'], rows: [['الحضور', '١٧']] });
      document.querySelector('#document').append(wrap);
      const table = wrap.querySelector('table');
      return { viewport: innerWidth, pageWidth: document.documentElement.scrollWidth, clientWidth: wrap.clientWidth, scrollWidth: wrap.scrollWidth, tableMinWidth: getComputedStyle(table).minWidth };
    });
    await page.goto(`${base}/matrix-stress.html?n=44`, { waitUntil: 'networkidle' });
    const matrix = await page.evaluate(async () => {
      const groups = [...document.querySelectorAll('.rpt-matrix-identity')];
      const headerColumns = groups.map(w => w.querySelector('thead tr:last-child').children.length);
      const measures = [];
      for (const wrap of groups) {
        const cells = [...wrap.querySelector('tbody tr').children];
        const position = () => cells.slice(0,3).map(cell => { const r=cell.getBoundingClientRect(); return { left:r.left, right:r.right, width:r.width }; });
        wrap.scrollLeft = 0;
        await new Promise(resolve => requestAnimationFrame(resolve));
        const before = position();
        wrap.scrollLeft = -300;
        await new Promise(resolve => requestAnimationFrame(resolve));
        measures.push({ scrollLeft:wrap.scrollLeft, maxScroll:wrap.scrollWidth-wrap.clientWidth, before, after:position(), keyboardTabIndex:wrap.tabIndex });
      }
      return { viewport:innerWidth, pageWidth:document.documentElement.scrollWidth, headerColumns, sessionColumns:headerColumns.reduce((sum,n)=>sum+n-3,0), measures };
    });
    const tests = {
      narrowTableFits: narrow.pageWidth === 320 && narrow.scrollWidth <= narrow.clientWidth + 1 && narrow.tableMinWidth === '0px',
      sessionCoverage: matrix.headerColumns.length === 6 && matrix.sessionColumns === 31,
      noPageOverflow: matrix.pageWidth === matrix.viewport,
      stickyAndScrollable: matrix.measures.length === 6 && matrix.measures.every(m => m.keyboardTabIndex === 0 && m.scrollLeft < -30 && Math.abs(m.before[0].right-m.after[0].right) <= 2 && Math.abs(m.before[1].right-m.after[1].right) <= 2 && Math.abs(m.after[0].left-m.after[1].right) <= 2 && Math.abs(m.after[2].right-m.before[2].right) > 30),
      noPageErrors: errors.length === 0,
    };
    const result = { viewport: '320x850', base, narrow, matrix, errors, tests, passed: Object.values(tests).every(Boolean) };
    fs.writeFileSync(output, JSON.stringify(result, null, 2) + '\n');
    console.log(JSON.stringify(result, null, 2));
    if (!result.passed) process.exitCode = 1;
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
