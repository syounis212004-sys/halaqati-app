#!/usr/bin/env python3
"""Audit synthetic Android report artifacts. Never certifies visual/RTL parity."""
import argparse
import json
import re
import subprocess
import unicodedata
from pathlib import Path

FAMILIES = set("summary_compact summary_analytic recitation_matrix recitation_log weekly monthly plans individual student_trend attendance behavior_individual behavior_group points leaders awards program course_completion competition guardian".split())


def normalize(value):
    value = unicodedata.normalize("NFKC", str(value))
    return "".join(c for c in value if not c.isspace() and unicodedata.category(c) != "Cf" and c != "\u0640")


def display(cell):
    kind = cell["kind"]
    if kind in ("text", "integer"):
        return str(cell["value"])
    if kind == "decimal":
        return cell["display"] + (" " + cell["unit"] if cell.get("unit") else "")
    if kind in ("date", "datetime", "range"):
        return cell["display"]
    if kind == "boolean":
        return "نعم" if cell["value"] else "لا"
    if kind == "missing":
        return "—"
    raise ValueError("Unsupported cell kind: " + kind)


def selected_values(model):
    sections = model["sections"]
    if model["reportType"] != "guardian":
        lookup = {s["id"]: s for s in sections}
        sections = [lookup[i] for i in model["presentation"]["visible"]]
    for section in sections:
        kind = section["kind"]
        if kind == "table" or kind == "chart":
            table = section if kind == "table" else section["fallbackTable"]
            for row in table.get("summaryRows", []) + table["rows"]:
                for column in table["columns"]:
                    c = row["cells"][column["id"]]
                    if c["kind"] != "missing":
                        yield (section["id"], row["id"], column["id"], display(c))
        elif kind == "kpis":
            for item in section["items"]:
                if item["cell"]["kind"] != "missing":
                    yield (section["id"], item["id"], "value", display(item["cell"]))
        elif kind == "identity":
            for i, field in enumerate(section["fields"]):
                if field["cell"]["kind"] != "missing":
                    yield (section["id"], str(i), "value", display(field["cell"]))


def extract(path):
    result = subprocess.run(["pdftotext", "-raw", "-enc", "UTF-8", str(path), "-"],
                            capture_output=True, text=True, check=True, timeout=120)
    return result.stdout


def contains(text, value):
    needle = normalize(value)
    if not needle:
        return True
    # Arabic glyph extraction may reverse characters. Treat this as a diagnostic,
    # not proof of shaping, positioning, row ownership, or repeated cell counts.
    return needle in text or needle[::-1] in text


def audit(directory):
    rows = []
    for family in sorted(FAMILIES):
        model_path = directory / (family + "-model.json")
        if not model_path.is_file():
            rows.append({"family": family, "status": "missing model"})
            continue
        model = json.loads(model_path.read_text(encoding="utf-8"))
        if model["reportType"] != family or model["provenance"]["scopeAlias"] != "حلقة تجريبية":
            raise ValueError("Not an expected synthetic QA model: " + family)
        expected = list(selected_values(model))
        for engine in ("native", "web"):
            path = directory / (family + "-" + engine + ".pdf")
            if not path.is_file():
                rows.append({"family": family, "engine": engine, "status": "missing PDF"})
                continue
            pages = extract(path).split("\f")
            # Pop only the trailing separator, not blank physical pages.
            if pages and not pages[-1].strip():
                pages.pop()
            text = normalize("".join(pages))
            missing = [{"section": s, "row": r, "column": c}
                       for s, r, c, v in expected if not contains(text, v)]
            marker = model["provenance"]["watermarkText"]
            missing_marker = [i + 1 for i, page in enumerate(pages)
                              if not contains(normalize(page), marker)]
            rows.append({"family": family, "engine": engine, "pages": len(pages), "pages_with_text": sum(bool(p.strip()) for p in pages),
                         "nonmissing_cells_checked": len(expected),
                         "unmatched_cells": missing, "pages_without_full_marker": missing_marker,
                         "status": "review" if missing or missing_marker or not pages else "text-smoke-pass"})
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    result = audit(args.directory)
    payload = {"scope": "synthetic extraction smoke test only; visual review and exact cell mapping are still required",
               "results": result}
    args.out.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    unresolved = sum(r["status"] != "text-smoke-pass" for r in result)
    print(f"{len(result)} results; {unresolved} need review")
    return int(unresolved != 0)


if __name__ == "__main__":
    raise SystemExit(main())
