package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.documents.reports.v2.export.ExportFormatV2
import com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticOfficeExportV2
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2 as Source
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class ReportArabicV2Test {
    private val first = Source.Session("s1","2026-01-01","tasmee",true)
    private val last = first.copy(id="s2",date="2026-01-03")
    private val recitation = Source.Recitation("r",first,"child","علي","new_hifz",
        mapOf("startSurah" to "2","startAyah" to "255","endSurah" to "3","endAyah" to "2",
            "pages" to "1.500","points" to "20.00","quality" to "92.000"),"very_good","V7")
    private val evidence = Source.Evidence(listOf(Source.Attendance("a",last,"child","علي","late")),
        listOf(recitation),listOf(first,last),"proof",
        listOf(Source.Behavior("b",last,"child","علي","needs_attention","3.00")))

    @Test fun structuredRecordsAreTranslatedAcrossSessionFamilies() {
        for (type in atomicSessionFamilies) {
            val detail = evidence.project(type).joinToString { it.detail }
            assertFalse(type.name,Regex("[a-zA-Z_]").containsMatchIn(detail))
        }
        val rows = evidence.project(ReportTypeV2.GUARDIAN)
        assertTrue(rows.any { "يحتاج متابعة" in it.detail })
        assertEquals("new_hifz", rows.single { it.quranRange != null }.quranRange!!.activity)
        assertEquals("1.500",recitation.fields["pages"])
    }

    @Test fun guardianPreviewAndOfficeShowChronologicalLocalizedRecords() {
        val rows = evidence.project(ReportTypeV2.GUARDIAN,true)
        val draft = LiveReportDraft("owner","circle",first.date,last.date,ReportTypeV2.GUARDIAN,
            100L,rows,"binding",UserRole.GUARDIAN,1L,studentId="child")
        val model = LivePremiumModelV2.build(draft,"متابعة","حلقة")
        fun checkText(value:String) {
            for (label in listOf("حفظ جديد","البقرة 255","آل عمران 2","جيد جدًا","92%","1.5","متأخر"))
                assertTrue(label,value.contains(label))
            for (raw in listOf("new_hifz","very_good","needs_attention","يحتاج متابعة","1.500","92.000"))
                assertFalse(raw,value.contains(raw))
        }
        checkText(model)
        assertTrue(model.indexOf("البقرة 255") < model.indexOf("متأخر"))
        for (format in listOf(ExportFormatV2.XLSX,ExportFormatV2.DOCX)) {
            val artifact = LiveDiagnosticOfficeExportV2.render(model,format)
            val xml = ZipInputStream(artifact.bytes.inputStream()).use { zip ->
                buildString {
                    while (zip.nextEntry != null) append(zip.readBytes().decodeToString())
                }
            }
            checkText(xml)
        }
    }

    @Test fun unknownEnumsNeverUseWireNamesAsLabels() {
        val code="future_code"
        val labels=listOf(ReportArabicV2.activity(code),ReportArabicV2.evaluation(code),
            ReportArabicV2.behavior(code,null),ReportArabicV2.version(code),
            ReportArabicV2.track(code),ReportArabicV2.planStatus(code))
        assertTrue(labels.all { it.isNotBlank() && code !in it })
        assertEquals("تلاوة، إصدار 2", ReportArabicV2.version("TILAWAH_V2"))
    }
}
