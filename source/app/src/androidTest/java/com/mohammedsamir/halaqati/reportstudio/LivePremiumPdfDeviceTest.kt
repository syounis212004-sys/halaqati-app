package com.mohammedsamir.halaqati.reportstudio

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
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
        val rows=(1..45).map{n->LiveReportRow("s"+n,"طالب اختبار "+n,"2026-12-01","حضور مسجل "+n,"r"+n,"session")}
        val draft=LiveReportDraft("synthetic","synthetic","2026-12-01","2026-12-12",ReportTypeV2.ATTENDANCE,123L,rows,"fixture",UserRole.TEACHER,1L)
        val json=LivePremiumModelV2.build(draft,"اختبار PDF على Android","حلقة اختبار")
        val result=runBlocking{LivePremiumPdfDraftV2.stage(compose.activity,json,true,false,false)}
        assertTrue(result.pageCount>1)
        assertTrue(result.bytes.size>100)
        assertEquals("%PDF-",result.bytes.copyOfRange(0,5).toString(Charsets.US_ASCII))
        File(compose.activity.cacheDir,"premium-v2-device.pdf").writeBytes(result.bytes)
        println("PREMIUM_ANDROID_PDF_PAGES="+result.pageCount)
    }
}
