// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

/** Addresses that arrive in a message: a path on the Home Assistant server, or a full address elsewhere. */
object HaPath {
    private const val MAX_URL = 1000
    private val ESCAPED_PATH_PARTS = listOf("%2e", "%2f", "%5c")

    fun isAddress(url: String): Boolean {
        if (url.length > MAX_URL || url.any { it.isWhitespace() || it.isISOControl() }) return false
        return url.startsWith("http://") || url.startsWith("https://") || (url.startsWith("/") && !url.startsWith("//"))
    }

    /**
     * Whether the access token may go along when [url] is fetched: only for a path that begins with one of [paths].
     * Any other path is still asked for there, but as a stranger would ask, so that a message cannot have the tablet
     * call something in Home Assistant's interface in the name of its user.
     */
    fun tokenAllowed(url: String, paths: List<String>): Boolean {
        val lower = url.lowercase()
        if (paths.none(url::startsWith)) return false
        return ".." !in url && '\\' !in url && ESCAPED_PATH_PARTS.none(lower::contains)
    }

    /** A path is taken from the Home Assistant server at [base]; a full address stays as it is. */
    fun resolve(base: String, url: String): String = if (url.startsWith("/")) base.trimEnd('/') + url else url
}
