// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.notify

import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.oneandonlybaka.kiolauncher.device.KioAccessibilityService

/**
 * Shows Compose content in a small window above whatever app is in front. Uses the accessibility
 * service's overlay if that is running, otherwise the "display over other apps" permission.
 * Must be used from the main thread.
 */
class OverlayHost(private val appContext: Context) : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    private var view: ComposeView? = null
    private var manager: WindowManager? = null

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    init {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    /**
     * Whether the window covers the whole display, as pictures need it, or only its cards. Everything it covers
     * takes the touches away from the app beneath.
     */
    fun cover(whole: Boolean) {
        val current = view ?: return
        val params = current.layoutParams as? WindowManager.LayoutParams ?: return
        val size = if (whole) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
        if (params.width == size) return
        params.width = size
        params.height = size
        runCatching { manager?.updateViewLayout(current, params) }
    }

    val isShowing: Boolean get() = view != null

    /** Returns false if the launcher has no way to draw over other apps. */
    fun show(content: @Composable () -> Unit): Boolean {
        if (view != null) return true
        val service = KioAccessibilityService.current
        val context: Context
        val type: Int
        when {
            service != null -> {
                context = service
                type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            }
            Settings.canDrawOverlays(appContext) -> {
                context = appContext
                type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
            else -> return false
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.END }
        val created = ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@OverlayHost)
            setViewTreeSavedStateRegistryOwner(this@OverlayHost)
            setContent(content)
        }
        val wm = context.getSystemService(WindowManager::class.java)
        return runCatching {
            wm.addView(created, params)
            registry.currentState = Lifecycle.State.RESUMED
            view = created
            manager = wm
        }.isSuccess
    }

    fun hide() {
        val current = view ?: return
        registry.currentState = Lifecycle.State.CREATED
        runCatching { manager?.removeViewImmediate(current) }
        view = null
        manager = null
    }
}
