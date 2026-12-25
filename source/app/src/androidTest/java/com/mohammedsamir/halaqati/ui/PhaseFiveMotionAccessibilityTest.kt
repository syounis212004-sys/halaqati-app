package com.mohammedsamir.halaqati.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.components.EducationRatingSlider
import com.mohammedsamir.halaqati.ui.components.NourSectionTitle
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.HalaqatiEnterClock
import com.mohammedsamir.halaqati.ui.components.halaqatiEnter
import com.mohammedsamir.halaqati.ui.components.halaqatiSpin
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PhaseFiveMotionAccessibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sectionAndNoticeExposeMeaningfulSemantics() {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Column {
                        NourSectionTitle("عنوان القسم")
                        NourSectionTitle("عنوان الحلقة", entity = com.mohammedsamir.halaqati.ui.theme.Entity.HALAQA)
                        StateNotice("تعذر الحفظ", "error")
                    }
                }
            }
        }
        compose.onNodeWithText("عنوان القسم").assert(SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit))
        compose.onNodeWithText("عنوان الحلقة").assert(SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit))
        compose.onNodeWithText("تعذر الحفظ")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test fun accessibilityRatingCommitsExactlyOnceAndDoesNotInventInitialScore() {
        val commits = mutableListOf<Int>()
        val recorded = mutableStateOf<Int?>(null)
        compose.setContent {
            MaterialTheme {
                EducationRatingSlider("الالتزام", recorded.value, true, {
                    commits.add(it)
                    recorded.value = it
                })
            }
        }
        val slider = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        slider.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "غير مقيّم"))
        compose.runOnIdle { assertTrue(commits.isEmpty()) }
        slider.performSemanticsAction(SemanticsActions.SetProgress) { action -> action(4f) }
        compose.runOnIdle { assertEquals(listOf(4), commits) }
        slider.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "4 من 5"))
    }

    @Test fun reducedMotionMidEntrySettlesAndDoesNotReplay() {
        val reduced = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val opened = remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                HalaqatiEnterClock.screenOpened()
                opened.value = true
            }
            CompositionLocalProvider(LocalReducedMotion provides reduced.value) {
                Box(Modifier.size(80.dp).background(Color.White).testTag("canvas")) {
                    if (opened.value) {
                        Box(Modifier.size(40.dp).halaqatiEnter().background(Color.Black))
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(64)
        compose.runOnUiThread { reduced.value = true }
        compose.mainClock.advanceTimeBy(32)
        compose.mainClock.autoAdvance = true
        fun blackAtCenter(): Boolean {
            val pixels = compose.onNodeWithTag("canvas").captureToImage().toPixelMap()
            return pixels[pixels.width / 4, pixels.height / 4].red < .1f
        }
        assertTrue(blackAtCenter())
        compose.runOnIdle { reduced.value = false }
        compose.mainClock.advanceTimeBy(32)
        assertTrue(blackAtCenter())
    }

    @Test fun idleAndReducedSpinRemainVisible() {
        val reduced = mutableStateOf(true)
        val active = mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalReducedMotion provides reduced.value) {
                Box(Modifier.size(48.dp).halaqatiSpin(active.value).background(Color.Black).testTag("spin"))
            }
        }
        compose.runOnIdle { active.value = true }
        compose.mainClock.advanceTimeBy(240)
        compose.onNodeWithTag("spin").assertExists()
        compose.runOnIdle { active.value = false; reduced.value = false }
        compose.mainClock.advanceTimeBy(240)
        compose.onNodeWithTag("spin").assertExists()
    }
}
