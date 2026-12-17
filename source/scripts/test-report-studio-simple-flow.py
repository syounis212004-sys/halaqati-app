#!/usr/bin/env python3
"""Regression checks for the Android report studio's default and secondary actions."""
from pathlib import Path
import unittest

DEFAULT = Path(__file__).resolve().parents[1] / (
    "app/src/main/java/com/mohammedsamir/halaqati/ui/screens/ReportStudioLivePreview.kt"
)

class ReportSetupFlowTest(unittest.TestCase):
    def setUp(self):
        self.source = DEFAULT.read_text(encoding="utf-8")
        self.setup, self.preview = self.source.split("private fun StudioPreviewScreen", 1)

    def test_setup_leads_with_preview_and_hides_advanced_controls(self):
        self.assertIn('var advancedExpanded by remember { mutableStateOf(false) }', self.setup)
        button = self.setup.index('testTag("StudioGenerate")')
        advanced = self.setup.index('if (advancedExpanded && state != Generation.Loading)')
        self.assertLess(button, self.setup.index('testTag("StudioAdvancedOptions")'))
        for name in ('كثافة عالية','اقتصادي','تخصيص التصميم','تخصيص أعمدة الحفظ والسرد والتثبيت','ReportContentEditor(','استعادة الإعدادات الافتراضية'):
            self.assertGreater(self.setup.index(name), advanced)
        self.assertIn('preview(state, settings, controller::edit)', self.setup)

    def test_pdf_has_one_save_button_but_other_exports_remain(self):
        preview, exports = self.preview.split("private fun StudioExportActions", 1)
        self.assertEqual(self.preview.count('Text("حفظ PDF")'), 1)
        self.assertIn('testTag("StudioDirectPdfSave")', preview)
        self.assertIn('خيارات التصدير', preview)
        for name in ('حفظ ومشاركة PDF','حفظ الصورة','حفظ ومشاركة الصورة','ExportFormatV2.XLSX','ExportFormatV2.DOCX','saveOffice(format, raw)'):
            self.assertIn(name, exports)
        self.assertIn('LivePremiumImageV2.canUseNative', preview)

if __name__ == "__main__":
    unittest.main()
