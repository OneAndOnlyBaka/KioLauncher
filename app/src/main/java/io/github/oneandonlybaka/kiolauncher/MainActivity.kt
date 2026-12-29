// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher

import android.Manifest
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.PowerManager
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import io.github.oneandonlybaka.kiolauncher.device.KioAdminReceiver
import io.github.oneandonlybaka.kiolauncher.device.LocalNetwork
import io.github.oneandonlybaka.kiolauncher.device.LockGuard
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttService
import io.github.oneandonlybaka.kiolauncher.ui.LauncherHost
import io.github.oneandonlybaka.kiolauncher.ui.LauncherRoot
import io.github.oneandonlybaka.kiolauncher.ui.TypingCounts
import io.github.oneandonlybaka.kiolauncher.ui.clock.TimeFormat
import io.github.oneandonlybaka.kiolauncher.ui.dashboard.DashboardController
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: HomeViewModel by viewModels()
    private lateinit var dashboard: DashboardController
    private lateinit var restDashboard: DashboardController

    private val askMicrophone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            // Now the service may also hold the microphone in the background (wake word).
            MqttService.start(this, microphone = true)
            vm.assist.trigger()
        }
    }

    private val askMicrophoneForPhone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Now the service may hold the microphone while a call goes on behind another app.
        if (granted) MqttService.start(this, microphone = true)
    }

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Now the service may also hold the camera in the background (motion detection).
        if (granted) MqttService.start(this, microphone = true)
    }

    /** Asked once per start, so that a refusal does not bring the question up again and again. */
    private var askedLocalNetwork = false
    private val askLocalNetwork = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // The broker connection tries again by itself; the dashboard is fetched anew.
        if (granted) dashboard.reload()
    }

    /** Changes whenever the user comes back, e.g. from a system settings page. */
    private var resumeCount by mutableIntStateOf(0)

    /** Touches the lock guard caught above the system's surfaces, handed on as if they had come here. */
    private val guardTarget: (MotionEvent) -> Unit = { dispatchTouchEvent(it) }

    private val host = object : LauncherHost {
        override val dashboard get() = this@MainActivity.dashboard
        override val restDashboard get() = this@MainActivity.restDashboard
        override val resumeCount get() = this@MainActivity.resumeCount

        override fun deviceStatusChanged() {
            this@MainActivity.resumeCount++
        }

        override fun askLocalNetworkOnce() {
            if (askedLocalNetwork || !LocalNetwork.missing(this@MainActivity)) return
            askedLocalNetwork = true
            askLocalNetwork.launch(LocalNetwork.PERMISSION)
        }

        override fun startAssist() {
            if (vm.assist.hasMicrophone) vm.assist.trigger() else askMicrophoneForAssist()
        }

        override fun askMicrophoneForAssist() = askMicrophone.launch(Manifest.permission.RECORD_AUDIO)

        override fun askMicrophoneForPhone() = this@MainActivity.askMicrophoneForPhone.launch(Manifest.permission.RECORD_AUDIO)

        override fun askCamera() = this@MainActivity.askCamera.launch(Manifest.permission.CAMERA)


        override fun hideStatusBar(hide: Boolean) = this@MainActivity.hideStatusBar(hide)

        override fun closeDialogs() = this@MainActivity.closeDialogs()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Dark bars with light symbols whatever the system theme; older Android versions would paint the navigation bar light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        dashboard = DashboardController(this)
        restDashboard = DashboardController(this)
        handleWake(intent)
        skipSystemLockScreen()
        // Before the first picture, so that the bar does not have to slide out. Who wants it gets it
        // back as soon as the settings are read.
        hideStatusBar(true)
        MqttService.start(this, microphone = true)
        // The wish to light the display (see handleWake) is fulfilled once it is lit.
        lifecycleScope.launch { vm.display.state.collect { if (it.on) setTurnScreenOn(false) } }
        // Here and not where the pages are drawn: nothing is drawn while another app is in front, and a page
        // that came without encryption must go as soon as that is no longer allowed.
        lifecycleScope.launch {
            vm.config.collect { config ->
                val allowed = config?.allowPlain == true
                dashboard.allowPlain = allowed
                restDashboard.allowPlain = allowed
            }
        }
        // Here too: the lock must hold whether or not anything is drawn.
        lifecycleScope.launch { combine(vm.lock.locked, vm.lock.decided) { locked, _ -> locked }.collect(::pinWhileLocked) }
        setContent { TypingCounts(onTyped = vm::touched) { LauncherRoot(vm, application as KioApp, host) } }
    }

    override fun onStart() {
        super.onStart()
        skipSystemLockScreen()
    }

    override fun onResume() {
        super.onResume()
        // The language may have changed, and with it what "12 or 24 hours" means where it is not set.
        vm.languagesAre(resources.configuration.locales.toLanguageTags())
        TimeFormat.refresh(this)
        skipSystemLockScreen()
        resumeCount++
        vm.setInFront(true)
        LockGuard.target = guardTarget
        // Android pins only what is in front: locked behind another app, the launcher is pinned as it comes back.
        pinWhileLocked(vm.lock.locked.value)
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) pinWhileLocked(vm.lock.locked.value)
    }

    override fun onPause() {
        if (LockGuard.target === guardTarget) LockGuard.target = null
        vm.setInFront(false)
        super.onPause()
    }

    override fun onDestroy() {
        restDashboard.destroy()
        dashboard.destroy()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleWake(intent)
        // Locked, the launcher stays on the page it will be unlocked to.
        if (intent.hasCategory(Intent.CATEGORY_HOME) && !vm.lock.locked.value) vm.goHome()
    }

    /** While locked, a keyboard does no more than a finger could: only Back, volume and the like get through. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (vm.lock.locked.value && !event.isSystem) return true
        // Typing on a connected keyboard is being there as much as a touch is.
        if (!event.isSystem) vm.touched()
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        vm.touched()
        return super.dispatchTouchEvent(event)
    }

    /**
     * As device owner, pins the launcher while it is locked so Home, Recents and the status bar
     * cannot be used to get around the lock, and no other app can be started. Without device owner
     * rights the accessibility service brings the launcher back instead.
     */
    private fun pinWhileLocked(locked: Boolean) {
        val policy = getSystemService(DevicePolicyManager::class.java)
        if (!policy.isDeviceOwnerApp(packageName)) return
        // A launcher that was started anew has not read yet whether it is locked: what was pinned stays so until it has.
        if (!locked && !vm.lock.decided.value) return
        runCatching {
            val pinned = getSystemService(ActivityManager::class.java).lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
            if (locked && !pinned) {
                val admin = ComponentName(this, KioAdminReceiver::class.java)
                policy.setLockTaskPackages(admin, arrayOf(packageName))
                // Nothing of Android's own: by default the power menu stays, and with it the way into safe mode.
                policy.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
                startLockTask()
            } else if (!locked && pinned) {
                stopLockTask()
            }
        }
    }

    /** Answers every window that belongs to this one with Back. The cards over other apps are of another type. */
    private fun closeDialogs() {
        for (root in WindowInspector.getGlobalWindowViews()) {
            val type = (root.layoutParams as? WindowManager.LayoutParams)?.type ?: continue
            if (root === window.decorView || type !in OWN_WINDOWS) continue
            root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
    }

    private fun hideStatusBar(hide: Boolean) {
        endLostBarAnimation()
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hide) bars.hide(WindowInsetsCompat.Type.statusBars()) else bars.show(WindowInsetsCompat.Type.statusBars())
    }

    /**
     * When the display goes dark just as the status bar starts to slide, Android may never report
     * the end of it. Compose waits for that end and until then keeps the room for a bar that is
     * gone: everything sits too low, and the quick panel cannot be pulled from the edge. An end
     * reported without need does no harm.
     */
    private fun endLostBarAnimation() {
        window.decorView.dispatchWindowInsetsAnimationEnd(WindowInsetsAnimation(WindowInsets.Type.statusBars(), null, 0))
    }

    /** Home Assistant switched the display on: light it up and skip a swipe-only lock screen. */
    private fun handleWake(intent: Intent) {
        if (!intent.getBooleanExtra(EXTRA_WAKE, false)) return
        // Only while the display is dark, and taken back as soon as it is lit (see below): left
        // standing, it lights the display again whenever this window is shown anew, even while
        // the tablet is just being sent to sleep.
        if (!getSystemService(PowerManager::class.java).isInteractive) setTurnScreenOn(true)
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, null)
    }

    /**
     * Android's own lock screen without a PIN ("swipe") only stands in the way on a panel: the
     * launcher shows in front of it and puts it away. A lock screen with a PIN, pattern or password
     * is somebody's decision and is left alone.
     */
    private fun skipSystemLockScreen() {
        val keyguard = getSystemService(KeyguardManager::class.java)
        val open = !keyguard.isKeyguardSecure
        setShowWhenLocked(open)
        if (open && keyguard.isKeyguardLocked) keyguard.requestDismissKeyguard(this, null)
    }

    companion object {
        /** Dialogs and popups; [WindowManager.LayoutParams.TYPE_BASE_APPLICATION] is the launcher itself. */
        private val OWN_WINDOWS = WindowManager.LayoutParams.TYPE_APPLICATION..WindowManager.LayoutParams.LAST_SUB_WINDOW

        /** Intent extra: the launcher was started to switch the display on. */
        const val EXTRA_WAKE = "io.github.oneandonlybaka.kiolauncher.WAKE"
    }
}
