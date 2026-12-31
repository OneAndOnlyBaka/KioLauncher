// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomTarget
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.apps.AppEntry
import io.github.oneandonlybaka.kiolauncher.data.Background
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.mqtt.ShowPage
import io.github.oneandonlybaka.kiolauncher.sip.CallCommand
import io.github.oneandonlybaka.kiolauncher.sip.CallTarget
import io.github.oneandonlybaka.kiolauncher.sip.DoorButton
import io.github.oneandonlybaka.kiolauncher.ui.dashboard.DashboardController
import io.github.oneandonlybaka.kiolauncher.ui.dashboard.DashboardPage
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeScreen
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeViewModel
import io.github.oneandonlybaka.kiolauncher.ui.home.Screen
import kotlinx.coroutines.launch

private const val DASHBOARD_INDEX = 0
private const val APPS_INDEX = 1
private const val PAGE_COUNT = 2

/** How many door buttons and people the list of whom to call has room for. */
private const val MAX_DOOR_BUTTONS = 6
private const val MAX_CALL_TARGETS = 8

/**
 * The two swipeable pages: dashboard on the left, tiles on the right.
 * The mode only decides which of them is the start page.
 */
@Composable
fun Pages(
    vm: HomeViewModel,
    app: KioApp,
    dashboard: DashboardController,
    config: Config,
    tiles: List<AppEntry>,
    mqttStatus: MqttStatus,
    background: Background,
    openSettings: () -> Unit,
    badges: Map<String, Int>,
    status: @Composable () -> Unit,
) {
    // Whom the telephone can call, and the list of them while it is open.
    val targets = remember(config.sipTargets) { CallTarget.parse(config.sipTargets) }
    val doors = remember(config.sipDoorButtons) { DoorButton.parse(config.sipDoorButtons) }
    var choosing by remember { mutableStateOf(false) }
    // A dialog is a window of its own and would lie above the rest screen, usable without the pattern.
    val resting by vm.lock.resting.collectAsStateWithLifecycle()
    val phoneInstalled by app.phone.installed.collectAsStateWithLifecycle()
    val rooms by app.intercom.targets.collectAsStateWithLifecycle()
    val byPhone = canCall(config, phoneInstalled)
    val byIntercom = canRing(config, rooms)
    val canCall = byPhone || byIntercom
    LaunchedEffect(resting, canCall) { if (resting || !canCall) choosing = false }
    if (choosing && canCall && !resting) {
        CallChooser(
            doorNumber = if (byPhone) config.sipDoorNumber else "",
            doors = doors,
            targets = if (byPhone) targets else emptyList(),
            rooms = if (byIntercom) rooms else emptyList(),
            onRoom = {
                choosing = false
                app.intercom.call(it)
            },
            onDial = { number ->
                choosing = false
                app.phone.dial(number)
            },
            onDoor = { door ->
                choosing = false
                app.call(CallCommand.Door(door.name))
            },
            onDismiss = { choosing = false },
        )
    }
    val startIndex = if (config.mode == Mode.Wall) DASHBOARD_INDEX else APPS_INDEX
    val pager = rememberPagerState(initialPage = startIndex) { PAGE_COUNT }
    val scope = rememberCoroutineScope()
    PagerEffects(vm, pager, startIndex)

    // A launcher has nothing behind it: back steps back inside the dashboard,
    // then returns to the start page.
    BackHandler {
        // The rest screen has a handler of its own, but this one may have come later.
        if (resting) return@BackHandler
        val onDashboard = pager.currentPage == DASHBOARD_INDEX
        if (vm.editing) vm.setEditMode(false)
        else if (!(onDashboard && dashboard.goBack())) vm.goHome()
    }

    DashboardUnderPager(
        pager = pager,
        dashboard = {
            DashboardPage(
                controller = dashboard,
                url = config.dashboardUrl,
                onShowApps = { scope.launch { pager.animateScrollToPage(APPS_INDEX) } },
                onOpenSettings = openSettings,
            )
        },
        tilePage = {
            TilePage(
                vm, config, tiles, mqttStatus, background, openSettings, badges, status,
                onPhone = if (canCall) ({ choosing = true }) else null,
                onDashboard = { scope.launch { pager.animateScrollToPage(DASHBOARD_INDEX) } },
            )
        },
    )
}

/** Whether "Call" is offered: it needs somebody to call, and the telephone app, which may be gone while its settings are kept. */
internal fun canCall(config: Config, phoneInstalled: Boolean): Boolean =
    phoneInstalled && config.sipEnabled && (config.sipDoorNumber.isNotBlank() || CallTarget.parse(config.sipTargets).isNotEmpty())

/** Whether somebody can be called over the intercom: Home Assistant has said whom, and it is allowed to run it. */
internal fun canRing(config: Config, rooms: List<IntercomTarget>): Boolean = config.intercomEnabled && config.signedOnly && rooms.isNotEmpty()

