#!/usr/bin/env python3
"""Compare explicit synthetic table-cell IDs with text-layer PDF occurrences.
Dependencies: Node + Playwright + Chromium, PyMuPDF. Read-only, no production data.
"""
from pathlib import Path
import collections,json,re,subprocess,sys
import fitz
ROOT=Path(__file__).resolve().parent
FAMILIES=('summary_compact','summary_analytic','recitation_matrix','recitation_log','weekly','monthly','plans','individual','guardian','student_trend','attendance','behavior_individual','behavior_group','points','leaders','awards','program','course_completion','competition')
SIZES=('short','medium','long')
NODE=r'''const {chromium}=require('playwright'),fs=require('fs');(async()=>{const b=await chromium.launch({executablePath:'/usr/bin/chromium',args:['--no-sandbox']});const p=await b.newPage();await p.setContent('<html><body></body></html>');for(const f of ['components.js','families-analytics.js','families-education.js','families-programs.js','families-recitation.js'])await p.addScriptTag({content:fs.readFileSync(f,'utf8')});let out={};for(const name of JSON.parse(process.argv[1]))for(const size of ['short','medium','long']){const x=await p.evaluate(({name,size})=>{let f=window.HalaqatiFamilies[name];if(!f)return null;let a=f({size});return [...a.querySelectorAll('tbody tr')].flatMap(r=>[...r.cells].map(c=>c.textContent.trim()).filter(v=>/^[A-Z]{1,3}\d{2,4}$/.test(v)))},{name,size});out[name+'-'+size]=x}console.log(JSON.stringify(out));await b.close()})().catch(e=>{console.error(e);process.exit(1)})'''
PATTERN=re.compile(r'(?<![A-Za-z0-9])([A-Z]{1,3}\d{2,4})(?![A-Za-z0-9])')
def main():
 try:data=json.loads(subprocess.check_output(['node','-e',NODE,json.dumps(FAMILIES)],cwd=ROOT,text=True))
 except (subprocess.CalledProcessError,json.JSONDecodeError) as exc:print('ERROR generating DOM:',exc,file=sys.stderr);return 2
 passed=failed=unverified=0
 for family in FAMILIES:
  for size in SIZES:
   key=family+'-'+size; path=ROOT/'pdf'/(key+'.pdf');ids=data.get(key)
   if family=='individual':print(key,'NOT TESTED: PDF uses separate student-flex template');unverified+=1;continue
   if ids is None:print(key,'FAIL: family unavailable in DOM');failed+=1;continue
   if not path.is_file():print(key,'FAIL: PDF missing');failed+=1;continue
   if not ids:print(key,'NOT TESTED: no explicit IDs in DOM table cells');unverified+=1;continue
   expected=collections.Counter(ids)
   try:
    with fitz.open(path) as doc:actual=collections.Counter(PATTERN.findall(' '.join(p.get_text() for p in doc)))
   except Exception as exc:print(key,'FAIL: unreadable PDF:',exc);failed+=1;continue
   diff={id:(count,actual[id]) for id,count in expected.items() if count!=actual[id]}
   # Header session labels can appear repeatedly; compare expected row-cell IDs only.
   if diff:print(key,'FAIL: ID counts differ',json.dumps(diff,ensure_ascii=False));failed+=1
   else:print(key,'PASS:',len(ids),'ID occurrences;',len(expected),'unique');passed+=1
 print(f'\nTOTAL pass={passed} fail={failed} not_tested={unverified}; expected 57 cases.')
 # An untested family is an incomplete gate, not a pass.
 return 1 if failed or unverified else 0
if __name__=='__main__':sys.exit(main())
