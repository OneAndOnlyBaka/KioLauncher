// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import android.view.ViewGroup
import io.github.oneandonlybaka.kiolauncher.media.FittedVideo
import io.github.oneandonlybaka.kiolauncher.media.Shown
import java.io.IOException
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink

/**
 * The picture that comes with a conversation. It is shown by the launcher or by the window above another app, whichever
 * is there; the conversation itself does not depend on either.
 */
class TalkPicture internal constructor(private val egl: EglBase.Context) : VideoSink {
    private val watching = CopyOnWriteArraySet<VideoSink>()

    override fun onFrame(frame: VideoFrame) = watching.forEach { it.onFrame(frame) }

    /** Shows it until cancelled. */
    suspend fun show(context: Context, show: (Shown) -> Unit): Unit = withContext(Dispatchers.Main) {
        val view = FittedVideo(context)
        val main = Handler(Looper.getMainLooper())
        val first = CompletableDeferred<Unit>()
        val renderer = EglRenderer("KioTalk")
        renderer.init(egl, EglBase.CONFIG_PLAIN, GlRectDrawer())
        var size = 0 to 0
        val sink = VideoSink { frame ->
            val now = frame.rotatedWidth to frame.rotatedHeight
            if (now != size) {
                size = now
                main.post { view.fit(now.first.toFloat(), now.second) }
                renderer.setLayoutAspectRatio(now.first.toFloat() / now.second)
            }
            renderer.onFrame(frame)
            first.complete(Unit)
        }
        view.texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = renderer.createEglSurface(surface)
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                // Released by the renderer once it has let go of it, or it would draw on what is no longer there.
                renderer.releaseEglSurface { surface.release() }
                return false
            }
        }
        try {
            watching += sink
            show(Shown.Live(view, playing = false))
            withTimeoutOrNull(START_LIMIT_MS) { first.await() } ?: throw IOException("no picture in time")
            show(Shown.Live(view, playing = true))
            awaitCancellation()
        } finally {
            watching -= sink
            show(Shown.LiveEnded)
            (view.parent as? ViewGroup)?.removeView(view)
            renderer.release()
        }
    }

    private companion object {
        const val START_LIMIT_MS = 15_000L
    }
}
