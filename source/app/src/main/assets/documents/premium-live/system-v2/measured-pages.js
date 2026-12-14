/* Runtime diagnostic vertical pagination, using the same measured P4/P5 algorithm.
 * No PDF publication, authorization, horizontal splitting, or fallback to guessed heights. */
(()=>{'use strict';
const need=(ok,msg)=>{if(!ok)throw Error(msg)};
function tableRows(t){return [...(t.summaryRows??[]),...t.rows]}
function expectedFragments(model){
 const expected=[];
 for(const s of model.sections){
  if(s.kind==="table"&&tableRows(s).length){
   expected.push({id:s.id+":title",sectionId:s.id,role:"tableTitle",forTable:s.id});
   for(const r of tableRows(s))expected.push({id:s.id+":row:"+r.id,sectionId:s.id,tableId:s.id,rowId:r.id});
  }else{
   // Chart (including fallback table), empty table, identity, KPI, notice and signature
   // are indivisible in this first vertical adapter. Oversized block fails explicitly.
   expected.push({id:s.id+":block",sectionId:s.id});
  }
 }
 need(new Set(expected.map(x=>x.id)).size===expected.length,"AMBIGUOUS_FRAGMENT_ID");
 return expected;
}

const dims={A4:[210000,297000],A3:[297000,420000],A5:[148000,210000],Letter:[215900,279400]};
const marginPresets={narrow:{topUm:10000,bottomUm:10000,startUm:10000,endUm:10000},
 balanced:{topUm:13000,bottomUm:16000,startUm:15000,endUm:15000},
 wide:{topUm:20000,bottomUm:20000,startUm:20000,endUm:20000}};
const mm=x=>x/1000+'mm',um=x=>Math.ceil(x*25400/96)+100;
async function render(root,article,model,style){
 need(model.provenance.snapshotState==='partial'&&article.dataset.diagnostic==='true','DIAGNOSTIC_ONLY');
 const margin=marginPresets[style.margins];
 need(margin&&dims[style.paper],'INVALID_PAPER');
 let [width,height]=dims[style.paper];if(style.orientation==='landscape')[width,height]=[height,width];
 const available=width-margin.startUm-margin.endUm;
 const expected=expectedFragments(model);
 const measure=document.createElement('div');measure.id='measure';measure.style.width=mm(available);document.body.append(measure);
 const shell=()=>{const x=article.cloneNode(false);x.style.width='100%';return x};
 const meas=shell();measure.append(meas);
 const wrap=nodes=>{const x=document.createElement('div');x.className='fragment';for(const n of nodes)x.append(n.cloneNode(true));return x};
 const sectionNodes=new Map();
 for(const node of article.children){
   const id=node.dataset.modelSectionId;
   if(id!==undefined){if(!sectionNodes.has(id))sectionNodes.set(id,[]);sectionNodes.get(id).push(node);}
 }
 const bySection=id=>sectionNodes.get(id)||[];
 const header=wrap([...article.children].filter(x=>!x.dataset.modelSectionId&&!x.matches('.rpt-footer')));header.classList.add('repeat-context');
 const originalFooter=article.querySelector('.rpt-footer');need(originalFooter,'MISSING_FOOTER');
 const footer=wrap([originalFooter]);const counter=document.createElement('span');counter.className='page-number';counter.textContent='9999 / 9999';footer.append(counter);
 const parts=new Map(),headers=new Map(),tableSources=new Map();
 function indexedTable(id,nodes){
   if(tableSources.has(id))return tableSources.get(id);
   const source=nodes.find(n=>n.classList.contains('rpt-table-wrap'));need(source,'MISSING_TABLE');
   const table=source.querySelector('table');need(table,'MISSING_TABLE');
   const rows=new Map();
   [...table.querySelectorAll('tbody tr')].forEach((row,index)=>{
     need(!rows.has(row.dataset.rowId),'DUPLICATE_ROW_ID');
     rows.set(row.dataset.rowId,{row,index});
   });
   const entry={source,table,rows};tableSources.set(id,entry);return entry;
 }
 function tablePart(entry,row=null,stripe=false){
   // Clone only the shell and the requested row/header, never the entire source table.
   const {source,table:original}=entry;
   const t=source.cloneNode(false),table=original.cloneNode(false);
   for(const child of source.children){
     t.append(child===original?table:child.cloneNode(true));
   }
   for(const child of original.children){
     if(child.tagName==='TBODY'){
       if(row){const body=child.cloneNode(false);body.append(row.cloneNode(true));table.append(body);}
     }else if(!row||!['THEAD','CAPTION'].includes(child.tagName)){
       table.append(child.cloneNode(true));
     }
   }
   const f=document.createElement('div');f.className='fragment';f.append(t);
   f.dataset.part=row?'row':'header';f.dataset.stripe=stripe&&style.tableStyle==='striped'?'yes':'no';return f;
 }
 try{
   for(const e of expected){
     const nodes=bySection(e.sectionId);need(nodes.length,'MISSING_SECTION');
     if(e.role==='tableTitle'){
       const entry=indexedTable(e.sectionId,nodes);
       parts.set(e.id,wrap(nodes.filter(n=>n!==entry.source)));headers.set(e.forTable,tablePart(entry));
     }else if(e.rowId!==undefined){
       const entry=indexedTable(e.sectionId,nodes),item=entry.rows.get(e.rowId);
       need(item,'MISSING_ROW');parts.set(e.id,tablePart(entry,item.row,item.index%2===1));
     }else parts.set(e.id,wrap(nodes));
   }
   meas.append(header,footer,...parts.values(),...headers.values());
   const faces=await document.fonts.load(style.fontWeight+' '+style.fontSize+'px HalaqatiCairo','حلقاتي');
   await document.fonts.ready;
   need(faces.length>0&&faces.every(f=>f.status==='loaded')&&document.fonts.check(style.fontWeight+' '+style.fontSize+'px HalaqatiCairo','حلقاتي'),'FONT_NOT_READY');
   const heightOf=n=>{const h=n.getBoundingClientRect().height;need(Number.isFinite(h)&&h>0,'UNMEASURABLE_FRAGMENT');return um(h)};
   const fragments=expected.map(e=>{
     const {role,forTable,...part}=e;
     return {...part,heightUm:heightOf(parts.get(e.id)),keepWithNext:role==='tableTitle'};
   });
   const tableHeaders=Object.fromEntries([...headers].map(([k,v])=>[k,heightOf(v)]));
   const plan=HalaqatiMeasuredPlanner.planMeasured({
      paper:style.paper,orientation:style.orientation,direction:model.direction,documentModelHash:model.contentHash,
      margins:margin,headerHeightUm:heightOf(header),footerHeightUm:heightOf(footer),fragments,tableHeaders
   });
   need(plan.pages.length>0&&plan.pages.length<=300,'PAGE_LIMIT');
   const placement=plan.pages.flatMap(p=>p.placements.filter(q=>q.kind==='fragment'));
   need(placement.length===expected.length&&placement.every((p,i)=>p.fragmentId===expected[i].id&&p.sectionId===expected[i].sectionId&&
       (expected[i].rowId===undefined||p.rowId===expected[i].rowId)),'PLACEMENT_COVERAGE');
   measure.remove();root.replaceChildren();root.dataset.mode='paged';
   const pageStyle=document.createElement('style');
   pageStyle.textContent='@page{size:'+mm(width)+' '+mm(height)+';margin:0;background:white;@bottom-left{content:none}@bottom-right{content:none}}';
   document.head.append(pageStyle);
   const seen=[],overflowChecks=[],sheets=document.createDocumentFragment();
   for(const pg of plan.pages){
     const sheet=document.createElement('div');sheet.className='sheet';sheet.dataset.page=String(pg.pageNumber);
     sheet.style.width=mm(width);sheet.style.height=mm(height-100);
     sheet.classList.add(style.economic?'sheet--economy':'sheet--emerald');
     if(style.pattern&&!style.economic){
       const ns='http://www.w3.org/2000/svg';
       for(const bottom of [false,true]){
         const svg=document.createElementNS(ns,'svg');svg.setAttribute('class','sheet__ornament'+(bottom?' sheet__ornament--bottom':''));svg.setAttribute('viewBox','0 0 80 80');svg.setAttribute('aria-hidden','true');
         for(const [radius,stroke] of [[34,'#b7d9c4'],[27,'#9dcbb0'],[18,'#c6e1cf']]){
           const p=document.createElementNS(ns,'polygon');
           const points=Array.from({length:16},(_,i)=>{const a=i*Math.PI/8-Math.PI/2,r=i%2?radius*.765:radius;return (40+r*Math.cos(a)).toFixed(2)+','+(40+r*Math.sin(a)).toFixed(2)}).join(' ');
           p.setAttribute('points',points);p.setAttribute('fill','none');p.setAttribute('stroke',stroke);p.setAttribute('stroke-width','1');svg.append(p);
         }
         sheet.append(svg);
       }
     }
     const doc=shell();sheet.append(doc);sheets.append(sheet);
     for(const pl of pg.placements){
       const src=pl.kind==='header'?header:pl.kind==='footer'?footer:pl.kind==='tableHeader'?headers.get(pl.tableId):pl.kind==='fragment'?parts.get(pl.fragmentId):null;
       need(src,'MISSING_PLACEMENT_SOURCE');
       const box=document.createElement('div');box.className='placed';box.dataset.placementId=pl.id;
       box.style.left=mm(pl.xUm);box.style.top=mm(pl.yUm);box.style.width=mm(pl.widthUm);box.style.height=mm(pl.heightUm);
       const copy=src.cloneNode(true);
       if(pl.kind==='footer')copy.querySelector('.page-number').textContent=pg.pageNumber+' / '+pg.pageCount;
       box.append(copy);doc.append(box);
       if(pl.kind==='fragment')seen.push(pl.fragmentId);
       overflowChecks.push({box,copy,id:pl.id});
     }
   }
   // Complete DOM writes first; then run the same overflow checks in one read phase.
   root.append(sheets);
   for(const {box,copy,id} of overflowChecks){
     const b=box.getBoundingClientRect(),c=copy.getBoundingClientRect();
     need(c.height<=b.height+.5&&copy.scrollWidth<=box.clientWidth+2,'DOM_OVERFLOW:'+id);
   }
   need(seen.length===expected.length&&seen.every((id,i)=>id===expected[i].id),'RENDER_COVERAGE');
   root.dataset.pageCount=String(plan.pages.length);
   root.dataset.fragmentCount=String(seen.length);
 }finally{measure.remove()}
}
window.HalaqatiLivePages=Object.freeze({render});
})();
