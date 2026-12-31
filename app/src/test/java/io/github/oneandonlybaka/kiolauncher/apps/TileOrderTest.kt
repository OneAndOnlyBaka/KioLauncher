// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class TileOrderTest {
    private val tiles = listOf("a", "b", "gone", "c")
    private val visible = setOf("a", "b", "c")

    @Test
    fun toggleAddsAndRemoves() {
        assertEquals(listOf("a", "b"), TileOrder.toggle(listOf("a"), "b"))
        assertEquals(listOf("a"), TileOrder.toggle(listOf("a", "b"), "b"))
    }

    @Test
    fun moveSwapsWithNeighbour() {
        assertEquals(listOf("b", "a", "gone", "c"), TileOrder.move(tiles, visible, "a", 1))
        assertEquals(listOf("b", "a", "gone", "c"), TileOrder.move(tiles, visible, "b", -1))
    }

    @Test
    fun moveSkipsInvisibleTiles() {
        assertEquals(listOf("a", "c", "gone", "b"), TileOrder.move(tiles, visible, "b", 1))
        assertEquals(listOf("a", "c", "gone", "b"), TileOrder.move(tiles, visible, "c", -1))
    }

    @Test
    fun moveAtEdgesIsNoOp() {
        assertEquals(tiles, TileOrder.move(tiles, visible, "a", -1))
        assertEquals(tiles, TileOrder.move(tiles, visible, "c", 1))
        assertEquals(tiles, TileOrder.move(tiles, visible, "missing", 1))
    }

    @Test
    fun encodeDecodeRoundTrip() {
        assertEquals(tiles, TileOrder.decode(TileOrder.encode(tiles)))
        assertEquals(emptyList<String>(), TileOrder.decode(null))
        assertEquals(listOf("a", "b"), TileOrder.decode("a\n\n b \na"))
    }

    @Test
    fun aStoredListNeverHoldsATileTwice() {
        assertEquals(listOf("a", "b"), TileOrder.decode("a\nb\na\n b \n\n\r\na"))
        assertEquals(emptyList<String>(), TileOrder.decode(null))
        assertEquals(emptyList<String>(), TileOrder.decode(" \n\t\n"))
        assertEquals(emptyList<String>(), TileOrder.decode(TileOrder.encode(emptyList())))
    }

    @Test
    fun movingWhatIsNotThereChangesNothing() {
        val tiles = listOf("a", "b", "c")
        assertEquals(tiles, TileOrder.move(tiles, tiles.toSet(), "x", 1))
        assertEquals(tiles, TileOrder.move(tiles, tiles.toSet(), "b", 0))
        assertEquals(emptyList<String>(), TileOrder.move(emptyList(), emptySet(), "a", 1))
        // No other tile can be seen: there is nothing to change places with.
        assertEquals(tiles, TileOrder.move(tiles, setOf("b"), "b", 1))
        assertEquals(tiles, TileOrder.move(tiles, emptySet(), "b", -1))
    }

    @Test
    fun aLargeStepIsStillOnePlace() {
        val tiles = listOf("a", "b", "c", "d")
        assertEquals(listOf("a", "c", "b", "d"), TileOrder.move(tiles, tiles.toSet(), "b", 7))
        assertEquals(listOf("b", "a", "c", "d"), TileOrder.move(tiles, tiles.toSet(), "b", Int.MIN_VALUE))
    }

    @Test
    fun movingKeepsEveryTile() {
        val tiles = listOf("a", "gone", "b", "gone too", "c")
        val visible = setOf("a", "b", "c")
        var now = tiles
        repeat(5) { now = TileOrder.move(now, visible, "a", 1) }
        assertEquals(tiles.sorted(), now.sorted())
        assertEquals(listOf("b", "c", "a"), now.filter { it in visible })
        assertEquals(listOf("gone", "gone too"), now.filter { it !in visible })
    }

    @Test
    fun removingWhatIsNotThereChangesNothing() {
        assertEquals(listOf("a"), TileOrder.remove(listOf("a"), "b"))
        assertEquals(emptyList<String>(), TileOrder.remove(emptyList(), "b"))
        assertEquals(listOf("a"), TileOrder.toggle(emptyList(), "a"))
    }
}
