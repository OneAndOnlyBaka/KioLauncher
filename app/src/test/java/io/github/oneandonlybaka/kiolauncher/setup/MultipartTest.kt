// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MultipartTest {
    /** Hands out only a few bytes at a time, as a slow network does. */
    private class Drops(private val input: InputStream, private val most: Int) : InputStream() {
        override fun read() = input.read()
        override fun read(to: ByteArray, offset: Int, length: Int) = input.read(to, offset, minOf(length, most))
    }

    private fun part(name: String, file: String?, content: String) =
        "--b1\r\nContent-Disposition: form-data; name=\"$name\"${file?.let { "; filename=\"$it\"" }.orEmpty()}\r\nContent-Type: image/jpeg\r\n\r\n$content\r\n"

    private fun read(body: String, most: Long = 1_000, drops: Int = 1_000, size: Int = 64): List<Pair<String, String?>> {
        val form = Multipart(Drops(body.byteInputStream(), drops), "b1", size)
        return generateSequence { form.nextFile("photo") }.map { name ->
            val out = ByteArrayOutputStream()
            name to out.takeIf { form.copy(it, most) }?.toString("UTF-8")
        }.toList()
    }

    private val body = part("photo", "ä 1.jpg", "one\r\n--b\r\n\r\n") + part("other", "x", "no") + part("photo", null, "no file") +
        part("photo", "2.jpg", "") + part("photo", "3.jpg", "three".repeat(100)) + "--b1--\r\n"

    @Test
    fun findsEveryFileHoweverItArrives() {
        val wanted = listOf("ä 1.jpg" to "one\r\n--b\r\n\r\n", "2.jpg" to "", "3.jpg" to "three".repeat(100))
        for (drops in listOf(1, 2, 7, 1_000)) for (size in listOf(1, 13, 64, 5_000)) assertEquals("$drops $size", wanted, read(body, drops = drops, size = size))
    }

    @Test
    fun whatIsTooLargeIsPassedOver() =
        assertEquals(listOf("ä 1.jpg" to "one\r\n--b\r\n\r\n", "2.jpg" to "", "3.jpg" to null), read(body, most = 20))

    @Test
    fun filesThatAreNotLookedAtAreSkipped() {
        val form = Multipart(body.byteInputStream(), "b1")
        assertEquals(listOf("ä 1.jpg", "2.jpg", "3.jpg"), generateSequence { form.nextFile("photo") }.toList())
    }

    @Test
    fun aCutOffFormEnds() {
        assertEquals(listOf("1.jpg" to null), read(part("photo", "1.jpg", "one").dropLast(1)))
        assertEquals(emptyList<Any>(), read("nonsense"))
        assertEquals(emptyList<Any>(), read("--b1--\r\n"))
        assertEquals(emptyList<Any>(), read("--b1\r\nX: " + "y".repeat(10_000)))
        val short = Multipart(Limited(body.dropLast(20).byteInputStream(), 10_000), "b1")
        assertThrows(IOException::class.java) { while (short.nextFile("photo") != null) Unit }
    }

    @Test
    fun theFormSaysWhatPartsIt() {
        fun of(type: String) = Multipart.boundary(HttpRequest("POST", "/", mapOf("content-type" to type), ByteArray(0)))
        assertEquals("b1", of("multipart/form-data; boundary=b1"))
        assertEquals("b1", of("multipart/form-data; boundary=\"b1\"; x=y"))
        assertNull(of("multipart/form-data"))
        assertNull(of("multipart/form-data; boundary=" + "b".repeat(200)))
        assertNull(of("text/plain; boundary=b1"))
    }

    @Test
    fun aLargeFormIsReadWhileItArrives() {
        val text = "POST /photos/upload HTTP/1.1\r\nContent-Length: 50000\r\n\r\n" + "x".repeat(50_000) + "more"
        val got = SetupHttp.read(text.byteInputStream(), streamed = { if (it.path == "/photos/upload") 60_000L else 0L })!!
        assertEquals(0, got.body.size)
        assertEquals(50_000, got.rest!!.readBytes().size)
        assertNull(SetupHttp.read(text.byteInputStream(), streamed = { 40_000L }) { 0 })
    }

    @Test
    fun aFileIsTakenFromTheFieldOfThatNameOnly() {
        val odd = "--b1\r\nContent-Type: image/jpeg\r\n\r\nno name at all\r\n" +
            "--b1\r\nContent-Disposition: form-data; name=\"photos\"; filename=\"a.jpg\"\r\n\r\nother field\r\n" +
            "--b1\r\nContent-Disposition: form-data; filename=\"b.jpg\"\r\n\r\nno field\r\n" +
            "--b1\r\ncontent-disposition: form-data;NAME=\"photo\";FileName=\"c.jpg\"\r\n\r\nyes\r\n--b1--\r\n"
        assertEquals(listOf("c.jpg" to "yes"), read(odd))
    }

    @Test
    fun aNameIsHandedOnAsItWasSentForWhoeverStoresItToClean() {
        val names = listOf("../../databases/x.jpg", "C:\\Users\\me\\a.jpg", "/etc/hosts", "a\u0007b.jpg", ".hidden", "n".repeat(3_000))
        val sent = names.joinToString("") { part("photo", it, "x") } + "--b1--\r\n"
        assertEquals(names.map { it to "x" }, read(sent, size = 8_192))
    }

    @Test
    fun whatStandsBeforeTheFirstPartAndBehindTheLastIsNoFile() {
        assertEquals(listOf("1.jpg" to "one"), read("preamble --b1 --b1--\r\n" + part("photo", "1.jpg", "one") + "--b1--\r\n" + part("photo", "late.jpg", "no")))
        assertEquals(emptyList<Any>(), read(""))
        assertEquals(emptyList<Any>(), read("--b1"))
        assertEquals(emptyList<Any>(), read("--b1\r\n"))
    }

    @Test
    fun aLineThatOnlyBeginsLikeTheBoundaryIsNone() {
        val inside = "one\r\n--b1x\r\n--b1-\r\n--b1--x\r\n--b1 x\r\n--b1\rx\r\n--b1${" ".repeat(100)}\r\ntwo"
        val form = "--b1x\r\nstill before the first part\r\n" + part("photo", "1.jpg", inside) + part("photo", "2.jpg", "--b1y") + "--b1--\r\n"
        val wanted = listOf("1.jpg" to inside, "2.jpg" to "--b1y")
        for (drops in listOf(1, 2, 7, 1_000)) for (size in listOf(1, 13, 64, 5_000)) assertEquals("$drops $size", wanted, read(form, drops = drops, size = size))
    }

    @Test
    fun blanksMayFollowABoundary() {
        val form = "--b1 \t\r\n" + part("photo", "1.jpg", "one").substringAfter("\r\n") +
            "--b1  \r\n" + part("photo", "2.jpg", "two").substringAfter("\r\n") + "--b1-- \t \r\n" + part("photo", "late.jpg", "no")
        for (drops in listOf(1, 2, 7, 1_000)) for (size in listOf(1, 13, 64, 5_000)) {
            assertEquals("$drops $size", listOf("1.jpg" to "one", "2.jpg" to "two"), read(form, drops = drops, size = size))
        }
    }

    @Test
    fun aFormThatEndsInsideItsLastBoundaryHasItsFilesWhole() {
        for (end in listOf("--b1", "--b1-", "--b1--", "--b1-- ", "--b1--\r", "--b1 ", "--b1\r")) {
            assertEquals(end, listOf("1.jpg" to "one"), read(part("photo", "1.jpg", "one") + end))
        }
    }

    @Test
    fun theLinesBeforeAFileHaveAnEnd() {
        fun headed(length: Int) = "--b1\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"1.jpg\"\r\nX-Filler: ${"y".repeat(length)}\r\n\r\none\r\n--b1--\r\n"
        assertEquals(listOf("1.jpg" to "one"), read(headed(3_000), size = 8_192))
        assertEquals(emptyList<Any>(), read(headed(5_000), size = 8_192))
    }

    @Test
    fun aBoundaryIsAsLongAsTheStandardAllows() {
        fun of(type: String) = Multipart.boundary(HttpRequest("POST", "/", mapOf("content-type" to type), ByteArray(0)))
        assertEquals("b".repeat(70), of("multipart/form-data; boundary=" + "b".repeat(70)))
        assertNull(of("multipart/form-data; boundary=" + "b".repeat(71)))
        assertNull(of("multipart/form-data; boundary="))
        assertNull(of("multipart/form-data; boundary=\"\""))
        assertNull(of("multipart/form-data; boundary=;x=y"))
        assertEquals("b1", of("MULTIPART/FORM-DATA; charset=utf-8; boundary=b1"))
    }

    @Test
    fun onlyTheLengthThatWasNamedIsHandedOut() {
        val limited = Limited("12345rest".byteInputStream(), 5)
        assertEquals('1'.code, limited.read())
        assertEquals(0, limited.read(ByteArray(4), 0, 0))
        assertEquals("2345", String(limited.readBytes()))
        assertEquals(-1, limited.read())
        assertEquals(-1, limited.read(ByteArray(4), 0, 4))
        assertEquals(-1, Limited("x".byteInputStream(), 0).read())
        assertThrows(IOException::class.java) { Limited("123".byteInputStream(), 5).readBytes() }
    }
}
