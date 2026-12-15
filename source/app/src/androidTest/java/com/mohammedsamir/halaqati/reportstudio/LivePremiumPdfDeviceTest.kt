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

    @Test fun pagedPreviewAndExportReuseExactVerifiedPdf() = runBlocking {
        val draft = LiveReportDraft("synthetic","synthetic","2026-12-01","2026-12-31",
            ReportTypeV2.ATTENDANCE,123L,emptyList(),"fixture",UserRole.TEACHER,1L)
        val model = LivePremiumModelV2.build(draft,"اختبار","حلقة اختبار")
        val cache = LivePremiumImageV2.PreviewPdf()
        val style = com.mohammedsamir.halaqati.ui.screens.LivePremiumStyle()
        var renders = 0
        val prepared = cache.prepare(model,false,false,false,style) {
            renders++
            LivePremiumPdfDraftV2.stage(compose.activity,model,false,false,false,style)
        }
        val pages = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.mohammedsamir.halaqati.ui.screens.StagedPdfPages.open(compose.activity.cacheDir,prepared.staged)
        }
        try {
            val bitmap = pages.page(0)
            assertTrue(bitmap.width > 0 && bitmap.height > 0)
            bitmap.recycle()
        } finally { pages.close() }
        val reused = cache.obtain(model,false,false,false,style) { error("Unexpected second render") }
        assertSame(prepared.staged,reused)
        assertEquals(1,renders)
        assertTrue(prepared.matches(cache,model,false,false,false,style))
        assertFalse(prepared.matches(cache,model,false,false,true,style))
        assertFalse(prepared.matches(LivePremiumImageV2.PreviewPdf(),model,false,false,false,style))
    }

    @Test fun benchmarkPreparedPdfAgainstActualRepeatedPrint() = runBlocking {
        // Keep the previous empty-attendance control and add a scoped analytical workload.
        val control=LiveReportDraft("synthetic","synthetic","2026-12-01","2026-12-31",
            ReportTypeV2.ATTENDANCE,123L,emptyList(),"fixture",UserRole.TEACHER,1L)
        benchmarkDraft(control, false)
        val students=(1..20).map { n ->
            com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent("s$n","طالب اختبار $n","general_hifz","الرواد")
        }
        val dates=(1..10).map { "2026-12-"+it.toString().padStart(2,'0') }
        val scope=com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence(students,dates,dates.map { "session-$it" })
        val rows=students.flatMap { student -> dates.map { day ->
            LiveReportRow(student.id,student.name,day,"حاضر","a-${student.id}-$day","session-$day",
                "attendance",closedAttendance="present",recordedAttendance="present")
        } }
        benchmarkDraft(LiveReportDraft("synthetic","synthetic",control.from,control.to,
            ReportTypeV2.SUMMARY_ANALYTIC,123L,rows,"fixture",UserRole.TEACHER,1L,
            emeraldScope=scope,emeraldBranding=fixtureBranding()), true)
    }

    private suspend fun benchmarkDraft(draft:LiveReportDraft, analytical:Boolean) {
        val samples = mutableMapOf<String,MutableList<Double>>()
        val style=com.mohammedsamir.halaqati.ui.screens.LivePremiumStyle()
        val fresh=mutableListOf<Double>();val reused=mutableListOf<Double>()
        repeat(31) { i ->
            fun sample(key:String, value:Double) {
                if (i > 0) samples.getOrPut(key) { mutableListOf() }.add(value)
            }
            fun now() = android.os.SystemClock.elapsedRealtimeNanos()
            var mark = now()
            fun stage(key:String) {
                val end = now()
                sample(key, (end-mark)/1_000_000.0)
                mark = end
            }
            val generationStart = mark
            val model=LivePremiumModelV2.build(draft,"اختبار قياس","حلقة اختبار")
            stage("modelMs")
            val cache=LivePremiumImageV2.PreviewPdf()
            var start=android.os.SystemClock.elapsedRealtimeNanos()
            val prepared=cache.obtain(model,false,false,false,style) {
                mark = now()
                LivePremiumPdfDraftV2.stage(compose.activity,model,false,false,false,style,::stage)
            }
            val cold=(android.os.SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0
            start=android.os.SystemClock.elapsedRealtimeNanos()
            val same=cache.obtain(model,false,false,false,style) { error("Unexpected repeat print") }
            val warm=(android.os.SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0
            assertSame(prepared,same)
            mark = now()
            val pages = com.mohammedsamir.halaqati.ui.screens.StagedPdfPages.open(compose.activity.cacheDir,prepared)
            try {
                val bitmap = pages.page(0)
                stage("firstPageMs")
                bitmap.recycle()
            } finally { pages.close() }
            sample("modelToPreviewMs",(now()-generationStart)/1_000_000.0)
            if (analytical) {
                // Real MediaStore pending/write/readback/publish. Synthetic data only.
                // No server calls, so this isolates storage from authorization latency.
                var checks = 0
                val saveStart=now()
                val saved=com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticDownloadV2.publishWithUri(
                    compose.activity,draft,prepared.bytes,"pdf","application/pdf") { checks++ }
                try {
                    sample("storageOnlyMs",(now()-saveStart)/1_000_000.0)
                    assertEquals(2,checks)
                } finally {
                    assertEquals(1,compose.activity.contentResolver.delete(saved.uri,null,null))
                }
                val edited=style.copy(bold=true)
                val editStart=now()
                cache.obtain(model,false,false,false,edited) {
                    LivePremiumPdfDraftV2.stage(compose.activity,model,false,false,false,edited)
                }
                sample("stylePrintMs",(now()-editStart)/1_000_000.0)
            }
            sample("pdfBytes", prepared.bytes.size.toDouble())
            val runtime = Runtime.getRuntime()
            sample("usedHeapBytes", (runtime.totalMemory()-runtime.freeMemory()).toDouble())
            if(i>0) { fresh.add(cold);reused.add(warm) }
        }
        fun summary(values:List<Double>):String {
            val sorted=values.sorted()
            return "medianMs=${(sorted[14]+sorted[15])/2} p95Ms=${sorted[28]}"
        }
        val line="PDF_REUSE_BENCHMARK trials=30 fresh ${summary(fresh)} cached ${summary(reused)} family=${draft.type.wireName}"
        android.util.Log.i("HalaqatiReportPerf",line)
        println(line)
        for ((key, values) in samples) {
            assertEquals(30, values.size)
            val sorted = values.sorted()
            val metric = "PDF_STAGE trials=30 metric=$key median=${(sorted[14]+sorted[15])/2} p95=${sorted[28]} family=${draft.type.wireName}"
            android.util.Log.i("HalaqatiReportPerf",metric)
            println(metric)
        }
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
        val draft=LiveReportDraft("synthetic","synthetic","2026-11-01","2026-11-30",ReportTypeV2.SUMMARY_COMPACT,123L,attendance+rec,"fixture",UserRole.TEACHER,1L,emeraldScope=scope,emeraldBranding=fixtureBranding())
        val start=android.os.SystemClock.elapsedRealtime()
        val model=LivePremiumModelV2.build(draft,"التقرير الشامل","حلقة اختبار")
        val prepared=android.os.SystemClock.elapsedRealtime()
        val result=runBlocking{LivePremiumPdfDraftV2.stage(compose.activity,model,true,false,true)}
        val elapsed=android.os.SystemClock.elapsedRealtime()
        assertTrue("Expected compact pages, not raw logs: "+result.pageCount,result.pageCount in 5..8)
        File(compose.activity.cacheDir,"emerald-comprehensive.pdf").writeBytes(result.bytes)
        android.util.Log.i("HalaqatiReportPerf","emeraldRows=${attendance.size+rec.size} modelMs=${prepared-start} pdfMs=${elapsed-prepared} pages=${result.pageCount}")
    }

    private fun fixtureBranding():com.mohammedsamir.halaqati.data.report.EmeraldBranding {
        // Synthetic raster for rendering test only, not a production organization logo.
        val bitmap=android.graphics.Bitmap.createBitmap(64,64,android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.rgb(25,120,88))
        val bytes=java.io.ByteArrayOutputStream()
        try{check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,bytes))}finally{bitmap.recycle()}
        val uri="data:image/png;base64,"+android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP)
        return com.mohammedsamir.halaqati.data.report.EmeraldBranding("TEST-HALAQA",uri,"TEST-CENTER",uri)
    }

    @Test fun scopedEmeraldFamiliesProduceRealNativePdfs(){
        val students=(1..4).map{n->com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent("s$n","SCOPED00$n",if(n==4)"tathbit" else "general_hifz","الرواد")}
        val dates=(1..8).map{"2026-11-"+it.toString().padStart(2,'0')}
        val scope=com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence(students,dates,dates.map{"session-$it"},mapOf(dates.last() to "lesson"))
        val att=students.flatMap{s->dates.take(7).mapIndexed{i,d->LiveReportRow(s.id,s.name,d,if(i==2)"غائب"else"حاضر","a-${s.id}-$i","session-$d","attendance",recordedAttendance=if(i==2)"absent"else"present")}}
        val rec=students.take(3).flatMap{s->dates.take(2).mapIndexed{i,d->LiveReportRow(s.id,s.name,d,"تسميع","r-${s.id}-$i","session-$d","recitation",
            quranRange=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2(if(i==0)"new_hifz"else"sard",114,1,114,6,pages="1.25",mistakes="0"),teacherNote="NOTE-FIXTURE")}}
        val education=listOf(att.first().copy(sourceKind="record",behaviorState="excellent",teacherNote="EDU-FIXTURE"))
        val archive=com.mohammedsamir.halaqati.data.report.EmeraldPlanArchive("s1","2026-11-01","hifz","PLAN-FIXTURE","20","15","30","10")
        val badge=com.mohammedsamir.halaqati.data.report.EmeraldBadge("s1","test","BADGE-FIXTURE","2026-11-01")
        val folder=File(compose.activity.cacheDir,"emerald-scoped-catalog").apply{mkdirs()}
        val types=listOf(ReportTypeV2.RECITATION_MATRIX,ReportTypeV2.ATTENDANCE,ReportTypeV2.INDIVIDUAL,ReportTypeV2.PLANS,ReportTypeV2.BEHAVIOR_GROUP,ReportTypeV2.AWARDS)
        for(type in types){
            val individual=type==ReportTypeV2.INDIVIDUAL
            val rows=when(type){
                ReportTypeV2.RECITATION_MATRIX->att+rec
                ReportTypeV2.ATTENDANCE->att
                ReportTypeV2.INDIVIDUAL->(att+rec).filter{it.studentId=="s1"}
                ReportTypeV2.BEHAVIOR_GROUP->education
                else->emptyList()
            }
            val draft=LiveReportDraft("synthetic","synthetic","2026-11-01","2026-11-30",type,123L,rows,"fixture",UserRole.TEACHER,1L,
                studentId=if(individual)"s1"else null,emeraldScope=if(individual)scope.copy(students=students.take(1))else scope,
                emeraldPlans=if(type==ReportTypeV2.PLANS)listOf(archive)else null,
                emeraldBadges=if(type==ReportTypeV2.AWARDS)listOf(badge)else null,emeraldBranding=fixtureBranding())
            val model=LivePremiumModelV2.build(draft,"اختبار "+type.wireName,"حلقة اختبار")
            val result=runBlocking{LivePremiumPdfDraftV2.stage(compose.activity,model,true,false,!individual)}
            assertTrue(result.pageCount in 2..30)
            File(folder,type.wireName+".pdf").writeBytes(result.bytes)
        }
        assertEquals(6,folder.listFiles()?.size)
    }
}
