package com.mohammedsamir.halaqati.reportstudio

import android.content.Context
import android.net.Uri
import com.mohammedsamir.halaqati.domain.report.v2.MinimalJsonParser
import com.mohammedsamir.halaqati.reportspike.integration.SyntheticP6Bridge
import com.mohammedsamir.halaqati.documents.reports.v2.export.DocxStreamingWriterV2
import com.mohammedsamir.halaqati.documents.reports.v2.export.XlsxStreamingWriterV2

internal data class StudioExportRequest(val family:String,val format:String)

/** Debug fixtures only, no account tokens, database or official export. */
internal object StudioFixtureExport {
    @Suppress("UNCHECKED_CAST")
    private fun read(context:Context,path:String):Map<String,Any?> {
        val raw=context.assets.open("report-studio/"+path).bufferedReader(Charsets.UTF_8).use{it.readText()}
        return MinimalJsonParser(raw).parse() as Map<String,Any?>
    }
    @Suppress("UNCHECKED_CAST")
    fun bytes(context:Context,request:StudioExportRequest):ByteArray {
        require(request.family!="guardian"&&request.format in setOf("xlsx","docx"))
        val models=read(context,"models.json")
        val snapshots=read(context,"snapshots.json")
        val model=models[request.family] as Map<String,Any?>
        val snapshot=snapshots[request.family] as Map<String,Any?>
        val plan=SyntheticP6Bridge.adapt(model,snapshot)
        require(!plan.official&&plan.table.provenance.requiresDraftWatermark)
        val artifact=if(request.format=="xlsx")XlsxStreamingWriterV2.export(plan.table) else DocxStreamingWriterV2.export(plan.table)
        require(artifact.manifest.includesAllRows&&artifact.bytes.size in 4..(32*1024*1024))
        require(artifact.bytes[0]==0x50.toByte()&&artifact.bytes[1]==0x4b.toByte())
        return artifact.bytes
    }
    fun write(context:Context,request:StudioExportRequest,uri:Uri) {
        require(uri.scheme=="content")
        val bytes=bytes(context,request)
        val out=checkNotNull(context.contentResolver.openOutputStream(uri,"w"))
        out.use{it.write(bytes);it.flush()}
    }
}
