package com.mohammedsamir.halaqati.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.MushafEngine.MarkType
import com.mohammedsamir.halaqati.ui.screens.MushafPalette
import com.mohammedsamir.halaqati.ui.screens.Tool
import org.junit.Assert.assertEquals
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import com.mohammedsamir.halaqati.quran.dk.DkPack
import com.mohammedsamir.halaqati.ui.screens.MushafScreenContent
import org.junit.Assume.assumeTrue
import java.io.File

import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the DigitalKhatm page inside the app frame to PNG (needs the generated pack) and checks the printed margins. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h900dp-xxhdpi")
class DkPagePreviewTest {
    private val composeRule = createComposeRule()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val app = ApplicationProvider.getApplicationContext<android.app.Application>()
                shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
                base.evaluate()
            }
        }
    }).around(composeRule)
    private val rule get() = composeRule


    private fun render(name: String, page: Int, dark: Boolean = false, readOnly: Boolean = false) {
        assumeTrue(File("src/main/assets/dk/ids.bin").exists())
        val session = MushafEngine.Session(page)
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val ids = DkPack.idsOf(ctx, page).filter { !it.endsWith(":end") }.distinct()
        if (!readOnly) { session.markWord(ids[3], MushafEngine.MarkType.Mistake, pageNo = page); session.markWord(ids[9], MushafEngine.MarkType.Prompt, pageNo = page) }
        rule.setContent {
            com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme(com.mohammedsamir.halaqati.data.UiPreferences.defaults().copy(themeMode = if (dark) com.mohammedsamir.halaqati.data.ThemeMode.DARK else com.mohammedsamir.halaqati.data.ThemeMode.LIGHT, motion = com.mohammedsamir.halaqati.data.MotionLevel.REDUCED)) {
                androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background) {
                    MushafScreenContent(session, page, { 1 to 1 }, { com.mohammedsamir.halaqati.ui.screens.MushafScore(94.0, "ممتاز", 3.3) }, { _, _, _ -> true }, { _, _ -> }, {}, rangeEndPage = page + 2, readOnly = readOnly)
                }
            }
        }
        var found = false
        repeat(200) {
            rule.waitForIdle(); Thread.sleep(50)
            if (rule.onAllNodesWithContentDescription("صفحة ${com.mohammedsamir.halaqati.ui.screens.digits(page)}").fetchSemanticsNodes().isNotEmpty()) { found = true; return@repeat }
        }
        assertTrue("$name: DigitalKhatm page never appeared", found)
        Thread.sleep(1500); rule.waitForIdle()
        val pageNode = rule.onNodeWithContentDescription("صفحة ${com.mohammedsamir.halaqati.ui.screens.digits(page)}").fetchSemanticsNode()
        val rootNode = rule.onRoot().fetchSemanticsNode()
        val rootDensity = rootNode.layoutInfo.density.density
        val leftMarginDp = (pageNode.boundsInRoot.left - rootNode.boundsInRoot.left) / rootDensity
        val rightMarginDp = (rootNode.boundsInRoot.right - pageNode.boundsInRoot.right) / rootDensity
        assertTrue("left margin ${leftMarginDp}dp (left=${pageNode.boundsInRoot.left}px, right=${pageNode.boundsInRoot.right}px, rootRight=${rootNode.boundsInRoot.right}px)", leftMarginDp >= 4f)
        assertTrue("right margin ${rightMarginDp}dp (left=${pageNode.boundsInRoot.left}px, right=${pageNode.boundsInRoot.right}px, rootRight=${rootNode.boundsInRoot.right}px)", rightMarginDp >= 4f)
        val view = rule.onRoot().fetchSemanticsNode().root as android.view.View
        val bmp = android.graphics.Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/preview").mkdirs(); File("build/preview/$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun page300() = render("dk_ui_p300", 300)
    @Test fun page511SuraStart() = render("dk_ui_p511", 511)
    @Test fun page511Dark() = render("dk_ui_p511_dark", 511, dark = true)
    @Test fun page511Reader() = render("dk_ui_p511_reader", 511, readOnly = true)
    @Test fun page1Fatiha() = render("dk_ui_p1", 1)
    @Test fun headerPage332() = render("dk_ui_p332", 332, readOnly = true)
    @Test fun headerPage440() = render("dk_ui_p440", 440, readOnly = true)
    @Test fun headerPage187() = render("dk_ui_p187", 187, readOnly = true)

    @Test fun pinchZoomShowsTheResetButtonAndFreezesPageSwipeUntilReset() {
        assumeTrue(File("src/main/assets/dk/ids.bin").exists())
        rule.setContent {
            MaterialTheme(lightColorScheme()) { MushafScreenContent(MushafEngine.Session(300), null, { 0 to 0 }, { null }, { _, _, _ -> false }, { _, _ -> }, {}, readOnly = true) }
        }
        repeat(200) { rule.waitForIdle(); Thread.sleep(50); if (rule.onAllNodesWithContentDescription("صفحة ٣٠٠").fetchSemanticsNodes().isNotEmpty()) return@repeat }
        rule.waitForIdle(); Thread.sleep(800); rule.waitForIdle()
        rule.onRoot().performTouchInput { pinch(androidx.compose.ui.geometry.Offset(centerX - 40f, centerY), androidx.compose.ui.geometry.Offset(centerX - 160f, centerY), androidx.compose.ui.geometry.Offset(centerX + 40f, centerY), androidx.compose.ui.geometry.Offset(centerX + 160f, centerY)) }
        rule.waitForIdle()
        if (rule.onAllNodesWithText("إعادة الحجم").fetchSemanticsNodes().isEmpty()) throw AssertionError(rule.onRoot().printToString(Int.MAX_VALUE).lines().filter { "Text =" in it || "ContentDescription" in it }.joinToString("|").take(3000))
        rule.onNodeWithText("إعادة الحجم").assertExists()
        rule.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.2f, centerY), androidx.compose.ui.geometry.Offset(width * 0.8f, centerY)) }
        rule.waitForIdle()
        rule.onNodeWithText("٣٠٠ / ٦٠٤").assertExists()      // zoomed: a drag pans, it does not turn the page
        rule.onNodeWithText("إعادة الحجم").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("إعادة الحجم").assertDoesNotExist()
    }

    private fun jump(name: String, tabLabel: String?, dark: Boolean = false) {
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
                com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme(com.mohammedsamir.halaqati.data.UiPreferences.defaults().copy(themeMode = if (dark) com.mohammedsamir.halaqati.data.ThemeMode.DARK else com.mohammedsamir.halaqati.data.ThemeMode.LIGHT, motion = com.mohammedsamir.halaqati.data.MotionLevel.REDUCED)) {
                    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surface, modifier = androidx.compose.ui.Modifier.fillMaxSize()) {
                        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(top = 40.dp)) {
                            androidx.compose.material3.Text("الانتقال", modifier = androidx.compose.ui.Modifier.padding(horizontal = 22.dp), style = MaterialTheme.typography.titleLarge)
                            androidx.compose.material3.Text(com.mohammedsamir.halaqati.ui.screens.jumpHere(527), modifier = androidx.compose.ui.Modifier.padding(horizontal = 22.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
                            com.mohammedsamir.halaqati.ui.screens.MushafJumpBody(527, 511, 515, "527", {}, {}, listOf(42, 300))
                        }
                    }
                }
            }
        }
        if (tabLabel != null) rule.onNodeWithText(tabLabel).performClick()
        rule.waitForIdle(); Thread.sleep(300); rule.waitForIdle()
        val view = rule.onRoot().fetchSemanticsNode().root as android.view.View
        val bmp = android.graphics.Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/preview").mkdirs(); File("build/preview/$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun jumpPageTab() = jump("dk_ui_jump_page", null)
    @Test fun jumpSurahTab() = jump("dk_ui_jump_surah", "السور")
    @Test fun jumpJuzTabDark() = jump("dk_ui_jump_juz_dark", "الأجزاء", dark = true)
}
