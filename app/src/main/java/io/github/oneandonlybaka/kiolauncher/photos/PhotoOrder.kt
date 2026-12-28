// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

/** The order in which the photos of a folder are shown. A photo is named by its path below that folder. */
object PhotoOrder {
    /**
     * As people read names: "Photo 2" before "Photo 10", large and small letters alike. Names that
     * differ only in that still have an order, so that no two are taken for the same.
     */
    val names: Comparator<String> = Comparator<String>(::compareNames).thenBy { it }

    /** The photos of a folder first, then its subfolders one after the other. */
    val paths: Comparator<List<String>> = Comparator { a, b ->
        for (i in 0 until minOf(a.size, b.size)) {
            val aIsPhoto = i == a.lastIndex
            val bIsPhoto = i == b.lastIndex
            if (aIsPhoto != bIsPhoto) return@Comparator if (aIsPhoto) -1 else 1
            val order = names.compare(a[i], b[i])
            if (order != 0) return@Comparator order
        }
        a.size - b.size
    }

    /**
     * The photo whose turn it is after [last], starting over behind the end. [last] need not be
     * among them any more. Those in [without] are passed over; null if nothing else is left.
     */
    fun after(photos: List<Photo>, last: List<String>?, without: Set<List<String>>): Photo? {
        val start = if (last == null) 0 else photos.indexOfFirst { paths.compare(it.path, last) > 0 }.coerceAtLeast(0)
        return photos.indices.firstNotNullOfOrNull { i -> photos[(start + i) % photos.size].takeIf { it.path !in without } }
    }

    private fun compareNames(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (isDigit(a[i]) && isDigit(b[j])) {
                val x = digitsAt(a, i)
                val y = digitsAt(b, j)
                // Compared as text of the same length: a number in a file name can be too long for a Long.
                val order = compareValuesBy(x.trimStart('0'), y.trimStart('0'), { it.length }, { it })
                if (order != 0) return order
                i += x.length
                j += y.length
            } else {
                val order = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                if (order != 0) return order
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }

    private fun isDigit(c: Char) = c in '0'..'9'

    private fun digitsAt(text: String, start: Int): String {
        var end = start
        while (end < text.length && isDigit(text[end])) end++
        return text.substring(start, end)
    }
}
