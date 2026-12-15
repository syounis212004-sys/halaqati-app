#!/usr/bin/env python3
"""Validate run-bound synthetic p95 summaries; never authorizes a production release."""
import argparse
import json
import re
from pathlib import Path

SIZES = {20, 120, 1000}
SUMMARY = re.compile(
    r"run=(?P<run>[A-Za-z0-9_-]{1,80}) summary rows=(?P<rows>\d+) n=(?P<n>\d+) "
    r"nativeP50=(?P<n50>\d+) webP50=(?P<w50>\d+) "
    r"nativeP95=(?P<n95>\d+) webP95=(?P<w95>\d+) smoke=(?P<smoke>true|false)"
)


def audit(text, run_id):
    results = {}
    failures = []
    for match in SUMMARY.finditer(text):
        if match["run"] != run_id:
            continue
        rows, n, n50, w50, n95, w95 = (
            int(match[k]) for k in ("rows", "n", "n50", "w50", "n95", "w95")
        )
        if rows not in SIZES or rows in results:
            failures.append(f"unexpected or duplicate summary: {rows}")
            continue
        if n < 20 or match["smoke"] != "false":
            failures.append(f"{rows}: insufficient non-warm-up samples")
        if not 0 <= n50 <= n95 or not 0 < w50 <= w95:
            failures.append(f"{rows}: invalid timing percentiles")
        improvement = (1 - n95 / w95) * 100 if w95 else None
        if w95 <= 0 or n95 * 100 > w95 * 70:
            failures.append(f"{rows}: native p95 did not improve by at least 30%")
        results[rows] = {"samples": n, "native_p50_ms": n50, "web_p50_ms": w50,
                         "native_p95_ms": n95, "web_p95_ms": w95,
                         "p95_improvement_percent": round(improvement, 2) if improvement is not None else None}
    if set(results) != SIZES:
        failures.append(f"missing row sizes: {sorted(SIZES - set(results))}")
    return {"run_id": run_id, "results": results, "failures": failures,
            "performance_gate": "pass" if not failures else "fail",
            "visual_and_security_review_required": True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    parser.add_argument("run_id")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9_-]{1,80}", args.run_id):
        parser.error("invalid run id")
    result = audit(args.log.read_text(encoding="utf-8", errors="replace"), args.run_id)
    args.out.write_text(json.dumps(result, indent=2), encoding="utf-8")
    print(result["performance_gate"], result["failures"])
    return int(bool(result["failures"]))


if __name__ == "__main__":
    raise SystemExit(main())
