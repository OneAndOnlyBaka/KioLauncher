// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

/**
 * Which sound for alarms and timers may be named over MQTT. At the tablet any file can be chosen; a
 * message may only name what is among the tablet's own sounds, so that it cannot have the tablet
 * fetch and play an address, or open a file of another app.
 */
object RemoteTone {
    private const val OWN_SOUNDS = "content://media/"
    private const val MAX_LENGTH = 300

    /**
     * The default sound (empty), one from Android's own collection, or [stored]: what is there
     * already may come back, so that a configuration read from the tablet can be sent to it again.
     */
    fun allowed(tone: String, stored: String): Boolean =
        tone.isEmpty() || tone == stored || (tone.length <= MAX_LENGTH && tone.startsWith(OWN_SOUNDS))
}
