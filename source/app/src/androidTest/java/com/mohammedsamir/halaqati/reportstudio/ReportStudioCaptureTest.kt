package com.mohammedsamir.halaqati.reportstudio

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.test.platform.app.InstrumentationRegistry
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.screens.*
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import java.io.File
import org.junit.Rule
import org.junit.Test

/** Captures actual app composables. Fake records and no real repository read or export. */
class ReportStudioCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun captureSetupAndExport() {
        val showExport = mutableStateOf(false)
        val largerText = mutableStateOf(false)
        val request = StudioGenerationRequest("screenshot-test", "sample-circle", "حلقة تجريبية",
            "2026-11-01", "2026-11-30", ReportTypeV2.MONTHLY, 0, 0, null, "all", "all")
        val draft = LiveReportDraft(request.account, request.scope, request.from, request.to,
            request.type, 0, emptyList(), "test-only", UserRole.TEACHER, 0)
        val settings = StudioSettings(request, MonthlyColumnsV2(), LivePremiumStyle(),
            compact = false, economic = false, paged = true, landscape = true)
        compose.setContent {
            HalaqatiTheme {
                val nativeDensity = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(nativeDensity.density,
                    if (largerText.value) 1.3f else 1f)) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                            StudioReportSetup(request, valid = { true }, read = { error("No live read in screenshot test") },
                                build = { _, _ -> error("No generation in screenshot test") }) { _, _, _, _ -> }
                        }
                    }
                    if (showExport.value) Dialog(onDismissRequest = { showExport.value = false }) {
                        Surface(shape = MaterialTheme.shapes.large) {
                            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("خيارات التصدير", fontWeight = FontWeight.Bold)
                                StudioExportActions(Generation.Ready(draft, "{}"), settings, false, "",
                                    { _, _ -> error("No save in screenshot test") },
                                    { _, _ -> error("No save in screenshot test") })
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("StudioPageOptions").assertIsDisplayed()
        compose.onNodeWithTag("StudioDesignOptions").assertIsDisplayed()
        compose.onNodeWithTag("StudioContentOptions").assertIsDisplayed()
        compose.onNodeWithTag("StudioGenerate").assertIsDisplayed()
        capture("01-report-customization.png")
        compose.runOnIdle { largerText.value = true }
        compose.onNodeWithTag("StudioPageOptions").performClick()
        compose.onNodeWithText("كثافة عالية").assertIsDisplayed()
        compose.onNodeWithText("اقتصادي").assertIsDisplayed()
        compose.onNodeWithText("أفقي").assertIsDisplayed()
        capture("02-report-print-large-text.png")
        compose.onNodeWithTag("StudioPageOptions").performClick()
        compose.runOnIdle { largerText.value = false; showExport.value = true }
        compose.onNodeWithText("حفظ ومشاركة PDF").assertIsDisplayed()
        compose.onNodeWithText("حفظ Excel").assertIsDisplayed()
        compose.onNodeWithText("حفظ Word").assertIsDisplayed()
        capture("03-report-export.png")
    }

    private fun capture(filename: String) {
        compose.waitForIdle()
        val screenshot = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        try {
            check(screenshot.width >= 720 && screenshot.height >= 1440)
            val folder = File(compose.activity.filesDir, "report-ui-captures").apply { mkdirs() }
            File(folder, filename).outputStream().use { check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            screenshot.recycle()
        }
    }
}
