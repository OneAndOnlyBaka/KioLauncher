// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.oneandonlybaka.kiolauncher.KioApp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.NextAlarm
import io.github.oneandonlybaka.kiolauncher.apps.AppEntry
import io.github.oneandonlybaka.kiolauncher.apps.BuiltIn
import io.github.oneandonlybaka.kiolauncher.ui.home.FunctionTile
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeTile
import io.github.oneandonlybaka.kiolauncher.data.Background
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.device.KioAccessibilityService
import io.github.oneandonlybaka.kiolauncher.lock.LockController
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.ui.clock.ClockToolsScreen
import io.github.oneandonlybaka.kiolauncher.ui.clock.SleepTimerChip
import io.github.oneandonlybaka.kiolauncher.ui.clock.TimerChips
import io.github.oneandonlybaka.kiolauncher.ui.clock.TimeFormat
import io.github.oneandonlybaka.kiolauncher.ui.clock.formatAlarmTime
import io.github.oneandonlybaka.kiolauncher.ui.home.AllAppsScreen
import io.github.oneandonlybaka.kiolauncher.ui.home.Bell
import io.github.oneandonlybaka.kiolauncher.ui.home.EndFitRow
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeViewModel
import io.github.oneandonlybaka.kiolauncher.ui.home.Screen
import io.github.oneandonlybaka.kiolauncher.ui.home.StatusItems
import io.github.oneandonlybaka.kiolauncher.ui.lock.PatternPrompt
import io.github.oneandonlybaka.kiolauncher.ui.settings.SettingsScreen

/** The screen the user is on: the two pages, or one of the screens that open from them. */
@Composable
fun Screens(
    vm: HomeViewModel,
    app: KioApp,
    host: LauncherHost,
    config: Config,
    apps: List<AppEntry>,
    tiles: List<HomeTile>,
    mqttStatus: MqttStatus,
    background: Background,
    info: PanelInfo,
    openSettings: () -> Unit,
) {
    val showHome = { vm.show(Screen.Home) }
    when (vm.screen) {
        // Keyed by mode so a mode change starts on the new start page.
        Screen.Home -> key(config.mode) {
            Pages(vm, app, host.dashboard, config, tiles, mqttStatus, background, openSettings, info.badges) {
                StatusRow(config, info, onClock = { vm.show(Screen.Clock) }, onAssist = host::startAssist)
            }
        }

        Screen.Clock -> {
            BackHandler(onBack = showHome)
            ClockToolsScreen(alarms = vm.alarms, timers = vm.timers, sleep = vm.sleepTimer, tones = vm.tones, music = vm.music, onBack = showHome)
        }

        Screen.AllApps -> {
            BackHandler(onBack = showHome)
            AllAppsScreen(apps = apps, selected = null, onClick = vm::launch, onBack = showHome)
        }

        Screen.PickTiles -> {
            BackHandler(onBack = showHome)
            val phoneInstalled by app.phone.installed.collectAsStateWithLifecycle()
            val rooms by app.intercom.targets.collectAsStateWithLifecycle()
            val icons by vm.functionIcons.collectAsStateWithLifecycle()
            // A tile for calls is offered where the head line would offer them.
            val nobodyToCall = !canCall(config, phoneInstalled) && !canRing(config, rooms)
            AllAppsScreen(
                apps = apps,
                selected = tiles.mapTo(HashSet()) { it.key },
                onClick = { vm.toggleTile(it.packageName) },
                onBack = showHome,
                functions = BuiltIn.entries.filter { it != BuiltIn.Call || !nobodyToCall }.map { FunctionTile(it, icons[it]) },
                onFunction = { vm.toggleTile(it.key) },
            )
        }

        Screen.Settings -> {
            BackHandler(onBack = showHome)
            SettingsPage(vm, app, host, config, mqttStatus, onBack = showHome)
        }
    }
}

