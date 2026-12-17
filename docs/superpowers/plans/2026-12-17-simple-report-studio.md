# Android Report Studio: simpler single-page flow

Approved direction: keep the existing report, scope and period selectors. Put one primary preview button before a collapsed customization area. Keep saved choices and report-specific columns, presets and layout controls under customization. Preview shows one Save PDF action plus Export options for sharing, page images, Excel and Word. Keep the direct-PDF option and the existing archive-draft notice.

1. Add a regression guard and verify it fails against the signed 2.91.52 source (old layout exposes customization by default and has duplicate PDF save).
2. Edit only ReportStudioLivePreview.kt. Do not change query, authorization, selected data, report artifact, persistence keys, format, or backend. Keep the existing preview and save test tags.
3. Run the guard, structural check and branch-only report CI; review any failures before saying the build passed. No signing, publishing or main merge for this UX draft unless separately requested.
