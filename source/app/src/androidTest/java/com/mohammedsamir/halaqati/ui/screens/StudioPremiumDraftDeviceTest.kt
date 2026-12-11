package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.mohammedsamir.halaqati.documents.reports.v2.preview.StudioPremiumDraftHtml
import com.mohammedsamir.halaqati.documents.reports.v2.preview.StudioPremiumRow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Uses production renderer and assets; no debug fixture layout or real account is needed. */
class StudioPremiumDraftDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun premiumDraftPreviewIsPackagedAndDisplayed() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        listOf("tokens.css", "components.css", "live-preview.css").forEach { file ->
            assertTrue(assets.open("documents/premium-v2/$file").use { it.read() } >= 0)
        }
        assertTrue(assets.open("documents/cairo.ttf").use { it.read() } >= 0)
        val html = StudioPremiumDraftHtml.build("الحضور", "حلقة اختبار", "2026-12-01", "2026-12-02",
            listOf(StudioPremiumRow("طالب تجريبي", "2026-12-01", "حاضر")))
        compose.setContent {
            StudioPremiumDraftPreview(html, Modifier.fillMaxWidth().height(300.dp).testTag("premiumLiveDraft"))
        }
        compose.onNodeWithTag("premiumLiveDraft").assertIsDisplayed()
    }
}
