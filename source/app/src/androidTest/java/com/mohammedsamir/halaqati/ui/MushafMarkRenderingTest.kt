package com.mohammedsamir.halaqati.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.test.filters.SdkSuppress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.mohammedsamir.halaqati.data.MotionLevel
import com.mohammedsamir.halaqati.data.ThemeMode
import com.mohammedsamir.halaqati.data.UiPreferences
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.dk.DkPack
import com.mohammedsamir.halaqati.quran.dk.DkRender
import com.mohammedsamir.halaqati.ui.screens.MushafScreenContent
import com.mohammedsamir.halaqati.ui.screens.wordInk
import com.mohammedsamir.halaqati.quran.MushafMarkJson
import com.mohammedsamir.halaqati.ui.screens.digits
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 26)
class MushafMarkRenderingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun mistakeRepaintsInLight() = checkMarks(ThemeMode.LIGHT, MushafEngine.MarkType.Mistake)
    @Test fun mistakeRepaintsInDark() = checkMarks(ThemeMode.DARK, MushafEngine.MarkType.Mistake)
    @Test fun promptRepaintsInLight() = checkMarks(ThemeMode.LIGHT, MushafEngine.MarkType.Prompt)
    @Test fun promptRepaintsInDark() = checkMarks(ThemeMode.DARK, MushafEngine.MarkType.Prompt)

    @Test fun marksFollowEditingAndPageLifecycle() =
        checkMarks(ThemeMode.LIGHT, MushafEngine.MarkType.Mistake, exerciseEditing = true)

    private fun checkMarks(initialTheme: ThemeMode, type: MushafEngine.MarkType, exerciseEditing: Boolean = false) {
        val page = 300
        val app = ApplicationProvider.getApplicationContext<Application>()
        val layout = DkPack.data(app).loadPage(page)
        val ids = DkPack.idsOf(app, page)
        val session = MushafEngine.Session(page)
        val counts = mutableStateOf(0 to 0)
        val theme = mutableStateOf(initialTheme)
        val open = mutableStateOf(true)
        val review = mutableStateOf<MushafEngine.Mark?>(null)
        compose.setContent {
            HalaqatiTheme(UiPreferences.defaults().copy(themeMode = theme.value, motion = MotionLevel.REDUCED)) {
                if (open.value) MushafScreenContent(
                    session, page, { counts.value }, { null }, { _, _, _ -> true },
                    { errors, prompts -> counts.value = counts.value.let { it.first + errors to it.second + prompts } },
                    { open.value = false }, readOnly = review.value != null,
                )
            }
        }
        fun waitForPage(number: Int) {
            compose.waitUntil(20_000) {
                compose.onAllNodesWithContentDescription("صفحة ${digits(number)}").fetchSemanticsNodes().size == 1 &&
                    compose.onAllNodesWithText("جارٍ رسم الصفحة…").fetchSemanticsNodes().isEmpty()
            }
        }
        waitForPage(page)
        val node = compose.onNodeWithContentDescription("صفحة ${digits(page)}")
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val boxes = DkRender.rectsById(ids, DkRender.wordRects(layout, bounds.width, bounds.height / layout.lines.size))
        val (id, box) = boxes.entries
            .filter { it.value.centerY() in bounds.height * 0.3f..bounds.height * 0.7f }
            .maxBy { it.value.width() }
        val center = Offset(box.centerX(), box.centerY())
        fun pixels(label: String? = null): PixelMap {
            // Copy the already-rendered window; do not trigger Compose layout/draw from the test thread.
            compose.waitForIdle()
            val semantics = node.fetchSemanticsNode()
            val activity = compose.activity
            val copied = CountDownLatch(1)
            var result = PixelCopy.ERROR_UNKNOWN
            val bitmap = compose.runOnIdle {
                val bounds = semantics.boundsInWindow
                val rect = Rect(bounds.left.roundToInt(), bounds.top.roundToInt(),
                    bounds.right.roundToInt(), bounds.bottom.roundToInt())
                check(rect.width() > 0 && rect.height() > 0) { "Mushaf page has no visible bounds" }
                Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888).also { target ->
                    PixelCopy.request(activity.window, rect, target, { code ->
                        result = code
                        copied.countDown()
                    }, Handler(Looper.getMainLooper()))
                }
            }
            assertTrue("Mushaf window capture timed out", copied.await(10, TimeUnit.SECONDS))
            assertEquals("Mushaf window capture failed", PixelCopy.SUCCESS, result)
            if (label != null) {
                val dir = File(app.cacheDir, "mushaf-mark-regression").apply { mkdirs() }
                File(dir, "$initialTheme-$type-$label.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            return bitmap.asImageBitmap().toPixelMap()
        }
        fun strokePixels(before: PixelMap?, after: PixelMap, red: Boolean, target: android.graphics.RectF = box): Int {
            var colored = 0
            val lineY = target.bottom - target.height() * 0.08f
            val margin = (target.height() * 0.04f).coerceAtLeast(2f)
            for (y in (lineY - margin).toInt().coerceAtLeast(0)..(lineY + margin).toInt().coerceAtMost(after.height - 1)) {
                for (x in target.left.toInt().coerceAtLeast(0) until target.right.toInt().coerceAtMost(after.width)) {
                    val old = before?.get(x, y)
                    val now = after[x, y]
                    val contrast = if (red) now.red - maxOf(now.green, now.blue) else now.blue - maxOf(now.red, now.green)
                    val delta = if (old == null) 1f else maxOf(abs(now.red - old.red), abs(now.green - old.green), abs(now.blue - old.blue))
                    if (contrast > 0.20f && delta > 0.12f) colored++
                }
            }
            return colored
        }
        fun assertStroke(before: PixelMap?, after: PixelMap, red: Boolean) {
            val colored = strokePixels(before, after, red)
            assertTrue("$initialTheme: expected visible ${if (red) "red" else "blue"} stroke pixels, found $colored", colored >= 12)
        }

        val isMistake = type == MushafEngine.MarkType.Mistake
        if (!isMistake) compose.onNodeWithContentDescription("تلقين، العدد 0").performClick()
        val unmarked = pixels(if (exerciseEditing) null else "before")
        node.performTouchInput { click(center) }
        compose.runOnIdle {
            assertEquals(type, session.getMark(id)?.type)
            assertEquals(if (isMistake) 1 to 0 else 0 to 1, counts.value)
        }
        assertStroke(unmarked, pixels(if (exerciseEditing) null else "after"), red = isMistake)
        if (!exerciseEditing) return

        fun expect(expected: MushafEngine.MarkType?, mistakes: Int, prompts: Int) {
            compose.runOnIdle {
                assertEquals(expected, session.getMark(id)?.type)
                assertEquals(mistakes to prompts, counts.value)
            }
        }
        compose.onNodeWithContentDescription("تلقين، العدد 0").performClick()
        node.performTouchInput { click(center) }
        expect(MushafEngine.MarkType.Prompt, 0, 1)
        assertStroke(unmarked, pixels(), red = false)
        assertEquals(0, strokePixels(unmarked, pixels(), red = true))

        compose.onNodeWithContentDescription("تراجع").performClick()
        expect(MushafEngine.MarkType.Mistake, 1, 0)
        assertStroke(unmarked, pixels(), red = true)
        compose.onNodeWithContentDescription("إعادة").performClick()
        expect(MushafEngine.MarkType.Prompt, 0, 1)
        assertStroke(unmarked, pixels(), red = false)

        compose.runOnIdle { theme.value = ThemeMode.DARK }
        waitForPage(page)
        assertStroke(null, pixels(), red = false)
        compose.onNodeWithContentDescription("الصفحة التالية").performClick()
        waitForPage(page + 1)
        compose.onNodeWithContentDescription("الصفحة السابقة").performClick()
        waitForPage(page)
        assertStroke(null, pixels(), red = false)
        compose.onNodeWithContentDescription("إغلاق المصحف").performClick()
        compose.runOnIdle { open.value = true }
        waitForPage(page)
        expect(MushafEngine.MarkType.Prompt, 0, 1)
        assertStroke(null, pixels(), red = false)

        compose.onNodeWithContentDescription("ممحاة").performClick()
        node.performTouchInput { click(center) }
        expect(null, 0, 0)
        assertEquals(0, strokePixels(null, pixels(), red = false))

        compose.onNodeWithContentDescription("تلقين، العدد 0").performClick()
        compose.onNodeWithContentDescription("لمس").performClick()
        fun snapshot(name: String) {
            compose.waitForIdle()
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.let { automation ->
                val screenshot = requireNotNull(automation.takeScreenshot())
                val preview = File(app.cacheDir, "mushaf-mark-regression").apply { mkdirs() }
                File(preview, "$name.png").outputStream().use { stream ->
                    check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream))
                }
            }
        }
        fun openLens() {
            // The gesture coroutine uses a real timeout. Do not dispatch down/up in one batch.
            node.performTouchInput { down(center) }
            try {
                compose.waitUntil(5_000) { compose.onAllNodesWithText("اعتماد التحديد").fetchSemanticsNodes().size == 1 }
            } finally {
                node.performTouchInput { up() }
            }
        }
        node.performTouchInput { down(center) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("اعتماد التحديد").fetchSemanticsNodes().size == 1 }
        node.performTouchInput { down(1, center + Offset(20f, 0f)); up(1) }
        compose.onNodeWithText("اعتماد التحديد").assertDoesNotExist()
        node.performTouchInput { up(0) }
        expect(null, 0, 0)
        openLens()
        val parts = wordInk(layout, ids, id)
        val vowel = parts.indexOfFirst { it.glyph.cp in 1611..1616 }
        assertTrue("test word needs a vowel", vowel >= 0)
        repeat(vowel+1) { compose.onNodeWithText("الرمز التالي").performScrollTo().performClick() }
        compose.onNodeWithText("حركة").performScrollTo().performClick()
        snapshot("word-lens")
        compose.onNodeWithText("اعتماد التحديد").performScrollTo().performClick()
        expect(MushafEngine.MarkType.Prompt, 0, 1)
        compose.runOnIdle {
            val data = MushafMarkJson.encode(session.marksSnapshot(), null)
            val restored = requireNotNull(MushafMarkJson.decode(data)).single { it.id == id }
            assertEquals(MushafEngine.InkFocus(vowel, parts[vowel].glyph.cp), restored.focus)
            review.value = restored
        }
        compose.onNodeWithText("اعتماد التحديد").assertDoesNotExist()
        waitForPage(page)
        val readBounds = node.fetchSemanticsNode().boundsInRoot
        val readBox = DkRender.rectsById(ids, DkRender.wordRects(layout, readBounds.width, readBounds.height / layout.lines.size)).getValue(id)
        val readPoint = Offset(readBox.centerX(), readBox.centerY())
        node.performTouchInput { click(readPoint) }
        expect(MushafEngine.MarkType.Prompt, 0, 1)
        node.performTouchInput { down(readPoint) }
        try {
            compose.waitUntil(5_000) { compose.onAllNodesWithText("تكبير الكلمة").fetchSemanticsNodes().size == 1 }
        } finally {
            node.performTouchInput { up() }
        }
        compose.onNodeWithText("اعتماد التحديد").assertDoesNotExist()
        snapshot("guardian-lens")
        compose.onNodeWithText("إغلاق").performScrollTo().performClick()
        compose.runOnIdle { review.value = null }
        waitForPage(page)
        openLens()
        compose.onNodeWithText("رأس آية").performScrollTo().performClick()
        compose.onNodeWithText("اعتماد التحديد").performScrollTo().performClick()
        val first = id.substringBeforeLast(':') + ":1"
        expect(MushafEngine.MarkType.Prompt, 0, if (first == id) 1 else 2)
        compose.runOnIdle {
            assertEquals(MushafEngine.MarkKind.AyahStart, session.getMark(first)?.kind)
            assertEquals(null, session.getMark(first)?.focus)
            if (first != id) assertEquals(vowel, session.getMark(id)?.focus?.index)
        }

        val neighbour = boxes.entries.filter { it.key != id && it.key != first && it.value.top == box.top }.maxBy { it.value.width() }
        compose.onNodeWithContentDescription("تظليل").performClick()
        node.performTouchInput { swipe(center, Offset(neighbour.value.centerX(), neighbour.value.centerY())) }
        compose.runOnIdle {
            assertEquals(MushafEngine.MarkType.Prompt, session.getMark(neighbour.key)?.type)
            assertEquals(MushafEngine.MarkKind.AyahStart, session.getMark(first)?.kind)
            if (first != id) assertEquals(vowel, session.getMark(id)?.focus?.index)
            assertTrue(counts.value.second >= 2)
        }
        assertTrue(strokePixels(null, pixels(), false, neighbour.value) >= 12)
    }
}
