// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupTest {
    private fun request(text: String) = SetupHttp.read(text.replace("\n", "\r\n").byteInputStream(Charsets.UTF_8))

    @Test
    fun answersOnlyAtShownAddressesAndOnlyOtherDevices() {
        val shown = listOf("192.0.2.7")
        assertTrue(arrivesFromAnotherDevice("192.0.2.7", "192.0.2.30", fromHere = false, shown))
        // Another app on the tablet, over localhost or by the tablet's own address.
        assertTrue(!arrivesFromAnotherDevice("127.0.0.1", "127.0.0.1", fromHere = true, shown))
        assertTrue(!arrivesFromAnotherDevice("192.0.2.7", "192.0.2.7", fromHere = false, shown))
        // An address that is not shown, and nothing known about either end.
        assertTrue(!arrivesFromAnotherDevice("198.51.100.4", "198.51.100.9", fromHere = false, shown))
        assertTrue(!arrivesFromAnotherDevice(null, "192.0.2.30", fromHere = false, shown))
        assertTrue(!arrivesFromAnotherDevice("192.0.2.7", null, fromHere = true, shown))
    }

    @Test
    fun readsAFormPost() {
        val body = "mqtt_host=broker.example&mqtt_password=a%26b+c%C3%A4"
        val got = request("POST /save?x=1 HTTP/1.1\nHost: tablet:8765\nCookie: a=1; kio=abc\nContent-Length: ${body.length}\n\n$body")!!
        assertEquals("POST", got.method)
        assertEquals("/save", got.path)
        assertEquals("abc", SetupHttp.cookie(got, "kio"))
        assertEquals(mapOf("mqtt_host" to "broker.example", "mqtt_password" to "a&b cä"), SetupHttp.form(got))
    }

    @Test
    fun readsAnUploadedFile() {
        val body = "--b1\r\nContent-Disposition: form-data; name=\"other\"\r\n\r\nx\r\n" +
            "--b1\r\nContent-Disposition: form-data; name=\"backup\"; filename=\"a.json\"\r\nContent-Type: application/json\r\n\r\n" +
            "{\r\n\r\n\"a\": \"ä\"}\r\n--b1--\r\n"
        fun upload(type: String) = HttpRequest("POST", "/restore", mapOf("content-type" to type), body.toByteArray())
        fun text(type: String, name: String) = SetupHttp.file(upload(type), name)?.let { String(it) }
        assertEquals("{\r\n\r\n\"a\": \"ä\"}", text("multipart/form-data; boundary=b1", "backup"))
        assertEquals("x", text("multipart/form-data; boundary=\"b1\"", "other"))
        assertNull(text("multipart/form-data; boundary=b1", "missing"))
        assertNull(text("multipart/form-data", "backup"))
        assertNull(text("text/plain", "backup"))
    }

    @Test
    fun aLongBodyNeedsPermission() {
        val text = "POST /restore HTTP/1.1\r\nContent-Length: 50000\r\n\r\n" + "x".repeat(50_000)
        assertNull(SetupHttp.read(text.byteInputStream()))
        assertNull(SetupHttp.read(text.byteInputStream()) { 0 })
        assertEquals(50_000, SetupHttp.read(text.byteInputStream()) { if (it.path == "/restore") 60_000 else 0 }!!.body.size)
    }

    @Test
    fun turnsAwayWhatIsBrokenOrTooBig() {
        assertNull(request("nonsense\n\n"))
        assertNull(request("GET / HTTP/1.1\nbroken header\n\n"))
        assertNull(request("POST / HTTP/1.1\nContent-Length: 99999999\n\n"))
        assertNull(request("POST / HTTP/1.1\nTransfer-Encoding: chunked\n\n"))
        assertNull(request("POST / HTTP/1.1\nContent-Length: 10\n\nshort"))
        assertNull(request("GET / HTTP/1.1\nX: " + "y".repeat(20_000) + "\n\n"))
    }

    @Test
    fun browsersMayNameThePageAsTheOriginOfItsForms() {
        val head = String(SetupHttp.response(200)).substringBefore("\r\n\r\n")
        assertTrue(head.lines().contains("Referrer-Policy: same-origin"))
    }

    @Test
    fun pageTextCannotBreakOutOfThePage() {
        assertEquals("&lt;script&gt;&quot;x&quot;&amp;&#39;", SetupHttp.escape("<script>\"x\"&'"))
    }
}
