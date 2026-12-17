package com.mohammedsamir.halaqati.documents.reports.v2.preview

import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2

/** The digest is over the unsigned object. Its hex value is already safe JSON string content.
 * Avoid walking every nested cell twice when contentHash is the first key in JCS order. */
internal fun liveDiagnosticJson(model: Map<String, Any?>): String {
    require("contentHash" !in model)
    val unsigned = ReportCanonicalHasherV2.canonicalizeJcs(model)
    val hash = ReportCanonicalHasherV2.sha256Hex("live-diagnostic-v1:$unsigned")
    if (model.isEmpty() || model.keys.any { it <= "contentHash" }) {
        return ReportCanonicalHasherV2.canonicalizeJcs(model + ("contentHash" to hash))
    }
    return buildString(unsigned.length + 81) {
        append("{\"contentHash\":\"").append(hash).append("\",")
        append(unsigned, 1, unsigned.length)
    }
}
