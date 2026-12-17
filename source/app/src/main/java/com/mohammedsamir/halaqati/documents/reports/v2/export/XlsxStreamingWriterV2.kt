package com.mohammedsamir.halaqati.documents.reports.v2.export

import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin JVM Streaming OOXML (.xlsx) writer backed solely by [ZipOutputStream] + UTF-8 XML.
 * Zero Apache POI or third-party dependencies.
 *
 * Package layout:
 * - `[Content_Types].xml`
 * - `_rels/.rels`
 * - `xl/workbook.xml`
 * - `xl/_rels/workbook.xml.rels`
 * - `xl/styles.xml`
 * - `xl/worksheets/sheet1.xml` (Primary table: RTL sheetView, frozen top header row, autoFilter, typed cells, summary rows)
 * - `xl/worksheets/sheet2.xml` (Provenance, KPIs with delta/severity, coverage, redacted fields, watermark, section summary)
 * - `xl/worksheets/sheet3.xml+` (Full data sheets for each [ExportSectionV2.TableSection] in `additionalSections`)
 */
object XlsxStreamingWriterV2 {

    private const val STYLE_BODY = 0
    private const val STYLE_HEADER = 1
    private const val STYLE_NUMERIC = 2
    private const val STYLE_MISSING = 3
    private const val STYLE_BODY_ALT = 4
    private const val STYLE_SUMMARY = 5

    data class StreamStats(
        val exportedRowCount: Int,
        val exportedSummaryRowCount: Int,
        val losslessTextFallbackCount: Int,
        val exportedRowIds: List<String> = emptyList(),
    )

    fun export(
        table: ExportTableV2,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): ExportArtifactResultV2 {
        cancellationToken.throwIfCancelled()
        lateinit var stats: StreamStats
        val bytes = ExportWriterSupportV2.buildByteArray { out ->
            stats = writeToStreamWithStats(table, out, cancellationToken)
        }
        cancellationToken.throwIfCancelled()
        val fileName = ExportFileNameBuilderV2.build(table.provenance, ExportFormatV2.XLSX)
        val manifest = ExportCoverageManifestV2(
            reportType = table.provenance.reportType,
            tableId = table.id,
            columnCount = table.columns.size,
            expectedRowCount = table.rows.size,
            exportedRowCount = stats.exportedRowCount,
            summaryRowCount = stats.exportedSummaryRowCount,
            sectionCount = 1 + table.additionalSections.size,
            losslessTextFallbackCount = stats.losslessTextFallbackCount,
            draftWatermarked = table.provenance.requiresDraftWatermark,
            expectedRowIds = table.rows.map { it.id },
            exportedRowIds = stats.exportedRowIds,
        )
        return ExportArtifactResultV2(
            fileName = fileName,
            mimeType = ExportFormatV2.XLSX.mimeType,
            format = ExportFormatV2.XLSX,
            bytes = bytes,
            artifactHash = ExportWriterSupportV2.sha256Hex(bytes),
            rowCount = stats.exportedRowCount,
            reportType = table.provenance.reportType,
            manifest = manifest,
        )
    }

    /**
     * Streams a complete OOXML `.xlsx` archive to [outputStream] and returns the count of
     * high-precision or out-of-range numeric cells that fell back to lossless text (`inlineStr`).
     */
    fun writeToStream(
        table: ExportTableV2,
        outputStream: OutputStream,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): Int = writeToStreamWithStats(table, outputStream, cancellationToken).losslessTextFallbackCount

