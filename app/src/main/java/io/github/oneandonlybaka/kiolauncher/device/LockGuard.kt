// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * Keeps fingers off the system while the launcher is locked and has no device owner rights to
 * pin itself. Android's own surfaces stay reachable above a locked launcher otherwise: the task
 * bar with its apps at the lower edge, the notification shade and quick settings at the upper.
 *
 * The guard is a window of the accessibility service that nothing is drawn on and that covers the
 * whole screen. It lies above those surfaces, so every touch lands here instead of on them, and
 * is handed on to the launcher as if the guard were not there.
 */
object LockGuard {
    private var view: View? = null
    private var manager: WindowManager? = null

    /** Where the touches go: the launcher's activity while it is in front. Without it they are dropped. */
    @Volatile var target: ((MotionEvent) -> Unit)? = null

    val isUp: Boolean get() = view != null

    /** Puts the guard up or takes it down; call on the main thread. False if it could not be put up. */
    fun set(on: Boolean): Boolean {
        if (!on) {
            val current = view ?: return true
            runCatching { manager?.removeViewImmediate(current) }
            view = null
            manager = null
            return true
        }
        if (view != null) return true
        val service = KioAccessibilityService.current ?: return false
        val created = touchForwarder(service)
        val params = fullScreenOverlay()
        val windows = service.getSystemService(WindowManager::class.java)
        return runCatching {
            windows.addView(created, params)
            view = created
            manager = windows
        }.isSuccess
    }

    /** A window above everything, also above the bars at the edges and around a camera cut-out. */
    private fun fullScreenOverlay() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        title = "KioLauncher lock guard"
    }

    /** A view that shows nothing, takes every touch and hands it to [target]. */
    @SuppressLint("ClickableViewAccessibility")
    private fun touchForwarder(context: Context) = View(context).apply {
        setOnTouchListener { _, event ->
            val sink = target
            if (sink != null) {
                // The launcher fills the screen, so a place on the screen is the same place in it.
                val copy = MotionEvent.obtain(event)
                copy.setLocation(event.rawX, event.rawY)
                runCatching { sink(copy) }
                copy.recycle()
            }
            true
        }
    }
}
