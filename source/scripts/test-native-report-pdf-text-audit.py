import unittest
import importlib.util
from pathlib import Path
spec = importlib.util.spec_from_file_location("audit", Path(__file__).with_name("native-report-pdf-text-audit.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)
protect_rtl_actualtext = audit.protect_rtl_actualtext

class TestProtection(unittest.TestCase):
    def test_bom_marked_arabic_cluster_is_atomic_but_other_runs_unchanged(self):
        dictionary = {}
        original = (b'/Span<</ActualText <FEFF0628064A> >> BDC /F7 13 Tf <DA> Tj EMC '
                    b'/Span<</ActualText <FEFF00310032> >> BDC /F7 13 Tf <DF> Tj EMC '
                    b'/Span<</ActualText <FEFF0628064A> >> BDC /F7 13 Tf <DA> Tj EMC')
        patched = protect_rtl_actualtext(original, dictionary, '\u0750')
        self.assertEqual(dictionary, {'بي': '\u0751'})
        self.assertEqual(patched.count(b'/ActualText <FEFF0751>'), 2)
        self.assertEqual(patched.count(b'<DA> Tj'), 2)
        self.assertIn(b'<FEFF00310032>', patched)
        self.assertEqual(('تجر' + dictionary['بي']).translate({ord(dictionary['بي']): 'بي'}), 'تجربي')

    def test_nonsynthetic_unrecognized_runs_are_untouched(self):
        raw = b'/ActualText <FEFF0628> /ActualText <0628064A> /ActualText <FEFFD800> /ActualText <FEFF0628064A064B>'
        d = {}
        self.assertEqual(protect_rtl_actualtext(raw, d, ''), raw)
        self.assertFalse(d)

if __name__ == '__main__':
    unittest.main()
