// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import android.content.Context
import android.os.SystemClock
import android.util.Log
import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaFailure
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * A folder among Home Assistant's media: its own media folder, a network share, or an album that one
 * of its integrations knows. The photos shown last are kept on the tablet, scaled down, so that the
 * slide show goes on without a connection. Only one album is kept at a time.
 */
class PhotoAlbum(private val context: Context, private val settings: Settings, private val secrets: Secrets) : PhotoSource {
    private data class Access(val base: String, val token: String)

    /** Either the [page], or why there is none: a [failure] to connect, or neither if Home Assistant cannot open the folder. */
    class Opened(val page: AlbumPage?, val failure: HaFailure? = null)

    private val dir = File(context.filesDir, "photos/album")
    private val indexFile = File(dir, INDEX)
    private val original = File(context.cacheDir, "photo-album")
    private val titles = context.getSharedPreferences("photos", Context.MODE_PRIVATE)
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_SECONDS, TimeUnit.SECONDS)
            // The address was checked; one it points on to would not be.
            .followRedirects(false)
            .build()
    }

    /** Held while the kept photos are looked at or changed. */
    private val mutex = Mutex()
    private var index: AlbumIndex? = null
    private var indexRead = false

    /** What the last look at an album was for and when; whether it [reached] Home Assistant. */
    private var askedFor: Pair<Access, String>? = null
    private var askedAt = 0L
    @Volatile private var reached = false
    override val cutOff get() = !reached

    /** Asking again with a refused token could get the tablet banned by Home Assistant. */
    @Volatile private var refused: Access? = null

    /** What lies in the folder [id], for choosing one; an empty id stands for all sources. */
    suspend fun open(id: String): Opened = withContext(Dispatchers.IO) {
        try {
            val socket = connect(access())
            try {
                Opened(AlbumJson.parsePage(browse(socket, id)))
            } finally {
                socket.close()
            }
        } catch (e: HaException) {
            Opened(null, e.failure)
        } catch (e: SourceGone) {
            Opened(null, HaFailure.Unreachable)
        }
    }

    /** Remembers what the album is called; its id is not always something to read. */
    fun remember(id: String, title: String) = titles.edit().putString("album", id).putString("album_title", title).apply()

    fun title(id: String): String =
        titles.getString("album_title", null)?.takeIf { it.isNotEmpty() && titles.getString("album", null) == id } ?: id.substringAfterLast('/')

    /** Deletes the photos that are kept, unless they belong to the [folder] that is shown now. */
    suspend fun keepOnly(folder: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            // Left behind if the launcher came to an end in the middle of a download.
            original.delete()
            dir.listFiles().orEmpty().filter { it.name.startsWith("$INDEX.") }.forEach { it.delete() }
            if (stored()?.album == folder) return@withLock
            dir.deleteRecursively()
            index = null
            askedFor = null
        }
    }

    override suspend fun list(folder: String): List<Photo>? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val access = access()
            val before = stored()?.takeIf { it.album == folder && it.server == access.base }
            val now = SystemClock.elapsedRealtime()
            val justAsked = askedFor == access to folder && now - askedAt < ASK_AGAIN_MS
            val found = if (justAsked) before?.photos.takeIf { reached } else lookUp(access, folder)
            if (!justAsked) {
                askedFor = access to folder
                askedAt = SystemClock.elapsedRealtime()
                reached = found != null
                // Something else may have been chosen meanwhile, and this one's photos are to be gone.
                if (found != null) {
                    if (settings.config.first().photoFolder == folder) store(AlbumIndex(access.base, folder, found)) else askedFor = null
                }
            }
            // Without a connection it goes on with those that are here.
            found ?: before?.photos?.filter { file(it).exists() }?.ifEmpty { null }
        }
    }

    override suspend fun load(folder: String, photo: Photo): Picture? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = file(photo)
            // Home Assistant does not say when a picture was changed, so after a while it is fetched anew.
            if (reached && (!file.exists() || System.currentTimeMillis() - file.lastModified() !in 0..FRESH_MS)) {
                try {
                    fetch(access(), photo, file)
                } catch (e: IOException) {
                    lost(e)
                } catch (e: HaException) {
                    lost(e)
                }
            }
            if (!file.exists()) {
                if (!reached) throw SourceGone()
                return@withLock null
            }
            PhotoReader.print(context, file)
        }
    }

    private fun lost(e: Exception) {
        Log.d(TAG, "Home Assistant is gone: ${e.javaClass.simpleName}")
        reached = false
        askedAt = SystemClock.elapsedRealtime()
    }

    private suspend fun access() = Access(settings.config.first().haUrl.trim().trimEnd('/'), secrets.haToken.value)

    private suspend fun connect(access: Access): HaSocket {
        if (access == refused) throw HaException(HaFailure.BadToken)
        return try {
            HaSocket.connect(access.base, access.token)
        } catch (e: HaException) {
            if (e.failure == HaFailure.BadToken) refused = access
            throw e
        }
    }

    /** Home Assistant's answer about the folder [id], which may be that it cannot open it. */
    private suspend fun browse(socket: HaSocket, id: String): JsonObject =
        socket.call("media_source/browse_media", BROWSE_TIMEOUT_MS) { if (id.isNotEmpty()) put("media_content_id", id) } ?: throw SourceGone()

    /** All photos of the album; null if Home Assistant or the album cannot be reached. */
    private suspend fun lookUp(access: Access, album: String): List<Photo>? {
        val socket = try {
            connect(access)
        } catch (e: HaException) {
            return null
        }
        return try {
            PhotoWalk(MAX_FOLDERS).photos(album) { id, _ -> AlbumJson.parsePage(browse(socket, id))?.entries }
        } catch (e: SourceGone) {
            // Broken off in the middle: what is missing now has not been deleted.
            null
        } finally {
            socket.close()
        }
    }

    /** Fetches the photo into [file]. Leaves that as it is if Home Assistant has no picture for it. */
    private suspend fun fetch(access: Access, photo: Photo, file: File) {
        dir.mkdirs()
        if (dir.usableSpace < MIN_FREE_BYTES) return
        val socket = connect(access)
        val answer = try {
            // Connected but without an answer, it is only this photo that Home Assistant cannot get at.
            socket.call("media_source/resolve_media") { put("media_content_id", photo.id) } ?: if (socket.closed) throw SourceGone() else return
        } finally {
            socket.close()
        }
        val address = AlbumJson.address(answer, access.base) ?: return
        // The address is signed, so the token need not go along.
        val request = runCatching { Request.Builder().url(address).build() }.getOrNull() ?: return
        try {
            client.newCall(request).execute().use { response ->
                val isPicture = response.body.contentType()?.type == "image"
                if (!response.isSuccessful || !isPicture || !receive(response.body.byteStream(), original)) return
            }
            makeRoom(file)
            PhotoReader.shrink(context, original, file, PhotoReader.printSide(context), File(dir, "$INDEX.photo"))
        } catch (e: IOException) {
            // Home Assistant has just answered, so it is this photo that cannot be had, and the next one's turn.
            Log.d(TAG, "a photo could not be fetched: ${e.javaClass.simpleName}")
        } finally {
            original.delete()
        }
    }

    /** False if it is larger than any photo should be. */
    private suspend fun receive(from: InputStream, to: File): Boolean = to.outputStream().use { out ->
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        var read = from.read(buffer)
        while (read >= 0 && total <= MAX_BYTES) {
            coroutineContext.ensureActive()
            out.write(buffer, 0, read)
            total += read
            read = from.read(buffer)
        }
        read < 0
    }

    /** Lets go of those fetched longest ago; as the photos come in turn, they are also the last to come again. */
    private fun makeRoom(coming: File) {
        val kept = photoFiles().filter { it != coming }
        if (kept.size >= MAX_KEPT) kept.sortedBy { it.lastModified() }.take(kept.size - MAX_KEPT + 1).forEach { it.delete() }
    }

    private fun photoFiles() = dir.listFiles().orEmpty().filter { !it.name.startsWith(INDEX) }

    private fun stored(): AlbumIndex? {
        if (!indexRead) {
            index = runCatching { AlbumJson.decode(indexFile.readText()) }.getOrNull()
            indexRead = true
        }
        return index
    }

    /** Keeps the list, and no photo that is not on it any more. */
    private fun store(found: AlbumIndex) {
        val names = found.photos.mapTo(HashSet()) { file(it).name }
        // Two servers may have photos with the same id.
        val sameServer = stored()?.server == found.server
        photoFiles().filter { !sameServer || it.name !in names }.forEach { it.delete() }
        index = found
        runCatching {
            dir.mkdirs()
            val work = File(dir, "$INDEX.new")
            work.writeText(AlbumJson.encode(found))
            work.renameTo(indexFile)
        }
    }

    private fun file(photo: Photo): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(photo.id.toByteArray())
        return File(dir, hash.joinToString("") { "%02x".format(Locale.ROOT, it) })
    }

    companion object {
        private const val TAG = "KioAlbum"
        private const val INDEX = "index"

        /** How many photos are kept, some 100 KB each. */
        const val MAX_KEPT = 500
        private const val MIN_FREE_BYTES = 300L * 1024 * 1024
        private const val MAX_BYTES = 50L * 1024 * 1024
        private const val MAX_FOLDERS = 200
        private const val FRESH_MS = 7 * 24 * 60 * 60_000L

        /** Asked less than this ago, Home Assistant is not asked again. */
        private const val ASK_AGAIN_MS = 50_000L
        private const val BROWSE_TIMEOUT_MS = 30_000L
        private const val CONNECT_SECONDS = 8L
        private const val READ_SECONDS = 15L
        private const val CALL_SECONDS = 90L
        private const val BUFFER_BYTES = 32 * 1024
    }
}
