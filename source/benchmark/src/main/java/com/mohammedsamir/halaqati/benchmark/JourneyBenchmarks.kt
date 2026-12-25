package com.mohammedsamir.halaqati.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PACKAGE = "com.mohammedsamir.halaqati"

/** Required route: fail instead of collecting measurements on the wrong screen. */
private fun MacrobenchmarkScope.tapText(text: String) {
    checkNotNull(device.wait(Until.findObject(By.text(text)), 5_000)) { "Required route missing: $text" }.click()
    device.waitForIdle()
}

private fun MacrobenchmarkScope.scrollMain() {
    val list = checkNotNull(device.wait(Until.findObject(By.scrollable(true)), 5_000)) { "Required scrollable content missing" }
    list.setGestureMargin(device.displayWidth / 5)
    repeat(2) { list.fling(Direction.DOWN); device.waitForIdle() }
    list.fling(Direction.UP)
}

private fun fixtureRole(): String = checkNotNull(InstrumentationRegistry.getArguments().getString("halaqatiRole")) {
    "Set halaqatiRole to admin, supervisor, teacher or guardian on a logged-in test fixture"
}.lowercase().also { require(it in setOf("admin", "supervisor", "teacher", "guardian")) }

private fun requireRole(vararg allowed: String) {
    val role = fixtureRole()
    assumeTrue("Journey not applicable to fixture role $role", role in allowed)
}

private fun MacrobenchmarkScope.openDrawerRoute(label: String) { tapText("المزيد"); tapText(label) }

/**
 * RC17 journey benchmarks (FrameTimingMetric = jank). Run on a logged-in device/emulator:
 *   ./gradlew -PincludeBenchmark=true :benchmark:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.halaqatiRole=teacher
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class JourneyBenchmarks {
    @get:Rule val rule = MacrobenchmarkRule()

    private fun journey(iterations: Int = 5, block: MacrobenchmarkScope.() -> Unit) = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = StartupMode.WARM,
        iterations = iterations,
        setupBlock = { pressHome(); startActivityAndWait() },
        measureBlock = block,
    )

    @Test fun homeScroll() { fixtureRole(); journey { scrollMain() } }
    @Test fun homeToStudentsScroll() {
        requireRole("admin", "supervisor", "teacher")
        journey { openDrawerRoute(if (fixtureRole() == "teacher") "طلابي" else "الطلاب"); scrollMain(); tapText("الرئيسية") }
    }
    @Test fun sessionsTab() {
        requireRole("admin", "supervisor", "teacher")
        val role = fixtureRole()
        journey { if (role == "supervisor") openDrawerRoute("الجلسات اليومية") else tapText("الجلسات"); scrollMain(); tapText("الرئيسية") }
    }
    @Test fun guardianChildren() {
        requireRole("guardian")
        journey { tapText("أبنائي"); scrollMain(); tapText("الإنجازات"); tapText("الرئيسية") }
    }
    @Test fun reportsScroll() { fixtureRole(); journey { openDrawerRoute("التقارير"); scrollMain() } }
}

/** Generates a real baseline profile from the critical journeys (replaces the hand-written class list). */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test fun generate() {
        val role = fixtureRole()
        rule.collect(packageName = PACKAGE) {
            pressHome(); startActivityAndWait()
            scrollMain()
            if (role == "guardian") {
                tapText("أبنائي"); scrollMain(); tapText("الإنجازات"); scrollMain()
            } else {
                openDrawerRoute(if (fixtureRole() == "teacher") "طلابي" else "الطلاب"); scrollMain(); tapText("الرئيسية")
                if (role == "supervisor") openDrawerRoute("الجلسات اليومية") else tapText("الجلسات")
                scrollMain()
            }
            tapText("الرئيسية")
        }
    }
}
