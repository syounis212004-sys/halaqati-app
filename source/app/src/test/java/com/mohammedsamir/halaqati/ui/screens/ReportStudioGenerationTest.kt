package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ReportStudioGenerationTest {
    @get:Rule val compose = createComposeRule()

    // IO/Default resume viewModelScope via Android's paused main looper, outside the Compose clock.
    private fun awaitGeneration(done: () -> Boolean) {
        compose.waitUntil(10_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.waitForIdle()
            done()
        }
    }

    @Test fun settingsAndEditsNeverEnterReadBuildOrWebViewBeforeClick() {
        val request = mutableStateOf(StudioGenerationRequest("test", "scope", "test", "2026-12-01", "2026-12-31",
            ReportTypeV2.SUMMARY_COMPACT, 0, 0L, null, "all", "all"))
        val reads = AtomicInteger()
        val builds = AtomicInteger()
        val previewHosts = AtomicInteger()
        compose.setContent {
            val input = request.value
            Column(Modifier.verticalScroll(rememberScrollState())) {
                StudioReportSetup(input, valid = { true }, read = {
                    reads.incrementAndGet()
                    LiveReportDraft(input.account, input.scope, input.from, input.to, input.type,
                        0L, emptyList(), "test", UserRole.TEACHER, input.epoch)
                }, build = { _, _ -> builds.incrementAndGet(); "{}" }) { _, _, _, _ ->
                    // Replace the only entry to the WebView host with a counting factory.
                    DisposableEffect(Unit) {
                        previewHosts.incrementAndGet()
                        onDispose { }
                    }
                }
            }
        }
        fun assertCounts(n: Int) {
            compose.runOnIdle {
                assertEquals(n, reads.get())
                assertEquals(n, builds.get())
                assertEquals(n, previewHosts.get())
            }
        }
        assertCounts(0)
        compose.onNodeWithTag("StudioDesignOptions").assertExists()
        compose.onNodeWithTag("StudioContentOptions").assertExists()
        compose.onNodeWithText("كثافة عالية").assertDoesNotExist()
        compose.onNodeWithTag("StudioPageOptions").performScrollTo().performClick()
        assertCounts(0)
        compose.onNodeWithText("كثافة عالية").performScrollTo().performClick()
        assertCounts(0)
        compose.onNodeWithTag("StudioPageOptions").performScrollTo().performClick()
        compose.onNodeWithText("كثافة عالية").assertDoesNotExist()
        compose.runOnIdle { request.value = request.value.copy(from = "2026-12-02", type = ReportTypeV2.MONTHLY) }
        assertCounts(0)
        compose.onNodeWithTag("StudioGenerate").performScrollTo().performClick()
        awaitGeneration { previewHosts.get() == 1 }
        assertCounts(1)
        compose.runOnIdle { request.value = request.value.copy(epoch = 1L) }
        compose.onNodeWithTag("StudioGenerate").assertExists()
        assertCounts(1)
    }

    @Test fun duplicateClicksAndCancellationCannotPublishAnOldModel() {
        val input = StudioGenerationRequest("test", "scope", "test", "2026-12-01", "2026-12-31",
            ReportTypeV2.SUMMARY_COMPACT, 0, 0L, null, "all", "all")
        val settings = StudioSettings(input, com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2(),
            LivePremiumStyle(), false, false, true, true)
        val controller = ReportGenerationViewModel()
        val reads = AtomicInteger()
        val builds = AtomicInteger()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        fun start() = controller.generate(settings, read = {
            reads.incrementAndGet()
            release.await()
            LiveReportDraft(input.account, input.scope, input.from, input.to, input.type,
                0L, emptyList(), "test", UserRole.TEACHER, input.epoch)
        }, build = { builds.incrementAndGet(); "{}" }, valid = { true })
        compose.setContent { }
        compose.runOnIdle { start(); start() }
        awaitGeneration { reads.get() == 1 }
        compose.runOnIdle {
            assertEquals(Generation.Loading, controller.stateFor(settings))
            controller.reset()
            release.complete(Unit)
            start()
        }
        awaitGeneration { controller.stateFor(settings) is Generation.Ready }
        compose.runOnIdle {
            assertEquals(2, reads.get())
            assertEquals(1, builds.get())
            val edited = settings.copy(compact = true)
            assertEquals(Generation.Editing, controller.stateFor(edited))
            controller.attach(edited)
            assertEquals(Generation.Editing, controller.stateFor(settings))
        }
    }

    @Test fun reuseRequiresTheSameRequestAndFreshVerification() {
        compose.setContent { }
        val request = StudioGenerationRequest("account","scope","test","2026-12-01","2026-12-31",
            ReportTypeV2.SUMMARY_COMPACT,0,0L,null,"all","all")
        val settings = StudioSettings(request,com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2(),
            LivePremiumStyle(),false,false,true,true)
        val controller = ReportGenerationViewModel()
        val reads = AtomicInteger()
        val checks = AtomicInteger()
        val builds = AtomicInteger()
        fun run(next: StudioSettings, authorized: Boolean = true) {
            compose.runOnIdle {
                controller.edit()
                controller.attach(next)
                controller.generate(next, read = {
                    reads.incrementAndGet()
                    LiveReportDraft(request.account,request.scope,request.from,request.to,request.type,
                        0L,emptyList(),"test",UserRole.TEACHER,request.epoch)
                }, build = { builds.incrementAndGet(); "{}" }, valid = { true },
                    revalidate = { checks.incrementAndGet(); authorized })
            }
            awaitGeneration { controller.stateFor(next) != Generation.Loading }
            val state = controller.stateFor(next)
            if (authorized) check(state is Generation.Ready) else assertEquals(Generation.Failed,state)
        }
        run(settings)
        run(settings.copy(landscape=false))
        assertEquals(1, builds.get())
        run(settings.copy(columns=settings.columns.copy(includeDetails=true)))
        assertEquals(2, builds.get())
        assertEquals(1, reads.get())
        run(settings, authorized=false)
        assertEquals(3, checks.get())
        assertEquals(2, builds.get())
        run(settings)
        run(settings.copy(request=request.copy(refresh=1)))
        assertEquals(3, reads.get())
        assertEquals(3, checks.get())
    }

    @Test fun reopeningSameRequestReusesOnlyAfterFreshVerification() {
        compose.setContent { }
        val input = StudioGenerationRequest("account","scope","test","2026-12-01","2026-12-31",
            ReportTypeV2.MONTHLY,0,0L,null,"all","all")
        val settings = StudioSettings(input,com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2(),
            LivePremiumStyle(),false,false,true,true)
        var controller = ReportGenerationViewModel()
        val shared = ReportReuseCache()
        val reads = AtomicInteger()
        val checks = AtomicInteger()
        val builds = AtomicInteger()
        fun run(next: StudioSettings, authorized: Boolean = true) {
            compose.runOnIdle {
                controller.attach(next, shared)
                controller.generate(next, read = {
                    reads.incrementAndGet()
                    LiveReportDraft(input.account,input.scope,input.from,input.to,input.type,
                        0L,emptyList(),"test",UserRole.TEACHER,input.epoch)
                }, build = { builds.incrementAndGet(); "{}" }, valid = { true },
                    revalidate = { checks.incrementAndGet(); authorized })
            }
            awaitGeneration { controller.stateFor(next) != Generation.Loading }
        }
        run(settings)
        val original = controller.stateFor(settings) as Generation.Ready
        compose.runOnIdle { controller.detach(false); controller = ReportGenerationViewModel() }
        run(settings)
        org.junit.Assert.assertSame(original, controller.stateFor(settings))
        assertEquals(1, reads.get())
        assertEquals(1, builds.get())
        assertEquals(1, checks.get())
        compose.runOnIdle { controller.detach(false) }
        run(settings, authorized=false)
        assertEquals(Generation.Failed, controller.stateFor(settings))
        assertEquals(2, checks.get())
        run(settings)
        assertEquals(2, reads.get())
        assertEquals(2, builds.get())
        compose.runOnIdle { controller.reset() }
        run(settings)
        assertEquals(3, reads.get())
    }
}
