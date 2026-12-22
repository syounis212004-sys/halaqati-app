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
        automation.executeShellCommand("mkdir -p /sdcard/Download/session-cairo && screencap -p /sdcard/Download/session-cairo/$name.png && echo ok").let {
            check(android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use { reader -> reader.readText() }.trim() == "ok")
        }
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
