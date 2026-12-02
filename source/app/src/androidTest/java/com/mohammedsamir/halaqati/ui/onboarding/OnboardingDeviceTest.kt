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
        compose.onNodeWithText("المحفظ", substring = false).performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("التالي").performClick()
        compose.onNodeWithText("المحفظ • إدارة الحلقة").assertIsDisplayed()
        compose.onNodeWithText("تسجيل الدخول").performClick()
        compose.onNodeWithText("إنشاء حساب").performClick()
        compose.runOnIdle { assertEquals(1, login); assertEquals(1, register) }
    }

    @Test fun realMushafOpensOfflineDemoWithoutBookmarks() {
        compose.setContent {
            HalaqatiTheme(UiPreferences.defaults().copy(themeMode = ThemeMode.DARK, motion = MotionLevel.REDUCED)) {
                OnboardingScreen({}, {}, initialPage = MUSHAF_INTRO_PAGE)
            }
        }
        openAndVerify("تجربة علامات الحفظ", tilawah = false)
        openAndVerify("تجربة التلاوة والتجويد", tilawah = true)
        // Exercise the same route again; the previous renderer and ledger must be discarded.
        openAndVerify("تجربة علامات الحفظ", tilawah = false)
    }

    @Test fun allFiveRolesCanBeSelectedAndChanged() {
        compose.setContent {
            HalaqatiTheme(UiPreferences.defaults().copy(motion = MotionLevel.REDUCED)) {
                OnboardingScreen({}, {}, initialPage = ROLE_PICKER_PAGE)
            }
        }
        roleOrder.forEach { role ->
            compose.onNodeWithText(roles[role], substring = false).performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText("التالي").performClick()
            compose.onNodeWithText(pagesForRole(role)[ROLE_PICKER_PAGE + 1].title).assertIsDisplayed()
            compose.onNodeWithText("السابق").performClick()
            compose.onNodeWithText("اكتشف حلقاتي من منظورك").assertExists()
        }
    }

    @Test fun replayAndAuthFromClosingPage() {
        var login = 0
        var register = 0
        compose.setContent {
            HalaqatiTheme(UiPreferences.defaults().copy(motion = MotionLevel.REDUCED)) {
                OnboardingScreen({ login++ }, { register++ }, initialRole = 0, initialPage = pagesForRole(0).lastIndex)
            }
        }
        compose.onNodeWithText("إنشاء حساب").performClick()
        compose.onNodeWithText("تسجيل الدخول").performClick()
        compose.runOnIdle { assertEquals(1, login); assertEquals(1, register) }
        compose.onNodeWithText("إعادة مشاهدة الجولة").performClick()
        compose.onNodeWithText("مرحبًا بك في حلقاتي").assertIsDisplayed()
        compose.onNodeWithText("تخطي").performClick()
        compose.runOnIdle { assertEquals(2, login) }
    }

    @Test fun guidedTeacherUsesOriginalSessionAndStudentCards() {
        compose.setContent {
            HalaqatiTheme(UiPreferences.defaults().copy(motion = MotionLevel.REDUCED)) {
                GuidedProductTour(GuideRoute.TEACHER, onExit = {})
            }
        }
        compose.onNodeWithText("فتح جلسة اليوم").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("جلسة الحفظ • تدريب").performScrollTo().assertIsDisplayed().performClick()
        compose.onAllNodesWithContentDescription("فتح تفاصيل الطالب").onFirst().performClick()
        compose.onNodeWithText("تسميع اليوم").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("تجربة علامات الحفظ").performScrollTo().assertIsDisplayed()
    }

    private fun openAndVerify(label: String, tilawah: Boolean) {
        android.util.Log.i("MushafDeviceTest", "opening $label")
        compose.onNodeWithText(label).performScrollTo().assertIsDisplayed().performClick()
        try {
            compose.waitUntil(30_000) {
                compose.onAllNodesWithContentDescription("صفحة ١").fetchSemanticsNodes().size == 1 &&
                    compose.onAllNodesWithText("جارٍ رسم الصفحة…").fetchSemanticsNodes().isEmpty()
            }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("Failed to render $label: " + compose.onAllNodes(isRoot()).fetchSemanticsNodes().joinToString("\n"), e)
        }
        android.util.Log.i("MushafDeviceTest", "renderer ready $label")
        compose.onNodeWithContentDescription("صفحة ١").assertIsDisplayed()
        compose.onNodeWithText("تعذّر رسم الصفحة").assertDoesNotExist()
        compose.onNodeWithText("تعذّر عرض صفحة ١.").assertDoesNotExist()
        compose.onNodeWithContentDescription("إضافة علامة مرجعية").assertDoesNotExist()
        if (tilawah) {
            // The course dock now exposes selection through FilterChip semantics rather than a text tick.
            val word = compose.onNodeWithText("كلمة · 0")
            val letter = compose.onNodeWithText("حرف · 0")
            val harakah = compose.onNodeWithText("حركة · 0")
            word.assertIsDisplayed().assertIsSelected()
            letter.assertIsDisplayed().assertIsNotSelected()
            harakah.assertIsDisplayed().assertIsNotSelected()
            letter.performClick().assertIsSelected()
            word.assertIsNotSelected()
            harakah.performClick().assertIsSelected()
            letter.assertIsNotSelected()
            word.performClick().assertIsSelected()

            val page = compose.onNodeWithContentDescription("صفحة ١")
            val bounds = page.fetchSemanticsNode().boundsInRoot
            val context = compose.activity
            val data = com.mohammedsamir.halaqati.quran.dk.DkPack.data(context)
            val dk = data.loadPage(1)
            val ids = com.mohammedsamir.halaqati.quran.dk.DkPack.idsOf(context, 1)
            val pitch = bounds.height / dk.lines.size
            val rects = com.mohammedsamir.halaqati.quran.dk.DkRender.rectsById(ids,
                com.mohammedsamir.halaqati.quran.dk.DkRender.wordRects(dk, bounds.width.toInt().toFloat(), pitch))
            val rect = rects.entries.first { (id, rect) -> !id.endsWith(":end") && rect.right > rect.left && rect.bottom > rect.top }.value
            val point = androidx.compose.ui.geometry.Offset((rect.left + rect.right) / 2f, (rect.top + rect.bottom) / 2f)
            repeat(3) {
                page.performTouchInput { click(point) }
                compose.onNodeWithText("كلمة · 1").assertIsDisplayed()
                page.performTouchInput { click(point) }
                compose.onNodeWithText("كلمة · 0").assertIsDisplayed()
            }
            compose.onNodeWithText("تراجع").performClick()
            compose.onNodeWithText("كلمة · 1").assertIsDisplayed()
            compose.onNodeWithText("إعادة").performClick()
            compose.onNodeWithText("كلمة · 0").assertIsDisplayed()
        } else compose.onNodeWithContentDescription("تلقين، العدد 0").assertIsDisplayed()
        android.util.Log.i("MushafDeviceTest", "closing $label")
        compose.onNodeWithContentDescription("إغلاق المصحف").performClick()
        compose.onNodeWithText("التسميع والتلاوة والتجويد").assertExists()
        compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        android.util.Log.i("MushafDeviceTest", "returned from $label")
    }
}
