// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.data.text
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Plays a camera over WebRTC. The system's web view brings everything that takes; it shows one small page of the
 * launcher's own, which loads nothing. What has to be agreed with the camera goes through Home Assistant and is
 * carried between the two from here, so the page never gets to see the access token.
 */
@SuppressLint("SetJavaScriptEnabled")
internal class LiveView(private val context: Context) {
    private val fromPage = Channel<JsonObject>(Channel.UNLIMITED)
    private val loaded = CompletableDeferred<Unit>()
    private var port: WebMessagePort? = null
    private val view = WebView(context).apply {
        // With a height that is left open the page would count as having none, and so would the picture in it.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setBackgroundColor(Color.BLACK)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        settings.apply {
            javaScriptEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
        }
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                loaded.complete(Unit)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            // Unanswered, this would end the launcher as well.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                fromPage.close(IOException("the web view is gone"))
                loaded.completeExceptionally(IOException("the web view is gone"))
                return true
            }
        }
    }

    /** Plays [entity] until the stream breaks off. */
    suspend fun use(socket: HaSocket, entity: String, show: (Shown) -> Unit) {
        var playing = false
        try {
            play(socket, entity) {
                playing = it
                show(Shown.Live(view, it))
            }
        } catch (e: IOException) {
            throw if (playing) e else NotLive(e.message.orEmpty())
        } finally {
            show(Shown.LiveEnded)
            port?.close()
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
    }

    private suspend fun play(socket: HaSocket, entity: String, onPlaying: (Boolean) -> Unit) = coroutineScope {
        val config = socket.ask("camera/webrtc/get_client_config", entity)
        var playing = false
        launch {
            delay(START_LIMIT_MS)
            if (!playing) throw IOException("no picture in time")
        }
        onPlaying(false)
        load()
        send("start") {
            put("configuration", IceServers.needed(config["configuration"]))
            config["dataChannel"]?.let { put("dataChannel", it) }
        }
        var session: String? = null
        // What the page finds out before Home Assistant has given the session a name waits for it.
        val waiting = ArrayList<JsonElement>()
        fun tell(candidate: JsonElement) {
            val id = session
            if (id == null) waiting.add(candidate) else launch {
                socket.call("camera/webrtc/candidate") {
                    put("entity_id", entity)
                    put("session_id", id)
                    put("candidate", candidate)
                }
            }
        }
        for (message in fromPage) when (message.text("type")) {
            "offer" -> launch {
                val answers = socket.command("camera/webrtc/offer") {
                    put("entity_id", entity)
                    put("offer", message.text("sdp").orEmpty())
                }
                for (answer in answers) {
                    if ((answer["success"] as? JsonPrimitive)?.content == "false") throw IOException("offer refused")
                    val event = answer["event"] as? JsonObject ?: continue
                    when (event.text("type")) {
                        "session" -> {
                            session = event.text("session_id")
                            waiting.forEach(::tell)
                            waiting.clear()
                        }
                        "answer" -> send("answer") { put("sdp", event.text("answer").orEmpty()) }
                        "candidate" -> event["candidate"]?.let { send("candidate") { put("candidate", it) } }
                        "error" -> throw IOException("the camera refused")
                    }
                }
                throw IOException("Home Assistant is gone")
            }
            "candidate" -> message["candidate"]?.let(::tell)
            "playing" -> if (!playing) {
                playing = true
                onPlaying(true)
            }
            "failed" -> throw IOException("the stream broke off")
        }
    }

    private suspend fun load() {
        val page = context.assets.open(PAGE).use { it.readBytes().decodeToString() }
        view.loadDataWithBaseURL(ORIGIN, page, "text/html", "utf-8", null)
        loaded.await()
        val (here, there) = view.createWebMessageChannel()
        here.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
            override fun onMessage(port: WebMessagePort, message: WebMessage) {
                (runCatching { Json.parseToJsonElement(message.data.orEmpty()) }.getOrNull() as? JsonObject)?.let(fromPage::trySend)
            }
        })
        port = here
        view.postWebMessage(WebMessage("", arrayOf(there)), Uri.parse(ORIGIN))
    }

    private fun send(type: String, body: JsonObjectBuilder.() -> Unit) {
        port?.postMessage(
            WebMessage(
                buildJsonObject {
                    put("type", type)
                    body()
                }.toString(),
            ),
        )
    }

    private companion object {
        const val PAGE = "live.html"

        /** A name that belongs to nobody (RFC 6761). */
        const val ORIGIN = "https://camera.invalid"
        const val START_LIMIT_MS = 15_000L
    }
}

/** Asks Home Assistant something about the camera [entity]. */
internal suspend fun HaSocket.ask(type: String, entity: String): JsonObject =
    call(type) { put("entity_id", entity) }?.get("result") as? JsonObject ?: throw IOException("no answer to $type")
