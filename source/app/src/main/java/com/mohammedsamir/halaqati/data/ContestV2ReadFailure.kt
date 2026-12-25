package com.mohammedsamir.halaqati.data

import java.io.EOFException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Do not interpret an unfamiliar response as "offline" or retain data through an access rejection. */
internal fun contestV2RevokesCachedReads(error: SupabaseException): Boolean =
    error.status == 401 || error.status == 403 || error.sqlState == "42501" ||
        RpcAvailability.isMissing(error.status, error.sqlState, error.message)

internal fun contestV2AllowsStaleRead(error: Throwable): Boolean = when (error) {
    is SupabaseException -> !contestV2RevokesCachedReads(error) && error.sqlState == null &&
        error.status in setOf(408, 429, 500, 502, 503, 504)
    is SocketException, is SocketTimeoutException, is UnknownHostException, is EOFException -> true
    else -> false
}
