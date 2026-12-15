package com.mohammedsamir.halaqati.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Experimental paged preview of the exact guarded staged PDF. No WebView or disk archive. */
@Composable
internal fun NativeReportDebugPreview(
    ready: Generation.Ready, settings: StudioSettings, pdf: LivePremiumImageV2.PreviewPdf,
    modifier: Modifier, onReady: (Boolean) -> Unit,
) {
    check(BuildConfig.REPORT_V2_NATIVE_PDF_TRIAL)
    val context = LocalContext.current
    val notify by rememberUpdatedState(onReady)
    var staged by remember(ready, settings, pdf) { mutableStateOf<LivePremiumPdfDraftV2.Staged?>(null) }
    var failed by remember(ready, settings, pdf) { mutableStateOf(false) }
    var page by remember(ready, settings, pdf) { mutableIntStateOf(0) }
    var bitmap by remember(ready, settings, pdf) { mutableStateOf<Bitmap?>(null) }
    var zoom by remember(page) { mutableFloatStateOf(1f) }
    var offset by remember(page) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(ready, settings, pdf) {
        try {
            staged = LivePremiumImageV2.prepareNative(context, AppGraph.repo, ready, settings, pdf)
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failed = true; notify(false) }
    }
    LaunchedEffect(staged) {
        val document = staged ?: return@LaunchedEffect
        var reader: LivePremiumImageV2.PreviewPageReader? = null
        try {
            withContext(Dispatchers.IO) { reader = LivePremiumImageV2.PreviewPageReader.open(context, document) }
            val open = checkNotNull(reader)
            snapshotFlow { page }.collectLatest { index ->
                bitmap = null
                var decoded: Bitmap? = null
                try {
                    withContext(Dispatchers.IO) { decoded = open.bitmap(index) }
                    coroutineContext.ensureActive()
                    check(AppGraph.repo.currentUserId() == ready.draft.accountId)
                    check(AppGraph.repo.localMutationEpoch.value == settings.request.epoch)
                    bitmap = checkNotNull(decoded)
                    decoded = null
                    notify(true)
                } finally { decoded?.recycle() }
            }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failed = true; notify(false) }
        finally {
            withContext(NonCancellable + Dispatchers.IO) { reader?.close() }
        }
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
                TextButton(onClick = { page-- }, enabled = page > 0) { Text("السابق") }
                Text("${page + 1} / ${document.pageCount}")
                TextButton(onClick = { page++ }, enabled = page + 1 < document.pageCount) { Text("التالي") }
            }
            if (image != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ zoom = (zoom / 1.25f).coerceAtLeast(1f); offset = Offset.Zero }, enabled = zoom > 1f) { Text("−") }
                    TextButton({ zoom = 1f; offset = Offset.Zero }) { Text("إعادة الضبط") }
                    TextButton({ zoom = (zoom * 1.25f).coerceAtMost(4f) }, enabled = zoom < 4f) { Text("+") }
                }
                Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().pointerInput(page) {
                    detectTransformGestures { _, pan, scale, _ ->
                        zoom = (zoom * scale).coerceIn(1f, 4f)
                        val maxX = size.width * (zoom - 1f) / 2f
                        val maxY = size.height * (zoom - 1f) / 2f
                        offset = Offset((offset.x + pan.x).coerceIn(-maxX, maxX),
                            (offset.y + pan.y).coerceIn(-maxY, maxY))
                    }
                }) {
                    Image(image.asImageBitmap(), contentDescription = "صفحة التقرير التجريبي",
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoom; scaleY = zoom; translationX = offset.x; translationY = offset.y
                        }, contentScale = ContentScale.Fit)
                }
            }
        }
    }
}
