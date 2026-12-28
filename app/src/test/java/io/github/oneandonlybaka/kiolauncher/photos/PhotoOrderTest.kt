// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoOrderTest {
    private fun sorted(vararg names: String) = names.toList().shuffled(java.util.Random(7)).sortedWith(PhotoOrder.names)

    @Test
    fun numbersCountAsNumbers() {
        val names = arrayOf("Photo 1.jpg", "photo 2.jpg", "Photo 10.jpg", "Photo 10b.jpg", "Photo 99999999999999999999999.jpg", "Zoo.jpg")
        assertEquals(names.toList(), sorted(*names))
        assertEquals(listOf("IMG_20260102_1.jpg", "IMG_20260102_9.jpg", "IMG_20260110_1.jpg"), sorted("IMG_20260110_1.jpg", "IMG_20260102_9.jpg", "IMG_20260102_1.jpg"))
    }

    @Test
    fun namesThatDifferAreNeverTheSame() {
        for ((a, b) in listOf("a1" to "a01", "A" to "a", "a001b" to "a1b")) {
            assert(PhotoOrder.names.compare(a, b) != 0)
            assertEquals(-Integer.signum(PhotoOrder.names.compare(a, b)), Integer.signum(PhotoOrder.names.compare(b, a)))
        }
    }

    @Test
    fun aFoldersPhotosComeBeforeItsSubfolders() {
        val paths = listOf(listOf("z.jpg"), listOf("Album 2", "a.jpg"), listOf("Album 2", "Deep", "a.jpg"), listOf("Album 10", "a.jpg"))
        assertEquals(paths, paths.reversed().sortedWith(PhotoOrder.paths))
    }

    @Test
    fun theNextOneFollowsAlsoWhenTheLastIsGone() {
        val photos = listOf("a", "c", "d").map { Photo(listOf(it), it) }
        fun after(last: String?, vararg without: String) = PhotoOrder.after(photos, last?.let(::listOf), without.map { listOf(it) }.toSet())?.name
        assertEquals("a", after(null))
        assertEquals("c", after("a"))
        assertEquals("c", after("b"))
        assertEquals("a", after("d"))
        assertEquals("c", after("d", "a"))
        assertNull(after("a", "a", "c", "d"))
        assertNull(PhotoOrder.after(emptyList(), null, emptySet()))
    }
}
