package com.mohammedsamir.halaqati.documents.reports.v2.export

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.ReportStudioLiveReader
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID

/** The download remains pending until contents and current access are checked again.
 * No official receipt, archive entry or unmarked fallback is created. */
internal object LiveDiagnosticDownloadV2 {
    suspend fun saveOffice(context:Context,repo:HalaqatiRepository,draft:LiveReportDraft,
        title:String,scopeName:String,modelJson:String,format:ExportFormatV2):String = withContext(Dispatchers.IO) {
        val reader=ReportStudioLiveReader(repo)
        val jobContext=coroutineContext
        fun verify(){
            jobContext.ensureActive()
            check(repo.currentUserId()==draft.accountId&&reader.revalidate(draft)){"REPORT_CHANGED"}
            jobContext.ensureActive()
        }
        verify()
        check(LivePremiumModelV2.build(draft,title,scopeName)==modelJson){"PREVIEW_CHANGED"}
        val artifact=LiveDiagnosticOfficeExportV2.render(modelJson,format)
        verify()
        publish(context,draft,artifact.bytes,format.extension,artifact.mimeType,::verify)
    }

    /** Private evidence bytes only; the verifier must reread the bound account, scope and records. */
    internal suspend fun publish(context:Context,draft:LiveReportDraft,bytes:ByteArray,extension:String,mime:String,
        verify:()->Unit):String = withContext(Dispatchers.IO) {
        if(Build.VERSION.SDK_INT<29)error("ANDROID_10_REQUIRED")
        require(bytes.isNotEmpty()&&bytes.size<=32*1024*1024)
        require(extension in setOf("xlsx","docx","pdf"))
        verify()
        val jobContext=coroutineContext
        jobContext.ensureActive()
        val resolver=context.contentResolver
        val name="draft-"+draft.type.wireName+"-"+draft.from+"-"+draft.to+"-"+UUID.randomUUID().toString().take(8)+"."+extension
        val values=ContentValues().apply{
            put(MediaStore.MediaColumns.DISPLAY_NAME,name)
            put(MediaStore.MediaColumns.MIME_TYPE,mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Halaqati/ReportDrafts")
            put(MediaStore.MediaColumns.IS_PENDING,1)
        }
        val uri=checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values))
        try {
            checkNotNull(resolver.openOutputStream(uri,"w")).use{out->
                var offset=0
                while(offset<bytes.size){
                    jobContext.ensureActive()
                    val n=minOf(65536,bytes.size-offset)
                    out.write(bytes,offset,n);offset+=n
                }
                out.flush()
            }
            val digest=MessageDigest.getInstance("SHA-256")
            var size=0
            checkNotNull(resolver.openInputStream(uri)).use{input->
                val buf=ByteArray(65536)
                while(true){
                    jobContext.ensureActive()
                    val n=input.read(buf)
                    if(n<0)break
                    size+=n;check(size<=bytes.size)
                    digest.update(buf,0,n)
                }
            }
            check(size==bytes.size && MessageDigest.isEqual(digest.digest(),
                MessageDigest.getInstance("SHA-256").digest(bytes))){"SAVED_FILE_MISMATCH"}
            verify()
            jobContext.ensureActive()
            check(resolver.update(uri,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null)==1)
            name
        }catch(t:Throwable){
            runCatching{resolver.delete(uri,null,null)}
            throw t
        }
    }
}
