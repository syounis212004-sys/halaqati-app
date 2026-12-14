package com.mohammedsamir.halaqati.reportstudio

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.screens.LivePremiumImageV2
import com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Real Android print path, using synthetic evidence only. Never contacts production. */
class LivePremiumPdfDeviceTest {
    @get:Rule val compose=createAndroidComposeRule<ReportStudioDebugActivity>()

    @Test fun measuredHostProducesActualA4Pdf(){
        val rows = (1..45).map { n ->
            LiveReportRow(
                studentId = "s$n", studentName = "طالب اختبار $n", sessionDate = "2026-12-01",
                detail = "ROW" + n.toString().padStart(4, '0'), recordId = "r$n", sessionId = "session"
            )
        }
        val draft = LiveReportDraft(
            accountId = "synthetic", halaqaId = "synthetic", from = "2026-12-01", to = "2026-12-12",
            type = ReportTypeV2.ATTENDANCE, readAtMillis = 123L, rows = rows, binding = "fixture",
            role = UserRole.TEACHER, mutationEpoch = 1L
        )
        val start = android.os.SystemClock.elapsedRealtime()
        val json=LivePremiumModelV2.build(draft,"اختبار PDF على Android","حلقة اختبار")
        val prepared = android.os.SystemClock.elapsedRealtime()
        val result=runBlocking{LivePremiumPdfDraftV2.stage(compose.activity,json,true,false,false)}
        android.util.Log.i("HalaqatiReportPerf", "rows=${rows.size} modelMs=${prepared-start} pdfMs=${android.os.SystemClock.elapsedRealtime()-prepared} pages=${result.pageCount}")
        assertTrue(result.pageCount>1)
        assertTrue(result.bytes.size>100)
        assertEquals("%PDF-",result.bytes.copyOfRange(0,5).toString(Charsets.US_ASCII))
        File(compose.activity.cacheDir,"premium-v2-device.pdf").writeBytes(result.bytes)
        val png = LivePremiumImageV2.render(compose.activity, result, 0)
        assertArrayEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10), png.copyOfRange(0, 8))
        File(compose.activity.cacheDir, "premium-v2-first-page.png").writeBytes(png)
        assertThrows(LivePremiumImageV2.PageOutOfRange::class.java) {
            LivePremiumImageV2.render(compose.activity, result, result.pageCount)
        }
        println("PREMIUM_ANDROID_PDF_PAGES="+result.pageCount)
    }

    @Test fun everyExportableFamilyPrintsThroughAndroid() {
        val folder = File(compose.activity.cacheDir, "premium-catalog").apply { mkdirs() }
        for (type in ReportTypeV2.entries) {
            val source = when (type) {
                ReportTypeV2.BEHAVIOR_INDIVIDUAL -> "behavior"
                ReportTypeV2.INDIVIDUAL, ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.SUMMARY_ANALYTIC,
                ReportTypeV2.STUDENT_TREND, ReportTypeV2.WEEKLY, ReportTypeV2.MONTHLY -> "attendance"
                else -> type.wireName
            }
            val draft = LiveReportDraft(
                accountId = "synthetic", halaqaId = "synthetic", from = "2026-12-01", to = "2026-12-12",
                type = type, readAtMillis = 123L, binding = "fixture", mutationEpoch = 1L,
                role = if (type == ReportTypeV2.GUARDIAN) UserRole.GUARDIAN else UserRole.TEACHER,
                studentId = if (type in com.mohammedsamir.halaqati.data.report.studentEvidenceFamilies) "s1" else null,
                rows = listOf(LiveReportRow("s1", "طالب اختبار", "2026-12-01", "CHECK1234", sourceKind = source)),
            )
            val title = com.mohammedsamir.halaqati.ui.screens.reportStudioCatalog.getValue(type)
            val model = LivePremiumModelV2.build(draft, title, "حلقة اختبار")
            val result = runBlocking {
                LivePremiumPdfDraftV2.stage(compose.activity, model, false, type.ordinal % 3 == 0,
                    type.ordinal % 2 == 0, com.mohammedsamir.halaqati.ui.screens.LivePremiumStyle(
                        fontSize = "12", bold = true, margins = "wide", table = "grid"))
            }
            assertTrue(type.name, result.pageCount > 0)
            File(folder, type.wireName + ".pdf").writeBytes(result.bytes)
        }
        assertEquals(19, folder.listFiles()?.size)
    }

    @Test fun monthlyCustomizedColumnsAndQuranEndpointsPrintThroughAndroid(){
        val rows=listOf(
            LiveReportRow("s1","MONTHLY001","2026-12-02","حفظ",sourceKind="recitation",
                quranRange=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2("new_hifz",114,1,114,6)),
            LiveReportRow("s1","MONTHLY001","2026-12-03","حفظ",sourceKind="recitation",
                quranRange=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2("new_hifz",113,1,113,5)),
            LiveReportRow("s1","MONTHLY001","2026-12-04","سرد",sourceKind="recitation",
                quranRange=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2("sard",112,1,112,4))
        )
        val draft=LiveReportDraft("synthetic","synthetic","2026-12-01","2026-12-31",ReportTypeV2.MONTHLY,123L,rows,"fixture",UserRole.TEACHER,1L)
        val columns=listOf("SARD_START","SARD_END","HIFZ_START","HIFZ_END").map{com.mohammedsamir.halaqati.data.report.MonthlyColumnV2.valueOf(it)}
        val config=com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2(columns)
        val model=LivePremiumModelV2.build(draft,"التقرير الشهري","حلقة اختبار",config)
        assertTrue(model.contains("سورة الناس، آية 1"))
        assertTrue(model.contains("سورة الفلق، آية 5"))
        assertTrue(model.contains("سورة الإخلاص، آية 4"))
        val plan=com.mohammedsamir.halaqati.documents.reports.v2.export.DocumentModelP6BridgeV2.adaptLiveDiagnostic(model)
        assertEquals(listOf("name","month","sard_start","sard_end","hifz_start","hifz_end"),plan.table.columns.map{it.id})
        val pdf=runBlocking{LivePremiumPdfDraftV2.stage(compose.activity,model,true,false,true)}
        assertTrue(pdf.pageCount>0)
        File(compose.activity.cacheDir,"monthly-customized.pdf").writeBytes(pdf.bytes)
        val exporter=com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticOfficeExportV2
        for(format in listOf(com.mohammedsamir.halaqati.documents.reports.v2.export.ExportFormatV2.XLSX,
            com.mohammedsamir.halaqati.documents.reports.v2.export.ExportFormatV2.DOCX)){
            val file=exporter.render(model,format)
            assertTrue(file.manifest.includesAllRows&&file.manifest.draftWatermarked)
            File(compose.activity.cacheDir,"monthly-customized."+format.extension).writeBytes(file.bytes)
        }
    }
    @Test fun reportWith200RecordsMeasuresActualPdfExtraction() {
        val rows=(1..200).map { n ->
            LiveReportRow("s$n","طالب اختبار $n","2026-12-01","PERF"+n.toString().padStart(4,'0'),"r$n","session")
        }
        val draft=LiveReportDraft("synthetic","synthetic","2026-12-01","2026-12-31",ReportTypeV2.RECITATION_LOG,123L,rows,"fixture",UserRole.TEACHER,1L)
        val start=android.os.SystemClock.elapsedRealtime()
        val model=LivePremiumModelV2.build(draft,"اختبار سرعة الاستخراج","حلقة اختبار")
        val prepared=android.os.SystemClock.elapsedRealtime()
        val result=runBlocking{LivePremiumPdfDraftV2.stage(compose.activity,model,true,false,true)}
        val elapsed=android.os.SystemClock.elapsedRealtime()
        assertTrue(result.pageCount>1)
        assertEquals("%PDF-",result.bytes.copyOfRange(0,5).toString(Charsets.US_ASCII))
        val timing="rows=200 modelMs=${prepared-start} pdfMs=${elapsed-prepared} pages=${result.pageCount}"
        android.util.Log.i("HalaqatiReportPerf",timing)
        println("PREMIUM_ANDROID_PERFORMANCE "+timing)
    }

    @Test fun emeraldComprehensivePrintsCompactRealNativeModel() {
        val students=(1..44).map{n->com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent("s$n","STUDENT"+n.toString().padStart(3,'0'),
            if(n>41)"tathbit" else "general_hifz",listOf("الرواد","السنابل","البراعم")[n%3])}
        val dates=(1..27).map{"2026-11-"+it.toString().padStart(2,'0')}
        val scope=com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence(students,dates,dates.map{"session-$it"})
        val attendance=students.flatMap{s->dates.take(25).mapIndexed{i,d->LiveReportRow(s.id,s.name,d,"حاضر","a-${s.id}-$i","session-$d","attendance",recordedAttendance="present")}}
        val rec=students.take(42).flatMap{s->dates.take(14).mapIndexed{i,d->
            LiveReportRow(s.id,s.name,d,"RAWREC"+i,"r-${s.id}-$i","session-$d","recitation",
                quranRange=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2(if(s.track=="tathbit")"tathbit" else if(i%2==0)"new_hifz" else "sard",114,1,114,6,pages="1.25",mistakes="0"))}}
        val draft=LiveReportDraft("synthetic","synthetic","2026-11-01","2026-11-30",ReportTypeV2.SUMMARY_COMPACT,123L,attendance+rec,"fixture",UserRole.TEACHER,1L,emeraldScope=scope)
        val start=android.os.SystemClock.elapsedRealtime()
        val model=LivePremiumModelV2.build(draft,"التقرير الشامل","حلقة اختبار")
        val prepared=android.os.SystemClock.elapsedRealtime()
        val result=runBlocking{LivePremiumPdfDraftV2.stage(compose.activity,model,true,false,true)}
        val elapsed=android.os.SystemClock.elapsedRealtime()
        assertTrue("Expected compact pages, not raw logs: "+result.pageCount,result.pageCount in 5..8)
        File(compose.activity.cacheDir,"emerald-comprehensive.pdf").writeBytes(result.bytes)
        android.util.Log.i("HalaqatiReportPerf","emeraldRows=${attendance.size+rec.size} modelMs=${prepared-start} pdfMs=${elapsed-prepared} pages=${result.pageCount}")
    }
}
