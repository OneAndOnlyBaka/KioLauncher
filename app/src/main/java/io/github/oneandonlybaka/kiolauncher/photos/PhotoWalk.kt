// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** Something in a folder; what is neither a folder nor a photo is of no interest. */
class PhotoEntry(val id: String, val name: String, val isFolder: Boolean, val isPhoto: Boolean)

/** Finds the photos of a folder and of those below it, whatever kind of storage it lies on. */
class PhotoWalk(private val maxFolders: Int) {
    /**
     * The photos below [root] in the order they are shown; null if [children] says that [root] itself
     * cannot be read. [children] gives what lies directly in a folder, at most as many as it is told.
     */
    suspend fun photos(root: String, children: suspend (id: String, most: Int) -> List<PhotoEntry>?): List<Photo>? {
        val photos = ArrayList<Photo>()
        // Each folder's photos before its subfolders, so that the limit cuts off the end and not something in between.
        val open = ArrayDeque(listOf(emptyList<String>() to root))
        // An album may be made of a folder and another one inside it: each counts once.
        val met = HashSet<String>()
        var seen = 0
        var read = 0
        while (open.isNotEmpty() && photos.size < MAX_PHOTOS && seen < maxFolders && read < MAX_ENTRIES) {
            coroutineContext.ensureActive()
            val (path, id) = open.removeFirst()
            if (!met.add(id)) continue
            val entries = children(id, MAX_ENTRIES - read)?.take(MAX_ENTRIES - read)
            // Only the chosen folder itself has to be there: one below it may just have been deleted.
            if (entries == null && path.isEmpty()) return null
            seen++
            read += entries.orEmpty().size
            named(entries.orEmpty().filter { it.isPhoto }).mapTo(photos) { (name, entry) -> Photo(path + name, entry.id) }
            if (path.size < MAX_DEPTH) open.addAll(0, named(entries.orEmpty().filter { it.isFolder }).map { (name, entry) -> path + name to entry.id })
        }
        return photos.take(MAX_PHOTOS)
    }

    /**
     * In the order of their names. The slide show tells photos apart by these, but albums may hold
     * several of one name: the others get a number.
     */
    private fun named(entries: List<PhotoEntry>): List<Pair<String, PhotoEntry>> {
        val taken = entries.mapTo(HashSet()) { it.name }
        val met = HashMap<String, Int>()
        return entries.sortedBy { it.id }.map { entry ->
            var number = met[entry.name] ?: 0
            var name = entry.name
            if (number > 0) do name = "${entry.name} (${++number})" while (!taken.add(name)) else number = 1
            met[entry.name] = number
            name to entry
        }.sortedWith(compareBy(PhotoOrder.names) { it.first })
    }

    companion object {
        const val MAX_PHOTOS = 5_000

        /** Files and folders looked at in all. */
        private const val MAX_ENTRIES = 20_000
        private const val MAX_DEPTH = 10
    }
}
