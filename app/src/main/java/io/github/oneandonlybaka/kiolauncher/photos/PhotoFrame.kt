// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import android.os.SystemClock
import io.github.oneandonlybaka.kiolauncher.data.Config
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Why there is nothing to show. */
enum class FolderTrouble { NoneChosen, Unreachable, Empty }

/**
 * A photo lying on the table.
 *
 * @property serial counts up; a print lies above all with a smaller one.
 * @property place which of the [PhotoFrame.PLACES] it fell on.
 * @property fellAt when, in milliseconds since the start of the device.
 */
class Print(val serial: Int, val place: Int, val path: List<String>, val picture: Picture, val fellAt: Long)

/**
 * What lies on the table. Where two prints share a place, the lower one is about to disappear
 * below the other.
 */
class Table(
    val prints: List<Print> = emptyList(),
    val trouble: FolderTrouble? = null,
    /** The file name of a photo that could not be read. */
    val unreadable: String? = null,
)

/**
 * The slide show of the clock with the photos: which pictures lie on the table, and when the next
 * one falls onto it. Works only while [run] does, which is while the clock can be seen.
 */
class PhotoFrame(
    private val source: PhotoSource,
    private val config: Flow<Config>,
    private val bookmark: Bookmark,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    /** Remembers the last photo shown over a restart. */
    interface Bookmark {
        fun read(folder: String): List<String>?
        fun write(folder: String, path: List<String>)
    }

    private val _table = MutableStateFlow(Table())
    val table: StateFlow<Table> = _table

    private var folder = ""
    private var photos: List<Photo>? = null
    private var listedAt = 0L
    private var listAgain = true
    private var last: List<String>? = null
    private var serial = 0
    private var fellAt = 0L

    /** Photos that could not be read and are not tried again in this pass. */
    private val skipped = HashSet<List<String>>()

    /** Those to be named: struck off once they can be read or are gone. */
    private val unreadable = LinkedHashSet<List<String>>()

    /** Shows photos until it is cancelled. Goes on where it stopped. */
    suspend fun run() {
        config.map { it.photoFolder to it.photoSeconds }.distinctUntilChanged().collectLatest { (folder, seconds) ->
            open(folder)
            if (folder.isEmpty()) return@collectLatest
            // Back in sight, the prints from before still lie there and have their time.
            if (_table.value.prints.isNotEmpty()) delay(waitMs(seconds * 1000L))
            while (true) {
                step()
                delay(waitMs(seconds * 1000L))
            }
        }
    }

    internal fun open(folder: String) {
        // Whatever happened meanwhile, the folder is looked at anew when the clock comes into sight.
        listAgain = true
        if (folder != this.folder || folder.isEmpty()) {
            this.folder = folder
            photos = null
            last = if (folder.isEmpty()) null else bookmark.read(folder)
            fellAt = 0L
            unreadable.clear()
            _table.value = Table(trouble = FolderTrouble.NoneChosen.takeIf { folder.isEmpty() })
        }
    }

    /** How long until the next print: at once while the table is not yet full. */
    internal fun waitMs(interval: Long): Long {
        val listed = photos
        if (listed.isNullOrEmpty()) return RETRY_MS
        val lying = _table.value.prints.distinctBy { it.place }.size
        if (lying < minOf(PLACES, listed.size - skipped.size)) return FILLING_MS
        return (fellAt + interval - clock()).coerceAtLeast(FILLING_MS)
    }

    /** Lets the next print fall, if there is one that does not lie there already. */
    internal suspend fun step() {
        if (listAgain || photos.isNullOrEmpty() || clock() - listedAt >= LIST_AGAIN_MS) {
            list()
            // They get another chance: a file may only have been half copied.
            skipped.clear()
        } else if (source.cutOff && clock() - listedAt >= CUT_OFF_MS) {
            list()
        }
        val top = _table.value.prints.groupBy { it.place }.map { (_, there) -> there.maxBy { it.serial } }
        fun stillThere() = top.filter { print -> photos.orEmpty().any { it.path == print.path } }
        val failures = skipped.size
        fun lyingPaths() = stillThere().mapTo(HashSet()) { it.path }
        val next = try {
            nextReadable(photos.orEmpty(), lyingPaths())
        } catch (e: SourceGone) {
            // On with what is left without a connection. Should even that be missing, the next print has to wait.
            list()
            try {
                nextReadable(photos.orEmpty(), lyingPaths())
            } catch (e: SourceGone) {
                null
            }
        }
        // What cannot be read may just have been deleted, and is then nothing to complain about.
        if (skipped.size > failures && clock() - listedAt >= LOOK_AGAIN_MS) list()
        val listed = photos.orEmpty()
        val lying = stillThere()
        if (next == null) {
            show(lying, listed)
            // Nothing changes on this table, so it is enough to look again after the usual time.
            fellAt = clock()
            return
        }
        val (photo, picture) = next
        if (last?.let { PhotoOrder.paths.compare(photo.path, it) <= 0 } == true) listAgain = true
        last = photo.path
        fellAt = clock()
        val taken = lying.map { it.place }
        val place = (0 until PLACES).firstOrNull { it !in taken } ?: lying.minBy { it.serial }.place
        show(lying + Print(serial++, place, photo.path, picture, fellAt), listed)
    }

    private fun show(prints: List<Print>, listed: List<Photo>) {
        val trouble = when {
            photos == null -> FolderTrouble.Unreachable
            listed.isEmpty() -> FolderTrouble.Empty
            else -> null
        }
        _table.value = Table(prints.sortedBy { it.serial }, trouble, unreadable.lastOrNull()?.last())
    }

    private suspend fun list() {
        photos = source.list(folder)
        listedAt = clock()
        listAgain = false
        val there = photos.orEmpty().mapTo(HashSet()) { it.path }
        skipped.retainAll(there)
        unreadable.retainAll(there)
    }

    private suspend fun nextReadable(listed: List<Photo>, lying: Set<List<String>>): Pair<Photo, Picture>? {
        var from = last
        repeat(MAX_TRIES) {
            val photo = PhotoOrder.after(listed, from, without = lying + skipped) ?: return null
            // Noted before it is read: should a picture bring the launcher down, it goes on behind it after the restart.
            bookmark.write(folder, photo.path)
            val picture = source.load(folder, photo)
            if (picture != null) {
                unreadable -= photo.path
                return photo to picture
            }
            from = photo.path
            skipped += photo.path
            unreadable += photo.path
        }
        return null
    }

    companion object {
        const val PLACES = 4

        /** Between the first prints, so that they fall one after the other. */
        private const val FILLING_MS = 700L

        /** A memory card may be put back, or the folder filled. */
        private const val RETRY_MS = 30_000L
        private const val LIST_AGAIN_MS = 600_000L

        /** How soon it is tried again to get at all photos and not only those that are here. */
        private const val CUT_OFF_MS = 60_000L

        /** A folder looked at less than this ago is not looked at again because of a broken file. */
        private const val LOOK_AGAIN_MS = 5_000L

        /** How many broken files in a row are tried at once. */
        private const val MAX_TRIES = 20
    }
}
