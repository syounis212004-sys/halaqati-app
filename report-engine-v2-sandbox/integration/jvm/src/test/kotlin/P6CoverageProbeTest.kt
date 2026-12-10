package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.documents.reports.v2.export.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Actual pinned P6 writers: characterize current limits, never approve full export. */
class P6CoverageProbeTest {
    private val column = ExportColumnV2("value","بيان")
    private fun row(id:String,value:String)=ExportRowV2.keyed(id,mapOf("value" to ExportCellV2.TextCell(value)))
    private fun fixture()=ExportTableV2(
        id="main", title="Synthetic coverage probe",columns=listOf(column),
        rows=listOf(row("primary-1","PRIMARY_SENTINEL_729")),
        provenance=ExportProvenanceV2(
            reportType="monthly",scopeAlias="synthetic",periodFrom="2026-11-01",periodTo="2026-11-30",
            contentHash="a".repeat(64),watermarkText="SYNTHETIC_DRAFT"),
        additionalSections=listOf(
            ExportSectionV2.TableSection("detail","Detail",listOf(column),listOf(row("detail-1","SECONDARY_SENTINEL_843"))),
            ExportSectionV2.NoticeSection("notice","warning","PROBE_NOTICE","NOTICE_SENTINEL_291")
        ),
        kpis=listOf(ExportKpiV2("kpi","KPI_SENTINEL_123",ExportCellV2.NumericCell.of(19))),
        signatureLabels=emptyList()
    )
    private fun zipText(bytes:ByteArray):String {
        val result=StringBuilder()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while(true){
                val entry=zip.nextEntry?:break
                if(entry.name.endsWith(".xml"))result.append(zip.readBytes().toString(Charsets.UTF_8)).append('\n')
                zip.closeEntry()
            }
        }
        return result.toString()
    }
    @Test fun actualSecondaryTableCoverageDiffersByFormat(){
        val t=fixture()
        val csv=CsvWriterV2.export(t)
        val xlsx=XlsxStreamingWriterV2.export(t)
        val docx=DocxStreamingWriterV2.export(t)
        val rawCsv=csv.bytes.toString(Charsets.UTF_8)
        val rawXlsx=zipText(xlsx.bytes)
        val rawDocx=zipText(docx.bytes)
        for(raw in listOf(rawCsv,rawXlsx,rawDocx)) assertTrue(raw.contains("PRIMARY_SENTINEL_729"))
        // Both still report primary-table coverage; XLSX now includes secondary table bytes.
        assertTrue(csv.manifest.includesAllRows)
        assertTrue(xlsx.manifest.includesAllRows)
        assertFalse(rawCsv.contains("SECONDARY_SENTINEL_843"))
        assertTrue(rawXlsx.contains("SECONDARY_SENTINEL_843"))
        assertTrue(rawXlsx.contains("KPI_SENTINEL_123"))
        assertTrue(rawXlsx.contains("NOTICE_SENTINEL_291"))
        assertTrue(rawDocx.contains("SECONDARY_SENTINEL_843"))
        assertTrue(rawDocx.contains("NOTICE_SENTINEL_291"))
        assertTrue(rawDocx.contains("KPI_SENTINEL_123"))
        println("P6 actual readback: CSV is primary-table only; updated XLSX and DOCX include secondary table and KPI/notice sentinels.")
    }
}