/** The end of the tile page's head line: warnings, the next alarm, running timers, the assistant. */
@Composable
private fun StatusRow(config: Config, info: PanelInfo, onClock: () -> Unit, onAssist: () -> Unit) {
    EndFitRow(
        Modifier
            .padding(end = 4.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClock),
        spacing = 8.dp,
    ) {
        StatusItems(info.status, config.showBattery)
        info.nextAlarm?.let { NextAlarmChip(it) }
        // A running timer matters more than the next alarm: it stands nearer the end, where things stay.
        SleepTimerChip(info.sleepEndsAt)
        TimerChips(info.runningTimers)
        // Last, so it is what stays visible when the row runs out of room.
        if (config.assistEnabled) {
            TextButton(onClick = onAssist) {
                Text(
                    stringResource(R.string.assist_short),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Short, so it fits beside the buttons in every language: a bell and when it rings.
 * A snoozed alarm is back within the day and needs no weekday; a "zz" stands in its place.
 */
@Composable
private fun NextAlarmChip(next: NextAlarm) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val tint = MaterialTheme.colorScheme.onSurfaceVariant
        Bell(tint, Modifier.size(18.dp))
        Text(
            if (next.snoozed) {
                stringResource(R.string.alarm_snoozed_short, TimeFormat.text(next.at.hour, next.at.minute))
            } else {
                formatAlarmTime(next.at)
            },
            style = MaterialTheme.typography.titleMedium, color = tint, maxLines = 1, softWrap = false,
        )
    }
}

@Composable
private fun SettingsPage(
    vm: HomeViewModel,
    app: KioApp,
    host: LauncherHost,
    config: Config,
    mqttStatus: MqttStatus,
    onBack: () -> Unit,
) {
    val hasMqttPassword by vm.hasMqttPassword.collectAsStateWithLifecycle()
    val hasHaToken by vm.hasHaToken.collectAsStateWithLifecycle()
    val accessibilityOn by KioAccessibilityService.connected.collectAsStateWithLifecycle()
    // The setup page stored something: the form starts again from what is stored now.
    val webSaved by app.setupServer.saved.collectAsStateWithLifecycle()
    var formKey by remember { mutableIntStateOf(webSaved?.count ?: 0) }
    LaunchedEffect(config, webSaved) {
        webSaved?.let { if (config == it.config) formKey = it.count }
    }
    // Something was switched on there that needs a permission, which only Android's own question here can give.
    LaunchedEffect(webSaved) {
        webSaved?.takeIf { it.count > app.setupServer.askedAfter }?.let {
            app.setupServer.askedAfter = it.count
            askForNewPermission(vm, host, before = Config(), form = it.config)
        }
    }
    key(formKey) {
        SettingsScreen(
            config = config,
            hasMqttPassword = hasMqttPassword,
            hasHaToken = hasHaToken,
            mqttStatus = mqttStatus,
            onImportImage = vm::importBackground,
            iconPacks = remember(host.resumeCount) { vm.iconPacks },
            device = remember(host.resumeCount, accessibilityOn) { vm.deviceStatus() },
            onRemoveDeviceOwner = {
                vm.removeDeviceOwner()
                host.deviceStatusChanged()
            },
            onSave = { form, typed, known ->
                // The settings save by themselves and stay open; a permission is
                // asked for at the moment the function that needs it is switched on.
                val before = config
                vm.saveSettings(form, typed, known)
                askForNewPermission(vm, host, before, form)
            },
            onBack = onBack,
            lock = vm.lock,
            tones = vm.tones,
            sensors = remember { vm.sensorCatalog },
            hasFrontCamera = vm.motion.available,
            caps = remember { vm.sensorCaps },
        )
    }
}

/** Asks for the one permission a function needs that [form] switches on and [before] had off. */
private fun askForNewPermission(vm: HomeViewModel, host: LauncherHost, before: Config, form: Config) {
    if (form.assistEnabled && !before.assistEnabled && !vm.assist.hasMicrophone) host.askMicrophoneForAssist()
    else if (form.sipEnabled && !before.sipEnabled && !vm.assist.hasMicrophone) host.askMicrophoneForPhone()
    else if (form.intercomEnabled && !before.intercomEnabled && !vm.assist.hasMicrophone) host.askMicrophoneForPhone()
    else if (form.motionEnabled && !before.motionEnabled && !vm.motion.hasPermission) host.askCamera()
}

/** Asks for the pattern before the settings open. */
@Composable
fun SettingsPatternPrompt(lock: LockController, onUnlocked: () -> Unit, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    PatternPrompt(
        color = Color.White,
        blockedSeconds = lock::blockedSeconds,
        onPattern = { pattern -> lock.check(pattern).also { ok -> if (ok) onUnlocked() } },
        onCancel = onCancel,
        onForgotten = if (lock.hasRecovery) ({ password -> lock.recover(password).also { ok -> if (ok) onUnlocked() } }) else null,
    )
}
