package com.mohammedsamir.halaqati.documents.reports.v2.export

import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin JVM Streaming OOXML (.docx) writer backed solely by [ZipOutputStream] + UTF-8 XML.
 * Produces real WordprocessingML (ZERO HTML masquerade, ZERO Apache POI).
 *
 * Package layout:
 * - `[Content_Types].xml`
 * - `_rels/.rels`
 * - `word/_rels/document.xml.rels`
 * - `word/styles.xml` (Cairo font mapping + RTL defaults)
 * - `word/document.xml` (`<w:bidi/>`, `<w:rtl/>`, `<w:bidiVisual/>`, `<w:tblHeader/>`,
 *   summary rows, additional sections, watermark/redaction notices, blank decorative signature lines per O21)
 */
object DocxStreamingWriterV2 {

    private const val W_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

    fun export(
        table: ExportTableV2,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): ExportArtifactResultV2 {
        cancellationToken.throwIfCancelled()
        var exportedRowIds: List<String> = emptyList()
        val bytes = ExportWriterSupportV2.buildByteArray { out ->
            exportedRowIds = writeToStreamWithRowIds(table, out, cancellationToken)
        }
        cancellationToken.throwIfCancelled()
        val fileName = ExportFileNameBuilderV2.build(table.provenance, ExportFormatV2.DOCX)
        val manifest = ExportCoverageManifestV2(
            reportType = table.provenance.reportType,
            tableId = table.id,
            columnCount = table.columns.size,
            expectedRowCount = table.rows.size,
            exportedRowCount = exportedRowIds.size,
            summaryRowCount = table.summaryRows.size,
            sectionCount = 1 + table.additionalSections.size,
            losslessTextFallbackCount = 0,
            draftWatermarked = table.provenance.requiresDraftWatermark,
            expectedRowIds = table.rows.map { it.id },
            exportedRowIds = exportedRowIds,
        )
        return ExportArtifactResultV2(
            fileName = fileName,
            mimeType = ExportFormatV2.DOCX.mimeType,
            format = ExportFormatV2.DOCX,
            bytes = bytes,
            artifactHash = ExportWriterSupportV2.sha256Hex(bytes),
            rowCount = exportedRowIds.size,
            reportType = table.provenance.reportType,
            manifest = manifest,
        )
    }

    fun writeToStream(
        table: ExportTableV2,
        outputStream: OutputStream,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): Int = writeToStreamWithRowIds(table, outputStream, cancellationToken).size

