package com.mohammedsamir.halaqati.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.mohammedsamir.halaqati.ui.screens.*
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.MotionLevel
import com.mohammedsamir.halaqati.data.ThemeMode
import com.mohammedsamir.halaqati.data.UiPreferences
import com.mohammedsamir.halaqati.ui.components.AnimatedLinearProgress
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w900dp-h1450dp-mdpi")
class StudioV3PreviewTest {
    private val composeRule = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(TestRule { base, _ ->
        object : Statement() { override fun evaluate() { assumeTrue(System.getenv("HALAQATI_PREVIEW") == "1"); base.evaluate() } }
    }).around(composeRule)

    private fun save(name: String) {
        composeRule.waitForIdle()
        val view = composeRule.onRoot().fetchSemanticsNode().root as android.view.View
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        val sample = IntArray(64) { i -> bmp.getPixel((i * 37) % bmp.width, (i * 53) % bmp.height) }
        assertTrue("$name: nothing was painted", sample.toSet().size > 1)
        val dir = File("build/preview").also { it.mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Composable
    private fun Themed(dark: Boolean, content: @Composable () -> Unit) {
        HalaqatiTheme(UiPreferences.defaults().copy(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, motion = MotionLevel.REDUCED)) {
            Surface(color = MaterialTheme.colorScheme.background) { content() }
        }
    }


    @Test fun savedSettingsAreScoped() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val prefs = ReportPreferences(context, "first", "staff", false)
        val base = NativeReportStyle()
        val changed = base.copy(title = "تقرير الحلقة", fontScale = 1.2f, includePhotos = true)
        prefs.save("summary", changed)
        assertTrue(prefs.load("summary", base) == changed)
        assertTrue(prefs.load("weekly", base) == base)
        assertTrue(ReportPreferences(context, "second", "staff", false).load("summary", base) == base)
        assertTrue(ReportPreferences(context, "first", "guardian", false).load("summary", base) == base)
        assertTrue(ReportPreferences(context, "first", "staff", true).load("summary", base) == base)
    }

    @Test fun monthlyGroupsDoNotMergeNamesOrMonths() {
        fun entry(id: String, day: String) = org.json.JSONObject()
            .put("student_id", id).put("students", org.json.JSONObject().put("full_name", "طالب"))
            .put("sessions", org.json.JSONObject().put("session_date", day))
            .put("pages_count", 1.5)
        val data = listOf(entry("a", "2026-11-01"), entry("a", "2026-11-02"),
            entry("b", "2026-11-02"), entry("a", "2026-12-02"))
        val monthly = studioPeriods(data, true)
        assertTrue(monthly.rows.size == 3 && monthly.rows.first()[3] == "3.0")
        assertTrue(monthly.studentIds == listOf("a", "b", "a"))
        assertTrue(studioPeriods(data, false).rows.size == 4)
    }

    @Test fun picker() {
        var width by mutableIntStateOf(393)
        var dark by mutableStateOf(false)
        var scale by mutableFloatStateOf(1f)
        var current by mutableStateOf(ReportTypeV2.SUMMARY_COMPACT)
        val preferences = ReportPreferences(org.robolectric.RuntimeEnvironment.getApplication(), "demo", "staff", false)
        composeRule.setContent {
            Themed(dark) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(1f, scale)) {
                    StudioTheme {
                        Column(Modifier.width(width.dp).verticalScroll(rememberScrollState()).padding(16.dp)) {
                            StudioHeading()
                            StudioScopeCard("حلقة معاوية بن أبي سفيان", "ديسمبر 2026 · جميع المسارات") {}
                            StudioPicker(current, false, preferences) { current = it }
                        }
                    }
                }
            }
        }
        for (night in listOf(false, true)) {
            for (size in listOf(320, 360, 393, 430, 800, 321)) {
                composeRule.runOnIdle {
                    width = size
                    dark = night
                    scale = if (size == 321) 1.5f else 1f
                }
                save("studio-${size}-${night}")
            }
        }
        composeRule.runOnIdle { width = 430; scale = 1f }
        val field = composeRule.onNode(hasSetTextAction())
        assertTrue(reportStudioCatalog.size == 19)
        for ((type, label) in reportStudioCatalog) {
            field.performTextReplacement(type.wireName)
            composeRule.onNode(hasText(label) and hasClickAction()).performClick()
            composeRule.runOnIdle { assertTrue(current == type) }
        }
        assertTrue(preferences.ids("recent").first() == current.wireName)
        composeRule.onNode(hasContentDescription("المفضلة", substring = true)).performClick()
        composeRule.runOnIdle { assertTrue(current.wireName in preferences.ids("stars")) }
        field.performTextReplacement("zzzzzz")
        composeRule.onNodeWithText("لا توجد نتائج مطابقة ضمن هذه الفئة").assertExists()
        field.performTextClearance()
        composeRule.onNodeWithText("التسميع والخطط").performClick()
        composeRule.onNodeWithText("سجل التسميع").assertExists()
        composeRule.onNodeWithText("الشامل المختصر").assertDoesNotExist()
    }
}
