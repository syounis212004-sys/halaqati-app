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
 * - `xl/worksheets/sheet1.xml` (RTL sheetView, frozen top header row, autoFilter, typed cells)
 * - `xl/worksheets/sheet2.xml` (Provenance & metadata sheet)
 */
object XlsxStreamingWriterV2 {

    private const val STYLE_BODY = 0
    private const val STYLE_HEADER = 1
    private const val STYLE_NUMERIC = 2
    private const val STYLE_MISSING = 3
    private const val STYLE_BODY_ALT = 4

    fun export(
        table: ExportTableV2,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): ExportArtifactResultV2 {
        cancellationToken.throwIfCancelled()
        var losslessFallbackCount = 0
        val bytes = ExportWriterSupportV2.buildByteArray { out ->
            losslessFallbackCount = writeToStream(table, out, cancellationToken)
        }
        cancellationToken.throwIfCancelled()
        val fileName = ExportFileNameBuilderV2.build(table.provenance, ExportFormatV2.XLSX)
        val manifest = ExportCoverageManifestV2(
            reportType = table.provenance.reportType,
            tableId = table.id,
            columnCount = table.columns.size,
            rowCount = table.rows.size,
            losslessTextFallbackCount = losslessFallbackCount,
            includesAllRows = true,
            draftWatermarked = table.provenance.requiresDraftWatermark,
        )
        return ExportArtifactResultV2(
            fileName = fileName,
            mimeType = ExportFormatV2.XLSX.mimeType,
            format = ExportFormatV2.XLSX,
            bytes = bytes,
            artifactHash = ExportWriterSupportV2.sha256Hex(bytes),
            rowCount = table.rows.size,
            reportType = table.provenance.reportType,
            manifest = manifest,
        )
    }

    /**
     * Streams a complete OOXML `.xlsx` archive to [outputStream] and returns the count of
     * high-precision numeric cells that fell back to lossless text (`inlineStr`).
     */
    fun writeToStream(
        table: ExportTableV2,
        outputStream: OutputStream,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): Int {
        cancellationToken.throwIfCancelled()
        var losslessFallbackCount = 0
        ZipOutputStream(outputStream, StandardCharsets.UTF_8).use { zip ->
            writeStaticEntry(zip, "[Content_Types].xml", contentTypesXml())
            writeStaticEntry(zip, "_rels/.rels", rootRelsXml())
            writeStaticEntry(zip, "xl/workbook.xml", workbookXml())
            writeStaticEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml())
            writeStaticEntry(zip, "xl/styles.xml", stylesXml())

            cancellationToken.throwIfCancelled()
            losslessFallbackCount = writeSheet1Entry(zip, table, cancellationToken)

            cancellationToken.throwIfCancelled()
            writeSheet2MetadataEntry(zip, table, losslessFallbackCount, cancellationToken)
        }
        return losslessFallbackCount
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

