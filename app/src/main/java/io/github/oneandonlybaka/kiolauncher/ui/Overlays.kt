// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.assist.AssistState
import io.github.oneandonlybaka.kiolauncher.board.ClockBoard
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomCall
import io.github.oneandonlybaka.kiolauncher.mqtt.ShowPage
import io.github.oneandonlybaka.kiolauncher.notify.Gallery
import io.github.oneandonlybaka.kiolauncher.notify.NotifyMessage
import io.github.oneandonlybaka.kiolauncher.sip.NumberProposal
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCall
import io.github.oneandonlybaka.kiolauncher.ui.assist.AssistCard
import io.github.oneandonlybaka.kiolauncher.ui.call.NumbersCard
import io.github.oneandonlybaka.kiolauncher.ui.call.WiredCallCard
import io.github.oneandonlybaka.kiolauncher.ui.call.WiredIntercomCard
import io.github.oneandonlybaka.kiolauncher.ui.call.besideTelephone
import io.github.oneandonlybaka.kiolauncher.ui.call.callTiles
import io.github.oneandonlybaka.kiolauncher.ui.call.intercomTiles
import io.github.oneandonlybaka.kiolauncher.ui.dashboard.DashboardController
import io.github.oneandonlybaka.kiolauncher.ui.dim.PlaybackRow
import io.github.oneandonlybaka.kiolauncher.ui.dim.QuickPanel
import io.github.oneandonlybaka.kiolauncher.ui.dim.ShadeLayer
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeViewModel
import io.github.oneandonlybaka.kiolauncher.ui.home.Screen
import io.github.oneandonlybaka.kiolauncher.ui.home.statusWarnings
import io.github.oneandonlybaka.kiolauncher.ui.lock.PatternPrompt
import io.github.oneandonlybaka.kiolauncher.ui.lock.RestScreen
import io.github.oneandonlybaka.kiolauncher.ui.media.CallScene
import io.github.oneandonlybaka.kiolauncher.ui.media.MediaMessage
import io.github.oneandonlybaka.kiolauncher.ui.notify.NotifyCards
import io.github.oneandonlybaka.kiolauncher.ui.ring.RingCards

private const val RING_SCRIM_ALPHA = 0.85f
private const val CALL_SCRIM_ALPHA = 0.7f

/** What the plus button on a ringing timer adds. */
private const val TIMER_EXTENSION_MS = 60_000L

private val CARDS_MARGIN = 16.dp

/** What the clock keeps clear beyond the width of the message cards beside it. */
private val CARDS_CLEARANCE = 32.dp

/** Narrower over the clock, which moves aside for the cards. */
private val CARDS_WIDTH_RESTING = 400.dp
private val CARDS_WIDTH = 560.dp

/** How far down the cards sit on the tile page, to stay below its head line. */
private val HEAD_LINE_HEIGHT = 88.dp

/** On a display lower than this the rest of it would leave a card too small to read. */
private const val HEAD_LINE_FREE_FROM_DP = 420

/**
 * Everything that lies above the pages, from the bottom up: the rest screen with the lock, the
 * assistant, the shade that dims, the quick panel, a message with pictures, ringing alarms and timers, a call, the
 * small cards of other messages.
 */
