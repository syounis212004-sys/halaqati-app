#!/usr/bin/env python3
"""Deduplicate PDF objects only after verifying page text is unchanged."""
import fitz, os, hashlib, pathlib
root=pathlib.Path('docs/report-studio-r2/system-v2/pdf')
paths=sorted(root.glob('*.pdf')); before=sum(p.stat().st_size for p in paths)
for p in paths:
    doc=fitz.open(p); baseline=[hashlib.sha256(page.get_text().encode()).digest() for page in doc]
    tmp=p.with_suffix('.optimized'); doc.save(tmp,garbage=4,deflate=True); doc.close()
    check=fitz.open(tmp); actual=[hashlib.sha256(page.get_text().encode()).digest() for page in check]; check.close()
    if baseline!=actual:
        tmp.unlink(missing_ok=True); raise RuntimeError('Page text mismatch: '+str(p))
    os.replace(tmp,p)
print(f'files={len(paths)}, bytes_before={before}, bytes_after={sum(p.stat().st_size for p in paths)}, page_text_match=true')
