// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HaSocketTest {
    /** Stands in for the connection: keeps what was sent and can answer a command at once. */
    private class Wire(private val open: Boolean = true) : WebSocket {
        val texts = ArrayList<String>()
        val frames = ArrayList<ByteString>()
        var answer: ((id: Int) -> Unit)? = null

        override fun request(): Request = Request.Builder().url("https://home.example/api/websocket").build()
        override fun queueSize() = 0L
        override fun send(text: String): Boolean {
            texts += text
            if (open) answer?.invoke(texts.size)
            return open
        }
        override fun send(bytes: ByteString): Boolean = open.also { frames += bytes }
        override fun close(code: Int, reason: String?) = true
        override fun cancel() = Unit
    }

    private fun message(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun anAnsweredCallLeavesNothingBehind() = runBlocking {
        val wire = Wire()
        val socket = HaSocket(wire)
        wire.answer = { id -> socket.dispatch(message("""{"id":$id,"type":"result","success":true}""")) }
        repeat(100) { assertEquals(true, socket.call("ping")?.get("success")?.toString()?.toBoolean()) }
        assertEquals(0, socket.waiting)
        assertEquals(100, wire.texts.size)
        assertTrue(wire.texts.last().contains("\"id\":100"))
    }

    @Test
    fun aCallWithoutAnAnswerLeavesNothingBehind() = runBlocking {
        for (socket in listOf(HaSocket(Wire()), HaSocket(Wire(open = false)))) {
            assertNull(socket.call("ping", timeoutMs = 10))
            assertEquals(0, socket.waiting)
        }
    }

    @Test
    fun aCommandIsForgottenWhenItsEventsAreNoLongerWanted() = runBlocking {
        val socket = HaSocket(Wire())
        val first = socket.command("subscribe_events")
        val second = socket.command("render_template")
        assertEquals(2, socket.waiting)
        socket.dispatch(message("""{"id":1,"type":"event","event":{"n":1}}"""))
        socket.dispatch(message("""{"id":2,"type":"event","event":{"n":2}}"""))
        assertEquals("""{"n":1}""", first.receive()["event"].toString())
        socket.release(first)
        assertEquals(1, socket.waiting)
        // What still arrives for it goes nowhere, and the other one is not touched.
        socket.dispatch(message("""{"id":1,"type":"event","event":{"n":3}}"""))
        assertTrue(first.receiveCatching().isClosed)
        assertEquals("""{"n":2}""", second.receive()["event"].toString())
        socket.release(second)
        socket.release(second)
        assertEquals(0, socket.waiting)
    }

    @Test
    fun aCommandThatCouldNotBeSentOrComesAfterTheEndIsNotKept() = runBlocking {
        val dead = HaSocket(Wire(open = false))
        assertTrue(dead.command("ping").receiveCatching().isClosed)
        assertEquals(0, dead.waiting)
        val ended = HaSocket(Wire())
        ended.command("ping")
        ended.close()
        assertTrue(ended.command("ping").receiveCatching().isClosed)
        assertEquals(0, ended.waiting)
    }

    @Test
    fun whatHasNoIdOrAnUnknownOneIsDropped() {
        val socket = HaSocket(Wire())
        val channel = socket.command("ping")
        for (text in listOf("""{"type":"pong"}""", """{"id":"1","type":"pong"}""", """{"id":7,"type":"pong"}""", """{"id":1.5}""", """{"id":null}""", """{"id":99999999999}""")) {
            socket.dispatch(message(text))
        }
        // A number written as text is one to the parser: that is the command's own id and is delivered.
        assertEquals("pong", channel.tryReceive().getOrNull()?.get("type")?.toString()?.trim('"'))
        assertNull(channel.tryReceive().getOrNull())
    }

    @Test
    fun audioGoesToTheHandlerItWasGivenOrNowhere() {
        val wire = Wire()
        val socket = HaSocket(wire)
        val samples = byteArrayOf(1, 2, 3, 4)
        assertTrue(socket.sendAudio(0, samples, 4))
        assertTrue(socket.sendAudio(1, samples, 2))
        assertTrue(socket.sendAudio(255, samples, 0))
        assertEquals(listOf("0001020304", "010102", "ff"), wire.frames.map { it.hex() })
        // The frame has one byte for the id: a larger one would be cut down to the id of another handler.
        for (id in listOf(256, 257, -1, -255, Int.MAX_VALUE, Int.MIN_VALUE)) assertFalse("$id", socket.sendAudio(id, samples, 4))
        assertEquals(3, wire.frames.size)
    }

    @Test
    fun aRefusedCertificateIsToldFromOtherFailures() {
        val refused = SSLHandshakeException("handshake").apply { initCause(CertificateException("no trust anchor")) }
        assertTrue(HaSocket.isCertificateProblem(refused))
        assertTrue(HaSocket.isCertificateProblem(SSLPeerUnverifiedException("other name")))
        assertFalse(HaSocket.isCertificateProblem(SSLHandshakeException("no common protocol")))
        assertFalse(HaSocket.isCertificateProblem(IOException("refused")))
    }
}
