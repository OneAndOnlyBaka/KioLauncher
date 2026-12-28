// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher

import io.github.oneandonlybaka.kiolauncher.mqtt.ShowCommand

/** Things Home Assistant (or another part of the app) asks the visible launcher to do. */
sealed interface LauncherEvent {
    data object ReloadDashboard : LauncherEvent
    data object ReloadBackground : LauncherEvent
    data class Show(val command: ShowCommand) : LauncherEvent
}
