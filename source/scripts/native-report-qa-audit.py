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
    expected = set("summary_compact summary_analytic recitation_matrix recitation_log weekly monthly plans individual student_trend attendance behavior_individual behavior_group points leaders awards program course_completion competition guardian".split())
    if len(rows) != 19 or {r["family"] for r in rows} != expected:
        failures.append("expected 19 unique synthetic report families")
    for row in rows:
        family = row["family"]
        if not re.fullmatch(r"[a-z_]+", family):
            raise ValueError("invalid family")
        model = json.loads((root / f"{family}-model.json").read_text(encoding="utf-8"))
        if model["reportType"] != family or model["provenance"]["scopeAlias"] != "حلقة تجريبية":
            raise ValueError("Not an expected synthetic QA model: " + family)
        for engine in ("native", "web"):
            pdf = root / f"{family}-{engine}.pdf"
            info = run("pdfinfo", str(pdf))
            match = re.search(r"^Pages:\s+(\d+)", info, re.M)
            if not match or int(match.group(1)) != int(row[f"{engine}_pages"]):
                failures.append(f"{family}/{engine}: page count")
            if pdf.stat().st_size != int(row[f"{engine}_bytes"]):
                failures.append(f"{family}/{engine}: byte count")
            page_total = int(row[f"{engine}_pages"])
            if not 1 <= page_total <= 300:
                failures.append(f"{family}/{engine}: page limit")
                continue
            geometry = run("pdfinfo", "-f", "1", "-l", str(page_total), str(pdf))
            sizes = re.findall(r"^Page\s+\d+\s+size:\s+([\d.]+)\s+x\s+([\d.]+)\s+pts", geometry, re.M)
            if len(sizes) != page_total or any(not (1 <= float(w) <= 1194 and 1 <= float(h) <= 1194 and float(w) * float(h) <= 1010000) for w, h in sizes):
                failures.append(f"{family}/{engine}: page geometry")
            text = run("pdftotext", "-enc", "UTF-8", str(pdf), "-")
            compact = normalized(text)
            if not compact or not any("\u0600" <= c <= "\u06ff" for c in compact):
                failures.append(f"{family}/{engine}: no extractable Arabic text")
            # Save the extracted text for an independent RTL and cell-by-cell review.
            (root / f"{family}-{engine}.txt").write_text(text, encoding="utf-8")
        # Credits are restricted to the two known exact duplicates for these
        # fixtures. Never inflate the separate count of physically drawn cells.
        summary_families = {"summary_compact", "summary_analytic", "weekly", "monthly"}
        visible = set(model.get("presentation", {}).get("visible", []))
        source_by_id = {section["id"]: section for section in model["sections"]}
        credits = 0
        for name, section_id, columns in (
            ("category", "emerald-categories", ["category", "count"]),
            ("week", "emerald-weekly", ["week", "hifz", "sard", "tathbit"]),
        ):
            claim = int(row.get(f"native_shared_{name}_cells", "0"))
            section = source_by_id.get(section_id, {})
            expected_shared = 0
            if (family in summary_families and section_id in visible and not section.get("summaryRows")
                    and [column["id"] for column in section.get("columns", [])] == columns):
                expected_shared = 2 * len(section.get("rows", []))
            if claim not in {0, expected_shared}:
                failures.append(f"{family}: unexpected {name} shared cells")
                continue
            credits += claim
        if int(row["native_cells"]) + credits < int(row["minimum_projected_cells"]):
            failures.append(f"{family}: projected cell count")
    for failure in failures:
        print("FAIL", failure)
    print(f"families={len(rows)} failures={len(failures)} visual_review_required=true")
    return 1 if failures else 0

if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: native-report-qa-audit.py SYNTHETIC_ARTIFACT_DIR")
    sys.exit(main(sys.argv[1]))
