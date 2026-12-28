// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** The photos sent to the tablet over the setup page. They are kept in the launcher's own storage, scaled down to the display. */
class PhotoUploads(private val context: Context) : PhotoSource {
    enum class Outcome { Added, Unreadable, NoRoom }

    private val dir = File(context.filesDir, "photos/uploads")
    private val _names = MutableStateFlow(read())

    /** Their names (none of them begins with a dot) in the order they are shown. */
    val names: StateFlow<List<String>> = _names

    override suspend fun list(folder: String): List<Photo> = names.value.map { Photo(listOf(it), it) }

    override suspend fun load(folder: String, photo: Photo): Picture? = withContext(Dispatchers.IO) {
        PhotoReader.print(context, File(dir, photo.id))
    }

    /** An empty file for a photo on its way here. Whoever asked for it deletes it. */
    fun incoming(): File = File.createTempFile(INCOMING, null, context.cacheDir)

    /** Deletes what a restart in the middle of an upload has left behind. */
    fun tidy() {
        context.cacheDir.listFiles().orEmpty().filter { it.name.startsWith(INCOMING) || EXIF_WORK.matches(it.name) }.forEach { it.delete() }
        dir.listFiles().orEmpty().filter { it.name.startsWith('.') }.forEach { it.delete() }
    }

    /** Takes over the picture in [file], which was called [name] where it comes from. */
    fun add(name: String, file: File): Outcome = synchronized(this) {
        dir.mkdirs()
        if (names.value.size >= MAX_PHOTOS || dir.usableSpace < MIN_FREE_BYTES) return Outcome.NoRoom
        val shrunk = File(dir, ".shrunk")
        try {
            if (!PhotoReader.shrink(context, file, shrunk, PhotoReader.screenSide(context), File(dir, ".work"))) return Outcome.Unreadable
            // Phones like to call every picture the same. The very same one is not kept twice.
            val target = UploadName.candidates(name).map { File(dir, it) }.first { !it.exists() || same(it, shrunk) }
            if (!target.exists() && !shrunk.renameTo(target)) return Outcome.NoRoom
            _names.value = read()
            return Outcome.Added
        } finally {
            shrunk.delete()
        }
    }

    fun deleteAll() = synchronized(this) {
        dir.deleteRecursively()
        _names.value = read()
    }

    fun delete(which: (String) -> Boolean) = synchronized(this) {
        names.value.filter(which).forEach { File(dir, it).delete() }
        _names.value = read()
    }

    private fun same(a: File, b: File) = a.length() == b.length() && a.readBytes().contentEquals(b.readBytes())

    private fun read() = dir.list().orEmpty().filterNot { it.startsWith('.') }.sortedWith(PhotoOrder.names)

    companion object {
        const val MAX_PHOTOS = 500
        private const val INCOMING = "photo-upload"

        /** What Android calls its copy while it adds the facts to a picture. */
        private val EXIF_WORK = Regex("temp\\d+(\\.?tmp)?")
        private const val MIN_FREE_BYTES = 300L * 1024 * 1024
    }
}

/** Makes a file name out of what a browser says a file is called. */
object UploadName {
    /** Android's file systems take 255 bytes; some are left for a number. */
    private const val MAX_BYTES = 180

    fun clean(sent: String): String {
        val last = sent.substringAfterLast('/').substringAfterLast('\\')
        val harmless = last.filterNot { it.isISOControl() || it == '\uFFFD' }.trimStart { it == '.' || it.isWhitespace() }
        val out = StringBuilder()
        var bytes = 0
        for (point in harmless.codePoints()) {
            val text = String(Character.toChars(point))
            bytes += text.toByteArray().size
            if (bytes > MAX_BYTES) break
            out.append(text)
        }
        return out.toString().trim().ifEmpty { "photo" }
    }

    /** The name itself, and then with a number for as long as that one is taken. */
    fun candidates(sent: String): Sequence<String> {
        val name = clean(sent)
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        return sequenceOf(name) + generateSequence(2) { it + 1 }.map { "${name.substring(0, dot)} ($it)${name.substring(dot)}" }
    }
}
