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
}
