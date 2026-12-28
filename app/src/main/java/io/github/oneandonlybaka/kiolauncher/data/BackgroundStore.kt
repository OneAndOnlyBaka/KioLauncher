// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.oneandonlybaka.kiolauncher.LauncherEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** What the tile page draws behind the tiles. */
sealed interface Background {
    data object Default : Background
    data class Solid(val color: Color) : Background
    data class Picture(val image: ImageBitmap) : Background
}

/**
 * Turns the background setting into something drawable. Remote images are downloaded once and
 * kept on the tablet, so the background is still there without network.
 */
class BackgroundStore(
    context: Context,
    private val settings: Settings,
    private val events: SharedFlow<LauncherEvent>,
    private val scope: CoroutineScope,
) {
    private val context = context.applicationContext
    private val remoteFile = File(this.context.filesDir, "background-remote.img")
    private val remoteSource = File(this.context.filesDir, "background-remote.url")
    private val localFile = File(this.context.filesDir, "background-local.img")
    private val lock = Mutex()

    private val _current = MutableStateFlow<Background>(Background.Default)
    val current: StateFlow<Background> = _current

    @Volatile private var setting = ""

    fun start() {
        scope.launch {
            settings.config.map { it.background }.distinctUntilChanged().collect {
                setting = it
                resolve(it, forceDownload = false)
            }
        }
        scope.launch {
            events.collect { if (it == LauncherEvent.ReloadBackground) resolve(setting, forceDownload = true) }
        }
    }

    /** Copies an image the user picked into the app's storage. Returns false if it is not a usable image. */
    suspend fun importLocal(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { readLimited(it) }
        }.getOrNull() ?: return@withContext false
        importLocal(bytes)
    }

    /** The same with an image that was sent to the tablet. */
    suspend fun importLocal(bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        if (decode(bytes) == null) return@withContext false
        localFile.writeBytes(bytes)
        if (setting == BackgroundSpec.LOCAL) resolve(setting, forceDownload = false)
        true
    }

    private suspend fun resolve(value: String, forceDownload: Boolean) = lock.withLock {
        _current.value = when (val spec = BackgroundSpec.parse(value)) {
            null, BackgroundSpec.Default -> Background.Default
            is BackgroundSpec.Solid -> Background.Solid(Color(0xFF000000.toInt() or spec.rgb))
            BackgroundSpec.Local -> picture(localFile) ?: Background.Default
            is BackgroundSpec.Remote -> remote(spec.url, forceDownload)
        }
    }

    private suspend fun remote(url: String, forceDownload: Boolean): Background = withContext(Dispatchers.IO) {
        val cached = remoteFile.exists() && runCatching { remoteSource.readText() }.getOrNull() == url
        if (!cached || forceDownload) {
            val bytes = runCatching { download(url) }.getOrNull()
            if (bytes != null && decode(bytes) != null) {
                remoteFile.writeBytes(bytes)
                remoteSource.writeText(url)
            } else if (!cached) {
                return@withContext Background.Default // nothing usable yet; keep the built-in look
            }
        }
        picture(remoteFile) ?: Background.Default
    }

    private fun picture(file: File): Background? =
        runCatching { decode(file.readBytes()) }.getOrNull()?.let { Background.Picture(it.asImageBitmap()) }

    private fun download(url: String): ByteArray? {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.instanceFollowRedirects = true
        try {
            if (connection.responseCode != 200) return null
            if (connection.contentType?.startsWith("image/") != true) return null
            return connection.inputStream.use { readLimited(it) }
        } finally {
            connection.disconnect()
        }
    }

    /** Reads at most [MAX_BYTES]; returns null if the stream is larger. */
    private fun readLimited(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_BYTES) return null
        }
        return out.toByteArray()
    }

    /** Decodes scaled down to roughly the display size so large photos do not exhaust memory. */
    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val metrics = context.resources.displayMetrics
        val target = maxOf(metrics.widthPixels, metrics.heightPixels)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val MAX_BYTES = 20 * 1024 * 1024
    }
}
