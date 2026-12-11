"""Regression checks for the strict device result gate (no emulator required)."""
import unittest
from verify_report_studio_instrumentation import verify

PASS = '''INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_RESULT: stream=
Time: 4.1

OK (2 tests)

INSTRUMENTATION_CODE: -1
'''


class DeviceResultGateTest(unittest.TestCase):
    def test_accepts_complete_pass(self):
        self.assertEqual(verify(PASS, 2), 2)

    def test_rejects_no_tests_partial_or_crashed_runner(self):
        for invalid in ("", PASS.replace("OK (2 tests)", "OK (0 tests)"),
                        PASS.replace("INSTRUMENTATION_CODE: -1", "INSTRUMENTATION_CODE: 0"),
                        PASS.replace("INSTRUMENTATION_STATUS_CODE: 0", "INSTRUMENTATION_STATUS_CODE: -4", 1),
                        PASS + "\nINSTRUMENTATION_FAILED: failed to run\n"):
            with self.subTest(output=invalid), self.assertRaises(ValueError):
                verify(invalid, 2)

    def test_rejects_filter_that_runs_wrong_number_of_tests(self):
        with self.assertRaises(ValueError):
            verify(PASS, 3)
        with self.assertRaises(ValueError):
            verify(PASS, 1)


if __name__ == '__main__':
    unittest.main()
