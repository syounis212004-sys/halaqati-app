#!/usr/bin/env python3
"""Exact glyph and positioned-cell evidence for the fixed synthetic Android fixture.

No student data or production PDFs. The raw Poppler smoke output remains separate.
No substring waiver for positioned evidence: every non-whitespace glyph in a
reviewed cell must equal its expected display. Changed layout fails closed.
"""
import argparse
import importlib.util
import json
import re
import subprocess
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("audit", Path(__file__).with_name("native-report-pdf-text-audit.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)

PERIOD = {"from": "2026-12-01", "to": "2026-12-14", "timezone": "Asia/Gaza"}
CHART_FAMILIES = {"monthly", "summary_analytic", "summary_compact", "weekly"}
CALENDAR_X = [(703, 812), (592, 700), (480, 588), (367, 475), (255, 363), (143, 251), (31, 139)]
CALENDAR_Y = [(180, 232), (237, 290), (294, 348)]


def cell_box(family, key):
    section, row, column = key
    if family == "individual" and section == "student-calendar-0":
        r = re.fullmatch(r"student-calendar-0-week-([0-2])", row)
        c = re.fullmatch(r"weekday-([0-6])", column)
        if r and c:
            x0, x1 = CALENDAR_X[int(c[1])]
            y0, y1 = CALENDAR_Y[int(r[1])]
            return (x0, y0, x1, y1), "verse"
    if family == "plans" and section == "emerald-plan-general_hifz" and column == "plan":
        if row == section + "-0-0":
            return (438, 182, 504, 209), "exact"
        if row == section + "-0-1":
            return (438, 209, 504, 235), "exact"
    if family == "recitation_matrix" and column in ("day-0", "day-1"):
        x0, x1 = (165, 304) if column == "day-0" else (27, 165)
        if (section, row) == ("emerald-matrix-general_hifz-0", "emerald-matrix-general_hifz-0-0"):
            return (x0, 172, x1, 197), "verse"
        if (section, row) == ("emerald-matrix-tathbit-0", "emerald-matrix-tathbit-0-1"):
            return (x0, 248, x1, 274), "verse"
    return None


def check_crop(extracted, expected, kind):
    actual, wanted = audit.normalize(extracted), audit.normalize(expected)
    if actual == wanted:
        return "exact-crop"
    if kind == "verse":
        # Only the final numeric pair in a reviewed Arabic verse cell may
        # read right-to-left. No permutation of Arabic words or other numbers.
        rtl = re.sub(r"(الناس)([0-9]+)–([0-9]+)$", r"\1\3–\2", wanted)
        if rtl != wanted and actual == rtl:
            return "rtl-verse"
    return None


def chart_tick(family, key, expected):
    if family not in CHART_FAMILIES or key[0] != "emerald-weekly" or key[2] != "week":
        return None
    # The original compact view intentionally renders shortened day ticks in
    # the stacked AND trend charts, not a full interval in a data table.
    if key[1] == "emerald-weekly-0" and expected == "2026-12-01 — 2026-12-07":
        return "07–01"
    if key[1] == "emerald-weekly-1" and expected == "2026-12-08 — 2026-12-14":
        return "14–08"
    return None


def positioned_proofs(family, model, pdf_path, targets):
    if not targets:
        return {}
    prov = model.get("provenance", {})
    if (model.get("emeraldLayout") != "family-v43" or prov.get("scopeAlias") != "حلقة تجريبية"
            or prov.get("period") != PERIOD or model.get("presentation", {}).get("hiddenCharts") != []):
        return {}
    import pymupdf

    clusters = {}
    with tempfile.TemporaryDirectory() as tmp, pymupdf.open(pdf_path) as pdf:
        sizes = [(round(page.rect.width), round(page.rect.height)) for page in pdf]
        if len(sizes) < 3 or any(abs(w - 842) > 3 or abs(h - 595) > 3 for w, h in sizes):
            return {}
        forbidden = "".join(page.get_text() for page in pdf) + "".join(targets.values())
        for xref in {xref for page in pdf for xref in page.get_contents()}:
            source = pdf.xref_stream(xref)
            patched = audit.protect_rtl_actualtext(source, clusters, forbidden)
            if source != patched:
                pdf.update_stream(xref, patched)
        staged = Path(tmp) / "positioned.pdf"
        pdf.save(staged)
        undo = {ord(marker): original for original, marker in clusters.items()}
        found = {}
        for key, value in targets.items():
            located = cell_box(family, key)
            if located:
                (x0, y0, x1, y1), kind = located
                cropped = subprocess.run(
                    ["pdftotext", "-r", "72", "-f", "3", "-l", "3", "-x", str(x0), "-y", str(y0),
                     "-W", str(x1 - x0), "-H", str(y1 - y0), str(staged), "-"],
                    capture_output=True, text=True, check=True, timeout=30,
                ).stdout.translate(undo)
                match = check_crop(cropped, value, kind)
                if match:
                    found[key] = match
            else:
                tick = chart_tick(family, key, value)
                if tick and len(pdf) == 4:
                    # The overview and final pages contain different plots
                    # of the same weeks. Require the exact tick in its plot
                    # position, rather than anywhere in the page's text.
                    x = 220 if key[1] == "emerald-weekly-0" else 321
                    chart_boxes = [(1, x, 359), (3, x, 300)]
                    def tick_at(page, left, top):
                        count = 0
                        for block in page.get_text("dict")["blocks"]:
                            for line in block.get("lines", []):
                                for span in line["spans"]:
                                    sx, sy, ex, ey = span["bbox"]
                                    if abs(sx - left) <= 3 and abs(sy - top) <= 3 and ex - sx < 32 and ey - sy < 16:
                                        count += span["text"].translate(undo).strip() == tick
                        return count == 1
                    if all(tick_at(pdf[index], left, top) for index, left, top in chart_boxes):
                        found[key] = "rtl-tick-on-both-charts"
        return found


def key(entry):
    return (entry["section"], entry["row"], entry["column"])


def assess(directory, raw_results):
    expected_pairs = {(family, engine) for family in audit.FAMILIES for engine in ("native", "web")}
    seen, output = set(), []
    for raw in raw_results:
        family, engine = raw.get("family"), raw.get("engine")
        if (family, engine) not in expected_pairs or (family, engine) in seen:
            raise ValueError("Unexpected fixture inventory")
        seen.add((family, engine))
        model = json.loads((directory / (family + "-model.json")).read_text(encoding="utf-8"))
        expected = {(s, r, c): v for s, r, c, v in audit.selected_values(model)}
        missing = {key(entry) for entry in raw["unmatched_cells"]}
        diagnostic_tag = "mupdf_recovered_cells" if engine == "native" else "web_actualtext_recovered_cells"
        recovered = {key(entry) for entry in raw[diagnostic_tag]} if missing else set()
        if (model["reportType"] != family or model["provenance"]["scopeAlias"] != "حلقة تجريبية"
                or raw["nonmissing_cells_checked"] != len(expected)
                or not recovered <= missing <= expected.keys()):
            raise ValueError("Inconsistent fixture audit input: " + family)
        proof = {k: "independent-mupdf" if engine == "native" else "atomic-actualtext" for k in recovered}
        if engine == "web":
            proof.update(positioned_proofs(family, model, directory / (family + "-web.pdf"),
                                           {k: expected[k] for k in missing - recovered}))
        remaining = sorted(missing - proof.keys())
        ok = not remaining and not raw["pages_without_full_marker"] and raw["pages"] > 0
        output.append({"family": family, "engine": engine, "raw_status": raw["status"],
                       "proved": [{"cell": list(k), "method": v} for k, v in sorted(proof.items())],
                       "unresolved": remaining, "status": "pass" if ok else "review"})
    if seen != expected_pairs:
        raise ValueError("Missing family/engine pair")
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--raw", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    raw = json.loads(args.raw.read_text(encoding="utf-8"))
    rows = assess(args.directory, raw["results"])
    args.out.write_text(json.dumps({"scope": "fixed synthetic fixture, not visual or production acceptance",
                                    "results": rows}, ensure_ascii=False, indent=2), encoding="utf-8")
    unresolved = sum(r["status"] != "pass" for r in rows)
    print(f"{len(rows)} exact synthetic evidence results; {unresolved} unresolved")
    return int(unresolved != 0)


if __name__ == "__main__":
    raise SystemExit(main())
