// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A folder among Home Assistant's media, as it opens when somebody looks through them. */
class AlbumPage(val title: String, val entries: List<PhotoEntry>) {
    val folders get() = entries.filter { it.isFolder }
    val photos get() = entries.count { it.isPhoto }
}

/** The photos an album had when it was last looked at, and at which Home Assistant. */
class AlbumIndex(val server: String, val album: String, val photos: List<Photo>)

/** What Home Assistant says about its media, and the list of them that is kept. */
object AlbumJson {
    private const val MAX_ID = 2_048
    private const val MAX_TITLE = 200
    private const val MAX_ENTRIES = 20_000

    /** Whether [id] can be chosen: a folder of some source, but not the list of all sources. */
    fun isAlbum(id: String) = id.startsWith(PhotoKind.ALBUM_SCHEME) && id.length in PhotoKind.ALBUM_SCHEME.length + 1..MAX_ID

    /** The result of `media_source/browse_media`, or null if it is an error. */
    fun parsePage(answer: JsonObject): AlbumPage? {
        val result = answer["result"] as? JsonObject ?: return null
        val entries = (result["children"] as? JsonArray).orEmpty().take(MAX_ENTRIES).mapNotNull { child ->
            val entry = child as? JsonObject ?: return@mapNotNull null
            val id = entry.text("media_content_id")?.takeIf(::isAlbum) ?: return@mapNotNull null
            val type = entry.text("media_content_type").orEmpty()
            val isFolder = (entry["can_expand"] as? JsonPrimitive)?.booleanOrNull == true
            // Some sources say so only in the class, others only in the type. Android cannot decode drawings made of lines.
            val isPhoto = !isFolder && (entry.text("media_class") == "image" || type.startsWith("image/")) && !type.startsWith("image/svg")
            // Without a title the end of the id stands in, which is as little to be trusted: as short and as clean as a title.
            val name = title(entry.text("title")) ?: title(id.trimEnd('/').substringAfterLast('/')) ?: return@mapNotNull null
            if (isFolder || isPhoto) PhotoEntry(id, name, isFolder, isPhoto) else null
        }
        return AlbumPage(title(result.text("title")).orEmpty(), entries)
    }

    /** A slash parts the names of a path, so none may have one of its own. */
    private fun title(text: String?) = text?.map { if (it == '/' || it.isISOControl()) '_' else it }?.joinToString("")?.trim()?.take(MAX_TITLE)?.ifEmpty { null }

    /**
     * Where the photo named in the result of `media_source/resolve_media` can be fetched. Null if
     * there is an error, or if it does not lie at the Home Assistant the tablet is set to: whatever
     * its media sources name, the tablet asks nobody else.
     */
    fun address(answer: JsonObject, base: String): String? {
        val url = (answer["result"] as? JsonObject)?.text("url") ?: return null
        return when {
            url.startsWith("/") -> base.trimEnd('/') + url
            DashboardUrl.origin(url).let { it.isNotEmpty() && it.equals(DashboardUrl.origin(base), ignoreCase = true) } -> url
            else -> null
        }
    }

    fun encode(index: AlbumIndex): String = buildJsonObject {
        put("server", index.server)
        put("album", index.album)
        put("photos", buildJsonArray {
            for (photo in index.photos) add(buildJsonArray {
                add(photo.id)
                photo.path.forEach { add(it) }
            })
        })
    }.toString()

    /** Null if it is not what [encode] writes. */
    fun decode(text: String): AlbumIndex? = runCatching {
        val root = Json.parseToJsonElement(text) as JsonObject
        val photos = (root["photos"] as JsonArray).map { photo ->
            val parts = (photo as JsonArray).map { (it as JsonPrimitive).content }
            require(parts.size >= 2)
            Photo(parts.drop(1), parts.first())
        }
        AlbumIndex(root.text("server")!!, root.text("album")!!, photos)
    }.getOrNull()
}
