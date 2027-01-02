// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomTarget
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.apps.AppEntry
import io.github.oneandonlybaka.kiolauncher.apps.BuiltIn
import io.github.oneandonlybaka.kiolauncher.ui.home.FunctionTile
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeTile
import io.github.oneandonlybaka.kiolauncher.data.Background
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.mqtt.ShowPage
import io.github.oneandonlybaka.kiolauncher.sip.CallTarget
import io.github.oneandonlybaka.kiolauncher.sip.DoorButton
import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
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
    tiles: List<HomeTile>,
    mqttStatus: MqttStatus,
    background: Background,
    openSettings: () -> Unit,
    badges: Map<String, Int>,
    status: @Composable () -> Unit,
) {
    // Whom the telephone can call, and the list of them while it is open.
    val targets = remember(config.sipTargets) { CallTarget.parse(config.sipTargets) }
    val doors = remember(config) { config.doors.filter { it.dial.isNotEmpty() } }
    var choosing by remember { mutableStateOf(false) }
    // A dialog is a window of its own and would lie above the rest screen, usable without the pattern.
    val resting by vm.lock.resting.collectAsStateWithLifecycle()
    val phoneInstalled by app.phone.installed.collectAsStateWithLifecycle()
    val rooms by app.intercom.targets.collectAsStateWithLifecycle()
    val byPhone = canCall(config, phoneInstalled)
    val byIntercom = canRing(config, rooms)
    val canCall = byPhone || byIntercom
    // What is chosen here is meant for a line that is free; the call that came has a card of its own.
    val calling by app.phone.call.collectAsStateWithLifecycle()
    val busy = calling != null
    LaunchedEffect(resting, canCall, busy) { if (resting || !canCall || busy) choosing = false }
    if (choosing && canCall && !resting) {
        CallChooser(
            doors = if (byPhone) doors else emptyList(),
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
            onDoor = { door, button ->
                choosing = false
                app.phone.door(DoorStation.Press(button.keys, door.dial, during = null))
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
    phoneInstalled && config.sipEnabled && (config.doors.any { it.dial.isNotEmpty() } || CallTarget.parse(config.sipTargets).isNotEmpty())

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
    tiles: List<HomeTile>,
    mqttStatus: MqttStatus,
    background: Background,
    openSettings: () -> Unit,
    badges: Map<String, Int>,
    status: @Composable () -> Unit,
    onPhone: (() -> Unit)?,
    onDashboard: () -> Unit,
) {
    // Without anybody to call the tile for it is left out, as the word in the head line is.
    val shown = remember(tiles, onPhone == null) { tiles.filterNot { it is FunctionTile && it.which == BuiltIn.Call && onPhone == null } }
    HomeScreen(
        tiles = shown,
        editing = vm.editing,
        mqttStatus = mqttStatus,
        // A tablet that knows no broker is most likely new. Who pairs can change all settings, so where those
        // are behind the pattern, this is as well.
        offerConnect = mqttStatus == MqttStatus.Off && !(config.lockEnabled && vm.lock.hasPattern),
        background = background,
        backgroundDim = config.backgroundDim,
        backgroundBlur = config.backgroundBlur,
        onLaunch = vm::launch,
        onEditMode = vm::setEditMode,
        onRemove = { vm.removeTile(it.key) },
        onMove = { tile, delta -> vm.moveTile(tile.key, delta, shown.mapTo(HashSet()) { it.key }) },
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

/** The list of whom to call. The door intercoms come first: speak to one, or send it a code without speaking. */
@Composable
private fun CallChooser(
    doors: List<DoorStation>,
    targets: List<CallTarget>,
    /** Whom the intercom reaches. */
    rooms: List<IntercomTarget>,
    onRoom: (IntercomTarget) -> Unit,
    onDial: (String) -> Unit,
    onDoor: (DoorStation, DoorButton) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 64.dp)) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleLarge) }
        },
        title = { Text(stringResource(R.string.phone_call)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                val both = rooms.isNotEmpty() && (doors.isNotEmpty() || targets.isNotEmpty())
                if (both) Text(stringResource(R.string.intercom), style = MaterialTheme.typography.titleMedium)
                CardButtons(rooms.map { room -> CardAction(room.id, room.name, wide = true) { onRoom(room) } }, of = null)
                if (both) Text(stringResource(R.string.phone), style = MaterialTheme.typography.titleMedium)
                for (door in doors) {
                    val name = door.name.ifEmpty { stringResource(R.string.call_door_station) }
                    val station = CardAction("station${door.slot}", name, "mdi:phone", TileLook.Prominent, wide = true) { onDial(door.dial) }
                    val buttons = door.doorButtons.take(MAX_DOOR_BUTTONS)
                    CardButtons(listOf(station) + buttons.map { button -> CardAction("${door.slot}=${button.name}", button.name) { onDoor(door, button) } }, of = null)
                }
                CardButtons(targets.take(MAX_CALL_TARGETS).map { target -> CardAction("${target.name}=${target.number}", target.name, wide = true) { onDial(target.number) } }, of = null)
            }
        },
    )
}
