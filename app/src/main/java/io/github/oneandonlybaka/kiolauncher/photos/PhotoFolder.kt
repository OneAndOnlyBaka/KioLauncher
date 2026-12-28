// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import android.content.Context
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A folder chosen with Android's folder picker, on the tablet itself, a memory card or a USB stick. */
class PhotoFolder(context: Context) : PhotoSource {
    private val context = context.applicationContext
    private val resolver = this.context.contentResolver

    override suspend fun list(folder: String): List<Photo>? = withContext(Dispatchers.IO) {
        val tree = Uri.parse(folder)
        val root = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return@withContext null
        PhotoWalk(MAX_FOLDERS).photos(root) { id, most -> children(tree, id, most) }
    }

    override suspend fun load(folder: String, photo: Photo): Picture? = withContext(Dispatchers.IO) {
        val uri = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(folder), photo.id)
        PhotoReader.print(context, ImageDecoder.createSource(resolver, uri)) { resolver.openInputStream(uri) }
    }

    /** Keeps access to a newly chosen folder after a restart. */
    fun keepAccess(folder: Uri) {
        runCatching { resolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** Gives back the access to all folders but the one that is shown. That to an alarm's sound, a single file, stays. */
    fun keepOnly(folder: String) {
        for (kept in resolver.persistedUriPermissions.map { it.uri }) {
            if (!DocumentsContract.isTreeUri(kept) || kept.toString() == folder) continue
            runCatching { resolver.releasePersistableUriPermission(kept, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    /** What lies directly in the folder [id], without what is hidden (thumbnails, the bin); null if it cannot be read. */
    private fun children(tree: Uri, id: String, most: Int): List<PhotoEntry>? = runCatching {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)?.use { cursor ->
            val entries = ArrayList<PhotoEntry>()
            while (cursor.moveToNext() && entries.size < most) {
                val name = cursor.getString(1) ?: continue
                if (name.startsWith('.')) continue
                val type = cursor.getString(2).orEmpty()
                // Drawings made of lines are no photos, and Android cannot decode them.
                val isPhoto = type.startsWith("image/") && !type.startsWith("image/svg")
                entries += PhotoEntry(cursor.getString(0) ?: continue, name, isFolder = type == Document.MIME_TYPE_DIR, isPhoto = isPhoto)
            }
            entries
        }
    }.getOrNull()

    companion object {
        private const val MAX_FOLDERS = 1_000

        /**
         * Where the picker begins: at the top of the tablet's own storage. Left to itself it opens the
         * folder chosen last, and on Android 11 the button to use it is then missing.
         */
        val PICKER_START: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:")

        /** The folder in words, e.g. "Pictures/Holidays"; the storage's own name for it where there is no better one. */
        fun title(folder: String): String = runCatching {
            DocumentsContract.getTreeDocumentId(Uri.parse(folder)).let { id -> id.substringAfter(':').ifEmpty { id } }
        }.getOrDefault(folder)
    }
}
