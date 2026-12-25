package com.mohammedsamir.halaqati.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mohammedsamir.halaqati.model.UserSession
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountRequestScopeDeviceTest {
    @Test fun pendingGuardianLinkCannotCrossSessionBoundary() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val name = "guardian_scope_fixture"
        val store = SecureSessionStore(context, name)
        val api = SupabaseApi(store)
        val pending = com.mohammedsamir.halaqati.model.Profile(
            id = "guardian-a", fullName = "synthetic guardian",
            role = com.mohammedsamir.halaqati.model.UserRole.GUARDIAN,
            requestedRole = com.mohammedsamir.halaqati.model.UserRole.GUARDIAN,
            approvalStatus = "pending", active = false,
        )
        val a = UserSession("synthetic-token-a", "synthetic-refresh-a", pending.id)
        val b = UserSession("synthetic-token-b", "synthetic-refresh-b", "guardian-b")
        val link = "rc_request_guardian_link"
        try {
            store.clear()
            store.save(a)
            assertTrue(AccountAccessPolicy.allowsPendingGuardianLinkRpc(link, a.userId, pending))
            assertFalse(AccountAccessPolicy.allowsOperational(pending))
            api.withExpectedAccount(a.userId) {
                assertEquals(a.accessToken, api.currentAccessToken())
                store.save(b)
                // Real production API entrypoint must cancel before any HTTP connection.
                // Never send synthetic credentials to a live endpoint.
                val switched = runCatching { api.rpc(link) }.exceptionOrNull()
                assertTrue(switched is CancellationException)
                store.clear()
                val loggedOut = runCatching { api.rpc(link) }.exceptionOrNull()
                assertTrue(loggedOut is CancellationException)
            }
        } finally {
            store.clear()
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun oldOutboxCannotUseNewAccountOrLoggedOutSession() {
        // Tink needs a real application context; a separate file isolates synthetic sessions.
        val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val preferenceName = "halaqati_scope_fixture"
        val store = SecureSessionStore(context, preferenceName)
        val api = SupabaseApi(store)
        val a = UserSession("synthetic-token-a", "synthetic-refresh-a", "account-a")
        val b = UserSession("synthetic-token-b", "synthetic-refresh-b", "account-b")
        try {
            store.clear()
            store.save(a)
            api.withExpectedAccount(a.userId) {
                assertEquals(a.accessToken, api.currentAccessToken())
                store.save(b)
                val switched = runCatching { api.rpc("test_must_not_be_sent") }.exceptionOrNull()
                assertTrue("Request must cancel before network I/O", switched is CancellationException)
                assertFalse(store.saveIfCurrent(a, a.copy(accessToken = "late-a")))
                assertEquals(b, store.load())
                store.clear()
                val loggedOut = runCatching { api.rpc("test_must_not_be_sent") }.exceptionOrNull()
                assertTrue("Logged-out request must cancel before network I/O", loggedOut is CancellationException)
                assertFalse(store.saveIfCurrent(a, a.copy(accessToken = "late-a")))
            }
            store.save(b)
            api.withExpectedAccount(b.userId) {
                assertEquals(b.accessToken, api.currentAccessToken())
                val next = b.copy(accessToken = "refreshed-b")
                assertTrue(store.saveIfCurrent(b, next))
                assertEquals(next, store.load())
                val cleared = mutableListOf<String>()
                api.onRevoked = { cleared.add(it) }
                api.revoke(a)
                api.revoke(b)
                assertEquals(next, store.load())
                assertTrue(cleared.isEmpty())
                api.revoke(next)
                api.revoke(next)
                assertEquals(listOf(next.userId), cleared)
                assertEquals(null, store.load())
                assertFalse(store.saveIfCurrent(next, b))
            }
        } finally {
            store.clear()
            context.deleteSharedPreferences(preferenceName)
        }
    }
}
