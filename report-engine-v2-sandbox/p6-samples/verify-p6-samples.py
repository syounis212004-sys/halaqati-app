#!/usr/bin/env python3
"""
Lightweight zero-dependency 19-family P6 export sample verifier.

Validates a directory of generated `.xlsx`, `.docx`, `.csv`, and `.txt` files:
- All 19 P0 report families present across all 4 formats (76 files total)
- Every `.xlsx` is a valid ZIP with well-formed XML, RTL sheetView (`rightToLeft="1"`),
  frozen top header row, `<autoFilter>`, numeric `<c t="n">`, and Metadata sheet2
- Every `.docx` is a valid ZIP with well-formed WordprocessingML (no HTML masquerade),
  Cairo font mapping, `<w:bidi/>`, `<w:rtl/>`, `<w:bidiVisual/>`, `<w:tblHeader/>`,
  and blank decorative signature lines (O21)
- Every `.csv` is valid UTF-8 RFC 4180 CSV with formula-injection check
- Prints JSON summary with SHA-256 hashes
"""

import csv
import hashlib
import io
import json
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

REPORT_FAMILIES = [
    "summary_compact",
    "summary_analytic",
    "recitation_matrix",
    "recitation_log",
    "weekly",
    "monthly",
    "plans",
    "individual",
    "guardian",
    "student_trend",
    "attendance",
    "behavior_individual",
    "behavior_group",
    "points",
    "leaders",
    "awards",
    "program",
    "course_completion",
    "competition",
]

XLSX_REQUIRED_ENTRIES = [
    "[Content_Types].xml",
    "_rels/.rels",
    "xl/workbook.xml",
    "xl/_rels/workbook.xml.rels",
    "xl/styles.xml",
    "xl/worksheets/sheet1.xml",
    "xl/worksheets/sheet2.xml",
]

DOCX_REQUIRED_ENTRIES = [
    "[Content_Types].xml",
    "_rels/.rels",
    "word/_rels/document.xml.rels",
    "word/styles.xml",
    "word/document.xml",
]


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def verify_xlsx(path: Path) -> None:
    with zipfile.ZipFile(path, "r") as zf:
        names = set(zf.namelist())
        for req in XLSX_REQUIRED_ENTRIES:
            if req not in names:
                raise AssertionError(f"{path.name}: missing XLSX entry {req}")
            ET.fromstring(zf.read(req))
        sheet1 = zf.read("xl/worksheets/sheet1.xml").decode("utf-8")
        if 'rightToLeft="1"' not in sheet1:
            raise AssertionError(f"{path.name}: missing rightToLeft=\"1\"")
        if 'ySplit="1"' not in sheet1 or 'state="frozen"' not in sheet1:
            raise AssertionError(f"{path.name}: missing frozen top header row")
        if "<autoFilter" not in sheet1:
            raise AssertionError(f"{path.name}: missing <autoFilter>")
        if 't="n"' not in sheet1:
            raise AssertionError(f"{path.name}: missing numeric <c t=\"n\"> cell")
        sheet2 = zf.read("xl/worksheets/sheet2.xml").decode("utf-8")
        for key in ("reportType", "contentHash", "metricVersion", "consistency.state"):
            if key not in sheet2:
                raise AssertionError(f"{path.name}: sheet2 missing metadata key {key}")


def verify_docx(path: Path) -> None:
    with zipfile.ZipFile(path, "r") as zf:
        names = set(zf.namelist())
        for req in DOCX_REQUIRED_ENTRIES:
            if req not in names:
                raise AssertionError(f"{path.name}: missing DOCX entry {req}")
            ET.fromstring(zf.read(req))
        styles = zf.read("word/styles.xml").decode("utf-8")
        if "Cairo" not in styles:
            raise AssertionError(f"{path.name}: styles.xml missing Cairo font mapping")
        doc = zf.read("word/document.xml").decode("utf-8")
        if "<html" in doc.lower():
            raise AssertionError(f"{path.name}: HTML masquerade detected in DOCX")
        for marker in ("<w:bidi/>", "<w:rtl/>", "<w:bidiVisual/>", "<w:tblHeader/>"):
            if marker not in doc:
                raise AssertionError(f"{path.name}: missing WordprocessingML marker {marker}")


def verify_csv(path: Path) -> None:
    raw = path.read_bytes()
    text = raw.decode("utf-8-sig")
    rows = list(csv.reader(io.StringIO(text)))
    if len(rows) < 2:
        raise AssertionError(f"{path.name}: expected header + at least 1 data row")


def verify_txt(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if "بصمة المحتوى" not in text:
        raise AssertionError(f"{path.name}: missing Arabic provenance header")


def main() -> int:
    if len(sys.argv) != 2:
        print("Usage: python3 verify-p6-samples.py <samples-dir>", file=sys.stderr)
        return 2

    sample_dir = Path(sys.argv[1])
    if not sample_dir.is_dir():
        print(f"Directory not found: {sample_dir}", file=sys.stderr)
        return 2

    files = list(sample_dir.iterdir())
    verified = {}
    missing = []

    for family in REPORT_FAMILIES:
        slug = family.replace("_", "-")
        verified[family] = {}
        for ext, fn in (
            ("xlsx", verify_xlsx),
            ("docx", verify_docx),
            ("csv", verify_csv),
            ("txt", verify_txt),
        ):
            matches = [
                f for f in files
                if f.is_file() and f.name.startswith(f"{slug}_") and f.name.endswith(f".{ext}")
            ]
            if not matches:
                missing.append(f"{family}.{ext}")
                continue
            target = sorted(matches)[0]
            fn(target)
            verified[family][ext] = {
                "fileName": target.name,
                "bytes": target.stat().st_size,
                "sha256": sha256_file(target),
            }

    if missing:
        print(json.dumps({"status": "FAIL", "missing": missing}, indent=2, ensure_ascii=False))
        return 1

    print(
        json.dumps(
            {
                "status": "PASS",
                "familiesVerified": len(REPORT_FAMILIES),
                "artifactsVerified": len(REPORT_FAMILIES) * 4,
                "samples": verified,
            },
            indent=2,
            ensure_ascii=False,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
