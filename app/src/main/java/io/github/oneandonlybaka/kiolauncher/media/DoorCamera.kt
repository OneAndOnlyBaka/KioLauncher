// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import io.github.oneandonlybaka.kiolauncher.media.Pictures.ask
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Semaphore
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The camera at the door, asked directly and not through Home Assistant: a stream over RTSP, or over HTTP a sequence
 * of pictures or a single one that is fetched again and again.
 */
class DoorCamera(private val address: String, private val user: String, private val password: String) {
    /** Another user or password makes another tile, so that one that was refused asks again. */
    fun tile(label: String) = Tile("door:${listOf(address, user, password).hashCode()}", label) { context, longest, show ->
        if (DoorCameraAddress.isRtsp(address)) playRtsp(context, show) else showHttp(context, longest, show)
    }

    private suspend fun showHttp(context: Context, longest: Int, show: (Shown) -> Unit) {
        val url = address.toHttpUrlOrNull() ?: throw IOException("not an address")
        val path = url.encodedPath + url.encodedQuery?.let { "?$it" }.orEmpty()
        val login = HttpLogin(user, password)
        val pace = Pace()
        var asked = false
        while (true) {
            val answer = login.answer("GET", path)
            // Names with an umlaut are common enough, and the ordinary way to set a header throws at them.
            val headers = Headers.Builder().apply { if (answer != null) addUnsafeNonAscii("Authorization", answer) }.build()
            val request = Request.Builder().url(url).headers(headers).build()
            val goOn = client.ask(request) { response ->
                if (response.code == UNAUTHORIZED) {
                    // Once more with what the camera asked for. A second refusal in a row means the password is wrong.
                    if (asked || user.isEmpty() || !login.take(response.headers("WWW-Authenticate"))) throw CameraRefuses()
                    asked = true
                    return@ask true
                }
                if (!response.isSuccessful) throw IOException("answer ${response.code}")
                asked = false
                if (response.body.contentType()?.type == "multipart") {
                    Pictures.follow(context, response.body.byteStream(), longest) { show(Shown.Picture(it)) }
                }
                show(Shown.Picture(Pictures.still(context, response.body.source(), longest, turn)))
                false
            }
            if (!goOn) pace.next()
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun playRtsp(context: Context, show: (Shown) -> Unit) {
        val source = RtspMediaSource.Factory().setForceUseRtpTcp(true).setTimeoutMs(TIMEOUT_MS).createMediaSource(MediaItem.fromUri(withLogin()))
        VideoPlayer.play(context, source, BUFFER_MS, show)
    }

    /** The player takes them out of the address again and sends them only when the camera asks. */
    private fun withLogin(): Uri {
        val uri = Uri.parse(address)
        if (user.isEmpty()) return uri
        return uri.buildUpon().encodedAuthority("${Uri.encode(user)}:${Uri.encode(password)}@${uri.encodedAuthority}").build()
    }

    private companion object {
        const val UNAUTHORIZED = 401
        const val BUFFER_MS = 1_000
        const val TIMEOUT_MS = 8_000L

        /** Who is at the door must not wait for large pictures in a message. */
        val turn = Semaphore(1)

        val client by lazy {
            // No redirects: they would lead the user name and password to a server nobody entered.
            OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).build()
        }
    }
}
