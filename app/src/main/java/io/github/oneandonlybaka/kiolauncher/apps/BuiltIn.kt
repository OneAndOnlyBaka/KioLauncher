// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.apps

/**
 * What the launcher does itself and can show as a tile instead of a word in the head line.
 *
 * [key] stands in the list of tiles among the package names. No package name can begin with "@", so a key is
 * never taken for an app and no app for a key.
 */
enum class BuiltIn(
    val key: String,
    /** The icon the launcher draws. */
    val icon: String,
    /** Apps that do the same: an icon pack's icon for the first it knows is taken, so that the tile looks like the others. */
    val standIns: List<String>,
) {
    Call("@call", "mdi:phone", listOf("com.android.dialer", "com.android.phone", "com.android.contacts")),
    Dashboard("@dashboard", "mdi:view-dashboard", listOf("io.homeassistant.companion.android")),
    // Drawn by the launcher in every pack: packs give alarm clocks the icon of the clock, and the two tiles would look alike.
    Alarm("@alarm", "mdi:alarm", emptyList()),
    Clock("@clock", "mdi:clock-outline", listOf("com.android.deskclock"));

    companion object {
        fun of(key: String): BuiltIn? = entries.firstOrNull { it.key == key }
    }
}
