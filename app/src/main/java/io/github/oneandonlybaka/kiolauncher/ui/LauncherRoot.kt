// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.LauncherEvent
import io.github.oneandonlybaka.kiolauncher.apps.AppEntry
import io.github.oneandonlybaka.kiolauncher.apps.BuiltIn
import io.github.oneandonlybaka.kiolauncher.ui.home.FunctionTile
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeTile
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import io.github.oneandonlybaka.kiolauncher.mqtt.ShowPage
import io.github.oneandonlybaka.kiolauncher.mqtt.ShownInside
import io.github.oneandonlybaka.kiolauncher.mqtt.ShownPage
import io.github.oneandonlybaka.kiolauncher.ui.dashboard.DashboardController
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeViewModel
import io.github.oneandonlybaka.kiolauncher.ui.home.Screen
import io.github.oneandonlybaka.kiolauncher.ui.theme.KioTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

/** What the launcher's screen needs from the activity it is shown in. */
interface LauncherHost {
    val dashboard: DashboardController
    val restDashboard: DashboardController

    /** Changes whenever the user comes back, e.g. from a system settings page. */
    val resumeCount: Int

    /** What the launcher may do to the tablet has changed: the settings read it again. */
    fun deviceStatusChanged()

    /** Asks for access to the local network, once per start and only where it is missing. */
    fun askLocalNetworkOnce()

    /** Starts the voice assistant, asking for the microphone first where it is missing. */
    fun startAssist()

    fun askMicrophoneForAssist()

    fun askMicrophoneForPhone()

    fun askCamera()

    fun hideStatusBar(hide: Boolean)

    /** Closes dialogs, also those of a web page: windows of their own that would lie above the rest screen. */
    fun closeDialogs()
}

/** The whole launcher: theme, pages, and everything that lies above them. */
@Composable
fun LauncherRoot(vm: HomeViewModel, app: KioApp, host: LauncherHost) {
    val themeConfig = vm.config.collectAsStateWithLifecycle().value
    KioTheme(themeConfig?.colorTheme ?: ColorTheme.Ocean, themeConfig?.accentColor.orEmpty()) {
        val apps by vm.apps.collectAsStateWithLifecycle()
        val tiles by vm.tiles.collectAsStateWithLifecycle()
        val config = themeConfig ?: return@KioTheme
        // Nothing to touch before it is known whether the launcher is locked: a tile would start its app.
        if (!vm.lock.decided.collectAsStateWithLifecycle().value) return@KioTheme
        LauncherContent(vm, app, host, config, apps, tiles)
    }
}

@Composable
private fun LauncherContent(
    vm: HomeViewModel,
    app: KioApp,
    host: LauncherHost,
    config: Config,
    apps: List<AppEntry>,
    tiles: List<HomeTile>,
) {
    LocalNetworkEffect(config, host)

    val mqttStatus by vm.mqttStatus.collectAsStateWithLifecycle()
    val assistState by vm.assist.state.collectAsStateWithLifecycle()
    val background by vm.background.collectAsStateWithLifecycle()
    val mode = panelMode(vm)
    var settingsPrompt by remember { mutableStateOf(false) }
    val openSettings = {
        if (config.lockEnabled && vm.lock.hasPattern) settingsPrompt = true else vm.show(Screen.Settings)
    }

    val remotePages = remember { RemotePages(vm, host.dashboard) }
    val caughtInUse by vm.lock.caughtInUse.collectAsStateWithLifecycle()
    val pageHeld = mode.locked && caughtInUse && !config.homeAfterLock && remotePages.canHold()
    DashboardEffects(vm, host, config, mode, remotePages, pageHeld)
    LeavingEffect(vm, remotePages)
    SettingsStayGuardedEffect(vm)
    NoInputWhileRestingEffect(mode.resting, host)
    ShownEffect(vm, app, host, config, mode, remotePages, pageHeld)

    val info = panelInfo(vm, config, tiles)
    StatusBarEffect(config.hideStatusBar, host)

    Box(Modifier.fillMaxSize()) {
        Screens(vm, app, host, config, apps, tiles, mqttStatus, background, info, openSettings)
        if (settingsPrompt) {
            SettingsPatternPrompt(
                lock = vm.lock,
                onUnlocked = {
                    settingsPrompt = false
                    vm.show(Screen.Settings)
                },
                onCancel = { settingsPrompt = false },
            )
        }
        Overlays(vm, app, host.dashboard, host.restDashboard, config, mode, remotePages.lockedView, pageHeld, assistState, info)
    }
}

@Composable
private fun LocalNetworkEffect(config: Config, host: LauncherHost) {
    LaunchedEffect(config.mqttHost, config.dashboardUrl, config.haUrl) {
        val wanted = config.mqttHost.isNotBlank() || config.dashboardUrl.isNotBlank() || config.haUrl.isNotBlank()
        if (wanted) host.askLocalNetworkOnce()
    }
}

