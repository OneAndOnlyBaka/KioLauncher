// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import androidx.compose.ui.graphics.ImageBitmap
import java.io.IOException

/** One picture: its [path] below the chosen folder, and what the place it comes from calls it. */
data class Photo(val path: List<String>, val id: String) {
    val name get() = path.last()
}

/** A photo ready to be shown, and what is known about it. */
class Picture(val image: ImageBitmap, val caption: Caption = Caption())

/** Where the photos come from; apart from [PhotoFrame] so that this can be tested without Android. */
interface PhotoSource {
    /** All photos of [folder] in the order they are shown; null if it cannot be reached. */
    suspend fun list(folder: String): List<Photo>?

    /** Whether the last [list] had to do without the place itself, so that it is worth asking again soon. */
    val cutOff: Boolean get() = false

    /**
     * The picture, upright and no larger than needed; null if it cannot be read.
     *
     * @throws SourceGone if nothing is wrong with the picture, but the way to it is cut off.
     */
    suspend fun load(folder: String, photo: Photo): Picture?
}

/** The place the photos come from does not answer any more; what [PhotoSource.list] says now is what is left. */
class SourceGone : IOException("the photos cannot be reached")

/** The three kinds of places photos come from. Which one is meant can be told from the stored text. */
enum class PhotoKind {
    None, Folder, Album, Uploads;

    companion object {
        /** Stands for the photos that were sent to the tablet over the setup page. */
        const val UPLOADS = "uploads:"

        /** How Home Assistant begins the ids of its media. */
        const val ALBUM_SCHEME = "media-source://"

        fun of(folder: String) = when {
            folder.isEmpty() -> None
            folder == UPLOADS -> Uploads
            folder.startsWith(ALBUM_SCHEME) -> Album
            else -> Folder
        }
    }
}

/** Asks the place that the chosen folder belongs to. */
class PhotoPlaces(private val folder: PhotoSource, private val album: PhotoSource, private val uploads: PhotoSource) : PhotoSource {
    @Volatile private var asked: PhotoSource? = null
    override val cutOff get() = asked?.cutOff == true

    override suspend fun list(folder: String): List<Photo>? {
        asked = place(folder)
        return asked?.list(folder)
    }

    override suspend fun load(folder: String, photo: Photo) = place(folder)?.load(folder, photo)

    private fun place(folder: String) = when (PhotoKind.of(folder)) {
        PhotoKind.None -> null
        PhotoKind.Folder -> this.folder
        PhotoKind.Album -> album
        PhotoKind.Uploads -> uploads
    }
}
