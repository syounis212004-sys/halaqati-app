package com.mohammedsamir.halaqati.data

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CancellationException
import javax.net.ssl.SSLPeerUnverifiedException
import org.junit.Assert.*
import org.junit.Test

class ContestV2ReadFailureTest {
    @Test fun transportAndTemporaryHttpFailuresMayUseSameScopeSnapshot() {
        assertTrue(contestV2AllowsStaleRead(SocketTimeoutException()))
        assertTrue(contestV2AllowsStaleRead(UnknownHostException()))
        for (status in listOf(408, 429, 500, 502, 503, 504)) {
            assertTrue(contestV2AllowsStaleRead(SupabaseException("temporary", status)))
        }
    }

    @Test fun revocationMissingAndUnknownFailuresDoNotExposeCache() {
        for (error in listOf(SupabaseException("auth", 401), SupabaseException("scope", 403),
            SupabaseException("not installed", 404), SupabaseException("denied", 400, "42501"),
            SupabaseException("missing", 400, "PGRST202"))) {
            assertTrue(contestV2RevokesCachedReads(error))
            assertFalse(contestV2AllowsStaleRead(error))
        }
        assertFalse(contestV2AllowsStaleRead(SSLPeerUnverifiedException("certificate")))
        assertFalse(contestV2AllowsStaleRead(CancellationException()))
        assertFalse(contestV2AllowsStaleRead(IllegalStateException("malformed")))
        assertFalse(contestV2AllowsStaleRead(SupabaseException("SQL contract error", 500, "XX000")))
    }
}
