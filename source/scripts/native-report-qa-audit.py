#!/usr/bin/env python3
"""Audit synthetic native/WebView PDF test artifacts; requires Poppler.
This is an extraction/geometry smoke gate, NOT visual or Arabic shaping parity.
No real student data may be supplied to this script.
"""
import csv
import json
import re
import subprocess
import sys
import unicodedata
from pathlib import Path

def run(*args):
    return subprocess.check_output(args, text=True, encoding="utf-8", errors="replace")

def normalized(text):
    return "".join(c for c in unicodedata.normalize("NFKC", text)
                   if not c.isspace() and unicodedata.category(c) not in {"Cf", "Mn"})

def main(directory):
    root = Path(directory)
    failures = []
    if (root / "failures.txt").read_text(encoding="utf-8").strip():
        failures.append("device test recorded failures")
    rows = list(csv.DictReader((root / "summary.csv").open(encoding="utf-8")))
    if len(rows) != 19 or len({r["family"] for r in rows}) != 19:
        failures.append("expected 19 unique synthetic report families")
    for row in rows:
        family = row["family"]
        if not re.fullmatch(r"[a-z_]+", family):
            raise ValueError("invalid family")
        model = json.loads((root / f"{family}-model.json").read_text(encoding="utf-8"))
        assert model["reportType"] == family
        assert model["provenance"]["scopeAlias"] == "حلقة تجريبية"
        for engine in ("native", "web"):
            pdf = root / f"{family}-{engine}.pdf"
            info = run("pdfinfo", str(pdf))
            match = re.search(r"^Pages:\s+(\d+)", info, re.M)
            if not match or int(match.group(1)) != int(row[f"{engine}_pages"]):
                failures.append(f"{family}/{engine}: page count")
            if pdf.stat().st_size != int(row[f"{engine}_bytes"]):
                failures.append(f"{family}/{engine}: byte count")
            text = run("pdftotext", "-enc", "UTF-8", str(pdf), "-")
            compact = normalized(text)
            if not compact or not any("\u0600" <= c <= "\u06ff" for c in compact):
                failures.append(f"{family}/{engine}: no extractable Arabic text")
            # Save the extracted text for an independent RTL and cell-by-cell review.
            (root / f"{family}-{engine}.txt").write_text(text, encoding="utf-8")
        if int(row["native_cells"]) < int(row["minimum_projected_cells"]):
            failures.append(f"{family}: projected cell count")
    for failure in failures:
        print("FAIL", failure)
    print(f"families={len(rows)} failures={len(failures)} visual_review_required=true")
    return 1 if failures else 0

if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: native-report-qa-audit.py SYNTHETIC_ARTIFACT_DIR")
    sys.exit(main(sys.argv[1]))