@Composable
fun BoxScope.Overlays(
    vm: HomeViewModel,
    app: KioApp,
    dashboard: DashboardController,
    restDashboard: DashboardController,
    config: Config,
    mode: PanelMode,
    lockedView: String?,
    pageHeld: Boolean,
    assistState: AssistState,
    info: PanelInfo,
) {
    // How wide the message cards are, so that the clock can keep clear of them.
    var cardsWidth by remember { mutableIntStateOf(0) }
    if (mode.resting) RestLayer(vm, restDashboard, config, mode, lockedView, pageHeld, info, cardsWidth)
    val calling by app.phone.call.collectAsStateWithLifecycle()
    val inFront = Gallery.front(info.messages, inCall = calling != null)
    if (inFront == null) AssistLayer(vm, assistState)
    ShadeLayer(mode.display.brightness)
    if (!mode.locked) {
        val onDashboard = vm.screen == Screen.Home && !mode.resting && vm.currentPage == ShowPage.Dashboard
        QuickPanel(
            brightness = mode.display.brightness,
            canSetBrightness = vm.display.canSetBrightness,
            night = mode.night,
            onBrightness = { vm.display.setBrightness(it) },
            onNight = vm.dimmer::setNight,
            onReloadDashboard = if (onDashboard && config.dashboardUrl.isNotEmpty()) ({ dashboard.startOver(config.dashboardUrl) }) else null,
            playback = { PlaybackRow(vm.playback) },
        )
    }
    if (inFront != null) {
        MediaMessage(app, inFront, active = mode.display.on)
        // Above the pictures: that the microphone listens must be seen, and it must be possible to end it.
        AssistLayer(vm, assistState)
    }
    // Beneath calls and alarms, or a message could cover the button that declines or stops them.
    MessageCards(
        vm = vm,
        messages = Gallery.cards(info.messages, inCall = calling != null),
        resting = mode.resting,
        onWidth = { cardsWidth = it },
        modifier = Modifier.align(Alignment.TopEnd),
    )
    val proposal by app.numbers.pending.collectAsStateWithLifecycle()
    proposal?.let { if (!mode.locked && !mode.resting && !info.ringing) NumbersLayer(vm, app, config, it) }
    val speaking by app.intercom.call.collectAsStateWithLifecycle()
    val beside = besideTelephone(speaking, telephone = calling != null)
    val phone = calling
    // An alarm must always be answerable, but it must not cover the button that closes the microphone.
    val alarms: @Composable () -> Unit = { if (info.ringing) WiredRingCards(vm, info) }
    // The card lies above the lock, so the way to the pattern starts on it. An alarm goes first, as it does on the lock.
    var unlocking by remember { mutableStateOf(false) }
    if (!mode.locked || info.ringing || (phone == null && beside == null)) unlocking = false
    val onUnlock = { unlocking = true }.takeIf { mode.locked && !info.ringing }
    if (phone != null) CallLayer(app, config, mode, phone, info.messages, beside, onUnlock, alarms) else beside?.let { IntercomLayer(app, config, mode, it, onUnlock, alarms) }
    if (info.ringing && phone == null && beside == null) RingLayer(vm, info)
    if (unlocking) {
        BackHandler { unlocking = false }
        PatternPrompt(
            color = Color.White,
            blockedSeconds = vm.lock::blockedSeconds,
            onPattern = vm.lock::tryUnlock,
            onCancel = { unlocking = false },
            onForgotten = (vm.lock::recover).takeIf { vm.lock.hasRecovery },
            // The button that hangs up lies beneath it.
            staysWhilePaused = false,
        )
    }
}

@Composable
private fun BoxScope.AssistLayer(vm: HomeViewModel, state: AssistState) = AssistCard(
    state = state,
    onCancel = vm.assist::cancel,
    modifier = Modifier
        .align(Alignment.BottomCenter)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(bottom = 32.dp),
)

/** The clock or the read-only dashboard, with the pattern lock where it is on. */
@Composable
private fun RestLayer(
    vm: HomeViewModel,
    restDashboard: DashboardController,
    config: Config,
    mode: PanelMode,
    lockedView: String?,
    pageHeld: Boolean,
    info: PanelInfo,
    cardsWidth: Int,
) {
    BackHandler { }
    val timers = if (mode.locked && !config.timersOnLock) emptyList() else info.runningTimers
    RestScreen(
        clearEnd = if (Gallery.cards(info.messages, inCall = false).isEmpty()) 0.dp else with(LocalDensity.current) { cardsWidth.toDp() } + CARDS_CLEARANCE,
        config = restConfig(config, mode.night, showDashboard = lockedView != null),
        brightness = mode.display.brightness,
        onBrightness = { vm.display.setBrightness(it) },
        locked = mode.locked,
        pageHeld = pageHeld,
        restDashboard = restDashboard,
        photoFrame = vm.photoFrame,
        message = Gallery.outsideCall(info.messages).lastOrNull(),
        warnings = statusWarnings(info.status),
        weather = info.weather?.let { it.condition to info.weatherLine.orEmpty() },
        temperature = info.weather?.temperatureText(),
        alarm = info.nextAlarm?.at,
        board = { style, now ->
            ClockBoard.lines(info.clockItems, config.clockLines, info.nextAlarmLine, info.playingLine, info.newsLine, timers.size, style, now)
        },
        dark = !mode.display.on,
        timers = timers,
        onTools = {
            vm.lock.wake()
            vm.show(Screen.Clock)
        },
        onWake = vm.lock::wake,
        blockedSeconds = vm.lock::blockedSeconds,
        onPattern = vm.lock::tryUnlock,
        onForgotten = (vm.lock::recover).takeIf { vm.lock.hasRecovery },
    )
}

/** The settings as the rest screen wears them. */
private fun restConfig(config: Config, night: Boolean, showDashboard: Boolean): Config {
    // At night the clock may wear other clothes.
    val worn = if (!night) config else config.copy(
        clockStyle = config.nightClockStyle ?: config.clockStyle,
        clockColor = config.nightClockColor ?: config.clockColor,
    )
    return if (showDashboard) worn.copy(restDisplay = RestDisplay.Dashboard) else worn
}

