package com.mohammedsamir.halaqati.ui.screens

import org.junit.Assert.*
import org.junit.Test

class LivePremiumStyleTest {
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
