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
}
