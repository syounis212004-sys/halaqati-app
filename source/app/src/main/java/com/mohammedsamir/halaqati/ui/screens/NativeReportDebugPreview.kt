package com.mohammedsamir.halaqati.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.BuildConfig
import com.mohammedsamir.halaqati.data.AppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Experimental paged preview of the exact guarded staged PDF. No WebView or disk archive. */
@Composable
internal fun NativeReportDebugPreview(
    ready: Generation.Ready, settings: StudioSettings, pdf: LivePremiumImageV2.PreviewPdf,
    modifier: Modifier, onReady: (Boolean) -> Unit,
) {
    check(BuildConfig.DEBUG)
    val context = LocalContext.current
    val notify by rememberUpdatedState(onReady)
    var staged by remember(ready, settings, pdf) { mutableStateOf<LivePremiumPdfDraftV2.Staged?>(null) }
    var failed by remember(ready, settings, pdf) { mutableStateOf(false) }
    var page by remember(ready, settings, pdf) { mutableIntStateOf(0) }
    var bitmap by remember(ready, settings, pdf) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(ready, settings, pdf) {
        try {
            staged = LivePremiumImageV2.prepareNative(context, AppGraph.repo, ready, settings, pdf)
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failed = true; notify(false) }
    }
    LaunchedEffect(staged, page) {
        val document = staged ?: return@LaunchedEffect
        bitmap = null
        try {
            val bytes = withContext(Dispatchers.IO) { LivePremiumImageV2.render(context, document, page) }
            coroutineContext.ensureActive()
            check(AppGraph.repo.currentUserId() == ready.draft.accountId)
            check(AppGraph.repo.localMutationEpoch.value == settings.request.epoch)
            bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            notify(true)
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failed = true; notify(false) }
    }
    Column(modifier.padding(8.dp)) {
        val document = staged
        val image = bitmap
        if (failed) {
            Text("تعذر تجهيز المحرك التجريبي. عد إلى المحرك الحالي.", color = MaterialTheme.colorScheme.error)
        } else if (document == null || image == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (!failed && document != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { notify(false); page-- }, enabled = page > 0) { Text("السابق") }
                Text("${page + 1} / ${document.pageCount}")
                TextButton(onClick = { notify(false); page++ }, enabled = page + 1 < document.pageCount) { Text("التالي") }
            }
            if (image != null) {
                Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                    Image(image.asImageBitmap(), contentDescription = "صفحة التقرير التجريبي",
                        modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                }
            }
        }
    }
}
