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
}
