package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.documents.reports.v2.export.DocumentModelP6BridgeV2

/** Existing synthetic tests now exercise the same typed conversion compiled into Android. */
internal object SyntheticP6Bridge {
    fun adapt(model:Map<String,Any?>, snapshot:Map<String,Any?>) =
        DocumentModelP6BridgeV2.adaptSynthetic(model,snapshot)
}
