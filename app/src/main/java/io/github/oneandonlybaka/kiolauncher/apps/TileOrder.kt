// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.apps

/** Pure list operations on the ordered tile keys (package names). */
object TileOrder {

    /** Adds [key] at the end, or removes it if it is already present. */
    fun toggle(tiles: List<String>, key: String): List<String> =
        if (key in tiles) tiles - key else tiles + key

    fun remove(tiles: List<String>, key: String): List<String> = tiles - key

    /**
     * Moves [key] by one position among the [visible] tiles (delta -1 = left, +1 = right).
     * Tiles that are stored but not visible (app not installed) keep their relative place.
     */
    fun move(tiles: List<String>, visible: Set<String>, key: String, delta: Int): List<String> {
        val from = tiles.indexOf(key)
        if (from < 0 || delta == 0) return tiles
        val step = if (delta > 0) 1 else -1
        var to = from + step
        while (to in tiles.indices && tiles[to] !in visible) to += step
        if (to !in tiles.indices) return tiles
        return tiles.toMutableList().apply {
            this[from] = tiles[to]
            this[to] = key
        }
    }

    fun encode(tiles: List<String>): String = tiles.joinToString("\n")

    fun decode(raw: String?): List<String> =
        raw.orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}