/** Above everything, also above the lock: an alarm must always be answerable. */
@Composable
private fun RingLayer(vm: HomeViewModel, info: PanelInfo) {
    Scrim(RING_SCRIM_ALPHA) {
        FittingColumn(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(cardMargin()), 0.dp) { WiredRingCards(vm, info) }
    }
}

@Composable
private fun WiredRingCards(vm: HomeViewModel, info: PanelInfo) = RingCards(
    alarm = info.ringingAlarm,
    timers = info.ringingTimers,
    onSnooze = vm.alarms::snooze,
    onDismiss = vm.alarms::dismiss,
    onTimerStop = vm.timers::stop,
    onTimerPlus = { vm.timers.add(it, TIMER_EXTENSION_MS) },
)

/** Above everything, also above the lock: a call must be seen, and its ringing must be stoppable. */
@Composable
private fun CallLayer(app: KioApp, config: Config, mode: PanelMode, call: PhoneCall, messages: List<NotifyMessage>, beside: IntercomCall?, onUnlock: (() -> Unit)?, alarms: @Composable () -> Unit) {
    Scrim(CALL_SCRIM_ALPHA) {
        CallScene(app, callTiles(app, config, call, messages), Gallery.question(messages), active = mode.display.on) {
            val canAnswer = config.sipAnswerLocked || !mode.locked
            WiredCallCard(app, config, call, canAnswer, canCall = !mode.locked, onUnlock)
            // One button for both cards is enough.
            WiredIntercomCard(app, beside, canAnswer, canCall = false)
            alarms()
        }
    }
}

@Composable
private fun IntercomLayer(app: KioApp, config: Config, mode: PanelMode, call: IntercomCall, onUnlock: (() -> Unit)?, alarms: @Composable () -> Unit) {
    Scrim(CALL_SCRIM_ALPHA) {
        CallScene(app, intercomTiles(app, call), question = null, active = mode.display.on) {
            WiredIntercomCard(app, call, canAnswer = config.sipAnswerLocked || !mode.locked, canCall = !mode.locked, onUnlock = onUnlock)
            alarms()
        }
    }
}

/**
 * What Home Assistant proposes is shown to whoever uses the panel, but accepting it is as much as changing the
 * settings: where those are behind the pattern, this is as well.
 */
@Composable
private fun NumbersLayer(vm: HomeViewModel, app: KioApp, config: Config, proposal: NumberProposal) {
    var put by remember(proposal) { mutableStateOf(false) }
    var asking by remember(proposal) { mutableStateOf(false) }
    if (put) return
    val changes = remember(proposal, config) { proposal.changes(config) }
    // What was on the card when it was accepted, while the pattern is asked for.
    var accepted by remember(proposal) { mutableStateOf(changes) }
    if (asking) {
        SettingsPatternPrompt(vm.lock, onUnlocked = { app.numbers.accept(proposal, accepted) }, onCancel = { asking = false })
        return
    }
    Scrim(CALL_SCRIM_ALPHA) {
        FittingColumn(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(cardMargin()), 0.dp) {
            NumbersCard(
                proposal,
                changes,
                onAccept = {
                    accepted = changes
                    if (config.lockEnabled && vm.lock.hasPattern) asking = true else app.numbers.accept(proposal, changes)
                },
                onRefuse = { app.numbers.refuse(proposal) },
                onLater = { put = true },
            )
        }
    }
}

/** Darkens what lies below and keeps touches from reaching it. */
@Composable
private fun Scrim(alpha: Float, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = alpha))
            .clickable(interactionSource = null, indication = null) {},
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun MessageCards(
    vm: HomeViewModel,
    messages: List<NotifyMessage>,
    resting: Boolean,
    onWidth: (Int) -> Unit,
    modifier: Modifier,
) {
    // On the tile page the cards sit below the head line, so its buttons stay reachable.
    val belowHeadLine = vm.screen == Screen.Home && !resting && vm.currentPage == ShowPage.Apps &&
        LocalConfiguration.current.screenHeightDp >= HEAD_LINE_FREE_FROM_DP
    FittingColumn(
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(CARDS_MARGIN)
            .padding(top = if (belowHeadLine) HEAD_LINE_HEIGHT else 0.dp)
            .onSizeChanged { onWidth(it.width) },
        spacing = 0.dp,
    ) {
        NotifyCards(
            messages = messages,
            onAnswer = vm.notifications::answer,
            onDismiss = vm.notifications::dismiss,
            maxWidth = if (resting) CARDS_WIDTH_RESTING else CARDS_WIDTH,
        )
    }
}
