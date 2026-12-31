// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaFailure
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.assist.StayEncrypted.stayEncrypted
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.HaPath
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.media.Pictures.ask
import io.github.oneandonlybaka.kiolauncher.notify.Media
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** What a tile is to show. */
sealed interface Shown {
    class Picture(val bitmap: Bitmap) : Shown

    /** The view in which a stream plays. It has to be on the screen for the stream to begin; until it is [playing] the last picture stays above it. */
    class Live(val view: View, val playing: Boolean) : Shown

    /** The view is no longer to be used. */
    data object LiveEnded : Shown
}

/** Pictures and streams that a message names, fetched from Home Assistant or, for a picture, from a web address. */
class HaMedia(private val settings: Settings, private val secrets: Secrets) {
    /** Asking again with a refused token could get the tablet banned by Home Assistant. */
    @Volatile private var refused: HomeAccess? = null
    @Volatile private var accepted: HomeAccess? = null
    private val asking = Mutex()

    /** Addresses at Home Assistant that want a sign-in although no token may go there. It counts every such request as a failed attempt. */
    private val closed = ConcurrentHashMap.newKeySet<String>()

    /** Ways that did not work for a camera, and when that was tried; for a while the next best is taken at once. */
    private val notLive = ConcurrentHashMap<Pair<Way, String>, Long>()

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_SECONDS, TimeUnit.SECONDS)
            .stayEncrypted()
            .build()
    }

    /** With the token no redirect is followed: it would carry the token to a path that was not checked. */
    private val direct by lazy { client.newBuilder().followRedirects(false).followSslRedirects(false).build() }

    private suspend fun access(): HomeAccess {
        val home = HomeAccess.of(settings.config.first(), secrets.haToken.value)
        val failure = when {
            home.url.isBlank() -> HaFailure.NoAddress
            home.withheld -> HaFailure.Plain
            home.token.isBlank() -> HaFailure.NoToken
            home == refused -> HaFailure.BadToken
            home == accepted -> return home
            else -> null
        }
        if (failure != null) throw HaException(failure)
        // Asked once before all the tiles ask at the same time: that many refusals at once are what gets a tablet banned.
        asking.withLock {
            if (home == refused) throw HaException(HaFailure.BadToken)
            if (home != accepted) direct.ask(request("${home.url}/api/", home)) { check(it, home) }
            accepted = home
            closed.clear()
        }
        return home
    }

    fun tile(media: Media) = Tile(media.key, media.label) { context, longest, show ->
        when (media.kind) {
            Media.Kind.Camera -> stream(context, media.source, longest, show)
            Media.Kind.Image -> {
                val picture = try {
                    picture(context, media.source, longest)
                } catch (e: Unusable) {
                    // Unlike a camera's, it will be no other one next time, and may be large to fetch.
                    throw NotAgain(e.message.orEmpty())
                }
                show(Shown.Picture(picture))
                awaitCancellation()
            }
        }
    }

    /** Fetches the picture [source] once. */
    suspend fun picture(context: Context, source: String, longest: Int): Bitmap {
        val path = path(source)
        val home = if (path.startsWith("/")) access() else null
        val token = home?.takeIf { HaPath.tokenAllowed(path, PATHS) }
        val address = if (home != null) HaPath.resolve(home.url, path) else path
        val stranger = token == null && (home != null || DashboardUrl.sameOrigin(address, settings.config.first().haUrl))
        if (stranger && (address in closed || closed.size >= MAX_CLOSED)) throw NotAgain("asked before")
        return (if (token != null) direct else client).ask(request(address, token)) {
            if (stranger && it.code == UNAUTHORIZED) closed += address
            check(it, token)
            Pictures.still(context, it.body.source(), longest)
        }
    }

    /**
     * Shows the camera [entity] until its stream ends: a still at once, then live over WebRTC, or, where
     * that does not work, as HLS video a few seconds behind, or else as a sequence of pictures.
     */
    suspend fun stream(context: Context, entity: String, longest: Int, show: (Shown) -> Unit): Unit = coroutineScope {
        val home = access()
        val still = launch {
            try {
                show(Shown.Picture(picture(context, entity, longest)))
            } catch (e: IOException) {
                // A camera may have a stream and no still.
            }
        }
        for (way in Way.entries) {
            val tried = notLive[way to entity]
            if (tried != null && SystemClock.elapsedRealtime() - tried < TRY_LIVE_AGAIN_MS) continue
            try {
                live(context, home, entity, way) {
                    if (it is Shown.Live && it.playing) still.cancel()
                    show(it)
                }
            } catch (e: NotLive) {
                notLive[way to entity] = SystemClock.elapsedRealtime()
            }
        }
        still.join()
        var pictures = 0
        try {
            direct.ask(request("${home.url}/api/camera_proxy_stream/$entity", home)) { response ->
                check(response, home)
                Pictures.follow(context, response.body.byteStream(), longest) {
                    pictures++
                    show(Shown.Picture(it))
                }
            }
        } catch (e: IOException) {
            if (pictures > 0) throw e
        }
        // Of a camera that has nothing but a stream Home Assistant makes no sequence, only a still when asked for one.
        val pace = Pace()
        while (true) {
            show(Shown.Picture(picture(context, entity, longest)))
            pace.next()
        }
    }

    /** A connection to speak through a camera; whoever asks for it closes it. */
    suspend fun connect(): HaSocket = connect(access())

    private suspend fun connect(home: HomeAccess): HaSocket = try {
        HaSocket.connect(home)
    } catch (e: HaException) {
        if (e.failure == HaFailure.BadToken) refuse(home)
        throw e
    }

    /** Throws [NotLive] if no picture came at all, and [IOException] if it broke off later. */
    private suspend fun live(context: Context, home: HomeAccess, entity: String, way: Way, show: (Shown) -> Unit) {
        val socket = connect(home)
        try {
            val offered = socket.ask("camera/capabilities", entity)["frontend_stream_types"] as? JsonArray
            if (offered.orEmpty().none { (it as? JsonPrimitive)?.content == way.id }) throw NotLive("not offered")
            when (way) {
                Way.WebRtc -> try {
                    withContext(Dispatchers.Main) { LiveView(context).use(socket, entity, show) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RuntimeException) {
                    // The system's web view may be missing, or be replaced by an update right now.
                    throw NotLive("no web view")
                }
                Way.Hls -> playHls(context, home, socket, entity, show)
            }
        } finally {
            socket.close()
        }
    }

    /** The address holds a key of its own for this one stream; the token is not needed and does not go along. */
    @OptIn(UnstableApi::class)
    private suspend fun playHls(context: Context, home: HomeAccess, socket: HaSocket, entity: String, show: (Shown) -> Unit) {
        val path = (socket.ask("camera/stream", entity)["url"] as? JsonPrimitive)?.content.orEmpty()
        if (!path.startsWith(HLS_PATH)) throw NotLive("no address")
        val source = HlsMediaSource.Factory(DefaultHttpDataSource.Factory()).createMediaSource(MediaItem.fromUri(HaPath.resolve(home.url, path)))
        VideoPlayer.play(context, source, HLS_BUFFER_MS, show)
    }

    private fun path(source: String) = when {
        !Media.isEntity(source) -> source
        source.startsWith("image.") -> "/api/image_proxy/$source"
        else -> "/api/camera_proxy/$source"
    }

    private fun request(url: String, home: HomeAccess?): Request {
        val address = url.toHttpUrlOrNull() ?: throw IOException("not an address")
        return Request.Builder().url(address).apply { if (home != null) header("Authorization", "Bearer ${home.token}") }.build()
    }

    private fun refuse(home: HomeAccess) {
        accepted = null
        refused = home
    }

    private fun check(response: Response, home: HomeAccess?) {
        if (response.code == UNAUTHORIZED && home != null) {
            refuse(home)
            throw HaException(HaFailure.BadToken)
        }
        // Without the token as well: Home Assistant counts each of these as a failed attempt to sign in.
        if (response.code == UNAUTHORIZED) throw NotAgain("answer $UNAUTHORIZED")
        if (!response.isSuccessful) throw IOException("answer ${response.code}")
    }

    private companion object {
        const val CONNECT_SECONDS = 8L
        const val READ_SECONDS = 20L
        const val UNAUTHORIZED = 401

        /** After this many, nothing is asked for without the token any more: somebody is trying to get the tablet banned. */
        const val MAX_CLOSED = 10
        const val HLS_PATH = "/api/hls/"
        const val HLS_BUFFER_MS = 10_000
        const val TRY_LIVE_AGAIN_MS = 10 * 60_000L

        /** Where Home Assistant keeps pictures; some of it is handed out only with the token. */
        val PATHS = listOf("/local/", "/media/", "/api/image_proxy/", "/api/camera_proxy/")
    }
}

/** How a camera is shown live, the best first; the names are those of Home Assistant. */
private enum class Way(val id: String) { WebRtc("web_rtc"), Hls("hls") }

/** A camera cannot be shown live from here. */
class NotLive(reason: String) : IOException(reason)
