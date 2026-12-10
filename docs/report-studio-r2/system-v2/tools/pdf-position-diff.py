#!/usr/bin/env python3
"""Compare position-sensitive PDF text fingerprints; not a semantic data oracle.

Usage: python pdf-position-diff.py REFERENCE_DIR ACTUAL_DIR
Input names: 19 family names × short/medium/long. The reference must be built
independently for the exact source/version, font, Chromium and print settings.
Individual PDFs require a separately generated reference, never a copied actual.
"""
import argparse
from collections import Counter
from pathlib import Path
import sys
import tempfile
import fitz

FAMILIES = 'summary_compact summary_analytic recitation_matrix recitation_log weekly monthly plans individual guardian student_trend attendance behavior_individual behavior_group points leaders awards program course_completion competition'.split()
SIZES = ('short', 'medium', 'long')

def fingerprint(path):
    result = Counter()
    with fitz.open(path) as doc:
        for page_num, page in enumerate(doc):
            for x0, y0, x1, y1, word, *_ in page.get_text('words', sort=False):
                # Half-point buckets tolerate tiny float noise while retaining location.
                result[(page_num + 1, round(x0 * 2), round(y0 * 2), round(x1 * 2), round(y1 * 2), word)] += 1
    return result

def diff(expected, actual):
    return expected - actual, actual - expected

def self_test():
    # Each record is (page, row, column, section, value); duplicate counts matter.
    base = Counter([(1, 1, 1, 'a', 'student'), (1, 1, 2, 'a', '12'), (1, 2, 1, 'a', 'student2'), (1, 2, 2, 'a', '24')])
    cases = {}
    deleted = base.copy(); deleted.subtract(Counter([(1, 1, 2, 'a', '12')])); cases['deleted_cell'] = +deleted
    duplicated = base.copy(); duplicated.update([(1, 1, 2, 'a', '12')]); cases['duplicate_cell'] = duplicated
    swapped = base.copy(); swapped.subtract(Counter([(1,1,2,'a','12'), (1,2,2,'a','24')])); swapped.update([(1,1,2,'a','24'), (1,2,2,'a','12')]); cases['swapped_values'] = +swapped
    cases['missing_column'] = Counter({k:v for k,v in base.items() if k[2] != 2})
    for name, candidate in cases.items():
        assert any(diff(base, candidate)), name
        print('PASS comparator-negative', name)
    assert not any(diff(base,base.copy()))
    print('PASS comparator-identical')
    # Real PDFs verify the extraction/diff pipeline, in addition to Counter logic.
    def make_pdf(path, entries):
        doc=fitz.open();page=doc.new_page(width=400,height=400)
        for x,y,value in entries: page.insert_text((x,y),value,fontsize=12)
        doc.save(path);doc.close()
    fixture=[(40,40,'SECTION_A'),(40,80,'student1'),(180,80,'12'),(40,110,'student2'),(180,110,'24')]
    variants={
        'deleted_cell': fixture[:2]+fixture[3:],
        'duplicate_cell': fixture+[(180,140,'12')],
        'swapped_values': fixture[:2]+[(180,80,'24'),fixture[3],(180,110,'12')],
        'missing_column': [v for v in fixture if v[0]!=180],
    }
    with tempfile.TemporaryDirectory() as tmp:
        tmp=Path(tmp);make_pdf(tmp/'base.pdf',fixture);ref=fingerprint(tmp/'base.pdf')
        for name, entries in variants.items():
            make_pdf(tmp/(name+'.pdf'),entries)
            assert any(diff(ref,fingerprint(tmp/(name+'.pdf')))), name
            print('PASS pdf-negative',name)

def main():
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('reference',type=Path,nargs='?');ap.add_argument('actual',type=Path,nargs='?');ap.add_argument('--self-test',action='store_true');args=ap.parse_args()
    if args.self_test: self_test()
    if not args.reference and not args.actual:
        if args.self_test: return 0
        ap.error('provide both PDF directories or --self-test')
    if not args.reference or not args.actual: ap.error('both directories are required')
    ok=fail=missing=0
    for family in FAMILIES:
        for size in SIZES:
            name=f'{family}-{size}.pdf';reference=args.reference/name;actual=args.actual/name
            if not reference.is_file() or not actual.is_file():
                missing+=1; print('UNTESTED missing file',name);continue
            try: r=fingerprint(reference); a=fingerprint(actual)
            except Exception as e: fail+=1;print('ERROR',name,str(e));continue
            lost,extra=diff(r,a)
            if not r: fail+=1; print('FAIL empty reference',name);continue
            if lost or extra:
                fail+=1;print('DIFF',name,'missing position-words',sum(lost.values()),'extra position-words',sum(extra.values()))
            else: ok+=1; print('MATCH',name,'position-words',sum(r.values()))
    print(f'SUMMARY matched={ok} different={fail} untested={missing} total=57')
    return 1 if fail or missing else 0
if __name__=='__main__':sys.exit(main())
