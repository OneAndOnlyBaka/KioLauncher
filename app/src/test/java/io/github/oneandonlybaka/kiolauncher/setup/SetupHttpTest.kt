// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupHttpTest {
    private fun head(vararg lines: String) = lines.joinToString("") { "$it\r\n" } + "\r\n"

    private fun read(text: String) = SetupHttp.read(text.byteInputStream(Charsets.ISO_8859_1))

    private fun post(body: String, type: String = "application/x-www-form-urlencoded") =
        HttpRequest("POST", "/", mapOf("content-type" to type), body.toByteArray())

    @Test
    fun takesTheRequestLineApartAndLowersHeaderNames() {
        val got = read(head("GET /home?then=/../login&x=%2e%2e HTTP/1.0", "HOST : Tablet:8765", "X-Empty:", "Cookie:a=1"))!!
        assertEquals("GET", got.method)
        assertEquals("/home", got.path)
        assertEquals(mapOf("host" to "Tablet:8765", "x-empty" to "", "cookie" to "a=1"), got.headers)
        assertEquals(0, got.body.size)
        assertNull(got.rest)
    }

    @Test
    fun aRequestLineHasThreePartsAndNamesHttpOne() {
        val broken = listOf(
            "GET /", "GET / HTTP/2", "GET / HTTP/2.0", "GET  / HTTP/1.1", " GET / HTTP/1.1", "GET / HTTP/1.1 ", "GET /a b HTTP/1.1",
            "GET\t/\tHTTP/1.1", "/ HTTP/1.1", "GET / http/1.1", "",
        )
        for (line in broken) assertNull(line, read(head(line, "Host: tablet")))
    }

    @Test
    fun thePathStaysAsItWasSentSoThatOnlyTheExactOnesAreKnown() {
        // Nothing is decoded or tidied: what is not letter for letter one of the page's addresses is not found.
        for (path in listOf("/..%2f..%2flogin", "/home/../login", "//login", "/login/", "/LOGIN", "/login%00", "\\login", "/login;x=1", "/login#x")) {
            assertEquals(path, read(head("GET $path HTTP/1.1"))!!.path)
        }
        assertEquals("", read(head("GET ?x HTTP/1.1"))!!.path)
        assertEquals("/a", read(head("GET /a?b?c HTTP/1.1"))!!.path)
    }

    @Test
    fun otherMethodsAreReadAndLeftToWhoeverAnswers() {
        for (method in listOf("HEAD", "PUT", "DELETE", "OPTIONS", "TRACE", "CONNECT", "get")) {
            assertEquals(method, read(head("$method / HTTP/1.1"))!!.method)
        }
    }

    @Test
    fun aLengthIsAPlainNumberThatFits() {
        for (length in listOf("-1", "abc", "", "1e3", "2147483648", "99999999999999999999", "5, 5", "0x5", "5 5")) {
            assertNull(length, read(head("POST / HTTP/1.1", "Content-Length: $length") + "12345"))
        }
        assertEquals("12345", String(read(head("POST / HTTP/1.1", "content-LENGTH:  5 ") + "12345")!!.body))
    }

    @Test
    fun nothingIsReadBeyondTheLength() {
        val input = (head("POST / HTTP/1.1", "Content-Length: 3") + "abcGET / HTTP/1.1\r\n\r\n").byteInputStream()
        assertEquals("abc", String(SetupHttp.read(input)!!.body))
        assertEquals('G'.code, input.read())
        assertEquals(0, read(head("POST / HTTP/1.1") + "ignored")!!.body.size)
    }

    @Test
    fun aBodyOfUnknownLengthIsNotTaken() {
        assertNull(read(head("POST / HTTP/1.1", "Transfer-Encoding: chunked", "Content-Length: 3") + "abc"))
        assertNull(read(head("POST / HTTP/1.1", "TRANSFER-ENCODING: identity")))
    }

    @Test
    fun theHeadEndsAtABlankLineAndHasAnEnd() {
        assertNull(read("GET / HTTP/1.1\nHost: tablet\n\n"))
        assertNull(read("GET / HTTP/1.1\r\nHost: tablet\r\n"))
        assertNull(read(""))
        assertNull(read("\r\n\r\n"))
        assertNotNull(read("\r\n" + head("GET / HTTP/1.1")))
        val filler = "X: " + "y".repeat(8 * 1024 - "GET / HTTP/1.1\r\nX: \r\n\r\n".length)
        assertNotNull(read(head("GET / HTTP/1.1", filler)))
        assertNull(read(head("GET / HTTP/1.1", filler + "y")))
        assertNull(read(head("GET /" + "a".repeat(9_000) + " HTTP/1.1")))
        assertNull(read("GET / HTTP/1.1\r\n" + (1..2_000).joinToString("") { "H$it: v\r\n" } + "\r\n"))
    }

    @Test
    fun aHeaderLineNeedsANameAndAColon() {
        assertNull(read(head("GET / HTTP/1.1", ": no name")))
        assertNull(read(head("GET / HTTP/1.1", "no colon")))
        assertNull(read(head("GET / HTTP/1.1", "Host: tablet", "\tfolded without one")))
    }

    @Test
    fun aBodyThatIsStreamedStaysOnItsWay() {
        val text = head("POST /photos/upload HTTP/1.1", "Content-Length: 5") + "12345more"
        val got = SetupHttp.read(text.byteInputStream(), { 10 })!!
        assertEquals(0, got.body.size)
        assertEquals("12345", String(got.rest!!.readBytes()))
        assertEquals(-1, got.rest!!.read())
        // Longer than whoever answers wants it: turned away before anything of it is read.
        assertNull(SetupHttp.read(text.byteInputStream(), { 4 }))
        // Without a body there is nothing to hand on.
        assertNull(SetupHttp.read(head("POST /photos/upload HTTP/1.1").byteInputStream(), { 10 })!!.rest)
        val short = SetupHttp.read((head("POST /photos/upload HTTP/1.1", "Content-Length: 50") + "12345").byteInputStream(), { 100 })!!
        assertThrows(IOException::class.java) { short.rest!!.readBytes() }
    }

    @Test
    fun whoAnswersIsAskedOnlyAboutBodiesTooLongForAForm() {
        var asked = 0
        val small = head("POST /restore HTTP/1.1", "Content-Length: 32768") + "x".repeat(32_768)
        assertEquals(32_768, SetupHttp.read(small.byteInputStream()) { asked++; 0 }!!.body.size)
        assertEquals(0, asked)
        val large = head("POST /restore HTTP/1.1", "Content-Length: 32769") + "x".repeat(32_769)
        assertNull(SetupHttp.read(large.byteInputStream()) { asked++; 32_768 })
        assertEquals(32_769, SetupHttp.read(large.byteInputStream()) { asked++; 32_769 }!!.body.size)
        assertEquals(2, asked)
    }

    @Test
    fun formFieldsAreDecodedAndBrokenOnesLeftOut() {
        assertEquals(emptyMap<String, String>(), SetupHttp.form(post("")))
        assertEquals(emptyMap<String, String>(), SetupHttp.form(post("&&")))
        assertEquals(mapOf("a" to "", "b" to "", "c" to "d=e", "" to "x"), SetupHttp.form(post("a&b=&c=d=e&=x")))
        assertEquals(mapOf("ä b" to "1+1=2 &%"), SetupHttp.form(post("%C3%A4+b=1%2B1%3D2+%26%25")))
        // What cannot be decoded is as if it had not been sent, and does not take the rest along.
        assertEquals(mapOf("ok" to "1"), SetupHttp.form(post("bad=%zz&%=1&cut=%C&ok=1")))
        assertEquals(mapOf("code" to "2"), SetupHttp.form(post("code=1&code=2")))
        assertEquals(mapOf("a" to "1;b=2"), SetupHttp.form(post("a=1;b=2")))
    }

    @Test
    fun aCookieIsFoundByItsWholeName() {
        fun cookie(header: String?) = SetupHttp.cookie(HttpRequest("GET", "/", listOfNotNull(header?.let { "cookie" to it }).toMap(), ByteArray(0)), "kio_setup")
        assertNull(cookie(null))
        assertNull(cookie(""))
        assertEquals("abc", cookie("kio_setup=abc"))
        assertEquals("abc", cookie("other=1;kio_setup=abc ; third=3"))
        assertEquals("a=b", cookie("kio_setup=a=b"))
        assertEquals("", cookie("kio_setup="))
        assertNull(cookie("xkio_setup=abc; kio_setup2=abc; kio_setup"))
        assertNull(cookie("KIO_SETUP=abc"))
    }

    @Test
    fun aFileIsFoundByTheWholeNameOfItsField() {
        fun part(disposition: String, content: String) = "--b1\r\nContent-Disposition: $disposition\r\n\r\n$content\r\n"
        val body = part("form-data; name=\"backup_password\"", "secret word") + part("form-data; name=\"xbackup\"", "no") +
            part("form-data; filename=\"name=backup\"; name=\"other\"", "no") + part("FORM-DATA;name=\"backup\" ; filename=\"a;b.json\"", "yes") + "--b1--\r\n"
        fun text(name: String) = SetupHttp.file(post(body, "Multipart/Form-Data; charset=utf-8; boundary=b1; x=y"), name)?.let { String(it) }
        assertEquals("yes", text("backup"))
        assertEquals("secret word", text("backup_password"))
        assertNull(text("name"))
        assertNull(text("b.json"))
        assertNull(text(""))
    }

    @Test
    fun aFormThatIsCutOffHoldsNoFile() {
        val whole = "--b1\r\nContent-Disposition: form-data; name=\"backup\"; filename=\"a\"\r\n\r\ncontent\r\n--b1--\r\n"
        fun file(body: String, type: String = "multipart/form-data; boundary=b1") = SetupHttp.file(post(body, type), "backup")
        assertEquals("content", String(file(whole)!!))
        // With everything up to the closing line the file is whole; with less nobody knows.
        val closing = whole.indexOf("\r\n--b1--") + "\r\n--b1".length
        for (length in 0 until closing) assertNull("$length", file(whole.take(length)))
        assertEquals("content", String(file(whole.take(closing))!!))
        assertNull(file(whole, "multipart/form-data; boundary="))
        assertNull(file(whole, "multipart/form-data; boundary=\"\""))
        assertNull(file(whole, "multipart/form-data; boundary=b2"))
        assertNull(file(whole, "application/x-www-form-urlencoded; boundary=b1"))
        assertNull(file("", "multipart/form-data; boundary=b1"))
    }

    @Test
    fun aFileMayBeEmptyOrHoldWhatLooksLikeAForm() {
        val inner = "\r\n\r\n--b\r\nContent-Disposition: form-data; name=\"backup\"\r\n\r\nfake\r\n--b--\r\n--b"
        val body = "preamble\r\n--b1\r\nContent-Disposition: form-data; name=\"empty\"; filename=\"\"\r\n\r\n\r\n" +
            "--b1\r\nContent-Disposition: form-data; name=\"backup\"; filename=\"a\"\r\n\r\n$inner\r\n--b1--\r\nepilogue"
        val request = post(body, "multipart/form-data; boundary=b1")
        assertArrayEquals(ByteArray(0), SetupHttp.file(request, "empty"))
        assertEquals(inner, String(SetupHttp.file(request, "backup")!!))
    }

    @Test
    fun everyAnswerKeepsThePageOutOfFramesCachesAndScripts() {
        val answer = String(SetupHttp.response(200, "ä<p>", listOf("Location: /")), Charsets.UTF_8)
        val head = answer.substringBefore("\r\n\r\n").lines()
        assertEquals("HTTP/1.1 200 OK", head.first())
        assertEquals("ä<p>", answer.substringAfter("\r\n\r\n"))
        for (line in listOf(
            "Content-Type: text/html; charset=utf-8", "Content-Length: 5", "Cache-Control: no-store", "X-Frame-Options: DENY",
            "X-Content-Type-Options: nosniff", "Connection: close", "Location: /",
        )) assertTrue(line, line in head)
        val policy = head.single { it.startsWith("Content-Security-Policy:") }
        assertTrue("default-src 'none'" in policy && "form-action 'self'" in policy)
        assertFalse("script-src" in policy)
        fun status(code: Int) = String(SetupHttp.response(code)).lines().first()
        assertEquals("HTTP/1.1 303 See Other", status(303))
        assertEquals("HTTP/1.1 400 Bad Request", status(400))
        assertEquals("HTTP/1.1 403 Forbidden", status(403))
        assertEquals("HTTP/1.1 404 Not Found", status(404))
        assertEquals("HTTP/1.1 500 Error", status(500))
    }

    @Test
    fun escapedTextStaysTextInsideAnAttributeToo() {
        assertEquals("a&amp;amp;b", SetupHttp.escape("a&amp;b"))
        assertEquals("&quot; onfocus=&quot;x", SetupHttp.escape("\" onfocus=\"x"))
        assertEquals("&#39;&lt;/textarea&gt;", SetupHttp.escape("'</textarea>"))
        assertEquals("plain ä 🙂", SetupHttp.escape("plain ä 🙂"))
    }
}
