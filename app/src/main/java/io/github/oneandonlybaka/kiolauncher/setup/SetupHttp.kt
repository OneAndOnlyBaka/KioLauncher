// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLDecoder

/**
 * One request as far as the setup page needs it. Header names are in lower case.
 *
 * @property rest the body of a request too large for the memory, still on its way; [body] is then empty.
 */
class HttpRequest(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray, val rest: InputStream? = null)

/** Just enough HTTP for one small page with a few forms; anything unusual is turned away. */
object SetupHttp {
    private const val MAX_HEAD = 8 * 1024
    private const val MAX_BODY = 32 * 1024

    /** For a whole request: sent drop by drop it would keep others from the page. */
    private const val MAX_NANOS = 30L * 1_000_000_000

    /** For a file, which may be large and the Wi-Fi slow. */
    const val MAX_FILE_NANOS = 120L * 1_000_000_000

    /**
     * Reads one request, or null if it is malformed or larger than a setup form can be. [largest] may
     * allow a longer body once the head, passed with an empty body, is known, and [streamed] one that is
     * not read here but by whoever answers the request.
     */
    fun read(input: InputStream, streamed: (HttpRequest) -> Long = { 0 }, largest: (HttpRequest) -> Int = { MAX_BODY }): HttpRequest? {
        val began = System.nanoTime()
        var time = MAX_NANOS
        fun late() = System.nanoTime() - began > time
        val head = ByteArrayOutputStream()
        var matched = 0
        while (matched < 4) {
            val byte = input.read()
            if (byte < 0 || head.size() >= MAX_HEAD || late()) return null
            head.write(byte)
            matched = if (byte == "\r\n\r\n"[matched].code) matched + 1 else if (byte == '\r'.code) 1 else 0
        }
        val lines = head.toString(Charsets.ISO_8859_1.name()).split("\r\n").filter { it.isNotEmpty() }
        val start = lines.firstOrNull()?.split(' ') ?: return null
        if (start.size != 3 || !start[2].startsWith("HTTP/1.")) return null
        val headers = HashMap<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon <= 0) return null
            headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        if (headers.containsKey("transfer-encoding")) return null
        val length = headers["content-length"]?.let { it.toIntOrNull() ?: return null } ?: 0
        val request = HttpRequest(start[0], start[1].substringBefore('?'), headers, ByteArray(0))
        if (length > 0) {
            val most = streamed(request)
            if (most > 0) return if (length > most) null else HttpRequest(request.method, request.path, headers, ByteArray(0), Limited(input, length.toLong()))
        }
        if (length < 0 || length > MAX_BODY && length > largest(request)) return null
        if (length > MAX_BODY) time = MAX_FILE_NANOS
        val body = ByteArray(length)
        var got = 0
        while (got < length) {
            val n = input.read(body, got, length - got)
            if (n < 0 || late()) return null
            got += n
        }
        return HttpRequest(request.method, request.path, headers, body)
    }

    /** What was sent in the field [name] of a `multipart/form-data` form, as it is; null if there is none. */
    fun file(request: HttpRequest, name: String): ByteArray? {
        val type = request.headers["content-type"]?.takeIf { it.startsWith("multipart/form-data", ignoreCase = true) } ?: return null
        val boundary = type.substringAfter("boundary=", "").substringBefore(';').trim().trim('"').ifEmpty { return null }
        val body = request.body
        val mark = "--$boundary".toByteArray(Charsets.ISO_8859_1)
        val next = "\r\n--$boundary".toByteArray(Charsets.ISO_8859_1)
        var at = find(body, mark, 0)
        while (at >= 0) {
            val headEnd = find(body, BLANK_LINE, at + mark.size)
            if (headEnd < 0) return null
            val start = headEnd + BLANK_LINE.size
            val end = find(body, next, start)
            if (end < 0) return null
            val head = String(body, at, headEnd - at, Charsets.UTF_8)
            val disposition = head.lines().firstOrNull { it.startsWith("content-disposition:", ignoreCase = true) }
            if (disposition?.split(';')?.any { it.trim() == "name=\"$name\"" } == true) return body.copyOfRange(start, end)
            at = end + 2
        }
        return null
    }

    private val BLANK_LINE = "\r\n\r\n".toByteArray()

    private fun find(body: ByteArray, wanted: ByteArray, from: Int): Int {
        for (at in from..body.size - wanted.size) {
            var same = 0
            while (same < wanted.size && body[at + same] == wanted[same]) same++
            if (same == wanted.size) return at
        }
        return -1
    }

    /** The fields of a form sent as `application/x-www-form-urlencoded`. */
    fun form(request: HttpRequest): Map<String, String> =
        String(request.body, Charsets.UTF_8).split('&').filter { it.isNotEmpty() }.mapNotNull { pair ->
            val name = pair.substringBefore('=')
            val value = pair.substringAfter('=', "")
            runCatching { URLDecoder.decode(name, "UTF-8") to URLDecoder.decode(value, "UTF-8") }.getOrNull()
        }.toMap()

    fun cookie(request: HttpRequest, name: String): String? =
        request.headers["cookie"]?.split(';')?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')

    /** Text made safe for putting into the page, also inside an attribute. */
    fun escape(text: String): String = buildString {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(c)
            }
        }
    }

    fun response(status: Int, body: String = "", headers: List<String> = emptyList(), type: String = "text/html"): ByteArray {
        val reason = when (status) {
            200 -> "OK"
            303 -> "See Other"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "Error"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $type; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Frame-Options: DENY\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            // With "no-referrer" browsers send "Origin: null" along with the page's own forms, which
            // then look as if they came from another site.
            append("Referrer-Policy: same-origin\r\n")
            append("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; form-action 'self'\r\n")
            append("Connection: close\r\n")
            for (line in headers) append(line).append("\r\n")
            append("\r\n")
        }
        return head.toByteArray(Charsets.ISO_8859_1) + bytes
    }
}
