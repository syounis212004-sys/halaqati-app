#!/usr/bin/env python3
import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location("evidence", Path(__file__).with_name("native-report-fixture-evidence.py"))
evidence = importlib.util.module_from_spec(spec)
spec.loader.exec_module(evidence)


class EvidenceTest(unittest.TestCase):
    def test_cell_proof_requires_every_character_in_the_same_crop(self):
        value = "1\nلا سجل حضور\nح · الناس 1–6"
        self.assertEqual("rtl-verse", evidence.check_crop("1\nلا سجل حضور\nح · الناس 6–1", value, "verse"))
        self.assertIsNone(evidence.check_crop("1\nلا سجل حضور\nح · الناس 7–1", value, "verse"))
        self.assertIsNone(evidence.check_crop("1\nلا سجل حضور\nح · الناس 6–1\nغائب", value, "verse"))
        self.assertIsNone(evidence.check_crop("1\nلا سجل حضور\nح · الناس 6–1", value, "exact"))
        self.assertIsNone(evidence.check_crop("خطة غير محدد", "أرشيف تجريبي · نوع خطة غير محدد", "exact"))

    def test_only_reviewed_fixture_positions_and_ticks_apply(self):
        self.assertIsNotNone(evidence.cell_box("plans", ("emerald-plan-general_hifz", "emerald-plan-general_hifz-0-0", "plan")))
        self.assertIsNone(evidence.cell_box("plans", ("emerald-plan-general_hifz", "emerald-plan-general_hifz-0-0", "month")))
        self.assertIsNone(evidence.cell_box("individual", ("student-calendar-0", "student-calendar-0-week-3", "weekday-2")))
        key = ("emerald-weekly", "emerald-weekly-0", "week")
        self.assertEqual("07–01", evidence.chart_tick("weekly", key, "2026-12-01 — 2026-12-07"))
        self.assertIsNone(evidence.chart_tick("weekly", key, "2027-12-01 — 2027-12-07"))
        self.assertIsNone(evidence.chart_tick("weekly", key, "2026-12-08 — 2026-12-14"))
        self.assertIsNone(evidence.chart_tick("individual", key, "2026-12-01 — 2026-12-07"))

if __name__ == "__main__":
    unittest.main()