    fun writeToStreamWithStats(
        table: ExportTableV2,
        outputStream: OutputStream,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): StreamStats {
        cancellationToken.throwIfCancelled()
        val extraTableSections = table.additionalSections.filterIsInstance<ExportSectionV2.TableSection>()
        val extraSheetNames = buildUniqueSheetNames(extraTableSections)
        lateinit var primaryStats: StreamStats
        var extraLosslessFallbacks = 0

        ZipOutputStream(outputStream).use { zip ->
            writeStaticEntry(zip, "[Content_Types].xml", contentTypesXml(extraTableSections.size))
            writeStaticEntry(zip, "_rels/.rels", rootRelsXml())
            writeStaticEntry(zip, "xl/workbook.xml", workbookXml(extraSheetNames))
            writeStaticEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml(extraTableSections.size))
            writeStaticEntry(zip, "xl/styles.xml", stylesXml())

            cancellationToken.throwIfCancelled()
            primaryStats = writeTableWorksheetEntry(
                zip = zip,
                entryPath = "xl/worksheets/sheet1.xml",
                columns = table.columns,
                rows = table.rows,
                summaryRows = table.summaryRows,
                direction = table.provenance.direction,
                watermark = table.provenance.effectiveWatermarkText?.takeIf { "LIVE_DIAGNOSTIC_ONLY" in table.provenance.warningCodes },
                cancellationToken = cancellationToken,
            )

            extraTableSections.forEachIndexed { idx, section ->
                cancellationToken.throwIfCancelled()
                val sheetIndex = idx + 3
                val sectionStats = writeTableWorksheetEntry(
                    zip = zip,
                    entryPath = "xl/worksheets/sheet$sheetIndex.xml",
                    columns = section.columns,
                    rows = section.rows,
                    summaryRows = section.summaryRows,
                    direction = table.provenance.direction,
                watermark = table.provenance.effectiveWatermarkText?.takeIf { "LIVE_DIAGNOSTIC_ONLY" in table.provenance.warningCodes },
                    cancellationToken = cancellationToken,
                )
                extraLosslessFallbacks += sectionStats.losslessTextFallbackCount
            }

            cancellationToken.throwIfCancelled()
            writeSheet2MetadataEntry(zip, table, primaryStats, cancellationToken)
        }
        return primaryStats.copy(
            losslessTextFallbackCount = primaryStats.losslessTextFallbackCount + extraLosslessFallbacks,
        )
    }

    private fun buildUniqueSheetNames(sections: List<ExportSectionV2.TableSection>): List<String> {
        val used = hashSetOf("Report", "Metadata")
        val forbidden = charArrayOf(':', '\\', '/', '?', '*', '[', ']')
        return sections.mapIndexed { idx, sec ->
            val cleaned = buildString(sec.title.length) {
                for (ch in sec.title) {
                    if (ch !in forbidden && ch.code >= 0x20) append(ch) else append(' ')
                }
            }.trim().ifEmpty { "Section_${idx + 1}" }
            var candidate = cleaned.take(31).trim().ifEmpty { "Section_${idx + 1}" }
            var suffix = 2
            while (!used.add(candidate)) {
                val tag = " ($suffix)"
                candidate = cleaned.take((31 - tag.length).coerceAtLeast(1)).trim() + tag
                suffix++
            }
            candidate
        }
    }

    private fun newDeterministicEntry(name: String): ZipEntry =
        ZipEntry(name).apply {
            time = ExportWriterSupportV2.DETERMINISTIC_ZIP_TIME_MS
        }

    private fun writeStaticEntry(zip: ZipOutputStream, name: String, xml: String) {
        zip.putNextEntry(newDeterministicEntry(name))
        zip.write(ExportWriterSupportV2.utf8Bytes(xml))
        zip.closeEntry()
    }

    private fun writeTableWorksheetEntry(
        zip: ZipOutputStream,
        entryPath: String,
        columns: List<ExportColumnV2>,
        rows: List<ExportRowV2>,
        summaryRows: List<ExportRowV2>,
        direction: String,
        watermark: String?,
        cancellationToken: ExportCancellationToken,
    ): StreamStats {
        var exportedRows = 0
        var exportedSummaryRows = 0
        var losslessFallbacks = 0
        val exportedRowIds = ArrayList<String>(rows.size)
        zip.putNextEntry(newDeterministicEntry(entryPath))
        val writer = BufferedWriter(OutputStreamWriter(zip, StandardCharsets.UTF_8), 16 * 1024)
        val rtlFlag = if (direction.equals("ltr", ignoreCase = true)) "0" else "1"
        val lastColRef = columnIndexToExcelRef(columns.size - 1)
        val headerRow = if (watermark == null) 1 else 2
        val lastDataRowNum = rows.size + headerRow

        writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        writer.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        writer.write("<sheetViews>")
        writer.write("<sheetView workbookViewId=\"0\" rightToLeft=\"$rtlFlag\">")
        writer.write("<pane ySplit=\"$headerRow\" topLeftCell=\"A${headerRow+1}\" activePane=\"bottomLeft\" state=\"frozen\"/>")
        writer.write("</sheetView>")
        writer.write("</sheetViews>")
        writer.write("<sheetFormatPr defaultRowHeight=\"20\"/>")

        writer.write("<cols>")
        columns.forEachIndexed { idx, col ->
            val colNum = idx + 1
            val width = (col.headerText().length + 6).coerceIn(14, 42)
            writer.write("<col min=\"$colNum\" max=\"$colNum\" width=\"$width\" customWidth=\"1\"/>")
        }
        writer.write("</cols>")

        writer.write("<sheetData>")

        // Row 1: Header row
        if (watermark != null) {
            val escaped = ExportWriterSupportV2.escapeXml(watermark)
            writer.write("<row r=\"1\" ht=\"30\" customHeight=\"1\"><c r=\"A1\" s=\"$STYLE_HEADER\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c></row>")
        }
        writer.write("<row r=\"$headerRow\" ht=\"24\" customHeight=\"1\">")
        columns.forEachIndexed { colIdx, col ->
            val ref = "${columnIndexToExcelRef(colIdx)}$headerRow"
            val escaped = ExportWriterSupportV2.escapeXml(col.headerText())
            writer.write("<c r=\"$ref\" s=\"$STYLE_HEADER\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
        }
        writer.write("</row>")

        // Data rows: 2..(N+1) — zero silent truncation
        rows.forEachIndexed { rowIdx, row ->
            cancellationToken.throwIfCancelled()
            val excelRow = rowIdx + headerRow + 1
            val textStyle = if (rowIdx % 2 == 1) STYLE_BODY_ALT else STYLE_BODY
            val resolvedCells = row.resolveCells(columns)
            writer.write("<row r=\"$excelRow\">")
            resolvedCells.forEachIndexed { colIdx, cell ->
                val ref = "${columnIndexToExcelRef(colIdx)}$excelRow"
                losslessFallbacks += writeCell(writer, ref, cell, textStyle)
            }
            writer.write("</row>")
            exportedRowIds.add(row.id)
            exportedRows++
        }

        // Optional summary rows immediately following data rows
        summaryRows.forEachIndexed { sumIdx, row ->
            cancellationToken.throwIfCancelled()
            val excelRow = rows.size + headerRow + 1 + sumIdx
            val resolvedCells = row.resolveCells(columns)
            writer.write("<row r=\"$excelRow\">")
            resolvedCells.forEachIndexed { colIdx, cell ->
                val ref = "${columnIndexToExcelRef(colIdx)}$excelRow"
                losslessFallbacks += writeCell(writer, ref, cell, STYLE_SUMMARY)
            }
            writer.write("</row>")
            exportedSummaryRows++
        }

        writer.write("</sheetData>")
        writer.write("<autoFilter ref=\"A$headerRow:$lastColRef$lastDataRowNum\"/>")
        if (watermark != null && columns.size > 1) writer.write("<mergeCells count=\"1\"><mergeCell ref=\"A1:${lastColRef}1\"/></mergeCells>")
        writer.write("</worksheet>")
        writer.flush()
        zip.closeEntry()
        return StreamStats(
            exportedRowCount = exportedRows,
            exportedSummaryRowCount = exportedSummaryRows,
            losslessTextFallbackCount = losslessFallbacks,
            exportedRowIds = exportedRowIds,
        )
    }

    private fun writeCell(
        writer: BufferedWriter,
        ref: String,
        cell: ExportCellV2,
        textStyle: Int,
    ): Int {
        return when (cell) {
            is ExportCellV2.NumericCell -> {
                if (cell.fitsExcelDecimalFidelity()) {
                    writer.write("<c r=\"$ref\" s=\"$STYLE_NUMERIC\" t=\"n\"><v>${cell.canonicalValue}</v></c>")
                    0
                } else {
                    val escaped = ExportWriterSupportV2.escapeXml(cell.canonicalValue)
                    writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                    1
                }
            }
            is ExportCellV2.PercentageCell -> {
                if (cell.fitsExcelDecimalFidelity()) {
                    writer.write("<c r=\"$ref\" s=\"$STYLE_NUMERIC\" t=\"n\"><v>${cell.canonicalValue}</v></c>")
                    0
                } else {
                    val escaped = ExportWriterSupportV2.escapeXml(cell.canonicalValue)
                    writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                    1
                }
            }
            is ExportCellV2.TextCell -> {
                val escaped = ExportWriterSupportV2.escapeXml(cell.value)
                writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                0
            }
            is ExportCellV2.DateCell -> {
                val escaped = ExportWriterSupportV2.escapeXml(cell.displayValue)
                writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                0
            }
            is ExportCellV2.DateTimeCell -> {
                val escaped = ExportWriterSupportV2.escapeXml(cell.displayValue)
                writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                0
            }
            is ExportCellV2.RangeCell -> {
                val escaped = ExportWriterSupportV2.escapeXml(cell.displayValue)
                writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                0
            }
            is ExportCellV2.MissingCell -> {
                val escaped = ExportWriterSupportV2.escapeXml(cell.displayValue)
                writer.write("<c r=\"$ref\" s=\"$STYLE_MISSING\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                0
            }
            is ExportCellV2.BooleanCell -> {
                val escaped = ExportWriterSupportV2.escapeXml(cell.localizedLabel())
                writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                0
            }
        }
    }

    private fun writeSheet2MetadataEntry(
        zip: ZipOutputStream,
        table: ExportTableV2,
        stats: StreamStats,
        cancellationToken: ExportCancellationToken,
    ) {
        val p = table.provenance
        val expectedRowIds = table.rows.map { it.id }
        val rowIdsDigest = ExportCoverageManifestV2.computeRowIdsDigest(stats.exportedRowIds)
        val includesAllRows = stats.exportedRowCount == table.rows.size &&
            stats.exportedRowIds.size == table.rows.size &&
            stats.exportedRowIds.distinct().size == stats.exportedRowIds.size &&
            stats.exportedRowIds.toSet() == expectedRowIds.toSet()
        val rows = mutableListOf(
            "reportType" to p.reportType,
            "contentHash" to p.contentHash,
            "metricVersion" to p.metricVersion,
            "period" to "${p.periodFrom} .. ${p.periodTo} (${p.timezone})",
            "displayTimezone" to p.displayTimezone,
            "consistency.state" to p.consistencyState,
            "snapshot.state" to p.snapshotState,
            "engineVersion" to p.engineVersion,
            "contractRevision" to p.contractRevision.toString(),
            "scopeAlias" to p.scopeAlias,
            "pendingLocalEdits" to p.pendingLocalEdits.toString(),
            "draftWatermark" to p.requiresDraftWatermark.toString(),
            "watermarkText" to (p.effectiveWatermarkText ?: ""),
            "warningCodes" to p.warningCodes.joinToString(", "),
            "redactedFieldCodes" to p.redactedFieldCodes.joinToString(", "),
            "expectedRowCount" to table.rows.size.toString(),
            "exportedRowCount" to stats.exportedRowCount.toString(),
            "includesAllRows" to includesAllRows.toString(),
            "rowIdsDigest" to rowIdsDigest,
            "summaryRowCount" to stats.exportedSummaryRowCount.toString(),
            "sectionCount" to (1 + table.additionalSections.size).toString(),
            "columnCount" to table.columns.size.toString(),
            "losslessTextFallbackCount" to stats.losslessTextFallbackCount.toString(),
            "asOf" to p.asOf,
        )
        for (kpi in table.kpis) {
            rows.add("kpi.${kpi.id} (${kpi.label})" to ExportWriterSupportV2.formatKpiValueWithDelta(kpi))
        }
        var extraSheetNum = 3
        for (section in table.additionalSections) {
            when (section) {
                is ExportSectionV2.IdentitySection -> {
                    for (field in section.fields) {
                        rows.add("section.${section.id}.${field.label}" to ExportWriterSupportV2.formatCellDisplay(field.cell))
                    }
                }
                is ExportSectionV2.NoticeSection -> {
                    rows.add("notice.${section.code} (${section.severity})" to section.message)
                }
                is ExportSectionV2.TableSection -> {
                    rows.add("section.table.${section.id}" to "${section.title} (${section.rows.size} rows -> sheet${extraSheetNum++})")
                }
            }
        }

        zip.putNextEntry(newDeterministicEntry("xl/worksheets/sheet2.xml"))
        val writer = BufferedWriter(OutputStreamWriter(zip, StandardCharsets.UTF_8), 8 * 1024)
        val rtlFlag = if (p.direction.equals("ltr", ignoreCase = true)) "0" else "1"

        writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        writer.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        writer.write("<sheetViews>")
        writer.write("<sheetView workbookViewId=\"0\" rightToLeft=\"$rtlFlag\">")
        writer.write("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>")
        writer.write("</sheetView>")
        writer.write("</sheetViews>")
        writer.write("<cols>")
        writer.write("<col min=\"1\" max=\"1\" width=\"32\" customWidth=\"1\"/>")
        writer.write("<col min=\"2\" max=\"2\" width=\"72\" customWidth=\"1\"/>")
        writer.write("</cols>")
        writer.write("<sheetData>")
        writer.write("<row r=\"1\" ht=\"24\" customHeight=\"1\">")
        writer.write("<c r=\"A1\" s=\"$STYLE_HEADER\" t=\"inlineStr\"><is><t>Field</t></is></c>")
        writer.write("<c r=\"B1\" s=\"$STYLE_HEADER\" t=\"inlineStr\"><is><t>Value</t></is></c>")
        writer.write("</row>")

        rows.forEachIndexed { idx, (key, value) ->
            cancellationToken.throwIfCancelled()
            val rowNum = idx + 2
            val kEsc = ExportWriterSupportV2.escapeXml(key)
            val vEsc = ExportWriterSupportV2.escapeXml(value)
            writer.write("<row r=\"$rowNum\">")
            writer.write("<c r=\"A$rowNum\" s=\"$STYLE_BODY\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$kEsc</t></is></c>")
            writer.write("<c r=\"B$rowNum\" s=\"$STYLE_BODY\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$vEsc</t></is></c>")
            writer.write("</row>")
        }

        writer.write("</sheetData>")
        writer.write("</worksheet>")
        writer.flush()
        zip.closeEntry()
    }

    internal fun columnIndexToExcelRef(zeroBasedIndex: Int): String {
        require(zeroBasedIndex >= 0) { "Column index must be non-negative: $zeroBasedIndex" }
        var n = zeroBasedIndex + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun contentTypesXml(extraSheetCount: Int): String {
        val extraOverrides = buildString {
            for (i in 0 until extraSheetCount) {
                val sheetNum = i + 3
                append("\n          <Override PartName=\"/xl/worksheets/sheet$sheetNum.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
            }
        }
        return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Default Extension="xml" ContentType="application/xml"/>
          <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
          <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
          <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
          <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>$extraOverrides
        </Types>
    """.trimIndent()
    }

    private fun rootRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
        </Relationships>
    """.trimIndent()

    private fun workbookXml(extraSheetNames: List<String>): String {
        val extraSheets = buildString {
            extraSheetNames.forEachIndexed { idx, name ->
                val sheetId = idx + 3
                val rId = "rId${idx + 4}"
                val escapedName = ExportWriterSupportV2.escapeXml(name)
                append("\n            <sheet name=\"$escapedName\" sheetId=\"$sheetId\" r:id=\"$rId\"/>")
            }
        }
        return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
          <sheets>
            <sheet name="Report" sheetId="1" r:id="rId1"/>
            <sheet name="Metadata" sheetId="2" r:id="rId2"/>$extraSheets
          </sheets>
        </workbook>
    """.trimIndent()
    }

    private fun workbookRelsXml(extraSheetCount: Int): String {
        val extraRels = buildString {
            for (i in 0 until extraSheetCount) {
                val sheetNum = i + 3
                val rId = "rId${i + 4}"
                append("\n          <Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet$sheetNum.xml\"/>")
            }
        }
        return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
          <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>$extraRels
        </Relationships>
    """.trimIndent()
    }

    private fun stylesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <fonts count="4">
            <font><sz val="11"/><color rgb="FF1F2937"/><name val="Cairo"/></font>
            <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Cairo"/></font>
            <font><i/><sz val="10"/><color rgb="FF6B7280"/><name val="Cairo"/></font>
            <font><b/><sz val="11"/><color rgb="FF1B5E20"/><name val="Cairo"/></font>
          </fonts>
          <fills count="5">
            <fill><patternFill patternType="none"/></fill>
            <fill><patternFill patternType="gray125"/></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FF1B5E20"/><bgColor indexed="64"/></patternFill></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FFF4F7F5"/><bgColor indexed="64"/></patternFill></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FFE8F5E9"/><bgColor indexed="64"/></patternFill></fill>
          </fills>
          <borders count="2">
            <border><left/><right/><top/><bottom/><diagonal/></border>
            <border>
              <left style="thin"><color rgb="FFD0D7DE"/></left>
              <right style="thin"><color rgb="FFD0D7DE"/></right>
              <top style="thin"><color rgb="FFD0D7DE"/></top>
              <bottom style="thin"><color rgb="FFD0D7DE"/></bottom>
              <diagonal/>
            </border>
          </borders>
          <cellStyleXfs count="1">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
          </cellStyleXfs>
          <cellXfs count="6">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
              <alignment vertical="center" readingOrder="2" wrapText="1"/>
            </xf>
            <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
              <alignment horizontal="center" vertical="center" readingOrder="2" wrapText="1"/>
            </xf>
            <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
              <alignment horizontal="center" vertical="center"/>
            </xf>
            <xf numFmtId="0" fontId="2" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
              <alignment horizontal="center" vertical="center" readingOrder="2"/>
            </xf>
            <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
              <alignment vertical="center" readingOrder="2" wrapText="1"/>
            </xf>
            <xf numFmtId="0" fontId="3" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
              <alignment vertical="center" readingOrder="2" wrapText="1"/>
            </xf>
          </cellXfs>
        </styleSheet>
    """.trimIndent()
}
