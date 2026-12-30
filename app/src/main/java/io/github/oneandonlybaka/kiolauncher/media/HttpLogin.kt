// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

/**
 * Answers a server that asks for a user and a password, with Basic or Digest, which many cameras insist on.
 * One that was asked once goes on using the same challenge until the server gives another.
 */
class HttpLogin(private val user: String, private val password: String, private val nonce: () -> String = ::randomNonce) {
    private var challenge: Map<String, String>? = null
    private var basic = false
    private var count = 0

    /** Takes what the server asked for in its `WWW-Authenticate` headers; false if none of it can be answered. */
    fun take(headers: List<String>): Boolean {
        count = 0
        challenge = headers.filter { it.length <= MAX_HEADER }.filter { it.startsWith(DIGEST, ignoreCase = true) }.map { parse(it.substring(DIGEST.length)) }
            .filter { it["nonce"] != null && hash(it) != null && (it["qop"] == null || "auth" in qops(it)) }
            // The better one, where there is a choice.
            .maxByOrNull { if (hash(it) == "SHA-256") 1 else 0 }
        basic = challenge == null && headers.any { it.startsWith("Basic", ignoreCase = true) }
        return challenge != null || basic
    }

    /** The `Authorization` header for a request, which may hold letters beyond ASCII, or null if the server has not asked for one. */
    fun answer(method: String, path: String): String? {
        val asked = challenge ?: return if (basic) "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray()) else null
        val algorithm = hash(asked) ?: return null
        fun h(text: String) = MessageDigest.getInstance(algorithm).digest(text.toByteArray()).joinToString("") { "%02x".format(Locale.ROOT, it) }
        val realm = asked["realm"].orEmpty()
        val server = asked.getValue("nonce")
        val own = nonce()
        val turn = "%08x".format(Locale.ROOT, ++count)
        val session = asked["algorithm"].orEmpty().endsWith("-sess", ignoreCase = true)
        val who = h("$user:$realm:$password").let { if (session) h("$it:$server:$own") else it }
        val what = h("$method:$path")
        val withQop = asked["qop"] != null
        val response = if (withQop) h("$who:$server:$turn:$own:auth:$what") else h("$who:$server:$what")
        return buildString {
            append("Digest username=\"${quoted(user)}\", realm=\"${quoted(realm)}\", nonce=\"${quoted(server)}\", uri=\"$path\", response=\"$response\"")
            asked["algorithm"]?.let { append(", algorithm=$it") }
            asked["opaque"]?.let { append(", opaque=\"${quoted(it)}\"") }
            if (withQop || session) append(", cnonce=\"$own\"")
            if (withQop) append(", qop=auth, nc=$turn")
        }
    }

    private fun hash(asked: Map<String, String>): String? = when (asked["algorithm"].orEmpty().lowercase().removeSuffix("-sess")) {
        "", "md5" -> "MD5"
        "sha-256" -> "SHA-256"
        else -> null
    }

    private fun qops(asked: Map<String, String>) = asked["qop"].orEmpty().split(',').map { it.trim().lowercase() }

    private fun quoted(text: String) = text.filterNot(Char::isISOControl).replace("\\", "\\\\").replace("\"", "\\\"")

    private companion object {
        const val DIGEST = "Digest "
        const val MAX_HEADER = 4096
        val FIELD = Regex("""([a-zA-Z]+)\s*=\s*(?:"((?:[^"\\]++|\\.)*+)"|([^\s,"]+))""")
        val PLAIN_ALGORITHM = Regex("[A-Za-z0-9-]+")

        fun parse(text: String): Map<String, String> = FIELD.findAll(text).associate {
            it.groupValues[1].lowercase() to it.groupValues[2].replace(Regex("""\\(.)"""), "$1").ifEmpty { it.groupValues[3] }
        }.filterNot { (key, value) -> key == "algorithm" && !PLAIN_ALGORITHM.matches(value) || value.any(Char::isISOControl) }

        fun randomNonce(): String = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(Locale.ROOT, it) }
    }
}
