// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.NextAlarm
import io.github.oneandonlybaka.kiolauncher.ui.home.AppHomeTile
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeTile
import io.github.oneandonlybaka.kiolauncher.board.PlacedItem
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.device.AppNotifications
import io.github.oneandonlybaka.kiolauncher.device.DisplayState
import io.github.oneandonlybaka.kiolauncher.notify.NotifyMessage
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.ui.clock.formatAlarmTime
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeViewModel
import io.github.oneandonlybaka.kiolauncher.ui.home.PanelStatus
import io.github.oneandonlybaka.kiolauncher.ui.home.rememberPanelStatus
import io.github.oneandonlybaka.kiolauncher.weather.Weather
import io.github.oneandonlybaka.kiolauncher.weather.WeatherNow
import kotlinx.coroutines.delay
import java.time.LocalDateTime

/**
 * Lock, rest and display as they are at the moment they are read: an effect that runs later
 * sees the present value, not the one of the composition that started it.
 */
class PanelMode(
    resting: State<Boolean>,
    locked: State<Boolean>,
    display: State<DisplayState>,
    night: State<Boolean>,
) {
    val resting by resting
    val locked by locked
    val display by display
    val night by night
}

@Composable
fun panelMode(vm: HomeViewModel) = PanelMode(
    resting = vm.lock.resting.collectAsStateWithLifecycle(),
    locked = vm.lock.locked.collectAsStateWithLifecycle(),
    display = vm.display.state.collectAsStateWithLifecycle(),
    night = vm.dimmer.night.collectAsStateWithLifecycle(),
)

/** What the head line, the clock and the cards show besides the time. */
class PanelInfo(
    val messages: List<NotifyMessage>,
    /** Only once it is near, see [NextAlarm.isNear]. */
    val nextAlarm: NextAlarm?,
    val nextAlarmLine: String?,
    val ringingAlarm: Alarm?,
    timers: List<KioTimer>,
    /** When everything that plays is stopped; null while no sleep timer runs. */
    val sleepEndsAt: Long?,
    val playingLine: String?,
    val weather: WeatherNow?,
    val weatherLine: String?,
    val status: PanelStatus,
    /** Waiting notifications per package name; empty where the user does not want them shown. */
    val badges: Map<String, Int>,
    val newsLine: String?,
    /** What Home Assistant wants to be seen on the clock. */
    val clockItems: List<PlacedItem>,
) {
    val ringingTimers = timers.filter { it.ringing }
    val runningTimers = timers.filter { !it.ringing }
    val ringing get() = ringingAlarm != null || ringingTimers.isNotEmpty()
}

@Composable
fun panelInfo(vm: HomeViewModel, config: Config, tiles: List<HomeTile>): PanelInfo {
    val messages by vm.notifications.messages.collectAsStateWithLifecycle()
    val scheduled by vm.alarms.next.collectAsStateWithLifecycle()
    val nextAlarm = nearAlarm(scheduled)
    val ringingAlarm by vm.alarms.ringing.collectAsStateWithLifecycle()
    val timers by vm.timers.timers.collectAsStateWithLifecycle()
    val sleepEndsAt by vm.sleepTimer.endsAt.collectAsStateWithLifecycle()
    val playingLine by vm.nowPlaying.line.collectAsStateWithLifecycle()
    val weather by vm.weather.now.collectAsStateWithLifecycle()
    val weatherLine = weather?.let { weatherLine(it) }
    val clockItems by vm.clockItems.items.collectAsStateWithLifecycle()
    val status = rememberPanelStatus()
    // Notifications of the apps that have a tile: a number there, one line on the clock.
    val appCounts by AppNotifications.counts.collectAsStateWithLifecycle()
    val badges = if (config.appNotifications) appCounts else emptyMap()
    val newsLine = AppNotifications.line(badges, tiles.filterIsInstance<AppHomeTile>().map { it.entry.packageName to it.entry.label })
        ?.let { stringResource(R.string.app_notifications_line, it) }
    return PanelInfo(
        messages, nextAlarm, nextAlarm?.let { nextAlarmLine(it) }, ringingAlarm, timers, sleepEndsAt,
        playingLine, weather, weatherLine, status, badges, newsLine, clockItems,
    )
}

/** [next] once it is near. Looks at the time again and again, but only a change of the answer draws anything anew. */
@Composable
private fun nearAlarm(next: NextAlarm?): NextAlarm? {
    val near by produceState(next?.isNear(LocalDateTime.now()) == true, next) {
        while (true) {
            value = next?.isNear(LocalDateTime.now()) == true
            delay(NEAR_CHECK_MS)
        }
    }
    return next?.takeIf { near }
}

private const val NEAR_CHECK_MS = 20_000L

/** "Partly cloudy, 7 °C"; a condition this launcher has no words for is left out. */
@Composable
private fun weatherLine(now: WeatherNow): String? =
    listOfNotNull(Weather.conditionText(now.condition)?.let { stringResource(it) }, now.temperatureText())
        .joinToString(", ").ifEmpty { null }

@Composable
private fun nextAlarmLine(next: NextAlarm): String =
    stringResource(if (next.snoozed) R.string.alarm_line_snoozed else R.string.alarm_line, formatAlarmTime(next.at))
