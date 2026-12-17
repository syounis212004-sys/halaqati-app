package com.mohammedsamir.halaqati.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.components.GoldenBottomBar
import com.mohammedsamir.halaqati.ui.navigation.AppDestination
import com.mohammedsamir.halaqati.ui.navigation.returnToHome
import com.mohammedsamir.halaqati.ui.screens.OrgSummaryRules
import com.mohammedsamir.halaqati.ui.screens.awardPayloadMatches
import com.mohammedsamir.halaqati.ui.screens.awardNum
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class OrgHomeRegressionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun retiredAssociationDoesNotCountAndIndependentHalaqatAreSeparate() {
        val retired = JSONObject().put("id", "old").put("retired_at", "2026-12-01T10:00:00Z")
        val live = JSONObject().put("id", "live").put("retired_at", JSONObject.NULL)
        assertEquals(0, OrgSummaryRules.associations(listOf(retired)))
        assertEquals(1, OrgSummaryRules.associations(listOf(retired, live)))
        val independent = JSONObject().put("association_id", JSONObject.NULL).put("active", true)
        val attached = JSONObject().put("association_id", "live").put("active", true)
        val inactive = JSONObject().put("association_id", JSONObject.NULL).put("active", false)
        assertEquals(2, OrgSummaryRules.independentHalaqat(listOf(independent, independent, attached, inactive)))
        assertEquals(2, OrgSummaryRules.centers(listOf(independent, attached, inactive)))
        assertNull(OrgSummaryRules.associations(List(100) { live }))
    }

    @Test fun legacyAwardPayloadCannotCrossMonthOrScope() {
        val result = JSONObject().put("month", "2026-11-01").put("scope", "halaqa")
        org.junit.Assert.assertTrue(awardPayloadMatches(result, "2026-11", "halaqa"))
        org.junit.Assert.assertFalse(awardPayloadMatches(result, "2026-10", "halaqa"))
        org.junit.Assert.assertFalse(awardPayloadMatches(result, "2026-11", "category"))
        assertEquals("—", awardNum(Double.NaN))
    }

    @Test fun draftGuardCancelsOrConfirmsAndBlocksWhileSaving() {
        val guard = com.mohammedsamir.halaqati.ui.navigation.DraftExitGuard()
        val key = Any()
        var moves = 0
        guard.register(key,true,false)
        guard.request { moves++ }
        assertEquals(0,moves)
        guard.cancel()
        assertEquals(0,moves)
        guard.request { moves++ }
        guard.confirm()
        assertEquals(1,moves)
        guard.register(key,true,true)
        guard.request { moves++ }
        assertEquals(1,moves)
        org.junit.Assert.assertTrue(guard.savingNotice)
        guard.cancel()
        guard.unregister(key)
        guard.request { moves++ }
        assertEquals(2,moves)
    }

    @Test fun bottomHomeReturnsFromAwardsAndOrgWithoutDrawer() {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val nav = rememberNavController()
                    Column {
                        NavHost(navController = nav, startDestination = "home", modifier = androidx.compose.ui.Modifier.weight(1f)) {
                            composable("home") {
                                Column {
                                    Text("لوحة البداية")
                                    Button(onClick = { nav.navigate("org") }) { Text("افتح الهيكل") }
                                    Button(onClick = { nav.navigate("awards") }) { Text("افتح التكريم") }
                                }
                            }
                            composable("org") { Text("الهيكل التجريبي") }
                            composable("awards") { Text("التكريم التجريبي") }
                        }
                        val entry = nav.currentBackStackEntryAsState()
                        GoldenBottomBar(UserRole.ADMIN, entry.value?.destination?.route ?: "home", false,
                            onNavigate = { if (it == AppDestination.Home) nav.returnToHome() }, onMore = {})
                    }
                }
            }
        }
        compose.onNodeWithText("افتح الهيكل").performClick()
        compose.onNodeWithText("الهيكل التجريبي").assertIsDisplayed()
        compose.onNodeWithText("الرئيسية").performClick()
        compose.onNodeWithText("لوحة البداية").assertIsDisplayed()
        compose.onNodeWithText("افتح التكريم").performClick()
        compose.onNodeWithText("التكريم التجريبي").assertIsDisplayed()
        compose.onNodeWithText("الرئيسية").performClick()
        compose.onNodeWithText("لوحة البداية").assertIsDisplayed()
    }
}
