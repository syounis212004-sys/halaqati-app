/* Instrument a throwaway reference with cell boundary IDs. Never publish the marked PDF. */
const { chromium } = require('playwright');
const fs = require('fs');
const [family='summary_compact',size='short',out='/tmp/r2-cell-probe'] = process.argv.slice(2);
if (!/^[a-z_]+$/.test(family) || !['short','medium','long'].includes(size)) throw Error('invalid fixture');
(async()=>{
  const browser=await chromium.launch({executablePath:'/usr/bin/chromium',args:['--no-sandbox']});
  const page=await browser.newPage({viewport:{width:1200,height:900}});
  const base=process.env.R2_BASE_URL||'http://127.0.0.1:4794';
  const url=family==='individual'?`${base}/student-flex/?size=${size}`:`${base}/system-v2/?family=${family}&size=${size}`;
  await page.goto(url,{waitUntil:'networkidle'});await page.evaluate(()=>document.fonts.ready);
  const manifest=await page.evaluate(()=>{
    const root=document.querySelector('#document')||document.querySelector('#report-preview');
    return [...root.querySelectorAll('table')].flatMap((table,t)=>{
      let node=table.closest('.rpt-table-wrap')||table.parentElement, heading='';
      for(let cur=node;cur&&!heading;cur=cur.parentElement){for(let prev=cur.previousElementSibling;prev&&!heading;prev=prev.previousElementSibling){if(/^H[1-6]$/.test(prev.tagName))heading=prev.textContent.trim();}}
      const section=heading||`table-${t}`;
      const lastHeader=[...table.querySelectorAll('thead tr')].at(-1);
      const headers=lastHeader?[...lastHeader.querySelectorAll('th,td')].map(x=>x.textContent.trim()):[];
      return [...table.querySelectorAll('tbody tr')].flatMap((row,r)=>[...row.querySelectorAll('td')].map((cell,c)=>{
        const id=`T${t}R${r}C${c}`;const rowFirstCell=row.cells[0]?.textContent.replace(/[AB]T\d+R\d+C\d+Z/g,'').trim()||null;
        const columnLabel=headers.length===row.cells.length ? headers[c] : null;cell.style.position='relative';
        for(const [prefix,vert,horiz] of [['A','top','left'],['B','bottom','right']]){
          const marker=document.createElement('span');marker.textContent=`${prefix}${id}Z`;
          Object.assign(marker.style,{position:'absolute',[vert]:'0',[horiz]:'0',font:'2px/2px monospace',color:'#000',direction:'ltr',zIndex:'100'});cell.append(marker);
        }
        return {id,section,table:t,row:r,column:c,columnLabel,rowFirstCell,value:cell.childNodes.length?[...cell.childNodes].filter(n=>n.nodeType===3||n.nodeType===1&&!/^[AB]T\d+R\d+C\d+Z$/.test(n.textContent)).map(n=>n.textContent).join('').trim():''};
      }));
    });
  });
  fs.writeFileSync(out+'.json',JSON.stringify({family,size,manifest},null,2));
  await page.pdf({path:out+'.pdf',format:'A4',preferCSSPageSize:true,printBackground:true});
  await browser.close();console.log('marked cells',manifest.length);
})().catch(e=>{console.error(e);process.exit(1)});
