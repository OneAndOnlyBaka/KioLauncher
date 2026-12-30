// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.board

import java.io.InputStream

/**
 * The outlines of the Material Design Icons, which Home Assistant uses, without the logos of brands. The file is made
 * by the build (task `MdiIcons`): one icon on a line, its name, a space and the path of its picture, 24 by 24.
 *
 * There are thousands and only a handful is ever needed, so the file is read through for each new one instead of being
 * kept in memory.
 */
class IconBook(private val open: () -> InputStream) {
    private val found = object : LinkedHashMap<String, String>(REMEMBERED, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > REMEMBERED
    }

    /** The path of the icon [name], such as `mdi:washing-machine`, or null if there is none. Reads a file. */
    @Synchronized
    fun outline(name: String): String? {
        if (!name.matches(NAME)) return null
        found[name]?.let { return it }
        val start = name.removePrefix(PREFIX) + " "
        val line = runCatching {
            open().bufferedReader().useLines { lines -> lines.firstOrNull { it.startsWith(start) } }
        }.getOrNull() ?: return null
        return line.substring(start.length).also { found[name] = it }
    }

    companion object {
        const val FILE = "icons/mdi.txt"
        private const val PREFIX = "mdi:"
        private const val REMEMBERED = 32
        private val NAME = Regex("mdi:[a-z0-9-]{1,80}")
    }
}
