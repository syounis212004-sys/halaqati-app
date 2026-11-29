package com.mohammedsamir.halaqati.ui.onboarding

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.UiPreferences
import com.mohammedsamir.halaqati.data.ThemeMode
import com.mohammedsamir.halaqati.data.MotionLevel
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h900dp-xxhdpi")
class OnboardingVisualTest {
    private val compose = createComposeRule()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                assumeTrue(System.getenv("HALAQATI_PREVIEW") == "1")
                base.evaluate()
            }
        }
    }).around(compose)

    @Test fun light() = render(false)
    @Test fun dark() = render(true)

    private fun render(dark: Boolean) {
        var index by mutableIntStateOf(0)
        compose.setContent {
            HalaqatiTheme(UiPreferences.defaults().copy(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, motion = MotionLevel.REDUCED)) {
                key(index) {
                    val (role, chapter) = when (index) {
                        in 0..6 -> -1 to index
                        in 7..9 -> 0 to index
                        in 10..11 -> 1 to index - 3
                        in 12..13 -> 2 to index - 5
                        in 14..15 -> 3 to index - 7
                        in 16..17 -> 4 to index - 9
                        else -> 0 to 10
                    }
                    OnboardingScreen(onLogin = {}, onRegister = {}, initialRole = role, initialPage = chapter)
                }
            }
        }
        val dir = File("build/preview/onboarding").also { it.mkdirs() }
        for (i in storyboardPages.indices) {
            compose.runOnIdle { index = i }
            compose.waitForIdle()
            val view = compose.onRoot().fetchSemanticsNode().root as View
            val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bmp))
            assertTrue(IntArray(64) { n -> bmp.getPixel(n * 37 % bmp.width, n * 53 % bmp.height) }.toSet().size > 1)
            File(dir, "${if (dark) "dark" else "light"}-${i+1}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
    }
}
