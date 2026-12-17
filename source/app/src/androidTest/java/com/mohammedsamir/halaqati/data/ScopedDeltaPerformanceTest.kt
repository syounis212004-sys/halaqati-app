package com.mohammedsamir.halaqati.data

import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScopedDeltaPerformanceTest {
    @Test fun oneRowChangeInScopedCache() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "synthetic-delta-benchmark.db"
        context.deleteDatabase(name)
        val db = Room.databaseBuilder(context, HalaqatiOfflineDatabase::class.java, name).build()
        try {
            val cache = LocalCache(db)
            val owner = "synthetic-owner"
            val from = "2026-01-01"
            val to = "2026-02-09"
            val fromDay = java.time.LocalDate.parse(from)
            // Ten circles of 50 students over 40 days and five daily opportunities.
            for (circle in 0 until 10) {
                val rows = (0 until 10000).map { i ->
                    val id = "r-$i"
                    val value = JSONObject().put("student", circle * 50 + i / 200)
                        .put("date", fromDay.plusDays((i % 200 / 5).toLong()).toString())
                        .put("prayer", i % 5).put("observed", false)
                    VersionedRow(id, "a".repeat(32), value)
                }
                cache.commitDeltaEntries(owner, "bench-$circle", rows, emptySet(), "initial", from, to, rows.size, true)
            }
            val nanos = mutableListOf<Long>()
            repeat(55) { i ->
                val row = VersionedRow("r-0", (i + 1).toString(16).padStart(32, '0'),
                    JSONObject().put("student", 0).put("date", from).put("prayer", 0).put("observed", i % 2 == 0))
                val start = SystemClock.elapsedRealtimeNanos()
                cache.commitDeltaEntries(owner, "bench-0", listOf(row), emptySet(), "sample-$i", from, to, 10000)
                val elapsed = SystemClock.elapsedRealtimeNanos() - start
                if (i >= 5) nanos.add(elapsed)
            }
            assertEquals("sample-54", cache.deltaCursor(owner, "bench-0", from, to))
            assertEquals("initial", cache.deltaCursor(owner, "bench-9", from, to))
            fun savedRow(circle: Int): JSONObject {
                val entry = requireNotNull(cache.get(owner, "mobile-delta:v1:bench-$circle:row:r-0"))
                return JSONObject(entry)
            }
            val changed = savedRow(0)
            assertEquals(55.toString(16).padStart(32, '0'), changed.getString("version"))
            assertEquals(true, changed.getJSONObject("row").getBoolean("observed"))
            assertEquals(false, savedRow(9).getJSONObject("row").getBoolean("observed"))
            val sorted = nanos.sorted()
            Log.i("HalaqatiPerf", "scope=Room_delta_one_row rows=100000 api=${Build.VERSION.SDK_INT} " +
                "device=${Build.FINGERPRINT} samples_ns=${nanos.joinToString(",")} p50_ns=${sorted[24]} p95_ns=${sorted[47]}")
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
