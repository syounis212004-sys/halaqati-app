package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import org.junit.Assert.*
import org.junit.Test

class LivePremiumStyleTest {
    @Test fun signedNativePreviewStaysInsideValidatedReportScope() {
        fun permitted(
            family: ReportTypeV2 = ReportTypeV2.MONTHLY, role: UserRole = UserRole.TEACHER,
            api: Int = 35, paged: Boolean = true, compact: Boolean = false,
            landscape: Boolean = true, economic: Boolean = false,
            style: LivePremiumStyle = LivePremiumStyle(), signed: Boolean = true,
            scoped: Boolean = true, trial: Boolean = false,
        ): Boolean {
            val scope = if (scoped) EmeraldScopeEvidence(emptyList(), emptyList(), emptyList()) else null
            val draft = LiveReportDraft("test-account", "test-circle", "2026-12-01", "2026-12-31",
                family, 1L, emptyList(), "fixture", role, 1L, emeraldScope = scope)
            return LivePremiumImageV2.canUseNative(draft, paged, compact, economic, landscape, style, api, trial, signed)
        }
        assertTrue(permitted())
        assertTrue(permitted(api = 36, family = ReportTypeV2.WEEKLY))
        assertTrue(permitted(family = ReportTypeV2.SUMMARY_ANALYTIC))
        assertTrue(permitted(family = ReportTypeV2.SUMMARY_COMPACT))
        assertFalse(permitted(signed = false))
        assertFalse(permitted(api = 34))
        assertFalse(permitted(api = 37))
        assertFalse(permitted(role = UserRole.GUARDIAN))
        assertFalse(permitted(family = ReportTypeV2.GUARDIAN, trial = true))
        assertFalse(permitted(family = ReportTypeV2.ATTENDANCE))
        assertFalse(permitted(scoped = false))
        assertFalse(permitted(paged = false))
        assertFalse(permitted(compact = true))
        assertFalse(permitted(economic = true))
        assertFalse(permitted(landscape = false))
        assertFalse(permitted(style = LivePremiumStyle(includeDetails = true)))
        assertFalse(permitted(style = LivePremiumStyle(bold = true)))
    }

    @Test fun restoreAndPassThroughOnlySupportedPrintOptions() {
        val style = LivePremiumStyle(paper = "Letter", showHeader = false, showFooter = false, bold = true)
        assertEquals(style, LivePremiumStyle.decode(style.encode()))
        assertEquals(LivePremiumStyle(), LivePremiumStyle.decode(style.encode().replace("Letter", "script")))
        val script = LivePremiumRequest.script("{}", false, false, style = style)
        assertTrue(script.contains("\"paper\":\"Letter\""))
        assertTrue(script.contains("showHeader:false,showFooter:false"))
    }

    @Test fun pdfReuseIsBoundedAndRequiresTheSameRenderInputs() = kotlinx.coroutines.runBlocking {
        val cache = LivePremiumImageV2.PreviewPdf(maxBytes = 8)
        var prints = 0
        suspend fun stage(model:String, style:LivePremiumStyle, size:Int = 8) =
            cache.obtain(model, false, false, true, style) {
                prints++
                LivePremiumPdfDraftV2.Staged(ByteArray(size), 1)
            }
        val style = LivePremiumStyle()
        assertSame(stage("a",style),stage("a",style))
        assertEquals(1,prints)
        stage("a",style.copy(cover=false))
        stage("b",style.copy(cover=false))
        assertEquals(3,prints)
        stage("large",style,9)
        stage("large",style,9)
        assertEquals(5,prints)
    }
    @Test fun differentPdfEnginesNeverShareTheSameCacheEntry() = kotlinx.coroutines.runBlocking {
        val cache = LivePremiumImageV2.PreviewPdf(maxBytes = 64)
        val style = LivePremiumStyle()
        var nativeRenders = 0
        val web = cache.prepare("model", false, false, true, style) {
            LivePremiumPdfDraftV2.Staged(byteArrayOf(1), 1)
        }
        val native = cache.prepare("model", false, false, true, style, native = true) {
            nativeRenders++
            LivePremiumPdfDraftV2.Staged(byteArrayOf(2), 1)
        }
        assertNotSame(web, native)
        assertTrue(web.matches(cache, "model", false, false, true, style))
        assertFalse(web.matches(cache, "model", false, false, true, style, native = true))
        assertFalse(native.matches(cache, "model", false, false, true, style))
        assertTrue(native.matches(cache, "model", false, false, true, style, native = true))
        assertSame(native, cache.prepare("model", false, false, true, style, native = true) {
            error("Native PDF was regenerated")
        })
        assertEquals(1, nativeRenders)
        val changedStyle = style.copy(cover = false)
        val changed = cache.prepare("model", false, false, true, changedStyle, native = true) {
            LivePremiumPdfDraftV2.Staged(byteArrayOf(3), 1)
        }
        assertNotSame(native, changed)
    }
}
