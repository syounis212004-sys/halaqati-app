#!/usr/bin/env python3
"""Contract for visible top customization and preserved report actions."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "app/src/main/java/com/mohammedsamir/halaqati/ui/screens/ReportStudioLivePreview.kt"

class ReportSetupFlowTest(unittest.TestCase):
    def setUp(self):
        self.source = SOURCE.read_text(encoding="utf-8")
        self.setup, self.preview = self.source.split("private fun StudioPreviewScreen", 1)

    def test_named_customization_groups_are_visible_above_preview(self):
        self.assertNotIn('StudioAdvancedOptions', self.setup)
        button = self.setup.index('testTag("StudioGenerate")')
        for group in ('StudioPageOptions', 'StudioDesignOptions', 'StudioContentOptions'):
            self.assertLess(self.setup.index('testTag("' + group + '")'), button)
        for code in ('PremiumStyleDialog(', 'MonthlyColumnsDialog(', 'ReportContentEditor(',
                     'controller.generate(', 'preview(state, settings, controller::edit)'):
            self.assertIn(code, self.setup)

    def test_export_options_use_shared_cards_and_keep_the_authorized_routes(self):
        preview, exports = self.preview.split("fun StudioExportActions", 1)
        self.assertEqual(self.preview.count('Text("حفظ PDF")'), 1)
        self.assertIn('testTag("StudioDirectPdfSave")', preview)
        self.assertIn('خيارات التصدير', preview)
        for code in ('saveMeasuredDraft(null, true)', 'saveMeasuredDraft(it, false)', 'saveMeasuredDraft(it, true)',
                     'ExportFormatV2.XLSX', 'ExportFormatV2.DOCX', 'saveOffice(ExportFormatV2.XLSX, raw)', 'saveOffice(ExportFormatV2.DOCX, raw)'):
            self.assertIn(code, exports)
        self.assertGreaterEqual(exports.count('StudioChoiceRow('), 4)
        self.assertIn('Modifier.size(24.dp)', self.setup)
        self.assertIn('heightIn(min = 64.dp)', self.setup)
        self.assertIn('MaterialTheme.colorScheme.surfaceContainerLow', self.setup)
        self.assertIn('LivePremiumImageV2.canUseNative', preview)
        self.assertIn('LivePremiumImageV2.publish(', preview)
        self.assertIn('LiveDiagnosticDownloadV2.saveOffice(', preview)

    def test_open_saved_pdf_does_not_regenerate_or_publish_again(self):
        self.assertIn("if (imagePage == null) savedPdf = saved.uri", self.preview)
        opening = self.preview.split("fun openSavedPdf()", 1)[1].split("fun saveOffice", 1)[0]
        for token in ("Intent.ACTION_VIEW", "application/pdf", "FLAG_GRANT_READ_URI_PERMISSION"):
            self.assertIn(token, opening)
        for token in ("runExport(", "publish(", ".stage(", "revalidate("):
            self.assertNotIn(token, opening)
        self.assertIn('testTag("StudioOpenSavedPdf")', self.preview)

if __name__ == "__main__":
    unittest.main()
