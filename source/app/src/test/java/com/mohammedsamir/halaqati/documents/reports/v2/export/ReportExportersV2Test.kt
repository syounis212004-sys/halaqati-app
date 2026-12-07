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
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.stream.Collectors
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

    private fun buildFamilyTable(
        reportType: ReportTypeV2,
        rowCount: Int = 4,
    ): ExportTableV2 {
        val provenance = ExportProvenanceV2(
            reportType = reportType.wireName,
            scopeAlias = "حلقة الفجر",
            periodFrom = "2026-11-01",
            periodTo = "2026-11-30",
            timezone = "Asia/Gaza",
            engineVersion = "v2.0",
            contractRevision = 2,
            metricVersion = "v2.0",
            contentHash = sampleContentHash,
            snapshotState = "fresh",
            consistencyState = "verified",
            pendingLocalEdits = false,
            asOf = "2026-12-07T18:00:00Z",
            warningCodes = listOf("SAMPLE_NOTICE_CODE"),
            locale = "ar",
            direction = "rtl",
        )
        val columns = listOf(
            ExportColumnV2(id = "student", label = "اسم الطالب", requiredContext = true, repeatOnHorizontalSplit = true),
            ExportColumnV2(id = "pages", label = "الصفحات", unit = "صفحة"),
            ExportColumnV2(id = "score", label = "نسبة الإتقان", unit = "%"),
            ExportColumnV2(id = "verified", label = "مكتمل"),
            ExportColumnV2(id = "notes", label = "ملاحظات"),
        )
        val rows = (1..rowCount).map { idx ->
            val noteCell: ExportCellV2 = when {
                idx == 1 -> ExportCellV2.TextCell("ممتاز & منضبط <\"حفظ\"> 'جيد'")
                idx % 4 == 0 -> ExportCellV2.MissingCell(reason = "unrecorded", displayValue = "—")
                else -> ExportCellV2.TextCell("ملاحظة الطالب رقم $idx")
            }
            val pagesCell: ExportCellV2 = if (idx == 2 && rowCount == 4) {
                // 17 significant digits: exceeds IEEE-754 double precision -> triggers lossless text fallback in XLSX
                ExportCellV2.NumericCell.ofDecimal("12345678901234.567", unit = "صفحة")
            } else {
                ExportCellV2.NumericCell.ofDecimal("${idx}.5", unit = "صفحة")
            }
            ExportRowV2(
                id = "row-${idx.toString().padStart(3, '0')}",
                cells = listOf(
                    ExportCellV2.TextCell("طالب ${reportType.wireName} #$idx"),
                    pagesCell,
                    ExportCellV2.NumericCell.of(80 + (idx % 20), unit = "%"),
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
    fun all19ReportFamiliesGenerateValidXlsxDocxCsvAndText() {
        assertEquals("Expected all 19 P0 report families", 19, ReportTypeV2.entries.size)
        val sampleOutDir = System.getProperty("halaqati.p6.samples.outDir")
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it).toPath() }

        for (family in ReportTypeV2.entries) {
            val table = buildFamilyTable(family, rowCount = 4)

            // 1. XLSX
            val xlsx = XlsxStreamingWriterV2.export(table)
            val xlsxRepeat = XlsxStreamingWriterV2.export(table)
            assertEquals("Deterministic XLSX hash for ${family.wireName}", xlsx.artifactHash, xlsxRepeat.artifactHash)
            assertEquals(sha256Hex(xlsx.bytes), xlsx.artifactHash)
            assertEquals(ExportFormatV2.XLSX.mimeType, xlsx.mimeType)
            assertEquals(4, xlsx.rowCount)
            assertEquals(family.wireName, xlsx.reportType)
            assertEquals(1, xlsx.manifest.losslessTextFallbackCount)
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

            val sheet2Text = String(xlsxZip.getValue("xl/worksheets/sheet2.xml"), StandardCharsets.UTF_8)
            assertTrue(sheet2Text.contains(family.wireName))
            assertTrue(sheet2Text.contains(sampleContentHash))
            assertTrue(sheet2Text.contains("metricVersion"))
            assertTrue(sheet2Text.contains("consistency.state"))
            assertTrue(sheet2Text.contains("2026-11-01 .. 2026-11-30 (Asia/Gaza)"))

            // 2. DOCX
            val docx = DocxStreamingWriterV2.export(table)
            val docxRepeat = DocxStreamingWriterV2.export(table)
            assertEquals("Deterministic DOCX hash for ${family.wireName}", docx.artifactHash, docxRepeat.artifactHash)
            assertEquals(sha256Hex(docx.bytes), docx.artifactHash)
            assertEquals(ExportFormatV2.DOCX.mimeType, docx.mimeType)
            assertEquals(4, docx.rowCount)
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
            val wordDoc = parseXml(docXmlBytes)
            assertTrue("DOCX requires <w:bidi/>", wordDoc.getElementsByTagNameNS("*", "bidi").length > 0)
            assertTrue("DOCX requires <w:rtl/>", wordDoc.getElementsByTagNameNS("*", "rtl").length > 0)
            assertTrue("DOCX requires <w:bidiVisual/>", wordDoc.getElementsByTagNameNS("*", "bidiVisual").length > 0)
            assertTrue("DOCX requires repeating <w:tblHeader/>", wordDoc.getElementsByTagNameNS("*", "tblHeader").length > 0)
            assertTrue("DOCX requires blank decorative signature lines per O21", docText.contains("____________________"))

            // 3. CSV
            val csv = CsvWriterV2.export(table)
            assertEquals(sha256Hex(csv.bytes), csv.artifactHash)
            assertEquals(ExportFormatV2.CSV.mimeType, csv.mimeType)
            assertEquals(4, csv.rowCount)
            assertEquals(family.wireName, csv.reportType)
            assertTrue("CSV filename ends with .csv", csv.fileName.endsWith(".csv"))
            assertEquals(0xEF.toByte(), csv.bytes[0])
            assertEquals(0xBB.toByte(), csv.bytes[1])
            assertEquals(0xBF.toByte(), csv.bytes[2])

            // 4. Arabic Summary TEXT
            val txt = ArabicSummaryTextWriterV2.export(table)
            assertEquals(sha256Hex(txt.bytes), txt.artifactHash)
            assertEquals(ExportFormatV2.TEXT.mimeType, txt.mimeType)
            assertEquals(4, txt.rowCount)
            assertEquals(family.wireName, txt.reportType)
            val txtContent = String(txt.bytes, StandardCharsets.UTF_8)
            assertTrue(txtContent.contains(family.wireName))
            assertTrue(txtContent.contains(sampleContentHash))
            assertTrue(txtContent.contains("2026-12-07T18:00:00Z"))
            assertTrue(txtContent.contains("SAMPLE_NOTICE_CODE"))

            if (sampleOutDir != null) {
                ExportFileWriterV2.writeAtomically(sampleOutDir, xlsx)
                ExportFileWriterV2.writeAtomically(sampleOutDir, docx)
                ExportFileWriterV2.writeAtomically(sampleOutDir, csv)
                ExportFileWriterV2.writeAtomically(sampleOutDir, txt)
            }
        }
    }

    @Test
    fun stressTest121RowsExportsAllRowsWithZeroSilentTruncation() {
        val table = buildFamilyTable(ReportTypeV2.RECITATION_MATRIX, rowCount = 121)

        // XLSX: 1 header row + 121 data rows = 122 rows
        val xlsx = XlsxStreamingWriterV2.export(table)
        assertEquals(121, xlsx.rowCount)
        assertEquals(121, xlsx.manifest.rowCount)
        val sheet1Doc = parseXml(unzipAll(xlsx.bytes).getValue("xl/worksheets/sheet1.xml"))
        val xlsxRows = sheet1Doc.getElementsByTagNameNS("*", "row")
        assertEquals("XLSX must contain 1 header + 121 data rows", 122, xlsxRows.length)
        val sheet1Str = String(unzipAll(xlsx.bytes).getValue("xl/worksheets/sheet1.xml"), StandardCharsets.UTF_8)
        assertTrue(sheet1Str.contains("طالب recitation_matrix #1"))
        assertTrue(sheet1Str.contains("طالب recitation_matrix #121"))

        // DOCX: primary table must have 1 header row + 121 data rows = 122 rows
        val docx = DocxStreamingWriterV2.export(table)
        assertEquals(121, docx.rowCount)
        assertEquals(121, docx.manifest.rowCount)
        val docXml = unzipAll(docx.bytes).getValue("word/document.xml")
        val wordDoc = parseXml(docXml)
        val tables = wordDoc.getElementsByTagNameNS("*", "tbl")
        assertTrue("Expected data table + signature table", tables.length >= 2)
        val primaryTable = tables.item(0) as Element
        val primaryRows = primaryTable.getElementsByTagNameNS("*", "tr")
        assertEquals("DOCX primary table must contain 1 header + 121 data rows", 122, primaryRows.length)
        val docxStr = String(docXml, StandardCharsets.UTF_8)
        assertTrue(docxStr.contains("طالب recitation_matrix #121"))

        // CSV: 1 header line + 121 data lines = 122 lines
        val csv = CsvWriterV2.export(table, includeBom = false)
        assertEquals(121, csv.rowCount)
        val csvLines = String(csv.bytes, StandardCharsets.UTF_8)
            .split("\r\n")
            .filter { it.isNotEmpty() }
        assertEquals("CSV must contain 1 header + 121 data lines", 122, csvLines.size)
        assertTrue(csvLines.last().contains("طالب recitation_matrix #121"))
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
    fun cancellationTokenThrowsExportCancelledExceptionAndLeavesZeroTempFiles() {
        val tempDir = Files.createTempDirectory("halaqati-p6-cancel-test")
        try {
            val table = buildFamilyTable(ReportTypeV2.SUMMARY_COMPACT, rowCount = 40)

            // 1. Pre-cancelled token on direct writer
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

            // 2. Mid-stream cancellation during atomic file write leaves zero temp files
            var checks = 0
            val midStreamToken = object : ExportCancellationToken {
                override fun isCancelled(): Boolean {
                    checks++
                    return checks >= 10
                }
            }
            val targetPath = tempDir.resolve("aborted-export.xlsx")
            assertThrowsCancelled("Atomic stream mid-write cancel") {
                ExportFileWriterV2.writeStreamAtomically(targetPath, midStreamToken) { out ->
                    XlsxStreamingWriterV2.writeToStream(table, out, midStreamToken)
                }
            }
            val remainingAfterCancel = Files.list(tempDir).use { it.collect(Collectors.toList()) }
            assertTrue(
                "Expected zero leftover temp or partial files after cancellation, found: $remainingAfterCancel",
                remainingAfterCancel.isEmpty(),
            )

            // 3. Successful atomic write leaves only final file and zero temp files
            val okArtifact = XlsxStreamingWriterV2.export(table)
            val written = ExportFileWriterV2.writeAtomically(tempDir, okArtifact)
            assertNotNull(written)
            assertTrue(Files.isRegularFile(written))
            val filesAfterSuccess = Files.list(tempDir).use { it.collect(Collectors.toList()) }
            assertEquals(listOf(written), filesAfterSuccess)
        } finally {
            Files.walk(tempDir).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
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
        val name = ExportFileNameBuilderV2.build(prov, ExportFormatV2.XLSX)
        assertFalse(name.contains(".."))
        assertFalse(name.contains("/"))
        assertFalse(name.contains("\\"))
        assertEquals("recitation-matrix_halqa-alfajr-01_2026-11-01_2026-11-30_v2-0_r2.xlsx", name)
    }

    private fun assertThrowsCancelled(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected ExportCancelledException for $label")
        } catch (_: ExportCancelledException) {
            // expected
        }
    }
}
