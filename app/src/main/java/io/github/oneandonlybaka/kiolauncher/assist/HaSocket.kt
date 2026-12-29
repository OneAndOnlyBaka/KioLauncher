// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import io.github.oneandonlybaka.kiolauncher.assist.StayEncrypted.stayEncrypted
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import java.security.cert.CertificateException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLPeerUnverifiedException

/** Why a connection to Home Assistant did not come about; shown to the user in their language. */
enum class HaFailure { NoAddress, Plain, NoToken, Unreachable, BadCertificate, BadToken }

class HaException(val failure: HaFailure, detail: String? = null) : Exception(detail ?: failure.name)

/**
 * One authenticated connection to Home Assistant's WebSocket API. Each command gets its own
 * channel on which its result and any events it produces arrive, in order.
 */
class HaSocket internal constructor(private val socket: WebSocket) {
    private val nextId = AtomicInteger(1)
    private val listeners = ConcurrentHashMap<Int, Channel<JsonObject>>()
    @Volatile var closed = false
        private set

    /** How many commands still have somebody listening for what Home Assistant says to them. */
    internal val waiting: Int get() = listeners.size

    /**
     * Sends a command; everything Home Assistant answers to it is delivered to the returned channel.
     * Whoever has heard enough hands it to [release]: a connection that stays open would otherwise keep it for good.
     */
    fun command(type: String, body: JsonObjectBuilder.() -> Unit = {}): Channel<JsonObject> {
        val id = nextId.getAndIncrement()
        val channel = Channel<JsonObject>(Channel.UNLIMITED)
        listeners[id] = channel
        val message = buildJsonObject {
            put("id", id)
            put("type", type)
            body()
        }
        // Asked after the channel is listed, so that one listed while the connection ends is closed here or there.
        if (closed || !socket.send(message.toString())) release(channel)
        return channel
    }

    /** Ends what [command] began: nothing more is delivered to [channel], and what is still in it can be read. */
    fun release(channel: Channel<JsonObject>) {
        listeners.values.remove(channel)
        channel.close()
    }

    /** Sends a command and waits for its result message; null if there was none in time. */
    suspend fun call(type: String, timeoutMs: Long = CALL_TIMEOUT_MS, body: JsonObjectBuilder.() -> Unit = {}): JsonObject? {
        val channel = command(type, body)
        return try {
            withTimeoutOrNull(timeoutMs) {
                for (message in channel) if ((message["type"] as? JsonPrimitive)?.content == "result") return@withTimeoutOrNull message
                null
            }
        } finally {
            release(channel)
        }
    }

    /**
     * Audio for a running voice pipeline: the handler id it was given, followed by raw samples. False if it
     * was not sent.
     */
    fun sendAudio(handlerId: Int, data: ByteArray, length: Int): Boolean {
        // The frame has one byte for the id. One that does not fit would be cut down to the id of another handler.
        if (handlerId !in 0..MAX_HANDLER_ID) return false
        val frame = ByteArray(length + 1)
        frame[0] = handlerId.toByte()
        System.arraycopy(data, 0, frame, 1, length)
        return socket.send(frame.toByteString())
    }

    fun close() {
        closed = true
        socket.close(NORMAL_CLOSURE, null)
        listeners.values.forEach { it.close() }
        listeners.clear()
    }

    internal fun dispatch(message: JsonObject) {
        val id = (message["id"] as? JsonPrimitive)?.intOrNull ?: return
        listeners[id]?.trySend(message)
    }

    companion object {
        private const val CALL_TIMEOUT_MS = 15_000L
        private const val CONNECT_TIMEOUT_MS = 12_000L
        private const val MAX_CAUSES = 10
        private const val MAX_MESSAGE = 8_000_000
        private const val MAX_HANDLER_ID = 0xFF

        /** The WebSocket status code for an ordinary end. */
        private const val NORMAL_CLOSURE = 1000

        private val client by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .pingInterval(25, TimeUnit.SECONDS)
                // The token is sent where the connection ends: that is to be the address entered, not one it was sent on to.
                .followRedirects(false)
                .followSslRedirects(false)
                .stayEncrypted()
                .build()
        }

        /** Whether a connection failed because the server's certificate was not accepted. */
        internal fun isCertificateProblem(error: Throwable): Boolean =
            generateSequence(error) { it.cause }.take(MAX_CAUSES).any { it is CertificateException || it is SSLPeerUnverifiedException }

        suspend fun connect(home: HomeAccess): HaSocket {
            if (home.url.isBlank()) throw HaException(HaFailure.NoAddress)
            if (home.withheld) throw HaException(HaFailure.Plain)
            if (home.token.isBlank()) throw HaException(HaFailure.NoToken)
            val url = home.url + "/api/websocket"
            val request = runCatching { Request.Builder().url(url).build() }
                .getOrElse { throw HaException(HaFailure.NoAddress) }
            val ready = CompletableDeferred<HaSocket>()
            var created: HaSocket? = null

            val listener = object : WebSocketListener() {
                /** Set once the connection is known to have ended up where the token may go. */
                @Volatile private var arrived = false

                // A WebSocket is not asked at [StayEncrypted] on its way, so it is asked here, before the token is sent.
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    arrived = StayEncrypted.allows(request.isHttps, response.request.isHttps)
                    if (!arrived) {
                        webSocket.cancel()
                        gone("redirected to an address without encryption", HaFailure.Plain)
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    // Taken apart it needs several times its length, which a small device may not have.
                    if (text.length > MAX_MESSAGE) {
                        webSocket.cancel()
                        return gone("message too long")
                    }
                    val message = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
                    when ((message["type"] as? JsonPrimitive)?.content) {
                        "auth_required" -> if (arrived) webSocket.send(
                            buildJsonObject {
                                put("type", "auth")
                                put("access_token", home.token)
                            }.toString(),
                        )
                        "auth_ok" -> HaSocket(webSocket).also { created = it }.let(ready::complete)
                        "auth_invalid" -> {
                            ready.completeExceptionally(HaException(HaFailure.BadToken))
                            webSocket.close(NORMAL_CLOSURE, null)
                        }
                        else -> created?.dispatch(message)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
                    gone(t.message, if (isCertificateProblem(t)) HaFailure.BadCertificate else HaFailure.Unreachable)
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = gone(reason)

                private fun gone(detail: String?, failure: HaFailure = HaFailure.Unreachable) {
                    ready.completeExceptionally(HaException(failure, detail))
                    created?.let {
                        it.closed = true
                        it.listeners.values.forEach { channel -> channel.close() }
                        it.listeners.clear()
                    }
                }
            }
            val socket = client.newWebSocket(request, listener)
            // Whoever stops waiting never gets to close the connection, so it must not come about.
            return try {
                withTimeoutOrNull(CONNECT_TIMEOUT_MS) { ready.await() } ?: throw HaException(HaFailure.Unreachable, "timeout")
            } catch (e: Throwable) {
                socket.cancel()
                throw e
            }
        }
    }
}
