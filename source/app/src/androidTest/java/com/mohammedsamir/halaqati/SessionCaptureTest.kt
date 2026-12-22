package com.mohammedsamir.halaqati

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.screens.RecitationCounter
import com.mohammedsamir.halaqati.ui.screens.CompactTilawahCounter
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.mohammedsamir.halaqati.model.Student
import com.mohammedsamir.halaqati.model.SessionRow
import com.mohammedsamir.halaqati.ui.screens.SessionRosterScreen
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class SessionCaptureTest {
    @get:Rule val compose = createComposeRule()
    private fun capture(name: String) {
        compose.waitForIdle()
        Thread.sleep(500)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        // UiAutomationConnection starts a process directly (Runtime.exec), not a shell.
        // Chained operators therefore never execute the screencap command on API 34.
        fun commandBytes(command: String): ByteArray =
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                automation.executeShellCommand(command)
            ).use { it.readBytes() }
        val directory = "/sdcard/Download/session-cairo"
        val path = "$directory/$name.png"
        commandBytes("mkdir -p $directory")
        commandBytes("rm -f $path")
        commandBytes("screencap -p $path")
        val png = commandBytes("cat $path")
        val signature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
        check(png.size > signature.size && png.copyOfRange(0, signature.size).contentEquals(signature)) {
            "Screenshot $name was not written as a PNG (${png.size} bytes)"
        }
        val decoded = checkNotNull(android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size)) {
            "Screenshot $name could not be decoded"
        }
        check(decoded.width > 0 && decoded.height > 0) { "Empty screenshot $name" }
        decoded.recycle()
    }
    @Test fun spatialCountersRespectFloorAndCaptureMotion() {
        val errors = mutableIntStateOf(1)
        val themeMode = mutableStateOf(com.mohammedsamir.halaqati.data.ThemeMode.LIGHT)
        var increments = 0
        var decrements = 0
        compose.setContent {
            HalaqatiTheme(com.mohammedsamir.halaqati.data.UiPreferences.defaults().copy(themeMode = themeMode.value)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(Modifier.padding(16.dp)) {
                        RecitationCounter("الأخطاء", errors.intValue,
                            { decrements++; errors.intValue-- }, { increments++; errors.intValue++ },
                            canDecrease = errors.intValue > 1)
                        CompactTilawahCounter("الكلمات", 2, false, {}, {})
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("إنقاص الأخطاء").assertIsNotEnabled()
        compose.onNodeWithContentDescription("إنقاص الكلمات").assertIsNotEnabled()
        capture("counter-floor")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val video = automation.executeShellCommand("screenrecord --time-limit 8 /sdcard/Download/session-cairo/counters.mp4")
        try {
            compose.onNodeWithContentDescription("زيادة الأخطاء").performClick()
            compose.onNodeWithContentDescription("إنقاص الأخطاء").assertIsEnabled()
            capture("counter-increased")
            compose.onNodeWithContentDescription("إنقاص الأخطاء").performClick()
            compose.onNodeWithContentDescription("إنقاص الأخطاء").assertIsNotEnabled()
            compose.runOnIdle {
                check(errors.intValue == 1 && increments == 1 && decrements == 1)
            }
            android.os.ParcelFileDescriptor.AutoCloseInputStream(video).use { it.readBytes() }
        } finally { runCatching { video.close() } }
        compose.runOnIdle { themeMode.value = com.mohammedsamir.halaqati.data.ThemeMode.DARK }
        capture("counter-dark")
    }

    @Test fun rosterAndStudent() {
        val names = listOf("أحمد سالم عبد الله", "إبراهيم سامي محمد", "باسم حسن علي", "تامر سمير أحمد", "جمال أحمد خالد", "حسام محمود سالم", "خالد محمود عبد الرحمن الشافعي", "سامي محمد حسن", "علي يوسف سالم", "محمد عادل حسن")
        val rows = names.mapIndexed { i, n -> Student("demo-$i", n, track = if(i == 1) "tathbit" else "general_hifz", halaqaId = "demo") }
        val session = SessionRow("demo-session","demo",LocalDate.now(java.time.ZoneId.of("Asia/Gaza")).toString(),"tasmee","جلسة اليوم","open")
        compose.setContent {
            HalaqatiTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SessionRosterScreen(session, rows, false, 0, {}, {}, {}, {}, null)
                }
            }
        }
        // Several fixture names contain أحمد. Match the intended pupil's actual text,
        // not the center of an arbitrary merged Card that includes attendance buttons.
        val name = hasText("أحمد", substring = true) and hasText("سالم", substring = true)
        compose.waitUntil(30000) { compose.onAllNodes(name, useUnmergedTree = true).fetchSemanticsNodes().size == 1 }
        val studentName = compose.onNode(name, useUnmergedTree = true).assertIsDisplayed()
        capture("roster")
        // Tap the name itself, as a teacher would. Do not bypass the current Card handler.
        studentName.performTouchInput { click(center) }
        try {
            // Verify the original behavior control and the real expanded state.
            compose.waitUntil(15000) {
                compose.onAllNodes(hasContentDescription("طي تفاصيل الطالب"), useUnmergedTree = true).fetchSemanticsNodes().size == 1 &&
                    compose.onAllNodes(hasText("السلوك", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("السلوك", useUnmergedTree = true).assertIsDisplayed()
            capture("student")
        } catch (e: Throwable) {
            // Preserve failure, with synthetic-fixture semantics for root-cause diagnosis.
            throw AssertionError("Student name tap did not expose the baseline controls:\n" +
                compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 12), e)
        }
    }
}
