// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpLoginTest {
    private fun field(answer: String?, name: String) = Regex("$name=\"?([^\",]+)").find(answer.orEmpty())?.groupValues?.get(1)

    @Test
    fun nothingIsSentUnasked() {
        val login = HttpLogin("cam", "secret")
        assertNull(login.answer("GET", "/"))
        assertFalse(login.take(emptyList()))
        assertFalse(login.take(listOf("Bearer realm=\"x\"", "Digest realm=\"no nonce\"", "Digest realm=\"x\", nonce=\"n\", algorithm=MD4")))
        assertFalse(login.take(listOf("Digest realm=\"x\", nonce=\"n\", qop=\"auth-int\"")))
        assertNull(login.answer("GET", "/"))
    }

    @Test
    fun basic() {
        val login = HttpLogin("Aladdin", "open sesame")
        assertTrue(login.take(listOf("Basic realm=\"cam\"")))
        assertEquals("Basic QWxhZGRpbjpvcGVuIHNlc2FtZQ==", login.answer("GET", "/"))
    }

    /** The example of RFC 2617, section 3.5. */
    @Test
    fun digest() {
        val login = HttpLogin("Mufasa", "Circle Of Life") { "0a4f113b" }
        val asked = "Digest realm=\"testrealm@host.com\", qop=\"auth,auth-int\", nonce=\"dcd98b7102dd2f0e8b11d0f600bfb0c093\", opaque=\"5ccc069c403ebaf9f0171e9517f40e41\""
        assertTrue(login.take(listOf("Basic realm=\"x\"", asked)))
        val answer = login.answer("GET", "/dir/index.html")
        assertEquals("6629fae49393a05397450978507c4ef1", field(answer, "response"))
        assertEquals("5ccc069c403ebaf9f0171e9517f40e41", field(answer, "opaque"))
        assertEquals("00000001", field(answer, "nc"))
        // The same challenge serves the next request, counted on.
        assertEquals("00000002", field(login.answer("GET", "/dir/index.html"), "nc"))
    }

    /** The example of RFC 7616, section 3.9.1. */
    @Test
    fun theBetterAlgorithmIsTaken() {
        val login = HttpLogin("Mufasa", "Circle of Life") { "f2/wE4q74E6zIJEtWaHKaf5wv/H5QzzpXusqGemxURZJ" }
        val rest = "realm=\"http-auth@example.org\", qop=\"auth, auth-int\", nonce=\"7ypf/xlj9XXwfDPEoM4URrv/xwf94BcCAzFZH4GiTo0v\", opaque=\"FQhe/qaU925kfnzjCev0ciny7QMkPqMAFRtzCUYo5tdS\""
        assertTrue(login.take(listOf("Digest $rest, algorithm=MD5", "Digest $rest, algorithm=SHA-256")))
        assertEquals("753927fa0e85d155564e2e272a28d1802ca10daf4496794697cf8db5856cb6c1", field(login.answer("GET", "/dir/index.html"), "response"))
    }

    /** Without `qop`, as older cameras ask (RFC 2069). */
    @Test
    fun oldDigest() {
        val login = HttpLogin("Mufasa", "CircleOfLife")
        assertTrue(login.take(listOf("Digest realm=\"testrealm@host.com\", nonce=\"dcd98b7102dd2f0e8b11d0f600bfb0c093\"")))
        val answer = login.answer("GET", "/dir/index.html").orEmpty()
        assertEquals("1949323746fe6a43ef61f9606e7febea", field(answer, "response"))
        assertFalse("cnonce" in answer || "qop" in answer)
    }

    @Test
    fun whatTheCameraSaysCannotBreakOutOfTheHeader() {
        val login = HttpLogin("a\"b", "p")
        assertTrue(login.take(listOf("Digest realm=\"x\\\"y\", nonce=\"n\", algorithm=\"MD5\"")))
        val answer = login.answer("GET", "/").orEmpty()
        assertTrue(answer, "username=\"a\\\"b\"" in answer && "realm=\"x\\\"y\"" in answer)
        assertFalse(login.take(listOf("Digest realm=\"x\", nonce=\"n\u0001\"")))
        val split = HttpLogin("a\r\nX: y", "p").apply { take(listOf("Digest realm=\"x\", nonce=\"n\"")) }
        assertFalse(split.answer("GET", "/").orEmpty().any(Char::isISOControl))
    }

    @Test
    fun longHeadersAreNoTrouble() {
        val login = HttpLogin("u", "p")
        assertFalse(login.take(listOf("Digest realm=\"${"x".repeat(1_000_000)}\", nonce=\"n\"")))
        assertTrue(login.take(listOf("Digest realm=\"${"\\\"x".repeat(1000)}\", nonce=\"n\"")))
    }

    @Test
    fun namesBeyondAsciiAreKept() {
        val login = HttpLogin("Jürgen", "p")
        assertTrue(login.take(listOf("Digest realm=\"Büro\", nonce=\"n\"")))
        val answer = login.answer("GET", "/").orEmpty()
        assertTrue(answer, "username=\"Jürgen\", realm=\"Büro\"" in answer)
        // As DoorCamera sends it; the ordinary way throws.
        assertEquals(answer, okhttp3.Headers.Builder().addUnsafeNonAscii("Authorization", answer).build()["Authorization"])
    }
}
