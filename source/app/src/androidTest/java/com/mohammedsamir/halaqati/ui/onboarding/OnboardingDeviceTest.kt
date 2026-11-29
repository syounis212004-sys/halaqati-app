package com.mohammedsamir.halaqati.ui.onboarding

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mohammedsamir.halaqati.data.UiPreferences
import com.mohammedsamir.halaqati.data.MotionLevel
import com.mohammedsamir.halaqati.data.ThemeMode
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun roleSelectionAndAuthButtons() {
        var login = 0
        var register = 0
        compose.setContent {
            HalaqatiTheme(UiPreferences.defaults().copy(motion = MotionLevel.REDUCED)) {
                OnboardingScreen({ login++ }, { register++ }, initialPage = 6)
            }
        }
        compose.onNodeWithText("المحفظ", substring = false).performClick()
        compose.onNodeWithText("التالي").performClick()
        compose.onNodeWithText("المحفظ • إدارة الحلقة").assertIsDisplayed()
        compose.onNodeWithText("تسجيل الدخول").performClick()
        compose.onNodeWithText("إنشاء حساب").performClick()
        compose.runOnIdle { assertEquals(1, login); assertEquals(1, register) }
    }

    @Test fun realMushafOpensOfflineDemoWithoutBookmarks() {
        compose.setContent {
            HalaqatiTheme(UiPreferences.defaults().copy(themeMode = ThemeMode.DARK, motion = MotionLevel.REDUCED)) {
                OnboardingScreen({}, {}, initialPage = 2)
            }
        }
        compose.onNodeWithText("تجربة علامات الحفظ").performClick()
        compose.waitUntil(30_000) {
            compose.onAllNodesWithContentDescription("صفحة ١").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("إضافة علامة مرجعية").assertDoesNotExist()
        compose.onNodeWithContentDescription("إغلاق المصحف").performClick()
        compose.onNodeWithText("تجربة التلاوة والتجويد").performClick()
        compose.waitUntil(30_000) {
            compose.onAllNodesWithContentDescription("صفحة ١").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("✓ كلمة").assertIsDisplayed()
        compose.onNodeWithContentDescription("إغلاق المصحف").performClick()
        compose.onNodeWithText("تجربة التلاوة والتجويد").assertIsDisplayed()
    }
}