    internal fun writeToStreamWithRowIds(
        table: ExportTableV2,
        outputStream: OutputStream,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): List<String> {
        cancellationToken.throwIfCancelled()
        var exportedRowIds: List<String> = emptyList()
        ZipOutputStream(outputStream).use { zip ->
            writeStaticEntry(zip, "[Content_Types].xml", contentTypesXml())
            writeStaticEntry(zip, "_rels/.rels", rootRelsXml())
            writeStaticEntry(zip, "word/_rels/document.xml.rels", documentRelsXml())
            writeStaticEntry(zip, "word/styles.xml", stylesXml())

            cancellationToken.throwIfCancelled()
            exportedRowIds = writeDocumentXmlEntry(zip, table, cancellationToken)
        }
        return exportedRowIds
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

    private fun writeDocumentXmlEntry(
        zip: ZipOutputStream,
        table: ExportTableV2,
        cancellationToken: ExportCancellationToken,
    ): List<String> {
        val p = table.provenance
        val isRtl = !p.direction.equals("ltr", ignoreCase = true)
        var exportedRowIds: List<String> = emptyList()

        zip.putNextEntry(newDeterministicEntry("word/document.xml"))
        val writer = BufferedWriter(OutputStreamWriter(zip, StandardCharsets.UTF_8), 16 * 1024)

        writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        writer.write("<w:document xmlns:w=\"$W_NS\">")
        writer.write("<w:body>")

        // Draft / Warning / Redaction Notice Banner
        if (p.requiresDraftWatermark || p.warningCodes.isNotEmpty() || p.redactedFieldCodes.isNotEmpty()) {
            val noticeParts = mutableListOf<String>()
            p.effectiveWatermarkText?.let { noticeParts.add(it) }
            if (p.pendingLocalEdits) {
                noticeParts.add("توجد تعديلات محلية معلقة غير متزامنة")
            }
            if (p.warningCodes.isNotEmpty()) {
                noticeParts.add("تنبيهات: ${p.warningCodes.joinToString("، ")}")
            }
            if (p.redactedFieldCodes.isNotEmpty()) {
                noticeParts.add("حقول محجوبة: ${p.redactedFieldCodes.joinToString("، ")}")
            }
            writeParagraph(
                writer = writer,
                text = noticeParts.joinToString(" — "),
                styleId = "NoticeBanner",
                isRtl = isRtl,
                bold = true,
                colorHex = "B91C1C",
            )
        }

        // Report Title
        writeParagraph(
            writer = writer,
            text = table.title,
            styleId = "ReportTitle",
            isRtl = isRtl,
            bold = true,
            colorHex = "1B5E20",
        )

        // Provenance Header
        val asOfSegment = if (p.asOf.isNotBlank()) " | اعتباراً من: ${p.asOf}" else ""
        val tzSegment = if (p.displayTimezone != p.timezone) "${p.timezone} / العرض: ${p.displayTimezone}" else p.timezone
        writeParagraph(
            writer = writer,
            text = "نوع التقرير: ${p.reportType} | النطاق: ${p.scopeAlias} | الفترة: ${p.periodFrom} إلى ${p.periodTo} ($tzSegment)$asOfSegment",
            styleId = "MetaLine",
            isRtl = isRtl,
        )
        writeParagraph(
            writer = writer,
            text = "إصدار المقاييس: ${p.metricVersion} | حالة اللقطة: ${p.snapshotState} | حالة الاتساق: ${p.consistencyState} | بصمة المحتوى: ${p.contentHash}",
            styleId = "MetaLine",
            isRtl = isRtl,
        )

        // Optional KPI summary strip
        if (table.kpis.isNotEmpty()) {
            val kpiLine = table.kpis.joinToString("  |  ") { kpi ->
                val valueStr = ExportWriterSupportV2.formatCellDisplay(kpi.value)
                val unit = kpi.unit
                val unitSuffix = if (unit.isNullOrBlank() || valueStr.endsWith(unit)) "" else " $unit"
                "${kpi.label}: $valueStr$unitSuffix"
            }
            writeParagraph(
                writer = writer,
                text = kpiLine,
                styleId = "KpiLine",
                isRtl = isRtl,
                bold = true,
            )
        }

        // Primary Data Table (native WordprocessingML table with repeating header & RTL visual order)
        exportedRowIds = writeDataTable(
            writer = writer,
            columns = table.columns,
            rows = table.rows,
            summaryRows = table.summaryRows,
            isRtl = isRtl,
            cancellationToken = cancellationToken,
        )

        // Additional DocumentModel sections
        for (section in table.additionalSections) {
            cancellationToken.throwIfCancelled()
            when (section) {
                is ExportSectionV2.IdentitySection -> {
                    writeParagraph(writer = writer, text = section.title, styleId = "KpiLine", isRtl = isRtl, bold = true)
                    for (field in section.fields) {
                        writeParagraph(
                            writer = writer,
                            text = "${field.label}: ${ExportWriterSupportV2.formatCellDisplay(field.cell)}",
                            styleId = "MetaLine",
                            isRtl = isRtl,
                        )
                    }
                }
                is ExportSectionV2.NoticeSection -> {
                    writeParagraph(
                        writer = writer,
                        text = "[${section.code}] ${section.message}",
                        styleId = "NoticeBanner",
                        isRtl = isRtl,
                        bold = true,
                        colorHex = "B91C1C",
                    )
                }
                is ExportSectionV2.TableSection -> {
                    writeParagraph(writer = writer, text = section.title, styleId = "KpiLine", isRtl = isRtl, bold = true)
                    writeDataTable(
                        writer = writer,
                        columns = section.columns,
                        rows = section.rows,
                        summaryRows = section.summaryRows,
                        isRtl = isRtl,
                        cancellationToken = cancellationToken,
                    )
                }
            }
        }

        // Blank decorative signature lines ONLY per O21 (no asserted official approval or embedded signature bytes)
        if (table.signatureLabels.isNotEmpty()) {
            writeParagraph(writer = writer, text = "", styleId = "Normal", isRtl = isRtl)
            writer.write("<w:tbl>")
            writer.write("<w:tblPr>")
            if (isRtl) writer.write("<w:bidiVisual/>")
            writer.write("<w:tblW w:w=\"5000\" w:type=\"pct\"/>")
            writer.write(
                "<w:tblBorders>" +
                    "<w:top w:val=\"none\" w:sz=\"0\" w:space=\"0\" w:color=\"auto\"/>" +
                    "<w:left w:val=\"none\" w:sz=\"0\" w:space=\"0\" w:color=\"auto\"/>" +
                    "<w:bottom w:val=\"none\" w:sz=\"0\" w:space=\"0\" w:color=\"auto\"/>" +
                    "<w:right w:val=\"none\" w:sz=\"0\" w:space=\"0\" w:color=\"auto\"/>" +
                    "<w:insideH w:val=\"none\" w:sz=\"0\" w:space=\"0\" w:color=\"auto\"/>" +
                    "<w:insideV w:val=\"none\" w:sz=\"0\" w:space=\"0\" w:color=\"auto\"/>" +
                    "</w:tblBorders>",
            )
            writer.write("</w:tblPr>")

            // Row 1: Labels
            writer.write("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            for (label in table.signatureLabels) {
                writeTableCell(
                    writer = writer,
                    text = label,
                    isRtl = isRtl,
                    isHeader = false,
                    shadingHex = null,
                    textColorHex = "374151",
                    centerAlign = true,
                    bold = true,
                )
            }
            writer.write("</w:tr>")

            // Row 2: Blank decorative signature lines
            writer.write("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            repeat(table.signatureLabels.size) {
                writeTableCell(
                    writer = writer,
                    text = "____________________",
                    isRtl = isRtl,
                    isHeader = false,
                    shadingHex = null,
                    textColorHex = "9CA3AF",
                    centerAlign = true,
                    bold = false,
                )
            }
            writer.write("</w:tr>")
            writer.write("</w:tbl>")
        }

        // Section properties (A4 portrait + RTL)
        writer.write("<w:sectPr>")
        writer.write("<w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
        writer.write("<w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/>")
        if (isRtl) writer.write("<w:bidi/>")
        writer.write("</w:sectPr>")

        writer.write("</w:body>")
        writer.write("</w:document>")
        writer.flush()
        zip.closeEntry()
        return exportedRowIds
    }

    private fun writeDataTable(
        writer: BufferedWriter,
        columns: List<ExportColumnV2>,
        rows: List<ExportRowV2>,
        summaryRows: List<ExportRowV2>,
        isRtl: Boolean,
        cancellationToken: ExportCancellationToken,
    ): List<String> {
        val exportedRowIds = ArrayList<String>(rows.size)
        writer.write("<w:tbl>")
        writer.write("<w:tblPr>")
        if (isRtl) writer.write("<w:bidiVisual/>")
        writer.write("<w:tblW w:w=\"5000\" w:type=\"pct\"/>")
        writer.write(
            "<w:tblBorders>" +
                "<w:top w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"D0D7DE\"/>" +
                "<w:left w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"D0D7DE\"/>" +
                "<w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"D0D7DE\"/>" +
                "<w:right w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"D0D7DE\"/>" +
                "<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"D0D7DE\"/>" +
                "<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"D0D7DE\"/>" +
                "</w:tblBorders>",
        )
        writer.write(
            "<w:tblCellMar>" +
                "<w:top w:w=\"80\" w:type=\"dxa\"/>" +
                "<w:left w:w=\"100\" w:type=\"dxa\"/>" +
                "<w:bottom w:w=\"80\" w:type=\"dxa\"/>" +
                "<w:right w:w=\"100\" w:type=\"dxa\"/>" +
                "</w:tblCellMar>",
        )
        writer.write("</w:tblPr>")

        // Repeating Header Row (<w:tblHeader/>)
        writer.write("<w:tr>")
        writer.write("<w:trPr><w:tblHeader/><w:cantSplit/></w:trPr>")
        for (col in columns) {
            writeTableCell(
                writer = writer,
                text = col.headerText(),
                isRtl = isRtl,
                isHeader = true,
                shadingHex = "1B5E20",
                textColorHex = "FFFFFF",
            )
        }
        writer.write("</w:tr>")

        // Data rows — ALL rows written with zero silent truncation
        rows.forEachIndexed { rowIdx, row ->
            cancellationToken.throwIfCancelled()
            val shading = if (rowIdx % 2 == 1) "F4F7F5" else null
            writer.write("<w:tr>")
            writer.write("<w:trPr><w:cantSplit/></w:trPr>")
            for (cell in row.resolveCells(columns)) {
                val text = ExportWriterSupportV2.formatCellDisplay(cell)
                val color = if (cell is ExportCellV2.MissingCell) "6B7280" else "1F2937"
                writeTableCell(
                    writer = writer,
                    text = text,
                    isRtl = isRtl,
                    isHeader = false,
                    shadingHex = shading,
                    textColorHex = color,
                )
            }
            writer.write("</w:tr>")
            exportedRowIds.add(row.id)
        }

        // Summary rows
        for (sumRow in summaryRows) {
            cancellationToken.throwIfCancelled()
            writer.write("<w:tr>")
            writer.write("<w:trPr><w:cantSplit/></w:trPr>")
            for (cell in sumRow.resolveCells(columns)) {
                val text = ExportWriterSupportV2.formatCellDisplay(cell)
                writeTableCell(
                    writer = writer,
                    text = text,
                    isRtl = isRtl,
                    isHeader = false,
                    shadingHex = "E8F5E9",
                    textColorHex = "1B5E20",
                    bold = true,
                )
            }
            writer.write("</w:tr>")
        }
        writer.write("</w:tbl>")
        return exportedRowIds
    }

    private fun writeParagraph(
        writer: BufferedWriter,
        text: String,
        styleId: String,
        isRtl: Boolean,
        bold: Boolean = false,
        colorHex: String? = null,
    ) {
        val escaped = ExportWriterSupportV2.escapeXml(text)
        writer.write("<w:p>")
        writer.write("<w:pPr>")
        writer.write("<w:pStyle w:val=\"$styleId\"/>")
        if (isRtl) writer.write("<w:bidi/>")
        writer.write("</w:pPr>")
        if (escaped.isNotEmpty()) {
            writer.write("<w:r>")
            writer.write("<w:rPr>")
            writer.write("<w:rFonts w:ascii=\"Cairo\" w:hAnsi=\"Cairo\" w:cs=\"Cairo\" w:eastAsia=\"Cairo\"/>")
            if (isRtl) writer.write("<w:rtl/>")
            if (bold) {
                writer.write("<w:b/><w:bCs/>")
            }
            if (colorHex != null) {
                writer.write("<w:color w:val=\"$colorHex\"/>")
            }
            writer.write("</w:rPr>")
            writer.write("<w:t xml:space=\"preserve\">$escaped</w:t>")
            writer.write("</w:r>")
        }
        writer.write("</w:p>")
    }

    private fun writeTableCell(
        writer: BufferedWriter,
        text: String,
        isRtl: Boolean,
        isHeader: Boolean,
        shadingHex: String?,
        textColorHex: String,
        centerAlign: Boolean = isHeader,
        bold: Boolean = isHeader,
    ) {
        val escaped = ExportWriterSupportV2.escapeXml(text)
        writer.write("<w:tc>")
        writer.write("<w:tcPr>")
        if (shadingHex != null) {
            writer.write("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$shadingHex\"/>")
        }
        writer.write("<w:vAlign w:val=\"center\"/>")
        writer.write("</w:tcPr>")
        writer.write("<w:p>")
        writer.write("<w:pPr>")
        if (isRtl) writer.write("<w:bidi/>")
        if (centerAlign) {
            writer.write("<w:jc w:val=\"center\"/>")
        } else if (isRtl) {
            writer.write("<w:jc w:val=\"right\"/>")
        }
        writer.write("<w:spacing w:before=\"20\" w:after=\"20\"/>")
        writer.write("</w:pPr>")
        writer.write("<w:r>")
        writer.write("<w:rPr>")
        writer.write("<w:rFonts w:ascii=\"Cairo\" w:hAnsi=\"Cairo\" w:cs=\"Cairo\" w:eastAsia=\"Cairo\"/>")
        if (isRtl) writer.write("<w:rtl/>")
        if (bold) {
            writer.write("<w:b/><w:bCs/>")
        }
        writer.write("<w:color w:val=\"$textColorHex\"/>")
        val sz = if (isHeader) "20" else "18"
        writer.write("<w:sz w:val=\"$sz\"/><w:szCs w:val=\"$sz\"/>")
        writer.write("</w:rPr>")
        writer.write("<w:t xml:space=\"preserve\">$escaped</w:t>")
        writer.write("</w:r>")
        writer.write("</w:p>")
        writer.write("</w:tc>")
    }

    private fun contentTypesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Default Extension="xml" ContentType="application/xml"/>
          <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
          <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
        </Types>
    """.trimIndent()

    private fun rootRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
        </Relationships>
    """.trimIndent()

    private fun documentRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
        </Relationships>
    """.trimIndent()

    private fun stylesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <w:styles xmlns:w="$W_NS">
          <w:docDefaults>
            <w:rPrDefault>
              <w:rPr>
                <w:rFonts w:ascii="Cairo" w:hAnsi="Cairo" w:cs="Cairo" w:eastAsia="Cairo"/>
                <w:rtl/>
                <w:sz w:val="20"/>
                <w:szCs w:val="20"/>
                <w:lang w:val="ar-PS" w:bidi="ar-PS"/>
              </w:rPr>
            </w:rPrDefault>
            <w:pPrDefault>
              <w:pPr>
                <w:bidi/>
                <w:spacing w:after="100" w:line="276" w:lineRule="auto"/>
              </w:pPr>
            </w:pPrDefault>
          </w:docDefaults>
          <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
            <w:name w:val="Normal"/>
            <w:pPr><w:bidi/></w:pPr>
            <w:rPr>
              <w:rFonts w:ascii="Cairo" w:hAnsi="Cairo" w:cs="Cairo" w:eastAsia="Cairo"/>
              <w:rtl/>
            </w:rPr>
          </w:style>
          <w:style w:type="paragraph" w:styleId="ReportTitle">
            <w:name w:val="ReportTitle"/>
            <w:basedOn w:val="Normal"/>
            <w:pPr><w:bidi/><w:spacing w:before="80" w:after="120"/></w:pPr>
            <w:rPr>
              <w:rFonts w:ascii="Cairo" w:hAnsi="Cairo" w:cs="Cairo" w:eastAsia="Cairo"/>
              <w:b/><w:bCs/>
              <w:sz w:val="32"/><w:szCs w:val="32"/>
            </w:rPr>
          </w:style>
          <w:style w:type="paragraph" w:styleId="MetaLine">
            <w:name w:val="MetaLine"/>
            <w:basedOn w:val="Normal"/>
            <w:pPr><w:bidi/><w:spacing w:after="60"/></w:pPr>
            <w:rPr>
              <w:rFonts w:ascii="Cairo" w:hAnsi="Cairo" w:cs="Cairo" w:eastAsia="Cairo"/>
              <w:color w:val="4B5563"/>
              <w:sz w:val="18"/><w:szCs w:val="18"/>
            </w:rPr>
          </w:style>
          <w:style w:type="paragraph" w:styleId="KpiLine">
            <w:name w:val="KpiLine"/>
            <w:basedOn w:val="Normal"/>
            <w:pPr><w:bidi/><w:spacing w:before="60" w:after="100"/></w:pPr>
            <w:rPr>
              <w:rFonts w:ascii="Cairo" w:hAnsi="Cairo" w:cs="Cairo" w:eastAsia="Cairo"/>
              <w:b/><w:bCs/>
              <w:sz w:val="20"/><w:szCs w:val="20"/>
            </w:rPr>
          </w:style>
          <w:style w:type="paragraph" w:styleId="NoticeBanner">
            <w:name w:val="NoticeBanner"/>
            <w:basedOn w:val="Normal"/>
            <w:pPr>
              <w:bidi/>
              <w:shd w:val="clear" w:color="auto" w:fill="FEF2F2"/>
              <w:spacing w:before="60" w:after="100"/>
            </w:pPr>
            <w:rPr>
              <w:rFonts w:ascii="Cairo" w:hAnsi="Cairo" w:cs="Cairo" w:eastAsia="Cairo"/>
              <w:b/><w:bCs/>
              <w:color w:val="B91C1C"/>
              <w:sz w:val="20"/><w:szCs w:val="20"/>
            </w:rPr>
          </w:style>
        </w:styles>
    """.trimIndent()
}
