#!/usr/bin/env python3
"""Host-only unit tests: no Android build or actual benchmark data required."""
import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location(
    "performance_audit", Path(__file__).with_name("native-report-performance-audit.py")
)
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)


class PerformanceAuditTest(unittest.TestCase):
    def line(self, rows, run="current", n=20, p95=70, smoke="false"):
        return (f"run={run} summary rows={rows} n={n} nativeP50=50 webP50=80 "
                f"nativeP95={p95} webP95=100 smoke={smoke}")

    def valid(self):
        return "\n".join(self.line(r) for r in sorted(audit.SIZES))

    def test_pass_exact_threshold(self):
        self.assertEqual("pass", audit.audit(self.valid(), "current")["performance_gate"])

    def test_reject_below_threshold(self):
        self.assertEqual("fail", audit.audit(self.valid().replace("nativeP95=70", "nativeP95=71"), "current")["performance_gate"])

    def test_reject_duplicate(self):
        self.assertEqual("fail", audit.audit(self.valid() + "\n" + self.line(20), "current")["performance_gate"])

    def test_reject_only_stale_runs(self):
        log = "\n".join(self.line(r, run="old") for r in audit.SIZES)
        self.assertEqual("fail", audit.audit(log, "current")["performance_gate"])

    def test_reject_insufficient_samples(self):
        self.assertEqual("fail", audit.audit(self.valid().replace("n=20", "n=19"), "current")["performance_gate"])

    def test_ignore_other_runs(self):
        self.assertEqual("pass", audit.audit(self.valid() + "\n" + self.line(20, run="old"), "current")["performance_gate"])


if __name__ == "__main__":
    unittest.main()
