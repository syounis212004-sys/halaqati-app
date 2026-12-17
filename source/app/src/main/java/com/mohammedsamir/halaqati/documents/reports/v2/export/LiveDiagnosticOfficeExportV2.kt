package com.mohammedsamir.halaqati.documents.reports.v2.export

/** Generate only watermarked evidence drafts from exactly the canonical preview model. */
internal object LiveDiagnosticOfficeExportV2 {
    fun render(modelJson:String,format:ExportFormatV2,raw:Boolean=false):ExportArtifactResultV2 {
        val plan=DocumentModelP6BridgeV2.adaptLiveDiagnostic(modelJson,visibleOnly=!raw,raw=raw)
        check(!plan.official&&plan.table.provenance.requiresDraftWatermark)
        val artifact=when(format){
            ExportFormatV2.XLSX->XlsxStreamingWriterV2.export(plan.table)
            ExportFormatV2.DOCX->DocxStreamingWriterV2.export(plan.table)
            else->error("UNSUPPORTED_DIAGNOSTIC_FORMAT")
        }
        check(artifact.manifest.includesAllRows&&artifact.manifest.draftWatermarked)
        check(artifact.bytes.isNotEmpty()&&artifact.bytes.size<=32*1024*1024)
        return artifact
    }
}
