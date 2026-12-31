// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaFailure
import io.github.oneandonlybaka.kiolauncher.photos.PhotoReader
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.BufferedSource

/** Why a tile shows no picture. */
enum class Trouble { NoPicture, Unusable, NoAccess, CameraRefuses }

/** The camera at the door does not take user name and password. */
class CameraRefuses : IOException("signing in at the camera failed")

/** What came is no picture, or one that is too large. */
class Unusable(reason: String) : IOException(reason)

/** Asking again would bring nothing, or do harm. */
class NotAgain(reason: String) : IOException(reason)

/** What the tiles have in common: fetching with bounds, decoding no larger than needed, and trying again. */
object Pictures {
    private const val MAX_BYTES = 8 * 1024 * 1024
    private const val FIRST_PAUSE_MS = 2_000L
    private const val LONGEST_PAUSE_MS = 30_000L

    /** What ran this long was in order; the pauses begin anew after it. */
    private const val WENT_WELL_MS = 30_000L
    private const val NANOS_PER_MS = 1_000_000L
    private val decoding = Semaphore(1)

    fun decode(context: Context, bytes: ByteArray, longest: Int): Bitmap =
        PhotoReader.read(context, ImageDecoder.createSource(ByteBuffer.wrap(bytes)), { ByteArrayInputStream(bytes) }, longest)
            ?: throw Unusable("not a picture")

    /**
     * Reads one picture. Several tiles ask at once and a message comes back after a restart, so what they hold
     * together is kept small: the bytes are joined and decoded for one after the other, those with the same [turn].
     */
    suspend fun still(context: Context, body: BufferedSource, longest: Int, turn: Semaphore = decoding): Bitmap = try {
        val tooLong = body.request(MAX_BYTES + 1L)
        if (tooLong) throw Unusable("picture too large")
        turn.withPermit { decode(context, body.readByteArray(), longest) }
    } catch (e: OutOfMemoryError) {
        throw Unusable("no memory for the picture")
    }

    /** Sends [request] and hands over the answer; being cancelled ends the connection as well. */
    suspend fun <T> OkHttpClient.ask(request: Request, take: suspend (Response) -> T): T = withContext(Dispatchers.IO) {
        coroutineScope {
            val call = newCall(request)
            val end = launch(Dispatchers.Unconfined) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.execute().use { take(it) }
            } finally {
                end.cancel()
            }
        }
    }

    /**
     * Shows an MJPEG stream until it ends. Only the newest picture is decoded: a tablet slower than the camera
     * would otherwise fall further and further behind.
     */
    suspend fun follow(context: Context, input: InputStream, longest: Int, show: (Bitmap) -> Unit): Nothing = coroutineScope {
        val newest = Channel<ByteArray>(Channel.CONFLATED)
        launch(Dispatchers.IO) {
            try {
                val reader = MjpegReader(input.buffered())
                while (true) newest.send(reader.next() ?: break)
            } catch (e: OutOfMemoryError) {
                throw Unusable("no memory for the picture")
            } finally {
                newest.close()
            }
        }
        withContext(Dispatchers.IO) { newest.consumeEach { show(decode(context, it, longest)) } }
        throw IOException("the stream ended")
    }

    /**
     * Runs [show] again and again until cancelled, with growing pauses while it fails. Without access nothing changes
     * by asking again, and Home Assistant bans whoever keeps coming with a refused token.
     */
    suspend fun keepShowing(onTrouble: (Trouble) -> Unit, show: suspend () -> Unit) {
        var pause = FIRST_PAUSE_MS
        while (true) {
            val began = System.nanoTime()
            try {
                show()
            } catch (e: CameraRefuses) {
                // Some cameras shut out whoever keeps trying.
                onTrouble(Trouble.CameraRefuses)
                awaitCancellation()
            } catch (e: NotAgain) {
                onTrouble(Trouble.Unusable)
                awaitCancellation()
            } catch (e: IOException) {
                onTrouble(Trouble.NoPicture)
            } catch (e: HaException) {
                if (e.failure in WITHOUT_ACCESS) {
                    onTrouble(Trouble.NoAccess)
                    awaitCancellation()
                }
                onTrouble(Trouble.NoPicture)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                // What a camera sends may trip any part on the way. The launcher, and a call with it, must not end over a picture.
                onTrouble(Trouble.NoPicture)
            }
            if ((System.nanoTime() - began) / NANOS_PER_MS > WENT_WELL_MS) pause = FIRST_PAUSE_MS
            delay(pause)
            pause = (pause * 2).coerceAtMost(LONGEST_PAUSE_MS)
        }
    }

    private val WITHOUT_ACCESS = setOf(HaFailure.NoAddress, HaFailure.NoToken, HaFailure.Plain, HaFailure.BadToken, HaFailure.BadCertificate)
}

/**
 * Fetches single pictures one after the other: the next one only when the last has come, so that a slow camera is not
 * asked more often than it can answer, and a fast one no more than a few times a second.
 */
class Pace(private val everyMs: Long = STILL_EVERY_MS, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var last = now()

    suspend fun next() {
        delay(last + everyMs - now())
        last = now()
    }

    private companion object {
        const val STILL_EVERY_MS = 200L
    }
}
