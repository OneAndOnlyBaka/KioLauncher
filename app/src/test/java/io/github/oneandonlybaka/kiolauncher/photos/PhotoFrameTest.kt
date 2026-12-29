// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoFrameTest {
    private object Pixels : ImageBitmap {
        override val width = 4
        override val height = 3
        override val colorSpace: ColorSpace get() = ColorSpaces.Srgb
        override val hasAlpha = false
        override val config = ImageBitmapConfig.Argb8888
        override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
        override fun prepareToDraw() = Unit
    }

    private var files: List<String>? = emptyList()
    private val broken = HashSet<String>()
    private var fatal: String? = null

    /** What is on the tablet while the way to the others is cut off. */
    private var kept: Set<String>? = null
    private val tried = ArrayList<String>()
    private val marks = HashMap<String, List<String>>()
    private var time = 1_000L

    private fun frame() = PhotoFrame(
        source = object : PhotoSource {
            override suspend fun list(folder: String): List<Photo>? {
                cutOff = kept != null
                val here = files?.filter { kept == null || it in kept!! } ?: return null
                return if (here.isEmpty() && files!!.isNotEmpty()) null else here.map { Photo(listOf(it), it) }
            }
            override var cutOff = false
            override suspend fun load(folder: String, photo: Photo): Picture? {
                tried += photo.name
                if (kept != null && photo.name !in kept!!) throw SourceGone()
                if (photo.name == fatal) throw StackOverflowError()
                return Picture(Pixels).takeIf { photo.name in files.orEmpty() && photo.name !in broken }
            }
        },
        config = emptyFlow(),
        bookmark = object : PhotoFrame.Bookmark {
            override fun read(folder: String) = marks[folder]
            override fun write(folder: String, path: List<String>) { marks[folder] = path }
        },
        clock = { time },
    ).apply { open("folder") }

    private fun PhotoFrame.steps(count: Int) = runBlocking {
        repeat(count) {
            time += waitMs(INTERVAL)
            step()
        }
    }

    /** What lies uppermost on each place. */
    private fun PhotoFrame.seen() = table.value.prints.groupBy { it.place }.toSortedMap().values.map { there -> there.maxBy { it.serial }.path.last() }

    @Test
    fun printsFallOnOnePlaceAfterTheOther() {
        files = ('a'..'g').map { it.toString() }
        val frame = frame()
        frame.steps(4)
        assertEquals(listOf("a", "b", "c", "d"), frame.seen())
        assertEquals(4, frame.table.value.prints.size)
        assertEquals(INTERVAL, frame.waitMs(INTERVAL))
        frame.steps(1)
        assertEquals(listOf("e", "b", "c", "d"), frame.seen())
        // The one below is kept until the new one has landed on it, and no longer.
        assertEquals(5, frame.table.value.prints.size)
        frame.steps(1)
        assertEquals(listOf("e", "f", "c", "d"), frame.seen())
        assertEquals(5, frame.table.value.prints.size)
        frame.steps(2)
        assertEquals(listOf("e", "f", "g", "a"), frame.seen())
    }

    @Test
    fun fewPhotosLieStill() {
        files = listOf("a", "b")
        val frame = frame()
        frame.steps(6)
        assertEquals(listOf("a", "b"), frame.seen())
        assertEquals(2, tried.size)
        assertEquals(INTERVAL, frame.waitMs(INTERVAL))
    }

    @Test
    fun goesOnWhereItStopped() {
        files = ('a'..'g').map { it.toString() }
        frame().steps(3)
        files = files!! - "c"
        val again = frame()
        again.steps(4)
        assertEquals(listOf("d", "e", "f", "g"), again.seen())
        // In sight again after a moment: what lies there keeps its time.
        time += 10_000
        again.open("folder")
        assertEquals(INTERVAL - 10_000, again.waitMs(INTERVAL))
        assertEquals(4, again.seen().size)
    }

    @Test
    fun aPhotoThatBringsItDownIsNotTheFirstAgain() {
        files = listOf("a", "b", "c", "d", "e", "f")
        broken += "b"
        frame().steps(1)
        fatal = "b"
        assertThrows(StackOverflowError::class.java) { frame().steps(1) }
        val after = frame()
        after.steps(1)
        assertEquals(listOf("c"), after.seen())
    }

    @Test
    fun aBrokenPhotoIsSkippedAndNamed() {
        files = listOf("a", "b", "c")
        broken += "b"
        val frame = frame()
        frame.steps(8)
        assertEquals(listOf("a", "c"), frame.seen())
        assertEquals("b", frame.table.value.unreadable)
        // Not tried over and over.
        assertEquals(1, tried.count { it == "b" })
        assertEquals(INTERVAL, frame.waitMs(INTERVAL))
        broken.clear()
        frame.steps(25)
        assertEquals(setOf("a", "b", "c"), frame.seen().toSet())
        assertNull(frame.table.value.unreadable)
    }

    @Test
    fun onlyBrokenPhotosDoNotKeepItBusy() {
        files = (1..50).map { "$it" }
        broken += files!!
        val frame = frame()
        frame.steps(4)
        assertEquals(50, tried.size)
        assertEquals(INTERVAL, frame.waitMs(INTERVAL))
        assertTrue(frame.table.value.unreadable != null)
    }

    @Test
    fun aDeletedPhotoIsNoBrokenOne() {
        files = ('a'..'f').map { it.toString() }
        val frame = frame()
        frame.steps(4)
        files = files!! - "e"
        frame.steps(1)
        assertNull(frame.table.value.unreadable)
        assertEquals(listOf("f", "b", "c", "d"), frame.seen())
    }

    @Test
    fun withoutAConnectionItGoesOnWithWhatIsHere() {
        files = ('a'..'j').map { it.toString() }
        val frame = frame()
        frame.steps(5)
        assertEquals(listOf("e", "b", "c", "d"), frame.seen())
        kept = ('a'..'f').map { it.toString() }.toSet()
        frame.steps(5)
        assertEquals(4, frame.seen().toSet().size)
        assertTrue(frame.seen().all { it in kept!! })
        assertNull(frame.table.value.trouble)
        assertNull(frame.table.value.unreadable)
        // Back again, the others are there within a minute or so.
        kept = null
        frame.steps(3)
        assertTrue(frame.seen().any { it > "f" })
        // Nothing is left at all.
        kept = emptySet()
        frame.open("folder")
        frame.steps(1)
        assertEquals(FolderTrouble.Unreachable, frame.table.value.trouble)
    }

    @Test
    fun theTableIsEmptyWithoutAFolder() {
        files = listOf("a", "b")
        val frame = frame()
        frame.steps(2)
        files = null
        frame.open("folder")
        frame.steps(1)
        assertEquals(FolderTrouble.Unreachable, frame.table.value.trouble)
        assertEquals(0, frame.table.value.prints.size)
        files = emptyList()
        frame.steps(1)
        assertEquals(FolderTrouble.Empty, frame.table.value.trouble)
        files = listOf("a")
        frame.steps(1)
        assertNull(frame.table.value.trouble)
        assertEquals(listOf("a"), frame.seen())
        frame.open("")
        assertEquals(FolderTrouble.NoneChosen, frame.table.value.trouble)
        assertEquals(0, frame.table.value.prints.size)
    }

    @Test
    fun withoutPhotosItLooksAgainLaterAndShowsNothing() {
        files = emptyList()
        val frame = frame()
        frame.steps(3)
        assertEquals(FolderTrouble.Empty, frame.table.value.trouble)
        assertEquals(0, frame.table.value.prints.size)
        assertEquals(0, tried.size)
        // Not after the time of a print, which may be a few seconds, but after its own.
        assertEquals(30_000L, frame.waitMs(5_000))
        assertEquals(30_000L, frame.waitMs(3_600_000))
    }

    @Test
    fun aSinglePhotoLiesAloneAndIsReadOnce() {
        files = listOf("only")
        val frame = frame()
        frame.steps(50)
        assertEquals(listOf("only"), frame.seen())
        assertEquals(1, frame.table.value.prints.size)
        assertEquals(listOf("only"), tried)
        assertNull(frame.table.value.trouble)
    }

    @Test
    fun veryManyPhotosEachHaveTheirTurnBeforeTheFirstComesAgain() {
        files = List(1_200) { "p$it" }
        val frame = frame()
        frame.steps(files!!.size)
        assertEquals(files, tried)
        frame.steps(3)
        assertEquals(listOf("p0", "p1", "p2"), tried.takeLast(3))
        assertEquals(listOf("p1196", "p1197", "p1198", "p1199", "p0", "p1", "p2").takeLast(4).toSet(), frame.seen().toSet())
    }

    @Test
    fun noPhotoEverLiesThereTwice() {
        for (count in 1..9) {
            tried.clear()
            marks.clear()
            files = List(count) { "p$it" }
            val frame = frame()
            repeat(30) {
                frame.steps(1)
                val lying = frame.seen()
                assertEquals("$count photos: $lying", lying.size, lying.toSet().size)
                assertTrue("$count photos: $lying", lying.size <= minOf(count, PhotoFrame.PLACES))
                // Where a new print covers an old one there are two for a moment, never more.
                assertTrue(frame.table.value.prints.groupBy { it.place }.values.all { it.size <= 2 })
            }
            assertEquals(minOf(count, PhotoFrame.PLACES), frame.seen().size)
        }
    }

    @Test
    fun photosThatAreGoneLeaveTheTable() {
        files = ('a'..'f').map { it.toString() }
        val frame = frame()
        frame.steps(4)
        files = listOf("x")
        time += 600_000
        frame.steps(1)
        assertEquals(listOf("x"), frame.seen())
        files = emptyList()
        time += 600_000
        frame.steps(1)
        assertEquals(emptyList<String>(), frame.seen())
        assertEquals(FolderTrouble.Empty, frame.table.value.trouble)
    }

    @Test
    fun aTimeBetweenPrintsThatIsNoneStillLeavesThemAMoment() {
        files = ('a'..'f').map { it.toString() }
        val frame = frame()
        frame.steps(4)
        assertEquals(700L, frame.waitMs(0))
        assertEquals(700L, frame.waitMs(-60_000))
        time += 1_000_000_000
        assertEquals(700L, frame.waitMs(INTERVAL))
    }

    @Test
    fun whatIsShownIsNotedPerFolder() {
        files = ('a'..'f').map { it.toString() }
        val frame = frame()
        frame.steps(2)
        assertEquals(listOf("b"), marks["folder"])
        frame.open("other")
        assertEquals(0, frame.table.value.prints.size)
        frame.steps(1)
        // Another folder begins at its own beginning, and the first one's place is not lost.
        assertEquals(listOf("a"), frame.seen())
        assertEquals(listOf("b"), marks["folder"])
        assertEquals(listOf("a"), marks["other"])
    }

    private companion object {
        const val INTERVAL = 30_000L
    }
}
