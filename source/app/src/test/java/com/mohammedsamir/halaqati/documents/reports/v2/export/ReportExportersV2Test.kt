package com.mohammedsamir.halaqati.documents.reports.v2.export

import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class ReportExportersV2Test {

    private val sampleContentHash = "a1b2c3d4e5f60718293a4b5c6d7e8f90123456789abcdef0123456789abcdef0"

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    private fun unzipAll(bytes: ByteArray): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes()
                zis.closeEntry()
            }
        }
        return entries
    }

    private fun parseXml(xmlBytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
    }

    private fun createTempDir(prefix: String): File {
        val base = File(System.getProperty("java.io.tmpdir"), "$prefix-${UUID.randomUUID()}")
        assertTrue("Failed to create temp dir: ${base.path}", base.mkdirs())
        return base
    }

    private fun deleteRecursively(file: File) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteRecursively(it) }
        }
        file.delete()
    }

    private fun buildFamilyTable(
        reportType: ReportTypeV2,
        rowCount: Int = 4,
        scopeAlias: String = "حلقة الفجر",
        snapshotState: String = "fresh",
        consistencyState: String = "verified",
        pendingLocalEdits: Boolean = false,
        watermarkText: String? = null,
    ): ExportTableV2 {
        val provenance = ExportProvenanceV2(
            reportType = reportType.wireName,
            scopeAlias = scopeAlias,
            periodFrom = "2026-11-01",
            periodTo = "2026-11-30",
            timezone = "Asia/Gaza",
            displayTimezone = "Asia/Gaza",
            engineVersion = "v2.0",
            contractRevision = 2,
            metricVersion = "v2.0",
            contentHash = sampleContentHash,
            snapshotState = snapshotState,
            consistencyState = consistencyState,
            pendingLocalEdits = pendingLocalEdits,
            asOf = "2026-12-07T18:00:00Z",
            warningCodes = listOf("SAMPLE_NOTICE_CODE"),
            watermarkText = watermarkText,
            redactedFieldCodes = emptyList(),
            locale = "ar",
            direction = "rtl",
        )
        val columns = listOf(
            ExportColumnV2(id = "student", label = "اسم الطالب", kind = "text", requiredContext = true, repeatOnHorizontalSplit = true),
            ExportColumnV2(id = "pages", label = "الصفحات", unit = "صفحة", kind = "decimal"),
            ExportColumnV2(id = "score", label = "نسبة الإتقان", unit = "%", kind = "decimal"),
            ExportColumnV2(id = "verified", label = "مكتمل", kind = "boolean"),
            ExportColumnV2(id = "notes", label = "ملاحظات", kind = "text"),
        )
        val rows = (1..rowCount).map { idx ->
            val noteCell: ExportCellV2 = when {
                idx == 1 -> ExportCellV2.TextCell("ممتاز & منضبط <\"حفظ\"> 'جيد' \uD83D\uDCD6")
                idx % 4 == 0 -> ExportCellV2.MissingCell(reason = "unrecorded", displayValue = "—")
                else -> ExportCellV2.TextCell("ملاحظة الطالب رقم $idx")
            }
            val pagesCell: ExportCellV2 = if (idx == 2 && rowCount == 4) {
                ExportCellV2.NumericCell.ofDecimal("12345678901234.567", unit = "صفحة", formatHint = NumericFormatHintV2.PAGES)
            } else {
                ExportCellV2.NumericCell.ofDecimal("$idx.5", unit = "صفحة", formatHint = NumericFormatHintV2.PAGES)
            }
            ExportRowV2(
                id = "row-${idx.toString().padStart(3, '0')}",
                cells = listOf(
                    ExportCellV2.TextCell("طالب ${reportType.wireName} #$idx"),
                    pagesCell,
                    ExportCellV2.PercentageCell(canonicalValue = (80 + (idx % 20)).toString()),
                    ExportCellV2.BooleanCell(idx % 2 == 1),
                    noteCell,
                ),
            )
        }
        val kpis = listOf(
            ExportKpiV2(
                id = "roster_count",
                label = "عدد السجلات",
                value = ExportCellV2.NumericCell.of(rowCount),
                unit = "سجل",
            ),
        )
        return ExportTableV2(
            id = "${reportType.wireName}_primary",
            title = "تقرير ${reportType.wireName} — حلقاتي",
            columns = columns,
            rows = rows,
            provenance = provenance,
            kpis = kpis,
        )
    }

    @Test
    fun all19ReportFamiliesGenerateValidXlsxDocxCsvTextAndHtml() {
        assertEquals("Expected all 19 P0 report families", 19, ReportTypeV2.entries.size)
        val sampleOutDir = System.getProperty("halaqati.p6.samples.outDir")
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it) }

        val allTables = mutableListOf<ExportTableV2>()
        for (family in ReportTypeV2.entries) {
            val table = buildFamilyTable(family, rowCount = 4)
            allTables.add(table)

            val xlsx = XlsxStreamingWriterV2.export(table)
            val xlsxRepeat = XlsxStreamingWriterV2.export(table)
            assertEquals("Deterministic XLSX hash for ${family.wireName}", xlsx.artifactHash, xlsxRepeat.artifactHash)
            assertEquals(sha256Hex(xlsx.bytes), xlsx.artifactHash)
            assertEquals(ExportFormatV2.XLSX.mimeType, xlsx.mimeType)
            assertEquals(4, xlsx.rowCount)
            assertTrue(xlsx.manifest.includesAllRows)
            assertEquals(4, xlsx.manifest.expectedRowCount)
            assertEquals(4, xlsx.manifest.exportedRowCount)
            assertEquals(family.wireName, xlsx.reportType)
            assertEquals(1, xlsx.manifest.losslessTextFallbackCount)
            assertFalse(xlsx.manifest.draftWatermarked)
            assertTrue("Filename ends with .xlsx", xlsx.fileName.endsWith(".xlsx"))

            val xlsxZip = unzipAll(xlsx.bytes)
            val requiredXlsxEntries = listOf(
                "[Content_Types].xml",
                "_rels/.rels",
                "xl/workbook.xml",
                "xl/_rels/workbook.xml.rels",
                "xl/styles.xml",
                "xl/worksheets/sheet1.xml",
                "xl/worksheets/sheet2.xml",
            )
            for (entryName in requiredXlsxEntries) {
                assertTrue("Missing XLSX entry $entryName for ${family.wireName}", xlsxZip.containsKey(entryName))
                parseXml(xlsxZip.getValue(entryName))
            }

            val sheet1Doc = parseXml(xlsxZip.getValue("xl/worksheets/sheet1.xml"))
            val sheetViews = sheet1Doc.getElementsByTagNameNS("*", "sheetView")
            assertEquals(1, sheetViews.length)
            assertEquals("1", (sheetViews.item(0) as Element).getAttribute("rightToLeft"))

            val panes = sheet1Doc.getElementsByTagNameNS("*", "pane")
            assertEquals(1, panes.length)
            val paneEl = panes.item(0) as Element
            assertEquals("1", paneEl.getAttribute("ySplit"))
            assertEquals("frozen", paneEl.getAttribute("state"))

            val autoFilters = sheet1Doc.getElementsByTagNameNS("*", "autoFilter")
            assertEquals(1, autoFilters.length)
            assertEquals("A1:E5", (autoFilters.item(0) as Element).getAttribute("ref"))

            val cells = sheet1Doc.getElementsByTagNameNS("*", "c")
            var numericCellCount = 0
            var inlineStrCellCount = 0
            for (i in 0 until cells.length) {
                val c = cells.item(i) as Element
                when (c.getAttribute("t")) {
                    "n" -> numericCellCount++
                    "inlineStr" -> inlineStrCellCount++
                }
            }
            assertTrue("Expected numeric <c t=\"n\"> cells for ${family.wireName}", numericCellCount >= 7)
            assertTrue("Expected inlineStr cells for ${family.wireName}", inlineStrCellCount >= 10)

            val sheet1Text = String(xlsxZip.getValue("xl/worksheets/sheet1.xml"), StandardCharsets.UTF_8)
            assertTrue("Supplementary emoji 📖 must be preserved in XLSX XML", sheet1Text.contains("\uD83D\uDCD6"))

            val sheet2Text = String(xlsxZip.getValue("xl/worksheets/sheet2.xml"), StandardCharsets.UTF_8)
            assertTrue(sheet2Text.contains(family.wireName))
            assertTrue(sheet2Text.contains(sampleContentHash))
            assertTrue(sheet2Text.contains("metricVersion"))
            assertTrue(sheet2Text.contains("consistency.state"))
            assertTrue(sheet2Text.contains("displayTimezone"))
            assertTrue(sheet2Text.contains("2026-11-01 .. 2026-11-30 (Asia/Gaza)"))

            val docx = DocxStreamingWriterV2.export(table)
            val docxRepeat = DocxStreamingWriterV2.export(table)
            assertEquals("Deterministic DOCX hash for ${family.wireName}", docx.artifactHash, docxRepeat.artifactHash)
            assertEquals(sha256Hex(docx.bytes), docx.artifactHash)
            assertEquals(ExportFormatV2.DOCX.mimeType, docx.mimeType)
            assertEquals(4, docx.rowCount)
            assertTrue(docx.manifest.includesAllRows)
            assertEquals(family.wireName, docx.reportType)
            assertTrue("Filename ends with .docx", docx.fileName.endsWith(".docx"))

            val docxZip = unzipAll(docx.bytes)
            val requiredDocxEntries = listOf(
                "[Content_Types].xml",
                "_rels/.rels",
                "word/_rels/document.xml.rels",
                "word/styles.xml",
                "word/document.xml",
            )
            for (entryName in requiredDocxEntries) {
                assertTrue("Missing DOCX entry $entryName for ${family.wireName}", docxZip.containsKey(entryName))
                parseXml(docxZip.getValue(entryName))
            }

            val stylesText = String(docxZip.getValue("word/styles.xml"), StandardCharsets.UTF_8)
            assertTrue("DOCX styles must map Cairo font", stylesText.contains("Cairo"))

            val docXmlBytes = docxZip.getValue("word/document.xml")
            val docText = String(docXmlBytes, StandardCharsets.UTF_8)
            assertFalse("DOCX must be real WordprocessingML, never HTML masquerade", docText.contains("<html", ignoreCase = true))
            assertTrue("Supplementary emoji 📖 must be preserved in DOCX XML", docText.contains("\uD83D\uDCD6"))
            val wordDoc = parseXml(docXmlBytes)
            assertTrue("DOCX requires <w:bidi/>", wordDoc.getElementsByTagNameNS("*", "bidi").length > 0)
            assertTrue("DOCX requires <w:rtl/>", wordDoc.getElementsByTagNameNS("*", "rtl").length > 0)
            assertTrue("DOCX requires <w:bidiVisual/>", wordDoc.getElementsByTagNameNS("*", "bidiVisual").length > 0)
            assertTrue("DOCX requires repeating <w:tblHeader/>", wordDoc.getElementsByTagNameNS("*", "tblHeader").length > 0)
            assertTrue("DOCX requires blank decorative signature lines per O21", docText.contains("____________________"))

            val csv = CsvWriterV2.export(table)
            assertEquals(sha256Hex(csv.bytes), csv.artifactHash)
            assertEquals(ExportFormatV2.CSV.mimeType, csv.mimeType)
            assertEquals(4, csv.rowCount)
            assertTrue(csv.manifest.includesAllRows)
            assertEquals(family.wireName, csv.reportType)
            assertTrue("CSV filename ends with .csv", csv.fileName.endsWith(".csv"))
            assertEquals(0xEF.toByte(), csv.bytes[0])
            assertEquals(0xBB.toByte(), csv.bytes[1])
            assertEquals(0xBF.toByte(), csv.bytes[2])

            val txt = ArabicSummaryTextWriterV2.export(table)
            assertEquals(sha256Hex(txt.bytes), txt.artifactHash)
            assertEquals(ExportFormatV2.TEXT.mimeType, txt.mimeType)
            assertEquals(4, txt.rowCount)
            assertTrue(txt.manifest.includesAllRows)
            assertEquals(family.wireName, txt.reportType)
            val txtContent = String(txt.bytes, StandardCharsets.UTF_8)
            assertTrue(txtContent.contains(family.wireName))
            assertTrue(txtContent.contains(sampleContentHash))
            assertTrue(txtContent.contains("2026-12-07T18:00:00Z"))
            assertTrue(txtContent.contains("SAMPLE_NOTICE_CODE"))

            val html = HtmlPrintBundleAdapterV2.export(table)
            val htmlRepeat = HtmlPrintBundleAdapterV2.export(table)
            assertEquals("Deterministic HTML hash for ${family.wireName}", html.artifactHash, htmlRepeat.artifactHash)
            assertEquals(sha256Hex(html.bytes), html.artifactHash)
            assertEquals(ExportFormatV2.HTML_PRINT_BUNDLE, html.format)
            assertEquals(ExportFormatV2.HTML_PRINT_BUNDLE.mimeType, html.mimeType)
            assertEquals(4, html.rowCount)
            assertTrue(html.manifest.includesAllRows)
            assertTrue(html.fileName.endsWith(".html"))
            val htmlContent = String(html.bytes, StandardCharsets.UTF_8)
            assertTrue(htmlContent.contains("dir=\"rtl\""))
            assertTrue(htmlContent.contains("Cairo"))
            assertTrue(htmlContent.contains("data-decorative-only=\"true\""))
            assertFalse("HTML print bundle must have zero scripts", htmlContent.contains("<script", ignoreCase = true))
            assertFalse("HTML print bundle must have zero external http URLs", htmlContent.contains("http://") || htmlContent.contains("https://"))

            if (sampleOutDir != null) {
                ExportFileWriterV2.writeAtomically(sampleOutDir, xlsx, allowOverwrite = true)
                ExportFileWriterV2.writeAtomically(sampleOutDir, docx, allowOverwrite = true)
                ExportFileWriterV2.writeAtomically(sampleOutDir, csv, allowOverwrite = true)
                ExportFileWriterV2.writeAtomically(sampleOutDir, txt, allowOverwrite = true)
                ExportFileWriterV2.writeAtomically(sampleOutDir, html, allowOverwrite = true)
            }
        }

        if (sampleOutDir != null) {
            BatchExporterV2.writeBatchAtomically(
                targetDirectory = sampleOutDir,
                tables = allTables,
                batchAlias = "all-19-families",
                allowOverwrite = true,
            )
        }
    }

    @Test
    fun stressTest121RowsExportsAllRowsWithZeroSilentTruncation() {
        val sampleOutDir = System.getProperty("halaqati.p6.samples.outDir")
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it) }
        val table = buildFamilyTable(
            reportType = ReportTypeV2.RECITATION_MATRIX,
            rowCount = 121,
            scopeAlias = "stress121",
        )

        val xlsx = XlsxStreamingWriterV2.export(table)
        assertEquals(121, xlsx.rowCount)
        assertEquals(121, xlsx.manifest.rowCount)
        assertTrue(xlsx.manifest.includesAllRows)
        val sheet1Bytes = unzipAll(xlsx.bytes).getValue("xl/worksheets/sheet1.xml")
        val sheet1Doc = parseXml(sheet1Bytes)
        val xlsxRows = sheet1Doc.getElementsByTagNameNS("*", "row")
        assertEquals("XLSX must contain 1 header + 121 data rows", 122, xlsxRows.length)
        val sheet1Str = String(sheet1Bytes, StandardCharsets.UTF_8)
        assertTrue(sheet1Str.contains("طالب recitation_matrix #1"))
        assertTrue(sheet1Str.contains("طالب recitation_matrix #121"))

        val docx = DocxStreamingWriterV2.export(table)
        assertEquals(121, docx.rowCount)
        assertEquals(121, docx.manifest.rowCount)
        assertTrue(docx.manifest.includesAllRows)
        val docXml = unzipAll(docx.bytes).getValue("word/document.xml")
        val wordDoc = parseXml(docXml)
        val tables = wordDoc.getElementsByTagNameNS("*", "tbl")
        assertTrue("Expected data table + signature table", tables.length >= 2)
        val primaryTable = tables.item(0) as Element
        val primaryRows = primaryTable.getElementsByTagNameNS("*", "tr")
        assertEquals("DOCX primary table must contain 1 header + 121 data rows", 122, primaryRows.length)
        val docxStr = String(docXml, StandardCharsets.UTF_8)
        assertTrue(docxStr.contains("طالب recitation_matrix #121"))

        val csv = CsvWriterV2.export(table, includeBom = false)
        assertEquals(121, csv.rowCount)
        assertTrue(csv.manifest.includesAllRows)
        val csvLines = String(csv.bytes, StandardCharsets.UTF_8)
            .split("\r\n")
            .filter { it.isNotEmpty() }
        assertEquals("CSV must contain 1 header + 121 data lines", 122, csvLines.size)
        assertTrue(csvLines.last().contains("طالب recitation_matrix #121"))

        val txt = ArabicSummaryTextWriterV2.export(table)
        assertEquals(121, txt.rowCount)
        assertTrue(txt.manifest.includesAllRows)
        assertTrue(String(txt.bytes, StandardCharsets.UTF_8).contains("طالب recitation_matrix #121"))

        val html = HtmlPrintBundleAdapterV2.export(table)
        assertEquals(121, html.rowCount)
        assertTrue(html.manifest.includesAllRows)
        assertTrue(String(html.bytes, StandardCharsets.UTF_8).contains("طالب recitation_matrix #121"))

        if (sampleOutDir != null) {
            ExportFileWriterV2.writeAtomically(sampleOutDir, xlsx, allowOverwrite = true)
            ExportFileWriterV2.writeAtomically(sampleOutDir, docx, allowOverwrite = true)
            ExportFileWriterV2.writeAtomically(sampleOutDir, csv, allowOverwrite = true)
            ExportFileWriterV2.writeAtomically(sampleOutDir, txt, allowOverwrite = true)
            ExportFileWriterV2.writeAtomically(sampleOutDir, html, allowOverwrite = true)
        }
    }

    @Test
    fun cachedSnapshotStateTriggersDraftWatermarkPerO8() {
        val cachedTable = buildFamilyTable(
            reportType = ReportTypeV2.WEEKLY,
            rowCount = 2,
            snapshotState = "cached",
            consistencyState = "verified",
            pendingLocalEdits = false,
        )
        assertTrue("O8: cached snapshot MUST require draft watermark", cachedTable.provenance.requiresDraftWatermark)

        val xlsx = XlsxStreamingWriterV2.export(cachedTable)
        assertTrue(xlsx.manifest.draftWatermarked)
        val sheet2 = String(unzipAll(xlsx.bytes).getValue("xl/worksheets/sheet2.xml"), StandardCharsets.UTF_8)
        assertTrue(sheet2.contains("draftWatermark"))
        assertTrue(sheet2.contains("مسودة غير معتمدة"))

        val docx = DocxStreamingWriterV2.export(cachedTable)
        assertTrue(docx.manifest.draftWatermarked)
        val docXml = String(unzipAll(docx.bytes).getValue("word/document.xml"), StandardCharsets.UTF_8)
        assertTrue(docXml.contains("مسودة غير معتمدة"))

        val txt = ArabicSummaryTextWriterV2.export(cachedTable)
        assertTrue(txt.manifest.draftWatermarked)
        assertTrue(String(txt.bytes, StandardCharsets.UTF_8).contains("مسودة غير معتمدة"))

        val html = HtmlPrintBundleAdapterV2.export(cachedTable)
        assertTrue(html.manifest.draftWatermarked)
        val htmlText = String(html.bytes, StandardCharsets.UTF_8)
        assertTrue(htmlText.contains("class=\"draft-watermark\""))
        assertTrue(htmlText.contains("مسودة غير معتمدة"))

        val freshTable = buildFamilyTable(
            reportType = ReportTypeV2.WEEKLY,
            rowCount = 2,
            snapshotState = "fresh",
            consistencyState = "verified",
            pendingLocalEdits = false,
            watermarkText = null,
        )
        assertFalse(freshTable.provenance.requiresDraftWatermark)
    }

    @Test
    fun numericCellEnforcesCanonicalRegexAndDetectsIeee754UnderflowToZero() {
        val invalidCanonicalValues = listOf("-0", "1.00", "0.0", "01", "1e-400", "+5", ".5", "5.")
        for (bad in invalidCanonicalValues) {
            try {
                ExportCellV2.NumericCell(bad)
                fail("Expected IllegalArgumentException for non-canonical decimal: $bad")
            } catch (_: IllegalArgumentException) {
            }
        }

        val tenth = ExportCellV2.NumericCell("0.1")
        assertTrue("0.1 fits Excel 15-digit decimal fidelity", tenth.fitsExcelDecimalFidelity())
        assertFalse("0.1 is NOT exact in IEEE-754 binary64", tenth.isBinary64Exact())

        val half = ExportCellV2.NumericCell("0.5")
        assertTrue("0.5 fits Excel decimal fidelity", half.fitsExcelDecimalFidelity())
        assertTrue("0.5 IS exact in IEEE-754 binary64", half.isBinary64Exact())

        val tinyCanonical = "0." + "0".repeat(399) + "1"
        val tinyCell = ExportCellV2.NumericCell(tinyCanonical)
        assertFalse("1e-400 underflows binary64 to 0.0 and MUST NOT fit Excel numeric", tinyCell.fitsExcelDecimalFidelity())
        assertFalse("1e-400 is NOT binary64 exact", tinyCell.isBinary64Exact())

        val table = ExportTableV2(
            id = "underflow_test",
            title = "اختبار دقة الأرقام",
            columns = listOf(
                ExportColumnV2("label", "الوصف"),
                ExportColumnV2("val", "القيمة"),
            ),
            rows = listOf(
                ExportRowV2("r1", listOf(ExportCellV2.TextCell("tiny"), tinyCell)),
                ExportRowV2("r2", listOf(ExportCellV2.TextCell("normal"), ExportCellV2.NumericCell("0.5"))),
            ),
            provenance = ExportProvenanceV2(
                reportType = ReportTypeV2.POINTS.wireName,
                scopeAlias = "precision-test",
                periodFrom = "2026-11-01",
                periodTo = "2026-11-30",
                contentHash = sampleContentHash,
            ),
        )

        val xlsx = XlsxStreamingWriterV2.export(table)
        assertEquals("Underflow cell MUST increment losslessTextFallbackCount", 1, xlsx.manifest.losslessTextFallbackCount)

        val sheet1Doc = parseXml(unzipAll(xlsx.bytes).getValue("xl/worksheets/sheet1.xml"))
        val cells = sheet1Doc.getElementsByTagNameNS("*", "c")
        var foundTinyAsInlineStr = false
        var foundNormalAsNumeric = false
        for (i in 0 until cells.length) {
            val c = cells.item(i) as Element
            when (c.getAttribute("r")) {
                "B2" -> {
                    assertEquals("inlineStr", c.getAttribute("t"))
                    assertEquals(tinyCanonical, c.textContent)
                    foundTinyAsInlineStr = true
                }
                "B3" -> {
                    assertEquals("n", c.getAttribute("t"))
                    assertEquals("0.5", c.textContent)
                    foundNormalAsNumeric = true
                }
            }
        }
        assertTrue(foundTinyAsInlineStr)
        assertTrue(foundNormalAsNumeric)
    }

    @Test
    fun escapeXmlPreservesSupplementarySurrogatePairsAndRejectsUnpairedSurrogates() {
        val emoji = "\uD83D\uDCD6"
        val escaped = ExportWriterSupportV2.escapeXml("حلقاتي $emoji <test> & \"ok\"")
        assertEquals("حلقاتي $emoji &lt;test&gt; &amp; &quot;ok&quot;", escaped)

        try {
            ExportWriterSupportV2.escapeXml("bad\uD83D")
            fail("Expected IllegalArgumentException for trailing unpaired high surrogate")
        } catch (_: IllegalArgumentException) {
        }

        try {
            ExportWriterSupportV2.escapeXml("bad\uD83Dabc")
            fail("Expected IllegalArgumentException for unpaired high surrogate followed by non-low surrogate")
        } catch (_: IllegalArgumentException) {
        }

        try {
            ExportWriterSupportV2.escapeXml("bad\uDCD6")
            fail("Expected IllegalArgumentException for unpaired low surrogate")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun coverageManifestComputesIncludesAllRowsDynamically() {
        val expectedIds = (1..10).map { "row-$it" }
        val incomplete = ExportCoverageManifestV2(
            reportType = ReportTypeV2.ATTENDANCE.wireName,
            tableId = "t1",
            columnCount = 5,
            expectedRowCount = 10,
            exportedRowCount = 9,
            expectedRowIds = expectedIds,
            exportedRowIds = expectedIds.take(9),
        )
        assertFalse("includesAllRows must be false when exportedRowCount != expectedRowCount", incomplete.includesAllRows)
        assertEquals(9, incomplete.rowCount)

        val complete = ExportCoverageManifestV2(
            reportType = ReportTypeV2.ATTENDANCE.wireName,
            tableId = "t1",
            columnCount = 5,
            expectedRowCount = 10,
            exportedRowCount = 10,
            expectedRowIds = expectedIds,
            exportedRowIds = expectedIds,
        )
        assertTrue("includesAllRows must be true when counts and stable row IDs match", complete.includesAllRows)
        assertEquals(ExportCoverageManifestV2.computeRowIdsDigest(expectedIds), complete.rowIdsDigest)
    }

    @Test
    fun coverageManifestRejectsDuplicateSwappedAndMissingRowIdsWithSameCount() {
        val expected = listOf("row-1", "row-2", "row-3")

        val duplicateExported = ExportCoverageManifestV2(
            reportType = ReportTypeV2.ATTENDANCE.wireName,
            tableId = "t1",
            columnCount = 4,
            expectedRowCount = 3,
            exportedRowCount = 3,
            expectedRowIds = expected,
            exportedRowIds = listOf("row-1", "row-1", "row-3"),
        )
        assertFalse("Duplicate exported row IDs must fail includesAllRows", duplicateExported.includesAllRows)
        assertFalse(duplicateExported.hasUniqueExportedRowIds)

        val swappedExported = ExportCoverageManifestV2(
            reportType = ReportTypeV2.ATTENDANCE.wireName,
            tableId = "t1",
            columnCount = 4,
            expectedRowCount = 3,
            exportedRowCount = 3,
            expectedRowIds = expected,
            exportedRowIds = listOf("row-1", "row-2", "row-999"),
        )
        assertFalse("Swapped/missing row IDs with same count must fail includesAllRows", swappedExported.includesAllRows)
        assertFalse(swappedExported.rowIdsDigest == ExportCoverageManifestV2.computeRowIdsDigest(expected))

        val missingIds = ExportCoverageManifestV2(
            reportType = ReportTypeV2.ATTENDANCE.wireName,
            tableId = "t1",
            columnCount = 4,
            expectedRowCount = 3,
            exportedRowCount = 3,
        )
        assertFalse("Empty row IDs with non-zero count must fail includesAllRows", missingIds.includesAllRows)

        val tamperedDigest = ExportCoverageManifestV2(
            reportType = ReportTypeV2.ATTENDANCE.wireName,
            tableId = "t1",
            columnCount = 4,
            expectedRowCount = 3,
            exportedRowCount = 3,
            expectedRowIds = expected,
            exportedRowIds = expected,
            rowIdsDigest = "0".repeat(64),
        )
        assertFalse("Tampered rowIdsDigest must fail includesAllRows", tamperedDigest.includesAllRows)
    }

    @Test
    fun concurrentImmutableWritePreventsClobberAndPreservesFirstArtifact() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "halaqati-p6-race-${UUID.randomUUID()}")
        assertTrue(tempDir.mkdirs())
        val executor = Executors.newFixedThreadPool(2)
        try {
            val tableA = buildFamilyTable(reportType = ReportTypeV2.ATTENDANCE, rowCount = 25)
            val tableB = buildFamilyTable(reportType = ReportTypeV2.ATTENDANCE, rowCount = 40)
            val artifactA = CsvWriterV2.export(tableA)
            val artifactB = CsvWriterV2.export(tableB)
            val collidingB = artifactB.copy(fileName = artifactA.fileName)
            assertFalse("Payloads must differ so corruption/clobber is detectable", artifactA.artifactHash == collidingB.artifactHash)

            repeat(5) { round ->
                val roundDir = File(tempDir, "round-$round").apply { assertTrue(mkdirs()) }
                val ready = CountDownLatch(2)
                val go = CountDownLatch(1)
                val successCount = AtomicInteger(0)
                val ioErrorCount = AtomicInteger(0)
                val winnerHash = AtomicReference<String?>(null)
                val winnerBytes = AtomicReference<ByteArray?>(null)
                val unexpectedError = AtomicReference<Throwable?>(null)

                val tasks = listOf(artifactA, collidingB).map { artifact ->
                    Runnable {
                        ready.countDown()
                        go.await(5, TimeUnit.SECONDS)
                        try {
                            ExportFileWriterV2.writeAtomically(
                                targetDirectory = roundDir,
                                result = artifact,
                                allowOverwrite = false,
                            )
                            successCount.incrementAndGet()
                            winnerHash.set(artifact.artifactHash)
                            winnerBytes.set(artifact.bytes)
                        } catch (_: IOException) {
                            ioErrorCount.incrementAndGet()
                        } catch (t: Throwable) {
                            unexpectedError.set(t)
                        }
                    }
                }

                val futures = tasks.map { executor.submit(it) }
                assertTrue(ready.await(5, TimeUnit.SECONDS))
                go.countDown()
                futures.forEach { it.get(10, TimeUnit.SECONDS) }

                assertEquals("Unexpected non-IOException on round $round", null, unexpectedError.get())
                assertEquals("Exactly 1 concurrent writer must succeed on round $round", 1, successCount.get())
                assertEquals("Exactly 1 concurrent writer must fail with IOException on round $round", 1, ioErrorCount.get())

                val finalFile = File(roundDir, artifactA.fileName)
                assertTrue(finalFile.isFile)
                val onDiskBytes = finalFile.readBytes()
                assertTrue("Winner bytes must remain intact", winnerBytes.get()!!.contentEquals(onDiskBytes))
                assertEquals("Winner SHA-256 must match on-disk file", winnerHash.get(), sha256Hex(onDiskBytes))

                val leftoverTempOrLock = roundDir.listFiles().orEmpty().filter {
                    it.name.endsWith(".tmp") || it.name.endsWith(".lock")
                }
                assertTrue("No .tmp or .lock files may leak: $leftoverTempOrLock", leftoverTempOrLock.isEmpty())
            }
        } finally {
            executor.shutdownNow()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun csvFormulaInjectionNeutralizesStringsAndPreservesTypedNumerics() {
        val provenance = ExportProvenanceV2(
            reportType = ReportTypeV2.POINTS.wireName,
            scopeAlias = "security-test",
            periodFrom = "2026-11-01",
            periodTo = "2026-11-30",
            contentHash = sampleContentHash,
        )
        val table = ExportTableV2(
            title = "CSV Injection Test",
            columns = listOf(
                ExportColumnV2("payload", "Payload"),
                ExportColumnV2("numeric", "Numeric"),
            ),
            rows = listOf(
                ExportRowV2("r1", listOf(ExportCellV2.TextCell("=SUM(A1)"), ExportCellV2.NumericCell.of(-5))),
                ExportRowV2("r2", listOf(ExportCellV2.TextCell("+cmd"), ExportCellV2.NumericCell.of(10))),
                ExportRowV2("r3", listOf(ExportCellV2.TextCell("-1+1"), ExportCellV2.NumericCell.ofDecimal("-12.34"))),
                ExportRowV2("r4", listOf(ExportCellV2.TextCell("@evil"), ExportCellV2.NumericCell.of(0))),
                ExportRowV2("r5", listOf(ExportCellV2.TextCell("\t1+1"), ExportCellV2.NumericCell.of(1))),
                ExportRowV2("r6", listOf(ExportCellV2.TextCell("\r1+1"), ExportCellV2.NumericCell.of(2))),
                ExportRowV2("r7", listOf(ExportCellV2.TextCell("normal, \"quoted\""), ExportCellV2.NumericCell.of(3))),
            ),
            provenance = provenance,
        )

        val csv = CsvWriterV2.export(table, includeBom = false)
        val content = String(csv.bytes, StandardCharsets.UTF_8)
        val lines = content.split("\r\n")

        assertEquals("Payload,Numeric", lines[0])
        assertEquals("'=SUM(A1),-5", lines[1])
        assertEquals("'+cmd,10", lines[2])
        assertEquals("'-1+1,-12.34", lines[3])
        assertEquals("'@evil,0", lines[4])
        assertEquals("'\t1+1,1", lines[5])
        assertTrue("CR-prefixed formula string neutralized and RFC4180 quoted", content.contains("\"'\r1+1\",2"))
        assertTrue("Commas and quotes RFC4180 escaped", content.contains("\"normal, \"\"quoted\"\"\",3"))
    }

    @Test
    fun cancellationAndImmutableOverwriteGuardLeaveZeroTempFiles() {
        val tempDir = createTempDir("halaqati-p6-cancel-test")
        try {
            val table = buildFamilyTable(ReportTypeV2.SUMMARY_COMPACT, rowCount = 40)

            val preCancelled = AtomicExportCancellationToken(initialCancelled = true)
            assertThrowsCancelled("XLSX pre-cancelled") {
                XlsxStreamingWriterV2.export(table, preCancelled)
            }
            assertThrowsCancelled("DOCX pre-cancelled") {
                DocxStreamingWriterV2.export(table, preCancelled)
            }
            assertThrowsCancelled("CSV pre-cancelled") {
                CsvWriterV2.export(table, cancellationToken = preCancelled)
            }
            assertThrowsCancelled("TEXT pre-cancelled") {
                ArabicSummaryTextWriterV2.export(table, preCancelled)
            }
            assertThrowsCancelled("HTML pre-cancelled") {
                HtmlPrintBundleAdapterV2.export(table, preCancelled)
            }

            var checks = 0
            val midStreamToken = object : ExportCancellationToken {
                override fun isCancelled(): Boolean {
                    checks++
                    return checks >= 10
                }
            }
            val targetFile = File(tempDir, "aborted-export.xlsx")
            assertThrowsCancelled("Atomic stream mid-write cancel") {
                ExportFileWriterV2.writeStreamAtomically(targetFile, allowOverwrite = false, cancellationToken = midStreamToken) { out ->
                    XlsxStreamingWriterV2.writeToStream(table, out, midStreamToken)
                }
            }
            val remainingAfterCancel = tempDir.listFiles()?.toList().orEmpty()
            assertTrue(
                "Expected zero leftover temp or partial files after cancellation, found: $remainingAfterCancel",
                remainingAfterCancel.isEmpty(),
            )

            val okArtifact = XlsxStreamingWriterV2.export(table)
            val written = ExportFileWriterV2.writeAtomically(tempDir, okArtifact)
            assertNotNull(written)
            assertTrue(written.isFile)
            assertEquals(listOf(written.canonicalFile), tempDir.listFiles()?.map { it.canonicalFile }.orEmpty())

            try {
                ExportFileWriterV2.writeAtomically(tempDir, okArtifact)
                fail("Expected IOException when overwriting existing immutable export target")
            } catch (_: IOException) {
            }
            assertEquals(
                "Failed overwrite must not leave temp files",
                listOf(written.canonicalFile),
                tempDir.listFiles()?.map { it.canonicalFile }.orEmpty(),
            )

            val overwritten = ExportFileWriterV2.writeAtomically(tempDir, okArtifact, allowOverwrite = true)
            assertEquals(written.canonicalFile, overwritten.canonicalFile)
        } finally {
            deleteRecursively(tempDir)
        }
    }

    @Test
    fun batchExporterCreatesDeterministic19FamilyZipAndRejectsPartialOnCancel() {
        val tables = ReportTypeV2.entries.map { buildFamilyTable(it, rowCount = 2) }
        val batch1 = BatchExporterV2.exportBatch(tables, batchAlias = "test-19")
        val batch2 = BatchExporterV2.exportBatch(tables, batchAlias = "test-19")

        assertEquals("Deterministic batch ZIP hash", batch1.artifactHash, batch2.artifactHash)
        assertEquals(sha256Hex(batch1.bytes), batch1.artifactHash)
        assertEquals(19 * 5, batch1.artifacts.size)
        assertTrue(batch1.allRowsIncluded)
        assertEquals(19 * 5 * 2, batch1.totalExportedRows)

        val entries = unzipAll(batch1.bytes)
        assertTrue("Batch ZIP must include manifest.json", entries.containsKey("manifest.json"))
        assertEquals(19 * 5 + 1, entries.size)
        val manifestText = String(entries.getValue("manifest.json"), StandardCharsets.UTF_8)
        assertTrue(manifestText.contains("\"artifactCount\": 95"))
        assertTrue(manifestText.contains("\"allRowsIncluded\": true"))

        for (artifact in batch1.artifacts) {
            val zipEntryBytes = entries[artifact.fileName]
            assertNotNull("Missing ZIP entry ${artifact.fileName}", zipEntryBytes)
            assertEquals(artifact.artifactHash, sha256Hex(zipEntryBytes!!))
            assertTrue(manifestText.contains(artifact.artifactHash))
        }

        val tempDir = createTempDir("halaqati-p6-batch-cancel")
        try {
            var count = 0
            val cancelToken = object : ExportCancellationToken {
                override fun isCancelled(): Boolean {
                    count++
                    return count >= 15
                }
            }
            assertThrowsCancelled("Mid-batch cancel") {
                BatchExporterV2.writeBatchAtomically(tempDir, tables, cancellationToken = cancelToken)
            }
            assertTrue("Zero partial ZIP or temp files after batch cancel", tempDir.listFiles().isNullOrEmpty())
        } finally {
            deleteRecursively(tempDir)
        }
    }

    @Test
    fun htmlPrintBundleEscapesXssAndRemainsStrictlyOffline() {
        val xss = "<script>alert('xss')</script><img src=x onerror=\"alert(1)\">"
        val table = ExportTableV2(
            id = "xss_test",
            title = "تقرير $xss",
            columns = listOf(
                ExportColumnV2("col1", "العمود $xss"),
            ),
            rows = listOf(
                ExportRowV2("r1", listOf(ExportCellV2.TextCell(xss))),
            ),
            provenance = ExportProvenanceV2(
                reportType = ReportTypeV2.GUARDIAN.wireName,
                scopeAlias = "scope-$xss",
                periodFrom = "2026-11-01",
                periodTo = "2026-11-30",
                contentHash = sampleContentHash,
                watermarkText = "مسودة $xss",
                redactedFieldCodes = listOf("GUARDIAN_PHONE"),
            ),
        )

        val html = HtmlPrintBundleAdapterV2.export(table)
        val content = String(html.bytes, StandardCharsets.UTF_8)
        assertFalse("Raw <script> tag MUST be escaped", content.contains("<script>", ignoreCase = true))
        assertFalse("Raw <img tag MUST be escaped", content.contains("<img ", ignoreCase = true))
        assertTrue("Escaped script text present", content.contains("&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt;"))
        assertTrue("Redacted field code rendered", content.contains("GUARDIAN_PHONE"))
        assertTrue("Draft watermark rendered", html.manifest.draftWatermarked)
        assertFalse("No external network links allowed", content.contains("http://") || content.contains("https://"))
    }

    @Test
    fun documentModelV01AlignmentPreservesKeyedCellsSummaryRowsAndSections() {
        val columns = listOf(
            ExportColumnV2("student", "الطالب", kind = "text", requiredContext = true),
            ExportColumnV2("date", "التاريخ", kind = "date"),
            ExportColumnV2("range", "نطاق التسميع", kind = "range"),
            ExportColumnV2("rate", "الإنجاز", unit = "%", kind = "decimal"),
        )
        val keyedRow = ExportRowV2.keyed(
            id = "row-keyed-1",
            cellsByColumnId = mapOf(
                "rate" to ExportCellV2.PercentageCell("94.5"),
                "range" to ExportCellV2.RangeCell("البقرة 1", "البقرة 25"),
                "date" to ExportCellV2.DateCell("2026-11-15", "2026-11-15", "Asia/Gaza"),
                "student" to ExportCellV2.TextCell("أحمد سمير"),
            ),
        )
        val summaryRow = ExportRowV2.keyed(
            id = "summary-1",
            cellsByColumnId = mapOf(
                "student" to ExportCellV2.TextCell("الإجمالي"),
                "date" to ExportCellV2.DateCell("2026-11-30", "2026-11-30", "Asia/Gaza"),
                "range" to ExportCellV2.RangeCell("البقرة 1", "البقرة 25"),
                "rate" to ExportCellV2.PercentageCell("94.5"),
            ),
        )
        val table = ExportTableV2(
            id = "aligned_doc_model",
            title = "تقرير متوافق مع DocumentModel v0.1",
            columns = columns,
            rows = listOf(keyedRow),
            summaryRows = listOf(summaryRow),
            provenance = ExportProvenanceV2(
                reportType = ReportTypeV2.INDIVIDUAL.wireName,
                scopeAlias = "student-1",
                periodFrom = "2026-11-01",
                periodTo = "2026-11-30",
                timezone = "UTC",
                displayTimezone = "Asia/Gaza",
                contentHash = sampleContentHash,
                watermarkText = "نسخة للمراجعة",
                redactedFieldCodes = listOf("PHONE_REDACTED"),
            ),
            kpis = listOf(
                ExportKpiV2(
                    id = "avg_rate",
                    label = "متوسط الإنجاز",
                    value = ExportCellV2.PercentageCell("94.5"),
                    delta = ExportCellV2.TextCell("+4.2%"),
                    severity = "warning",
                ),
            ),
            additionalSections = listOf(
                ExportSectionV2.IdentitySection(
                    id = "identity_1",
                    title = "بيانات الطالب",
                    fields = listOf(
                        ExportSectionV2.IdentityFieldV2("الحلقة", ExportCellV2.TextCell("حلقة الفجر")),
                    ),
                ),
                ExportSectionV2.NoticeSection(
                    id = "notice_1",
                    severity = "warning",
                    code = "PARTIAL_ATTENDANCE",
                    message = "بعض الأيام غير مسجلة",
                ),
                ExportSectionV2.TableSection(
                    id = "sessions_extra",
                    title = "سجل الجلسات",
                    columns = listOf(
                        ExportColumnV2("sessionKey", "الجلسة", kind = "text"),
                        ExportColumnV2("held", "منعقدة", kind = "boolean"),
                    ),
                    rows = listOf(
                        ExportRowV2.keyed(
                            id = "sess-1",
                            cellsByColumnId = mapOf(
                                "sessionKey" to ExportCellV2.TextCell("M01"),
                                "held" to ExportCellV2.BooleanCell(true),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val xlsx = XlsxStreamingWriterV2.export(table)
        assertEquals(1, xlsx.manifest.summaryRowCount)
        assertEquals(4, xlsx.manifest.sectionCount)
        val xlsxEntries = unzipAll(xlsx.bytes)
        assertTrue("Multi-table XLSX must include sheet3.xml", xlsxEntries.containsKey("xl/worksheets/sheet3.xml"))
        parseXml(xlsxEntries.getValue("[Content_Types].xml"))
        parseXml(xlsxEntries.getValue("xl/workbook.xml"))
        parseXml(xlsxEntries.getValue("xl/_rels/workbook.xml.rels"))
        parseXml(xlsxEntries.getValue("xl/worksheets/sheet3.xml"))
        val sheet1 = String(xlsxEntries.getValue("xl/worksheets/sheet1.xml"), StandardCharsets.UTF_8)
        val sheet2 = String(xlsxEntries.getValue("xl/worksheets/sheet2.xml"), StandardCharsets.UTF_8)
        val sheet3 = String(xlsxEntries.getValue("xl/worksheets/sheet3.xml"), StandardCharsets.UTF_8)
        assertTrue(sheet1.contains("أحمد سمير"))
        assertTrue(sheet1.contains("البقرة 1 – البقرة 25"))
        assertTrue(sheet1.contains("الإجمالي"))
        assertTrue(sheet2.contains("PHONE_REDACTED"))
        assertTrue(sheet2.contains("نسخة للمراجعة"))
        assertTrue(sheet2.contains("PARTIAL_ATTENDANCE"))
        assertTrue(sheet2.contains("+4.2%"))
        assertTrue(sheet2.contains("[تنبيه]"))
        assertTrue(sheet3.contains("M01"))
        assertTrue(sheet3.contains("نعم"))

        val docx = DocxStreamingWriterV2.export(table)
        val docXml = String(unzipAll(docx.bytes).getValue("word/document.xml"), StandardCharsets.UTF_8)
        assertTrue(docXml.contains("الإجمالي"))
        assertTrue(docXml.contains("بيانات الطالب"))
        assertTrue(docXml.contains("PARTIAL_ATTENDANCE"))
        assertTrue(docXml.contains("PHONE_REDACTED"))
        assertTrue(docXml.contains("+4.2%"))
        assertTrue(docXml.contains("M01"))

        val txt = ArabicSummaryTextWriterV2.export(table)
        val txtStr = String(txt.bytes, StandardCharsets.UTF_8)
        assertTrue(txtStr.contains("+4.2%"))
        assertTrue(txtStr.contains("M01"))

        val html = HtmlPrintBundleAdapterV2.export(table)
        val htmlStr = String(html.bytes, StandardCharsets.UTF_8)
        assertTrue(htmlStr.contains("<tfoot>"))
        assertTrue(htmlStr.contains("الإجمالي"))
        assertTrue(htmlStr.contains("بيانات الطالب"))
        assertTrue(htmlStr.contains("PARTIAL_ATTENDANCE"))
        assertTrue(htmlStr.contains("+4.2%"))
        assertTrue(htmlStr.contains("kpi-warning"))
        assertTrue(htmlStr.contains("M01"))
    }

    @Test
    fun staleCrashLockIsRecoveredSafelyWhileActiveConcurrentLockIsRejected() {
        val tempDir = createTempDir("halaqati-p6-stale-lock")
        try {
            val table = buildFamilyTable(ReportTypeV2.WEEKLY, rowCount = 2)
            val artifact = CsvWriterV2.export(table)
            val lockFile = File(tempDir, ".${artifact.fileName}.lock")

            assertTrue(lockFile.createNewFile())
            try {
                ExportFileWriterV2.writeAtomically(tempDir, artifact, staleLockTimeoutMs = 60_000L)
                fail("Expected IOException for fresh active .lock")
            } catch (_: IOException) {
            }

            assertTrue(lockFile.setLastModified(System.currentTimeMillis() - 120_000L))
            val written = ExportFileWriterV2.writeAtomically(tempDir, artifact, staleLockTimeoutMs = 60_000L)
            assertTrue(written.isFile)
            assertFalse("Recovered .lock must be cleaned up after write", lockFile.exists())
        } finally {
            deleteRecursively(tempDir)
        }
    }

    @Test
    fun safeFilenameBuilderSanitizesTraversalAndMatchesPattern() {
        val prov = ExportProvenanceV2(
            reportType = "recitation_matrix",
            scopeAlias = "../halqa/alfajr:*?<>| 01",
            periodFrom = "2026-11-01",
            periodTo = "2026-11-30",
            engineVersion = "v2.0",
            contractRevision = 2,
            contentHash = sampleContentHash,
        )
        val xlsxName = ExportFileNameBuilderV2.build(prov, ExportFormatV2.XLSX)
        assertFalse(xlsxName.contains(".."))
        assertFalse(xlsxName.contains("/"))
        assertFalse(xlsxName.contains("\\"))
        assertEquals("recitation-matrix_halqa-alfajr-01_2026-11-01_2026-11-30_v2-0_r2.xlsx", xlsxName)

        val htmlName = ExportFileNameBuilderV2.build(prov, ExportFormatV2.HTML_PRINT_BUNDLE)
        assertEquals("recitation-matrix_halqa-alfajr-01_2026-11-01_2026-11-30_v2-0_r2.html", htmlName)
    }

    private fun assertThrowsCancelled(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected ExportCancelledException for $label")
        } catch (_: ExportCancelledException) {
        }
    }
}
