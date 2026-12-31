// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import android.content.Context
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Plays a camera's stream without its sound, which a call would bring a second time. */
@OptIn(UnstableApi::class)
internal object VideoPlayer {
    private const val START_LIMIT_MS = 15_000L
    private const val STALL_LIMIT_MS = 5_000L
    private const val START_BUFFER_MS = 100

    /**
     * Plays [source] until it breaks off. [bufferMs] is how much is loaded ahead: the less, the closer to what happens
     * right now. Throws [NotLive] if no picture came at all.
     */
    suspend fun play(context: Context, source: MediaSource, bufferMs: Int, show: (Shown) -> Unit): Nothing = withContext(Dispatchers.Main) {
        // Its messages may name the address, and with it user and password.
        Log.setLogLevel(Log.LOG_LEVEL_OFF)
        val buffer = DefaultLoadControl.Builder().setBufferDurationsMs(bufferMs, bufferMs, START_BUFFER_MS, START_BUFFER_MS).build()
        val started = CompletableDeferred<Unit>()
        val ended = CompletableDeferred<Nothing>()
        fun end(reason: IOException) {
            ended.completeExceptionally(reason)
            started.completeExceptionally(reason as? CameraRefuses ?: NotLive(reason.message.orEmpty()))
        }
        val thread = PlaybackThread { end(IOException("the player failed", it)) }.apply { start() }
        val player = ExoPlayer.Builder(context).setLoadControl(buffer).setLooper(Looper.getMainLooper()).setPlaybackLooper(thread.looper).build()
        val view = FittedVideo(context)
        try {
            player.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    started.complete(Unit)
                    show(Shown.Live(view, playing = true))
                }

                override fun onVideoSizeChanged(size: VideoSize) = view.fit(size.width * size.pixelWidthHeightRatio, size.height)

                override fun onPlayerError(error: PlaybackException) =
                    end(if (isRefusal(error)) CameraRefuses() else IOException("the stream broke off: ${error.errorCodeName}"))

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) end(IOException("the stream ended"))
                }
            })
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            player.setVideoTextureView(view.texture)
            show(Shown.Live(view, playing = false))
            player.setMediaSource(source)
            player.playWhenReady = true
            player.prepare()
            withTimeoutOrNull(START_LIMIT_MS) { started.await() } ?: throw NotLive("no picture in time")
            val watch = launch {
                while (true) {
                    val before = player.currentPosition
                    delay(STALL_LIMIT_MS)
                    // Left standing, the last picture would pass for what is happening now.
                    if (player.currentPosition == before) end(IOException("the stream stands still"))
                }
            }
            try {
                ended.await()
            } finally {
                watch.cancel()
            }
        } finally {
            show(Shown.LiveEnded)
            player.release()
            thread.quitSafely()
            (view.parent as? ViewGroup)?.removeView(view)
        }
    }

    /** The player has no code of its own for a refused password, only the camera's answer in the text. */
    private fun isRefusal(error: PlaybackException) = generateSequence<Throwable>(error) { it.cause }.any { it.message.orEmpty().endsWith(" 401") }
}

/**
 * The player works here instead of on a thread of its own: it takes some answers of a camera for granted, and what it
 * throws over a wrong one would end the launcher, and a call with it. It goes on running so that the player can be released.
 */
private class PlaybackThread(private val onFailure: (RuntimeException) -> Unit) : HandlerThread("KioVideo", Process.THREAD_PRIORITY_AUDIO) {
    override fun onLooperPrepared() {
        while (true) {
            try {
                return Looper.loop()
            } catch (e: RuntimeException) {
                onFailure(e)
            }
        }
    }
}

/** Shows a video as large as it fits, without distorting it. */
internal class FittedVideo(context: Context) : ViewGroup(context) {
    val texture = TextureView(context).also(::addView)
    private var ratio = 0f

    fun fit(width: Float, height: Int) {
        ratio = if (height > 0) width / height else 0f
        requestLayout()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(View.getDefaultSize(0, widthSpec), View.getDefaultSize(0, heightSpec))

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val (width, height) = right - left to bottom - top
        val wide = if (ratio <= 0f) width else minOf(width, (height * ratio).roundToInt())
        val high = if (ratio <= 0f) height else minOf(height, (width / ratio).roundToInt())
        texture.measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(high, MeasureSpec.EXACTLY))
        texture.layout((width - wide) / 2, (height - high) / 2, (width + wide) / 2, (height + high) / 2)
    }
}
