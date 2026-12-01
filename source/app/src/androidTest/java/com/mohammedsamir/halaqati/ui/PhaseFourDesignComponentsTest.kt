package com.mohammedsamir.halaqati.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PhaseFourDesignComponentsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rtlLargeTextTabsRetainSelectionAndTouchTarget() {
        val selected = mutableStateOf(0)
        compose.setContent {
            val density = LocalDensity.current
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f),
                    LocalLayoutDirection provides LayoutDirection.Rtl, LocalReducedMotion provides true) {
                    Box(Modifier.width(320.dp)) {
                        SegmentedTabs(listOf("الحفظ", "التثبيت", "التجويد"), selected.value, { selected.value = it })
                    }
                }
            }
        }
        compose.onNodeWithText("الحفظ").assertIsDisplayed().assertIsSelected().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("التثبيت").assertIsDisplayed().performClick()
        compose.onNodeWithText("التثبيت").assertIsSelected()
        compose.onNodeWithText("الحفظ").assertIsNotSelected()
        compose.runOnIdle { assertEquals(1, selected.value) }
    }

    @Test fun administrativeStatsRetainCompleteArabicLabelsAtLargeScale() {
        compose.setContent {
            val density = LocalDensity.current
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f),
                    LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.width(248.dp)) {
                        com.mohammedsamir.halaqati.ui.screens.OwnerOrgStats(1, 0, 2, 53)
                    }
                }
            }
        }
        listOf("جمعيات", "مسؤولون", "حلقات", "طلاب", "53").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
    }

    @Test fun packageCardsPreserveClickableAndDisabledContracts() {
        var screenClicks = 0
        var guardianClicks = 0
        compose.setContent {
            MaterialTheme {
                Column {
                    com.mohammedsamir.halaqati.ui.screens.Card(onClick = { screenClicks++ }, shape = RoundedCornerShape(24.dp)) { Text("بطاقة الشاشات") }
                    com.mohammedsamir.halaqati.ui.guardian.Card(onClick = { guardianClicks++ }, enabled = false, shape = RoundedCornerShape(24.dp)) { Text("بطاقة ولي الأمر") }
                }
            }
        }
        compose.onNodeWithText("بطاقة الشاشات").assertIsDisplayed().performClick()
        compose.onNodeWithText("بطاقة ولي الأمر").assertIsDisplayed().assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(1, screenClicks)
            assertEquals(0, guardianClicks)
        }
    }
}
