package com.mohammedsamir.halaqati.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class LargeCacheRegressionTest {
    @Test fun readsExistingOversizedRowsWithoutLosingUnicodeOrAccountScope() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, HalaqatiOfflineDatabase::class.java).build()
        try {
            val cache = LocalCache(db)
            val payload = "{\"history\":\"" + "حفظ🙂abcd".repeat(350_000) + "\"}"
            val saved = Instant.parse("2026-12-01T12:00:00Z")
            cache.put("owner-a", "plans:recitations", payload, saved)
            assertEquals(payload, cache.get("owner-a", "plans:recitations"))
            assertEquals(saved.toEpochMilli(), db.cache().get("owner-a", "plans:recitations")?.savedAt)
            assertNull(cache.get("owner-b", "plans:recitations"))
            cache.put("owner-a", "plans:small", "{}", saved)
            assertEquals("{}", cache.get("owner-a", "plans:small"))
            assertEquals(saved.toEpochMilli(), cache.savedAt("owner-a", "plans:small"))
            assertNull(cache.savedAt("owner-b", "plans:small"))
            assertNull(cache.get("owner-a", "plans:small", java.time.Duration.ofMinutes(1), saved.plusSeconds(120)))
            val boundary = "🙂".repeat(65536)
            cache.put("owner-a", "plans:boundary", boundary, saved)
            assertEquals(boundary, cache.get("owner-a", "plans:boundary"))
            cache.put("owner-a", "plans:boundary", "{}", saved.plusSeconds(1))
            assertEquals("{}", cache.get("owner-a", "plans:boundary"))
            assertEquals(saved.plusSeconds(1).toEpochMilli(), cache.savedAt("owner-a", "plans:boundary"))
            cache.invalidate("owner-a", "plans:recitations")
            assertNull(cache.get("owner-a", "plans:recitations"))
            assertEquals("{}", cache.get("owner-a", "plans:small"))
        } finally {
            db.close()
        }
    }
}
