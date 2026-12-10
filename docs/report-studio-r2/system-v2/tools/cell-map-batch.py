#!/usr/bin/env python3
"""Summarize the 57 tagged cell probes. No reference or result files are created."""
import importlib.util,sys
from collections import Counter
from pathlib import Path

if len(sys.argv)!=3:
    print('Usage: python3 cell-map-batch.py MARKED_DIR ACTUAL_PDF_DIR');sys.exit(2)
here=Path(__file__).parent

def module(name,file):
    spec=importlib.util.spec_from_file_location(name,here/file);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m
check=module('cellmap','cell-map-check.py');diff=module('positions','pdf-position-diff.py')
marked,actual=map(Path,sys.argv[1:]);files=Counter();cells=Counter();issues=[]
for family in diff.FAMILIES:
    for size in diff.SIZES:
        name=f'{family}-{size}';p=marked/(name+'.pdf');m=marked/(name+'.json');a=actual/(name+'.pdf')
        if not all(x.is_file() for x in (p,m,a)):
            files['UNTESTED']+=1;issues.append((name,'missing marked PDF, manifest, or actual'));continue
        try:
            rows=check.audit(p,m,a);count=Counter(x[0] for x in rows);cells.update(count)
            doc=check.document_diff(p,a)
            document_changed=bool(doc['missing'] or doc['extra'] or doc['expected_pages']!=doc['actual_pages'])
            if not rows or count['UNTESTED']:
                files['UNTESTED']+=1;issues.append((name,dict(count)))
            elif count['DIFF'] or document_changed:
                files['DIFF']+=1;issues.append((name,{'cells':dict(count),'document':doc}))
            else:files['MATCH']+=1
        except Exception as e:
            files['ERROR']+=1;issues.append((name,str(e)))
for item in issues:print(*item)
print('FILES',dict(files),'CELLS',dict(cells),'TOTAL 57')
print('Limits: same-source reference; no independent semantic oracle, non-table sections or equal-value swaps.')
sys.exit(1 if files['UNTESTED'] or files['DIFF'] or files['ERROR'] else 0)