/** Keeps both dashboards on the page they should show, whoever asked for it. */
@Composable
private fun DashboardEffects(
    vm: HomeViewModel,
    host: LauncherHost,
    config: Config,
    mode: PanelMode,
    remotePages: RemotePages,
    pageHeld: Boolean,
) {
    val dashboard = host.dashboard
    LaunchedEffect(config.dashboardUrl) { dashboard.show(config.dashboardUrl) }
    val showRequest by vm.showRequest.collectAsStateWithLifecycle()
    LaunchedEffect(showRequest) {
        val request = showRequest ?: return@LaunchedEffect
        vm.showRequest.value = null
        remotePages.handle(request, config.dashboardUrl, mode.resting, mode.locked, pageHeld)
    }
    LaunchedEffect(mode.locked) { if (!mode.locked) remotePages.unlocked() }
    LaunchedEffect(config.restDisplay, config.restDashboardUrl, config.dashboardUrl, remotePages.lockedView) {
        host.restDashboard.show(
            remotePages.lockedView ?: if (config.restDisplay == RestDisplay.Dashboard) config.restDashboardUrl.ifEmpty { config.dashboardUrl } else "",
        )
    }
    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                LauncherEvent.ReloadDashboard -> dashboard.startOver()
                LauncherEvent.ReloadBackground -> Unit // handled by the BackgroundStore
                is LauncherEvent.Show -> Unit // handled by the app, which hands over a request
            }
        }
    }
}

/**
 * What happens when the panel is left: the display goes off, or the launcher locks. Collected
 * here and not read as state, which stands still as soon as the display is dark.
 */
@Composable
private fun LeavingEffect(vm: HomeViewModel, remotePages: RemotePages) {
    LaunchedEffect(Unit) {
        combine(vm.display.state, vm.lock.locked) { display, locked -> display.on to locked }
            .distinctUntilChanged()
            .drop(1)
            .collect { (on, locked) ->
                if (!on) remotePages.dropLockedView()
                val config = vm.config.value
                if ((!on || locked) && config?.homeAfterLock == true) remotePages.startPage(config.dashboardUrl)
            }
    }
}

/** Home Assistant may open the lock, but the settings ask for the pattern: left open, they are closed then. */
@Composable
private fun SettingsStayGuardedEffect(vm: HomeViewModel) {
    LaunchedEffect(Unit) {
        vm.lock.remoteUnlocks.drop(1).collect { if (vm.screen == Screen.Settings && vm.lock.hasPattern) vm.show(Screen.Home) }
    }
}

/** Under the rest screen nothing is typed into: a keyboard that is still open is put away. */
@Composable
private fun NoInputWhileRestingEffect(resting: Boolean, host: LauncherHost) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(resting) {
        if (resting) {
            host.dashboard.endTyping()
            host.closeDialogs()
            focus.clearFocus(force = true)
            keyboard?.hide()
        }
    }
}

/** Tells the app which page is showing and which view the dashboard has open; Home Assistant gets to know both. */
@Composable
private fun ShownEffect(
    vm: HomeViewModel,
    app: KioApp,
    host: LauncherHost,
    config: Config,
    mode: PanelMode,
    remotePages: RemotePages,
    pageHeld: Boolean,
) {
    val restingOnDashboard = mode.resting && !pageHeld && host.restDashboard.error == null && !host.restDashboard.refused &&
        (remotePages.lockedView != null || config.restDisplay == RestDisplay.Dashboard)
    val page = when {
        pageHeld || restingOnDashboard -> ShownPage.Dashboard
        mode.resting -> ShownPage.Clock
        vm.screen != Screen.Home -> ShownPage.Other
        vm.currentPage == ShowPage.Dashboard -> ShownPage.Dashboard
        else -> ShownPage.Apps
    }
    val address = (if (restingOnDashboard) host.restDashboard else host.dashboard).shownAddress
    // What Home Assistant puts on the locked panel is a view of the dashboard, not of the rest screen's own one.
    val ownRestDashboard = restingOnDashboard && remotePages.lockedView == null && config.restDashboardUrl.isNotEmpty()
    val server = if (ownRestDashboard) config.restDashboardUrl else config.dashboardUrl
    LaunchedEffect(page, address, server) {
        app.shownInside.value = ShownInside(page, ShownInside.view(address, server))
    }
}

/** Android's status bar repeats the clock and shows little a panel needs; without it the picture is calmer. */
@Composable
private fun StatusBarEffect(hide: Boolean, host: LauncherHost) {
    LaunchedEffect(hide, host.resumeCount) { host.hideStatusBar(hide) }
}
