package com.mohammedsamir.halaqati.documents.reports.v2.preview

import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveDiagnosticJsonTest {
    @Test fun matchesTwoPassCanonicalModelIncludingFutureKeys() {
        val rows = List(1001) { mapOf("id" to it, "text" to "اختبار \"contentHash\"\n🌱") }
        for (model in listOf(mapOf("sections" to rows, "direction" to "rtl"),
            mapOf("additional" to null, "sections" to rows), emptyMap())) {
            val hash = ReportCanonicalHasherV2.sha256Hex("live-diagnostic-v1:" +
                ReportCanonicalHasherV2.canonicalizeJcs(model))
            assertEquals(ReportCanonicalHasherV2.canonicalizeJcs(model + ("contentHash" to hash)),
                liveDiagnosticJson(model))
        }
    }
}
