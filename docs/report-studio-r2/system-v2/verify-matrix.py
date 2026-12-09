#!/usr/bin/env python3
"""Compare every visible PDF matrix cell against the actual synthetic DOM fixture.
Requires Node, Playwright, Chromium and PyMuPDF. No production data involved.
"""
import collections, json, re, subprocess, sys, unicodedata
from pathlib import Path
import fitz
ROOT=Path(__file__).resolve().parent
NODE=r'''const {chromium}=require('playwright'),fs=require('fs');(async()=>{const b=await chromium.launch({executablePath:'/usr/bin/chromium',args:['--no-sandbox']});const p=await b.newPage();await p.setContent('<html><body></body></html>');for(const f of ['components.js','families-recitation.js'])await p.addScriptTag({content:fs.readFileSync(f,'utf8')});let o={};for(const n of [44,121,200])o[n]=await p.evaluate(n=>{const doc=HalaqatiFamilies.recitation_matrix({size:n});return Array.from(doc.querySelectorAll('table')).map(t=>({headers:Array.from(t.querySelectorAll('thead tr:last-child th')).map(x=>x.textContent),rows:Array.from(t.querySelectorAll('tbody tr')).map(r=>Array.from(r.cells).map(c=>c.textContent))}))},n);console.log(JSON.stringify(o));await b.close()})().catch(e=>{console.error(e);process.exit(1)});'''
def normalized(s):
 s=unicodedata.normalize('NFKC',s)
 # PDF may emit Arabic words and numeric spans in visual order. Compare glyph multiset,
 # not reading order; presentation ligatures and bidi formatting are normalized.
 return ''.join(sorted(c for c in s if not c.isspace() and unicodedata.category(c) not in ('Cf','Mn')))
def verify(n,tables):
 expected={(row[0],re.search(r'J\d\d',headers[j]).group()):normalized(row[j]) for t in tables for headers in [t['headers']] for row in t['rows'] for j in range(3,len(headers))}
 path=ROOT/'pdf'/f'matrix-{n}x31.pdf';doc=fitz.open(path);actual=collections.defaultdict(list); issues=[]
 expected_groups={tuple(sorted(re.search(r'J\d\d',h).group() for h in t['headers'] if re.search(r'J\d\d',h))) for t in tables}; seen_groups=set()
 for page_no,page in enumerate(doc,1):
  words=page.get_text('words'); ids=[w for w in words if re.fullmatch(r'S\d{3}',w[4])]; heads=[w for w in words if re.fullmatch(r'J\d{2}',w[4])]
  # Separate consecutive tables on a page by header y; column header center is
  # estimated from J token and adjacent ISO date, not the order of extracted text.
  headys=sorted(set(round((h[1]+h[3])/2,1) for h in heads))
  for hi,hy in enumerate(headys):
   hs=[h for h in heads if abs((h[1]+h[3])/2-hy)<1]; next_y=headys[hi+1] if hi+1<len(headys) else page.rect.height-20
   group=tuple(sorted(h[4] for h in hs));seen_groups.add(group)
   if group not in expected_groups:issues.append(f'page {page_no}: unexpected session group {group}')
   session_centers=[]
   for h in hs:
    date=next((w for w in words if re.fullmatch(r'2026-10-\d{2}',w[4]) and abs(w[1]-h[1])<3 and 0<w[0]-h[2]<20),None)
    if not date:issues.append(f'page {page_no}: missing date for {h[4]}');continue
    session_centers.append((h[4],(h[0]+date[2])/2))
   if not session_centers:continue
   group_ids=sorted((x for x in ids if hy<(x[1]+x[3])/2<next_y),key=lambda x:x[1])
   for j,r in enumerate(group_ids):
    cy=(r[1]+r[3])/2; before=(group_ids[j-1][1]+group_ids[j-1][3])/2 if j else hy+10; after=(group_ids[j+1][1]+group_ids[j+1][3])/2 if j+1<len(group_ids) else min(next_y-8,cy+(cy-before))
    ymin=(before+cy)/2; ymax=(after+cy)/2
    # Equal table columns; use J centers plus the center of the total column to
    # define the right boundary. Last group's lone day spans remaining width.
    xright=max(x for _,x in session_centers)+(abs(session_centers[0][1]-session_centers[1][1])/2 if len(session_centers)>1 else 100)
    for sid,cx in session_centers:
     gap=min([abs(cx-other) for _,other in session_centers if other!=cx] or [200]); left=cx-gap/2; right=min(cx+gap/2,xright)
     cell=[w[4] for w in words if ymin<(w[1]+w[3])/2<ymax and left<(w[0]+w[2])/2<right]
     actual[(r[4],sid)].append(normalized(''.join(cell)))
 if seen_groups!=expected_groups:issues.append(f'missing session groups: {expected_groups-seen_groups}')
 mismatches=[]
 for key,value in expected.items():
  found=actual.get(key,[])
  if len(found)!=1 or found[0]!=value:mismatches.append((key,value,found))
 extras=set(actual)-set(expected)
 print(f'{n}: expected={len(expected)}, found={len(actual)}, mismatch={len(mismatches)}, extras={len(extras)}, header_issues={len(issues)}, session_groups={len(seen_groups)}/{len(expected_groups)}')
 for item in mismatches[:8]:print('  mismatch',item)
 for item in issues[:4]:print(' ',item)
 return bool(mismatches or extras or issues)
def main():
 try:data=json.loads(subprocess.check_output(['node','-e',NODE],cwd=ROOT,text=True))
 except Exception as e:print('DOM generation failed:',e,file=sys.stderr);return 2
 failed=False
 for n in (44,121,200):failed=verify(n,data[str(n)]) or failed
 return 1 if failed else 0
if __name__=='__main__':sys.exit(main())
