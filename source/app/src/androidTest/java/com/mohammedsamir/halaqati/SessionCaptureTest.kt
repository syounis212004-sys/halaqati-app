package com.mohammedsamir.halaqati
import com.mohammedsamir.halaqati.ui.guardian.*
import com.mohammedsamir.halaqati.ui.screens.MushafScreenContent
import com.mohammedsamir.halaqati.ui.screens.StudentFollowupHeader
import com.mohammedsamir.halaqati.quran.MushafEngine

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
    @Test fun guardianAndReader() {
        val dark = mutableStateOf(false)
        val reader = mutableStateOf(false)
        val data = checkNotNull(GuardianOverview.parse(org.json.JSONObject("""
            {"student":{"full_name":"طالب تجريبي","name":"طالب تجريبي","halaqa_name":"حلقة النور"},
             "today":{"session_exists":false},"ward":{"text":"سرد · الزخرف (٢٩–٦٧)"},
             "last_session":{"date":"2026-12-22","attendance":"excused","recited":false},
             "last_actual":{"date":"2026-12-20","activity":"new_hifz","start_surah":2,"start_ayah":1,
               "end_surah":2,"end_ayah":5,"pages":1,"mistakes":0,"prompts":1,"quality":95}}
        """)))
        val session = MushafEngine.Session(2).apply {
            restore(listOf(2,3).map { page ->
                val verse = if (page == 2) 1 else 6
                MushafEngine.Mark(id="2:$verse:1", ayahKey="2:$verse", word=1,
                    type=MushafEngine.MarkType.Prompt, kind=MushafEngine.MarkKind.Word, page=page)
            })
        }
        compose.setContent {
            HalaqatiTheme(com.mohammedsamir.halaqati.data.UiPreferences.defaults().copy(
                themeMode = if (dark.value) com.mohammedsamir.halaqati.data.ThemeMode.DARK else com.mohammedsamir.halaqati.data.ThemeMode.LIGHT
            )) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    if (reader.value) MushafScreenContent(session, 2, { 0 to 0 }, { null },
                        { _,_,_ -> false }, { _,_ -> error("read only") }, {}, readOnly=true,
                        followupHeader={ StudentFollowupHeader(0, {}, {}, false, 0, 2) })
                    else androidx.compose.material3.Surface {
                        Column(Modifier.padding(12.dp)) {
                            TodayCard(data) {}
                            TodayDetailGrid(data)
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("غائب بعذر", substring=true).assertIsDisplayed()
        compose.onNodeWithText("2026-12-20", substring=true).assertIsDisplayed()
        capture("guardian-light")
        compose.runOnIdle { dark.value = true }
        capture("guardian-dark")
        compose.runOnIdle { reader.value = true }
        compose.onNodeWithText("مصحف الطالب").assertIsDisplayed()
        fun awaitPage(digit: String) {
            compose.waitUntil(25_000) {
                compose.onAllNodesWithContentDescription("صفحة $digit").fetchSemanticsNodes().size == 1 &&
                    compose.onAllNodesWithText("جارٍ رسم الصفحة…").fetchSemanticsNodes().isEmpty()
            }
        }
        awaitPage("٢")
        capture("mushaf-dark")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val video = automation.executeShellCommand("screenrecord --time-limit 10 /sdcard/Download/session-cairo/reader.mp4")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(video).use {
            Thread.sleep(1000)
            compose.onNodeWithContentDescription("الموضع التالي").performClick()
            awaitPage("٣")
            Thread.sleep(1200)
            compose.onNodeWithContentDescription("الصفحة السابقة").performClick()
            awaitPage("٢")
            Thread.sleep(1200)
            compose.runOnIdle { dark.value = false }
            it.readBytes()
        }
        capture("mushaf-light")
        check(session.marksSnapshot().size == 2)
    }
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

    @Test fun rosterHeaderMotionAndSearch() {
        val names = (1..40).map { "طالب تجريبي رقم %02d".format(java.util.Locale.ROOT, it) }
        val rows = names.mapIndexed { i, n -> Student("scroll-demo-$i", n, track = "general_hifz", halaqaId = "demo") }
        val session = SessionRow("scroll-demo-session", "demo", LocalDate.now(java.time.ZoneId.of("Asia/Gaza")).toString(), "tasmee", "جلسة تجريبية", "open")
        val before = InstrumentationRegistry.getArguments().getString("rosterCaptureBaseline") == "true"
        val dark = mutableStateOf(false)
        val large = mutableStateOf(false)
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restoration.setContent {
            HalaqatiTheme(com.mohammedsamir.halaqati.data.UiPreferences.defaults().copy(
                themeMode = if (dark.value) com.mohammedsamir.halaqati.data.ThemeMode.DARK else com.mohammedsamir.halaqati.data.ThemeMode.LIGHT
            )) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, if (large.value) 1.3f else 1f)
                ) {
                    SessionRosterScreen(session, rows, false, 0, {}, {}, {}, {}, null)
                }
            }
        }
        compose.waitUntil(30_000) { compose.onAllNodes(hasText(names.first()), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val prefix = if (before) "roster-before" else "roster-after"
        capture("$prefix-expanded")
        if (!before) {
            compose.onNodeWithContentDescription("إظهار البحث").assertIsDisplayed()
            compose.onNodeWithContentDescription("تصفية وترتيب").assertIsDisplayed()
        }
        val list = if (before) compose.onNode(hasScrollAction()) else compose.onNodeWithTag("session-roster-scroll")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }
        val video = automation.executeShellCommand(
            "screenrecord --bit-rate 2000000 --time-limit 12 /sdcard/Download/session-cairo/$prefix.mp4"
        )
        try {
            // Identical gesture interval on baseline and candidate; collect real frame histogram without screenshots in that interval.
            shell("dumpsys gfxinfo com.mohammedsamir.halaqati reset")
            list.performTouchInput { swipeUp(durationMillis = 750) }
            compose.waitForIdle()
            list.performTouchInput { swipeUp(durationMillis = 100) }
            compose.waitForIdle()
            val frames = shell("dumpsys gfxinfo com.mohammedsamir.halaqati")
            frames.lineSequence().filter { line -> listOf("Total frames rendered", "Janky frames", "percentile").any { it in line } }.forEach { android.util.Log.i("HalaqatiRosterPerf", "$prefix $it") }
            capture("$prefix-scrolled")
            compose.onNodeWithContentDescription("إظهار البحث").assertIsDisplayed()
            if (!before) {
                // Fixed toolbar and list are separate measured siblings. A card cannot draw through it.
                val toolbar = compose.onNodeWithTag("session-roster-toolbar").fetchSemanticsNode().boundsInRoot
                val viewport = list.fetchSemanticsNode().boundsInRoot
                check(viewport.top >= toolbar.bottom) { "Roster viewport overlaps fixed toolbar" }
                list.performTouchInput { swipeDown(durationMillis = 700) }
                compose.onNodeWithContentDescription("إظهار البحث").performClick()
                val field = compose.onNode(hasSetTextAction())
                field.assertIsDisplayed().assertIsFocused()
                field.performTextInput("رقم 01")
                compose.onNodeWithText(names.first(), useUnmergedTree = true).assertIsDisplayed()
                restoration.emulateSavedInstanceStateRestore()
                compose.onNode(hasSetTextAction()).assertTextContains("رقم 01")
                compose.onNodeWithText(names.first(), useUnmergedTree = true).assertIsDisplayed()
                field.performTextClearance()
                field.performTextInput("لا يوجد طالب بهذه التسمية")
                compose.onNodeWithText("لا يوجد طلاب يطابقون البحث أو الفلتر").assertIsDisplayed()
                field.performTextClearance()
            } else {
                compose.onNodeWithContentDescription("إظهار البحث").performClick()
            }
            capture("$prefix-returned")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(video).use { it.readBytes() }
        } finally { runCatching { video.close() } }
        val size = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("stat -c %s /sdcard/Download/session-cairo/$prefix.mp4")
        ).use { it.readBytes().decodeToString().trim().toLongOrNull() }
        check(size != null && size > 1024) { "Missing or empty roster motion video" }
        if (!before) {
            compose.runOnIdle { dark.value = true; large.value = true }
            compose.onNodeWithContentDescription("تصفية وترتيب").performClick()
            compose.onNodeWithText("تطبيق وعرض الطلاب").performScrollTo().assertIsDisplayed().performClick()
            capture("roster-after-dark-large-font")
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
