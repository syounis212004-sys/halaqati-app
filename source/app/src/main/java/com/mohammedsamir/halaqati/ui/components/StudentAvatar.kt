package com.mohammedsamir.halaqati.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.ui.theme.textAccent
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val AVATAR_DISK_DIR = "halaqati_avatars"
private const val MAX_AVATAR_BYTES = 2 * 1024 * 1024

private object AvatarCache {
    val cache = object : LruCache<String, ImageBitmap>(48) {}

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            out.append("0123456789abcdef"[v ushr 4])
            out.append("0123456789abcdef"[v and 0x0F])
        }
        return out.toString()
    }

    fun diskFile(context: Context, key: String): File {
        val dir = File(context.cacheDir, AVATAR_DISK_DIR)
        if (!dir.exists()) {
            runCatching { dir.mkdirs() }
        }
        return File(dir, "$key.img")
    }

    fun decodeBytes(bytes: ByteArray): ImageBitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            ?: BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

    fun saveToDisk(file: File, bytes: ByteArray) {
        if (bytes.isEmpty() || bytes.size > MAX_AVATAR_BYTES) return
        runCatching {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeBytes(bytes)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                file.writeBytes(bytes)
                tmp.delete()
            }
        }
    }

    fun readHttpBytes(rawUrl: String): ByteArray? = runCatching {
        val conn = (URL(rawUrl).openConnection() as? HttpURLConnection) ?: return@runCatching null
        try {
            conn.connectTimeout = 5_000
            conn.readTimeout = 8_000
            conn.instanceFollowRedirects = true
            conn.requestMethod = "GET"
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_AVATAR_BYTES) return@runCatching null
                    out.write(buf, 0, read)
                }
                out.toByteArray().takeIf { it.isNotEmpty() }
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
    private val STUDENT_STORAGE_PATH_REGEX =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}/[^/]+$")

    fun isStoragePath(path: String): Boolean =
        !path.contains("..") && !path.contains("://") && STUDENT_STORAGE_PATH_REGEX.matches(path)

    fun readStorageObjectBytes(objectPath: String): ByteArray? = runCatching {
        val token = AppGraph.repo.api.currentAccessToken()?.takeIf { it.isNotBlank() } ?: return@runCatching null
        val endpoint = "${com.mohammedsamir.halaqati.BuildConfig.SUPABASE_URL}/storage/v1/object/authenticated/student-photos/$objectPath"
        val conn = (URL(endpoint).openConnection() as? HttpURLConnection) ?: return@runCatching null
        try {
            conn.connectTimeout = 5_000
            conn.readTimeout = 10_000
            conn.instanceFollowRedirects = false
            conn.requestMethod = "GET"
            conn.setRequestProperty("apikey", com.mohammedsamir.halaqati.BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_AVATAR_BYTES) return@runCatching null
                    out.write(buf, 0, read)
                }
                out.toByteArray().takeIf { it.isNotEmpty() }
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}

private fun isSupportedAvatarSource(path: String?): Boolean {
    val trimmed = path?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed == "null") return false
    return trimmed.startsWith("data:image/") ||
        trimmed.startsWith("https://") ||
        trimmed.startsWith("http://") ||
        AvatarCache.isStoragePath(trimmed)
}

/**
 * RC40: a round student avatar. With a saved photo (a data URL in students.photo_path or http(s) URL) and the "show photos" setting on, it
 * draws the photo inside a thin gold ring (like a story); otherwise it draws the first letter on an emerald tint.
 * Uses memory LruCache first, then SHA-256 disk cache in cacheDir/halaqati_avatars so images persist across restarts.
 */
@Composable
fun StudentAvatar(photoPath: String?, name: String, size: Dp = 40.dp, modifier: Modifier = Modifier, localPreferences: com.mohammedsamir.halaqati.data.UiPreferences? = null) {
    val context = LocalContext.current.applicationContext
    val show = if (localPreferences != null) localPreferences else AppGraph.uiPreferences.state.collectAsState().value
    val trimmedPath = photoPath?.trim()
    val usable = show.showStudentPhotos && isSupportedAvatarSource(trimmedPath)
    val cacheKey = remember(trimmedPath, usable) {
        if (!usable || trimmedPath.isNullOrEmpty()) null else AvatarCache.sha256Hex(trimmedPath)
    }
    val initialBitmap = remember(cacheKey) {
        cacheKey?.let { AvatarCache.cache.get(it) }
    }
    val image by produceState<ImageBitmap?>(initialValue = initialBitmap, trimmedPath, usable, cacheKey) {
        if (!usable || trimmedPath.isNullOrEmpty() || cacheKey == null) {
            value = null
            return@produceState
        }
        AvatarCache.cache.get(cacheKey)?.let { cached ->
            value = cached
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            val file = AvatarCache.diskFile(context, cacheKey)
            // 1. Check disk cache first.
            val diskBitmap = if (file.exists() && file.length() > 0L) {
                runCatching {
                    val bytes = file.readBytes()
                    AvatarCache.decodeBytes(bytes)
                }.getOrNull()
            } else {
                null
            }
            if (diskBitmap != null) {
                AvatarCache.cache.put(cacheKey, diskBitmap)
                return@withContext diskBitmap
            }

            // 2. Decode data:image/ base64, fetch authenticated storage object, or fetch http(s):// bytes once and persist to disk.
            val rawBytes = when {
                trimmedPath.startsWith("data:image/") -> runCatching {
                    Base64.decode(trimmedPath.substringAfter(','), Base64.DEFAULT)
                }.getOrNull()
                AvatarCache.isStoragePath(trimmedPath) -> AvatarCache.readStorageObjectBytes(trimmedPath)
                else -> AvatarCache.readHttpBytes(trimmedPath)
            }
            if (rawBytes == null || rawBytes.isEmpty()) return@withContext null

            val decoded = AvatarCache.decodeBytes(rawBytes) ?: return@withContext null
            AvatarCache.saveToDisk(file, rawBytes)
            AvatarCache.cache.put(cacheKey, decoded)
            decoded
        }
    }
    val ring = Brush.sweepGradient(listOf(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))
    val frame: androidx.compose.ui.graphics.Shape = if (show.avatarShape == com.mohammedsamir.halaqati.data.AvatarShape.ROUNDED) androidx.compose.foundation.shape.RoundedCornerShape(size * 0.22f) else CircleShape
    val showRing = show.avatarShape != com.mohammedsamir.halaqati.data.AvatarShape.CIRCLE
    Box(
        modifier.size(size).clip(frame).let { if (image != null && showRing) it.border(2.dp, ring, frame) else it }
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val img = image
        if (img != null) {
            Image(img, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.size(if (showRing) size - 4.dp else size).clip(frame))
        } else {
            Text(avatarInitial(name), fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.42f).sp, color = textAccent("primary"))
        }
    }
}

private val AVATAR_TITLES = setOf("dr", "prof", "eng", "mr", "mrs", "ms", "د", "أ", "م", "أ.د", "الشيخ", "الأستاذ", "الدكتور", "المهندس")

/** RC90: the letter shown when there is no photo; titles (Dr., د., أ.) are skipped so «Dr. mohammed» gives M, not D. */
internal fun avatarInitial(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val word = words.firstOrNull { it.trimEnd('.').lowercase() !in AVATAR_TITLES } ?: words.firstOrNull() ?: return "ط"
    return word.take(1).uppercase()
}
