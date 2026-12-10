package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.domain.report.v2.MinimalJsonParser
import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Independently canonicalize the same pinned StyleConfig and resolved identities on Kotlin. */
class PremiumStyleParityTest {
    @Test fun fullCanonicalStyleAndResolvedHashesMatchNode() {
        val path = checkNotNull(System.getenv("PREMIUM_STYLE_VECTORS"))
        val vectors = MinimalJsonParser(File(path).readText()).parse() as List<*>
        assertEquals(5, vectors.size)
        val digests = mutableSetOf<String>()
        for (entry in vectors) {
            val v = entry as Map<*, *>
            val canonical = ReportCanonicalHasherV2.canonicalizeJcs(v["value"])
            assertEquals(v["canonical"], canonical)
            val digest = ReportCanonicalHasherV2.sha256Hex(canonical)
            assertEquals(v["sha256"], digest)
            assertEquals(64, digest.length)
            digests.add(digest)
        }
        assertEquals(vectors.size, digests.size)
    }
}
