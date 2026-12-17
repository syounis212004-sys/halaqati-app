#!/usr/bin/env python3
"""Negative static gate for the Report Studio cutover, not a runtime acceptance test."""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
SCREEN = ROOT / "app/src/main/java/com/mohammedsamir/halaqati/ui/screens/ReportsAndTools.kt"
RULES = {
    "legacy HTML generator": r"\bReportHtmlRenderer\s*\.\s*build\s*\(",
    "extended table-only HTML": r"\.\s*studioHtml\s*\(",
    "legacy export/table builder": r"\bNativeReportExport\s*\.",
}

def main():
    text = SCREEN.read_text(encoding="utf-8")
    start = text.find("private fun ReportStudioContent(")
    end = text.find("\n@Composable", start + 1)
    if start < 0 or end < 0:
        print("BLOCKED: ReportStudioContent boundary changed; review/update this gate.")
        return 1
    region = text[start:end]
    offset = text[:start].count("\n") + 1
    failures = []
    for label, pattern in RULES.items():
        for hit in re.finditer(pattern, region):
            failures.append((offset + region[:hit.start()].count("\n"), label))
    for line, label in sorted(failures):
        print(f"BLOCKED: {SCREEN.name}:{line}: {label}")
    if failures:
        print("Report Studio cutover is incomplete. Do not publish this as V2.")
        return 1
    print("Static legacy-route gate passed; runtime, security, PDF and 19-family coverage are still required.")
    return 0

if __name__ == "__main__":
    sys.exit(main())
