package com.mohammedsamir.halaqati.domain.report.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class ReportContractV2Test {

    companion object {
        @Volatile
        private var cachedGoldenVectorsFile: File? = null
    }

    private fun locateGoldenVectorsFile(): File {
        cachedGoldenVectorsFile?.takeIf { it.isFile && it.length() > 0L }?.let { return it }

        val candidateRelatives = listOf(
            "docs/superpowers/specs/2026-12-06-report-engine-v2/fixtures/p0-golden-vectors.json",
            "out/p0-sandbox/p0-golden-vectors.json",
        )
        val startDir = File(System.getProperty("user.dir") ?: ".").absoluteFile

        // 1. Check for a pre-generated golden vectors file on disk
        var dir: File? = startDir
        repeat(6) {
            if (dir != null) {
                for (rel in candidateRelatives) {
                    val candidate = File(dir, rel)
                    if (candidate.isFile && candidate.length() > 0L) {
                        cachedGoldenVectorsFile = candidate
                        return candidate
                    }
                }
                dir = dir?.parentFile
            }
        }

        // 2. Automatic Node.js fallback: generate golden vectors via verify-p0.mjs into a temp file
        var scriptDir: File? = startDir
        var verifyScript: File? = null
        var repoRoot: File? = null
        repeat(6) {
            if (scriptDir != null && verifyScript == null) {
                val candidate = File(scriptDir, "report-engine-v2-sandbox/node/verify-p0.mjs")
                if (candidate.isFile) {
                    verifyScript = candidate
                    repoRoot = scriptDir
                }
                scriptDir = scriptDir?.parentFile
            }
        }

        val script = verifyScript ?: error(
            "Could not locate p0-golden-vectors.json or report-engine-v2-sandbox/node/verify-p0.mjs from ${System.getProperty("user.dir")}"
        )

        val tmpFile = File.createTempFile("p0-golden-vectors-", ".json").apply {
            deleteOnExit()
        }
        val proc = ProcessBuilder("node", script.absolutePath, tmpFile.absolutePath)
            .directory(repoRoot)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val exitCode = proc.waitFor()
        check(exitCode == 0 && tmpFile.isFile && tmpFile.length() > 0L) {
            "Node.js fallback `node ${script.absolutePath} ${tmpFile.absolutePath}` failed (exit=$exitCode): $output"
        }

        cachedGoldenVectorsFile = tmpFile
        return tmpFile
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

    private fun assertThrowsIllegalArgument(label: String, block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException for $label")
        } catch (_: IllegalArgumentException) {
            // expected
        }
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

    @Suppress("UNCHECKED_CAST")
    @Test
    fun canonicalRequestKeyVectorsMatchNode() {
        val bundle = loadBundle()
        val vectors = bundle["requestKeyVectors"] as List<Map<String, Any?>>
        assertTrue("Expected at least 5 requestKeyVectors", vectors.size >= 5)

        val computed = mutableMapOf<String, String>()
        for (v in vectors) {
            val id = v["id"] as String
            val expectedKey = v["expectedRequestKey"] as String
            val reqMap = v["request"] as Map<String, Any?>
            val periodMap = reqMap["period"] as Map<String, Any?>
            val sortMap = reqMap["sortSpec"] as Map<String, Any?>
            val request = ReportRequestV2(
                reportType = ReportTypeV2.fromWire(reqMap["reportType"] as String)
                    ?: error("Unknown reportType"),
                scopeDigest = reqMap["scopeDigest"] as String,
                period = ReportPeriodV2(
                    from = periodMap["from"] as String,
                    to = periodMap["to"] as String,
                    timezone = periodMap["timezone"] as String,
                ),
                rosterMode = reqMap["rosterMode"] as String,
                sortSpec = ReportSortSpecV2(
                    metricId = sortMap["metricId"] as String,
                    direction = sortMap["direction"] as String,
                    tiePolicy = sortMap["tiePolicy"] as String,
                ),
                metricVersion = reqMap["metricVersion"] as String,
                filters = (reqMap["filters"] as? Map<String, Any?>).orEmpty(),
            )
            val got = ReportCanonicalHasherV2.canonicalRequestKey(request)
            assertEquals("canonicalRequestKey mismatch for $id", expectedKey, got)
            computed[id] = got
        }

        assertEquals(computed["basic"], computed["reordered_filters"])
        assertNotEquals(computed["basic"], computed["nested_arabic_filters"])
        assertNotEquals(computed["basic"], computed["different_period"])
        assertNotEquals(computed["basic"], computed["different_roster_mode"])
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun jcsEdgeVectorsUtf16AbsentVsNullAndArabicMatchNode() {
        val bundle = loadBundle()
        val vectors = bundle["jcsEdgeVectors"] as List<Map<String, Any?>>
        assertTrue("Expected at least 4 jcsEdgeVectors", vectors.size >= 4)

        val hashes = mutableMapOf<String, String>()
        for (v in vectors) {
            val id = v["id"] as String
            val input = v["input"]
            val expectedCanonical = v["canonicalJson"] as String
            val expectedSha = v["sha256"] as String
            val gotCanonical = ReportCanonicalHasherV2.canonicalizeJcs(input)
            val gotSha = ReportCanonicalHasherV2.sha256Hex(gotCanonical)
            assertEquals("JCS canonical mismatch for $id", expectedCanonical, gotCanonical)
            assertEquals("JCS SHA-256 mismatch for $id", expectedSha, gotSha)
            hashes[id] = gotSha
        }
        assertNotEquals(hashes["absent_optional_property"], hashes["explicit_null_property"])
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun arrayPermutationInvarianceAndRowOrderSensitivityMatchNode() {
        val bundle = loadBundle()
        val perm = bundle["arrayPermutationInvariance"] as Map<String, Any?>
        val baseSnap = parseSnapshot(perm["baseSnapshot"] as Map<String, Any?>)
        val permutedSnap = parseSnapshot(perm["permutedSnapshot"] as Map<String, Any?>)
        val swappedRowsSnap = parseSnapshot(perm["swappedRowsSnapshot"] as Map<String, Any?>)

        val baseHash = ReportCanonicalHasherV2.hashSnapshot(baseSnap)
        val permutedHash = ReportCanonicalHasherV2.hashSnapshot(permutedSnap)
        val swappedRowsHash = ReportCanonicalHasherV2.hashSnapshot(swappedRowsSnap)

        assertEquals(perm["baseHash"], baseHash)
        assertEquals(perm["permutedHash"], permutedHash)
        assertEquals(perm["swappedRowsHash"], swappedRowsHash)
        assertEquals("Unordered array shuffle must preserve contentHash", baseHash, permutedHash)
        assertNotEquals("Semantic row reordering must change contentHash", baseHash, swappedRowsHash)

        assertTrue(ReportSemanticValidatorV2.validateSnapshot(baseSnap).valid)
        assertTrue(ReportSemanticValidatorV2.validateSnapshot(permutedSnap).valid)
        assertTrue(ReportSemanticValidatorV2.validateSnapshot(swappedRowsSnap).valid)
    }

    @Test
    fun restrictedJcsAndDecimalRejectionsEnforced() {
        assertThrowsIllegalArgument("unpaired high surrogate eof") { ReportCanonicalHasherV2.canonicalizeJcs("\uD800") }
        assertThrowsIllegalArgument("unpaired high surrogate + ascii") { ReportCanonicalHasherV2.canonicalizeJcs("\uD800a") }
        assertThrowsIllegalArgument("unpaired low surrogate") { ReportCanonicalHasherV2.canonicalizeJcs("\uDC00") }
        assertThrowsIllegalArgument("unpaired surrogate key") { ReportCanonicalHasherV2.canonicalizeJcs(mapOf("\uD800" to "bad")) }
        assertThrowsIllegalArgument("binary float") { ReportCanonicalHasherV2.canonicalizeJcs(1.5) }
        assertThrowsIllegalArgument("unsafe positive int") { ReportCanonicalHasherV2.canonicalizeJcs(9007199254740992L) }
        assertThrowsIllegalArgument("unsafe negative int") { ReportCanonicalHasherV2.canonicalizeJcs(-9007199254740992L) }
        assertThrowsIllegalArgument("scientific notation lower") { ReportDecimalRulesV2.normalizeDecimalString("1e5") }
        assertThrowsIllegalArgument("scientific notation upper") { ReportDecimalRulesV2.normalizeDecimalString("1E-3") }
        assertThrowsIllegalArgument("leading plus") { ReportDecimalRulesV2.normalizeDecimalString("+5") }
    }
}