    private fun writeSheet1Entry(
        zip: ZipOutputStream,
        table: ExportTableV2,
        cancellationToken: ExportCancellationToken,
    ): Int {
        var losslessFallbacks = 0
        zip.putNextEntry(newDeterministicEntry("xl/worksheets/sheet1.xml"))
        val writer = BufferedWriter(OutputStreamWriter(zip, StandardCharsets.UTF_8), 16 * 1024)
        val rtlFlag = if (table.provenance.direction.equals("ltr", ignoreCase = true)) "0" else "1"
        val lastColRef = columnIndexToExcelRef(table.columns.size - 1)
        val lastRowNum = table.rows.size + 1

        writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        writer.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        writer.write("<sheetViews>")
        writer.write("<sheetView workbookViewId=\"0\" rightToLeft=\"$rtlFlag\">")
        writer.write("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>")
        writer.write("</sheetView>")
        writer.write("</sheetViews>")
        writer.write("<sheetFormatPr defaultRowHeight=\"20\"/>")

        writer.write("<cols>")
        table.columns.forEachIndexed { idx, col ->
            val colNum = idx + 1
            val width = (col.headerText().length + 6).coerceIn(14, 42)
            writer.write("<col min=\"$colNum\" max=\"$colNum\" width=\"$width\" customWidth=\"1\"/>")
        }
        writer.write("</cols>")

        writer.write("<sheetData>")

        // Row 1: Header row
        writer.write("<row r=\"1\" ht=\"24\" customHeight=\"1\">")
        table.columns.forEachIndexed { colIdx, col ->
            val ref = "${columnIndexToExcelRef(colIdx)}1"
            val escaped = ExportWriterSupportV2.escapeXml(col.headerText())
            writer.write("<c r=\"$ref\" s=\"$STYLE_HEADER\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
        }
        writer.write("</row>")

        // Data rows: 2..(N+1) — zero silent truncation
        table.rows.forEachIndexed { rowIdx, row ->
            cancellationToken.throwIfCancelled()
            val excelRow = rowIdx + 2
            val textStyle = if (rowIdx % 2 == 1) STYLE_BODY_ALT else STYLE_BODY
            writer.write("<row r=\"$excelRow\">")
            row.cells.forEachIndexed { colIdx, cell ->
                val ref = "${columnIndexToExcelRef(colIdx)}$excelRow"
                when (cell) {
                    is ExportCellV2.NumericCell -> {
                        if (cell.isExcelDoubleExact()) {
                            writer.write("<c r=\"$ref\" s=\"$STYLE_NUMERIC\" t=\"n\"><v>${cell.canonicalValue}</v></c>")
                        } else {
                            losslessFallbacks++
                            val escaped = ExportWriterSupportV2.escapeXml(cell.canonicalValue)
                            writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                        }
                    }
                    is ExportCellV2.TextCell -> {
                        val escaped = ExportWriterSupportV2.escapeXml(cell.value)
                        writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                    }
                    is ExportCellV2.MissingCell -> {
                        val escaped = ExportWriterSupportV2.escapeXml(cell.displayValue)
                        writer.write("<c r=\"$ref\" s=\"$STYLE_MISSING\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                    }
                    is ExportCellV2.BooleanCell -> {
                        val escaped = ExportWriterSupportV2.escapeXml(cell.localizedLabel())
                        writer.write("<c r=\"$ref\" s=\"$textStyle\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>")
                    }
                }
            }
            writer.write("</row>")
        }

        writer.write("</sheetData>")
        writer.write("<autoFilter ref=\"A1:$lastColRef$lastRowNum\"/>")
        writer.write("</worksheet>")
        writer.flush()
        zip.closeEntry()
        return losslessFallbacks
    }

    private fun writeSheet2MetadataEntry(
        zip: ZipOutputStream,
        table: ExportTableV2,
        losslessFallbackCount: Int,
        cancellationToken: ExportCancellationToken,
    ) {
        val p = table.provenance
        val rows = listOf(
            "reportType" to p.reportType,
            "contentHash" to p.contentHash,
            "metricVersion" to p.metricVersion,
            "period" to "${p.periodFrom} .. ${p.periodTo} (${p.timezone})",
            "consistency.state" to p.consistencyState,
            "snapshot.state" to p.snapshotState,
            "engineVersion" to p.engineVersion,
            "contractRevision" to p.contractRevision.toString(),
            "scopeAlias" to p.scopeAlias,
            "pendingLocalEdits" to p.pendingLocalEdits.toString(),
            "draftWatermark" to p.requiresDraftWatermark.toString(),
            "warningCodes" to p.warningCodes.joinToString(", "),
            "rowCount" to table.rows.size.toString(),
            "columnCount" to table.columns.size.toString(),
            "losslessTextFallbackCount" to losslessFallbackCount.toString(),
            "asOf" to p.asOf,
        )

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
        writer.write("<col min=\"1\" max=\"1\" width=\"28\" customWidth=\"1\"/>")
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

    private fun contentTypesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Default Extension="xml" ContentType="application/xml"/>
          <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
          <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
          <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
          <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
        </Types>
    """.trimIndent()

    private fun rootRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
        </Relationships>
    """.trimIndent()

    private fun workbookXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
          <sheets>
            <sheet name="Report" sheetId="1" r:id="rId1"/>
            <sheet name="Metadata" sheetId="2" r:id="rId2"/>
          </sheets>
        </workbook>
    """.trimIndent()

    private fun workbookRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
          <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
        </Relationships>
    """.trimIndent()

    private fun stylesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <fonts count="3">
            <font><sz val="11"/><color rgb="FF1F2937"/><name val="Cairo"/></font>
            <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Cairo"/></font>
            <font><i/><sz val="10"/><color rgb="FF6B7280"/><name val="Cairo"/></font>
          </fonts>
          <fills count="4">
            <fill><patternFill patternType="none"/></fill>
            <fill><patternFill patternType="gray125"/></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FF1B5E20"/><bgColor indexed="64"/></patternFill></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FFF4F7F5"/><bgColor indexed="64"/></patternFill></fill>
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
          <cellXfs count="5">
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
          </cellXfs>
        </styleSheet>
    """.trimIndent()
}
