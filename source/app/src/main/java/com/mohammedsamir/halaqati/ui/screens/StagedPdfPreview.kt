package com.mohammedsamir.halaqati.ui.screens

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Preview the very bytes that will be published, not a second HTML layout. */
internal class StagedPdfPages(private val renderer: PdfRenderer) {
    private val mutex = Mutex()
    suspend fun page(index: Int): Bitmap = mutex.withLock {
        withContext(Dispatchers.IO) {
            renderer.openPage(index).use { page ->
                val scale = minOf(2f, 1600f / maxOf(page.width, page.height))
                Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                    (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { bitmap ->
                    try {
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    } catch (t: Throwable) { bitmap.recycle(); throw t }
                }
            }
        }
    }
    suspend fun close() = withContext(NonCancellable + Dispatchers.IO) { mutex.withLock { renderer.close() } }

    companion object {
        fun open(directory: File, staged: LivePremiumPdfDraftV2.Staged): StagedPdfPages {
            val expectedSize = staged.bytes.size.toLong()
            val cached = staged.cachedFile?.takeIf { it.isFile && it.length() == expectedSize }
            if (cached != null) {
                val fd = try {
                    ParcelFileDescriptor.open(cached, ParcelFileDescriptor.MODE_READ_ONLY)
                } catch (_: java.io.FileNotFoundException) {
                    null
                }
                if (fd != null) {
                    val renderer = try { PdfRenderer(fd) } catch (t: Throwable) { fd.close(); throw t }
                    if (renderer.pageCount != staged.pageCount) {
                        renderer.close()
                        error("PDF_PREVIEW_COUNT_MISMATCH")
                    }
                    // Staged owns cachedFile; keep it intact so subsequent readers avoid rewriting bytes.
                    return StagedPdfPages(renderer)
                }
            }
            val file = File.createTempFile("report-preview-", ".pdf", directory)
            try {
                file.writeBytes(staged.bytes)
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = try { PdfRenderer(fd) } catch (t: Throwable) { fd.close(); throw t }
                if (renderer.pageCount != staged.pageCount) {
                    renderer.close()
                    error("PDF_PREVIEW_COUNT_MISMATCH")
                }
                return StagedPdfPages(renderer)
            } finally { file.delete() }
        }
    }
}

@Composable
internal fun StagedPdfPreview(staged: LivePremiumPdfDraftV2.Staged, modifier: Modifier,
                              onFailure: () -> Unit) {
    val directory = LocalContext.current.cacheDir
    val fail by rememberUpdatedState(onFailure)
    val pages by produceState<StagedPdfPages?>(null, staged, directory) {
        var resource: StagedPdfPages? = null
        try {
            withContext(Dispatchers.IO) { resource = StagedPdfPages.open(directory, staged) }
            value = checkNotNull(resource)
            awaitCancellation()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { fail() }
        finally { resource?.close() }
    }
    var zoom by remember(staged) { mutableFloatStateOf(1f) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${staged.pageCount} صفحة", Modifier.weight(1f))
            TextButton(onClick = { zoom = (zoom - .5f).coerceAtLeast(1f) }, enabled = zoom > 1f) { Text("تصغير") }
            TextButton(onClick = { zoom = (zoom + .5f).coerceAtMost(3f) }, enabled = zoom < 3f) { Text("تكبير") }
        }
        val source = pages
        if (source == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else BoxWithConstraints(Modifier.fillMaxSize()) {
            val pageWidth = maxWidth * zoom
            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                LazyColumn(Modifier.width(pageWidth).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(staged.pageCount) { index ->
                        val bitmap by produceState<Bitmap?>(null, source, index) {
                            try { value = source.page(index) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { fail() }
                        }
                        val image = bitmap
                        if (image == null) Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        } else Image(image.asImageBitmap(), "صفحة ${index + 1}",
                            Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height))
                    }
                }
            }
        }
    }
}
