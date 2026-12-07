package com.mohammedsamir.halaqati.domain.report.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReportContractV2Test {

    private fun locateGoldenVectorsFile(): File {
        val relative = "docs/superpowers/specs/2026-12-06-report-engine-v2/fixtures/p0-golden-vectors.json"
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (dir != null) {
                val candidate = File(dir, relative)
                if (candidate.isFile) return candidate
                dir = dir?.parentFile
            }
        }
        error("Could not locate $relative from ${System.getProperty("user.dir")}")
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseSnapshot(raw: Map<String, Any?>): ReportSnapshotV2 {
        val periodMap = raw["period"] as Map<String, Any?>
        val sortMap = raw["sortSpec"] as Map<String, Any?>
        val consMap = raw["consistency"] as Map<String, Any?>
        val sources = (raw["sources"] as List<Map<String, Any?>>).map { s ->
            ReportSourceV2(
                source = s["source"] as String,
                required = s["required"] as Boolean,
                state = s["state"] as String,
                complete = s["complete"] as Boolean,
                knownEmpty = s["knownEmpty"] as Boolean,
                truncated = s["truncated"] as Boolean,
                rowCount = (s["rowCount"] as? Number)?.toLong(),
                coverageDigest = s["coverageDigest"] as? String,
                reasonCode = s["reasonCode"] as? String,
                savedAt = s["savedAt"] as? String,
                readAt = s["readAt"] as? String,
                version = s["version"] as? String,
            )
        }
        val warnings = (raw["warnings"] as List<Map<String, Any?>>).map { w ->
            ReportWarningV2(
                code = w["code"] as String,
                severity = w["severity"] as String,
                source = w["source"] as? String,
                hasSource = w.containsKey("source"),
                rowKey = w["rowKey"] as? String,
                hasRowKey = w.containsKey("rowKey"),
                sessionKey = w["sessionKey"] as? String,
                hasSessionKey = w.containsKey("sessionKey"),
            )
        }
        return ReportSnapshotV2(
            schemaVersion = (raw["schemaVersion"] as Number).toInt(),
            contractRevision = (raw["contractRevision"] as Number).toInt(),
            reportType = raw["reportType"] as String,
            engineVersion = raw["engineVersion"] as String,
            metricVersion = raw["metricVersion"] as String,
            mushafVersion = raw["mushafVersion"] as? String,
            permissionEpoch = raw["permissionEpoch"] as String,
            requestKey = raw["requestKey"] as String,
            scopeDigest = raw["scopeDigest"] as String,
            createdAt = raw["createdAt"] as String,
            period = ReportPeriodV2(
                from = periodMap["from"] as String,
                to = periodMap["to"] as String,
                timezone = periodMap["timezone"] as String,
            ),
            rosterMode = raw["rosterMode"] as String,
            sortSpec = ReportSortSpecV2(
                metricId = sortMap["metricId"] as String,
                direction = sortMap["direction"] as String,
                tiePolicy = sortMap["tiePolicy"] as String,
            ),
            sources = sources,
            state = raw["state"] as String,
            pendingLocalEdits = raw["pendingLocalEdits"] as Boolean,
            warnings = warnings,
            rows = raw["rows"] as List<Map<String, Any?>>,
            metrics = raw["metrics"] as Map<String, Any?>,
            payload = raw["payload"] as Map<String, Any?>,
            consistency = ReportConsistencyV2(
                state = consMap["state"] as String,
                method = consMap["method"] as String,
            ),
            contentHash = raw["contentHash"] as String,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun loadBundle(): Map<String, Any?> {
        val text = locateGoldenVectorsFile().readText(Charsets.UTF_8)
        return MinimalJsonParser(text).parse() as Map<String, Any?>
    }

    @Test
    fun all19PositiveFamiliesPassValidationAndMatchNodeSha256() {
        val bundle = loadBundle()
        val positives = bundle["positiveSnapshots"] as Map<String, Any?>
        assertEquals("Expected all 19 report families", 19, positives.size)

        for (type in ReportTypeV2.entries) {
            val rawSnap = positives[type.wireName] as? Map<String, Any?>
                ?: error("Missing positive fixture for ${type.wireName}")
            val snap = parseSnapshot(rawSnap)
            val kotlinHash = ReportCanonicalHasherV2.hashSnapshot(snap)
            assertEquals(
                "Kotlin vs Node SHA-256 mismatch for ${type.wireName}",
                snap.contentHash,
                kotlinHash,
            )
            val validation = ReportSemanticValidatorV2.validateSnapshot(snap)
            assertTrue(
                "Positive snapshot ${type.wireName} failed validation: ${validation.errors}",
                validation.valid,
            )
        }
    }

    @Test
    fun allNegativeCasesAreRejectedBySemanticValidator() {
        val bundle = loadBundle()
        val negatives = bundle["negativeCases"] as List<Map<String, Any?>>
        assertTrue("Expected at least 12 negative cases", negatives.size >= 12)

        for (nc in negatives) {
            val id = nc["id"] as String
            val snap = parseSnapshot(nc["snapshot"] as Map<String, Any?>)
            val validation = ReportSemanticValidatorV2.validateSnapshot(snap)
            assertFalse("Negative case $id unexpectedly passed semantic validation", validation.valid)
        }
    }

    @Test
    fun jcsReferenceArabicEscapingAndUtf16OrderMatchesNode() {
        val bundle = loadBundle()
        val ref = bundle["jcsReference"] as Map<String, Any?>
        val obj = linkedMapOf<String, Any?>(
            "z" to 1L,
            "ب" to "سطر ١\n\"مقتبس\"",
            "nested" to linkedMapOf("b" to true, "a" to null),
            "A" to 2L,
            "أ" to "حلقاتي",
        )
        val canonical = ReportCanonicalHasherV2.canonicalizeJcs(obj)
        assertEquals(ref["canonicalJson"], canonical)
        assertEquals(ref["sha256"], ReportCanonicalHasherV2.sha256Hex(canonical))
    }

    @Test
    fun decimalAndExactLineVectorsMatchNode() {
        val bundle = loadBundle()
        val decimals = bundle["decimalVectors"] as List<Map<String, Any?>>
        for (dv in decimals) {
            assertEquals(
                dv["expected"],
                ReportDecimalRulesV2.normalizeDecimalString(dv["raw"] as String),
            )
        }
        val lines = bundle["lineVectors"] as List<Map<String, Any?>>
        for (lv in lines) {
            assertEquals(
                lv["expected"],
                ReportDecimalRulesV2.exactLinesToCanonicalPages((lv["lines"] as Number).toLong()),
            )
        }
    }

    @Test
    fun operationalMetadataChangesDoNotAlterContentHash() {
        val bundle = loadBundle()
        val positives = bundle["positiveSnapshots"] as Map<String, Any?>
        val base = parseSnapshot(positives["recitation_matrix"] as Map<String, Any?>)
        val mutated = base.copy(
            createdAt = "2026-12-07T09:00:00Z",
            engineVersion = "2.9.9-experimental",
            state = "cached",
            permissionEpoch = "perm-epoch-99",
            consistency = base.consistency.copy(method = "scoped_dependency_revision"),
            sources = base.sources.mapIndexed { idx, s ->
                if (idx == 0) s.copy(state = "cached", savedAt = "2026-12-07T08:00:00Z", readAt = "2026-12-07T08:05:00Z", version = "v2-rev-999")
                else s
            },
            warnings = base.warnings + ReportWarningV2(
                code = "OP_CACHE_AGE",
                severity = "info",
                source = "sessions",
                hasSource = true,
                rowKey = null,
                hasRowKey = true,
                sessionKey = null,
                hasSessionKey = true,
            ),
        )
        assertEquals(
            ReportCanonicalHasherV2.hashSnapshot(base),
            ReportCanonicalHasherV2.hashSnapshot(mutated),
        )

        val semanticChange = base.copy(consistency = base.consistency.copy(state = "conflict"))
        assertNotEquals(
            ReportCanonicalHasherV2.hashSnapshot(base),
            ReportCanonicalHasherV2.hashSnapshot(semanticChange),
        )
    }
}
