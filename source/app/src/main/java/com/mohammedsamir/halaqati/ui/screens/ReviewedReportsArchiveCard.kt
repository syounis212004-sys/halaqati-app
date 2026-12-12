package com.mohammedsamir.halaqati.ui.screens

import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.report.ReviewedReportArchive
import com.mohammedsamir.halaqati.data.report.ReviewedArchiveEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** No local cache or offline archive access. Server authorization is mandatory. */
@Composable
internal fun ReviewedReportsArchiveCard(owner:String,circle:String,refresh:Int) {
    val epoch by AppGraph.repo.localMutationEpoch.collectAsState()
    key(owner,circle,refresh,epoch) {
        val context=LocalContext.current
        val scope=rememberCoroutineScope()
        var expanded by remember { mutableStateOf(false) }
        var entries by remember { mutableStateOf<List<ReviewedArchiveEntry>?>(null) }
        var error by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        LaunchedEffect(expanded) {
            entries=null;error=false
            if(expanded) {
                com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                    withContext(Dispatchers.IO) { ReviewedReportArchive.list(AppGraph.repo,owner,circle) }
                }.onSuccess { if(AppGraph.repo.currentUserId()==owner) entries=it }
                    .onFailure { error=true }
            }
        }
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth(),enabled=!busy) {
                    Text(if(expanded) "إغلاق أرشيف التقارير المعتمدة" else "أرشيف التقارير المعتمدة")
                }
                if(expanded) {
                    when {
                        error -> Text("الأرشيف الرسمي غير متاح حاليًا، أو تعذر التحقق من صلاحياتك.")
                        entries==null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        entries.orEmpty().isEmpty() -> Text("لا توجد تقارير معتمدة متاحة لهذا الحساب والحلقة.")
                        else -> {
                            Text("أحدث 100 ملف معتمد • يلزم الاتصال بالإنترنت",style=MaterialTheme.typography.labelMedium)
                            if(Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) Text("حفظ الملفات يتطلب Android 10 أو أحدث.")
                            entries.orEmpty().forEach { entry ->
                                OutlinedButton(enabled=!busy && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,onClick={
                                    scope.launch {
                                        busy=true;message=""
                                        try {
                                            val file=withContext(Dispatchers.IO) {
                                                if(Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) throw IllegalStateException("ANDROID_10_REQUIRED")
                                                val repo=AppGraph.repo
                                                val binding=repo.reportStudioSessionBinding(owner)
                                                val bytes=ReviewedReportArchive.download(repo,owner,entry,binding)
                                                coroutineContext.ensureActive()
                                                val name="report-"+entry.id+"."+(if(entry.format=="text") "txt" else entry.format)
                                                val resolver=context.contentResolver
                                                val uri=checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply {
                                                    put(MediaStore.MediaColumns.DISPLAY_NAME,name)
                                                    put(MediaStore.MediaColumns.MIME_TYPE,entry.mime)
                                                    put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Halaqati/ApprovedReports")
                                                    put(MediaStore.MediaColumns.IS_PENDING,1)
                                                }))
                                                try {
                                                    checkNotNull(resolver.openOutputStream(uri,"w")).use { it.write(bytes) }
                                                    val saved=checkNotNull(resolver.openInputStream(uri)).use { input ->
                                                        val digest=MessageDigest.getInstance("SHA-256")
                                                        val buf=ByteArray(65536);var size=0
                                                        while(true) {
                                                            coroutineContext.ensureActive()
                                                            val n=input.read(buf);if(n<0)break
                                                            size+=n;check(size<=entry.size);digest.update(buf,0,n)
                                                        }
                                                        check(size==entry.size)
                                                        digest.digest().joinToString("") { "%02x".format(it) }
                                                    }
                                                    check(saved==entry.hash)
                                                    repo.api.withExpectedAccount(owner) { ReviewedReportArchive.authorize(repo,owner,entry,binding) }
                                                    coroutineContext.ensureActive()
                                                    check(resolver.update(uri,ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING,0) },null,null)==1)
                                                    name
                                                } catch(t:Throwable) {
                                                    runCatching { resolver.delete(uri,null,null) }
                                                    throw t
                                                }
                                            }
                                            message="تم حفظ $file"
                                        } catch(e:kotlinx.coroutines.CancellationException) { throw e }
                                        catch(_:Exception) { message="تعذر تنزيل التقرير أو تغيرت الصلاحية. يتطلب الحفظ Android 10 أو أحدث." }
                                        finally { busy=false }
                                    }
                                },modifier=Modifier.fillMaxWidth()) {
                                    Text(entry.format.uppercase()+" · "+entry.publishedAt.take(10)+" · "+entry.id.take(8))
                                }
                            }
                        }
                    }
                    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(message.isNotBlank()) Text(message,style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
