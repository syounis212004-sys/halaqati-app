package com.mohammedsamir.halaqati

import androidx.compose.runtime.CompositionLocalProvider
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
        val name = hasText("أحمد", substring = true)
        compose.waitUntil(30000) { compose.onAllNodes(name).fetchSemanticsNodes().isNotEmpty() }
        capture("roster")
        compose.onAllNodes(name).onFirst().performClick()
        compose.waitUntil(15000) { compose.onAllNodes(hasText("السلوك", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        capture("student")
    }
}
