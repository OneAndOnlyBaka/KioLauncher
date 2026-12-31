// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import java.net.URI

/** The address of the camera at the door, as it is entered in the settings. */
object DoorCameraAddress {
    const val MAX_LENGTH = 1000
    const val MAX_NAME = 100
    private val SCHEMES = setOf("rtsp", "http", "https")

    /**
     * Whether [text] can be used; an empty one means there is no camera. User and password have fields of their
     * own, where the password is stored encrypted, so an address that carries them is refused.
     */
    fun isValid(text: String): Boolean {
        if (text.isEmpty()) return true
        if (text.length > MAX_LENGTH || text.any { it.isWhitespace() || it.isISOControl() }) return false
        val uri = parse(text) ?: return false
        return uri.scheme?.lowercase() in SCHEMES && !uri.host.isNullOrEmpty() && uri.rawUserInfo == null
    }

    fun isRtsp(text: String) = text.startsWith("rtsp://", ignoreCase = true)

    /** Whether the password stored for [before] may go to [after]: the same server, reached no less protected. */
    fun sameServer(before: String, after: String): Boolean = before == after || server(before).let { it != null && it == server(after) }

    /** Scheme, host and port, or null if [text] names none. */
    fun server(text: String): String? {
        val uri = parse(text) ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val port = if (uri.port >= 0) uri.port else when (scheme) { "rtsp" -> 554; "https" -> 443; else -> 80 }
        return "$scheme://${uri.host?.lowercase() ?: return null}:$port"
    }

    private fun parse(text: String): URI? = runCatching { URI(text) }.getOrNull()
}
