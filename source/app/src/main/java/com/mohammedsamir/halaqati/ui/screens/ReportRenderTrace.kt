package com.mohammedsamir.halaqati.ui.screens

import android.os.Build
import android.os.Trace
import java.util.concurrent.atomic.AtomicInteger

private val reportTraceCookie = AtomicInteger()

/** Async slices can cross coroutines and threads. Labels must never contain report data. */
internal suspend fun <T> traceReportStage(stage: String, block: suspend () -> T): T {
    if (Build.VERSION.SDK_INT < 29 || !Trace.isEnabled()) return block()
    val cookie = reportTraceCookie.incrementAndGet()
    val name = "ReportStudio.$stage"
    Trace.beginAsyncSection(name, cookie)
    return try { block() } finally { Trace.endAsyncSection(name, cookie) }
}
