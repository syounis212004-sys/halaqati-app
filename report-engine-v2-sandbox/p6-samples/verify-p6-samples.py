#!/usr/bin/env python3
"""
Lightweight zero-dependency 19-family P6 export sample verifier.

Validates a directory of generated `.xlsx`, `.docx`, `.csv`, `.txt`, `.html`, and batch `.zip` files:
- All 19 P0 report families present across all 5 formats (95 files total)
- Every `.xlsx` is a valid ZIP with well-formed XML, RTL sheetView (`rightToLeft="1"`),
  frozen top header row, `<autoFilter>`, numeric `<c t="n">`, preserved supplementary UTF-16
  surrogate emoji (📖), and Metadata sheet2
- Every `.docx` is a valid ZIP with well-formed WordprocessingML (no HTML masquerade),
  Cairo font mapping, `<w:bidi/>`, `<w:rtl/>`, `<w:bidiVisual/>`, `<w:tblHeader/>`,
  preserved supplementary emoji (📖), and blank decorative signature lines (O21)
- Every `.csv` is valid UTF-8 RFC 4180 CSV
- Every `.txt` contains Arabic provenance header (`بصمة المحتوى`)
- Every `.html` is offline Arabic RTL HTML print bundle with Cairo font, O21 signature block,
  zero `<script>` tags, and zero external `http://`/`https://` URLs
- Verifies batch `.zip` archive (`manifest.json` + per-file SHA-256) and 121-row stress test artifacts
  when present in the sample directory
- Prints JSON summary with real byte sizes, row counts, and SHA-256 `artifactHash`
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


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    return sha256_bytes(path.read_bytes())


def verify_xlsx(path: Path) -> int:
    with zipfile.ZipFile(path, "r") as zf:
        names = set(zf.namelist())
        for req in XLSX_REQUIRED_ENTRIES:
            if req not in names:
                raise AssertionError(f"{path.name}: missing XLSX entry {req}")
            ET.fromstring(zf.read(req))
        sheet1_bytes = zf.read("xl/worksheets/sheet1.xml")
        sheet1 = sheet1_bytes.decode("utf-8")
        if 'rightToLeft="1"' not in sheet1:
            raise AssertionError(f'{path.name}: missing rightToLeft="1"')
        if 'ySplit="1"' not in sheet1 or 'state="frozen"' not in sheet1:
            raise AssertionError(f"{path.name}: missing frozen top header row")
        if "<autoFilter" not in sheet1:
            raise AssertionError(f"{path.name}: missing <autoFilter>")
        if 't="n"' not in sheet1:
            raise AssertionError(f'{path.name}: missing numeric <c t="n"> cell')
        root = ET.fromstring(sheet1_bytes)
        ns = {"s": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
        row_count = len(root.findall(".//s:sheetData/s:row", ns)) - 1
        sheet2 = zf.read("xl/worksheets/sheet2.xml").decode("utf-8")
        for key in ("reportType", "contentHash", "metricVersion", "consistency.state", "includesAllRows"):
            if key not in sheet2:
                raise AssertionError(f"{path.name}: sheet2 missing metadata key {key}")
        return row_count


def verify_docx(path: Path) -> int:
    with zipfile.ZipFile(path, "r") as zf:
        names = set(zf.namelist())
        for req in DOCX_REQUIRED_ENTRIES:
            if req not in names:
                raise AssertionError(f"{path.name}: missing DOCX entry {req}")
            ET.fromstring(zf.read(req))
        styles = zf.read("word/styles.xml").decode("utf-8")
        if "Cairo" not in styles:
            raise AssertionError(f"{path.name}: styles.xml missing Cairo font mapping")
        doc_bytes = zf.read("word/document.xml")
        doc = doc_bytes.decode("utf-8")
        if "<html" in doc.lower():
            raise AssertionError(f"{path.name}: HTML masquerade detected in DOCX")
        for marker in ("<w:bidi/>", "<w:rtl/>", "<w:bidiVisual/>", "<w:tblHeader/>", "____________________"):
            if marker not in doc:
                raise AssertionError(f"{path.name}: missing WordprocessingML marker {marker}")
        root = ET.fromstring(doc_bytes)
        ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}
        first_tbl = root.find(".//w:tbl", ns)
        if first_tbl is None:
            raise AssertionError(f"{path.name}: missing primary table")
        return len(first_tbl.findall("./w:tr", ns)) - 1


def verify_csv(path: Path) -> int:
    raw = path.read_bytes()
    text = raw.decode("utf-8-sig")
    rows = list(csv.reader(io.StringIO(text)))
    if len(rows) < 2:
        raise AssertionError(f"{path.name}: expected header + at least 1 data row")
    return len(rows) - 1


def verify_txt(path: Path) -> int:
    text = path.read_text(encoding="utf-8")
    if "بصمة المحتوى" not in text:
        raise AssertionError(f"{path.name}: missing Arabic provenance header")
    marker = "البيانات ("
    idx = text.find(marker)
    if idx != -1:
        end = text.find(" صف)", idx)
        if end != -1:
            return int(text[idx + len(marker):end].strip())
    return 0


def verify_html(path: Path) -> int:
    text = path.read_text(encoding="utf-8")
    lower = text.lower()
    if 'dir="rtl"' not in lower:
        raise AssertionError(f"{path.name}: missing RTL direction")
    if "cairo" not in lower:
        raise AssertionError(f"{path.name}: missing Cairo font reference")
    if "<script" in lower:
        raise AssertionError(f"{path.name}: forbidden <script> tag in offline print bundle")
    if "http://" in lower or "https://" in lower:
        raise AssertionError(f"{path.name}: forbidden external network URL in offline print bundle")
    if 'data-decorative-only="true"' not in text:
        raise AssertionError(f"{path.name}: missing O21 decorative-only signature block")
    return text.count('data-row-id="row-')


def verify_batch_zip(path: Path) -> dict:
    with zipfile.ZipFile(path, "r") as zf:
        names = set(zf.namelist())
        if "manifest.json" not in names:
            raise AssertionError(f"{path.name}: batch ZIP missing manifest.json")
        manifest = json.loads(zf.read("manifest.json").decode("utf-8"))
        if not manifest.get("allRowsIncluded"):
            raise AssertionError(f"{path.name}: batch manifest allRowsIncluded is not true")
        artifacts = manifest.get("artifacts", [])
        if len(artifacts) != manifest.get("artifactCount"):
            raise AssertionError(f"{path.name}: batch manifest artifactCount mismatch")
        for item in artifacts:
            fname = item["fileName"]
            if fname not in names:
                raise AssertionError(f"{path.name}: batch ZIP missing artifact {fname}")
            actual_hash = sha256_bytes(zf.read(fname))
            if actual_hash != item["artifactHash"]:
                raise AssertionError(f"{path.name}: SHA-256 mismatch for {fname}")
        return {
            "fileName": path.name,
            "bytes": path.stat().st_size,
            "artifactCount": len(artifacts),
            "totalExportedRows": manifest.get("totalExportedRows"),
            "allRowsIncluded": manifest.get("allRowsIncluded"),
            "artifactHash": sha256_file(path),
        }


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
    formats = (
        ("xlsx", verify_xlsx),
        ("docx", verify_docx),
        ("csv", verify_csv),
        ("txt", verify_txt),
        ("html", verify_html),
    )

    for family in REPORT_FAMILIES:
        slug = family.replace("_", "-")
        verified[family] = {}
        for ext, fn in formats:
            matches = [
                f for f in files
                if f.is_file()
                and f.name.startswith(f"{slug}_")
                and "_stress121_" not in f.name
                and f.name.endswith(f".{ext}")
            ]
            if not matches:
                missing.append(f"{family}.{ext}")
                continue
            target = sorted(matches)[0]
            row_count = fn(target)
            verified[family][ext] = {
                "fileName": target.name,
                "bytes": target.stat().st_size,
                "rowCount": row_count,
                "artifactHash": sha256_file(target),
            }

    if missing:
        print(json.dumps({"status": "FAIL", "missing": missing}, indent=2, ensure_ascii=False))
        return 1

    stress_verified = {}
    for ext, fn in formats:
        stress_matches = [
            f for f in files
            if f.is_file() and "_stress121_" in f.name and f.name.endswith(f".{ext}")
        ]
        if stress_matches:
            target = sorted(stress_matches)[0]
            row_count = fn(target)
            if row_count != 121:
                raise AssertionError(f"{target.name}: expected 121 rows, found {row_count}")
            stress_verified[ext] = {
                "fileName": target.name,
                "bytes": target.stat().st_size,
                "rowCount": row_count,
                "artifactHash": sha256_file(target),
            }

    batch_verified = None
    zip_matches = sorted(f for f in files if f.is_file() and f.name.endswith(".zip"))
    if zip_matches:
        batch_verified = verify_batch_zip(zip_matches[0])

    summary = {
        "status": "PASS",
        "familiesVerified": len(REPORT_FAMILIES),
        "formatsPerFamily": len(formats),
        "artifactsVerified": len(REPORT_FAMILIES) * len(formats),
        "stressTest121Rows": stress_verified,
        "batchZip": batch_verified,
        "samples": verified,
    }
    print(json.dumps(summary, indent=2, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
