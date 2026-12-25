package com.mohammedsamir.halaqati.ui.screens

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import com.mohammedsamir.halaqati.data.MotionLevel
import com.mohammedsamir.halaqati.data.ThemeMode
import com.mohammedsamir.halaqati.data.UiPreferences
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PrayerCompetitionRegisterUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun cell(prayer: String, status: String) =
        JSONObject().put("student_id", "fixture").put("prayer", prayer).put("status", status).put("fact_revision", 0)

    @Test fun onlyConfiguredPrayersAreShownAndSingleAndBulkStayDistinct() {
        val row = cell("fajr", "unrecorded")
        val selected = mutableStateOf(emptySet<String>())
        val bulk = mutableStateOf(false)
        val opened = mutableListOf<String>()
        compose.setContent {
            HalaqatiTheme {
                PrayerRegisterStudentCard("طالب تجريبي", listOf(row), bulk.value, selected.value,
                    canEdit = { true },
                    onSelect = { id, checked -> selected.value = if (checked) setOf(id) else emptySet() },
                    onOpen = { opened += it.getString("prayer") }, onProgress = null)
            }
        }
        compose.onNodeWithText("الفجر").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("fajr"), opened); assertTrue(selected.value.isEmpty()); bulk.value = true }
        compose.onNodeWithText("الفجر").assertIsOff().performClick()
        compose.onNodeWithText("الفجر").assertIsOn()
        compose.runOnIdle { assertEquals(setOf("fixture:fajr"), selected.value); assertEquals(listOf("fajr"), opened) }
        listOf("الظهر", "العصر", "المغرب", "العشاء").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test fun largeTextShowsFiveCellsAndKeepsPendingAndUnrecordedDistinct() {
        val pending = cell("asr", "unrecorded").put("local_proposals", JSONArray().put(JSONObject()
            .put("local_state", "pending").put("p_status", "in_mosque")))
        val ack = cell("isha", "unrecorded").put("local_ack", JSONObject())
        val unrecorded = cell("dhuhr", "unrecorded")
        assertFalse(isUnrecordedPrayerCell(pending))
        assertFalse(isUnrecordedPrayerCell(ack))
        assertTrue(isUnrecordedPrayerCell(unrecorded))
        val theme = mutableStateOf(ThemeMode.LIGHT)
        compose.setContent {
            HalaqatiTheme(UiPreferences.defaults().copy(themeMode = theme.value, motion = MotionLevel.REDUCED)) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                    Surface {
                        Box(Modifier.width(320.dp).padding(8.dp).testTag("PrayerRegisterFixture")) {
                            PrayerRegisterStudentCard("طالب تجريبي", listOf(cell("fajr", "qualified"), unrecorded,
                                pending, cell("maghrib", "not_prayed"), ack), false, emptySet(), canEdit = { false },
                                onSelect = { _, _ -> error("Read-only") }, onOpen = { error("Read-only") }, onProgress = null)
                        }
                    }
                }
            }
        }
        listOf("محقق للشروط", "غير مرصودة", "محفوظ على الجهاز: في المسجد", "لم يصلِّ", "تم الاستلام · بانتظار تحديث الكشف").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
        val light = capture("prayer-register-light.png")
        compose.runOnIdle { theme.value = ThemeMode.DARK }
        compose.onNodeWithText("غير مرصودة").assertIsDisplayed()
        val dark = capture("prayer-register-dark.png")
        assertFalse("The two renderings should use distinct theme colors", light.contentEquals(dark))
    }

    private fun capture(name: String): ByteArray {
        val bitmap = compose.onNodeWithTag("PrayerRegisterFixture").captureToImage().asAndroidBitmap()
        assertTrue(bitmap.width > 0 && bitmap.height > 0)
        val folder = File(compose.activity.filesDir, "prayer-competition-ui-captures").apply { mkdirs() }
        val output = File(folder, name)
        output.outputStream().use { stream -> assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) }
        return output.readBytes()
    }
}
