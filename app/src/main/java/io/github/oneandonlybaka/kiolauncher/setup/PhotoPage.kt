// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import android.content.Context
import androidx.annotation.StringRes
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.assist.HaFailure
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.photos.AlbumJson
import io.github.oneandonlybaka.kiolauncher.photos.PhotoAlbum
import io.github.oneandonlybaka.kiolauncher.photos.PhotoFolder
import io.github.oneandonlybaka.kiolauncher.photos.PhotoKind
import io.github.oneandonlybaka.kiolauncher.photos.PhotoUploads
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Which photos the clock with the photos shows: chosen from Home Assistant's media or uploaded here. */
internal class PhotoPage(
    private val context: Context,
    private val settings: Settings,
    private val album: PhotoAlbum,
    private val uploads: PhotoUploads,
    /** Called when other photos were chosen, so that open settings on the tablet start again. */
    private val onChanged: suspend () -> Unit,
) {
    private fun text(id: Int, vararg args: Any) = SetupHttp.escape(context.getString(id, *args))

    /** The page as it is; [good] and [bad] tell what has just happened. */
    fun show(good: String? = null, bad: List<String> = emptyList()): String = buildString {
        val chosen = runBlocking { settings.config.first() }.photoFolder
        val names = uploads.names.value
        if (good != null) append("<p class=\"ok\">${SetupHttp.escape(good)}</p>")
        bad.forEach { append("<p class=\"err\">${SetupHttp.escape(it)}</p>") }
        append("<p><small>${text(R.string.photo_folder_hint)}</small></p><p>${SetupHttp.escape(title(context, chosen, album, uploads))}</p>")
        if (chosen.isNotEmpty()) append(form("/photos/source", button("to", "", R.string.photo_folder_remove)))

        append("<h2>${text(R.string.photo_album)}</h2><small>${text(R.string.photo_album_hint)}</small>")
        append(form("/photos/album", button("at", "", R.string.photo_album_choose)))

        append("<h2>${text(R.string.photo_upload)}</h2><small>${text(R.string.photo_upload_hint)}</small>")
        append("<form method=\"post\" action=\"$UPLOAD\" enctype=\"multipart/form-data\">")
        append("<input type=\"file\" name=\"$FILES\" accept=\"image/*\" multiple required aria-label=\"${text(R.string.photo_upload)}\">")
        append("<button type=\"submit\">${text(R.string.photo_upload_send)}</button></form>")
        if (names.isEmpty()) return@buildString
        append("<h2>${text(R.string.photo_uploads, names.size)}</h2>")
        if (chosen != PhotoKind.UPLOADS) append(form("/photos/source", button("to", PhotoKind.UPLOADS, R.string.photo_uploads_show)))
        append("<form method=\"post\" action=\"/photos/delete\">")
        for (name in names) append("<label><input type=\"checkbox\" name=\"${mark(name)}\"> ${SetupHttp.escape(name)}</label>")
        append(button("which", "marked", R.string.photo_delete_marked)).append(button("which", "all", R.string.photo_delete_all)).append("</form>")
    }

    /** Opens the folder that was tapped, or takes the one that is open. */
    fun album(request: HttpRequest, stillSignedIn: () -> Boolean): String {
        val sent = SetupHttp.form(request)
        val use = sent["use"]
        val id = use ?: sent["at"].orEmpty()
        if (id.isNotEmpty() && !AlbumJson.isAlbum(id)) return show()
        val opened = runBlocking { album.open(id) }
        val page = opened.page ?: return show(bad = listOf(problem(context, opened.failure)))
        if (use != null && use.isNotEmpty()) {
            // Home Assistant may have taken its time, and the page may be off by now.
            if (!stillSignedIn()) return show()
            album.remember(use, page.title)
            choose(use)
            return show(good = context.getString(R.string.setup_web_saved))
        }
        return buildString {
            append("<h2>${if (id.isEmpty()) "Home Assistant" else SetupHttp.escape(page.title)}</h2>")
            append("<form method=\"post\" action=\"/photos/album\">")
            if (id.isNotEmpty()) {
                append("<p>${text(R.string.photo_album_count, page.photos)}</p>")
                append("<button type=\"submit\" name=\"use\" value=\"${SetupHttp.escape(id)}\">${text(R.string.photo_album_use)}</button>")
                append(button("at", "", R.string.photo_album_top))
            }
            append("</form><form method=\"post\" action=\"/photos/album\" class=\"list\">")
            for (folder in page.folders.take(MAX_FOLDERS_SHOWN)) {
                append("<button type=\"submit\" name=\"at\" value=\"${SetupHttp.escape(folder.id)}\" class=\"alt\">${SetupHttp.escape(folder.name)}</button>")
            }
            append("</form><p><a href=\"$PATH\">${text(R.string.cancel)}</a></p>")
        }
    }

    fun source(request: HttpRequest): String {
        val to = SetupHttp.form(request)["to"]
        if (to != "" && to != PhotoKind.UPLOADS) return show()
        choose(to)
        return show(good = context.getString(R.string.setup_web_saved))
    }

    /** The same for a program. Null if [source] was taken, or why not. */
    fun take(source: String, stillSignedIn: () -> Boolean): String? {
        if (AlbumJson.isAlbum(source)) {
            val opened = runBlocking { album.open(source) }
            val page = opened.page ?: return opened.failure?.let(SetupStatus::name) ?: "not_found"
            if (!stillSignedIn()) return "not_paired"
            album.remember(source, page.title)
        } else if (source.isNotEmpty() && source != PhotoKind.UPLOADS) {
            return "source"
        }
        choose(source)
        return null
    }

    fun delete(request: HttpRequest): String {
        val sent = SetupHttp.form(request)
        when (sent["which"]) {
            "all" -> uploads.deleteAll()
            "marked" -> uploads.delete { mark(it) in sent }
        }
        return show()
    }

    /** Takes over the photos while they arrive, one after the other. */
    fun upload(request: HttpRequest, stillSignedIn: () -> Boolean): String {
        val form = Multipart(request.rest ?: return show(), Multipart.boundary(request) ?: return show())
        var added = 0
        val unreadable = ArrayList<String>()
        var moreUnreadable = false
        var noRoom = 0
        while (true) {
            // Browsers send a file that was not chosen as one without a name.
            val name = form.nextFile(FILES) ?: break
            if (name.isEmpty()) continue
            val file = uploads.incoming()
            try {
                val whole = file.outputStream().use { form.copy(it, MAX_PHOTO_BYTES) }
                if (!stillSignedIn()) return ""
                when (if (whole) uploads.add(name, file) else PhotoUploads.Outcome.Unreadable) {
                    PhotoUploads.Outcome.Added -> added++
                    PhotoUploads.Outcome.Unreadable -> if (unreadable.size < MAX_NAMES_SHOWN) unreadable += name.take(MAX_NAME_SHOWN) else moreUnreadable = true
                    PhotoUploads.Outcome.NoRoom -> noRoom++
                }
            } finally {
                file.delete()
            }
        }
        // Whoever uploads photos and has chosen nothing wants to see these.
        if (added > 0 && runBlocking { settings.config.first() }.photoFolder.isEmpty()) choose(PhotoKind.UPLOADS)
        return show(
            good = if (added > 0) context.getString(R.string.photo_upload_done, added) else null,
            bad = listOfNotNull(
                unreadable.takeIf { it.isNotEmpty() }?.let { context.getString(R.string.photo_upload_unreadable, it.joinToString() + if (moreUnreadable) " …" else "") },
                if (noRoom > 0) context.getString(R.string.photo_upload_no_room, noRoom) else null,
            ),
        )
    }

    private fun choose(folder: String) = runBlocking {
        settings.update { it.copy(photoFolder = folder) }
        onChanged()
    }

    private fun form(action: String, body: String) = "<form method=\"post\" action=\"$action\">$body</form>"

    private fun button(name: String, value: String, @StringRes label: Int) =
        "<button type=\"submit\" name=\"$name\" value=\"$value\" class=\"alt\">${text(label)}</button>"

    /** Stands for a photo in the form, which could not hold hundreds of long names. */
    private fun mark(name: String) = "p" + MessageDigest.getInstance("SHA-256").digest(name.toByteArray()).take(MARK_BYTES).joinToString("") { "%02x".format(Locale.ROOT, it) }

    companion object {
        const val PATH = "/photos"
        const val UPLOAD = "/photos/upload"
        val TARGETS = setOf("/photos/album", "/photos/source", "/photos/delete", UPLOAD)

        /** For everything that is sent at once, and how long it may take. */
        const val MAX_UPLOAD_BYTES = 500L * 1024 * 1024
        const val MAX_UPLOAD_NANOS = 15L * 60 * 1_000_000_000
        private const val MAX_PHOTO_BYTES = 50L * 1024 * 1024
        private const val FILES = "photo"
        private const val MARK_BYTES = 8
        private const val MAX_NAME_SHOWN = 80
        private const val MAX_NAMES_SHOWN = 10
        private const val MAX_FOLDERS_SHOWN = 1_000

        /** Where the photos come from, in words; for the page and for the tablet. */
        fun title(context: Context, folder: String, album: PhotoAlbum, uploads: PhotoUploads): String = when (PhotoKind.of(folder)) {
            PhotoKind.None -> context.getString(R.string.photo_folder_none)
            PhotoKind.Folder -> context.getString(R.string.photo_folder_current, PhotoFolder.title(folder))
            PhotoKind.Album -> context.getString(R.string.photo_album_current, album.title(folder))
            PhotoKind.Uploads -> context.getString(R.string.photo_uploads, uploads.names.value.size)
        }

        fun problem(context: Context, failure: HaFailure?): String = when (failure) {
            null -> context.getString(R.string.photo_album_failed)
            HaFailure.NoAddress, HaFailure.NoToken, HaFailure.BadToken -> context.getString(R.string.music_problem_access)
            HaFailure.Plain -> context.getString(R.string.assist_problem_plain)
            HaFailure.BadCertificate -> context.getString(R.string.certificate_unknown, "Home Assistant")
            HaFailure.Unreachable -> context.getString(R.string.assist_problem_unreachable)
        }
    }
}
