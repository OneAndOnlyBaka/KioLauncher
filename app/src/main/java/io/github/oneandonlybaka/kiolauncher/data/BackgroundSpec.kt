// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

/** What the background setting means. The stored form is the plain string the user or HA entered. */
sealed interface BackgroundSpec {
    /** Built-in dark gradient. Stored as "". */
    data object Default : BackgroundSpec

    /** Solid colour. Stored as "#rrggbb". */
    data class Solid(val rgb: Int) : BackgroundSpec

    /** Image fetched over http(s) and kept on the tablet. Stored as the URL. */
    data class Remote(val url: String) : BackgroundSpec

    /** Image picked from the tablet's gallery. Stored as "local". */
    data object Local : BackgroundSpec

    companion object {
        const val LOCAL = "local"
        private val HEX = Regex("#[0-9a-fA-F]{6}")

        /** Returns null if [input] is none of the accepted forms. */
        fun parse(input: String): BackgroundSpec? {
            val value = input.trim()
            return when {
                value.isEmpty() -> Default
                value == LOCAL -> Local
                HEX.matches(value) -> Solid(value.substring(1).toInt(16))
                value.startsWith("#") -> null
                else -> {
                    // A picture has to name its scheme: what comes back changed had none, and `wall.jpg` is no address.
                    val url = DashboardUrl.normalize(value)
                    if (url.isNullOrEmpty() || url != value) null else Remote(url)
                }
            }
        }
    }
}
