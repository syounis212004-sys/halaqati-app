#!/usr/bin/env python3
"""Experimental tagged-reference cell coverage probe. See LIMITATIONS below.

cell-map-probe.cjs produces throwaway MARKED.pdf + manifest.json from current DOM.
Compare with UNMARKED.pdf rendered from the identical source, viewport and settings.
LIMITATIONS: reference comes from the same frontend, not an independent contract;
cell regions with no extractable text, spanning cells, missing markers and markers on
separate pages are UNTESTED. PDF text extraction, not OCR/visual verification.
Identical values exchanged between cells are intrinsically undetectable. Non-table
sections, column headings and absence/duplication of whole tables are not established
unless matched by the separate position diff; clipping can defeat text extraction.
"""
import json,re,sys
from collections import Counter, defaultdict
import fitz

MARKER=re.compile(r'^([AB])(T\d+R\d+C\d+)Z$')

def scan(path):
    doc=fitz.open(path);pages=[];marks={}
    for i,page in enumerate(doc):
        marker_boxes=[]
        for w in page.get_text('words',sort=False):
            m=MARKER.fullmatch(w[4])
            if m:
                key=(m.group(2),m.group(1));marks.setdefault(key,[]).append((i,w[:4]));marker_boxes.append(w[:4])
        boxes_by_band=defaultdict(list)
        for box in marker_boxes:
            for band in range(int((box[1]-1)//12),int((box[3]+1)//12)+1): boxes_by_band[band].append(box)
        chars=[]
        for block in page.get_text('rawdict',sort=False)['blocks']:
            for line in block.get('lines',[]):
                for span in line.get('spans',[]):
                    for char in span.get('chars',[]):
                        x0,y0,x1,y1=char['bbox'];cx=(x0+x1)/2;cy=(y0+y1)/2
                        if any(b[0]-0.1<=cx<=b[2]+0.1 and b[1]-0.1<=cy<=b[3]+0.1 for b in boxes_by_band[int(cy//12)]):continue
                        if char['c'].isspace():continue
                        chars.append((x0,y0,x1,y1,char['c']))
        pages.append(chars)
    doc.close();return pages,marks

def values(words,rect):
    x0,y0,x1,y1=rect
    return Counter(w[4] for w in words if x0 <= (w[0]+w[2])/2 <= x1 and y0 <= (w[1]+w[3])/2 <= y1)

def audit(marked,manifest_path,actual):
    expected,marks=scan(marked);observed,_=scan(actual)
    manifest=json.load(open(manifest_path,encoding='utf-8'))['manifest'];results=[]
    for c in manifest:
        pair=[]
        for side in ('A','B'):
            x=marks.get((c['id'],side),[])
            if len(x)!=1: break
            pair.append(x[0])
        if len(pair)!=2 or pair[0][0]!=pair[1][0] or pair[0][0]>=len(observed):
            results.append(('UNTESTED',c,'missing/duplicate/cross-page marker'));continue
        page=pair[0][0];a,b=pair[0][1],pair[1][1]
        box=(a[0]-1,a[1]-1,b[2]+1,b[3]+1)
        if box[2]<=box[0] or box[3]<=box[1]:
            results.append(('UNTESTED',c,'invalid bounds'));continue
        ref=values(expected[page],box);got=values(observed[page],box)
        if not ref:
            results.append(('UNTESTED',c,'no extractable reference characters'));continue
        results.append(('MATCH' if ref==got else 'DIFF',c,{'reference':dict(ref),'observed':dict(got)}))
    return results

def document_diff(marked,actual):
    """Compare all extractable character positions, excluding injected markers."""
    expected,_=scan(marked);observed,_=scan(actual)
    def positions(pages):
        return Counter((i,*(round(n*2) for n in w[:4]),w[4]) for i,page in enumerate(pages) for w in page)
    a,b=positions(expected),positions(observed)
    return {'missing':sum((a-b).values()),'extra':sum((b-a).values()),'expected_pages':len(expected),'actual_pages':len(observed)}

def main():
    if len(sys.argv)!=4: print(__doc__);return 2
    rows=audit(*sys.argv[1:]);counts=Counter(r[0] for r in rows)
    for state,c,detail in rows:
        if state!='MATCH':print(state,c['id'],'section',c['section'],'row',c['row'],'column',c['column'],'DOM value',repr(c['value']),detail)
    print('SUMMARY',dict(counts),'total',len(rows),'note: same-source reference; non-table content and semantics not independently verified')
    d=document_diff(sys.argv[1],sys.argv[3])
    print('DOCUMENT POSITION DIFF',d)
    return 1 if counts['DIFF'] or counts['UNTESTED'] or not rows or d['missing'] or d['extra'] or d['expected_pages']!=d['actual_pages'] else 0
if __name__=='__main__':sys.exit(main())