/** Keeps the pager and the view model agreed on which page is showing and which one is wanted. */
@Composable
private fun PagerEffects(vm: HomeViewModel, pager: PagerState, startIndex: Int) {
    LaunchedEffect(pager.currentPage) {
        vm.currentPage = if (pager.currentPage == DASHBOARD_INDEX) ShowPage.Dashboard else ShowPage.Apps
    }
    LaunchedEffect(vm.pageRequest) {
        val page = vm.pageRequest ?: return@LaunchedEffect
        // Cleared afterwards: clearing first would restart this effect and cut the scroll short.
        pager.animateScrollToPage(if (page == ShowPage.Dashboard) DASHBOARD_INDEX else APPS_INDEX)
        vm.pageRequest = null
    }
    LaunchedEffect(vm.homeSignal) {
        if (vm.homeSignal > 0) pager.animateScrollToPage(startIndex)
    }
}

/**
 * The dashboard does not travel with the pager. It stays in place underneath and the tile page
 * slides across it: a WebView that is only partly on screen gets too little memory for its
 * picture, drops parts of it and does not bring them back. Once the pager has come to rest on
 * the (empty) dashboard page, the dashboard is put in front so that it gets the touches.
 */
@Composable
private fun DashboardUnderPager(pager: PagerState, dashboard: @Composable () -> Unit, tilePage: @Composable () -> Unit) {
    val dashboardInFront by remember {
        derivedStateOf { pager.currentPage == DASHBOARD_INDEX && pager.currentPageOffsetFraction == 0f && !pager.isScrollInProgress }
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().zIndex(if (dashboardInFront) 1f else 0f)) { dashboard() }
        HorizontalPager(
            state = pager,
            beyondViewportPageCount = 1,
            // Swipes on the dashboard belong to the dashboard; its edge handle switches pages.
            userScrollEnabled = pager.currentPage != DASHBOARD_INDEX,
            modifier = Modifier.zIndex(if (dashboardInFront) 0f else 1f),
        ) { page ->
            if (page == DASHBOARD_INDEX) Box(Modifier.fillMaxSize()) else tilePage()
        }
    }
}

@Composable
private fun TilePage(
    vm: HomeViewModel,
    config: Config,
    tiles: List<AppEntry>,
    mqttStatus: MqttStatus,
    background: Background,
    openSettings: () -> Unit,
    badges: Map<String, Int>,
    status: @Composable () -> Unit,
    onPhone: (() -> Unit)?,
    onDashboard: () -> Unit,
) {
    HomeScreen(
        tiles = tiles,
        editing = vm.editing,
        mqttStatus = mqttStatus,
        background = background,
        backgroundDim = config.backgroundDim,
        backgroundBlur = config.backgroundBlur,
        onLaunch = vm::launch,
        onEditMode = vm::setEditMode,
        onRemove = { vm.removeTile(it.packageName) },
        onMove = { entry, delta -> vm.moveTile(entry.packageName, delta) },
        onAllApps = { vm.show(Screen.AllApps) },
        onPickTiles = { vm.show(Screen.PickTiles) },
        onSettings = openSettings,
        onRest = vm.lock::rest,
        onClock = { vm.show(Screen.Clock) },
        onPhone = onPhone,
        onDashboard = onDashboard,
        status = status,
        badges = badges,
    )
}

/** The list of whom to call. The door intercom comes first: speak to it, or send it a code without speaking. */
@Composable
private fun CallChooser(
    doorNumber: String,
    doors: List<DoorButton>,
    targets: List<CallTarget>,
    /** Whom the intercom reaches. */
    rooms: List<IntercomTarget>,
    onRoom: (IntercomTarget) -> Unit,
    onDial: (String) -> Unit,
    onDoor: (DoorButton) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.phone_call)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                val both = rooms.isNotEmpty() && (doorNumber.isNotBlank() || targets.isNotEmpty())
                if (both) Text(stringResource(R.string.intercom), style = MaterialTheme.typography.titleMedium)
                for (room in rooms) {
                    FilledTonalButton(
                        onClick = { onRoom(room) },
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                    ) { Text(room.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                if (both) Text(stringResource(R.string.phone), style = MaterialTheme.typography.titleMedium)
                if (doorNumber.isNotBlank()) {
                    Button(
                        onClick = { onDial(doorNumber) },
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                    ) { Text(stringResource(R.string.call_door_station), style = MaterialTheme.typography.titleLarge) }
                    for (door in doors.take(MAX_DOOR_BUTTONS)) {
                        OutlinedButton(
                            onClick = { onDoor(door) },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) { Text(door.name, style = MaterialTheme.typography.titleMedium) }
                    }
                }
                for (target in targets.take(MAX_CALL_TARGETS)) {
                    FilledTonalButton(
                        onClick = { onDial(target.number) },
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                    ) { Text(target.name, style = MaterialTheme.typography.titleLarge) }
                }
            }
        },
    )
}
